// Plays the metronome through an AudioTrack.
//
// Timing: clicks are written straight into the audio stream, sample by
// sample, by MetronomeRenderer (dsp/MetronomeMath.kt). There are no UI
// timers. The audio thread writes blocks and the AudioTrack's own clock
// paces it, so the beat stays steady with the screen off.
//
// Keeping the app alive with the screen off is MetronomeService's job.
// Phone calls and alarms: the metronome asks Android for audio focus and
// stops when another app takes it away.
package com.example.pocketstudio.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import com.example.pocketstudio.dsp.MetronomeLimits
import com.example.pocketstudio.dsp.MetronomeRenderer
import com.example.pocketstudio.dsp.TapTempo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** One metronome for the whole app, shared by the screen and the service. */
object MetronomePlayer {
    private val _bpm = MutableStateFlow(120.0)
    val bpm: StateFlow<Double> = _bpm.asStateFlow()

    private val _beatsPerBar = MutableStateFlow(4)
    val beatsPerBar: StateFlow<Int> = _beatsPerBar.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    /** Beat that last sounded (0 is the first beat of the bar), or -1. */
    private val _currentBeat = MutableStateFlow(-1)
    val currentBeat: StateFlow<Int> = _currentBeat.asStateFlow()

    private val tapTempo = TapTempo()

    // Changes waiting for the audio thread. getAndSet hands each one over
    // exactly once, so a change made while the audio thread reads is never
    // lost.
    private val pendingBpm = AtomicReference<Double?>(null)
    private val pendingBeatsPerBar = AtomicInteger(0) // 0 means no change

    /** Each audio thread gets its own flag, so an old one can never keep running. */
    private var runFlag: AtomicBoolean? = null
    private var thread: Thread? = null
    private var appContext: Context? = null
    private var focusRequest: AudioFocusRequest? = null

    private val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            // A call, an alarm, or another app starting its music: stop.
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ->
                appContext?.let { stop(it) }
            // Short sounds like notifications: keep going.
            else -> Unit
        }
    }

    fun setBpm(value: Double) {
        val clamped = MetronomeLimits.clampBpm(value)
        _bpm.value = clamped
        pendingBpm.set(clamped)
    }

    fun setBeatsPerBar(value: Int) {
        val clamped = value.coerceIn(MetronomeLimits.beatsPerBarRange)
        _beatsPerBar.value = clamped
        pendingBeatsPerBar.set(clamped)
    }

    /** Register a tap. Changes the tempo once there are two taps close together. */
    fun tap(timeSeconds: Double = SystemClock.elapsedRealtimeNanos() / 1e9) {
        tapTempo.tap(timeSeconds)?.let { setBpm(Math.round(it).toDouble()) }
    }

    fun toggle(context: Context) = if (_isPlaying.value) stop(context) else start(context)

    @Synchronized
    fun start(context: Context) {
        if (_isPlaying.value) return
        val app = context.applicationContext
        appContext = app
        if (!requestFocus(app)) return // For example during a phone call.
        _isPlaying.value = true
        MetronomeService.start(app)
        val sampleRate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: 48_000
        val flag = AtomicBoolean(true)
        runFlag = flag
        thread = Thread({ audioLoop(sampleRate, flag) }, "metronome-audio").also { it.start() }
    }

    /**
     * Stops the clicks. The service notices and removes its notification by
     * itself, after it has properly started (Android requires that order).
     */
    @Synchronized
    fun stop(context: Context) {
        runFlag?.set(false)
        runFlag = null
        val t = thread
        thread = null
        if (t != null && t !== Thread.currentThread()) t.join(500)
        abandonFocus(context.applicationContext)
        _isPlaying.value = false
        _currentBeat.value = -1
    }

    private fun requestFocus(context: Context): Boolean {
        val audioManager = context.getSystemService(AudioManager::class.java)
        // "May duck" lets music already playing in another app carry on,
        // quieter, so you can play along with a track.
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        val granted = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        focusRequest = if (granted) request else null
        return granted
    }

    private fun abandonFocus(context: Context) {
        focusRequest?.let { context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun audioLoop(sampleRate: Int, flag: AtomicBoolean) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val block = 512
        var track: AudioTrack? = null
        try {
            val minBytes = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            // About 100 ms of buffer: plenty of room, so the phone being busy
            // never causes a gap. A metronome does not need low latency.
            val bufferBytes = maxOf(minBytes * 2, sampleRate / 10 * 4)
            val built = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = built
            if (built.state == AudioTrack.STATE_INITIALIZED) {
                val renderer = MetronomeRenderer(sampleRate.toDouble(), _bpm.value, _beatsPerBar.value)
                pendingBpm.set(null)
                pendingBeatsPerBar.set(0)
                val buffer = FloatArray(block)
                built.play()
                while (flag.get()) {
                    pendingBpm.getAndSet(null)?.let { renderer.scheduler.setBpm(it) }
                    pendingBeatsPerBar.getAndSet(0).takeIf { it > 0 }?.let { renderer.scheduler.beatsPerBar = it }
                    val beat = renderer.render(buffer, 0, block)
                    if (beat >= 0) _currentBeat.value = beat
                    // Blocks until there is room, which is what paces this loop.
                    if (built.write(buffer, 0, block, AudioTrack.WRITE_BLOCKING) < 0) break
                }
            }
        } catch (e: RuntimeException) {
            // The audio output could not be opened or went away. Tidy up below.
        } finally {
            track?.let {
                if (it.state == AudioTrack.STATE_INITIALIZED) {
                    try {
                        it.pause()
                        it.flush()
                    } catch (e: IllegalStateException) {
                        // Never started; nothing to pause.
                    }
                }
                it.release()
            }
        }
        // Still flagged to run means the loop ended by itself (audio error).
        if (flag.get()) appContext?.let { stop(it) }
    }
}

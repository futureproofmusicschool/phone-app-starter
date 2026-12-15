// Plays the metronome through an AudioTrack.
//
// Timing: clicks are written straight into the audio stream, sample by
// sample, by MetronomeRenderer (dsp/MetronomeMath.kt). There are no UI
// timers. The audio thread writes small blocks and the AudioTrack's own
// clock paces it, so the beat stays steady with the screen off.
//
// Keeping the app alive with the screen off is MetronomeService's job.
package com.example.pocketstudio.audio

import android.content.Context
import android.media.AudioAttributes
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

    @Volatile private var pendingBpm: Double? = null
    @Volatile private var pendingBeatsPerBar: Int? = null
    @Volatile private var running = false
    private var thread: Thread? = null
    private var appContext: Context? = null

    fun setBpm(value: Double) {
        val clamped = MetronomeLimits.clampBpm(value)
        _bpm.value = clamped
        pendingBpm = clamped
    }

    fun setBeatsPerBar(value: Int) {
        val clamped = value.coerceIn(MetronomeLimits.beatsPerBarRange)
        _beatsPerBar.value = clamped
        pendingBeatsPerBar = clamped
    }

    /** Register a tap. Changes the tempo once there are two taps close together. */
    fun tap(timeSeconds: Double = SystemClock.elapsedRealtimeNanos() / 1e9) {
        tapTempo.tap(timeSeconds)?.let { setBpm(Math.round(it).toDouble()) }
    }

    fun toggle(context: Context) = if (_isPlaying.value) stop(context) else start(context)

    @Synchronized
    fun start(context: Context) {
        if (running) return
        running = true
        _isPlaying.value = true
        appContext = context.applicationContext
        MetronomeService.start(context)
        val sampleRate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: 48_000
        thread = Thread({ audioLoop(sampleRate) }, "metronome-audio").also { it.start() }
    }

    @Synchronized
    fun stop(context: Context) {
        if (!running && !_isPlaying.value) return
        running = false
        thread?.join(500)
        thread = null
        _isPlaying.value = false
        _currentBeat.value = -1
        MetronomeService.stop(context)
    }

    private fun audioLoop(sampleRate: Int) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val block = 256
        val minBytes = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBytes, block * 4 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        val renderer = MetronomeRenderer(sampleRate.toDouble(), _bpm.value, _beatsPerBar.value)
        pendingBpm = null
        pendingBeatsPerBar = null
        val buffer = FloatArray(block)
        try {
            track.play()
            while (running) {
                pendingBpm?.let { renderer.scheduler.setBpm(it); pendingBpm = null }
                pendingBeatsPerBar?.let { renderer.scheduler.beatsPerBar = it; pendingBeatsPerBar = null }
                val beat = renderer.render(buffer, 0, block)
                if (beat >= 0) _currentBeat.value = beat
                // Blocks until there is room, which is what paces this loop.
                val written = track.write(buffer, 0, block, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
            }
        } catch (e: IllegalStateException) {
            // The audio device went away. Fall through and tidy up.
        } finally {
            track.pause()
            track.flush()
            track.release()
        }
        if (running) {
            // The loop ended on its own because of an audio error.
            running = false
            _isPlaying.value = false
            _currentBeat.value = -1
            appContext?.let { MetronomeService.stop(it) }
        }
    }
}

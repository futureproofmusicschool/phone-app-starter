// Listens to the microphone for the tuner and the decibel meter.
//
// The microphone is only on while the Tuner or Meter tab is showing and the
// app is in front (see the screens in ui/). The heavy maths
// (dsp/PitchDetector.kt and dsp/AWeighting.kt) runs on a background thread;
// results reach the screen about 15 to 20 times a second.
package com.example.pocketstudio.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.pocketstudio.dsp.MeterResponse
import com.example.pocketstudio.dsp.NoteNaming
import com.example.pocketstudio.dsp.NoteReading
import com.example.pocketstudio.dsp.PitchDetector
import com.example.pocketstudio.dsp.PitchResult
import com.example.pocketstudio.dsp.SoundLevelMeter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

enum class MicMode { TUNER, METER }

object MicEngine {
    // Tuner output
    private val _pitch = MutableStateFlow<PitchResult?>(null)
    val pitch: StateFlow<PitchResult?> = _pitch.asStateFlow()
    private val _note = MutableStateFlow<NoteReading?>(null)
    val note: StateFlow<NoteReading?> = _note.asStateFlow()
    private val _a4 = MutableStateFlow(440.0)
    val a4: StateFlow<Double> = _a4.asStateFlow()

    // Meter output
    private val _levelDb = MutableStateFlow<Double?>(null)
    val levelDb: StateFlow<Double?> = _levelDb.asStateFlow()
    private val _peakDb = MutableStateFlow<Double?>(null)
    val peakDb: StateFlow<Double?> = _peakDb.asStateFlow()
    private val _response = MutableStateFlow(MeterResponse.FAST)
    val response: StateFlow<MeterResponse> = _response.asStateFlow()
    private val _calibrationOffset = MutableStateFlow(SoundLevelMeter.DEFAULT_CALIBRATION_OFFSET)
    val calibrationOffset: StateFlow<Double> = _calibrationOffset.asStateFlow()

    /** True when the microphone could not be opened (for example, in use by a call). */
    private val _startFailed = MutableStateFlow(false)
    val startFailed: StateFlow<Boolean> = _startFailed.asStateFlow()

    /** Each recording thread gets its own flag, so two can never overlap. */
    private var runFlag: AtomicBoolean? = null
    @Volatile private var resetPeakRequested = false
    private var thread: Thread? = null

    fun setA4(value: Double) {
        _a4.value = value.coerceIn(NoteNaming.referenceRange)
    }

    fun setResponse(value: MeterResponse) {
        _response.value = value
    }

    fun setCalibrationOffset(value: Double) {
        _calibrationOffset.value = value
    }

    fun resetPeak() {
        resetPeakRequested = true
        _peakDb.value = null
    }

    /** Call only after RECORD_AUDIO permission has been granted. */
    @Synchronized
    fun start(context: Context, mode: MicMode) {
        stop()
        _startFailed.value = false
        val flag = AtomicBoolean(true)
        runFlag = flag
        val source = pickSource(context)
        thread = Thread({ loop(mode, source, flag) }, "mic-analysis").also { it.start() }
    }

    @Synchronized
    fun stop() {
        runFlag?.set(false)
        runFlag = null
        thread?.join(500)
        thread = null
        _pitch.value = null
        _note.value = null
        _levelDb.value = null
    }

    /** UNPROCESSED turns off the phone's voice processing when it can. */
    private fun pickSource(context: Context): Int {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val unprocessed = audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
        return if (unprocessed == "true") MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
    }

    @SuppressLint("MissingPermission") // Checked by the screen before start() is called.
    private fun openRecorder(source: Int): AudioRecord? {
        for (rate in intArrayOf(48_000, 44_100)) {
            val minBytes = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            if (minBytes <= 0) continue
            val record = try {
                AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, maxOf(minBytes, 8192 * 4))
            } catch (e: Exception) {
                null
            }
            if (record?.state == AudioRecord.STATE_INITIALIZED) return record
            record?.release()
        }
        return null
    }

    private fun loop(mode: MicMode, source: Int, flag: AtomicBoolean) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        val record = openRecorder(source)
        if (record == null) {
            if (flag.get()) _startFailed.value = true
            return
        }
        val sampleRate = record.sampleRate.toDouble()
        val detector = PitchDetector(sampleRate)
        val window = PitchDetector.recommendedWindow(sampleRate)
        val ring = FloatArray(window)
        var filled = 0
        var sinceAnalysis = 0
        val meter = SoundLevelMeter(sampleRate)
        var sinceMeterUpdate = 0
        val chunk = FloatArray(1024)
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                if (flag.get()) _startFailed.value = true
                return
            }
            while (flag.get()) {
                val n = record.read(chunk, 0, chunk.size, AudioRecord.READ_BLOCKING)
                if (n <= 0) {
                    if (flag.get()) _startFailed.value = true
                    break
                }
                when (mode) {
                    MicMode.TUNER -> {
                        // Slide the newest samples into the end of the window.
                        System.arraycopy(ring, n, ring, 0, window - n)
                        System.arraycopy(chunk, 0, ring, window - n, n)
                        filled = minOf(window, filled + n)
                        sinceAnalysis += n
                        if (filled == window && sinceAnalysis >= sampleRate * 0.05) {
                            sinceAnalysis = 0
                            val result = detector.detect(ring)
                            if (!flag.get()) break
                            _pitch.value = result
                            _note.value = result?.let { NoteNaming.reading(it.frequency, _a4.value) }
                        }
                    }
                    MicMode.METER -> {
                        if (resetPeakRequested) { meter.resetPeak(); resetPeakRequested = false }
                        meter.response = _response.value
                        meter.calibrationOffset = _calibrationOffset.value
                        val level = meter.process(chunk, n)
                        sinceMeterUpdate += n
                        if (sinceMeterUpdate >= sampleRate / 15) {
                            sinceMeterUpdate = 0
                            if (!flag.get()) break
                            _levelDb.value = level
                            _peakDb.value = meter.peakDb
                        }
                    }
                }
            }
        } catch (e: RuntimeException) {
            if (flag.get()) _startFailed.value = true
        } finally {
            try {
                record.stop()
            } catch (e: IllegalStateException) {
                // Never started.
            }
            record.release()
        }
    }
}

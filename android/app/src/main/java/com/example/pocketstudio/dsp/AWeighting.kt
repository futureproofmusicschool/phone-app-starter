// Pure maths: an A-weighting filter and the level meter that uses it.
// Same design as ios/PocketStudio/DSP/AWeighting.swift.
//
// The filter is the analog A-weighting curve from IEC 61672-1 (poles at
// 20.6 Hz, 107.7 Hz, 737.9 Hz and 12194 Hz) turned into six first-order
// digital sections with the bilinear transform, then scaled to exactly
// 0 dB at 1 kHz. Everything runs in Double because the 20.6 Hz poles sit
// very close to the unit circle.
//
// Accuracy against the analog curve: within 0.1 dB up to 4 kHz, about
// -0.5 dB at 8 kHz (48 kHz sample rate) and -0.7 dB at 8 kHz (44.1 kHz).
package com.example.pocketstudio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One first-order section: y[n] = b0 x[n] + b1 x[n-1] - a1 y[n-1]. */
internal class FirstOrderSection(val b0: Double, val b1: Double, val a1: Double) {
    private var x1 = 0.0
    private var y1 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + b1 * x1 - a1 * y1
        x1 = x
        y1 = y
        return y
    }

    fun reset() {
        x1 = 0.0
        y1 = 0.0
    }

    /** Complex gain at a frequency, as (real, imaginary). */
    fun response(f: Double, sampleRate: Double): Pair<Double, Double> {
        val w = 2 * PI * f / sampleRate
        val zr = cos(w)
        val zi = -sin(w)
        val nr = b0 + b1 * zr
        val ni = b1 * zi
        val dr = 1 + a1 * zr
        val di = a1 * zi
        val mag = dr * dr + di * di
        return Pair((nr * dr + ni * di) / mag, (ni * dr - nr * di) / mag)
    }

    companion object {
        /** Digital version of s / (s + w): a high-pass corner. */
        fun highPass(cornerHz: Double, sampleRate: Double): FirstOrderSection {
            val w = 2 * PI * cornerHz
            val c = 2 * sampleRate
            val norm = c + w
            return FirstOrderSection(c / norm, -c / norm, (w - c) / norm)
        }

        /** Digital version of w / (s + w): a low-pass corner with unity DC gain. */
        fun lowPass(cornerHz: Double, sampleRate: Double): FirstOrderSection {
            val w = 2 * PI * cornerHz
            val c = 2 * sampleRate
            val norm = c + w
            return FirstOrderSection(w / norm, w / norm, (w - c) / norm)
        }
    }
}

class AWeightingFilter(val sampleRate: Double) {
    private val sections = listOf(
        FirstOrderSection.highPass(20.598997, sampleRate),
        FirstOrderSection.highPass(20.598997, sampleRate),
        FirstOrderSection.highPass(107.65265, sampleRate),
        FirstOrderSection.highPass(737.86223, sampleRate),
        FirstOrderSection.lowPass(12194.217, sampleRate),
        FirstOrderSection.lowPass(12194.217, sampleRate),
    )
    private var gain = 1.0

    init {
        gain = 1 / 10.0.pow(responseDb(1000.0) / 20)
    }

    /** Filter gain at a frequency in dB, from the filter coefficients. */
    fun responseDb(f: Double): Double {
        var re = gain
        var im = 0.0
        for (s in sections) {
            val (r, i) = s.response(f, sampleRate)
            val nr = re * r - im * i
            val ni = re * i + im * r
            re = nr
            im = ni
        }
        return 10 * log10(re * re + im * im)
    }

    fun process(x: Double): Double {
        var y = x * gain
        for (s in sections) y = s.process(y)
        return y
    }

    fun reset() = sections.forEach { it.reset() }

    companion object {
        /** The ideal analog A-weighting curve from IEC 61672-1, in dB. */
        fun idealDb(f: Double): Double {
            val f2 = f * f
            val num = 12194.0.pow(2) * f2 * f2
            val den = (f2 + 20.6.pow(2)) * sqrt((f2 + 107.7.pow(2)) * (f2 + 737.9.pow(2))) * (f2 + 12194.0.pow(2))
            return 20 * log10(num / den) + 2.0
        }
    }
}

enum class MeterResponse(val timeConstant: Double) {
    /** 125 ms time constant. */
    FAST(0.125),

    /** 1 second time constant. */
    SLOW(1.0),
}

/**
 * A-weighted sound level with fast or slow response, peak hold and a
 * calibration offset. Feed it raw microphone samples (-1..1).
 */
class SoundLevelMeter(val sampleRate: Double) {
    var response = MeterResponse.FAST

    /**
     * Added to dBFS to get an approximate dB(A) reading. Phones differ, so the
     * user can adjust this against a real meter.
     */
    var calibrationOffset = DEFAULT_CALIBRATION_OFFSET

    private val filter = AWeightingFilter(sampleRate)
    private var meanSquare = 0.0
    var peakDb: Double? = null
        private set

    /** Process a block. Returns the current level in dB(A) after the block. */
    fun process(samples: FloatArray, count: Int = samples.size): Double {
        val alpha = 1 - exp(-1 / (sampleRate * response.timeConstant))
        for (i in 0 until count) {
            val y = filter.process(samples[i].toDouble())
            meanSquare += alpha * (y * y - meanSquare)
        }
        val level = currentDb
        if (level > (peakDb ?: Double.NEGATIVE_INFINITY)) peakDb = level
        return level
    }

    /**
     * Current level: dBFS of the weighted, time-averaged signal plus the
     * calibration offset. A full-scale 1 kHz sine is about -3 dBFS.
     */
    val currentDb: Double
        get() {
            val dbfs = if (meanSquare > 0) 10 * log10(meanSquare) else FLOOR_DB
            return max(FLOOR_DB, dbfs) + calibrationOffset
        }

    fun resetPeak() {
        peakDb = null
    }

    fun reset() {
        filter.reset()
        meanSquare = 0.0
        peakDb = null
    }

    companion object {
        const val DEFAULT_CALIBRATION_OFFSET = 100.0
        const val FLOOR_DB = -120.0
    }
}

// Pure maths, no Android imports. Unit tested in app/src/test.
// Same algorithm and numbers as ios/PocketStudio/DSP/PitchDetector.swift.
//
// YIN pitch detection (de Cheveigne and Kawahara, 2002):
// 1. difference function d(tau)
// 2. cumulative mean normalised difference d'(tau)
// 3. first dip under a threshold, walked down to its local minimum
// 4. parabolic interpolation around that minimum for sub-sample accuracy
//
// The window has to hold a few periods of the lowest note. A low bass E
// (41.2 Hz) lasts about 1165 samples at 48 kHz, so the default window is
// 4096 samples.
package com.example.pocketstudio.dsp

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

data class PitchResult(
    /** Detected fundamental in hertz. */
    val frequency: Double,
    /** 0 to 1. Higher means a cleaner, more periodic signal. */
    val clarity: Double,
)

class PitchDetector(
    val sampleRate: Double,
    val minFrequency: Double = 38.0,
    val maxFrequency: Double = 1300.0,
) {
    /** YIN threshold on the normalised difference. Lower is stricter. */
    var threshold = 0.15

    /** Signals quieter than this RMS (in dBFS) are treated as silence. */
    var silenceThresholdDb = -60.0

    private val minLag = max(2, floor(sampleRate / maxFrequency).toInt())
    private val maxLag = ceil(sampleRate / minFrequency).toInt()
    private val diff = DoubleArray(maxLag + 2)
    private val cmnd = DoubleArray(maxLag + 2)
    private var x = DoubleArray(0)

    /** Returns null for silence, noise, or anything without a clear pitch. */
    fun detect(samples: FloatArray): PitchResult? {
        val n = samples.size
        // Lags run up to maxLag + 1, so the compared window ends there.
        val window = n - maxLag - 1
        if (window < maxLag / 2) return null

        // Silence gate.
        var energy = 0.0
        for (v in samples) energy += v.toDouble() * v.toDouble()
        val rms = sqrt(energy / n)
        if (rms <= 0.0 || 20 * log10(rms) <= silenceThresholdDb) return null

        // Step 1: difference function, the same way as the iPhone version.
        // d(tau) = sum (x[j] - x[j+tau])^2
        //        = energy of x[0 until W] + energy of x[tau until tau+W] - 2 * correlation
        // The samples are converted to Double once, and the shifted energy is
        // updated by one sample per lag instead of being summed again.
        if (x.size != n) x = DoubleArray(n)
        for (i in 0 until n) x[i] = samples[i].toDouble()
        var energyStart = 0.0
        for (j in 0 until window) energyStart += x[j] * x[j]
        var energyShifted = energyStart
        for (tau in 1..maxLag + 1) {
            val outgoing = x[tau - 1]
            val incoming = x[tau + window - 1]
            energyShifted += incoming * incoming - outgoing * outgoing
            var corr = 0.0
            for (j in 0 until window) corr += x[j] * x[j + tau]
            diff[tau] = max(0.0, energyStart + energyShifted - 2 * corr)
        }

        // Step 2: cumulative mean normalised difference.
        var running = 0.0
        cmnd[0] = 1.0
        for (tau in 1..maxLag + 1) {
            running += diff[tau]
            cmnd[tau] = if (running > 0) diff[tau] * tau / running else 1.0
        }

        // Step 3: first dip under the threshold, then its local minimum.
        var tauEstimate = -1
        var tau = minLag
        while (tau <= maxLag) {
            if (cmnd[tau] < threshold) {
                while (tau + 1 <= maxLag && cmnd[tau + 1] < cmnd[tau]) tau++
                tauEstimate = tau
                break
            }
            tau++
        }
        if (tauEstimate <= 0) return null

        // Step 4: parabolic interpolation on the raw difference function,
        // which is smoother around the minimum than the normalised one.
        val t = tauEstimate
        val y0 = diff[t - 1]
        val y1 = diff[t]
        val y2 = diff[t + 1]
        val denom = y0 - 2 * y1 + y2
        var refined = t.toDouble()
        if (denom > 0) {
            val shift = 0.5 * (y0 - y2) / denom
            if (abs(shift) < 1) refined += shift
        }

        val frequency = sampleRate / refined
        if (frequency < minFrequency || frequency > maxFrequency) return null
        val clarity = (1 - cmnd[t]).coerceIn(0.0, 1.0)
        return PitchResult(frequency, clarity)
    }

    companion object {
        /** How many samples [detect] wants. Pass at least this many. */
        fun recommendedWindow(sampleRate: Double): Int = if (sampleRate > 50_000) 8192 else 4096
    }
}

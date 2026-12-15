// Pure maths for the metronome. No Android imports, no timers.
// Same as ios/PocketStudio/DSP/MetronomeMath.swift.
//
// The audio thread asks for one block of samples at a time. ClickScheduler
// says exactly which sample each click starts on. Click N sits at
// round(N * 60 * sampleRate / bpm) samples after the start, worked out
// from N every time, so rounding never piles up into drift.
package com.example.pocketstudio.dsp

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sin

object MetronomeLimits {
    val bpmRange = 30.0..300.0
    val beatsPerBarRange = 1..12

    fun clampBpm(bpm: Double): Double = bpm.coerceIn(bpmRange)
}

data class ScheduledClick(
    /** Sample offset inside the current block. */
    val offset: Int,
    /** True on the first beat of the bar. */
    val accent: Boolean,
    /** 0-based beat inside the bar. */
    val beatInBar: Int,
)

class ClickScheduler(val sampleRate: Double, bpm: Double, beatsPerBar: Int = 4) {
    var bpm: Double = MetronomeLimits.clampBpm(bpm)
        private set
    var beatsPerBar: Int = max(1, beatsPerBar)

    /** Samples rendered since start. */
    var samplePosition: Long = 0
        private set
    private var anchorSample = 0L
    private var beatsSinceAnchor = 0L
    private var totalBeats = 0L
    private var pendingBpm: Double? = null

    /** Exact sample (from the anchor) of beat [n] at the current tempo. */
    fun sampleOffset(n: Long): Long = (n * 60.0 * sampleRate / bpm).roundToLong()

    /**
     * A tempo change takes effect from the next click: the click already
     * counting down lands where it was due, and the gap after it uses the
     * new tempo. Nothing jumps or doubles.
     */
    fun setBpm(newBpm: Double) {
        pendingBpm = MetronomeLimits.clampBpm(newBpm)
    }

    /** Start again from beat 1 at sample 0. */
    fun reset() {
        samplePosition = 0
        anchorSample = 0
        beatsSinceAnchor = 0
        totalBeats = 0
        pendingBpm?.let { bpm = it }
        pendingBpm = null
    }

    /** Absolute sample where the next beat starts. */
    val nextBeatSample: Long get() = anchorSample + sampleOffset(beatsSinceAnchor)

    /**
     * Takes the next beat off the schedule. Returns the beat in the bar, plus
     * 100 if it is accented, so nothing is allocated on the audio thread.
     */
    fun consumeBeat(): Int {
        val bar = max(1, beatsPerBar).toLong()
        val beatInBar = (totalBeats % bar).toInt()
        pendingBpm?.let {
            // Re-anchor on the beat being played now, so the gap to the
            // next beat is already the new tempo.
            anchorSample = nextBeatSample
            beatsSinceAnchor = 0
            bpm = it
            pendingBpm = null
        }
        totalBeats++
        beatsSinceAnchor++
        val accent = beatInBar == 0 && beatsPerBar > 1
        return beatInBar + if (accent) ACCENT_FLAG else 0
    }

    /** Moves the playhead on by [frameCount] samples. */
    fun advance(frameCount: Int) {
        samplePosition += frameCount
    }

    /** Clicks that start inside the next [frameCount] samples. Handy for tests. */
    fun nextBlock(frameCount: Int): List<ScheduledClick> {
        val clicks = mutableListOf<ScheduledClick>()
        val blockEnd = samplePosition + frameCount
        while (nextBeatSample < blockEnd) {
            val at = nextBeatSample
            val beat = consumeBeat()
            if (at >= samplePosition) {
                clicks += ScheduledClick((at - samplePosition).toInt(), beat >= ACCENT_FLAG, beat % ACCENT_FLAG)
            }
        }
        advance(frameCount)
        return clicks
    }

    companion object {
        const val ACCENT_FLAG = 100
    }
}

/**
 * Short synthesised click: a sine burst with a fast exponential decay.
 * Accented beats are higher and a little louder.
 */
class ClickSound(val sampleRate: Double, durationSeconds: Double = 0.03) {
    val length = max(1, (sampleRate * durationSeconds).toInt())
    private val normal = burst(1000.0, 0.6)
    private val accent = burst(1600.0, 0.85)

    private fun burst(freq: Double, gain: Double) = FloatArray(length) { i ->
        val t = i / sampleRate
        (gain * sin(2 * PI * freq * t) * exp(-t * 180)).toFloat()
    }

    fun sample(index: Int, accent: Boolean): Float {
        if (index < 0 || index >= length) return 0f
        return if (accent) this.accent[index] else normal[index]
    }
}

/**
 * Renders metronome audio block by block. Pure, so it can be tested, and it
 * does not allocate, so it is safe to call in the audio loop.
 */
class MetronomeRenderer(sampleRate: Double, bpm: Double, beatsPerBar: Int) {
    val scheduler = ClickScheduler(sampleRate, bpm, beatsPerBar)
    val sound = ClickSound(sampleRate)
    private var activeIndex = -1
    private var activeAccent = false

    /**
     * Fills [out] from [offset] for [frameCount] samples. Returns the beat in
     * the bar of the last click that started, or -1 if none did.
     */
    fun render(out: FloatArray, offset: Int = 0, frameCount: Int = out.size - offset): Int {
        var lastBeat = -1
        val start = scheduler.samplePosition
        for (i in 0 until frameCount) {
            val now = start + i
            while (scheduler.nextBeatSample <= now) {
                val onTime = scheduler.nextBeatSample == now
                val beat = scheduler.consumeBeat()
                if (onTime) {
                    activeIndex = 0
                    activeAccent = beat >= ClickScheduler.ACCENT_FLAG
                    lastBeat = beat % ClickScheduler.ACCENT_FLAG
                }
            }
            if (activeIndex >= 0) {
                out[offset + i] = sound.sample(activeIndex, activeAccent)
                activeIndex++
                if (activeIndex >= sound.length) activeIndex = -1
            } else {
                out[offset + i] = 0f
            }
        }
        scheduler.advance(frameCount)
        return lastBeat
    }

    fun reset() {
        scheduler.reset()
        activeIndex = -1
    }
}

/** Tap tempo: the average of the last few gaps between taps. */
class TapTempo {
    /** A pause longer than this (seconds) starts a new measurement. */
    var resetAfter = 2.0
    var maxIntervals = 4
    private val taps = ArrayDeque<Double>()

    /**
     * [time] is in seconds from any fixed clock. Returns a BPM once there are
     * two taps, clamped to the metronome range.
     */
    fun tap(time: Double): Double? {
        val last = taps.lastOrNull()
        if (last != null && (time - last > resetAfter || time <= last)) taps.clear()
        taps.addLast(time)
        while (taps.size > maxIntervals + 1) taps.removeFirst()
        if (taps.size < 2) return null
        val average = (taps.last() - taps.first()) / (taps.size - 1)
        if (average <= 0) return null
        return MetronomeLimits.clampBpm(60 / average)
    }

    fun reset() = taps.clear()
}

// Unit tests for the pure DSP files. Run with: ./gradlew testDebugUnitTest
// The iOS app runs the same checks in ios/PocketStudioTests/DSPTests.swift.
package com.example.pocketstudio.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

// Section: Test signals

/** Small deterministic random generator, the same one the iOS tests use. */
class SeededRandom(private var state: ULong) {
    fun next(): Double {
        state = state * 6364136223846793005UL + 1442695040888963407UL
        return (state shr 11).toDouble() / (1UL shl 53).toDouble()
    }
}

private val phases = doubleArrayOf(0.0, 0.7, 1.9, 2.6, 4.1, 5.3)

/** A tone with harmonics. [partials] are amplitudes for harmonics 1, 2, 3... */
fun tone(
    freq: Double,
    sampleRate: Double,
    count: Int,
    partials: DoubleArray = doubleArrayOf(1.0, 0.5, 0.33, 0.25),
    level: Double = 0.5,
): FloatArray {
    val total = partials.sum()
    return FloatArray(count) { i ->
        val t = i / sampleRate
        var v = 0.0
        for (k in partials.indices) {
            if ((k + 1) * freq < sampleRate / 2) {
                v += partials[k] * sin(2 * PI * freq * (k + 1) * t + phases[k % phases.size])
            }
        }
        (level * v / total).toFloat()
    }
}

fun noise(count: Int, level: Double, seed: ULong): FloatArray {
    val rng = SeededRandom(seed)
    return FloatArray(count) { (level * (rng.next() * 2 - 1)).toFloat() }
}

fun sine(freq: Double, sampleRate: Double, seconds: Double, amplitude: Double = 1.0) =
    FloatArray((sampleRate * seconds).toInt()) { (amplitude * sin(2 * PI * freq * it / sampleRate)).toFloat() }

// Section: Pitch

class PitchTest {
    private val testFrequencies = doubleArrayOf(
        41.2034, 55.0, 73.42, 82.407, 110.0, 146.83, 196.0, 261.63, 329.63,
        440.0, 587.33, 783.99, 987.77, 1174.66, 1200.0,
    )

    @Test fun harmonicTonesWithinThreeCents() {
        for (sr in doubleArrayOf(44_100.0, 48_000.0)) {
            val detector = PitchDetector(sr)
            val n = PitchDetector.recommendedWindow(sr)
            for (f in testFrequencies) {
                val result = detector.detect(tone(f, sr, n))
                assertNotNull("no pitch for $f Hz at $sr", result)
                val error = NoteNaming.cents(f, result!!.frequency)
                assertTrue("$f Hz read as ${result.frequency} ($error cents) at $sr", abs(error) < 3)
            }
        }
    }

    @Test fun lowBassEIsE1() {
        val sr = 48_000.0
        val result = PitchDetector(sr).detect(tone(41.2034, sr, PitchDetector.recommendedWindow(sr)))!!
        val note = NoteNaming.reading(result.frequency)!!
        assertEquals("E", note.name)
        assertEquals(1, note.octave)
        assertTrue(abs(note.cents) < 3)
    }

    @Test fun weakFundamentalStillReadsTheFundamental() {
        val sr = 48_000.0
        val detector = PitchDetector(sr)
        for (f in doubleArrayOf(55.0, 82.407, 110.0, 220.0)) {
            val signal = tone(f, sr, PitchDetector.recommendedWindow(sr), doubleArrayOf(0.25, 1.0, 0.8, 0.5))
            val result = detector.detect(signal)!!
            assertTrue("$f read as ${result.frequency}", abs(NoteNaming.cents(f, result.frequency)) < 3)
        }
    }

    @Test fun toneWithLightNoiseStillWorks() {
        val sr = 44_100.0
        val n = PitchDetector.recommendedWindow(sr)
        val clean = tone(196.0, sr, n)
        val hiss = noise(n, 0.02, 7UL)
        val mixed = FloatArray(n) { clean[it] + hiss[it] }
        val result = PitchDetector(sr).detect(mixed)!!
        assertTrue(abs(NoteNaming.cents(196.0, result.frequency)) < 3)
    }

    @Test fun silenceGivesNoNote() {
        val detector = PitchDetector(48_000.0)
        assertNull(detector.detect(FloatArray(4096)))
        assertNull(detector.detect(tone(440.0, 48_000.0, 4096, level = 0.0005)))
    }

    @Test fun noiseGivesNoNote() {
        val detector = PitchDetector(48_000.0)
        for (seed in listOf(1UL, 2UL, 3UL, 42UL, 1234UL)) {
            assertNull("seed $seed", detector.detect(noise(4096, 0.5, seed)))
        }
    }
}

// Section: Note naming

class NoteNamingTest {
    @Test fun a440() {
        val r = NoteNaming.reading(440.0)!!
        assertEquals("A", r.name); assertEquals(4, r.octave); assertEquals(69, r.midiNote)
        assertEquals(0.0, r.cents, 1e-9)
    }

    @Test fun middleC() {
        val r = NoteNaming.reading(261.6256)!!
        assertEquals("C", r.name); assertEquals(4, r.octave)
    }

    @Test fun referencePitchMovesTheNote() {
        assertEquals(0.0, NoteNaming.reading(432.0, 432.0)!!.cents, 1e-9)
        assertEquals(-31.77, NoteNaming.reading(432.0, 440.0)!!.cents, 0.05)
    }

    @Test fun centsSign() {
        assertEquals(10.0, NoteNaming.reading(440 * 2.0.pow(10.0 / 1200))!!.cents, 1e-6)
    }
}

// Section: A-weighting

class AWeightingTest {
    /** IEC 61672-1:2013 Table 3, A-weighting in dB. */
    private val iecTable = listOf(31.5 to -39.4, 125.0 to -16.1, 1000.0 to 0.0, 4000.0 to 1.0, 8000.0 to -1.1)

    /** Runs a sine through the filter and measures the output level. */
    private fun measuredGainDb(f: Double, sampleRate: Double): Double {
        val filter = AWeightingFilter(sampleRate)
        val settle = sampleRate.toInt()
        val measure = sampleRate.toInt()
        var sumIn = 0.0
        var sumOut = 0.0
        for (i in 0 until settle + measure) {
            val x = sin(2 * PI * f * i / sampleRate)
            val y = filter.process(x)
            if (i >= settle) { sumIn += x * x; sumOut += y * y }
        }
        return 10 * log10(sumOut / sumIn)
    }

    @Test fun matchesIecTableWithinOneDb() {
        for (sr in doubleArrayOf(44_100.0, 48_000.0)) {
            for ((f, expected) in iecTable) {
                val measured = measuredGainDb(f, sr)
                assertEquals("$f Hz at $sr", expected, measured, 1.0)
                assertEquals(AWeightingFilter(sr).responseDb(f), measured, 0.05)
            }
        }
    }

    @Test fun idealCurveMatchesTable() {
        // The IEC table is rounded to 0.1 dB from slightly different constants.
        for ((f, expected) in iecTable) assertEquals(expected, AWeightingFilter.idealDb(f), 0.15)
    }

    @Test fun fullScaleSineReadsMinusThreeDbfs() {
        val meter = SoundLevelMeter(48_000.0).apply { calibrationOffset = 0.0 }
        assertEquals(-3.01, meter.process(sine(1000.0, 48_000.0, 2.0)), 0.1)
    }

    @Test fun calibrationOffsetAdds() {
        val meter = SoundLevelMeter(48_000.0).apply { calibrationOffset = 94.0 }
        assertEquals(94 - 23.01, meter.process(sine(1000.0, 48_000.0, 2.0, 0.1)), 0.1)
    }

    @Test fun fastRespondsQuickerThanSlow() {
        val burst = sine(1000.0, 48_000.0, 0.5, 0.5)
        val fast = SoundLevelMeter(48_000.0).apply { response = MeterResponse.FAST }.process(burst)
        val slow = SoundLevelMeter(48_000.0).apply { response = MeterResponse.SLOW }.process(burst)
        val steady = -9.03 + SoundLevelMeter.DEFAULT_CALIBRATION_OFFSET
        assertEquals(steady, fast, 0.1)
        assertTrue(steady - slow > 3)
    }

    @Test fun peakHoldKeepsTheLoudest() {
        val meter = SoundLevelMeter(48_000.0)
        val loud = sine(1000.0, 48_000.0, 1.0, 0.5)
        val quiet = FloatArray(loud.size) { loud[it] * 0.01f }
        val loudLevel = meter.process(loud)
        meter.process(quiet); meter.process(quiet)
        assertTrue(meter.currentDb < loudLevel - 20)
        assertEquals(loudLevel, meter.peakDb!!, 0.01)
        meter.resetPeak()
        assertNull(meter.peakDb)
    }
}

// Section: Metronome

class MetronomeTest {
    private fun expectedSample(n: Long, sr: Double, bpm: Double) = (n * 60.0 * sr / bpm).roundToLong()

    @Test fun clicksExactOverTenMinutes() {
        val cases = listOf(
            Triple(97.0, 44_100.0, 512), Triple(133.7, 48_000.0, 471), Triple(61.3, 44_100.0, 1024),
            Triple(299.9, 48_000.0, 256), Triple(30.0, 48_000.0, 4096), Triple(177.77, 44_100.0, 333),
        )
        for ((bpm, sr, block) in cases) {
            val s = ClickScheduler(sr, bpm, 7)
            val total = (sr * 600).toLong()
            val positions = mutableListOf<Long>()
            val accents = mutableListOf<Boolean>()
            var rendered = 0L
            while (rendered < total) {
                val start = s.samplePosition
                for (c in s.nextBlock(block)) { positions += start + c.offset; accents += c.accent }
                rendered += block
            }
            val expectedCount = floor((rendered - 1) * bpm / (60 * sr)).toInt() + 1
            assertEquals("count at $bpm", expectedCount, positions.size)
            for ((n, p) in positions.withIndex()) {
                assertEquals("beat $n at $bpm BPM, $sr Hz", expectedSample(n.toLong(), sr, bpm), p)
                assertEquals(n % 7 == 0, accents[n])
            }
        }
    }

    @Test fun rendererPutsEachClickOnItsSample() {
        val sr = 48_000.0
        val bpm = 137.3
        val renderer = MetronomeRenderer(sr, bpm, 4)
        val total = (sr * 60).toInt()
        val out = FloatArray(total)
        var pos = 0
        while (pos < total) {
            val n = minOf(479, total - pos)
            renderer.render(out, pos, n)
            pos += n
        }
        val expected = FloatArray(total)
        val sound = ClickSound(sr)
        var beat = 0L
        while (true) {
            val start = expectedSample(beat, sr, bpm).toInt()
            if (start >= total) break
            for (i in 0 until sound.length) if (start + i < total) expected[start + i] = sound.sample(i, beat % 4 == 0L)
            beat++
        }
        assertTrue(out.contentEquals(expected))
    }

    @Test fun tempoChangeStartsOnTheNextBeat() {
        val s = ClickScheduler(48_000.0, 120.0, 4)
        s.nextBlock(30_000) // beats at 0 and 24000
        s.setBpm(60.0)
        val clicks = s.nextBlock(100_000).map { 30_000L + it.offset }
        // Beat at 48000 was already due at 120 BPM, then 60 BPM spacing.
        assertEquals(listOf(48_000L, 96_000L), clicks)
    }

    @Test fun bpmIsClamped() {
        assertEquals(30.0, ClickScheduler(48_000.0, 10.0).bpm, 0.0)
        assertEquals(300.0, ClickScheduler(48_000.0, 999.0).bpm, 0.0)
    }
}

// Section: Tap tempo

class TapTempoTest {
    @Test fun steadyTapsGiveTheirTempo() {
        val t = TapTempo()
        assertNull(t.tap(10.0))
        val bpm = listOf(10.5, 11.0, 11.5).mapNotNull { t.tap(it) }.last()
        assertEquals(120.0, bpm, 1e-9)
    }

    @Test fun usesTheLastFewTapsOnly() {
        val t = TapTempo()
        listOf(0.0, 1.0, 2.0).forEach { t.tap(it) }
        var last: Double? = null
        for (k in 1..4) last = t.tap(2.0 + k * 0.4)
        assertEquals(150.0, last!!, 1e-9)
    }

    @Test fun longPauseStartsOver() {
        val t = TapTempo()
        t.tap(0.0); t.tap(0.5)
        assertNull(t.tap(5.0))
        assertEquals(240.0, t.tap(5.25)!!, 1e-9)
    }

    @Test fun jitterAverages() {
        val t = TapTempo()
        var last: Double? = null
        for (time in listOf(0.0, 0.49, 1.01, 1.50, 2.0)) last = t.tap(time)
        assertEquals(120.0, last!!, 0.5)
    }

    @Test fun resultIsClamped() {
        val t = TapTempo()
        t.tap(0.0)
        assertEquals(300.0, t.tap(0.1)!!, 0.0)
    }
}

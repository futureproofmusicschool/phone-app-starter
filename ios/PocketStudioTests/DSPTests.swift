// DSPTests.swift
// Unit tests for the pure DSP files. They run two ways:
// - `swift test` from the ios folder (see ../scripts/test-ios-dsp.sh)
// - the PocketStudioTests target in Xcode (Product > Test)
// The Android app runs the same checks in android/app/src/test.

// Darwin rather than Foundation: the maths functions are all we need, and
// it keeps the tests runnable with only the Command Line Tools installed.
import Darwin
import Testing
#if canImport(PocketStudioDSP)
@testable import PocketStudioDSP
#else
@testable import PocketStudio
#endif

// MARK: - Test signals

/// Small deterministic random generator so noise tests repeat exactly.
/// The Android tests use the same one.
struct SeededRandom {
    var state: UInt64
    init(seed: UInt64) { state = seed }
    mutating func next() -> Double {
        state = state &* 6364136223846793005 &+ 1442695040888963407
        return Double(state >> 11) / Double(1 << 53)
    }
}

/// A tone with harmonics. `partials` are amplitudes for harmonics 1, 2, 3...
func tone(_ freq: Double, sampleRate: Double, count: Int, partials: [Double] = [1, 0.5, 0.33, 0.25], level: Double = 0.5) -> [Float] {
    let phases: [Double] = [0, 0.7, 1.9, 2.6, 4.1, 5.3]
    let total = partials.reduce(0, +)
    return (0..<count).map { i in
        let t = Double(i) / sampleRate
        var v = 0.0
        for (k, a) in partials.enumerated() where Double(k + 1) * freq < sampleRate / 2 {
            v += a * sin(2 * .pi * freq * Double(k + 1) * t + phases[k % phases.count])
        }
        return Float(level * v / total)
    }
}

func noise(count: Int, level: Double, seed: UInt64) -> [Float] {
    var rng = SeededRandom(seed: seed)
    return (0..<count).map { _ in Float(level * (rng.next() * 2 - 1)) }
}

// MARK: - Pitch

@Suite struct PitchTests {
    static let testFrequencies: [Double] = [41.2034, 55, 73.42, 82.407, 110, 146.83, 196, 261.63, 329.63, 440, 587.33, 783.99, 987.77, 1174.66, 1200]

    @Test(arguments: [44_100.0, 48_000.0])
    func harmonicTonesWithinThreeCents(sampleRate: Double) throws {
        let detector = PitchDetector(sampleRate: sampleRate)
        let n = PitchDetector.recommendedWindow(sampleRate: sampleRate)
        for f in Self.testFrequencies {
            let result = try #require(detector.detect(tone(f, sampleRate: sampleRate, count: n)), "no pitch for \(f) Hz")
            let error = NoteNaming.cents(from: f, to: result.frequency)
            #expect(abs(error) < 3, "\(f) Hz read as \(result.frequency) Hz (\(error) cents) at \(sampleRate)")
        }
    }

    @Test func lowBassEIsE1() throws {
        let detector = PitchDetector(sampleRate: 48_000)
        let signal = tone(41.2034, sampleRate: 48_000, count: PitchDetector.recommendedWindow(sampleRate: 48_000))
        let result = try #require(detector.detect(signal))
        let note = try #require(NoteNaming.reading(frequency: result.frequency))
        #expect(note.name == "E")
        #expect(note.octave == 1)
        #expect(abs(note.cents) < 3)
    }

    @Test func weakFundamentalStillReadsTheFundamental() throws {
        let sr = 48_000.0
        let detector = PitchDetector(sampleRate: sr)
        for f in [55.0, 82.407, 110, 220] {
            let signal = tone(f, sampleRate: sr, count: PitchDetector.recommendedWindow(sampleRate: sr), partials: [0.25, 1, 0.8, 0.5])
            let result = try #require(detector.detect(signal))
            #expect(abs(NoteNaming.cents(from: f, to: result.frequency)) < 3, "\(f) read as \(result.frequency)")
        }
    }

    @Test func toneWithLightNoiseStillWorks() throws {
        let sr = 44_100.0
        let n = PitchDetector.recommendedWindow(sampleRate: sr)
        let clean = tone(196, sampleRate: sr, count: n)
        let hiss = noise(count: n, level: 0.02, seed: 7)
        let mixed = zip(clean, hiss).map { $0 + $1 }
        let result = try #require(PitchDetector(sampleRate: sr).detect(mixed))
        #expect(abs(NoteNaming.cents(from: 196, to: result.frequency)) < 3)
    }

    @Test func silenceGivesNoNote() {
        let detector = PitchDetector(sampleRate: 48_000)
        #expect(detector.detect([Float](repeating: 0, count: 4096)) == nil)
        // Very quiet tone, below the silence gate.
        #expect(detector.detect(tone(440, sampleRate: 48_000, count: 4096, level: 0.0005)) == nil)
    }

    @Test(arguments: [1 as UInt64, 2, 3, 42, 1234])
    func noiseGivesNoNote(seed: UInt64) {
        let detector = PitchDetector(sampleRate: 48_000)
        #expect(detector.detect(noise(count: 4096, level: 0.5, seed: seed)) == nil)
    }
}

// MARK: - Note naming

@Suite struct NoteNamingTests {
    @Test func a440() throws {
        let r = try #require(NoteNaming.reading(frequency: 440))
        #expect(r.name == "A" && r.octave == 4 && abs(r.cents) < 1e-9 && r.midiNote == 69)
    }

    @Test func middleC() throws {
        let r = try #require(NoteNaming.reading(frequency: 261.6256))
        #expect(r.name == "C" && r.octave == 4)
    }

    @Test func referencePitchMovesTheNote() throws {
        // 432 Hz is A4 exactly when the reference is 432.
        let r = try #require(NoteNaming.reading(frequency: 432, a4: 432))
        #expect(r.name == "A" && abs(r.cents) < 1e-9)
        // And about 31.8 cents flat against 440.
        let flat = try #require(NoteNaming.reading(frequency: 432, a4: 440))
        #expect(abs(flat.cents + 31.77) < 0.05)
    }

    @Test func centsSign() throws {
        let sharp = try #require(NoteNaming.reading(frequency: 440 * pow(2, 10.0 / 1200)))
        #expect(abs(sharp.cents - 10) < 1e-6)
    }
}

// MARK: - A-weighting

@Suite struct AWeightingTests {
    /// IEC 61672-1:2013 Table 3, A-weighting in dB.
    static let iecTable: [(Double, Double)] = [(31.5, -39.4), (125, -16.1), (1000, 0.0), (4000, 1.0), (8000, -1.1)]

    /// Runs a sine through the filter and measures the output level.
    func measuredGainDB(_ f: Double, sampleRate: Double) -> Double {
        var filter = AWeightingFilter(sampleRate: sampleRate)
        let settle = Int(sampleRate * 1.0)
        let measure = Int(sampleRate * 1.0)
        var sumIn = 0.0, sumOut = 0.0
        for i in 0..<(settle + measure) {
            let x = sin(2 * .pi * f * Double(i) / sampleRate)
            let y = filter.process(x)
            if i >= settle { sumIn += x * x; sumOut += y * y }
        }
        return 10 * log10(sumOut / sumIn)
    }

    @Test(arguments: [44_100.0, 48_000.0])
    func matchesIECTableWithinOneDB(sampleRate: Double) {
        for (f, expected) in Self.iecTable {
            let measured = measuredGainDB(f, sampleRate: sampleRate)
            #expect(abs(measured - expected) <= 1.0, "\(f) Hz: \(measured) dB, table \(expected) dB at \(sampleRate)")
            let fromCoefficients = AWeightingFilter(sampleRate: sampleRate).responseDB(atHz: f)
            #expect(abs(measured - fromCoefficients) < 0.05)
        }
    }

    @Test func idealCurveMatchesTable() {
        for (f, expected) in Self.iecTable {
            // The IEC table is rounded to 0.1 dB from slightly different constants.
            #expect(abs(AWeightingFilter.idealDB(atHz: f) - expected) < 0.15)
        }
    }

    @Test func fullScaleSineReadsMinusThreeDBFS() {
        var meter = SoundLevelMeter(sampleRate: 48_000)
        meter.calibrationOffset = 0
        let signal = (0..<48_000 * 2).map { Float(sin(2 * .pi * 1000 * Double($0) / 48_000)) }
        let level = meter.process(signal)
        #expect(abs(level - (-3.01)) < 0.1)
    }

    @Test func calibrationOffsetAdds() {
        var meter = SoundLevelMeter(sampleRate: 48_000)
        meter.calibrationOffset = 94
        let signal = (0..<48_000 * 2).map { Float(0.1 * sin(2 * .pi * 1000 * Double($0) / 48_000)) }
        // 0.1 amplitude sine is -23.01 dBFS.
        #expect(abs(meter.process(signal) - (94 - 23.01)) < 0.1)
    }

    @Test func fastRespondsQuickerThanSlow() {
        let sr = 48_000.0
        let burst = (0..<Int(sr * 0.5)).map { Float(0.5 * sin(2 * .pi * 1000 * Double($0) / sr)) }
        var fast = SoundLevelMeter(sampleRate: sr); fast.response = .fast
        var slow = SoundLevelMeter(sampleRate: sr); slow.response = .slow
        let f = fast.process(burst)
        let s = slow.process(burst)
        // Steady state would be -9.03 dB + offset.
        let steady = -9.03 + SoundLevelMeter.defaultCalibrationOffset
        // Fast: 4 time constants in, within 0.1 dB. Slow: still about 4 dB under.
        #expect(abs(f - steady) < 0.1)
        #expect(steady - s > 3)
    }

    @Test func peakHoldKeepsTheLoudest() {
        let sr = 48_000.0
        var meter = SoundLevelMeter(sampleRate: sr)
        let loud = (0..<Int(sr)).map { Float(0.5 * sin(2 * .pi * 1000 * Double($0) / sr)) }
        let quiet = loud.map { $0 * 0.01 }
        let loudLevel = meter.process(loud)
        meter.process(quiet)
        meter.process(quiet)
        #expect(meter.currentDB < loudLevel - 20)
        #expect(abs((meter.peakDB ?? 0) - loudLevel) < 0.01)
        meter.resetPeak()
        #expect(meter.peakDB == nil)
    }
}

// MARK: - Metronome

@Suite struct MetronomeTests {
    @Test(arguments: [(97.0, 44_100.0, 512), (133.7, 48_000.0, 471), (61.3, 44_100.0, 1024), (299.9, 48_000.0, 256), (30.0, 48_000.0, 4096), (177.77, 44_100.0, 333)])
    func clicksExactOverTenMinutes(bpm: Double, sampleRate: Double, blockSize: Int) {
        var scheduler = ClickScheduler(sampleRate: sampleRate, bpm: bpm, beatsPerBar: 7)
        let total = Int64(sampleRate * 600)
        var positions: [Int64] = []
        var accents: [Bool] = []
        var rendered: Int64 = 0
        while rendered < total {
            let start = scheduler.samplePosition
            for c in scheduler.nextBlock(frameCount: blockSize) {
                positions.append(start + Int64(c.offset))
                accents.append(c.accent)
            }
            rendered += Int64(blockSize)
        }
        let expectedCount = Int(floor(Double(rendered - 1) * bpm / (60 * sampleRate))) + 1
        #expect(positions.count == expectedCount)
        var mismatches = 0
        for (n, p) in positions.enumerated() {
            if p != Int64((Double(n) * 60 * sampleRate / bpm).rounded()) { mismatches += 1 }
            if accents[n] != (n % 7 == 0) { mismatches += 1 }
        }
        #expect(mismatches == 0)
    }

    @Test func rendererPutsEachClickOnItsSample() {
        let sr = 48_000.0, bpm = 137.3
        var renderer = MetronomeRenderer(sampleRate: sr, bpm: bpm, beatsPerBar: 4)
        let total = Int(sr * 60)
        var out = [Float](repeating: 0, count: total)
        var pos = 0
        out.withUnsafeMutableBufferPointer { buf in
            while pos < total {
                let n = min(479, total - pos)
                renderer.render(into: buf.baseAddress! + pos, frameCount: n)
                pos += n
            }
        }
        var expected = [Float](repeating: 0, count: total)
        let sound = ClickSound(sampleRate: sr)
        var beat = 0
        while true {
            let start = Int((Double(beat) * 60 * sr / bpm).rounded())
            if start >= total { break }
            for i in 0..<sound.length where start + i < total {
                expected[start + i] = sound.sample(i, accent: beat % 4 == 0)
            }
            beat += 1
        }
        #expect(out == expected)
    }

    @Test func tempoChangeStartsOnTheNextBeat() {
        let sr = 48_000.0
        var s = ClickScheduler(sampleRate: sr, bpm: 120, beatsPerBar: 4)
        _ = s.nextBlock(frameCount: 30_000) // beats at 0 and 24000
        s.setBPM(60)
        let clicks = s.nextBlock(frameCount: 100_000)
        // Beat at 48000 was already due at 120 BPM, then 60 BPM spacing.
        #expect(clicks.map { 30_000 + Int64($0.offset) } == [48_000, 96_000])
    }

    @Test func bpmIsClamped() {
        #expect(ClickScheduler(sampleRate: 48_000, bpm: 10).bpm == 30)
        #expect(ClickScheduler(sampleRate: 48_000, bpm: 999).bpm == 300)
    }
}

// MARK: - Tap tempo

@Suite struct TapTempoTests {
    @Test func steadyTapsGiveTheirTempo() {
        var t = TapTempo()
        #expect(t.tap(at: 10.0) == nil)
        let bpm = [10.5, 11.0, 11.5].compactMap { t.tap(at: $0) }.last
        #expect(abs((bpm ?? 0) - 120) < 1e-9)
    }

    @Test func usesTheLastFewTapsOnly() {
        var t = TapTempo()
        for time in [0.0, 1.0, 2.0] { _ = t.tap(at: time) } // 60 BPM
        var last: Double?
        for k in 1...4 { last = t.tap(at: 2.0 + Double(k) * 0.4) } // 150 BPM
        #expect(abs((last ?? 0) - 150) < 1e-9)
    }

    @Test func longPauseStartsOver() {
        var t = TapTempo()
        _ = t.tap(at: 0); _ = t.tap(at: 0.5)
        #expect(t.tap(at: 5) == nil)
        #expect(abs((t.tap(at: 5.25) ?? 0) - 240) < 1e-9)
    }

    @Test func jitterAverages() {
        var t = TapTempo()
        var last: Double?
        for time in [0.0, 0.49, 1.01, 1.50, 2.0] { last = t.tap(at: time) }
        #expect(abs((last ?? 0) - 120) < 0.5)
    }

    @Test func resultIsClamped() {
        var t = TapTempo()
        _ = t.tap(at: 0)
        #expect(t.tap(at: 0.1) == 300)
    }
}

// MARK: - Audio routing decisions

@Suite struct AudioRoutingPolicyTests {
    func tunerReady() -> AudioRoutingPolicy {
        var p = AudioRoutingPolicy()
        p.micAllowed = true
        p.micWanted = .tuner
        return p
    }

    @Test func micOnlyWhenAllowedWantedAndInFront() {
        var p = tunerReady()
        #expect(p.micToRun == .tuner)
        #expect(p.session(current: .off) == .measurement)
        p.inForeground = false
        #expect(p.micToRun == nil)
        p.appBecameActive()
        p.micAllowed = false
        #expect(p.micToRun == nil)
    }

    @Test func interruptionLeavesSessionAlone() {
        var p = tunerReady()
        p.interruptionBegan(appWasSuspended: false)
        #expect(p.micToRun == nil)
        #expect(p.session(current: .measurement) == nil)
        p.interruptionEnded()
        #expect(p.session(current: .off) == .measurement)
    }

    @Test func stuckInterruptionClearedByStart() {
        // The "ended" notice never arrives.
        var p = AudioRoutingPolicy()
        p.interruptionBegan(appWasSuspended: false)
        #expect(p.session(current: .off) == nil)
        p.userPressedStart()
        p.metronomePlaying = true
        #expect(!p.interrupted)
        #expect(p.session(current: .off) == .playback)
    }

    @Test func stuckInterruptionClearedWhenAppComesBack() {
        var p = tunerReady()
        p.interruptionBegan(appWasSuspended: false)
        p.inForeground = false
        p.appBecameActive()
        #expect(!p.interrupted)
        #expect(p.micToRun == .tuner)
    }

    @Test func suspendedNoticeIsNotAnInterruption() {
        var p = tunerReady()
        p.interruptionBegan(appWasSuspended: true)
        #expect(!p.interrupted)
        #expect(p.micToRun == .tuner)
    }

    @Test func metronomeKeepsTheMicSessionAfterLeavingTheTuner() {
        var p = tunerReady()
        p.metronomePlaying = true
        #expect(p.session(current: .playback) == .measurement)
        p.micWanted = nil
        // Staying put avoids an engine rebuild that would restart the bar.
        #expect(p.session(current: .measurement) == .measurement)
        #expect(p.micToRun == nil)
        p.metronomePlaying = false
        #expect(p.session(current: .measurement) == .off)
    }

    @Test func metronomeAloneUsesPlayback() {
        var p = AudioRoutingPolicy()
        p.metronomePlaying = true
        #expect(p.session(current: .off) == .playback)
        p.inForeground = false
        #expect(p.session(current: .playback) == .playback)
    }
}

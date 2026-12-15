// MetronomeMath.swift
// Pure maths for the metronome. No audio APIs, no timers.
//
// The audio engine asks for one block of samples at a time. ClickScheduler
// says exactly which sample in that block each click starts on. Click N
// sits at round(N * 60 * sampleRate / bpm) samples after the start, worked
// out from N every time, so rounding never piles up into drift.

import Foundation

public enum MetronomeLimits {
    public static let bpmRange: ClosedRange<Double> = 30...300
    public static let beatsPerBarRange: ClosedRange<Int> = 1...12

    public static func clampBPM(_ bpm: Double) -> Double {
        min(max(bpm, bpmRange.lowerBound), bpmRange.upperBound)
    }
}

public struct ScheduledClick: Equatable {
    /// Sample offset inside the current block.
    public let offset: Int
    /// True on the first beat of the bar.
    public let accent: Bool
    /// 0-based beat inside the bar.
    public let beatInBar: Int
}

public struct ClickScheduler {
    public let sampleRate: Double
    public private(set) var bpm: Double
    public var beatsPerBar: Int

    /// Samples rendered since start.
    public private(set) var samplePosition: Int64 = 0
    /// Where beat 0 of the current tempo segment sits.
    private var anchorSample: Int64 = 0
    /// Beats counted since the anchor.
    private var beatsSinceAnchor: Int64 = 0
    /// Beat count since start, used for the bar position.
    private var totalBeats: Int64 = 0
    private var pendingBPM: Double?

    public init(sampleRate: Double, bpm: Double, beatsPerBar: Int = 4) {
        self.sampleRate = sampleRate
        self.bpm = MetronomeLimits.clampBPM(bpm)
        self.beatsPerBar = max(1, beatsPerBar)
    }

    /// Exact sample (from the anchor) of beat `n` at the current tempo.
    public func sampleOffset(ofBeat n: Int64) -> Int64 {
        Int64((Double(n) * 60 * sampleRate / bpm).rounded())
    }

    /// A tempo change takes effect from the next click: the click already
    /// counting down lands where it was due, and the gap after it uses the
    /// new tempo. Nothing jumps or doubles.
    public mutating func setBPM(_ newBPM: Double) {
        pendingBPM = MetronomeLimits.clampBPM(newBPM)
    }

    /// Start again from beat 1 at sample 0.
    public mutating func reset() {
        samplePosition = 0
        anchorSample = 0
        beatsSinceAnchor = 0
        totalBeats = 0
        if let p = pendingBPM { bpm = p; pendingBPM = nil }
    }

    /// Absolute sample where the next beat starts.
    public var nextBeatSample: Int64 {
        anchorSample + sampleOffset(ofBeat: beatsSinceAnchor)
    }

    /// Takes the next beat off the schedule and says whether it is accented.
    /// Does not allocate, so it is safe inside an audio callback.
    public mutating func consumeBeat() -> (accent: Bool, beatInBar: Int) {
        let bar = Int64(max(1, beatsPerBar))
        let beatInBar = Int(totalBeats % bar)
        if let p = pendingBPM {
            // Re-anchor on the beat being played now, so the gap to the
            // next beat is already the new tempo.
            anchorSample = nextBeatSample
            beatsSinceAnchor = 0
            bpm = p
            pendingBPM = nil
        }
        totalBeats += 1
        beatsSinceAnchor += 1
        return (beatInBar == 0 && beatsPerBar > 1, beatInBar)
    }

    /// Moves the playhead on by `frameCount` samples.
    public mutating func advance(frameCount: Int) {
        samplePosition += Int64(frameCount)
    }

    /// Clicks that start inside the next `frameCount` samples. Call once per
    /// block, in order. Handy for tests; the renderer uses the
    /// non-allocating calls above.
    public mutating func nextBlock(frameCount: Int) -> [ScheduledClick] {
        var clicks: [ScheduledClick] = []
        let blockEnd = samplePosition + Int64(frameCount)
        while nextBeatSample < blockEnd {
            let at = nextBeatSample
            let beat = consumeBeat()
            if at >= samplePosition {
                clicks.append(ScheduledClick(offset: Int(at - samplePosition),
                                             accent: beat.accent, beatInBar: beat.beatInBar))
            }
        }
        advance(frameCount: frameCount)
        return clicks
    }
}

/// Short synthesised click: a sine burst with a fast exponential decay.
/// Accented beats are higher and a little louder.
public struct ClickSound {
    public let sampleRate: Double
    public let length: Int
    private let normal: [Float]
    private let accent: [Float]

    public init(sampleRate: Double, durationSeconds: Double = 0.03) {
        self.sampleRate = sampleRate
        length = max(1, Int(sampleRate * durationSeconds))
        func burst(freq: Double, gain: Double) -> [Float] {
            (0..<max(1, Int(sampleRate * durationSeconds))).map { i in
                let t = Double(i) / sampleRate
                return Float(gain * sin(2 * .pi * freq * t) * exp(-t * 180))
            }
        }
        normal = burst(freq: 1000, gain: 0.6)
        accent = burst(freq: 1600, gain: 0.85)
    }

    public func sample(_ index: Int, accent isAccent: Bool) -> Float {
        guard index >= 0, index < length else { return 0 }
        return isAccent ? accent[index] : normal[index]
    }
}

/// Renders metronome audio block by block. Pure, so it can be tested,
/// and it never locks or allocates, so it is safe in a real-time callback.
public struct MetronomeRenderer {
    public var scheduler: ClickScheduler
    public let sound: ClickSound
    private var activeIndex: Int = -1
    private var activeAccent = false

    public init(sampleRate: Double, bpm: Double, beatsPerBar: Int) {
        scheduler = ClickScheduler(sampleRate: sampleRate, bpm: bpm, beatsPerBar: beatsPerBar)
        sound = ClickSound(sampleRate: sampleRate)
    }

    /// Fills `out` with `frameCount` samples. Returns the beat-in-bar of the
    /// last click that started in this block, or -1 if none did.
    @discardableResult
    public mutating func render(into out: UnsafeMutablePointer<Float>, frameCount: Int) -> Int {
        var lastBeat = -1
        let start = scheduler.samplePosition
        for i in 0..<frameCount {
            let now = start + Int64(i)
            while scheduler.nextBeatSample <= now {
                let onTime = scheduler.nextBeatSample == now
                let beat = scheduler.consumeBeat()
                if onTime {
                    activeIndex = 0
                    activeAccent = beat.accent
                    lastBeat = beat.beatInBar
                }
            }
            if activeIndex >= 0 {
                out[i] = sound.sample(activeIndex, accent: activeAccent)
                activeIndex += 1
                if activeIndex >= sound.length { activeIndex = -1 }
            } else {
                out[i] = 0
            }
        }
        scheduler.advance(frameCount: frameCount)
        return lastBeat
    }

    public mutating func reset() {
        scheduler.reset()
        activeIndex = -1
    }
}

/// Tap tempo: the average of the last few gaps between taps.
public struct TapTempo {
    /// A pause longer than this starts a new measurement.
    public var resetAfter: Double = 2.0
    public var maxIntervals: Int = 4
    private var taps: [Double] = []

    public init() {}

    /// `time` is in seconds from any fixed clock. Returns a BPM once there
    /// are two taps, clamped to the metronome range.
    public mutating func tap(at time: Double) -> Double? {
        if let last = taps.last, time - last > resetAfter || time <= last {
            taps.removeAll()
        }
        taps.append(time)
        if taps.count > maxIntervals + 1 { taps.removeFirst(taps.count - maxIntervals - 1) }
        guard taps.count >= 2 else { return nil }
        let average = (taps.last! - taps.first!) / Double(taps.count - 1)
        guard average > 0 else { return nil }
        return MetronomeLimits.clampBPM(60 / average)
    }

    public mutating func reset() { taps.removeAll() }
}

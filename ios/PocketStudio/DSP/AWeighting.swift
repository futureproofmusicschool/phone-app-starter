// AWeighting.swift
// Pure maths: an A-weighting filter and the level meter that uses it.
//
// The filter is the analog A-weighting curve from IEC 61672-1
// (poles at 20.6 Hz, 107.7 Hz, 737.9 Hz and 12194 Hz) turned into six
// first-order digital sections with the bilinear transform, then scaled
// to exactly 0 dB at 1 kHz. Everything runs in Double because the
// 20.6 Hz poles sit very close to the unit circle.
//
// Accuracy of this design against the analog curve: within 0.1 dB up to
// 4 kHz, about -0.5 dB at 8 kHz (48 kHz sample rate) and -0.7 dB at 8 kHz
// (44.1 kHz). The unit tests check every point against the IEC table.

import Foundation

/// One first-order section: y[n] = b0 x[n] + b1 x[n-1] - a1 y[n-1].
struct FirstOrderSection {
    var b0: Double, b1: Double, a1: Double
    var x1 = 0.0, y1 = 0.0

    /// Digital version of s / (s + w): a high-pass corner.
    static func highPass(cornerHz: Double, sampleRate: Double) -> FirstOrderSection {
        let w = 2 * Double.pi * cornerHz
        let c = 2 * sampleRate
        let norm = c + w
        return FirstOrderSection(b0: c / norm, b1: -c / norm, a1: (w - c) / norm)
    }

    /// Digital version of w / (s + w): a low-pass corner with unity DC gain.
    static func lowPass(cornerHz: Double, sampleRate: Double) -> FirstOrderSection {
        let w = 2 * Double.pi * cornerHz
        let c = 2 * sampleRate
        let norm = c + w
        return FirstOrderSection(b0: w / norm, b1: w / norm, a1: (w - c) / norm)
    }

    mutating func process(_ x: Double) -> Double {
        let y = b0 * x + b1 * x1 - a1 * y1
        x1 = x
        y1 = y
        return y
    }

    /// Complex gain at a frequency, as (real, imaginary).
    func response(atHz f: Double, sampleRate: Double) -> (Double, Double) {
        let w = 2 * Double.pi * f / sampleRate
        // z^-1 = cos w - i sin w
        let zr = cos(w), zi = -sin(w)
        let nr = b0 + b1 * zr, ni = b1 * zi
        let dr = 1 + a1 * zr, di = a1 * zi
        let mag = dr * dr + di * di
        return ((nr * dr + ni * di) / mag, (ni * dr - nr * di) / mag)
    }
}

public struct AWeightingFilter {
    public let sampleRate: Double
    private var sections: [FirstOrderSection]
    private var gain: Double = 1

    public init(sampleRate: Double) {
        self.sampleRate = sampleRate
        sections = [
            .highPass(cornerHz: 20.598997, sampleRate: sampleRate),
            .highPass(cornerHz: 20.598997, sampleRate: sampleRate),
            .highPass(cornerHz: 107.65265, sampleRate: sampleRate),
            .highPass(cornerHz: 737.86223, sampleRate: sampleRate),
            .lowPass(cornerHz: 12194.217, sampleRate: sampleRate),
            .lowPass(cornerHz: 12194.217, sampleRate: sampleRate),
        ]
        gain = 1
        gain = 1 / pow(10, responseDB(atHz: 1000) / 20)
    }

    /// Filter gain at a frequency in dB, from the filter coefficients
    /// (so it describes this digital filter, not the ideal curve).
    public func responseDB(atHz f: Double) -> Double {
        var re = gain, im = 0.0
        for s in sections {
            let (r, i) = s.response(atHz: f, sampleRate: sampleRate)
            (re, im) = (re * r - im * i, re * i + im * r)
        }
        return 10 * log10(re * re + im * im)
    }

    public mutating func process(_ x: Double) -> Double {
        var y = x * gain
        for i in sections.indices { y = sections[i].process(y) }
        return y
    }

    public mutating func reset() {
        for i in sections.indices {
            sections[i].x1 = 0
            sections[i].y1 = 0
        }
    }

    /// The ideal analog A-weighting curve from IEC 61672-1, in dB.
    public static func idealDB(atHz f: Double) -> Double {
        let f2 = f * f
        let num = pow(12194.0, 2) * f2 * f2
        let den = (f2 + pow(20.6, 2)) * ((f2 + pow(107.7, 2)) * (f2 + pow(737.9, 2))).squareRoot() * (f2 + pow(12194.0, 2))
        return 20 * log10(num / den) + 2.0
    }
}

public enum MeterResponse: String, CaseIterable, Sendable {
    /// 125 ms time constant.
    case fast
    /// 1 second time constant.
    case slow

    public var timeConstant: Double { self == .fast ? 0.125 : 1.0 }
}

/// A-weighted sound level with fast or slow response, peak hold and a
/// calibration offset. Feed it raw microphone samples (-1...1).
public struct SoundLevelMeter {
    public let sampleRate: Double
    public var response: MeterResponse = .fast
    /// Added to dBFS to get an approximate dB(A) reading. Phones differ, so
    /// the user can adjust this against a real meter.
    public var calibrationOffset: Double = SoundLevelMeter.defaultCalibrationOffset
    public static let defaultCalibrationOffset: Double = 100
    public static let floorDB: Double = -120

    private var filter: AWeightingFilter
    private var meanSquare: Double = 0
    public private(set) var peakDB: Double?

    public init(sampleRate: Double) {
        self.sampleRate = sampleRate
        filter = AWeightingFilter(sampleRate: sampleRate)
    }

    /// Process a block. Returns the current level in dB(A) after the block.
    @discardableResult
    public mutating func process(_ samples: [Float]) -> Double {
        let alpha = 1 - exp(-1 / (sampleRate * response.timeConstant))
        for s in samples {
            let y = filter.process(Double(s))
            meanSquare += alpha * (y * y - meanSquare)
        }
        let level = currentDB
        if level > (peakDB ?? -Double.infinity) { peakDB = level }
        return level
    }

    /// Current level: dBFS of the weighted, time-averaged signal plus the
    /// calibration offset. A full-scale 1 kHz sine is about -3 dBFS.
    public var currentDB: Double {
        let dbfs = meanSquare > 0 ? 10 * log10(meanSquare) : SoundLevelMeter.floorDB
        return max(SoundLevelMeter.floorDB, dbfs) + calibrationOffset
    }

    public mutating func resetPeak() { peakDB = nil }

    public mutating func reset() {
        filter.reset()
        meanSquare = 0
        peakDB = nil
    }
}

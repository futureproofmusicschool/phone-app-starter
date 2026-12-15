// PitchDetector.swift
// Pure maths, no Apple audio APIs. Unit tested in PocketStudioTests.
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

import Foundation
#if canImport(Accelerate)
import Accelerate
#endif

public struct PitchResult: Equatable {
    /// Detected fundamental in hertz.
    public let frequency: Double
    /// 0 to 1. Higher means a cleaner, more periodic signal.
    public let clarity: Double
}

public struct PitchDetector {
    public let sampleRate: Double
    public let minFrequency: Double
    public let maxFrequency: Double
    /// YIN threshold on the normalised difference. Lower is stricter.
    public var threshold: Double = 0.15
    /// Signals quieter than this RMS (in dBFS) are treated as silence.
    public var silenceThresholdDB: Double = -60

    private let minLag: Int
    private let maxLag: Int

    public init(sampleRate: Double, minFrequency: Double = 38, maxFrequency: Double = 1300) {
        self.sampleRate = sampleRate
        self.minFrequency = minFrequency
        self.maxFrequency = maxFrequency
        self.minLag = max(2, Int(floor(sampleRate / maxFrequency)))
        self.maxLag = Int(ceil(sampleRate / minFrequency))
    }

    /// How many samples `detect` wants. Pass at least this many.
    public static func recommendedWindow(sampleRate: Double) -> Int {
        sampleRate > 50_000 ? 8192 : 4096
    }

    /// Returns nil for silence, noise, or anything without a clear pitch.
    public func detect(_ samples: [Float]) -> PitchResult? {
        let n = samples.count
        // Lags run up to maxLag + 1, so the compared window ends there.
        let window = n - maxLag - 1
        guard window >= maxLag / 2 else { return nil }

        // Silence gate.
        var energy = 0.0
        for s in samples { energy += Double(s) * Double(s) }
        let rms = (energy / Double(n)).squareRoot()
        guard rms > 0, 20 * log10(rms) > silenceThresholdDB else { return nil }

        // Step 1: difference function.
        // d(tau) = sum (x[j] - x[j+tau])^2
        //        = energy of x[0..<W] + energy of x[tau..<tau+W] - 2 * correlation
        // The correlation uses Apple's Accelerate library, which is fast even
        // in Debug builds (the plain loop takes about 300 ms per call there).
        let x = samples.map { Double($0) }
        var diff = [Double](repeating: 0, count: maxLag + 2)
        var energyStart = 0.0
        for j in 0..<window { energyStart += x[j] * x[j] }
        var energyShifted = energyStart
        x.withUnsafeBufferPointer { xp in
            let base = xp.baseAddress!
            for tau in 1...(maxLag + 1) {
                // Slide the shifted window on by one sample.
                energyShifted += x[tau + window - 1] * x[tau + window - 1] - x[tau - 1] * x[tau - 1]
                let corr = dotProduct(base, base + tau, count: window)
                diff[tau] = max(0, energyStart + energyShifted - 2 * corr)
            }
        }

        // Step 2: cumulative mean normalised difference.
        var cmnd = [Double](repeating: 1, count: maxLag + 2)
        var running = 0.0
        for tau in 1...(maxLag + 1) {
            running += diff[tau]
            cmnd[tau] = running > 0 ? diff[tau] * Double(tau) / running : 1
        }

        // Step 3: first dip under the threshold, then its local minimum.
        var tauEstimate = -1
        var tau = minLag
        while tau <= maxLag {
            if cmnd[tau] < threshold {
                while tau + 1 <= maxLag, cmnd[tau + 1] < cmnd[tau] { tau += 1 }
                tauEstimate = tau
                break
            }
            tau += 1
        }
        guard tauEstimate > 0 else { return nil }

        // Step 4: parabolic interpolation on the raw difference function,
        // which is smoother around the minimum than the normalised one.
        let t = tauEstimate
        let y0 = diff[t - 1], y1 = diff[t], y2 = diff[t + 1]
        let denom = y0 - 2 * y1 + y2
        var refined = Double(t)
        if denom > 0 {
            let shift = 0.5 * (y0 - y2) / denom
            if abs(shift) < 1 { refined += shift }
        }

        let frequency = sampleRate / refined
        guard frequency >= minFrequency, frequency <= maxFrequency else { return nil }
        let clarity = max(0, min(1, 1 - cmnd[t]))
        return PitchResult(frequency: frequency, clarity: clarity)
    }

    private func dotProduct(_ a: UnsafePointer<Double>, _ b: UnsafePointer<Double>, count: Int) -> Double {
        #if canImport(Accelerate)
        var result = 0.0
        vDSP_dotprD(a, 1, b, 1, &result, vDSP_Length(count))
        return result
        #else
        var sum = 0.0
        for i in 0..<count { sum += a[i] * b[i] }
        return sum
        #endif
    }
}

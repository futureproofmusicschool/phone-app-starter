// MicEngine.swift
// Listens to the microphone for the tuner and the decibel meter.
//
// The microphone is only on while the Tuner or Meter tab is showing and
// the app is in front. The heavy maths (DSP/PitchDetector.swift and
// DSP/AWeighting.swift) runs off the main thread; results are sent to the
// screen about 15 to 20 times a second.

import AVFoundation
import Foundation
import Observation

@MainActor
@Observable
final class MicEngine {
    enum Mode { case tuner, meter }

    // Tuner output
    private(set) var pitch: PitchResult?
    private(set) var note: NoteReading?
    /// Reference pitch for A4, 430 to 450 Hz.
    var a4: Double = 440 {
        didSet {
            let r = NoteNaming.referenceRange
            let clamped = min(max(a4, r.lowerBound), r.upperBound)
            if clamped != a4 { a4 = clamped }
        }
    }

    // Meter output
    private(set) var levelDB: Double?
    private(set) var peakDB: Double?
    var response: MeterResponse = .fast {
        didSet { let r = response; analysis.async { [worker] in worker.meter?.response = r } }
    }
    var calibrationOffset: Double = SoundLevelMeter.defaultCalibrationOffset {
        didSet { let c = calibrationOffset; analysis.async { [worker] in worker.meter?.calibrationOffset = c } }
    }

    private(set) var isRunning = false
    private(set) var mode: Mode?
    private(set) var startFailed = false

    private var engine: AVAudioEngine?
    private var configObserver: NSObjectProtocol?
    @ObservationIgnored private let analysis = DispatchQueue(label: "mic.analysis", qos: .userInitiated)
    @ObservationIgnored private let worker = Worker()

    /// Lives on the analysis queue only.
    final class Worker: @unchecked Sendable {
        var mode: Mode = .tuner
        var detector: PitchDetector?
        var window = 4096
        var ring: [Float] = []
        var sinceLastAnalysis = 0
        var meter: SoundLevelMeter?
        var sinceLastMeterUpdate = 0
        var sampleRate = 48_000.0
    }

    func start(_ mode: Mode) {
        if isRunning, self.mode == mode { return }
        stop()
        self.mode = mode
        let engine = AVAudioEngine()
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0 else {
            startFailed = true
            return
        }
        let sampleRate = format.sampleRate
        let response = self.response, offset = self.calibrationOffset
        let worker = self.worker
        analysis.sync {
            worker.mode = mode
            worker.sampleRate = sampleRate
            worker.detector = PitchDetector(sampleRate: sampleRate)
            worker.window = PitchDetector.recommendedWindow(sampleRate: sampleRate)
            worker.ring = []
            worker.sinceLastAnalysis = 0
            var meter = SoundLevelMeter(sampleRate: sampleRate)
            meter.response = response
            meter.calibrationOffset = offset
            worker.meter = meter
            worker.sinceLastMeterUpdate = 0
        }

        input.installTap(onBus: 0, bufferSize: 1024, format: format, block: Self.makeTapBlock(analysis: analysis, owner: self))
        engine.prepare()
        do {
            try engine.start()
        } catch {
            print("Microphone could not start: \(error)")
            input.removeTap(onBus: 0)
            startFailed = true
            return
        }
        startFailed = false
        self.engine = engine
        isRunning = true
        configObserver = NotificationCenter.default.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self, let mode = self.mode, self.isRunning else { return }
                self.stop()
                self.start(mode)
            }
        }
    }

    func stop() {
        if let configObserver { NotificationCenter.default.removeObserver(configObserver) }
        configObserver = nil
        engine?.inputNode.removeTap(onBus: 0)
        engine?.stop()
        engine = nil
        isRunning = false
        pitch = nil
        note = nil
        levelDB = nil
    }

    func resetPeak() {
        peakDB = nil
        analysis.async { [worker] in worker.meter?.resetPeak() }
    }

    // MARK: Analysis queue

    /// Built outside the main actor on purpose: the tap runs on an audio
    /// thread, and a block created inside main-actor code could be treated
    /// as main-actor-only.
    nonisolated private static func makeTapBlock(analysis: DispatchQueue, owner: MicEngine) -> AVAudioNodeTapBlock {
        { [weak owner] buffer, _ in
            guard let channel = buffer.floatChannelData?[0] else { return }
            let samples = Array(UnsafeBufferPointer(start: channel, count: Int(buffer.frameLength)))
            analysis.async { owner?.consume(samples) }
        }
    }

    nonisolated private func consume(_ samples: [Float]) {
        let w = worker
        switch w.mode {
        case .tuner:
            w.ring.append(contentsOf: samples)
            if w.ring.count > w.window { w.ring.removeFirst(w.ring.count - w.window) }
            w.sinceLastAnalysis += samples.count
            // Look for a pitch about every 50 ms.
            guard w.ring.count == w.window, w.sinceLastAnalysis >= Int(w.sampleRate * 0.05) else { return }
            w.sinceLastAnalysis = 0
            let result = w.detector?.detect(w.ring)
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.pitch = result
                self.note = result.flatMap { NoteNaming.reading(frequency: $0.frequency, a4: self.a4) }
            }
        case .meter:
            guard var meter = w.meter else { return }
            let level = meter.process(samples)
            let peak = meter.peakDB
            w.meter = meter
            w.sinceLastMeterUpdate += samples.count
            guard w.sinceLastMeterUpdate >= Int(w.sampleRate / 15) else { return }
            w.sinceLastMeterUpdate = 0
            Task { @MainActor [weak self] in
                self?.levelDB = level
                self?.peakDB = peak
            }
        }
    }
}

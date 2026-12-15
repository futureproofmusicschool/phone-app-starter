// MetronomeEngine.swift
// Plays the metronome through AVAudioEngine.
//
// Timing: clicks are written straight into the audio stream, sample by
// sample, by MetronomeRenderer (DSP/MetronomeMath.swift). There are no UI
// timers, so the beat stays steady even if the screen is busy or locked.
//
// Threads: the render block runs on the real-time audio thread. It only
// talks to the main thread through `Mailbox`, using a try-lock so the
// audio thread never waits.

import AVFoundation
import Foundation
import Observation
import os

@MainActor
@Observable
final class MetronomeEngine {
    var bpm: Double = 120 {
        didSet {
            let clamped = MetronomeLimits.clampBPM(bpm)
            if clamped != bpm { bpm = clamped; return }
            mailbox.withLock { $0.pendingBPM = clamped }
        }
    }
    var beatsPerBar: Int = 4 {
        didSet {
            let r = MetronomeLimits.beatsPerBarRange
            let clamped = min(max(beatsPerBar, r.lowerBound), r.upperBound)
            if clamped != beatsPerBar { beatsPerBar = clamped; return }
            mailbox.withLock { $0.pendingBeatsPerBar = clamped }
        }
    }
    private(set) var isPlaying = false

    /// Called when playing starts or stops, so the audio session can follow.
    var onPlayingChanged: ((Bool) -> Void)?

    private var tapTempo = TapTempo()
    private var engine: AVAudioEngine?
    private var configObserver: NSObjectProtocol?

    /// Shared with the audio thread.
    struct Shared {
        var pendingBPM: Double?
        var pendingBeatsPerBar: Int?
        var beatInBar: Int = -1
        var beatCount: Int = 0
    }
    @ObservationIgnored private let mailbox = OSAllocatedUnfairLock(initialState: Shared())

    func toggle() { isPlaying ? stop() : start() }

    func start() {
        guard !isPlaying else { return }
        isPlaying = true
        onPlayingChanged?(true)
        startEngine()
    }

    func stop() {
        guard isPlaying else { return }
        isPlaying = false
        stopEngine()
        mailbox.withLock { $0.beatInBar = -1 }
        onPlayingChanged?(false)
    }

    /// Register a tap. Changes the tempo once there are two taps close together.
    func tap(at time: TimeInterval = ProcessInfo.processInfo.systemUptime) {
        if let newBPM = tapTempo.tap(at: time) { bpm = newBPM.rounded() }
    }

    /// The beat that last sounded (0 is the first beat of the bar), or -1.
    /// Read by the screen to light up the beat dots.
    func currentBeat() -> (beatInBar: Int, count: Int) {
        mailbox.withLock { ($0.beatInBar, $0.beatCount) }
    }

    // MARK: Engine

    private func startEngine() {
        let engine = AVAudioEngine()
        let outputFormat = engine.outputNode.outputFormat(forBus: 0)
        let sampleRate = outputFormat.sampleRate > 0 ? outputFormat.sampleRate : 48_000
        guard let format = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1) else { return }

        let renderer = MetronomeRenderer(sampleRate: sampleRate, bpm: bpm, beatsPerBar: beatsPerBar)
        let mailbox = self.mailbox
        mailbox.withLock { $0.pendingBPM = nil; $0.pendingBeatsPerBar = nil; $0.beatInBar = -1 }

        let source = AVAudioSourceNode(format: format, renderBlock: Self.makeRenderBlock(renderer: renderer, mailbox: mailbox))

        engine.attach(source)
        engine.connect(source, to: engine.mainMixerNode, format: format)
        engine.mainMixerNode.outputVolume = 1
        engine.prepare()
        do {
            try engine.start()
        } catch {
            print("Metronome could not start: \(error)")
            isPlaying = false
            onPlayingChanged?(false)
            return
        }
        self.engine = engine

        // If the output device or session category changes, the engine
        // stops itself. Rebuild it at the new sample rate and carry on.
        configObserver = NotificationCenter.default.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self, self.isPlaying else { return }
                self.stopEngine()
                self.startEngine()
            }
        }
    }

    private func stopEngine() {
        if let configObserver { NotificationCenter.default.removeObserver(configObserver) }
        configObserver = nil
        engine?.stop()
        engine = nil
    }

    /// Built outside the main actor on purpose: it runs on the real-time
    /// audio thread, so it must never be treated as main-actor code.
    nonisolated private static func makeRenderBlock(renderer: MetronomeRenderer, mailbox: OSAllocatedUnfairLock<Shared>) -> AVAudioSourceNodeRenderBlock {
        // Owned by the audio thread alone from here on.
        final class Box: @unchecked Sendable {
            var renderer: MetronomeRenderer
            init(_ r: MetronomeRenderer) { renderer = r }
        }
        let box = Box(renderer)
        return { _, _, frameCount, audioBufferList -> OSStatus in
            // Real-time thread: no waiting, no allocation.
            _ = mailbox.withLockIfAvailable { shared in
                if let b = shared.pendingBPM { box.renderer.scheduler.setBPM(b); shared.pendingBPM = nil }
                if let n = shared.pendingBeatsPerBar { box.renderer.scheduler.beatsPerBar = n; shared.pendingBeatsPerBar = nil }
            }
            let buffers = UnsafeMutableAudioBufferListPointer(audioBufferList)
            guard let first = buffers.first?.mData?.assumingMemoryBound(to: Float.self) else { return noErr }
            let lastBeat = box.renderer.render(into: first, frameCount: Int(frameCount))
            // Copy to any extra channels.
            if buffers.count > 1 {
                for i in 1..<buffers.count {
                    buffers[i].mData?.assumingMemoryBound(to: Float.self).update(from: first, count: Int(frameCount))
                }
            }
            if lastBeat >= 0 {
                _ = mailbox.withLockIfAvailable { shared in
                    shared.beatInBar = lastBeat
                    shared.beatCount &+= 1
                }
            }
            return noErr
        }
    }

    /// After an interruption the engine has already stopped; tidy up.
    func handleInterruptionBegan() -> Bool {
        let wasPlaying = isPlaying
        if isPlaying { stop() }
        return wasPlaying
    }
}

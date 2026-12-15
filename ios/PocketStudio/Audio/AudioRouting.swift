// AudioRouting.swift
// Decides when the microphone is on and which audio session the app uses.
//
// Rules:
// - The microphone is on only while the Tuner or Meter tab is showing,
//   the app is in front, and the person has allowed microphone access.
// - The metronome keeps playing in the background and with the screen
//   locked, until it is stopped, a call interrupts it, or headphones are
//   unplugged.

import Foundation
import Observation

@MainActor
@Observable
final class AudioRouting {
    enum MicPermission { case unknown, granted, denied }

    let metronome: MetronomeEngine
    let mic: MicEngine
    private(set) var micPermission: MicPermission = .unknown

    @ObservationIgnored private var micWanted: MicEngine.Mode?
    @ObservationIgnored private var appActive = true
    @ObservationIgnored private var resumeMetronomeAfterInterruption = false
    /// True between the start and end of a phone call or alarm. The system
    /// owns the audio then, so the session is left alone.
    @ObservationIgnored private var interrupted = false

    init() {
        let metronome = MetronomeEngine()
        let mic = MicEngine()
        self.metronome = metronome
        self.mic = mic
        metronome.onPlayingChanged = { [weak self] _ in self?.refresh() }
        #if os(iOS)
        let session = AudioSessionController.shared
        if session.microphoneDenied { micPermission = .denied }
        session.onInterruptionBegan.append { [weak self] in
            guard let self else { return }
            self.interrupted = true
            self.resumeMetronomeAfterInterruption = self.metronome.handleInterruptionBegan()
            self.mic.stop()
        }
        session.onInterruptionEnded.append { [weak self] shouldResume in
            guard let self else { return }
            self.interrupted = false
            if shouldResume, self.resumeMetronomeAfterInterruption { self.metronome.start() }
            self.resumeMetronomeAfterInterruption = false
            self.refresh()
        }
        session.onOutputDeviceLost.append { [weak self] in
            self?.metronome.stop()
        }
        session.onMediaServicesReset.append { [weak self] in
            guard let self else { return }
            if self.metronome.isPlaying {
                self.metronome.stop()
                self.metronome.start()
            }
            self.mic.stop()
            self.refresh()
        }
        #endif
    }

    /// Called by the Tuner and Meter screens when they appear (with their
    /// mode) and disappear (with nil).
    func setMicWanted(_ mode: MicEngine.Mode?) async {
        micWanted = mode
        if mode != nil, micPermission != .granted {
            #if os(iOS)
            micPermission = await AudioSessionController.shared.requestMicrophone() ? .granted : .denied
            #else
            micPermission = .granted
            #endif
        }
        refresh()
    }

    func setAppActive(_ active: Bool) {
        appActive = active
        refresh()
    }

    private func refresh() {
        if interrupted { return }
        let micMode: MicEngine.Mode? = (appActive && micPermission == .granted) ? micWanted : nil
        #if os(iOS)
        let session = AudioSessionController.shared
        if micMode != nil {
            if session.currentUse != .measurement { session.activate(for: .measurement) }
        } else if metronome.isPlaying {
            if session.currentUse != .playback { session.activate(for: .playback) }
        } else {
            mic.stop()
            if session.currentUse != nil { session.deactivate() }
            return
        }
        #endif
        if let micMode { mic.start(micMode) } else { mic.stop() }
    }
}

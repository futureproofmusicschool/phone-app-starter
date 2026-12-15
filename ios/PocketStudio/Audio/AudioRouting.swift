// AudioRouting.swift
// Decides when the microphone is on and which audio session the app uses.
//
// The decisions themselves live in DSP/AudioRoutingPolicy.swift, which is
// unit tested. This file passes events in and carries the decisions out.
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

    @ObservationIgnored private var policy = AudioRoutingPolicy()
    @ObservationIgnored private var resumeMetronomeAfterInterruption = false

    init() {
        let metronome = MetronomeEngine()
        let mic = MicEngine()
        self.metronome = metronome
        self.mic = mic
        metronome.onPlayingChanged = { [weak self] playing in
            guard let self else { return }
            // Pressing Start always wins, even if an interruption never
            // reported its end.
            if playing { self.policy.userPressedStart() }
            self.policy.metronomePlaying = playing
            self.refresh()
        }
        #if os(iOS)
        let session = AudioSessionController.shared
        if session.microphoneDenied { micPermission = .denied }
        session.onInterruptionBegan.append { [weak self] wasSuspended in
            guard let self, !wasSuspended else { return }
            self.policy.interruptionBegan(appWasSuspended: false)
            self.resumeMetronomeAfterInterruption = self.metronome.handleInterruptionBegan()
            self.mic.stop()
        }
        session.onInterruptionEnded.append { [weak self] shouldResume in
            guard let self else { return }
            self.policy.interruptionEnded()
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
    func setMicWanted(_ mode: MicUse?) async {
        policy.micWanted = mode
        if mode != nil, micPermission != .granted {
            #if os(iOS)
            micPermission = await AudioSessionController.shared.requestMicrophone() ? .granted : .denied
            #else
            micPermission = .granted
            #endif
        }
        policy.micAllowed = micPermission == .granted
        refresh()
    }

    /// Called when the app moves between foreground and background.
    /// Only the background counts as away; Control Center and the app
    /// switcher leave everything running.
    func setInBackground(_ background: Bool) {
        if background {
            policy.inForeground = false
        } else {
            policy.appBecameActive()
        }
        refresh()
    }

    private func refresh() {
        let micMode = policy.micToRun
        #if os(iOS)
        let session = AudioSessionController.shared
        guard let use = policy.session(current: session.currentUse) else { return }
        if use != session.currentUse {
            if use == .off {
                mic.stop()
                session.deactivate()
                return
            }
            session.activate(for: use)
        }
        #else
        if policy.interrupted { return }
        #endif
        if let micMode { mic.start(micMode) } else { mic.stop() }
    }
}

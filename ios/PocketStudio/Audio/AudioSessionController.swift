// AudioSessionController.swift
// Everything about the iPhone's shared audio session lives here, so the
// rest of the app can stay simple.
//
// What it handles:
// - Ringer switch: both categories used here (.playback and .playAndRecord)
//   keep sound on when the side switch is set to silent, which a
//   metronome needs.
// - Locked screen: the "audio" background mode in Info.plist plus the
//   .playback category keep the metronome running.
// - Interruptions (a phone call, an alarm, Siri): engines are told to stop,
//   and the metronome restarts afterwards if the system says it may.
// - Route changes: pulling out headphones stops the metronome, as Apple
//   asks apps to do, so it does not suddenly blast from the speaker.

import Foundation
#if os(iOS)
import AVFoundation

@MainActor
final class AudioSessionController {
    static let shared = AudioSessionController()

    /// Called when a phone call or alarm takes the audio away. The Bool is
    /// true when iOS says this is only a note that the app was suspended
    /// earlier, which is not a real interruption.
    var onInterruptionBegan: [(Bool) -> Void] = []
    /// Called when the interruption ends. The Bool says whether the
    /// system suggests resuming.
    var onInterruptionEnded: [(Bool) -> Void] = []
    /// Called when headphones or another output device goes away.
    var onOutputDeviceLost: [() -> Void] = []
    /// Called after the system resets its media services (rare).
    var onMediaServicesReset: [() -> Void] = []

    /// What the session is set up for right now.
    private(set) var currentUse: SessionUse = .off
    private var observers: [NSObjectProtocol] = []

    private init() {
        let center = NotificationCenter.default
        let session = AVAudioSession.sharedInstance()
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: session, queue: .main) { [weak self] note in
            let typeValue = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let optionsValue = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
            let reasonValue = note.userInfo?[AVAudioSessionInterruptionReasonKey] as? UInt
            MainActor.assumeIsolated {
                guard let self, let typeValue, let type = AVAudioSession.InterruptionType(rawValue: typeValue) else { return }
                switch type {
                case .began:
                    // The system has switched our session off. Forget the
                    // current use so the next activate() really turns it on.
                    let wasSuspended = reasonValue.flatMap { AVAudioSession.InterruptionReason(rawValue: $0) } == .appWasSuspended
                    if !wasSuspended { self.currentUse = .off }
                    self.onInterruptionBegan.forEach { $0(wasSuspended) }
                case .ended:
                    let resume = AVAudioSession.InterruptionOptions(rawValue: optionsValue).contains(.shouldResume)
                    self.onInterruptionEnded.forEach { $0(resume) }
                @unknown default:
                    break
                }
            }
        })
        observers.append(center.addObserver(forName: AVAudioSession.routeChangeNotification, object: session, queue: .main) { [weak self] note in
            let reasonValue = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            MainActor.assumeIsolated {
                guard let self, let reasonValue,
                      let reason = AVAudioSession.RouteChangeReason(rawValue: reasonValue) else { return }
                if reason == .oldDeviceUnavailable { self.onOutputDeviceLost.forEach { $0() } }
            }
        })
        observers.append(center.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification, object: session, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self else { return }
                let use = self.currentUse
                self.currentUse = .off
                if use != .off { self.activate(for: use) }
                self.onMediaServicesReset.forEach { $0() }
            }
        })
    }

    /// Sets the category for what the app is doing and turns the session on.
    @discardableResult
    func activate(for use: SessionUse) -> Bool {
        let session = AVAudioSession.sharedInstance()
        do {
            switch use {
            case .off:
                deactivate()
                return true
            case .playback:
                try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            case .measurement:
                // .measurement turns off the phone's automatic gain and noise
                // processing, which would otherwise fool the tuner and meter.
                try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .mixWithOthers, .allowBluetoothA2DP])
                if let builtIn = session.availableInputs?.first(where: { $0.portType == .builtInMic }) {
                    try? session.setPreferredInput(builtIn)
                }
            }
            try session.setActive(true)
            currentUse = use
            return true
        } catch {
            print("Audio session error: \(error)")
            return false
        }
    }

    /// Lets other apps' audio return to full volume when nothing is playing.
    func deactivate() {
        try? AVAudioSession.sharedInstance().setActive(false, options: [.notifyOthersOnDeactivation])
        currentUse = .off
    }

    /// Asks for microphone access the first time. Returns whether allowed.
    func requestMicrophone() async -> Bool {
        switch AVAudioApplication.shared.recordPermission {
        case .granted: return true
        case .denied: return false
        default: return await AVAudioApplication.requestRecordPermission()
        }
    }

    var microphoneDenied: Bool {
        AVAudioApplication.shared.recordPermission == .denied
    }
}
#endif

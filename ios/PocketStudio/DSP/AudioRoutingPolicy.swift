// AudioRoutingPolicy.swift
// Pure decision logic: which audio session the app should use and whether
// the microphone should be on. No Apple audio APIs here, so it is unit
// tested next to the maths. Audio/AudioRouting.swift feeds it events and
// carries out what it decides.

import Foundation

public enum MicUse: Equatable, Sendable {
    case tuner, meter
}

public enum SessionUse: Equatable, Sendable {
    /// Nothing playing or listening: the session is switched off.
    case off
    /// Metronome only.
    case playback
    /// Microphone on (the metronome may play too).
    case measurement
}

public struct AudioRoutingPolicy: Equatable, Sendable {
    /// Which mic tab is showing, if any.
    public var micWanted: MicUse?
    public var micAllowed = false
    /// False only when the app is in the background. Control Center, a
    /// notification banner or the app switcher make the app "inactive" for
    /// a moment; that does not count, so the metronome is not disturbed.
    public var inForeground = true
    public var metronomePlaying = false
    /// True between the start and end of a phone call or alarm. The end
    /// notice is not guaranteed, so the next Start press or the app coming
    /// back to the front also clears it.
    public private(set) var interrupted = false

    public init() {}

    // MARK: Events

    /// `appWasSuspended` is true when the system says the "interruption" is
    /// only the app having been suspended earlier. That is not a real
    /// interruption and is ignored.
    public mutating func interruptionBegan(appWasSuspended: Bool) {
        if !appWasSuspended { interrupted = true }
    }

    public mutating func interruptionEnded() { interrupted = false }

    public mutating func appBecameActive() {
        inForeground = true
        interrupted = false
    }

    public mutating func userPressedStart() { interrupted = false }

    // MARK: Decisions

    /// The microphone mode to run, or nil for microphone off.
    public var micToRun: MicUse? {
        guard !interrupted, inForeground, micAllowed else { return nil }
        return micWanted
    }

    /// The session to use, or nil to leave the session as it is (during an
    /// interruption the system owns the audio).
    ///
    /// While the metronome plays, a session that already allows the
    /// microphone is kept even after leaving the Tuner or Meter tab.
    /// Switching category makes iOS rebuild the audio engine, which would
    /// restart the bar. So the metronome is disturbed at most once, when the
    /// microphone is first needed.
    public func session(current: SessionUse) -> SessionUse? {
        if interrupted { return nil }
        if micToRun != nil { return .measurement }
        if metronomePlaying { return current == .measurement ? .measurement : .playback }
        return .off
    }
}

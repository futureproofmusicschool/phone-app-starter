// TunerView.swift
// The Tuner tab: note name, octave, cents needle and A4 reference.

import SwiftUI

struct TunerView: View {
    @Bindable var mic: MicEngine
    let permission: AudioRouting.MicPermission
    @ScaledMetric(relativeTo: .largeTitle) private var noteSize: CGFloat = 128

    /// Within this many cents counts as in tune.
    private let inTuneCents = 5.0

    var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                if permission == .denied {
                    MicDeniedNotice()
                } else if mic.startFailed {
                    MicStartFailedNotice()
                }
                noteDisplay
                CentsNeedle(cents: mic.note?.cents, inTune: inTuneCents)
                    .frame(height: 64)
                    .panel()
                referenceControl
            }
            .padding(Theme.padding)
        }
        .background(Theme.background)
    }

    private var color: Color {
        guard let cents = mic.note?.cents else { return Theme.textMuted }
        return abs(cents) <= inTuneCents ? Theme.good : Theme.text
    }

    private var noteDisplay: some View {
        VStack(spacing: 4) {
            SectionLabel(text: "Note")
            HStack(alignment: .lastTextBaseline, spacing: 4) {
                Text(mic.note?.name ?? "-")
                    .font(.system(size: noteSize, weight: .bold, design: .rounded))
                    .foregroundStyle(color)
                    .minimumScaleFactor(0.5)
                    .lineLimit(1)
                if let octave = mic.note?.octave {
                    Text("\(octave)")
                        .font(.system(size: noteSize * 0.4, weight: .semibold, design: .rounded))
                        .foregroundStyle(Theme.textMuted)
                }
            }
            Text(detailText)
                .font(.title3.monospacedDigit())
                .foregroundStyle(Theme.textMuted)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Tuner")
        .accessibilityValue(accessibilityText)
    }

    private var detailText: String {
        guard let note = mic.note, let pitch = mic.pitch else { return "Play a single note" }
        let cents = Int(note.cents.rounded())
        let sign = cents > 0 ? "+" : ""
        return String(format: "%.1f Hz   ", pitch.frequency) + "\(sign)\(cents) cents"
    }

    private var accessibilityText: String {
        guard let note = mic.note else { return "No note heard" }
        let cents = Int(note.cents.rounded())
        let where_ = abs(note.cents) <= inTuneCents ? "in tune" : (cents > 0 ? "\(cents) cents sharp" : "\(-cents) cents flat")
        return "\(note.name.replacingOccurrences(of: "#", with: " sharp")) \(note.octave), \(where_)"
    }

    private var referenceControl: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                SectionLabel(text: "A4 reference")
                Text("\(Int(mic.a4)) Hz")
                    .font(.largeTitle.weight(.bold).monospacedDigit())
                    .foregroundStyle(Theme.text)
            }
            Spacer()
            Stepper("A4 reference", value: $mic.a4, in: NoteNaming.referenceRange, step: 1)
                .labelsHidden()
                .accessibilityLabel("A4 reference pitch")
                .accessibilityValue("\(Int(mic.a4)) hertz")
        }
        .panel()
    }
}

/// A horizontal scale from -50 to +50 cents with a moving marker.
private struct CentsNeedle: View {
    let cents: Double?
    let inTune: Double

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let x = w / 2 + CGFloat((cents ?? 0) / 50) * (w / 2)
            ZStack(alignment: .leading) {
                Capsule().fill(Theme.surfaceRaised).frame(height: 8)
                    .frame(maxHeight: .infinity)
                // In-tune zone
                Rectangle().fill(Theme.good.opacity(0.35))
                    .frame(width: w * CGFloat(inTune / 50), height: geo.size.height)
                    .offset(x: w / 2 - w * CGFloat(inTune / 100))
                Rectangle().fill(Theme.textMuted).frame(width: 2, height: geo.size.height)
                    .offset(x: w / 2 - 1)
                if cents != nil {
                    RoundedRectangle(cornerRadius: 3)
                        .fill(abs(cents ?? 0) <= inTune ? Theme.good : Theme.accent)
                        .frame(width: 8, height: geo.size.height)
                        .offset(x: min(max(x - 4, 0), w - 8))
                        .animation(.easeOut(duration: 0.1), value: cents)
                }
            }
        }
        .accessibilityHidden(true)
    }
}

/// Shown when the microphone is allowed but could not be started, for
/// example because another app is using it.
struct MicStartFailedNotice: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Could not start the microphone")
                .font(.headline)
                .foregroundStyle(Theme.text)
            Text("Another app may be using it. Close other recording apps or end a call, then switch tabs and come back.")
                .font(.body)
                .foregroundStyle(Theme.textMuted)
        }
        .panel()
    }
}

/// Shown when the person has said no to the microphone.
struct MicDeniedNotice: View {
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Microphone is off")
                .font(.headline)
                .foregroundStyle(Theme.text)
            Text("The tuner and meter need the microphone. Turn it on in Settings, then come back.")
                .font(.body)
                .foregroundStyle(Theme.textMuted)
            #if os(iOS)
            Button("Open Settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
            }
            .buttonStyle(BigButtonStyle(fill: Theme.accent, foreground: .black))
            #endif
        }
        .panel()
    }
}

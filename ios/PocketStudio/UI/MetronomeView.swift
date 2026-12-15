// MetronomeView.swift
// The Metronome tab: tempo, tap tempo, beats per bar and start/stop.

import SwiftUI

struct MetronomeView: View {
    @Bindable var metronome: MetronomeEngine
    @ScaledMetric(relativeTo: .largeTitle) private var bpmSize: CGFloat = 112

    var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                tempoDisplay
                BeatDots(metronome: metronome)
                tempoControls
                barControls
                Button(metronome.isPlaying ? "Stop" : "Start") { metronome.toggle() }
                    .buttonStyle(BigButtonStyle(fill: metronome.isPlaying ? Theme.warn : Theme.accent, foreground: .black))
                    .accessibilityHint(metronome.isPlaying ? "Stops the clicks" : "Starts the clicks")
            }
            .padding(Theme.padding)
        }
        .background(Theme.background)
    }

    private var tempoDisplay: some View {
        VStack(spacing: 0) {
            SectionLabel(text: "Tempo")
            Text("\(Int(metronome.bpm))")
                .font(.system(size: bpmSize, weight: .bold, design: .rounded).monospacedDigit())
                .foregroundStyle(Theme.text)
                .minimumScaleFactor(0.5)
                .lineLimit(1)
            Text("BPM")
                .font(.title3.weight(.semibold))
                .foregroundStyle(Theme.textMuted)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Tempo")
        .accessibilityValue("\(Int(metronome.bpm)) beats per minute")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: metronome.bpm += 1
            case .decrement: metronome.bpm -= 1
            @unknown default: break
            }
        }
    }

    private var tempoControls: some View {
        VStack(spacing: 16) {
            HStack(spacing: 12) {
                stepButton("-5", change: -5)
                stepButton("-1", change: -1)
                stepButton("+1", change: 1)
                stepButton("+5", change: 5)
            }
            Slider(value: $metronome.bpm, in: MetronomeLimits.bpmRange, step: 1)
                .tint(Theme.accent)
                .accessibilityLabel("Tempo slider")
                .accessibilityValue("\(Int(metronome.bpm)) BPM")
            Button("Tap tempo") { metronome.tap() }
                .buttonStyle(BigButtonStyle())
                .frame(minHeight: 88)
                .accessibilityHint("Tap in time with the music, at least twice, to set the tempo")
        }
        .panel()
    }

    private func stepButton(_ title: String, change: Double) -> some View {
        Button(title) { metronome.bpm += change }
            .buttonStyle(BigButtonStyle())
            .accessibilityLabel(change > 0 ? "Faster by \(Int(change))" : "Slower by \(Int(-change))")
    }

    private var barControls: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                SectionLabel(text: "Beats per bar")
                Text("\(metronome.beatsPerBar)")
                    .font(.largeTitle.weight(.bold).monospacedDigit())
                    .foregroundStyle(Theme.text)
            }
            Spacer()
            Stepper("Beats per bar", value: $metronome.beatsPerBar, in: MetronomeLimits.beatsPerBarRange)
                .labelsHidden()
                .accessibilityLabel("Beats per bar")
                .accessibilityValue("\(metronome.beatsPerBar)")
        }
        .panel()
    }
}

/// One dot per beat. The first beat of the bar is the accent and is larger.
private struct BeatDots: View {
    let metronome: MetronomeEngine

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 60, paused: !metronome.isPlaying)) { _ in
            let beat = metronome.isPlaying ? metronome.currentBeat().beatInBar : -1
            HStack(spacing: 10) {
                ForEach(0..<metronome.beatsPerBar, id: \.self) { i in
                    Circle()
                        .fill(i == beat ? (i == 0 ? Theme.accent : Theme.text) : Theme.surfaceRaised)
                        .frame(width: i == 0 ? 26 : 18, height: i == 0 ? 26 : 18)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 32)
        }
        .accessibilityHidden(true)
    }
}

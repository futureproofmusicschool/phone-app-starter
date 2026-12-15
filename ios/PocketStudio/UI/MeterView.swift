// MeterView.swift
// The Meter tab: A-weighted level, fast or slow response, peak hold and
// a calibration offset, plus an honest note about phone microphones.

import SwiftUI

struct MeterView: View {
    @Bindable var mic: MicEngine
    let permission: AudioRouting.MicPermission
    @ScaledMetric(relativeTo: .largeTitle) private var levelSize: CGFloat = 112

    var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                if permission == .denied {
                    MicDeniedNotice()
                } else if mic.startFailed {
                    MicStartFailedNotice()
                }
                levelDisplay
                LevelBar(level: mic.levelDB, peak: mic.peakDB)
                    .frame(height: 28)
                    .panel()
                peakAndResponse
                calibration
                Text("Phone microphones are not measuring instruments. Readings are approximate and can be off by several decibels, especially for very loud or very low sounds. Do not use this app to make hearing safety decisions.")
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(Theme.padding)
        }
        .background(Theme.background)
    }

    private var levelDisplay: some View {
        VStack(spacing: 0) {
            SectionLabel(text: "Level")
            Text(mic.levelDB.map { String(format: "%.0f", $0) } ?? "-")
                .font(.system(size: levelSize, weight: .bold, design: .rounded).monospacedDigit())
                .foregroundStyle(Theme.text)
                .minimumScaleFactor(0.5)
                .lineLimit(1)
            Text("dB(A), approximate")
                .font(.title3.weight(.semibold))
                .foregroundStyle(Theme.textMuted)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Sound level")
        .accessibilityValue(mic.levelDB.map { "about \(Int($0.rounded())) decibels A" } ?? "No reading")
    }

    private var peakAndResponse: some View {
        VStack(spacing: 16) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    SectionLabel(text: "Peak hold")
                    Text(mic.peakDB.map { String(format: "%.0f dB", $0) } ?? "-")
                        .font(.largeTitle.weight(.bold).monospacedDigit())
                        .foregroundStyle(Theme.text)
                }
                .accessibilityElement(children: .combine)
                Spacer()
                Button("Reset") { mic.resetPeak() }
                    .buttonStyle(BigButtonStyle())
                    .frame(width: 120)
                    .accessibilityLabel("Reset peak hold")
            }
            Picker("Response", selection: $mic.response) {
                Text("Fast").tag(MeterResponse.fast)
                Text("Slow").tag(MeterResponse.slow)
            }
            .pickerStyle(.segmented)
            .frame(minHeight: 44)
            .accessibilityLabel("Meter response")
        }
        .panel()
    }

    private var calibration: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                SectionLabel(text: "Calibration")
                Text(String(format: "%+.1f dB", mic.calibrationOffset - SoundLevelMeter.defaultCalibrationOffset))
                    .font(.title.weight(.bold).monospacedDigit())
                    .foregroundStyle(Theme.text)
                Text("Match a real meter in the same spot")
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
            }
            Spacer()
            Stepper("Calibration", value: $mic.calibrationOffset,
                    in: (SoundLevelMeter.defaultCalibrationOffset - 30)...(SoundLevelMeter.defaultCalibrationOffset + 30),
                    step: 0.5)
                .labelsHidden()
                .accessibilityLabel("Calibration offset")
                .accessibilityValue(String(format: "%.1f decibels", mic.calibrationOffset - SoundLevelMeter.defaultCalibrationOffset))
        }
        .panel()
    }
}

/// Horizontal bar from 30 to 120 dB with a peak marker.
private struct LevelBar: View {
    let level: Double?
    let peak: Double?
    private let range = 30.0...120.0

    private func fraction(_ db: Double) -> CGFloat {
        CGFloat(min(max((db - range.lowerBound) / (range.upperBound - range.lowerBound), 0), 1))
    }

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            ZStack(alignment: .leading) {
                Capsule().fill(Theme.surfaceRaised)
                if let level {
                    Capsule()
                        .fill(level >= 85 ? Theme.warn : Theme.good)
                        .frame(width: max(8, w * fraction(level)))
                        .animation(.linear(duration: 0.07), value: level)
                }
                if let peak {
                    Rectangle().fill(Theme.text)
                        .frame(width: 3)
                        .offset(x: max(0, w * fraction(peak) - 3))
                }
            }
        }
        .accessibilityHidden(true)
    }
}

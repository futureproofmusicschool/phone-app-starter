// Theme.swift
// The look of the app in one place. Change colours and sizes here and
// every screen follows. The Android app uses the same values in
// android/app/src/main/java/com/example/pocketstudio/ui/Theme.kt.

import SwiftUI

enum Theme {
    // Colours (dark, high contrast)
    static let background = Color(red: 0.043, green: 0.043, blue: 0.059)   // #0B0B0F
    static let surface = Color(red: 0.094, green: 0.094, blue: 0.122)      // #18181F
    static let surfaceRaised = Color(red: 0.149, green: 0.149, blue: 0.188) // #262630
    static let text = Color.white
    static let textMuted = Color(red: 0.70, green: 0.70, blue: 0.76)       // #B3B3C2
    static let accent = Color(red: 1.0, green: 0.69, blue: 0.125)          // #FFB020 amber
    static let good = Color(red: 0.239, green: 0.863, blue: 0.592)         // #3DDC97 green
    static let warn = Color(red: 1.0, green: 0.353, blue: 0.373)           // #FF5A5F red

    // Shapes and spacing
    static let corner: CGFloat = 20
    static let padding: CGFloat = 20
    /// Smallest touch target. Apple asks for at least 44 points.
    static let minTouch: CGFloat = 56
}

extension View {
    /// A rounded panel used for groups of controls.
    func panel() -> some View {
        self
            .padding(Theme.padding)
            .frame(maxWidth: .infinity)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: Theme.corner, style: .continuous))
    }
}

/// Big round-cornered button with a large touch area.
struct BigButtonStyle: ButtonStyle {
    var fill: Color = Theme.surfaceRaised
    var foreground: Color = Theme.text

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.title3.weight(.semibold))
            .foregroundStyle(foreground)
            .frame(maxWidth: .infinity, minHeight: Theme.minTouch)
            .background(fill.opacity(configuration.isPressed ? 0.7 : 1),
                        in: RoundedRectangle(cornerRadius: Theme.corner, style: .continuous))
            .contentShape(Rectangle())
    }
}

/// Small header label above a value, in capitals.
struct SectionLabel: View {
    let text: String
    var body: some View {
        Text(text.uppercased())
            .font(.footnote.weight(.semibold))
            .tracking(1.5)
            .foregroundStyle(Theme.textMuted)
            .accessibilityHidden(true)
    }
}

// PocketStudioApp.swift
// App entry point and the three tabs.

import SwiftUI

@main
struct PocketStudioApp: App {
    @State private var audio = AudioRouting()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ContentView(audio: audio)
                .preferredColorScheme(.dark)
        }
        .onChange(of: scenePhase) { _, phase in
            // .inactive (Control Center, app switcher, an incoming call
            // banner) is ignored on purpose: nothing should stop for it.
            switch phase {
            case .background: audio.setInBackground(true)
            case .active: audio.setInBackground(false)
            default: break
            }
        }
    }
}

struct ContentView: View {
    let audio: AudioRouting
    @State private var tab: Tab = .metronome

    enum Tab: Hashable { case metronome, tuner, meter }

    var body: some View {
        TabView(selection: $tab) {
            MetronomeView(metronome: audio.metronome)
                .tabItem { Label("Metronome", systemImage: "metronome") }
                .tag(Tab.metronome)
            TunerView(mic: audio.mic, permission: audio.micPermission)
                .tabItem { Label("Tuner", systemImage: "tuningfork") }
                .tag(Tab.tuner)
            MeterView(mic: audio.mic, permission: audio.micPermission)
                .tabItem { Label("Meter", systemImage: "waveform") }
                .tag(Tab.meter)
        }
        .tint(Theme.accent)
        .task(id: tab) {
            switch tab {
            case .metronome: await audio.setMicWanted(nil)
            case .tuner: await audio.setMicWanted(.tuner)
            case .meter: await audio.setMicWanted(.meter)
            }
        }
    }
}

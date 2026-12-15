// NoteNaming.swift
// Pure maths: turns a frequency into a note name, octave and cents.

import Foundation

public struct NoteReading: Equatable {
    /// For example "E", "F#".
    public let name: String
    /// Scientific pitch octave. Middle C is C4, low bass E is E1.
    public let octave: Int
    /// How far from the nearest note, from -50 to +50 cents.
    public let cents: Double
    /// MIDI note number of the nearest note (A4 = 69).
    public let midiNote: Int
}

public enum NoteNaming {
    public static let names = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    public static let referenceRange: ClosedRange<Double> = 430...450

    /// `a4` is the reference pitch for A4, normally 440 Hz.
    public static func reading(frequency: Double, a4: Double = 440) -> NoteReading? {
        guard frequency > 0, a4 > 0 else { return nil }
        let midi = 69 + 12 * log2(frequency / a4)
        let nearest = Int(midi.rounded())
        let cents = (midi - Double(nearest)) * 100
        let index = ((nearest % 12) + 12) % 12
        let octave = Int(floor(Double(nearest) / 12)) - 1
        return NoteReading(name: names[index], octave: octave, cents: cents, midiNote: nearest)
    }

    /// Frequency of a MIDI note for a given A4 reference.
    public static func frequency(midiNote: Int, a4: Double = 440) -> Double {
        a4 * pow(2, Double(midiNote - 69) / 12)
    }

    /// Cents between two frequencies.
    public static func cents(from reference: Double, to frequency: Double) -> Double {
        1200 * log2(frequency / reference)
    }
}

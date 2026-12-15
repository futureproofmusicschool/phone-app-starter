// Pure maths: turns a frequency into a note name, octave and cents.
// Same as ios/PocketStudio/DSP/NoteNaming.swift.
package com.example.pocketstudio.dsp

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

data class NoteReading(
    /** For example "E", "F#". */
    val name: String,
    /** Scientific pitch octave. Middle C is C4, low bass E is E1. */
    val octave: Int,
    /** How far from the nearest note, from -50 to +50 cents. */
    val cents: Double,
    /** MIDI note number of the nearest note (A4 = 69). */
    val midiNote: Int,
)

object NoteNaming {
    val names = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val referenceRange = 430.0..450.0

    private fun log2(x: Double) = ln(x) / ln(2.0)

    /** [a4] is the reference pitch for A4, normally 440 Hz. */
    fun reading(frequency: Double, a4: Double = 440.0): NoteReading? {
        if (frequency <= 0 || a4 <= 0) return null
        val midi = 69 + 12 * log2(frequency / a4)
        val nearest = midi.roundToInt()
        val cents = (midi - nearest) * 100
        val index = ((nearest % 12) + 12) % 12
        val octave = floor(nearest / 12.0).toInt() - 1
        return NoteReading(names[index], octave, cents, nearest)
    }

    /** Frequency of a MIDI note for a given A4 reference. */
    fun frequency(midiNote: Int, a4: Double = 440.0): Double = a4 * 2.0.pow((midiNote - 69) / 12.0)

    /** Cents between two frequencies. */
    fun cents(from: Double, to: Double): Double = 1200 * log2(to / from)
}

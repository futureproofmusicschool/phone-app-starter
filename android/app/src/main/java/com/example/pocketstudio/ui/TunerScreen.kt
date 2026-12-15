// The Tuner tab: note name, octave, cents needle and A4 reference.
package com.example.pocketstudio.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketstudio.audio.MicEngine
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Within this many cents counts as in tune. */
private const val IN_TUNE_CENTS = 5.0

@Composable
fun TunerScreen(micStatus: MicStatus, onAskForMic: () -> Unit) {
    val note by MicEngine.note.collectAsStateWithLifecycle()
    val pitch by MicEngine.pitch.collectAsStateWithLifecycle()
    val a4 by MicEngine.a4.collectAsStateWithLifecycle()

    val cents = note?.cents
    val color = when {
        cents == null -> Palette.textMuted
        abs(cents) <= IN_TUNE_CENTS -> Palette.good
        else -> Palette.text
    }
    val detail = if (note != null && pitch != null) {
        val c = note!!.cents.roundToInt()
        String.format(Locale.US, "%.1f Hz   %s%d cents", pitch!!.frequency, if (c > 0) "+" else "", c)
    } else {
        "Play a single note"
    }
    val spoken = note?.let {
        val c = it.cents.roundToInt()
        val where = when {
            abs(it.cents) <= IN_TUNE_CENTS -> "in tune"
            c > 0 -> "$c cents sharp"
            else -> "${-c} cents flat"
        }
        "${it.name.replace("#", " sharp")} ${it.octave}, $where"
    } ?: "No note heard"

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(Dimens.padding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MicNotices(micStatus, onAskForMic)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {
                    contentDescription = "Tuner"
                    stateDescription = spoken
                },
        ) {
            SectionLabel("Note")
            Row(verticalAlignment = Alignment.Bottom) {
                Text(note?.name ?: "-", fontSize = bigNumberSize(128f), lineHeight = bigNumberSize(128f), fontWeight = FontWeight.Bold, color = color)
                note?.let {
                    Text(
                        "${it.octave}", fontSize = bigNumberSize(50f), fontWeight = FontWeight.SemiBold, color = Palette.textMuted,
                        modifier = Modifier.padding(bottom = 18.dp, start = 4.dp),
                    )
                }
            }
            Text(detail, fontSize = 20.sp, color = Palette.textMuted)
        }

        Panel { CentsNeedle(cents) }

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clearAndSetSemantics {
                            contentDescription = "A4 reference pitch"
                            stateDescription = "${a4.toInt()} hertz"
                        },
                ) {
                    SectionLabel("A4 reference")
                    Text("${a4.toInt()} Hz", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Palette.text)
                }
                Stepper(
                    onMinus = { MicEngine.setA4(a4 - 1) },
                    onPlus = { MicEngine.setA4(a4 + 1) },
                    minusLabel = "Lower A4 reference",
                    plusLabel = "Raise A4 reference",
                )
            }
        }
    }
}

/** A horizontal scale from -50 to +50 cents with a moving marker. */
@Composable
private fun CentsNeedle(cents: Double?) {
    val position by animateFloatAsState(((cents ?: 0.0) / 50.0).toFloat().coerceIn(-1f, 1f), label = "needle")
    val markerColor = if (cents != null && abs(cents) <= IN_TUNE_CENTS) Palette.good else Palette.accent
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clearAndSetSemantics { },
    ) {
        val w = size.width
        val h = size.height
        drawRoundRect(Palette.surfaceRaised, Offset(0f, h / 2 - 4.dp.toPx()), Size(w, 8.dp.toPx()), CornerRadius(4.dp.toPx()))
        val zone = w * (IN_TUNE_CENTS / 50.0).toFloat()
        drawRect(Palette.good.copy(alpha = 0.35f), Offset(w / 2 - zone / 2, 0f), Size(zone, h))
        drawRect(Palette.textMuted, Offset(w / 2 - 1.dp.toPx(), 0f), Size(2.dp.toPx(), h))
        if (cents != null) {
            val marker = 8.dp.toPx()
            val x = (w / 2 + position * w / 2 - marker / 2).coerceIn(0f, w - marker)
            drawRoundRect(markerColor, Offset(x, 0f), Size(marker, h), CornerRadius(3.dp.toPx()))
        }
    }
}

enum class MicStatus { ALLOWED, ASK, OPEN_SETTINGS }

/** Messages about the microphone, shown at the top of the Tuner and Meter. */
@Composable
fun MicNotices(status: MicStatus, onAskForMic: () -> Unit) {
    val startFailed by MicEngine.startFailed.collectAsStateWithLifecycle()
    when {
        status != MicStatus.ALLOWED -> Panel {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Microphone is off", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Palette.text)
                Text(
                    if (status == MicStatus.OPEN_SETTINGS) {
                        "The tuner and meter need the microphone. Open Settings, tap Permissions, then Microphone, and choose Allow."
                    } else {
                        "The tuner and meter need the microphone. Nothing is recorded or sent anywhere."
                    },
                    fontSize = 16.sp, color = Palette.textMuted,
                )
                BigButton(
                    if (status == MicStatus.OPEN_SETTINGS) "Open Settings" else "Allow microphone",
                    onAskForMic, fill = Palette.accent, textColor = Palette.background,
                )
            }
        }
        startFailed -> Panel {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Could not start the microphone", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Palette.text)
                Text(
                    "Another app may be using it. Close other recording apps or end a call, then switch tabs and come back.",
                    fontSize = 16.sp, color = Palette.textMuted,
                )
            }
        }
    }
}

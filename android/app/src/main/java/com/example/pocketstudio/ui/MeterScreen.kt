// The Meter tab: A-weighted level, fast or slow response, peak hold and a
// calibration offset, plus an honest note about phone microphones.
package com.example.pocketstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketstudio.audio.MicEngine
import com.example.pocketstudio.dsp.MeterResponse
import com.example.pocketstudio.dsp.SoundLevelMeter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MeterScreen(micAllowed: Boolean, onAskForMic: () -> Unit) {
    val level by MicEngine.levelDb.collectAsStateWithLifecycle()
    val peak by MicEngine.peakDb.collectAsStateWithLifecycle()
    val response by MicEngine.response.collectAsStateWithLifecycle()
    val offset by MicEngine.calibrationOffset.collectAsStateWithLifecycle()
    val relativeOffset = offset - SoundLevelMeter.DEFAULT_CALIBRATION_OFFSET

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(Dimens.padding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!micAllowed) MicNeeded(onAskForMic)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = "Sound level"
                stateDescription = level?.let { "about ${it.roundToInt()} decibels A" } ?: "No reading"
            },
        ) {
            SectionLabel("Level")
            Text(level?.roundToInt()?.toString() ?: "-", fontSize = bigNumberSize(112f), lineHeight = bigNumberSize(112f), fontWeight = FontWeight.Bold, color = Palette.text)
            Text("dB(A), approximate", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Palette.textMuted)
        }

        Panel { LevelBar(level, peak) }

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clearAndSetSemantics {
                                contentDescription = "Peak hold"
                                stateDescription = peak?.let { "${it.roundToInt()} decibels" } ?: "None"
                            },
                    ) {
                        SectionLabel("Peak hold")
                        Text(peak?.let { "${it.roundToInt()} dB" } ?: "-", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Palette.text)
                    }
                    BigButton(
                        "Reset", { MicEngine.resetPeak() },
                        Modifier
                            .width(120.dp)
                            .semantics { contentDescription = "Reset peak hold" },
                    )
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    MeterResponse.entries.forEachIndexed { i, r ->
                        SegmentedButton(
                            selected = response == r,
                            onClick = { MicEngine.setResponse(r) },
                            shape = SegmentedButtonDefaults.itemShape(i, MeterResponse.entries.size),
                            modifier = Modifier.height(Dimens.minTouch),
                        ) {
                            Text(if (r == MeterResponse.FAST) "Fast" else "Slow", fontSize = 18.sp)
                        }
                    }
                }
            }
        }

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clearAndSetSemantics {
                            contentDescription = "Calibration offset"
                            stateDescription = String.format(Locale.US, "%.1f decibels", relativeOffset)
                        },
                ) {
                    SectionLabel("Calibration")
                    Text(String.format(Locale.US, "%+.1f dB", relativeOffset), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Palette.text)
                    Text("Match a real meter in the same spot", fontSize = 13.sp, color = Palette.textMuted)
                }
                Stepper(
                    onMinus = { MicEngine.setCalibrationOffset((offset - 0.5).coerceAtLeast(SoundLevelMeter.DEFAULT_CALIBRATION_OFFSET - 30)) },
                    onPlus = { MicEngine.setCalibrationOffset((offset + 0.5).coerceAtMost(SoundLevelMeter.DEFAULT_CALIBRATION_OFFSET + 30)) },
                    minusLabel = "Lower calibration",
                    plusLabel = "Raise calibration",
                )
            }
        }

        Text(
            "Phone microphones are not measuring instruments. Readings are approximate and can be off by several decibels, " +
                "especially for very loud or very low sounds. Do not use this app to make hearing safety decisions.",
            fontSize = 13.sp,
            color = Palette.textMuted,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Horizontal bar from 30 to 120 dB with a peak marker. */
@Composable
private fun LevelBar(level: Double?, peak: Double?) {
    fun fraction(db: Double) = ((db - 30.0) / 90.0).coerceIn(0.0, 1.0).toFloat()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clearAndSetSemantics { },
    ) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Palette.surfaceRaised, cornerRadius = r)
        level?.let {
            val w = maxOf(8.dp.toPx(), size.width * fraction(it))
            drawRoundRect(if (it >= 85) Palette.warn else Palette.good, size = Size(w, size.height), cornerRadius = r)
        }
        peak?.let {
            val x = maxOf(0f, size.width * fraction(it) - 3.dp.toPx())
            drawRect(Palette.text, Offset(x, 0f), Size(3.dp.toPx(), size.height))
        }
    }
}

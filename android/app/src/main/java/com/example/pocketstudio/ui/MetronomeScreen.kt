// The Metronome tab: tempo, tap tempo, beats per bar and start/stop.
package com.example.pocketstudio.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketstudio.audio.MetronomePlayer
import com.example.pocketstudio.dsp.MetronomeLimits

@Composable
fun MetronomeScreen() {
    val context = LocalContext.current
    val bpm by MetronomePlayer.bpm.collectAsStateWithLifecycle()
    val beatsPerBar by MetronomePlayer.beatsPerBar.collectAsStateWithLifecycle()
    val playing by MetronomePlayer.isPlaying.collectAsStateWithLifecycle()
    val beat by MetronomePlayer.currentBeat.collectAsStateWithLifecycle()

    // Android 13 and later ask before showing notifications. The metronome
    // works either way; the notification just holds the Stop button.
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        MetronomePlayer.start(context)
    }
    val startOrStop = {
        if (!playing && !askedForNotifications && Build.VERSION.SDK_INT >= 33) {
            askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            MetronomePlayer.toggle(context)
        }
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(Dimens.padding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = "Tempo"
                stateDescription = "${bpm.toInt()} beats per minute"
            },
        ) {
            SectionLabel("Tempo")
            Text("${bpm.toInt()}", fontSize = bigNumberSize(112f), fontWeight = FontWeight.Bold, color = Palette.text, lineHeight = bigNumberSize(112f))
            Text("BPM", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Palette.textMuted)
        }

        BeatDots(beatsPerBar = beatsPerBar, beat = if (playing) beat else -1)

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (change in listOf(-5, -1, 1, 5)) {
                        BigButton(
                            text = if (change > 0) "+$change" else "$change",
                            onClick = { MetronomePlayer.setBpm(bpm + change) },
                            modifier = Modifier
                                .weight(1f)
                                .semantics {
                                    contentDescription = if (change > 0) "Faster by $change" else "Slower by ${-change}"
                                },
                        )
                    }
                }
                val sliderState = remember {
                    SliderState(
                        bpm.toFloat(),
                        0,
                        MetronomeLimits.bpmRange.start.toFloat()..MetronomeLimits.bpmRange.endInclusive.toFloat(),
                    )
                }
                // Keep the slider in step when the tempo changes some other way.
                SideEffect { sliderState.value = bpm.toFloat() }
                Slider(
                    state = sliderState,
                    onValueChange = { MetronomePlayer.setBpm(Math.round(it).toDouble()) },
                    colors = SliderDefaults.colors(thumbColor = Palette.accent, activeTrackColor = Palette.accent),
                    modifier = Modifier.semantics { contentDescription = "Tempo slider" },
                )
                BigButton(
                    text = "Tap tempo",
                    onClick = { MetronomePlayer.tap() },
                    modifier = Modifier
                        .heightIn(min = 88.dp)
                        .semantics { contentDescription = "Tap tempo. Tap in time with the music, at least twice." },
                )
            }
        }

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clearAndSetSemantics {
                            contentDescription = "Beats per bar"
                            stateDescription = "$beatsPerBar"
                        },
                ) {
                    SectionLabel("Beats per bar")
                    Text("$beatsPerBar", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Palette.text)
                }
                Stepper(
                    onMinus = { MetronomePlayer.setBeatsPerBar(beatsPerBar - 1) },
                    onPlus = { MetronomePlayer.setBeatsPerBar(beatsPerBar + 1) },
                    minusLabel = "Fewer beats per bar",
                    plusLabel = "More beats per bar",
                )
            }
        }

        BigButton(
            text = if (playing) "Stop" else "Start",
            onClick = startOrStop,
            fill = if (playing) Palette.warn else Palette.accent,
            textColor = Palette.background,
        )
    }
}

/** One dot per beat. The first beat of the bar is the accent and is larger. */
@Composable
private fun BeatDots(beatsPerBar: Int, beat: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clearAndSetSemantics { },
    ) {
        for (i in 0 until beatsPerBar) {
            val lit = i == beat
            Box(
                Modifier
                    .size(if (i == 0) 26.dp else 18.dp)
                    .background(
                        if (lit) (if (i == 0) Palette.accent else Palette.text) else Palette.surfaceRaised,
                        CircleShape,
                    ),
            )
        }
    }
}

/** Two big buttons, minus and plus. */
@Composable
fun Stepper(onMinus: () -> Unit, onPlus: () -> Unit, minusLabel: String, plusLabel: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("-", onMinus, Modifier.size(width = 64.dp, height = Dimens.minTouch).semantics { contentDescription = minusLabel })
        BigButton("+", onPlus, Modifier.size(width = 64.dp, height = Dimens.minTouch).semantics { contentDescription = plusLabel })
    }
}

// App entry point and the three tabs.
package com.example.pocketstudio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.pocketstudio.audio.MicEngine
import com.example.pocketstudio.audio.MicMode
import com.example.pocketstudio.ui.MeterScreen
import com.example.pocketstudio.ui.MicStatus
import com.example.pocketstudio.ui.MetronomeScreen
import com.example.pocketstudio.ui.Palette
import com.example.pocketstudio.ui.PocketStudioTheme
import com.example.pocketstudio.ui.TunerScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Palette.background.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Palette.background.toArgb()),
        )
        super.onCreate(savedInstanceState)
        setContent { PocketStudioTheme { PocketStudioApp() } }
    }
}

private enum class Tab(val label: String, val icon: Int) {
    METRONOME("Metronome", R.drawable.ic_tab_metronome),
    TUNER("Tuner", R.drawable.ic_tab_tuner),
    METER("Meter", R.drawable.ic_tab_meter),
}

@Composable
private fun PocketStudioApp() {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.METRONOME) }
    val activity = LocalActivity.current
    fun hasMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var micAllowed by remember { mutableStateOf(hasMic()) }
    // After "Don't allow" twice (or "Don't ask again"), Android stops
    // showing the question, so the button opens the app's settings instead.
    var mustUseSettings by rememberSaveable { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micAllowed = granted
        mustUseSettings = !granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
    }
    val askForMic = {
        if (mustUseSettings) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // Check again every time the app comes back, for example from Settings.
    LifecycleResumeEffect(Unit) {
        micAllowed = hasMic()
        if (micAllowed) mustUseSettings = false
        onPauseOrDispose { }
    }
    val micStatus = when {
        micAllowed -> MicStatus.ALLOWED
        mustUseSettings -> MicStatus.OPEN_SETTINGS
        else -> MicStatus.ASK
    }

    // The microphone runs only while the Tuner or Meter tab is showing and
    // the app is in front. Leaving the tab or the app turns it off.
    val micMode = when (tab) {
        Tab.TUNER -> MicMode.TUNER
        Tab.METER -> MicMode.METER
        Tab.METRONOME -> null
    }
    LifecycleResumeEffect(micMode, micAllowed) {
        if (micMode != null && micAllowed) MicEngine.start(context, micMode)
        onPauseOrDispose { MicEngine.stop() }
    }

    Scaffold(
        containerColor = Palette.background,
        bottomBar = {
            NavigationBar(containerColor = Palette.surface) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = {
                            tab = t
                            if (t != Tab.METRONOME && micStatus == MicStatus.ASK) askForMic()
                        },
                        icon = { Icon(painterResource(t.icon), contentDescription = null) },
                        label = { Text(t.label, fontSize = 14.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.background,
                            indicatorColor = Palette.accent,
                            selectedTextColor = Palette.accent,
                            unselectedIconColor = Palette.textMuted,
                            unselectedTextColor = Palette.textMuted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (tab) {
                Tab.METRONOME -> MetronomeScreen()
                Tab.TUNER -> TunerScreen(micStatus, askForMic)
                Tab.METER -> MeterScreen(micStatus, askForMic)
            }
        }
    }
}

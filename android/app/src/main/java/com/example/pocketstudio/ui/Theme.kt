// The look of the app in one place. Change colours and sizes here and every
// screen follows. The iPhone app uses the same values in
// ios/PocketStudio/UI/Theme.swift.
package com.example.pocketstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Palette {
    // Dark, high contrast
    val background = Color(0xFF0B0B0F)
    val surface = Color(0xFF18181F)
    val surfaceRaised = Color(0xFF262630)
    val text = Color.White
    val textMuted = Color(0xFFB3B3C2)
    val accent = Color(0xFFFFB020) // amber
    val good = Color(0xFF3DDC97) // green
    val warn = Color(0xFFFF5A5F) // red
}

object Dimens {
    val corner = 20.dp
    val padding = 20.dp

    /** Smallest touch target. Android asks for at least 48 dp. */
    val minTouch = 56.dp
}

@Composable
fun PocketStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.accent,
            onPrimary = Color.Black,
            background = Palette.background,
            onBackground = Palette.text,
            surface = Palette.background,
            onSurface = Palette.text,
            surfaceVariant = Palette.surface,
            onSurfaceVariant = Palette.textMuted,
            secondaryContainer = Palette.surfaceRaised,
            onSecondaryContainer = Palette.text,
        ),
        content = content,
    )
}

/** A rounded panel used for groups of controls. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Palette.surface, RoundedCornerShape(Dimens.corner))
            .padding(Dimens.padding),
    ) { content() }
}

/** Big round-cornered button with a large touch area. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = Palette.surfaceRaised,
    textColor: Color = Palette.text,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = Dimens.minTouch).fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.corner),
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = textColor),
    ) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Small header label above a value, in capitals. */
@Composable
fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = Palette.textMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.5.sp,
    )
}

/**
 * Text size for the giant numbers. It still grows with the phone's font
 * size setting, but stops at [maxScale] times so "300" fits on screen.
 */
@Composable
fun bigNumberSize(base: Float, maxScale: Float = 1.4f): TextUnit {
    val scale = LocalDensity.current.fontScale
    return (base * minOf(scale, maxScale) / scale).sp
}

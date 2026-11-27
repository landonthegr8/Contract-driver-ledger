package com.driverledger.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Colour.
 *
 * Profit and loss are the two things a driver looks for, so they get colours
 * that survive both themes and are distinguishable without relying on hue
 * alone — every figure that is coloured is also signed, and the loss figures
 * carry a minus sign and a word, never just red. See docs/ARCHITECTURE.md on
 * accessibility.
 */
private val Green = Color(0xFF1B5E53)
private val GreenLight = Color(0xFF6FD7C2)
private val Amber = Color(0xFF8A5A00)
private val AmberLight = Color(0xFFFFD166)

private val LightScheme = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBFF0E5),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Amber,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEBC2),
    onSecondaryContainer = Color(0xFF2A1800),
    error = Color(0xFF8C1D18),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFFFFBFE),
    onBackground = Color(0xFF1B1C1C),
    surface = Color(0xFFFFFBFE),
    onSurface = Color(0xFF1B1C1C),
    surfaceVariant = Color(0xFFDBE5E1),
    onSurfaceVariant = Color(0xFF3F4947),
    outline = Color(0xFF6F7977),
)

private val DarkScheme = darkColorScheme(
    primary = GreenLight,
    onPrimary = Color(0xFF00382E),
    primaryContainer = Color(0xFF005046),
    onPrimaryContainer = Color(0xFFBFF0E5),
    secondary = AmberLight,
    onSecondary = Color(0xFF452B00),
    secondaryContainer = Color(0xFF624000),
    onSecondaryContainer = Color(0xFFFFEBC2),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF121415),
    onBackground = Color(0xFFE1E3E2),
    surface = Color(0xFF121415),
    onSurface = Color(0xFFE1E3E2),
    surfaceVariant = Color(0xFF3F4947),
    onSurfaceVariant = Color(0xFFBEC9C6),
    outline = Color(0xFF899391),
)

/** The colour a positive figure is shown in. */
val profitColor: Color
    @Composable get() = if (isSystemInDarkTheme()) GreenLight else Green

/** The colour a negative figure is shown in. Always paired with a minus sign. */
val lossColor: Color
    @Composable get() = MaterialTheme.colorScheme.error

@Composable
fun DriverLedgerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /**
     * On Android 12 and later the phone's own palette is used when available,
     * so the app looks like the rest of the device.
     */
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

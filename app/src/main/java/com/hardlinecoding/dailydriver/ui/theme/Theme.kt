package com.hardlinecoding.dailydriver.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = White,
    onPrimary = Black,
    primaryContainer = MidDarkGray,
    onPrimaryContainer = White,
    secondary = VeryLightGray,
    onSecondary = Black,
    tertiary = LightGray,
    onTertiary = Black,
    background = Black,
    onBackground = White,
    surface = DarkGray,
    onSurface = White,
    surfaceVariant = MidDarkGray,
    onSurfaceVariant = VeryLightGray,
    outline = MediumGray
)

private val LightColorScheme = lightColorScheme(
    primary = Black,
    onPrimary = White,
    primaryContainer = VeryLightGray,
    onPrimaryContainer = Black,
    secondary = MidDarkGray,
    onSecondary = White,
    tertiary = DarkGray,
    onTertiary = White,
    background = OffWhite,
    onBackground = Black,
    surface = White,
    onSurface = Black,
    surfaceVariant = VeryLightGray,
    onSurfaceVariant = DarkGray,
    outline = MediumGray
)

@Composable
fun DailydriverTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
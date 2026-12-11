package com.example.ui.theme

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

private val DarkColorScheme =
  darkColorScheme(
    primary = TealAccent,
    onPrimary = SlateNavy,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealOnContainerDark,
    secondary = AmberWarm,
    onSecondary = SlateNavy,
    tertiary = VioletAccent,
    background = SlateSurfaceDark,
    onBackground = InkLight,
    surface = SlateNavy,
    onSurface = InkLight,
    surfaceVariant = SlateCardDark,
    onSurfaceVariant = InkMutedLight,
    outline = SlateOutlineDark,
    error = CoralError,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = TealDeep,
    onPrimary = Color.White,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = TealOnContainerLight,
    secondary = AmberWarm,
    onSecondary = InkDark,
    tertiary = VioletAccent,
    background = SlateSurfaceLight,
    onBackground = InkDark,
    surface = SlateCardLight,
    onSurface = InkDark,
    surfaceVariant = Color(0xFFE9EFF6),
    onSurfaceVariant = InkMuted,
    outline = SlateOutlineLight,
    error = CoralError,
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}

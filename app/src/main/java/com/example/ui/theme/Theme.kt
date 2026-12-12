package com.example.ui.theme

import android.os.Build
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
    primary = MintGlow,
    onPrimary = ObsidianVoid,
    primaryContainer = MintContainerDark,
    onPrimaryContainer = MintOnContainerDark,
    secondary = CyanSoft,
    onSecondary = ObsidianVoid,
    secondaryContainer = CyanContainerDark,
    onSecondaryContainer = CyanOnContainerDark,
    tertiary = CyanElectric,
    onTertiary = ObsidianVoid,
    tertiaryContainer = CyanContainerDark,
    onTertiaryContainer = CyanOnContainerDark,
    background = ObsidianVoid,
    onBackground = InkCrisp,
    surface = TealSlateSurface,
    onSurface = InkCrisp,
    surfaceVariant = TealSlateElevated,
    onSurfaceVariant = InkSlateMuted,
    surfaceContainerLowest = TealSlateRecessed,
    surfaceContainerLow = TealSlateSurface,
    surfaceContainer = TealSlateElevated,
    outline = TealSlateGlassOutline,
    outlineVariant = TealSlateGlassOutline.copy(alpha = 0.5f),
    error = CoralError,
    errorContainer = CoralContainerDark,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = MintDeep,
    onPrimary = Color.White,
    primaryContainer = MintContainerLight,
    onPrimaryContainer = MintOnContainerLight,
    secondary = CyanElectric,
    onSecondary = InkDark,
    tertiary = CyanSoft,
    background = SlateSurfaceLight,
    onBackground = InkDark,
    surface = SlateCardLight,
    onSurface = InkDark,
    surfaceVariant = Color(0xFFE9EFF6),
    onSurfaceVariant = InkMuted,
    outline = SlateOutlineLight,
    error = CoralError,
  )

/**
 * Defaults to the dark obsidian & deep teal-slate audio studio theme for a cohesive
 * flagship console aesthetic while preserving optional light/dynamic theming hooks.
 */
@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true,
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

package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.preferences.AppUiStyle

/**
 * Provides the active app-wide UI design style so any screen or component
 * can seamlessly adapt between Apple Liquid Glass and Google Pixel Material You.
 */
val LocalAppUiStyle = staticCompositionLocalOf { AppUiStyle.APPLE_LIQUID_GLASS }

val isPixelStyle: Boolean
  @Composable get() = LocalAppUiStyle.current == AppUiStyle.PIXEL_MATERIAL_YOU

internal val DarkColorScheme = darkColorScheme(
  primary = md_theme_dark_primary,
  onPrimary = md_theme_dark_onPrimary,
  primaryContainer = md_theme_dark_primaryContainer,
  onPrimaryContainer = md_theme_dark_onPrimaryContainer,
  secondary = md_theme_dark_secondary,
  onSecondary = md_theme_dark_onSecondary,
  background = md_theme_dark_background,
  onBackground = md_theme_dark_onBackground,
  surface = md_theme_dark_surface,
  onSurface = md_theme_dark_onSurface,
  surfaceVariant = md_theme_dark_surfaceVariant,
  onSurfaceVariant = md_theme_dark_onSurfaceVariant,
  outline = md_theme_dark_outline,
  outlineVariant = md_theme_dark_outlineVariant,
  inversePrimary = md_theme_dark_inversePrimary
)

internal val LightColorScheme = lightColorScheme(
  primary = md_theme_light_primary,
  onPrimary = md_theme_light_onPrimary,
  primaryContainer = md_theme_light_primaryContainer,
  onPrimaryContainer = md_theme_light_onPrimaryContainer,
  secondary = md_theme_light_secondary,
  onSecondary = md_theme_light_onSecondary,
  background = md_theme_light_background,
  onBackground = md_theme_light_onBackground,
  surface = md_theme_light_surface,
  onSurface = md_theme_light_onSurface,
  surfaceVariant = md_theme_light_surfaceVariant,
  onSurfaceVariant = md_theme_light_onSurfaceVariant,
  outline = md_theme_light_outline,
  outlineVariant = md_theme_light_outlineVariant,
  inversePrimary = md_theme_light_inversePrimary
)

internal val PixelDarkColorScheme = darkColorScheme(
  primary = pixel_dark_primary,
  onPrimary = pixel_dark_onPrimary,
  primaryContainer = pixel_dark_primaryContainer,
  onPrimaryContainer = pixel_dark_onPrimaryContainer,
  secondary = pixel_dark_secondary,
  onSecondary = pixel_dark_onSecondary,
  secondaryContainer = pixel_dark_secondaryContainer,
  onSecondaryContainer = pixel_dark_onSecondaryContainer,
  tertiary = pixel_dark_tertiary,
  onTertiary = pixel_dark_onTertiary,
  tertiaryContainer = pixel_dark_tertiaryContainer,
  onTertiaryContainer = pixel_dark_onTertiaryContainer,
  background = pixel_dark_background,
  onBackground = pixel_dark_onBackground,
  surface = pixel_dark_surface,
  onSurface = pixel_dark_onSurface,
  surfaceVariant = pixel_dark_surfaceVariant,
  onSurfaceVariant = pixel_dark_onSurfaceVariant,
  surfaceContainerLowest = pixel_dark_surfaceContainerLowest,
  surfaceContainerLow = pixel_dark_surfaceContainerLow,
  surfaceContainer = pixel_dark_surfaceContainer,
  surfaceContainerHigh = pixel_dark_surfaceContainerHigh,
  surfaceContainerHighest = pixel_dark_surfaceContainerHighest,
  outline = pixel_dark_outline,
  outlineVariant = pixel_dark_outlineVariant,
  inverseSurface = pixel_dark_inverseSurface,
  inverseOnSurface = pixel_dark_inverseOnSurface
)

internal val PixelLightColorScheme = lightColorScheme(
  primary = pixel_light_primary,
  onPrimary = pixel_light_onPrimary,
  primaryContainer = pixel_light_primaryContainer,
  onPrimaryContainer = pixel_light_onPrimaryContainer,
  secondary = pixel_light_secondary,
  onSecondary = pixel_light_onSecondary,
  secondaryContainer = pixel_light_secondaryContainer,
  onSecondaryContainer = pixel_light_onSecondaryContainer,
  tertiary = pixel_light_tertiary,
  onTertiary = pixel_light_onTertiary,
  tertiaryContainer = pixel_light_tertiaryContainer,
  onTertiaryContainer = pixel_light_onTertiaryContainer,
  background = pixel_light_background,
  onBackground = pixel_light_onBackground,
  surface = pixel_light_surface,
  onSurface = pixel_light_onSurface,
  surfaceVariant = pixel_light_surfaceVariant,
  onSurfaceVariant = pixel_light_onSurfaceVariant,
  surfaceContainerLowest = pixel_light_surfaceContainerLowest,
  surfaceContainerLow = pixel_light_surfaceContainerLow,
  surfaceContainer = pixel_light_surfaceContainer,
  surfaceContainerHigh = pixel_light_surfaceContainerHigh,
  surfaceContainerHighest = pixel_light_surfaceContainerHighest,
  outline = pixel_light_outline,
  outlineVariant = pixel_light_outlineVariant,
  inverseSurface = pixel_light_inverseSurface,
  inverseOnSurface = pixel_light_inverseOnSurface
)

@Composable
fun ReaderLifeTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  uiStyle: AppUiStyle = AppUiStyle.APPLE_LIQUID_GLASS,
  content: @Composable () -> Unit
) {
  val colorScheme = when (uiStyle) {
    AppUiStyle.APPLE_LIQUID_GLASS -> if (darkTheme) DarkColorScheme else LightColorScheme
    AppUiStyle.PIXEL_MATERIAL_YOU -> if (darkTheme) PixelDarkColorScheme else PixelLightColorScheme
  }
  CompositionLocalProvider(LocalAppUiStyle provides uiStyle) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      content = content
    )
  }
}

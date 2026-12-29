package com.example

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.example.preferences.ReaderTheme
import com.example.ui.components.HIGHLIGHT_COLOR_PALETTE
import com.example.ui.components.computeOpticalWeightStyle
import com.example.ui.theme.DarkColorScheme
import com.example.ui.theme.LightColorScheme
import com.example.ui.theme.PixelDarkColorScheme
import com.example.ui.theme.PixelLightColorScheme
import com.example.ui.theme.pixel_dark_error
import com.example.ui.theme.pixel_dark_errorContainer
import com.example.ui.theme.pixel_dark_inversePrimary
import com.example.ui.theme.pixel_dark_onError
import com.example.ui.theme.pixel_dark_onErrorContainer
import com.example.ui.theme.pixel_dark_primary
import com.example.ui.theme.pixel_dark_scrim
import com.example.ui.theme.pixel_dark_surfaceBright
import com.example.ui.theme.pixel_dark_surfaceDim
import com.example.ui.theme.pixel_dark_surfaceTint
import com.example.ui.theme.pixel_light_error
import com.example.ui.theme.pixel_light_errorContainer
import com.example.ui.theme.pixel_light_inversePrimary
import com.example.ui.theme.pixel_light_onError
import com.example.ui.theme.pixel_light_onErrorContainer
import com.example.ui.theme.pixel_light_primary
import com.example.ui.theme.pixel_light_scrim
import com.example.ui.theme.pixel_light_surfaceBright
import com.example.ui.theme.pixel_light_surfaceDim
import com.example.ui.theme.pixel_light_surfaceTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure-JVM WCAG 2.2 Level AA contrast guardrail verifying all app themes, reading themes,
 * and shared UI surfaces meet:
 *   - SC 1.4.3 Contrast (Minimum): >= 4.5:1 for normal text
 *   - SC 1.4.11 Non-text Contrast: >= 3.0:1 for UI component boundaries, icons, and tracks
 */
class ThemeContrastGuardrailTest {

  private data class NamedAppTheme(
    val name: String,
    val scheme: ColorScheme,
    val isDark: Boolean,
    val isPixel: Boolean
  )

  private val appThemes = listOf(
    NamedAppTheme("AppleLight", LightColorScheme, isDark = false, isPixel = false),
    NamedAppTheme("AppleDark", DarkColorScheme, isDark = true, isPixel = false),
    NamedAppTheme("PixelLight", PixelLightColorScheme, isDark = false, isPixel = true),
    NamedAppTheme("PixelDark", PixelDarkColorScheme, isDark = true, isPixel = true)
  )

  private val coreReadingThemes = listOf(
    ReaderTheme.PARCHMENT,
    ReaderTheme.BAMBOO,
    ReaderTheme.LIGHT,
    ReaderTheme.DARK
  )

  private fun compositeOver(foreground: Color, background: Color): Color {
    val a = foreground.alpha.coerceIn(0f, 1f)
    if (a >= 0.9999f) return foreground.copy(alpha = 1f)
    return Color(
      red = foreground.red * a + background.red * (1f - a),
      green = foreground.green * a + background.green * (1f - a),
      blue = foreground.blue * a + background.blue * (1f - a),
      alpha = 1f
    )
  }

  private fun linearizeSrgbChannel(channel: Float): Double {
    val c = channel.toDouble().coerceIn(0.0, 1.0)
    return if (c <= 0.04045) {
      c / 12.92
    } else {
      ((c + 0.055) / 1.055).pow(2.4)
    }
  }

  private fun relativeLuminance(color: Color): Double {
    val r = linearizeSrgbChannel(color.red)
    val g = linearizeSrgbChannel(color.green)
    val b = linearizeSrgbChannel(color.blue)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
  }

  private fun contrastRatio(foreground: Color, background: Color): Double {
    val opaqueBg = background.copy(alpha = 1f)
    val effectiveFg = compositeOver(foreground, opaqueBg)
    val l1 = relativeLuminance(effectiveFg)
    val l2 = relativeLuminance(opaqueBg)
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
  }

  private fun parseHex(hex: String): Color {
    val clean = hex.removePrefix("#")
    val rgb = clean.toLong(16)
    return Color(0xFF000000L or rgb)
  }

  private fun assertContrastAtLeast(
    label: String,
    foreground: Color,
    background: Color,
    minRatio: Double
  ) {
    val ratio = contrastRatio(foreground, background)
    assertTrue(
      "WCAG contrast failure for [$label]: expected >= %.2f:1, actual %.2f:1".format(minRatio, ratio),
      ratio >= minRatio
    )
  }

  @Test
  fun wcagLuminanceAndContrastFormula_matchesReferenceValues() {
    assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.01)
    assertEquals(1.0, contrastRatio(Color.Gray, Color.Gray), 0.001)
    assertEquals(
      6.93,
      contrastRatio(Color(0xFF595962), Color(0xFFFFFFFF)),
      0.05
    )
  }

  @Test
  fun appThemes_coreTextAndNonTextTokens_meetWcagAA() {
    for (theme in appThemes) {
      val s = theme.scheme
      val n = theme.name

      // Normal text pairs (>= 4.5:1)
      assertContrastAtLeast("$n onBackground/background", s.onBackground, s.background, 4.5)
      assertContrastAtLeast("$n onSurface/surface", s.onSurface, s.surface, 4.5)
      assertContrastAtLeast("$n onSurfaceVariant/surface", s.onSurfaceVariant, s.surface, 4.5)
      assertContrastAtLeast("$n onSurfaceVariant/background", s.onSurfaceVariant, s.background, 4.5)
      assertContrastAtLeast("$n onSurfaceVariant/surfaceVariant", s.onSurfaceVariant, s.surfaceVariant, 4.5)
      assertContrastAtLeast("$n onPrimary/primary", s.onPrimary, s.primary, 4.5)
      assertContrastAtLeast("$n onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5)
      assertContrastAtLeast("$n onSecondary/secondary", s.onSecondary, s.secondary, 4.5)
      assertContrastAtLeast("$n inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface, 4.5)

      // Snackbar actionColor on inverseSurface (>= 4.5:1)
      assertContrastAtLeast("$n inversePrimary/inverseSurface", s.inversePrimary, s.inverseSurface, 4.5)

      // Non-text UI boundaries: outline token (>= 3.0:1)
      assertContrastAtLeast("$n outline/surface", s.outline, s.surface, 3.0)
      assertContrastAtLeast("$n outline/background", s.outline, s.background, 3.0)
      assertContrastAtLeast("$n outline/surfaceVariant", s.outline, s.surfaceVariant, 3.0)
    }
  }

  @Test
  fun readingThemes_semanticContrastTokensAndOpticalFloor_meetWcagAA() {
    val thinOptical = computeOpticalWeightStyle(weight = 100, fontSizePx = 36f)
    assertTrue(
      "Minimum optical weight alphaFloor must be >= 0.70f, was ${thinOptical.alphaFactor}",
      thinOptical.alphaFactor >= ReaderTheme.MUTED_TEXT_ALPHA
    )

    for (theme in coreReadingThemes) {
      val n = theme.name
      val bg = theme.backgroundColor

      assertContrastAtLeast("$n textColor/bg", theme.textColor, bg, 4.5)
      assertContrastAtLeast("$n mutedTextColor(0.70)/bg", theme.mutedTextColor, bg, 4.5)
      assertContrastAtLeast("$n mutedIconColor(0.55)/bg", theme.mutedIconColor, bg, 3.0)
      assertContrastAtLeast("$n trackColor(0.52)/bg", theme.trackColor, bg, 3.0)
      assertContrastAtLeast(
        "$n thinOpticalText(${thinOptical.alphaFactor})/bg",
        theme.textColor.copy(alpha = thinOptical.alphaFactor),
        bg,
        4.5
      )
    }
  }

  @Test
  fun searchSheetAndHighlightActionSheet_meetWcagAAAcrossAllThemes() {
    for (theme in appThemes) {
      val s = theme.scheme
      val n = theme.name

      // ReaderSearchSheet match highlights (>= 4.5:1)
      if (theme.isDark) {
        val matchBg = Color(0xFF4A3808)
        val matchFg = Color(0xFFFEF08A)
        assertContrastAtLeast("$n searchMatch(dark)", matchFg, matchBg, 4.5)
      } else {
        val matchBg = compositeOver(Color(0xFFFDE68A).copy(alpha = 0.55f), s.surface)
        assertContrastAtLeast("$n searchMatch(light)", s.primary, matchBg, 4.5)
      }

      // HighlightActionSheet selected sentence chips across all 4 palette colors (>= 4.5:1)
      val chipAlpha = if (theme.isDark) 0.24f else 0.42f
      for ((hex, label) in HIGHLIGHT_COLOR_PALETTE) {
        val swatch = parseHex(hex)
        val chipBg = compositeOver(swatch.copy(alpha = chipAlpha), s.surface)
        assertContrastAtLeast("$n highlightChip($label)", s.onSurface, chipBg, 4.5)
      }

      // HighlightActionSheet delete button border (>= 3.0:1)
      assertContrastAtLeast(
        "$n highlightDeleteBorder/surface",
        s.error.copy(alpha = 0.80f),
        s.surface,
        3.0
      )
    }
  }

  @Test
  fun liquidGlassBottomBar_activeAndInactiveTabs_meetWcagAA() {
    val lightStops = listOf(
      "top" to Color(0xFFFFFFFF).copy(alpha = 0.84f),
      "mid" to Color(0xFFF4F6FA).copy(alpha = 0.74f),
      "bottom" to Color(0xFFE8ECF3).copy(alpha = 0.82f)
    )
    val darkStops = listOf(
      "top" to Color(0xFF2D2E35).copy(alpha = 0.78f),
      "mid" to Color(0xFF1D1E24).copy(alpha = 0.74f),
      "bottom" to Color(0xFF131419).copy(alpha = 0.84f)
    )

    val lightActive = Color(0xFF0A0A0D)
    val lightInactive = Color(0xFF525866)
    val darkActive = Color(0xFFFAFAFA)
    val darkInactive = Color(0xFF9CA3AF)

    for (theme in appThemes) {
      val stops = if (theme.isDark) darkStops else lightStops
      val active = if (theme.isDark) darkActive else lightActive
      val inactive = if (theme.isDark) darkInactive else lightInactive
      for ((stopName, stopColor) in stops) {
        val capsuleBg = compositeOver(stopColor, theme.scheme.background)
        assertContrastAtLeast("${theme.name} glassActive/$stopName", active, capsuleBg, 4.5)
        assertContrastAtLeast("${theme.name} glassInactive/$stopName", inactive, capsuleBg, 4.5)
      }
    }
  }

  @Test
  fun settingsAndRemainingComponentBoundaries_meetWcagAA() {
    for (theme in appThemes) {
      val s = theme.scheme
      val n = theme.name

      // SettingsScreen switch unchecked border & clickable row chevron
      assertContrastAtLeast("$n switchUncheckedBorder/surface", s.outline, s.surface, 3.0)
      assertContrastAtLeast("$n settingsChevron(0.85)/surface", s.onSurfaceVariant.copy(alpha = 0.85f), s.surface, 3.0)

      // BookshelfScreen list metadata & icons
      assertContrastAtLeast("$n bookshelfDate(0.85)/surface", s.onSurfaceVariant.copy(alpha = 0.85f), s.surface, 4.5)
      assertContrastAtLeast("$n bookshelfEmptyIcon(0.85)/surfaceVariant", s.primary.copy(alpha = 0.85f), s.surfaceVariant, 3.0)

      // Pixel hero card subtitle & progress track (StatsScreen & BookshelfScreen)
      if (theme.isPixel) {
        assertContrastAtLeast(
          "$n pixelHeroSubtitle(0.85)/primaryContainer",
          s.onPrimaryContainer.copy(alpha = 0.85f),
          s.primaryContainer,
          4.5
        )
        assertContrastAtLeast(
          "$n pixelHeroTrack(0.55)/primaryContainer",
          s.onPrimaryContainer.copy(alpha = 0.55f),
          s.primaryContainer,
          3.0
        )
      }

      // ReaderSheetComponents fast scrollbar rail & resting thumb
      assertContrastAtLeast("$n fastScrollbarRail/surface", s.outline, s.surface, 3.0)
      assertContrastAtLeast("$n fastScrollbarThumb(0.85)/surface", s.onSurfaceVariant.copy(alpha = 0.85f), s.surface, 3.0)

      // PrivacyLockOverlay unfilled PIN dot & keypad button border
      assertContrastAtLeast("$n privacyPinDotUnfilled/background", s.outline, s.background, 3.0)
    }

    // BookCoverView editorial palettes: White @ 0.85f format label & author text (>= 4.5:1)
    val coverTopColors = listOf(
      "Terracotta" to Color(0xFF7D5348),
      "Slate" to Color(0xFF2B313B),
      "Sage" to Color(0xFF3E514A),
      "Plum" to Color(0xFF4A4252),
      "Ocean" to Color(0xFF394C5E)
    )
    for ((paletteName, bg) in coverTopColors) {
      assertContrastAtLeast("BookCover $paletteName label/author(0.85)", Color.White.copy(alpha = 0.85f), bg, 4.5)
    }

    // ComicReaderView dark & light canvas loading/error icons (0.55f) & text (0.70f)
    val comicCanvases = listOf(
      "ComicDark" to (Color(0xFFE5E7EB) to Color(0xFF0C0C0E)),
      "ComicLight" to (Color(0xFF1F2937) to Color(0xFFF6F6F7))
    )
    for ((canvasName, pair) in comicCanvases) {
      val (fg, bg) = pair
      assertContrastAtLeast("$canvasName icon(0.55)", fg.copy(alpha = 0.55f), bg, 3.0)
      assertContrastAtLeast("$canvasName text(0.70)", fg.copy(alpha = 0.70f), bg, 4.5)
    }
  }

  @Test
  fun pixelMaterialYou_explicitTokensAndSurfaceContrast_meetWcagAA() {
    // Verify all 9 previously missing Pixel light M3 roles are explicitly wired
    assertEquals(pixel_light_inversePrimary, PixelLightColorScheme.inversePrimary)
    assertEquals(pixel_light_surfaceDim, PixelLightColorScheme.surfaceDim)
    assertEquals(pixel_light_surfaceBright, PixelLightColorScheme.surfaceBright)
    assertEquals(pixel_light_error, PixelLightColorScheme.error)
    assertEquals(pixel_light_onError, PixelLightColorScheme.onError)
    assertEquals(pixel_light_errorContainer, PixelLightColorScheme.errorContainer)
    assertEquals(pixel_light_onErrorContainer, PixelLightColorScheme.onErrorContainer)
    assertEquals(pixel_light_scrim, PixelLightColorScheme.scrim)
    assertEquals(pixel_light_surfaceTint, PixelLightColorScheme.surfaceTint)

    // Verify all 9 previously missing Pixel dark M3 roles are explicitly wired
    assertEquals(pixel_dark_inversePrimary, PixelDarkColorScheme.inversePrimary)
    assertEquals(pixel_dark_surfaceDim, PixelDarkColorScheme.surfaceDim)
    assertEquals(pixel_dark_surfaceBright, PixelDarkColorScheme.surfaceBright)
    assertEquals(pixel_dark_error, PixelDarkColorScheme.error)
    assertEquals(pixel_dark_onError, PixelDarkColorScheme.onError)
    assertEquals(pixel_dark_errorContainer, PixelDarkColorScheme.errorContainer)
    assertEquals(pixel_dark_onErrorContainer, PixelDarkColorScheme.onErrorContainer)
    assertEquals(pixel_dark_scrim, PixelDarkColorScheme.scrim)
    assertEquals(pixel_dark_surfaceTint, PixelDarkColorScheme.surfaceTint)

    for (theme in appThemes.filter { it.isPixel }) {
      val s = theme.scheme
      val n = theme.name

      // Error and container roles (>= 4.5:1)
      assertContrastAtLeast("$n onError/error", s.onError, s.error, 4.5)
      assertContrastAtLeast("$n onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer, 4.5)
      assertContrastAtLeast("$n onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5)
      assertContrastAtLeast("$n onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer, 4.5)

      // Profile "本地私密" pill on primaryContainer
      val privacyPillBg = compositeOver(s.onPrimaryContainer.copy(alpha = 0.12f), s.primaryContainer)
      assertContrastAtLeast("$n profilePrivacyPill/primaryContainer", s.onPrimaryContainer, privacyPillBg, 4.5)

      // Profile edit button & selected bookshelf list format badge (primary / onPrimary)
      assertContrastAtLeast("$n pixelPrimaryBadge", s.onPrimary, s.primary, 4.5)

      // StatsScreen zero-day streak pill (onSurfaceVariant on surfaceContainerHigh)
      assertContrastAtLeast("$n zeroDayStreakPill", s.onSurfaceVariant, s.surfaceContainerHigh, 4.5)

      // StatsScreen goal ring active arc vs soft track (0.16f) over primaryContainer
      val goalRingTrack = compositeOver(s.onPrimaryContainer.copy(alpha = 0.16f), s.primaryContainer)
      assertContrastAtLeast("$n goalRingArc/softTrack", s.primary, goalRingTrack, 3.0)
    }

    // Pixel TOC links on dark & light reading papers (>= 4.5:1)
    assertContrastAtLeast("Pixel TOC link on DARK paper", pixel_dark_primary, ReaderTheme.DARK.backgroundColor, 4.5)
    for (paper in listOf(ReaderTheme.LIGHT, ReaderTheme.PARCHMENT, ReaderTheme.BAMBOO)) {
      assertContrastAtLeast("Pixel TOC link on ${paper.name} paper", pixel_light_primary, paper.backgroundColor, 4.5)
    }
  }
}

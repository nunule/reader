package com.example.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BambooEyeCare
import com.example.ui.theme.BambooEyeCareText
import com.example.ui.theme.DialogueAmber
import com.example.ui.theme.MidnightDark
import com.example.ui.theme.MidnightDarkText
import com.example.ui.theme.PaperLight
import com.example.ui.theme.PaperLightText
import com.example.ui.theme.ParchmentEyeCare
import com.example.ui.theme.ParchmentEyeCareText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

const val SYSTEM_FONT_ID = "SYSTEM"

enum class AppThemeMode(val label: String) {
  SYSTEM("跟随系统"),
  LIGHT("浅色模式"),
  DARK("深色模式")
}

enum class AppUiStyle(val label: String, val subtitle: String) {
  APPLE_LIQUID_GLASS("液态玻璃", "极简留白 · 悬浮磨砂底栏"),
  PIXEL_MATERIAL_YOU("Pixel 风格", "Material You · 柔和色调卡片")
}

enum class PageTurnMode(val label: String, val description: String) {
  SCROLL("上下滚动", "连续垂直滑动阅读"),
  SLIDE("左右平移", "双页平滑横推翻页"),
  COVER("覆盖翻页", "新页覆盖前页带阴影"),
  SIMULATION("仿真翻页", "立体卷页折角光影"),
  FADE("淡入淡出", "柔和渐隐渐显切换"),
  NONE("无动画", "墨水屏式直接切换")
}

enum class ComicReadingMode(val label: String, val description: String) {
  WEBTOON("条漫下拉", "纵向无缝连续滚动"),
  PAGE_LTR("左翻分页", "从左向右单页翻阅"),
  PAGE_RTL("日漫右翻", "从右向左传统日漫")
}

enum class ChineseConversionMode(val label: String) {
  ORIGINAL("保持原文"),
  TO_SIMPLIFIED("繁转简"),
  TO_TRADITIONAL("简转繁")
}

enum class TapZonePreset(val label: String, val description: String) {
  STANDARD("标准翻页", "左区上一页 · 中区菜单 · 右区下一页"),
  LEFT_HAND_NEXT("单手双侧下页", "左右两侧均翻下一页 · 适合单手握持"),
  SWAPPED("左右互换", "左区下一页 · 中区菜单 · 右区上一页")
}

enum class CharacterShortcutMode(val label: String, val description: String) {
  OFF("关闭字符快捷键", "仅保留方向键与翻页键，避免语音输入误触"),
  MODIFIER_REQUIRED("需配合组合键", "按 Ctrl 或 Alt + 快捷键触发（推荐）"),
  SINGLE_KEY("单键快捷触发", "直接按 M / P / H 与漫画缩放键触发")
}

data class PrivacyLockConfig(
  val enabled: Boolean = false,
  val biometricEnabled: Boolean = true,
  val pinSalt: String = "",
  val pinHash: String = "",
  val pinVersion: Int = PinSecurityManager.CURRENT_HASH_VERSION,
  val failedPinAttempts: Int = 0,
  val lockoutUntilMillis: Long = 0L
) {
  val hasPinConfigured: Boolean
    get() = pinSalt.isNotBlank() && pinHash.isNotBlank()
}

enum class ReaderTheme(
  val label: String,
  val backgroundColor: Color,
  val textColor: Color,
  val isDark: Boolean = false,
  val hasWatermark: Boolean = false
) {
  PARCHMENT("羊皮纸护眼", ParchmentEyeCare, ParchmentEyeCareText, false, false),
  BAMBOO("竹青护眼", BambooEyeCare, BambooEyeCareText, false, false),
  LIGHT("象牙素白", PaperLight, PaperLightText, false, false),
  DARK("深邃暗夜", MidnightDark, MidnightDarkText, true, false),
  WATERMARK("自定义水印", ParchmentEyeCare, ParchmentEyeCareText, false, true);

  /** WCAG 2.2 AA (>=4.5:1) muted text color on this reading paper. */
  val mutedTextColor: Color
    get() = textColor.copy(alpha = MUTED_TEXT_ALPHA)

  /** WCAG 2.2 AA (>=3.0:1) muted icon color on this reading paper. */
  val mutedIconColor: Color
    get() = textColor.copy(alpha = MUTED_ICON_ALPHA)

  /** WCAG 2.2 AA (>=3.0:1) progress/divider track color on this reading paper. */
  val trackColor: Color
    get() = textColor.copy(alpha = TRACK_ALPHA)

  companion object {
    const val MUTED_TEXT_ALPHA: Float = 0.70f
    const val MUTED_ICON_ALPHA: Float = 0.55f
    const val TRACK_ALPHA: Float = 0.52f
  }
}

data class CustomFontEntry(
  val id: String,
  val displayName: String,
  val filePath: String
)

data class ReaderSettings(
  val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val appUiStyle: AppUiStyle = AppUiStyle.APPLE_LIQUID_GLASS,
  val fontSizeSp: Float = 18f,
  val fontWeightValue: Int = 400,
  val lineHeightFactor: Float = 1.7f,
  val letterSpacingSp: Float = 0.5f,
  val marginHorizontalDp: Float = 20f,
  val marginVerticalDp: Float = 16f,
  val theme: ReaderTheme = ReaderTheme.PARCHMENT,
  val customWatermarkPath: String? = null,
  val watermarkAlpha: Float = 0.14f,
  val selectedFontId: String = SYSTEM_FONT_ID,
  val customFonts: List<CustomFontEntry> = emptyList(),
  val pageTurnMode: PageTurnMode = PageTurnMode.SIMULATION,
  val dialogueHighlightEnabled: Boolean = true,
  val dialogueColorHex: String = "#D97706",
  val cycleSpeakerColors: Boolean = true,
  val speakerColorRules: Map<String, String> = emptyMap(),
  val sliderMaxOverrides: Map<String, Float> = emptyMap(),
  val volumeKeyPagingEnabled: Boolean = true,
  val tapToTurnPageEnabled: Boolean = true,
  val characterShortcutMode: CharacterShortcutMode = CharacterShortcutMode.MODIFIER_REQUIRED,
  val paragraphIndentEnabled: Boolean = true,
  val paragraphIndentChars: Int = 2,
  val paragraphSpacingDp: Float = 8f,
  val comicReadingMode: ComicReadingMode = ComicReadingMode.WEBTOON,
  val comicDarkBackground: Boolean = true,
  val useSystemBrightness: Boolean = true,
  val readerBrightness: Float = 0.65f,
  val keepScreenOnMinutes: Int = 0, // 0=跟随系统, 5/10=定时防息屏, -1=常亮
  val fullScreenImmersive: Boolean = false,
  val showBottomStatusBar: Boolean = true,
  val showStatusBarTime: Boolean = true,
  val showStatusBarBattery: Boolean = true,
  val showStatusBarPage: Boolean = true,
  val showStatusBarProgress: Boolean = true,
  val chineseConversionMode: ChineseConversionMode = ChineseConversionMode.ORIGINAL,
  val tapZonePreset: TapZonePreset = TapZonePreset.STANDARD,
  val autoScrollSpeed: Float = 3.0f, // 1.0f ~ 10.0f
  val autoPageIntervalSec: Int = 8, // 2 ~ 30 seconds per page
  val customShelfGroups: List<String> = emptyList()
) {
  val effectiveIndentChars: Int
    get() = if (paragraphIndentEnabled) paragraphIndentChars.coerceIn(0, 12) else 0
  val fontSize: TextUnit get() = fontSizeSp.sp
  val bodyFontWeight: FontWeight get() = FontWeight(fontWeightValue.coerceIn(100, 1000))
  val titleFontWeight: FontWeight get() = FontWeight((fontWeightValue + 200).coerceIn(400, 1000))
  val fontWeightLabel: String
    get() = formatFontWeightLabel(fontWeightValue)
  val lineHeight: TextUnit get() = (fontSizeSp * lineHeightFactor).sp
  val letterSpacing: TextUnit get() = letterSpacingSp.sp
  val marginHorizontal: Dp get() = marginHorizontalDp.dp
  val marginVertical: Dp get() = marginVerticalDp.dp
  val paragraphSpacing: Dp get() = paragraphSpacingDp.dp
  val dialogueColor: Color
    get() = parseColorSafe(dialogueColorHex, DialogueAmber)

  fun effectiveSliderMax(key: String, defaultMax: Float, minAllowed: Float, hardMax: Float): Float {
    val saved = sliderMaxOverrides[key] ?: defaultMax
    return saved.coerceIn(minAllowed, hardMax)
  }

  val activeFontLabel: String
    get() = if (selectedFontId == SYSTEM_FONT_ID) {
      "系统自带"
    } else {
      customFonts.firstOrNull { it.id == selectedFontId }?.displayName ?: "系统自带"
    }

  val activeBodyFontFamily: FontFamily
    get() = CustomFontLoader.resolve(selectedFontId, customFonts, fontWeightValue)

  val activeTitleFontFamily: FontFamily
    get() = CustomFontLoader.resolve(selectedFontId, customFonts, (fontWeightValue + 200).coerceIn(400, 1000))

  val activeFontFamily: FontFamily
    get() = activeBodyFontFamily

  companion object {
    fun formatFontWeightLabel(weight: Int): String {
      val clamped = weight.coerceIn(100, 1000)
      return when {
        clamped <= 250 -> "极细 $clamped"
        clamped <= 350 -> "细体 $clamped"
        clamped <= 450 -> "常规 $clamped"
        clamped <= 550 -> "中等 $clamped"
        clamped <= 650 -> "半粗 $clamped"
        clamped <= 750 -> "粗体 $clamped"
        clamped <= 850 -> "特粗 $clamped"
        else -> "极粗 $clamped"
      }
    }

    fun parseColorSafe(hex: String, fallback: Color = DialogueAmber): Color = try {
      Color(android.graphics.Color.parseColor(hex))
    } catch (e: Exception) {
      fallback
    }
  }
}

object CustomFontLoader {
  private val baseTypefaceCache = ConcurrentHashMap<String, android.graphics.Typeface>()
  private val weightedFamilyCache = ConcurrentHashMap<String, FontFamily>()
  private val inFlightLoads = ConcurrentHashMap<String, CompletableDeferred<android.graphics.Typeface?>>()

  internal var typefaceFactory: (File) -> android.graphics.Typeface? = { file ->
    if (!file.exists()) {
      null
    } else {
      try {
        android.graphics.Typeface.createFromFile(file)
      } catch (_: Exception) {
        null
      }
    }
  }

  private fun createWeightedFamilyFromBase(
    filePath: String,
    base: android.graphics.Typeface,
    weight: Int
  ): FontFamily {
    val clampedWeight = weight.coerceIn(100, 1000)
    val cacheKey = "$filePath#$clampedWeight"
    weightedFamilyCache[cacheKey]?.let { return it }
    val weightedTypeface = try {
      if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        android.graphics.Typeface.create(base, clampedWeight, false)
      } else {
        val style = if (clampedWeight >= 600) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
        android.graphics.Typeface.create(base, style)
      }
    } catch (_: Exception) {
      base
    }
    val family = FontFamily(weightedTypeface)
    return weightedFamilyCache.putIfAbsent(cacheKey, family) ?: family
  }

  fun putCachedTypeface(filePath: String, typeface: android.graphics.Typeface) {
    baseTypefaceCache[filePath] = typeface
  }

  /**
   * Non-blocking cache lookup that performs zero disk I/O.
   * Returns [FontFamily.Default] for system fonts or missing entries, the cached [FontFamily] on hit,
   * or `null` if the font file has not been loaded yet.
   */
  fun getCached(fontId: String, customFonts: List<CustomFontEntry>, weight: Int = 400): FontFamily? {
    if (fontId == SYSTEM_FONT_ID) return FontFamily.Default
    val entry = customFonts.firstOrNull { it.id == fontId } ?: return FontFamily.Default
    return getCachedEntry(entry, weight)
  }

  /**
   * Non-blocking cache lookup for a specific [CustomFontEntry] that performs zero disk I/O.
   */
  fun getCachedEntry(entry: CustomFontEntry, weight: Int = 400): FontFamily? {
    val clampedWeight = weight.coerceIn(100, 1000)
    val cacheKey = "${entry.filePath}#$clampedWeight"
    weightedFamilyCache[cacheKey]?.let { return it }
    val base = baseTypefaceCache[entry.filePath] ?: return null
    return createWeightedFamilyFromBase(entry.filePath, base, clampedWeight)
  }

  private suspend fun loadBaseTypefaceAsync(
    filePath: String,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
  ): android.graphics.Typeface? {
    baseTypefaceCache[filePath]?.let { return it }

    val newDeferred = CompletableDeferred<android.graphics.Typeface?>()
    val existing = inFlightLoads.putIfAbsent(filePath, newDeferred)
    if (existing != null) {
      return existing.await()
    }

    return try {
      val loaded = withContext(ioDispatcher) {
        typefaceFactory(File(filePath))
      }
      if (loaded != null && inFlightLoads[filePath] === newDeferred) {
        baseTypefaceCache[filePath] = loaded
      }
      newDeferred.complete(loaded)
      loaded
    } catch (t: Throwable) {
      newDeferred.complete(null)
      null
    } finally {
      inFlightLoads.remove(filePath, newDeferred)
    }
  }

  suspend fun resolveAsync(
    fontId: String,
    customFonts: List<CustomFontEntry>,
    weight: Int = 400,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
  ): FontFamily {
    if (fontId == SYSTEM_FONT_ID) return FontFamily.Default
    val entry = customFonts.firstOrNull { it.id == fontId } ?: return FontFamily.Default
    return resolveEntryAsync(entry, weight, ioDispatcher)
  }

  suspend fun resolveEntryAsync(
    entry: CustomFontEntry,
    weight: Int = 400,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
  ): FontFamily {
    getCachedEntry(entry, weight)?.let { return it }
    val base = loadBaseTypefaceAsync(entry.filePath, ioDispatcher) ?: return FontFamily.Default
    return createWeightedFamilyFromBase(entry.filePath, base, weight)
  }

  /**
   * Non-blocking lookup returning the cached [FontFamily] or [FontFamily.Default] without disk I/O.
   */
  fun resolve(fontId: String, customFonts: List<CustomFontEntry>, weight: Int = 400): FontFamily {
    return getCached(fontId, customFonts, weight) ?: FontFamily.Default
  }

  /**
   * Non-blocking lookup returning the cached [FontFamily] or [FontFamily.Default] without disk I/O.
   */
  fun resolveEntry(entry: CustomFontEntry, weight: Int = 400): FontFamily {
    return getCachedEntry(entry, weight) ?: FontFamily.Default
  }

  fun evict(filePath: String) {
    inFlightLoads.remove(filePath)
    baseTypefaceCache.remove(filePath)
    val prefix = "$filePath#"
    weightedFamilyCache.keys.removeIf { it.startsWith(prefix) }
  }

  fun clearAll() {
    inFlightLoads.clear()
    baseTypefaceCache.clear()
    weightedFamilyCache.clear()
  }

  fun isValidFontHeader(header: ByteArray): Boolean {
    if (header.size < 4) return false
    val b0 = header[0].toInt() and 0xFF
    val b1 = header[1].toInt() and 0xFF
    val b2 = header[2].toInt() and 0xFF
    val b3 = header[3].toInt() and 0xFF
    val sig = String(header.copyOfRange(0, 4), Charsets.US_ASCII)
    val isTrueType = (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00)
    return isTrueType || sig == "OTTO" || sig == "true" || sig == "typ1" || sig == "ttcf"
  }
}

@Composable
fun rememberResolvedFontFamily(
  fontId: String,
  customFonts: List<CustomFontEntry>,
  weight: Int = 400
): FontFamily {
  val entry = if (fontId == SYSTEM_FONT_ID) null else customFonts.firstOrNull { it.id == fontId }
  val cached = if (entry == null) FontFamily.Default else CustomFontLoader.getCachedEntry(entry, weight)
  val fontFamily by produceState(
    initialValue = cached ?: FontFamily.Default,
    key1 = fontId,
    key2 = entry?.filePath,
    key3 = weight
  ) {
    if (entry == null) {
      value = FontFamily.Default
    } else if (cached != null) {
      value = cached
    } else {
      value = CustomFontLoader.resolveEntryAsync(entry, weight)
    }
  }
  return fontFamily
}

@Composable
fun rememberResolvedFontEntry(
  entry: CustomFontEntry,
  weight: Int = 400
): FontFamily {
  val cached = CustomFontLoader.getCachedEntry(entry, weight)
  val fontFamily by produceState(
    initialValue = cached ?: FontFamily.Default,
    key1 = entry.filePath,
    key2 = weight
  ) {
    value = cached ?: CustomFontLoader.resolveEntryAsync(entry, weight)
  }
  return fontFamily
}

data class UserProfile(
  val nickname: String = "知书漫行者",
  val motto: String = "静水流深，读书明心。",
  val avatarSeed: String = "Reader1",
  val dailyGoalMinutes: Int = 30,
  val yearlyGoalBooks: Int = 12,
  val notificationEnabled: Boolean = false,
  val reminderTime: String = "21:00"
)

class PreferencesManager(context: Context) {
  companion object {
    const val READER_PREFS_NAME = "reader_life_prefs"
    const val PRIVACY_LOCK_PREFS_NAME = "privacy_lock_prefs"
  }

  private val prefs: SharedPreferences = context.getSharedPreferences(READER_PREFS_NAME, Context.MODE_PRIVATE)
  private val privacyLockPrefs: SharedPreferences = context.getSharedPreferences(PRIVACY_LOCK_PREFS_NAME, Context.MODE_PRIVATE)

  fun loadSettings(validateFiles: Boolean = true): ReaderSettings {
    val appThemeStr = prefs.getString("app_theme_mode", AppThemeMode.SYSTEM.name) ?: AppThemeMode.SYSTEM.name
    val appUiStyleStr = prefs.getString("app_ui_style", AppUiStyle.APPLE_LIQUID_GLASS.name) ?: AppUiStyle.APPLE_LIQUID_GLASS.name
    val themeStr = prefs.getString("reader_theme", ReaderTheme.PARCHMENT.name) ?: ReaderTheme.PARCHMENT.name
    val pageTurnStr = prefs.getString("page_turn_mode", PageTurnMode.SIMULATION.name) ?: PageTurnMode.SIMULATION.name
    val rulesJson = prefs.getString("speaker_color_rules", null)
    val decodedCustomFonts = decodeCustomFonts(prefs.getString("custom_fonts_json", null))
    val customFonts = if (validateFiles) {
      decodedCustomFonts.filter { File(it.filePath).exists() }
    } else {
      decodedCustomFonts
    }
    val savedFontId = prefs.getString("selected_font_id", SYSTEM_FONT_ID) ?: SYSTEM_FONT_ID
    val validFontId = if (savedFontId == SYSTEM_FONT_ID || customFonts.any { it.id == savedFontId }) {
      savedFontId
    } else {
      SYSTEM_FONT_ID
    }

    return ReaderSettings(
      appThemeMode = try { AppThemeMode.valueOf(appThemeStr) } catch (e: Exception) { AppThemeMode.SYSTEM },
      appUiStyle = try { AppUiStyle.valueOf(appUiStyleStr) } catch (e: Exception) { AppUiStyle.APPLE_LIQUID_GLASS },
      fontSizeSp = prefs.getFloat("font_size", 18f).coerceIn(10f, 120f),
      fontWeightValue = prefs.getInt("font_weight", 400).coerceIn(100, 1000),
      lineHeightFactor = prefs.getFloat("line_height_factor", 1.7f).coerceIn(1.0f, 6.0f),
      letterSpacingSp = prefs.getFloat("letter_spacing", 0.5f).coerceIn(0f, 20f),
      marginHorizontalDp = prefs.getFloat("margin_horizontal", 20f).coerceIn(4f, 120f),
      marginVerticalDp = prefs.getFloat("margin_vertical", 16f).coerceIn(4f, 120f),
      theme = try { ReaderTheme.valueOf(themeStr) } catch (e: Exception) { ReaderTheme.PARCHMENT },
      customWatermarkPath = prefs.getString("custom_watermark_path", null),
      watermarkAlpha = prefs.getFloat("watermark_alpha", 0.14f).coerceIn(0.02f, 1.0f),
      selectedFontId = validFontId,
      customFonts = customFonts,
      pageTurnMode = try { PageTurnMode.valueOf(pageTurnStr) } catch (e: Exception) { PageTurnMode.SIMULATION },
      dialogueHighlightEnabled = prefs.getBoolean("dialogue_enabled", true),
      dialogueColorHex = prefs.getString("dialogue_color", "#D97706") ?: "#D97706",
      cycleSpeakerColors = prefs.getBoolean("cycle_speaker", true),
      speakerColorRules = decodeSpeakerRules(rulesJson),
      sliderMaxOverrides = decodeSliderMaxOverrides(prefs.getString("slider_max_overrides_json", null)),
      volumeKeyPagingEnabled = prefs.getBoolean("volume_paging", true),
      tapToTurnPageEnabled = prefs.getBoolean("tap_paging", true),
      characterShortcutMode = try {
        CharacterShortcutMode.valueOf(
          prefs.getString("character_shortcut_mode", CharacterShortcutMode.MODIFIER_REQUIRED.name)
            ?: CharacterShortcutMode.MODIFIER_REQUIRED.name
        )
      } catch (_: Exception) {
        CharacterShortcutMode.MODIFIER_REQUIRED
      },
      paragraphIndentEnabled = prefs.getBoolean("paragraph_indent_enabled", true),
      paragraphIndentChars = prefs.getInt("paragraph_indent_chars", 2).coerceIn(0, 12),
      paragraphSpacingDp = prefs.getFloat("paragraph_spacing_dp", 8f).coerceIn(0f, 48f),
      comicReadingMode = try {
        ComicReadingMode.valueOf(prefs.getString("comic_reading_mode", ComicReadingMode.WEBTOON.name) ?: ComicReadingMode.WEBTOON.name)
      } catch (_: Exception) {
        ComicReadingMode.WEBTOON
      },
      comicDarkBackground = prefs.getBoolean("comic_dark_background", true),
      useSystemBrightness = prefs.getBoolean("use_system_brightness", true),
      readerBrightness = prefs.getFloat("reader_brightness", 0.65f).coerceIn(0.02f, 1.0f),
      keepScreenOnMinutes = prefs.getInt("keep_screen_on_minutes", 0),
      fullScreenImmersive = prefs.getBoolean("full_screen_immersive", false),
      showBottomStatusBar = prefs.getBoolean("show_bottom_status_bar", true),
      showStatusBarTime = prefs.getBoolean("show_status_bar_time", true),
      showStatusBarBattery = prefs.getBoolean("show_status_bar_battery", true),
      showStatusBarPage = prefs.getBoolean("show_status_bar_page", true),
      showStatusBarProgress = prefs.getBoolean("show_status_bar_progress", true),
      chineseConversionMode = try {
        ChineseConversionMode.valueOf(
          prefs.getString("chinese_conversion_mode", ChineseConversionMode.ORIGINAL.name)
            ?: ChineseConversionMode.ORIGINAL.name
        )
      } catch (_: Exception) {
        ChineseConversionMode.ORIGINAL
      },
      tapZonePreset = try {
        TapZonePreset.valueOf(
          prefs.getString("tap_zone_preset", TapZonePreset.STANDARD.name)
            ?: TapZonePreset.STANDARD.name
        )
      } catch (_: Exception) {
        TapZonePreset.STANDARD
      },
      autoScrollSpeed = prefs.getFloat("auto_scroll_speed", 3.0f).coerceIn(1f, 10f),
      autoPageIntervalSec = prefs.getInt("auto_page_interval_sec", 8).coerceIn(2, 30),
      customShelfGroups = decodeStringList(prefs.getString("custom_shelf_groups_json", null))
    )
  }

  fun saveSettings(settings: ReaderSettings) {
    prefs.edit()
      .putString("app_theme_mode", settings.appThemeMode.name)
      .putString("app_ui_style", settings.appUiStyle.name)
      .putFloat("font_size", settings.fontSizeSp)
      .putInt("font_weight", settings.fontWeightValue)
      .putFloat("line_height_factor", settings.lineHeightFactor)
      .putFloat("letter_spacing", settings.letterSpacingSp)
      .putFloat("margin_horizontal", settings.marginHorizontalDp)
      .putFloat("margin_vertical", settings.marginVerticalDp)
      .putString("reader_theme", settings.theme.name)
      .putString("custom_watermark_path", settings.customWatermarkPath)
      .putFloat("watermark_alpha", settings.watermarkAlpha)
      .putString("selected_font_id", settings.selectedFontId)
      .putString("custom_fonts_json", encodeCustomFonts(settings.customFonts))
      .putString("page_turn_mode", settings.pageTurnMode.name)
      .putBoolean("dialogue_enabled", settings.dialogueHighlightEnabled)
      .putString("dialogue_color", settings.dialogueColorHex)
      .putBoolean("cycle_speaker", settings.cycleSpeakerColors)
      .putString("speaker_color_rules", encodeSpeakerRules(settings.speakerColorRules))
      .putString("slider_max_overrides_json", encodeSliderMaxOverrides(settings.sliderMaxOverrides))
      .putBoolean("volume_paging", settings.volumeKeyPagingEnabled)
      .putBoolean("tap_paging", settings.tapToTurnPageEnabled)
      .putString("character_shortcut_mode", settings.characterShortcutMode.name)
      .putBoolean("paragraph_indent_enabled", settings.paragraphIndentEnabled)
      .putInt("paragraph_indent_chars", settings.paragraphIndentChars.coerceIn(0, 12))
      .putFloat("paragraph_spacing_dp", settings.paragraphSpacingDp.coerceIn(0f, 48f))
      .putString("comic_reading_mode", settings.comicReadingMode.name)
      .putBoolean("comic_dark_background", settings.comicDarkBackground)
      .putBoolean("use_system_brightness", settings.useSystemBrightness)
      .putFloat("reader_brightness", settings.readerBrightness.coerceIn(0.02f, 1.0f))
      .putInt("keep_screen_on_minutes", settings.keepScreenOnMinutes)
      .putBoolean("full_screen_immersive", settings.fullScreenImmersive)
      .putBoolean("show_bottom_status_bar", settings.showBottomStatusBar)
      .putBoolean("show_status_bar_time", settings.showStatusBarTime)
      .putBoolean("show_status_bar_battery", settings.showStatusBarBattery)
      .putBoolean("show_status_bar_page", settings.showStatusBarPage)
      .putBoolean("show_status_bar_progress", settings.showStatusBarProgress)
      .putString("chinese_conversion_mode", settings.chineseConversionMode.name)
      .putString("tap_zone_preset", settings.tapZonePreset.name)
      .putFloat("auto_scroll_speed", settings.autoScrollSpeed.coerceIn(1f, 10f))
      .putInt("auto_page_interval_sec", settings.autoPageIntervalSec.coerceIn(2, 30))
      .putString("custom_shelf_groups_json", encodeStringList(settings.customShelfGroups))
      .apply()
  }

  fun loadPrivacyLockConfig(): PrivacyLockConfig {
    migrateLegacyPrivacyLockPrefsIfNeeded()
    val storedHash = privacyLockPrefs.getString("privacy_pin_hash", "") ?: ""
    val defaultVersion = if (PinSecurityManager.isV2Hash(storedHash)) {
      PinSecurityManager.CURRENT_HASH_VERSION
    } else {
      PinSecurityManager.LEGACY_HASH_VERSION
    }
    return PrivacyLockConfig(
      enabled = privacyLockPrefs.getBoolean("privacy_lock_enabled", false),
      biometricEnabled = privacyLockPrefs.getBoolean("privacy_biometric_enabled", true),
      pinSalt = privacyLockPrefs.getString("privacy_pin_salt", "") ?: "",
      pinHash = storedHash,
      pinVersion = privacyLockPrefs.getInt("privacy_pin_version", defaultVersion),
      failedPinAttempts = privacyLockPrefs.getInt("privacy_failed_pin_attempts", 0).coerceAtLeast(0),
      lockoutUntilMillis = privacyLockPrefs.getLong("privacy_lockout_until_millis", 0L).coerceAtLeast(0L)
    )
  }

  fun savePrivacyLockConfig(config: PrivacyLockConfig) {
    val resolvedVersion = if (config.pinHash.isNotBlank()) {
      if (PinSecurityManager.isV2Hash(config.pinHash)) {
        PinSecurityManager.CURRENT_HASH_VERSION
      } else {
        config.pinVersion
      }
    } else {
      PinSecurityManager.CURRENT_HASH_VERSION
    }
    privacyLockPrefs.edit()
      .putBoolean("privacy_lock_enabled", config.enabled)
      .putBoolean("privacy_biometric_enabled", config.biometricEnabled)
      .putString("privacy_pin_salt", config.pinSalt)
      .putString("privacy_pin_hash", config.pinHash)
      .putInt("privacy_pin_version", resolvedVersion)
      .putInt("privacy_failed_pin_attempts", config.failedPinAttempts.coerceAtLeast(0))
      .putLong("privacy_lockout_until_millis", config.lockoutUntilMillis.coerceAtLeast(0L))
      .apply()
    scrubLegacyPrivacyKeysFromGeneralPrefs()
  }

  private fun migrateLegacyPrivacyLockPrefsIfNeeded() {
    val hasLegacyKeys = prefs.contains("privacy_lock_enabled") ||
      prefs.contains("privacy_biometric_enabled") ||
      prefs.contains("privacy_pin_salt") ||
      prefs.contains("privacy_pin_hash")
    if (!hasLegacyKeys) return

    if (!privacyLockPrefs.contains("privacy_lock_enabled") && !privacyLockPrefs.contains("privacy_pin_hash")) {
      val legacyHash = prefs.getString("privacy_pin_hash", "") ?: ""
      val legacyVersion = if (PinSecurityManager.isV2Hash(legacyHash)) {
        PinSecurityManager.CURRENT_HASH_VERSION
      } else {
        PinSecurityManager.LEGACY_HASH_VERSION
      }
      privacyLockPrefs.edit()
        .putBoolean("privacy_lock_enabled", prefs.getBoolean("privacy_lock_enabled", false))
        .putBoolean("privacy_biometric_enabled", prefs.getBoolean("privacy_biometric_enabled", true))
        .putString("privacy_pin_salt", prefs.getString("privacy_pin_salt", "") ?: "")
        .putString("privacy_pin_hash", legacyHash)
        .putInt("privacy_pin_version", legacyVersion)
        .putInt("privacy_failed_pin_attempts", 0)
        .putLong("privacy_lockout_until_millis", 0L)
        .apply()
    }
    scrubLegacyPrivacyKeysFromGeneralPrefs()
  }

  private fun scrubLegacyPrivacyKeysFromGeneralPrefs() {
    if (prefs.contains("privacy_lock_enabled") ||
      prefs.contains("privacy_biometric_enabled") ||
      prefs.contains("privacy_pin_salt") ||
      prefs.contains("privacy_pin_hash")
    ) {
      prefs.edit()
        .remove("privacy_lock_enabled")
        .remove("privacy_biometric_enabled")
        .remove("privacy_pin_salt")
        .remove("privacy_pin_hash")
        .apply()
    }
  }

  fun loadProfile(): UserProfile {
    return UserProfile(
      nickname = prefs.getString("profile_nickname", "知书漫行者") ?: "知书漫行者",
      motto = prefs.getString("profile_motto", "静水流深，读书明心。") ?: "静水流深，读书明心。",
      avatarSeed = prefs.getString("profile_avatar", "Reader1") ?: "Reader1",
      dailyGoalMinutes = prefs.getInt("goal_daily_minutes", 30),
      yearlyGoalBooks = prefs.getInt("goal_yearly_books", 12),
      notificationEnabled = prefs.getBoolean("notif_enabled", false),
      reminderTime = prefs.getString("reminder_time", "21:00") ?: "21:00"
    )
  }

  fun saveProfile(profile: UserProfile) {
    prefs.edit()
      .putString("profile_nickname", profile.nickname)
      .putString("profile_motto", profile.motto)
      .putString("profile_avatar", profile.avatarSeed)
      .putInt("goal_daily_minutes", profile.dailyGoalMinutes)
      .putInt("goal_yearly_books", profile.yearlyGoalBooks)
      .putBoolean("notif_enabled", profile.notificationEnabled)
      .putString("reminder_time", profile.reminderTime)
      .apply()
  }

  fun loadLastBackupTimeMillis(): Long {
    return prefs.getLong("last_backup_time_millis", 0L)
  }

  fun saveLastBackupTimeMillis(timestampMillis: Long) {
    prefs.edit().putLong("last_backup_time_millis", timestampMillis).apply()
  }

  private fun encodeSpeakerRules(rules: Map<String, String>): String {
    val json = JSONObject()
    rules.forEach { (k, v) -> json.put(k, v) }
    return json.toString()
  }

  private fun decodeSpeakerRules(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
      val json = JSONObject(raw)
      val map = linkedMapOf<String, String>()
      val keys = json.keys()
      while (keys.hasNext()) {
        val key = keys.next()
        map[key] = json.optString(key, "#D97706")
      }
      map
    } catch (e: Exception) {
      emptyMap()
    }
  }

  private fun encodeCustomFonts(fonts: List<CustomFontEntry>): String {
    val arr = JSONArray()
    fonts.forEach { f ->
      arr.put(JSONObject().apply {
        put("id", f.id)
        put("displayName", f.displayName)
        put("filePath", f.filePath)
      })
    }
    return arr.toString()
  }

  private fun decodeCustomFonts(raw: String?): List<CustomFontEntry> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
      val arr = JSONArray(raw)
      val list = mutableListOf<CustomFontEntry>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val id = obj.optString("id")
        val name = obj.optString("displayName")
        val path = obj.optString("filePath")
        if (id.isNotBlank() && name.isNotBlank() && path.isNotBlank()) {
          list.add(CustomFontEntry(id, name, path))
        }
      }
      list
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun encodeSliderMaxOverrides(overrides: Map<String, Float>): String {
    val json = JSONObject()
    overrides.forEach { (k, v) -> json.put(k, v.toDouble()) }
    return json.toString()
  }

  private fun decodeSliderMaxOverrides(raw: String?): Map<String, Float> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
      val json = JSONObject(raw)
      val map = linkedMapOf<String, Float>()
      val keys = json.keys()
      while (keys.hasNext()) {
        val key = keys.next()
        val v = json.optDouble(key, Double.NaN)
        if (!v.isNaN() && v.isFinite()) {
          map[key] = v.toFloat()
        }
      }
      map
    } catch (_: Exception) {
      emptyMap()
    }
  }

  private fun encodeStringList(items: List<String>): String {
    val arr = JSONArray()
    items.distinct().forEach { if (it.isNotBlank()) arr.put(it) }
    return arr.toString()
  }

  private fun decodeStringList(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val v = arr.optString(i).trim()
          if (v.isNotEmpty() && v !in this) add(v)
        }
      }
    } catch (_: Exception) {
      emptyList()
    }
  }
}

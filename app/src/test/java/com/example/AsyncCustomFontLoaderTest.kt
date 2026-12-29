package com.example

import android.app.Application
import android.graphics.Typeface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontFamily
import androidx.test.core.app.ApplicationProvider
import com.example.preferences.CustomFontEntry
import com.example.preferences.CustomFontLoader
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.ReaderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AsyncCustomFontLoaderTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var application: Application
  private lateinit var tempDir: File

  @Before
  fun setUp() {
    application = ApplicationProvider.getApplicationContext()
    tempDir = File(application.cacheDir, "async_font_test_${System.nanoTime()}").apply { mkdirs() }
    CustomFontLoader.clearAll()
    CustomFontLoader.typefaceFactory = { file -> Typeface.createFromFile(file) }
  }

  @After
  fun tearDown() {
    CustomFontLoader.typefaceFactory = { file -> Typeface.createFromFile(file) }
    CustomFontLoader.clearAll()
    tempDir.deleteRecursively()
  }

  @Test
  fun `loadSettings with validateFiles false skips disk pruning and preserves entries`() {
    val prefs = PreferencesManager(application)
    val missingPath = File(tempDir, "does_not_exist.ttf").absolutePath
    val missingFont = CustomFontEntry(
      id = "font_missing",
      displayName = "缺失字体",
      filePath = missingPath
    )
    prefs.saveSettings(
      ReaderSettings(
        selectedFontId = missingFont.id,
        customFonts = listOf(missingFont)
      )
    )

    // validateFiles = false returns saved entries immediately without disk pruning
    val deferred = prefs.loadSettings(validateFiles = false)
    assertEquals(1, deferred.customFonts.size)
    assertEquals(missingFont.id, deferred.selectedFontId)

    // validateFiles = true prunes missing files and resets selectedFontId
    val validated = prefs.loadSettings(validateFiles = true)
    assertTrue(validated.customFonts.isEmpty())
    assertEquals("SYSTEM", validated.selectedFontId)
  }

  @Test
  fun `ReaderViewModel init prunes missing custom fonts asynchronously on ioDispatcher`() {
    val prefs = PreferencesManager(application)
    val missingPath = File(tempDir, "deleted_font.ttf").absolutePath
    val missingFont = CustomFontEntry(
      id = "font_deleted_on_disk",
      displayName = "已删除字体",
      filePath = missingPath
    )
    prefs.saveSettings(
      ReaderSettings(
        selectedFontId = missingFont.id,
        customFonts = listOf(missingFont)
      )
    )

    val viewModel = ReaderViewModel(application)
    val deadline = System.currentTimeMillis() + 5_000L
    while (System.currentTimeMillis() < deadline && viewModel.readerSettings.value.customFonts.isNotEmpty()) {
      Thread.sleep(20)
    }

    assertTrue(
      "ViewModel init should prune missing font in background",
      viewModel.readerSettings.value.customFonts.isEmpty()
    )
    assertEquals("SYSTEM", viewModel.readerSettings.value.selectedFontId)
  }

  @Test
  fun `CustomFontLoader deduplicates concurrent loads and handles parallel evict without errors`(): Unit = runBlocking {
    val fontFile = File(tempDir, "sample.ttf").apply {
      writeBytes(byteArrayOf(0x00, 0x01, 0x00, 0x00, 1, 2, 3, 4))
    }
    val entry = CustomFontEntry(id = "font_concurrent", displayName = "并发字体", filePath = fontFile.absolutePath)

    val factoryCalls = AtomicInteger(0)
    CustomFontLoader.typefaceFactory = { _ ->
      factoryCalls.incrementAndGet()
      Thread.sleep(40)
      Typeface.SERIF
    }

    // Non-blocking resolve/getCached must NOT invoke typefaceFactory on cache miss
    assertNull(CustomFontLoader.getCachedEntry(entry))
    assertEquals(FontFamily.Default, CustomFontLoader.resolveEntry(entry))
    assertEquals("Non-blocking resolve must not trigger disk parse", 0, factoryCalls.get())

    // Concurrent resolveEntryAsync calls for the same path should coalesce to a single factory invocation
    val results = (1..8).map {
      async(Dispatchers.Default) {
        CustomFontLoader.resolveEntryAsync(entry)
      }
    }.awaitAll()

    assertTrue(results.all { it != FontFamily.Default })
    assertEquals("Concurrent loads should deduplicate to 1 parse", 1, factoryCalls.get())
    assertNotNull("Loaded font should now be in cache", CustomFontLoader.getCachedEntry(entry))

    // Parallel evict/clearAll + resolveAsync should not throw ConcurrentModificationException
    val stressJobs = (1..12).map { i ->
      async(Dispatchers.Default) {
        if (i % 3 == 0) {
          CustomFontLoader.evict(fontFile.absolutePath)
        } else {
          CustomFontLoader.resolveEntryAsync(entry)
        }
      }
    }
    stressJobs.awaitAll()
  }

  @Test
  fun `SettingsScreen font picker uses lazy list and renders with many custom fonts`() {
    val customFonts = (1..15).map { idx ->
      val f = File(tempDir, "custom_$idx.ttf").apply {
        writeBytes(byteArrayOf(0x00, 0x01, 0x00, 0x00))
      }
      CustomFontEntry(id = "custom_$idx", displayName = "测试自定义字体_$idx", filePath = f.absolutePath)
    }
    val prefs = PreferencesManager(application)
    prefs.saveSettings(ReaderSettings(customFonts = customFonts))

    val factoryCalls = AtomicInteger(0)
    CustomFontLoader.typefaceFactory = { _ ->
      factoryCalls.incrementAndGet()
      Typeface.DEFAULT
    }

    val viewModel = ReaderViewModel(application)
    composeTestRule.setContent {
      ReaderLifeTheme {
        SettingsScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    // Initial SettingsScreen render should not eagerly parse all 15 fonts
    assertTrue("Expected lazy font loading, got ${factoryCalls.get()} calls", factoryCalls.get() < customFonts.size)
  }
}

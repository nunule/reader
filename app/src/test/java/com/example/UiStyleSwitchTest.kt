package com.example

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.backup.RestoreMode
import com.example.data.AppDatabase
import com.example.data.DatabaseMigrations
import com.example.preferences.AppUiStyle
import com.example.preferences.PreferencesManager
import com.example.preferences.ReaderSettings
import com.example.preferences.UserProfile
import com.example.ui.components.PixelBottomNavBar
import com.example.ui.components.UiStyleSelectorSection
import com.example.ui.theme.LocalAppUiStyle
import com.example.ui.theme.ReaderLifeTheme
import com.example.ui.theme.md_theme_light_primary
import com.example.ui.theme.pixel_light_primary
import com.example.ui.theme.pixel_light_primaryContainer
import com.example.viewmodel.NavigationTab
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class UiStyleSwitchTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var prefsManager: PreferencesManager

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
      .build()
    prefsManager = PreferencesManager(context)
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun preferencesManager_persistsAndRestoresPixelUiStyle() {
    prefsManager.saveSettings(ReaderSettings(appUiStyle = AppUiStyle.PIXEL_MATERIAL_YOU))
    val loadedPixel = prefsManager.loadSettings()
    assertEquals(AppUiStyle.PIXEL_MATERIAL_YOU, loadedPixel.appUiStyle)

    prefsManager.saveSettings(ReaderSettings(appUiStyle = AppUiStyle.APPLE_LIQUID_GLASS))
    val loadedApple = prefsManager.loadSettings()
    assertEquals(AppUiStyle.APPLE_LIQUID_GLASS, loadedApple.appUiStyle)
  }

  @Test
  fun backupManager_preservesAppUiStyleAcrossExportAndRestore() = runBlocking {
    val exportedBytes = ByteArrayOutputStream().use { baos ->
      BackupManager.exportFullBackup(
        context = context,
        database = database,
        settings = ReaderSettings(appUiStyle = AppUiStyle.PIXEL_MATERIAL_YOU),
        profile = UserProfile(nickname = "PixelReader"),
        outputStream = baos
      )
      baos.toByteArray()
    }

    // Reset local preference to Apple before restoring backup
    prefsManager.saveSettings(ReaderSettings(appUiStyle = AppUiStyle.APPLE_LIQUID_GLASS))
    assertEquals(AppUiStyle.APPLE_LIQUID_GLASS, prefsManager.loadSettings().appUiStyle)

    val restoreResult = BackupManager.restoreFullBackup(
      context = context,
      database = database,
      prefsManager = prefsManager,
      inputStream = ByteArrayInputStream(exportedBytes),
      mode = RestoreMode.REPLACE_ALL
    )

    assertEquals(AppUiStyle.PIXEL_MATERIAL_YOU, restoreResult.updatedSettings.appUiStyle)
    assertEquals(AppUiStyle.PIXEL_MATERIAL_YOU, prefsManager.loadSettings().appUiStyle)
  }

  @Test
  fun readerLifeTheme_providesDistinctPixelMaterialYouPaletteAndLocalStyle() {
    var observedStyle: AppUiStyle? = null
    var observedPrimary: Color? = null
    var observedPrimaryContainer: Color? = null

    composeTestRule.setContent {
      ReaderLifeTheme(darkTheme = false, uiStyle = AppUiStyle.PIXEL_MATERIAL_YOU) {
        observedStyle = LocalAppUiStyle.current
        observedPrimary = MaterialTheme.colorScheme.primary
        observedPrimaryContainer = MaterialTheme.colorScheme.primaryContainer
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(AppUiStyle.PIXEL_MATERIAL_YOU, observedStyle)
    assertEquals(pixel_light_primary, observedPrimary)
    assertEquals(pixel_light_primaryContainer, observedPrimaryContainer)
    assertNotEquals(md_theme_light_primary, observedPrimary)
  }

  @Test
  fun pixelBottomNavBar_displaysAllTabsAndSwitchesSelection() {
    var selectedTab by mutableStateOf(NavigationTab.BOOKSHELF)

    composeTestRule.setContent {
      ReaderLifeTheme(darkTheme = false, uiStyle = AppUiStyle.PIXEL_MATERIAL_YOU) {
        PixelBottomNavBar(
          currentTab = selectedTab,
          onSelectTab = { selectedTab = it }
        )
      }
    }

    composeTestRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_bookshelf").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_stats").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_settings").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_stats").performClick()
    composeTestRule.waitForIdle()
    assertEquals(NavigationTab.STATS, selectedTab)

    composeTestRule.onNodeWithTag("nav_tab_settings").performClick()
    composeTestRule.waitForIdle()
    assertEquals(NavigationTab.SETTINGS, selectedTab)
  }

  @Test
  fun uiStyleSelectorSection_switchesBetweenAppleAndPixelStyles() {
    var activeStyle by mutableStateOf(AppUiStyle.APPLE_LIQUID_GLASS)

    composeTestRule.setContent {
      ReaderLifeTheme(darkTheme = false, uiStyle = activeStyle) {
        UiStyleSelectorSection(
          selectedStyle = activeStyle,
          onSelectStyle = { activeStyle = it }
        )
      }
    }

    composeTestRule.onNodeWithTag("ui_style_apple_liquid_glass").assertIsDisplayed().assertIsSelected()
    composeTestRule.onNodeWithTag("ui_style_pixel_material_you").assertIsDisplayed()

    composeTestRule.onNodeWithTag("ui_style_pixel_material_you").performClick()
    composeTestRule.waitForIdle()

    assertEquals(AppUiStyle.PIXEL_MATERIAL_YOU, activeStyle)
    composeTestRule.onNodeWithTag("ui_style_pixel_material_you").assertIsSelected()
  }
}

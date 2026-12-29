package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.parser.PdfPageBitmapCache
import com.example.preferences.AppThemeMode
import com.example.preferences.AppUiStyle
import com.example.ui.components.EpubImageCache
import com.example.ui.components.LiquidGlassBottomBar
import com.example.ui.components.PixelBottomNavBar
import com.example.ui.components.PrivacyLockOverlay
import com.example.ui.screens.BookshelfScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.theme.LocalAppUiStyle
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.NavigationTab
import com.example.viewmodel.ReaderViewModel
import java.io.File

class MainActivity : ComponentActivity() {
  private val viewModel: ReaderViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    EpubImageCache.configureAllowedRoot(File(filesDir, "epub_images"))
    PdfPageBitmapCache.configureAllowedRoot(File(filesDir, "pdf_books"))
    applyWindowSecureFlag(viewModel.privacyLockConfig.value.enabled)
    lifecycleScope.launch {
      viewModel.privacyLockConfig.collect { config ->
        applyWindowSecureFlag(config.enabled)
      }
    }
    enableEdgeToEdge()
    setContent {
      val settings by viewModel.readerSettings.collectAsState()
      val darkTheme = when (settings.appThemeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
      }
      LaunchedEffect(darkTheme) {
        val barStyle = if (darkTheme) {
          SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
          SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(
          statusBarStyle = barStyle,
          navigationBarStyle = barStyle
        )
      }
      ReaderLifeTheme(darkTheme = darkTheme, uiStyle = settings.appUiStyle) {
        ReaderLifeApp(viewModel = viewModel)
      }
    }
  }

  private fun applyWindowSecureFlag(secure: Boolean) {
    if (secure) {
      window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
      window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
  }

  override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) {
      viewModel.onAppBackgrounded()
    }
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (viewModel.isAppLocked.value) {
      return super.dispatchKeyEvent(event)
    }
    if (event.action == KeyEvent.ACTION_DOWN &&
      viewModel.activeBook.value != null &&
      viewModel.readerSettings.value.volumeKeyPagingEnabled
    ) {
      if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
        viewModel.turnPage(forward = true)
        return true
      } else if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
        viewModel.turnPage(forward = false)
        return true
      }
    }
    return super.dispatchKeyEvent(event)
  }
}

@Composable
fun ReaderLifeApp(viewModel: ReaderViewModel) {
  val currentTab by viewModel.currentTab.collectAsState()
  val activeBook by viewModel.activeBook.collectAsState()
  val isAppLocked by viewModel.isAppLocked.collectAsState()
  val lockConfig by viewModel.privacyLockConfig.collectAsState()
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(Unit) {
    viewModel.uiMessages.collect { msg ->
      snackbarHostState.showSnackbar(msg.text)
    }
  }

  val showPrivacyLock = isAppLocked && lockConfig.enabled && lockConfig.hasPinConfigured

  Box(modifier = Modifier.fillMaxSize()) {
    if (showPrivacyLock) {
      // Full-screen Privacy Lock Overlay (PIN + Native Biometrics)
      // Conditionally composed to isolate background screens from TalkBack and keyboard focus
      PrivacyLockOverlay(
        biometricEnabled = lockConfig.biometricEnabled,
        onVerifyPin = { pin -> viewModel.verifyPrivacyPinAsync(pin).isSuccess },
        onUnlocked = { viewModel.unlockApp() },
        lockoutUntilMillis = lockConfig.lockoutUntilMillis,
        onVerifyPinResult = { pin -> viewModel.verifyPrivacyPinAsync(pin) },
        onResetLockAfterKeystoreError = { viewModel.resetPrivacyLockAfterKeystoreInvalidation() },
        modifier = Modifier.fillMaxSize()
      )
    } else if (activeBook != null) {
      ReaderScreen(
        viewModel = viewModel,
        book = activeBook!!,
        modifier = Modifier.fillMaxSize()
      )
    } else {
      Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
          targetState = currentTab,
          transitionSpec = { fadeIn() togetherWith fadeOut() },
          label = "main_tab_content",
          modifier = Modifier.fillMaxSize()
        ) { tab ->
          when (tab) {
            NavigationTab.BOOKSHELF -> BookshelfScreen(viewModel = viewModel)
            NavigationTab.STATS -> StatsScreen(viewModel = viewModel)
            NavigationTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
          }
        }

        val isPixel = LocalAppUiStyle.current == AppUiStyle.PIXEL_MATERIAL_YOU

        // Snackbar positioned cleanly above the active bottom bar
        SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = if (isPixel) 92.dp else 88.dp)
        ) { data ->
          Snackbar(
            snackbarData = data,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary
          )
        }

        // Switch between Apple Liquid Glass floating dock and Google Pixel Material You NavigationBar
        if (isPixel) {
          PixelBottomNavBar(
            currentTab = currentTab,
            onSelectTab = { viewModel.setTab(it) },
            modifier = Modifier.align(Alignment.BottomCenter)
          )
        } else {
          LiquidGlassBottomBar(
            currentTab = currentTab,
            onSelectTab = { viewModel.setTab(it) },
            modifier = Modifier.align(Alignment.BottomCenter)
          )
        }
      }
    }
  }
}

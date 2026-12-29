package com.example

import android.app.Application
import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.preferences.AndroidKeyStorePinPepperProvider
import com.example.preferences.PinKeystoreInvalidatedException
import com.example.preferences.PinPepperProvider
import com.example.preferences.PinSecurityManager
import com.example.preferences.PinVerificationStatus
import com.example.preferences.PreferencesManager
import com.example.preferences.PrivacyLockConfig
import com.example.ui.components.PinVerifyDialogContent
import com.example.ui.components.PrivacyLockOverlay
import com.example.ui.theme.ReaderLifeTheme
import com.example.viewmodel.PinVerifyResult
import com.example.viewmodel.ReaderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyLockSecurityHardeningTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var db: AppDatabase
  private lateinit var prefsManager: PreferencesManager

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    PinSecurityManager.pepperProvider = AndroidKeyStorePinPepperProvider
    app.getSharedPreferences(PreferencesManager.READER_PREFS_NAME, Context.MODE_PRIVATE)
      .edit().clear().commit()
    app.getSharedPreferences(PreferencesManager.PRIVACY_LOCK_PREFS_NAME, Context.MODE_PRIVATE)
      .edit().clear().commit()
    prefsManager = PreferencesManager(app)
    db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
  }

  @After
  fun tearDown() {
    PinSecurityManager.pepperProvider = AndroidKeyStorePinPepperProvider
    db.close()
  }

  private fun createViewModel(clockMillis: () -> Long = { System.currentTimeMillis() }): ReaderViewModel {
    return ReaderViewModel(
      application = app,
      db = db,
      ioDispatcher = Dispatchers.Unconfined,
      defaultDispatcher = Dispatchers.Unconfined,
      seedSampleBooksOnInit = false,
      clockMillis = clockMillis
    )
  }

  // --- Solution 1: Backup Exclusions & Hardened PIN Storage ---

  @Test
  fun `manifest disables allowBackup and XML rules exclude sensitive prefs database and book files`() {
    val mainDir = resolveAppMainDir()
    val manifestFile = File(mainDir, "AndroidManifest.xml")
    val backupRulesFile = File(mainDir, "res/xml/backup_rules.xml")
    val dataExtractionFile = File(mainDir, "res/xml/data_extraction_rules.xml")

    assertTrue("AndroidManifest.xml must exist", manifestFile.exists())
    assertTrue("backup_rules.xml must exist", backupRulesFile.exists())
    assertTrue("data_extraction_rules.xml must exist", dataExtractionFile.exists())

    val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
    val manifestDoc = dbf.newDocumentBuilder().parse(manifestFile)
    val appEl = manifestDoc.getElementsByTagName("application").item(0)
    val allowBackup = appEl.attributes.getNamedItem("android:allowBackup")?.nodeValue
    assertEquals("android:allowBackup should be false", "false", allowBackup)

    val requiredExclusions = setOf(
      "sharedpref" to "privacy_lock_prefs.xml",
      "sharedpref" to "reader_life_prefs.xml",
      "database" to "readerlife_database",
      "file" to "epub_images",
      "file" to "pdf_books",
      "file" to "book_covers"
    )

    fun extractExcludes(xmlFile: File, parentTag: String): Set<Pair<String, String>> {
      val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
      val parents = doc.getElementsByTagName(parentTag)
      assertTrue("Expected <$parentTag> in ${xmlFile.name}", parents.length > 0)
      val parent = parents.item(0)
      val result = mutableSetOf<Pair<String, String>>()
      val children = parent.childNodes
      for (i in 0 until children.length) {
        val node = children.item(i)
        if (node.nodeName == "exclude") {
          val domain = node.attributes.getNamedItem("domain")?.nodeValue ?: ""
          val path = node.attributes.getNamedItem("path")?.nodeValue ?: ""
          result.add(domain to path)
        }
      }
      return result
    }

    val backupRulesExcludes = extractExcludes(backupRulesFile, "full-backup-content")
    val cloudBackupExcludes = extractExcludes(dataExtractionFile, "cloud-backup")
    val deviceTransferExcludes = extractExcludes(dataExtractionFile, "device-transfer")

    for (req in requiredExclusions) {
      assertTrue("backup_rules.xml missing exclusion $req", req in backupRulesExcludes)
      assertTrue("cloud-backup missing exclusion $req", req in cloudBackupExcludes)
      assertTrue("device-transfer missing exclusion $req", req in deviceTransferExcludes)
    }
  }

  @Test
  fun `pin security manager derives v2 pbkdf2 hmac sha256 hash with 600k iterations and custom pepper`() {
    val testPepper = object : PinPepperProvider {
      private val key = SecretKeySpec("UnitTestPepperSecretKey".toByteArray(Charsets.UTF_8), "HmacSHA256")
      override fun computePepper(input: ByteArray, createIfMissing: Boolean): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(input)
      }
    }
    PinSecurityManager.pepperProvider = testPepper

    val salt = PinSecurityManager.generateSaltHex()
    val v2Hash = PinSecurityManager.hashPin("5829", salt)

    assertTrue("Expected v2 prefix: $v2Hash", PinSecurityManager.isV2Hash(v2Hash))
    val parts = v2Hash.split(":")
    assertEquals(4, parts.size)
    assertEquals("v2", parts[0])
    assertEquals("pbkdf2_hmac_sha256", parts[1])
    assertTrue("Iterations must be >= 600000", (parts[2].toIntOrNull() ?: 0) >= 600_000)
    assertEquals("32-byte derived key must be 64 hex chars", 64, parts[3].length)

    assertEquals(
      PinVerificationStatus.MATCH_V2,
      PinSecurityManager.verifyPinDetailed("5829", salt, v2Hash)
    )
    assertEquals(
      PinVerificationStatus.MISMATCH,
      PinSecurityManager.verifyPinDetailed("5828", salt, v2Hash)
    )
    assertFalse(PinSecurityManager.verifyPin("123", salt, v2Hash))
  }

  @Test
  fun `legacy v1 pin verifies once and transparently migrates to v2 in isolated privacy_lock_prefs`() {
    val legacySalt = PinSecurityManager.generateSaltHex()
    val legacyHash = PinSecurityManager.hashPinLegacyV1("7391", legacySalt)
    assertFalse(PinSecurityManager.isV2Hash(legacyHash))

    // Simulate pre-upgrade user with privacy lock keys stored in general reader_life_prefs
    app.getSharedPreferences(PreferencesManager.READER_PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean("privacy_lock_enabled", true)
      .putBoolean("privacy_biometric_enabled", false)
      .putString("privacy_pin_salt", legacySalt)
      .putString("privacy_pin_hash", legacyHash)
      .commit()

    val vm = createViewModel()
    // PreferencesManager should have migrated keys out of reader_life_prefs into privacy_lock_prefs
    val generalPrefs = app.getSharedPreferences(PreferencesManager.READER_PREFS_NAME, Context.MODE_PRIVATE)
    assertFalse("reader_life_prefs must no longer contain privacy_pin_hash", generalPrefs.contains("privacy_pin_hash"))
    assertFalse("reader_life_prefs must no longer contain privacy_pin_salt", generalPrefs.contains("privacy_pin_salt"))

    val loadedBefore = vm.privacyLockConfig.value
    assertEquals(legacyHash, loadedBefore.pinHash)
    assertEquals(PinSecurityManager.LEGACY_HASH_VERSION, loadedBefore.pinVersion)

    // Verify with legacy PIN -> succeeds and upgrades stored hash to v2 with fresh salt
    val result = vm.verifyPrivacyPin("7391")
    assertEquals(PinVerifyResult.Success, result)

    val upgraded = vm.privacyLockConfig.value
    assertTrue("Stored hash should be upgraded to v2", PinSecurityManager.isV2Hash(upgraded.pinHash))
    assertEquals(PinSecurityManager.CURRENT_HASH_VERSION, upgraded.pinVersion)
    assertNotEquals("Upgraded PIN should use a fresh salt", legacySalt, upgraded.pinSalt)

    // Reload from disk to confirm persistence in privacy_lock_prefs
    val reloaded = PreferencesManager(app).loadPrivacyLockConfig()
    assertEquals(upgraded.pinHash, reloaded.pinHash)
    assertEquals(upgraded.pinSalt, reloaded.pinSalt)
    assertEquals(PinSecurityManager.CURRENT_HASH_VERSION, reloaded.pinVersion)
    assertTrue(PinSecurityManager.verifyPin("7391", reloaded.pinSalt, reloaded.pinHash))
  }

  @Test
  fun `keystore invalidation returns recoverable status without crashing or incrementing failures`() {
    val vm = createViewModel()
    vm.setPrivacyPinAndEnable("1357", enableBiometric = false)

    // Simulate Keystore key loss/invalidation after restore
    PinSecurityManager.pepperProvider = object : PinPepperProvider {
      override fun computePepper(input: ByteArray, createIfMissing: Boolean): ByteArray {
        throw PinKeystoreInvalidatedException("Simulated invalidated keystore key")
      }
    }

    val result = vm.verifyPrivacyPin("1357")
    assertEquals(PinVerifyResult.KeystoreInvalidated, result)
    assertEquals("Keystore error must not count as failed PIN attempt", 0, vm.privacyLockConfig.value.failedPinAttempts)

    // Recovery resets privacy lock cleanly
    vm.resetPrivacyLockAfterKeystoreInvalidation()
    assertFalse(vm.privacyLockConfig.value.enabled)
    assertFalse(vm.privacyLockConfig.value.hasPinConfigured)
    assertFalse(vm.isAppLocked.value)
  }

  // --- Solution 2: Persisted Lockout & Explicit Confirmation ---

  @Test
  fun `repeated wrong pins trigger persisted tiered lockout reject valid pin and clamp clock skew`() {
    var fakeNow = 1_000_000L
    val vm = createViewModel(clockMillis = { fakeNow })
    vm.setPrivacyPinAndEnable("0199", enableBiometric = false)

    // 4 wrong attempts: still no lockout
    repeat(4) { attempt ->
      val res = vm.verifyPrivacyPin("0000")
      assertTrue(res is PinVerifyResult.InvalidPin)
      assertEquals(attempt + 1, (res as PinVerifyResult.InvalidPin).failedAttempts)
      assertEquals(0L, res.lockoutSeconds)
    }

    // 5th wrong attempt triggers 30-second lockout
    val fifth = vm.verifyPrivacyPin("0000") as PinVerifyResult.InvalidPin
    assertEquals(5, fifth.failedAttempts)
    assertEquals(30L, fifth.lockoutSeconds)

    // Even the VALID PIN must be rejected while locked out
    val rejectedValid = vm.verifyPrivacyPin("0199")
    assertTrue("Valid PIN must be rejected during lockout", rejectedValid is PinVerifyResult.LockedOut)
    assertEquals(30L, (rejectedValid as PinVerifyResult.LockedOut).remainingSeconds)

    // Persisted across ViewModel / PreferencesManager reload (force-close cannot bypass lockout)
    val reloadedVm = createViewModel(clockMillis = { fakeNow + 10_000L })
    assertEquals(5, reloadedVm.privacyLockConfig.value.failedPinAttempts)
    val stillLocked = reloadedVm.verifyPrivacyPin("0199")
    assertTrue(stillLocked is PinVerifyResult.LockedOut)
    assertEquals(20L, (stillLocked as PinVerifyResult.LockedOut).remainingSeconds)

    // Backward clock skew (clock jumps far into the past) must clamp to MAX_LOCKOUT_MILLIS (300s)
    val skewedVm = createViewModel(clockMillis = { 1_000L })
    assertTrue(skewedVm.remainingLockoutSeconds() <= 300L)

    // Advance past 30s lockout, fail 3 more times (attempts 6 & 7 -> 30s tier-1, attempt 8 -> 120s tier-2)
    fakeNow += 31_000L
    val vmAfterCooldown = createViewModel(clockMillis = { fakeNow })
    assertEquals(PinVerifyResult.InvalidPin(6, 30L), vmAfterCooldown.verifyPrivacyPin("1111"))
    fakeNow += 31_000L
    assertEquals(PinVerifyResult.InvalidPin(7, 30L), vmAfterCooldown.verifyPrivacyPin("1111"))
    fakeNow += 31_000L
    assertEquals(PinVerifyResult.InvalidPin(8, 120L), vmAfterCooldown.verifyPrivacyPin("1111"))

    // Advance past 120s lockout -> valid PIN succeeds and resets failed attempts & lockout
    fakeNow += 121_000L
    assertEquals(PinVerifyResult.Success, vmAfterCooldown.verifyPrivacyPin("0199"))
    assertEquals(0, vmAfterCooldown.privacyLockConfig.value.failedPinAttempts)
    assertEquals(0L, vmAfterCooldown.privacyLockConfig.value.lockoutUntilMillis)
  }

  @Test
  fun `privacy lock overlay disables keypad and displays countdown during active lockout`() {
    val now = 5_000_000L
    var unlocked = false
    composeTestRule.setContent {
      ReaderLifeTheme {
        PrivacyLockOverlay(
          biometricEnabled = false,
          onVerifyPin = { it == "1234" },
          onUnlocked = { unlocked = true },
          lockoutUntilMillis = now + 25_000L,
          currentTimeMillis = { now }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("privacy_lock_error").assertTextContains("25 秒", substring = true)
    composeTestRule.onNodeWithTag("pin_key_1").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("pin_confirm_button").assertIsNotEnabled()
    assertFalse(unlocked)
  }

  // --- Solution 3: FLAG_SECURE & Disable Privacy Lock PIN Re-Auth ---

  @Test
  fun `disablePrivacyLock requires valid current PIN and keeps lock enabled on failure`() = runBlocking {
    val vm = createViewModel()
    vm.setPrivacyPinAndEnable("4567", enableBiometric = false)
    assertTrue(vm.privacyLockConfig.value.enabled)

    // Wrong PIN must fail and keep lock enabled
    assertFalse(vm.disablePrivacyLock("9999"))
    assertTrue(vm.privacyLockConfig.value.enabled)
    assertEquals(1, vm.privacyLockConfig.value.failedPinAttempts)

    // Correct PIN disables the lock and resets failed attempts
    val asyncResult = vm.disablePrivacyLockAsync("4567")
    assertEquals(PinVerifyResult.Success, asyncResult)
    assertFalse(vm.privacyLockConfig.value.enabled)
    assertFalse(vm.isAppLocked.value)
    assertEquals(0, vm.privacyLockConfig.value.failedPinAttempts)
  }

  @Test
  fun `pin verify dialog rejects wrong pin and calls onVerified on valid pin`() {
    var verified = false
    composeTestRule.setContent {
      ReaderLifeTheme {
        PinVerifyDialogContent(
          title = "验证密码以关闭隐私锁",
          description = "请输入当前隐私密码以确认关闭应用隐私锁。",
          confirmLabel = "确认关闭",
          onVerifyPinResult = { pin ->
            if (pin == "4567") PinVerifyResult.Success else PinVerifyResult.InvalidPin(1)
          },
          onDismiss = {},
          onVerified = { verified = true }
        )
      }
    }

    val input = composeTestRule.onNodeWithTag("disable_pin_input")
    val confirmBtn = composeTestRule.onNodeWithTag("confirm_disable_pin_button")

    input.performTextInput("0000")
    confirmBtn.performClick()
    composeTestRule.waitForIdle()
    assertFalse(verified)
    composeTestRule.onNodeWithText("当前密码不正确").assertIsDisplayed()

    input.performTextClearance()
    input.performTextInput("4567")
    confirmBtn.performClick()
    composeTestRule.waitForIdle()
    assertTrue(verified)
  }

  @Test
  fun `main activity applies FLAG_SECURE when privacy lock is enabled and clears it when disabled`() {
    // Case 1: Privacy lock disabled -> FLAG_SECURE must NOT be set
    prefsManager.savePrivacyLockConfig(PrivacyLockConfig(enabled = false))
    val controllerDisabled = Robolectric.buildActivity(MainActivity::class.java).setup()
    val flagsDisabled = controllerDisabled.get().window.attributes.flags
    assertEquals(
      "FLAG_SECURE should be cleared when privacy lock is disabled",
      0,
      flagsDisabled and WindowManager.LayoutParams.FLAG_SECURE
    )
    controllerDisabled.pause().stop().destroy()

    // Case 2: Privacy lock enabled -> FLAG_SECURE MUST be set
    val salt = PinSecurityManager.generateSaltHex()
    prefsManager.savePrivacyLockConfig(
      PrivacyLockConfig(
        enabled = true,
        biometricEnabled = false,
        pinSalt = salt,
        pinHash = PinSecurityManager.hashPin("2468", salt)
      )
    )
    val controllerEnabled = Robolectric.buildActivity(MainActivity::class.java).setup()
    val flagsEnabled = controllerEnabled.get().window.attributes.flags
    assertNotEquals(
      "FLAG_SECURE must be set when privacy lock is enabled",
      0,
      flagsEnabled and WindowManager.LayoutParams.FLAG_SECURE
    )
    controllerEnabled.pause().stop().destroy()
  }

  private fun resolveAppMainDir(): File {
    val candidates = listOf(
      File("src/main"),
      File("app/src/main")
    )
    return candidates.firstOrNull { File(it, "AndroidManifest.xml").exists() }
      ?: error("Unable to locate app/src/main from working dir ${File(".").absolutePath}")
  }
}

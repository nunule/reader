package com.example.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.preferences.BiometricCryptoHelper
import com.example.preferences.PinSecurityManager
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.isPixelStyle
import com.example.viewmodel.PinVerifyResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Checks whether native Class 3 strong biometric authentication (BIOMETRIC_STRONG) is enrolled and ready.
 */
fun canUseSystemBiometrics(context: Context): Boolean {
  return try {
    when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
        val mgr = context.getSystemService(BiometricManager::class.java) ?: return false
        mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
          BiometricManager.BIOMETRIC_SUCCESS
      }
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
        @Suppress("DEPRECATION")
        val mgr = context.getSystemService(BiometricManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        mgr.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
      }
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
      }
      else -> false
    }
  } catch (_: Exception) {
    false
  }
}

/**
 * Invokes Android's built-in BiometricPrompt (API 28+) bound to BIOMETRIC_STRONG and a
 * Keystore-backed AES-GCM [BiometricPrompt.CryptoObject] without third-party SDK dependencies.
 */
fun launchSystemBiometricPrompt(
  context: Context,
  onAuthenticated: () -> Unit,
  onErrorOrCancel: (String?) -> Unit
) {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
    onErrorOrCancel("当前系统版本不支持生物识别，请使用数字密码")
    return
  }
  val cipher = when (val result = BiometricCryptoHelper.createEncryptionCipher()) {
    is BiometricCryptoHelper.CipherResult.Ready -> result.cipher
    BiometricCryptoHelper.CipherResult.KeyInvalidated -> {
      onErrorOrCancel("生物识别凭据已变更，请先输入数字密码解锁")
      return
    }
    BiometricCryptoHelper.CipherResult.Unavailable -> {
      onErrorOrCancel("无法调用系统生物识别，请使用数字密码")
      return
    }
  }
  try {
    val cancellationSignal = CancellationSignal()
    val builder = BiometricPrompt.Builder(context)
      .setTitle("解锁 ReaderLife")
      .setSubtitle("验证指纹或面容以进入私人书架")
      .setNegativeButton(
        "使用数字密码",
        context.mainExecutor
      ) { _, _ ->
        onErrorOrCancel(null)
      }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
    }
    val prompt = builder.build()
    val cryptoObject = BiometricPrompt.CryptoObject(cipher)

    prompt.authenticate(
      cryptoObject,
      cancellationSignal,
      context.mainExecutor,
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
          super.onAuthenticationSucceeded(result)
          if (BiometricCryptoHelper.verifyAuthenticatedCipher(result?.cryptoObject?.cipher)) {
            onAuthenticated()
          } else {
            onErrorOrCancel("生物识别加密校验失败，请使用数字密码")
          }
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
          super.onAuthenticationError(errorCode, errString)
          onErrorOrCancel(errString?.toString())
        }

        override fun onAuthenticationFailed() {
          super.onAuthenticationFailed()
          onErrorOrCancel("生物识别未匹配，请重试或输入密码")
        }
      }
    )
  } catch (_: Exception) {
    onErrorOrCancel("无法调用系统生物识别，请使用数字密码")
  }
}

@Composable
fun PrivacyLockOverlay(
  biometricEnabled: Boolean,
  onVerifyPin: suspend (String) -> Boolean,
  onUnlocked: () -> Unit,
  modifier: Modifier = Modifier,
  lockoutUntilMillis: Long = 0L,
  currentTimeMillis: () -> Long = { System.currentTimeMillis() },
  onVerifyPinResult: (suspend (String) -> PinVerifyResult)? = null,
  onResetLockAfterKeystoreError: (() -> Unit)? = null
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val biometricsAvailable = remember(context) { canUseSystemBiometrics(context) }
  val overlayFocusRequester = remember { FocusRequester() }
  var enteredPin by remember { mutableStateOf("") }
  var errorHint by remember { mutableStateOf<String?>(null) }
  var errorResetJob by remember { mutableStateOf<Job?>(null) }
  var isVerifying by remember { mutableStateOf(false) }
  var keystoreInvalidated by remember { mutableStateOf(false) }
  var remainingLockoutSeconds by remember { mutableStateOf(0L) }
  val shakeOffset = remember { Animatable(0f) }

  LaunchedEffect(lockoutUntilMillis) {
    while (true) {
      val remainingMs = lockoutUntilMillis - currentTimeMillis()
      if (remainingMs <= 0L) {
        remainingLockoutSeconds = 0L
        break
      }
      remainingLockoutSeconds = (remainingMs + 999L) / 1000L
      delay(1_000L)
    }
  }

  val isLockedOut = remainingLockoutSeconds > 0L
  val isInputEnabled = !isLockedOut && !isVerifying

  fun clearError() {
    errorResetJob?.cancel()
    errorResetJob = null
    errorHint = null
  }

  fun announceError(message: String) {
    errorResetJob?.cancel()
    if (errorHint == message) {
      errorHint = null
      errorResetJob = scope.launch {
        withFrameNanos { }
        errorHint = message
      }
    } else {
      errorHint = message
    }
  }

  fun triggerShakeAndError(message: String) {
    announceError(message)
    enteredPin = ""
    scope.launch {
      listOf(-18f, 18f, -12f, 12f, -6f, 0f).forEach { target ->
        shakeOffset.animateTo(target, animationSpec = tween(42))
      }
    }
  }

  fun appendDigit(digit: String) {
    if (!isInputEnabled) return
    if (enteredPin.length < 6) {
      clearError()
      enteredPin += digit
    }
  }

  fun deleteLastDigit() {
    if (!isInputEnabled) return
    if (enteredPin.isNotEmpty()) {
      enteredPin = enteredPin.dropLast(1)
      clearError()
    }
  }

  fun submitPin() {
    if (isVerifying) return
    if (isLockedOut) {
      announceError("尝试次数过多，请 ${remainingLockoutSeconds} 秒后再试")
      return
    }
    if (enteredPin.length < 4) {
      triggerShakeAndError("请输入 4-6 位数字密码")
      return
    }
    val candidate = enteredPin
    scope.launch {
      isVerifying = true
      try {
        val result = if (onVerifyPinResult != null) {
          onVerifyPinResult(candidate)
        } else if (onVerifyPin(candidate)) {
          PinVerifyResult.Success
        } else {
          PinVerifyResult.InvalidPin(failedAttempts = 1)
        }
        when (result) {
          PinVerifyResult.Success -> {
            keystoreInvalidated = false
            clearError()
            enteredPin = ""
            onUnlocked()
          }
          is PinVerifyResult.LockedOut -> {
            remainingLockoutSeconds = result.remainingSeconds
            triggerShakeAndError("尝试次数过多，请 ${result.remainingSeconds} 秒后再试")
          }
          is PinVerifyResult.InvalidPin -> {
            if (result.lockoutSeconds > 0L) {
              remainingLockoutSeconds = result.lockoutSeconds
              triggerShakeAndError("尝试次数过多，请 ${result.lockoutSeconds} 秒后再试")
            } else {
              triggerShakeAndError("密码不正确，请重试")
            }
          }
          PinVerifyResult.KeystoreInvalidated -> {
            keystoreInvalidated = true
            triggerShakeAndError("安全密钥已失效，请通过生物识别解锁或重置隐私锁")
          }
        }
      } finally {
        isVerifying = false
      }
    }
  }

  fun triggerBiometric() {
    launchSystemBiometricPrompt(
      context = context,
      onAuthenticated = {
        clearError()
        enteredPin = ""
        onUnlocked()
      },
      onErrorOrCancel = { msg ->
        if (!msg.isNullOrBlank()) announceError(msg)
        runCatching { overlayFocusRequester.requestFocus() }
      }
    )
  }

  // Automatically invoke native biometric prompt once when lock screen appears;
  // otherwise request keyboard focus on the overlay container without fighting BiometricPrompt.
  LaunchedEffect(biometricEnabled, biometricsAvailable) {
    if (biometricEnabled && biometricsAvailable) {
      triggerBiometric()
    } else {
      overlayFocusRequester.requestFocus()
    }
  }

  Surface(
    color = MaterialTheme.colorScheme.background,
    modifier = modifier
      .fillMaxSize()
      .focusRequester(overlayFocusRequester)
      .focusable()
      .onPreviewKeyEvent { event ->
        val digit = when (event.key) {
          Key.Zero, Key.NumPad0 -> "0"
          Key.One, Key.NumPad1 -> "1"
          Key.Two, Key.NumPad2 -> "2"
          Key.Three, Key.NumPad3 -> "3"
          Key.Four, Key.NumPad4 -> "4"
          Key.Five, Key.NumPad5 -> "5"
          Key.Six, Key.NumPad6 -> "6"
          Key.Seven, Key.NumPad7 -> "7"
          Key.Eight, Key.NumPad8 -> "8"
          Key.Nine, Key.NumPad9 -> "9"
          else -> null
        }
        val isHandledKey = digit != null ||
          event.key == Key.Backspace ||
          event.key == Key.Enter ||
          event.key == Key.NumPadEnter
        if (!isHandledKey) return@onPreviewKeyEvent false
        if (event.type != KeyEventType.KeyDown || event.nativeKeyEvent.repeatCount > 0) {
          return@onPreviewKeyEvent true
        }
        when {
          digit != null -> appendDigit(digit)
          event.key == Key.Backspace -> deleteLastDigit()
          event.key == Key.Enter || event.key == Key.NumPadEnter -> submitPin()
        }
        true
      }
      .testTag("privacy_lock_overlay")
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(horizontal = 28.dp, vertical = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween
    ) {
      Spacer(modifier = Modifier.height(12.dp))

      // Header + PIN Dots
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(max = 360.dp)
      ) {
        val pixelStyle = isPixelStyle
        Surface(
          color = if (pixelStyle) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
          shape = CircleShape,
          border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
          modifier = Modifier.size(64.dp)
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Default.Lock,
              contentDescription = "隐私锁已启用",
              tint = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.size(28.dp)
            )
          }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
          text = "ReaderLife 已锁定",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          fontFamily = PlusJakartaSansFontFamily,
          color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
          text = if (biometricEnabled && biometricsAvailable) {
            "请验证指纹/面容或输入 4-6 位隐私密码"
          } else {
            "请输入 4-6 位数字隐私密码解锁"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(26.dp))

        // 6 PIN dot slots with subtle shake on mismatch
        Row(
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
            .clearAndSetSemantics {
              testTag = "privacy_pin_dots"
              contentDescription = "已输入 ${enteredPin.length} 位密码，需输入 4 到 6 位"
              liveRegion = LiveRegionMode.Polite
            }
        ) {
          val dotCount = maxOf(4, enteredPin.length).coerceAtMost(6)
          for (i in 0 until dotCount) {
            val filled = i < enteredPin.length
            Box(
              modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .then(
                  if (filled) {
                    Modifier.background(MaterialTheme.colorScheme.primary)
                  } else {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                  }
                )
            )
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val displayedError = if (isLockedOut) {
          "尝试次数过多，请 ${remainingLockoutSeconds} 秒后再试"
        } else {
          errorHint ?: " "
        }
        Text(
          text = displayedError,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.error,
          textAlign = TextAlign.Center,
          modifier = Modifier
            .semantics { liveRegion = LiveRegionMode.Assertive }
            .testTag("privacy_lock_error")
        )
        if (keystoreInvalidated && onResetLockAfterKeystoreError != null) {
          Spacer(modifier = Modifier.height(8.dp))
          TextButton(
            onClick = onResetLockAfterKeystoreError,
            modifier = Modifier.testTag("privacy_lock_reset_button")
          ) {
            Text("重置隐私锁", fontWeight = FontWeight.SemiBold)
          }
        }
      }

      // Numeric Keypad (48dp+ circular keys)
      Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(max = 320.dp)
      ) {
        val rows = listOf(
          listOf("1", "2", "3"),
          listOf("4", "5", "6"),
          listOf("7", "8", "9")
        )
        rows.forEach { rowDigits ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
          ) {
            rowDigits.forEach { digit ->
              PinKeyButton(
                label = digit,
                testTag = "pin_key_$digit",
                enabled = isInputEnabled,
                onClick = { appendDigit(digit) }
              )
            }
          }
        }

        // Bottom keypad row: Biometric / 0 / Backspace
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically
        ) {
          val pixelStyle = isPixelStyle
          if (biometricEnabled && biometricsAvailable) {
            Surface(
              onClick = { triggerBiometric() },
              shape = CircleShape,
              color = if (pixelStyle) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier
                .size(68.dp)
                .testTag("pin_biometric_button")
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Default.Fingerprint,
                  contentDescription = "使用指纹或面容解锁",
                  tint = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(28.dp)
                )
              }
            }
          } else {
            Surface(
              onClick = { submitPin() },
              enabled = isInputEnabled,
              shape = CircleShape,
              color = if (enteredPin.length >= 4 && isInputEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier
                .size(68.dp)
                .testTag("pin_confirm_button")
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Default.Check,
                  contentDescription = "确认密码",
                  tint = if (enteredPin.length >= 4 && isInputEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(24.dp)
                )
              }
            }
          }

          PinKeyButton(
            label = "0",
            testTag = "pin_key_0",
            enabled = isInputEnabled,
            onClick = { appendDigit("0") }
          )

          Surface(
            onClick = { deleteLastDigit() },
            enabled = isInputEnabled,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
              .size(68.dp)
              .testTag("pin_backspace_button")
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = "退格",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
              )
            }
          }
        }

        if (biometricEnabled && biometricsAvailable) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp),
            contentAlignment = Alignment.BottomCenter
          ) {
            if (enteredPin.length >= 4) {
              Button(
                onClick = { submitPin() },
                enabled = isInputEnabled,
                shape = CircleShape,
                modifier = Modifier
                  .fillMaxWidth(0.65f)
                  .height(48.dp)
                  .testTag("pin_submit_button")
              ) {
                Text("验证密码", fontWeight = FontWeight.SemiBold)
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
    }
  }
}

@Composable
private fun PinKeyButton(
  label: String,
  testTag: String,
  enabled: Boolean = true,
  onClick: () -> Unit
) {
  val pixelStyle = isPixelStyle
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = CircleShape,
    color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
    border = if (pixelStyle) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .size(68.dp)
      .testTag(testTag)
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        fontSize = 24.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = PlusJakartaSansFontFamily,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

@Composable
fun PinSetupDialog(
  title: String,
  requireOldPin: Boolean,
  onVerifyOldPin: suspend (String) -> Boolean,
  onDismiss: () -> Unit,
  onConfirmNewPin: suspend (String) -> Unit,
  lockoutUntilMillis: Long = 0L,
  currentTimeMillis: () -> Long = { System.currentTimeMillis() },
  onVerifyOldPinResult: (suspend (String) -> PinVerifyResult)? = null
) {
  Dialog(onDismissRequest = onDismiss) {
    PinSetupDialogContent(
      title = title,
      requireOldPin = requireOldPin,
      onVerifyOldPin = onVerifyOldPin,
      onDismiss = onDismiss,
      onConfirmNewPin = onConfirmNewPin,
      lockoutUntilMillis = lockoutUntilMillis,
      currentTimeMillis = currentTimeMillis,
      onVerifyOldPinResult = onVerifyOldPinResult
    )
  }
}

@Composable
internal fun PinSetupDialogContent(
  title: String,
  requireOldPin: Boolean,
  onVerifyOldPin: suspend (String) -> Boolean,
  onDismiss: () -> Unit,
  onConfirmNewPin: suspend (String) -> Unit,
  lockoutUntilMillis: Long = 0L,
  currentTimeMillis: () -> Long = { System.currentTimeMillis() },
  onVerifyOldPinResult: (suspend (String) -> PinVerifyResult)? = null
) {
  val scope = rememberCoroutineScope()
  var oldPin by remember { mutableStateOf("") }
  var newPin by remember { mutableStateOf("") }
  var confirmPin by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }
  var errorResetJob by remember { mutableStateOf<Job?>(null) }
  var oldPinError by remember { mutableStateOf(false) }
  var newPinError by remember { mutableStateOf(false) }
  var confirmPinError by remember { mutableStateOf(false) }
  var isBusy by remember { mutableStateOf(false) }
  var remainingLockoutSeconds by remember { mutableStateOf(0L) }

  LaunchedEffect(lockoutUntilMillis) {
    while (true) {
      val remainingMs = lockoutUntilMillis - currentTimeMillis()
      if (remainingMs <= 0L) {
        remainingLockoutSeconds = 0L
        break
      }
      remainingLockoutSeconds = (remainingMs + 999L) / 1000L
      delay(1_000L)
    }
  }
  val isLockedOut = requireOldPin && remainingLockoutSeconds > 0L

  fun clearValidationError() {
    errorResetJob?.cancel()
    errorResetJob = null
    errorText = null
    oldPinError = false
    newPinError = false
    confirmPinError = false
  }

  fun announceValidationError(message: String) {
    errorResetJob?.cancel()
    if (errorText == message) {
      errorText = null
      errorResetJob = scope.launch {
        withFrameNanos { }
        errorText = message
      }
    } else {
      errorText = message
    }
  }

  fun validateAndSave() {
    if (isBusy) return
    if (isLockedOut) {
      oldPinError = true
      announceValidationError("尝试次数过多，请 ${remainingLockoutSeconds} 秒后再试")
      return
    }
    oldPinError = false
    newPinError = false
    confirmPinError = false
    scope.launch {
      isBusy = true
      try {
        if (requireOldPin) {
          val verifyResult = if (onVerifyOldPinResult != null) {
            onVerifyOldPinResult(oldPin)
          } else if (onVerifyOldPin(oldPin)) {
            PinVerifyResult.Success
          } else {
            PinVerifyResult.InvalidPin(failedAttempts = 1)
          }
          when (verifyResult) {
            PinVerifyResult.Success -> Unit
            is PinVerifyResult.LockedOut -> {
              remainingLockoutSeconds = verifyResult.remainingSeconds
              oldPinError = true
              announceValidationError("尝试次数过多，请 ${verifyResult.remainingSeconds} 秒后再试")
              return@launch
            }
            is PinVerifyResult.InvalidPin -> {
              oldPinError = true
              if (verifyResult.lockoutSeconds > 0L) {
                remainingLockoutSeconds = verifyResult.lockoutSeconds
                announceValidationError("尝试次数过多，请 ${verifyResult.lockoutSeconds} 秒后再试")
              } else {
                announceValidationError("当前密码不正确")
              }
              return@launch
            }
            PinVerifyResult.KeystoreInvalidated -> {
              oldPinError = true
              announceValidationError("安全密钥已失效，请重置隐私锁")
              return@launch
            }
          }
        }
        if (!PinSecurityManager.isValidPinFormat(newPin)) {
          newPinError = true
          announceValidationError("请输入 4 至 6 位纯数字密码")
          return@launch
        }
        if (newPin != confirmPin) {
          confirmPinError = true
          announceValidationError("两次输入的新密码不一致")
          return@launch
        }
        clearValidationError()
        onConfirmNewPin(newPin)
      } finally {
        isBusy = false
      }
    }
  }

  val pixelStyle = isPixelStyle
  Surface(
    shape = if (pixelStyle) RoundedCornerShape(28.dp) else RoundedCornerShape(20.dp),
    color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
    tonalElevation = if (pixelStyle) 0.dp else 6.dp,
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier.padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
        fontFamily = PlusJakartaSansFontFamily,
        color = MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = "密码仅在本地加密保存，用于切回前台或启动时保护书架隐私。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      if (requireOldPin) {
        OutlinedTextField(
          value = oldPin,
          onValueChange = { value ->
            oldPin = value.filter { it.isDigit() }.take(6)
            clearValidationError()
          },
          label = { Text("当前数字密码") },
          singleLine = true,
          isError = oldPinError,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Next
          ),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("old_pin_input")
        )
      }
      OutlinedTextField(
        value = newPin,
        onValueChange = { value ->
          newPin = value.filter { it.isDigit() }.take(6)
          clearValidationError()
        },
        label = { Text("新密码（4-6 位数字）") },
        singleLine = true,
        isError = newPinError,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
          keyboardType = KeyboardType.NumberPassword,
          imeAction = ImeAction.Next
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("new_pin_input")
      )
      OutlinedTextField(
        value = confirmPin,
        onValueChange = { value ->
          confirmPin = value.filter { it.isDigit() }.take(6)
          clearValidationError()
        },
        label = { Text("再次确认新密码") },
        singleLine = true,
        isError = confirmPinError,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
          keyboardType = KeyboardType.NumberPassword,
          imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { validateAndSave() }),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("confirm_pin_input")
      )
      val displayedSetupError = if (isLockedOut) {
        "尝试次数过多，请 ${remainingLockoutSeconds} 秒后再试"
      } else {
        errorText
      }
      Box(
        modifier = Modifier
          .semantics { liveRegion = LiveRegionMode.Assertive }
          .testTag("pin_setup_error")
      ) {
        if (!displayedSetupError.isNullOrBlank()) {
          Text(
            text = displayedSetupError,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error
          )
        }
      }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
      ) {
        TextButton(onClick = onDismiss) { Text("取消") }
        ReaderDialogButton(
          onClick = { validateAndSave() },
          enabled = !isLockedOut && !isBusy,
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
          ),
          modifier = Modifier.testTag("save_pin_button")
        ) {
          Text("保存密码")
        }
      }
    }
  }
}

@Composable
fun PinVerifyDialog(
  title: String,
  description: String,
  confirmLabel: String,
  onVerifyPinResult: suspend (String) -> PinVerifyResult,
  onDismiss: () -> Unit,
  onVerified: () -> Unit,
  lockoutUntilMillis: Long = 0L,
  currentTimeMillis: () -> Long = { System.currentTimeMillis() }
) {
  Dialog(onDismissRequest = onDismiss) {
    PinVerifyDialogContent(
      title = title,
      description = description,
      confirmLabel = confirmLabel,
      onVerifyPinResult = onVerifyPinResult,
      onDismiss = onDismiss,
      onVerified = onVerified,
      lockoutUntilMillis = lockoutUntilMillis,
      currentTimeMillis = currentTimeMillis
    )
  }
}

@Composable
internal fun PinVerifyDialogContent(
  title: String,
  description: String,
  confirmLabel: String,
  onVerifyPinResult: suspend (String) -> PinVerifyResult,
  onDismiss: () -> Unit,
  onVerified: () -> Unit,
  lockoutUntilMillis: Long = 0L,
  currentTimeMillis: () -> Long = { System.currentTimeMillis() }
) {
  val scope = rememberCoroutineScope()
  var pin by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }
  var errorResetJob by remember { mutableStateOf<Job?>(null) }
  var pinError by remember { mutableStateOf(false) }
  var isBusy by remember { mutableStateOf(false) }
  var remainingLockoutSeconds by remember { mutableStateOf(0L) }

  LaunchedEffect(lockoutUntilMillis) {
    while (true) {
      val remainingMs = lockoutUntilMillis - currentTimeMillis()
      if (remainingMs <= 0L) {
        remainingLockoutSeconds = 0L
        break
      }
      remainingLockoutSeconds = (remainingMs + 999L) / 1000L
      delay(1_000L)
    }
  }
  val isLockedOut = remainingLockoutSeconds > 0L

  fun clearError() {
    errorResetJob?.cancel()
    errorResetJob = null
    errorText = null
    pinError = false
  }

  fun announceError(message: String) {
    errorResetJob?.cancel()
    if (errorText == message) {
      errorText = null
      errorResetJob = scope.launch {
        withFrameNanos { }
        errorText = message
      }
    } else {
      errorText = message
    }
  }

  fun submit() {
    if (isBusy) return
    if (isLockedOut) {
      pinError = true
      announceError("尝试次数过多，请 ${remainingLockoutSeconds} 秒后再试")
      return
    }
    if (!PinSecurityManager.isValidPinFormat(pin)) {
      pinError = true
      announceError("请输入 4 至 6 位纯数字密码")
      return
    }
    val candidate = pin
    scope.launch {
      isBusy = true
      try {
        when (val result = onVerifyPinResult(candidate)) {
          PinVerifyResult.Success -> {
            clearError()
            onVerified()
          }
          is PinVerifyResult.LockedOut -> {
            remainingLockoutSeconds = result.remainingSeconds
            pinError = true
            announceError("尝试次数过多，请 ${result.remainingSeconds} 秒后再试")
          }
          is PinVerifyResult.InvalidPin -> {
            pinError = true
            if (result.lockoutSeconds > 0L) {
              remainingLockoutSeconds = result.lockoutSeconds
              announceError("尝试次数过多，请 ${result.lockoutSeconds} 秒后再试")
            } else {
              announceError("当前密码不正确")
            }
          }
          PinVerifyResult.KeystoreInvalidated -> {
            pinError = true
            announceError("安全密钥已失效，请重置隐私锁")
          }
        }
      } finally {
        isBusy = false
      }
    }
  }

  val pixelStyle = isPixelStyle
  Surface(
    shape = if (pixelStyle) RoundedCornerShape(28.dp) else RoundedCornerShape(20.dp),
    color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
    tonalElevation = if (pixelStyle) 0.dp else 6.dp,
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier.padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
        fontFamily = PlusJakartaSansFontFamily,
        color = MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      OutlinedTextField(
        value = pin,
        onValueChange = { value ->
          pin = value.filter { it.isDigit() }.take(6)
          clearError()
        },
        label = { Text("当前数字密码") },
        singleLine = true,
        isError = pinError,
        enabled = !isLockedOut && !isBusy,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
          keyboardType = KeyboardType.NumberPassword,
          imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("disable_pin_input")
      )
      val displayedVerifyError = if (isLockedOut) {
        "尝试次数过多，请 ${remainingLockoutSeconds} 秒后再试"
      } else {
        errorText
      }
      Box(
        modifier = Modifier
          .semantics { liveRegion = LiveRegionMode.Assertive }
          .testTag("disable_pin_error")
      ) {
        if (!displayedVerifyError.isNullOrBlank()) {
          Text(
            text = displayedVerifyError,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error
          )
        }
      }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
      ) {
        TextButton(onClick = onDismiss) { Text("取消") }
        ReaderDialogButton(
          onClick = { submit() },
          enabled = !isLockedOut && !isBusy,
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
          ),
          modifier = Modifier.testTag("confirm_disable_pin_button")
        ) {
          Text(confirmLabel)
        }
      }
    }
  }
}

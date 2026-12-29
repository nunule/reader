package com.example.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.example.ui.components.AccessibleSwitchRow
import com.example.ui.components.EditableRangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.ui.text.font.FontFamily
import com.example.backup.BackupManager
import com.example.backup.BackupPreview
import com.example.backup.RestoreMode
import com.example.notifications.ReminderScheduler
import com.example.preferences.AppThemeMode
import com.example.preferences.AppUiStyle
import com.example.preferences.CustomFontLoader
import com.example.preferences.PageTurnMode
import com.example.preferences.ReaderTheme
import com.example.preferences.SYSTEM_FONT_ID
import com.example.ui.components.PinSetupDialog
import com.example.ui.components.PinVerifyDialog
import com.example.ui.components.UiStyleSelectorSection
import com.example.ui.components.canUseSystemBiometrics
import com.example.ui.theme.BrandCoral
import com.example.ui.theme.BrandIndigo
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.isPixelStyle
import com.example.viewmodel.ReaderViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  viewModel: ReaderViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val profile by viewModel.userProfile.collectAsState()
  val settings by viewModel.readerSettings.collectAsState()
  val isBackupBusy by viewModel.isBackupBusy.collectAsState()
  val lastBackupTimeMillis by viewModel.lastBackupTimeMillis.collectAsState()
  val pendingRestore by viewModel.pendingRestore.collectAsState()
  val lockConfig by viewModel.privacyLockConfig.collectAsState()
  val biometricsSupported = remember(context) { canUseSystemBiometrics(context) }

  var showEditProfileDialog by remember { mutableStateOf(false) }
  var showAboutDialog by remember { mutableStateOf(false) }
  var showPaperDialog by remember { mutableStateOf(false) }
  var showFontDialog by remember { mutableStateOf(false) }
  var showPageTurnDialog by remember { mutableStateOf(false) }
  var showPinSetupDialog by remember { mutableStateOf(false) }
  var showDisablePinDialog by remember { mutableStateOf(false) }
  var isChangingExistingPin by remember { mutableStateOf(false) }

  // Zero-permission SAF font picker
  val fontPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    if (uri != null) {
      var displayName = "custom_font.ttf"
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex >= 0) {
          displayName = cursor.getString(nameIndex) ?: displayName
        }
      }
      viewModel.importCustomFont(uri, displayName)
    }
  }

  // Runtime permission launcher for Android 13+ notifications
  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    if (granted) {
      viewModel.applyReminderSchedule(true, profile.reminderTime)
    } else {
      viewModel.applyReminderSchedule(false, profile.reminderTime)
    }
  }

  // Zero-permission SAF Full-Package Backup Export (.zip)
  val exportFullBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/zip")
  ) { uri ->
    if (uri != null) {
      viewModel.exportFullBackup(uri)
    }
  }

  // Zero-permission SAF Full-Package Backup Restore (.zip / legacy .json)
  val restoreBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      viewModel.prepareRestoreFromBackup(uri)
    }
  }

  val backupDateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

  fun openReminderTimePicker() {
    val (curH, curM) = ReminderScheduler.parseTime(profile.reminderTime)
    TimePickerDialog(
      context,
      { _, hour, minute ->
        val formatted = ReminderScheduler.formatTime(hour, minute)
        viewModel.applyReminderSchedule(profile.notificationEnabled, formatted)
      },
      curH,
      curM,
      true
    ).show()
  }

  val accent = MaterialTheme.colorScheme.primary
  val onAccent = MaterialTheme.colorScheme.onPrimary
  val hairline = MaterialTheme.colorScheme.outlineVariant
  val pixelStyle = isPixelStyle

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = "个人中心",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            letterSpacing = (-0.6).sp,
            color = MaterialTheme.colorScheme.onBackground
          )
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background
        )
      )
    },
    modifier = modifier
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
      // 1. Profile Header Card (Adapts between Apple Editorial & Pixel Material You Hero)
      val profileCardBg = if (pixelStyle) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
      val profileTitleColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
      val profileSubColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant

      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (pixelStyle) 28.dp else 20.dp),
        colors = CardDefaults.cardColors(containerColor = profileCardBg),
        border = if (pixelStyle) null else BorderStroke(0.5.dp, hairline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(18.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Box(
            modifier = Modifier
              .size(56.dp)
              .clip(CircleShape)
              .background(accent),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = profile.nickname.take(1),
              fontFamily = FontFamily.Serif,
              fontSize = 24.sp,
              fontWeight = FontWeight.SemiBold,
              color = onAccent
            )
          }

          Spacer(modifier = Modifier.width(14.dp))

          Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = profile.nickname,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = profileTitleColor
              )
              Spacer(modifier = Modifier.width(8.dp))
              Surface(
                color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f) else MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape
              ) {
                Text(
                  text = "本地私密",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (pixelStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  fontWeight = FontWeight.Medium,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
              }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
              text = profile.motto,
              style = MaterialTheme.typography.bodySmall,
              color = profileSubColor
            )
          }

          IconButton(
            onClick = { showEditProfileDialog = true },
            modifier = Modifier.testTag("edit_profile_button")
          ) {
            Box(
              modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.82f) else MaterialTheme.colorScheme.surfaceVariant),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                Icons.Default.Edit,
                contentDescription = "编辑名片",
                tint = if (pixelStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp)
              )
            }
          }
        }
      }

      // 2. Reading Goals Section
      ModernSettingsGroup(title = "目标与节奏") {
        Column(modifier = Modifier.padding(16.dp)) {
          EditableRangeSlider(
            label = "每日阅读目标",
            value = profile.dailyGoalMinutes.toFloat(),
            minValue = 5f,
            currentMax = settings.effectiveSliderMax("daily_goal_minutes", defaultMax = 120f, minAllowed = 30f, hardMax = 1440f),
            defaultMax = 120f,
            hardMax = 1440f,
            stepIncrement = 5f,
            unitSuffix = " 分钟/天",
            isDecimal = false,
            accentColor = accent,
            leadingHeaderContent = {
              Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsBadgeIcon(icon = Icons.Default.TrackChanges)
                Spacer(modifier = Modifier.width(12.dp))
                Text("每日阅读目标", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
              }
            },
            testTagPrefix = "daily_goal",
            onValueChange = { newVal ->
              viewModel.updateProfile { it.copy(dailyGoalMinutes = newVal.toInt().coerceIn(5, 1440)) }
            },
            onMaxChange = { newMax ->
              viewModel.updateReaderSettings { s ->
                s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("daily_goal_minutes" to newMax))
              }
            }
          )

          Spacer(modifier = Modifier.height(10.dp))
          HorizontalDivider(thickness = 0.5.dp, color = hairline)
          Spacer(modifier = Modifier.height(10.dp))

          EditableRangeSlider(
            label = "年度计划阅读",
            value = profile.yearlyGoalBooks.toFloat(),
            minValue = 1f,
            currentMax = settings.effectiveSliderMax("yearly_goal_books", defaultMax = 50f, minAllowed = 5f, hardMax = 9999f),
            defaultMax = 50f,
            hardMax = 9999f,
            stepIncrement = 1f,
            unitSuffix = " 本/年",
            isDecimal = false,
            accentColor = accent,
            leadingHeaderContent = {
              Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsBadgeIcon(icon = Icons.Default.MenuBook)
                Spacer(modifier = Modifier.width(12.dp))
                Text("年度计划阅读", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
              }
            },
            testTagPrefix = "yearly_goal",
            onValueChange = { newVal ->
              viewModel.updateProfile { it.copy(yearlyGoalBooks = newVal.toInt().coerceIn(1, 9999)) }
            },
            onMaxChange = { newMax ->
              viewModel.updateReaderSettings { s ->
                s.copy(sliderMaxOverrides = s.sliderMaxOverrides + ("yearly_goal_books" to newMax))
              }
            }
          )

          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "点击滑动条右侧上限可自定义最大值，点击当前值可直接输入",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      // 3. Notification & Reminders
      ModernSettingsGroup(title = "日常提醒") {
        Column {
          ModernSettingsSwitchRow(
            icon = Icons.Default.Notifications,
            title = "每日阅读打卡提醒",
            subtitle = if (profile.notificationEnabled) "每天 ${profile.reminderTime} 发送本地提醒" else "通知已关闭",
            checked = profile.notificationEnabled,
            onCheckedChange = { isChecked ->
              if (isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                  !ReminderScheduler.hasNotificationPermission(context)
                ) {
                  notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                  viewModel.applyReminderSchedule(true, profile.reminderTime)
                }
              } else {
                viewModel.applyReminderSchedule(false, profile.reminderTime)
              }
            }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsClickableRow(
            icon = Icons.Default.Schedule,
            title = "提醒时间",
            value = profile.reminderTime,
            onClick = { openReminderTimePicker() }
          )
        }
      }

      // 4. Global Appearance & Reading Preferences
      ModernSettingsGroup(title = "外观与全局偏好") {
        Column {
          // Visual UI Style Switcher (Apple Liquid Glass vs Google Pixel Material You)
          UiStyleSelectorSection(
            selectedStyle = settings.appUiStyle,
            onSelectStyle = { newStyle ->
              viewModel.updateReaderSettings { it.copy(appUiStyle = newStyle) }
            }
          )

          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 14.dp)
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              SettingsBadgeIcon(icon = Icons.Default.Brightness6)
              Spacer(modifier = Modifier.width(12.dp))
              Text("应用外观模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.height(10.dp))
            // Appearance Mode Switcher (Pixel Material 3 Pill Bar vs Apple Segmented Control)
            Surface(
              color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant,
              shape = if (pixelStyle) CircleShape else RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(if (pixelStyle) 4.dp else 3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
              ) {
                AppThemeMode.entries.forEach { mode ->
                  val isSelected = settings.appThemeMode == mode
                  val segShape = if (pixelStyle) CircleShape else RoundedCornerShape(8.dp)
                  Surface(
                    color = when {
                      isSelected && pixelStyle -> MaterialTheme.colorScheme.secondaryContainer
                      isSelected -> MaterialTheme.colorScheme.surface
                      else -> Color.Transparent
                    },
                    shape = segShape,
                    border = if (isSelected && !pixelStyle) BorderStroke(0.5.dp, hairline) else null,
                    shadowElevation = if (isSelected && !pixelStyle) 1.dp else 0.dp,
                    modifier = Modifier
                      .weight(1f)
                      .height(if (pixelStyle) 36.dp else 34.dp)
                      .clip(segShape)
                      .clickable {
                        viewModel.updateReaderSettings { it.copy(appThemeMode = mode) }
                      }
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = mode.label,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                          isSelected && pixelStyle -> MaterialTheme.colorScheme.onSecondaryContainer
                          isSelected -> MaterialTheme.colorScheme.onSurface
                          else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                      )
                    }
                  }
                }
              }
            }
          }

          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsClickableRow(
            icon = Icons.Default.Palette,
            title = "默认阅读纸张",
            value = settings.theme.label,
            onClick = { showPaperDialog = true }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsClickableRow(
            icon = Icons.Default.AutoStories,
            title = "默认翻页效果",
            value = settings.pageTurnMode.label,
            onClick = { showPageTurnDialog = true }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsClickableRow(
            icon = Icons.Default.TextFields,
            title = "默认字形排版",
            value = settings.activeFontLabel,
            onClick = { showFontDialog = true }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsSwitchRow(
            icon = Icons.Default.FormatColorText,
            title = "角色对话彩笔波浪高亮",
            subtitle = "支持引号及嵌套 「」『』 括号着色",
            checked = settings.dialogueHighlightEnabled,
            onCheckedChange = { isChecked ->
              viewModel.updateReaderSettings { it.copy(dialogueHighlightEnabled = isChecked) }
            }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsSwitchRow(
            icon = Icons.Default.Palette,
            title = "多角色自动轮换配色",
            subtitle = "不同对话交替着色，便于区分说话角色",
            checked = settings.cycleSpeakerColors,
            onCheckedChange = { cycle ->
              viewModel.updateReaderSettings { it.copy(cycleSpeakerColors = cycle) }
            }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsSwitchRow(
            icon = Icons.Default.VolumeUp,
            title = "音量按键翻页",
            subtitle = "物理音量加/减键翻页",
            checked = settings.volumeKeyPagingEnabled,
            onCheckedChange = { isChecked ->
              viewModel.updateReaderSettings { it.copy(volumeKeyPagingEnabled = isChecked) }
            }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsSwitchRow(
            icon = Icons.Default.TouchApp,
            title = "点击屏幕边缘翻页",
            subtitle = "左侧 28% 前翻，右侧 28% 后翻",
            checked = settings.tapToTurnPageEnabled,
            onCheckedChange = { isChecked ->
              viewModel.updateReaderSettings { it.copy(tapToTurnPageEnabled = isChecked) }
            }
          )
        }
      }

      // 5. Full-Package Backup, Lossless Migration & About
      ModernSettingsGroup(title = "整包备份与升级保护") {
        Column {
          val lastBackupSubtitle = if (lastBackupTimeMillis > 0L) {
            "上次备份：${backupDateFormat.format(Date(lastBackupTimeMillis))} · 含书库、进度、字体、水印与插图"
          } else {
            "打包全部书籍、阅读进度、书签、统计、导入字体、水印与设置"
          }

          ModernSettingsActionRow(
            icon = Icons.Default.Backup,
            title = "一键导出整包备份",
            subtitle = lastBackupSubtitle,
            badgeText = if (isBackupBusy) "处理中" else "ZIP",
            isLoading = isBackupBusy,
            enabled = !isBackupBusy,
            testTag = "export_full_backup_row",
            onClick = {
              viewModel.suppressNextBackgroundLock()
              exportFullBackupLauncher.launch(BackupManager.buildDefaultBackupFilename())
            }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsActionRow(
            icon = Icons.Default.Restore,
            title = "从备份包恢复数据",
            subtitle = "卸载重装或换新手机后，选择 .zip 备份一键原样还原",
            badgeText = "恢复",
            isLoading = false,
            enabled = !isBackupBusy,
            testTag = "restore_full_backup_row",
            onClick = {
              viewModel.suppressNextBackgroundLock()
              restoreBackupLauncher.launch(
                arrayOf("application/zip", "application/octet-stream", "application/json", "*/*")
              )
            }
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsInfoRow(
            icon = Icons.Default.Security,
            title = "覆盖升级无损保护",
            value = "无损迁移已开启"
          )
          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
          ModernSettingsClickableRow(
            icon = Icons.Default.Info,
            title = "关于 ReaderLife",
            value = "v1.5.0",
            onClick = { showAboutDialog = true }
          )
        }
      }

      // Privacy Lock Card (PIN + Biometric, re-locks on return from background)
      ModernSettingsGroup(title = "隐私与安全") {
        Column {
          ModernSettingsSwitchRow(
            icon = Icons.Default.Lock,
            title = "应用隐私锁",
            subtitle = if (lockConfig.enabled) "已开启 · 切回前台自动锁定" else "进入书架前需验证数字密码或指纹面容",
            checked = lockConfig.enabled,
            switchTestTag = "privacy_lock_switch",
            onCheckedChange = { enable ->
              if (enable) {
                isChangingExistingPin = false
                showPinSetupDialog = true
              } else {
                showDisablePinDialog = true
              }
            }
          )
          if (lockConfig.enabled && lockConfig.hasPinConfigured) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
            ModernSettingsSwitchRow(
              icon = Icons.Default.Fingerprint,
              title = "指纹 / 面容快捷解锁",
              subtitle = if (biometricsSupported) "唤起系统生物识别自动解锁" else "当前设备未检测到可用生物识别，将使用 PIN 解锁",
              checked = lockConfig.biometricEnabled && biometricsSupported,
              enabled = biometricsSupported,
              switchTestTag = "privacy_biometric_switch",
              onCheckedChange = { enabled ->
                if (biometricsSupported) {
                  viewModel.setBiometricUnlockEnabled(enabled)
                }
              }
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = hairline)
            ModernSettingsClickableRow(
              icon = Icons.Default.Edit,
              title = "修改数字隐私密码",
              value = "4-6 位",
              onClick = {
                isChangingExistingPin = true
                showPinSetupDialog = true
              }
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(116.dp))
    }
  }

  if (showPinSetupDialog) {
    PinSetupDialog(
      title = if (isChangingExistingPin) "修改隐私密码" else "设置应用隐私密码",
      requireOldPin = isChangingExistingPin && lockConfig.hasPinConfigured,
      onVerifyOldPin = { viewModel.verifyPrivacyPinAsync(it).isSuccess },
      onVerifyOldPinResult = { viewModel.verifyPrivacyPinAsync(it) },
      lockoutUntilMillis = lockConfig.lockoutUntilMillis,
      onDismiss = { showPinSetupDialog = false },
      onConfirmNewPin = { newPin ->
        viewModel.setPrivacyPinAndEnableAsync(
          newPin = newPin,
          enableBiometric = biometricsSupported
        )
        showPinSetupDialog = false
      }
    )
  }

  if (showDisablePinDialog) {
    PinVerifyDialog(
      title = "验证密码以关闭隐私锁",
      description = "请输入当前隐私密码以确认关闭应用隐私锁。",
      confirmLabel = "确认关闭",
      onVerifyPinResult = { pin -> viewModel.disablePrivacyLockAsync(pin) },
      lockoutUntilMillis = lockConfig.lockoutUntilMillis,
      onDismiss = { showDisablePinDialog = false },
      onVerified = { showDisablePinDialog = false }
    )
  }

  // Default Paper Picker Dialog
  if (showPaperDialog) {
    AlertDialog(
      onDismissRequest = { showPaperDialog = false },
      shape = RoundedCornerShape(20.dp),
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("选择默认阅读纸张", fontWeight = FontWeight.SemiBold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          ReaderTheme.entries.forEach { theme ->
            val selected = settings.theme == theme
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .clickable {
                  viewModel.updateReaderSettings { it.copy(theme = theme) }
                  showPaperDialog = false
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Surface(
                color = theme.backgroundColor,
                shape = CircleShape,
                border = BorderStroke(0.5.dp, hairline),
                modifier = Modifier.size(22.dp)
              ) {}
              Spacer(modifier = Modifier.width(12.dp))
              Text(theme.label, modifier = Modifier.weight(1f), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
              if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showPaperDialog = false }) { Text("关闭") }
      }
    )
  }

  // Default Page Turn Effect Dialog
  if (showPageTurnDialog) {
    AlertDialog(
      onDismissRequest = { showPageTurnDialog = false },
      shape = RoundedCornerShape(20.dp),
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("选择默认翻页效果", fontWeight = FontWeight.SemiBold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          PageTurnMode.entries.forEach { mode ->
            val selected = settings.pageTurnMode == mode
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .clickable {
                  viewModel.updateReaderSettings { it.copy(pageTurnMode = mode) }
                  showPageTurnDialog = false
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(mode.label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                Text(mode.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showPageTurnDialog = false }) { Text("关闭") }
      }
    )
  }

  // Default Font Picker Dialog
  if (showFontDialog) {
    AlertDialog(
      onDismissRequest = { showFontDialog = false },
      shape = RoundedCornerShape(20.dp),
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("阅读字体管理", fontWeight = FontWeight.SemiBold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val sysSelected = settings.selectedFontId == SYSTEM_FONT_ID
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(if (sysSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
              .clickable {
                viewModel.updateReaderSettings { it.copy(selectedFontId = SYSTEM_FONT_ID) }
                showFontDialog = false
              }
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("系统自带", modifier = Modifier.weight(1f), fontWeight = if (sysSelected) FontWeight.SemiBold else FontWeight.Normal)
            if (sysSelected) {
              Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
          }

          settings.customFonts.forEach { fontEntry ->
            val selected = settings.selectedFontId == fontEntry.id
            val entryFamily = remember(fontEntry.filePath) { CustomFontLoader.resolveEntry(fontEntry) }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .clickable {
                  viewModel.updateReaderSettings { it.copy(selectedFontId = fontEntry.id) }
                  showFontDialog = false
                }
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = fontEntry.displayName,
                fontFamily = entryFamily,
                modifier = Modifier.weight(1f),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
              )
              if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
              }
              IconButton(onClick = { viewModel.deleteCustomFont(fontEntry) }) {
                Icon(Icons.Default.Delete, contentDescription = "删除字体", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
              }
            }
          }

          Spacer(modifier = Modifier.height(6.dp))
          Button(
            onClick = {
              viewModel.suppressNextBackgroundLock()
              fontPicker.launch(
                arrayOf("font/*", "application/x-font-ttf", "application/x-font-opentype", "application/octet-stream")
              )
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = accent,
              contentColor = onAccent
            ),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_import_font_button")
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("导入本地字体 (.ttf / .otf / .ttc)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showFontDialog = false }) { Text("完成") }
      }
    )
  }

  // Edit Profile Dialog
  if (showEditProfileDialog) {
    var tempNickname by remember { mutableStateOf(profile.nickname) }
    var tempMotto by remember { mutableStateOf(profile.motto) }

    AlertDialog(
      onDismissRequest = { showEditProfileDialog = false },
      shape = RoundedCornerShape(20.dp),
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("编辑读者名片", fontWeight = FontWeight.SemiBold, fontFamily = PlusJakartaSansFontFamily) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          OutlinedTextField(
            value = tempNickname,
            onValueChange = { tempNickname = it },
            label = { Text("读者昵称") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent),
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = tempMotto,
            onValueChange = { tempMotto = it },
            label = { Text("读书座右铭") },
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent),
            modifier = Modifier.fillMaxWidth()
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateProfile {
              it.copy(
                nickname = tempNickname.ifBlank { "知书漫行者" },
                motto = tempMotto.ifBlank { "静水流深，读书明心。" }
              )
            }
            showEditProfileDialog = false
          },
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = onAccent
          ),
          elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
        ) {
          Text("保存修改", fontWeight = FontWeight.Medium)
        }
      },
      dismissButton = {
        TextButton(onClick = { showEditProfileDialog = false }) {
          Text("取消")
        }
      }
    )
  }

  // About Dialog
  if (showAboutDialog) {
    AlertDialog(
      onDismissRequest = { showAboutDialog = false },
      shape = RoundedCornerShape(20.dp),
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(34.dp)
              .clip(CircleShape)
              .background(accent),
            contentAlignment = Alignment.Center
          ) {
            Text("阅", color = onAccent, fontSize = 17.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)
          }
          Spacer(modifier = Modifier.width(10.dp))
          Text("ReaderLife", fontWeight = FontWeight.Bold, fontFamily = PlusJakartaSansFontFamily)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("ReaderLife 是一款专注于本地沉浸阅读与全周期阅读数据统计的极简阅读器。", style = MaterialTheme.typography.bodyMedium)
          Spacer(modifier = Modifier.height(2.dp))
          Text("核心特性", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
          Text("• EPUB 图文混排 / TXT 本地解析与阅读进度自动保存", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text("• 极简装帧封面编辑、可调字重、字号与首行缩进", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text("• 彩笔波浪角色对话高亮，支持指定说话人配色", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text("• 六种翻页动效（滚动、平移、覆盖、仿真、淡入淡出、无动画）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text("• 支持导入本地 .ttf / .otf / .ttc 字体与相册水印背景", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text("• 整包 ZIP 离线备份恢复与数据库无损升级保护", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        Button(
          onClick = { showAboutDialog = false },
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = onAccent
          ),
          elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
        ) {
          Text("返回阅读", fontWeight = FontWeight.Medium)
        }
      }
    )
  }

  // Backup Restore Preview & Mode Confirmation Dialog
  val pending = pendingRestore
  if (pending != null) {
    BackupRestoreConfirmDialog(
      preview = pending.preview,
      dateFormat = backupDateFormat,
      onDismiss = { viewModel.dismissPendingRestore() },
      onConfirm = { mode -> viewModel.confirmRestoreFromBackup(mode) }
    )
  }
}

@Composable
fun BackupRestoreConfirmDialog(
  preview: BackupPreview,
  dateFormat: SimpleDateFormat,
  onDismiss: () -> Unit,
  onConfirm: (RestoreMode) -> Unit
) {
  val accent = MaterialTheme.colorScheme.primary
  val onAccent = MaterialTheme.colorScheme.onPrimary
  val hairline = MaterialTheme.colorScheme.outlineVariant
  var selectedMode by remember(preview) {
    mutableStateOf(if (preview.isLegacyJson) RestoreMode.MERGE else RestoreMode.REPLACE_ALL)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(22.dp),
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Text(
        text = if (preview.isLegacyJson) "发现旧版 JSON 备份" else "确认恢复整包备份",
        fontWeight = FontWeight.SemiBold,
        fontFamily = PlusJakartaSansFontFamily
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Backup content summary card
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(0.5.dp, hairline),
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            if (preview.exportedAt > 0L) {
              Text(
                text = "备份时间：${dateFormat.format(Date(preview.exportedAt))}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            if (preview.isLegacyJson) {
              Text(
                text = "包含个人名片与 ${preview.sessionCount} 条阅读统计记录（旧版 JSON 不含书籍原文与字体）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
              )
            } else {
              Text(
                text = "${preview.bookCount} 本书 · ${preview.chapterCount} 章节 · ${preview.bookmarkCount} 条书签",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
              )
              val extras = buildList {
                add("${preview.sessionCount} 条阅读记录")
                if (preview.fontCount > 0) add("${preview.fontCount} 个字体")
                if (preview.epubImageCount > 0) add("${preview.epubImageCount} 张插图")
                if (preview.hasWatermark) add("自定义水印")
              }.joinToString(" · ")
              Text(
                text = extras,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }

        if (!preview.isLegacyJson) {
          // Mode 1: Replace All
          Surface(
            color = if (selectedMode == RestoreMode.REPLACE_ALL) {
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
              width = if (selectedMode == RestoreMode.REPLACE_ALL) 1.5.dp else 0.5.dp,
              color = if (selectedMode == RestoreMode.REPLACE_ALL) accent else hairline
            ),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .clickable { selectedMode = RestoreMode.REPLACE_ALL }
              .testTag("restore_mode_replace")
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              RadioButton(
                selected = selectedMode == RestoreMode.REPLACE_ALL,
                onClick = { selectedMode = RestoreMode.REPLACE_ALL }
              )
              Column(modifier = Modifier.weight(1f)) {
                Text("完整覆盖恢复（推荐）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                  "换机或重装后 100% 还原书库、进度、字体、水印与全部设置",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          }

          // Mode 2: Merge
          Surface(
            color = if (selectedMode == RestoreMode.MERGE) {
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
              width = if (selectedMode == RestoreMode.MERGE) 1.5.dp else 0.5.dp,
              color = if (selectedMode == RestoreMode.MERGE) accent else hairline
            ),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .clickable { selectedMode = RestoreMode.MERGE }
              .testTag("restore_mode_merge")
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              RadioButton(
                selected = selectedMode == RestoreMode.MERGE,
                onClick = { selectedMode = RestoreMode.MERGE }
              )
              Column(modifier = Modifier.weight(1f)) {
                Text("智能合并导入", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                  "保留当前书籍与设置，仅补充备份中的新书、书签、字体与统计",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(selectedMode) },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = accent,
          contentColor = onAccent
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        modifier = Modifier.testTag("confirm_restore_button")
      ) {
        Text("开始恢复", fontWeight = FontWeight.Medium)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("cancel_restore_button")
      ) {
        Text("取消")
      }
    }
  )
}

@Composable
fun ModernSettingsActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  badgeText: String,
  isLoading: Boolean = false,
  enabled: Boolean = true,
  testTag: String = "",
  onClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
      .clickable(enabled = enabled) { onClick() }
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    SettingsBadgeIcon(icon = icon)
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
      Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(modifier = Modifier.width(8.dp))
    if (isLoading) {
      CircularProgressIndicator(
        modifier = Modifier.size(18.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.primary
      )
    } else {
      val pixelStyle = isPixelStyle
      Surface(
        color = if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape
      ) {
        Text(
          text = badgeText,
          style = MaterialTheme.typography.labelSmall,
          color = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
      }
    }
  }
}

@Composable
fun SettingsBadgeIcon(icon: ImageVector) {
  val pixelStyle = isPixelStyle
  Box(
    modifier = Modifier
      .size(34.dp)
      .clip(if (pixelStyle) CircleShape else RoundedCornerShape(9.dp))
      .background(if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant),
    contentAlignment = Alignment.Center
  ) {
    Icon(
      icon,
      contentDescription = null,
      tint = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(17.dp)
    )
  }
}

@Composable
fun ModernSettingsGroup(
  title: String,
  content: @Composable () -> Unit
) {
  val pixelStyle = isPixelStyle
  Column {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = if (pixelStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      fontFamily = PlusJakartaSansFontFamily,
      letterSpacing = 0.4.sp,
      modifier = Modifier.padding(start = if (pixelStyle) 10.dp else 4.dp, bottom = 8.dp)
    )
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(if (pixelStyle) 24.dp else 18.dp),
      colors = CardDefaults.cardColors(
        containerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
      ),
      border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
      elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
      content()
    }
  }
}

@Composable
fun ModernSettingsSwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true,
  switchTestTag: String? = null
) {
  AccessibleSwitchRow(
    title = title,
    subtitle = subtitle,
    checked = checked,
    onCheckedChange = onCheckedChange,
    enabled = enabled,
    leadingContent = { SettingsBadgeIcon(icon = icon) },
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
    colors = SwitchDefaults.colors(
      checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
      checkedTrackColor = MaterialTheme.colorScheme.primary,
      uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
      uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
      uncheckedBorderColor = MaterialTheme.colorScheme.outline
    ),
    switchTestTag = switchTestTag
  )
}

@Composable
fun ModernSettingsInfoRow(
  icon: ImageVector,
  title: String,
  value: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    SettingsBadgeIcon(icon = icon)
    Spacer(modifier = Modifier.width(12.dp))
    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    Surface(
      color = MaterialTheme.colorScheme.surfaceVariant,
      shape = CircleShape
    ) {
      Text(
        text = value,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
      )
    }
  }
}

@Composable
fun ModernSettingsClickableRow(
  icon: ImageVector,
  title: String,
  value: String,
  onClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onClick() }
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    SettingsBadgeIcon(icon = icon)
    Spacer(modifier = Modifier.width(12.dp))
    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(modifier = Modifier.width(4.dp))
    Icon(
      Icons.Default.ChevronRight,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
      modifier = Modifier.size(18.dp)
    )
  }
}

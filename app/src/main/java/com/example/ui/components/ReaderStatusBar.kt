package com.example.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.preferences.ReaderTheme
import com.example.preferences.TapZonePreset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure helper mapping a horizontal tap fraction (0f..1f) + TapZonePreset into:
 *   -1 = previous page
 *    0 = toggle reader menu (center zone)
 *   +1 = next page
 */
fun resolveTapZoneAction(
  tapFractionX: Float,
  preset: TapZonePreset,
  tapToTurnEnabled: Boolean = true
): Int {
  if (!tapToTurnEnabled) return 0
  val x = tapFractionX.coerceIn(0f, 1f)
  val isLeft = x < 0.28f
  val isRight = x > 0.72f
  if (!isLeft && !isRight) return 0

  return when (preset) {
    TapZonePreset.STANDARD -> if (isLeft) -1 else 1
    TapZonePreset.LEFT_HAND_NEXT -> 1
    TapZonePreset.SWAPPED -> if (isLeft) 1 else -1
  }
}

@Composable
fun ReaderStatusBar(
  chapterTitle: String,
  pageText: String,
  bookProgressPercent: Int,
  textColor: Color,
  horizontalPadding: Dp,
  showTime: Boolean,
  showBattery: Boolean,
  showPage: Boolean,
  showProgress: Boolean,
  modifier: Modifier = Modifier,
  mutedTextColor: Color = textColor.copy(alpha = ReaderTheme.MUTED_TEXT_ALPHA),
  mutedIconColor: Color = textColor.copy(alpha = ReaderTheme.MUTED_ICON_ALPHA)
) {
  val context = LocalContext.current
  val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

  var currentTime by remember { mutableStateOf(timeFormat.format(Date())) }
  var batteryPercent by remember { mutableIntStateOf(-1) }
  var isCharging by remember { mutableStateOf(false) }

  DisposableEffect(context, showTime, showBattery) {
    fun readBattery(intent: Intent?) {
      if (intent == null) return
      val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
      val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
      if (level >= 0 && scale > 0) {
        batteryPercent = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
      }
      val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
      isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    }

    if (showTime) {
      currentTime = timeFormat.format(Date())
    }
    if (showBattery) {
      val sticky = try {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      } catch (_: Exception) {
        null
      }
      readBattery(sticky)
    }

    val receiver = object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        when (intent?.action) {
          Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED -> {
            currentTime = timeFormat.format(Date())
          }
          Intent.ACTION_BATTERY_CHANGED -> {
            readBattery(intent)
          }
        }
      }
    }

    val filter = IntentFilter().apply {
      if (showTime) {
        addAction(Intent.ACTION_TIME_TICK)
        addAction(Intent.ACTION_TIME_CHANGED)
      }
      if (showBattery) {
        addAction(Intent.ACTION_BATTERY_CHANGED)
      }
    }

    var registered = false
    if (filter.countActions() > 0) {
      try {
        context.registerReceiver(receiver, filter)
        registered = true
      } catch (_: Exception) {
        registered = false
      }
    }

    onDispose {
      if (registered) {
        try {
          context.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
      }
    }
  }

  val statusTextColor = mutedTextColor
  val statusIconColor = mutedIconColor

  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = horizontalPadding, vertical = 8.dp)
      .testTag("reader_bottom_status_bar"),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    // Left cluster: Time + Battery (or Chapter title fallback if both off)
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.weight(1f, fill = false)
    ) {
      if (showTime) {
        Text(
          text = currentTime,
          fontSize = 10.5.sp,
          color = statusTextColor,
          maxLines = 1,
          modifier = Modifier.testTag("status_bar_time")
        )
      }
      if (showTime && showBattery && batteryPercent >= 0) {
        Spacer(modifier = Modifier.width(8.dp))
      }
      if (showBattery && batteryPercent >= 0) {
        Icon(
          imageVector = if (isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
          contentDescription = "电量 $batteryPercent%",
          tint = statusIconColor,
          modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(2.dp))
        Text(
          text = "$batteryPercent%",
          fontSize = 10.5.sp,
          color = statusTextColor,
          maxLines = 1,
          modifier = Modifier.testTag("status_bar_battery")
        )
      }
      if (!showTime && (!showBattery || batteryPercent < 0)) {
        Text(
          text = chapterTitle,
          fontSize = 10.5.sp,
          color = statusTextColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    Spacer(modifier = Modifier.width(12.dp))

    // Right cluster: Page info + Whole-book progress %
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (showPage && pageText.isNotBlank()) {
        Text(
          text = pageText,
          fontSize = 10.5.sp,
          color = statusTextColor,
          maxLines = 1,
          modifier = Modifier.testTag("status_bar_page")
        )
      }
      if (showPage && pageText.isNotBlank() && showProgress) {
        Text(
          text = "  •  ",
          fontSize = 10.5.sp,
          color = statusTextColor
        )
      }
      if (showProgress) {
        Text(
          text = "${bookProgressPercent.coerceIn(0, 100)}%",
          fontSize = 10.5.sp,
          color = statusTextColor,
          maxLines = 1,
          modifier = Modifier.testTag("status_bar_progress")
        )
      }
    }
  }
}

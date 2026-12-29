package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import com.example.ui.theme.isPixelStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

private enum class SliderEditMode {
  NONE,
  EDIT_MAX,
  EDIT_VALUE
}

/**
 * Snaps a raw numeric value to the nearest step increment and clamps within [min, max].
 */
internal fun snapSliderValue(
  rawValue: Float,
  minValue: Float,
  maxValue: Float,
  stepIncrement: Float
): Float {
  val clamped = rawValue.coerceIn(minValue, maxValue)
  if (stepIncrement <= 0f) return clamped
  val stepped = round((clamped - minValue) / stepIncrement) * stepIncrement + minValue
  return stepped.coerceIn(minValue, maxValue)
}

/**
 * Resolves a user-entered custom maximum or direct value for an EditableRangeSlider.
 * Returns null if the string cannot be parsed into a finite number.
 */
internal fun parseAndClampCustomMax(
  input: String,
  minAllowedMax: Float,
  hardMax: Float
): Float? {
  val parsed = input.trim().toFloatOrNull() ?: return null
  if (!parsed.isFinite()) return null
  return parsed.coerceIn(minAllowedMax, hardMax)
}

/**
 * Reusable numeric slider with:
 * - Silky-smooth continuous thumb tracking during drags with deduplicated snapped callbacks.
 * - Clickable current-value pill to type an exact value directly (automatically expanding max if needed).
 * - Clickable max-value chip on the right end of the slider so users can directly type a custom maximum
 *   (and optionally apply it immediately) with automatic scroll-into-view inside bottom sheets and settings screens.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun EditableRangeSlider(
  label: String,
  value: Float,
  minValue: Float,
  currentMax: Float,
  defaultMax: Float,
  hardMax: Float,
  stepIncrement: Float,
  unitSuffix: String,
  isDecimal: Boolean = false,
  accentColor: Color = MaterialTheme.colorScheme.primary,
  valueFormatter: (Float) -> String = { v ->
    if (isDecimal) "${String.format(Locale.getDefault(), "%.1f", v)}$unitSuffix"
    else "${v.toInt()}$unitSuffix"
  },
  boundFormatter: (Float) -> String = { v ->
    if (isDecimal) String.format(Locale.getDefault(), "%.1f", v)
    else "${v.toInt()}"
  },
  leadingHeaderContent: (@Composable () -> Unit)? = null,
  testTagPrefix: String,
  onValueChange: (Float) -> Unit,
  onMaxChange: (Float) -> Unit,
  onValueChangeFinished: (() -> Unit)? = null,
  modifier: Modifier = Modifier
) {
  val safeMinMax = (minValue + stepIncrement.coerceAtLeast(if (isDecimal) 0.1f else 1f)).coerceAtMost(hardMax)
  val effectiveMax = maxOf(currentMax, value).coerceIn(safeMinMax, hardMax)

  // Track continuous raw finger position locally while dragging so the thumb never snaps/stutters
  var isDragging by remember { mutableStateOf(false) }
  var rawDragPosition by remember { mutableFloatStateOf(value.coerceIn(minValue, effectiveMax)) }
  var lastEmittedValue by remember { mutableFloatStateOf(value) }

  if (!isDragging) {
    lastEmittedValue = value
  }

  val sliderPosition = if (isDragging) {
    rawDragPosition.coerceIn(minValue, effectiveMax)
  } else {
    value.coerceIn(minValue, effectiveMax)
  }
  val displayedValue = if (isDragging) {
    snapSliderValue(rawDragPosition, minValue, effectiveMax, stepIncrement)
  } else {
    value
  }

  var editMode by remember { mutableStateOf(SliderEditMode.NONE) }
  var inputText by remember { mutableStateOf("") }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  val bringIntoViewRequester = remember { BringIntoViewRequester() }

  LaunchedEffect(editMode) {
    if (editMode != SliderEditMode.NONE) {
      delay(120)
      bringIntoViewRequester.bringIntoView()
    }
  }

  fun submitPrimaryAction() {
    if (editMode == SliderEditMode.EDIT_MAX) {
      val parsed = parseAndClampCustomMax(inputText, safeMinMax, hardMax)
      if (parsed == null) {
        errorMsg = "请输入有效数字"
      } else {
        onMaxChange(parsed)
        onValueChange(parsed)
        editMode = SliderEditMode.NONE
      }
    } else if (editMode == SliderEditMode.EDIT_VALUE) {
      val parsed = parseAndClampCustomMax(inputText, minValue, hardMax)
      if (parsed == null) {
        errorMsg = "请输入有效数字"
      } else {
        if (parsed > effectiveMax) onMaxChange(parsed)
        onValueChange(parsed)
        editMode = SliderEditMode.NONE
      }
    }
  }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .bringIntoViewRequester(bringIntoViewRequester)
  ) {
    // Header Row: label + clickable current value pill
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      if (leadingHeaderContent != null) {
        Box(modifier = Modifier.weight(1f)) {
          leadingHeaderContent()
        }
      } else {
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Medium
        )
      }

      Box(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .clip(CircleShape)
          .clickable {
            if (editMode == SliderEditMode.EDIT_VALUE) {
              editMode = SliderEditMode.NONE
            } else {
              inputText = boundFormatter(displayedValue)
              errorMsg = null
              editMode = SliderEditMode.EDIT_VALUE
            }
          }
          .testTag("${testTagPrefix}_value_button"),
        contentAlignment = Alignment.CenterEnd
      ) {
        Surface(
          color = accentColor.copy(alpha = if (editMode == SliderEditMode.EDIT_VALUE) 0.22f else 0.12f),
          shape = CircleShape
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = valueFormatter(displayedValue),
              style = MaterialTheme.typography.labelSmall,
              color = accentColor,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = Icons.Default.Edit,
              contentDescription = "手动输入$label",
              tint = accentColor.copy(alpha = 0.8f),
              modifier = Modifier.size(12.dp)
            )
          }
        }
      }
    }

    // Slider Row: [min] ----(Slider)---- [clickable Max]
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = boundFormatter(minValue),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(end = 6.dp)
      )

      AccessibleSlider(
        value = sliderPosition,
        onValueChange = { raw ->
          isDragging = true
          rawDragPosition = raw.coerceIn(minValue, effectiveMax)
          val snapped = snapSliderValue(raw, minValue, effectiveMax, stepIncrement)
          if (abs(snapped - lastEmittedValue) >= 0.0001f) {
            lastEmittedValue = snapped
            onValueChange(snapped)
          }
        },
        contentDescription = label,
        stateDescription = valueFormatter(displayedValue),
        onValueChangeFinished = {
          val finalSnapped = snapSliderValue(rawDragPosition, minValue, effectiveMax, stepIncrement)
          isDragging = false
          if (abs(finalSnapped - lastEmittedValue) >= 0.0001f) {
            lastEmittedValue = finalSnapped
            onValueChange(finalSnapped)
          }
          onValueChangeFinished?.invoke()
        },
        valueRange = minValue..effectiveMax,
        colors = ReaderControlDefaults.sliderColors(accentColor = accentColor),
        modifier = Modifier
          .weight(1f)
          .testTag("${testTagPrefix}_slider")
      )

      val pixelStyle = isPixelStyle
      // Clickable Max chip on the right side of the slider
      Box(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .clip(if (pixelStyle) CircleShape else RoundedCornerShape(10.dp))
          .clickable {
            if (editMode == SliderEditMode.EDIT_MAX) {
              editMode = SliderEditMode.NONE
            } else {
              inputText = boundFormatter(effectiveMax)
              errorMsg = null
              editMode = SliderEditMode.EDIT_MAX
            }
          }
          .testTag("${testTagPrefix}_max_button"),
        contentAlignment = Alignment.Center
      ) {
        Surface(
          color = if (pixelStyle) {
            if (editMode == SliderEditMode.EDIT_MAX) {
              MaterialTheme.colorScheme.secondaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceContainerHigh
            }
          } else {
            if (editMode == SliderEditMode.EDIT_MAX) {
              accentColor.copy(alpha = 0.16f)
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            }
          },
          shape = if (pixelStyle) CircleShape else RoundedCornerShape(9.dp),
          border = if (pixelStyle) {
            null
          } else {
            BorderStroke(
              width = if (editMode == SliderEditMode.EDIT_MAX) 1.dp else 0.5.dp,
              color = if (editMode == SliderEditMode.EDIT_MAX) accentColor else MaterialTheme.colorScheme.outlineVariant
            )
          }
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = boundFormatter(effectiveMax),
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold,
              color = if (pixelStyle && editMode == SliderEditMode.EDIT_MAX) {
                MaterialTheme.colorScheme.onSecondaryContainer
              } else {
                accentColor
              }
            )
            Spacer(modifier = Modifier.width(3.dp))
            Icon(
              imageVector = Icons.Default.Edit,
              contentDescription = "自定义${label}最大值",
              tint = if (pixelStyle && editMode == SliderEditMode.EDIT_MAX) {
                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
              } else {
                accentColor.copy(alpha = 0.8f)
              },
              modifier = Modifier.size(11.dp)
            )
          }
        }
      }
    }

    // Inline Expandable Custom Input Card (works smoothly inside BottomSheets & Settings screens)
    val pixelStyleCard = isPixelStyle
    AnimatedVisibility(
      visible = editMode != SliderEditMode.NONE,
      enter = fadeIn() + expandVertically(),
      exit = fadeOut() + shrinkVertically()
    ) {
      val isEditingMax = editMode == SliderEditMode.EDIT_MAX
      val allowedMin = if (isEditingMax) safeMinMax else minValue
      val suffixDisplay = if (unitSuffix.isNotBlank()) " (${unitSuffix.trim()})" else ""

      Surface(
        color = if (pixelStyleCard) {
          MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
          MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        shape = if (pixelStyleCard) RoundedCornerShape(16.dp) else RoundedCornerShape(14.dp),
        border = if (pixelStyleCard) null else BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 4.dp, bottom = 8.dp)
      ) {
        Column(modifier = Modifier.padding(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = if (isEditingMax) {
                "自定义「$label」最大值（${boundFormatter(allowedMin)} ~ ${boundFormatter(hardMax)}$suffixDisplay）"
              } else {
                "输入「$label」数值（${boundFormatter(allowedMin)} ~ ${boundFormatter(hardMax)}$suffixDisplay）"
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f)
            )

            if (isEditingMax && effectiveMax != defaultMax) {
              TextButton(
                onClick = {
                  onMaxChange(defaultMax)
                  if (value > defaultMax) onValueChange(defaultMax)
                  editMode = SliderEditMode.NONE
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.testTag("${testTagPrefix}_max_reset_button")
              ) {
                Text("恢复默认", fontSize = 11.sp, color = accentColor)
              }
            }
          }

          Spacer(modifier = Modifier.height(6.dp))

          OutlinedTextField(
            value = inputText,
            onValueChange = {
              inputText = it
              errorMsg = null
            },
            label = { Text(if (isEditingMax) "输入新的滑动条最大值" else "输入目标数值", fontSize = 12.sp) },
            singleLine = true,
            isError = errorMsg != null,
            supportingText = errorMsg?.let { msg -> { LiveStatusText(text = msg, mode = LiveRegionMode.Assertive) } },
            keyboardOptions = KeyboardOptions(
              keyboardType = if (isDecimal) KeyboardType.Decimal else KeyboardType.Number,
              imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
              onDone = { submitPrimaryAction() }
            ),
            shape = if (pixelStyleCard) RoundedCornerShape(16.dp) else RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .semantics {
                errorMsg?.let { error(it) }
              }
              .testTag(if (isEditingMax) "${testTagPrefix}_max_input" else "${testTagPrefix}_value_input")
          )

          Spacer(modifier = Modifier.height(8.dp))

          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            TextButton(
              onClick = { editMode = SliderEditMode.NONE },
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
              Text("取消", fontSize = 12.sp)
            }

            if (isEditingMax) {
              OutlinedButton(
                onClick = {
                  val parsed = parseAndClampCustomMax(inputText, safeMinMax, hardMax)
                  if (parsed == null) {
                    errorMsg = "请输入有效数字"
                  } else {
                    onMaxChange(parsed)
                    if (value > parsed) onValueChange(parsed)
                    editMode = SliderEditMode.NONE
                  }
                },
                shape = if (pixelStyleCard) CircleShape else RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("${testTagPrefix}_max_confirm_button")
              ) {
                Text("仅设上限", fontSize = 12.sp)
              }

              Button(
                onClick = { submitPrimaryAction() },
                shape = if (pixelStyleCard) CircleShape else RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = accentColor,
                  contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                modifier = Modifier.testTag("${testTagPrefix}_max_apply_button")
              ) {
                Text("设上限并应用", fontSize = 12.sp)
              }
            } else {
              Button(
                onClick = { submitPrimaryAction() },
                shape = if (pixelStyleCard) CircleShape else RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = accentColor,
                  contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                modifier = Modifier.testTag("${testTagPrefix}_value_confirm_button")
              ) {
                Text("确定", fontSize = 12.sp)
              }
            }
          }
        }
      }
    }
  }
}

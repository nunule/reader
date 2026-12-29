package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.pageDown
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.pageUp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.preferences.CharacterShortcutMode

data class ReaderAccessibilityLabels(
  val previousPage: String,
  val nextPage: String,
  val toggleControls: String,
  val pauseAutoRead: String,
  val resumeAutoRead: String,
  val highlightParagraph: String
)

@Composable
fun rememberReaderAccessibilityLabels(): ReaderAccessibilityLabels {
  val previousPage = stringResource(R.string.a11y_reader_prev_page)
  val nextPage = stringResource(R.string.a11y_reader_next_page)
  val toggleControls = stringResource(R.string.a11y_reader_toggle_controls)
  val pauseAutoRead = stringResource(R.string.a11y_reader_pause_autoread)
  val resumeAutoRead = stringResource(R.string.a11y_reader_resume_autoread)
  val highlightParagraph = stringResource(R.string.a11y_reader_highlight_paragraph)
  return remember(
    previousPage,
    nextPage,
    toggleControls,
    pauseAutoRead,
    resumeAutoRead,
    highlightParagraph
  ) {
    ReaderAccessibilityLabels(
      previousPage = previousPage,
      nextPage = nextPage,
      toggleControls = toggleControls,
      pauseAutoRead = pauseAutoRead,
      resumeAutoRead = resumeAutoRead,
      highlightParagraph = highlightParagraph
    )
  }
}

/**
 * Reusable high-contrast 2dp focus indicator (WCAG 2.2 SC 2.4.7 / SC 1.4.11, Technique G195).
 */
@Composable
fun Modifier.accessibleFocusRing(
  isFocused: Boolean,
  shape: Shape = RoundedCornerShape(8.dp),
  color: Color = MaterialTheme.colorScheme.primary,
  width: Dp = 2.dp
): Modifier = if (isFocused) {
  this.border(width = width, color = color, shape = shape)
} else {
  this
}

internal fun matchesCharacterShortcutMode(
  event: KeyEvent,
  mode: CharacterShortcutMode
): Boolean = when (mode) {
  CharacterShortcutMode.OFF -> false
  CharacterShortcutMode.MODIFIER_REQUIRED -> (event.isCtrlPressed || event.isAltPressed) && !event.isMetaPressed
  CharacterShortcutMode.SINGLE_KEY -> !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
}

/**
 * Shared reader accessibility modifier exposing TalkBack / Switch Access paging and custom actions,
 * focusability, and physical keyboard bindings (ArrowLeft, ArrowRight, PageUp, PageDown, Space,
 * plus character shortcuts M, P, H and optional mode-gated character keys).
 */
@Composable
fun Modifier.readerAccessibilityControls(
  onPreviousPage: (() -> Unit)? = null,
  onNextPage: (() -> Unit)? = null,
  onScrollUp: (() -> Unit)? = onPreviousPage,
  onScrollDown: (() -> Unit)? = onNextPage,
  onToggleControls: (() -> Unit)? = null,
  onToggleAutoReadPause: (() -> Unit)? = null,
  isAutoReading: Boolean = false,
  isAutoReadPaused: Boolean = false,
  onHighlightParagraph: (() -> Unit)? = null,
  keyboardShortcutsEnabled: Boolean = true,
  characterShortcutMode: CharacterShortcutMode = CharacterShortcutMode.MODIFIER_REQUIRED,
  onCharacterKeyEvent: ((KeyEvent) -> Boolean)? = null,
  extraKeyHandler: ((KeyEvent) -> Boolean)? = null,
  extraCustomActions: List<CustomAccessibilityAction> = emptyList(),
  accessibilityStateDescription: String? = null,
  focusRequester: FocusRequester? = null,
  labels: ReaderAccessibilityLabels = rememberReaderAccessibilityLabels()
): Modifier {
  val actions = buildList {
    if (onNextPage != null) {
      add(CustomAccessibilityAction(labels.nextPage) {
        onNextPage()
        true
      })
    }
    if (onPreviousPage != null) {
      add(CustomAccessibilityAction(labels.previousPage) {
        onPreviousPage()
        true
      })
    }
    if (onToggleControls != null) {
      add(CustomAccessibilityAction(labels.toggleControls) {
        onToggleControls()
        true
      })
    }
    if (isAutoReading && onToggleAutoReadPause != null) {
      val autoReadLabel = if (isAutoReadPaused) labels.resumeAutoRead else labels.pauseAutoRead
      add(CustomAccessibilityAction(autoReadLabel) {
        onToggleAutoReadPause()
        true
      })
    }
    if (onHighlightParagraph != null) {
      add(CustomAccessibilityAction(labels.highlightParagraph) {
        onHighlightParagraph()
        true
      })
    }
    addAll(extraCustomActions)
  }

  var result = this.semantics {
    if (!accessibilityStateDescription.isNullOrBlank()) {
      stateDescription = accessibilityStateDescription
    }
    if (onPreviousPage != null) {
      pageLeft(label = labels.previousPage) {
        onPreviousPage()
        true
      }
    }
    if (onNextPage != null) {
      pageRight(label = labels.nextPage) {
        onNextPage()
        true
      }
    }
    if (onScrollUp != null) {
      pageUp(label = labels.previousPage) {
        onScrollUp()
        true
      }
    }
    if (onScrollDown != null) {
      pageDown(label = labels.nextPage) {
        onScrollDown()
        true
      }
    }
    if (actions.isNotEmpty()) {
      customActions = actions
    }
  }

  if (focusRequester != null) {
    result = result.focusRequester(focusRequester)
  }

  return result
    .focusable()
    .onPreviewKeyEvent { event ->
      if (!keyboardShortcutsEnabled || event.type != KeyEventType.KeyDown) {
        return@onPreviewKeyEvent false
      }
      val hasNoNonShiftModifiers = !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
      if (hasNoNonShiftModifiers) {
        if (extraKeyHandler?.invoke(event) == true) {
          return@onPreviewKeyEvent true
        }
        val navHandled = when (event.key) {
          Key.DirectionLeft -> onPreviousPage?.let {
            it()
            true
          } ?: false

          Key.DirectionRight -> onNextPage?.let {
            it()
            true
          } ?: false

          Key.PageUp -> onScrollUp?.let {
            it()
            true
          } ?: false

          Key.PageDown -> onScrollDown?.let {
            it()
            true
          } ?: false

          Key.Spacebar -> {
            val handler = if (event.isShiftPressed) onScrollUp else onScrollDown
            handler?.let {
              it()
              true
            } ?: false
          }

          else -> false
        }
        if (navHandled) return@onPreviewKeyEvent true
      }

      if (!matchesCharacterShortcutMode(event, characterShortcutMode)) {
        return@onPreviewKeyEvent false
      }

      if (onCharacterKeyEvent?.invoke(event) == true) {
        return@onPreviewKeyEvent true
      }

      when (event.key) {
        Key.M -> onToggleControls?.let {
          it()
          true
        } ?: false

        Key.P -> if (isAutoReading && onToggleAutoReadPause != null) {
          onToggleAutoReadPause()
          true
        } else {
          false
        }

        Key.H -> onHighlightParagraph?.let {
          it()
          true
        } ?: false

        else -> false
      }
    }
}

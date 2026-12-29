package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import com.example.ui.theme.isPixelStyle

@Composable
fun ReaderAlertDialog(
  onDismissRequest: () -> Unit,
  confirmButton: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  dismissButton: (@Composable () -> Unit)? = null,
  icon: (@Composable () -> Unit)? = null,
  title: (@Composable () -> Unit)? = null,
  text: (@Composable () -> Unit)? = null,
  appleShape: Shape = RoundedCornerShape(22.dp),
  properties: DialogProperties = DialogProperties()
) {
  val pixelStyle = isPixelStyle
  AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = confirmButton,
    modifier = modifier,
    dismissButton = dismissButton,
    icon = icon,
    title = title,
    text = text,
    shape = if (pixelStyle) RoundedCornerShape(28.dp) else appleShape,
    containerColor = if (pixelStyle) {
      MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
      MaterialTheme.colorScheme.surface
    },
    properties = properties
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderModalBottomSheet(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  sheetState: SheetState = rememberModalBottomSheetState(),
  sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
  appleShape: Shape = BottomSheetDefaults.ExpandedShape,
  dragHandle: (@Composable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
  contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
  content: @Composable ColumnScope.() -> Unit
) {
  val pixelStyle = isPixelStyle
  ModalBottomSheet(
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    sheetState = sheetState,
    sheetMaxWidth = sheetMaxWidth,
    shape = if (pixelStyle) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else appleShape,
    containerColor = if (pixelStyle) {
      MaterialTheme.colorScheme.surfaceContainerLow
    } else {
      MaterialTheme.colorScheme.surface
    },
    dragHandle = dragHandle,
    contentWindowInsets = contentWindowInsets,
    content = content
  )
}

@Composable
fun ReaderDropdownMenu(
  expanded: Boolean,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  offset: DpOffset = DpOffset(0.dp, 0.dp),
  appleShape: Shape = RoundedCornerShape(14.dp),
  properties: PopupProperties = PopupProperties(focusable = true),
  content: @Composable ColumnScope.() -> Unit
) {
  val pixelStyle = isPixelStyle
  DropdownMenu(
    expanded = expanded,
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    offset = offset,
    shape = if (pixelStyle) RoundedCornerShape(16.dp) else appleShape,
    containerColor = if (pixelStyle) {
      MaterialTheme.colorScheme.surfaceContainer
    } else {
      MaterialTheme.colorScheme.surface
    },
    properties = properties,
    content = content
  )
}

@Composable
fun ReaderDialogButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  colors: ButtonColors = ButtonDefaults.buttonColors(),
  contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
  appleShape: Shape = RoundedCornerShape(12.dp),
  content: @Composable RowScope.() -> Unit
) {
  val pixelStyle = isPixelStyle
  Button(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = if (pixelStyle) CircleShape else appleShape,
    colors = colors,
    contentPadding = contentPadding,
    content = content
  )
}

@Composable
fun ReaderDialogOutlinedButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
  contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
  appleShape: Shape = RoundedCornerShape(12.dp),
  appleBorder: BorderStroke? = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
  content: @Composable RowScope.() -> Unit
) {
  val pixelStyle = isPixelStyle
  if (pixelStyle) {
    Button(
      onClick = onClick,
      modifier = modifier,
      enabled = enabled,
      shape = CircleShape,
      colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
      ),
      contentPadding = contentPadding,
      content = content
    )
  } else {
    OutlinedButton(
      onClick = onClick,
      modifier = modifier,
      enabled = enabled,
      shape = appleShape,
      colors = colors,
      border = appleBorder,
      contentPadding = contentPadding,
      content = content
    )
  }
}

@Composable
fun ReaderDialogCard(
  modifier: Modifier = Modifier,
  appleShape: Shape = RoundedCornerShape(14.dp),
  pixelShape: Shape = RoundedCornerShape(16.dp),
  appleColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
  pixelColor: Color = MaterialTheme.colorScheme.surfaceContainer,
  appleBorder: BorderStroke? = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
  pixelBorder: BorderStroke? = null,
  content: @Composable () -> Unit
) {
  val pixelStyle = isPixelStyle
  Surface(
    modifier = modifier,
    shape = if (pixelStyle) pixelShape else appleShape,
    color = if (pixelStyle) pixelColor else appleColor,
    border = if (pixelStyle) pixelBorder else appleBorder,
    content = content
  )
}

@Composable
fun ReaderDialogCard(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  appleShape: Shape = RoundedCornerShape(14.dp),
  pixelShape: Shape = RoundedCornerShape(16.dp),
  appleColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
  pixelColor: Color = MaterialTheme.colorScheme.surfaceContainer,
  appleBorder: BorderStroke? = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
  pixelBorder: BorderStroke? = null,
  content: @Composable () -> Unit
) {
  val pixelStyle = isPixelStyle
  Surface(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = if (pixelStyle) pixelShape else appleShape,
    color = if (pixelStyle) pixelColor else appleColor,
    border = if (pixelStyle) pixelBorder else appleBorder,
    content = content
  )
}

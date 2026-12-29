package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookSummary
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.viewmodel.ShelfGroupKeys

private val BUILT_IN_SHELF_GROUPS = setOf(
  ShelfGroupKeys.ALL,
  ShelfGroupKeys.FAVORITES,
  ShelfGroupKeys.COMICS,
  ShelfGroupKeys.UNGROUPED
)

@Composable
fun ShelfGroupManagerDialog(
  customGroups: List<String>,
  allGroups: List<String>,
  onAddGroup: (String) -> Unit,
  onRenameGroup: (oldName: String, newName: String) -> Unit,
  onDeleteGroup: (String) -> Unit,
  onDismiss: () -> Unit
) {
  var newGroupName by remember { mutableStateOf("") }
  var renamingTarget by remember { mutableStateOf<String?>(null) }
  var renameInput by remember { mutableStateOf("") }

  val editableGroups = remember(customGroups, allGroups) {
    (customGroups + allGroups).filter { it.isNotBlank() && it !in BUILT_IN_SHELF_GROUPS && it != "已导入" }.distinct()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(22.dp),
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "管理书架分组",
          fontWeight = FontWeight.SemiBold,
          fontFamily = PlusJakartaSansFontFamily,
          modifier = Modifier.semanticHeading()
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 380.dp)
          .verticalScroll(rememberScrollState())
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OutlinedTextField(
            value = newGroupName,
            onValueChange = { if (it.length <= 16) newGroupName = it },
            label = { Text("新建分组名称") },
            placeholder = { Text("新建分组名称", fontSize = 13.sp) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("new_group_name_input")
          )
          Button(
            onClick = {
              val trimmed = newGroupName.trim()
              if (trimmed.isNotEmpty()) {
                onAddGroup(trimmed)
                newGroupName = ""
              }
            },
            enabled = newGroupName.trim().isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("create_group_confirm_button")
          ) {
            Icon(Icons.Default.Add, contentDescription = "新建分组", modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(2.dp))
            Text("新建", fontSize = 13.sp)
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
          text = "自定义分组（${editableGroups.size}）",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (editableGroups.isEmpty()) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(
              text = "暂无自定义分组。可按题材、待读或系列自由创建分组。",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(14.dp)
            )
          }
        } else {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column {
              editableGroups.forEachIndexed { idx, group ->
                if (idx > 0) {
                  HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = 12.dp)
                  )
                }
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = group,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                  )
                  IconButton(
                    onClick = {
                      renamingTarget = group
                      renameInput = group
                    }
                  ) {
                    Icon(
                      Icons.Default.DriveFileRenameOutline,
                      contentDescription = "重命名分组 $group",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                  IconButton(
                    onClick = { onDeleteGroup(group) }
                  ) {
                    Icon(
                      Icons.Default.Delete,
                      contentDescription = "删除分组 $group",
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("完成", fontWeight = FontWeight.SemiBold)
      }
    }
  )

  renamingTarget?.let { oldName ->
    AlertDialog(
      onDismissRequest = { renamingTarget = null },
      shape = RoundedCornerShape(20.dp),
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("重命名分组", fontWeight = FontWeight.SemiBold, modifier = Modifier.semanticHeading()) },
      text = {
        OutlinedTextField(
          value = renameInput,
          onValueChange = { if (it.length <= 16) renameInput = it },
          label = { Text("分组名称") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth()
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onRenameGroup(oldName, renameInput)
            renamingTarget = null
          },
          enabled = renameInput.trim().isNotEmpty()
        ) {
          Text("保存")
        }
      },
      dismissButton = {
        TextButton(onClick = { renamingTarget = null }) {
          Text("取消")
        }
      }
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditBookMetadataDialog(
  book: BookSummary,
  availableGroups: List<String>,
  onDismiss: () -> Unit,
  onSave: (title: String, author: String, category: String) -> Unit
) {
  var title by remember(book.id) { mutableStateOf(book.title) }
  var author by remember(book.id) { mutableStateOf(book.author) }
  var category by remember(book.id) {
    mutableStateOf(
      if (book.category == "已导入" || book.category.isBlank()) ShelfGroupKeys.UNGROUPED else book.category
    )
  }

  val selectableGroups = remember(availableGroups) {
    availableGroups.filter { it != ShelfGroupKeys.ALL && it != ShelfGroupKeys.FAVORITES }.distinct()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(22.dp),
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "编辑书籍信息",
          fontWeight = FontWeight.SemiBold,
          fontFamily = PlusJakartaSansFontFamily,
          modifier = Modifier.semanticHeading()
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("书名") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_book_title_input")
        )
        OutlinedTextField(
          value = author,
          onValueChange = { author = it },
          label = { Text("作者") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_book_author_input")
        )
        OutlinedTextField(
          value = category,
          onValueChange = { if (it.length <= 16) category = it },
          label = { Text("所属分组") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_book_category_input")
        )

        if (selectableGroups.isNotEmpty()) {
          Text(
            text = "快捷选择分组",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            selectableGroups.forEach { group ->
              val isSelected = category == group
              FilterChip(
                selected = isSelected,
                onClick = { category = group },
                label = { Text(group, fontSize = 11.sp) },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = MaterialTheme.colorScheme.primary,
                  selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                ),
                border = null
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val resolvedCategory = if (category.trim() == ShelfGroupKeys.UNGROUPED) "已导入" else category.trim()
          onSave(title, author, resolvedCategory)
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.testTag("save_book_metadata_button")
      ) {
        Text("保存", fontWeight = FontWeight.Medium)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("取消")
      }
    }
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchMoveGroupDialog(
  selectedCount: Int,
  availableGroups: List<String>,
  onAddAndMove: (String) -> Unit,
  onSelectGroup: (String) -> Unit,
  onDismiss: () -> Unit
) {
  var customName by remember { mutableStateOf("") }
  val targets = remember(availableGroups) {
    availableGroups.filter { it != ShelfGroupKeys.ALL && it != ShelfGroupKeys.FAVORITES }.distinct()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(22.dp),
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Text("移动 $selectedCount 本书至分组", fontWeight = FontWeight.SemiBold, modifier = Modifier.semanticHeading())
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          targets.forEach { group ->
            AssistChip(
              onClick = { onSelectGroup(group) },
              label = { Text(group, fontSize = 12.sp) },
              shape = CircleShape,
              colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                labelColor = MaterialTheme.colorScheme.onSurface
              ),
              border = null
            )
          }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OutlinedTextField(
            value = customName,
            onValueChange = { if (it.length <= 16) customName = it },
            label = { Text("新分组名称") },
            placeholder = { Text("或输入新分组名", fontSize = 13.sp) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          )
          Button(
            onClick = {
              val trimmed = customName.trim()
              if (trimmed.isNotEmpty()) {
                onAddAndMove(trimmed)
              }
            },
            enabled = customName.trim().isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary
            )
          ) {
            Text("新建并移入", fontSize = 12.sp)
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("取消")
      }
    }
  )
}

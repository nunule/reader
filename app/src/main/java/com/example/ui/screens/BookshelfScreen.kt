package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.ui.components.AccessibleColorSwatchRow
import com.example.ui.components.AccessibleSegmentedControl
import com.example.ui.components.ColorSwatchOption
import com.example.ui.components.liveStatus
import com.example.ui.components.semanticHeading
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookEntity
import com.example.data.BookSummary
import com.example.ui.components.BatchMoveGroupDialog
import com.example.ui.components.BookCoverView
import com.example.ui.components.EditBookMetadataDialog
import com.example.ui.components.ReaderAlertDialog
import com.example.ui.components.ReaderControlDefaults
import com.example.ui.components.ReaderDialogButton
import com.example.ui.components.ReaderDialogOutlinedButton
import com.example.ui.components.ReaderDropdownMenu
import com.example.ui.components.ShelfGroupManagerDialog
import com.example.ui.theme.BrandCoral
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.isPixelStyle
import com.example.viewmodel.BookshelfFilterType
import com.example.viewmodel.BookshelfViewMode
import com.example.viewmodel.ReaderViewModel
import com.example.viewmodel.ShelfGroupKeys
import com.example.viewmodel.SortMode
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun computeBookProgress(book: BookSummary, totalChapters: Int): Float {
  if (totalChapters <= 0) return 0f
  if (book.currentChapterIndex == 0 && book.currentScrollOffset == 0) return 0f
  return ((book.currentChapterIndex + 1).toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)
}

private fun formatDisplayBadge(format: String): String = when (format.uppercase()) {
  "PDF_COMIC" -> "PDF漫画"
  "EPUB_COMIC" -> "EPUB漫画"
  "CBZ_COMIC" -> "CBZ漫画"
  else -> format.uppercase()
}

private fun dateAddedGroupLabel(timestamp: Long): String {
  val now = Calendar.getInstance()
  val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
  return when {
    cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
      cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) -> "今天"
    cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
      cal.get(Calendar.WEEK_OF_YEAR) == now.get(Calendar.WEEK_OF_YEAR) -> "本周"
    else -> "更早"
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfScreen(
  viewModel: ReaderViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val books by viewModel.displayedBooks.collectAsState()
  val allBooks by viewModel.allBooks.collectAsState()
  val chapterCounts by viewModel.chapterCountsByBook.collectAsState()
  val viewMode by viewModel.viewMode.collectAsState()
  val filterType by viewModel.filterType.collectAsState()
  val selectedShelfGroup by viewModel.selectedShelfGroup.collectAsState()
  val availableShelfGroups by viewModel.availableShelfGroups.collectAsState()
  val readerSettings by viewModel.readerSettings.collectAsState()
  val selectedAuthor by viewModel.selectedAuthor.collectAsState()
  val authors by viewModel.authors.collectAsState()
  val sortMode by viewModel.sortMode.collectAsState()
  val searchQuery by viewModel.searchQuery.collectAsState()
  val editingBook by viewModel.editingCoverBook.collectAsState()
  val editingMetadataBook by viewModel.editingMetadataBook.collectAsState()
  val isSelectionMode by viewModel.isSelectionMode.collectAsState()
  val selectedBookIds by viewModel.selectedBookIds.collectAsState()
  val isImporting by viewModel.isImporting.collectAsState()

  var isSearching by remember { mutableStateOf(false) }
  var sortMenuExpanded by remember { mutableStateOf(false) }
  var showGroupManagerDialog by remember { mutableStateOf(false) }
  var showBatchMoveDialog by remember { mutableStateOf(false) }
  var showBatchDeleteConfirm by remember { mutableStateOf(false) }

  if (isSelectionMode) {
    BackHandler { viewModel.exitSelectionMode() }
  }

  // Document picker for EPUB, PDF, CBZ/ZIP, and TXT files
  val filePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    if (uri != null) {
      var displayName = "imported_book.txt"
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex >= 0) {
          displayName = cursor.getString(nameIndex) ?: displayName
        }
      }
      viewModel.importFile(uri, displayName)
    }
  }

  val currentlyReadingBook = remember(allBooks) {
    allBooks.maxByOrNull { it.lastReadAt }
  }

  val groupedByDate = remember(books, sortMode) {
    if (sortMode == SortMode.DATE_ADDED) {
      val order = listOf("今天", "本周", "更早")
      books.groupBy { dateAddedGroupLabel(it.createdAt) }
        .entries
        .sortedBy { order.indexOf(it.key).let { i -> if (i < 0) 99 else i } }
        .map { it.key to it.value }
    } else {
      emptyList()
    }
  }

  val pixelStyle = isPixelStyle

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        navigationIcon = {
          if (isSelectionMode) {
            IconButton(
              onClick = { viewModel.exitSelectionMode() },
              modifier = Modifier.testTag("batch_exit_button")
            ) {
              Icon(Icons.Default.Close, contentDescription = "退出批量管理")
            }
          }
        },
        title = {
          if (isSelectionMode) {
            Text(
              text = "已选 ${selectedBookIds.size} 本",
              fontSize = 19.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = PlusJakartaSansFontFamily,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier
                .liveStatus(LiveRegionMode.Polite)
                .testTag("bookshelf_selection_count")
            )
          } else if (isSearching) {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = { viewModel.setSearchQuery(it) },
              label = { Text("搜索书籍") },
              placeholder = { Text("搜索书名、作者或分组", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
              singleLine = true,
              shape = CircleShape,
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("bookshelf_search_input"),
              trailingIcon = {
                IconButton(onClick = {
                  viewModel.setSearchQuery("")
                  isSearching = false
                }) {
                  Icon(Icons.Default.Close, contentDescription = "关闭搜索", modifier = Modifier.size(18.dp))
                }
              }
            )
          } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = "书架",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PlusJakartaSansFontFamily,
                letterSpacing = (-0.6).sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semanticHeading()
              )
              Spacer(modifier = Modifier.width(8.dp))
              if (pixelStyle) {
                Surface(
                  color = MaterialTheme.colorScheme.secondaryContainer,
                  shape = CircleShape
                ) {
                  Text(
                    text = "${allBooks.size} 册",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                  )
                }
              } else {
                Text(
                  text = "${allBooks.size} 册",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(top = 4.dp)
                )
              }
            }
          }
        },
        actions = {
          if (isSelectionMode) {
            IconButton(
              onClick = { viewModel.toggleSelectAllDisplayed() },
              modifier = Modifier.testTag("batch_select_all_button")
            ) {
              Icon(Icons.Default.SelectAll, contentDescription = "全选/取消全选", tint = MaterialTheme.colorScheme.onSurface)
            }
          } else if (!isSearching) {
            IconButton(
              onClick = { isSearching = true },
              modifier = Modifier.testTag("search_button")
            ) {
              Icon(Icons.Default.Search, contentDescription = "搜索", tint = MaterialTheme.colorScheme.onSurface)
            }

            IconButton(
              onClick = { viewModel.enterSelectionMode() },
              modifier = Modifier.testTag("bookshelf_batch_manage_button")
            ) {
              Icon(Icons.Default.Checklist, contentDescription = "批量管理", tint = MaterialTheme.colorScheme.onSurface)
            }

            IconButton(
              onClick = {
                val newMode = if (viewMode == BookshelfViewMode.GRID) BookshelfViewMode.LIST else BookshelfViewMode.GRID
                viewModel.setViewMode(newMode)
              },
              modifier = Modifier.testTag("toggle_view_mode_button")
            ) {
              Icon(
                if (viewMode == BookshelfViewMode.GRID) Icons.Default.ViewList else Icons.Default.GridView,
                contentDescription = if (viewMode == BookshelfViewMode.GRID) "切换至列表" else "切换至网格",
                tint = MaterialTheme.colorScheme.onSurface
              )
            }

            Box {
              IconButton(
                onClick = { sortMenuExpanded = true },
                modifier = Modifier.testTag("sort_menu_button")
              ) {
                Icon(Icons.Default.Sort, contentDescription = "排序筛选", tint = MaterialTheme.colorScheme.onSurface)
              }
              ReaderDropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
                appleShape = RoundedCornerShape(14.dp)
              ) {
                Column(modifier = Modifier.selectableGroup()) {
                  SortMode.entries.forEach { mode ->
                    DropdownMenuItem(
                      text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          if (sortMode == mode) {
                            Icon(
                              Icons.Default.Check,
                              contentDescription = null,
                              tint = MaterialTheme.colorScheme.primary,
                              modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                          }
                          Text(mode.label, fontWeight = if (sortMode == mode) FontWeight.SemiBold else FontWeight.Normal)
                        }
                      },
                      onClick = {
                        viewModel.setSortMode(mode)
                        sortMenuExpanded = false
                      },
                      modifier = Modifier.semantics { selected = sortMode == mode }
                    )
                  }
                }
              }
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background
        )
      )
    },
    floatingActionButton = {
      if (!isSelectionMode) {
        val fabShape = if (pixelStyle) RoundedCornerShape(16.dp) else CircleShape
        val fabContainerColor = if (pixelStyle) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary
        val fabContentColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary
        FloatingActionButton(
          onClick = {
            if (!isImporting) {
              viewModel.suppressNextBackgroundLock()
              filePicker.launch(
                arrayOf(
                  "text/plain",
                  "application/epub+zip",
                  "application/pdf",
                  "application/vnd.comicbook+zip",
                  "application/x-cbz",
                  "application/zip",
                  "application/octet-stream"
                )
              )
            }
          },
          containerColor = fabContainerColor,
          contentColor = fabContentColor,
          shape = fabShape,
          modifier = Modifier
            .padding(bottom = if (pixelStyle) 86.dp else 82.dp)
            .then(
              if (pixelStyle) Modifier
              else Modifier.shadow(8.dp, shape = CircleShape, ambientColor = Color.Black.copy(alpha = 0.22f))
            )
            .testTag("import_book_fab")
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (isImporting) {
              CircularProgressIndicator(
                color = fabContentColor,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "导入中",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier.liveStatus(LiveRegionMode.Polite)
              )
            } else {
              Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "导入书籍",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                modifier = Modifier.liveStatus(LiveRegionMode.Polite)
              )
            }
          }
        }
      }
    },
    modifier = modifier
  ) { padding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        val isDefaultUnfiltered = (filterType == BookshelfFilterType.GROUP && selectedShelfGroup == ShelfGroupKeys.ALL) ||
          (filterType == BookshelfFilterType.AUTHOR && selectedAuthor == null)
        if (!isSearching && !isSelectionMode && currentlyReadingBook != null && searchQuery.isBlank() && isDefaultUnfiltered) {
          val totalChapters = chapterCounts[currentlyReadingBook.id] ?: 0
          ModernHeroReadingCard(
            book = currentlyReadingBook,
            progress = computeBookProgress(currentlyReadingBook, totalChapters),
            loadCoverData = viewModel::loadBookCoverData,
            onContinue = { viewModel.openBook(currentlyReadingBook) }
          )
        }

        // Group / Author Filter Bar
        val chipShape = ReaderControlDefaults.filterChipShape(appleShape = CircleShape)
        val filterChipColors = ReaderControlDefaults.filterChipColors(
          appleContainerColor = MaterialTheme.colorScheme.surfaceVariant,
          appleLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
          appleSelectedContainerColor = MaterialTheme.colorScheme.primary,
          appleSelectedLabelColor = MaterialTheme.colorScheme.onPrimary
        )

        LazyRow(
          contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth()
        ) {
          item(key = "filter_mode_toggle") {
            AccessibleSegmentedControl(
              options = BookshelfFilterType.entries.map { it.label },
              selectedIndex = BookshelfFilterType.entries.indexOf(filterType).coerceAtLeast(0),
              onSelect = { idx ->
                BookshelfFilterType.entries.getOrNull(idx)?.let { viewModel.setFilterType(it) }
              },
              fillMaxWidth = false,
              compact = true,
              fontSize = 11.sp,
              fontFamily = null,
              itemTestTags = BookshelfFilterType.entries.map { "filter_mode_${it.name.lowercase()}" }
            )
          }

          if (filterType == BookshelfFilterType.GROUP) {
            items(availableShelfGroups, key = { "group_$it" }) { group ->
              val isSelected = selectedShelfGroup == group
              FilterChip(
                selected = isSelected,
                onClick = { viewModel.setShelfGroupFilter(group) },
                label = {
                  Text(
                    group,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                  )
                },
                shape = chipShape,
                colors = filterChipColors,
                border = ReaderControlDefaults.filterChipBorder(
                  selected = isSelected,
                  appleBorder = null
                )
              )
            }
            item(key = "manage_groups") {
              AssistChip(
                onClick = { showGroupManagerDialog = true },
                leadingIcon = {
                  Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                },
                label = { Text("管理分组", fontSize = 12.sp) },
                shape = chipShape,
                colors = AssistChipDefaults.assistChipColors(
                  containerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
                  labelColor = MaterialTheme.colorScheme.onSurface
                ),
                border = if (pixelStyle) null else AssistChipDefaults.assistChipBorder(
                  enabled = true,
                  borderColor = MaterialTheme.colorScheme.outline,
                  borderWidth = 0.5.dp
                ),
                modifier = Modifier.testTag("manage_groups_chip")
              )
            }
          } else {
            item(key = "author_all") {
              val isSelected = selectedAuthor == null
              FilterChip(
                selected = isSelected,
                onClick = { viewModel.setAuthorFilter(null) },
                label = { Text("全部", fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                shape = chipShape,
                colors = filterChipColors,
                border = ReaderControlDefaults.filterChipBorder(
                  selected = isSelected,
                  appleBorder = null
                )
              )
            }
            items(authors, key = { "author_$it" }) { author ->
              val isSelected = selectedAuthor == author
              FilterChip(
                selected = isSelected,
                onClick = { viewModel.setAuthorFilter(author) },
                label = { Text(author, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                shape = chipShape,
                colors = filterChipColors,
                border = ReaderControlDefaults.filterChipBorder(
                  selected = isSelected,
                  appleBorder = null
                )
              )
            }
          }
        }

        if (books.isEmpty()) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(24.dp),
            contentAlignment = Alignment.Center
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Box(
                modifier = Modifier
                  .size(72.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  Icons.Default.MenuBook,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                  modifier = Modifier.size(36.dp)
                )
              }
              Spacer(modifier = Modifier.height(16.dp))
              Text(
                text = if (searchQuery.isNotBlank() || !isDefaultUnfiltered) "当前筛选下暂无书目" else "书架宛如初雪，尚待墨香",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = "点击右下角按钮导入 EPUB、PDF/CBZ 漫画或 TXT，开启阅读时光",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        } else {
          when (viewMode) {
            BookshelfViewMode.GRID -> {
              LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 108.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 164.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                  .fillMaxSize()
                  .testTag("bookshelf_grid")
              ) {
                if (sortMode == SortMode.DATE_ADDED && groupedByDate.isNotEmpty()) {
                  groupedByDate.forEach { (groupLabel, groupBooks) ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "header_$groupLabel") {
                      Text(
                        text = "$groupLabel · ${groupBooks.size} 册",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                      )
                    }
                    items(groupBooks, key = { it.id }) { book ->
                      val prog = computeBookProgress(book, chapterCounts[book.id] ?: 0)
                      ModernBookGridItem(
                        book = book,
                        progress = prog,
                        loadCoverData = viewModel::loadBookCoverData,
                        isSelectionMode = isSelectionMode,
                        isSelected = book.id in selectedBookIds,
                        onClick = {
                          if (isSelectionMode) viewModel.toggleBookSelection(book.id) else viewModel.openBook(book)
                        },
                        onLongClick = {
                          if (!isSelectionMode) viewModel.enterSelectionMode(book.id) else viewModel.toggleBookSelection(book.id)
                        },
                        onEditCover = { viewModel.openCoverEditor(book) },
                        onEditMetadata = { viewModel.openMetadataEditor(book) },
                        onTogglePin = { viewModel.togglePinBook(book) },
                        onToggleFavorite = { viewModel.toggleFavorite(book) },
                        onDelete = { viewModel.deleteBook(book) }
                      )
                    }
                  }
                } else {
                  items(books, key = { it.id }) { book ->
                    val prog = computeBookProgress(book, chapterCounts[book.id] ?: 0)
                    ModernBookGridItem(
                      book = book,
                      progress = prog,
                      loadCoverData = viewModel::loadBookCoverData,
                      isSelectionMode = isSelectionMode,
                      isSelected = book.id in selectedBookIds,
                      onClick = {
                        if (isSelectionMode) viewModel.toggleBookSelection(book.id) else viewModel.openBook(book)
                      },
                      onLongClick = {
                        if (!isSelectionMode) viewModel.enterSelectionMode(book.id) else viewModel.toggleBookSelection(book.id)
                      },
                      onEditCover = { viewModel.openCoverEditor(book) },
                      onEditMetadata = { viewModel.openMetadataEditor(book) },
                      onTogglePin = { viewModel.togglePinBook(book) },
                      onToggleFavorite = { viewModel.toggleFavorite(book) },
                      onDelete = { viewModel.deleteBook(book) }
                    )
                  }
                }
              }
            }
            BookshelfViewMode.LIST -> {
              LazyColumn(
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 164.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                  .fillMaxSize()
                  .testTag("bookshelf_list")
              ) {
                if (sortMode == SortMode.DATE_ADDED && groupedByDate.isNotEmpty()) {
                  groupedByDate.forEach { (groupLabel, groupBooks) ->
                    item(key = "header_$groupLabel") {
                      Text(
                        text = "$groupLabel · ${groupBooks.size} 册",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 2.dp)
                      )
                    }
                    items(groupBooks, key = { it.id }) { book ->
                      val prog = computeBookProgress(book, chapterCounts[book.id] ?: 0)
                      ModernBookListItem(
                        book = book,
                        progress = prog,
                        loadCoverData = viewModel::loadBookCoverData,
                        isSelectionMode = isSelectionMode,
                        isSelected = book.id in selectedBookIds,
                        onClick = {
                          if (isSelectionMode) viewModel.toggleBookSelection(book.id) else viewModel.openBook(book)
                        },
                        onLongClick = {
                          if (!isSelectionMode) viewModel.enterSelectionMode(book.id) else viewModel.toggleBookSelection(book.id)
                        },
                        onEditCover = { viewModel.openCoverEditor(book) },
                        onEditMetadata = { viewModel.openMetadataEditor(book) },
                        onTogglePin = { viewModel.togglePinBook(book) },
                        onToggleFavorite = { viewModel.toggleFavorite(book) },
                        onDelete = { viewModel.deleteBook(book) }
                      )
                    }
                  }
                } else {
                  items(books, key = { it.id }) { book ->
                    val prog = computeBookProgress(book, chapterCounts[book.id] ?: 0)
                    ModernBookListItem(
                      book = book,
                      progress = prog,
                      loadCoverData = viewModel::loadBookCoverData,
                      isSelectionMode = isSelectionMode,
                      isSelected = book.id in selectedBookIds,
                      onClick = {
                        if (isSelectionMode) viewModel.toggleBookSelection(book.id) else viewModel.openBook(book)
                      },
                      onLongClick = {
                        if (!isSelectionMode) viewModel.enterSelectionMode(book.id) else viewModel.toggleBookSelection(book.id)
                      },
                      onEditCover = { viewModel.openCoverEditor(book) },
                      onEditMetadata = { viewModel.openMetadataEditor(book) },
                      onTogglePin = { viewModel.togglePinBook(book) },
                      onToggleFavorite = { viewModel.toggleFavorite(book) },
                      onDelete = { viewModel.deleteBook(book) }
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Floating Batch Action Bar above bottom navigation dock
      if (isSelectionMode) {
        val selectedBooks = remember(allBooks, selectedBookIds) {
          allBooks.filter { it.id in selectedBookIds }
        }
        val allSelectedPinned = selectedBooks.isNotEmpty() && selectedBooks.all { it.isPinned }
        Surface(
          shape = RoundedCornerShape(if (pixelStyle) 28.dp else 22.dp),
          color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
          border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
          shadowElevation = if (pixelStyle) 4.dp else 10.dp,
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 18.dp)
            .padding(bottom = 92.dp)
            .fillMaxWidth()
            .testTag("batch_action_bar")
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
          ) {
            TextButton(
              onClick = { showBatchMoveDialog = true },
              enabled = selectedBookIds.isNotEmpty(),
              modifier = Modifier.testTag("batch_move_group_button")
            ) {
              Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("移至分组", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            TextButton(
              onClick = { viewModel.batchSetPinned(!allSelectedPinned) },
              enabled = selectedBookIds.isNotEmpty(),
              modifier = Modifier.testTag("batch_pin_button")
            ) {
              Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(if (allSelectedPinned) "取消置顶" else "置顶", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            TextButton(
              onClick = { showBatchDeleteConfirm = true },
              enabled = selectedBookIds.isNotEmpty(),
              colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
              modifier = Modifier.testTag("batch_delete_button")
            ) {
              Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("移出(${selectedBookIds.size})", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
          }
        }
      }
    }
  }

  // Cover Customization Dialog (supports custom image from Photo Picker)
  editingBook?.let { book ->
    ModernCoverEditorDialog(
      book = book,
      onBeforePickImage = { viewModel.suppressNextBackgroundLock() },
      onLoadImageBytes = { uri -> viewModel.loadCompressedCoverBytes(uri) },
      onDismiss = { viewModel.closeCoverEditor() },
      onConfirm = { colorHex, pattern, imageBytes, resetCustom ->
        viewModel.saveCoverChanges(colorHex, pattern, imageBytes, resetCustom)
      }
    )
  }

  // Book Metadata Editor Dialog (Title, Author, Group)
  editingMetadataBook?.let { book ->
    EditBookMetadataDialog(
      book = book,
      availableGroups = availableShelfGroups,
      onDismiss = { viewModel.closeMetadataEditor() },
      onSave = { title, author, category ->
        viewModel.saveBookMetadata(book, title, author, category)
      }
    )
  }

  // Custom Group Manager Dialog
  if (showGroupManagerDialog) {
    ShelfGroupManagerDialog(
      customGroups = readerSettings.customShelfGroups,
      allGroups = availableShelfGroups,
      onAddGroup = { viewModel.addCustomShelfGroup(it) },
      onRenameGroup = { oldName, newName -> viewModel.renameShelfGroup(oldName, newName) },
      onDeleteGroup = { viewModel.deleteShelfGroup(it) },
      onDismiss = { showGroupManagerDialog = false }
    )
  }

  // Batch Move Group Dialog
  if (showBatchMoveDialog) {
    BatchMoveGroupDialog(
      selectedCount = selectedBookIds.size,
      availableGroups = availableShelfGroups,
      onAddAndMove = { newGroup ->
        viewModel.addCustomShelfGroup(newGroup)
        viewModel.batchMoveToGroup(newGroup)
        showBatchMoveDialog = false
      },
      onSelectGroup = { target ->
        viewModel.batchMoveToGroup(target)
        showBatchMoveDialog = false
      },
      onDismiss = { showBatchMoveDialog = false }
    )
  }

  // Batch Delete Confirmation Dialog
  if (showBatchDeleteConfirm) {
    ReaderAlertDialog(
      onDismissRequest = { showBatchDeleteConfirm = false },
      appleShape = RoundedCornerShape(20.dp),
      title = { Text("确认移出书架", fontWeight = FontWeight.SemiBold) },
      text = {
        Text("确定要将选中的 ${selectedBookIds.size} 本书籍从书架移出吗？对应阅读进度、书签和划线笔记也将一并移除。")
      },
      confirmButton = {
        ReaderDialogButton(
          onClick = {
            showBatchDeleteConfirm = false
            viewModel.batchDeleteSelectedBooks()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
          Text("确认移出")
        }
      },
      dismissButton = {
        TextButton(onClick = { showBatchDeleteConfirm = false }) {
          Text("取消")
        }
      }
    )
  }
}

@Composable
fun ModernHeroReadingCard(
  book: BookSummary,
  progress: Float,
  loadCoverData: suspend (Long) -> ByteArray?,
  onContinue: () -> Unit
) {
  val pixelStyle = isPixelStyle
  val cardContainer = if (pixelStyle) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
  val titleColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
  val subtitleColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
  val progressTrack = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 18.dp, vertical = 8.dp)
      .clickable { onContinue() },
    shape = RoundedCornerShape(if (pixelStyle) 28.dp else 18.dp),
    colors = CardDefaults.cardColors(
      containerColor = cardContainer
    ),
    border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = if (pixelStyle) 0.dp else 1.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(if (pixelStyle) 18.dp else 16.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      BookCoverView(
        book = book,
        loadCoverData = loadCoverData,
        width = 74.dp,
        height = 108.dp,
        decorative = true
      )

      Spacer(modifier = Modifier.width(18.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (pixelStyle) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
              shape = CircleShape
            ) {
              Text(
                text = "正在阅读",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                fontFamily = PlusJakartaSansFontFamily,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
              )
            }
          } else {
            Text(
              text = "正在阅读",
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = 0.6.sp,
              color = subtitleColor,
              fontFamily = PlusJakartaSansFontFamily
            )
          }
          Text(
            text = "${(progress * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = titleColor,
            fontFamily = PlusJakartaSansFontFamily
          )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
          text = book.title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = titleColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
          text = book.author,
          style = MaterialTheme.typography.bodySmall,
          color = subtitleColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))

        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(if (pixelStyle) 5.dp else 3.dp)
            .clip(CircleShape),
          color = MaterialTheme.colorScheme.primary,
          trackColor = progressTrack
        )

        Spacer(modifier = Modifier.height(12.dp))

        Button(
          onClick = onContinue,
          shape = CircleShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
          ),
          contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
          modifier = Modifier.heightIn(min = 48.dp)
        ) {
          Text("继续阅读", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModernBookGridItem(
  book: BookSummary,
  progress: Float,
  loadCoverData: suspend (Long) -> ByteArray?,
  isSelectionMode: Boolean = false,
  isSelected: Boolean = false,
  onClick: () -> Unit,
  onLongClick: () -> Unit = {},
  onEditCover: () -> Unit,
  onEditMetadata: () -> Unit = {},
  onTogglePin: () -> Unit = {},
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val pixelStyle = isPixelStyle
  val isPixelSelected = pixelStyle && isSelected

  val itemInteractionModifier = if (isSelectionMode) {
    Modifier.toggleable(
      value = isSelected,
      role = Role.Checkbox,
      onValueChange = { onClick() }
    )
  } else {
    Modifier.combinedClickable(
      onClick = onClick,
      onLongClick = onLongClick
    )
  }

  Column(
    modifier = Modifier
      .width(108.dp)
      .then(
        if (isPixelSelected) {
          Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
        } else {
          Modifier
        }
      )
      .then(itemInteractionModifier)
      .testTag("book_item_${book.id}")
  ) {
    Box(modifier = Modifier.width(108.dp).height(156.dp)) {
      BookCoverView(
        book = book,
        loadCoverData = loadCoverData,
        width = 108.dp,
        height = 156.dp,
        decorative = true
      )

      if (book.isPinned && !isSelectionMode) {
        Box(
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(6.dp)
            .size(22.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.62f)),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            Icons.Default.PushPin,
            contentDescription = "已置顶",
            tint = Color.White,
            modifier = Modifier.size(12.dp)
          )
        }
      }

      if (isSelectionMode) {
        Box(
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp)
            .size(24.dp)
            .clip(CircleShape)
            .background(
              if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f)
            )
            .border(1.5.dp, Color.White, CircleShape),
          contentAlignment = Alignment.Center
        ) {
          if (isSelected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
          }
        }
      } else if (book.isFavorite) {
        Box(
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp)
            .size(24.dp)
            .clip(CircleShape)
            .background(
              if (pixelStyle) MaterialTheme.colorScheme.errorContainer else Color.Black.copy(alpha = 0.55f)
            ),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            Icons.Default.Favorite,
            contentDescription = "已收藏",
            tint = if (pixelStyle) MaterialTheme.colorScheme.onErrorContainer else BrandCoral,
            modifier = Modifier.size(14.dp)
          )
        }
      }

      // Bottom-overlay subtle reading progress bar on cover
      if (progress > 0f) {
        Box(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .height(4.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth(progress)
              .height(4.dp)
              .clip(CircleShape)
              .background(Color.White.copy(alpha = 0.92f))
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    Text(
      text = book.title,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Bold,
      color = if (isPixelSelected) MaterialTheme.colorScheme.onSecondaryContainer else Color.Unspecified,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = if (isPixelSelected) Modifier.padding(horizontal = 6.dp) else Modifier
    )

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .then(if (isPixelSelected) Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp) else Modifier),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = book.author,
          style = MaterialTheme.typography.labelSmall,
          color = if (isPixelSelected) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        if (progress > 0f) {
          Text(
            text = "${(progress * 100).toInt()}%",
            fontSize = 10.sp,
            color = if (isPixelSelected) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            fontFamily = PlusJakartaSansFontFamily
          )
        }
      }

      if (!isSelectionMode) {
        Box {
          IconButton(onClick = { menuExpanded = true }) {
            Icon(
              Icons.Default.MoreVert,
              contentDescription = "${book.title} 的更多操作",
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
              modifier = Modifier.size(18.dp)
            )
          }
          ReaderDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            appleShape = RoundedCornerShape(14.dp)
          ) {
            DropdownMenuItem(
              text = { Text(if (book.isPinned) "取消置顶" else "置顶书籍") },
              leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(18.dp)) },
              onClick = {
                menuExpanded = false
                onTogglePin()
              }
            )
            DropdownMenuItem(
              text = { Text("编辑书籍信息") },
              leadingIcon = { Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp)) },
              onClick = {
                menuExpanded = false
                onEditMetadata()
              }
            )
            DropdownMenuItem(
              text = { Text("编辑封面") },
              leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
              onClick = {
                menuExpanded = false
                onEditCover()
              }
            )
            DropdownMenuItem(
              text = { Text(if (book.isFavorite) "取消收藏" else "加入收藏") },
              leadingIcon = {
                Icon(
                  if (book.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                  contentDescription = null,
                  tint = if (book.isFavorite) {
                    if (pixelStyle) MaterialTheme.colorScheme.error else BrandCoral
                  } else {
                    MaterialTheme.colorScheme.onSurface
                  },
                  modifier = Modifier.size(18.dp)
                )
              },
              onClick = {
                menuExpanded = false
                onToggleFavorite()
              }
            )
            DropdownMenuItem(
              text = { Text("移出书架", color = MaterialTheme.colorScheme.error) },
              leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) },
              onClick = {
                menuExpanded = false
                onDelete()
              }
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModernBookListItem(
  book: BookSummary,
  progress: Float,
  loadCoverData: suspend (Long) -> ByteArray?,
  isSelectionMode: Boolean = false,
  isSelected: Boolean = false,
  onClick: () -> Unit,
  onLongClick: () -> Unit = {},
  onEditCover: () -> Unit,
  onEditMetadata: () -> Unit = {},
  onTogglePin: () -> Unit = {},
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
  val pixelStyle = isPixelStyle

  val itemInteractionModifier = if (isSelectionMode) {
    Modifier.toggleable(
      value = isSelected,
      role = Role.Checkbox,
      onValueChange = { onClick() }
    )
  } else {
    Modifier.combinedClickable(
      onClick = onClick,
      onLongClick = onLongClick
    )
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .then(itemInteractionModifier)
      .testTag("book_item_${book.id}"),
    shape = RoundedCornerShape(if (pixelStyle) 22.dp else 16.dp),
    colors = CardDefaults.cardColors(
      containerColor = when {
        isSelected && pixelStyle -> MaterialTheme.colorScheme.secondaryContainer
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        pixelStyle -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surface
      }
    ),
    border = when {
      pixelStyle && isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
      pixelStyle -> null
      else -> BorderStroke(
        width = if (isSelected) 1.2.dp else 0.5.dp,
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
      )
    },
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box {
        BookCoverView(
          book = book,
          loadCoverData = loadCoverData,
          width = 60.dp,
          height = 88.dp,
          decorative = true
        )
        if (book.isPinned && !isSelectionMode) {
          Box(
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(4.dp)
              .size(18.dp)
              .clip(CircleShape)
              .background(Color.Black.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
          ) {
            Icon(Icons.Default.PushPin, contentDescription = "已置顶", tint = Color.White, modifier = Modifier.size(10.dp))
          }
        }
      }

      Spacer(modifier = Modifier.width(16.dp))

      Column(modifier = Modifier.weight(1f)) {
        val isPixelSelected = isSelected && pixelStyle
        val secondaryTextColor = if (isPixelSelected) {
          MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.80f)
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = book.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (isPixelSelected) MaterialTheme.colorScheme.onSecondaryContainer else Color.Unspecified,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
          )
          Surface(
            color = when {
              isPixelSelected -> MaterialTheme.colorScheme.primary
              pixelStyle -> MaterialTheme.colorScheme.secondaryContainer
              else -> MaterialTheme.colorScheme.surfaceVariant
            },
            shape = CircleShape
          ) {
            Text(
              text = formatDisplayBadge(book.format),
              fontSize = 10.sp,
              fontWeight = FontWeight.Medium,
              color = when {
                isPixelSelected -> MaterialTheme.colorScheme.onPrimary
                pixelStyle -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
              },
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
          }
        }

        Spacer(modifier = Modifier.height(3.dp))

        Text(
          text = buildString {
            append(book.author)
            if (book.category.isNotBlank() && book.category != "已导入") {
              append(" · ")
              append(book.category)
            }
          },
          style = MaterialTheme.typography.bodySmall,
          color = secondaryTextColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = dateFormat.format(Date(book.lastReadAt)),
            style = MaterialTheme.typography.labelSmall,
            color = if (isPixelSelected) secondaryTextColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
          )
          if (book.totalCharacters > 0) {
            Text(" · ", color = if (isPixelSelected) secondaryTextColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f))
            Text(
              text = "${book.totalCharacters} 字",
              style = MaterialTheme.typography.labelSmall,
              color = secondaryTextColor
            )
          }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
          LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
              .weight(1f)
              .height(3.dp)
              .clip(CircleShape),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outline
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "${(progress * 100).toInt()}%",
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = secondaryTextColor,
            fontFamily = PlusJakartaSansFontFamily
          )
        }
      }

      if (isSelectionMode) {
        Spacer(modifier = Modifier.width(10.dp))
        Box(
          modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(
              1.5.dp,
              if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
              CircleShape
            ),
          contentAlignment = Alignment.Center
        ) {
          if (isSelected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
          }
        }
      } else {
        Box {
          IconButton(onClick = { menuExpanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "${book.title} 的更多操作", tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          ReaderDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            appleShape = RoundedCornerShape(16.dp)
          ) {
            DropdownMenuItem(
              text = { Text(if (book.isPinned) "取消置顶" else "置顶书籍") },
              leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onTogglePin()
              }
            )
            DropdownMenuItem(
              text = { Text("编辑书籍信息") },
              leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onEditMetadata()
              }
            )
            DropdownMenuItem(
              text = { Text("设计新封面") },
              leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onEditCover()
              }
            )
            DropdownMenuItem(
              text = { Text(if (book.isFavorite) "取消收藏" else "加入收藏") },
              leadingIcon = {
                Icon(
                  if (book.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                  contentDescription = null,
                  tint = if (book.isFavorite) {
                    if (pixelStyle) MaterialTheme.colorScheme.error else BrandCoral
                  } else {
                    MaterialTheme.colorScheme.onSurface
                  }
                )
              },
              onClick = {
                menuExpanded = false
                onToggleFavorite()
              }
            )
            DropdownMenuItem(
              text = { Text("移出书架", color = MaterialTheme.colorScheme.error) },
              leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
              onClick = {
                menuExpanded = false
                onDelete()
              }
            )
          }
        }
      }
    }
  }
}

@Composable
fun ModernCoverEditorDialog(
  book: BookEntity,
  onBeforePickImage: () -> Unit = {},
  onLoadImageBytes: suspend (Uri) -> ByteArray?,
  onDismiss: () -> Unit,
  onConfirm: (colorHex: String, pattern: String, imageBytes: ByteArray?, resetCustom: Boolean) -> Unit
) {
  var selectedColorHex by remember { mutableStateOf(book.coverColorHex) }
  var selectedPattern by remember { mutableStateOf(book.coverPattern) }
  var pickedImageBytes by remember { mutableStateOf<ByteArray?>(null) }
  var resetCustomImage by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()

  val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      scope.launch {
        val bytes = onLoadImageBytes(uri)
        if (bytes != null) {
          pickedImageBytes = bytes
          resetCustomImage = false
        }
      }
    }
  }

  val previewBytes = when {
    resetCustomImage -> null
    pickedImageBytes != null -> pickedImageBytes
    else -> book.coverImageData
  }

  val accent = MaterialTheme.colorScheme.primary
  val onAccent = MaterialTheme.colorScheme.onPrimary
  val hairline = MaterialTheme.colorScheme.outlineVariant

  val colorOptions = remember {
    listOf(
      "#27272A" to "曜石炭",
      "#334155" to "深岩灰",
      "#3F4E4F" to "黛青绿",
      "#4A5568" to "蓝灰石",
      "#57534E" to "暖褐灰",
      "#6B4E4E" to "绛红褐",
      "#3B4A59" to "靛海蓝",
      "#4B5548" to "苔藓绿",
      "#18181B" to "墨玉黑"
    ).map { (hex, label) ->
      ColorSwatchOption(
        value = hex,
        label = label,
        color = Color(android.graphics.Color.parseColor(hex))
      )
    }
  }
  val patternOptions = listOf(
    "MINIMAL" to "极简",
    "CLASSIC" to "双框",
    "SEAL" to "几何",
    "RETRO" to "微纹"
  )

  ReaderAlertDialog(
    onDismissRequest = onDismiss,
    appleShape = RoundedCornerShape(20.dp),
    title = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "定制书籍装帧",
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
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        BookCoverView(
          book = book.copy(
            coverColorHex = selectedColorHex,
            coverPattern = selectedPattern,
            coverImageData = previewBytes
          ),
          width = 115.dp,
          height = 168.dp,
          decorative = false
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Custom cover image picker row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          ReaderDialogButton(
            onClick = {
              onBeforePickImage()
              photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
            modifier = Modifier
              .weight(1f)
              .testTag("pick_cover_image_button")
          ) {
            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (previewBytes != null) "更换封面图" else "从相册选图", fontSize = 12.sp)
          }
          if (previewBytes != null) {
            ReaderDialogOutlinedButton(
              onClick = {
                pickedImageBytes = null
                resetCustomImage = true
              },
              appleBorder = BorderStroke(0.5.dp, hairline),
              modifier = Modifier.testTag("reset_cover_image_button")
            ) {
              Text("恢复默认", fontSize = 12.sp)
            }
          }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
          text = "封面底色",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.align(Alignment.Start)
        )
        Spacer(modifier = Modifier.height(8.dp))

        AccessibleColorSwatchRow(
          options = colorOptions,
          selectedValue = selectedColorHex,
          onSelect = { hex ->
            selectedColorHex = hex
            if (previewBytes != null) resetCustomImage = true
          },
          swatchSize = 36.dp,
          spacing = 10.dp,
          scrollable = true,
          checkmarkSize = 18.dp,
          modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
          text = "版面装帧工艺",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.align(Alignment.Start)
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          patternOptions.forEach { (pattern, label) ->
            val isSelected = selectedPattern == pattern
            FilterChip(
              selected = isSelected,
              onClick = { selectedPattern = pattern },
              label = { Text(label, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
              shape = ReaderControlDefaults.filterChipShape(appleShape = CircleShape),
              colors = ReaderControlDefaults.filterChipColors(
                appleContainerColor = MaterialTheme.colorScheme.surface,
                appleLabelColor = MaterialTheme.colorScheme.onSurface,
                appleSelectedContainerColor = accent,
                appleSelectedLabelColor = onAccent
              ),
              border = ReaderControlDefaults.filterChipBorder(
                selected = isSelected,
                appleBorder = FilterChipDefaults.filterChipBorder(
                  enabled = true,
                  selected = isSelected,
                  borderColor = hairline,
                  selectedBorderColor = Color.Transparent,
                  borderWidth = 0.5.dp
                )
              ),
              modifier = Modifier.weight(1f)
            )
          }
        }
      }
    },
    confirmButton = {
      ReaderDialogButton(
        onClick = { onConfirm(selectedColorHex, selectedPattern, pickedImageBytes, resetCustomImage) },
        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
      ) {
        Text("应用装帧", fontWeight = FontWeight.Medium)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("取消")
      }
    }
  )
}

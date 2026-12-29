package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.backup.BackupManager
import com.example.backup.BackupPreview
import com.example.backup.RestoreMode
import com.example.data.AppDatabase
import com.example.data.BookDao
import com.example.data.BookEntity
import com.example.data.BookSummary
import com.example.data.BookmarkEntity
import com.example.data.ChapterEntity
import com.example.data.ChapterSummary
import com.example.data.HighlightEntity
import com.example.data.ReadingSessionEntity
import com.example.notifications.ReminderScheduler
import com.example.parser.CbzComicParser
import com.example.parser.EpubParser
import com.example.parser.ParsedBook
import com.example.parser.PdfComicParser
import com.example.parser.PdfPageBitmapCache
import com.example.parser.SampleBooks
import com.example.parser.TxtParser
import com.example.preferences.BiometricCryptoHelper
import com.example.preferences.ChineseConversionMode
import com.example.preferences.CustomFontEntry
import com.example.preferences.CustomFontLoader
import com.example.preferences.PinSecurityManager
import com.example.preferences.PinVerificationStatus
import com.example.preferences.PreferencesManager
import com.example.preferences.PrivacyLockConfig
import com.example.preferences.ReaderSettings
import com.example.preferences.SYSTEM_FONT_ID
import com.example.preferences.UserProfile
import com.example.reader.engine.ChapterContentEngine
import com.example.reader.engine.ChineseScriptConverter
import com.example.ui.components.BookCoverCache
import com.example.ui.components.EpubImageCache
import com.example.ui.components.isComicBookFormat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.math.max

enum class PageTurnEvent {
  NEXT,
  PREV
}

enum class NavigationTab {
  BOOKSHELF,
  STATS,
  SETTINGS
}

enum class BookshelfViewMode {
  GRID,
  LIST
}

enum class SortMode(val label: String) {
  DATE_ADDED("填入时间"),
  LAST_READ("最近阅读"),
  TITLE("书名排序")
}

enum class StatsPeriod(val label: String) {
  DAY("日"),
  WEEK("星期"),
  MONTH("月"),
  YEAR("年"),
  TOTAL("总计")
}

data class ChartBarData(
  val label: String,
  val valueMinutes: Float,
  val isHighlighted: Boolean = false
)

data class ScrollRestoreRequest(
  val chapterIndex: Int,
  val offset: Int,
  val toEnd: Boolean = false,
  val requestId: Long = System.nanoTime()
)

data class UiMessage(
  val text: String,
  val isError: Boolean = false
)

data class PendingBackupRestore(
  val uri: Uri,
  val preview: BackupPreview
)

data class BookSearchHit(
  val chapterIndex: Int,
  val chapterTitle: String,
  val charOffset: Int,
  val snippet: String,
  val matchStartInSnippet: Int,
  val matchLength: Int
)

enum class BookshelfFilterType(val label: String) {
  GROUP("分组"),
  AUTHOR("作者")
}

sealed class PinVerifyResult {
  data object Success : PinVerifyResult()
  data class InvalidPin(val failedAttempts: Int, val lockoutSeconds: Long = 0L) : PinVerifyResult()
  data class LockedOut(val remainingSeconds: Long) : PinVerifyResult()
  data object KeystoreInvalidated : PinVerifyResult()

  val isSuccess: Boolean
    get() = this is Success
}

object ShelfGroupKeys {
  const val ALL = "全部"
  const val FAVORITES = "收藏"
  const val COMICS = "漫画"
  const val UNGROUPED = "未分组"
}

class ReaderViewModel internal constructor(
  application: Application,
  private val db: AppDatabase,
  private val bookDao: BookDao = db.bookDao(),
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
  seedSampleBooksOnInit: Boolean = true,
  private val progressDebounceMs: Long = SCROLL_PROGRESS_DEBOUNCE_MS,
  private val clockMillis: () -> Long = { System.currentTimeMillis() }
) : AndroidViewModel(application) {
  constructor(application: Application) : this(
    application = application,
    db = AppDatabase.getDatabase(application)
  )

  private val prefsManager = PreferencesManager(application)

  companion object {
    internal const val SCROLL_PROGRESS_DEBOUNCE_MS = 500L
    internal const val LOCKOUT_TIER_1_ATTEMPTS = 5
    internal const val LOCKOUT_TIER_1_MILLIS = 30_000L
    internal const val LOCKOUT_TIER_2_ATTEMPTS = 8
    internal const val LOCKOUT_TIER_2_MILLIS = 120_000L
    internal const val LOCKOUT_TIER_3_ATTEMPTS = 10
    internal const val MAX_LOCKOUT_MILLIS = 300_000L
    internal const val MAX_CUSTOM_FONT_BYTES = 32L * 1024L * 1024L // 32 MiB

    internal fun computeLockoutDurationMillis(failedAttempts: Int): Long = when {
      failedAttempts >= LOCKOUT_TIER_3_ATTEMPTS -> MAX_LOCKOUT_MILLIS
      failedAttempts >= LOCKOUT_TIER_2_ATTEMPTS -> LOCKOUT_TIER_2_MILLIS
      failedAttempts >= LOCKOUT_TIER_1_ATTEMPTS -> LOCKOUT_TIER_1_MILLIS
      else -> 0L
    }

    /**
     * Validates the 4-byte font magic header from [input] before creating [destFile], then copies
     * up to [maxBytes] to [destFile]. Cleans up [destFile] on any limit violation or I/O failure.
     * Returns `null` on success, or an error message on failure.
     */
    internal fun copyAndValidateFontStream(
      input: InputStream,
      destFile: File,
      maxBytes: Long = MAX_CUSTOM_FONT_BYTES
    ): String? {
      val header = ByteArray(4)
      var headerRead = 0
      while (headerRead < 4) {
        val n = input.read(header, headerRead, 4 - headerRead)
        if (n <= 0) break
        headerRead += n
      }
      if (headerRead < 4 || !CustomFontLoader.isValidFontHeader(header)) {
        return "文件不是有效的字体格式"
      }

      var completed = false
      try {
        destFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        FileOutputStream(destFile).use { out ->
          out.write(header, 0, headerRead)
          var totalBytes = headerRead.toLong()
          val buffer = ByteArray(16 * 1024)
          while (true) {
            val len = input.read(buffer)
            if (len <= 0) break
            totalBytes += len
            if (totalBytes > maxBytes) {
              return "字体文件体积超过 32 MB 限制"
            }
            out.write(buffer, 0, len)
          }
        }
        completed = true
        return null
      } finally {
        if (!completed && destFile.exists()) {
          destFile.delete()
        }
      }
    }
  }

  // Navigation & Screen State
  private val _currentTab = MutableStateFlow(NavigationTab.BOOKSHELF)
  val currentTab: StateFlow<NavigationTab> = _currentTab.asStateFlow()

  private val _activeBook = MutableStateFlow<BookEntity?>(null)
  val activeBook: StateFlow<BookEntity?> = _activeBook.asStateFlow()

  private val _activeChapter = MutableStateFlow<ChapterEntity?>(null)
  val activeChapter: StateFlow<ChapterEntity?> = _activeChapter.asStateFlow()

  private val _previousChapter = MutableStateFlow<ChapterEntity?>(null)
  val previousChapter: StateFlow<ChapterEntity?> = _previousChapter.asStateFlow()

  private val _nextChapter = MutableStateFlow<ChapterEntity?>(null)
  val nextChapter: StateFlow<ChapterEntity?> = _nextChapter.asStateFlow()

  // Bounded 3-chapter active window (active - 1, active, active + 1)
  private val _chapterWindow = MutableStateFlow<Map<Int, ChapterEntity>>(emptyMap())
  internal val activeChapterWindow: StateFlow<Map<Int, ChapterEntity>> = _chapterWindow.asStateFlow()

  // Lightweight chapter metadata list for TOC, scrubber, status bar, and TOC link enrichment
  private val _activeBookChapters = MutableStateFlow<List<ChapterSummary>>(emptyList())
  val activeBookChapters: StateFlow<List<ChapterSummary>> = _activeBookChapters.asStateFlow()

  // Full comic chapter rows loaded ONLY when isComicBookFormat(book.format) is true
  private val _activeComicChapters = MutableStateFlow<List<ChapterEntity>>(emptyList())
  val activeComicChapters: StateFlow<List<ChapterEntity>> = _activeComicChapters.asStateFlow()

  private val _activeBookmarks = MutableStateFlow<List<BookmarkEntity>>(emptyList())
  val activeBookmarks: StateFlow<List<BookmarkEntity>> = _activeBookmarks.asStateFlow()

  private val _activeHighlights = MutableStateFlow<List<HighlightEntity>>(emptyList())
  val activeHighlights: StateFlow<List<HighlightEntity>> = _activeHighlights.asStateFlow()

  // Privacy Lock State (PIN + Biometric, re-locks on return from background)
  private val _privacyLockConfig = MutableStateFlow(prefsManager.loadPrivacyLockConfig())
  val privacyLockConfig: StateFlow<PrivacyLockConfig> = _privacyLockConfig.asStateFlow()

  private val _isAppLocked = MutableStateFlow(
    _privacyLockConfig.value.enabled && _privacyLockConfig.value.hasPinConfigured
  )
  val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

  @Volatile
  private var suppressNextBackgroundLockFlag: Boolean = false

  // Scroll restore request when opening a book, jumping to bookmark, or paging back to previous chapter end
  private val _scrollRestoreRequest = MutableStateFlow<ScrollRestoreRequest?>(null)
  val scrollRestoreRequest: StateFlow<ScrollRestoreRequest?> = _scrollRestoreRequest.asStateFlow()

  // Hardware Key / Tap Page Turn Events
  private val _pageTurnEvents = MutableSharedFlow<PageTurnEvent>(extraBufferCapacity = 2)
  val pageTurnEvents = _pageTurnEvents.asSharedFlow()

  // UI feedback messages (import/export/cover/watermark)
  private val _uiMessages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
  val uiMessages = _uiMessages.asSharedFlow()

  private val _isImporting = MutableStateFlow(false)
  val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

  private val _isBackupBusy = MutableStateFlow(false)
  val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

  private val _lastBackupTimeMillis = MutableStateFlow(prefsManager.loadLastBackupTimeMillis())
  val lastBackupTimeMillis: StateFlow<Long> = _lastBackupTimeMillis.asStateFlow()

  private val _pendingRestore = MutableStateFlow<PendingBackupRestore?>(null)
  val pendingRestore: StateFlow<PendingBackupRestore?> = _pendingRestore.asStateFlow()

  fun turnPage(forward: Boolean) {
    _pageTurnEvents.tryEmit(if (forward) PageTurnEvent.NEXT else PageTurnEvent.PREV)
  }

  fun consumeScrollRestore() {
    _scrollRestoreRequest.value = null
  }

  // Bookshelf Configuration
  private val _viewMode = MutableStateFlow(BookshelfViewMode.GRID)
  val viewMode: StateFlow<BookshelfViewMode> = _viewMode.asStateFlow()

  private val _filterType = MutableStateFlow(BookshelfFilterType.GROUP)
  val filterType: StateFlow<BookshelfFilterType> = _filterType.asStateFlow()

  private val _selectedShelfGroup = MutableStateFlow(ShelfGroupKeys.ALL)
  val selectedShelfGroup: StateFlow<String> = _selectedShelfGroup.asStateFlow()

  private val _selectedAuthor = MutableStateFlow<String?>(null)
  val selectedAuthor: StateFlow<String?> = _selectedAuthor.asStateFlow()

  private val _sortMode = MutableStateFlow(SortMode.LAST_READ)
  val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  // Bookshelf Batch Selection & Metadata Editing
  private val _isSelectionMode = MutableStateFlow(false)
  val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

  private val _selectedBookIds = MutableStateFlow<Set<Long>>(emptySet())
  val selectedBookIds: StateFlow<Set<Long>> = _selectedBookIds.asStateFlow()

  private val _editingMetadataBook = MutableStateFlow<BookSummary?>(null)
  val editingMetadataBook: StateFlow<BookSummary?> = _editingMetadataBook.asStateFlow()

  // Cover Editing Dialog
  private val _editingCoverBook = MutableStateFlow<BookEntity?>(null)
  val editingCoverBook: StateFlow<BookEntity?> = _editingCoverBook.asStateFlow()

  // Preferences (skip synchronous File.exists checks on main-thread init; validated asynchronously in init)
  private val _readerSettings = MutableStateFlow(prefsManager.loadSettings(validateFiles = false))
  val readerSettings: StateFlow<ReaderSettings> = _readerSettings.asStateFlow()

  private val _userProfile = MutableStateFlow(prefsManager.loadProfile())
  val userProfile: StateFlow<UserProfile> = _userProfile.asStateFlow()

  // Lightweight book summaries from DB (excludes coverImageData BLOBs)
  val allBooks: StateFlow<List<BookSummary>> = bookDao.getAllBookSummaries()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Chapter counts per book for bookshelf progress bars & completed book count
  val chapterCountsByBook: StateFlow<Map<Long, Int>> = bookDao.getChapterCounts()
    .map { list -> list.associate { it.bookId to it.count } }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

  // All available shelf groups (built-in + custom + any category present on existing books)
  val availableShelfGroups: StateFlow<List<String>> = combine(allBooks, _readerSettings) { books, settings ->
    val builtIn = listOf(ShelfGroupKeys.ALL, ShelfGroupKeys.FAVORITES, ShelfGroupKeys.COMICS)
    val dynamic = (settings.customShelfGroups + books.map { it.category.trim() })
      .filter { it.isNotBlank() && it !in builtIn && it != ShelfGroupKeys.UNGROUPED }
      .distinct()
    builtIn + dynamic + ShelfGroupKeys.UNGROUPED
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf(ShelfGroupKeys.ALL, ShelfGroupKeys.FAVORITES, ShelfGroupKeys.COMICS))

  // Filtered & Sorted Books (Pinned books always appear first)
  val displayedBooks: StateFlow<List<BookSummary>> = combine(
    allBooks,
    _filterType,
    _selectedShelfGroup,
    selectedAuthor,
    sortMode,
    searchQuery
  ) { args ->
    @Suppress("UNCHECKED_CAST")
    val books = args[0] as List<BookSummary>
    val filterMode = args[1] as BookshelfFilterType
    val group = args[2] as String
    val author = args[3] as String?
    val sort = args[4] as SortMode
    val query = args[5] as String

    var filtered = books
    if (filterMode == BookshelfFilterType.GROUP) {
      filtered = when (group) {
        ShelfGroupKeys.ALL -> filtered
        ShelfGroupKeys.FAVORITES -> filtered.filter { it.isFavorite }
        ShelfGroupKeys.COMICS -> filtered.filter {
          it.category == ShelfGroupKeys.COMICS ||
            it.format.equals("PDF_COMIC", true) ||
            it.format.equals("EPUB_COMIC", true) ||
            it.format.equals("CBZ_COMIC", true)
        }
        ShelfGroupKeys.UNGROUPED -> filtered.filter { it.category.isBlank() || it.category == "已导入" }
        else -> filtered.filter { it.category == group }
      }
    } else if (author != null) {
      filtered = filtered.filter { it.author == author }
    }
    if (query.isNotBlank()) {
      filtered = filtered.filter {
        it.title.contains(query, ignoreCase = true) ||
          it.author.contains(query, ignoreCase = true) ||
          it.category.contains(query, ignoreCase = true)
      }
    }
    val secondaryComparator: Comparator<BookSummary> = when (sort) {
      SortMode.DATE_ADDED -> compareByDescending { it.createdAt }
      SortMode.LAST_READ -> compareByDescending { it.lastReadAt }
      SortMode.TITLE -> compareBy { it.title }
    }
    filtered.sortedWith(
      compareByDescending<BookSummary> { it.isPinned }.then(secondaryComparator)
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Distinct Authors
  val authors: StateFlow<List<String>> = allBooks.map { books ->
    books.map { it.author }.distinct().filter { it.isNotBlank() }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Statistics State
  private val _statsPeriod = MutableStateFlow(StatsPeriod.WEEK)
  val statsPeriod: StateFlow<StatsPeriod> = _statsPeriod.asStateFlow()

  val allSessions: StateFlow<List<ReadingSessionEntity>> = bookDao.getAllReadingSessions()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Collector jobs cancelled cleanly on open/close to prevent leaks
  private var chaptersJob: Job? = null
  private var chapterLoadJob: Job? = null
  private var bookmarksJob: Job? = null
  private var highlightsJob: Job? = null

  // Reading Timer & accurate character tracking
  private var readingTimerJob: Job? = null
  private var sessionStartTimeMillis: Long = 0
  private var sessionElapsedSeconds: Long = 0
  private var sessionScrolledChars: Int = 0
  private var lastScrollRatioByChapter = mutableMapOf<Int, Float>()
  private var isTimerPaused: Boolean = false
  private var lastSavedScrollOffset: Int = -1
  private var pendingScrollOffset: Int? = null
  private var saveProgressJob: Job? = null
  private var saveSettingsJob: Job? = null
  private var saveProfileJob: Job? = null

  internal val currentSessionScrolledChars: Int
    get() = sessionScrolledChars

  init {
    viewModelScope.launch(ioDispatcher) {
      val initial = _readerSettings.value
      if (initial.customFonts.isNotEmpty()) {
        val validFonts = initial.customFonts.filter { File(it.filePath).exists() }
        val validSelectedId = if (initial.selectedFontId == SYSTEM_FONT_ID || validFonts.any { it.id == initial.selectedFontId }) {
          initial.selectedFontId
        } else {
          SYSTEM_FONT_ID
        }
        val effectiveSettings = if (validFonts.size != initial.customFonts.size || validSelectedId != initial.selectedFontId) {
          val pruned = initial.copy(customFonts = validFonts, selectedFontId = validSelectedId)
          _readerSettings.value = pruned
          prefsManager.saveSettings(pruned)
          pruned
        } else {
          initial
        }
        if (effectiveSettings.selectedFontId != SYSTEM_FONT_ID) {
          CustomFontLoader.resolveAsync(
            fontId = effectiveSettings.selectedFontId,
            customFonts = effectiveSettings.customFonts,
            weight = effectiveSettings.fontWeightValue,
            ioDispatcher = ioDispatcher
          )
          CustomFontLoader.resolveAsync(
            fontId = effectiveSettings.selectedFontId,
            customFonts = effectiveSettings.customFonts,
            weight = (effectiveSettings.fontWeightValue + 200).coerceIn(400, 1000),
            ioDispatcher = ioDispatcher
          )
        }
      }
    }
    if (seedSampleBooksOnInit) {
      viewModelScope.launch {
        val count = withContext(ioDispatcher) { bookDao.getBookCount() }
        if (count == 0) {
          withContext(ioDispatcher) {
            SampleBooks.SAMPLES.forEach { sample ->
              insertParsedBook(sample)
            }
          }
        }
      }
    }
    ReminderScheduler.ensureChannel(application)
  }

  fun setTab(tab: NavigationTab) {
    _currentTab.value = tab
  }

  fun setViewMode(mode: BookshelfViewMode) {
    _viewMode.value = mode
  }

  fun setAuthorFilter(author: String?) {
    _selectedAuthor.value = if (_selectedAuthor.value == author) null else author
  }

  fun setFilterType(type: BookshelfFilterType) {
    _filterType.value = type
  }

  fun setShelfGroupFilter(group: String) {
    _selectedShelfGroup.value = group
  }

  fun addCustomShelfGroup(rawName: String) {
    val name = rawName.trim().take(16)
    if (name.isBlank()) return
    val reserved = setOf(ShelfGroupKeys.ALL, ShelfGroupKeys.FAVORITES, ShelfGroupKeys.COMICS, ShelfGroupKeys.UNGROUPED)
    if (name in reserved) {
      _uiMessages.tryEmit(UiMessage("「$name」为系统内置分组", isError = true))
      return
    }
    updateReaderSettings { s ->
      if (name in s.customShelfGroups) s else s.copy(customShelfGroups = s.customShelfGroups + name)
    }
    _selectedShelfGroup.value = name
    _uiMessages.tryEmit(UiMessage("已新建分组「$name」"))
  }

  fun renameShelfGroup(oldName: String, rawNewName: String) {
    val newName = rawNewName.trim().take(16)
    if (newName.isBlank() || newName == oldName) return
    val reserved = setOf(ShelfGroupKeys.ALL, ShelfGroupKeys.FAVORITES, ShelfGroupKeys.COMICS, ShelfGroupKeys.UNGROUPED)
    if (newName in reserved) {
      _uiMessages.tryEmit(UiMessage("不能重命名为系统内置分组", isError = true))
      return
    }
    updateReaderSettings { s ->
      val next = s.customShelfGroups.map { if (it == oldName) newName else it }.distinct()
      s.copy(customShelfGroups = if (newName in next) next else next + newName)
    }
    if (_selectedShelfGroup.value == oldName) {
      _selectedShelfGroup.value = newName
    }
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.renameBookCategory(oldName, newName)
    }
    _uiMessages.tryEmit(UiMessage("分组已重命名为「$newName」"))
  }

  fun deleteShelfGroup(groupName: String) {
    updateReaderSettings { s ->
      s.copy(customShelfGroups = s.customShelfGroups.filterNot { it == groupName })
    }
    if (_selectedShelfGroup.value == groupName) {
      _selectedShelfGroup.value = ShelfGroupKeys.ALL
    }
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.renameBookCategory(groupName, "已导入")
    }
    _uiMessages.tryEmit(UiMessage("已移除分组「$groupName」，书籍归入未分组"))
  }

  // --- Bookshelf Batch Selection & Book Metadata Editing ---

  fun enterSelectionMode(initialBookId: Long? = null) {
    _isSelectionMode.value = true
    _selectedBookIds.value = if (initialBookId != null) setOf(initialBookId) else emptySet()
  }

  fun exitSelectionMode() {
    _isSelectionMode.value = false
    _selectedBookIds.value = emptySet()
  }

  fun toggleBookSelection(bookId: Long) {
    val current = _selectedBookIds.value
    val next = if (bookId in current) current - bookId else current + bookId
    _selectedBookIds.value = next
    if (next.isEmpty()) {
      _isSelectionMode.value = false
    }
  }

  fun toggleSelectAllDisplayed() {
    val displayedIds = displayedBooks.value.map { it.id }.toSet()
    _selectedBookIds.value = if (_selectedBookIds.value.size == displayedIds.size && displayedIds.isNotEmpty()) {
      emptySet()
    } else {
      displayedIds
    }
  }

  fun togglePinBook(book: BookSummary) {
    val nextPinned = !book.isPinned
    _activeBook.value?.let { active ->
      if (active.id == book.id) _activeBook.value = active.copy(isPinned = nextPinned)
    }
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.updateBooksPinned(listOf(book.id), nextPinned)
    }
    _uiMessages.tryEmit(UiMessage(if (nextPinned) "已置顶《${book.title}》" else "已取消置顶"))
  }

  fun batchSetPinned(pinned: Boolean) {
    val ids = _selectedBookIds.value.toList()
    if (ids.isEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.updateBooksPinned(ids, pinned)
    }
    exitSelectionMode()
    _uiMessages.tryEmit(UiMessage(if (pinned) "已置顶 ${ids.size} 本书籍" else "已取消 ${ids.size} 本书籍置顶"))
  }

  fun batchMoveToGroup(groupName: String) {
    val ids = _selectedBookIds.value.toList()
    if (ids.isEmpty()) return
    val targetCategory = if (groupName == ShelfGroupKeys.UNGROUPED) "已导入" else groupName.trim()
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.updateBooksCategory(ids, targetCategory)
    }
    exitSelectionMode()
    _uiMessages.tryEmit(UiMessage("已将 ${ids.size} 本书移至「$groupName」"))
  }

  fun batchDeleteSelectedBooks() {
    val ids = _selectedBookIds.value.toSet()
    if (ids.isEmpty()) return
    val targets = allBooks.value.filter { it.id in ids }
    exitSelectionMode()
    viewModelScope.launch(Dispatchers.IO) {
      targets.forEach { cleanupBookFiles(it.id) }
      bookDao.deleteBooksByIds(ids.toList())
      ids.forEach { BookCoverCache.evict(it) }
    }
    _uiMessages.tryEmit(UiMessage("已移出 ${ids.size} 本书籍"))
  }

  fun openMetadataEditor(book: BookSummary) {
    _editingMetadataBook.value = book
  }

  fun closeMetadataEditor() {
    _editingMetadataBook.value = null
  }

  fun saveBookMetadata(book: BookSummary, newTitle: String, newAuthor: String, newCategory: String) {
    val cleanTitle = newTitle.trim().ifBlank { book.title }
    val cleanAuthor = newAuthor.trim().ifBlank { "佚名" }
    val cleanCategory = newCategory.trim().ifBlank { "已导入" }
    _activeBook.value?.let { active ->
      if (active.id == book.id) {
        _activeBook.value = active.copy(title = cleanTitle, author = cleanAuthor, category = cleanCategory)
      }
    }
    _editingMetadataBook.value = null
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.updateBookMetadata(book.id, cleanTitle, cleanAuthor, cleanCategory)
    }
    _uiMessages.tryEmit(UiMessage("已更新书籍信息"))
  }

  // --- App Privacy Lock (PIN + Biometric) ---

  fun suppressNextBackgroundLock() {
    suppressNextBackgroundLockFlag = true
  }

  fun onAppBackgrounded() {
    val cfg = _privacyLockConfig.value
    if (!cfg.enabled || !cfg.hasPinConfigured) return
    if (suppressNextBackgroundLockFlag) {
      suppressNextBackgroundLockFlag = false
      return
    }
    _isAppLocked.value = true
  }

  fun remainingLockoutSeconds(nowMillis: Long = clockMillis()): Long {
    val cfg = _privacyLockConfig.value
    if (cfg.lockoutUntilMillis <= nowMillis) return 0L
    val maxAllowedUntil = nowMillis + MAX_LOCKOUT_MILLIS
    val effectiveUntil = if (cfg.lockoutUntilMillis > maxAllowedUntil) {
      val clamped = cfg.copy(lockoutUntilMillis = maxAllowedUntil)
      _privacyLockConfig.value = clamped
      prefsManager.savePrivacyLockConfig(clamped)
      maxAllowedUntil
    } else {
      cfg.lockoutUntilMillis
    }
    val remainingMillis = effectiveUntil - nowMillis
    if (remainingMillis <= 0L) return 0L
    return (remainingMillis + 999L) / 1000L
  }

  fun verifyPrivacyPin(candidate: String): PinVerifyResult {
    val now = clockMillis()
    val remaining = remainingLockoutSeconds(now)
    if (remaining > 0L) {
      return PinVerifyResult.LockedOut(remaining)
    }
    val cfg = _privacyLockConfig.value
    val status = PinSecurityManager.verifyPinDetailed(candidate, cfg.pinSalt, cfg.pinHash)
    return applyPinVerificationStatus(candidate, cfg, status, now)
  }

  suspend fun verifyPrivacyPinAsync(candidate: String): PinVerifyResult {
    val now = clockMillis()
    val remaining = remainingLockoutSeconds(now)
    if (remaining > 0L) {
      return PinVerifyResult.LockedOut(remaining)
    }
    val cfg = _privacyLockConfig.value
    val status = withContext(defaultDispatcher) {
      PinSecurityManager.verifyPinDetailed(candidate, cfg.pinSalt, cfg.pinHash)
    }
    return if (status == PinVerificationStatus.MATCH_LEGACY_V1) {
      val (newSalt, newHash) = withContext(defaultDispatcher) {
        val salt = PinSecurityManager.generateSaltHex()
        salt to PinSecurityManager.hashPin(candidate, salt)
      }
      applyPinVerificationStatus(candidate, cfg, status, now, precomputedUpgrade = newSalt to newHash)
    } else {
      applyPinVerificationStatus(candidate, cfg, status, now)
    }
  }

  private fun applyPinVerificationStatus(
    candidate: String,
    cfg: PrivacyLockConfig,
    status: PinVerificationStatus,
    nowMillis: Long,
    precomputedUpgrade: Pair<String, String>? = null
  ): PinVerifyResult {
    return when (status) {
      PinVerificationStatus.MATCH_V2 -> {
        if (cfg.failedPinAttempts != 0 || cfg.lockoutUntilMillis != 0L) {
          val reset = cfg.copy(failedPinAttempts = 0, lockoutUntilMillis = 0L)
          _privacyLockConfig.value = reset
          prefsManager.savePrivacyLockConfig(reset)
        }
        // Recreate any biometric key invalidated by enrollment changes only after valid PIN entry
        if (BiometricCryptoHelper.createEncryptionCipher() is BiometricCryptoHelper.CipherResult.KeyInvalidated) {
          BiometricCryptoHelper.resetBiometricKey()
        }
        PinVerifyResult.Success
      }
      PinVerificationStatus.MATCH_LEGACY_V1 -> {
        val (newSalt, newHash) = precomputedUpgrade ?: run {
          val salt = PinSecurityManager.generateSaltHex()
          salt to PinSecurityManager.hashPin(candidate, salt)
        }
        val upgraded = cfg.copy(
          pinSalt = newSalt,
          pinHash = newHash,
          pinVersion = PinSecurityManager.CURRENT_HASH_VERSION,
          failedPinAttempts = 0,
          lockoutUntilMillis = 0L
        )
        _privacyLockConfig.value = upgraded
        prefsManager.savePrivacyLockConfig(upgraded)
        if (BiometricCryptoHelper.createEncryptionCipher() is BiometricCryptoHelper.CipherResult.KeyInvalidated) {
          BiometricCryptoHelper.resetBiometricKey()
        }
        PinVerifyResult.Success
      }
      PinVerificationStatus.KEYSTORE_INVALIDATED -> {
        PinVerifyResult.KeystoreInvalidated
      }
      PinVerificationStatus.MISMATCH -> {
        val nextAttempts = cfg.failedPinAttempts + 1
        val cooldownMillis = computeLockoutDurationMillis(nextAttempts)
        val lockoutUntil = if (cooldownMillis > 0L) nowMillis + cooldownMillis else 0L
        val updated = cfg.copy(
          failedPinAttempts = nextAttempts,
          lockoutUntilMillis = lockoutUntil
        )
        _privacyLockConfig.value = updated
        prefsManager.savePrivacyLockConfig(updated)
        PinVerifyResult.InvalidPin(
          failedAttempts = nextAttempts,
          lockoutSeconds = cooldownMillis / 1000L
        )
      }
    }
  }

  fun unlockApp() {
    val cfg = _privacyLockConfig.value
    if (cfg.failedPinAttempts != 0 || cfg.lockoutUntilMillis != 0L) {
      val reset = cfg.copy(failedPinAttempts = 0, lockoutUntilMillis = 0L)
      _privacyLockConfig.value = reset
      prefsManager.savePrivacyLockConfig(reset)
    }
    _isAppLocked.value = false
  }

  fun setPrivacyPinAndEnable(newPin: String, enableBiometric: Boolean = _privacyLockConfig.value.biometricEnabled) {
    if (!PinSecurityManager.isValidPinFormat(newPin)) return
    val salt = PinSecurityManager.generateSaltHex()
    val hash = PinSecurityManager.hashPin(newPin, salt)
    commitNewPrivacyPin(salt, hash, enableBiometric)
  }

  suspend fun setPrivacyPinAndEnableAsync(
    newPin: String,
    enableBiometric: Boolean = _privacyLockConfig.value.biometricEnabled
  ) {
    if (!PinSecurityManager.isValidPinFormat(newPin)) return
    val (salt, hash) = withContext(defaultDispatcher) {
      val generatedSalt = PinSecurityManager.generateSaltHex()
      generatedSalt to PinSecurityManager.hashPin(newPin, generatedSalt)
    }
    commitNewPrivacyPin(salt, hash, enableBiometric)
  }

  private fun commitNewPrivacyPin(salt: String, hash: String, enableBiometric: Boolean) {
    val next = PrivacyLockConfig(
      enabled = true,
      biometricEnabled = enableBiometric,
      pinSalt = salt,
      pinHash = hash,
      pinVersion = PinSecurityManager.CURRENT_HASH_VERSION,
      failedPinAttempts = 0,
      lockoutUntilMillis = 0L
    )
    _privacyLockConfig.value = next
    prefsManager.savePrivacyLockConfig(next)
    _uiMessages.tryEmit(UiMessage("应用隐私锁已启用"))
  }

  fun disablePrivacyLock(currentPin: String): Boolean {
    val result = verifyPrivacyPin(currentPin)
    if (!result.isSuccess) return false
    applyPrivacyLockDisabled()
    return true
  }

  suspend fun disablePrivacyLockAsync(currentPin: String): PinVerifyResult {
    val result = verifyPrivacyPinAsync(currentPin)
    if (result.isSuccess) {
      applyPrivacyLockDisabled()
    }
    return result
  }

  private fun applyPrivacyLockDisabled() {
    val next = _privacyLockConfig.value.copy(
      enabled = false,
      failedPinAttempts = 0,
      lockoutUntilMillis = 0L
    )
    _privacyLockConfig.value = next
    _isAppLocked.value = false
    prefsManager.savePrivacyLockConfig(next)
    _uiMessages.tryEmit(UiMessage("应用隐私锁已关闭"))
  }

  fun resetPrivacyLockAfterKeystoreInvalidation() {
    PinSecurityManager.resetPinPepperKey()
    BiometricCryptoHelper.resetBiometricKey()
    val reset = PrivacyLockConfig(
      enabled = false,
      biometricEnabled = _privacyLockConfig.value.biometricEnabled,
      pinSalt = "",
      pinHash = "",
      pinVersion = PinSecurityManager.CURRENT_HASH_VERSION,
      failedPinAttempts = 0,
      lockoutUntilMillis = 0L
    )
    _privacyLockConfig.value = reset
    _isAppLocked.value = false
    prefsManager.savePrivacyLockConfig(reset)
    _uiMessages.tryEmit(UiMessage("隐私锁已重置，请重新设置密码"))
  }

  fun setBiometricUnlockEnabled(enabled: Boolean) {
    val next = _privacyLockConfig.value.copy(biometricEnabled = enabled)
    _privacyLockConfig.value = next
    prefsManager.savePrivacyLockConfig(next)
  }

  fun setSortMode(mode: SortMode) {
    _sortMode.value = mode
  }

  fun setSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun setStatsPeriod(period: StatsPeriod) {
    _statsPeriod.value = period
  }

  // --- Book Opening & Reading Engine ---

  fun openBook(book: BookSummary) {
    viewModelScope.launch {
      val fullBook = withContext(Dispatchers.IO) { bookDao.getBookById(book.id) } ?: return@launch
      openBook(fullBook)
    }
  }

  private fun applyChapterWindow(activeIndex: Int, chaptersByIndex: Map<Int, ChapterEntity>) {
    val bounded = linkedMapOf<Int, ChapterEntity>()
    for (idx in (activeIndex - 1)..(activeIndex + 1)) {
      chaptersByIndex[idx]?.let { bounded[idx] = it }
    }
    _chapterWindow.value = bounded
    _activeChapter.value = bounded[activeIndex]
    _previousChapter.value = bounded[activeIndex - 1]
    _nextChapter.value = bounded[activeIndex + 1]
  }

  private fun windowRangeFor(targetIndex: Int, totalChapters: Int): IntRange {
    val maxIdx = (totalChapters - 1).coerceAtLeast(0)
    val start = (targetIndex - 1).coerceAtLeast(0)
    val end = (targetIndex + 1).coerceAtMost(maxIdx)
    return start..end
  }

  fun openBook(book: BookEntity) {
    saveProgressJob?.cancel()
    saveProgressJob = null
    pendingScrollOffset = null
    chaptersJob?.cancel()
    chapterLoadJob?.cancel()
    bookmarksJob?.cancel()
    highlightsJob?.cancel()
    stopReadingTimer(flush = false)

    _activeBook.value = book
    _activeChapter.value = null
    _previousChapter.value = null
    _nextChapter.value = null
    _chapterWindow.value = emptyMap()
    _activeBookChapters.value = emptyList()
    _activeComicChapters.value = emptyList()
    _activeBookmarks.value = emptyList()
    _activeHighlights.value = emptyList()
    lastSavedScrollOffset = book.currentScrollOffset
    lastScrollRatioByChapter.clear()
    sessionScrolledChars = 0

    var initialChapterSet = false
    val isComic = isComicBookFormat(book.format)

    chaptersJob = viewModelScope.launch {
      withContext(ioDispatcher) {
        val count = bookDao.getChapterCount(book.id)
        if (count == 0) {
          val sample = SampleBooks.SAMPLES.firstOrNull { it.title == book.title }
          if (sample != null) {
            val entities = sample.chapters.mapIndexed { i, c ->
              ChapterEntity(
                bookId = book.id,
                chapterIndex = i,
                title = c.title,
                content = c.content,
                characterCount = c.content.length
              )
            }
            bookDao.insertChapters(entities)
          }
        }
      }

      bookDao.getChapterSummariesForBook(book.id).collect { summaries ->
        _activeBookChapters.value = summaries
        if (summaries.isNotEmpty() && !initialChapterSet) {
          initialChapterSet = true
          val freshBook = withContext(ioDispatcher) { bookDao.getBookById(book.id) } ?: book
          if (_activeBook.value?.id != book.id) return@collect
          _activeBook.value = freshBook
          val idx = freshBook.currentChapterIndex.coerceIn(0, summaries.size - 1)
          val initialOffset = freshBook.currentScrollOffset.coerceAtLeast(0)

          if (isComic) {
            val comicChapters = withContext(ioDispatcher) {
              bookDao.getChaptersForBookOnce(book.id)
            }
            ensureActive()
            if (_activeBook.value?.id != book.id) return@collect
            _activeComicChapters.value = comicChapters
            _activeChapter.value = comicChapters.getOrNull(idx)
            _previousChapter.value = null
            _nextChapter.value = null
            _chapterWindow.value = emptyMap()
          } else {
            val range = windowRangeFor(idx, summaries.size)
            val windowChapters = withContext(ioDispatcher) {
              bookDao.getChaptersInRange(book.id, range.first, range.last)
            }
            ensureActive()
            if (_activeBook.value?.id != book.id) return@collect
            applyChapterWindow(idx, windowChapters.associateBy { it.chapterIndex })
          }

          _scrollRestoreRequest.value = ScrollRestoreRequest(
            chapterIndex = idx,
            offset = initialOffset,
            toEnd = false
          )
        }
      }
    }

    bookmarksJob = viewModelScope.launch {
      bookDao.getBookmarksForBook(book.id).collect {
        _activeBookmarks.value = it
      }
    }

    highlightsJob = viewModelScope.launch {
      bookDao.getHighlightsForBook(book.id).collect {
        _activeHighlights.value = it
      }
    }

    startReadingTimer()
  }

  fun closeReader(currentScrollOffset: Int = (pendingScrollOffset ?: lastSavedScrollOffset).coerceAtLeast(0)) {
    flushPendingPreferences()
    saveReadingProgress(currentScrollOffset, force = true)
    stopReadingTimer(flush = true)
    chaptersJob?.cancel()
    chapterLoadJob?.cancel()
    bookmarksJob?.cancel()
    highlightsJob?.cancel()
    chaptersJob = null
    chapterLoadJob = null
    bookmarksJob = null
    highlightsJob = null
    _scrollRestoreRequest.value = null
    _activeBook.value = null
    _activeChapter.value = null
    _previousChapter.value = null
    _nextChapter.value = null
    _chapterWindow.value = emptyMap()
    _activeBookChapters.value = emptyList()
    _activeComicChapters.value = emptyList()
    _activeBookmarks.value = emptyList()
    _activeHighlights.value = emptyList()
  }

  fun saveReadingProgress(scrollOffset: Int, maxScroll: Int = 0, force: Boolean = false) {
    val book = _activeBook.value ?: return
    val chapter = _activeChapter.value ?: return
    val safeOffset = scrollOffset.coerceAtLeast(0)

    // Track scroll-based character reading delta synchronously so reading statistics stay exact
    if (maxScroll > 0 && chapter.characterCount > 0) {
      val currentRatio = (safeOffset.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
      val prevRatio = lastScrollRatioByChapter[chapter.chapterIndex] ?: currentRatio
      if (currentRatio > prevRatio) {
        val delta = currentRatio - prevRatio
        sessionScrolledChars += (delta * chapter.characterCount).toInt()
      }
      lastScrollRatioByChapter[chapter.chapterIndex] = max(prevRatio, currentRatio)
    }

    if (force) {
      saveProgressJob?.cancel()
      saveProgressJob = null
      pendingScrollOffset = null
      commitScrollProgress(book, chapter.chapterIndex, safeOffset)
      return
    }

    if (kotlin.math.abs(safeOffset - lastSavedScrollOffset) < 60 && pendingScrollOffset == null) return
    pendingScrollOffset = safeOffset

    val targetBookId = book.id
    val targetChapterIndex = chapter.chapterIndex
    saveProgressJob?.cancel()
    saveProgressJob = viewModelScope.launch {
      delay(progressDebounceMs)
      val offsetToSave = pendingScrollOffset ?: return@launch
      pendingScrollOffset = null
      saveProgressJob = null
      val currentBook = _activeBook.value
      val currentChapter = _activeChapter.value
      if (currentBook == null || currentBook.id != targetBookId || currentChapter?.chapterIndex != targetChapterIndex) {
        return@launch
      }
      commitScrollProgress(currentBook, targetChapterIndex, offsetToSave)
    }
  }

  private fun commitScrollProgress(book: BookEntity, chapterIndex: Int, safeOffset: Int) {
    lastSavedScrollOffset = safeOffset
    val now = System.currentTimeMillis()
    val updated = book.copy(
      currentChapterIndex = chapterIndex,
      currentScrollOffset = safeOffset,
      lastReadAt = now
    )
    _activeBook.value = updated
    viewModelScope.launch(ioDispatcher) {
      bookDao.updateProgress(book.id, chapterIndex, safeOffset, now)
    }
  }

  /**
   * Saves progress for paged reader modes (SLIDE, COVER, SIMULATION, FADE, NONE)
   * using character offset so position survives font size / margin / mode changes.
   */
  fun savePagedProgress(charOffset: Int, ratio: Float) {
    val book = _activeBook.value ?: return
    val chapter = _activeChapter.value ?: return
    val safeChar = charOffset.coerceAtLeast(0)

    if (chapter.characterCount > 0) {
      val clamped = ratio.coerceIn(0f, 1f)
      val prevRatio = lastScrollRatioByChapter[chapter.chapterIndex] ?: clamped
      if (clamped > prevRatio) {
        sessionScrolledChars += ((clamped - prevRatio) * chapter.characterCount).toInt()
      }
      lastScrollRatioByChapter[chapter.chapterIndex] = max(prevRatio, clamped)
    }

    lastSavedScrollOffset = safeChar
    val now = System.currentTimeMillis()
    val updated = book.copy(
      currentChapterIndex = chapter.chapterIndex,
      currentScrollOffset = safeChar,
      lastReadAt = now
    )
    _activeBook.value = updated
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.updateProgress(book.id, chapter.chapterIndex, safeChar, now)
    }
  }

  /**
   * Saves progress for comic books (PDF_COMIC / EPUB_COMIC) by chapterIndex and page offset within chapter.
   */
  fun saveComicProgress(chapterIndex: Int, pageInChapter: Int, ratio: Float) {
    val book = _activeBook.value ?: return
    val summaries = _activeBookChapters.value
    val safeChapterIdx = chapterIndex.coerceIn(0, (summaries.size - 1).coerceAtLeast(0))
    val safePageOffset = pageInChapter.coerceAtLeast(0)
    _activeComicChapters.value.getOrNull(safeChapterIdx)?.let { targetCh ->
      if (_activeChapter.value?.chapterIndex != safeChapterIdx) {
        _activeChapter.value = targetCh
      }
    }
    lastSavedScrollOffset = safePageOffset
    val now = System.currentTimeMillis()
    val updated = book.copy(
      currentChapterIndex = safeChapterIdx,
      currentScrollOffset = safePageOffset,
      lastReadAt = now
    )
    _activeBook.value = updated
    viewModelScope.launch(ioDispatcher) {
      bookDao.updateProgress(book.id, safeChapterIdx, safePageOffset, now)
    }
  }

  fun jumpToChapter(index: Int, targetOffset: Int = 0, scrollToEnd: Boolean = false) {
    val summaries = _activeBookChapters.value
    if (index !in summaries.indices) return
    val book = _activeBook.value ?: return
    val safeOffset = targetOffset.coerceAtLeast(0)
    saveProgressJob?.cancel()
    saveProgressJob = null
    pendingScrollOffset = null

    if (isComicBookFormat(book.format)) {
      chapterLoadJob?.cancel()
      _activeComicChapters.value.getOrNull(index)?.let { targetCh ->
        _activeChapter.value = targetCh
      }
      lastSavedScrollOffset = safeOffset
      _scrollRestoreRequest.value = ScrollRestoreRequest(
        chapterIndex = index,
        offset = safeOffset,
        toEnd = scrollToEnd
      )
      val now = System.currentTimeMillis()
      val updated = book.copy(
        currentChapterIndex = index,
        currentScrollOffset = safeOffset,
        lastReadAt = now
      )
      _activeBook.value = updated
      viewModelScope.launch(ioDispatcher) {
        bookDao.updateProgress(book.id, index, safeOffset, now)
      }
      return
    }

    // Cancel any superseded chapter window load when user scrubs rapidly
    chapterLoadJob?.cancel()

    val bookId = book.id
    val range = windowRangeFor(index, summaries.size)
    val cachedWindow = _chapterWindow.value
    val cachedTarget = cachedWindow[index]

    if (cachedTarget != null) {
      // Zero-wait transition using preloaded adjacent chapter, then asynchronously fill missing neighbor(s)
      applyChapterWindow(index, cachedWindow)
      lastSavedScrollOffset = safeOffset
      _scrollRestoreRequest.value = ScrollRestoreRequest(
        chapterIndex = index,
        offset = safeOffset,
        toEnd = scrollToEnd
      )
      val now = System.currentTimeMillis()
      val updated = book.copy(
        currentChapterIndex = index,
        currentScrollOffset = safeOffset,
        lastReadAt = now
      )
      _activeBook.value = updated
      viewModelScope.launch(ioDispatcher) {
        bookDao.updateProgress(bookId, index, safeOffset, now)
      }

      val missingIndices = range.filter { it !in _chapterWindow.value }
      if (missingIndices.isNotEmpty()) {
        chapterLoadJob = viewModelScope.launch {
          val loaded = withContext(ioDispatcher) {
            bookDao.getChaptersInRange(bookId, missingIndices.first(), missingIndices.last())
          }
          ensureActive()
          if (_activeBook.value?.id != bookId) return@launch
          val merged = _chapterWindow.value.toMutableMap()
          loaded.forEach { merged[it.chapterIndex] = it }
          applyChapterWindow(index, merged)
        }
      }
      return
    }

    // Distant jump (TOC / scrubber): load target 3-chapter window asynchronously
    chapterLoadJob = viewModelScope.launch {
      val loaded = withContext(ioDispatcher) {
        bookDao.getChaptersInRange(bookId, range.first, range.last)
      }
      ensureActive()
      val currentBook = _activeBook.value
      if (currentBook == null || currentBook.id != bookId) return@launch

      applyChapterWindow(index, loaded.associateBy { it.chapterIndex })
      lastSavedScrollOffset = safeOffset
      _scrollRestoreRequest.value = ScrollRestoreRequest(
        chapterIndex = index,
        offset = safeOffset,
        toEnd = scrollToEnd
      )
      val now = System.currentTimeMillis()
      val updated = currentBook.copy(
        currentChapterIndex = index,
        currentScrollOffset = safeOffset,
        lastReadAt = now
      )
      _activeBook.value = updated
      withContext(ioDispatcher) {
        bookDao.updateProgress(bookId, index, safeOffset, now)
      }
    }
  }

  fun nextChapter() {
    val current = _activeChapter.value ?: return
    if (current.chapterIndex + 1 < _activeBookChapters.value.size) {
      // Count remaining unread portion of current chapter lightly if transitioning
      jumpToChapter(current.chapterIndex + 1, targetOffset = 0, scrollToEnd = false)
    }
  }

  fun previousChapter(scrollToEnd: Boolean = false) {
    val current = _activeChapter.value ?: return
    if (current.chapterIndex - 1 >= 0) {
      jumpToChapter(current.chapterIndex - 1, targetOffset = 0, scrollToEnd = scrollToEnd)
    }
  }

  // --- Reading Timer & Lifecycle Pause/Resume ---

  private fun startReadingTimer() {
    sessionStartTimeMillis = System.currentTimeMillis()
    sessionElapsedSeconds = 0
    isTimerPaused = false
    readingTimerJob?.cancel()
    readingTimerJob = viewModelScope.launch {
      while (true) {
        delay(1000)
        if (!isTimerPaused) {
          sessionElapsedSeconds++
        }
      }
    }
  }

  fun pauseAndFlushTimer(currentScrollOffset: Int) {
    flushPendingPreferences()
    if (_activeBook.value == null) return
    isTimerPaused = true
    saveReadingProgress(currentScrollOffset, force = true)
    flushReadingSessionIfNeeded()
    sessionStartTimeMillis = System.currentTimeMillis()
    sessionElapsedSeconds = 0
    sessionScrolledChars = 0
  }

  fun resumeTimer() {
    if (_activeBook.value == null) return
    if (isTimerPaused) {
      sessionStartTimeMillis = System.currentTimeMillis()
      sessionElapsedSeconds = 0
      sessionScrolledChars = 0
      isTimerPaused = false
    }
  }

  private fun stopReadingTimer(flush: Boolean) {
    readingTimerJob?.cancel()
    readingTimerJob = null
    if (flush) {
      flushReadingSessionIfNeeded()
    }
    sessionElapsedSeconds = 0
    sessionScrolledChars = 0
    isTimerPaused = false
  }

  private fun flushReadingSessionIfNeeded() {
    val book = _activeBook.value ?: return
    val seconds = sessionElapsedSeconds
    if (seconds < 3) return

    val chapter = _activeChapter.value
    val chapterChars = (chapter?.characterCount ?: 0).coerceAtLeast(1)
    // Combine actual scrolled chars with a realistic viewport estimate if user read without scrolling
    val baselineChars = ((seconds / 60.0) * 320.0).toInt().coerceIn(5, chapterChars)
    val maxReasonableChars = ((seconds / 60.0) * 1200.0).toInt().coerceAtLeast(baselineChars)
    val estimatedChars = if (sessionScrolledChars > 0) {
      sessionScrolledChars.coerceIn(5, maxReasonableChars)
    } else {
      baselineChars
    }

    val startMs = sessionStartTimeMillis
    val endMs = System.currentTimeMillis()
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.insertReadingSession(
        ReadingSessionEntity(
          bookId = book.id,
          bookTitle = book.title,
          startTimeMillis = startMs,
          endTimeMillis = endMs,
          durationSeconds = seconds,
          charactersRead = estimatedChars
        )
      )
    }
  }

  // --- Bookmarks ---

  fun toggleCurrentChapterBookmark(snippet: String, scrollOffset: Int) {
    val book = _activeBook.value ?: return
    val chapter = _activeChapter.value ?: return
    val exists = _activeBookmarks.value.any { it.chapterIndex == chapter.chapterIndex }
    viewModelScope.launch(Dispatchers.IO) {
      if (exists) {
        bookDao.deleteBookmarksForChapter(book.id, chapter.chapterIndex)
        _uiMessages.tryEmit(UiMessage("已移除本章书签"))
      } else {
        bookDao.insertBookmark(
          BookmarkEntity(
            bookId = book.id,
            chapterIndex = chapter.chapterIndex,
            chapterTitle = chapter.title,
            snippet = snippet.take(80),
            scrollOffset = scrollOffset.coerceAtLeast(0)
          )
        )
        _uiMessages.tryEmit(UiMessage("已添加书签"))
      }
    }
  }

  fun deleteBookmark(bookmark: BookmarkEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.deleteBookmark(bookmark)
    }
  }

  // --- Highlights, Reading Notes & Excerpt Export ---

  fun saveHighlight(
    chapterIndex: Int,
    chapterTitle: String,
    startOffset: Int,
    endOffset: Int,
    selectedText: String,
    note: String,
    colorHex: String,
    existingId: Long = 0L
  ) {
    val book = _activeBook.value ?: return
    val cleanText = selectedText.trim()
    if (cleanText.isEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
      if (existingId > 0L) {
        val current = _activeHighlights.value.firstOrNull { it.id == existingId }
        if (current != null) {
          bookDao.updateHighlight(
            current.copy(
              selectedText = cleanText,
              note = note.trim(),
              colorHex = colorHex
            )
          )
          _uiMessages.tryEmit(UiMessage("已更新划线笔记"))
          return@launch
        }
      }
      bookDao.insertHighlight(
        HighlightEntity(
          bookId = book.id,
          chapterIndex = chapterIndex,
          chapterTitle = chapterTitle,
          startOffset = startOffset.coerceAtLeast(0),
          endOffset = endOffset.coerceAtLeast(startOffset),
          selectedText = cleanText,
          note = note.trim(),
          colorHex = colorHex
        )
      )
      _uiMessages.tryEmit(UiMessage(if (note.isNotBlank()) "已保存划线与批注" else "已添加划线高亮"))
    }
  }

  fun deleteHighlight(highlight: HighlightEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.deleteHighlight(highlight)
      _uiMessages.tryEmit(UiMessage("已删除划线"))
    }
  }

  fun buildNotesExportContent(book: BookEntity, highlights: List<HighlightEntity>, asMarkdown: Boolean): String {
    val sb = StringBuilder()
    if (asMarkdown) {
      sb.appendLine("# 《${book.title}》书摘与笔记")
      sb.appendLine("- 作者：${book.author}")
      sb.appendLine("- 共 ${highlights.size} 条划线")
      sb.appendLine()
      highlights.groupBy { it.chapterTitle.ifBlank { "第 ${it.chapterIndex + 1} 章" } }.forEach { (chTitle, list) ->
        sb.appendLine("## $chTitle")
        sb.appendLine()
        list.forEach { hl ->
          sb.appendLine("> ${hl.selectedText.replace("\n", "\n> ")}")
          if (hl.note.isNotBlank()) {
            sb.appendLine()
            sb.appendLine("**笔记**：${hl.note}")
          }
          sb.appendLine()
        }
      }
    } else {
      sb.appendLine("《${book.title}》书摘与笔记（作者：${book.author}）")
      sb.appendLine("共 ${highlights.size} 条划线")
      sb.appendLine("=".repeat(32))
      sb.appendLine()
      highlights.forEachIndexed { idx, hl ->
        sb.appendLine("${idx + 1}. [${hl.chapterTitle}]")
        sb.appendLine("   “${hl.selectedText}”")
        if (hl.note.isNotBlank()) {
          sb.appendLine("   笔记：${hl.note}")
        }
        sb.appendLine()
      }
    }
    return sb.toString()
  }

  fun exportActiveBookNotes(uri: Uri, asMarkdown: Boolean) {
    val book = _activeBook.value ?: return
    val highlights = _activeHighlights.value
    if (highlights.isEmpty()) {
      _uiMessages.tryEmit(UiMessage("当前书籍还没有划线或笔记可导出", isError = true))
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val text = buildNotesExportContent(book, highlights, asMarkdown)
        val out = getApplication<Application>().contentResolver.openOutputStream(uri)
          ?: throw IllegalStateException("无法写入目标文件")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        _uiMessages.tryEmit(UiMessage("已导出 ${highlights.size} 条书摘笔记"))
      } catch (e: Exception) {
        _uiMessages.tryEmit(UiMessage("导出失败：${e.localizedMessage ?: "未知错误"}", isError = true))
      }
    }
  }

  // --- In-Book Full-Text Search ---

  suspend fun searchInActiveBook(rawQuery: String): List<BookSearchHit> = withContext(defaultDispatcher) {
    val query = rawQuery.trim()
    if (query.isEmpty()) return@withContext emptyList()
    val bookId = _activeBook.value?.id ?: return@withContext emptyList()
    val totalChapters = _activeBookChapters.value.size.takeIf { it > 0 }
      ?: withContext(ioDispatcher) { bookDao.getChapterCount(bookId) }
    if (totalChapters <= 0) return@withContext emptyList()

    val convMode = _readerSettings.value.chineseConversionMode
    val queryConverted = ChineseScriptConverter.convert(query, convMode)
    val querySimp = ChineseScriptConverter.convert(query, ChineseConversionMode.TO_SIMPLIFIED)
    val hits = mutableListOf<BookSearchHit>()
    val maxHits = 200
    val batchSize = 20

    var batchStart = 0
    while (batchStart < totalChapters && hits.size < maxHits) {
      ensureActive()
      val batchEnd = (batchStart + batchSize - 1).coerceAtMost(totalChapters - 1)
      val batch = withContext(ioDispatcher) {
        bookDao.getChaptersInRange(bookId, batchStart, batchEnd)
      }
      for (ch in batch) {
        if (hits.size >= maxHits) break
        val plain = ChapterContentEngine.stripImageMarkers(ch.content)
        if (plain.isBlank()) continue
        val displayText = ChineseScriptConverter.convert(plain, convMode)
        val displayTitle = ChineseScriptConverter.convert(ch.title, convMode)
        val searchTarget = if (convMode == ChineseConversionMode.ORIGINAL) plain else displayText

        var searchPos = 0
        var simpText: String? = null
        while (hits.size < maxHits) {
          var foundIdx = searchTarget.indexOf(queryConverted, startIndex = searchPos, ignoreCase = true)
          var effectiveLen = queryConverted.length
          if (foundIdx < 0 && querySimp != queryConverted) {
            val cachedSimp = simpText ?: ChineseScriptConverter.convert(
              plain,
              ChineseConversionMode.TO_SIMPLIFIED
            ).also { simpText = it }
            foundIdx = cachedSimp.indexOf(querySimp, startIndex = searchPos, ignoreCase = true)
            effectiveLen = querySimp.length
          }
          if (foundIdx < 0) break

          val snipStart = (foundIdx - 22).coerceAtLeast(0)
          val snipEnd = (foundIdx + effectiveLen + 38).coerceAtMost(displayText.length)
          val prefix = if (snipStart > 0) "…" else ""
          val suffix = if (snipEnd < displayText.length) "…" else ""
          val snippetBody = displayText.substring(snipStart, snipEnd).replace('\n', ' ')
          val snippet = "$prefix$snippetBody$suffix"
          val matchStartInSnippet = prefix.length + (foundIdx - snipStart)

          hits.add(
            BookSearchHit(
              chapterIndex = ch.chapterIndex,
              chapterTitle = displayTitle,
              charOffset = foundIdx,
              snippet = snippet,
              matchStartInSnippet = matchStartInSnippet,
              matchLength = effectiveLen.coerceAtMost((snippet.length - matchStartInSnippet).coerceAtLeast(0))
            )
          )
          searchPos = foundIdx + effectiveLen.coerceAtLeast(1)
        }
      }
      batchStart = batchEnd + 1
    }
    hits
  }

  // --- Cover Customization & Lazy Loading ---

  suspend fun loadBookCoverData(bookId: Long): ByteArray? = withContext(Dispatchers.IO) {
    bookDao.getBookCoverData(bookId)
  }

  fun openCoverEditor(book: BookSummary) {
    openCoverEditor(book.id)
  }

  fun openCoverEditor(bookId: Long) {
    viewModelScope.launch {
      val fullBook = withContext(Dispatchers.IO) { bookDao.getBookById(bookId) }
      if (fullBook != null) {
        _editingCoverBook.value = fullBook
      }
    }
  }

  fun closeCoverEditor() {
    _editingCoverBook.value = null
  }

  fun saveCoverChanges(
    colorHex: String,
    pattern: String,
    customImageBytes: ByteArray?,
    resetCustomImage: Boolean
  ) {
    val book = _editingCoverBook.value ?: return
    val newBytes = when {
      resetCustomImage -> null
      customImageBytes != null -> customImageBytes
      else -> book.coverImageData
    }
    val updated = book.copy(
      coverColorHex = colorHex,
      coverPattern = pattern,
      coverImageData = newBytes
    )
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.updateBook(updated)
      BookCoverCache.evict(updated.id)
      if (_activeBook.value?.id == updated.id) {
        _activeBook.value = updated
      }
    }
    _editingCoverBook.value = null
    _uiMessages.tryEmit(UiMessage("封面已更新"))
  }

  suspend fun loadCompressedCoverBytes(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    decodeAndCompressImage(uri, maxDimPx = 640, quality = 82)
  }

  // --- Custom Watermark Background ---

  fun saveCustomWatermarkImage(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val bytes = decodeAndCompressImage(uri, maxDimPx = 1280, quality = 82)
      if (bytes == null) {
        _uiMessages.tryEmit(UiMessage("无法读取所选图片，请换一张重试", isError = true))
        return@launch
      }
      try {
        val file = File(getApplication<Application>().filesDir, "watermark_bg.jpg")
        FileOutputStream(file).use { it.write(bytes) }
        val pathWithBust = file.absolutePath
        updateReaderSettings {
          it.copy(
            theme = com.example.preferences.ReaderTheme.WATERMARK,
            customWatermarkPath = "$pathWithBust?t=${System.currentTimeMillis()}"
          )
        }
        _uiMessages.tryEmit(UiMessage("已设为自定义水印背景"))
      } catch (e: Exception) {
        _uiMessages.tryEmit(UiMessage("保存背景图失败：${e.localizedMessage ?: "未知错误"}", isError = true))
      }
    }
  }

  fun clearCustomWatermark() {
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val file = File(getApplication<Application>().filesDir, "watermark_bg.jpg")
        if (file.exists()) file.delete()
      } catch (_: Exception) {
      }
      updateReaderSettings { it.copy(customWatermarkPath = null) }
      _uiMessages.tryEmit(UiMessage("已清除自定义水印图"))
    }
  }

  private fun decodeAndCompressImage(uri: Uri, maxDimPx: Int, quality: Int): ByteArray? {
    return try {
      val cr = getApplication<Application>().contentResolver
      val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOptions) }
      if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

      var sampleSize = 1
      while (boundsOptions.outWidth / sampleSize > maxDimPx * 2 ||
        boundsOptions.outHeight / sampleSize > maxDimPx * 2
      ) {
        sampleSize *= 2
      }

      val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
      val raw = cr.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, decodeOptions)
      } ?: return null

      val scale = minOf(
        1f,
        maxDimPx.toFloat() / raw.width.coerceAtLeast(1),
        maxDimPx.toFloat() / raw.height.coerceAtLeast(1)
      )
      val finalBitmap = if (scale < 1f) {
        Bitmap.createScaledBitmap(
          raw,
          (raw.width * scale).toInt().coerceAtLeast(1),
          (raw.height * scale).toInt().coerceAtLeast(1),
          true
        )
      } else raw

      val out = ByteArrayOutputStream()
      finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
      if (finalBitmap !== raw) raw.recycle()
      finalBitmap.recycle()
      out.toByteArray()
    } catch (_: Exception) {
      null
    }
  }

  // --- Import Books (EPUB / PDF Comic / CBZ Comic / TXT) ---

  fun importFile(uri: Uri, filename: String) {
    if (_isImporting.value) return
    _isImporting.value = true
    viewModelScope.launch {
      val result = withContext(Dispatchers.IO) {
        try {
          val app = getApplication<Application>()
          val contentResolver = app.contentResolver
          val mimeType = runCatching { contentResolver.getType(uri)?.lowercase() }.getOrNull().orEmpty()
          val lower = filename.lowercase()
          val isCbz = lower.endsWith(".cbz") || mimeType == "application/vnd.comicbook+zip" || mimeType == "application/x-cbz"
          val isPdf = lower.endsWith(".pdf") || mimeType == "application/pdf"
          val isEpub = lower.endsWith(".epub") || mimeType == "application/epub+zip"
          val isZipComic = !isEpub && !isCbz && (lower.endsWith(".zip") || mimeType == "application/zip")
          val isTxt = lower.endsWith(".txt") || (!isPdf && !isEpub && !isCbz && !isZipComic && mimeType.startsWith("text/"))
          if (!isEpub && !isTxt && !isPdf && !isCbz && !isZipComic) {
            return@withContext UiMessage("暂仅支持 .epub、.pdf、.cbz（漫画）或 .txt 格式文件", isError = true)
          }
          val inputStream: InputStream = contentResolver.openInputStream(uri)
            ?: return@withContext UiMessage("无法打开所选文件", isError = true)
          val epubImageDir = if (isEpub || isCbz || isZipComic) {
            val prefix = if (isCbz || isZipComic) "cbz" else "book"
            File(
              app.filesDir,
              "epub_images/${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            )
          } else null
          val pdfDestFile = if (isPdf) {
            File(
              app.filesDir,
              "pdf_books/pdf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.pdf"
            )
          } else null

          val parsed: ParsedBook = try {
            inputStream.use { stream ->
              when {
                isPdf -> PdfComicParser.parse(stream, filename, pdfDestFile!!)
                isCbz || isZipComic -> CbzComicParser.parse(stream, filename, epubImageDir!!)
                isEpub -> EpubParser.parse(stream, filename, imageOutputDir = epubImageDir)
                else -> TxtParser.parse(stream, filename)
              }
            }
          } catch (e: kotlinx.coroutines.CancellationException) {
            epubImageDir?.deleteRecursively()
            pdfDestFile?.delete()
            throw e
          } catch (e: Throwable) {
            epubImageDir?.deleteRecursively()
            pdfDestFile?.delete()
            throw e
          }

          if (epubImageDir != null && epubImageDir.exists() && (epubImageDir.listFiles()?.isEmpty() == true)) {
            epubImageDir.delete()
          }
          if (parsed.chapters.isEmpty()) {
            epubImageDir?.deleteRecursively()
            pdfDestFile?.delete()
            return@withContext UiMessage("未提取到可读内容或漫画页面", isError = true)
          }
          try {
            insertParsedBook(parsed)
          } catch (e: Throwable) {
            epubImageDir?.deleteRecursively()
            pdfDestFile?.delete()
            throw e
          }
          val imgCount = parsed.extractedImageCount
          when (parsed.format.uppercase()) {
            "PDF_COMIC" -> UiMessage("成功导入 PDF 漫画《${parsed.title}》（共 ${parsed.chapters.size} 页）")
            "CBZ_COMIC" -> UiMessage("成功导入 CBZ 漫画《${parsed.title}》（共 ${parsed.chapters.size} 页）")
            "EPUB_COMIC" -> UiMessage("成功导入 EPUB 漫画《${parsed.title}》（${parsed.chapters.size} 节，共 $imgCount 页画幅）")
            else -> {
              val imgSuffix = if (imgCount > 0) "，含 $imgCount 张插图" else ""
              UiMessage("成功导入《${parsed.title}》（${parsed.chapters.size} 章$imgSuffix）")
            }
          }
        } catch (e: kotlinx.coroutines.CancellationException) {
          throw e
        } catch (_: OutOfMemoryError) {
          System.gc()
          UiMessage("文件体积或单张图片分辨率过大，内存不足导致导入中断，请关闭部分后台应用后重试", isError = true)
        } catch (e: Throwable) {
          UiMessage("导入失败：${e.localizedMessage ?: "文件可能已损坏或存储空间不足"}", isError = true)
        }
      }
      _isImporting.value = false
      _uiMessages.tryEmit(result)
    }
  }

  private suspend fun insertParsedBook(parsed: ParsedBook) {
    val totalChars = parsed.chapters.sumOf { ChapterContentEngine.stripImageMarkers(it.content).length }
    val colors = listOf("#4F46E5", "#FF5A36", "#10B981", "#8B5CF6", "#0EA5E9", "#F59E0B", "#1E293B")
    val patterns = listOf("MINIMAL", "CLASSIC", "SEAL", "RETRO")
    val randomColor = colors.random()
    val randomPattern = patterns.random()
    // Guard against oversized BLOBs exceeding SQLite's 2 MB CursorWindow row limit
    val safeCoverData = parsed.coverImageData?.takeIf { it.isNotEmpty() && it.size <= 1024 * 1024 }

    val bookId = bookDao.insertBook(
      BookEntity(
        title = parsed.title,
        author = parsed.author,
        format = parsed.format,
        coverColorHex = randomColor,
        coverPattern = randomPattern,
        coverImageData = safeCoverData,
        totalCharacters = totalChars,
        currentChapterIndex = 0,
        currentScrollOffset = 0,
        createdAt = System.currentTimeMillis(),
        lastReadAt = System.currentTimeMillis(),
        category = parsed.category.ifBlank { "已导入" }
      )
    )

    val chapters = parsed.chapters.mapIndexed { index, ch ->
      ChapterEntity(
        bookId = bookId,
        chapterIndex = index,
        title = ch.title,
        content = ch.content,
        characterCount = ChapterContentEngine.stripImageMarkers(ch.content).length
      )
    }
    chapters.chunked(200).forEach { batch ->
      bookDao.insertChapters(batch)
    }
  }

  internal suspend fun cleanupBookFiles(bookId: Long) {
    try {
      val chapters = bookDao.getChaptersForBookOnce(bookId)
      val filesDir = getApplication<Application>().filesDir
      val epubImagesRoot = File(filesDir, "epub_images")
      val epubImagesCanonical = epubImagesRoot.canonicalFile
      val pdfBooksRoot = File(filesDir, "pdf_books")
      val parentDirs = mutableSetOf<File>()
      val pdfPaths = mutableSetOf<String>()
      chapters.forEach { ch ->
        ChapterContentEngine.extractImagePaths(ch.content).forEach { path ->
          EpubImageCache.evict(path)
          val file = ChapterContentEngine.resolveConfinedFile(path, epubImagesRoot) ?: return@forEach
          if (file.exists() && file.isFile) {
            file.delete()
            file.parentFile?.canonicalFile?.let { parent ->
              if (parent != epubImagesCanonical && parent.parentFile == epubImagesCanonical) {
                parentDirs.add(parent)
              }
            }
          }
        }
        pdfPaths.addAll(ChapterContentEngine.extractPdfPaths(ch.content))
      }
      parentDirs.forEach { dir ->
        if (dir.exists() && dir.isDirectory && (dir.listFiles()?.isEmpty() == true)) dir.delete()
      }
      pdfPaths.forEach { pdfPath ->
        PdfPageBitmapCache.evictFile(pdfPath)
        val file = ChapterContentEngine.resolveConfinedFile(pdfPath, pdfBooksRoot) ?: return@forEach
        if (file.exists() && file.isFile) file.delete()
      }
    } catch (_: Exception) {
    }
  }

  fun deleteBook(book: BookSummary) {
    viewModelScope.launch(Dispatchers.IO) {
      cleanupBookFiles(book.id)
      bookDao.deleteBooksByIds(listOf(book.id))
      BookCoverCache.evict(book.id)
    }
    _uiMessages.tryEmit(UiMessage("已移出《${book.title}》"))
  }

  fun deleteBook(book: BookEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      cleanupBookFiles(book.id)
      bookDao.deleteBook(book)
      BookCoverCache.evict(book.id)
    }
    _uiMessages.tryEmit(UiMessage("已移出《${book.title}》"))
  }

  fun toggleFavorite(book: BookSummary) {
    toggleFavoriteById(book.id, book.title, book.isFavorite)
  }

  fun toggleFavorite(book: BookEntity) {
    toggleFavoriteById(book.id, book.title, book.isFavorite)
  }

  private fun toggleFavoriteById(bookId: Long, title: String, currentlyFavorite: Boolean) {
    val nextFavorite = !currentlyFavorite
    _activeBook.value?.let { active ->
      if (active.id == bookId) {
        _activeBook.value = active.copy(isFavorite = nextFavorite)
      }
    }
    viewModelScope.launch(Dispatchers.IO) {
      bookDao.updateBookFavorite(bookId, nextFavorite)
    }
    _uiMessages.tryEmit(UiMessage(if (nextFavorite) "已收藏《$title》" else "已取消收藏"))
  }

  // --- Full-Package Offline Backup & Restore (ZIP via SAF) ---

  fun exportFullBackup(uri: Uri) {
    if (_isBackupBusy.value) return
    flushPendingPreferences()
    _isBackupBusy.value = true
    viewModelScope.launch {
      val msg = withContext(Dispatchers.IO) {
        try {
          val app = getApplication<Application>()
          val out = app.contentResolver.openOutputStream(uri)
            ?: return@withContext UiMessage("无法写入备份文件，请重试", isError = true)
          val result = out.use { stream ->
            BackupManager.exportFullBackup(
              context = app,
              database = db,
              settings = _readerSettings.value,
              profile = _userProfile.value,
              outputStream = stream
            )
          }
          prefsManager.saveLastBackupTimeMillis(result.exportedAt)
          _lastBackupTimeMillis.value = result.exportedAt
          val fontText = if (result.fontCount > 0) "、${result.fontCount} 个字体" else ""
          val imgText = if (result.epubImageCount > 0) "、${result.epubImageCount} 张插图" else ""
          UiMessage("整包备份完成（${result.bookCount} 本书$fontText$imgText、${result.sessionCount} 条记录）")
        } catch (e: Exception) {
          UiMessage("备份导出失败：${e.localizedMessage ?: "未知错误"}", isError = true)
        }
      }
      _isBackupBusy.value = false
      _uiMessages.tryEmit(msg)
    }
  }

  fun prepareRestoreFromBackup(uri: Uri) {
    if (_isBackupBusy.value) return
    _isBackupBusy.value = true
    viewModelScope.launch {
      val errorMsg = withContext(Dispatchers.IO) {
        try {
          val app = getApplication<Application>()
          val input = app.contentResolver.openInputStream(uri)
            ?: return@withContext "无法读取所选备份文件"
          val preview = input.use { BackupManager.inspectBackup(it) }
          _pendingRestore.value = PendingBackupRestore(uri = uri, preview = preview)
          null
        } catch (e: Exception) {
          "无法识别备份文件：${e.localizedMessage ?: "格式不受支持"}"
        }
      }
      _isBackupBusy.value = false
      if (errorMsg != null) {
        _uiMessages.tryEmit(UiMessage(errorMsg, isError = true))
      }
    }
  }

  fun dismissPendingRestore() {
    _pendingRestore.value = null
  }

  fun confirmRestoreFromBackup(mode: RestoreMode) {
    val pending = _pendingRestore.value ?: return
    if (_isBackupBusy.value) return
    _pendingRestore.value = null
    flushPendingPreferences()
    _isBackupBusy.value = true

    viewModelScope.launch {
      val msg = withContext(Dispatchers.IO) {
        try {
          val app = getApplication<Application>()
          val input = app.contentResolver.openInputStream(pending.uri)
            ?: return@withContext UiMessage("无法重新打开所选备份文件", isError = true)
          val result = input.use { stream ->
            BackupManager.restoreFullBackup(
              context = app,
              database = db,
              prefsManager = prefsManager,
              inputStream = stream,
              mode = mode
            )
          }
          BookCoverCache.evictAll()

          _readerSettings.value = result.updatedSettings
          _userProfile.value = result.updatedProfile

          // Sync reminder alarm with restored profile preference
          if (result.updatedProfile.notificationEnabled) {
            ReminderScheduler.scheduleDailyReminder(app, result.updatedProfile.reminderTime)
          } else {
            ReminderScheduler.cancelDailyReminder(app)
          }

          if (pending.preview.isLegacyJson) {
            UiMessage("已从旧版 JSON 恢复个人名片与 ${result.restoredSessions} 条阅读记录")
          } else if (mode == RestoreMode.REPLACE_ALL) {
            val fontPart = if (result.restoredFonts > 0) "、${result.restoredFonts} 个字体" else ""
            UiMessage("整包恢复成功（${result.restoredBooks} 本书$fontPart、${result.restoredSessions} 条记录）")
          } else {
            UiMessage("合并恢复完成（新增 ${result.restoredBooks} 本书、${result.restoredBookmarks} 条书签、${result.restoredSessions} 条记录）")
          }
        } catch (e: Exception) {
          UiMessage("恢复失败：${e.localizedMessage ?: "备份文件可能已损坏"}", isError = true)
        }
      }
      _isBackupBusy.value = false
      _uiMessages.tryEmit(msg)
    }
  }

  fun exportBackupJson(uri: Uri) {
    exportFullBackup(uri)
  }

  // --- Custom Font Import / Management ---

  fun importCustomFont(uri: Uri, rawFilename: String) {
    viewModelScope.launch {
      val msg = withContext(ioDispatcher) {
        var destFile: File? = null
        try {
          val lower = rawFilename.lowercase()
          val ext = when {
            lower.endsWith(".otf") -> "otf"
            lower.endsWith(".ttc") -> "ttc"
            lower.endsWith(".ttf") -> "ttf"
            else -> return@withContext UiMessage("暂仅支持导入 .ttf / .otf / .ttc 字体文件", isError = true)
          }

          val fontsDir = File(getApplication<Application>().filesDir, "fonts").apply {
            if (!exists()) mkdirs()
          }
          val fontId = "font_${UUID.randomUUID().toString().take(8)}"
          val targetFile = File(fontsDir, "$fontId.$ext")
          destFile = targetFile

          val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: return@withContext UiMessage("无法读取所选字体文件", isError = true)

          val copyError = input.use { stream ->
            copyAndValidateFontStream(stream, targetFile, MAX_CUSTOM_FONT_BYTES)
          }
          if (copyError != null) {
            return@withContext UiMessage(copyError, isError = true)
          }

          // Verify Android can actually parse the typeface and warm CustomFontLoader cache
          val parsedTypeface = try {
            android.graphics.Typeface.createFromFile(targetFile)
          } catch (e: Exception) {
            targetFile.delete()
            return@withContext UiMessage("字体文件损坏或不受系统支持", isError = true)
          }
          CustomFontLoader.putCachedTypeface(targetFile.absolutePath, parsedTypeface)

          val displayName = rawFilename
            .substringBeforeLast(".")
            .trim()
            .ifBlank { "自定义字体" }
            .take(20)

          val entry = CustomFontEntry(
            id = fontId,
            displayName = displayName,
            filePath = targetFile.absolutePath
          )

          updateReaderSettings { s ->
            s.copy(
              customFonts = s.customFonts + entry,
              selectedFontId = entry.id
            )
          }
          UiMessage("已导入并应用字体「$displayName」")
        } catch (e: Exception) {
          destFile?.let { if (it.exists()) it.delete() }
          UiMessage("导入字体失败：${e.localizedMessage ?: "未知错误"}", isError = true)
        }
      }
      _uiMessages.tryEmit(msg)
    }
  }

  fun deleteCustomFont(entry: CustomFontEntry) {
    viewModelScope.launch(Dispatchers.IO) {
      CustomFontLoader.evict(entry.filePath)
      try {
        val file = File(entry.filePath)
        if (file.exists()) file.delete()
      } catch (_: Exception) {
      }
      updateReaderSettings { s ->
        val remaining = s.customFonts.filterNot { it.id == entry.id }
        val newSelected = if (s.selectedFontId == entry.id) SYSTEM_FONT_ID else s.selectedFontId
        s.copy(customFonts = remaining, selectedFontId = newSelected)
      }
      _uiMessages.tryEmit(UiMessage("已移除字体「${entry.displayName}」"))
    }
  }

  // --- Reader Settings & Personalization ---

  fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
    val current = _readerSettings.value
    val updated = transform(current)
    if (updated == current) return
    _readerSettings.value = updated
    saveSettingsJob?.cancel()
    saveSettingsJob = viewModelScope.launch(Dispatchers.IO) {
      delay(180)
      prefsManager.saveSettings(updated)
    }
  }

  fun updateProfile(transform: (UserProfile) -> UserProfile) {
    val current = _userProfile.value
    val updated = transform(current)
    if (updated == current) return
    _userProfile.value = updated
    saveProfileJob?.cancel()
    saveProfileJob = viewModelScope.launch(Dispatchers.IO) {
      delay(180)
      prefsManager.saveProfile(updated)
    }
  }

  fun flushPendingPreferences() {
    if (saveSettingsJob?.isActive == true) {
      saveSettingsJob?.cancel()
      prefsManager.saveSettings(_readerSettings.value)
    }
    if (saveProfileJob?.isActive == true) {
      saveProfileJob?.cancel()
      prefsManager.saveProfile(_userProfile.value)
    }
  }

  fun applyReminderSchedule(enabled: Boolean, timeStr: String) {
    val app = getApplication<Application>()
    updateProfile { it.copy(notificationEnabled = enabled, reminderTime = timeStr) }
    if (enabled) {
      ReminderScheduler.scheduleDailyReminder(app, timeStr)
      _uiMessages.tryEmit(UiMessage("已开启每日 $timeStr 阅读提醒"))
    } else {
      ReminderScheduler.cancelDailyReminder(app)
      _uiMessages.tryEmit(UiMessage("已关闭每日阅读提醒"))
    }
  }

  override fun onCleared() {
    super.onCleared()
    saveProgressJob?.cancel()
    saveProgressJob = null
    pendingScrollOffset = null
    flushPendingPreferences()
    chaptersJob?.cancel()
    bookmarksJob?.cancel()
    highlightsJob?.cancel()
    stopReadingTimer(flush = true)
  }
}

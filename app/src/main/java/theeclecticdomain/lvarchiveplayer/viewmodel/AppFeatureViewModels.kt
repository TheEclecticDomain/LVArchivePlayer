package theeclecticdomain.lvarchiveplayer.viewmodel

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.data.progress.EbookProgressStore
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.navigation.AppPage
import theeclecticdomain.lvarchiveplayer.ui.screens.BookPage
import theeclecticdomain.lvarchiveplayer.ui.screens.ContinueListeningItem
import theeclecticdomain.lvarchiveplayer.ui.screens.estimateContinueListeningPercent
import theeclecticdomain.lvarchiveplayer.ui.theme.UiCustomization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shell/navigation state holder for the app root.
 *
 * This is intentionally state-only in this pass: existing composables and callbacks still
 * own the concrete navigation actions, while the long-lived route state now survives
 * configuration changes instead of living directly in AppRoot's composition.
 */
internal class AppNavigationViewModel : ViewModel() {
    val showAboutState = mutableStateOf(false)
    val showSettingsState = mutableStateOf(false)
    val showCustomizeUiState = mutableStateOf(false)
    val showDbInfoState = mutableStateOf(false)
    val showNotesHubState = mutableStateOf(false)

    val currentBookPageState = mutableStateOf(BookPage.HOME)
    val selectedBookAuthorState = mutableStateOf<String?>(null)
    val selectedBookIdState = mutableStateOf<String?>(null)
    val selectedBookDetailsState = mutableStateOf<BookTextDb.BookDetails?>(null)
    val localReaderItemState = mutableStateOf<LocalLibrary.Item?>(null)

    val currentPageState = mutableStateOf(AppPage.HOME)
    val selectedAuthorState = mutableStateOf<String?>(null)
    val selectedCollectionState = mutableStateOf<String?>(null)
    val browseValueState = mutableStateOf<String?>(null)
    val menuExpandedState = mutableStateOf(false)

    val selectedIdState = mutableStateOf<String?>(null)
    val detailsState = mutableStateOf<CatalogDb.BookDetails?>(null)
    val showPlayerState = mutableStateOf(false)
    val pairedReturnBookDetailsState = mutableStateOf<BookTextDb.BookDetails?>(null)
    val pairedReturnAudiobookDetailsState = mutableStateOf<CatalogDb.BookDetails?>(null)

    val statusState = mutableStateOf("")
    val resultFavoriteRevisionState = mutableStateOf(0)

    fun bumpResultFavoriteRevision() {
        resultFavoriteRevisionState.value = resultFavoriteRevisionState.value + 1
    }

    fun clearPairedNavigationTargets() {
        pairedReturnBookDetailsState.value = null
        pairedReturnAudiobookDetailsState.value = null
    }

    fun resetBookRoute(page: BookPage) {
        currentBookPageState.value = page
        selectedBookIdState.value = null
        selectedBookDetailsState.value = null
        selectedBookAuthorState.value = null
    }

    fun openTopLevelPage(page: AppPage) {
        currentPageState.value = page
        selectedAuthorState.value = null
        selectedCollectionState.value = null
        browseValueState.value = null
        selectedIdState.value = null
        detailsState.value = null
        showPlayerState.value = false
        localReaderItemState.value = null
        clearPairedNavigationTargets()
    }

    fun openHome() = openTopLevelPage(AppPage.HOME)
    fun openTitles() = openTopLevelPage(AppPage.TITLES)
    fun openAuthors() = openTopLevelPage(AppPage.AUTHORS)
    fun openDonate() = openTopLevelPage(AppPage.DONATE)
    fun openSaved() = openTopLevelPage(AppPage.SAVED)
    fun openMyLibrary() = openTopLevelPage(AppPage.MY_LIBRARY)
    fun openDownloads() = openTopLevelPage(AppPage.DOWNLOADS)
    fun openStorage() = openTopLevelPage(AppPage.STORAGE)
    fun openQueue() = openTopLevelPage(AppPage.QUEUE)
    fun openCollections() = openTopLevelPage(AppPage.COLLECTIONS)
    fun openHidden() = openTopLevelPage(AppPage.HIDDEN)
    fun openRecent() = openTopLevelPage(AppPage.RECENTLY_ADDED)
    fun openGenres() = openTopLevelPage(AppPage.BROWSE_GENRES)
    fun openLanguages() = openTopLevelPage(AppPage.BROWSE_LANGUAGES)
    fun openReaders() = openTopLevelPage(AppPage.BROWSE_READERS)
    fun openBackup() = openTopLevelPage(AppPage.BACKUP_RESTORE)
    fun openDiagnostics() = openTopLevelPage(AppPage.DIAGNOSTICS)
}

/**
 * Settings/theme feature state holder backed by AppPrefs/DataStore.
 */
internal class AppSettingsViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext

    val appModeState = mutableStateOf(AppPrefs.appMode(appContext))
    val themeModeState = mutableStateOf(AppPrefs.themeMode(appContext, appModeState.value))
    val uiConfigState = mutableStateOf(AppPrefs.uiCustomization(appContext, appModeState.value))
    val mosaicEnabledState = mutableStateOf(AppPrefs.mosaicEnabled(appContext, appModeState.value))

    val wifiOnlyCacheState = mutableStateOf(AppPrefs.wifiOnlyCache(appContext))
    val disallowCellularState = mutableStateOf(AppPrefs.disallowCellular(appContext))

    fun setAppMode(mode: AppMode) {
        appModeState.value = mode
        AppPrefs.setAppMode(appContext, mode)
        reloadModeScopedSettings()
    }

    fun reloadModeScopedSettings() {
        val mode = appModeState.value
        themeModeState.value = AppPrefs.themeMode(appContext, mode)
        uiConfigState.value = AppPrefs.uiCustomization(appContext, mode)
        mosaicEnabledState.value = AppPrefs.mosaicEnabled(appContext, mode)
    }

    fun setWifiOnlyCache(value: Boolean) {
        wifiOnlyCacheState.value = value
        AppPrefs.setWifiOnlyCache(appContext, value)
    }

    fun setDisallowCellular(value: Boolean) {
        disallowCellularState.value = value
        AppPrefs.setDisallowCellular(appContext, value)
    }

    fun setThemeMode(value: String) {
        themeModeState.value = value
        AppPrefs.setThemeMode(appContext, appModeState.value, value)
    }

    fun setMosaicEnabled(value: Boolean) {
        mosaicEnabledState.value = value
        AppPrefs.setMosaicEnabled(appContext, appModeState.value, value)
    }

    fun setUiCustomization(value: UiCustomization) {
        uiConfigState.value = value
        AppPrefs.setUiCustomization(appContext, appModeState.value, value)
    }

    fun clearUiCustomization() {
        AppPrefs.clearUiCustomization(appContext, appModeState.value)
        uiConfigState.value = AppPrefs.uiCustomization(appContext, appModeState.value)
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AppSettingsViewModel::class.java)) {
                return AppSettingsViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

/**
 * Home feed state holder for the Continue Listening rail.
 */
internal class ContinueListeningViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext

    val rowsState: MutableState<List<ContinueListeningItem>> = mutableStateOf(emptyList())

    fun refreshHomeRows() {
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) {
                val ids = AppPrefs.recentBookIds(appContext, limit = 10)
                ids.mapNotNull { id ->
                    val resolvedDetails = if (id.startsWith("local_")) {
                        val item = LocalLibrary.findById(appContext, id) ?: return@mapNotNull null
                        LocalLibrary.asDetails(item)
                    } else {
                        CatalogDb.getDetailsMainSafe(appContext, id) ?: return@mapNotNull null
                    }
                    ContinueListeningItem(
                        row = CatalogDb.BookRow(
                            resolvedDetails.id,
                            resolvedDetails.title,
                            resolvedDetails.author,
                            resolvedDetails.durationHint,
                            resolvedDetails.coverUrl,
                        ),
                        listenedPercent = estimateContinueListeningPercent(appContext, id, resolvedDetails),
                    )
                }
            }
            rowsState.value = rows
        }
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ContinueListeningViewModel::class.java)) {
                return ContinueListeningViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

/**
 * Catalog info feature state holder for the database info screen.
 */
internal class CatalogMetaViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext

    val updatedUtcState = mutableStateOf("")
    val sourceNoteState = mutableStateOf("")

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val updated = try { CatalogDb.getMetaMainSafe(appContext, "updated_utc") } catch (_: Exception) { "" }
            val note = try { CatalogDb.getMetaMainSafe(appContext, "source_note") } catch (_: Exception) { "" }
            val meta = updated to note
            updatedUtcState.value = meta.first
            sourceNoteState.value = meta.second
        }
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(CatalogMetaViewModel::class.java)) {
                return CatalogMetaViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

internal data class DatabaseInfoUiState(
    val bookCount: Int? = null,
    val authorCount: Int? = null,
    val audioCount: Int? = null,
    val dbSizeBytes: Long? = null,
    val dbPath: String = "",
    val updatedUtc: String = "",
    val sourceNote: String = "",
)

/**
 * Database/info screen state holder. Keeps SQLite probing outside composition.
 */
internal class DatabaseInfoViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext

    val uiState = mutableStateOf(DatabaseInfoUiState())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val stats = CatalogDb.readStatsMainSafe(appContext)
            val next = DatabaseInfoUiState(
                bookCount = stats.bookCount,
                authorCount = stats.authorCount,
                audioCount = stats.audioSourceCount,
                dbSizeBytes = stats.dbSizeBytes,
                dbPath = stats.dbPath,
                updatedUtc = stats.updatedUtc,
                sourceNote = stats.sourceNote,
            )
            uiState.value = next
        }
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(DatabaseInfoViewModel::class.java)) {
                return DatabaseInfoViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}


internal data class BookHomeUiState(
    val recent: List<BookTextDb.BookRow> = emptyList(),
)

internal class BookHomeViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    val uiState = mutableStateOf(BookHomeUiState())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val recent = withContext(Dispatchers.IO) {
                val ids = EbookProgressStore.recentBookIds(appContext, limit = 12)
                ids.mapNotNull { id ->
                    val details = BookTextDb.getDetailsMainSafe(appContext, id) ?: return@mapNotNull null
                    BookTextDb.BookRow(details.id, details.title, details.author, details.coverUrl, details.language)
                }
            }
            uiState.value = BookHomeUiState(recent = recent)
        }
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BookHomeViewModel::class.java)) {
                return BookHomeViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

internal data class BookTitlesUiState(
    val query: String = "",
    val rows: List<BookTextDb.BookRow> = emptyList(),
    val loading: Boolean = true,
)

internal class BookTitlesViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    val uiState = mutableStateOf(BookTitlesUiState())
    private var searchJob: Job? = null

    init {
        updateQuery("")
    }

    fun updateQuery(value: String) {
        uiState.value = uiState.value.copy(query = value, loading = true)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(180)
            val rows = withContext(Dispatchers.IO) {
                BookTextDb.listBooksMainSafe(appContext, value, limit = 300)
            }
            uiState.value = uiState.value.copy(rows = rows, loading = false)
        }
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BookTitlesViewModel::class.java)) {
                return BookTitlesViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

internal data class BookAuthorsUiState(
    val rows: List<BookTextDb.AuthorRow> = emptyList(),
    val loading: Boolean = true,
)

internal class BookAuthorsViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    val uiState = mutableStateOf(BookAuthorsUiState())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) {
                BookTextDb.listAuthorsMainSafe(appContext, limit = 700)
            }
            uiState.value = BookAuthorsUiState(rows = rows, loading = false)
        }
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BookAuthorsViewModel::class.java)) {
                return BookAuthorsViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

internal data class BookAuthorBooksUiState(
    val author: String = "",
    val rows: List<BookTextDb.BookRow> = emptyList(),
    val loading: Boolean = true,
)

internal class BookAuthorBooksViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    val uiState = mutableStateOf(BookAuthorBooksUiState())

    fun load(author: String) {
        if (uiState.value.author == author && !uiState.value.loading && uiState.value.rows.isNotEmpty()) return
        uiState.value = BookAuthorBooksUiState(author = author, loading = true)
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) {
                BookTextDb.listBooksByAuthorMainSafe(appContext, author, limit = 700)
            }
            uiState.value = BookAuthorBooksUiState(author = author, rows = rows, loading = false)
        }
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(BookAuthorBooksViewModel::class.java)) {
                return BookAuthorBooksViewModel(appContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

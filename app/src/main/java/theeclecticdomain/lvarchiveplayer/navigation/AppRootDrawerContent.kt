package theeclecticdomain.lvarchiveplayer.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.ui.screens.BookPage

@Composable
internal fun AppRootDrawerContent(
    appMode: AppMode,
    currentPage: AppPage,
    currentBookPage: BookPage,
    showNotesHub: Boolean,
    showIncompleteMenuEntries: Boolean,
    onCloseDrawer: () -> Unit,
    onHome: () -> Unit,
    onBookHome: () -> Unit,
    onMyLibrary: () -> Unit,
    onTitles: () -> Unit,
    onBookTitles: () -> Unit,
    onAuthors: () -> Unit,
    onBookAuthors: () -> Unit,
    onSaved: () -> Unit,
    onDownloads: () -> Unit,
    onStorage: () -> Unit,
    onQueue: () -> Unit,
    onCollections: () -> Unit,
    onNotes: () -> Unit,
    onHidden: () -> Unit,
    onRecent: () -> Unit,
    onGenres: () -> Unit,
    onLanguages: () -> Unit,
    onReaders: () -> Unit,
    onDonate: () -> Unit,
    onBackup: () -> Unit,
    onDiagnostics: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    onDbInfo: () -> Unit,
) {
    fun navigate(action: () -> Unit) {
        onCloseDrawer()
        action()
    }

    ModalDrawerSheet(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            Text(
                "Library",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            Spacer(Modifier.height(12.dp))

            if (appMode == AppMode.AUDIOBOOKS) {
                NavigationDrawerItem(
                    label = { Text("Home") },
                    selected = currentPage == AppPage.HOME,
                    onClick = { navigate(onHome) },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) }
                )
            } else {
                NavigationDrawerItem(
                    label = { Text("Home") },
                    selected = currentBookPage == BookPage.HOME,
                    onClick = { navigate(onBookHome) },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) }
                )
            }

            NavigationDrawerItem(
                label = { Text("Titles") },
                selected = if (appMode == AppMode.AUDIOBOOKS) currentPage == AppPage.TITLES else currentBookPage == BookPage.TITLES,
                onClick = { navigate(if (appMode == AppMode.AUDIOBOOKS) onTitles else onBookTitles) },
                icon = { Icon(Icons.Filled.List, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Authors") },
                selected = if (appMode == AppMode.AUDIOBOOKS) currentPage == AppPage.AUTHORS else currentBookPage == BookPage.AUTHORS,
                onClick = { navigate(if (appMode == AppMode.AUDIOBOOKS) onAuthors else onBookAuthors) },
                icon = { Icon(Icons.Filled.Person, contentDescription = null) }
            )

            if (appMode == AppMode.AUDIOBOOKS) {
                NavigationDrawerItem(
                    label = { Text("Saved") },
                    selected = currentPage == AppPage.SAVED,
                    onClick = { navigate(onSaved) },
                    icon = { Icon(Icons.Filled.Favorite, contentDescription = null) }
                )
                NavigationDrawerItem(
                    label = { Text("Downloads") },
                    selected = currentPage == AppPage.DOWNLOADS,
                    onClick = { navigate(onDownloads) },
                    icon = { Icon(Icons.Filled.Download, contentDescription = null) }
                )
            }
            NavigationDrawerItem(
                label = { Text("My Library") },
                selected = currentPage == AppPage.MY_LIBRARY,
                onClick = { navigate(onMyLibrary) },
                icon = { Icon(Icons.Filled.Storage, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Storage") },
                selected = currentPage == AppPage.STORAGE,
                onClick = { navigate(onStorage) },
                icon = { Icon(Icons.Filled.Storage, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Queue") },
                selected = currentPage == AppPage.QUEUE,
                onClick = { navigate(onQueue) },
                icon = { Icon(Icons.Filled.QueueMusic, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Collections") },
                selected = currentPage == AppPage.COLLECTIONS || currentPage == AppPage.COLLECTION_DETAIL,
                onClick = { navigate(onCollections) },
                icon = { Icon(Icons.Filled.CollectionsBookmark, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Notes") },
                selected = showNotesHub,
                onClick = { navigate(onNotes) },
                icon = { Icon(Icons.Filled.Bookmarks, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Hidden") },
                selected = currentPage == AppPage.HIDDEN,
                onClick = { navigate(onHidden) },
                icon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Recently added") },
                selected = currentPage == AppPage.RECENTLY_ADDED,
                onClick = { navigate(onRecent) },
                icon = { Icon(Icons.Filled.History, contentDescription = null) }
            )
            Spacer(Modifier.height(8.dp))
            Divider()
            NavigationDrawerItem(
                label = { Text("Genres") },
                selected = currentPage == AppPage.BROWSE_GENRES,
                onClick = { navigate(onGenres) },
                icon = { Icon(Icons.Filled.Category, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("Languages") },
                selected = currentPage == AppPage.BROWSE_LANGUAGES,
                onClick = { navigate(onLanguages) },
                icon = { Icon(Icons.Filled.Language, contentDescription = null) }
            )
            Spacer(Modifier.height(8.dp))
            Divider()
            NavigationDrawerItem(
                label = { Text("Support") },
                selected = currentPage == AppPage.DONATE,
                onClick = { navigate(onDonate) },
                icon = { Icon(Icons.Filled.Star, contentDescription = null) }
            )
            if (showIncompleteMenuEntries) {
                NavigationDrawerItem(
                    label = { Text("Backup") },
                    selected = currentPage == AppPage.BACKUP_RESTORE,
                    onClick = { navigate(onBackup) },
                    icon = { Icon(Icons.Filled.Backup, contentDescription = null) }
                )
                NavigationDrawerItem(
                    label = { Text("Diagnostics") },
                    selected = currentPage == AppPage.DIAGNOSTICS,
                    onClick = { navigate(onDiagnostics) },
                    icon = { Icon(Icons.Filled.BugReport, contentDescription = null) }
                )
            }
            NavigationDrawerItem(
                label = { Text("Settings") },
                selected = false,
                onClick = { navigate(onSettings) },
                icon = { Icon(Icons.Filled.Settings, contentDescription = null) }
            )
            NavigationDrawerItem(
                label = { Text("About") },
                selected = false,
                onClick = { navigate(onAbout) },
                icon = { Icon(Icons.Filled.Info, contentDescription = null) }
            )
            if (showIncompleteMenuEntries) {
                NavigationDrawerItem(
                    label = { Text("DB Info") },
                    selected = false,
                    onClick = { navigate(onDbInfo) },
                    icon = { Icon(Icons.Filled.Storage, contentDescription = null) }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

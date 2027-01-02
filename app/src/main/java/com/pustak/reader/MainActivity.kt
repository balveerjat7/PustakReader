package com.pustak.reader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pustak.reader.data.book.ImportOutcome
import com.pustak.reader.data.book.ScannedBookCandidate
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.data.prefs.ReaderThemeMode
import com.pustak.reader.data.stats.ReadingStatsHelper
import com.pustak.reader.ui.library.DiscoverScreen
import com.pustak.reader.ui.library.FolderScanDialog
import com.pustak.reader.ui.library.FreeClassicsDialog
import com.pustak.reader.ui.library.LibraryScreen
import com.pustak.reader.ui.library.VocabularyScreen
import com.pustak.reader.ui.reader.EpubReaderScreen
import com.pustak.reader.ui.reader.PdfReaderScreen
import com.pustak.reader.ui.reader.VolumeKeyEventBus
import com.pustak.reader.ui.stats.StatsScreen
import com.pustak.reader.ui.theme.PustakTheme
import com.pustak.reader.data.update.AppUpdateChecker
import com.pustak.reader.data.update.AppUpdateInfo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var interceptVolumeKeys = false

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (interceptVolumeKeys) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    VolumeKeyEventBus.emitTurn(1)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    VolumeKeyEventBus.emitTurn(-1)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as PustakApplication
        val initialViewUri = if (savedInstanceState == null) {
            intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
        } else null

        setContent {
            val settings by app.preferences.settingsFlow.collectAsState(initial = ReaderSettings())
            val isDark = settings.themeMode == ReaderThemeMode.DARK || settings.themeMode == ReaderThemeMode.AMOLED
            val scope = rememberCoroutineScope()
            val navController = rememberNavController()
            val currentBackStack by navController.currentBackStackEntryFlow.collectAsState(initial = null)
            val isInReader = currentBackStack?.destination?.route?.startsWith("reader/") == true

            LaunchedEffect(isInReader, settings.volumeButtonsTurnPage) {
                interceptVolumeKeys = isInReader && settings.volumeButtonsTurnPage
            }

            val books by app.database.bookDao().observeAllBooks().collectAsState(initial = emptyList())
            val vocabEntries by app.database.vocabDao().observeAll().collectAsState(initial = emptyList())
            val dailySummaries by app.database.readingStatsDao().observeDailySummaries().collectAsState(initial = emptyList())
            val recentSessions by app.database.readingStatsDao().observeRecentSessions().collectAsState(initial = emptyList())

            val computedStats = remember(dailySummaries, settings.dailyGoalMinutes) {
                ReadingStatsHelper.compute(dailySummaries, settings.dailyGoalMinutes)
            }

            var scannedCandidates by remember { mutableStateOf<List<ScannedBookCandidate>?>(null) }
            var importProgressText by remember { mutableStateOf<String?>(null) }
            var bookPendingRelink by remember { mutableStateOf<BookEntity?>(null) }
            var showClassicsDialog by remember { mutableStateOf(false) }
            var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
            var dismissedUpdateTag by remember { mutableStateOf("") }

            LaunchedEffect(Unit) {
                val update = AppUpdateChecker.checkForUpdate(this@MainActivity)
                if (update != null) availableUpdate = update
            }

            val update = availableUpdate
            if (update != null && update.latestTag != dismissedUpdateTag) {
                val uriHandler = LocalUriHandler.current
                AlertDialog(
                    onDismissRequest = { dismissedUpdateTag = update.latestTag },
                    title = { Text("Update available") },
                    text = {
                        Text("PustakReader v${update.latestVersionName} available hai.\n\nCurrent: v${AppUpdateChecker.currentVersionName(this@MainActivity)}\nNaya version download/install kar lo.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            uriHandler.openUri(update.apkUrl ?: update.releaseUrl)
                            dismissedUpdateTag = update.latestTag
                        }) { Text("Update") }
                    },
                    dismissButton = {
                        TextButton(onClick = { dismissedUpdateTag = update.latestTag }) { Text("Later") }
                    }
                )
            }

            // Seed sample book on first launch
            LaunchedEffect(Unit) {
                app.bookImporter.ensureSampleBook()
            }

            // Android 13+: ask once for download progress notifications (Pause/Resume/Cancel)
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { }
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            // Generate covers for previously imported PDFs that lack a cover thumbnail
            LaunchedEffect(books) {
                if (books.any { it.format.equals("PDF", ignoreCase = true) && it.coverPath.isNullOrBlank() }) {
                    app.bookImporter.backfillMissingPdfCovers(books)
                }
            }

            // Handle opening EPUB/PDF directly from a file manager
            LaunchedEffect(initialViewUri) {
                if (initialViewUri != null) {
                    when (val outcome = app.bookImporter.importFromUri(initialViewUri)) {
                        is ImportOutcome.Added -> navController.navigate("reader/${outcome.book.id}")
                        is ImportOutcome.Duplicate -> navController.navigate("reader/${outcome.existing.id}")
                        is ImportOutcome.Failed -> {
                            Toast.makeText(this@MainActivity, outcome.error, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }

            fun runBulkImport(uris: List<Uri>) {
                if (uris.isEmpty()) return
                scope.launch {
                    importProgressText = "Importing 0 / ${uris.size}..."
                    val summary = app.bookImporter.importBulk(uris) { done, total ->
                        importProgressText = "Importing $done / $total..."
                    }
                    importProgressText = null
                    val msg = buildString {
                        append("${summary.added} added")
                        if (summary.duplicates > 0) append(" • ${summary.duplicates} duplicate${if (summary.duplicates > 1) "s" else ""} skipped")
                        if (summary.failed > 0) append(" • ${summary.failed} failed")
                    }
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }

            fun scanFolder(treeUri: Uri) {
                scope.launch {
                    importProgressText = "Scanning folder for EPUB & PDF..."
                    val found = app.bookImporter.scanFolderForBooks(treeUri)
                    importProgressText = null
                    scannedCandidates = found
                }
            }

            // Bulk multi-file picker
            val bulkImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenMultipleDocuments()
            ) { uris ->
                runBulkImport(uris)
            }

            // Folder scan picker
            val folderScanLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { treeUri ->
                if (treeUri != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            treeUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    scope.launch { app.preferences.setLastScannedFolderUri(treeUri.toString()) }
                    scanFolder(treeUri)
                }
            }

            // Missing file relink picker
            val relinkLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                val target = bookPendingRelink
                bookPendingRelink = null
                if (uri != null && target != null) {
                    scope.launch {
                        app.bookImporter.relinkBook(target, uri)
                            .onSuccess {
                                Toast.makeText(this@MainActivity, "Relinked \"${target.title}\"", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(this@MainActivity, err.message ?: "Relink failed", Toast.LENGTH_LONG).show()
                            }
                    }
                }
            }

            PustakTheme(darkTheme = isDark) {
                NavHost(
                    navController = navController,
                    startDestination = "library"
                ) {
                    composable("library") {
                        LibraryScreen(
                            books = books,
                            currentStreakDays = computedStats.currentStreak,
                            todaySeconds = computedStats.todaySeconds,
                            hasSavedFolder = settings.lastScannedFolderUri.isNotBlank(),
                            importProgressText = importProgressText,
                            onImportFilesClick = {
                                bulkImportLauncher.launch(
                                    arrayOf(
                                        "application/epub+zip",
                                        "application/pdf",
                                        "application/octet-stream"
                                    )
                                )
                            },
                            onScanFolderClick = {
                                folderScanLauncher.launch(null)
                            },
                            onRescanFolderClick = {
                                val saved = settings.lastScannedFolderUri
                                if (saved.isNotBlank()) {
                                    scanFolder(Uri.parse(saved))
                                } else {
                                    folderScanLauncher.launch(null)
                                }
                            },
                            onOpenBook = { book ->
                                navController.navigate("reader/${book.id}")
                            },
                            onRelinkBook = { book ->
                                bookPendingRelink = book
                                relinkLauncher.launch(
                                    arrayOf(
                                        "application/epub+zip",
                                        "application/pdf",
                                        "application/octet-stream"
                                    )
                                )
                            },
                            onDeleteBook = { book ->
                                scope.launch {
                                    app.database.bookDao().deleteBook(book)
                                    app.bookImporter.deleteBookFile(book)
                                }
                            },
                            onOpenVocabulary = {
                                navController.navigate("vocabulary")
                            },
                            onOpenStats = {
                                navController.navigate("stats")
                            },
                            onBrowseClassicsClick = {
                                navController.navigate("discover?tab=2")
                            },
                            onOpenDiscover = {
                                navController.navigate("discover?tab=0")
                            }
                        )
                    }

                    composable(
                        route = "reader/{bookId}",
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val bookId = backStackEntry.arguments?.getLong("bookId") ?: return@composable
                        var bookState by remember(bookId) { mutableStateOf<BookEntity?>(null) }
                        var loaded by remember(bookId) { mutableStateOf(false) }

                        LaunchedEffect(bookId) {
                            bookState = app.database.bookDao().getBookById(bookId)
                            loaded = true
                        }

                        val currentBook = bookState
                        if (!loaded) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else if (currentBook == null) {
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else if (currentBook.format.equals("PDF", ignoreCase = true)) {
                            PdfReaderScreen(
                                book = currentBook,
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            EpubReaderScreen(
                                book = currentBook,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    composable("vocabulary") {
                        VocabularyScreen(
                            entries = vocabEntries,
                            defaultExternalDict = settings.defaultExternalDict,
                            onBack = { navController.popBackStack() },
                            onDelete = { entry ->
                                scope.launch { app.database.vocabDao().delete(entry) }
                            },
                            onUpdateEntry = { entry ->
                                scope.launch { app.database.vocabDao().update(entry) }
                            }
                        )
                    }

                    composable("stats") {
                        val masteredCount = remember(vocabEntries) { vocabEntries.count { it.masteryLevel >= 3 } }
                        StatsScreen(
                            dailySummaries = dailySummaries,
                            recentSessions = recentSessions,
                            dailyGoalMinutes = settings.dailyGoalMinutes,
                            wordsLearnedCount = vocabEntries.size,
                            wordsMasteredCount = masteredCount,
                            onDailyGoalChange = { mins ->
                                scope.launch { app.preferences.setDailyGoalMinutes(mins) }
                            },
                            onOpenBook = { bookId ->
                                navController.navigate("reader/$bookId")
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = "discover?tab={tab}",
                        arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                    ) { backStackEntry ->
                        val initialTab = backStackEntry.arguments?.getInt("tab") ?: 0
                        DiscoverScreen(
                            bookImporter = app.bookImporter,
                            customBookServers = settings.customBookServers,
                            initialTab = initialTab,
                            onAddBookServer = { server ->
                                scope.launch { app.preferences.addCustomBookServer(server) }
                            },
                            onRemoveBookServer = { id ->
                                scope.launch { app.preferences.removeCustomBookServer(id) }
                            },
                            onOpenBookById = { bookId ->
                                navController.navigate("reader/$bookId")
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                // Folder Scan Preview Dialog
                scannedCandidates?.let { found ->
                    FolderScanDialog(
                        candidates = found,
                        onConfirmImport = { selected ->
                            scannedCandidates = null
                            runBulkImport(selected.map { it.uri })
                        },
                        onDismiss = { scannedCandidates = null }
                    )
                }

                // Free Classics (Project Gutenberg) Browser Dialog
                if (showClassicsDialog) {
                    FreeClassicsDialog(
                        onBookDownloaded = { epubFile ->
                            showClassicsDialog = false
                            scope.launch {
                                when (val outcome = app.bookImporter.importFromUri(Uri.fromFile(epubFile))) {
                                    is ImportOutcome.Added -> {
                                        Toast.makeText(this@MainActivity, "Added \"${outcome.book.title}\"", Toast.LENGTH_SHORT).show()
                                        navController.navigate("reader/${outcome.book.id}")
                                    }
                                    is ImportOutcome.Duplicate -> {
                                        Toast.makeText(this@MainActivity, "Already in library", Toast.LENGTH_SHORT).show()
                                        navController.navigate("reader/${outcome.existing.id}")
                                    }
                                    is ImportOutcome.Failed -> {
                                        Toast.makeText(this@MainActivity, outcome.error, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        },
                        onDismiss = { showClassicsDialog = false }
                    )
                }
            }
        }
    }
}

package com.pustak.reader

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.data.prefs.ReaderThemeMode
import com.pustak.reader.ui.library.LibraryScreen
import com.pustak.reader.ui.library.VocabularyScreen
import com.pustak.reader.ui.reader.EpubReaderScreen
import com.pustak.reader.ui.reader.PdfReaderScreen
import com.pustak.reader.ui.theme.PustakTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as PustakApplication
        val initialViewUri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data

        setContent {
            val settings by app.preferences.settingsFlow.collectAsState(initial = ReaderSettings())
            val isDark = settings.themeMode == ReaderThemeMode.DARK || settings.themeMode == ReaderThemeMode.AMOLED
            val scope = rememberCoroutineScope()
            val navController = rememberNavController()

            val books by app.database.bookDao().observeAllBooks().collectAsState(initial = emptyList())
            val vocabEntries by app.database.vocabDao().observeAll().collectAsState(initial = emptyList())

            // Seed sample book on first launch
            LaunchedEffect(Unit) {
                app.bookImporter.ensureSampleBook()
            }

            // Handle opening EPUB/PDF directly from a file manager
            LaunchedEffect(initialViewUri) {
                if (initialViewUri != null) {
                    app.bookImporter.importFromUri(initialViewUri)
                        .onSuccess { imported ->
                            navController.navigate("reader/${imported.id}")
                        }
                        .onFailure { err ->
                            Toast.makeText(
                                this@MainActivity,
                                err.message ?: "Failed to open file",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                }
            }

            val importLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    scope.launch {
                        app.bookImporter.importFromUri(uri)
                            .onSuccess { book ->
                                Toast.makeText(
                                    this@MainActivity,
                                    "Added \"${book.title}\"",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(
                                    this@MainActivity,
                                    err.message ?: "Could not import book",
                                    Toast.LENGTH_LONG
                                ).show()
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
                            onImportClick = {
                                importLauncher.launch(
                                    arrayOf(
                                        "application/epub+zip",
                                        "application/pdf",
                                        "application/octet-stream"
                                    )
                                )
                            },
                            onOpenBook = { book ->
                                navController.navigate("reader/${book.id}")
                            },
                            onDeleteBook = { book ->
                                scope.launch {
                                    app.database.bookDao().deleteBook(book)
                                    app.bookImporter.deleteBookFile(book)
                                }
                            },
                            onOpenVocabulary = {
                                navController.navigate("vocabulary")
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
                            onBack = { navController.popBackStack() },
                            onDelete = { entry ->
                                scope.launch { app.database.vocabDao().delete(entry) }
                            }
                        )
                    }
                }
            }
        }
    }
}

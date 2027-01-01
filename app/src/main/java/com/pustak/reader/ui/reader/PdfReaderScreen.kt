package com.pustak.reader.ui.reader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.PustakApplication
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.local.BookmarkEntity
import com.pustak.reader.data.local.VocabEntryEntity
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.data.prefs.ReaderThemeMode
import com.pustak.reader.ui.theme.toPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfReaderScreen(
    book: BookEntity,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as PustakApplication
    val scope = rememberCoroutineScope()

    val settings by app.preferences.settingsFlow.collectAsState(initial = ReaderSettings())
    val palette = settings.themeMode.toPalette()

    val bookmarks by app.database.annotationDao().observeBookmarks(book.id).collectAsState(initial = emptyList())
    val highlights by app.database.annotationDao().observeHighlights(book.id).collectAsState(initial = emptyList())

    var pdfDescriptor by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember { mutableIntStateOf(book.totalUnits.coerceAtLeast(1)) }
    var currentPageIndex by remember { mutableIntStateOf(book.currentUnit.coerceAtLeast(0)) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    var showChrome by remember { mutableStateOf(true) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showAnnotationsSheet by remember { mutableStateOf(false) }
    var showLookupSheet by remember { mutableStateOf(false) }

    // Open PdfRenderer safely
    DisposableEffect(book.filePath) {
        val file = File(book.filePath)
        val pfd = runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull()
        val renderer = pfd?.let { runCatching { PdfRenderer(it) }.getOrNull() }
        pdfDescriptor = pfd
        pdfRenderer = renderer
        if (renderer != null) {
            pageCount = renderer.pageCount.coerceAtLeast(1)
            if (currentPageIndex >= pageCount) currentPageIndex = 0
        }
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    // Render current page and save progress
    LaunchedEffect(pdfRenderer, currentPageIndex) {
        val renderer = pdfRenderer ?: return@LaunchedEffect
        isRendering = true
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                renderer.openPage(currentPageIndex).use { page ->
                    val targetWidth = 1400
                    val ratio = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                    val targetHeight = (page.height * ratio).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrNull()
        }
        renderedBitmap = bitmap
        isRendering = false

        val pct = (((currentPageIndex + 1).toFloat() / pageCount.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
        app.database.bookDao().updateProgress(
            bookId = book.id,
            unit = currentPageIndex,
            scrollFraction = 0f,
            progressPercent = pct
        )
    }

    val pdfColorFilter = remember(settings.themeMode) {
        when (settings.themeMode) {
            ReaderThemeMode.LIGHT -> null
            ReaderThemeMode.SEPIA -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.96f, 0f, 0f, 0f, 0f,
                        0f, 0.90f, 0f, 0f, 0f,
                        0f, 0f, 0.78f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            ReaderThemeMode.DARK, ReaderThemeMode.AMOLED -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.88f, 0f, 0f, 0f, 235f,
                        0f, -0.88f, 0f, 0f, 232f,
                        0f, 0f, -0.88f, 0f, 224f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    val isCurrentBookmarked = bookmarks.any { it.unitIndex == currentPageIndex }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showChrome = !showChrome }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = newScale
                    if (newScale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            }
    ) {
        if (renderedBitmap != null) {
            Image(
                bitmap = renderedBitmap!!.asImageBitmap(),
                contentDescription = "PDF Page ${currentPageIndex + 1}",
                contentScale = ContentScale.Fit,
                colorFilter = pdfColorFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    }
            )
        }

        if (isRendering) {
            CircularProgressIndicator(
                color = palette.accent,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Top Floating Toolbar
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = palette.surface.copy(alpha = 0.96f),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.text)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = book.title,
                            color = palette.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Page ${currentPageIndex + 1} of $pageCount",
                            color = palette.mutedText,
                            fontSize = 11.sp
                        )
                    }
                    // Dictionary & Translate Tool
                    IconButton(onClick = { showLookupSheet = true }) {
                        Icon(Icons.Default.MenuBook, contentDescription = "Dictionary & Translate", tint = palette.text)
                    }
                    // Bookmark Toggle
                    IconButton(
                        onClick = {
                            scope.launch {
                                if (isCurrentBookmarked) {
                                    app.database.annotationDao().deleteBookmarksAtUnit(book.id, currentPageIndex)
                                    Toast.makeText(context, "Bookmark removed", Toast.LENGTH_SHORT).show()
                                } else {
                                    app.database.annotationDao().insertBookmark(
                                        BookmarkEntity(
                                            bookId = book.id,
                                            unitIndex = currentPageIndex,
                                            label = "Page ${currentPageIndex + 1}",
                                            snippet = book.title
                                        )
                                    )
                                    Toast.makeText(context, "Page bookmarked", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Toggle Bookmark",
                            tint = if (isCurrentBookmarked) palette.accent else palette.text
                        )
                    }
                    // Bookmarks List
                    IconButton(onClick = { showAnnotationsSheet = true }) {
                        Icon(Icons.Default.Bookmarks, contentDescription = "Bookmarks", tint = palette.text)
                    }
                    // Theme Selector
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Default.FormatSize, contentDescription = "Theme", tint = palette.text)
                    }
                }
            }
        }

        // Bottom Floating Page Navigation Toolbar
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = palette.surface.copy(alpha = 0.96f),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { if (currentPageIndex > 0) currentPageIndex-- },
                        enabled = currentPageIndex > 0
                    ) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Previous page", tint = palette.text)
                    }
                    if (pageCount > 1) {
                        Slider(
                            value = currentPageIndex.toFloat(),
                            onValueChange = { currentPageIndex = it.toInt().coerceIn(0, pageCount - 1) },
                            valueRange = 0f..(pageCount - 1).toFloat(),
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text("Page 1 / 1", color = palette.mutedText, fontSize = 12.sp)
                        }
                    }
                    IconButton(
                        onClick = { if (currentPageIndex < pageCount - 1) currentPageIndex++ },
                        enabled = currentPageIndex < pageCount - 1
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next page", tint = palette.text)
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        ReaderSettingsSheet(
            settings = settings,
            showTypographyControls = false,
            onDismiss = { showSettingsSheet = false },
            onThemeChange = { scope.launch { app.preferences.setThemeMode(it) } },
            onFontSizeChange = {},
            onFontFamilyChange = {},
            onLineSpacingChange = {},
            onMarginChange = {}
        )
    }

    if (showAnnotationsSheet) {
        AnnotationsSheet(
            bookmarks = bookmarks,
            highlights = highlights,
            unitLabelPrefix = "Page",
            onJumpToUnit = { currentPageIndex = it.coerceIn(0, pageCount - 1) },
            onDeleteBookmark = { bm -> scope.launch { app.database.annotationDao().deleteBookmark(bm) } },
            onDeleteHighlight = { hl -> scope.launch { app.database.annotationDao().deleteHighlight(hl) } },
            onDismiss = { showAnnotationsSheet = false }
        )
    }

    if (showLookupSheet) {
        WordActionSheet(
            initialText = "",
            dictionaryRepository = app.dictionaryRepository,
            targetLanguageCode = settings.targetLanguageCode,
            targetLanguageName = settings.targetLanguageName,
            savedExternalDicts = settings.externalDictionaries,
            defaultExternalDictId = settings.defaultExternalDictId,
            showHighlightTab = false,
            onLanguageSelected = { code, name ->
                scope.launch { app.preferences.setTargetLanguage(code, name) }
            },
            onSaveVocabulary = { result ->
                scope.launch {
                    app.database.vocabDao().insert(
                        VocabEntryEntity(
                            word = result.word,
                            phonetic = result.phonetic,
                            partOfSpeech = result.partOfSpeech,
                            definition = result.definition,
                            hindiMeaning = result.hindiMeaning,
                            sourceBookTitle = book.title
                        )
                    )
                }
            },
            onAddExternalDict = { dict, setAsDefault ->
                scope.launch { app.preferences.addExternalDictionary(dict, setAsDefault) }
            },
            onRemoveExternalDict = { id ->
                scope.launch { app.preferences.removeExternalDictionary(id) }
            },
            onSetDefaultExternalDict = { id ->
                scope.launch { app.preferences.setDefaultExternalDictionary(id) }
            },
            onDismiss = { showLookupSheet = false }
        )
    }
}

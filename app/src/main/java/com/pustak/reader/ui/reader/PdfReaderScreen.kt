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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.PustakApplication
import com.pustak.reader.data.book.PdfTextExtractor
import com.pustak.reader.data.book.PdfWordBox
import com.pustak.reader.data.dictionary.DictionaryResult
import com.pustak.reader.data.learning.ChapterRecapHelper
import com.pustak.reader.data.learning.EnglishHelper
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.local.BookmarkEntity
import com.pustak.reader.data.local.HighlightEntity
import com.pustak.reader.data.local.upsertEnriched
import com.pustak.reader.data.prefs.ReaderFontFamily
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.data.prefs.ReaderThemeMode
import com.pustak.reader.ui.stats.TrackReadingSession
import com.pustak.reader.ui.theme.HighlightColors
import com.pustak.reader.ui.theme.toPalette
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

@Composable
fun PdfReaderScreen(
    book: BookEntity,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as PustakApplication
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val settings by app.preferences.settingsFlow.collectAsState(initial = ReaderSettings())
    val palette = settings.themeMode.toPalette()

    val bookmarks by app.database.annotationDao().observeBookmarks(book.id).collectAsState(initial = emptyList())
    val highlights by app.database.annotationDao().observeHighlights(book.id).collectAsState(initial = emptyList())
    val savedVocab by app.database.vocabDao().observeAll().collectAsState(initial = emptyList())
    val savedWordsSet = remember(savedVocab) { savedVocab.map { it.word.lowercase() }.toSet() }

    var pdfDescriptor by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pdfBoxDocument by remember { mutableStateOf<PDDocument?>(null) }
    var pdfErrorMessage by remember { mutableStateOf<String?>(null) }
    var pageCount by remember { mutableIntStateOf(book.totalUnits.coerceAtLeast(1)) }
    var currentPageIndex by remember { mutableIntStateOf(book.currentUnit.coerceAtLeast(0)) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }
    var isExtractingText by remember { mutableStateOf(false) }

    // 1-tap toggle between original fixed-layout PDF Page View and Reflow Text Mode
    var isReflowMode by remember { mutableStateOf(false) }
    val reflowListState = rememberLazyListState()

    // Bounded in-memory caches for instant flips without OOM on large books
    val bitmapCache = remember(book.filePath) {
        object : LinkedHashMap<Int, Bitmap>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>?): Boolean {
                return size > 3
            }
        }
    }
    val wordCache = remember(book.filePath) {
        object : LinkedHashMap<Int, List<PdfWordBox>>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<PdfWordBox>>?): Boolean {
                return size > 20
            }
        }
    }
    var currentPageWords by remember { mutableStateOf<List<PdfWordBox>>(emptyList()) }
    var anchorWordIndex by remember { mutableStateOf<Int?>(null) }
    var selectedWordRange by remember { mutableStateOf<IntRange?>(null) }

    // Pending lookup payload from drag selection (Page view or Reflow view)
    var lookupText by remember { mutableStateOf<String?>(null) }
    var lookupWord by remember { mutableStateOf("") }
    var lookupBoundsSerialized by remember { mutableStateOf("") }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    var showChrome by remember { mutableStateOf(true) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showAnnotationsSheet by remember { mutableStateOf(false) }
    var showKeywordsSheet by remember { mutableStateOf(false) }
    var showReadAloudBar by remember { mutableStateOf(false) }
    var showRecapSheet by remember { mutableStateOf(false) }
    var offlineDictMap by remember { mutableStateOf<Map<String, DictionaryResult>>(emptyMap()) }
    var onlineHindiMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val tts = rememberTtsController()
    LaunchedEffect(settings.ttsRate) {
        tts.updateRate(settings.ttsRate)
    }
    val pdfLock = remember { Any() }
    val pdfBoxLock = remember { Any() }
    val cacheLock = remember { Any() }

    LaunchedEffect(Unit) {
        offlineDictMap = app.dictionaryRepository.getOfflineDictionaryMap()
        onlineHindiMap = app.dictionaryRepository.getCachedHindiMap()
    }

    val enrichedDictMap = remember(offlineDictMap, onlineHindiMap) {
        val merged = HashMap<String, DictionaryResult>(offlineDictMap.size + onlineHindiMap.size)
        merged.putAll(offlineDictMap)
        onlineHindiMap.forEach { (word, hindi) ->
            if (!merged.containsKey(word)) {
                merged[word] = DictionaryResult(
                    word = word,
                    definition = "Online Hindi translation",
                    hindiMeaning = hindi,
                    sourceLabel = "Online Hindi"
                )
            }
        }
        merged
    }

    fun clampOffset(rawX: Float, rawY: Float, currentScale: Float): Offset {
        if (currentScale <= 1.01f || containerSize.width <= 0 || containerSize.height <= 0) {
            return Offset.Zero
        }
        val maxX = (containerSize.width * (currentScale - 1f)) / 2f
        val maxY = (containerSize.height * (currentScale - 1f)) / 2f
        return Offset(rawX.coerceIn(-maxX, maxX), rawY.coerceIn(-maxY, maxY))
    }

    fun renderPageSync(renderer: PdfRenderer, pageIdx: Int): Bitmap? {
        return synchronized(pdfLock) {
            if (pdfRenderer !== renderer || pageIdx < 0 || pageIdx >= renderer.pageCount) return null
            runCatching {
                renderer.openPage(pageIdx).use { page ->
                    val targetWidth = 1600
                    val ratio = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                    val targetHeight = (page.height * ratio).toInt().coerceIn(1, 3600)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrNull()
        }
    }

    fun goToPage(delta: Int) {
        val next = currentPageIndex + delta
        when {
            next < 0 -> Toast.makeText(context, "First page", Toast.LENGTH_SHORT).show()
            next >= pageCount -> Toast.makeText(context, "Last page", Toast.LENGTH_SHORT).show()
            else -> {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentPageIndex = next
            }
        }
    }

    // Hardware Volume Up/Down page turning
    LaunchedEffect(settings.volumeButtonsTurnPage, pageCount) {
        if (!settings.volumeButtonsTurnPage) return@LaunchedEffect
        VolumeKeyEventBus.events.collect { delta ->
            goToPage(delta)
        }
    }

    // Keep screen awake and match system bar icon contrast to active PDF theme
    KeepScreenOn()
    SyncSystemBarColors(isDarkTheme = palette.isDark)

    // Track reading session automatically
    TrackReadingSession(
        bookId = book.id,
        currentUnit = currentPageIndex,
        statsDao = app.database.readingStatsDao()
    )

    // Open PdfRenderer once and prepare reusable PDDocument on IO thread
    DisposableEffect(book.filePath) {
        val file = File(book.filePath)
        pdfErrorMessage = null
        if (!file.exists() || !file.canRead()) {
            pdfErrorMessage = "PDF file is missing or unreadable. Use Relink in Library to reconnect it."
            isRendering = false
            onDispose {}
        } else {
            val openResult = runCatching {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try {
                    PdfRenderer(pfd)
                } catch (e: Exception) {
                    runCatching { pfd.close() }
                    throw e
                }
                pfd to renderer
            }
            val pair = openResult.getOrNull()
            if (pair == null) {
                val msg = openResult.exceptionOrNull()?.message.orEmpty()
                pdfErrorMessage = if (msg.contains("password", ignoreCase = true) || msg.contains("security", ignoreCase = true)) {
                    "This PDF is password-protected and cannot be opened."
                } else {
                    "Could not open this PDF file (it may be corrupted or unsupported)."
                }
                isRendering = false
                onDispose {}
            } else {
                val (pfd, renderer) = pair
                pdfDescriptor = pfd
                pdfRenderer = renderer
                pageCount = renderer.pageCount.coerceAtLeast(1)
                if (currentPageIndex >= pageCount) currentPageIndex = 0

                onDispose {
                    synchronized(pdfLock) {
                        pdfRenderer = null
                        runCatching { renderer.close() }
                        runCatching { pfd.close() }
                    }
                    synchronized(pdfBoxLock) {
                        runCatching { pdfBoxDocument?.close() }
                        pdfBoxDocument = null
                    }
                    synchronized(cacheLock) {
                        bitmapCache.clear()
                        wordCache.clear()
                    }
                }
            }
        }
    }

    // Load reusable PDDocument once in background so every page flip skips full PDF re-parsing
    LaunchedEffect(book.filePath, pdfRenderer) {
        if (pdfRenderer == null) return@LaunchedEffect
        val doc = withContext(Dispatchers.IO) {
            runCatching { PDDocument.load(File(book.filePath)) }.getOrNull()
        }
        synchronized(pdfBoxLock) {
            val prev = pdfBoxDocument
            pdfBoxDocument = doc
            if (prev !== doc) runCatching { prev?.close() }
        }
    }

    // Render current page (instant if pre-rendered), extract words, and pre-render next page
    LaunchedEffect(pdfRenderer, currentPageIndex) {
        val renderer = pdfRenderer ?: return@LaunchedEffect
        val targetPage = currentPageIndex
        tts.stop()
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        anchorWordIndex = null
        selectedWordRange = null
        if (isReflowMode) {
            runCatching { reflowListState.scrollToItem(0) }
        }

        val cachedBmp = synchronized(cacheLock) { bitmapCache[targetPage] }
        if (cachedBmp != null) {
            renderedBitmap = cachedBmp
            isRendering = false
        } else {
            isRendering = true
            val bitmap = withContext(Dispatchers.IO) {
                renderPageSync(renderer, targetPage)
            }
            if (bitmap != null) {
                synchronized(cacheLock) { bitmapCache[targetPage] = bitmap }
            }
            if (currentPageIndex == targetPage) {
                renderedBitmap = bitmap
                isRendering = false
            }
        }

        val pct = (((targetPage + 1).toFloat() / pageCount.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
        app.database.bookDao().updateProgress(
            bookId = book.id,
            unit = targetPage,
            scrollFraction = 0f,
            progressPercent = pct
        )

        // Extract text layer asynchronously using the reused PDDocument
        val cachedWords = synchronized(cacheLock) { wordCache[targetPage] }
        if (cachedWords != null) {
            if (currentPageIndex == targetPage) {
                currentPageWords = cachedWords
                isExtractingText = false
            }
        } else {
            if (currentPageIndex == targetPage) isExtractingText = true
            val extracted = withContext(Dispatchers.IO) {
                val doc = synchronized(pdfBoxLock) { pdfBoxDocument }
                if (doc != null) {
                    synchronized(pdfBoxLock) {
                        PdfTextExtractor.extractPageWordsFromDocument(doc, targetPage)
                    }
                } else {
                    PdfTextExtractor.extractPageWords(File(book.filePath), targetPage)
                }
            }
            synchronized(cacheLock) { wordCache[targetPage] = extracted }
            if (currentPageIndex == targetPage) {
                currentPageWords = extracted
                isExtractingText = false
            }
        }

        // Pre-render the next page silently in the background for instant page turns
        val nextPage = targetPage + 1
        if (nextPage < renderer.pageCount) {
            val hasNext = synchronized(cacheLock) { bitmapCache.containsKey(nextPage) }
            if (!hasNext) {
                val nextBmp = withContext(Dispatchers.IO) { renderPageSync(renderer, nextPage) }
                if (nextBmp != null) {
                    synchronized(cacheLock) { bitmapCache[nextPage] = nextBmp }
                }
            }
        }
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
    val pageHighlights = remember(highlights, currentPageIndex) {
        highlights.filter { it.unitIndex == currentPageIndex && it.normalizedBounds.isNotBlank() }
    }
    val pagePlainText = remember(currentPageWords) {
        currentPageWords.joinToString(" ") { it.text }
    }
    val pageParagraphs = remember(currentPageWords) {
        PdfTextExtractor.groupWordsIntoParagraphs(currentPageWords)
    }
    val pageDifficulty = remember(pagePlainText) {
        EnglishHelper.estimateDifficulty(pagePlainText)
    }
    LaunchedEffect(book.id, pageDifficulty, pagePlainText.length) {
        if (pagePlainText.length > 80 && book.difficulty != pageDifficulty) {
            app.database.bookDao().updateDifficulty(book.id, pageDifficulty)
        }
    }
    val pageSentences = remember(pagePlainText) {
        EnglishHelper.splitIntoSentences(pagePlainText)
    }
    val reflowFontFamily = remember(settings.fontFamily) {
        when (settings.fontFamily) {
            ReaderFontFamily.SERIF -> FontFamily.Serif
            ReaderFontFamily.SANS -> FontFamily.SansSerif
            ReaderFontFamily.MONO -> FontFamily.Monospace
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .onSizeChanged { containerSize = it }
            .then(
                if (!isReflowMode && pdfErrorMessage == null) {
                    Modifier
                        .pointerInput(currentPageIndex, pageCount) {
                            var totalDragX = 0f
                            val thresholdPx = 90.dp.toPx()
                            detectHorizontalDragGestures(
                                onDragStart = { totalDragX = 0f },
                                onDragEnd = {
                                    if (scale <= 1.05f && anchorWordIndex == null) {
                                        if (totalDragX <= -thresholdPx) {
                                            goToPage(1)
                                        } else if (totalDragX >= thresholdPx) {
                                            goToPage(-1)
                                        }
                                    }
                                    totalDragX = 0f
                                },
                                onDragCancel = { totalDragX = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    if (scale <= 1.05f && anchorWordIndex == null) {
                                        totalDragX += dragAmount
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = newScale
                                if (newScale > 1.01f) {
                                    val clamped = clampOffset(offsetX + pan.x, offsetY + pan.y, newScale)
                                    offsetX = clamped.x
                                    offsetY = clamped.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            pdfErrorMessage != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Unable to Open PDF",
                        color = palette.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = pdfErrorMessage!!,
                        color = palette.mutedText,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = onBack) {
                        Text("Back to Library")
                    }
                }
            }

            isReflowMode -> {
                LazyColumn(
                    state = reflowListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(currentPageIndex, pageCount) {
                            var totalDragX = 0f
                            val thresholdPx = 110.dp.toPx()
                            detectHorizontalDragGestures(
                                onDragStart = { totalDragX = 0f },
                                onDragEnd = {
                                    if (totalDragX <= -thresholdPx) goToPage(1)
                                    else if (totalDragX >= thresholdPx) goToPage(-1)
                                    totalDragX = 0f
                                },
                                onDragCancel = { totalDragX = 0f },
                                onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showChrome = !showChrome },
                    contentPadding = PaddingValues(
                        start = settings.horizontalPaddingDp.dp,
                        end = settings.horizontalPaddingDp.dp,
                        top = 86.dp,
                        bottom = 120.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy((settings.fontSizeSp * 0.65f).dp)
                ) {
                    item(key = "pdf_reflow_header") {
                        Column(modifier = Modifier.padding(bottom = 8.dp)) {
                            Text(
                                text = "PAGE ${currentPageIndex + 1} OF $pageCount  •  TEXT MODE",
                                color = palette.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = palette.divider)
                        }
                    }

                    if (isExtractingText && pageParagraphs.isEmpty()) {
                        item(key = "pdf_reflow_loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = palette.accent)
                            }
                        }
                    } else if (pageParagraphs.isEmpty()) {
                        item(key = "pdf_reflow_empty") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No text layer found on this page",
                                    color = palette.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "This page looks scanned or image-only. Switch back to PDF View to read the original page.",
                                    color = palette.mutedText,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Button(onClick = { isReflowMode = false }) {
                                    Text("Switch to PDF View")
                                }
                            }
                        }
                    } else {
                        val selectionTint = palette.accent.copy(alpha = if (palette.isDark) 0.42f else 0.28f)
                        itemsIndexed(pageParagraphs, key = { idx, _ -> "${currentPageIndex}_p_$idx" }) { _, paragraph ->
                            WordSelectableText(
                                text = paragraph,
                                color = palette.text,
                                selectionColor = selectionTint,
                                fontFamily = reflowFontFamily,
                                fontSize = settings.fontSizeSp.sp,
                                lineHeight = (settings.fontSizeSp * settings.lineSpacingMultiplier).sp,
                                bionicEnabled = settings.bionicReadingEnabled,
                                savedWords = if (settings.savedWordsUnderlineEnabled) savedWordsSet else emptySet(),
                                savedUnderlineColor = palette.accent,
                                modifier = Modifier.fillMaxWidth(),
                                onTap = { showChrome = !showChrome },
                                onSelectionComplete = { selected ->
                                    val cleaned = PdfTextExtractor.cleanLookupWord(selected)
                                    if (cleaned.isNotBlank()) {
                                        lookupWord = cleaned
                                        lookupText = selected.trim()
                                        lookupBoundsSerialized = ""
                                    }
                                }
                            )
                        }
                    }
                }
            }

            else -> {
                val bmp = renderedBitmap
                if (bmp != null) {
                    val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspect)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            }
                            .pointerInput(currentPageIndex, pageCount) {
                                detectTapGestures(
                                    onTap = { tapOffset ->
                                        if (scale <= 1.05f && size.width > 0) {
                                            val fracX = tapOffset.x / size.width
                                            when {
                                                fracX < 0.18f -> goToPage(-1)
                                                fracX > 0.82f -> goToPage(1)
                                                else -> showChrome = !showChrome
                                            }
                                        } else {
                                            showChrome = !showChrome
                                        }
                                    },
                                    onDoubleTap = {
                                        if (scale > 1.2f) {
                                            scale = 1f
                                            offsetX = 0f
                                            offsetY = 0f
                                        } else {
                                            scale = 2.2f
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    }
                                )
                            }
                            .pointerInput(currentPageWords) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        if (currentPageWords.isEmpty()) return@detectDragGesturesAfterLongPress
                                        val normX = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val normY = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val idx = findNearestWordIndex(currentPageWords, normX, normY)
                                        if (idx != null) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            anchorWordIndex = idx
                                            selectedWordRange = idx..idx
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        val anchor = anchorWordIndex ?: return@detectDragGesturesAfterLongPress
                                        change.consume()
                                        val normX = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val normY = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val targetIdx = findNearestWordIndex(currentPageWords, normX, normY)
                                        if (targetIdx != null) {
                                            val s = minOf(anchor, targetIdx)
                                            val e = maxOf(anchor, targetIdx)
                                            selectedWordRange = s..e
                                        }
                                    },
                                    onDragEnd = {
                                        val range = selectedWordRange
                                        anchorWordIndex = null
                                        selectedWordRange = null
                                        if (range != null && currentPageWords.isNotEmpty()) {
                                            val pickedWords = currentPageWords.subList(
                                                range.first.coerceIn(0, currentPageWords.lastIndex),
                                                (range.last + 1).coerceIn(0, currentPageWords.size)
                                            )
                                            val text = pickedWords.joinToString(" ") { it.text }.trim()
                                            if (text.isNotBlank()) {
                                                val cleaned = PdfTextExtractor.cleanLookupWord(text).ifBlank { text }
                                                lookupWord = cleaned
                                                lookupText = text
                                                lookupBoundsSerialized = PdfTextExtractor.serializeRects(
                                                    pickedWords.map { it.rect }
                                                )
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        anchorWordIndex = null
                                        selectedWordRange = null
                                    }
                                )
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Page ${currentPageIndex + 1}",
                            contentScale = ContentScale.FillBounds,
                            colorFilter = pdfColorFilter,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Saved persistent highlights + live drag selection overlay
                        val liveTint = palette.accent.copy(alpha = 0.35f)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            pageHighlights.forEach { hl ->
                                val color = HighlightColors.parseColor(hl.colorHex, alpha = if (palette.isDark) 0.32f else 0.42f)
                                PdfTextExtractor.deserializeRects(hl.normalizedBounds).forEach { r ->
                                    drawRect(
                                        color = color,
                                        topLeft = Offset(r.left * size.width, r.top * size.height),
                                        size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                                    )
                                }
                            }

                            val range = selectedWordRange
                            if (range != null && currentPageWords.isNotEmpty()) {
                                for (i in range.first.coerceIn(0, currentPageWords.lastIndex)..range.last.coerceIn(0, currentPageWords.lastIndex)) {
                                    val r = currentPageWords[i].rect
                                    drawRect(
                                        color = liveTint,
                                        topLeft = Offset(r.left * size.width, r.top * size.height),
                                        size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                                    )
                                }
                            }
                        }
                    }
                }

                if (isRendering) {
                    CircularProgressIndicator(
                        color = palette.accent,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        // Left-Edge Vertical Brightness Swipe Strip
        LeftEdgeBrightnessStrip(modifier = Modifier.fillMaxSize())

        // Reading Ruler focus band
        if (settings.readingRulerEnabled && pdfErrorMessage == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .align(Alignment.Center)
                    .background(palette.accent.copy(alpha = if (palette.isDark) 0.12f else 0.09f))
            ) {
                HorizontalDivider(
                    color = palette.accent.copy(alpha = 0.28f),
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                HorizontalDivider(
                    color = palette.accent.copy(alpha = 0.28f),
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        // Subtle floating page pill when reading chrome is hidden
        if (!showChrome && !showReadAloudBar && pdfErrorMessage == null) {
            val pct = (((currentPageIndex + 1).toFloat() / pageCount.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
            Surface(
                color = palette.surface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 14.dp, bottom = 10.dp)
                    .clickable { showChrome = true }
            ) {
                Text(
                    text = "${currentPageIndex + 1} / $pageCount · $pct%",
                    color = palette.mutedText,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // Top Floating Reader Toolbar
        AnimatedVisibility(
            visible = showChrome && pdfErrorMessage == null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = palette.surface,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.text)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 2.dp)) {
                        Text(
                            text = book.title,
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val textHint = if (currentPageWords.isNotEmpty()) pageDifficulty else "Page view"
                        Text(
                            text = "Page ${currentPageIndex + 1}/$pageCount • $textHint",
                            color = palette.mutedText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // 1-tap PDF <-> Text Reflow Mode toggle
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isReflowMode) palette.accent.copy(alpha = 0.22f) else palette.divider.copy(alpha = 0.35f),
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .clickable {
                                isReflowMode = !isReflowMode
                                Toast.makeText(
                                    context,
                                    if (isReflowMode) "Text Reflow mode ON (Bionic & Font controls)" else "Original PDF Page view",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                    ) {
                        Text(
                            text = if (isReflowMode) "Text" else "PDF",
                            color = if (isReflowMode) palette.accent else palette.text,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    IconButton(onClick = { showKeywordsSheet = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.School, contentDescription = "Page Key Words", tint = palette.text, modifier = Modifier.size(19.dp))
                    }
                    IconButton(
                        onClick = {
                            if (pageSentences.isEmpty()) {
                                Toast.makeText(context, "No selectable text on this page", Toast.LENGTH_SHORT).show()
                            } else {
                                showReadAloudBar = !showReadAloudBar
                                if (showReadAloudBar && !tts.isPlaying) {
                                    tts.startReadAloud(pageSentences, rate = settings.ttsRate)
                                } else if (!showReadAloudBar) {
                                    tts.pause()
                                }
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Read Aloud",
                            tint = if (showReadAloudBar || tts.isPlaying) palette.accent else palette.text,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            lookupWord = ""
                            lookupBoundsSerialized = ""
                            lookupText = ""
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Dictionary & Translate", tint = palette.text, modifier = Modifier.size(19.dp))
                    }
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
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Toggle Bookmark",
                            tint = if (isCurrentBookmarked) palette.accent else palette.text,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(onClick = { showAnnotationsSheet = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Bookmarks, contentDescription = "Bookmarks & Highlights", tint = palette.text, modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { showSettingsSheet = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.FormatSize, contentDescription = "Theme & Reading", tint = palette.text, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        // Bottom stack: Read Aloud bar sits cleanly above page navigation toolbar
        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = showReadAloudBar && pdfErrorMessage == null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .then(if (!showChrome) Modifier.navigationBarsPadding() else Modifier)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = tts.currentSentenceText.ifBlank { "Tap Play to read this PDF page aloud" },
                            color = palette.text,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { tts.prevSentence() }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous sentence", tint = palette.text)
                                }
                                IconButton(onClick = { tts.togglePlayPause(pageSentences) }, modifier = Modifier.size(36.dp)) {
                                    Icon(
                                        imageVector = if (tts.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = palette.accent
                                    )
                                }
                                IconButton(onClick = { tts.nextSentence() }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "Next sentence", tint = palette.text)
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (tts.shadowingMode) palette.accent.copy(alpha = 0.22f) else palette.divider.copy(alpha = 0.4f),
                                    modifier = Modifier.clickable {
                                        tts.shadowingMode = !tts.shadowingMode
                                        Toast.makeText(
                                            context,
                                            if (tts.shadowingMode) "Shadowing ON: 2.5s pause" else "Shadowing OFF",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                ) {
                                    Text(
                                        text = if (tts.shadowingMode) "Shadow ON" else "Shadow",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (tts.shadowingMode) palette.accent else palette.text,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.divider.copy(alpha = 0.4f),
                                    modifier = Modifier.clickable {
                                        val nextRate = when {
                                            tts.speechRate < 0.8f -> 0.9f
                                            tts.speechRate < 1.0f -> 1.1f
                                            else -> 0.7f
                                        }
                                        tts.updateRate(nextRate)
                                        scope.launch { app.preferences.setTtsRate(nextRate) }
                                    }
                                ) {
                                    Text(
                                        text = "${"%.1f".format(tts.speechRate)}×",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.text,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        tts.stop()
                                        showReadAloudBar = false
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.mutedText, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Floating Page Navigation Toolbar with live scrub preview
            AnimatedVisibility(
                visible = showChrome && pdfErrorMessage == null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                var sliderPagePreview by remember(currentPageIndex) { mutableStateOf<Int?>(null) }
                val displayedPageIndex = sliderPagePreview ?: currentPageIndex
                val displayedPct = (((displayedPageIndex + 1).toFloat() / pageCount.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
                Surface(
                    color = palette.surface,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Page ${displayedPageIndex + 1} / $pageCount",
                                color = palette.mutedText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (pagePlainText.length > 40) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.accent.copy(alpha = 0.16f),
                                        modifier = Modifier.clickable { showRecapSheet = true }
                                    ) {
                                        Text(
                                            text = "Recap & Quiz",
                                            color = palette.accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "$displayedPct%",
                                    color = palette.mutedText,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { goToPage(-1) },
                                enabled = currentPageIndex > 0,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous page", tint = palette.text)
                            }
                            if (pageCount > 1) {
                                Slider(
                                    value = displayedPageIndex.toFloat(),
                                    onValueChange = {
                                        sliderPagePreview = it.toInt().coerceIn(0, pageCount - 1)
                                    },
                                    onValueChangeFinished = {
                                        val target = sliderPagePreview
                                        sliderPagePreview = null
                                        if (target != null && target != currentPageIndex) {
                                            currentPageIndex = target
                                        }
                                    },
                                    valueRange = 0f..(pageCount - 1).toFloat(),
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            IconButton(
                                onClick = { goToPage(1) },
                                enabled = currentPageIndex < pageCount - 1,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next page", tint = palette.text)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        ReaderSettingsSheet(
            settings = settings,
            showTypographyControls = isReflowMode,
            onDismiss = { showSettingsSheet = false },
            onThemeChange = { scope.launch { app.preferences.setThemeMode(it) } },
            onFontSizeChange = { scope.launch { app.preferences.setFontSize(it) } },
            onFontFamilyChange = { scope.launch { app.preferences.setFontFamily(it) } },
            onLineSpacingChange = { scope.launch { app.preferences.setLineSpacing(it) } },
            onMarginChange = { scope.launch { app.preferences.setHorizontalPadding(it) } },
            onBionicReadingChange = { scope.launch { app.preferences.setBionicReading(it) } },
            onSavedWordsUnderlineChange = { scope.launch { app.preferences.setSavedWordsUnderline(it) } },
            onReadingRulerChange = { scope.launch { app.preferences.setReadingRuler(it) } },
            onVolumeTurnPageChange = { scope.launch { app.preferences.setVolumeButtonsTurnPage(it) } },
            onLearnerLevelChange = { scope.launch { app.preferences.setLearnerLevel(it) } }
        )
    }

    if (showKeywordsSheet) {
        val kwText = pagePlainText
        val levelName = settings.learnerLevel.name
        var pdfOnlineKeywords by remember(currentPageIndex, levelName, enrichedDictMap) {
            mutableStateOf<List<DictionaryResult>>(
                if (enrichedDictMap.isEmpty()) emptyList()
                else EnglishHelper.extractPreReadKeywords(kwText, enrichedDictMap, 10)
            )
        }
        LaunchedEffect(kwText, levelName) {
            if (kwText.length >= 20) {
                val fetched = app.dictionaryRepository.buildOnlinePreReadKeywords(kwText, levelName, limit = 10)
                if (fetched.isNotEmpty()) pdfOnlineKeywords = fetched
            }
        }
        PreReadKeywordsSheet(
            chapterTitle = "Page ${currentPageIndex + 1}",
            difficulty = EnglishHelper.estimateDifficulty(kwText),
            keywords = pdfOnlineKeywords,
            onPronounce = { word -> tts.speakWord(word, slow = false) },
            onSaveWord = { result ->
                scope.launch {
                    app.database.vocabDao().upsertEnriched(
                        word = result.word,
                        phonetic = result.phonetic,
                        partOfSpeech = result.partOfSpeech,
                        definition = result.definition,
                        hindiMeaning = result.hindiMeaning,
                        sourceBookTitle = book.title,
                        contextSentence = result.example
                    )
                }
            },
            onDismiss = { showKeywordsSheet = false }
        )
    }

    if (showRecapSheet) {
        val recapData = remember(pagePlainText, enrichedDictMap) {
            ChapterRecapHelper.buildRecap(pagePlainText, enrichedDictMap)
        }
        ChapterRecapSheet(
            chapterTitle = "Page ${currentPageIndex + 1}",
            recap = recapData,
            onDismiss = { showRecapSheet = false }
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

    lookupText?.let { text ->
        val pdfContextSentence = remember(pagePlainText, lookupWord, text) {
            EnglishHelper.extractContainingSentence(pagePlainText, lookupWord.ifBlank { text })
        }
        WordActionSheet(
            initialText = text,
            initialWord = lookupWord,
            contextSentence = pdfContextSentence,
            dictionaryRepository = app.dictionaryRepository,
            targetLanguageCode = settings.targetLanguageCode,
            targetLanguageName = settings.targetLanguageName,
            savedExternalDicts = settings.externalDictionaries,
            defaultExternalDictId = settings.defaultExternalDictId,
            showHighlightTab = text.isNotBlank() && lookupBoundsSerialized.isNotBlank(),
            onLanguageSelected = { code, name ->
                scope.launch { app.preferences.setTargetLanguage(code, name) }
            },
            onSaveVocabulary = { result ->
                scope.launch {
                    app.database.vocabDao().upsertEnriched(
                        word = result.word,
                        phonetic = result.phonetic,
                        partOfSpeech = result.partOfSpeech,
                        definition = result.definition,
                        hindiMeaning = result.hindiMeaning,
                        sourceBookTitle = book.title,
                        contextSentence = pdfContextSentence.ifBlank { result.example }.ifBlank { text }
                    )
                }
            },
            onSaveHighlight = { selectedText, colorHex, note ->
                scope.launch {
                    app.database.annotationDao().insertHighlight(
                        HighlightEntity(
                            bookId = book.id,
                            unitIndex = currentPageIndex,
                            blockIndex = 0,
                            selectedText = selectedText,
                            colorHex = colorHex,
                            note = note,
                            normalizedBounds = lookupBoundsSerialized
                        )
                    )
                    Toast.makeText(context, "PDF highlight saved", Toast.LENGTH_SHORT).show()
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
            onDismiss = {
                lookupText = null
                lookupWord = ""
                lookupBoundsSerialized = ""
            }
        )
    }
}

private fun findNearestWordIndex(words: List<PdfWordBox>, normX: Float, normY: Float): Int? {
    if (words.isEmpty()) return null
    words.forEach { w ->
        val r = w.rect
        if (normX in (r.left - 0.008f)..(r.right + 0.008f) && normY in (r.top - 0.006f)..(r.bottom + 0.006f)) {
            return w.index
        }
    }
    var bestIdx: Int? = null
    var bestDist = 0.12f
    words.forEach { w ->
        val cx = (w.rect.left + w.rect.right) / 2f
        val cy = (w.rect.top + w.rect.bottom) / 2f
        val dist = hypot(normX - cx, normY - cy)
        if (dist < bestDist) {
            bestDist = dist
            bestIdx = w.index
        }
    }
    return bestIdx
}

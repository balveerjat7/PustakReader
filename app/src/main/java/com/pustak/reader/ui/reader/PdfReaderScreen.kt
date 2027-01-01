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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.PustakApplication
import com.pustak.reader.data.book.NormalizedRect
import com.pustak.reader.data.book.PdfTextExtractor
import com.pustak.reader.data.book.PdfWordBox
import com.pustak.reader.data.dictionary.DictionaryResult
import com.pustak.reader.data.learning.ChapterRecapHelper
import com.pustak.reader.data.learning.EnglishHelper
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.local.BookmarkEntity
import com.pustak.reader.data.local.HighlightEntity
import com.pustak.reader.data.local.VocabEntryEntity
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.data.prefs.ReaderThemeMode
import com.pustak.reader.ui.stats.TrackReadingSession
import com.pustak.reader.ui.theme.HighlightColors
import com.pustak.reader.ui.theme.toPalette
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

    var pdfDescriptor by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember { mutableIntStateOf(book.totalUnits.coerceAtLeast(1)) }
    var currentPageIndex by remember { mutableIntStateOf(book.currentUnit.coerceAtLeast(0)) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }

    // Cache PdfBox word coordinates per page for instant hold-and-drag selection
    val wordCache = remember(book.filePath) { mutableStateMapOf<Int, List<PdfWordBox>>() }
    var currentPageWords by remember { mutableStateOf<List<PdfWordBox>>(emptyList()) }
    var anchorWordIndex by remember { mutableStateOf<Int?>(null) }
    var selectedWordRange by remember { mutableStateOf<IntRange?>(null) }

    // Pending lookup payload from drag selection
    var lookupText by remember { mutableStateOf<String?>(null) }
    var lookupWord by remember { mutableStateOf("") }
    var lookupBoundsSerialized by remember { mutableStateOf("") }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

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

    // Hardware Volume Up/Down page turning
    LaunchedEffect(settings.volumeButtonsTurnPage, pageCount) {
        if (!settings.volumeButtonsTurnPage) return@LaunchedEffect
        VolumeKeyEventBus.events.collect { delta ->
            val next = currentPageIndex + delta
            when {
                next < 0 -> Toast.makeText(context, "First page", Toast.LENGTH_SHORT).show()
                next >= pageCount -> Toast.makeText(context, "Last page", Toast.LENGTH_SHORT).show()
                else -> currentPageIndex = next
            }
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
            synchronized(pdfLock) {
                pdfRenderer = null
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }
    }

    // Render current page, save progress, and extract text-layer words via PdfBox
    LaunchedEffect(pdfRenderer, currentPageIndex) {
        val renderer = pdfRenderer ?: return@LaunchedEffect
        val targetPage = currentPageIndex
        tts.stop()
        isRendering = true
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        anchorWordIndex = null
        selectedWordRange = null

        val bitmap = withContext(Dispatchers.IO) {
            synchronized(pdfLock) {
                if (pdfRenderer !== renderer) return@withContext null
                runCatching {
                    renderer.openPage(targetPage).use { page ->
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
        }
        if (currentPageIndex == targetPage) {
            renderedBitmap = bitmap
            isRendering = false
        }

        val pct = (((targetPage + 1).toFloat() / pageCount.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
        app.database.bookDao().updateProgress(
            bookId = book.id,
            unit = targetPage,
            scrollFraction = 0f,
            progressPercent = pct
        )

        // Extract text layer asynchronously (non-blocking, guarded against fast page flips)
        val cached = wordCache[targetPage]
        if (cached != null) {
            if (currentPageIndex == targetPage) currentPageWords = cached
        } else {
            val extracted = PdfTextExtractor.extractPageWords(File(book.filePath), targetPage)
            wordCache[targetPage] = extracted
            if (currentPageIndex == targetPage) currentPageWords = extracted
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .pointerInput(currentPageIndex, pageCount) {
                var totalDragX = 0f
                val thresholdPx = 90.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { totalDragX = 0f },
                    onDragEnd = {
                        if (scale <= 1.05f && anchorWordIndex == null) {
                            if (totalDragX <= -thresholdPx) {
                                if (currentPageIndex < pageCount - 1) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentPageIndex++
                                } else {
                                    Toast.makeText(context, "Last page", Toast.LENGTH_SHORT).show()
                                }
                            } else if (totalDragX >= thresholdPx) {
                                if (currentPageIndex > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentPageIndex--
                                } else {
                                    Toast.makeText(context, "First page", Toast.LENGTH_SHORT).show()
                                }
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
                    if (newScale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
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
                    .pointerInput(currentPageWords) {
                        detectTapGestures(
                            onTap = { showChrome = !showChrome }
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
                                        lookupWord = text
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
                    // Persistent saved highlights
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

                    // Active drag selection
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

        val pagePlainText = remember(currentPageWords) {
            currentPageWords.joinToString(" ") { it.text }
        }
        val pageDifficulty = remember(pagePlainText) {
            EnglishHelper.estimateDifficulty(pagePlainText)
        }
        LaunchedEffect(book.id, pageDifficulty, pagePlainText.length) {
            if (pagePlainText.length > 80 && book.difficulty != pageDifficulty) {
                app.database.bookDao().updateDifficulty(book.id, pageDifficulty)
            }
        }
        val pageKeywords = remember(pagePlainText, offlineDictMap) {
            if (offlineDictMap.isEmpty()) emptyList()
            else EnglishHelper.extractPreReadKeywords(pagePlainText, offlineDictMap, limit = 10)
        }
        val pageSentences = remember(pagePlainText) {
            EnglishHelper.splitIntoSentences(pagePlainText)
        }
        // Left-Edge Vertical Brightness Swipe Strip
        LeftEdgeBrightnessStrip(modifier = Modifier.fillMaxSize())

        // Reading Ruler focus band
        if (settings.readingRulerEnabled) {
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

        // Top Floating Reader Toolbar
        AnimatedVisibility(
            visible = showChrome,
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
                    IconButton(onClick = { showKeywordsSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.School, contentDescription = "Page Key Words", tint = palette.text, modifier = Modifier.size(20.dp))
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
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Read Aloud",
                            tint = if (showReadAloudBar || tts.isPlaying) palette.accent else palette.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            lookupWord = ""
                            lookupBoundsSerialized = ""
                            lookupText = ""
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Dictionary & Translate", tint = palette.text, modifier = Modifier.size(20.dp))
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
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Toggle Bookmark",
                            tint = if (isCurrentBookmarked) palette.accent else palette.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = { showAnnotationsSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Bookmarks, contentDescription = "Bookmarks & Highlights", tint = palette.text, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { showSettingsSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.FormatSize, contentDescription = "Theme & Reading", tint = palette.text, modifier = Modifier.size(20.dp))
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
                visible = showReadAloudBar,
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

            // Bottom Floating Page Navigation Toolbar
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                var sliderPagePreview by remember(currentPageIndex) { mutableStateOf<Int?>(null) }
                val displayedPageIndex = sliderPagePreview ?: currentPageIndex
                Surface(
                    color = palette.surface,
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
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text("Page 1 / 1", color = palette.mutedText, fontSize = 12.sp)
                            }
                        }
                        if (pagePlainText.length > 40) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = palette.accent.copy(alpha = 0.16f),
                                modifier = Modifier.clickable { showRecapSheet = true }
                            ) {
                                Text(
                                    text = "Recap",
                                    color = palette.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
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
            onMarginChange = {},
            onReadingRulerChange = { scope.launch { app.preferences.setReadingRuler(it) } },
            onVolumeTurnPageChange = { scope.launch { app.preferences.setVolumeButtonsTurnPage(it) } },
            onLearnerLevelChange = { scope.launch { app.preferences.setLearnerLevel(it) } }
        )
    }

    if (showKeywordsSheet) {
        val kwText = currentPageWords.joinToString(" ") { it.text }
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
                    val existing = app.database.vocabDao().findByWord(result.word)
                    if (existing != null) {
                        app.database.vocabDao().incrementLookupCount(result.word)
                    } else {
                        app.database.vocabDao().insert(
                            VocabEntryEntity(
                                word = result.word,
                                phonetic = result.phonetic,
                                partOfSpeech = result.partOfSpeech,
                                definition = result.definition,
                                hindiMeaning = result.hindiMeaning,
                                sourceBookTitle = book.title,
                                contextSentence = result.example
                            )
                        )
                    }
                }
            },
            onDismiss = { showKeywordsSheet = false }
        )
    }

    if (showRecapSheet) {
        val recapText = remember(currentPageWords) { currentPageWords.joinToString(" ") { it.text } }
        val recapData = remember(recapText, enrichedDictMap) {
            ChapterRecapHelper.buildRecap(recapText, enrichedDictMap)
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
        val pdfContextSentence = remember(currentPageWords, lookupWord, text) {
            val fullPageText = currentPageWords.joinToString(" ") { it.text }
            EnglishHelper.extractContainingSentence(fullPageText, lookupWord.ifBlank { text })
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
            showHighlightTab = text.isNotBlank(),
            onLanguageSelected = { code, name ->
                scope.launch { app.preferences.setTargetLanguage(code, name) }
            },
            onSaveVocabulary = { result ->
                scope.launch {
                    val existing = app.database.vocabDao().findByWord(result.word)
                    if (existing != null) {
                        app.database.vocabDao().incrementLookupCount(result.word)
                    } else {
                        app.database.vocabDao().insert(
                            VocabEntryEntity(
                                word = result.word,
                                phonetic = result.phonetic,
                                partOfSpeech = result.partOfSpeech,
                                definition = result.definition,
                                hindiMeaning = result.hindiMeaning,
                                sourceBookTitle = book.title,
                                contextSentence = pdfContextSentence.ifBlank { text }.take(220)
                            )
                        )
                    }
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
    // First try exact hit inside word rect
    words.forEach { w ->
        val r = w.rect
        if (normX in (r.left - 0.008f)..(r.right + 0.008f) && normY in (r.top - 0.006f)..(r.bottom + 0.006f)) {
            return w.index
        }
    }
    // Otherwise nearest word center within reasonable touch distance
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

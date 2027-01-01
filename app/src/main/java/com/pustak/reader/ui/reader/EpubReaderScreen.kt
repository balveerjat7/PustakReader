package com.pustak.reader.ui.reader

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.PustakApplication
import com.pustak.reader.data.book.BlockType
import com.pustak.reader.data.book.ContentBlock
import com.pustak.reader.data.book.EpubBookMetadata
import com.pustak.reader.data.book.EpubParser
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.local.BookmarkEntity
import com.pustak.reader.data.local.HighlightEntity
import com.pustak.reader.data.local.VocabEntryEntity
import com.pustak.reader.data.prefs.ReaderFontFamily
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.ui.stats.TrackReadingSession
import com.pustak.reader.ui.theme.HighlightColors
import com.pustak.reader.ui.theme.toPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun EpubReaderScreen(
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

    var metadata by remember { mutableStateOf<EpubBookMetadata?>(null) }
    var currentChapterIndex by remember { mutableIntStateOf(book.currentUnit.coerceAtLeast(0)) }
    var chapterBlocks by remember { mutableStateOf<List<ContentBlock>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    var showChrome by remember { mutableStateOf(true) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showAnnotationsSheet by remember { mutableStateOf(false) }
    var actionTargetText by remember { mutableStateOf<String?>(null) }
    var actionTargetWord by remember { mutableStateOf("") }
    var actionTargetBlockIndex by remember { mutableIntStateOf(0) }
    var webSelectionText by remember { mutableStateOf("") }

    // Keep screen awake and match system bar icon contrast to the active reading theme
    KeepScreenOn()
    SyncSystemBarColors(isDarkTheme = palette.isDark)

    // Automatically track EPUB reading sessions & chapters finished
    TrackReadingSession(
        bookId = book.id,
        currentUnit = currentChapterIndex,
        statsDao = app.database.readingStatsDao()
    )

    val listState = rememberLazyListState()

    val fontFamily = when (settings.fontFamily) {
        ReaderFontFamily.SERIF -> FontFamily.Serif
        ReaderFontFamily.SANS -> FontFamily.SansSerif
        ReaderFontFamily.MONO -> FontFamily.Monospace
    }

    // Load EPUB metadata once
    LaunchedEffect(book.filePath) {
        isLoading = true
        val parsed = withContext(Dispatchers.IO) {
            runCatching { EpubParser.parseMetadata(File(book.filePath)) }.getOrNull()
        }
        metadata = parsed
        if (parsed != null && currentChapterIndex >= parsed.chapters.size) {
            currentChapterIndex = 0
        }
        isLoading = false
    }

    // Load chapter content & persist reading progress whenever chapter changes
    LaunchedEffect(metadata, currentChapterIndex) {
        val meta = metadata ?: return@LaunchedEffect
        val chapter = meta.chapters.getOrNull(currentChapterIndex) ?: return@LaunchedEffect
        val blocks = withContext(Dispatchers.IO) {
            EpubParser.loadChapterBlocks(File(book.filePath), chapter.href)
        }
        chapterBlocks = blocks
        listState.scrollToItem(0)

        val total = meta.chapters.size.coerceAtLeast(1)
        val pct = (((currentChapterIndex + 1).toFloat() / total) * 100f).toInt().coerceIn(0, 100)
        app.database.bookDao().updateProgress(
            bookId = book.id,
            unit = currentChapterIndex,
            scrollFraction = 0f,
            progressPercent = pct
        )
    }

    val currentChapterTitle = metadata?.chapters?.getOrNull(currentChapterIndex)?.title ?: book.title
    val totalChapters = metadata?.chapters?.size ?: book.totalUnits.coerceAtLeast(1)
    val isCurrentBookmarked = bookmarks.any { it.unitIndex == currentChapterIndex }
    val currentHighlightsMap = remember(highlights, currentChapterIndex) {
        highlights.filter { it.unitIndex == currentChapterIndex }.associateBy { it.blockIndex }
    }

    val haptic = LocalHapticFeedback.current
    fun swipeChapter(delta: Int) {
        val nextIndex = currentChapterIndex + delta
        when {
            nextIndex < 0 -> Toast.makeText(context, "First chapter", Toast.LENGTH_SHORT).show()
            nextIndex >= totalChapters -> Toast.makeText(context, "Last chapter", Toast.LENGTH_SHORT).show()
            else -> {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentChapterIndex = nextIndex
                Toast.makeText(context, "Chapter ${nextIndex + 1} / $totalChapters", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent)
            }
        } else if (settings.useWebViewEpubRenderer && metadata != null) {
            val meta = metadata!!
            val currentChapterRef = meta.chapters.getOrNull(currentChapterIndex)
            if (currentChapterRef != null) {
                EpubWebView(
                    epubFile = File(book.filePath),
                    chapterHref = currentChapterRef.href,
                    chapters = meta.chapters,
                    settings = settings,
                    initialScrollFraction = if (currentChapterIndex == book.currentUnit) book.currentScrollFraction else 0f,
                    onScrollProgressChanged = { frac ->
                        scope.launch {
                            val pct = (((currentChapterIndex + frac) / totalChapters.coerceAtLeast(1)) * 100f)
                                .toInt().coerceIn(0, 100)
                            app.database.bookDao().updateProgress(
                                bookId = book.id,
                                unit = currentChapterIndex,
                                scrollFraction = frac,
                                progressPercent = pct
                            )
                        }
                    },
                    onTap = { showChrome = !showChrome },
                    onSelectionChanged = { webSelectionText = it },
                    onNavigateChapter = { idx ->
                        currentChapterIndex = idx.coerceIn(0, meta.chapters.lastIndex)
                    },
                    onSwipeChapter = { delta -> swipeChapter(delta) }
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentChapterIndex, totalChapters) {
                        var totalDragX = 0f
                        val thresholdPx = 110.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { totalDragX = 0f },
                            onDragEnd = {
                                if (totalDragX <= -thresholdPx) {
                                    swipeChapter(1)
                                } else if (totalDragX >= thresholdPx) {
                                    swipeChapter(-1)
                                }
                                totalDragX = 0f
                            },
                            onDragCancel = { totalDragX = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                totalDragX += dragAmount
                            }
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showChrome = !showChrome },
                contentPadding = PaddingValues(
                    start = settings.horizontalPaddingDp.dp,
                    end = settings.horizontalPaddingDp.dp,
                    top = 84.dp,
                    bottom = 110.dp
                ),
                verticalArrangement = Arrangement.spacedBy((settings.fontSizeSp * 0.65f).dp)
            ) {
                item(key = "chapter_header") {
                    Column(modifier = Modifier.padding(bottom = 10.dp)) {
                        Text(
                            text = "CHAPTER ${currentChapterIndex + 1} OF $totalChapters",
                            color = palette.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = currentChapterTitle,
                            color = palette.text,
                            fontFamily = fontFamily,
                            fontSize = (settings.fontSizeSp + 4f).sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = ((settings.fontSizeSp + 4f) * 1.25f).sp
                        )
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = palette.divider)
                    }
                }

                items(chapterBlocks, key = { "${currentChapterIndex}_${it.index}" }) { block ->
                    val highlight = currentHighlightsMap[block.index]
                    val bgModifier = if (highlight != null) {
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(HighlightColors.parseColor(highlight.colorHex, alpha = if (palette.isDark) 0.30f else 0.42f))
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    } else Modifier

                    val selectionTint = palette.accent.copy(alpha = if (palette.isDark) 0.42f else 0.28f)
                    val onSelectionComplete: (String) -> Unit = { selected ->
                        actionTargetBlockIndex = block.index
                        actionTargetWord = selected
                        actionTargetText = selected.ifBlank { block.text }
                    }
                    val onParagraphTap: () -> Unit = {
                        showChrome = !showChrome
                    }

                    val baseModifier = Modifier
                        .fillMaxWidth()
                        .then(bgModifier)

                    when (block.type) {
                        BlockType.HEADING_1 -> WordSelectableText(
                            text = block.text,
                            color = palette.text,
                            selectionColor = selectionTint,
                            fontFamily = fontFamily,
                            fontSize = (settings.fontSizeSp + 5f).sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = ((settings.fontSizeSp + 5f) * 1.3f).sp,
                            modifier = baseModifier.padding(top = 8.dp),
                            onTap = onParagraphTap,
                            onSelectionComplete = onSelectionComplete
                        )
                        BlockType.HEADING_2, BlockType.HEADING_3 -> WordSelectableText(
                            text = block.text,
                            color = palette.text,
                            selectionColor = selectionTint,
                            fontFamily = fontFamily,
                            fontSize = (settings.fontSizeSp + 2f).sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = ((settings.fontSizeSp + 2f) * 1.35f).sp,
                            modifier = baseModifier.padding(top = 6.dp),
                            onTap = onParagraphTap,
                            onSelectionComplete = onSelectionComplete
                        )
                        BlockType.QUOTE -> {
                            val accentColor = palette.accent
                            WordSelectableText(
                                text = block.text,
                                color = palette.mutedText,
                                selectionColor = selectionTint,
                                fontFamily = fontFamily,
                                fontStyle = FontStyle.Italic,
                                fontSize = settings.fontSizeSp.sp,
                                lineHeight = (settings.fontSizeSp * settings.lineSpacingMultiplier).sp,
                                modifier = baseModifier
                                    .drawBehind {
                                        drawLine(
                                            color = accentColor,
                                            start = Offset(0f, 0f),
                                            end = Offset(0f, size.height),
                                            strokeWidth = 6f
                                        )
                                    }
                                    .padding(start = 14.dp, top = 2.dp, bottom = 2.dp),
                                onTap = onParagraphTap,
                                onSelectionComplete = onSelectionComplete
                            )
                        }
                        BlockType.LIST_ITEM -> WordSelectableText(
                            text = "•  ${block.text}",
                            color = palette.text,
                            selectionColor = selectionTint,
                            fontFamily = fontFamily,
                            fontSize = settings.fontSizeSp.sp,
                            lineHeight = (settings.fontSizeSp * settings.lineSpacingMultiplier).sp,
                            modifier = baseModifier.padding(start = 8.dp),
                            onTap = onParagraphTap,
                            onSelectionComplete = onSelectionComplete
                        )
                        BlockType.PARAGRAPH -> Column(modifier = baseModifier) {
                            WordSelectableText(
                                text = block.text,
                                color = palette.text,
                                selectionColor = selectionTint,
                                fontFamily = fontFamily,
                                fontSize = settings.fontSizeSp.sp,
                                lineHeight = (settings.fontSizeSp * settings.lineSpacingMultiplier).sp,
                                onTap = onParagraphTap,
                                onSelectionComplete = onSelectionComplete
                            )
                            if (highlight != null && highlight.note.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Note: ${highlight.note}",
                                    color = palette.mutedText,
                                    fontSize = 12.sp,
                                    fontStyle = FontStyle.Italic
                                )
                            }
                        }
                    }
                }

                // End-of-chapter navigation buttons
                item(key = "chapter_footer") {
                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(color = palette.divider)
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { if (currentChapterIndex > 0) currentChapterIndex-- },
                            enabled = currentChapterIndex > 0,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = null)
                            Text("Previous")
                        }
                        Button(
                            onClick = { if (currentChapterIndex < totalChapters - 1) currentChapterIndex++ },
                            enabled = currentChapterIndex < totalChapters - 1,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Next Chapter")
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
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
                            text = currentChapterTitle,
                            color = palette.mutedText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // Quick Dictionary / Translate
                    IconButton(onClick = {
                        actionTargetWord = ""
                        actionTargetText = ""
                    }) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Dictionary & Translate", tint = palette.text)
                    }
                    // Bookmark Toggle
                    IconButton(
                        onClick = {
                            scope.launch {
                                if (isCurrentBookmarked) {
                                    app.database.annotationDao().deleteBookmarksAtUnit(book.id, currentChapterIndex)
                                    Toast.makeText(context, "Bookmark removed", Toast.LENGTH_SHORT).show()
                                } else {
                                    val snippet = chapterBlocks.firstOrNull { it.type == BlockType.PARAGRAPH }?.text?.take(90).orEmpty()
                                    app.database.annotationDao().insertBookmark(
                                        BookmarkEntity(
                                            bookId = book.id,
                                            unitIndex = currentChapterIndex,
                                            label = currentChapterTitle,
                                            snippet = snippet
                                        )
                                    )
                                    Toast.makeText(context, "Chapter bookmarked", Toast.LENGTH_SHORT).show()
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
                    // TOC
                    IconButton(onClick = { showTocSheet = true }) {
                        Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "Table of Contents", tint = palette.text)
                    }
                    // Annotations
                    IconButton(onClick = { showAnnotationsSheet = true }) {
                        Icon(Icons.Default.Bookmarks, contentDescription = "Bookmarks & Highlights", tint = palette.text)
                    }
                    // Font & Theme Settings
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Default.FormatSize, contentDescription = "Appearance & Font Size", tint = palette.text)
                    }
                }
            }
        }

        // Bottom stack: floating Lookup pill ALWAYS sits cleanly above the progress toolbar
        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (settings.useWebViewEpubRenderer && webSelectionText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = palette.accent,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .then(if (!showChrome) Modifier.navigationBarsPadding() else Modifier)
                        .padding(bottom = if (showChrome) 10.dp else 18.dp)
                        .clickable {
                            val picked = webSelectionText.trim()
                            actionTargetBlockIndex = 0
                            actionTargetWord = picked
                            actionTargetText = picked
                        }
                ) {
                    Text(
                        text = "Lookup \"${webSelectionText.take(22)}${if (webSelectionText.length > 22) "…" else ""}\"",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                Surface(
                    color = palette.surface.copy(alpha = 0.96f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        val pct = (((currentChapterIndex + 1).toFloat() / totalChapters.coerceAtLeast(1)) * 100f).toInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Chapter ${currentChapterIndex + 1} / $totalChapters",
                                color = palette.mutedText,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "$pct% read • Hold & drag to select",
                                color = palette.mutedText,
                                fontSize = 12.sp
                            )
                        }
                        if (totalChapters > 1) {
                            Slider(
                                value = currentChapterIndex.toFloat(),
                                onValueChange = { currentChapterIndex = it.toInt().coerceIn(0, totalChapters - 1) },
                                valueRange = 0f..(totalChapters - 1).toFloat()
                            )
                        }
                    }
                }
            }
        }
    }

    // Sheets
    if (showSettingsSheet) {
        ReaderSettingsSheet(
            settings = settings,
            showTypographyControls = true,
            onDismiss = { showSettingsSheet = false },
            onThemeChange = { scope.launch { app.preferences.setThemeMode(it) } },
            onFontSizeChange = { scope.launch { app.preferences.setFontSize(it) } },
            onFontFamilyChange = { scope.launch { app.preferences.setFontFamily(it) } },
            onLineSpacingChange = { scope.launch { app.preferences.setLineSpacing(it) } },
            onMarginChange = { scope.launch { app.preferences.setHorizontalPadding(it) } },
            onRendererModeChange = { useWeb ->
                webSelectionText = ""
                scope.launch { app.preferences.setUseWebViewEpubRenderer(useWeb) }
            }
        )
    }

    if (showTocSheet) {
        metadata?.let { meta ->
            TocSheet(
                chapters = meta.chapters,
                currentChapterIndex = currentChapterIndex,
                onSelectChapter = { currentChapterIndex = it },
                onDismiss = { showTocSheet = false }
            )
        }
    }

    if (showAnnotationsSheet) {
        AnnotationsSheet(
            bookmarks = bookmarks,
            highlights = highlights,
            unitLabelPrefix = "Ch.",
            onJumpToUnit = { currentChapterIndex = it.coerceIn(0, totalChapters - 1) },
            onDeleteBookmark = { bm -> scope.launch { app.database.annotationDao().deleteBookmark(bm) } },
            onDeleteHighlight = { hl -> scope.launch { app.database.annotationDao().deleteHighlight(hl) } },
            onDismiss = { showAnnotationsSheet = false }
        )
    }

    actionTargetText?.let { text ->
        WordActionSheet(
            initialText = text,
            initialWord = actionTargetWord,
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
            onSaveHighlight = { selectedText, colorHex, note ->
                scope.launch {
                    app.database.annotationDao().insertHighlight(
                        HighlightEntity(
                            bookId = book.id,
                            unitIndex = currentChapterIndex,
                            blockIndex = actionTargetBlockIndex,
                            selectedText = selectedText,
                            colorHex = colorHex,
                            note = note
                        )
                    )
                    Toast.makeText(context, "Highlight saved", Toast.LENGTH_SHORT).show()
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
                actionTargetText = null
                actionTargetWord = ""
            }
        )
    }
}

@Composable
private fun WordSelectableText(
    text: String,
    color: Color,
    selectionColor: Color,
    fontFamily: FontFamily,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
    onTap: () -> Unit,
    onSelectionComplete: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var anchorRange by remember(text) { mutableStateOf<IntRange?>(null) }
    var selectedRange by remember(text) { mutableStateOf<IntRange?>(null) }

    val annotated = remember(text, selectedRange, selectionColor) {
        val range = selectedRange
        if (range == null || text.isEmpty()) {
            buildAnnotatedString { append(text) }
        } else {
            val safeStart = range.first.coerceIn(0, text.lastIndex)
            val safeEnd = (range.last + 1).coerceIn(safeStart, text.length)
            buildAnnotatedString {
                append(text.substring(0, safeStart))
                withStyle(SpanStyle(background = selectionColor)) {
                    append(text.substring(safeStart, safeEnd))
                }
                if (safeEnd < text.length) {
                    append(text.substring(safeEnd))
                }
            }
        }
    }

    Text(
        text = annotated,
        color = color,
        fontFamily = fontFamily,
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        lineHeight = lineHeight,
        onTextLayout = { layoutResult = it },
        modifier = modifier
            .pointerInput(text) {
                detectTapGestures(onTap = { onTap() })
            }
            .pointerInput(text) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val layout = layoutResult ?: return@detectDragGesturesAfterLongPress
                        val charIndex = layout.getOffsetForPosition(offset)
                        val initialRange = extractWordRangeAtOffset(text, charIndex)
                        if (initialRange != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            anchorRange = initialRange
                            selectedRange = initialRange
                        }
                    },
                    onDrag = { change, _ ->
                        val anchor = anchorRange ?: return@detectDragGesturesAfterLongPress
                        val layout = layoutResult ?: return@detectDragGesturesAfterLongPress
                        change.consume()
                        val charIndex = layout.getOffsetForPosition(change.position)
                        val targetRange = extractWordRangeAtOffset(text, charIndex)
                        if (targetRange != null) {
                            val newStart = minOf(anchor.first, targetRange.first)
                            val newEnd = maxOf(anchor.last, targetRange.last)
                            selectedRange = newStart..newEnd
                        }
                    },
                    onDragEnd = {
                        val range = selectedRange
                        anchorRange = null
                        selectedRange = null
                        if (range != null && text.isNotEmpty()) {
                            val safeStart = range.first.coerceIn(0, text.lastIndex)
                            val safeEnd = (range.last + 1).coerceIn(safeStart, text.length)
                            val picked = text.substring(safeStart, safeEnd)
                                .trim()
                                .trim('-', '\'', '’', '‘', '"', '“', '”', '.', ',', ';', ':', '!', '?')
                            if (picked.isNotBlank()) {
                                onSelectionComplete(picked)
                            }
                        }
                    },
                    onDragCancel = {
                        anchorRange = null
                        selectedRange = null
                    }
                )
            }
    )
}

internal fun extractWordRangeAtOffset(text: String, rawIndex: Int): IntRange? {
    if (text.isEmpty()) return null
    val index = rawIndex.coerceIn(0, text.lastIndex)

    fun isWordChar(c: Char): Boolean {
        return c.isLetterOrDigit() || c in '\u0900'..'\u097F' || c == '-' || c == '\'' || c == '’'
    }

    var start = index
    if (!isWordChar(text[start])) {
        // If finger lands on space/punctuation, expand to nearest word left or right
        var left = start - 1
        var right = start + 1
        var found = -1
        while (left >= 0 || right < text.length) {
            if (right < text.length && isWordChar(text[right])) {
                found = right
                break
            }
            if (left >= 0 && isWordChar(text[left])) {
                found = left
                break
            }
            left--
            right++
        }
        if (found == -1) return null
        start = found
    }

    var end = start
    while (start > 0 && isWordChar(text[start - 1])) start--
    while (end < text.lastIndex && isWordChar(text[end + 1])) end++
    return start..end
}

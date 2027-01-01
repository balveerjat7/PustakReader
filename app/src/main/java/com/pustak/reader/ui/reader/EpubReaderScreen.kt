package com.pustak.reader.ui.reader

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.pustak.reader.data.dictionary.DictionaryResult
import com.pustak.reader.data.learning.ChapterRecapHelper
import com.pustak.reader.data.learning.EnglishHelper
import com.pustak.reader.data.local.BookEntity
import com.pustak.reader.data.local.BookmarkEntity
import com.pustak.reader.data.local.HighlightEntity
import com.pustak.reader.data.local.VocabEntryEntity
import com.pustak.reader.data.prefs.LearnerLevel
import com.pustak.reader.data.prefs.ReaderFontFamily
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.ui.stats.TrackReadingSession
import com.pustak.reader.ui.theme.HighlightColors
import com.pustak.reader.ui.theme.toPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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
    var showKeywordsSheet by remember { mutableStateOf(false) }
    var showReadAloudBar by remember { mutableStateOf(false) }
    var offlineDictMap by remember { mutableStateOf<Map<String, DictionaryResult>>(emptyMap()) }
    var actionTargetText by remember { mutableStateOf<String?>(null) }
    var actionTargetWord by remember { mutableStateOf("") }
    var actionTargetBlockIndex by remember { mutableIntStateOf(0) }
    var webSelectionText by remember { mutableStateOf("") }

    val tts = rememberTtsController()
    val vocabEntries by app.database.vocabDao().observeAll().collectAsState(initial = emptyList())
    val savedWordsSet = remember(vocabEntries, settings.savedWordsUnderlineEnabled) {
        if (!settings.savedWordsUnderlineEnabled) emptySet()
        else vocabEntries.map { it.word.lowercase().trim() }.filter { it.length >= 2 }.toSet()
    }
    val savedWordsJson = remember(savedWordsSet) {
        val arr = JSONArray()
        savedWordsSet.forEach { arr.put(it) }
        arr.toString()
    }
    var showRecapSheet by remember { mutableStateOf(false) }
    var loadedChapterIndex by remember { mutableIntStateOf(-1) }
    val paragraphHindiCache = remember(book.id) {
        androidx.compose.runtime.mutableStateMapOf<String, String>()
    }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) { importCustomFont(context, uri) }
                if (imported != null) {
                    app.preferences.setCustomFont(imported.first, imported.second)
                    Toast.makeText(context, "Font loaded: ${imported.second}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Could not load font file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Keep screen awake and match system bar icon contrast to the active reading theme
    KeepScreenOn()
    SyncSystemBarColors(isDarkTheme = palette.isDark)

    // Automatically track EPUB reading sessions & chapters finished
    TrackReadingSession(
        bookId = book.id,
        currentUnit = currentChapterIndex,
        statsDao = app.database.readingStatsDao()
    )

    LaunchedEffect(Unit) {
        offlineDictMap = app.dictionaryRepository.getOfflineDictionaryMap()
    }

    val listState = rememberLazyListState()

    val fontFamily = remember(settings.fontFamily, settings.customFontPath) {
        resolveReaderFontFamily(settings.fontFamily, settings.customFontPath)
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
        val targetIdx = currentChapterIndex
        tts.stop()
        val blocks = withContext(Dispatchers.IO) {
            EpubParser.loadChapterBlocks(File(book.filePath), chapter.href)
        }
        chapterBlocks = blocks
        loadedChapterIndex = targetIdx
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

    val chapterPlainText = remember(chapterBlocks) {
        chapterBlocks.joinToString("\n") { it.text }
    }
    val chapterDifficulty = remember(chapterPlainText) {
        EnglishHelper.estimateDifficulty(chapterPlainText)
    }
    LaunchedEffect(book.id, chapterDifficulty, chapterPlainText.length) {
        if (chapterPlainText.length > 80 && book.difficulty != chapterDifficulty) {
            app.database.bookDao().updateDifficulty(book.id, chapterDifficulty)
        }
    }
    val learnerLevelName = settings.learnerLevel.name
    var onlineHindiMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var onlineKeywords by remember(currentChapterIndex, learnerLevelName) {
        mutableStateOf<List<DictionaryResult>>(emptyList())
    }

    LaunchedEffect(Unit) {
        onlineHindiMap = app.dictionaryRepository.getCachedHindiMap()
    }

    LaunchedEffect(chapterPlainText, learnerLevelName, settings.inlineHindiHintsEnabled) {
        if (chapterPlainText.length < 40) return@LaunchedEffect
        val fetched = app.dictionaryRepository.extractAndFetchChapterHindiHints(
            chapterText = chapterPlainText,
            learnerLevelName = learnerLevelName,
            maxOnlineCalls = if (settings.inlineHindiHintsEnabled) 26 else 14
        )
        onlineHindiMap = fetched
        onlineKeywords = app.dictionaryRepository.buildOnlinePreReadKeywords(
            chapterText = chapterPlainText,
            learnerLevelName = learnerLevelName,
            limit = 10
        )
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
    val chapterRecap = remember(chapterPlainText, enrichedDictMap) {
        ChapterRecapHelper.buildRecap(chapterPlainText, enrichedDictMap)
    }
    val chapterKeywords = remember(onlineKeywords, chapterPlainText, offlineDictMap) {
        if (onlineKeywords.isNotEmpty()) onlineKeywords
        else if (offlineDictMap.isEmpty()) emptyList()
        else EnglishHelper.extractPreReadKeywords(chapterPlainText, offlineDictMap, limit = 10)
    }
    val chapterSentences = remember(chapterPlainText) {
        EnglishHelper.splitIntoSentences(chapterPlainText)
    }
    val hindiHintsJson = remember(onlineHindiMap, learnerLevelName) {
        val obj = JSONObject()
        onlineHindiMap.forEach { (key, hindi) ->
            if (hindi.isNotBlank() && EnglishHelper.shouldShowHintForLevel(key, learnerLevelName)) {
                val shortHindi = hindi.substringBefore('/').substringBefore(',').trim()
                if (shortHindi.isNotBlank()) obj.put(key.lowercase(), shortHindi)
            }
        }
        obj.toString()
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

    // Hardware Volume Up/Down chapter turning
    LaunchedEffect(settings.volumeButtonsTurnPage, totalChapters) {
        if (!settings.volumeButtonsTurnPage) return@LaunchedEffect
        VolumeKeyEventBus.events.collect { delta ->
            swipeChapter(delta)
        }
    }

    val paragraphHindiJson = remember(settings.paragraphHindiEnabled, paragraphHindiCache.size, loadedChapterIndex, currentChapterIndex) {
        if (!settings.paragraphHindiEnabled || loadedChapterIndex != currentChapterIndex || paragraphHindiCache.isEmpty()) "{}"
        else {
            val obj = JSONObject()
            chapterBlocks.filter { it.type == BlockType.PARAGRAPH && it.text.length >= 12 }.forEach { blk ->
                val key = blk.text.lowercase().replace(Regex("\\s+"), " ").trim().take(60)
                val hi = paragraphHindiCache[key]
                if (!hi.isNullOrBlank()) obj.put(key, hi)
            }
            obj.toString()
        }
    }

    LaunchedEffect(loadedChapterIndex, currentChapterIndex, settings.paragraphHindiEnabled, settings.useWebViewEpubRenderer) {
        if (!settings.paragraphHindiEnabled) return@LaunchedEffect
        if (loadedChapterIndex != currentChapterIndex) return@LaunchedEffect
        val targetChapter = currentChapterIndex
        val targets = chapterBlocks.filter { it.type == BlockType.PARAGRAPH && it.text.length >= 12 }.take(18)
        for (blk in targets) {
            if (currentChapterIndex != targetChapter) return@LaunchedEffect
            val key = blk.text.lowercase().replace(Regex("\\s+"), " ").trim().take(60)
            if (!paragraphHindiCache.containsKey(key)) {
                val res = app.dictionaryRepository.translateInline(
                    text = blk.text.take(450),
                    targetLangCode = "hi",
                    targetLangName = "Hindi"
                )
                if (currentChapterIndex == targetChapter) {
                    res.getOrNull()?.takeIf { it.isNotBlank() }?.let {
                        paragraphHindiCache[key] = it
                    }
                }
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
                    hindiHintsJson = hindiHintsJson,
                    savedWordsJson = savedWordsJson,
                    paragraphHindiJson = paragraphHindiJson,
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
                                bionicEnabled = settings.bionicReadingEnabled,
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
                            bionicEnabled = settings.bionicReadingEnabled,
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
                                bionicEnabled = settings.bionicReadingEnabled,
                                savedWords = savedWordsSet,
                                savedUnderlineColor = palette.accent,
                                onTap = onParagraphTap,
                                onSelectionComplete = onSelectionComplete
                            )
                            if (settings.paragraphHindiEnabled && block.text.length >= 12) {
                                val pKey = remember(block.text) {
                                    block.text.lowercase().replace(Regex("\\s+"), " ").trim().take(60)
                                }
                                LaunchedEffect(pKey, settings.paragraphHindiEnabled) {
                                    if (!paragraphHindiCache.containsKey(pKey)) {
                                        val res = app.dictionaryRepository.translateInline(
                                            text = block.text.take(450),
                                            targetLangCode = "hi",
                                            targetLangName = "Hindi"
                                        )
                                        res.getOrNull()?.takeIf { it.isNotBlank() }?.let {
                                            paragraphHindiCache[pKey] = it
                                        }
                                    }
                                }
                                paragraphHindiCache[pKey]?.let { hindiLine ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = hindiLine,
                                        color = palette.mutedText,
                                        fontSize = (settings.fontSizeSp - 3f).coerceAtLeast(11f).sp,
                                        lineHeight = ((settings.fontSizeSp - 3f).coerceAtLeast(11f) * 1.45f).sp
                                    )
                                }
                            }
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

                // End-of-chapter recap + navigation buttons
                item(key = "chapter_footer") {
                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(color = palette.divider)
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showRecapSheet = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.School, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("2-Minute Chapter Recap & Mini Check")
                    }
                    Spacer(Modifier.height(10.dp))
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

        // Left-Edge Vertical Brightness Swipe Strip
        LeftEdgeBrightnessStrip(modifier = Modifier.fillMaxSize())

        // Reading Ruler focus band (non-interactive translucent guide)
        if (settings.readingRulerEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .align(Alignment.Center)
                    .background(palette.accent.copy(alpha = if (palette.isDark) 0.10f else 0.08f))
            ) {
                HorizontalDivider(
                    color = palette.accent.copy(alpha = 0.25f),
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                HorizontalDivider(
                    color = palette.accent.copy(alpha = 0.25f),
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
                        Text(
                            text = currentChapterTitle,
                            color = palette.mutedText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // Pre-Read Key Words & Difficulty
                    IconButton(onClick = { showKeywordsSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.School, contentDescription = "Chapter Key Words", tint = palette.text, modifier = Modifier.size(20.dp))
                    }
                    // Read Aloud / Shadowing Bar Toggle
                    IconButton(
                        onClick = {
                            showReadAloudBar = !showReadAloudBar
                            if (showReadAloudBar && !tts.isPlaying && chapterSentences.isNotEmpty()) {
                                tts.startReadAloud(chapterSentences, rate = settings.ttsRate)
                            } else if (!showReadAloudBar) {
                                tts.pause()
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
                    // Quick Dictionary / Translate
                    IconButton(
                        onClick = {
                            actionTargetWord = ""
                            actionTargetText = ""
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Dictionary & Translate", tint = palette.text, modifier = Modifier.size(20.dp))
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
                    // TOC
                    IconButton(onClick = { showTocSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "Table of Contents", tint = palette.text, modifier = Modifier.size(20.dp))
                    }
                    // Annotations
                    IconButton(onClick = { showAnnotationsSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Bookmarks, contentDescription = "Bookmarks & Highlights", tint = palette.text, modifier = Modifier.size(20.dp))
                    }
                    // Font & Theme Settings
                    IconButton(onClick = { showSettingsSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.FormatSize, contentDescription = "Appearance & Learning", tint = palette.text, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // Bottom stack: floating Lookup pill & Read Aloud bar ALWAYS sit cleanly above the progress toolbar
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
                        .then(if (!showChrome && !showReadAloudBar) Modifier.navigationBarsPadding() else Modifier)
                        .padding(bottom = if (showChrome || showReadAloudBar) 10.dp else 18.dp)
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

            // Read Aloud & Shadowing Mini-Bar
            AnimatedVisibility(
                visible = showReadAloudBar,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface.copy(alpha = 0.98f),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .then(if (!showChrome) Modifier.navigationBarsPadding() else Modifier)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = tts.currentSentenceText.ifBlank { "Tap Play to listen to this chapter sentence-by-sentence" },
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
                                IconButton(
                                    onClick = { tts.togglePlayPause(chapterSentences) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (tts.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (tts.isPlaying) "Pause" else "Play",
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
                                        val tip = if (tts.shadowingMode) "Shadowing ON: 2.5s pause to repeat aloud" else "Shadowing OFF"
                                        Toast.makeText(context, tip, Toast.LENGTH_SHORT).show()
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
                                    Icon(Icons.Default.Close, contentDescription = "Close Read Aloud", tint = palette.mutedText, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                Surface(
                    color = palette.surface,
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Chapter ${currentChapterIndex + 1} / $totalChapters • $chapterDifficulty",
                                color = palette.mutedText,
                                fontSize = 12.sp
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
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
                                Text(
                                    text = "$pct%",
                                    color = palette.mutedText,
                                    fontSize = 12.sp
                                )
                            }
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
            },
            onBionicReadingChange = { enabled ->
                scope.launch { app.preferences.setBionicReading(enabled) }
            },
            onReadingRulerChange = { enabled ->
                scope.launch { app.preferences.setReadingRuler(enabled) }
            },
            onInlineHindiHintsChange = { enabled ->
                scope.launch { app.preferences.setInlineHindiHints(enabled) }
            },
            onTapToRevealChange = { enabled ->
                scope.launch { app.preferences.setTapToRevealHindiHints(enabled) }
            },
            onParagraphHindiChange = { enabled ->
                scope.launch { app.preferences.setParagraphHindi(enabled) }
            },
            onSavedWordsUnderlineChange = { enabled ->
                scope.launch { app.preferences.setSavedWordsUnderline(enabled) }
            },
            onLearnerLevelChange = { level ->
                scope.launch { app.preferences.setLearnerLevel(level) }
            },
            onVolumeTurnPageChange = { enabled ->
                scope.launch { app.preferences.setVolumeButtonsTurnPage(enabled) }
            },
            onPickCustomFont = {
                fontPickerLauncher.launch(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream"))
            },
            onClearCustomFont = {
                scope.launch {
                    app.preferences.setCustomFont("", "")
                    Toast.makeText(context, "Reset to default font", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showRecapSheet) {
        ChapterRecapSheet(
            chapterTitle = currentChapterTitle,
            recap = chapterRecap,
            onDismiss = { showRecapSheet = false }
        )
    }

    if (showKeywordsSheet) {
        PreReadKeywordsSheet(
            chapterTitle = currentChapterTitle,
            difficulty = chapterDifficulty,
            keywords = chapterKeywords,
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
                                contextSentence = text.take(200)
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
    bionicEnabled: Boolean = false,
    savedWords: Set<String> = emptySet(),
    savedUnderlineColor: Color = Color(0xFF8C5A2B),
    onTap: () -> Unit,
    onSelectionComplete: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var anchorRange by remember(text) { mutableStateOf<IntRange?>(null) }
    var selectedRange by remember(text) { mutableStateOf<IntRange?>(null) }

    val annotated = remember(text, selectedRange, selectionColor, bionicEnabled, savedWords, savedUnderlineColor) {
        val base = formatBionicText(
            text = text,
            enabled = bionicEnabled,
            savedWords = savedWords,
            savedUnderlineColor = savedUnderlineColor
        )
        val range = selectedRange
        if (range == null || text.isEmpty()) {
            base
        } else {
            val safeStart = range.first.coerceIn(0, text.lastIndex)
            val safeEnd = (range.last + 1).coerceIn(safeStart, text.length)
            buildAnnotatedString {
                append(base)
                addStyle(SpanStyle(background = selectionColor), safeStart, safeEnd)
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

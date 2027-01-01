package com.pustak.reader.ui.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.data.book.EpubChapterRef
import com.pustak.reader.data.dictionary.ContextualWordResult
import com.pustak.reader.data.dictionary.DictionaryRepository
import com.pustak.reader.data.dictionary.DictionaryResult
import com.pustak.reader.data.dictionary.ExternalDictionaryLauncher
import com.pustak.reader.data.dictionary.SUPPORTED_TRANSLATION_LANGUAGES
import com.pustak.reader.data.dictionary.WikipediaResult
import com.pustak.reader.data.learning.EnglishHelper
import com.pustak.reader.data.local.BookmarkEntity
import com.pustak.reader.data.local.HighlightEntity
import com.pustak.reader.data.prefs.CustomExternalDict
import com.pustak.reader.data.prefs.LearnerLevel
import com.pustak.reader.data.prefs.ReaderFontFamily
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.data.prefs.ReaderThemeMode
import com.pustak.reader.ui.theme.HighlightColors
import com.pustak.reader.ui.theme.toPalette
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    settings: ReaderSettings,
    showTypographyControls: Boolean = true,
    onDismiss: () -> Unit,
    onThemeChange: (ReaderThemeMode) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onFontFamilyChange: (ReaderFontFamily) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onMarginChange: (Int) -> Unit,
    onRendererModeChange: ((Boolean) -> Unit)? = null,
    onBionicReadingChange: ((Boolean) -> Unit)? = null,
    onReadingRulerChange: ((Boolean) -> Unit)? = null,
    onInlineHindiHintsChange: ((Boolean) -> Unit)? = null,
    onTapToRevealChange: ((Boolean) -> Unit)? = null,
    onParagraphHindiChange: ((Boolean) -> Unit)? = null,
    onSavedWordsUnderlineChange: ((Boolean) -> Unit)? = null,
    onLearnerLevelChange: ((LearnerLevel) -> Unit)? = null,
    onVolumeTurnPageChange: ((Boolean) -> Unit)? = null,
    onPickCustomFont: (() -> Unit)? = null,
    onClearCustomFont: (() -> Unit)? = null
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Appearance & Reading",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(14.dp))

            // Themes
            Text("Theme", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReaderThemeMode.entries.forEach { mode ->
                    val palette = mode.toPalette()
                    val selected = settings.themeMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.background)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else palette.divider,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onThemeChange(mode) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            color = palette.text,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            if (showTypographyControls) {
                Spacer(Modifier.height(18.dp))

                // Font Size Controls (A- / Slider / A+)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Font Size", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${settings.fontSizeSp.toInt()} sp",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { onFontSizeChange((settings.fontSizeSp - 1f).coerceAtLeast(12f)) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("A−", fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = settings.fontSizeSp,
                        onValueChange = { onFontSizeChange(kotlin.math.round(it)) },
                        valueRange = 12f..34f,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    OutlinedButton(
                        onClick = { onFontSizeChange((settings.fontSizeSp + 1f).coerceAtMost(34f)) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("A+", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Font Family
                Text("Font Style", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReaderFontFamily.entries.forEach { family ->
                        val previewFamily = when (family) {
                            ReaderFontFamily.SERIF -> FontFamily.Serif
                            ReaderFontFamily.SANS -> FontFamily.SansSerif
                            ReaderFontFamily.MONO -> FontFamily.Monospace
                        }
                        FilterChip(
                            selected = settings.fontFamily == family,
                            onClick = { onFontFamilyChange(family) },
                            label = { Text(family.label, fontFamily = previewFamily) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Line Spacing
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Line Spacing", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = String.format("%.2fx", settings.lineSpacingMultiplier),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Slider(
                    value = settings.lineSpacingMultiplier,
                    onValueChange = onLineSpacingChange,
                    valueRange = 1.2f..2.2f
                )

                // Horizontal Margins
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Margins", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${settings.horizontalPaddingDp} dp",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Slider(
                    value = settings.horizontalPaddingDp.toFloat(),
                    onValueChange = { onMarginChange(it.toInt()) },
                    valueRange = 10f..44f
                )

                if (onRendererModeChange != null) {
                    Spacer(Modifier.height(10.dp))
                    Text("EPUB Renderer", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = settings.useWebViewEpubRenderer,
                            onClick = { onRendererModeChange(true) },
                            label = { Text("Rich HTML (CSS/Images)") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !settings.useWebViewEpubRenderer,
                            onClick = { onRendererModeChange(false) },
                            label = { Text("Classic Native") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (onBionicReadingChange != null || onReadingRulerChange != null || onInlineHindiHintsChange != null) {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "English Learning & Focus",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))

                    onBionicReadingChange?.let { cb ->
                        SettingSwitchRow(
                            title = "Bionic Reading",
                            subtitle = "Bold word starts for faster reading focus",
                            checked = settings.bionicReadingEnabled,
                            onCheckedChange = cb
                        )
                    }
                    onReadingRulerChange?.let { cb ->
                        SettingSwitchRow(
                            title = "Reading Ruler",
                            subtitle = "Subtle focus band to guide your eyes",
                            checked = settings.readingRulerEnabled,
                            onCheckedChange = cb
                        )
                    }
                    onInlineHindiHintsChange?.let { cb ->
                        SettingSwitchRow(
                            title = "Inline Hindi Hints",
                            subtitle = "Show small Hindi meanings next to hard words",
                            checked = settings.inlineHindiHintsEnabled,
                            onCheckedChange = cb
                        )
                    }
                    onTapToRevealChange?.let { cb ->
                        if (settings.inlineHindiHintsEnabled) {
                            SettingSwitchRow(
                                title = "Tap-to-Reveal Hints",
                                subtitle = "Blur Hindi meanings until you tap them",
                                checked = settings.tapToRevealHindiHints,
                                onCheckedChange = cb
                            )
                        }
                    }
                    onParagraphHindiChange?.let { cb ->
                        SettingSwitchRow(
                            title = "Paragraph Hindi Toggle",
                            subtitle = "Show muted Hindi translation under each paragraph",
                            checked = settings.paragraphHindiEnabled,
                            onCheckedChange = cb
                        )
                    }
                    onSavedWordsUnderlineChange?.let { cb ->
                        SettingSwitchRow(
                            title = "Underline Saved Words",
                            subtitle = "Subtle underline on words in your Vocabulary",
                            checked = settings.savedWordsUnderlineEnabled,
                            onCheckedChange = cb
                        )
                    }
                    onVolumeTurnPageChange?.let { cb ->
                        SettingSwitchRow(
                            title = "Volume Buttons Turn Page",
                            subtitle = "Use volume up/down to change chapter/page",
                            checked = settings.volumeButtonsTurnPage,
                            onCheckedChange = cb
                        )
                    }
                    onLearnerLevelChange?.let { cb ->
                        Spacer(Modifier.height(8.dp))
                        Text("English Level", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LearnerLevel.entries.forEach { lvl ->
                                FilterChip(
                                    selected = settings.learnerLevel == lvl,
                                    onClick = { cb(lvl) },
                                    label = { Text(lvl.label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    if (onPickCustomFont != null) {
                        Spacer(Modifier.height(12.dp))
                        Text("Custom Font (.ttf / .otf)", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onPickCustomFont,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = settings.customFontName.ifBlank { "Pick Font File" },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (settings.customFontPath.isNotBlank() && onClearCustomFont != null) {
                                TextButton(onClick = onClearCustomFont) {
                                    Text("Reset")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TocSheet(
    chapters: List<EpubChapterRef>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Table of Contents",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(chapters, key = { it.index }) { ch ->
                    val isCurrent = ch.index == currentChapterIndex
                    Surface(
                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectChapter(ch.index)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Current chapter",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationsSheet(
    bookmarks: List<BookmarkEntity>,
    highlights: List<HighlightEntity>,
    unitLabelPrefix: String, // "Ch." or "Page"
    onJumpToUnit: (Int) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onDeleteHighlight: (HighlightEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Bookmarks & Highlights",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(10.dp))
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Bookmarks (${bookmarks.size})") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Highlights (${highlights.size})") }
                )
            }
            Spacer(Modifier.height(10.dp))

            if (selectedTab == 0) {
                if (bookmarks.isEmpty()) {
                    Text(
                        text = "No bookmarks yet. Tap the bookmark icon while reading.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .clickable {
                                        onJumpToUnit(bm.unitIndex)
                                        onDismiss()
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bm.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (bm.snippet.isNotBlank()) {
                                        Text(
                                            text = bm.snippet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeleteBookmark(bm) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete bookmark")
                                }
                            }
                        }
                    }
                }
            } else {
                if (highlights.isEmpty()) {
                    Text(
                        text = "No highlights yet. Tap any paragraph in an EPUB to highlight and add notes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(highlights, key = { it.id }) { hl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(HighlightColors.parseColor(hl.colorHex, alpha = 0.25f))
                                    .clickable {
                                        onJumpToUnit(hl.unitIndex)
                                        onDismiss()
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$unitLabelPrefix ${hl.unitIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = hl.selectedText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (hl.note.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Note: ${hl.note}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontStyle = FontStyle.Italic,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeleteHighlight(hl) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete highlight")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordActionSheet(
    initialText: String,
    initialWord: String = "",
    contextSentence: String = "",
    dictionaryRepository: DictionaryRepository,
    targetLanguageCode: String,
    targetLanguageName: String,
    savedExternalDicts: List<CustomExternalDict> = emptyList(),
    defaultExternalDictId: String = "",
    showHighlightTab: Boolean = true,
    onLanguageSelected: (String, String) -> Unit,
    onSaveVocabulary: (DictionaryResult) -> Unit,
    onSaveHighlight: ((text: String, colorHex: String, note: String) -> Unit)? = null,
    onAddExternalDict: (CustomExternalDict, Boolean) -> Unit = { _, _ -> },
    onRemoveExternalDict: (String) -> Unit = {},
    onSetDefaultExternalDict: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showManageExternalDicts by remember { mutableStateOf(false) }
    val defaultExternalDict = remember(savedExternalDicts, defaultExternalDictId) {
        savedExternalDicts.firstOrNull { it.id == defaultExternalDictId }
            ?: savedExternalDicts.firstOrNull()
    }

    val cleanedInitialWord = remember(initialWord) {
        dictionaryRepository.cleanQuery(initialWord)
    }

    val tts = rememberTtsController()

    val words = remember(initialText, cleanedInitialWord) {
        val parsed = initialText.split(Regex("\\s+"))
            .map { dictionaryRepository.cleanQuery(it) }
            .filter { it.length >= 2 }
            .distinct()
            .take(30)
        if (cleanedInitialWord.isNotBlank() && parsed.none { it.equals(cleanedInitialWord, ignoreCase = true) }) {
            listOf(cleanedInitialWord) + parsed
        } else {
            parsed
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var lookupWord by remember(cleanedInitialWord, initialText) {
        mutableStateOf(
            cleanedInitialWord.ifBlank {
                words.firstOrNull() ?: dictionaryRepository.cleanQuery(initialText)
            }
        )
    }
    var dictResult by remember { mutableStateOf<DictionaryResult?>(null) }
    var dictStatus by remember { mutableStateOf<String?>(null) }
    var isLoadingDict by remember { mutableStateOf(false) }

    var contextResult by remember { mutableStateOf<ContextualWordResult?>(null) }
    var isLoadingContext by remember { mutableStateOf(false) }

    var translatedText by remember { mutableStateOf<String?>(null) }
    var translateError by remember { mutableStateOf<String?>(null) }
    var isLoadingTranslate by remember { mutableStateOf(false) }

    var wikiQuery by remember(cleanedInitialWord, initialText) {
        mutableStateOf(
            cleanedInitialWord.ifBlank {
                words.firstOrNull() ?: dictionaryRepository.cleanQuery(initialText)
            }
        )
    }
    var wikiLang by remember { mutableStateOf("en") }
    var wikiResult by remember { mutableStateOf<WikipediaResult?>(null) }
    var wikiError by remember { mutableStateOf<String?>(null) }
    var isLoadingWiki by remember { mutableStateOf(false) }

    var selectedColorHex by remember { mutableStateOf(HighlightColors.options.first().first) }
    var noteText by remember { mutableStateOf("") }

    // Auto-run offline lookup whenever lookupWord changes (brief debounce for typing)
    LaunchedEffect(lookupWord) {
        if (lookupWord.isBlank()) {
            dictResult = null
            dictStatus = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(120)
        val offline = dictionaryRepository.lookupOffline(lookupWord)
        dictResult = offline
        dictStatus = if (offline == null) {
            "Not in bundled offline dictionary. Try Online Lookup, Wikipedia, or an External Dictionary app."
        } else null
    }

    // Auto-fetch sentence-context meaning (Google Translate neural MT) when a word is selected from a book sentence
    LaunchedEffect(lookupWord, contextSentence, targetLanguageCode) {
        val cleanWord = dictionaryRepository.cleanQuery(lookupWord)
        val cleanSent = contextSentence.trim()
        if (cleanWord.isBlank() || cleanSent.isBlank() || cleanWord.split(Regex("\\s+")).size > 3) {
            contextResult = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(220)
        isLoadingContext = true
        val res = dictionaryRepository.translateWordInContext(
            rawWord = cleanWord,
            sentence = cleanSent,
            targetLangCode = targetLanguageCode,
            targetLangName = targetLanguageName
        )
        isLoadingContext = false
        contextResult = res.getOrNull()
    }

    // Auto-fetch Wikipedia when the user opens the Wikipedia tab or switches EN/HI
    LaunchedEffect(selectedTab, wikiLang) {
        if (selectedTab == 2) {
            val query = wikiQuery.ifBlank { lookupWord }.trim()
            if (query.isNotBlank()) {
                wikiQuery = query
                isLoadingWiki = true
                wikiError = null
                val res = dictionaryRepository.lookupWikipedia(query, wikiLang)
                isLoadingWiki = false
                res.onSuccess { wikiResult = it }
                    .onFailure {
                        wikiResult = null
                        wikiError = it.message ?: "No Wikipedia article found."
                    }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tools & Lookup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (cleanedInitialWord.isNotBlank()) {
                        Text(
                            text = "Selected: \"$cleanedInitialWord\"",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Book excerpt", initialText.ifBlank { lookupWord }))
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy text")
                }
            }

            // Tabs
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Dictionary") },
                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Translate") },
                    icon = { Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = {
                        wikiQuery = lookupWord.ifBlank { wikiQuery }
                        selectedTab = 2
                    },
                    text = { Text("Wikipedia") },
                    icon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                if (showHighlightTab && onSaveHighlight != null) {
                    Tab(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        text = { Text("Highlight") },
                        icon = { Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            when (selectedTab) {
                // TAB 0: DICTIONARY + PRONUNCIATION + VERB FORMS + IDIOMS + ROOTS + EXTERNAL DICT
                0 -> {
                    val idiomMatch = remember(lookupWord, initialText) {
                        EnglishHelper.detectIdiom(lookupWord) ?: EnglishHelper.detectIdiom(initialText)
                    }
                    val verbForms = remember(lookupWord) { EnglishHelper.lookupVerbForms(lookupWord) }
                    val rootParts = remember(lookupWord) { EnglishHelper.analyzeRoots(lookupWord) }

                    OutlinedTextField(
                        value = lookupWord,
                        onValueChange = { lookupWord = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Word to define") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (lookupWord.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = { tts.speakWord(lookupWord, slow = true) }
                                    ) { Text("0.6×", fontSize = 11.sp) }
                                    IconButton(onClick = { tts.speakWord(lookupWord, slow = false) }) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Pronounce"
                                        )
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (words.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            words.forEach { w ->
                                FilterChip(
                                    selected = lookupWord.equals(w, ignoreCase = true),
                                    onClick = { lookupWord = w },
                                    label = { Text(w) }
                                )
                            }
                        }
                    }

                    // Auto-detected Idiom / Phrasal Verb helper
                    if (idiomMatch != null) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "Idiom / Phrase: \"${idiomMatch.phrase}\"",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(idiomMatch.meaning, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "Hindi: ${idiomMatch.hindi}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // Irregular Verb Forms (V1 -> V2 -> V3)
                    if (verbForms != null) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Verb Forms: ${verbForms.display()}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = verbForms.hindi,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    // Prefix / Root / Suffix breakdown
                    if (rootParts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rootParts.forEach { rp ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "${rp.part} (${rp.hint})",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Sentence-Context Meaning Card (Google Translate neural MT)
                    if (isLoadingContext) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Finding meaning in this sentence…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (contextResult != null) {
                        val ctx = contextResult!!
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(11.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (ctx.usedSentenceContext) {
                                            "Context Meaning ($targetLanguageName · Online)"
                                        } else {
                                            "Translation ($targetLanguageName · Online)"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (ctx.contextualMeaning.isNotBlank() && dictResult == null) {
                                        TextButton(
                                            onClick = {
                                                onSaveVocabulary(
                                                    DictionaryResult(
                                                        word = ctx.word,
                                                        definition = "Saved from reading context",
                                                        hindiMeaning = ctx.contextualMeaning,
                                                        example = contextSentence.take(220),
                                                        sourceLabel = "Google Translate"
                                                    )
                                                )
                                                Toast.makeText(context, "Saved \"${ctx.word}\" to Vocabulary", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Text("+ Save", fontSize = 11.sp)
                                        }
                                    }
                                }
                                if (ctx.contextualMeaning.isNotBlank()) {
                                    Text(
                                        text = "${ctx.word} → ${ctx.contextualMeaning}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (ctx.fullSentenceTranslation.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = ctx.fullSentenceTranslation,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    if (isLoadingDict) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
                    } else if (dictResult != null) {
                        val res = dictResult!!
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = res.word,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = res.sourceLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                val meta = listOf(res.phonetic, res.partOfSpeech)
                                    .filter { it.isNotBlank() }.joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(res.definition, style = MaterialTheme.typography.bodyMedium)
                                if (res.example.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "\"${res.example}\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (res.hindiMeaning.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Hindi: ${res.hindiMeaning}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                TextButton(
                                    onClick = {
                                        onSaveVocabulary(res)
                                        Toast.makeText(context, "Saved \"${res.word}\" to Vocabulary", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text("+ Save to Vocabulary")
                                }
                            }
                        }
                    } else if (dictStatus != null) {
                        Text(
                            text = dictStatus!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Action Buttons: Online Lookup + External Dictionary
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val query = lookupWord.trim()
                                if (query.isBlank()) {
                                    dictStatus = "Enter a word to look up."
                                    return@OutlinedButton
                                }
                                scope.launch {
                                    isLoadingDict = true
                                    dictStatus = null
                                    val result = dictionaryRepository.lookupOnline(query)
                                    isLoadingDict = false
                                    result.onSuccess {
                                        dictResult = it
                                        dictStatus = null
                                    }.onFailure { err ->
                                        dictStatus = err.message ?: "Online lookup failed."
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Online Lookup", maxLines = 1)
                        }

                        Button(
                            onClick = {
                                val def = defaultExternalDict
                                if (def != null) {
                                    ExternalDictionaryLauncher.launchCustomDictionary(context, def, lookupWord)
                                } else {
                                    ExternalDictionaryLauncher.openExternalDictionary(context, lookupWord)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = defaultExternalDict?.label ?: "External Dict",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Your External Dictionaries:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { showManageExternalDicts = true },
                            label = { Text("Add App") },
                            leadingIcon = {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        savedExternalDicts.forEach { dict ->
                            val isDef = dict.id == defaultExternalDict?.id
                            FilterChip(
                                selected = isDef,
                                onClick = {
                                    ExternalDictionaryLauncher.launchCustomDictionary(context, dict, lookupWord)
                                },
                                label = { Text(dict.label) }
                            )
                        }
                    }
                }

                // TAB 1: TRANSLATE
                1 -> {
                    Text(
                        text = "Target Language:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SUPPORTED_TRANSLATION_LANGUAGES.forEach { lang ->
                            FilterChip(
                                selected = targetLanguageCode == lang.code,
                                onClick = {
                                    onLanguageSelected(lang.code, lang.name)
                                    translatedText = null
                                    translateError = null
                                },
                                label = { Text(lang.name) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = initialText.ifBlank { lookupWord },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    if (isLoadingTranslate) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator(modifier = Modifier.size(26.dp)) }
                    } else if (translatedText != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "$targetLanguageName Translation",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = translatedText!!,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    } else if (translateError != null) {
                        Text(
                            text = translateError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val textToTranslate = initialText.ifBlank { lookupWord }
                                scope.launch {
                                    isLoadingTranslate = true
                                    translateError = null
                                    val result = dictionaryRepository.translateInline(
                                        text = textToTranslate,
                                        targetLangCode = targetLanguageCode,
                                        targetLangName = targetLanguageName
                                    )
                                    isLoadingTranslate = false
                                    result.onSuccess { translatedText = it }
                                        .onFailure { translateError = it.message ?: "Translation failed." }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Translate Online", maxLines = 1)
                        }

                        Button(
                            onClick = {
                                ExternalDictionaryLauncher.openExternalTranslator(
                                    context,
                                    initialText.ifBlank { lookupWord },
                                    targetLanguageCode
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Google Translate", maxLines = 1)
                        }
                    }
                }

                // TAB 2: WIKIPEDIA
                2 -> {
                    OutlinedTextField(
                        value = wikiQuery,
                        onValueChange = { wikiQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Search Wikipedia") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Edition:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilterChip(
                            selected = wikiLang == "en",
                            onClick = { wikiLang = "en" },
                            label = { Text("English") }
                        )
                        FilterChip(
                            selected = wikiLang == "hi",
                            onClick = { wikiLang = "hi" },
                            label = { Text("हिन्दी (Hindi)") }
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    if (isLoadingWiki) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
                    } else if (wikiResult != null) {
                        val article = wikiResult!!
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = article.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (article.langCode == "hi") "Wikipedia (HI)" else "Wikipedia (EN)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (article.description.isNotBlank()) {
                                    Text(
                                        text = article.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = article.extract,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    } else if (wikiError != null) {
                        Text(
                            text = wikiError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    isLoadingWiki = true
                                    wikiError = null
                                    val res = dictionaryRepository.lookupWikipedia(wikiQuery, wikiLang)
                                    isLoadingWiki = false
                                    res.onSuccess { wikiResult = it }
                                        .onFailure {
                                            wikiResult = null
                                            wikiError = it.message ?: "No Wikipedia article found."
                                        }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Search", maxLines = 1)
                        }
                        Button(
                            onClick = {
                                val targetUrl = wikiResult?.pageUrl
                                    ?: "https://$wikiLang.wikipedia.org/wiki/Special:Search?search=${Uri.encode(wikiQuery)}"
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                }.onFailure {
                                    Toast.makeText(context, "Could not open browser", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Article", maxLines = 1)
                        }
                    }
                }

                // TAB 3: HIGHLIGHT & NOTE
                3 -> {
                    Text(
                        text = "Highlight Color",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        HighlightColors.options.forEach { (hex, label) ->
                            val selected = selectedColorHex == hex
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(HighlightColors.parseColor(hex, alpha = 0.9f))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColorHex = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = label,
                                        tint = Color.Black,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Add a note (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            onSaveHighlight?.invoke(initialText, selectedColorHex, noteText.trim())
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Highlight")
                    }
                }
            }
        }
    }

    if (showManageExternalDicts) {
        ManageExternalDictionariesDialog(
            savedDictionaries = savedExternalDicts,
            defaultDictId = defaultExternalDictId,
            onAddDictionary = onAddExternalDict,
            onRemoveDictionary = onRemoveExternalDict,
            onSetDefault = onSetDefaultExternalDict,
            onDismiss = { showManageExternalDicts = false }
        )
    }
}

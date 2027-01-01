package com.pustak.reader.ui.reader

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.data.dictionary.DictionaryResult
import com.pustak.reader.data.learning.EnglishHelper

/**
 * Builds an AnnotatedString applying Bionic Reading (bolding the leading portion of each word)
 * when [enabled] is true, and optionally underlining saved vocabulary words.
 */
fun formatBionicText(
    text: String,
    enabled: Boolean,
    savedWords: Set<String> = emptySet(),
    savedUnderlineColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFF8C5A2B),
    hintWords: Set<String> = emptySet(),
    hintHighlightColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFF2E6F5E)
): AnnotatedString {
    if ((!enabled && savedWords.isEmpty() && hintWords.isEmpty()) || text.isEmpty()) return buildAnnotatedString { append(text) }
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            if (text[i].isLetter()) {
                val start = i
                while (i < text.length && text[i].isLetter()) i++
                val word = text.substring(start, i)
                val lower = word.lowercase()
                val isSaved = savedWords.isNotEmpty() && lower in savedWords
                val isHinted = hintWords.isNotEmpty() && lower in hintWords
                val boldCount = if (enabled) EnglishHelper.bionicBoldCount(word.length) else 0
                val decoStyle = when {
                    isSaved -> SpanStyle(
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                        color = savedUnderlineColor
                    )
                    isHinted -> SpanStyle(
                        color = hintHighlightColor,
                        background = hintHighlightColor.copy(alpha = 0.12f)
                    )
                    else -> null
                }

                if (boldCount > 0) {
                    withStyle((decoStyle ?: SpanStyle()).copy(fontWeight = FontWeight.Bold)) {
                        append(word.substring(0, boldCount))
                    }
                    if (decoStyle != null) {
                        withStyle(decoStyle) {
                            append(word.substring(boldCount))
                        }
                    } else {
                        append(word.substring(boldCount))
                    }
                } else if (decoStyle != null) {
                    withStyle(decoStyle) {
                        append(word)
                    }
                } else {
                    append(word)
                }
            } else {
                append(text[i])
                i++
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreReadKeywordsSheet(
    chapterTitle: String,
    difficulty: String,
    keywords: List<DictionaryResult>,
    onPronounce: (String) -> Unit,
    onSaveWord: (DictionaryResult) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.School,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Chapter Prep",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = chapterTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when (difficulty) {
                        "Hard" -> MaterialTheme.colorScheme.errorContainer
                        "Medium" -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                ) {
                    Text(
                        text = difficulty,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "Key words from this chapter — preview them before reading for smoother flow!",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            if (keywords.isEmpty()) {
                Text(
                    text = "No hard offline dictionary words detected in this chapter — looks easy to read!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 380.dp)
                ) {
                    items(keywords, key = { it.word }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.word,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (item.hindiMeaning.isNotBlank()) {
                                        Text(
                                            text = item.hindiMeaning,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = item.definition,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onPronounce(item.word) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "Pronounce"
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onSaveWord(item)
                                        Toast.makeText(context, "Saved \"${item.word}\"", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BookmarkAdd,
                                        contentDescription = "Save to Vocabulary"
                                    )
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
fun ChapterRecapSheet(
    chapterTitle: String,
    recap: com.pustak.reader.data.learning.ChapterRecap,
    onDismiss: () -> Unit
) {
    val selectedAnswers = androidx.compose.runtime.remember(chapterTitle) {
        androidx.compose.runtime.mutableStateMapOf<Int, Int>()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "2-Minute Chapter Recap",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = chapterTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${recap.wordCount} words • ~${recap.readMinutes} min",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (recap.keyPoints.isNotEmpty()) {
                item {
                    Text(
                        text = "Key Moments",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(recap.keyPoints) { point ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "• $point",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            if (recap.questions.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Mini Comprehension Check",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(recap.questions.size) { qIdx ->
                    val q = recap.questions[qIdx]
                    val picked = selectedAnswers[qIdx]
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${qIdx + 1}. ${q.prompt}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            q.options.forEachIndexed { optIdx, opt ->
                                val isSelected = picked == optIdx
                                val isCorrect = optIdx == q.correctIndex
                                val bg = when {
                                    picked == null -> MaterialTheme.colorScheme.surface
                                    isCorrect -> androidx.compose.ui.graphics.Color(0xFF2E7D32).copy(alpha = 0.22f)
                                    isSelected -> MaterialTheme.colorScheme.errorContainer
                                    else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = bg,
                                    onClick = { if (picked == null) selectedAnswers[qIdx] = optIdx },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = opt,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            if (picked != null) {
                                Text(
                                    text = if (picked == q.correctIndex) "Sahi! ${q.explanation}" else "Sahi jawab: ${q.options.getOrNull(q.correctIndex).orEmpty()} — ${q.explanation}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

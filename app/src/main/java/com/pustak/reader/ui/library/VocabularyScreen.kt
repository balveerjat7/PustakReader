package com.pustak.reader.ui.library

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.data.dictionary.ExternalDictionaryLauncher
import com.pustak.reader.data.learning.EnglishHelper
import com.pustak.reader.data.learning.ReviewRating
import com.pustak.reader.data.local.VocabEntryEntity
import com.pustak.reader.data.prefs.CustomExternalDict
import com.pustak.reader.ui.reader.rememberTtsController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabularyScreen(
    entries: List<VocabEntryEntity>,
    defaultExternalDict: CustomExternalDict? = null,
    onBack: () -> Unit,
    onUpdateEntry: (VocabEntryEntity) -> Unit = {},
    onDelete: (VocabEntryEntity) -> Unit
) {
    val context = LocalContext.current
    val tts = rememberTtsController()
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingSentenceEntry by remember { mutableStateOf<VocabEntryEntity?>(null) }

    val masteredCount = remember(entries) { entries.count { it.masteryLevel >= 3 } }

    fun exportCsv() {
        if (entries.isEmpty()) {
            Toast.makeText(context, "No saved words to export", Toast.LENGTH_SHORT).show()
            return
        }
        val sb = StringBuilder()
        sb.appendLine("Word,Phonetic,PartOfSpeech,Hindi,Definition,ContextSentence,MySentence,MasteryLevel")
        entries.forEach { e ->
            fun csv(s: String) = "\"${s.replace("\"", "\"\"")}\""
            sb.appendLine(
                listOf(
                    csv(e.word),
                    csv(e.phonetic),
                    csv(e.partOfSpeech),
                    csv(e.hindiMeaning),
                    csv(e.definition),
                    csv(e.contextSentence),
                    csv(e.mySentence),
                    e.masteryLevel.toString()
                ).joinToString(",")
            )
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "PustakReader Vocabulary (${entries.size} words)")
            putExtra(Intent.EXTRA_TEXT, sb.toString())
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Export Vocabulary CSV / Anki"))
        }.onFailure {
            Toast.makeText(context, "No app available to share CSV", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Vocabulary", fontWeight = FontWeight.Bold)
                        if (entries.isNotEmpty()) {
                            Text(
                                text = "${entries.size} words • $masteredCount mastered",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (entries.isNotEmpty()) {
                        IconButton(onClick = { exportCsv() }) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Export CSV")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (entries.isNotEmpty()) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Words (${entries.size})", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Flashcards", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Quiz", maxLines = 1) }
                    )
                }
            }

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Words you save from the Dictionary while reading will appear here with context sentences, Flashcards, and MCQ Quiz.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (selectedTab == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        VocabWordCard(
                            entry = entry,
                            onPronounce = { tts.speakWord(entry.word, slow = false) },
                            onEditMySentence = { editingSentenceEntry = entry },
                            onExternalLookup = {
                                val def = defaultExternalDict
                                if (def != null) {
                                    ExternalDictionaryLauncher.launchCustomDictionary(context, def, entry.word)
                                } else {
                                    ExternalDictionaryLauncher.openExternalDictionary(context, entry.word)
                                }
                            },
                            onDelete = { onDelete(entry) }
                        )
                    }
                }
            } else if (selectedTab == 1) {
                FlashcardsTab(
                    entries = entries,
                    onPronounce = { word, slow -> tts.speakWord(word, slow) },
                    onRate = { entry, rating ->
                        val schedule = EnglishHelper.computeNextReview(entry.masteryLevel, rating)
                        onUpdateEntry(
                            entry.copy(
                                masteryLevel = schedule.masteryLevel,
                                nextReviewAt = schedule.nextReviewAt,
                                lastReviewedAt = System.currentTimeMillis()
                            )
                        )
                    }
                )
            } else {
                McqQuizTab(
                    entries = entries,
                    onPronounce = { word -> tts.speakWord(word, slow = false) }
                )
            }
        }
    }

    editingSentenceEntry?.let { entry ->
        var text by remember(entry.id) { mutableStateOf(entry.mySentence) }
        AlertDialog(
            onDismissRequest = { editingSentenceEntry = null },
            title = { Text("Practice: \"${entry.word}\"") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Write your own simple sentence") },
                    placeholder = { Text("Example: I was ${entry.word} to wake up early.") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateEntry(entry.copy(mySentence = text.trim()))
                        editingSentenceEntry = null
                        Toast.makeText(context, "Sentence saved!", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingSentenceEntry = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun VocabWordCard(
    entry: VocabEntryEntity,
    onPronounce: () -> Unit,
    onEditMySentence: () -> Unit,
    onExternalLookup: () -> Unit,
    onDelete: () -> Unit
) {
    val masteryLabel = when (entry.masteryLevel) {
        3 -> "Mastered"
        2 -> "Familiar"
        1 -> "Learning"
        else -> "New"
    }
    val masteryColor = when (entry.masteryLevel) {
        3 -> MaterialTheme.colorScheme.primaryContainer
        2 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = entry.word,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = masteryColor
                        ) {
                            Text(
                                text = masteryLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (entry.lookupCount > 1) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${entry.lookupCount}×",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    val meta = listOf(entry.phonetic, entry.partOfSpeech)
                        .filter { it.isNotBlank() }.joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onPronounce, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Pronounce", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onEditMySentence, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "My sentence", modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onExternalLookup, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "External Dict", modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove", modifier = Modifier.size(17.dp))
                }
            }
            val hasRealDefinition = entry.definition.isNotBlank() &&
                entry.definition != "Saved from reading context" &&
                entry.definition != "Online Hindi translation"
            if (hasRealDefinition) {
                Spacer(Modifier.height(6.dp))
                Text(entry.definition, style = MaterialTheme.typography.bodyMedium)
            }
            if (entry.hindiMeaning.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Hindi: ${entry.hindiMeaning}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
            if (entry.contextSentence.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "\"${entry.contextSentence}\"",
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
            if (entry.mySentence.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "My sentence: ${entry.mySentence}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Medium
                )
            }
            if (entry.sourceBookTitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "From: ${entry.sourceBookTitle}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FlashcardsTab(
    entries: List<VocabEntryEntity>,
    onPronounce: (String, Boolean) -> Unit,
    onRate: (VocabEntryEntity, ReviewRating) -> Unit
) {
    // True SRS queue: due review cards (nextReviewAt <= now) first, oldest due first
    val ordered = remember(entries.size) {
        val now = System.currentTimeMillis()
        entries.sortedWith(
            compareBy<VocabEntryEntity> { if (it.nextReviewAt <= now) 0 else 1 }
                .thenBy { it.nextReviewAt }
                .thenBy { it.masteryLevel }
        )
    }
    var currentIndex by remember { mutableIntStateOf(0) }
    var isFlipped by remember(currentIndex) { mutableStateOf(false) }

    val card = ordered.getOrNull(currentIndex % ordered.size.coerceAtLeast(1)) ?: return
    val verbForms = remember(card.word) { EnglishHelper.lookupVerbForms(card.word) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Card ${(currentIndex % ordered.size) + 1} of ${ordered.size}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isFlipped = !isFlipped }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = card.word,
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                if (card.phonetic.isNotBlank()) {
                    Text(
                        text = card.phonetic,
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onPronounce(card.word, false) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Listen")
                    }
                    OutlinedButton(onClick = { onPronounce(card.word, true) }) {
                        Text("Slow 0.6×")
                    }
                }

                Spacer(Modifier.height(18.dp))

                if (!isFlipped) {
                    if (card.contextSentence.isNotBlank()) {
                        Text(
                            text = "\"${card.contextSentence}\"",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Text(
                        text = "Tap card to reveal meaning",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    if (card.hindiMeaning.isNotBlank()) {
                        Text(
                            text = card.hindiMeaning,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    val hasRealDef = card.definition.isNotBlank() &&
                        card.definition != "Saved from reading context" &&
                        card.definition != "Online Hindi translation"
                    if (hasRealDef) {
                        Text(
                            text = card.definition,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                    } else if (card.contextSentence.isNotBlank()) {
                        Text(
                            text = "\"${card.contextSentence}\"",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        )
                    }
                    if (verbForms != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Forms: ${verbForms.display()}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (card.mySentence.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "My example: ${card.mySentence}",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        if (isFlipped) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onRate(card, ReviewRating.HARD)
                        currentIndex++
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Hard") }
                Button(
                    onClick = {
                        onRate(card, ReviewRating.GOOD)
                        currentIndex++
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Good") }
                Button(
                    onClick = {
                        onRate(card, ReviewRating.EASY)
                        currentIndex++
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.weight(1f)
                ) { Text("Easy") }
            }
        } else {
            Button(
                onClick = { isFlipped = true },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Show Answer") }
        }
    }
}

@Composable
private fun McqQuizTab(
    entries: List<VocabEntryEntity>,
    onPronounce: (String) -> Unit
) {
    if (entries.size < 2) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Save at least 2 words to unlock the 4-option Meaning Quiz!",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    var quizRound by remember { mutableIntStateOf(0) }
    val questions = remember(entries, quizRound) {
        entries.shuffled().take(10)
    }
    var currentIndex by remember(quizRound) { mutableIntStateOf(0) }
    var score by remember(quizRound) { mutableIntStateOf(0) }
    var selectedOption by remember(quizRound, currentIndex) { mutableStateOf<String?>(null) }

    if (currentIndex >= questions.size) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Quiz Complete!",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Score: $score / ${questions.size}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { quizRound++ }) {
                Text("Play Again")
            }
        }
        return
    }

    val current = questions[currentIndex]
    val correctAnswer = remember(current.id) {
        current.hindiMeaning.substringBefore('/').substringBefore(',').trim()
            .ifBlank { current.definition.take(55) }
    }
    val fallbackPool = remember {
        listOf("खुशी", "साहस", "शांत", "रहस्य", "तेज़ी से", "बहादुरी")
    }
    val options = remember(current.id, entries) {
        val others = entries
            .filter { it.id != current.id }
            .map {
                it.hindiMeaning.substringBefore('/').substringBefore(',').trim()
                    .ifBlank { it.definition.take(55) }
            }
            .filter { it.isNotBlank() && !it.equals(correctAnswer, ignoreCase = true) }
            .distinct()
            .shuffled()
            .take(3)
        val combined = (listOf(correctAnswer) + others + fallbackPool)
            .distinct()
            .take(4)
        combined.shuffled()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Question ${currentIndex + 1} / ${questions.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Score: $score",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = current.word,
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold
                    )
                    if (current.phonetic.isNotBlank()) {
                        Text(
                            text = current.phonetic,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { onPronounce(current.word) }) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Pronounce")
                }
            }
        }

        options.forEach { opt ->
            val isCorrect = opt == correctAnswer
            val isSelected = selectedOption == opt
            val bg = when {
                selectedOption == null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                isCorrect -> androidx.compose.ui.graphics.Color(0xFF2E7D32).copy(alpha = 0.24f)
                isSelected -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bg,
                onClick = {
                    if (selectedOption == null) {
                        selectedOption = opt
                        if (isCorrect) score++
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = opt,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }

        if (selectedOption != null) {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { currentIndex++ },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (currentIndex < questions.lastIndex) "Next Question" else "See Score")
            }
        }
    }
}


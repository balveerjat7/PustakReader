package com.pustak.reader.ui.reader

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Lightweight offline Android TextToSpeech controller supporting:
 * - Instant word pronunciation (normal 1.0x and slow 0.6x)
 * - Sentence-by-sentence Read Aloud with Play/Pause/Next/Prev
 * - Shadowing Mode (pauses 2.5s after each sentence so the learner can repeat aloud)
 */
class TtsController(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var isReady by mutableStateOf(false)
    private var initFailed by mutableStateOf(false)
    private var pendingWord: Pair<String, Boolean>? = null
    private var pendingSentences: Triple<List<String>, Int, Float>? = null

    var isPlaying by mutableStateOf(false)
        private set
    var currentSentenceIndex by mutableIntStateOf(0)
        private set
    var currentSentenceText by mutableStateOf("")
        private set
    var totalSentences by mutableIntStateOf(0)
        private set
    var shadowingMode by mutableStateOf(false)
    var speechRate by mutableStateOf(0.9f)

    private var queueSentences: List<String> = emptyList()
    private val nextRunnable = Runnable {
        if (isPlaying) {
            speakCurrentSentence()
        }
    }

    init {
        tts = TextToSpeech(appContext) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@post
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                    engine.setAudioAttributes(attrs)

                    val preferredLocales = listOf(
                        Locale.forLanguageTag("en-IN"),
                        Locale.US,
                        Locale.UK,
                        Locale.getDefault()
                    )
                    for (loc in preferredLocales) {
                        val res = engine.setLanguage(loc)
                        if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                            break
                        }
                    }

                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == "sentence_play" && isPlaying) {
                                mainHandler.post {
                                    if (!isPlaying) return@post
                                    if (currentSentenceIndex < queueSentences.lastIndex) {
                                        currentSentenceIndex++
                                        val delayMs = if (shadowingMode) 2500L else 180L
                                        mainHandler.postDelayed(nextRunnable, delayMs)
                                    } else {
                                        stop()
                                    }
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId == "sentence_play") {
                                mainHandler.post { stop() }
                            }
                        }
                    })
                    isReady = true
                    initFailed = false

                    // Flush any queued word or Read Aloud request tapped during initialization
                    pendingWord?.let { (w, slow) ->
                        pendingWord = null
                        speakWord(w, slow)
                    }
                    pendingSentences?.let { (list, start, rate) ->
                        pendingSentences = null
                        startReadAloud(list, start, rate)
                    }
                } else {
                    initFailed = true
                    Toast.makeText(
                        appContext,
                        "Text-to-Speech unavailable. Check Google Speech Services in phone settings.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun speakWord(word: String, slow: Boolean = false) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        if (!isReady) {
            if (initFailed) {
                Toast.makeText(appContext, "Speech engine not available on this device.", Toast.LENGTH_SHORT).show()
            } else {
                pendingWord = clean to slow
            }
            return
        }
        mainHandler.removeCallbacks(nextRunnable)
        isPlaying = false
        tts?.setSpeechRate(if (slow) 0.58f else 0.95f)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "word_pronounce")
    }

    fun startReadAloud(sentences: List<String>, startIndex: Int = 0, rate: Float = speechRate) {
        if (sentences.isEmpty()) return
        if (!isReady) {
            if (initFailed) {
                Toast.makeText(appContext, "Speech engine not available on this device.", Toast.LENGTH_SHORT).show()
            } else {
                pendingSentences = Triple(sentences, startIndex, rate)
            }
            return
        }
        queueSentences = sentences
        totalSentences = sentences.size
        currentSentenceIndex = startIndex.coerceIn(0, sentences.lastIndex)
        speechRate = rate.coerceIn(0.6f, 1.5f)
        isPlaying = true
        speakCurrentSentence()
    }

    fun togglePlayPause(sentences: List<String>) {
        if (isPlaying) {
            pause()
        } else {
            val activeList = if (queueSentences.isNotEmpty()) queueSentences else sentences
            startReadAloud(activeList, currentSentenceIndex, speechRate)
        }
    }

    fun pause() {
        isPlaying = false
        mainHandler.removeCallbacks(nextRunnable)
        tts?.stop()
    }

    fun nextSentence() {
        if (queueSentences.isEmpty()) return
        mainHandler.removeCallbacks(nextRunnable)
        currentSentenceIndex = (currentSentenceIndex + 1).coerceAtMost(queueSentences.lastIndex)
        if (isPlaying) speakCurrentSentence() else currentSentenceText = queueSentences[currentSentenceIndex]
    }

    fun prevSentence() {
        if (queueSentences.isEmpty()) return
        mainHandler.removeCallbacks(nextRunnable)
        currentSentenceIndex = (currentSentenceIndex - 1).coerceAtLeast(0)
        if (isPlaying) speakCurrentSentence() else currentSentenceText = queueSentences[currentSentenceIndex]
    }

    fun updateRate(newRate: Float) {
        speechRate = newRate.coerceIn(0.6f, 1.5f)
        tts?.setSpeechRate(speechRate)
    }

    fun stop() {
        isPlaying = false
        mainHandler.removeCallbacks(nextRunnable)
        currentSentenceText = ""
        currentSentenceIndex = 0
        totalSentences = 0
        queueSentences = emptyList()
        tts?.stop()
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun speakCurrentSentence() {
        val text = queueSentences.getOrNull(currentSentenceIndex) ?: return stop()
        currentSentenceText = text
        tts?.setSpeechRate(speechRate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sentence_play")
    }
}

@Composable
fun rememberTtsController(): TtsController {
    val context = LocalContext.current
    val controller = remember { TtsController(context) }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}

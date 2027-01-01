package com.pustak.reader.ui.reader

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pustak.reader.data.book.EpubChapterRef
import com.pustak.reader.data.prefs.ReaderFontFamily
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.ui.theme.toPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile

private const val VIRTUAL_HOST = "epub.pustak.local"
private const val VIRTUAL_ORIGIN = "https://$VIRTUAL_HOST"

private data class FootnotePopupData(
    val title: String,
    val content: String,
    val targetChapterIndex: Int? = null,
    val targetFragment: String? = null
)

private data class ZoomImageData(
    val bitmap: Bitmap,
    val altText: String
)

private data class LinkBackPoint(
    val chapterIndex: Int,
    val scrollY: Int
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubWebView(
    epubFile: File,
    chapterHref: String,
    chapters: List<EpubChapterRef>,
    settings: ReaderSettings,
    initialScrollFraction: Float = 0f,
    hindiHintsJson: String = "{}",
    savedWordsJson: String = "[]",
    paragraphHindiJson: String = "{}",
    highlightsJson: String = "[]",
    onScrollProgressChanged: (Float) -> Unit = {},
    onTap: () -> Unit,
    onSelectionChanged: (String) -> Unit,
    onSelectionContextChanged: (String) -> Unit = {},
    onNavigateChapter: (Int) -> Unit,
    onSwipeChapter: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = settings.themeMode.toPalette()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val zipFile = remember(epubFile.absolutePath) {
        runCatching { ZipFile(epubFile) }.getOrNull()
    }

    var footnotePopup by remember { mutableStateOf<FootnotePopupData?>(null) }
    var zoomImage by remember { mutableStateOf<ZoomImageData?>(null) }
    var pendingFragment by remember { mutableStateOf<String?>(null) }
    var pendingRestoreScrollY by remember { mutableIntStateOf(-1) }
    var pendingInitialFraction by remember { mutableFloatStateOf(initialScrollFraction.coerceIn(0f, 1f)) }
    var jumpBackPoint by remember { mutableStateOf<LinkBackPoint?>(null) }

    val currentChapterIndex = remember(chapterHref, chapters) {
        val clean = chapterHref.substringBefore('#').removePrefix("/")
        chapters.firstOrNull { ch ->
            ch.href.substringBefore('#').removePrefix("/").equals(clean, ignoreCase = true)
        }?.index ?: 0
    }

    DisposableEffect(zipFile) {
        onDispose {
            runCatching {
                webViewRef?.apply {
                    stopLoading()
                    clearHistory()
                    removeAllViews()
                    destroy()
                }
                webViewRef = null
            }
            runCatching { zipFile?.close() }
        }
    }

    val cssString = remember(settings, palette) {
        buildReaderCss(
            settings = settings,
            bgArgb = palette.background.toArgb(),
            textArgb = palette.text.toArgb(),
            mutedArgb = palette.mutedText.toArgb(),
            accentArgb = palette.accent.toArgb(),
            dividerArgb = palette.divider.toArgb(),
            surfaceArgb = palette.surface.toArgb(),
            isDark = palette.isDark
        )
    }
    val latestSettings by rememberUpdatedState(settings)
    val latestHindiHintsJson by rememberUpdatedState(hindiHintsJson.ifBlank { "{}" })
    val latestSavedWordsJson by rememberUpdatedState(savedWordsJson.ifBlank { "[]" })
    val latestParagraphHindiJson by rememberUpdatedState(paragraphHindiJson.ifBlank { "{}" })
    val latestHighlightsJson by rememberUpdatedState(highlightsJson.ifBlank { "[]" })
    val latestCssString by rememberUpdatedState(cssString)
    val latestChapterIndex by rememberUpdatedState(currentChapterIndex)
    val latestChapters by rememberUpdatedState(chapters)
    val latestZipFile by rememberUpdatedState(zipFile)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnSelectionChanged by rememberUpdatedState(onSelectionChanged)
    val latestOnSelectionContextChanged by rememberUpdatedState(onSelectionContextChanged)
    val latestOnNavigateChapter by rememberUpdatedState(onNavigateChapter)
    val latestOnSwipeChapter by rememberUpdatedState(onSwipeChapter)
    val latestOnScrollProgressChanged by rememberUpdatedState(onScrollProgressChanged)

    // Re-inject CSS whenever user adjusts theme, font size, font family, spacing, or margins
    LaunchedEffect(webViewRef, cssString) {
        val wv = webViewRef ?: return@LaunchedEffect
        val escapedCss = cssString
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\r", " ")
            .replace("\n", " ")
        wv.evaluateJavascript(
            """
            (function() {
                var style = document.getElementById('pustak-reader-style');
                if (!style) {
                    style = document.createElement('style');
                    style.id = 'pustak-reader-style';
                    document.head.appendChild(style);
                }
                style.innerHTML = '$escapedCss';
            })();
            """.trimIndent(),
            null
        )
    }

    // Reload chapter when Bionic Reading or Inline Hindi Hints toggles change
    val cleanChapterPath = chapterHref.substringBefore('#').removePrefix("/")
    val chapterUrl = "$VIRTUAL_ORIGIN/$cleanChapterPath"

    LaunchedEffect(
        webViewRef,
        settings.bionicReadingEnabled,
        settings.inlineHindiHintsEnabled,
        settings.tapToRevealHindiHints,
        settings.savedWordsUnderlineEnabled,
        hindiHintsJson,
        savedWordsJson
    ) {
        val wv = webViewRef ?: return@LaunchedEffect
        val bionicFlag = if (settings.bionicReadingEnabled) "true" else "false"
        val hintsFlag = if (settings.inlineHindiHintsEnabled) "true" else "false"
        val revealFlag = if (settings.tapToRevealHindiHints) "true" else "false"
        val safeHints = hindiHintsJson.ifBlank { "{}" }
        val activeSaved = if (settings.savedWordsUnderlineEnabled) savedWordsJson.ifBlank { "[]" } else "[]"
        val safeHighlights = latestHighlightsJson
        wv.evaluateJavascript(
            "if (window.pustakApplyLearning) window.pustakApplyLearning($bionicFlag, $hintsFlag, $revealFlag, $safeHints, $activeSaved); if (window.pustakApplyHighlights) window.pustakApplyHighlights($safeHighlights);",
            null
        )
    }

    LaunchedEffect(webViewRef, highlightsJson) {
        val wv = webViewRef ?: return@LaunchedEffect
        val safeHighlights = highlightsJson.ifBlank { "[]" }
        wv.evaluateJavascript(
            "if (window.pustakApplyHighlights) window.pustakApplyHighlights($safeHighlights);",
            null
        )
    }

    LaunchedEffect(webViewRef, settings.paragraphHindiEnabled, paragraphHindiJson) {
        val wv = webViewRef ?: return@LaunchedEffect
        val paraFlag = if (settings.paragraphHindiEnabled) "true" else "false"
        val safePara = paragraphHindiJson.ifBlank { "{}" }
        wv.evaluateJavascript(
            "if (window.pustakSetParagraphHindi) window.pustakSetParagraphHindi($paraFlag, $safePara);",
            null
        )
    }

    LaunchedEffect(webViewRef, chapterUrl) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (wv.url?.substringBefore('#') != chapterUrl) {
            latestOnSelectionChanged("")
            wv.loadUrl(chapterUrl)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(palette.background.toArgb())
                    this.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        builtInZoomControls = false
                        displayZoomControls = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        textZoom = 100
                    }

                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onSelection(text: String) {
                                post {
                                    latestOnSelectionChanged(text.trim())
                                    if (text.trim().isEmpty()) latestOnSelectionContextChanged("")
                                }
                            }

                            @JavascriptInterface
                            fun onSelectionWithContext(text: String, sentence: String) {
                                post {
                                    latestOnSelectionChanged(text.trim())
                                    latestOnSelectionContextChanged(sentence.trim())
                                }
                            }

                            @JavascriptInterface
                            fun onTapPage() {
                                post { latestOnTap() }
                            }

                            @JavascriptInterface
                            fun onSwipeChapter(delta: Int) {
                                post { latestOnSwipeChapter(delta) }
                            }

                            @JavascriptInterface
                            fun onScrollProgress(fraction: Float) {
                                post { latestOnScrollProgressChanged(fraction.coerceIn(0f, 1f)) }
                            }

                            @JavascriptInterface
                            fun onFootnote(label: String, text: String) {
                                post {
                                    val cleanText = text.trim()
                                    if (cleanText.isNotBlank()) {
                                        footnotePopup = FootnotePopupData(
                                            title = label.ifBlank { "Footnote" },
                                            content = cleanText
                                        )
                                    }
                                }
                            }

                            @JavascriptInterface
                            fun onImageClick(srcUrl: String, altText: String) {
                                val zip = latestZipFile ?: return
                                scope.launch {
                                    val bmp = withContext(Dispatchers.IO) {
                                        val parsedPath = Uri.decode(
                                            Uri.parse(srcUrl).path?.removePrefix("/").orEmpty()
                                        )
                                        val entry = findEntry(zip, parsedPath) ?: return@withContext null
                                        val bytes = readEntryBytesLimited(zip, entry, MAX_MEDIA_ENTRY_BYTES)
                                            ?: return@withContext null
                                        decodeSampledBitmap(bytes, maxDimension = 1800)
                                    }
                                    if (bmp != null) {
                                        zoomImage = ZoomImageData(bmp, altText.trim())
                                    }
                                }
                            }
                        },
                        "PustakBridge"
                    )

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url ?: return null
                            if (reqUrl.host != VIRTUAL_HOST) {
                                // Block all external network calls (tracking pixels, remote scripts, etc.)
                                return WebResourceResponse(
                                    "text/plain",
                                    "UTF-8",
                                    403,
                                    "Blocked",
                                    emptyMap(),
                                    ByteArrayInputStream(ByteArray(0))
                                )
                            }
                            val rawPath = Uri.decode(reqUrl.path?.removePrefix("/").orEmpty())
                            if (rawPath == "__pustak_custom_font__" && latestSettings.customFontPath.isNotBlank()) {
                                val fontFile = File(latestSettings.customFontPath)
                                if (fontFile.exists() && fontFile.length() in 1..MAX_MEDIA_ENTRY_BYTES) {
                                    val fontMime = guessMimeType(fontFile.name)
                                    val fontBytes = runCatching { fontFile.readBytes() }.getOrNull()
                                    if (fontBytes != null) {
                                        return WebResourceResponse(fontMime, null, ByteArrayInputStream(fontBytes))
                                    }
                                }
                                return null
                            }
                            val zip = latestZipFile ?: return null
                            val entry = findEntry(zip, rawPath) ?: return null

                            val mimeType = guessMimeType(entry.name)
                            val isTextResource = mimeType == "text/html" ||
                                mimeType == "application/xhtml+xml" ||
                                mimeType.startsWith("text/") ||
                                mimeType.contains("css")
                            val limit = if (isTextResource) MAX_TEXT_ENTRY_BYTES else MAX_MEDIA_ENTRY_BYTES
                            val bytes = readEntryBytesLimited(zip, entry, limit) ?: return null

                            if (mimeType == "text/html" || mimeType == "application/xhtml+xml") {
                                val html = injectBridgeAndCss(String(bytes, Charsets.UTF_8), latestCssString)
                                return WebResourceResponse(
                                    "text/html",
                                    "UTF-8",
                                    ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
                                )
                            }

                            return WebResourceResponse(
                                mimeType,
                                if (isTextResource) "UTF-8" else null,
                                ByteArrayInputStream(bytes)
                            )
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val reqUrl = request?.url ?: return false
                            val scheme = reqUrl.scheme?.lowercase().orEmpty()

                            // Open external web links in system browser only on explicit user gesture
                            if ((scheme == "http" || scheme == "https") && reqUrl.host != VIRTUAL_HOST) {
                                if (request.isForMainFrame && request.hasGesture()) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, reqUrl).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                }
                                return true
                            }

                            if (reqUrl.host == VIRTUAL_HOST) {
                                val targetPath = Uri.decode(reqUrl.path?.removePrefix("/").orEmpty()).substringBefore('#')
                                val fragment = reqUrl.fragment?.takeIf { it.isNotBlank() }
                                val targetFile = targetPath.substringAfterLast('/')
                                val curChapters = latestChapters
                                val curIndex = latestChapterIndex
                                val matchedChapter = curChapters.firstOrNull { ch ->
                                    val chPath = ch.href.substringBefore('#').removePrefix("/")
                                    chPath.equals(targetPath, ignoreCase = true) ||
                                        chPath.substringAfterLast('/').equals(targetFile, ignoreCase = true)
                                }

                                // Cross-chapter footnote popup preview on Dispatchers.IO
                                if (matchedChapter != null && fragment != null && isFootnoteFragment(fragment)) {
                                    val zip = latestZipFile
                                    if (zip != null) {
                                        val savedScrollY = view?.scrollY ?: 0
                                        scope.launch {
                                            val noteText = withContext(Dispatchers.IO) {
                                                extractFootnoteFromZip(zip, matchedChapter.href, fragment)
                                            }
                                            if (!noteText.isNullOrBlank()) {
                                                footnotePopup = FootnotePopupData(
                                                    title = "Note",
                                                    content = noteText,
                                                    targetChapterIndex = matchedChapter.index,
                                                    targetFragment = fragment
                                                )
                                            } else {
                                                jumpBackPoint = LinkBackPoint(curIndex, savedScrollY)
                                                pendingFragment = fragment
                                                latestOnNavigateChapter(matchedChapter.index)
                                            }
                                        }
                                        return true
                                    }
                                }

                                // Same-chapter anchor link: save jump-back point & scroll smoothly
                                if (matchedChapter != null && matchedChapter.index == curIndex && fragment != null) {
                                    jumpBackPoint = LinkBackPoint(curIndex, view?.scrollY ?: 0)
                                    view?.scrollToFragment(fragment)
                                    return true
                                }

                                // Cross-chapter internal link: save jump-back point & navigate with target fragment
                                if (matchedChapter != null) {
                                    jumpBackPoint = LinkBackPoint(curIndex, view?.scrollY ?: 0)
                                    pendingFragment = fragment
                                    latestOnNavigateChapter(matchedChapter.index)
                                    return true
                                }
                            }
                            return false
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(INJECTED_INTERACTION_JS, null)
                            val curSettings = latestSettings
                            val bionicFlag = if (curSettings.bionicReadingEnabled) "true" else "false"
                            val hintsFlag = if (curSettings.inlineHindiHintsEnabled) "true" else "false"
                            val revealFlag = if (curSettings.tapToRevealHindiHints) "true" else "false"
                            val activeSaved = if (curSettings.savedWordsUnderlineEnabled) latestSavedWordsJson else "[]"
                            val hintsJson = latestHindiHintsJson
                            view?.evaluateJavascript(
                                "if (window.pustakApplyLearning) window.pustakApplyLearning($bionicFlag, $hintsFlag, $revealFlag, $hintsJson, $activeSaved);",
                                null
                            )
                            val paraFlag = if (curSettings.paragraphHindiEnabled) "true" else "false"
                            val paraJson = latestParagraphHindiJson
                            val hlJson = latestHighlightsJson
                            view?.evaluateJavascript(
                                "if (window.pustakSetParagraphHindi) window.pustakSetParagraphHindi($paraFlag, $paraJson); if (window.pustakApplyHighlights) window.pustakApplyHighlights($hlJson);",
                                null
                            )

                            // Restore scroll position after "Back to previous spot", anchor jump, or saved progress
                            if (pendingRestoreScrollY >= 0) {
                                val targetY = pendingRestoreScrollY
                                pendingRestoreScrollY = -1
                                view?.postDelayed({ view.scrollTo(0, targetY) }, 120L)
                            } else if (!pendingFragment.isNullOrBlank()) {
                                val frag = pendingFragment!!
                                pendingFragment = null
                                view?.postDelayed({ view.scrollToFragment(frag) }, 150L)
                            } else if (pendingInitialFraction > 0.01f) {
                                val frac = pendingInitialFraction
                                pendingInitialFraction = 0f
                                view?.postDelayed({
                                    view.evaluateJavascript(
                                        """
                                        (function() {
                                            var maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                                            window.scrollTo(0, Math.round(maxScroll * $frac));
                                        })();
                                        """.trimIndent(),
                                        null
                                    )
                                }, 180L)
                            }
                        }
                    }

                    webViewRef = this
                    loadUrl(chapterUrl)
                }
            },
            update = { wv ->
                wv.setBackgroundColor(palette.background.toArgb())
            }
        )

        // Floating "Back" chip after following an internal link
        jumpBackPoint?.let { backPoint ->
            AssistChip(
                onClick = {
                    jumpBackPoint = null
                    if (backPoint.chapterIndex == latestChapterIndex) {
                        webViewRef?.scrollTo(0, backPoint.scrollY)
                    } else {
                        pendingRestoreScrollY = backPoint.scrollY
                        latestOnNavigateChapter(backPoint.chapterIndex)
                    }
                },
                label = { Text("Back to Ch. ${backPoint.chapterIndex + 1}") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 14.dp, top = 86.dp)
            )
        }
    }

    // Footnote Popup Dialog
    footnotePopup?.let { note ->
        AlertDialog(
            onDismissRequest = { footnotePopup = null },
            title = {
                Text(
                    text = note.title,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = note.content,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { footnotePopup = null }) {
                    Text("Close")
                }
            },
            dismissButton = {
                if (note.targetChapterIndex != null && note.targetFragment != null) {
                    TextButton(
                        onClick = {
                            jumpBackPoint = LinkBackPoint(latestChapterIndex, webViewRef?.scrollY ?: 0)
                            pendingFragment = note.targetFragment
                            latestOnNavigateChapter(note.targetChapterIndex)
                            footnotePopup = null
                        }
                    ) {
                        Text("Go to Note")
                    }
                }
            }
        )
    }

    // Full-screen Pinch-to-Zoom Image Viewer Dialog
    zoomImage?.let { img ->
        ImageZoomDialog(
            data = img,
            onDismiss = { zoomImage = null }
        )
    }
}

@Composable
private fun ImageZoomDialog(
    data: ZoomImageData,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        if (nextScale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
        ) {
            Image(
                bitmap = data.bitmap.asImageBitmap(),
                contentDescription = data.altText,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    }
            )

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(18.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close image viewer",
                    tint = Color.White
                )
            }

            if (data.altText.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = data.altText,
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                    )
                }
            } else {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "Pinch or double-tap to zoom",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 20.dp)
                )
            }
        }
    }
}

private fun WebView.scrollToFragment(fragment: String) {
    val safeId = fragment.replace("\\", "\\\\").replace("'", "\\'")
    evaluateJavascript(
        """
        (function() {
            var el = document.getElementById('$safeId') || document.querySelector('a[name="$safeId"]');
            if (el) {
                el.scrollIntoView({ behavior: 'smooth', block: 'start' });
            }
        })();
        """.trimIndent(),
        null
    )
}

private fun findEntry(zip: ZipFile, rawPath: String): java.util.zip.ZipEntry? {
    val decoded = runCatching { Uri.decode(rawPath) }.getOrDefault(rawPath)
    return zip.getEntry(rawPath)
        ?: zip.getEntry(decoded)
        ?: zip.entries().asSequence().firstOrNull {
            it.name.equals(rawPath, ignoreCase = true) ||
                it.name.equals(decoded, ignoreCase = true) ||
                it.name.endsWith("/$rawPath", ignoreCase = true) ||
                it.name.endsWith("/$decoded", ignoreCase = true)
        }
}

private fun isFootnoteFragment(fragment: String): Boolean {
    val lower = fragment.lowercase()
    return lower.startsWith("fn") ||
        lower.startsWith("note") ||
        lower.startsWith("ftn") ||
        lower.startsWith("en") ||
        lower.startsWith("endnote") ||
        lower.contains("footnote")
}

private fun extractFootnoteFromZip(zip: ZipFile, chapterHref: String, fragment: String): String? {
    val cleanHref = chapterHref.substringBefore('#').removePrefix("/")
    val entry = findEntry(zip, cleanHref) ?: return null
    val html = runCatching { zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() } }
        .getOrNull() ?: return null
    val escaped = Regex.escape(fragment)
    val blockRegex = Regex("(?is)<(?:aside|div|p|li|dd|span)[^>]*(?:id|name)=[\"']$escaped[\"'][^>]*>(.*?)</(?:aside|div|p|li|dd|span)>")
    val match = blockRegex.find(html) ?: return null
    return match.groupValues[1]
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("\\s+"), " ")
        .trim()
        .takeIf { it.isNotBlank() }
}

private val INJECTED_INTERACTION_JS = """
(function() {
    if (window.__pustakBound) return;
    window.__pustakBound = true;

    // Wrap wide tables in scrollable containers for clean mobile reading
    document.querySelectorAll('table').forEach(function(table) {
        if (table.parentElement && table.parentElement.classList.contains('pustak-table-wrap')) return;
        var wrap = document.createElement('div');
        wrap.className = 'pustak-table-wrap';
        table.parentNode.insertBefore(wrap, table);
        wrap.appendChild(table);
    });

    function pustakGetSelectionSentence(sel, txt) {
        try {
            if (!sel || !sel.anchorNode || !txt) return '';
            var el = sel.anchorNode.nodeType === 1 ? sel.anchorNode : sel.anchorNode.parentElement;
            if (!el) return '';
            var blk = el.closest ? el.closest('p, li, blockquote, h1, h2, h3, h4, td, dd, div') : el;
            if (!blk) return '';
            var clone = blk.cloneNode(true);
            clone.querySelectorAll('.pustak-hindi-gloss, .pustak-para-hindi').forEach(function(g) { g.remove(); });
            var full = (clone.textContent || '').replace(/\s+/g, ' ').trim();
            if (!full) return '';
            var parts = full.split(/(?<=[.!?।])\s+/);
            var low = txt.toLowerCase();
            for (var i = 0; i < parts.length; i++) {
                if (parts[i].toLowerCase().indexOf(low) !== -1) {
                    return parts[i].slice(0, 260);
                }
            }
            return full.slice(0, 260);
        } catch (err) { return ''; }
    }

    // Selection change listener -> floating Lookup pill + pure-English context sentence
    var selTimer = null;
    document.addEventListener('selectionchange', function() {
        clearTimeout(selTimer);
        selTimer = setTimeout(function() {
            var sel = window.getSelection();
            var txt = sel ? sel.toString().trim() : '';
            if (txt && window.PustakBridge && PustakBridge.onSelectionWithContext) {
                PustakBridge.onSelectionWithContext(txt, pustakGetSelectionSentence(sel, txt));
            } else {
                PustakBridge.onSelection(txt);
            }
        }, 140);
    });

    // Debounced scroll progress listener -> auto-save reading position within chapter
    var scrollTimer = null;
    window.addEventListener('scroll', function() {
        clearTimeout(scrollTimer);
        scrollTimer = setTimeout(function() {
            var maxScroll = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
            var frac = Math.min(1, Math.max(0, window.scrollY / maxScroll));
            if (window.PustakBridge && PustakBridge.onScrollProgress) {
                PustakBridge.onScrollProgress(frac);
            }
        }, 600);
    }, { passive: true });

    // Smart horizontal swipe -> next/previous chapter
    // Skips multi-touch, active text selection, tables, code blocks, images, and links
    var touchStartX = 0, touchStartY = 0, touchStartTime = 0, ignoreSwipe = false;
    document.addEventListener('touchstart', function(e) {
        if (!e.touches || e.touches.length !== 1) {
            ignoreSwipe = true;
            return;
        }
        var target = e.target;
        var sel = window.getSelection();
        if (sel && sel.toString().trim().length > 0) {
            ignoreSwipe = true;
            return;
        }
        if (target && target.closest && target.closest('.pustak-table-wrap, table, pre, a, img, .pustak-hindi-gloss')) {
            ignoreSwipe = true;
            return;
        }
        ignoreSwipe = false;
        touchStartX = e.touches[0].clientX;
        touchStartY = e.touches[0].clientY;
        touchStartTime = Date.now();
    }, { passive: true });

    document.addEventListener('touchend', function(e) {
        if (ignoreSwipe || !e.changedTouches || e.changedTouches.length !== 1) return;
        var dx = e.changedTouches[0].clientX - touchStartX;
        var dy = e.changedTouches[0].clientY - touchStartY;
        var dt = Date.now() - touchStartTime;
        var sel = window.getSelection();
        if (sel && sel.toString().trim().length > 0) return;
        if (Math.abs(dx) > 95 && Math.abs(dx) > Math.abs(dy) * 1.8 && dt < 550) {
            PustakBridge.onSwipeChapter(dx < 0 ? 1 : -1);
        }
    }, { passive: true });

    function isFootnoteLink(a) {
        if (!a) return false;
        var href = (a.getAttribute('href') || '').toLowerCase();
        var epubType = (a.getAttribute('epub:type') || '').toLowerCase();
        var role = (a.getAttribute('role') || '').toLowerCase();
        var cls = (a.getAttribute('class') || '').toLowerCase();
        if (epubType.indexOf('noteref') !== -1 || role === 'doc-noteref') return true;
        if (cls.indexOf('footnote') !== -1 || cls.indexOf('noteref') !== -1 || cls.indexOf('endnote') !== -1) return true;
        if (href.charAt(0) === '#') {
            var id = href.substring(1);
            if (/^(fn|note|ftn|en|endnote|ref)/.test(id)) return true;
        }
        if (a.closest && a.closest('sup')) return true;
        return false;
    }

    function pustakCleanParaKey(el) {
        var clone = el.cloneNode(true);
        clone.querySelectorAll('.pustak-hindi-gloss, .pustak-para-hindi').forEach(function(g) { g.remove(); });
        return (clone.textContent || '').toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 45);
    }

    document.addEventListener('click', function(e) {
        // 0. Tap-to-reveal Hindi hint toggle (doesn't toggle reading chrome)
        var gloss = e.target && e.target.closest ? e.target.closest('.pustak-hindi-gloss') : null;
        if (gloss) {
            e.preventDefault();
            e.stopPropagation();
            gloss.classList.toggle('revealed');
            return;
        }

        // 1. Image tap -> full-screen pinch-to-zoom viewer
        var img = e.target && e.target.closest ? e.target.closest('img') : null;
        if (img && img.src) {
            e.preventDefault();
            e.stopPropagation();
            PustakBridge.onImageClick(img.currentSrc || img.src, img.alt || '');
            return;
        }

        // 2. Same-page footnote popup
        var a = e.target && e.target.closest ? e.target.closest('a') : null;
        if (a) {
            var href = a.getAttribute('href') || '';
            if (isFootnoteLink(a) && href.charAt(0) === '#') {
                var targetId = decodeURIComponent(href.substring(1));
                var el = document.getElementById(targetId) || document.querySelector('a[name="' + targetId + '"]');
                if (el) {
                    var noteText = (el.innerText || el.textContent || '').trim();
                    if (noteText.length > 0) {
                        e.preventDefault();
                        e.stopPropagation();
                        PustakBridge.onFootnote('Footnote ' + (a.innerText || '').trim(), noteText);
                        return;
                    }
                }
            }
            return;
        }

        // 3. Normal page tap -> toggle reading chrome
        var sel = window.getSelection();
        if (sel && sel.toString().trim().length > 0) return;
        PustakBridge.onTapPage();
    });

    function pustakUnwrapHighlights() {
        var marks = Array.prototype.slice.call(document.querySelectorAll('mark.pustak-highlight'));
        var parents = [];
        for (var i = 0; i < marks.length; i++) {
            var m = marks[i];
            var p = m.parentNode;
            if (!p) continue;
            if (parents.indexOf(p) === -1) parents.push(p);
            while (m.firstChild) {
                p.insertBefore(m.firstChild, m);
            }
            p.removeChild(m);
        }
        for (var j = 0; j < parents.length; j++) {
            try { parents[j].normalize(); } catch (e) {}
        }
    }

    function pustakHexToRgb(hex) {
        if (!hex || typeof hex !== 'string') return [255, 224, 130];
        var clean = hex.replace('#', '').trim();
        if (clean.length === 8) clean = clean.slice(2);
        if (clean.length !== 6) return [255, 224, 130];
        var num = parseInt(clean, 16);
        if (isNaN(num)) return [255, 224, 130];
        return [(num >> 16) & 255, (num >> 8) & 255, num & 255];
    }

    function pustakEscapeRegex(s) {
        return s.replace(/[.*+?^()\u0024{}|[\]\\]/g, '\\$&');
    }

    // Safe one-shot English Learning enhancer (Bionic Reading + Tap-to-Reveal Hindi Hints + Saved Words underline)
    window.pustakApplyLearning = function(enableBionic, enableHints, tapToReveal, hintsMap, savedWordsArr) {
        try {
            // 1. Unwrap highlights & remove injected glosses / restore saved leaf block HTML (reverse order for safety)
            pustakUnwrapHighlights();
            document.querySelectorAll('.pustak-hindi-gloss').forEach(function(el) { el.remove(); });
            var savedOrigEls = Array.prototype.slice.call(document.querySelectorAll('[data-pustak-orig]'));
            savedOrigEls.reverse().forEach(function(el) {
                el.innerHTML = el.getAttribute('data-pustak-orig');
            });

            var savedSet = {};
            var hasSaved = false;
            if (Array.isArray(savedWordsArr)) {
                savedWordsArr.forEach(function(w) {
                    if (w && w.length >= 2) {
                        savedSet[String(w).toLowerCase()] = true;
                        hasSaved = true;
                    }
                });
            }

            if (!enableBionic && !enableHints && !hasSaved) return;

            var blockSel = 'p, li, blockquote, h1, h2, h3, h4, h5, h6, td, th, dd, dt, figcaption';
            var seenHint = {};
            var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
            var nodes = [];
            var n;
            while ((n = walker.nextNode())) {
                var parent = n.parentElement;
                if (!parent) continue;
                if (parent.closest('.pustak-para-hindi, .pustak-hindi-gloss, .pustak-saved-word, script, style, code, pre, a, svg, button')) continue;
                if (n.nodeValue && n.nodeValue.trim().length > 0) nodes.push(n);
            }

            // Snapshot original HTML on every leaf block before mutating text nodes
            nodes.forEach(function(textNode) {
                var blk = textNode.parentElement && textNode.parentElement.closest ? textNode.parentElement.closest(blockSel) : null;
                if (blk && !blk.hasAttribute('data-pustak-orig')) {
                    blk.setAttribute('data-pustak-orig', blk.innerHTML);
                }
            });

            var blockHintCount = new WeakMap();
            nodes.forEach(function(textNode) {
                var blk = textNode.parentElement && textNode.parentElement.closest ? textNode.parentElement.closest(blockSel) : null;
                var text = textNode.nodeValue;
                var parts = text.split(/([A-Za-z]+)/);
                var frag = document.createDocumentFragment();
                var changed = false;

                parts.forEach(function(part) {
                    if (/^[A-Za-z]+$/.test(part)) {
                        var lower = part.toLowerCase();
                        var isSaved = hasSaved && !!savedSet[lower];
                        var holder = frag;
                        if (isSaved) {
                            var sw = document.createElement('span');
                            sw.className = 'pustak-saved-word';
                            frag.appendChild(sw);
                            holder = sw;
                            changed = true;
                        }
                        if (enableBionic && part.length >= 2) {
                            var boldLen = part.length <= 3 ? 1 : (part.length <= 5 ? 2 : (part.length <= 8 ? 3 : 4));
                            var b = document.createElement('b');
                            b.className = 'pustak-bionic';
                            b.textContent = part.slice(0, boldLen);
                            holder.appendChild(b);
                            holder.appendChild(document.createTextNode(part.slice(boldLen)));
                            changed = true;
                        } else {
                            holder.appendChild(document.createTextNode(part));
                        }
                        var curBlkCount = blk ? (blockHintCount.get(blk) || 0) : 0;
                        if (enableHints && hintsMap && hintsMap[lower] && !seenHint[lower] && curBlkCount < 3) {
                            seenHint[lower] = true;
                            if (blk) blockHintCount.set(blk, curBlkCount + 1);
                            var g = document.createElement('span');
                            g.className = tapToReveal ? 'pustak-hindi-gloss blur-hint' : 'pustak-hindi-gloss';
                            g.setAttribute('role', 'button');
                            g.setAttribute('aria-label', 'Hindi meaning');
                            g.textContent = hintsMap[lower].split('/')[0].trim();
                            frag.appendChild(g);
                            changed = true;
                        }
                    } else {
                        frag.appendChild(document.createTextNode(part));
                    }
                });

                if (changed && textNode.parentNode) {
                    textNode.parentNode.replaceChild(frag, textNode);
                }
            });
        } catch (err) {}
    };

    window.pustakSetParagraphHindi = function(enable, paraMap) {
        try {
            document.querySelectorAll('.pustak-para-hindi').forEach(function(el) { el.remove(); });
            if (!enable || !paraMap) return;
            var blocks = document.querySelectorAll('p, blockquote, li');
            for (var i = 0; i < blocks.length; i++) {
                var el = blocks[i];
                var key = pustakCleanParaKey(el);
                if (key.length < 8) continue;
                var hi = paraMap[key];
                if (!hi) continue;
                var d = document.createElement('div');
                d.className = 'pustak-para-hindi';
                d.textContent = hi;
                el.insertAdjacentElement('afterend', d);
            }
        } catch (err) {}
    };

    window.pustakApplyHighlights = function(list) {
        try {
            pustakUnwrapHighlights();
            if (!Array.isArray(list) || list.length === 0) return;

            var blockSel = 'p, li, blockquote, h1, h2, h3, h4, h5, h6, td, th, dd, dt, figcaption';
            var blocks = document.querySelectorAll(blockSel);
            if (!blocks || blocks.length === 0) return;

            for (var h = 0; h < list.length; h++) {
                var item = list[h];
                if (!item || !item.text) continue;
                var needle = String(item.text).replace(/\s+/g, ' ').trim();
                if (!needle) continue;

                var rgb = pustakHexToRgb(item.color);
                var note = item.note ? String(item.note).trim() : '';
                var pattern = /^[A-Za-z0-9]+$/.test(needle)
                    ? ('\\b' + pustakEscapeRegex(needle) + '\\b')
                    : pustakEscapeRegex(needle).replace(/\s+/g, '\\s+');
                var re;
                try {
                    re = new RegExp(pattern, 'gi');
                } catch (e) {
                    continue;
                }

                var applied = false;
                for (var bi = 0; bi < blocks.length && !applied; bi++) {
                    var blk = blocks[bi];
                    var walker = document.createTreeWalker(blk, NodeFilter.SHOW_TEXT, null, false);
                    var entries = [];
                    var full = '';
                    var n;
                    while ((n = walker.nextNode())) {
                        var p = n.parentElement;
                        if (!p) continue;
                        if (p.closest('.pustak-para-hindi, .pustak-hindi-gloss, script, style, code, pre, svg, button')) continue;
                        if (p.closest(blockSel) !== blk) continue;
                        var val = n.nodeValue || '';
                        if (val.length === 0) continue;
                        var start = full.length;
                        full += val;
                        entries.push({
                            node: n,
                            start: start,
                            end: start + val.length,
                            inMark: !!(p.closest('mark.pustak-highlight'))
                        });
                    }
                    if (!full) continue;

                    re.lastIndex = 0;
                    var match;
                    while ((match = re.exec(full)) !== null) {
                        if (match[0].length === 0) {
                            re.lastIndex++;
                            continue;
                        }
                        var mStart = match.index;
                        var mEnd = mStart + match[0].length;
                        var slices = [];
                        var allInMark = true;
                        for (var ei = 0; ei < entries.length; ei++) {
                            var entry = entries[ei];
                            if (entry.end <= mStart || entry.start >= mEnd) continue;
                            if (!entry.inMark) allInMark = false;
                            slices.push({
                                node: entry.node,
                                localStart: Math.max(0, mStart - entry.start),
                                localEnd: Math.min(entry.end, mEnd) - entry.start
                            });
                        }
                        if (slices.length === 0 || allInMark) continue;

                        // Wrap slices from back to front so earlier text-node offsets stay valid
                        for (var si = slices.length - 1; si >= 0; si--) {
                            var sl = slices[si];
                            var targetNode = sl.node;
                            if (sl.localEnd <= sl.localStart || !targetNode.parentNode) continue;
                            if (sl.localEnd < targetNode.nodeValue.length) {
                                targetNode.splitText(sl.localEnd);
                            }
                            if (sl.localStart > 0) {
                                targetNode = targetNode.splitText(sl.localStart);
                            }
                            var mark = document.createElement('mark');
                            mark.className = 'pustak-highlight';
                            mark.style.setProperty('--hl-r', String(rgb[0]));
                            mark.style.setProperty('--hl-g', String(rgb[1]));
                            mark.style.setProperty('--hl-b', String(rgb[2]));
                            if (note) mark.setAttribute('title', note);
                            targetNode.parentNode.insertBefore(mark, targetNode);
                            mark.appendChild(targetNode);
                        }
                        applied = true;
                        break;
                    }
                }
            }
        } catch (err) {}
    };
})();
""".trimIndent()

private const val MAX_TEXT_ENTRY_BYTES = 10L * 1024L * 1024L
private const val MAX_MEDIA_ENTRY_BYTES = 40L * 1024L * 1024L

private fun readEntryBytesLimited(zip: ZipFile, entry: java.util.zip.ZipEntry, maxBytes: Long): ByteArray? {
    if (entry.size > maxBytes) return null
    return runCatching {
        zip.getInputStream(entry).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) return@runCatching null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()
}

private fun sanitizeEpubHtml(rawHtml: String): String {
    return rawHtml
        .replace(Regex("(?is)<script\\b[^>]*>.*?</script\\s*>"), "")
        .replace(Regex("(?is)<script\\b[^>]*/>"), "")
        .replace(Regex("(?is)<iframe\\b[^>]*>.*?</iframe\\s*>"), "")
        .replace(Regex("(?is)<iframe\\b[^>]*/>"), "")
        .replace(Regex("(?is)<object\\b[^>]*>.*?</object\\s*>"), "")
        .replace(Regex("(?is)<embed\\b[^>]*>"), "")
        .replace(Regex("(?is)<form\\b[^>]*>.*?</form\\s*>"), "")
        .replace(Regex("(?i)\\s+on[a-z]+\\s*=\\s*\"[^\"]*\""), "")
        .replace(Regex("(?i)\\s+on[a-z]+\\s*=\\s*'[^']*'"), "")
        .replace(Regex("(?i)\\s+on[a-z]+\\s*=\\s*[^\\s>]+"), "")
        .replace(Regex("(?i)(href|src)\\s*=\\s*([\"'])\\s*javascript:[^\"']*\\2"), "$1=$2#$2")
}

private fun injectBridgeAndCss(rawHtml: String, css: String): String {
    val safeHtml = sanitizeEpubHtml(rawHtml)
    val headInjection = """
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=2.0">
        <style id="pustak-reader-style">$css</style>
    """.trimIndent()
    return when {
        safeHtml.contains("</head>", ignoreCase = true) ->
            safeHtml.replaceFirst(Regex("(?i)</head>"), "$headInjection</head>")
        safeHtml.contains("<html", ignoreCase = true) ->
            safeHtml.replaceFirst(Regex("(?i)(<html[^>]*>)"), "$1<head>$headInjection</head>")
        else ->
            "<!DOCTYPE html><html><head>$headInjection</head><body>$safeHtml</body></html>"
    }
}

private fun buildReaderCss(
    settings: ReaderSettings,
    bgArgb: Int,
    textArgb: Int,
    mutedArgb: Int,
    accentArgb: Int,
    dividerArgb: Int,
    surfaceArgb: Int,
    isDark: Boolean
): String {
    val bgHex = colorToCssHex(bgArgb)
    val textHex = colorToCssHex(textArgb)
    val mutedHex = colorToCssHex(mutedArgb)
    val accentHex = colorToCssHex(accentArgb)
    val dividerHex = colorToCssHex(dividerArgb)
    val surfaceHex = colorToCssHex(surfaceArgb)
    val zebraBg = if (isDark) "rgba(255,255,255,0.04)" else "rgba(0,0,0,0.03)"
    val hlAlpha = if (isDark) "0.36" else "0.45"
    val customFontFile = settings.customFontPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
    val hasCustomFont = customFontFile != null
    val fontFaceRule = if (customFontFile != null) {
        val cacheBust = "${customFontFile.lastModified()}_${customFontFile.name.hashCode()}"
        """
        @font-face {
            font-family: 'PustakCustomFont';
            src: url('$VIRTUAL_ORIGIN/__pustak_custom_font__?v=$cacheBust');
            font-display: swap;
        }
        """.trimIndent()
    } else ""
    val fontStack = if (hasCustomFont) {
        "'PustakCustomFont', Georgia, serif"
    } else {
        when (settings.fontFamily) {
            ReaderFontFamily.SERIF -> "Georgia, 'Noto Serif', serif"
            ReaderFontFamily.SANS -> "-apple-system, Roboto, 'Noto Sans', sans-serif"
            ReaderFontFamily.MONO -> "'Roboto Mono', monospace"
        }
    }
    return """
        $fontFaceRule
        :root {
            --pustak-hl-alpha: $hlAlpha;
        }
        mark.pustak-highlight {
            background-color: rgba(var(--hl-r, 255), var(--hl-g, 224), var(--hl-b, 130), var(--pustak-hl-alpha)) !important;
            color: inherit !important;
            border-radius: 3px;
            padding: 0 1px;
        }
        .pustak-saved-word {
            text-decoration: underline dotted $accentHex;
            text-underline-offset: 3px;
        }
        .pustak-hindi-gloss {
            display: inline !important;
            text-indent: 0 !important;
            letter-spacing: 0 !important;
            word-spacing: 0 !important;
            white-space: nowrap !important;
            font-size: 0.68em !important;
            line-height: 1.15 !important;
            font-weight: 600;
            font-style: normal !important;
            color: $accentHex;
            background: rgba(128,128,128,0.14);
            border-radius: 4px;
            padding: 1px 4px !important;
            margin: 0 2px !important;
            vertical-align: baseline;
            box-decoration-break: clone;
            -webkit-box-decoration-break: clone;
            cursor: pointer;
            transition: color 0.16s ease, text-shadow 0.16s ease, background 0.16s ease;
        }
        .pustak-hindi-gloss.blur-hint {
            color: transparent !important;
            text-shadow: 0 0 6px $accentHex;
            background: rgba(128,128,128,0.20);
            user-select: none;
            -webkit-user-select: none;
        }
        .pustak-hindi-gloss.blur-hint.revealed {
            color: $accentHex !important;
            text-shadow: none;
            background: rgba(128,128,128,0.12);
        }
        .pustak-para-hindi {
            text-indent: 0 !important;
            text-align: left !important;
            letter-spacing: 0 !important;
            word-spacing: 0 !important;
            font-size: 0.86em;
            line-height: 1.5;
            color: $mutedHex;
            border-left: 2px solid $accentHex;
            padding: 4px 10px;
            margin: -2px 0 14px 0;
            opacity: 0.94;
        }
        html, body {
            background-color: $bgHex !important;
            color: $textHex !important;
            font-family: $fontStack !important;
            font-size: ${settings.fontSizeSp.toInt()}px !important;
            line-height: ${settings.lineSpacingMultiplier} !important;
            margin: 0 !important;
            padding: 84px ${settings.horizontalPaddingDp}px 120px ${settings.horizontalPaddingDp}px !important;
            word-wrap: break-word;
            overflow-wrap: break-word;
        }
        p, li, dd, dt {
            color: $textHex !important;
            font-family: $fontStack !important;
            line-height: ${settings.lineSpacingMultiplier} !important;
        }
        [id], a[name] {
            scroll-margin-top: 90px;
        }
        h1, h2, h3, h4, h5, h6 {
            color: $textHex !important;
            font-family: $fontStack !important;
            line-height: 1.3 !important;
            margin-top: 1.2em;
            margin-bottom: 0.45em;
        }
        a {
            color: $accentHex !important;
            text-decoration: underline;
            text-underline-offset: 2px;
        }
        sup a, a[role="doc-noteref"], a.noteref, a.footnote {
            text-decoration: none !important;
            font-size: 0.78em !important;
            font-weight: 600;
            padding: 1px 5px;
            border-radius: 6px;
            background: rgba(128,128,128,0.16);
        }
        img, svg {
            max-width: 100% !important;
            height: auto !important;
            display: block;
            margin: 14px auto;
            border-radius: 4px;
            cursor: zoom-in;
        }
        figure {
            max-width: 100% !important;
            margin: 16px auto !important;
            text-align: center;
        }
        figcaption {
            color: $mutedHex !important;
            font-size: 0.85em !important;
            font-style: italic;
            margin-top: 6px;
        }
        blockquote {
            border-left: 3px solid $accentHex;
            margin: 14px 0;
            padding: 6px 0 6px 14px;
            color: $mutedHex !important;
            font-style: italic;
        }
        hr {
            border: none;
            border-top: 1px solid $dividerHex;
            margin: 22px 0;
        }
        .pustak-table-wrap {
            width: 100%;
            overflow-x: auto;
            margin: 16px 0;
            border: 1px solid $dividerHex;
            border-radius: 8px;
            -webkit-overflow-scrolling: touch;
        }
        table {
            width: 100%;
            min-width: 240px;
            border-collapse: collapse;
            table-layout: auto;
            font-size: 0.92em;
        }
        thead, th {
            background-color: $surfaceHex !important;
            color: $textHex !important;
            font-weight: 700;
        }
        th, td {
            border-bottom: 1px solid $dividerHex;
            border-right: 1px solid $dividerHex;
            padding: 8px 10px;
            text-align: left;
            vertical-align: top;
            color: $textHex !important;
        }
        th:last-child, td:last-child {
            border-right: none;
        }
        tr:nth-child(even) td {
            background-color: $zebraBg;
        }
        tr:last-child td {
            border-bottom: none;
        }
        pre, code, kbd {
            font-family: 'Roboto Mono', monospace !important;
            font-size: 0.88em !important;
            background: rgba(128,128,128,0.14);
            border-radius: 4px;
            padding: 1px 5px;
        }
        pre {
            padding: 10px 12px;
            overflow-x: auto;
            white-space: pre-wrap;
        }
        mark {
            background: rgba(255, 224, 130, 0.55);
            color: #1a1a1a;
            border-radius: 3px;
            padding: 0 2px;
        }
        ::selection {
            background: rgba(198, 107, 61, 0.35);
        }
    """.trimIndent()
}

private fun colorToCssHex(argb: Int): String = String.format("#%06X", 0xFFFFFF and argb)

private fun guessMimeType(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "xhtml", "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js" -> "application/javascript"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, maxDimension: Int): Bitmap? {
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDimension || boundsOpts.outHeight / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }.getOrNull()
}

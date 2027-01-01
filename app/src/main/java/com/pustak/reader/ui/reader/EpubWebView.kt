package com.pustak.reader.ui.reader

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.pustak.reader.data.book.EpubChapterRef
import com.pustak.reader.data.prefs.ReaderFontFamily
import com.pustak.reader.data.prefs.ReaderSettings
import com.pustak.reader.ui.theme.toPalette
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile

private const val VIRTUAL_HOST = "epub.pustak.local"
private const val VIRTUAL_ORIGIN = "https://$VIRTUAL_HOST"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubWebView(
    epubFile: File,
    chapterHref: String,
    chapters: List<EpubChapterRef>,
    settings: ReaderSettings,
    onTap: () -> Unit,
    onSelectionChanged: (String) -> Unit,
    onNavigateChapter: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = settings.themeMode.toPalette()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val zipFile = remember(epubFile.absolutePath) {
        runCatching { ZipFile(epubFile) }.getOrNull()
    }

    DisposableEffect(zipFile) {
        onDispose {
            runCatching { zipFile?.close() }
        }
    }

    val cssString = remember(settings, palette) {
        buildReaderCss(settings, palette.background.toArgb(), palette.text.toArgb(), palette.accent.toArgb(), palette.divider.toArgb())
    }

    // Re-inject CSS whenever user adjusts theme, font size, font family, spacing, or margins
    LaunchedEffect(webViewRef, cssString) {
        val wv = webViewRef ?: return@LaunchedEffect
        val escapedCss = cssString.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ")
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

    // Load chapter HTML when chapter changes
    val cleanChapterPath = chapterHref.substringBefore('#').removePrefix("/")
    val chapterUrl = "$VIRTUAL_ORIGIN/$cleanChapterPath"

    LaunchedEffect(webViewRef, chapterUrl) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (wv.url != chapterUrl) {
            onSelectionChanged("")
            wv.loadUrl(chapterUrl)
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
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
                            post { onSelectionChanged(text.trim()) }
                        }

                        @JavascriptInterface
                        fun onTapPage() {
                            post { onTap() }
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
                        if (reqUrl.host != VIRTUAL_HOST) return super.shouldInterceptRequest(view, request)
                        val zip = zipFile ?: return null
                        val rawPath = Uri.decode(reqUrl.path?.removePrefix("/").orEmpty())
                        val entry = zip.getEntry(rawPath)
                            ?: zip.entries().asSequence().firstOrNull {
                                it.name.equals(rawPath, ignoreCase = true) ||
                                    it.name.endsWith("/$rawPath", ignoreCase = true)
                            } ?: return null

                        val mimeType = guessMimeType(entry.name)
                        val bytes = runCatching { zip.getInputStream(entry).use { it.readBytes() } }
                            .getOrNull() ?: return null

                        if (mimeType == "text/html" || mimeType == "application/xhtml+xml") {
                            val html = injectBridgeAndCss(String(bytes, Charsets.UTF_8), cssString)
                            return WebResourceResponse(
                                "text/html",
                                "UTF-8",
                                ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
                            )
                        }

                        return WebResourceResponse(
                            mimeType,
                            if (mimeType.startsWith("text/") || mimeType.contains("css")) "UTF-8" else null,
                            ByteArrayInputStream(bytes)
                        )
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val reqUrl = request?.url ?: return false
                        if (reqUrl.host == VIRTUAL_HOST) {
                            val targetPath = Uri.decode(reqUrl.path?.removePrefix("/").orEmpty()).substringBefore('#')
                            val targetFile = targetPath.substringAfterLast('/')
                            val matchedChapter = chapters.firstOrNull { ch ->
                                val chPath = ch.href.substringBefore('#').removePrefix("/")
                                chPath.equals(targetPath, ignoreCase = true) ||
                                    chPath.substringAfterLast('/').equals(targetFile, ignoreCase = true)
                            }
                            if (matchedChapter != null) {
                                onNavigateChapter(matchedChapter.index)
                                return true
                            }
                        }
                        return false
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        view?.evaluateJavascript(
                            """
                            (function() {
                                if (window.__pustakBound) return;
                                window.__pustakBound = true;
                                var selTimer = null;
                                document.addEventListener('selectionchange', function() {
                                    clearTimeout(selTimer);
                                    selTimer = setTimeout(function() {
                                        var sel = window.getSelection();
                                        var txt = sel ? sel.toString().trim() : '';
                                        PustakBridge.onSelection(txt);
                                    }, 140);
                                });
                                document.addEventListener('click', function(e) {
                                    if (e.target && e.target.closest('a')) return;
                                    var sel = window.getSelection();
                                    if (sel && sel.toString().trim().length > 0) return;
                                    PustakBridge.onTapPage();
                                });
                            })();
                            """.trimIndent(),
                            null
                        )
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
}

private fun injectBridgeAndCss(rawHtml: String, css: String): String {
    val headInjection = """
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=2.0">
        <style id="pustak-reader-style">$css</style>
    """.trimIndent()
    return when {
        rawHtml.contains("</head>", ignoreCase = true) ->
            rawHtml.replaceFirst(Regex("(?i)</head>"), "$headInjection</head>")
        rawHtml.contains("<html", ignoreCase = true) ->
            rawHtml.replaceFirst(Regex("(?i)(<html[^>]*>)"), "$1<head>$headInjection</head>")
        else ->
            "<!DOCTYPE html><html><head>$headInjection</head><body>$rawHtml</body></html>"
    }
}

private fun buildReaderCss(
    settings: ReaderSettings,
    bgArgb: Int,
    textArgb: Int,
    accentArgb: Int,
    dividerArgb: Int
): String {
    val bgHex = colorToCssHex(bgArgb)
    val textHex = colorToCssHex(textArgb)
    val accentHex = colorToCssHex(accentArgb)
    val dividerHex = colorToCssHex(dividerArgb)
    val fontStack = when (settings.fontFamily) {
        ReaderFontFamily.SERIF -> "Georgia, 'Noto Serif', serif"
        ReaderFontFamily.SANS -> "-apple-system, Roboto, 'Noto Sans', sans-serif"
        ReaderFontFamily.MONO -> "'Roboto Mono', monospace"
    }
    return """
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
        p, li, div, span {
            color: $textHex !important;
            font-family: $fontStack !important;
            line-height: ${settings.lineSpacingMultiplier} !important;
        }
        h1, h2, h3, h4, h5, h6 {
            color: $textHex !important;
            font-family: $fontStack !important;
            line-height: 1.3 !important;
            margin-top: 1.1em;
            margin-bottom: 0.45em;
        }
        a {
            color: $accentHex !important;
            text-decoration: underline;
        }
        img, svg, figure {
            max-width: 100% !important;
            height: auto !important;
            display: block;
            margin: 12px auto;
        }
        blockquote {
            border-left: 3px solid $accentHex;
            margin: 12px 0;
            padding: 4px 0 4px 14px;
            font-style: italic;
            opacity: 0.9;
        }
        table {
            width: 100% !important;
            border-collapse: collapse;
            margin: 14px 0;
            display: block;
            overflow-x: auto;
        }
        th, td {
            border: 1px solid $dividerHex;
            padding: 6px 10px;
            text-align: left;
        }
        pre, code {
            font-family: 'Roboto Mono', monospace !important;
            font-size: 0.9em !important;
            background: rgba(128,128,128,0.12);
            border-radius: 4px;
            padding: 2px 4px;
            overflow-x: auto;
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

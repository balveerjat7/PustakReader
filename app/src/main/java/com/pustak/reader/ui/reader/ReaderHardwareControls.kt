package com.pustak.reader.ui.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.data.prefs.ReaderFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File

/**
 * Lightweight event bus delivering hardware Volume Up (-1) / Volume Down (+1)
 * events from MainActivity to whichever reader screen is active.
 */
object VolumeKeyEventBus {
    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    fun emitTurn(delta: Int) {
        _events.tryEmit(delta)
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Invisible narrow left-edge gesture strip allowing smooth vertical swipe brightness control
 * without interfering with horizontal page swipes or main scrolling.
 */
@Composable
fun LeftEdgeBrightnessStrip(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var brightness by remember {
        val current = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (current in 0.05f..1f) current else 0.5f)
    }
    var showBadge by remember { mutableStateOf(false) }

    LaunchedEffect(showBadge, brightness) {
        if (showBadge) {
            delay(1200)
            showBadge = false
        }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .width(28.dp)
                .fillMaxHeight()
                .align(Alignment.CenterStart)
                .pointerInput(activity) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val delta = -dragAmount / (size.height.coerceAtLeast(300) * 0.7f)
                            val updated = (brightness + delta).coerceIn(0.05f, 1.0f)
                            brightness = updated
                            showBadge = true
                            activity?.window?.let { win ->
                                val attrs = win.attributes
                                attrs.screenBrightness = updated
                                win.attributes = attrs
                            }
                        }
                    )
                }
        )

        AnimatedVisibility(
            visible = showBadge,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 36.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.78f),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.BrightnessHigh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${(brightness * 100).toInt()}%",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Resolves either a user-imported custom font (.ttf/.otf) or the selected built-in font family.
 */
fun resolveReaderFontFamily(
    defaultFamily: ReaderFontFamily,
    customFontPath: String
): FontFamily {
    if (customFontPath.isNotBlank()) {
        val file = File(customFontPath)
        if (file.exists() && file.length() > 0L) {
            val loaded = runCatching {
                FontFamily(Typeface.createFromFile(file))
            }.getOrNull()
            if (loaded != null) return loaded
        }
    }
    return when (defaultFamily) {
        ReaderFontFamily.SERIF -> FontFamily.Serif
        ReaderFontFamily.SANS -> FontFamily.SansSerif
        ReaderFontFamily.MONO -> FontFamily.Monospace
    }
}

/**
 * Copies a user-picked .ttf / .otf font URI into app-private storage (filesDir/fonts/).
 * Returns (absolutePath, displayName) on success, or null on failure.
 */
fun importCustomFont(context: Context, uri: Uri): Pair<String, String>? {
    val displayName = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "CustomFont.ttf"

    val ext = displayName.substringAfterLast('.', "ttf").lowercase()
    val safeExt = if (ext in listOf("ttf", "otf", "woff", "woff2")) ext else "ttf"
    val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
    val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val dest = File(fontsDir, if (safeName.endsWith(".$safeExt", ignoreCase = true)) safeName else "$safeName.$safeExt")

    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        if (dest.length() < 100L) {
            dest.delete()
            return null
        }
        val prettyName = displayName.substringBeforeLast('.').ifBlank { "Custom Font" }
        dest.absolutePath to prettyName
    }.getOrNull()
}

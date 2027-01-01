package com.pustak.reader.ui.reader

import android.app.Activity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Keeps the device screen awake while actively reading a book,
 * restoring normal screen timeout immediately when leaving the reader.
 */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

/**
 * Matches system status bar & navigation bar icon contrast to the active reader theme
 * (dark icons on Light/Sepia, light icons on Dark/Night).
 */
@Composable
fun SyncSystemBarColors(isDarkTheme: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, isDarkTheme) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevStatusLight = controller?.isAppearanceLightStatusBars ?: true
        val prevNavLight = controller?.isAppearanceLightNavigationBars ?: true
        controller?.isAppearanceLightStatusBars = !isDarkTheme
        controller?.isAppearanceLightNavigationBars = !isDarkTheme
        onDispose {
            controller?.isAppearanceLightStatusBars = prevStatusLight
            controller?.isAppearanceLightNavigationBars = prevNavLight
        }
    }
}

package com.pustak.reader.ui.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pustak.reader.data.local.ReadingSessionEntity
import com.pustak.reader.data.local.ReadingStatsDao
import com.pustak.reader.data.stats.ReadingStatsHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Lifecycle-aware reading session tracker. Automatically starts on ON_RESUME,
 * pauses & persists on ON_PAUSE or dispose, filters out < 15s accidental opens,
 * and avoids double-counting units when scrolling backwards.
 */
@Composable
fun TrackReadingSession(
    bookId: Long,
    currentUnit: Int,
    statsDao: ReadingStatsDao
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestUnit by rememberUpdatedState(currentUnit)

    var sessionStartMs by remember(bookId) { mutableLongStateOf(System.currentTimeMillis()) }
    var sessionStartUnit by remember(bookId) { mutableIntStateOf(currentUnit) }
    val visitedUnits = remember(bookId) { mutableSetOf<Int>() }
    var isActive by remember(bookId) { mutableStateOf(true) }

    // Track unique chapters/pages visited during this active session
    LaunchedEffect(currentUnit) {
        visitedUnits.add(currentUnit)
    }

    val persistScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    fun flushSession() {
        if (!isActive) return
        isActive = false
        val now = System.currentTimeMillis()
        val durationSec = ((now - sessionStartMs) / 1000L).coerceAtLeast(0L)
        if (durationSec >= 15L) {
            val unitsCompleted = (visitedUnits.size - 1).coerceAtLeast(0)
            val entity = ReadingSessionEntity(
                bookId = bookId,
                dateKey = ReadingStatsHelper.todayDateKey(),
                startedAt = sessionStartMs,
                endedAt = now,
                durationSeconds = durationSec,
                startUnit = sessionStartUnit,
                endUnit = latestUnit,
                unitsCompleted = unitsCompleted
            )
            persistScope.launch {
                runCatching { statsDao.insertSession(entity) }
            }
        }
        visitedUnits.clear()
    }

    DisposableEffect(lifecycleOwner, bookId) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    sessionStartMs = System.currentTimeMillis()
                    sessionStartUnit = latestUnit
                    visitedUnits.clear()
                    visitedUnits.add(latestUnit)
                    isActive = true
                }
                Lifecycle.Event.ON_PAUSE -> {
                    flushSession()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            flushSession()
        }
    }
}

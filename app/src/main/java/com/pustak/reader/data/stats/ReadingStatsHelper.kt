package com.pustak.reader.data.stats

import com.pustak.reader.data.local.DailyReadingSummary
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DayBarData(
    val dateKey: String,
    val shortLabel: String,
    val seconds: Long
)

data class HeatmapDay(
    val dateKey: String,
    val seconds: Long,
    val intensity: Float // 0f..1f
)

data class ComputedReadingStats(
    val todaySeconds: Long = 0L,
    val totalSeconds: Long = 0L,
    val totalUnits: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val dailyAverageSeconds: Long = 0L,
    val last7Days: List<DayBarData> = emptyList(),
    val last30Days: List<HeatmapDay> = emptyList()
)

object ReadingStatsHelper {
    private val DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE

    fun todayDateKey(): String = LocalDate.now().format(DATE_FORMAT)

    fun compute(
        summaries: List<DailyReadingSummary>,
        dailyGoalMinutes: Int
    ): ComputedReadingStats {
        val byDate = summaries.associate { it.dateKey to it.totalSeconds }
        val today = LocalDate.now()
        val todayKey = today.format(DATE_FORMAT)
        val todaySeconds = byDate[todayKey] ?: 0L
        val totalSeconds = summaries.sumOf { it.totalSeconds }
        val totalUnits = summaries.sumOf { it.totalUnits }

        // Active days (>= 60 seconds read) for streak calculation
        val activeDates = summaries
            .filter { it.totalSeconds >= 60L }
            .mapNotNull { runCatching { LocalDate.parse(it.dateKey, DATE_FORMAT) }.getOrNull() }
            .toSortedSet()

        // Current streak: counts back from today, or from yesterday if today not yet >= 60s
        var currentStreak = 0
        var cursor = if (activeDates.contains(today)) today else today.minusDays(1)
        while (activeDates.contains(cursor)) {
            currentStreak++
            cursor = cursor.minusDays(1)
        }

        // Longest streak across all history
        var longestStreak = 0
        var run = 0
        var prevDate: LocalDate? = null
        for (date in activeDates) {
            run = if (prevDate != null && prevDate.plusDays(1) == date) run + 1 else 1
            if (run > longestStreak) longestStreak = run
            prevDate = date
        }

        // Last 7 days bar chart data
        val last7Days = (6 downTo 0).map { daysAgo ->
            val date = today.minusDays(daysAgo.toLong())
            val key = date.format(DATE_FORMAT)
            val label = date.dayOfWeek.name.take(3)
                .lowercase(Locale.getDefault())
                .replaceFirstChar { it.uppercase() }
            DayBarData(
                dateKey = key,
                shortLabel = if (daysAgo == 0) "Today" else label,
                seconds = byDate[key] ?: 0L
            )
        }

        val dailyAverage = if (last7Days.isNotEmpty()) {
            last7Days.sumOf { it.seconds } / last7Days.size
        } else 0L

        // Last 30 days heatmap
        val goalSeconds = (dailyGoalMinutes.coerceAtLeast(5) * 60L).toFloat()
        val last30Days = (29 downTo 0).map { daysAgo ->
            val date = today.minusDays(daysAgo.toLong())
            val key = date.format(DATE_FORMAT)
            val secs = byDate[key] ?: 0L
            val intensity = when {
                secs <= 0L -> 0f
                else -> (secs / goalSeconds).coerceIn(0.2f, 1f)
            }
            HeatmapDay(dateKey = key, seconds = secs, intensity = intensity)
        }

        return ComputedReadingStats(
            todaySeconds = todaySeconds,
            totalSeconds = totalSeconds,
            totalUnits = totalUnits,
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            dailyAverageSeconds = dailyAverage,
            last7Days = last7Days,
            last30Days = last30Days
        )
    }

    fun formatDuration(seconds: Long): String {
        if (seconds < 60L) return "${seconds}s"
        val totalMinutes = seconds / 60L
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
    }
}

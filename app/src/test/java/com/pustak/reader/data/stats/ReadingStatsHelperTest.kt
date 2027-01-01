package com.pustak.reader.data.stats

import com.pustak.reader.data.local.DailyReadingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class ReadingStatsHelperTest {

    private val fmt = DateTimeFormatter.ISO_LOCAL_DATE

    private fun key(daysAgo: Long): String = LocalDate.now().minusDays(daysAgo).format(fmt)

    @Test
    fun emptySummariesReturnZeroStatsAndFullBuckets() {
        val result = ReadingStatsHelper.compute(emptyList(), dailyGoalMinutes = 20)
        assertEquals(0L, result.todaySeconds)
        assertEquals(0L, result.totalSeconds)
        assertEquals(0, result.totalUnits)
        assertEquals(0, result.currentStreak)
        assertEquals(0, result.longestStreak)
        assertEquals(7, result.last7Days.size)
        assertEquals(30, result.last30Days.size)
        assertEquals("Today", result.last7Days.last().shortLabel)
        assertTrue(result.last30Days.all { it.intensity == 0f })
    }

    @Test
    fun currentStreakCountsConsecutiveDaysEndingToday() {
        val summaries = listOf(
            DailyReadingSummary(key(0), totalSeconds = 600, totalUnits = 2),
            DailyReadingSummary(key(1), totalSeconds = 300, totalUnits = 1),
            DailyReadingSummary(key(2), totalSeconds = 120, totalUnits = 1),
            DailyReadingSummary(key(4), totalSeconds = 900, totalUnits = 3)
        )
        val result = ReadingStatsHelper.compute(summaries, dailyGoalMinutes = 15)
        assertEquals(3, result.currentStreak)
        assertEquals(3, result.longestStreak)
        assertEquals(600L, result.todaySeconds)
        assertEquals(1920L, result.totalSeconds)
        assertEquals(7, result.totalUnits)
    }

    @Test
    fun streakGraceCountsFromYesterdayWhenTodayNotYetActive() {
        val summaries = listOf(
            DailyReadingSummary(key(0), totalSeconds = 30, totalUnits = 0), // below 60s threshold
            DailyReadingSummary(key(1), totalSeconds = 300, totalUnits = 1),
            DailyReadingSummary(key(2), totalSeconds = 300, totalUnits = 1),
            DailyReadingSummary(key(3), totalSeconds = 300, totalUnits = 1)
        )
        val result = ReadingStatsHelper.compute(summaries, dailyGoalMinutes = 20)
        assertEquals(3, result.currentStreak)
        assertEquals(3, result.longestStreak)
    }

    @Test
    fun longestStreakPreservesOlderLongerRun() {
        val summaries = listOf(
            DailyReadingSummary(key(0), totalSeconds = 180, totalUnits = 1),
            DailyReadingSummary(key(10), totalSeconds = 180, totalUnits = 1),
            DailyReadingSummary(key(11), totalSeconds = 180, totalUnits = 1),
            DailyReadingSummary(key(12), totalSeconds = 180, totalUnits = 1),
            DailyReadingSummary(key(13), totalSeconds = 180, totalUnits = 1)
        )
        val result = ReadingStatsHelper.compute(summaries, dailyGoalMinutes = 20)
        assertEquals(1, result.currentStreak)
        assertEquals(4, result.longestStreak)
    }

    @Test
    fun heatmapIntensityClampsBetweenMinimumAndOne() {
        val summaries = listOf(
            DailyReadingSummary(key(0), totalSeconds = 5000, totalUnits = 5), // way above goal
            DailyReadingSummary(key(1), totalSeconds = 30, totalUnits = 0)    // tiny non-zero
        )
        val result = ReadingStatsHelper.compute(summaries, dailyGoalMinutes = 20)
        val todayCell = result.last30Days.last()
        val yesterdayCell = result.last30Days[result.last30Days.lastIndex - 1]
        assertEquals(1f, todayCell.intensity, 0.001f)
        assertEquals(0.2f, yesterdayCell.intensity, 0.001f)
    }

    @Test
    fun formatDurationFormatsSecondsMinutesAndHours() {
        assertEquals("0s", ReadingStatsHelper.formatDuration(0))
        assertEquals("45s", ReadingStatsHelper.formatDuration(45))
        assertEquals("12m", ReadingStatsHelper.formatDuration(720))
        assertEquals("1h 5m", ReadingStatsHelper.formatDuration(3900))
    }
}

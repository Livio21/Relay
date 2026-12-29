package dev.relay.music

import dev.relay.music.model.CalendarDate
import dev.relay.music.model.InsightsRange
import dev.relay.music.model.ListeningDay
import dev.relay.music.model.PlayBar
import dev.relay.music.model.dateOf
import dev.relay.music.model.epochDayOf
import dev.relay.music.model.playBars
import kotlin.test.Test
import kotlin.test.assertEquals

class CalendarTest {
    @Test
    fun daysAndDatesMatchBothWays() {
        assertEquals(CalendarDate(1970, 1, 1), dateOf(0))
        assertEquals(CalendarDate(1969, 12, 31), dateOf(-1))
        assertEquals(CalendarDate(2024, 2, 29), dateOf(19_782))
        for (day in -40_000L..60_000L) dateOf(day).let { assertEquals(day, epochDayOf(it.year, it.month, it.day)) }
    }

    @Test
    fun aWeekIsSevenDaysEndingToday() {
        val today = epochDayOf(2026, 3, 2)
        val bars = playBars(listOf(ListeningDay(today - 6, 4), ListeningDay(today, 2)), InsightsRange.WEEK, today)
        assertEquals(listOf("Feb 24", "Feb 25", "Feb 26", "Feb 27", "Feb 28", "Mar 1", "today"), bars.map { it.label })
        assertEquals(listOf(4, 0, 0, 0, 0, 0, 2), bars.map { it.plays })
    }

    @Test
    fun aYearIsMonthsAndSeveralYearsAreYears() {
        val today = epochDayOf(2026, 12, 29)
        val year = playBars(listOf(ListeningDay(epochDayOf(2026, 3, 1), 3), ListeningDay(epochDayOf(2026, 3, 31), 4)), InsightsRange.YEAR, today)
        assertEquals(PlayBar("Dec", 0), year.last())
        assertEquals(7, year.single { it.plays > 0 }.plays)
        assertEquals("Mar", year.single { it.plays > 0 }.label)
        val all = playBars(listOf(ListeningDay(epochDayOf(2024, 6, 1), 5), ListeningDay(today, 1)), InsightsRange.ALL, today)
        assertEquals(listOf(PlayBar("2024", 5), PlayBar("2025", 0), PlayBar("2026", 1)), all)
        assertEquals(emptyList(), playBars(emptyList(), InsightsRange.ALL, today))
    }
}

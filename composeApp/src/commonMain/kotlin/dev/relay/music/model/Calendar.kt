package dev.relay.music.model

/** A date in the ordinary calendar. [month] and [day] start at 1. */
internal data class CalendarDate(val year: Int, val month: Int, val day: Int) {
    val monthName: String get() = MONTHS[month - 1]
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

// Both ways count years from March, so that a leap day is the last day of its year.
private const val DAYS_TO_1970 = 719_468L
private const val DAYS_IN_400_YEARS = 146_097L

/** The date of a day counted from January 1, 1970. */
internal fun dateOf(epochDay: Long): CalendarDate {
    val days = epochDay + DAYS_TO_1970
    val era = days.floorDiv(DAYS_IN_400_YEARS)
    val dayOfEra = days - era * DAYS_IN_400_YEARS
    val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val fromMarch = (5 * dayOfYear + 2) / 153
    val month = (if (fromMarch < 10) fromMarch + 3 else fromMarch - 9).toInt()
    val year = (yearOfEra + era * 400).toInt() + if (month <= 2) 1 else 0
    return CalendarDate(year, month, (dayOfYear - (153 * fromMarch + 2) / 5 + 1).toInt())
}

/** The day a date falls on, counted from January 1, 1970. */
internal fun epochDayOf(year: Int, month: Int, day: Int = 1): Long {
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = y.floorDiv(400L)
    val yearOfEra = y - era * 400
    val fromMarch = if (month > 2) month - 3 else month + 9
    val dayOfYear = (153 * fromMarch + 2) / 5 + day - 1
    return era * DAYS_IN_400_YEARS + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - DAYS_TO_1970
}

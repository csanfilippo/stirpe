package it.csanfilippo.stirpe.model

/**
 * A Gregorian calendar date of which the year is always known and the month and day may not be:
 * `12 March 1901`, `March 1901` or `1901`.
 *
 * Dates before 1582 are treated as proleptic Gregorian. Other calendars (Julian, Hebrew, French
 * Republican) are not modelled.
 *
 * Ordering: by year, then month, then day, where a missing month or day sorts first. So `1901`
 * comes before `January 1901`, which comes before `1 January 1901`.
 */
data class PartialDate(
    val year: Int,
    val month: Int? = null,
    val day: Int? = null,
) : Comparable<PartialDate> {

    init {
        require(year in 1..9999) { "Year must be between 1 and 9999: $year" }
        require(month == null || month in 1..12) { "Month must be between 1 and 12: $month" }
        require(day == null || month != null) { "A day needs a month: day $day of $year" }
        if (day != null && month != null) {
            val days = daysInMonth(year, month)
            require(day in 1..days) { "Day must be between 1 and $days for $year-$month: $day" }
        }
    }

    /** The first day this date can mean, encoded as `yyyymmdd`. */
    internal val firstDay: Int
        get() = encode(year, month ?: 1, day ?: 1)

    /** The last day this date can mean, encoded as `yyyymmdd`. */
    internal val lastDay: Int
        get() {
            val lastMonth = month ?: 12
            return encode(year, lastMonth, day ?: daysInMonth(year, lastMonth))
        }

    override fun compareTo(other: PartialDate): Int =
        compareValuesBy(this, other, { it.year }, { it.month ?: 0 }, { it.day ?: 0 })

    private companion object {
        fun encode(year: Int, month: Int, day: Int): Int = year * 10_000 + month * 100 + day

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            2 -> if (isLeapYear(year)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

        fun isLeapYear(year: Int): Boolean = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
    }
}

package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus

data class QuickAddResult(
    val title: String,
    val date: LocalDate,
    val time: LocalTime?,
    val lunar: Boolean,
    /** Days it goes on after [date]. */
    val lasts: Int = 0
)

object QuickAdd {
    private data class DateMatch(val date: LocalDate, val lunar: Boolean, val range: IntRange, val lasts: Int = 0)
    private data class TimeMatch(val time: LocalTime, val range: IntRange)

    private val TIME_GIO = Regex(
        """(?:^|\s)(?:(?:vào\s+)?lúc\s+)?(\d{1,2})\s*giờ(?:\s*(\d{1,2})(?:\s*phút)?)?(?:\s*(sáng|trưa|chiều|tối|đêm))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val TIME_H = Regex(
        """(?:^|\s)(?:(?:vào\s+)?lúc\s+)?(\d{1,2})h(\d{2})?(?:\s*(sáng|trưa|chiều|tối|đêm|am|pm))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val TIME_COLON = Regex(
        """(?:^|\s)(?:(?:vào\s+)?lúc\s+|at\s+)?(\d{1,2}):(\d{2})(?:\s*(am|pm|sáng|trưa|chiều|tối|đêm))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val TIME_AMPM = Regex(
        """(?:^|\s)(?:at\s+)?(\d{1,2})\s*(am|pm)(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )

    /** "1/1 - 5/1", "từ 1/1 đến 5/1/2027". */
    private val DATE_SPAN = Regex(
        """(?:^|\s)(?:(?:từ|from)\s+)?(?:ngày\s+)?(\d{1,2})/(\d{1,2})(?:/(\d{4}))?\s*(?:-|–|đến|tới|to|until)\s*(?:ngày\s+)?(\d{1,2})/(\d{1,2})(?:/(\d{4}))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    /** "1-5/1", "từ 1 đến 5/1". Loose spaces need the word, or "lần 2 - 15/1" would last two weeks. */
    private val DATE_SPAN_SHORT = Regex(
        """(?:^|\s)(?:(\d{1,2})[-–]|(?:từ|from)\s+(?:ngày\s+)?(\d{1,2})\s*(?:-|–|đến|tới|to|until)\s*(?:ngày\s+)?)(\d{1,2})/(\d{1,2})(?:/(\d{4}))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val DATE_LUNAR_NUM = Regex(
        """(?:^|\s)(?:(?:vào\s+)?ngày\s+)?(\d{1,2})[/-](\d{1,2})(?:[/-](\d{4}))?\s+âm(?:\s+lịch)?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val DATE_LUNAR_VI = Regex(
        """(?:^|\s)(?:vào\s+)?ngày\s+(\d{1,2})\s+tháng\s+(\d{1,2})(?:\s+năm\s+(\d{4}))?\s+âm(?:\s+lịch)?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val DATE_VI_WORDS = Regex(
        """(?:^|\s)(?:vào\s+)?ngày\s+(\d{1,2})\s+tháng\s+(\d{1,2})(?:\s+năm\s+(\d{4}))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val DATE_NUM = Regex(
        """(?:^|\s)(?:(?:vào\s+)?ngày\s+|on\s+)?(\d{1,2})[/-](\d{1,2})(?:[/-](\d{4}))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val DATE_VI_WEEKDAY = Regex(
        """(?:^|\s)(?:vào\s+)?(thứ\s*(?:2|3|4|5|6|7|hai|ba|tư|tu|năm|nam|sáu|sau|bảy|bay)|t[2-7]|chủ\s*nhật|cn)(?:\s+(tuần\s+sau|tuần\s+tới|tuần\s+này|tới))?(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val DATE_EN_WEEKDAY = Regex(
        """(?:^|\s)(next|this|on)\s+(monday|mon|tuesday|tue|tues|wednesday|wed|thursday|thu|thur|thurs|friday|fri|saturday|sat|sunday|sun)(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val DATE_REL_DAY = Regex(
        """(?:^|\s)(?:vào\s+)?(ngày\s+mai|ngày\s+mốt|ngày\s+kia|mai|mốt|tomorrow|hôm\s+nay|today)(?=\s|$|[,.])""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_PREP = Regex("""\s+(vào|lúc|ngày|on|at)$""", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE = Regex("""\s+""")

    /** "gọi khách 19:00": what to do and when, for a line that names no day. */
    fun timed(text: String): Pair<String, LocalTime>? {
        val found = extractTime(text.trim()) ?: return null
        val title = CoreEvent.normalizeTitle(cleanTitle(removeRange(text.trim(), found.range)))
        return if (title.isBlank()) null else title to found.time
    }

    /** The next time the clock shows [time]: today, or tomorrow once it has passed. */
    fun next(time: LocalTime, today: LocalDate, now: LocalTime): LocalDate = if (time > now) today else today.plus(1, DateTimeUnit.DAY)

    /** Needs a day in [text]; with [now], a time alone is enough. */
    fun parse(text: String, today: LocalDate, now: LocalTime? = null): QuickAddResult? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        var working = trimmed
        val timeMatch = extractTime(working)
        if (timeMatch != null) {
            working = removeRange(working, timeMatch.range)
        }
        val dateMatch = extractDate(working, today)
        if (dateMatch != null) working = removeRange(working, dateMatch.range)
        val date = dateMatch?.date ?: if (now != null && timeMatch != null) next(timeMatch.time, today, now) else return null

        val title = cleanTitle(working)
        if (title.isBlank()) return null

        return QuickAddResult(
            title = CoreEvent.normalizeTitle(title),
            date = date,
            time = timeMatch?.time,
            lunar = dateMatch?.lunar == true,
            lasts = dateMatch?.lasts ?: 0
        )
    }

    private fun extractTime(input: String): TimeMatch? {
        TIME_GIO.find(input)?.let { m ->
            val rawHour = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: 0
            buildTime(rawHour, min, spoken(m.groupValues[1], m.groupValues[3]))?.let { return TimeMatch(it, m.range) }
        }
        TIME_H.find(input)?.let { m ->
            val rawHour = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: 0
            buildTime(rawHour, min, spoken(m.groupValues[1], m.groupValues[3]))?.let { return TimeMatch(it, m.range) }
        }
        TIME_COLON.find(input)?.let { m ->
            val rawHour = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: return@let
            val period = m.groupValues[3]
            buildTime(rawHour, min, period)?.let { return TimeMatch(it, m.range) }
        }
        TIME_AMPM.find(input)?.let { m ->
            val rawHour = m.groupValues[1].toIntOrNull() ?: return@let
            val period = m.groupValues[2]
            buildTime(rawHour, 0, period)?.let { return TimeMatch(it, m.range) }
        }
        return null
    }

    /** Nobody says "họp 3h" for the middle of the night: that is "3h sáng", or 03:00. */
    private fun spoken(hour: String, period: String) = if (period.isEmpty() && hour in listOf("1", "2", "3", "4")) "chiều" else period

    private fun buildTime(rawHour: Int, minute: Int, period: String): LocalTime? {
        if (minute !in 0..59) return null
        val p = period.trim().lowercase()
        val hour = when (p) {
            "pm", "chiều", "tối" -> when {
                rawHour in 1..11 -> rawHour + 12
                rawHour in 12..23 -> rawHour
                else -> return null
            }
            "đêm" -> when {
                rawHour == 12 -> 0
                rawHour in 7..11 -> rawHour + 12
                rawHour in 0..6 || rawHour in 18..23 -> rawHour
                else -> return null
            }
            "am", "sáng" -> when {
                rawHour == 12 -> 0
                rawHour in 0..11 -> rawHour
                else -> return null
            }
            "trưa" -> when {
                rawHour in 1..10 -> rawHour + 12
                rawHour in 11..14 -> rawHour
                else -> return null
            }
            "" -> if (rawHour in 0..23) rawHour else return null
            else -> return null
        }
        return runCatching { LocalTime(hour, minute) }.getOrNull()
    }

    /** The last day is the one that has to be ahead: a trip may have begun. */
    private fun span(day: Int, month: Int, year: Int?, last: LocalDate, range: IntRange): DateMatch? {
        val first = (year?.let { listOf(it) } ?: listOf(last.year, last.year - 1)).firstNotNullOfOrNull { y -> runCatching { LocalDate(y, month, day) }.getOrNull()?.takeIf { it < last } } ?: return null
        val lasts = (last.toEpochDays() - first.toEpochDays()).toInt()
        return if (lasts > 366) null else DateMatch(first, lunar = false, range = range, lasts = lasts)
    }

    private fun extractDate(input: String, today: LocalDate): DateMatch? {
        DATE_SPAN.find(input)?.let { m ->
            val (d1, m1, y1, d2, m2, y2) = m.destructured
            val last = resolveSolar(d2.toInt(), m2.toInt(), y2.toIntOrNull(), today) ?: return@let
            span(d1.toInt(), m1.toInt(), y1.toIntOrNull(), last, m.range)?.let { return it }
        }
        DATE_SPAN_SHORT.find(input)?.let { m ->
            val (tight, loose, d2, m2, y2) = m.destructured
            val last = resolveSolar(d2.toInt(), m2.toInt(), y2.toIntOrNull(), today) ?: return@let
            val day = tight.ifEmpty { loose }.toInt()
            if (day < last.day) span(day, last.month.number, last.year, last, m.range)?.let { return it }
        }
        DATE_LUNAR_NUM.find(input)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            val year = m.groupValues[3].toIntOrNull()
            resolveLunar(day, month, year, today)?.let { return DateMatch(it, lunar = true, range = m.range) }
        }
        DATE_LUNAR_VI.find(input)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            val year = m.groupValues[3].toIntOrNull()
            resolveLunar(day, month, year, today)?.let { return DateMatch(it, lunar = true, range = m.range) }
        }
        DATE_VI_WORDS.find(input)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            val year = m.groupValues[3].toIntOrNull()
            resolveSolar(day, month, year, today)?.let { return DateMatch(it, lunar = false, range = m.range) }
        }
        DATE_NUM.find(input)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            val year = m.groupValues[3].toIntOrNull()
            resolveSolar(day, month, year, today)?.let { return DateMatch(it, lunar = false, range = m.range) }
        }
        DATE_VI_WEEKDAY.find(input)?.let { m ->
            val dow = parseViWeekday(m.groupValues[1]) ?: return@let
            val mod = m.groupValues[2].lowercase().replace(MULTI_SPACE, " ").trim()
            val date = when (mod) {
                "tuần sau", "tuần tới" -> {
                    val nextMon = previousOrSameMonday(today).plus(7, DateTimeUnit.DAY)
                    nextMon.plus(dow.isoDayNumber - 1, DateTimeUnit.DAY)
                }
                "tuần này" -> {
                    val thisMon = previousOrSameMonday(today)
                    thisMon.plus(dow.isoDayNumber - 1, DateTimeUnit.DAY)
                }
                else -> nextDayOfWeek(today, dow)
            }
            return DateMatch(date, lunar = false, range = m.range)
        }
        DATE_EN_WEEKDAY.find(input)?.let { m ->
            val mod = m.groupValues[1].lowercase()
            val dow = parseEnWeekday(m.groupValues[2]) ?: return@let
            val date = when (mod) {
                "next", "on" -> nextDayOfWeek(today, dow)
                else -> nextOrSameDayOfWeek(today, dow)
            }
            return DateMatch(date, lunar = false, range = m.range)
        }
        DATE_REL_DAY.find(input)?.let { m ->
            val word = m.groupValues[1].lowercase().replace(MULTI_SPACE, " ").trim()
            val date = when (word) {
                "hôm nay", "today" -> today
                "mai", "ngày mai", "tomorrow" -> today.plus(1, DateTimeUnit.DAY)
                "mốt", "ngày mốt", "ngày kia" -> today.plus(2, DateTimeUnit.DAY)
                else -> return@let
            }
            return DateMatch(date, lunar = false, range = m.range)
        }
        return null
    }

    private fun previousOrSameMonday(date: LocalDate): LocalDate =
        date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

    private fun nextDayOfWeek(date: LocalDate, target: DayOfWeek): LocalDate {
        val diff = (target.isoDayNumber - date.dayOfWeek.isoDayNumber).let { if (it <= 0) it + 7 else it }
        return date.plus(diff, DateTimeUnit.DAY)
    }

    private fun nextOrSameDayOfWeek(date: LocalDate, target: DayOfWeek): LocalDate {
        val diff = (target.isoDayNumber - date.dayOfWeek.isoDayNumber).let { if (it < 0) it + 7 else it }
        return date.plus(diff, DateTimeUnit.DAY)
    }

    private fun resolveSolar(day: Int, month: Int, explicitYear: Int?, today: LocalDate): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        if (explicitYear != null) {
            if (explicitYear !in 1900..2100) return null
            return runCatching { LocalDate(explicitYear, month, day) }.getOrNull()
        }
        val candidateThisYear = if (month == 2 && day == 29) {
            val leapYear = (today.year..today.year + 8).firstOrNull { y ->
                isLeapYear(y) && LocalDate(y, 2, 29) >= today
            } ?: return null
            return LocalDate(leapYear, 2, 29)
        } else {
            runCatching { LocalDate(today.year, month, day) }.getOrNull() ?: return null
        }
        return if (candidateThisYear < today) {
            runCatching { LocalDate(today.year + 1, month, day) }.getOrNull()
        } else {
            candidateThisYear
        }
    }

    private fun resolveLunar(day: Int, month: Int, explicitYear: Int?, today: LocalDate): LocalDate? {
        if (month !in 1..12 || day !in 1..30) return null
        if (explicitYear != null) {
            if (explicitYear !in 1900..2100) return null
            return LunarCalendar.toSolarRegular(day, month, explicitYear)
        }
        val currentLunarYear = LunarCalendar.fromSolar(today).year
        for (y in currentLunarYear..currentLunarYear + 2) {
            val solar = LunarCalendar.toSolarRegular(day, month, y) ?: continue
            if (solar >= today) return solar
        }
        return null
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    private fun parseViWeekday(raw: String): DayOfWeek? {
        val norm = raw.lowercase().replace(MULTI_SPACE, "")
        return when {
            norm == "cn" || norm == "chủnhật" -> DayOfWeek.SUNDAY
            norm == "t2" || norm == "thứ2" || norm == "thứhai" -> DayOfWeek.MONDAY
            norm == "t3" || norm == "thứ3" || norm == "thứba" -> DayOfWeek.TUESDAY
            norm == "t4" || norm == "thứ4" || norm == "thứtư" || norm == "thứtu" -> DayOfWeek.WEDNESDAY
            norm == "t5" || norm == "thứ5" || norm == "thứnăm" || norm == "thứnam" -> DayOfWeek.THURSDAY
            norm == "t6" || norm == "thứ6" || norm == "thứsáu" || norm == "thứsau" -> DayOfWeek.FRIDAY
            norm == "t7" || norm == "thứ7" || norm == "thứbảy" || norm == "thứbay" -> DayOfWeek.SATURDAY
            else -> null
        }
    }

    private fun parseEnWeekday(raw: String): DayOfWeek? = when (raw.lowercase()) {
        "mon", "monday" -> DayOfWeek.MONDAY
        "tue", "tues", "tuesday" -> DayOfWeek.TUESDAY
        "wed", "wednesday" -> DayOfWeek.WEDNESDAY
        "thu", "thur", "thurs", "thursday" -> DayOfWeek.THURSDAY
        "fri", "friday" -> DayOfWeek.FRIDAY
        "sat", "saturday" -> DayOfWeek.SATURDAY
        "sun", "sunday" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun removeRange(text: String, range: IntRange): String {
        val before = text.substring(0, range.first)
        val after = text.substring((range.last + 1).coerceAtMost(text.length))
        return "$before $after"
    }

    private fun cleanTitle(raw: String): String {
        var s = raw.replace(MULTI_SPACE, " ").trim()
        s = s.trim(',', '.', '-', ':', '·', ' ')
        s = s.replace(TRAILING_PREP, "").trim()
        s = s.trim(',', '.', '-', ':', '·', ' ')
        return s
    }
}

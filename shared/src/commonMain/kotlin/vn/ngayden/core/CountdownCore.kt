@file:OptIn(ExperimentalTime::class)

package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.number
import kotlinx.datetime.periodUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearsUntil
import kotlin.math.abs
import kotlin.math.round
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

data class CoreOccurrence(val date: LocalDate, val instant: Instant, val past: Boolean)

data class CoreCountComponent(
    val value: Long,
    val unit: CountUnit,
    val text: String = value.toString(),
    val workdayLabel: Boolean = false
)

object CountdownCore {
    fun daysUntil(
        target: LocalDate,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): Long = target.toEpochDays() - now.toLocalDateTime(zone).date.toEpochDays()

    fun nextMidnight(
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): Long = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()

    fun eventZone(event: CoreEvent, defaultZone: TimeZone): TimeZone =
        resolveTimeZone(event.zoneId) ?: defaultZone

    private fun atEventTime(date: LocalDate, time: LocalTime?, zone: TimeZone): Instant =
        if (time == null) date.atStartOfDayIn(zone) else LocalDateTime(date, time).toInstant(zone)

    private fun isPastCandidate(
        event: CoreEvent,
        candidate: Pair<LocalDate, Instant>,
        today: LocalDate,
        now: Instant
    ): Boolean = if (event.time == null && event.repeat != RepeatUnit.HOURS) {
        candidate.first < today
    } else {
        candidate.second < now
    }

    private fun nthOccurrence(
        event: CoreEvent,
        anchorInstant: Instant,
        n: Long,
        anchorLunar: LunarDate?,
        zone: TimeZone
    ): Pair<LocalDate, Instant> {
        if (n == 0L) return event.date to anchorInstant
        val step = event.interval.coerceIn(1, 999).toLong()
        return when (event.repeat) {
            RepeatUnit.HOURS -> {
                val inst = anchorInstant + (n * step).hours
                inst.toLocalDateTime(zone).date to inst
            }
            RepeatUnit.DAYS -> {
                val d = event.date.plus(n * step, DateTimeUnit.DAY)
                d to atEventTime(d, event.time, zone)
            }
            RepeatUnit.WEEKS -> {
                val d = event.date.plus(n * step, DateTimeUnit.WEEK)
                d to atEventTime(d, event.time, zone)
            }
            RepeatUnit.MONTHS -> {
                val d = event.date.plus(n * step, DateTimeUnit.MONTH)
                d to atEventTime(d, event.time, zone)
            }
            RepeatUnit.YEARS -> {
                val d = if (event.lunar && anchorLunar != null) {
                    val targetYear = anchorLunar.year + (n * step).toInt()
                    LunarCalendar.toSolarRegular(anchorLunar.day, anchorLunar.month, targetYear)
                        ?: event.date.plus(n * step, DateTimeUnit.YEAR)
                } else {
                    event.date.plus(n * step, DateTimeUnit.YEAR)
                }
                d to atEventTime(d, event.time, zone)
            }
            RepeatUnit.NONE -> event.date to anchorInstant
        }
    }

    private fun nextRecurringStep(
        event: CoreEvent,
        anchorInstant: Instant,
        now: Instant,
        today: LocalDate,
        anchorLunar: LunarDate?,
        zone: TimeZone
    ): Pair<Long, Pair<LocalDate, Instant>> {
        val step = event.interval.coerceIn(1, 999).toLong()
        val elapsed = when (event.repeat) {
            RepeatUnit.HOURS -> (now - anchorInstant).inWholeHours
            RepeatUnit.DAYS -> today.toEpochDays() - event.date.toEpochDays()
            RepeatUnit.WEEKS -> (today.toEpochDays() - event.date.toEpochDays()) / 7L
            RepeatUnit.MONTHS -> (today.year - event.date.year) * 12L + (today.month.number - event.date.month.number)
            RepeatUnit.YEARS -> if (event.lunar && anchorLunar != null) {
                (LunarCalendar.fromSolar(today).year - anchorLunar.year).toLong()
            } else {
                (today.year - event.date.year).toLong()
            }
            RepeatUnit.NONE -> 0L
        }
        var n = (elapsed / step).coerceAtLeast(0L)
        var recurring = nthOccurrence(event, anchorInstant, n, anchorLunar, zone)
        while (n > 0L && !isPastCandidate(event, nthOccurrence(event, anchorInstant, n - 1L, anchorLunar, zone), today, now)) {
            n--
            recurring = nthOccurrence(event, anchorInstant, n, anchorLunar, zone)
        }
        while (isPastCandidate(event, recurring, today, now)) {
            n++
            recurring = nthOccurrence(event, anchorInstant, n, anchorLunar, zone)
        }
        return n to recurring
    }

    /** The first day of the stretch that is on now or comes next, or of the last one there was. */
    fun start(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): CoreOccurrence {
        val ez = eventZone(event, zone)
        val today = now.toLocalDateTime(ez).date
        // Seen from as many days ago as it lasts, the next first day is the one that may be under way.
        val from = if (event.lasts > 0 && event.repeat != RepeatUnit.HOURS) today.minus(event.lasts, DateTimeUnit.DAY).atStartOfDayIn(ez) else now
        return occurrence(event.copy(lasts = 0), from, ez)
    }

    /**
     * What an event of several days counts to right now: its first day; once begun, its last day; then the days since that one.
     * An event of a single day comes back as it is.
     */
    fun leg(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): CoreEvent {
        if (event.lasts <= 0) return event
        val single = event.copy(lasts = 0)
        if (event.repeat == RepeatUnit.HOURS) return single
        val today = now.toLocalDateTime(eventZone(event, zone)).date
        val first = start(event, now, zone)
        val begun = first.past || first.date < today || (event.time != null && first.date == today && first.instant <= now)
        if (!begun) return single
        val last = single.copy(date = first.date.plus(event.lasts, DateTimeUnit.DAY), time = null, repeat = RepeatUnit.NONE, extraDates = emptyList(), lunar = false)
        return if (first.past) last else last.copy(startDate = first.date, display = DisplayMode.AUTO, under = true)
    }

    fun occurrence(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): CoreOccurrence {
        if (event.lasts > 0) return occurrence(leg(event, now, zone), now, zone)
        val ez = eventZone(event, zone)
        val today = now.toLocalDateTime(ez).date
        val anchorInstant = atEventTime(event.date, event.time, ez)
        val anchor = event.date to anchorInstant
        val anchorLunar = if (event.lunar && event.repeat == RepeatUnit.YEARS) LunarCalendar.fromSolar(event.date) else null
        var recurring = anchor
        if (event.repeat != RepeatUnit.NONE && isPastCandidate(event, anchor, today, now)) {
            recurring = nextRecurringStep(event, anchorInstant, now, today, anchorLunar, ez).second
        }
        val choices = event.extraDates.distinct().map { it to atEventTime(it, event.time, ez) } + recurring
        val selected = choices.filterNot { isPastCandidate(event, it, today, now) }.minByOrNull { it.second }
            ?: choices.maxBy { it.second }
        return CoreOccurrence(selected.first, selected.second, isPastCandidate(event, selected, today, now))
    }

    fun progress(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): Float {
        if (event.lasts > 0) return progress(leg(event, now, zone), now, zone)
        val ez = eventZone(event, zone)
        val occ = occurrence(event, now, ez)
        if (occ.past) return 1f
        val today = now.toLocalDateTime(ez).date
        var startInstant = event.startDate.atStartOfDayIn(ez)
        if (event.repeat != RepeatUnit.NONE) {
            val anchorInstant = atEventTime(event.date, event.time, ez)
            val anchor = event.date to anchorInstant
            val anchorLunar = if (event.lunar && event.repeat == RepeatUnit.YEARS) LunarCalendar.fromSolar(event.date) else null
            if (isPastCandidate(event, anchor, today, now)) {
                val (n, recurring) = nextRecurringStep(event, anchorInstant, now, today, anchorLunar, ez)
                if (n > 0L && occ.instant == recurring.second) {
                    startInstant = nthOccurrence(event, anchorInstant, n - 1L, anchorLunar, ez).second
                }
            }
        }
        val nowMs = now.toEpochMilliseconds()
        val startMs = startInstant.toEpochMilliseconds()
        val endMs = occ.instant.toEpochMilliseconds()
        if (nowMs >= endMs) return 1f
        if (nowMs <= startMs) return 0f
        return ((nowMs - startMs).toDouble() / (endMs - startMs).toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun dotCycleRawDays(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): Int {
        if (event.lasts > 0) return dotCycleRawDays(leg(event, now, zone), now, zone)
        val ez = eventZone(event, zone)
        val occ = occurrence(event, now, ez)
        val today = now.toLocalDateTime(ez).date
        var cycleStart = event.startDate
        if (event.repeat != RepeatUnit.NONE) {
            val anchorInstant = atEventTime(event.date, event.time, ez)
            val anchor = event.date to anchorInstant
            val anchorLunar = if (event.lunar && event.repeat == RepeatUnit.YEARS) LunarCalendar.fromSolar(event.date) else null
            if (isPastCandidate(event, anchor, today, now)) {
                val (n, recurring) = nextRecurringStep(event, anchorInstant, now, today, anchorLunar, ez)
                if (occ.instant == recurring.second) {
                    cycleStart = nthOccurrence(event, anchorInstant, n - 1L, anchorLunar, ez).first
                }
            } else if (occ.instant == anchorInstant) {
                cycleStart = nthOccurrence(event, anchorInstant, -1L, anchorLunar, ez).first
            }
        }
        val span = (occ.date.toEpochDays() - cycleStart.toEpochDays()).toInt()
        return if (span > 0) span else maxOf(1, abs(occ.date.toEpochDays() - today.toEpochDays()).toInt())
    }

    /** Returns (capped total dots 1..60, elapsed dots 0..total) for the Hạt ngày dot-cycle card. */
    fun dotCycle(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): Pair<Int, Int> {
        if (event.lasts > 0) return dotCycle(leg(event, now, zone), now, zone)
        val ez = eventZone(event, zone)
        val occ = occurrence(event, now, ez)
        val today = now.toLocalDateTime(ez).date
        val rawTotal = dotCycleRawDays(event, now, ez)
        val total = rawTotal.coerceIn(1, 60)
        val rawRemaining = (occ.date.toEpochDays() - today.toEpochDays()).toInt()
        if (occ.past || rawRemaining <= 0) return total to total
        val rawPassed = (rawTotal - rawRemaining).coerceAtLeast(0)
        val passed = when {
            rawPassed <= 0 -> 0
            rawTotal <= 60 -> rawPassed.coerceIn(0, total)
            rawRemaining < total -> (total - rawRemaining).coerceIn(0, total)
            else -> round((rawPassed.toDouble() / rawTotal.toDouble()) * total).toInt().coerceIn(0, total - 1)
        }
        return total to passed
    }

    fun countedDays(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): Long {
        if (event.lasts > 0) return countedDays(leg(event, now, zone), now, zone)
        val ez = eventZone(event, zone)
        val today = now.toLocalDateTime(ez).date
        val target = occurrence(event, now, ez).date
        val raw = target.toEpochDays() - today.toEpochDays()
        if (raw == 0L || (event.excludedWeekdays.isEmpty() && event.excludedDates.isEmpty() && !event.skipHolidays)) {
            return if (raw < 0L && event.after == AfterPolicy.FIRST_DAY) raw - 1L else raw
        }
        val low = minOf(today, target)
        val high = maxOf(today, target)
        val total = high.toEpochDays() - low.toEpochDays()
        val full = total / 7L
        val remainder = (total % 7L).toInt()
        var count = full * (7 - event.excludedWeekdays.size)
        var cursor = low.plus(full * 7L, DateTimeUnit.DAY)
        repeat(remainder) {
            if (cursor.dayOfWeek.isoDayNumber !in event.excludedWeekdays) count++
            cursor = cursor.plus(1, DateTimeUnit.DAY)
        }
        val extraExcluded = if (event.skipHolidays) {
            val hols = (low.year..high.year).flatMap { Holidays.offDays(it) }
            if (event.excludedDates.isEmpty()) hols.toSet() else event.excludedDates + hols
        } else {
            event.excludedDates
        }
        count -= extraExcluded.count { it >= low && it < high && it.dayOfWeek.isoDayNumber !in event.excludedWeekdays }
        return if (raw < 0L) -count else count
    }

    /** True when an AUTO event runs as an hours:minutes clock (within 24h of occurrence, except a date-only event on its own day). */
    fun inAutoClockWindow(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault(),
        occ: CoreOccurrence = occurrence(event, now, zone),
        marginSeconds: Long = 0L
    ): Boolean {
        if (event.lasts > 0) return inAutoClockWindow(leg(event, now, zone), now, zone, occ, marginSeconds)
        // Halfway through a trip people count days, not the hours to midnight.
        if (event.under) return false
        val ez = eventZone(event, zone)
        val timed = event.time != null || event.repeat == RepeatUnit.HOURS
        // A date-only event's own day shows the today message, not a clock.
        return abs(floorDiffSeconds(now, occ.instant)) < 86400L + marginSeconds &&
            (timed || daysUntil(occ.date, now, ez) != 0L)
    }

    /** Largest whole unit left (years, months, days); under 100 days stays in days, the final 24 hours run as a clock. */
    private fun autoUnits(
        event: CoreEvent,
        now: Instant,
        ez: TimeZone,
        occ: CoreOccurrence,
        seconds: Boolean
    ): Set<CountUnit> {
        if (inAutoClockWindow(event, now, ez, occ)) {
            return if (seconds) setOf(CountUnit.HOURS, CountUnit.MINUTES, CountUnit.SECONDS)
            else setOf(CountUnit.HOURS, CountUnit.MINUTES)
        }
        if (event.excludedWeekdays.isNotEmpty() || event.excludedDates.isNotEmpty() || event.skipHolidays) {
            return setOf(CountUnit.DAYS)
        }
        // "Day 1205" is what this way of counting is for, not "3 years".
        if (occ.past && event.after == AfterPolicy.FIRST_DAY) return setOf(CountUnit.DAYS)
        val today = now.toLocalDateTime(ez).date
        if (abs(occ.date.toEpochDays() - today.toEpochDays()) < 100L) return setOf(CountUnit.DAYS)
        val p = minOf(today, occ.date).periodUntil(maxOf(today, occ.date))
        return setOf(
            when {
                p.years > 0 -> CountUnit.YEARS
                p.months > 0 -> CountUnit.MONTHS
                p.days >= 7 -> CountUnit.WEEKS
                else -> CountUnit.DAYS
            }
        )
    }

    fun components(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault(),
        seconds: Boolean = true
    ): List<CoreCountComponent> {
        if (event.lasts > 0) return components(leg(event, now, zone), now, zone, seconds)
        val ez = eventZone(event, zone)
        val occ = occurrence(event, now, ez)
        if (occ.past && event.after == AfterPolicy.ZERO) {
            return listOf(CoreCountComponent(0L, CountUnit.DAYS, "0", workdayLabel = event.skipHolidays))
        }
        val chosen = when (event.display) {
            DisplayMode.AUTO -> autoUnits(event, now, ez, occ, seconds)
            DisplayMode.WEEKS -> setOf(CountUnit.WEEKS, CountUnit.DAYS)
            DisplayMode.MONTHS -> setOf(CountUnit.MONTHS, CountUnit.DAYS)
            DisplayMode.YEARS -> setOf(CountUnit.YEARS, CountUnit.MONTHS, CountUnit.DAYS)
            DisplayMode.LIVE -> if (seconds) {
                setOf(CountUnit.DAYS, CountUnit.HOURS, CountUnit.MINUTES, CountUnit.SECONDS)
            } else {
                setOf(CountUnit.DAYS, CountUnit.HOURS, CountUnit.MINUTES)
            }
            DisplayMode.CUSTOM -> event.units
                .ifEmpty { setOf(CountUnit.DAYS) }
                .filter { seconds || it != CountUnit.SECONDS }
                .toSet()
                .ifEmpty { setOf(CountUnit.MINUTES) }
        }
        val hasClock = chosen.any { it == CountUnit.HOURS || it == CountUnit.MINUTES || it == CountUnit.SECONDS }
        if (daysUntil(occ.date, now, ez) == 0L && !hasClock) return emptyList()
        if (chosen == setOf(CountUnit.DAYS)) {
            val d = abs(countedDays(event, now, ez))
            return listOf(CoreCountComponent(d, CountUnit.DAYS, d.toString(), workdayLabel = event.skipHolidays))
        }
        if (chosen == setOf(CountUnit.WEEKS, CountUnit.DAYS)) {
            val days = abs(countedDays(event, now, ez))
            return listOf(
                CoreCountComponent(days / 7L, CountUnit.WEEKS, (days / 7L).toString()),
                CoreCountComponent(days % 7L, CountUnit.DAYS, (days % 7L).toString(), workdayLabel = event.skipHolidays)
            )
        }
        val raw = mutableListOf<Pair<CountUnit, Long>>()
        if (!hasClock) {
            val today = now.toLocalDateTime(ez).date
            var cursorDate = minOf(today, occ.date)
            val endDate = maxOf(today, occ.date)
            for (unit in CountUnit.entries.filter { it in chosen }) {
                val value = when (unit) {
                    CountUnit.YEARS -> cursorDate.yearsUntil(endDate).toLong().coerceAtLeast(0L)
                    CountUnit.MONTHS -> cursorDate.monthsUntil(endDate).toLong().coerceAtLeast(0L)
                    CountUnit.WEEKS -> ((endDate.toEpochDays() - cursorDate.toEpochDays()) / 7L).coerceAtLeast(0L)
                    CountUnit.DAYS -> (endDate.toEpochDays() - cursorDate.toEpochDays()).coerceAtLeast(0L)
                    CountUnit.HOURS, CountUnit.MINUTES, CountUnit.SECONDS -> 0L
                }
                raw.add(unit to value)
                cursorDate = when (unit) {
                    CountUnit.YEARS -> cursorDate.plus(value, DateTimeUnit.YEAR)
                    CountUnit.MONTHS -> cursorDate.plus(value, DateTimeUnit.MONTH)
                    CountUnit.WEEKS -> cursorDate.plus(value, DateTimeUnit.WEEK)
                    CountUnit.DAYS -> cursorDate.plus(value, DateTimeUnit.DAY)
                    CountUnit.HOURS, CountUnit.MINUTES, CountUnit.SECONDS -> cursorDate
                }
            }
        } else {
            var cursorInstant = if (occ.instant < now) occ.instant else now
            val endInstant = if (occ.instant < now) now else occ.instant
            val endLdt = endInstant.toLocalDateTime(ez)
            for (unit in CountUnit.entries.filter { it in chosen }) {
                val value = when (unit) {
                    CountUnit.YEARS -> {
                        val curLdt = cursorInstant.toLocalDateTime(ez)
                        val adjEnd = if (endLdt.date > curLdt.date && endLdt.time < curLdt.time) {
                            endLdt.date.minus(1, DateTimeUnit.DAY)
                        } else endLdt.date
                        curLdt.date.yearsUntil(adjEnd).toLong().coerceAtLeast(0L)
                    }
                    CountUnit.MONTHS -> {
                        val curLdt = cursorInstant.toLocalDateTime(ez)
                        val adjEnd = if (endLdt.date > curLdt.date && endLdt.time < curLdt.time) {
                            endLdt.date.minus(1, DateTimeUnit.DAY)
                        } else endLdt.date
                        curLdt.date.monthsUntil(adjEnd).toLong().coerceAtLeast(0L)
                    }
                    CountUnit.WEEKS -> {
                        val curLdt = cursorInstant.toLocalDateTime(ez)
                        val adjEnd = if (endLdt.date > curLdt.date && endLdt.time < curLdt.time) {
                            endLdt.date.minus(1, DateTimeUnit.DAY)
                        } else endLdt.date
                        ((adjEnd.toEpochDays() - curLdt.date.toEpochDays()) / 7L).coerceAtLeast(0L)
                    }
                    CountUnit.DAYS -> floorDiffSeconds(cursorInstant, endInstant).coerceAtLeast(0L) / 86400L
                    CountUnit.HOURS -> floorDiffSeconds(cursorInstant, endInstant).coerceAtLeast(0L) / 3600L
                    CountUnit.MINUTES -> floorDiffSeconds(cursorInstant, endInstant).coerceAtLeast(0L) / 60L
                    CountUnit.SECONDS -> floorDiffSeconds(cursorInstant, endInstant).coerceAtLeast(0L)
                }
                raw.add(unit to value)
                cursorInstant = when (unit) {
                    CountUnit.YEARS -> {
                        val curLdt = cursorInstant.toLocalDateTime(ez)
                        LocalDateTime(curLdt.date.plus(value, DateTimeUnit.YEAR), curLdt.time).toInstant(ez)
                    }
                    CountUnit.MONTHS -> {
                        val curLdt = cursorInstant.toLocalDateTime(ez)
                        LocalDateTime(curLdt.date.plus(value, DateTimeUnit.MONTH), curLdt.time).toInstant(ez)
                    }
                    CountUnit.WEEKS -> {
                        val curLdt = cursorInstant.toLocalDateTime(ez)
                        LocalDateTime(curLdt.date.plus(value, DateTimeUnit.WEEK), curLdt.time).toInstant(ez)
                    }
                    CountUnit.DAYS -> cursorInstant + (value * 86400L).seconds
                    CountUnit.HOURS -> cursorInstant + (value * 3600L).seconds
                    CountUnit.MINUTES -> cursorInstant + (value * 60L).seconds
                    CountUnit.SECONDS -> cursorInstant + value.seconds
                }
            }
        }
        val liveClock = event.display == DisplayMode.LIVE || (event.display == DisplayMode.AUTO && hasClock)
        if (liveClock) {
            while (raw.size > 2 && raw.first().second == 0L) raw.removeAt(0)
        }
        // A custom set without days (e.g. weeks only) rounds a short wait down to "0 weeks": show the days instead.
        if (!hasClock && raw.all { it.second == 0L }) {
            val d = abs(countedDays(event, now, ez))
            return listOf(CoreCountComponent(d, CountUnit.DAYS, d.toString(), workdayLabel = event.skipHolidays))
        }
        return raw.mapIndexed { index, (unit, value) ->
            val formatted = if (liveClock && index > 0 && (unit == CountUnit.MINUTES || unit == CountUnit.SECONDS)) {
                value.toString().padStart(2, '0')
            } else {
                value.toString()
            }
            CoreCountComponent(value, unit, formatted, workdayLabel = false)
        }
    }

    fun visible(
        event: CoreEvent,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): Boolean = !event.archived && !(
        event.after in setOf(AfterPolicy.HIDE, AfterPolicy.ARCHIVE, AfterPolicy.DELETE) &&
            occurrence(event, now, zone).past
    )

    fun sorted(
        events: List<CoreEvent>,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): List<CoreEvent> = events.sortedWith(
        compareBy<CoreEvent> { occurrence(it, now, zone).past }
            .thenBy { occurrence(it, now, zone).instant }
            .thenBy { it.id }
    )

    fun widgetOrder(
        events: List<CoreEvent>,
        autoStyle: Boolean,
        chronological: Boolean,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): List<CoreEvent> {
        if (!autoStyle) return if (chronological) sorted(events, now, zone) else events
        return events.map { it to occurrence(it, now, zone) }
            .sortedWith(
                compareBy<Pair<CoreEvent, CoreOccurrence>> { it.second.past }
                    .thenComparator { a, b ->
                        if (a.second.past) b.second.instant.compareTo(a.second.instant)
                        else a.second.instant.compareTo(b.second.instant)
                    }
                    .thenBy { it.first.id }
            )
            .map { it.first }
    }

    private fun floorDiffSeconds(start: Instant, end: Instant): Long {
        val sec = end.epochSeconds - start.epochSeconds
        return if (end.nanosecondsOfSecond < start.nanosecondsOfSecond) sec - 1L else sec
    }
}

// kotlinx-datetime 0.7.1 on Windows (TzdbInRegistry) maps IANA IDs via CLDR windowsZones.xml,
// which keeps legacy IDs such as Asia/Saigon instead of Asia/Ho_Chi_Minh.
private val IANA_WINDOWS_ALIASES = mapOf(
    "Asia/Ho_Chi_Minh" to "Asia/Saigon",
    "Asia/Kolkata" to "Asia/Calcutta",
    "Europe/Kyiv" to "Europe/Kiev",
    "Asia/Yangon" to "Asia/Rangoon",
    "Asia/Kathmandu" to "Asia/Katmandu",
)

internal fun resolveTimeZone(id: String): TimeZone? {
    if (id.isBlank()) return null
    runCatching { TimeZone.of(id) }.getOrNull()?.let { return it }
    val alias = IANA_WINDOWS_ALIASES[id] ?: return null
    return runCatching { TimeZone.of(alias) }.getOrNull()
}

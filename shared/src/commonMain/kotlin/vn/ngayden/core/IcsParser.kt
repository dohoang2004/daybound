@file:OptIn(ExperimentalTime::class)

package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime

data class IcsEvent(
    val title: String,
    val date: LocalDate,
    val time: LocalTime?,
    val zoneId: String,
    val notes: String,
    val location: String,
    val repeat: RepeatUnit,
    val interval: Int,
    val lasts: Int = 0
)

object IcsParser {
    const val MAX_EVENTS = 500

    fun parse(
        text: String,
        zone: TimeZone = TimeZone.currentSystemDefault(),
        maxEvents: Int = MAX_EVENTS
    ): List<IcsEvent> {
        val lines = unfold(text)
        val out = mutableListOf<IcsEvent>()
        var inEvent = false
        var nestedDepth = 0
        var summary = ""
        var description = ""
        var location = ""
        var rrule = ""
        var dtStartParams: Map<String, String> = emptyMap()
        var dtStartValue = ""
        var dtEndParams: Map<String, String> = emptyMap()
        var dtEndValue = ""
        var duration = ""

        fun resetEvent() {
            summary = ""
            description = ""
            location = ""
            rrule = ""
            dtStartParams = emptyMap()
            dtStartValue = ""
            dtEndParams = emptyMap()
            dtEndValue = ""
            duration = ""
        }

        for (line in lines) {
            val upper = line.trim().uppercase()
            if (upper == "BEGIN:VEVENT") {
                inEvent = true
                nestedDepth = 0
                resetEvent()
                continue
            }
            if (!inEvent) continue
            if (upper == "END:VEVENT" && nestedDepth == 0) {
                val parsedStart = parseDtStart(dtStartValue, dtStartParams, zone)
                if (parsedStart != null) {
                    val (date, time, zoneId) = parsedStart
                    val (repeat, interval) = parseRrule(rrule)
                    out.add(
                        IcsEvent(
                            title = CoreEvent.normalizeTitle(unescape(summary)),
                            date = date,
                            time = time,
                            zoneId = zoneId,
                            notes = unescape(description).take(4000),
                            location = unescape(location).trim().take(CoreEvent.MAX_LOCATION_LENGTH),
                            repeat = repeat,
                            interval = interval,
                            lasts = lasts(parsedStart, parseDtStart(dtEndValue, dtEndParams, zone), duration, zone)
                        )
                    )
                    if (out.size >= maxEvents) break
                }
                inEvent = false
                continue
            }
            if (upper.startsWith("BEGIN:")) {
                nestedDepth++
                continue
            }
            if (upper.startsWith("END:")) {
                if (nestedDepth > 0) nestedDepth--
                continue
            }
            if (nestedDepth > 0) continue

            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val header = line.substring(0, colon)
            val value = line.substring(colon + 1)
            val parts = header.split(';')
            val propName = parts[0].trim().uppercase()
            val params = mutableMapOf<String, String>()
            for (i in 1 until parts.size) {
                val eq = parts[i].indexOf('=')
                if (eq > 0) {
                    val k = parts[i].substring(0, eq).trim().uppercase()
                    val v = parts[i].substring(eq + 1).trim().trim('"')
                    params[k] = v
                }
            }
            when (propName) {
                "SUMMARY" -> summary = value
                "DESCRIPTION" -> description = value
                "LOCATION" -> location = value
                "RRULE" -> rrule = value
                "DTSTART" -> {
                    dtStartParams = params
                    dtStartValue = value.trim()
                }
                "DTEND" -> {
                    dtEndParams = params
                    dtEndValue = value.trim()
                }
                "DURATION" -> duration = value.trim()
            }
        }
        return out
    }

    private fun lasts(start: Triple<LocalDate, LocalTime?, String>, end: Triple<LocalDate, LocalTime?, String>?, duration: String, zone: TimeZone): Int {
        // Days end on the morning after the last one.
        if (start.second == null && end != null) return (end.first.toEpochDays() - start.first.toEpochDays() - 1).toInt().coerceIn(0, CoreEvent.MAX_LASTS)
        fun at(day: Triple<LocalDate, LocalTime?, String>) = LocalDateTime(day.first, day.second ?: LocalTime(0, 0)).toInstant(resolveTimeZone(day.third) ?: zone)
        val from = at(start)
        val to = if (end != null) at(end) else from + (parseDuration(duration) ?: return 0).seconds
        return CalendarSyncCore.lasts(from, to, resolveTimeZone(start.third) ?: zone)
    }

    /** "P5D", "PT90M", "P1DT12H", "P2W" in seconds. */
    fun parseDuration(value: String): Long? {
        val m = DURATION.matchEntire(value.trim().uppercase()) ?: return null
        return listOf(604_800L, 86_400L, 3_600L, 60L, 1L).withIndex().sumOf { (i, seconds) -> (m.groupValues[i + 1].toLongOrNull() ?: 0L) * seconds }.takeIf { it > 0L }
    }
    private val DURATION = Regex("""\+?P(?:(\d{1,5})W)?(?:(\d{1,5})D)?(?:T(?:(\d{1,6})H)?(?:(\d{1,7})M)?(?:(\d{1,8})S)?)?""")

    fun unfold(text: String): List<String> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val out = mutableListOf<String>()
        for (raw in normalized.split('\n')) {
            if ((raw.startsWith(' ') || raw.startsWith('\t')) && out.isNotEmpty()) {
                out[out.lastIndex] = out.last() + raw.substring(1)
            } else {
                out.add(raw)
            }
        }
        return out
    }

    fun unescape(value: String): String {
        if (!value.contains('\\')) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                val next = value[i + 1]
                when (next) {
                    'n', 'N' -> sb.append('\n')
                    ',' -> sb.append(',')
                    ';' -> sb.append(';')
                    '\\' -> sb.append('\\')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun parseDtStart(
        value: String,
        params: Map<String, String>,
        defaultZone: TimeZone
    ): Triple<LocalDate, LocalTime?, String>? {
        if (value.isBlank()) return null
        val isDateValue = params["VALUE"]?.equals("DATE", ignoreCase = true) == true
        if (isDateValue || (value.length == 8 && value.all { it.isDigit() })) {
            val date = parseBasicDate(value.take(8)) ?: return null
            return Triple(date, null, "")
        }
        val tIndex = value.indexOf('T')
        if (tIndex != 8) return null
        val date = parseBasicDate(value.substring(0, 8)) ?: return null
        val isUtc = value.endsWith("Z", ignoreCase = true)
        val timeStr = value.substring(9).removeSuffix("Z").removeSuffix("z")
        val time = parseBasicTime(timeStr) ?: return null
        val ldt = LocalDateTime(date, time)
        if (isUtc) {
            val zdt = ldt.toInstant(TimeZone.UTC).toLocalDateTime(defaultZone)
            return Triple(zdt.date, LocalTime(zdt.hour, zdt.minute), "")
        }
        val tzid = params["TZID"]
        if (!tzid.isNullOrBlank()) {
            val direct = runCatching { TimeZone.of(tzid) }.getOrNull()
            val resolvedId = when {
                direct != null -> direct.id
                resolveTimeZone(tzid) != null -> tzid
                else -> ""
            }
            return Triple(date, LocalTime(time.hour, time.minute), resolvedId)
        }
        return Triple(date, LocalTime(time.hour, time.minute), "")
    }

    private fun parseBasicDate(raw: String): LocalDate? {
        if (raw.length != 8 || !raw.all { it.isDigit() }) return null
        val y = raw.substring(0, 4).toInt()
        val m = raw.substring(4, 6).toInt()
        val d = raw.substring(6, 8).toInt()
        return runCatching { LocalDate(y, m, d) }.getOrNull()
    }

    private fun parseBasicTime(raw: String): LocalTime? {
        if ((raw.length != 6 && raw.length != 4) || !raw.all { it.isDigit() }) return null
        val h = raw.substring(0, 2).toInt()
        val min = raw.substring(2, 4).toInt()
        val sec = if (raw.length == 6) raw.substring(4, 6).toInt() else 0
        return runCatching { LocalTime(h, min, sec) }.getOrNull()
    }

    private fun parseRrule(rrule: String): Pair<RepeatUnit, Int> {
        if (rrule.isBlank()) return RepeatUnit.NONE to 1
        var freq: RepeatUnit? = null
        var interval = 1
        for (part in rrule.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val k = part.substring(0, eq).trim().uppercase()
            val v = part.substring(eq + 1).trim().uppercase()
            when (k) {
                "FREQ" -> freq = when (v) {
                    "HOURLY" -> RepeatUnit.HOURS
                    "DAILY" -> RepeatUnit.DAYS
                    "WEEKLY" -> RepeatUnit.WEEKS
                    "MONTHLY" -> RepeatUnit.MONTHS
                    "YEARLY" -> RepeatUnit.YEARS
                    else -> null
                }
                "INTERVAL" -> v.toIntOrNull()?.let { interval = it.coerceIn(1, 999) }
            }
        }
        return (freq ?: RepeatUnit.NONE) to interval
    }
}

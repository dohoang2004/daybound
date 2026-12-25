@file:OptIn(ExperimentalTime::class)

package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

data class CoreCalRow(
    val title: String,
    val dtStart: Long,
    val dtEnd: Long,
    val allDay: Boolean,
    val tz: String,
    val rrule: String? = null,
    val description: String = "",
    val location: String = "",
    val reminders: List<Int> = emptyList()
)

enum class SyncAction { NONE, PUSH, PULL, CONFLICT_KEEP_DB, DELETE_CAL, ARCHIVE_DB }

data class SyncEventData(
    val event: CoreEvent,
    val title: String,
    val notes: String = "",
    val location: String = "",
    val checklist: List<CoreCheckItem> = emptyList(),
    val reminders: List<Long> = emptyList()
)

data class PulledEventData(
    val title: String,
    val date: LocalDate,
    val time: LocalTime?,
    val zoneId: String,
    val repeat: RepeatUnit,
    val interval: Int,
    val notes: String,
    val location: String,
    val checklist: List<CoreCheckItem>,
    val reminders: List<Long>,
    val lasts: Int = 0
)

object CalendarSyncCore {
    const val MARKER_PREFIX = "Daybound #"
    const val PULL_TAG = "#daybound"
    const val MAX_REMINDERS = 5

    private val MARKER_REGEX = Regex("^Daybound\\s+#(\\d+)$")
    private val SIMPLE_RRULE_KEYS = setOf("FREQ", "INTERVAL", "WKST")

    // FIPS 180-4 SHA-256 constants.
    private val SHA256_K = intArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(),
        0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
        0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
        0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc,
        0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(),
        0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
        0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(),
        0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
        0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(),
        0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt()
    )
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun toRow(
        data: SyncEventData,
        today: LocalDate,
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): CoreCalRow {
        val event = data.event
        val effectiveZone = resolveZone(event.zoneId, zone)
        val noRrule = event.lunar || event.repeat == RepeatUnit.HOURS || event.repeat == RepeatUnit.NONE
        val primaryEvent = event.copy(extraDates = emptyList(), lasts = 0)
        val now = today.atStartOfDayIn(effectiveZone)
        val occ = if (event.lunar || event.repeat == RepeatUnit.HOURS) {
            CountdownCore.occurrence(primaryEvent, now, effectiveZone)
        } else null

        val allDay = event.time == null
        val dtStart: Long
        val dtEnd: Long
        val tz: String
        if (allDay) {
            val targetDate = occ?.date ?: event.date
            dtStart = targetDate.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
            dtEnd = targetDate.plus(1 + event.lasts, DateTimeUnit.DAY).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
            tz = "UTC"
        } else {
            val startInstant = when {
                event.repeat == RepeatUnit.HOURS && occ != null -> occ.instant
                occ != null -> LocalDateTime(occ.date, event.time).toInstant(effectiveZone)
                else -> LocalDateTime(event.date, event.time).toInstant(effectiveZone)
            }
            dtStart = startInstant.toEpochMilliseconds()
            dtEnd = if (event.lasts == 0) (startInstant + 1.hours).toEpochMilliseconds() else {
                // An hour long on its last day too, without running into the next one.
                val first = startInstant.toLocalDateTime(effectiveZone)
                val time = if (first.hour == 23) LocalTime(23, 59) else LocalTime(first.hour + 1, first.minute)
                LocalDateTime(first.date.plus(event.lasts, DateTimeUnit.DAY), time).toInstant(effectiveZone).toEpochMilliseconds()
            }
            tz = effectiveZone.id
        }

        val rrule = if (noRrule) null else {
            val freq = when (event.repeat) {
                RepeatUnit.DAYS -> "DAILY"
                RepeatUnit.WEEKS -> "WEEKLY"
                RepeatUnit.MONTHS -> "MONTHLY"
                RepeatUnit.YEARS -> "YEARLY"
                else -> null
            }
            freq?.let { "FREQ=$it;INTERVAL=${event.interval.coerceIn(1, 999)}" }
        }

        val description = buildDescription(data.notes, data.checklist, event.id)
        val reminders = data.reminders
            .filter { it >= 0L }
            .map { (it / 60L).toInt().coerceAtLeast(0) }
            .distinct()
            .sorted()
            .take(MAX_REMINDERS)

        return CoreCalRow(
            title = CoreEvent.normalizeTitle(data.title),
            dtStart = dtStart,
            dtEnd = dtEnd,
            allDay = allDay,
            tz = tz,
            rrule = rrule,
            description = description,
            location = data.location.trim().take(CoreEvent.MAX_LOCATION_LENGTH),
            reminders = reminders
        )
    }

    fun fromRow(
        row: CoreCalRow,
        existing: CoreEvent?,
        zone: TimeZone = TimeZone.currentSystemDefault()
    ): PulledEventData {
        val title = CoreEvent.normalizeTitle(row.title)
        val date: LocalDate
        val time: LocalTime?
        val zoneId: String
        if (row.allDay) {
            date = Instant.fromEpochMilliseconds(row.dtStart).toLocalDateTime(TimeZone.UTC).date
            time = null
            zoneId = existing?.zoneId ?: ""
        } else {
            val rowZone = resolveZone(row.tz, zone)
            val ldt = Instant.fromEpochMilliseconds(row.dtStart).toLocalDateTime(rowZone)
            date = ldt.date
            time = LocalTime(ldt.hour, ldt.minute)
            zoneId = when {
                row.tz.isBlank() || row.tz == zone.id -> if (existing != null && existing.zoneId == zone.id) existing.zoneId else ""
                else -> rowZone.id
            }
        }

        val parsedRrule = parseRrule(row.rrule)
        val (repeat, interval) = if (row.rrule.isNullOrBlank() && existing != null && (existing.lunar || existing.repeat == RepeatUnit.HOURS)) {
            existing.repeat to existing.interval
        } else {
            parsedRrule
        }

        val (notes, checklist) = parseDescription(row.description)
        val location = row.location.trim().take(CoreEvent.MAX_LOCATION_LENGTH)
        val reminders = row.reminders
            .filter { it >= 0 }
            .map { it.toLong() * 60L }
            .filter { it in 0L..31_536_000L }
            .distinct()
            .sorted()

        return PulledEventData(
            title = title,
            date = date,
            time = time,
            zoneId = zoneId,
            repeat = repeat,
            interval = interval,
            notes = notes.take(4000),
            location = location,
            checklist = CoreEvent.normalizeChecklist(checklist),
            reminders = reminders,
            lasts = lasts(row, zone)
        )
    }

    /** Days a row goes on after its first. A party that ends after midnight is still one day. */
    fun lasts(row: CoreCalRow, zone: TimeZone = TimeZone.currentSystemDefault()): Int {
        val ez = if (row.allDay) TimeZone.UTC else resolveZone(row.tz, zone)
        return lasts(Instant.fromEpochMilliseconds(row.dtStart), Instant.fromEpochMilliseconds(row.dtEnd), ez)
    }

    fun lasts(startMs: Long, endMs: Long, zoneId: String): Int =
        lasts(Instant.fromEpochMilliseconds(startMs), Instant.fromEpochMilliseconds(endMs), resolveZone(zoneId, TimeZone.currentSystemDefault()))

    fun lasts(start: Instant, end: Instant, zone: TimeZone): Int {
        if (end - start <= 24.hours) return 0
        // An end at midnight belongs to the day before.
        val last = (end - 1.milliseconds).toLocalDateTime(zone).date
        return (last.toEpochDays() - start.toLocalDateTime(zone).date.toEpochDays()).toInt().coerceIn(0, CoreEvent.MAX_LASTS)
    }

    /**
     * The end to write over [wasEnd]. Nobody gives an hour an end here, so what the calendar says stays:
     * a meeting its two hours (BUG-102), a trip the hour it comes home, on whichever day that now is (BUG-103).
     */
    fun keepEnd(dtStart: Long, dtEnd: Long, zoneId: String, wasStart: Long, wasEnd: Long): Long {
        val days = lasts(dtStart, dtEnd, zoneId)
        if (wasEnd <= wasStart || (days == 0) != (lasts(wasStart, wasEnd, zoneId) == 0)) return dtEnd
        val end = if (days == 0) dtStart + (wasEnd - wasStart) else {
            val zone = resolveZone(zoneId, TimeZone.currentSystemDefault())
            fun day(end: Long) = Instant.fromEpochMilliseconds(end - 1).toLocalDateTime(zone)
            LocalDateTime(day(dtEnd).date, day(wasEnd).time).toInstant(zone).toEpochMilliseconds() + 1
        }
        return if (lasts(dtStart, end, zoneId) == days) end else dtEnd
    }

    fun canonical(row: CoreCalRow): String = buildString {
        append(row.title.trim()).append('\u001F')
        append(row.dtStart).append('\u001F')
        append(row.dtEnd).append('\u001F')
        append(if (row.allDay) "1" else "0").append('\u001F')
        append(if (row.allDay) "UTC" else row.tz.trim()).append('\u001F')
        append(row.rrule?.trim()?.uppercase().orEmpty()).append('\u001F')
        append(row.description.replace("\r\n", "\n").trim()).append('\u001F')
        append(row.location.trim()).append('\u001F')
        append(row.reminders.filter { it >= 0 }.distinct().sorted().joinToString(","))
    }

    fun fingerprint(row: CoreCalRow): String = sha256Hex(canonical(row).encodeToByteArray())

    fun decide(
        dbFp: String?,
        calFp: String?,
        storedDbFp: String,
        storedCalFp: String,
        calDeleted: Boolean,
        dbDeleted: Boolean
    ): SyncAction = when {
        dbDeleted && calDeleted -> SyncAction.NONE
        dbDeleted -> SyncAction.DELETE_CAL
        calDeleted -> SyncAction.ARCHIVE_DB
        else -> {
            val dbChanged = dbFp != storedDbFp
            val calChanged = calFp != storedCalFp
            when {
                !dbChanged && !calChanged -> SyncAction.NONE
                dbChanged && !calChanged -> SyncAction.PUSH
                !dbChanged && calChanged -> SyncAction.PULL
                dbFp == calFp -> SyncAction.NONE
                else -> SyncAction.CONFLICT_KEEP_DB
            }
        }
    }

    fun conflictWhenText(calRow: CoreCalRow, zone: TimeZone = TimeZone.currentSystemDefault()): String {
        return if (calRow.allDay) {
            val d = Instant.fromEpochMilliseconds(calRow.dtStart).toLocalDateTime(TimeZone.UTC).date
            "${d.day.toString().padStart(2, '0')}/${d.month.number.toString().padStart(2, '0')}/${d.year.toString().padStart(4, '0')}"
        } else {
            val dt = Instant.fromEpochMilliseconds(calRow.dtStart).toLocalDateTime(resolveZone(calRow.tz, zone))
            val d = dt.date
            val datePart = "${d.day.toString().padStart(2, '0')}/${d.month.number.toString().padStart(2, '0')}/${d.year.toString().padStart(4, '0')}"
            val timePart = "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
            "$datePart $timePart"
        }
    }

    fun parseRrule(rrule: String?): Pair<RepeatUnit, Int> {
        if (rrule.isNullOrBlank()) return RepeatUnit.NONE to 1
        val parts = rrule.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return RepeatUnit.NONE to 1
        val map = mutableMapOf<String, String>()
        for (part in parts) {
            val eq = part.indexOf('=')
            if (eq <= 0 || eq == part.lastIndex) return RepeatUnit.NONE to 1
            val key = part.substring(0, eq).trim().uppercase()
            val value = part.substring(eq + 1).trim().uppercase()
            if (key !in SIMPLE_RRULE_KEYS) return RepeatUnit.NONE to 1
            map[key] = value
        }
        val repeat = when (map["FREQ"]) {
            "DAILY" -> RepeatUnit.DAYS
            "WEEKLY" -> RepeatUnit.WEEKS
            "MONTHLY" -> RepeatUnit.MONTHS
            "YEARLY" -> RepeatUnit.YEARS
            else -> return RepeatUnit.NONE to 1
        }
        val interval = map["INTERVAL"]?.let { raw ->
            raw.toIntOrNull()?.takeIf { it >= 1 }?.coerceAtMost(999) ?: return RepeatUnit.NONE to 1
        } ?: 1
        return repeat to interval
    }

    fun isComplexRrule(rrule: String?): Boolean = !rrule.isNullOrBlank() && parseRrule(rrule).first == RepeatUnit.NONE

    fun hasDayboundMarker(description: String?): Boolean = extractDayboundId(description) != null

    fun extractDayboundId(description: String?): Long? {
        if (description.isNullOrBlank()) return null
        return description.replace("\r\n", "\n").lines()
            .asReversed()
            .firstNotNullOfOrNull { line -> MARKER_REGEX.matchEntire(line.trim())?.groupValues?.get(1)?.toLongOrNull() }
    }

    fun defaultPullAllForCalendar(calendarName: String): Boolean =
        calendarName.contains("Daybound", ignoreCase = true)

    fun shouldPullUnmapped(row: CoreCalRow, calendarName: String, pullAll: Boolean): Boolean {
        if (hasDayboundMarker(row.description)) return false
        if (pullAll) return true
        return row.title.contains(PULL_TAG, ignoreCase = true) || row.description.contains(PULL_TAG, ignoreCase = true)
    }

    fun buildDescription(notes: String, checklist: List<CoreCheckItem>, eventId: Long): String {
        val parts = mutableListOf<String>()
        val trimmedNotes = notes.trim()
        if (trimmedNotes.isNotEmpty()) parts.add(trimmedNotes)
        val items = CoreEvent.normalizeChecklist(checklist)
        if (items.isNotEmpty()) {
            parts.add(items.joinToString("\n") { (if (it.done) "☑ " else "☐ ") + it.text })
        }
        parts.add("$MARKER_PREFIX$eventId")
        return parts.joinToString("\n\n")
    }

    fun parseDescription(description: String): Pair<String, List<CoreCheckItem>> {
        if (description.isBlank()) return "" to emptyList()
        val lines = description.replace("\r\n", "\n").lines()
        val noteLines = mutableListOf<String>()
        val items = mutableListOf<CoreCheckItem>()
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (MARKER_REGEX.matches(trimmed)) continue
            when {
                trimmed.startsWith("☐") -> {
                    val text = trimmed.removePrefix("☐").trim().take(CoreEvent.MAX_CHECKLIST_ITEM_LENGTH)
                    if (text.isNotEmpty()) items.add(CoreCheckItem(text, done = false))
                }
                trimmed.startsWith("☑") -> {
                    val text = trimmed.removePrefix("☑").trim().take(CoreEvent.MAX_CHECKLIST_ITEM_LENGTH)
                    if (text.isNotEmpty()) items.add(CoreCheckItem(text, done = true))
                }
                else -> noteLines.add(rawLine)
            }
        }
        while (noteLines.isNotEmpty() && noteLines.first().isBlank()) noteLines.removeAt(0)
        while (noteLines.isNotEmpty() && noteLines.last().isBlank()) noteLines.removeAt(noteLines.lastIndex)
        return noteLines.joinToString("\n") to items.take(CoreEvent.MAX_CHECKLIST_ITEMS)
    }

    internal fun sha256Hex(input: ByteArray): String {
        val bitLen = input.size.toLong() * 8L
        val paddedLen = ((input.size + 9 + 63) / 64) * 64
        val padded = ByteArray(paddedLen)
        input.copyInto(padded)
        padded[input.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[paddedLen - 1 - i] = ((bitLen ushr (i * 8)) and 0xffL).toByte()
        }

        var h0 = 0x6a09e667
        var h1 = 0xbb67ae85.toInt()
        var h2 = 0x3c6ef372
        var h3 = 0xa54ff53a.toInt()
        var h4 = 0x510e527f
        var h5 = 0x9b05688c.toInt()
        var h6 = 0x1f83d9ab
        var h7 = 0x5be0cd19

        val w = IntArray(64)
        var offset = 0
        while (offset < paddedLen) {
            for (i in 0 until 16) {
                val j = offset + i * 4
                w[i] = ((padded[j].toInt() and 0xff) shl 24) or
                    ((padded[j + 1].toInt() and 0xff) shl 16) or
                    ((padded[j + 2].toInt() and 0xff) shl 8) or
                    (padded[j + 3].toInt() and 0xff)
            }
            for (i in 16 until 64) {
                val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
                val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }

            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4
            var f = h5
            var g = h6
            var h = h7

            for (i in 0 until 64) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = h + s1 + ch + SHA256_K[i] + w[i]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = s0 + maj

                h = g
                g = f
                f = e
                e = d + temp1
                d = c
                c = b
                b = a
                a = temp1 + temp2
            }

            h0 += a
            h1 += b
            h2 += c
            h3 += d
            h4 += e
            h5 += f
            h6 += g
            h7 += h
            offset += 64
        }

        val words = intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)
        val out = CharArray(64)
        for (i in words.indices) {
            val word = words[i]
            val base = i * 8
            for (nibble in 0 until 8) {
                out[base + nibble] = HEX_CHARS[(word ushr (28 - nibble * 4)) and 0xf]
            }
        }
        return out.concatToString()
    }

    private fun resolveZone(zoneId: String, fallback: TimeZone): TimeZone =
        resolveTimeZone(zoneId) ?: fallback
}

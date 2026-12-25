package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinTimeZone
import vn.ngayden.core.CalendarSyncCore as CoreSync
import vn.ngayden.core.CoreCalRow
import vn.ngayden.core.CoreCheckItem
import vn.ngayden.core.SyncAction
import vn.ngayden.core.SyncEventData
import java.time.LocalDate
import java.time.ZoneId

data class CalRow(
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

enum class Action { NONE, PUSH, PULL, CONFLICT_KEEP_DB, DELETE_CAL, ARCHIVE_DB }

object CalendarSyncCore {
    const val MARKER_PREFIX = CoreSync.MARKER_PREFIX
    const val PULL_TAG = CoreSync.PULL_TAG
    const val MAX_REMINDERS = CoreSync.MAX_REMINDERS

    private fun CalRow.toCore(): CoreCalRow = CoreCalRow(
        title = title,
        dtStart = dtStart,
        dtEnd = dtEnd,
        allDay = allDay,
        tz = tz,
        rrule = rrule,
        description = description,
        location = location,
        reminders = reminders
    )

    private fun CoreCalRow.toApp(): CalRow = CalRow(
        title = title,
        dtStart = dtStart,
        dtEnd = dtEnd,
        allDay = allDay,
        tz = tz,
        rrule = rrule,
        description = description,
        location = location,
        reminders = reminders
    )

    private fun SyncAction.toApp(): Action = when (this) {
        SyncAction.NONE -> Action.NONE
        SyncAction.PUSH -> Action.PUSH
        SyncAction.PULL -> Action.PULL
        SyncAction.CONFLICT_KEEP_DB -> Action.CONFLICT_KEEP_DB
        SyncAction.DELETE_CAL -> Action.DELETE_CAL
        SyncAction.ARCHIVE_DB -> Action.ARCHIVE_DB
    }

    // Bỏ qua khi đồng bộ lịch: màu, ảnh, kiểu đếm, ngày loại trừ, ngày bổ sung (chỉ lấy ngày chính).
    fun toRow(event: Event, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): CalRow {
        val data = SyncEventData(
            event = event.toCore(),
            title = event.title,
            notes = event.notes,
            location = event.location,
            checklist = event.checklist.map { CoreCheckItem(it.text, it.done) },
            reminders = event.reminders
        )
        return CoreSync.toRow(data, today.toKotlinLocalDate(), zone.toKotlinTimeZone()).toApp()
    }

    fun fromRow(
        row: CalRow,
        existing: Event?,
        zone: ZoneId = ZoneId.systemDefault(),
        defaultAfter: AfterPolicy = AfterPolicy.COUNT_UP
    ): Event {
        val pulled = CoreSync.fromRow(row.toCore(), existing?.toCore(), zone.toKotlinTimeZone())
        val title = pulled.title.ifBlank { existing?.title ?: tr("Sự kiện lịch") }
        val date = pulled.date.toJavaLocalDate()
        val time = pulled.time?.toJavaLocalTime()
        val repeat = pulled.repeat.toApp()
        // The calendar only knows names and ticks; the notes stay with the tasks they were written for.
        val checklist = pulled.checklist.map { item -> existing?.checklist?.find { it.text == item.text }.let { CheckItem(item.text, item.done, it?.note.orEmpty(), it?.every ?: RepeatUnit.NONE) } }

        return if (existing != null) {
            existing.copy(
                title = title,
                date = date,
                time = time,
                zoneId = pulled.zoneId,
                repeat = repeat,
                interval = pulled.interval,
                notes = pulled.notes,
                location = pulled.location,
                checklist = checklist,
                reminders = pulled.reminders,
                lasts = pulled.lasts
            )
        } else {
            Event(
                id = 0L,
                title = title,
                date = date,
                time = time,
                zoneId = pulled.zoneId,
                repeat = repeat,
                interval = pulled.interval,
                notes = pulled.notes,
                location = pulled.location,
                checklist = checklist,
                reminders = pulled.reminders,
                notify = pulled.reminders.isNotEmpty(),
                after = defaultAfter,
                lasts = pulled.lasts
            )
        }.let(Countdown::fit)
    }

    fun fingerprint(row: CalRow): String = CoreSync.fingerprint(row.toCore())

    fun decide(
        dbFp: String?,
        calFp: String?,
        storedDbFp: String,
        storedCalFp: String,
        calDeleted: Boolean,
        dbDeleted: Boolean
    ): Action = CoreSync.decide(dbFp, calFp, storedDbFp, storedCalFp, calDeleted, dbDeleted).toApp()

    fun appendConflictNote(event: Event, calRow: CalRow, zone: ZoneId = ZoneId.systemDefault()): Event {
        val whenText = CoreSync.conflictWhenText(calRow.toCore(), zone.toKotlinTimeZone())
        val line = tr("Bản trên lịch: %s %s", calRow.title.trim(), whenText)
        if (event.notes.contains(line)) return event
        val updated = if (event.notes.isBlank()) line else "${event.notes.trimEnd()}\n$line"
        return event.copy(notes = updated.take(4000))
    }

    fun parseRrule(rrule: String?): Pair<RepeatUnit, Int> =
        CoreSync.parseRrule(rrule).let { (u, i) -> u.toApp() to i }

    fun isComplexRrule(rrule: String?): Boolean = CoreSync.isComplexRrule(rrule)

    fun hasDayboundMarker(description: String?): Boolean = CoreSync.hasDayboundMarker(description)

    fun extractDayboundId(description: String?): Long? = CoreSync.extractDayboundId(description)

    fun defaultPullAllForCalendar(calendarName: String): Boolean = CoreSync.defaultPullAllForCalendar(calendarName)

    fun shouldPullUnmapped(row: CalRow, calendarName: String, pullAll: Boolean): Boolean =
        CoreSync.shouldPullUnmapped(row.toCore(), calendarName, pullAll)

    internal fun buildDescription(notes: String, checklist: List<CheckItem>, eventId: Long): String =
        CoreSync.buildDescription(notes, checklist.map { CoreCheckItem(it.text, it.done) }, eventId)

    internal fun parseDescription(description: String): Pair<String, List<CheckItem>> =
        CoreSync.parseDescription(description).let { (n, items) -> n to items.map { CheckItem(it.text, it.done) } }
}

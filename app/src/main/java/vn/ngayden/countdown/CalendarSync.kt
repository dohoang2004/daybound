package vn.ngayden.countdown

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

object CalendarSync {
    private const val LOCAL_ACCOUNT = "Daybound"
    private const val RESUME_THROTTLE_MS = 60_000L
    private const val SELF_WRITE_GRACE_MS = 1_500L

    private val executor get() = Lanes.calendar
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var lastResumeSyncMs = 0L
    @Volatile internal var lastWriteMs = 0L; private set

    data class WritableCalendar(
        val id: Long,
        val name: String,
        val accountName: String,
        val accountType: String
    ) {
        val isLocal: Boolean get() = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL
        val label: String get() = if (accountName.isBlank() || isLocal) name else "$name · $accountName"
    }

    data class SyncResult(
        val ok: Boolean,
        val count: Int = 0,
        val changed: Boolean = false,
        val error: String = "",
        val calendarMissing: Boolean = false
    )

    fun hasPermissions(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun isRecentSelfWrite(): Boolean = System.currentTimeMillis() - lastWriteMs < SELF_WRITE_GRACE_MS

    fun writableCalendars(resolver: ContentResolver): List<WritableCalendar> {
        val result = mutableListOf<WritableCalendar>()
        runCatching {
            val projection = arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE
            )
            val selection = "${CalendarContract.Calendars.VISIBLE}=1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=?"
            val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
            resolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                args,
                "${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1)?.ifBlank { tr("Lịch") } ?: tr("Lịch")
                    val account = c.getString(2).orEmpty()
                    val type = c.getString(3).orEmpty()
                    result.add(WritableCalendar(id, name, account, type))
                }
            }
        }
        return result.distinctBy { it.id }
    }

    fun createLocalCalendar(context: Context): WritableCalendar? {
        if (!hasPermissions(context)) return null
        val resolver = context.contentResolver
        writableCalendars(resolver).firstOrNull { it.isLocal && it.name.equals(LOCAL_ACCOUNT, ignoreCase = true) }
            ?.let { return it }
        return runCatching {
            val uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                .build()
            val values = ContentValues().apply {
                put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT)
                put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(CalendarContract.Calendars.NAME, LOCAL_ACCOUNT)
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, LOCAL_ACCOUNT)
                put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF0A84FF.toInt())
                put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
                put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT)
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
                put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, ZoneId.systemDefault().id)
            }
            lastWriteMs = System.currentTimeMillis()
            val inserted = resolver.insert(uri, values) ?: return null
            val id = ContentUris.parseId(inserted)
            if (id <= 0L) null else WritableCalendar(id, LOCAL_ACCOUNT, LOCAL_ACCOUNT, CalendarContract.ACCOUNT_TYPE_LOCAL)
        }.onFailure { err ->
            EventStore(context).setSyncLastError(err.localizedMessage ?: err.javaClass.simpleName)
        }.getOrNull()
    }

    fun sync(context: Context, reason: String, onDone: ((SyncResult) -> Unit)? = null) {
        val app = context.applicationContext
        executor.execute {
            val result = syncNow(app, reason)
            if (result.changed) {
                WidgetEngine.refreshAll(app, "Đồng bộ lịch")
                ReminderScheduler.reschedule(app)
            }
            if (onDone != null) mainHandler.post { onDone(result) }
        }
    }

    fun syncOnResume(context: Context, onChanged: () -> Unit) {
        val store = EventStore(context)
        if (!store.syncEnabled() || store.syncCalendarId() <= 0L || !hasPermissions(context)) return
        val now = System.currentTimeMillis()
        if (now - lastResumeSyncMs < RESUME_THROTTLE_MS) return
        lastResumeSyncMs = now
        sync(context, "Mở ứng dụng") { result ->
            if (result.changed) onChanged()
        }
    }

    /** For a receiver, off the UI thread: Android may end the process as soon as the receiver is done. */
    fun syncAndWait(context: Context, reason: String) {
        val app = context.applicationContext
        val store = EventStore(app)
        if (!store.syncEnabled() || store.syncCalendarId() <= 0L || !hasPermissions(app)) return
        executor.submit {
            if (syncNow(app, reason).changed) {
                WidgetEngine.refreshAll(app, "Đồng bộ lịch")
                ReminderScheduler.rescheduleNow(app)
            }
        }.get(8, java.util.concurrent.TimeUnit.SECONDS)
    }

    fun syncSingleEvent(context: Context, eventId: Long, deleted: Boolean = false) {
        val app = context.applicationContext
        val store = EventStore(app)
        if (!store.syncEnabled() || store.syncCalendarId() <= 0L || !hasPermissions(app)) return
        executor.execute {
            runCatching {
                val calId = store.syncCalendarId()
                val resolver = app.contentResolver
                when (calendarExists(resolver, calId)) {
                    false -> { markCalendarMissing(store); return@runCatching }
                    null -> return@runCatching
                    true -> Unit
                }
                val entry = store.calMap()[eventId]
                val event = if (deleted) null else store.events().find { it.id == eventId }
                if (event == null || store.isArchived(event)) {
                    if (entry != null) {
                        deleteCalEvent(resolver, entry.calEventId)
                        store.removeCalMapEntry(eventId)
                    }
                } else {
                    val today = LocalDate.now()
                    val zone = ZoneId.systemDefault()
                    val row = CalendarSyncCore.toRow(event, today, zone)
                    val dbFp = CalendarSyncCore.fingerprint(row)
                    val targetCalEventId = if (entry != null && updateCalEvent(resolver, entry.calEventId, row)) {
                        entry.calEventId
                    } else {
                        insertCalEvent(resolver, calId, row)
                    }
                    if (targetCalEventId > 0L) {
                        val readBack = readSingleEvent(resolver, targetCalEventId, zone) ?: row
                        val calFp = CalendarSyncCore.fingerprint(readBack)
                        store.putCalMapEntry(EventStore.CalMapEntry(event.id, targetCalEventId, dbFp, calFp))
                    }
                }
                store.setSyncLastTime(System.currentTimeMillis())
                store.setSyncLastCount(store.calMap().size)
                store.setSyncLastError("")
            }.onFailure { err ->
                store.setSyncLastError(err.localizedMessage ?: err.javaClass.simpleName)
            }
        }
    }

    fun deleteSyncedEvents(context: Context, onDone: ((Int) -> Unit)? = null) {
        val app = context.applicationContext
        executor.execute {
            val deleted = runCatching {
                val store = EventStore(app)
                val calId = store.syncCalendarId()
                var count = 0
                if (calId > 0L && hasPermissions(app)) {
                    val resolver = app.contentResolver
                    val ids = mutableListOf<Long>()
                    resolver.query(
                        CalendarContract.Events.CONTENT_URI,
                        arrayOf(CalendarContract.Events._ID, CalendarContract.Events.DESCRIPTION),
                        "${CalendarContract.Events.CALENDAR_ID}=? AND (${CalendarContract.Events.DELETED} IS NULL OR ${CalendarContract.Events.DELETED}=0)",
                        arrayOf(calId.toString()),
                        null
                    )?.use { c ->
                        while (c.moveToNext()) {
                            if (CalendarSyncCore.hasDayboundMarker(c.getString(1))) ids.add(c.getLong(0))
                        }
                    }
                    ids.forEach { id -> if (deleteCalEvent(resolver, id)) count++ }
                }
                store.clearCalMap()
                count
            }.getOrDefault(0)
            if (onDone != null) mainHandler.post { onDone(deleted) }
        }
    }

    fun syncNow(context: Context, reason: String): SyncResult {
        val store = EventStore(context)
        if (!store.syncEnabled()) return SyncResult(ok = true)
        val calId = store.syncCalendarId()
        if (calId <= 0L) return SyncResult(ok = true)
        if (!hasPermissions(context)) {
            val msg = tr("Cần quyền đọc và ghi lịch để đồng bộ.")
            store.setSyncLastError(msg)
            return SyncResult(ok = false, error = msg)
        }
        return runCatching {
            val resolver = context.contentResolver
            when (calendarExists(resolver, calId)) {
                false -> {
                    markCalendarMissing(store)
                    return@runCatching SyncResult(ok = false, error = store.syncLastError(), calendarMissing = true)
                }
                null -> {
                    val msg = tr("Không đọc được lịch trên thiết bị.")
                    store.setSyncLastError(msg)
                    return@runCatching SyncResult(ok = false, error = msg)
                }
                true -> Unit
            }
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val map = store.calMap().toMutableMap()
            val calRows = readCalendarEvents(resolver, calId, today, zone, map.values.map { it.calEventId }.toSet())
            val dbEvents = store.events().associateBy { it.id }
            val defaultAfter = store.defaults().after
            var dataChanged = false

            // 3. Reconcile paired entries.
            for ((eventId, entry) in map.toMap()) {
                val dbEvent = dbEvents[eventId]
                val dbDeleted = dbEvent == null
                val calRow = calRows[entry.calEventId]
                val calDeleted = calRow == null
                val dbRow = dbEvent?.let { CalendarSyncCore.toRow(it, today, zone) }
                val dbFp = dbRow?.let { CalendarSyncCore.fingerprint(it) }
                val calFp = calRow?.let { CalendarSyncCore.fingerprint(it) }
                when (CalendarSyncCore.decide(dbFp, calFp, entry.storedDbFp, entry.storedCalFp, calDeleted, dbDeleted)) {
                    Action.NONE -> {
                        if (dbDeleted && calDeleted) map.remove(eventId)
                        else if (dbEvent != null && calRow != null) {
                            // Taken over before a day here could last several (BL-38). Left alone, the next change here would cut the trip short in the calendar.
                            val lasts = CalendarSyncCore.fromRow(calRow, dbEvent, zone, defaultAfter).lasts
                            if (lasts > dbEvent.lasts) {
                                val saved = store.save(dbEvent.copy(lasts = lasts))
                                map[eventId] = entry.copy(storedDbFp = CalendarSyncCore.fingerprint(CalendarSyncCore.toRow(saved, today, zone)))
                                dataChanged = true
                            }
                        }
                    }
                    Action.PUSH -> {
                        if (dbEvent != null && store.isArchived(dbEvent)) {
                            deleteCalEvent(resolver, entry.calEventId)
                            map.remove(eventId)
                        } else if (dbRow != null && dbFp != null) {
                            val updatedId = if (updateCalEvent(resolver, entry.calEventId, dbRow)) entry.calEventId
                                else insertCalEvent(resolver, calId, dbRow)
                            if (updatedId > 0L) {
                                val afterWrite = readSingleEvent(resolver, updatedId, zone) ?: dbRow
                                map[eventId] = entry.copy(
                                    calEventId = updatedId,
                                    storedDbFp = dbFp,
                                    storedCalFp = CalendarSyncCore.fingerprint(afterWrite)
                                )
                            }
                        }
                    }
                    Action.PULL -> {
                        if (calRow != null && calFp != null) {
                            val updated = CalendarSyncCore.fromRow(calRow, dbEvent, zone, defaultAfter)
                            val saved = store.save(updated)
                            val newDbFp = CalendarSyncCore.fingerprint(CalendarSyncCore.toRow(saved, today, zone))
                            map[eventId] = entry.copy(storedDbFp = newDbFp, storedCalFp = calFp)
                            dataChanged = true
                        }
                    }
                    Action.CONFLICT_KEEP_DB -> {
                        if (dbEvent != null && calRow != null) {
                            val merged = CalendarSyncCore.appendConflictNote(dbEvent, calRow, zone)
                            val saved = store.save(merged)
                            val pushedRow = CalendarSyncCore.toRow(saved, today, zone)
                            val newDbFp = CalendarSyncCore.fingerprint(pushedRow)
                            val updatedId = if (updateCalEvent(resolver, entry.calEventId, pushedRow)) entry.calEventId
                                else insertCalEvent(resolver, calId, pushedRow)
                            if (updatedId > 0L) {
                                val afterWrite = readSingleEvent(resolver, updatedId, zone) ?: pushedRow
                                map[eventId] = entry.copy(
                                    calEventId = updatedId,
                                    storedDbFp = newDbFp,
                                    storedCalFp = CalendarSyncCore.fingerprint(afterWrite)
                                )
                            }
                            dataChanged = true
                        }
                    }
                    Action.DELETE_CAL -> {
                        deleteCalEvent(resolver, entry.calEventId)
                        map.remove(eventId)
                    }
                    Action.ARCHIVE_DB -> {
                        if (dbEvent != null && !store.isArchived(dbEvent)) {
                            store.archive(dbEvent, true)
                            dataChanged = true
                        }
                        map.remove(eventId)
                    }
                }
            }

            // 4. Push unmapped active Daybound events.
            val markedCalByEventId = calRows.entries.mapNotNull { (cid, row) ->
                CalendarSyncCore.extractDayboundId(row.description)?.let { it to cid }
            }.toMap()
            for (event in store.events()) {
                if (event.id in map || store.isArchived(event)) continue
                val row = CalendarSyncCore.toRow(event, today, zone)
                val dbFp = CalendarSyncCore.fingerprint(row)
                val existingCalId = markedCalByEventId[event.id]
                val targetCalId = if (existingCalId != null && updateCalEvent(resolver, existingCalId, row)) {
                    existingCalId
                } else {
                    insertCalEvent(resolver, calId, row)
                }
                if (targetCalId > 0L) {
                    val afterWrite = readSingleEvent(resolver, targetCalId, zone) ?: row
                    map[event.id] = EventStore.CalMapEntry(
                        event.id,
                        targetCalId,
                        dbFp,
                        CalendarSyncCore.fingerprint(afterWrite)
                    )
                }
            }

            // 5. Pull eligible unmapped calendar events.
            val mappedCalIds = map.values.map { it.calEventId }.toSet()
            val pullAll = store.syncPullAll()
            val calName = store.syncCalendarName()
            for ((calEventId, row) in calRows) {
                if (calEventId in mappedCalIds) continue
                if (!CalendarSyncCore.shouldPullUnmapped(row, calName, pullAll)) continue
                val created = CalendarSyncCore.fromRow(row, existing = null, zone = zone, defaultAfter = defaultAfter)
                val saved = store.saveNew(created)
                val dbFp = CalendarSyncCore.fingerprint(CalendarSyncCore.toRow(saved, today, zone))
                val calFp = CalendarSyncCore.fingerprint(row)
                map[saved.id] = EventStore.CalMapEntry(saved.id, calEventId, dbFp, calFp)
                dataChanged = true
            }

            // 6. Persist map and status.
            store.saveCalMap(map)
            store.setSyncLastTime(System.currentTimeMillis())
            store.setSyncLastCount(map.size)
            store.setSyncLastError("")
            SyncResult(ok = true, count = map.size, changed = dataChanged)
        }.getOrElse { err ->
            val msg = err.localizedMessage ?: err.javaClass.simpleName
            store.setSyncLastError(msg)
            SyncResult(ok = false, error = msg)
        }
    }

    private fun markCalendarMissing(store: EventStore) {
        store.setSyncEnabled(false)
        store.setSyncMissingNotice(true)
        store.setSyncLastError(tr("Lịch đồng bộ không còn tồn tại"))
    }

    private fun calendarExists(resolver: ContentResolver, calId: Long): Boolean? {
        val cursor = resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars._ID}=? AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=?",
            arrayOf(calId.toString(), CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            null
        ) ?: return null
        return cursor.use { it.moveToFirst() }
    }

    private val EVENT_PROJECTION = arrayOf(
        CalendarContract.Events._ID,
        CalendarContract.Events.TITLE,
        CalendarContract.Events.DTSTART,
        CalendarContract.Events.DTEND,
        CalendarContract.Events.ALL_DAY,
        CalendarContract.Events.EVENT_TIMEZONE,
        CalendarContract.Events.RRULE,
        CalendarContract.Events.DESCRIPTION,
        CalendarContract.Events.EVENT_LOCATION,
        CalendarContract.Events.DURATION
    )

    private fun readCalendarEvents(
        resolver: ContentResolver,
        calId: Long,
        today: LocalDate,
        zone: ZoneId,
        mappedCalIds: Set<Long>
    ): Map<Long, CalRow> {
        val startMs = minOf(
            today.minusDays(30).atStartOfDay(zone).toInstant(),
            today.minusDays(30).atStartOfDay(ZoneOffset.UTC).toInstant()
        ).toEpochMilli()
        val endMs = maxOf(
            today.plusYears(2).plusDays(1).atStartOfDay(zone).toInstant(),
            today.plusYears(2).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()
        ).toEpochMilli()
        val raw = LinkedHashMap<Long, CalRow>()
        val selection = "${CalendarContract.Events.CALENDAR_ID}=? AND " +
            "(${CalendarContract.Events.DELETED} IS NULL OR ${CalendarContract.Events.DELETED}=0) AND " +
            "((${CalendarContract.Events.DTSTART}>=? AND ${CalendarContract.Events.DTSTART}<=?) OR " +
            "(${CalendarContract.Events.RRULE} IS NOT NULL AND ${CalendarContract.Events.RRULE}!=''))"
        resolver.query(
            CalendarContract.Events.CONTENT_URI,
            EVENT_PROJECTION,
            selection,
            arrayOf(calId.toString(), startMs.toString(), endMs.toString()),
            "${CalendarContract.Events.DTSTART} ASC"
        )?.use { c ->
            while (c.moveToNext() && raw.size < 2000) {
                val id = c.getLong(0)
                raw[id] = cursorToRow(resolver, c, id, today, zone)
            }
        }
        // Check mapped events outside the −30d..+2y window so far-future/old mapped events aren't misread as deleted.
        for (mappedId in mappedCalIds) {
            if (mappedId in raw) continue
            readSingleEvent(resolver, mappedId, zone, today)?.let { raw[mappedId] = it }
        }
        if (raw.isEmpty()) return emptyMap()
        val remindersByEvent = readReminders(resolver, raw.keys)
        return raw.mapValues { (id, row) ->
            row.copy(reminders = remindersByEvent[id].orEmpty())
        }
    }

    private fun readSingleEvent(
        resolver: ContentResolver,
        calEventId: Long,
        zone: ZoneId,
        today: LocalDate = LocalDate.now()
    ): CalRow? {
        var base: CalRow? = null
        resolver.query(
            CalendarContract.Events.CONTENT_URI,
            EVENT_PROJECTION,
            "${CalendarContract.Events._ID}=? AND (${CalendarContract.Events.DELETED} IS NULL OR ${CalendarContract.Events.DELETED}=0)",
            arrayOf(calEventId.toString()),
            null
        )?.use { c ->
            if (c.moveToFirst()) base = cursorToRow(resolver, c, calEventId, today, zone)
        }
        val found = base ?: return null
        val reminders = readReminders(resolver, setOf(calEventId))[calEventId].orEmpty()
        return found.copy(reminders = reminders)
    }

    private fun cursorToRow(
        resolver: ContentResolver,
        c: android.database.Cursor,
        eventId: Long,
        today: LocalDate,
        zone: ZoneId
    ): CalRow {
        val title = c.getString(1).orEmpty()
        var dtStart = c.getLong(2)
        val rawEnd = if (c.isNull(3)) 0L else c.getLong(3)
        val allDay = c.getInt(4) == 1
        val tz = if (allDay) "UTC" else c.getString(5)?.takeIf { it.isNotBlank() } ?: zone.id
        val rrule = c.getString(6)?.takeIf { it.isNotBlank() }
        val desc = c.getString(7).orEmpty()
        val loc = c.getString(8).orEmpty()

        if (CalendarSyncCore.isComplexRrule(rrule)) {
            nextInstanceStart(resolver, eventId, today, zone)?.let { dtStart = it }
        }

        // What comes back says how long it lasts instead of when it ends; only several days matter here (BL-38).
        val long = c.getString(9)?.let(vn.ngayden.core.IcsParser::parseDuration)?.takeIf { rrule != null && it > 86_400L } ?: 0L
        val dtEnd = if (long > 0L) {
            dtStart + long * 1000L
        } else if (rawEnd > dtStart && rrule == null) {
            rawEnd
        } else if (allDay) {
            Instant.ofEpochMilli(dtStart).atZone(ZoneOffset.UTC).toLocalDate()
                .plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        } else {
            val z = runCatching { ZoneId.of(tz) }.getOrDefault(zone)
            Instant.ofEpochMilli(dtStart).atZone(z).plusHours(1).toInstant().toEpochMilli()
        }
        return CalRow(title, dtStart, dtEnd, allDay, tz, rrule, desc, loc, emptyList())
    }

    private fun nextInstanceStart(resolver: ContentResolver, eventId: Long, today: LocalDate, zone: ZoneId): Long? {
        val from = minOf(today.atStartOfDay(zone).toInstant(), today.atStartOfDay(ZoneOffset.UTC).toInstant()).toEpochMilli()
        val through = today.plusYears(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, from)
            ContentUris.appendId(this, through)
        }.build()
        return runCatching {
            resolver.query(
                uri,
                arrayOf(CalendarContract.Instances.BEGIN),
                "${CalendarContract.Instances.EVENT_ID}=?",
                arrayOf(eventId.toString()),
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull()
    }

    private fun readReminders(resolver: ContentResolver, eventIds: Set<Long>): Map<Long, List<Int>> {
        if (eventIds.isEmpty()) return emptyMap()
        val out = HashMap<Long, MutableList<Int>>()
        eventIds.chunked(200).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            runCatching {
                resolver.query(
                    CalendarContract.Reminders.CONTENT_URI,
                    arrayOf(CalendarContract.Reminders.EVENT_ID, CalendarContract.Reminders.MINUTES),
                    "${CalendarContract.Reminders.EVENT_ID} IN ($placeholders)",
                    chunk.map { it.toString() }.toTypedArray(),
                    null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val mins = c.getInt(1)
                        if (mins >= 0) out.getOrPut(id) { mutableListOf() }.add(mins)
                    }
                }
            }
        }
        return out.mapValues { (_, list) -> list.distinct().sorted().take(CalendarSyncCore.MAX_REMINDERS) }
    }

    private fun rowToValues(calId: Long?, row: CalRow): ContentValues = ContentValues().apply {
        if (calId != null) put(CalendarContract.Events.CALENDAR_ID, calId)
        put(CalendarContract.Events.TITLE, row.title)
        put(CalendarContract.Events.DTSTART, row.dtStart)
        put(CalendarContract.Events.ALL_DAY, if (row.allDay) 1 else 0)
        put(CalendarContract.Events.EVENT_TIMEZONE, row.tz)
        if (row.rrule.isNullOrBlank()) {
            put(CalendarContract.Events.DTEND, row.dtEnd)
            putNull(CalendarContract.Events.DURATION)
            putNull(CalendarContract.Events.RRULE)
        } else {
            putNull(CalendarContract.Events.DTEND)
            put(CalendarContract.Events.DURATION, if (row.allDay) "P${((row.dtEnd - row.dtStart) / 86_400_000L).coerceAtLeast(1L)}D" else "PT${((row.dtEnd - row.dtStart) / 60_000L).coerceAtLeast(1L)}M")
            put(CalendarContract.Events.RRULE, row.rrule)
        }
        put(CalendarContract.Events.DESCRIPTION, row.description)
        put(CalendarContract.Events.EVENT_LOCATION, row.location)
    }

    private fun insertCalEvent(resolver: ContentResolver, calId: Long, row: CalRow): Long {
        lastWriteMs = System.currentTimeMillis()
        val uri = resolver.insert(CalendarContract.Events.CONTENT_URI, rowToValues(calId, row)) ?: return -1L
        val eventId = ContentUris.parseId(uri)
        if (eventId > 0L) replaceReminders(resolver, eventId, row.reminders)
        return eventId
    }

    private fun updateCalEvent(resolver: ContentResolver, calEventId: Long, row: CalRow): Boolean {
        lastWriteMs = System.currentTimeMillis()
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, calEventId)
        val count = resolver.update(uri, rowToValues(null, keepEnd(resolver, uri, row)), null, null)
        if (count > 0) replaceReminders(resolver, calEventId, row.reminders)
        return count > 0
    }

    private fun keepEnd(resolver: ContentResolver, uri: android.net.Uri, row: CalRow): CalRow {
        if (row.allDay) return row
        val was = resolver.query(uri, arrayOf(CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.DURATION, CalendarContract.Events.ALL_DAY), null, null, null)?.use { c ->
            if (!c.moveToFirst() || c.isNull(0) || c.getInt(3) == 1) null
            else if (!c.isNull(1)) c.getLong(0) to c.getLong(1)
            else c.getString(2)?.let(vn.ngayden.core.IcsParser::parseDuration)?.let { c.getLong(0) to c.getLong(0) + it * 1000L }
        } ?: return row
        return row.copy(dtEnd = vn.ngayden.core.CalendarSyncCore.keepEnd(row.dtStart, row.dtEnd, row.tz, was.first, was.second))
    }

    private fun deleteCalEvent(resolver: ContentResolver, calEventId: Long): Boolean {
        lastWriteMs = System.currentTimeMillis()
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, calEventId)
        return resolver.delete(uri, null, null) > 0
    }

    private fun replaceReminders(resolver: ContentResolver, calEventId: Long, minutesList: List<Int>) {
        runCatching {
            resolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID}=?",
                arrayOf(calEventId.toString())
            )
            minutesList.distinct().sorted().take(CalendarSyncCore.MAX_REMINDERS).forEach { minutes ->
                val values = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, calEventId)
                    put(CalendarContract.Reminders.MINUTES, minutes)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                resolver.insert(CalendarContract.Reminders.CONTENT_URI, values)
            }
        }
    }
}

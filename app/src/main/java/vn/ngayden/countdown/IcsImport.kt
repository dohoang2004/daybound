package vn.ngayden.countdown

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Toast
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toKotlinTimeZone
import vn.ngayden.core.IcsParser
import java.time.ZoneId
import java.util.Locale

object IcsImport {
    const val MAX_EVENTS = IcsParser.MAX_EVENTS
    const val MIME_CALENDAR = "text/calendar"

    fun openDocumentIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        type = "*/*"
        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(MIME_CALENDAR, "*/*"))
        addCategory(Intent.CATEGORY_OPENABLE)
    }

    fun isIcsSource(context: Context, intent: Intent?, uri: Uri): Boolean {
        val intentMime = intent?.type?.lowercase(Locale.ROOT).orEmpty()
        val resolvedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.lastPathSegment?.lowercase(Locale.ROOT).orEmpty()
        return intentMime == MIME_CALENDAR || resolvedMime == MIME_CALENDAR || path.endsWith(".ics")
    }

    fun readUri(context: Context, uri: Uri, zone: ZoneId = ZoneId.systemDefault()): List<Event> {
        val bytes = context.contentResolver.openInputStream(uri)?.use {
            PhotoStorage.readBounded(it, 5 * 1024 * 1024)
        } ?: error(tr("Không đọc được tệp"))
        return parse(bytes.toString(Charsets.UTF_8), zone)
    }

    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): List<Event> =
        IcsParser.parse(text, zone.toKotlinTimeZone(), MAX_EVENTS).map { parsed ->
            Event(
                id = 0L,
                title = parsed.title.ifBlank { tr("Sự kiện lịch") },
                date = parsed.date.toJavaLocalDate(),
                time = parsed.time?.toJavaLocalTime(),
                zoneId = parsed.zoneId,
                notes = parsed.notes,
                location = parsed.location,
                repeat = parsed.repeat.toApp(),
                interval = parsed.interval,
                lasts = parsed.lasts
            ).let(Countdown::fit)
        }

    fun candidates(events: List<Event>, existing: List<Event>): List<CalendarImport.Candidate> {
        val raw = events.map { CalendarImport.Candidate(0L, 0L, 0L, it) }
        return CalendarImport.unique(raw, existing).take(MAX_EVENTS)
    }

    fun showSelectionSheet(
        activity: Activity,
        events: List<Event>,
        onImported: (Int) -> Unit = {},
        onDismiss: () -> Unit = {}
    ) {
        val store = EventStore(activity)
        val uniqueCandidates = candidates(events, store.events())
        val selectedKeys = uniqueCandidates.map { it.key }.toMutableSet()
        val accent = ReferenceUi.ACCENT
        val d = activity.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        var dialog: android.app.Dialog? = null
        var imported = false
        val result = ReferenceUi.sheet(activity, tr("Nhập từ tệp .ics")) { body, close ->
            fun updateDone() {
                val chosen = uniqueCandidates.filter { it.key in selectedKeys }
                dialog?.let { dlg ->
                    ReferenceUi.setDone(
                        dlg,
                        if (chosen.isEmpty()) tr("Nhập") else tr("Nhập (%s)", chosen.size),
                        chosen.isNotEmpty(),
                        applyOnBack = false
                    ) {
                        val fresh = CalendarImport.unique(chosen, store.events())
                        fresh.forEach { store.saveNew(it.event) }
                        WidgetEngine.refreshSoon(activity, "Nhập tệp .ics")
                        ReminderScheduler.reschedule(activity)
                        imported = true
                        Toast.makeText(activity, tr("Đã nhập %s mốc", fresh.size), Toast.LENGTH_LONG).show()
                        close()
                        onImported(fresh.size)
                    }
                }
            }
            fun render() {
                body.removeAllViews()
                if (uniqueCandidates.isEmpty()) {
                    ReferenceUi.note(
                        body,
                        if (events.isEmpty()) tr("Không tìm thấy sự kiện hợp lệ trong tệp .ics.")
                        else tr("Tất cả sự kiện trong tệp đã có trong Daybound.")
                    )
                } else {
                    val all = uniqueCandidates.all { it.key in selectedKeys }
                    ReferenceUi.lineSection(body, tr("%s mốc", uniqueCandidates.size), topDp = 4f, trailing = ReferenceUi.text(activity, if (all) tr("Bỏ chọn tất cả") else tr("Chọn tất cả"), 14f, accent).apply {
                        gravity = android.view.Gravity.CENTER; minHeight = dp(44f); setPadding(dp(10f), 0, dp(10f), 0); isFocusable = true
                        setOnClickListener {
                            if (all) selectedKeys.clear() else selectedKeys.addAll(uniqueCandidates.map { it.key })
                            render()
                        }
                    })
                    val group = ReferenceUi.lineGroup(body)
                    uniqueCandidates.forEach { candidate ->
                        ReferenceUi.pickRow(group, candidate.event, candidate.key in selectedKeys) { checked ->
                            if (checked) selectedKeys.add(candidate.key) else selectedKeys.remove(candidate.key)
                            updateDone()
                        }
                    }
                }
                updateDone()
            }
            render()
        }
        dialog = result
        // Trigger initial done button state once dialog is assigned.
        val chosen = uniqueCandidates.filter { it.key in selectedKeys }
        if (uniqueCandidates.isNotEmpty()) {
            ReferenceUi.setDone(
                result,
                tr("Nhập (%s)", chosen.size),
                chosen.isNotEmpty(),
                applyOnBack = false
            ) {
                val fresh = CalendarImport.unique(uniqueCandidates.filter { it.key in selectedKeys }, store.events())
                fresh.forEach { store.saveNew(it.event) }
                WidgetEngine.refreshSoon(activity, "Nhập tệp .ics")
                ReminderScheduler.reschedule(activity)
                imported = true
                Toast.makeText(activity, tr("Đã nhập %s mốc", fresh.size), Toast.LENGTH_LONG).show()
                result.dismiss()
                onImported(fresh.size)
            }
        }
        result.setOnDismissListener { if (!imported) onDismiss() }
    }

    internal fun unfold(text: String): List<String> = IcsParser.unfold(text)

    internal fun unescape(value: String): String = IcsParser.unescape(value)
}

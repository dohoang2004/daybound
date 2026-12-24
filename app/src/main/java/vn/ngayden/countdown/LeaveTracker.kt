package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.json.JSONArray
import org.json.JSONObject
import vn.ngayden.core.LeaveConfig as CoreLeaveConfig
import vn.ngayden.core.LeaveEntry as CoreLeaveEntry
import vn.ngayden.core.LeaveTracker as CoreLeaveTracker
import java.time.LocalDate

data class LeaveEntry(val date: LocalDate, val half: Boolean = false)

data class LeaveConfig(
    val enabled: Boolean = false,
    val annualDays: Int = 12,
    val resetMonth: Int = 12,
    val resetDay: Int = 31,
    val entries: List<LeaveEntry> = emptyList()
)

data class LeaveSummary(
    val used: Double,
    val remaining: Double,
    val annualDays: Int,
    val cutoff: LocalDate,
    val daysUntilCutoff: Long,
    val activeEntries: List<LeaveEntry>
)

object LeaveTracker {
    fun nextCutoff(resetMonth: Int, resetDay: Int, today: LocalDate = LocalDate.now()): LocalDate =
        CoreLeaveTracker.nextCutoff(resetMonth, resetDay, today.toKotlinLocalDate()).toJavaLocalDate()

    fun cycleStart(resetMonth: Int, resetDay: Int, today: LocalDate = LocalDate.now()): LocalDate =
        CoreLeaveTracker.cycleStart(resetMonth, resetDay, today.toKotlinLocalDate()).toJavaLocalDate()

    fun summarize(config: LeaveConfig, today: LocalDate = LocalDate.now()): LeaveSummary {
        val coreConfig = CoreLeaveConfig(
            enabled = config.enabled,
            annualDays = config.annualDays,
            resetMonth = config.resetMonth,
            resetDay = config.resetDay,
            entries = config.entries.map { CoreLeaveEntry(it.date.toKotlinLocalDate(), it.half) }
        )
        val s = CoreLeaveTracker.summarize(coreConfig, today.toKotlinLocalDate())
        return LeaveSummary(
            used = s.used,
            remaining = s.remaining,
            annualDays = s.annualDays,
            cutoff = s.cutoff.toJavaLocalDate(),
            daysUntilCutoff = s.daysUntilCutoff,
            activeEntries = s.activeEntries.map { LeaveEntry(it.date.toJavaLocalDate(), it.half) }
        )
    }

    fun formatDays(value: Double): String = CoreLeaveTracker.formatDays(value).let { if (Lang.english) it else it.replace('.', ',') }

    fun settingsValue(config: LeaveConfig, today: LocalDate = LocalDate.now()): String {
        if (!config.enabled) return tr("Tắt")
        val s = summarize(config, today)
        return tr("còn %s/%s", formatDays(s.remaining), s.annualDays)
    }

    fun summaryLine(config: LeaveConfig, today: LocalDate = LocalDate.now()): String {
        val s = summarize(config, today)
        return tr("Đã nghỉ %s · Còn %s · %s ngày tới hạn chốt", formatDays(s.used), formatDays(s.remaining), s.daysUntilCutoff)
    }

    fun cutoffReminderEvent(config: LeaveConfig, today: LocalDate = LocalDate.now()): Event {
        val cutoff = nextCutoff(config.resetMonth, config.resetDay, today)
        return Event(
            id = 0L,
            title = tr("Hạn chốt phép"),
            date = cutoff,
            repeat = RepeatUnit.YEARS,
            reminders = listOf(30L * 86400L),
            notify = true,
            startDate = today
        )
    }

    fun encodeEntries(entries: List<LeaveEntry>): JSONArray = JSONArray().apply {
        entries.distinctBy { it.date }.sortedByDescending { it.date }.take(500).forEach { entry ->
            put(JSONObject().put("d", entry.date.toString()).put("h", entry.half))
        }
    }

    fun decodeEntries(arr: JSONArray?): List<LeaveEntry> {
        if (arr == null) return emptyList()
        val out = mutableListOf<LeaveEntry>()
        for (i in 0 until minOf(arr.length(), 500)) {
            val obj = arr.optJSONObject(i) ?: continue
            val date = runCatching { LocalDate.parse(obj.optString("d", "")) }.getOrNull() ?: continue
            out.add(LeaveEntry(date, obj.optBoolean("h", false)))
        }
        return out.distinctBy { it.date }.sortedByDescending { it.date }
    }

    fun encode(config: LeaveConfig): JSONObject = JSONObject()
        .put("enabled", config.enabled)
        .put("annualDays", config.annualDays.coerceIn(1, 365))
        .put("resetMonth", config.resetMonth.coerceIn(1, 12))
        .put("resetDay", config.resetDay.coerceIn(1, 31))
        .put("entries", encodeEntries(config.entries))

    fun decode(obj: JSONObject): LeaveConfig = LeaveConfig(
        enabled = obj.optBoolean("enabled", false),
        annualDays = obj.optInt("annualDays", 12).coerceIn(1, 365),
        resetMonth = obj.optInt("resetMonth", 12).coerceIn(1, 12),
        resetDay = obj.optInt("resetDay", 31).coerceIn(1, 31),
        entries = decodeEntries(obj.optJSONArray("entries"))
    )
}

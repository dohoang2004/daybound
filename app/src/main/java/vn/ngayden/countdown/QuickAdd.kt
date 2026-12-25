package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalTime
import vn.ngayden.core.QuickAdd as CoreQuickAdd
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object QuickAdd {
    fun timed(text: String): Pair<String, LocalTime>? = CoreQuickAdd.timed(text)?.let { (title, time) -> title to time.toJavaLocalTime() }

    fun next(time: LocalTime, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): LocalDate =
        CoreQuickAdd.next(time.toKotlinLocalTime(), today.toKotlinLocalDate(), now.toKotlinLocalTime()).toJavaLocalDate()

    /** With [now], a line with a time but no day means the next time the clock shows it. */
    fun parse(text: String, today: LocalDate = LocalDate.now(), now: LocalTime? = null): Event? {
        val (said, every) = StudyPlan.every(text)
        val parsed = CoreQuickAdd.parse(said, today.toKotlinLocalDate(), now?.toKotlinLocalTime()) ?: return null
        return Event(
            id = 0L,
            title = Event.normalizeTitle(parsed.title),
            date = StudyPlan.first(text, parsed.date.toJavaLocalDate(), parsed.time?.toJavaLocalTime(), today, now ?: LocalTime.now()),
            time = parsed.time?.toJavaLocalTime(),
            lunar = parsed.lunar,
            repeat = if (parsed.lunar) RepeatUnit.YEARS else every,
            startDate = today,
            lasts = parsed.lasts
        ).let(Countdown::fit)
    }

    fun suggestionLabel(event: Event): String {
        val dateStr = if (event.lunar) {
            val l = Lunar.fromSolar(event.date)
            if (Lang.english) "${l.day}/${l.month} lunar" else "${l.day}/${l.month} âm"
        } else {
            String.format(Locale.ROOT, "%02d/%02d", event.date.dayOfMonth, event.date.monthValue)
        }
        val timeStr = event.time?.let { " " + it.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)) }.orEmpty()
        return tr("＋ Thêm \"%s\" · %s", event.title, dateStr + timeStr + if (event.repeat != RepeatUnit.NONE && !event.lunar) " · " + StudyPlan.everyName(event.repeat).lowercase() else "")
    }
}

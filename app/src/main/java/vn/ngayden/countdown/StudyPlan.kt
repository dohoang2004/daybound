package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toKotlinLocalDate
import vn.ngayden.core.StudyItem
import vn.ngayden.core.StudyPlan as CoreStudyPlan
import vn.ngayden.core.StudyStatus
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object StudyPlan {
    fun split(
        topics: List<String>,
        from: LocalDate = LocalDate.now(),
        to: LocalDate
    ): List<CheckItem> = CoreStudyPlan.split(
        topics = topics,
        from = from.toKotlinLocalDate(),
        to = to.toKotlinLocalDate(),
        maxItems = Event.MAX_CHECKLIST_ITEMS,
        maxLength = Event.MAX_CHECKLIST_ITEM_LENGTH
    ).map { CheckItem(text = it.text, done = it.done) }

    fun isStudyPlan(checklist: List<CheckItem>): Boolean =
        CoreStudyPlan.isStudyPlan(checklist.map { it.text })

    fun stripPrefix(text: String): String = CoreStudyPlan.stripPrefix(text)

    /** An item with its day in front, the way plans are stored. [year]: without an event to end at, dd/MM alone could be any year. */
    fun dated(title: String, day: LocalDate, done: Boolean = false, time: LocalTime? = null, year: Boolean = false) =
        CheckItem((day.format(if (year) FULL else SHORT) + (time?.format(CLOCK)?.let { " $it" } ?: "") + " · " + title).take(Event.MAX_CHECKLIST_ITEM_LENGTH), done)
    private val SHORT = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT)
    private val FULL = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)
    val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    /** Soonest first, items without a day last. Within a day those with a time come first. */
    fun sorted(items: List<CheckItem>, end: LocalDate): List<CheckItem> = items.sortedWith(compareBy({ due(it, end) ?: LocalDate.MAX }, { time(it) ?: LocalTime.MAX }))

    /** The time an item is due on its day, or null when the day is enough. */
    fun time(item: CheckItem): LocalTime? = CoreStudyPlan.time(item.text)?.toJavaLocalTime()

    /** The day an item is due, or null when it has none. */
    fun due(item: CheckItem, end: LocalDate): LocalDate? = CoreStudyPlan.due(item.text, end.toKotlinLocalDate())?.toJavaLocalDate()

    /** Open items with a day of their own, soonest first, as days that count down. Late ones read "Trễ" instead of a number. [timed] keeps the time; on a widget a task counts days, never hours. */
    fun open(event: Event, today: LocalDate = LocalDate.now(), timed: Boolean = false): List<Event> {
        val end = Countdown.occurrence(event).date
        return sorted(event.checklist, end).filterNot { it.done }.mapNotNull { item ->
            due(item, end)?.let { counted(event, stripPrefix(item.text), it, today).run { if (timed) copy(time = time(item)) else this } }
        }
    }
    private fun counted(event: Event, title: String, day: LocalDate, today: LocalDate) =
        Event(event.id, title, maxOf(day, today), event.palette, colorStart = event.colorStart, colorMid = event.colorMid, colorEnd = event.colorEnd,
            startDate = minOf(event.startDate, maxOf(day, today)), todayMessage = if (day < today) "Trễ" else "Hôm nay", showDate = day >= today)

    class Task(val event: Event, val item: CheckItem, val day: LocalDate) {
        val name get() = stripPrefix(item.text)
        val time: LocalTime? = StudyPlan.time(item)
        /** The task as a day that counts down. */
        fun counted(today: LocalDate = LocalDate.now()): Event = counted(event, name, day, today)
    }

    /** What is still to do for days ahead, soonest first. A task without a day of its own has to be done by the event. [also] keeps some that are done. */
    fun all(events: List<Event>, also: (Event, CheckItem) -> Boolean = { _, _ -> false }): List<Task> = events.flatMap { event ->
        val at = Countdown.occurrence(event)
        if (at.past) emptyList() else event.checklist.filter { !it.done || also(event, it) }.map { Task(event, it, due(it, at.date) ?: at.date) }
    }.sortedWith(compareBy({ it.day }, { it.time ?: LocalTime.MAX }))

    fun status(checklist: List<CheckItem>, today: LocalDate = LocalDate.now(), end: LocalDate? = null): String? =
        when (val s = CoreStudyPlan.status(checklist.map { StudyItem(it.text, it.done) }, today.toKotlinLocalDate(), end?.toKotlinLocalDate())) {
            null -> null
            is StudyStatus.Behind -> tr("chậm %s mục", s.count)
            is StudyStatus.Ahead -> tr("vượt %s mục", s.count)
            StudyStatus.OnTrack -> tr("đúng tiến độ")
        }
}

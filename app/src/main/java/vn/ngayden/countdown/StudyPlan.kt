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

    /** How often a task may come back. */
    val EVERY = listOf(RepeatUnit.NONE, RepeatUnit.DAYS, RepeatUnit.WEEKS, RepeatUnit.MONTHS, RepeatUnit.YEARS)
    fun everyName(every: RepeatUnit): String = tr(when (every) {
        RepeatUnit.DAYS -> "Mỗi ngày"; RepeatUnit.WEEKS -> "Mỗi tuần"; RepeatUnit.MONTHS -> "Mỗi tháng"; RepeatUnit.YEARS -> "Mỗi năm"; else -> "Không lặp"
    })
    private val UNITS = mapOf("ngày" to RepeatUnit.DAYS, "day" to RepeatUnit.DAYS, "tuần" to RepeatUnit.WEEKS, "week" to RepeatUnit.WEEKS, "tháng" to RepeatUnit.MONTHS, "month" to RepeatUnit.MONTHS, "năm" to RepeatUnit.YEARS, "year" to RepeatUnit.YEARS)
    // "giao hàng ngày mai", "đặt hàng ngày 26/12" speak of goods, not of every day.
    private val EACH_UNIT = Regex("""(?iu)(?<![\p{L}\d])(?:(?:mỗi|hằng|every)\s+|hàng\s+(?!\p{L}+\s+(?:mai|kia|mốt|sau|này|tới|trước|đó)|(?:ngày|tháng)\s+(?:\d+\s*[/.-]|\d+(?!\s*(?:h|g|:|giờ|\d)))|năm\s+\d{4}))(ngày|tuần|tháng|năm|day|week|month|year)(?![\p{L}\d])""")
    private val EACH_WEEKDAY = Regex("""(?iu)(?<![\p{L}\d])(?:mỗi|hằng|every)\s+(?=(?:thứ|chủ nhật|t[2-7](?!\d)|cn(?!\p{L})|(?:monday|mon|tuesday|tues|tue|wednesday|wed|thursday|thurs|thur|thu|friday|fri|saturday|sat|sunday|sun)(?!\p{L})))""")
    private val EACH_PART = Regex("""(?iu)(?<![\p{L}\d])(?:mỗi|hằng|every)\s+(?=(?:sáng|trưa|chiều|tối|đêm|morning|noon|afternoon|evening|night)(?!\p{L}))""")
    private val EACH_WORD = Regex("""(?i)(?<![\p{L}\d])(daily|weekly|monthly|yearly)(?![\p{L}\d])""")
    private val WORDS = mapOf("daily" to RepeatUnit.DAYS, "weekly" to RepeatUnit.WEEKS, "monthly" to RepeatUnit.MONTHS, "yearly" to RepeatUnit.YEARS)
    /** "uống thuốc mỗi ngày 8h" without what says how often, and how often that is. */
    fun every(text: String): Pair<String, RepeatUnit> {
        for ((pattern, unit) in listOf(EACH_WEEKDAY to RepeatUnit.WEEKS, EACH_PART to RepeatUnit.DAYS, EACH_UNIT to null, EACH_WORD to null)) pattern.find(text)?.let { found ->
            // The parser takes "thứ 6" as it is, but "friday" only after a word like "on".
            val on = pattern === EACH_WEEKDAY && Regex("(?i)(mon|tue|wed|thu|fri|sat|sun)").matchesAt(text, found.range.last + 1)
            val rest = text.replaceRange(found.range, if (on) "on " else "").replace(Regex("\\s+"), " ").trim()
            if (rest.any { it.isLetter() }) return rest to (unit ?: found.groupValues[1].lowercase().let { UNITS[it] ?: WORDS.getValue(it) })
        }
        return text to RepeatUnit.NONE
    }
    /** "mỗi thứ 6" written on a Friday begins the same day, unless its time has passed; the parser takes a bare "thứ 6" for the next one. */
    fun first(text: String, day: LocalDate, time: LocalTime?, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): LocalDate =
        if (day == today.plusDays(7) && EACH_WEEKDAY.containsMatchIn(text) && (time == null || time > now)) today else day
    private fun step(day: LocalDate, every: RepeatUnit, n: Long): LocalDate = when (every) {
        RepeatUnit.WEEKS -> day.plusWeeks(n); RepeatUnit.MONTHS -> day.plusMonths(n); RepeatUnit.YEARS -> day.plusYears(n); else -> day.plusDays(n)
    }
    /**
     * The list of [event] after its task [at] was ticked or not. One that comes back leaves its next time behind, always a day ahead of
     * [today] and never after the event; taking the tick away takes that one back.
     * shortcut: monthly from the 31st stays on the 30th after a shorter month; keep the first day in the task if that matters to someone.
     */
    fun tick(event: Event, at: Int, done: Boolean, today: LocalDate = LocalDate.now()): List<CheckItem> {
        val item = event.checklist[at]; val now = item.copy(done = done); val list = event.checklist.toMutableList().also { it[at] = now }
        val end = Countdown.last(event); val day = due(item, end)
        if (item.every == RepeatUnit.NONE || item.done == done || day == null) return list
        fun same(other: CheckItem) = other !== now && other.every == item.every && stripPrefix(other.text) == stripPrefix(item.text) && time(other) == time(item)
        if (!done) return list.filterNot { same(it) && !it.done && (due(it, end) ?: day) > day }
        val next = generateSequence(1L) { it + 1 }.map { step(day, item.every, it) }.first { it > today }
        // Of what is behind only the last one stays, or a daily task would fill the list.
        return list.filterNot { same(it) && it.done } + (if (next > end || list.any { same(it) && !it.done }) emptyList()
            else listOf(dated(stripPrefix(item.text), next, time = time(item), year = event.id == Event.INBOX).copy(note = item.note, every = item.every)))
    }

    /** Open items with a day of their own, soonest first, as days that count down. Late ones read "Trễ" instead of a number. [timed] keeps the time; on a widget a task counts days, never hours. */
    fun open(event: Event, today: LocalDate = LocalDate.now(), timed: Boolean = false): List<Event> {
        val end = Countdown.last(event)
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
        val end = Countdown.last(event)
        if (at.past) emptyList() else event.checklist.filter { !it.done || also(event, it) }.map { Task(event, it, due(it, end) ?: at.date) }
    }.sortedWith(compareBy({ it.day }, { it.time ?: LocalTime.MAX }))

    fun status(checklist: List<CheckItem>, today: LocalDate = LocalDate.now(), end: LocalDate? = null): String? =
        when (val s = CoreStudyPlan.status(checklist.map { StudyItem(it.text, it.done) }, today.toKotlinLocalDate(), end?.toKotlinLocalDate())) {
            null -> null
            is StudyStatus.Behind -> tr("chậm %s mục", s.count)
            is StudyStatus.Ahead -> tr("vượt %s mục", s.count)
            StudyStatus.OnTrack -> tr("đúng tiến độ")
        }
}

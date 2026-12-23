package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

data class NoteTask(val title: String, val date: LocalDate?, val time: LocalTime? = null, val done: Boolean = false, val lunar: Boolean = false)
data class Note(val title: String?, val tasks: List<NoteTask>)

/** Q-172: a list shared or pasted from Keep, Docs, Samsung Notes… read as tasks with deadlines. */
object NoteTasks {
    const val MAX_TASKS = 50
    private const val MAX_TITLE = 200
    private val DONE = Regex("""^\s*(?:[-*•]\s*)?(?:[☑✓✔✅☒🗹]\uFE0F?|\[[xX✓]])\s*""")
    private val OPEN = Regex("""^\s*(?:[-*•]\s*)?(?:[☐□▢⬜◻]\uFE0F?|\[\s?])\s*""")
    private val BULLET = Regex("""^\s*(?:[-*•–—·▪◦‣●○+]|\d{1,2}[.)])\s+""")
    /** Words that only introduce the date, left at the end once the date is taken out: "Nộp bài, hạn 25/12". */
    private val LEAD = Regex("""[\s,;:(\-–—]*(?:\b(?:hạn chót|hạn|deadline|trước|xong|đến|tới|due|by|before|until)\b)?[\s,;:(\-–—]*$""", RegexOption.IGNORE_CASE)
    private val BRACKETS = Regex("""\(\s*\)|\[\s*]""")
    /** "(05/01)" and "26/12:" hide the date from the parser, which wants space around it. */
    private val WRAPPING = Regex("""[()\[\];]|(?<=\d):(?!\d)""")
    private val DATE_FIRST = Regex("""^[\s,;:.)\-–—·]+""")

    /**
     * [subject] is the title the note app sends along. A line that ends in ":" heads the lines below it; when it carries a date
     * ("Thứ 6:", "28/12:") they are all due that day.
     */
    fun read(text: String, today: LocalDate, subject: String? = null): Note {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val marked = lines.count { mark(it) != null }
        var title = subject?.trim()?.takeIf { it.isNotEmpty() }
        var due: LocalDate? = null
        val tasks = mutableListOf<NoteTask>()
        lines.forEachIndexed { i, line ->
            if (tasks.size >= MAX_TASKS) return@forEachIndexed
            val mark = mark(line)
            val body = if (mark == null) line else line.substring(mark.first)
            if (body.isEmpty() || body.none { it.isLetterOrDigit() }) return@forEachIndexed
            // The first plain line above a list of ticks or bullets names the note.
            if (i == 0 && mark == null && (marked > 0 || line.endsWith(":")) && lines.size > 1) {
                if (title == null) title = line.removeSuffix(":").trim().take(MAX_TITLE)
                due = day(line, today)
                return@forEachIndexed
            }
            if (body.equals(title, ignoreCase = true) && mark == null) return@forEachIndexed
            if (mark == null && body.endsWith(":")) {
                due = day(body, today)
                return@forEachIndexed
            }
            val found = QuickAdd.parse(body.replace(WRAPPING, " "), today)
            val timed = if (found == null) QuickAdd.timed(body.replace(WRAPPING, " ")) else null
            val name = clean(found?.title ?: timed?.first ?: body).ifEmpty { clean(body) }
            if (name.isEmpty()) return@forEachIndexed
            tasks += NoteTask(name.take(MAX_TITLE), found?.date ?: due, found?.time ?: timed?.second, mark?.second == true, found?.lunar == true)
        }
        return Note(title, tasks)
    }

    /** Tasks without a day of their own share the days up to [end], in the order they were written; the last one is due on [end]. */
    fun spread(tasks: List<NoteTask>, today: LocalDate, end: LocalDate): List<NoteTask> {
        val loose = tasks.count { it.date == null && !it.done }
        if (loose == 0) return tasks
        val days = (end.toEpochDays() - today.toEpochDays()).coerceAtLeast(0)
        var n = 0
        return tasks.map { task ->
            if (task.date != null || task.done) task
            else { n++; task.copy(date = LocalDate.fromEpochDays(today.toEpochDays() + (n * days + loose - 1) / loose)) }
        }
    }

    /** The day in a heading. The parser wants a name next to the date, so "28/12:" gets one. */
    private fun day(heading: String, today: LocalDate): LocalDate? = QuickAdd.parse("x " + heading.replace(WRAPPING, " "), today)?.date

    /** Where the text of a list item begins and whether it is ticked; null for a plain line. */
    private fun mark(line: String): Pair<Int, Boolean>? {
        DONE.find(line)?.let { return it.value.length to true }
        OPEN.find(line)?.let { return it.value.length to false }
        return BULLET.find(line)?.let { it.value.length to false }
    }

    private fun clean(value: String): String = value.replace(BRACKETS, " ").replace(DATE_FIRST, "").trim()
        .let { text -> LEAD.replace(text, "").ifBlank { text } }.replace(Regex("""\s+"""), " ").trim()
}

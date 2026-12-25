package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

enum class RepeatUnit { NONE, HOURS, DAYS, WEEKS, MONTHS, YEARS }

enum class DisplayMode { AUTO, WEEKS, MONTHS, YEARS, LIVE, CUSTOM }

enum class CountUnit { YEARS, MONTHS, WEEKS, DAYS, HOURS, MINUTES, SECONDS }

/** [FIRST_DAY] counts up with the day itself as day 1, the way couples count. */
enum class AfterPolicy { COUNT_UP, ZERO, HIDE, ARCHIVE, DELETE, FIRST_DAY }

data class CoreCheckItem(val text: String, val done: Boolean = false)

data class CoreEvent(
    val id: Long = 0L,
    val date: LocalDate,
    val time: LocalTime? = null,
    val repeat: RepeatUnit = RepeatUnit.NONE,
    val interval: Int = 1,
    val display: DisplayMode = DisplayMode.AUTO,
    val extraDates: List<LocalDate> = emptyList(),
    val after: AfterPolicy = AfterPolicy.COUNT_UP,
    val archived: Boolean = false,
    val excludedWeekdays: Set<Int> = emptySet(),
    val excludedDates: Set<LocalDate> = emptySet(),
    val startDate: LocalDate = date,
    val zoneId: String = "",
    val units: Set<CountUnit> = emptySet(),
    val lunar: Boolean = false,
    val skipHolidays: Boolean = false,
    /** Days it goes on after the first; 0 for a single day (BL-38). */
    val lasts: Int = 0,
    /** Set only by [CountdownCore.leg]: begun and not over, so it counts whole days to its last one. */
    val under: Boolean = false
) {
    companion object {
        const val MAX_LASTS = 3650
        const val MAX_TITLE_LENGTH = 160
        const val MAX_LOCATION_LENGTH = 500
        const val MAX_CHECKLIST_ITEMS = 50
        const val MAX_CHECKLIST_ITEM_LENGTH = 200

        fun normalizeTitle(title: String): String =
            title.trim().take(MAX_TITLE_LENGTH).trimEnd { it.isHighSurrogate() }

        fun normalizeChecklist(items: List<CoreCheckItem>): List<CoreCheckItem> = items
            .mapNotNull { item ->
                val cleaned = item.text.trim().take(MAX_CHECKLIST_ITEM_LENGTH)
                if (cleaned.isEmpty()) null else CoreCheckItem(cleaned, item.done)
            }
            .take(MAX_CHECKLIST_ITEMS)
    }
}

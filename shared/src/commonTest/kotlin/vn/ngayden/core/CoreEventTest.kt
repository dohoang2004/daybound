package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class CoreEventTest {
    @Test fun normalizeTitleTrimsCapsAndDropsDanglingHighSurrogate() {
        assertEquals("Thi cuối kỳ", CoreEvent.normalizeTitle("  Thi cuối kỳ  "))
        val prefix = "a".repeat(CoreEvent.MAX_TITLE_LENGTH - 1)
        val withEmoji = prefix + "\uD83D\uDE00"
        assertEquals(prefix, CoreEvent.normalizeTitle(withEmoji))
    }

    @Test fun normalizeChecklistDropsBlankTrimsAndCaps() {
        val raw = listOf(CoreCheckItem("  A  ", true), CoreCheckItem("   ", false), CoreCheckItem("B", false))
        assertEquals(listOf(CoreCheckItem("A", true), CoreCheckItem("B", false)), CoreEvent.normalizeChecklist(raw))
        val many = (1..60).map { CoreCheckItem("Item $it") }
        assertEquals(CoreEvent.MAX_CHECKLIST_ITEMS, CoreEvent.normalizeChecklist(many).size)
    }

    @Test fun defaultStartDateMatchesEventDate() {
        val d = LocalDate(2026, 12, 20)
        val e = CoreEvent(date = d)
        assertEquals(d, e.startDate)
        assertEquals(RepeatUnit.NONE, e.repeat)
        assertEquals(DisplayMode.AUTO, e.display)
        assertEquals(AfterPolicy.COUNT_UP, e.after)
    }
}

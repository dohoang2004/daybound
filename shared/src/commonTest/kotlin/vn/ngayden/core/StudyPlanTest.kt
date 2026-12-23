package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudyPlanTest {
    @Test fun splitTenTopicsAcrossFiveDays() {
        val topics = (1..10).map { "Chương $it" }
        val from = LocalDate(2026, 12, 16)
        val to = LocalDate(2026, 12, 20) // 5 days: 16, 17, 18, 19, 20
        val items = StudyPlan.split(topics, from = from, to = to)
        assertEquals(10, items.size)
        assertEquals("16/12 · Chương 1", items[0].text)
        assertEquals("16/12 · Chương 2", items[1].text)
        assertEquals("17/12 · Chương 3", items[2].text)
        assertEquals("17/12 · Chương 4", items[3].text)
        assertEquals("18/12 · Chương 5", items[4].text)
        assertEquals("18/12 · Chương 6", items[5].text)
        assertEquals("19/12 · Chương 7", items[6].text)
        assertEquals("19/12 · Chương 8", items[7].text)
        assertEquals("20/12 · Chương 9", items[8].text)
        assertEquals("20/12 · Chương 10", items[9].text)
        assertTrue(items.none { it.done })
        assertTrue(StudyPlan.isStudyPlan(items.map { it.text }))
        assertEquals("Chương 1", StudyPlan.stripPrefix(items[0].text))
    }

    @Test fun splitThreeTopicsAcrossTenDays() {
        val topics = listOf("Đại số", "Hình học", "Giải tích")
        val from = LocalDate(2026, 12, 1)
        val to = LocalDate(2026, 12, 10) // 10 days
        val items = StudyPlan.split(topics, from = from, to = to)
        assertEquals(3, items.size)
        assertEquals("01/12 · Đại số", items[0].text)
        assertEquals("05/12 · Hình học", items[1].text)
        assertEquals("10/12 · Giải tích", items[2].text)
        val prefixes = items.map { it.text.substringBefore(" · ") }
        assertEquals(3, prefixes.distinct().size)
    }

    @Test fun statusBehindOnTrackAndAhead() {
        val today = LocalDate(2026, 12, 18)
        val base = listOf(
            StudyItem("16/12 · Chương 1", done = true),
            StudyItem("17/12 · Chương 2", done = true),
            StudyItem("18/12 · Chương 3", done = false),
            StudyItem("19/12 · Chương 4", done = false),
            StudyItem("20/12 · Chương 5", done = false)
        )
        // Due before today = 2 (16, 17), done = 1 -> behind by 1
        val behind = base.mapIndexed { idx, item -> if (idx == 1) item.copy(done = false) else item }
        assertEquals(StudyStatus.Behind(1), StudyPlan.status(behind, today))
        // Today's item (18/12) not done yet is still on track
        assertEquals(StudyStatus.OnTrack, StudyPlan.status(base, today))

        // Due = 3, Done = 3 -> on track
        val onTrack = base.mapIndexed { idx, item -> if (idx == 2) item.copy(done = true) else item }
        assertEquals(StudyStatus.OnTrack, StudyPlan.status(onTrack, today))

        // Due = 3, Done = 5 -> ahead by 2
        val ahead = base.map { it.copy(done = true) }
        assertEquals(StudyStatus.Ahead(2), StudyPlan.status(ahead, today))

        // Non-study checklist returns null
        assertNull(StudyPlan.status(listOf(StudyItem("Mua bút")), today))
    }

    @Test
    fun longPlansCountBackFromTheirLastDay() {
        val end = LocalDate(2027, 12, 1)
        assertEquals(LocalDate(2027, 1, 15), StudyPlan.due("15/01 · A", end))
        assertEquals(LocalDate(2026, 12, 20), StudyPlan.due("20/12 · B", end))
        assertEquals(LocalDate(2027, 2, 28), StudyPlan.due("29/02 · C", end))
        assertNull(StudyPlan.due("Mua bút", end))
        val plan = listOf(StudyItem("20/12 · A"), StudyItem("15/08 · B"), StudyItem("20/11 · C"))
        assertEquals(StudyStatus.OnTrack, StudyPlan.status(plan, LocalDate(2026, 12, 18), end))
    }

    @Test fun aTaskMayCarryItsTimeAndItsYear() {
        val end = LocalDate(2027, 1, 20)
        assertEquals("Gọi khách", StudyPlan.stripPrefix("26/12 19:00 · Gọi khách"))
        assertEquals(LocalTime(19, 0), StudyPlan.time("26/12 19:00 · Gọi khách"))
        assertEquals(LocalDate(2026, 12, 26), StudyPlan.due("26/12 19:00 · Gọi khách", end))
        assertEquals("Trả sách", StudyPlan.stripPrefix("05/03/2025 · Trả sách"))
        assertEquals(LocalDate(2025, 3, 5), StudyPlan.due("05/03/2025 · Trả sách", LocalDate(2046, 1, 1)))
        assertNull(StudyPlan.time("26/12 · Họp 19:00"))
        assertNull(StudyPlan.time("Họp 19:00"))
        assertNull(StudyPlan.time("26/12 29:00 · Họp"))
    }
}

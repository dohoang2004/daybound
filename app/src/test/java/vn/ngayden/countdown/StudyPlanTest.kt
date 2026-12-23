package vn.ngayden.countdown

import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class StudyPlanTest {
    @Test fun splitTenTopicsAcrossFiveDays() {
        val topics = (1..10).map { "Chương $it" }
        val from = LocalDate.of(2026, 12, 16)
        val to = LocalDate.of(2026, 12, 20) // 5 days: 16, 17, 18, 19, 20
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
        assertTrue(StudyPlan.isStudyPlan(items))
    }

    @Test fun splitThreeTopicsAcrossTenDays() {
        val topics = listOf("Đại số", "Hình học", "Giải tích")
        val from = LocalDate.of(2026, 12, 1)
        val to = LocalDate.of(2026, 12, 10) // 10 days
        val items = StudyPlan.split(topics, from = from, to = to)
        assertEquals(3, items.size)
        assertEquals("01/12 · Đại số", items[0].text)
        assertEquals("05/12 · Hình học", items[1].text)
        assertEquals("10/12 · Giải tích", items[2].text)
        val prefixes = items.map { it.text.substringBefore(" · ") }
        assertEquals(3, prefixes.distinct().size)
    }

    @Test fun statusBehindOnTrackAndAhead() {
        val today = LocalDate.of(2026, 12, 18)
        val base = listOf(
            CheckItem("16/12 · Chương 1", done = true),
            CheckItem("17/12 · Chương 2", done = true),
            CheckItem("18/12 · Chương 3", done = false),
            CheckItem("19/12 · Chương 4", done = false),
            CheckItem("20/12 · Chương 5", done = false)
        )
        // Due before today = 2 (16, 17), done = 1 -> behind by 1
        val behind = base.mapIndexed { idx, item -> if (idx == 1) item.copy(done = false) else item }
        assertEquals("chậm 1 mục", StudyPlan.status(behind, today))
        // Today's item (18/12) not done yet is still on track
        assertEquals("đúng tiến độ", StudyPlan.status(base, today))

        // Due = 3, Done = 3 -> on track
        val onTrack = base.mapIndexed { idx, item -> if (idx == 2) item.copy(done = true) else item }
        assertEquals("đúng tiến độ", StudyPlan.status(onTrack, today))

        // Due = 3, Done = 5 -> ahead by 2
        val ahead = base.map { it.copy(done = true) }
        assertEquals("vượt 2 mục", StudyPlan.status(ahead, today))

        // Hero metaLine shows study status instead of "3/5 việc"
        val clock = Clock.fixed(Instant.parse("2026-12-18T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"))
        val exam = Event(1L, "Thi cuối kỳ", LocalDate.of(2026, 12, 22), checklist = onTrack)
        assertEquals("đúng tiến độ", Countdown.checklistBadge(exam, clock))
        assertTrue(Countdown.metaLine(exam, clock).contains("đúng tiến độ"))
    }
}

package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteTasksTest {
    private val today = LocalDate(2026, 12, 23)

    @Test fun aKeepListBecomesTasksWithTheirOwnDeadlines() {
        val note = NoteTasks.read("☐ Đặt vé tàu 26/12\n☑ Xin nghỉ phép\n☐ Mua quà cho mẹ, hạn 28/12\n☐ Dọn nhà", today, "Về quê ăn Tết")
        assertEquals("Về quê ăn Tết", note.title)
        assertEquals(listOf("Đặt vé tàu", "Xin nghỉ phép", "Mua quà cho mẹ", "Dọn nhà"), note.tasks.map { it.title })
        assertEquals(listOf(LocalDate(2026, 12, 26), null, LocalDate(2026, 12, 28), null), note.tasks.map { it.date })
        assertEquals(listOf(false, true, false, false), note.tasks.map { it.done })
    }

    @Test fun headingsAndDatedSectionsAreUnderstood() {
        val note = NoteTasks.read("Kế hoạch ra mắt\n28/12:\n- Chụp ảnh sản phẩm\n- Viết bài lúc 9h\nViệc khác:\n1. Gọi nhà in\n2) Chốt giá (05/01)", today)
        assertEquals("Kế hoạch ra mắt", note.title)
        assertEquals(listOf("Chụp ảnh sản phẩm", "Gọi nhà in", "Chốt giá"), note.tasks.map { it.title }.filterNot { it.startsWith("Viết") })
        assertEquals(LocalDate(2026, 12, 28), note.tasks[0].date)
        assertNull(note.tasks[2].date)
        assertEquals(LocalDate(2027, 1, 5), note.tasks[3].date)
    }

    @Test fun plainLinesWithoutBulletsAreTasksToo() {
        val note = NoteTasks.read("Nộp báo cáo thứ 6\nHọp nhóm mai 9h\n\n---\n", today)
        assertNull(note.title)
        assertEquals(2, note.tasks.size)
        assertEquals("Nộp báo cáo", note.tasks[0].title)
        assertEquals(LocalTime(9, 0), note.tasks[1].time)
        assertEquals(LocalDate(2026, 12, 24), note.tasks[1].date)
    }

    @Test fun looseTasksShareTheDaysAndTheLastOneIsDueAtTheEnd() {
        val note = NoteTasks.read("- a\n- b 24/12\n- c\n- [x] d\n- e", today)
        val spread = NoteTasks.spread(note.tasks, today, LocalDate(2026, 12, 29))
        assertEquals(listOf(25, 24, 27, null, 29), spread.map { it.date?.day })
        // A deadline that is today keeps every task today, never in the past.
        assertTrue(NoteTasks.spread(note.tasks, today, today).mapNotNull { it.date }.all { it >= today })
    }

    @Test fun aLongNoteIsCutAndRubbishIsIgnored() {
        assertEquals(NoteTasks.MAX_TASKS, NoteTasks.read((1..80).joinToString("\n") { "- việc $it" }, today).tasks.size)
        assertTrue(NoteTasks.read("\n---\n***\n", today).tasks.isEmpty())
    }

    @Test fun aTimeWithoutADayIsKept() {
        val note = NoteTasks.read("26/12:\n- Đón khách 8h30\n- Dọn phòng", LocalDate(2026, 12, 23))
        assertEquals(listOf("Đón khách", "Dọn phòng"), note.tasks.map { it.title })
        assertEquals(listOf(kotlinx.datetime.LocalTime(8, 30), null), note.tasks.map { it.time })
        assertTrue(note.tasks.all { it.date == LocalDate(2026, 12, 26) })
    }
}

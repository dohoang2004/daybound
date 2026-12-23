package vn.ngayden.core

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals

class Sha256ParityTest {
    private fun jvmSha256(s: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    @Test fun matchesJavaMessageDigestAcrossBoundariesAndVietnameseRows() {
        val samples = listOf(
            "",
            "a",
            "a".repeat(55),
            "a".repeat(56),
            "a".repeat(63),
            "a".repeat(64),
            "a".repeat(128),
            "Tết Nguyên Đán · Kỳ thi học kỳ\u001F1771372800000\u001FDaybound #42"
        )
        for (sample in samples) {
            assertEquals(jvmSha256(sample), CalendarSyncCore.sha256Hex(sample.encodeToByteArray()))
        }

        val row = CoreCalRow(
            title = "Du lịch Đà Lạt",
            dtStart = 1797724800000L,
            dtEnd = 1797811200000L,
            allDay = true,
            tz = "UTC",
            rrule = "FREQ=YEARLY;INTERVAL=1",
            description = "Đặt vé sớm\r\n☐ Mang áo ấm\r\n\r\nDaybound #42",
            location = "Đà Lạt, Lâm Đồng",
            reminders = listOf(1440, 30, 5, 30)
        )
        assertEquals(jvmSha256(CalendarSyncCore.canonical(row)), CalendarSyncCore.fingerprint(row))
    }
}

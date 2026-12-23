package vn.ngayden.countdown

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StoryShareTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val clock = Clock.fixed(Instant.parse("2026-12-16T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"))

    @Before fun clear() {
        context.getSharedPreferences("ngayden_v1", Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context)
    }

    @Test fun allStylesRender1080x1920ForStoryAndNeverTruncateSixtyCharTitle() {
        val sixtyCharTitle = "Kỳ thi tốt nghiệp THPT Quốc gia môn Toán Lý Hóa năm học 2027"
        assertEquals(60, sixtyCharTitle.length)
        val event = Event(1L, sixtyCharTitle, LocalDate.of(2027, 6, 26))

        for (style in ShareStyle.entries) {
            val bmp = EventShare.render(context, event, style, ShareFormat.STORY, clock)
            assertEquals("Width for $style", 1080, bmp.width)
            assertEquals("Height for $style", 1920, bmp.height)
        }

        // Verify fitTitleLayout fits a 60-char title with zero ellipsis across all three story widths:
        // 1. Card Story: width = 1080 * 0.82 = 885.6px, maxSize = 1080 * 0.062, minSize = 1080 * 0.036
        val cardTemplate = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
        val cardLayout = EventShare.fitTitleLayout(sixtyCharTitle, 1080f * 0.062f, 1080f * 0.036f, 1080f * 0.82f, 4, cardTemplate)
        assertFalse("Card story title must not ellipsize", EventShare.hasEllipsis(cardLayout))
        assertTrue(cardLayout.lineCount <= 4)

        // 2. Stamp Story: width = 1080 * 0.84 = 907.2px, maxSize = 1080 * 0.056, minSize = 1080 * 0.034
        val stampLayout = EventShare.fitTitleLayout(sixtyCharTitle, 1080f * 0.056f, 1080f * 0.034f, 1080f * 0.84f, 4, cardTemplate)
        assertFalse("Stamp story title must not ellipsize", EventShare.hasEllipsis(stampLayout))
        assertTrue(stampLayout.lineCount <= 4)

        // 3. Dawn Story: virtual width = 360 * 0.845 - 44 = 260.2f, maxSize = 21f, minSize = 13f
        val dawnTemplate = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = DawnArt.semiboldTypeface }
        val dawnLayout = EventShare.fitTitleLayout(sixtyCharTitle, 21f, 13f, 360f * 0.845f - 44f, 4, dawnTemplate)
        assertFalse("Dawn story title must not ellipsize", EventShare.hasEllipsis(dawnLayout))
        assertTrue(dawnLayout.lineCount <= 4)
    }

    @Test fun storeRemembersLastSelectedShareFormat() {
        val store = EventStore(context)
        assertEquals(ShareFormat.SQUARE, store.shareFormat())
        store.setShareFormat(ShareFormat.STORY)
        assertEquals(ShareFormat.STORY, EventStore(context).shareFormat())
        store.setShareFormat(ShareFormat.SQUARE)
        assertEquals(ShareFormat.SQUARE, EventStore(context).shareFormat())
    }
}

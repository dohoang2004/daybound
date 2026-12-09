package vn.ngayden.countdown

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class EventShareDamagedTest {
    private fun messageFor(link:String)=runCatching { EventShare.decodePayload(link) }.exceptionOrNull()!!.message

    @Test fun damagedLinksGiveOnePlainMessageNotLibraryText() {
        Lang.load(RuntimeEnvironment.getApplication())
        val damaged=tr("Mã hoặc tệp sự kiện bị hỏng")
        assertEquals(damaged,messageFor("ngayden://event?data=%%%"))   // bad base64
        assertEquals(damaged,messageFor("ngayden://event?data=AAAA"))  // not zlib
        val notJson=android.util.Base64.encodeToString(java.io.ByteArrayOutputStream().also { o -> java.util.zip.DeflaterOutputStream(o).use { it.write("not json".toByteArray()) } }.toByteArray(),android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        assertEquals(damaged,messageFor("ngayden://event?data=$notJson"))
        val round=EventShare.decodePayload(EventShare.payload(Event(id=1,title="Họp lớp",date=java.time.LocalDate.of(2027,5,1))))
        assertEquals("Họp lớp",round.title)
    }
}

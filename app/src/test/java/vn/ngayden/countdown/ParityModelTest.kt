package vn.ngayden.countdown

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class ParityModelTest {
    @Test fun autoCounterStepsDownFromYearsToAClockForTheLastDay() {
        val clock=Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"),ZoneOffset.UTC)
        fun auto(date:String,time:LocalTime?=null,seconds:Boolean=false)=
            Countdown.components(Event(1,"x",LocalDate.parse(date),time=time),clock,seconds).map { "${it.value} ${it.label}" }
        assertEquals(DisplayMode.AUTO,Event(1,"x",LocalDate.now()).display)
        assertEquals(listOf("1 năm"),auto("2028-03-01"))
        assertEquals(listOf("3 tháng"),auto("2027-03-20"))
        assertEquals(listOf("3 tháng"),auto("2027-03-18")) // exactly 100 days -> months
        assertEquals(listOf("99 ngày"),auto("2027-03-17")) // under 100 days stays in days
        assertEquals(listOf("53 ngày"),auto("2027-01-30"))
        assertEquals(listOf("17 ngày"),auto("2026-12-25"))
        assertEquals(listOf("45 ngày"),auto("2026-10-24")) // past under 100 days stays in days
        assertEquals(listOf("4 ngày"),auto("2026-12-12"))
        assertEquals(listOf("14 giờ","0 phút"),auto("2026-12-09")) // date-only: last day counts down to midnight
        assertEquals(listOf("5 giờ","30 phút","0 giây"),auto("2026-12-08",LocalTime.of(15,30),seconds=true))
        assertEquals(emptyList<String>(),auto("2026-12-08")) // its own day keeps the today message
        assertEquals("05:30:00",Countdown.counter(Event(1,"x",LocalDate.parse("2026-12-08"),time=LocalTime.of(15,30)),clock).number)
        // Events saved with the old "Số ngày" default switch to auto.
        assertEquals(DisplayMode.AUTO,EventCodec.decode(EventCodec.encode(Event(2,"old",LocalDate.now())).put("display","DAYS")).display)
    }
    @Test fun codecPreservesIndependentUnitsDateStyleAndDateVisibility() {
        val raw=EventCodec.encode(Event(91,"Independent format",LocalDate.of(2028,3,21)))
            .put("display","CUSTOM").put("units",JSONArray(listOf("YEARS","WEEKS","DAYS")))
            .put("showDate",false).put("dateStyle","LONG")
        val result=EventCodec.encode(EventCodec.decode(raw))
        assertEquals("CUSTOM",result.getString("display"))
        assertEquals(listOf("YEARS","WEEKS","DAYS"), (0 until result.getJSONArray("units").length()).map { result.getJSONArray("units").getString(it) })
        assertFalse(result.getBoolean("showDate"));assertEquals("LONG",result.getString("dateStyle"))
    }
    @Test fun qrImageCarriesTheCountdownSettingsToAnotherDevice() {
        val event=Event(44,"Lương về",LocalDate.of(2027,1,10),time=LocalTime.of(9,30),
            repeat=RepeatUnit.MONTHS,display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS,CountUnit.DAYS),
            extraDates=listOf(LocalDate.of(2027,1,25)),photo="local.jpg",notify=true)
        val bitmap=EventShare.qr(event)
        val pixels=IntArray(bitmap.width*bitmap.height)
        bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
        val source=com.google.zxing.RGBLuminanceSource(bitmap.width,bitmap.height,pixels)
        val binary=com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
        val payload=com.google.zxing.qrcode.QRCodeReader().decode(binary).text
        val decoded=EventShare.read(RuntimeEnvironment.getApplication(),android.net.Uri.parse(payload))
        assertEquals(event.copy(id=0,photo="",notify=false),decoded)
    }

    @Test fun readingDoesNotSilentlyDeleteAnExpiredEvent() {
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("ngayden_v1",0).edit().clear().commit()
        val store=EventStore(context)
        val e=store.save(Event(123,"Expired delete policy",LocalDate.now().minusDays(2),after=AfterPolicy.DELETE))
        assertTrue("Read-only listing must not mutate stored records",store.events().any { it.id==e.id })
        store.processExpired()
        assertTrue(store.events().none { it.id==e.id })
    }
}

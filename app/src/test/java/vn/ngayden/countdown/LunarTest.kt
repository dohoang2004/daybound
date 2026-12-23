package vn.ngayden.countdown

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*
import java.util.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class LunarTest {
    @Test fun tetAndMajorVietnameseLunarHolidaysMatchReferenceDates() {
        assertEquals(LocalDate.of(2024,2,10),Lunar.toSolar(1,1,2024))
        assertEquals(LocalDate.of(2025,1,29),Lunar.toSolar(1,1,2025))
        assertEquals(LocalDate.of(2026,2,17),Lunar.toSolar(1,1,2026))
        assertEquals(LocalDate.of(2027,2,6),Lunar.toSolar(1,1,2027))
        assertEquals(LocalDate.of(2028,1,26),Lunar.toSolar(1,1,2028))

        assertEquals(LocalDate.of(2025,4,7),Lunar.toSolar(10,3,2025))
        assertEquals(LocalDate.of(2026,4,26),Lunar.toSolar(10,3,2026))
        assertEquals(LocalDate.of(2026,9,25),Lunar.toSolar(15,8,2026))

        assertEquals("Bính Ngọ",Lunar.canChi(2026))
        assertEquals("Giáp Thìn",Lunar.canChi(2024))
        assertEquals("Ất Tỵ",Lunar.canChi(2025))
    }

    @Test fun year2025HasLeapMonth6AndInvalidDatesReturnNull() {
        val leapFirst=Lunar.toSolar(1,6,2025,leap=true)
        assertNotNull("2025 must have a leap 6th lunar month",leapFirst)
        assertEquals(LunarDate(1,6,2025,true),Lunar.fromSolar(leapFirst!!))
        assertNull("2025 has no leap 5th month",Lunar.toSolar(1,5,2025,leap=true))
        assertNull("2026 has no leap month",Lunar.toSolar(1,6,2026,leap=true))
        // Find a 29-day month and confirm day 30 returns null.
        val missingDay30=(1..12).any { m -> Lunar.toSolar(30,m,2026)==null }
        assertTrue("2026 must contain at least one 29-day lunar month",missingDay30)
    }

    @Test fun roundTripFor500SeededRandomDates() {
        val rng=Random(20261216L)
        val startEpoch=LocalDate.of(1900,2,1).toEpochDay()
        val span=(LocalDate.of(2100,12,31).toEpochDay()-startEpoch).toInt()
        repeat(500) {
            val solar=LocalDate.ofEpochDay(startEpoch+rng.nextInt(span))
            val lunar=Lunar.fromSolar(solar)
            val back=Lunar.toSolar(lunar.day,lunar.month,lunar.year,lunar.leap)
            assertEquals("Solar $solar -> $lunar -> $back",solar,back)
            assertEquals("Lunar $lunar roundtrip",lunar,Lunar.fromSolar(back!!))
        }
    }

    @Test fun lunarYearlyEventAdvancesToNextTetAndHonorsInterval() {
        val tet=Event(1,"Tết Nguyên Đán",LocalDate.of(2026,2,17),repeat=RepeatUnit.YEARS,lunar=true)
        val zone=ZoneId.of("Asia/Ho_Chi_Minh")
        val clock=Clock.fixed(LocalDate.of(2026,2,18).atTime(10,0).atZone(zone).toInstant(),zone)
        assertEquals(LocalDate.of(2027,2,6),Countdown.occurrence(tet,clock).date)

        val everyTwo=tet.copy(interval=2)
        assertEquals(LocalDate.of(2028,1,26),Countdown.occurrence(everyTwo,clock).date)

        // Day 30 falls back to day 29 in a 29-day month (lunar 12/2025 has 29 days, 12/2024 has 29 or 30).
        val shortMonth=(1..12).first { Lunar.toSolar(30,it,2027)==null }
        val longMonth=(1..12).first { Lunar.toSolar(30,it,2026)!=null && Lunar.toSolar(30,it,2027)==null }
        val anchor30=Lunar.toSolar(30,longMonth,2026)!!
        val e30=Event(2,"Cuối tháng âm",anchor30,repeat=RepeatUnit.YEARS,lunar=true)
        val afterAnchor=Clock.fixed(anchor30.plusDays(1).atTime(9,0).atZone(zone).toInstant(),zone)
        val expected29=Lunar.toSolar(29,longMonth,2027)!!
        assertEquals(expected29,Countdown.occurrence(e30,afterAnchor).date)
        assertTrue(shortMonth in 1..12)
    }

    @Test fun codecAndSharePreserveLunarAndOldJsonDefaultsFalse() {
        val original=Event(5,"Giỗ Tổ",LocalDate.of(2026,4,26),repeat=RepeatUnit.YEARS,lunar=true)
        val encoded=EventCodec.encode(original)
        assertTrue(encoded.getBoolean("lunar"))
        assertEquals(original,EventCodec.decode(encoded))

        val payload=EventShare.payload(original)
        val decodedShare=EventShare.decodePayload(payload)
        assertTrue(decodedShare.lunar)

        val legacy=JSONObject(encoded.toString()).apply { remove("lunar") }
        assertFalse(EventCodec.decode(legacy).lunar)
    }
}

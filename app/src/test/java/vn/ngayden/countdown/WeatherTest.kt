package vn.ngayden.countdown

import android.content.Context
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class WeatherTest {
    private val context get()=RuntimeEnvironment.getApplication() as Context
    private val zone=ZoneId.of("Asia/Bangkok")
    private val day=LocalDate.of(2026,12,22)
    /** Starts 22/12 16:00; it rains from 20:00 to 22:00. */
    private val raw="""{"timezone":"Asia/Bangkok","hourly":{"time":["2026-12-22T16:00"],"weather_code":[${(0 until 48).joinToString(",") { if(it in 4..5) "61" else "3" }}]},
        "daily":{"time":["2026-12-22","2026-12-23","2026-12-24"],"weather_code":[61,51,0],"temperature_2m_max":[19.3,21.6,null],"temperature_2m_min":[10.9,15,9],
        "precipitation_probability_max":[70,15,null],"sunrise":["2026-12-22T06:29","2026-12-23T06:29","2026-12-24T06:30"],"sunset":["2026-12-22T17:20","2026-12-23T17:21","2026-12-24T17:21"]}}"""
    private fun at(date:LocalDate,hour:Int,minute:Int=0)=date.atTime(hour,minute).atZone(zone).toInstant()
    private fun turnOn(fetched:Instant,theme:Boolean=true) {
        Weather.save(context,Weather.Config(on=true,theme=theme))
        context.getSharedPreferences("weather",Context.MODE_PRIVATE).edit().putString("forecast",raw).putLong("fetched",fetched.toEpochMilli()).commit()
        Weather.load(context)
    }
    @Before fun vietnamese() { EventStore(context).setLanguage("vi");Lang.load(context) }
    @After fun off() { Weather.save(context,Weather.Config()) }

    @Test fun offByDefaultAndSilent() {
        Weather.load(context)
        assertFalse(Weather.config.on)
        assertNull(Weather.theme());assertNull(Weather.chip(LocalDate.now()));assertNull(Weather.summary());assertNull(Weather.line())
        assertFalse(Weather.fetch(context))
    }
    @Test fun readsTheForecastAndSpeaksPlainly() {
        turnOn(at(day,16))
        assertEquals("Hôm nay ở Hà Nội: mưa nhẹ 11–19°, 70% mưa",Weather.summary(at(day,17)))
        val drizzle=Weather.chip(day.plusDays(1),day)!!
        assertEquals("a 15% drizzle is a cloudy day",Weather.Sky.CLOUD,drizzle.sky)
        assertEquals(22,drizzle.max)
        assertEquals("missing numbers do not break the rest",0,Weather.chip(day.plusDays(2),day)!!.rain)
        assertNull("out of range",Weather.chip(day.plusDays(3),day))
        assertNull("known, but more than a week ahead",Weather.chip(day.plusDays(2),day.minusDays(5)))
        assertTrue(Weather.summary(at(day.plusDays(1),18))!!,Weather.summary(at(day.plusDays(1),18))!!.contains("cập nhật"))
    }
    @Test fun themeFollowsRainSunAndEveningAlsoOffline() {
        turnOn(at(day,16))
        assertEquals(AppTheme.LIGHT,Weather.theme(at(day,17)))
        assertEquals(AppTheme.DAWN,Weather.theme(at(day,18)))
        assertEquals(AppTheme.RAIN,Weather.theme(at(day,20,30)))
        assertEquals(at(day,17,20).toEpochMilli(),Weather.nextChange(at(day,17)))
        assertEquals(at(day,20).toEpochMilli(),Weather.nextChange(at(day,18)))
        assertEquals("offline for two days: still follows the sun",AppTheme.LIGHT,Weather.theme(at(day.plusDays(2),17)))
        assertEquals(AppTheme.DAWN,Weather.theme(at(day.plusDays(2),18)))
        assertNull("past the stored days",Weather.theme(at(day.plusDays(3),17)))
        turnOn(at(day,16),theme=false)
        assertNull(Weather.theme(at(day,20,30)))
    }
    @Test fun aNewPlaceDropsTheOldForecast() {
        turnOn(at(day,16))
        Weather.save(context,Weather.config.copy(city="Đà Nẵng",lat=16.1,lon=108.2))
        assertNull(Weather.forecast)
        assertEquals(16.1,Weather.config.lat,0.0)
    }
    @Test fun morningSummaryOnlyWhenDatesShareADayOrWeatherIsOn() {
        val a=Event(1,"Sinh nhật mẹ",day.plusDays(2),notify=true);val b=Event(2,"Lương về",day.plusDays(2),notify=true)
        val timed=Event(3,"Họp",day.plusDays(1),time=LocalTime.of(9,0),notify=true)
        val seven=LocalTime.of(7,0);val now=at(day,8)
        assertNull(ReminderPlanner.nextSummary(listOf(a,timed),now,seven,false,zone))
        assertEquals(at(day.plusDays(2),7),ReminderPlanner.nextSummary(listOf(a,b,timed),now,seven,false,zone))
        assertEquals(at(day.plusDays(1),7),ReminderPlanner.nextSummary(emptyList(),now,seven,true,zone))
        assertEquals(listOf(a,b),ReminderPlanner.arriving(listOf(a,b,timed),day.plusDays(2),zone))
    }
    @Test fun summaryNamesTheDatesOfToday() {
        val now=Instant.now();val today=now.atZone(ZoneId.systemDefault()).toLocalDate()
        val a=Event(1,"Sinh nhật mẹ",today,notify=true);val b=Event(2,"Lương về",today,notify=true)
        assertNull(ReminderScheduler.summary(context,listOf(a),now))
        assertEquals("Hôm nay có 2 mốc" to "Sinh nhật mẹ, Lương về",ReminderScheduler.summary(context,listOf(a,b),now))
        // An event with an hour rings by itself, but a card that is there anyway names it too, with or without a reminder.
        val timed=Event(3,"Họp",today,time=LocalTime.of(20,0))
        assertNull(ReminderScheduler.summary(context,listOf(a,timed),now))
        assertEquals("Hôm nay có 3 mốc" to "Sinh nhật mẹ, Lương về, Họp 20:00",ReminderScheduler.summary(context,listOf(timed,a,b),now))
        val morning=at(day,8);val sameDay=timed.copy(date=day,startDate=day)
        turnOn(morning)
        assertEquals("Thời tiết sáng nay",ReminderScheduler.summary(context,listOf(sameDay),morning)!!.first)
        assertTrue(ReminderScheduler.summary(context,listOf(sameDay),morning)!!.second.endsWith(" · Họp 20:00"))
        assertTrue(ReminderScheduler.summary(context,emptyList(),morning)!!.second.endsWith("Không có mốc nào hôm nay."))
        EventStore(context).setMorningSummary(false)
        assertFalse(ReminderScheduler.summary(context,listOf(sameDay),morning)!!.second.contains("mốc"))
        Weather.save(context,Weather.config.copy(on=false))
        assertNull(ReminderScheduler.summary(context,listOf(a,b),now))
    }
}

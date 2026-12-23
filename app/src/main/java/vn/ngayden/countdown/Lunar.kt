package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import vn.ngayden.core.LunarCalendar
import java.time.LocalDate

typealias LunarDate = vn.ngayden.core.LunarDate

/**
 * Android bridge to [LunarCalendar] keeping `java.time.LocalDate` signatures and UI labels.
 */
object Lunar {
    fun canChi(year:Int):String = LunarCalendar.canChi(year)

    fun shortLabel(date:LocalDate):String {
        val l=fromSolar(date)
        return if(Lang.english) {
            val leap=if(l.leap) " (leap)" else ""
            "lunar ${l.day}/${l.month}$leap"
        } else {
            val leap=if(l.leap) " nhuận" else ""
            "${l.day}/${l.month}$leap ${canChi(l.year)}"
        }
    }

    fun fromSolar(date:LocalDate):LunarDate = LunarCalendar.fromSolar(date.toKotlinLocalDate())

    fun toSolar(day:Int,month:Int,year:Int,leap:Boolean=false):LocalDate? =
        LunarCalendar.toSolar(day,month,year,leap)?.toJavaLocalDate()

    /** Resolves a regular (non-leap) lunar date, falling back from day 30 to day 29 for 29-day months. */
    fun toSolarRegular(day:Int,month:Int,year:Int):LocalDate? =
        LunarCalendar.toSolarRegular(day,month,year)?.toJavaLocalDate()
}

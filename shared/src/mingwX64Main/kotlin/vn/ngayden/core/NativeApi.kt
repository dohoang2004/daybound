@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class, ExperimentalTime::class)

package vn.ngayden.core

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.set
import kotlinx.cinterop.toKStringFromUtf8
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.CName
import kotlin.time.ExperimentalTime

private const val API_VERSION = 1
private const val LEAP_MONTH_OFFSET = 100_000_000

@CName("db_version")
fun dbVersion(): Int = API_VERSION

@CName("db_solar_to_lunar")
fun dbSolarToLunar(y: Int, m: Int, d: Int): Int {
    val date = runCatching { LocalDate(y, m, d) }.getOrNull() ?: return -1
    val lunar = LunarCalendar.fromSolar(date)
    val packed = lunar.year * 10000 + lunar.month * 100 + lunar.day
    return if (lunar.leap) packed + LEAP_MONTH_OFFSET else packed
}

@CName("db_days_between")
fun dbDaysBetween(y1: Int, m1: Int, d1: Int, y2: Int, m2: Int, d2: Int): Int {
    val first = runCatching { LocalDate(y1, m1, d1) }.getOrNull() ?: return Int.MIN_VALUE
    val second = runCatching { LocalDate(y2, m2, d2) }.getOrNull() ?: return Int.MIN_VALUE
    return runCatching {
        CountdownCore.daysUntil(second, first.atStartOfDayIn(TimeZone.UTC), TimeZone.UTC).toInt()
    }.getOrDefault(Int.MIN_VALUE)
}

@CName("db_quick_add")
fun dbQuickAdd(
    textUtf8: CPointer<ByteVar>?,
    todayY: Int,
    todayM: Int,
    todayD: Int,
    out: CPointer<ByteVar>?,
    outLen: Int,
): Int {
    if (textUtf8 == null || out == null || outLen <= 0) return -1
    val today = runCatching { LocalDate(todayY, todayM, todayD) }.getOrNull() ?: return -1
    val text = runCatching { textUtf8.toKStringFromUtf8() }.getOrNull() ?: return -1
    val result = QuickAdd.parse(text, today) ?: return -1
    val timeStr = result.time?.let {
        "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}"
    }.orEmpty()
    return writeUtf8("${result.title}|${result.date}|$timeStr", out, outLen)
}

@CName("db_vn_holidays")
fun dbVnHolidays(year: Int, out: CPointer<ByteVar>?, outLen: Int): Int {
    if (out == null || outLen <= 0 || year !in 1900..2100) return -1
    val dates = runCatching { Holidays.offDays(year) }.getOrNull() ?: return -1
    val formatted = dates.sorted().joinToString(";") { it.toString() }
    return writeUtf8(formatted, out, outLen)
}

private fun writeUtf8(text: String, out: CPointer<ByteVar>?, outLen: Int): Int {
    if (out == null || outLen <= 0) return -1
    val bytes = text.encodeToByteArray()
    if (bytes.size + 1 > outLen) return -1
    for (i in bytes.indices) {
        out[i] = bytes[i]
    }
    out[bytes.size] = 0
    return bytes.size
}

package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

enum class QuickPickGroup { OFFICIAL, OTHER, TEMPLATE }

data class QuickPickSpec(
    val key: String,
    val month: Int,
    val day: Int,
    val lunar: Boolean,
    val group: QuickPickGroup
)

object QuickPicks {
    val specs: List<QuickPickSpec> = listOf(
        // Official public holidays (Labour Code Art. 112)
        QuickPickSpec("tet_duong", 1, 1, false, QuickPickGroup.OFFICIAL),
        QuickPickSpec("tet_am", 1, 1, true, QuickPickGroup.OFFICIAL),
        QuickPickSpec("gio_to", 3, 10, true, QuickPickGroup.OFFICIAL),
        QuickPickSpec("giai_phong", 4, 30, false, QuickPickGroup.OFFICIAL),
        QuickPickSpec("lao_dong", 5, 1, false, QuickPickGroup.OFFICIAL),
        QuickPickSpec("quoc_khanh", 9, 2, false, QuickPickGroup.OFFICIAL),
        // Nghị quyết 28/2026/QH16: người lao động được nghỉ hưởng nguyên lương từ 2026.
        QuickPickSpec("van_hoa", 11, 24, false, QuickPickGroup.OFFICIAL),

        // Other cultural / commemorative dates
        QuickPickSpec("ram_thang_gieng", 1, 15, true, QuickPickGroup.OTHER),
        QuickPickSpec("valentine", 2, 14, false, QuickPickGroup.OTHER),
        QuickPickSpec("quoc_te_phu_nu", 3, 8, false, QuickPickGroup.OTHER),
        QuickPickSpec("thieu_nhi", 6, 1, false, QuickPickGroup.OTHER),
        QuickPickSpec("vu_lan", 7, 15, true, QuickPickGroup.OTHER),
        QuickPickSpec("trung_thu", 8, 15, true, QuickPickGroup.OTHER),
        QuickPickSpec("phu_nu_vn", 10, 20, false, QuickPickGroup.OTHER),
        QuickPickSpec("nha_giao", 11, 20, false, QuickPickGroup.OTHER),
        QuickPickSpec("giang_sinh", 12, 25, false, QuickPickGroup.OTHER),
        QuickPickSpec("ong_tao", 12, 23, true, QuickPickGroup.OTHER),

        // Templates (no fixed date)
        QuickPickSpec("birthday", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("lunar_birthday", 0, 0, true, QuickPickGroup.TEMPLATE),
        QuickPickSpec("anniversary", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("exam", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("deadline", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("payday", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("trip", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("expiry", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("bedtime", 0, 0, false, QuickPickGroup.TEMPLATE),
        QuickPickSpec("medicine", 0, 0, false, QuickPickGroup.TEMPLATE)
    )

    fun specByKey(key: String): QuickPickSpec? = specs.find { it.key == key }

    fun nextDate(spec: QuickPickSpec, today: LocalDate): LocalDate =
        nextDate(spec.key, spec.month, spec.day, spec.lunar, spec.group == QuickPickGroup.TEMPLATE, today)

    fun nextDate(
        key: String,
        month: Int,
        day: Int,
        lunar: Boolean,
        isTemplate: Boolean,
        today: LocalDate
    ): LocalDate {
        if (isTemplate || month <= 0 || day <= 0) {
            return if (key == "anniversary") today.minus(1, DateTimeUnit.YEAR) else today.plus(14, DateTimeUnit.DAY)
        }
        if (!lunar) {
            val thisYear = LocalDate(today.year, month, day)
            return if (thisYear < today) LocalDate(today.year + 1, month, day) else thisYear
        }
        var lunarYear = LunarCalendar.fromSolar(today).year - 1
        repeat(4) {
            val candidate = LunarCalendar.toSolarRegular(day, month, lunarYear)
            if (candidate != null && candidate >= today) return candidate
            lunarYear++
        }
        return today.plus(14, DateTimeUnit.DAY)
    }
}

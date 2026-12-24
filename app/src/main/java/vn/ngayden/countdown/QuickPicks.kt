package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import vn.ngayden.core.QuickPickGroup
import vn.ngayden.core.QuickPicks as CoreQuickPicks
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

data class QuickPick(
    val key:String,
    val vi:String,
    val icon:String,
    val month:Int,
    val day:Int,
    val lunar:Boolean,
    val repeat:RepeatUnit,
    val group:Group
) {
    enum class Group { OFFICIAL, OTHER, TEMPLATE }
    val label:String get()=tr(vi)
}

object QuickPicks {
    private val uiMeta:Map<String,Triple<String,String,RepeatUnit>> = mapOf(
        "tet_duong" to Triple("Tết Dương lịch","🎉",RepeatUnit.YEARS),
        "tet_am" to Triple("Tết Nguyên Đán","🧧",RepeatUnit.YEARS),
        "gio_to" to Triple("Giỗ Tổ Hùng Vương","🏮",RepeatUnit.YEARS),
        "giai_phong" to Triple("Ngày Giải phóng miền Nam","⭐",RepeatUnit.YEARS),
        "lao_dong" to Triple("Quốc tế Lao động","🎉",RepeatUnit.YEARS),
        "quoc_khanh" to Triple("Quốc khánh","⭐",RepeatUnit.YEARS),
        "van_hoa" to Triple("Ngày Văn hóa Việt Nam","🎭",RepeatUnit.YEARS),
        "ram_thang_gieng" to Triple("Rằm tháng Giêng","🌙",RepeatUnit.YEARS),
        "valentine" to Triple("Valentine","❤️",RepeatUnit.YEARS),
        "quoc_te_phu_nu" to Triple("Quốc tế Phụ nữ","🌸",RepeatUnit.YEARS),
        "thieu_nhi" to Triple("Quốc tế Thiếu nhi","🎁",RepeatUnit.YEARS),
        "vu_lan" to Triple("Vu Lan","🕯️",RepeatUnit.YEARS),
        "trung_thu" to Triple("Trung thu","🏮",RepeatUnit.YEARS),
        "phu_nu_vn" to Triple("Phụ nữ Việt Nam","🌸",RepeatUnit.YEARS),
        "nha_giao" to Triple("Nhà giáo Việt Nam","📚",RepeatUnit.YEARS),
        "giang_sinh" to Triple("Giáng sinh","🎄",RepeatUnit.YEARS),
        "ong_tao" to Triple("Ông Công Ông Táo","🧧",RepeatUnit.YEARS),
        "birthday" to Triple("Sinh nhật","🎂",RepeatUnit.YEARS),
        "lunar_birthday" to Triple("Sinh nhật âm lịch","🎂",RepeatUnit.YEARS),
        "anniversary" to Triple("Ngày kỷ niệm","❤️",RepeatUnit.NONE),
        "exam" to Triple("Kỳ thi","📝",RepeatUnit.NONE),
        "deadline" to Triple("Hạn nộp bài","📚",RepeatUnit.NONE),
        "payday" to Triple("Ngày lương về","💰",RepeatUnit.MONTHS),
        "trip" to Triple("Chuyến đi","✈️",RepeatUnit.NONE),
        "expiry" to Triple("Hết hạn giấy tờ","📅",RepeatUnit.NONE),
        "bedtime" to Triple("Đi ngủ","🌙",RepeatUnit.DAYS),
        "medicine" to Triple("Uống thuốc","💊",RepeatUnit.DAYS)
    )

    val all:List<QuickPick> = CoreQuickPicks.specs.map { spec ->
        val (vi,icon,repeat)=uiMeta.getValue(spec.key)
        val group=when(spec.group) {
            QuickPickGroup.OFFICIAL -> QuickPick.Group.OFFICIAL
            QuickPickGroup.OTHER -> QuickPick.Group.OTHER
            QuickPickGroup.TEMPLATE -> QuickPick.Group.TEMPLATE
        }
        QuickPick(spec.key,vi,icon,spec.month,spec.day,spec.lunar,repeat,group)
    }

    val featuredTemplates:List<QuickPick> by lazy {
        val keys=listOf("birthday","exam","anniversary","trip")
        keys.mapNotNull { k -> all.find { it.key==k } }
    }

    /** First day of the graduation exam, as planned by the ministry: 11–12/6/2027 in Quyết định 2308/QĐ-BGDĐT (6/8/2026). Add next year's here; without one the learner picks the day. */
    private val GRADUATION=listOf(LocalDate.of(2027,6,11))
    fun graduation(today:LocalDate=LocalDate.now()):LocalDate?=GRADUATION.firstOrNull { !it.isBefore(today) }

    fun byGroup(group:QuickPick.Group):List<QuickPick> = all.filter { it.group==group }

    fun nextDate(pick:QuickPick,today:LocalDate=LocalDate.now()):LocalDate =
        CoreQuickPicks.nextDate(
            key=pick.key,
            month=pick.month,
            day=pick.day,
            lunar=pick.lunar,
            isTemplate=pick.group==QuickPick.Group.TEMPLATE,
            today=today.toKotlinLocalDate()
        ).toJavaLocalDate()

    fun applyTo(draft:Event,pick:QuickPick,today:LocalDate=LocalDate.now()):Event {
        val date=nextDate(pick,today)
        val pattern=if(draft.pattern==0) WidgetRenderer.themeFor(pick.icon) ?: 0 else draft.pattern
        var updated=draft.copy(
            title=pick.label,
            date=date,
            repeat=pick.repeat,
            interval=1,
            lunar=pick.lunar,
            icon=pick.icon,
            pattern=pattern
        )
        when(pick.key) {
            "anniversary" -> updated=updated.copy(after=AfterPolicy.COUNT_UP,milestones=true)
            "expiry" -> updated=updated.copy(reminders=listOf(7L*86400L,30L*86400L),notify=true)
            "bedtime","medicine" -> updated=updated.copy(date=today,time=dailyTime(pick.key),reminders=listOf(0L),notify=true)
        }
        return updated
    }

    private fun dailyTime(key:String)=if(key=="bedtime") java.time.LocalTime.of(22,30) else java.time.LocalTime.of(8,0)

    fun subtitle(pick:QuickPick,today:LocalDate=LocalDate.now()):String {
        if(pick.group==QuickPick.Group.TEMPLATE) {
            return when(pick.key) {
                "birthday" -> tr("Hàng năm")
                "lunar_birthday" -> "${tr("Hàng năm")} · ${tr("âm lịch")}"
                "anniversary" -> tr("Đếm lên · mốc tròn")
                "payday" -> tr("Hàng tháng")
                "trip" -> tr("Gợi ý thêm địa điểm")
                "expiry" -> tr("Nhắc trước 30 ngày và 7 ngày")
                "bedtime","medicine" -> tr("Hằng ngày · %s",dailyTime(pick.key))
                else -> ""
            }
        }
        val date=nextDate(pick,today)
        val days=ChronoUnit.DAYS.between(today,date)
        val dateStr=date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy",Locale.ROOT))
        val remaining=if(days==0L) tr("Hôm nay") else tr("còn %s ngày",days)
        val lunarTag=if(pick.lunar) " · ${tr("âm lịch")}" else ""
        return "$dateStr · $remaining$lunarTag"
    }
}

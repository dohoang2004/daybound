package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import vn.ngayden.core.Milestones as CoreMilestones
import java.time.LocalDate

data class Milestone(val date:LocalDate,val days:Long?=null,val years:Int?=null) {
    fun message(title:String):String = when {
        days!=null -> tr("Đã %s ngày · %s",days,title)
        years!=null -> tr("Kỷ niệm %s năm · %s",years,title)
        else -> title
    }
}

object Milestones {
    /** Returns the earliest count-up milestone on or after [today] for an event starting on [start]. */
    fun next(start:LocalDate,today:LocalDate,firstDay:Boolean=false):Milestone {
        val m=CoreMilestones.next(start.toKotlinLocalDate(),today.toKotlinLocalDate(),firstDay)
        return Milestone(m.date.toJavaLocalDate(),days=m.days,years=m.years)
    }
}

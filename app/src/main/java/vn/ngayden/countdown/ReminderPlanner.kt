package vn.ngayden.countdown

import java.time.*

data class PlannedNotice(val event:Event,val target:Instant,val at:Instant,val offset:Long) {
    val key:String get()="${event.id}:${target.toEpochMilli()}:$offset"
}
object ReminderPlanner {
    fun next(event:Event,offset:Long,after:Instant,zone:ZoneId=ZoneId.systemDefault()):PlannedNotice? {
        if(!event.notify || event.archived) return null
        val eventZone=if(event.zoneId.isBlank()) zone else runCatching { ZoneId.of(event.zoneId) }.getOrDefault(zone)
        var probe=after.plusSeconds(offset)
        repeat(4) {
            val occ=Countdown.occurrence(event,Clock.fixed(probe,eventZone))
            val target=if(event.time==null) occ.date.atTime(9,0).atZone(eventZone).toInstant() else occ.instant
            val at=target.minusSeconds(offset)
            if(at>after) return PlannedNotice(event,target,at,offset)
            if(event.repeat==RepeatUnit.NONE && event.extraDates.none { it>occ.date }) return null
            probe=if(event.time==null) occ.date.plusDays(1).atStartOfDay(eventZone).toInstant() else target.plusMillis(1)
        }
        return null
    }
    fun nextAll(events:List<Event>,after:Instant,zone:ZoneId=ZoneId.systemDefault()):List<PlannedNotice> = events.flatMap { e ->
        (e.reminders+0L).distinct().mapNotNull { next(e,it,after,zone) }
    }.sortedBy { it.at }
}

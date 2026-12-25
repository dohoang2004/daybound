package vn.ngayden.countdown

import java.time.*

enum class NoticeKind { REMINDER, MILESTONE, LIVE_START, LIVE_END, TASK }
data class LiveWindow(val start:Instant,val end:Instant)
data class PlannedNotice(val event:Event,val target:Instant,val at:Instant,val offset:Long,val text:String?=null,val kind:NoticeKind=NoticeKind.REMINDER,val task:StudyPlan.Task?=null,val snoozed:Boolean=false) {
    /** One delivery. A card asked for again is another delivery of the same card. */
    val key:String get()=if(snoozed) "$card:z${at.toEpochMilli()}" else card
    val card:String get()=when(kind) {
        NoticeKind.LIVE_START -> "${event.id}:live_start:${target.toEpochMilli()}"
        NoticeKind.LIVE_END -> "${event.id}:live_end:${target.toEpochMilli()}"
        NoticeKind.TASK -> "${event.id}:task:${target.toEpochMilli()}:${text.hashCode()}"
        else -> if(text!=null) "${event.id}:m:${target.toEpochMilli()}" else "${event.id}:${target.toEpochMilli()}:$offset"
    }
}
object ReminderPlanner {
    val DAY_ALERT:LocalTime=LocalTime.of(9,0)
    /** The [PlannedNotice.offset] of the morning of the last of several days (BL-38). */
    const val LAST_DAY=-1L
    fun alertTime(event:Event):LocalTime=event.remindAt ?: DAY_ALERT
    /** Everything that falls on [date], in the order of the day. */
    fun onDay(events:List<Event>,date:java.time.LocalDate,zone:ZoneId=ZoneId.systemDefault()):List<Event> {
        val start=Clock.fixed(date.atStartOfDay(zone).toInstant(),zone)
        return events.filter { !it.archived && Countdown.occurrence(it,start).date==date }.sortedBy { it.time ?: java.time.LocalTime.MIN }
    }
    /** Q-104: all-day events arriving on [date]. Two or more share the morning summary instead of ringing one by one. */
    fun arriving(events:List<Event>,date:java.time.LocalDate,zone:ZoneId=ZoneId.systemDefault()):List<Event> = onDay(events,date,zone).filter { it.notify && it.time==null }
    /** Open tasks due on [date], or earlier and still open. */
    fun due(events:List<Event>,date:java.time.LocalDate):List<Event> = ahead(events,date).filter { it.date<=date }.sortedBy { it.time ?: java.time.LocalTime.MAX }
    private fun ahead(events:List<Event>,date:java.time.LocalDate)=events.filter { !it.archived && it.checklist.isNotEmpty() && Countdown.occurrence(it).date>=date }.flatMap { StudyPlan.open(it,date,timed=true) }
    /** The next morning with something to say: every day with [weather], otherwise only a day that several events share or a task is due. */
    fun nextSummary(events:List<Event>,after:Instant,time:java.time.LocalTime,weather:Boolean,zone:ZoneId=ZoneId.systemDefault()):Instant? {
        val today=after.atZone(zone).toLocalDate()
        fun at(date:java.time.LocalDate)=date.atTime(time).atZone(zone).toInstant()
        val first=if(at(today)>after) today else today.plusDays(1)
        if(weather) return at(first)
        val probe=Clock.fixed(first.atStartOfDay(zone).toInstant(),zone)
        return events.filter { it.notify && !it.archived && it.time==null }.map { Countdown.occurrence(it,probe).date }.filter { it>=first }
            .groupingBy { it }.eachCount().filterValues { it>1 }.keys.plus(ahead(events,first).filter { it.showDate }.map { it.date }) // late ones come along, they don't wake the phone every morning
            .minOrNull()?.let(::at)
    }
    private const val DAY_SECONDS=86400L
    fun next(event:Event,offset:Long,after:Instant,zone:ZoneId=ZoneId.systemDefault()):PlannedNotice? {
        if(!event.notify || event.archived) return null
        val eventZone=if(event.zoneId.isBlank()) zone else runCatching { ZoneId.of(event.zoneId) }.getOrDefault(zone)
        var probe=after.plusSeconds(offset)
        repeat(4) {
            val occ=Countdown.occurrence(event.copy(lasts=0),Clock.fixed(probe,eventZone))
            val target=if(event.time==null) occ.date.atTime(alertTime(event)).atZone(eventZone).toInstant() else occ.instant
            val at=target.minusSeconds(offset)
            if(at>after) return PlannedNotice(event,target,at,offset)
            if(event.repeat==RepeatUnit.NONE && event.extraDates.none { it>occ.date }) return null
            probe=if(event.time==null) occ.date.plusDays(1).atStartOfDay(eventZone).toInstant() else target.plusMillis(1)
        }
        return null
    }
    private fun nextLast(event:Event,after:Instant,zone:ZoneId):PlannedNotice? {
        if(!event.notify || event.archived || event.lasts<=0) return null
        val eventZone=if(event.zoneId.isBlank()) zone else runCatching { ZoneId.of(event.zoneId) }.getOrDefault(zone)
        var probe=after
        repeat(2) {
            val last=Countdown.last(event,Clock.fixed(probe,eventZone))
            val at=last.atTime(alertTime(event)).atZone(eventZone).toInstant()
            if(at>after) return PlannedNotice(event,at,at,LAST_DAY)
            probe=last.plusDays(1).atStartOfDay(eventZone).toInstant()
        }
        return null
    }
    fun nextMilestone(event:Event,after:Instant,zone:ZoneId=ZoneId.systemDefault()):PlannedNotice? {
        if(!event.milestones || event.archived) return null
        val eventZone=if(event.zoneId.isBlank()) zone else runCatching { ZoneId.of(event.zoneId) }.getOrDefault(zone)
        val today=after.atZone(eventZone).toLocalDate()
        val firstDay=event.after==AfterPolicy.FIRST_DAY
        if(event.after!=AfterPolicy.COUNT_UP && !firstDay && !event.date.isBefore(today)) return null
        var milestone=Milestones.next(event.date,today,firstDay)
        var target=milestone.date.atTime(alertTime(event)).atZone(eventZone).toInstant()
        if(!target.isAfter(after)) {
            milestone=Milestones.next(event.date,milestone.date.plusDays(1),firstDay)
            target=milestone.date.atTime(alertTime(event)).atZone(eventZone).toInstant()
        }
        return PlannedNotice(event,target,target,0L,milestone.message(event.title),NoticeKind.MILESTONE)
    }
    fun liveWindow(event:Event,after:Instant,zone:ZoneId=ZoneId.systemDefault()):LiveWindow? {
        if(!event.liveLastDay || event.archived) return null
        val eventZone=if(event.zoneId.isBlank()) zone else runCatching { ZoneId.of(event.zoneId) }.getOrDefault(zone)
        var probe=after
        repeat(4) {
            val occ=Countdown.occurrence(event.copy(lasts=0),Clock.fixed(probe,eventZone))
            val end=if(event.time==null) occ.date.atStartOfDay(eventZone).toInstant() else occ.instant
            val start=end.minusSeconds(DAY_SECONDS)
            if(end.isAfter(after)) return LiveWindow(start,end)
            if(event.repeat==RepeatUnit.NONE && event.extraDates.none { it>occ.date }) return null
            probe=if(event.time==null) occ.date.plusDays(1).atStartOfDay(eventZone).toInstant() else end.plusMillis(1)
        }
        return null
    }
    fun nextLiveNotices(event:Event,after:Instant,zone:ZoneId=ZoneId.systemDefault()):List<PlannedNotice> {
        val win=liveWindow(event,after,zone) ?: return emptyList()
        val out=mutableListOf<PlannedNotice>()
        if(win.start.isAfter(after)) out.add(PlannedNotice(event,win.end,win.start,DAY_SECONDS,kind=NoticeKind.LIVE_START))
        if(win.end.isAfter(after)) out.add(PlannedNotice(event,win.end,win.end,0L,kind=NoticeKind.LIVE_END))
        return out
    }
    /** Q-199: a task with a time rings at that time. Typing the time is the wish to be told, so the switch of its event has no say. */
    fun tasks(events:List<Event>,after:Instant,zone:ZoneId=ZoneId.systemDefault()):List<PlannedNotice> = events.filterNot { it.archived }.flatMap { event ->
        event.checklist.filterNot { it.done }.map { StudyPlan.Task(event,it,StudyPlan.due(it,Countdown.last(event)) ?: LocalDate.MIN) }
    }.mapNotNull { task ->
        val at=task.time?.let { task.day.atTime(it).atZone(zone).toInstant() }
        if(at==null || !at.isAfter(after)) null else PlannedNotice(task.event,at,at,0L,task.name,NoticeKind.TASK,task)
    }
    /** The card [card] as it would be now, to ring at [at]; null when its event is gone, or its task done or moved (BL-28). */
    fun again(events:List<Event>,card:String,at:Instant,zone:ZoneId=ZoneId.systemDefault()):PlannedNotice? {
        val parts=card.split(':');val event=events.find { it.id==parts[0].toLongOrNull() && !it.archived } ?: return null
        val found=when {
            parts.getOrNull(1)=="task" -> tasks(events,Instant.EPOCH,zone).find { it.card==card }
            parts.getOrNull(1)=="m" -> parts.getOrNull(2)?.toLongOrNull()?.let { nextMilestone(event,Instant.ofEpochMilli(it-1),zone) }?.takeIf { it.card==card }
            else -> { val target=parts.getOrNull(1)?.toLongOrNull();val offset=parts.getOrNull(2)?.toLongOrNull();if(target==null || offset==null || !event.notify) null else PlannedNotice(event,Instant.ofEpochMilli(target),at,offset) }
        }
        return found?.copy(at=at,snoozed=true)
    }
    fun nextAll(events:List<Event>,after:Instant,zone:ZoneId=ZoneId.systemDefault()):List<PlannedNotice> = events.flatMap { e ->
        (e.reminders+0L).distinct().mapNotNull { next(e,it,after,zone) } + listOfNotNull(nextLast(e,after,zone),nextMilestone(e,after,zone)) + nextLiveNotices(e,after,zone)
    }.plus(tasks(events,after,zone)).sortedBy { it.at }
}

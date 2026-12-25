package vn.ngayden.countdown

import android.content.ContentResolver
import android.content.ContentUris
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** Provider identity is kept during selection; imported events remain independent local events. */
object CalendarImport {
    private const val LEGACY_TITLE_LENGTH=80
    data class Source(val id:Long,val title:String,val account:String) {
        val label:String get()=if(account.isBlank()) title else "$title · $account"
    }
    data class Candidate(val eventId:Long,val calendarId:Long,val begin:Long,val event:Event) {
        val key:String get()=contentKey(event)
    }
    fun sources(resolver:ContentResolver):List<Source> {
        val result=mutableListOf<Source>()
        resolver.query(CalendarContract.Calendars.CONTENT_URI,arrayOf(CalendarContract.Calendars._ID,CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,CalendarContract.Calendars.ACCOUNT_NAME),
            "${CalendarContract.Calendars.VISIBLE}=1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=?",arrayOf(CalendarContract.Calendars.CAL_ACCESS_READ.toString()),"${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC")?.use { cursor ->
            while(cursor.moveToNext()) result.add(Source(cursor.getLong(0),cursor.getString(1)?.ifBlank { tr("Lịch") } ?: tr("Lịch"),cursor.getString(2) ?: ""))
        }
        return result.distinctBy { it.id }
    }
    fun read(resolver:ContentResolver,start:LocalDate,end:LocalDate,calendars:Set<Long>,existing:List<Event>,zone:ZoneId=ZoneId.systemDefault()):List<Candidate> {
        if(calendars.isEmpty() || end<start) return emptyList()
        val from=minOf(start.atStartOfDay(zone).toInstant(), start.atStartOfDay(ZoneOffset.UTC).toInstant()).toEpochMilli()
        val endExclusive=end.plusDays(1)
        val through=maxOf(endExclusive.atStartOfDay(zone).toInstant(), endExclusive.atStartOfDay(ZoneOffset.UTC).toInstant()).toEpochMilli()
        val uri=CalendarContract.Instances.CONTENT_URI.buildUpon().apply { ContentUris.appendId(this,from);ContentUris.appendId(this,through) }.build()
        val result=mutableListOf<Candidate>()
        val ids=calendars.sorted()
        val selection="${CalendarContract.Instances.CALENDAR_ID} IN (${ids.joinToString(",") { "?" }})"
        resolver.query(uri,arrayOf(CalendarContract.Instances.EVENT_ID,CalendarContract.Instances.CALENDAR_ID,CalendarContract.Instances.BEGIN,CalendarContract.Instances.TITLE,CalendarContract.Instances.ALL_DAY,CalendarContract.Instances.DESCRIPTION,CalendarContract.Instances.END),selection,ids.map { it.toString() }.toTypedArray(),"${CalendarContract.Instances.BEGIN} ASC")?.use { cursor ->
            while(cursor.moveToNext() && result.size<10000) {
                val calendarId=cursor.getLong(1)
                if(calendarId !in calendars) continue
                val begin=cursor.getLong(2);val allDay=cursor.getInt(4)==1
                val z=Instant.ofEpochMilli(begin).atZone(if(allDay) ZoneOffset.UTC else zone)
                if(z.toLocalDate()<start || z.toLocalDate()>end) continue
                val event=Event(0,Event.normalizeTitle(cursor.getString(3).orEmpty()).ifBlank { tr("Sự kiện lịch") },z.toLocalDate(),
                    time=if(allDay) null else z.toLocalTime().withSecond(0).withNano(0),notes=cursor.getString(5) ?: "",lasts=vn.ngayden.core.CalendarSyncCore.lasts(begin,cursor.getLong(6),if(allDay) "UTC" else zone.id))
                result.add(Candidate(cursor.getLong(0),calendarId,begin,event))
            }
        }
        return unique(result,existing).take(500)
    }
    fun unique(candidates:List<Candidate>,existing:List<Event>):List<Candidate> {
        val saved=existing.flatMap { e -> (listOf(e.date)+e.extraDates).map { date -> contentKey(e.copy(date=date)) } }.toSet()
        val identities=mutableSetOf<Pair<Long,Long>>()
        val contents=mutableSetOf<String>()
        return candidates.filter { candidate ->
            val identity=candidate.eventId to candidate.begin
            val unseenIdentity=candidate.eventId<=0 || identities.add(identity)
            val event=candidate.event
            val previous=event.title.take(LEGACY_TITLE_LENGTH)
            val alreadyImported=candidate.key in saved ||
                (event.title.length>LEGACY_TITLE_LENGTH && contentKey(event.copy(title=previous)) in saved)
            unseenIdentity && !alreadyImported && contents.add(candidate.key)
        }.sortedWith(compareBy<Candidate> { it.event.date }.thenBy { it.event.time }.thenBy { it.event.title.lowercase(Locale.ROOT) })
    }
    fun contentKey(event:Event):String = Event.normalizeTitle(event.title).lowercase(Locale.ROOT).replace(Regex("\\s+")," ")+"|"+event.date+"|"+(event.time?.withSecond(0)?.withNano(0)?.toString() ?: "all-day")
}

package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

object NoteExport {
    const val KEEP_PACKAGE="com.google.android.keep"

    fun text(event:Event,today:LocalDate=LocalDate.now()):String {
        val zone=if(event.zoneId.isBlank()) ZoneId.systemDefault() else runCatching { ZoneId.of(event.zoneId) }.getOrDefault(ZoneId.systemDefault())
        val clock=Clock.fixed(today.atTime(9,0).atZone(zone).toInstant(),zone)
        val occ=Countdown.occurrence(event,clock)
        val rawDays=ChronoUnit.DAYS.between(today,occ.date)
        val counted=abs(Countdown.countedDays(event,clock))
        val days=DateTimeFormatter.ofPattern("dd/MM/yyyy",Locale.ROOT)
        val dateStr=if(event.lasts>0) Countdown.first(event,clock).format(days)+" – "+Countdown.last(event,clock).format(days) else occ.date.format(days)
        val timeStr=event.time?.let { ", "+it.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)) } ?: ""
        val countStr=when {
            rawDays==0L -> tr(if(Countdown.under(event,clock)!=null) "Ngày cuối" else "Hôm nay")
            rawDays>0L -> if(event.skipHolidays) tr("còn %s ngày làm việc",counted) else tr("còn %s ngày",counted)
            else -> if(event.skipHolidays) tr("đã %s ngày làm việc",counted) else tr("đã %s ngày",counted)
        }
        return buildString {
            append(event.title.trim())
            append('\n')
            append(dateStr).append(timeStr).append(" · ").append(countStr)
            if(event.location.isNotBlank()) {
                append('\n')
                append("📍 ").append(event.location.trim())
            }
            if(event.notes.isNotBlank()) {
                append("\n\n")
                append(event.notes.trim())
            }
            val items=Event.normalizeChecklist(event.checklist)
            if(items.isNotEmpty()) {
                append("\n\n")
                items.forEachIndexed { idx,item ->
                    if(idx>0) append('\n')
                    append(if(item.done) "☑ " else "☐ ").append(item.text)
                    if(item.note.isNotEmpty()) append(" – ").append(item.note)
                }
            }
        }
    }

    fun sendIntent(context:Context,event:Event,today:LocalDate=LocalDate.now()):Intent {
        val send=Intent(Intent.ACTION_SEND).apply {
            type="text/plain"
            putExtra(Intent.EXTRA_SUBJECT,event.title)
            putExtra(Intent.EXTRA_TEXT,text(event,today))
        }
        val chooser=Intent.createChooser(send,tr("Gửi ghi chú sang"))
        val keepIntent=Intent(send).setPackage(KEEP_PACKAGE)
        val hasKeep=runCatching { context.packageManager.resolveActivity(keepIntent,0)!=null }.getOrDefault(false)
        if(hasKeep) chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS,arrayOf(keepIntent))
        return chooser
    }

    fun share(context:Context,event:Event,today:LocalDate=LocalDate.now()) {
        context.startActivity(sendIntent(context,event,today))
    }
}

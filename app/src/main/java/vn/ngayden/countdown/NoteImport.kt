package vn.ngayden.countdown

import android.app.Activity
import android.app.Dialog
import android.content.ClipboardManager
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toKotlinLocalDate
import vn.ngayden.core.Note
import vn.ngayden.core.NoteTask
import vn.ngayden.core.NoteTasks
import java.time.LocalDate

/** Q-172: lists from Google Keep, Docs, Samsung Notes… shared, selected or pasted, turned into tasks that count down to their deadline. */
internal object NoteImport {
    const val MAX_CHARS=40_000

    fun read(text:String,subject:String?=null,today:LocalDate=LocalDate.now()):Note = NoteTasks.read(text.take(MAX_CHARS),today.toKotlinLocalDate(),subject)

    /** Every open task becomes a day of its own. */
    fun separate(note:Note,today:LocalDate,end:LocalDate):List<Event> = NoteTasks.spread(note.tasks,today.toKotlinLocalDate(),end.toKotlinLocalDate())
        .filterNot { it.done }.mapNotNull { task -> val date=task.date?.toJavaLocalDate() ?: return@mapNotNull null
            Event(0,task.title,date,time=task.time?.toJavaLocalTime(),startDate=minOf(today,date),notes=note.title.orEmpty()) }

    /** One day with all tasks inside, each with its own date in front, so the app can tell whether you are on schedule. */
    fun together(note:Note,today:LocalDate,end:LocalDate):Event {
        val tasks=NoteTasks.spread(note.tasks,today.toKotlinLocalDate(),end.toKotlinLocalDate())
        val last=(tasks.filterNot { it.done }.mapNotNull { it.date?.toJavaLocalDate() }+end).max()
        val items=tasks.map { it to (it.date?.toJavaLocalDate() ?: today) }.sortedBy { it.second }
            .map { (task,date) -> StudyPlan.dated(task.title,date,task.done) }
        return Event(0,note.title ?: tr("Việc cần làm"),last,startDate=minOf(today,last),checklist=items.take(Event.MAX_CHECKLIST_ITEMS))
    }

    /** Suggested last day: the latest date written in the note, or a week from now. */
    fun deadline(note:Note,today:LocalDate):LocalDate = note.tasks.mapNotNull { it.date?.toJavaLocalDate() }.maxOrNull()?.coerceAtLeast(today) ?: today.plusDays(7)

    /** Paste step, for the + menu. */
    fun paste(activity:Activity,onImported:(Int)->Unit={}) {
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        var dialog:Dialog?=null;lateinit var input:EditText
        fun next() {
            val note=read(input.text.toString())
            if(note.tasks.isEmpty()) { input.error=tr("Hãy dán hoặc gõ ít nhất một việc");input.requestFocus();return }
            review(activity,note,{ n -> dialog?.dismiss();onImported(n) })
        }
        dialog=ReferenceUi.sheet(activity,tr("Từ ghi chú")) { body,_ ->
            input=EditText(activity).apply {
                tag="note_input";hint=tr("☐ Đặt vé tàu 26/12\n☐ Mua quà cho mẹ, hạn 28/12\n☐ Dọn nhà")
                setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED);textSize=16f;setLineSpacing(dp(4f).toFloat(),1f)
                inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                minLines=7;maxLines=14;gravity=Gravity.TOP or Gravity.START;background=ReferenceUi.lineGroupFill(body)
                setPadding(dp(16f),dp(14f),dp(16f),dp(14f))
            }
            body.addView(input,LinearLayout.LayoutParams(-1,-2))
            body.addView(Button(activity).apply {
                tag="note_paste";text=tr("Dán từ bộ nhớ tạm");isAllCaps=false;textSize=ReferenceUi.TEXT_ROW;setTextColor(ReferenceUi.TEXT)
                background=ReferenceUi.shape(activity,ReferenceUi.CONTROL,14f);stateListAnimator=null
                setOnClickListener {
                    ReferenceUi.press(this)
                    val clip=activity.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount>0 }?.getItemAt(0)?.coerceToText(activity)?.toString().orEmpty()
                    if(clip.isBlank()) Toast.makeText(activity,tr("Bộ nhớ tạm đang trống."),Toast.LENGTH_SHORT).show()
                    else { input.setText(clip.take(MAX_CHARS));input.setSelection(input.text.length) }
                }
            },LinearLayout.LayoutParams(-1,dp(48f)).apply { topMargin=dp(12f) })
            ReferenceUi.lineNote(body,tr("Mỗi dòng là một việc. Ngày viết trong dòng (26/12, thứ 6, mai 9h, 15/1 âm) thành hạn của việc đó."))
            ReferenceUi.lineNote(body,tr("Nhanh hơn: trong Google Keep, Docs hoặc app ghi chú, chọn Chia sẻ rồi chọn Daybound."))
        }
        ReferenceUi.setDone(dialog,tr("Tiếp tục"),applyOnBack=false) { next() }
    }

    fun review(activity:Activity,note:Note,onImported:(Int)->Unit={},onDismiss:()->Unit={}) {
        val store=EventStore(activity);val today=LocalDate.now()
        var tasks=note.tasks;var end=deadline(note,today);var grouped=false;var imported=false
        val chosen=note.tasks.indices.filterNot { note.tasks[it].done }.toMutableSet()
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        var dialog:Dialog?=null
        fun kept()=note.copy(tasks=tasks.filterIndexed { i,task -> i in chosen || grouped && task.done })
        fun updateDone() {
            val count=kept().tasks.count { !it.done }
            dialog?.let { box -> ReferenceUi.setDone(box,if(count==0) tr("Thêm") else tr("Thêm (%s)",count),count>0,applyOnBack=false) {
                val events=if(grouped) listOf(together(kept(),today,end)) else separate(kept(),today,end)
                events.forEach { store.saveNew(it.copy(id=0)) }
                WidgetEngine.refreshSoon(activity,"Nhập từ ghi chú");ReminderScheduler.reschedule(activity)
                imported=true
                Toast.makeText(activity,if(grouped) tr("Đã thêm “%s” với %s việc",events[0].title,events[0].checklist.size) else tr("Đã thêm %s việc có hạn",events.size),Toast.LENGTH_LONG).show()
                box.dismiss();onImported(events.size)
            } }
        }
        dialog=ReferenceUi.sheet(activity,note.title ?: tr("Việc từ ghi chú")) { body,_ ->
            fun render() {
                body.removeAllViews()
                val top=ReferenceUi.lineGroup(body)
                top.addView(android.view.View(activity),LinearLayout.LayoutParams(-1,dp(10f)))
                ReferenceUi.segments(top,listOf(tr("Mỗi việc một mục"),tr("Gộp một sự kiện")),if(grouped) 1 else 0) { grouped=it==1;render() }.tag="note_mode"
                ReferenceUi.lineNote(body,if(grouped) tr("Một sự kiện đếm tới hạn chót, bên trong là các việc kèm ngày. App báo bạn đang chậm hay đúng tiến độ.") else tr("Mỗi việc đếm ngược tới hạn của riêng nó, hiện được trên widget."))
                val loose=tasks.any { it.date==null && !it.done }
                if(loose || grouped) {
                    val group=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(18f) }
                    ReferenceUi.lineRow(group,tr("Hạn chót"),Countdown.formatDate(end),R.drawable.ic_line_flag) {
                        ReferenceUi.date(activity,tr("Hạn chót"),end) { end=it.coerceAtLeast(today);render() }
                    }.apply { tag="note_deadline";valuePill=true;showChevron=false }
                    if(loose) ReferenceUi.lineNote(body,tr("Việc chưa ghi ngày được chia đều từ nay tới hạn chót."))
                }
                ReferenceUi.lineSection(body,tr("%s việc",tasks.size),topDp=22f)
                val list=ReferenceUi.lineGroup(body)
                val spread=NoteTasks.spread(tasks.mapIndexed { i,task -> task.copy(done=i !in chosen) },today.toKotlinLocalDate(),end.toKotlinLocalDate())
                tasks.forEachIndexed { i,task ->
                    val date=spread[i].date?.toJavaLocalDate() ?: today
                    val event=Event(0,task.title,date,time=task.time?.toJavaLocalTime(),startDate=today)
                    ReferenceUi.pickRow(list,event,i in chosen,detail=if(task.done && i !in chosen) tr("Đã xong") else Countdown.shortDate(event),
                        onDays={ ReferenceUi.date(activity,task.title,date) { day -> tasks=tasks.mapIndexed { n,t -> if(n==i) t.copy(date=day.toKotlinLocalDate()) else t };render() } }) { on ->
                        if(on) chosen.add(i) else chosen.remove(i)
                        // The days are shared among the tasks that are still ticked.
                        if(task.date==null) body.post { render() } else updateDone()
                    }
                }
                ReferenceUi.lineNote(body,tr("Chạm số ngày để đổi hạn của việc đó."))
                updateDone()
            }
            render()
        }
        updateDone()
        dialog.setOnDismissListener { if(!imported) onDismiss() }
    }
}

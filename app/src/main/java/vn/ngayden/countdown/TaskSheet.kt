package vn.ngayden.countdown

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlarmManager
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableString
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Q-180: what has to be done before one day. The rows are those of the home screen; the thread runs through the ticks
 * and lights up as far as you have come.
 */
internal object TaskSheet {
    private val MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    /** Red that also reads on the red band of the sky behind this page. */
    private fun late()=if(ReferenceUi.theme==AppTheme.LIGHT) 0xFFB3261E.toInt() else 0xFFFFB4A8.toInt()
    /** The task whose buttons show; another swipe puts them away. */
    private var opened:java.lang.ref.WeakReference<SwipeEventRow>?=null
    private fun thin()=if(ReferenceUi.theme==AppTheme.LIGHT) DawnArt.lightTypeface else DawnArt.thinNumberTypeface

    /** Optional test clock override; null reads the current system clock and default timezone on every call. */
    internal var clock:java.time.Clock?=null
    internal fun currentClock():java.time.Clock=clock ?: java.time.Clock.systemDefaultZone()
    private fun today():LocalDate=LocalDate.now(currentClock())
    private fun nowTime():LocalTime=LocalTime.now(currentClock())

    private data class Read(val title:String,val day:LocalDate?,val time:LocalTime?,val every:RepeatUnit)
    /** "gọi khách mai 19:00" taken apart. */
    private fun read(text:String):Read? = StudyPlan.every(text).let { (rest,every) -> NoteImport.read(rest,today=today()).tasks.firstOrNull()?.let { task ->
        val time=task.time?.let { LocalTime.of(it.hour,it.minute) }
        Read(task.title,task.date?.let { StudyPlan.first(text,LocalDate.of(it.year,it.month.ordinal+1,it.day),time,today(),nowTime()) },time,every)
    } }
    private fun own(event:Event)=event.id==Event.INBOX
    private fun end(event:Event)=Countdown.last(event,currentClock())
    /** [from]: the task it was, whose tick and note it keeps. */
    private fun item(event:Event,title:String,day:LocalDate,time:LocalTime?,from:CheckItem?=null)=
        StudyPlan.dated(title,if(own(event)) day else minOf(day,end(event)),from?.done==true,time,year=own(event)).copy(note=from?.note.orEmpty(),every=from?.every ?: RepeatUnit.NONE)
    /** The day of a task that names none: that of its event. A task of its own is for today, or for tomorrow when its time has passed. */
    private fun day(event:Event,time:LocalTime?):LocalDate = if(!own(event)) Countdown.occurrence(event,currentClock()).date else if(time==null) today() else QuickAdd.next(time,today(),nowTime())
    /** One that comes back starts today, or tomorrow when its time has passed, also in the list of an event. */
    private fun first(event:Event,time:LocalTime?):LocalDate = (if(time==null) today() else QuickAdd.next(time,today(),nowTime())).let { if(own(event)) it else minOf(it,end(event)) }
    private fun askEvery(activity:Activity,title:String,every:RepeatUnit,onApply:(RepeatUnit)->Unit)=
        ReferenceUi.choices(activity,title,StudyPlan.EVERY.map(StudyPlan::everyName),StudyPlan.EVERY.indexOf(every)) { onApply(StudyPlan.EVERY[it]) }
    private fun askTime(activity:Activity,title:String,time:LocalTime?,onApply:(LocalTime)->Unit)=
        ReferenceUi.time(activity,title,time ?: nowTime().plusHours(1).withMinute(0).withSecond(0).withNano(0),onApply)

    private fun move(activity:Activity,event:Event,item:CheckItem,write:(CheckItem?)->Unit) {
        val name=StudyPlan.stripPrefix(item.text);val time=StudyPlan.time(item)
        ReferenceUi.date(activity,name,StudyPlan.due(item,end(event)) ?: day(event,time)) { write(item(event,name,it,time,item)) }
    }
    /** What a held task offers. [write] gets the task as it should be from now on, null when it goes. */
    private fun actions(activity:Activity,event:Event,item:CheckItem,write:(CheckItem?)->Unit):List<ReferenceUi.Action> {
        val name=StudyPlan.stripPrefix(item.text);val time=StudyPlan.time(item);val day=StudyPlan.due(item,end(event))
        fun action(title:String,color:Int=ReferenceUi.TEXT,run:()->Unit)=ReferenceUi.Action(tr(title),color,action=run)
        return listOfNotNull(
            action("Sửa việc") { ReferenceUi.input(activity,tr("Sửa việc"),name,tr("Tên việc")) { value ->
                read(value)?.let { new -> val at=new.time ?: time
                    val on=new.day ?: day ?: at?.let { day(event,it) }
                    val every=if(new.every==RepeatUnit.NONE) item.every else new.every;val since=on ?: if(every==RepeatUnit.NONE) null else first(event,at)
                    write((if(since==null) item.copy(text=new.title.take(Event.MAX_CHECKLIST_ITEM_LENGTH)) else item(event,new.title,since,at,item)).copy(every=every)) }
            } },
            action("Ghi chú") { ReferenceUi.input(activity,name,item.note,tr("Ghi chú")) { write(item.copy(note=it.trim().take(Event.MAX_TASK_NOTE_LENGTH))) } },
            action("Đổi hạn") { move(activity,event,item,write) },
            action(if(time==null) "Đặt giờ" else "Đổi giờ") { askTime(activity,name,time) { write(item(event,name,day ?: day(event,it),it,item)) } },
            if(time==null || day==null) null else action("Bỏ giờ") { write(item(event,name,day,null,item)) },
            if(item.done) null else action("Lặp lại") { askEvery(activity,name,item.every) { every -> write((if(day==null && every!=RepeatUnit.NONE) item(event,name,first(event,time),time,item) else item).copy(every=every)) } },
            action("Xóa",ReferenceUi.RED) { write(null) })
    }

    /** BUG-108: in-progress task editor state persisted across Activity recreation via onSaveInstanceState. */
    internal data class Draft(
        val eventId:Long,
        val text:String="",
        val note:String="",
        val day:LocalDate?=null,
        val time:LocalTime?=null,
        val every:RepeatUnit?=null,
        val typing:Boolean=false
    ) {
        fun writeTo(out:Bundle) {
            out.putBoolean("task_sheet_open",true)
            out.putLong("task_sheet_event_id",eventId)
            out.putString("task_sheet_text",text)
            out.putString("task_sheet_note",note)
            out.putString("task_sheet_day",day?.toString() ?: "")
            out.putString("task_sheet_time",time?.toString() ?: "")
            out.putString("task_sheet_every",every?.name ?: "")
            out.putBoolean("task_sheet_typing",typing)
        }
        companion object {
            fun readFrom(state:Bundle?):Draft? {
                if(state==null || !state.getBoolean("task_sheet_open",false)) return null
                return Draft(
                    eventId=state.getLong("task_sheet_event_id",Event.INBOX),
                    text=state.getString("task_sheet_text",""),
                    note=state.getString("task_sheet_note",""),
                    day=state.getString("task_sheet_day","").takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    time=state.getString("task_sheet_time","").takeIf { it.isNotEmpty() }?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
                    every=state.getString("task_sheet_every","").takeIf { it.isNotEmpty() }?.let { n -> RepeatUnit.entries.find { it.name==n } },
                    typing=state.getBoolean("task_sheet_typing",false)
                )
            }
        }
    }

    private val openSessions=java.util.WeakHashMap<Activity,()->Draft?>()
    fun saveState(activity:Activity,out:Bundle) { openSessions[activity]?.invoke()?.writeTo(out) }
    fun readState(state:Bundle?):Draft? = Draft.readFrom(state)

    /** [onChange] gets every new list, soonest first; [onTimed] is told when a task got a time. [typing]: with the keyboard up, ready for a new task. */
    fun show(activity:Activity,event:Event,typing:Boolean=false,onTimed:()->Unit={},restore:Draft?=null,onChange:(List<CheckItem>)->Unit):Dialog {
        val end=end(event);val own=own(event);val light=ReferenceUi.theme==AppTheme.LIGHT
        var items=StudyPlan.sorted(event.checklist,end)
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        lateinit var submit:()->Unit
        var snapshot:()->Draft? = { null }
        val dialog=ReferenceUi.sheet(activity,tr("Việc cần làm")) { body,_ ->
            val head=LinearLayout(activity).apply { gravity=Gravity.CENTER_VERTICAL }
            val names=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
            names.addView(ReferenceUi.text(activity,event.title.ifBlank { tr("Sự kiện") },20f).apply { typeface=MEDIUM;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END })
            val meta=ReferenceUi.text(activity,"",14f,ReferenceUi.LINE_MUTED)
            names.addView(meta,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4f) })
            head.addView(names,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(12f) })
            val total=ReferenceUi.text(activity,"",32f).apply { tag="tasks_done";typeface=thin();fontFeatureSettings="tnum";letterSpacing=-.02f }
            head.addView(total)
            body.addView(head,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(12f) })
            val thread=TaskThread(activity,light)
            body.addView(thread,LinearLayout.LayoutParams(-1,-2))
            val note=ReferenceUi.lineNote(body,"")

            fun refresh() {
                val done=items.count { it.done }
                total.text=if(items.isEmpty()) "" else "$done/${items.size}"
                total.contentDescription=tr("Đã xong %s trên %s việc",done,items.size)
                val all=items.isNotEmpty() && done==items.size
                meta.text=if(own) tr(if(all) "Xong hết rồi" else "Không gắn với sự kiện nào")
                    else listOfNotNull(Countdown.shortDate(end),if(all) tr("xong hết rồi") else StudyPlan.status(items,end=end)).joinToString(" · ")
                // Without this right the phone rings when it suits its battery.
                val late=Build.VERSION.SDK_INT>=31 && items.any { !it.done && StudyPlan.time(it)!=null } && !activity.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
                note.text=if(late) tr("Máy có thể báo trễ vài phút. Chạm vào đây để cho phép nhắc đúng giờ.")
                    else if(items.isNotEmpty()) tr("Vuốt một việc sang trái để đặt giờ, xóa hoặc mở tuỳ chọn. Chạm số ngày để đổi hạn.")
                    else if(own) tr("Gõ như nói: “gọi khách 19:00”, “gửi báo cáo mai 8h30”. Không ghi ngày thì tính là hôm nay.")
                    else tr("Viết từng việc phải xong trước ngày này. Có ngày hoặc giờ trong câu (26/12, thứ 6, mai 8h) thì việc đó có hạn riêng.")
                if(late) note.setOnClickListener { activity.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+activity.packageName))) }
                else { note.setOnClickListener(null);note.isClickable=false }
            }
            lateinit var render:(List<CheckItem>)->Unit
            fun appear(row:View) { if(ReferenceUi.duration()>0L) { row.alpha=0f;row.translationY=dp(10f).toFloat();row.animate().alpha(1f).translationY(0f).setDuration(ReferenceUi.duration()).setInterpolator(ReferenceUi.EASE_OUT) } }
            fun keep(list:List<CheckItem>) { items=list;onChange(list);refresh() }
            fun arrange(list:List<CheckItem>,fresh:List<CheckItem> = emptyList()) { keep(StudyPlan.sorted(list,end));render(fresh) }
            fun change(index:Int,item:CheckItem?) {
                arrange(items.toMutableList().apply { if(item==null) removeAt(index) else set(index,item) })
                if(item!=null && StudyPlan.time(item)!=null) onTimed()
            }
            val rows=java.util.IdentityHashMap<CheckItem,View>()
            fun row(index:Int):View {
                var item=items[index];fun at()=items.indexOfFirst { it===item }
                return row(activity,thread,item,StudyPlan.due(item,end),"","sheet_check_$index",{ move(activity,event,item) { change(at(),it) } },
                    { actions(activity,event,item) { change(at(),it) } }) { on ->
                    val before=items;val i=at()
                    if(i<0) return@row // swapped for another line while its circle was closing
                    val ticked=StudyPlan.tick(event.copy(checklist=before),i,on,today());val view=rows.remove(item)
                    item=ticked.first { now -> now.done==on && before.none { it===now } && now.text==item.text };rows[item]=view
                    keep(StudyPlan.sorted(ticked,end))
                    // Only the rows that come or go move; the one under the finger keeps its tick (Q-229).
                    before.filter { old -> old!==before[i] && items.none { it===old } }.forEach { gone -> rows.remove(gone)?.let { v -> ReferenceUi.collapse(v) { thread.removeView(v) } } }
                    items.indices.filter { rows[items[it]]==null }.forEach { new -> row(new).let { v -> rows[items[new]]=v;thread.addView(v,items.take(new).mapNotNull { rows[it] }.maxOfOrNull(thread::indexOfChild)?.plus(1) ?: 0,LinearLayout.LayoutParams(-1,-2));ReferenceUi.expand(v,thread.width) } }
                }
            }
            render={ fresh ->
                flush() // removing a row mid-circle would write its tick from inside removeAllViews
                thread.removeAllViews();rows.clear()
                items.indices.forEach { index ->
                    val row=row(index);rows[items[index]]=row;thread.addView(row,LinearLayout.LayoutParams(-1,-2))
                    if(fresh.any { it===items[index] }) {
                        appear(row)
                        row.post { row.requestRectangleOnScreen(android.graphics.Rect(0,0,row.width,row.height)) }
                    }
                }
            }
            refresh();render(emptyList())

            val input=EditText(activity).apply {
                tag="sheet_add";background=null;ReferenceUi.caret(this);hint=tr(if(own) "Ví dụ: gọi khách 19:00" else "Ví dụ: đặt vé 26/12 8h");textSize=16f;setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED)
                inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;setSingleLine();imeOptions=EditorInfo.IME_ACTION_DONE
                filters=arrayOf(InputFilter.LengthFilter(Event.MAX_CHECKLIST_ITEM_LENGTH));setPadding(dp(16f),0,dp(16f),0)
            }
            // Q-201: stays empty unless you have something to add; Enter in the line above already makes the task.
            val remark=EditText(activity).apply {
                tag="sheet_add_note";background=null;ReferenceUi.caret(this);hint=tr("Ghi chú (có thể bỏ trống)");textSize=14f;setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED);visibility=View.GONE
                inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;setSingleLine();imeOptions=EditorInfo.IME_ACTION_DONE
                filters=arrayOf(InputFilter.LengthFilter(Event.MAX_TASK_NOTE_LENGTH));setPadding(dp(16f),0,dp(16f),dp(8f))
            }
            // What the sentence says, unless one of the two buttons says otherwise.
            var pickedDay:LocalDate?=restore?.day;var pickedTime:LocalTime?=restore?.time;var pickedEvery:RepeatUnit?=restore?.every
            if(restore!=null) {
                if(restore.text.isNotEmpty()) { input.setText(restore.text);input.setSelection(restore.text.length) }
                if(restore.note.isNotEmpty()) { remark.setText(restore.note);remark.setSelection(restore.note.length) }
            }
            fun every(said:Read?)=pickedEvery ?: said?.every ?: RepeatUnit.NONE
            fun time(said:Read?)=pickedTime ?: said?.time
            fun day(said:Read?):LocalDate? = (pickedDay ?: said?.day)?.let { if(own) it else minOf(it,end) }
                ?: if(every(said)!=RepeatUnit.NONE) first(event,time(said)) else if(time(said)==null && items.any { StudyPlan.due(it,end)==null }) null else day(event,time(said))
            fun pill(name:String)=ReferenceUi.text(activity,"",14f).apply {
                tag=name;gravity=Gravity.CENTER;maxLines=1;minWidth=dp(64f);dp(if(resources.configuration.fontScale>1.1f) 8f else 12f).let { setPadding(it,0,it,0) };isFocusable=true;fontFeatureSettings="tnum"
                background=ReferenceUi.shape(activity,if(light) Color.WHITE else ReferenceUi.CONTROL,ReferenceUi.ROUND).apply { setStroke(dp(1f),ReferenceUi.SEPARATOR) }
            }
            val dayPill=pill("sheet_add_day");val timePill=pill("sheet_add_time");val everyPill=pill("sheet_add_every")
            fun said() {
                val said=read(input.text.toString());val day=day(said);val time=time(said);val now=today()
                dayPill.text=when(day) { null -> tr("Chọn ngày");now -> tr("Hôm nay");now.plusDays(1) -> tr("Ngày mai");else -> Countdown.shortDate(day) }
                timePill.text=time?.format(StudyPlan.CLOCK) ?: tr("Đặt giờ")
                dayPill.contentDescription=tr("Đổi hạn")+": "+dayPill.text;timePill.contentDescription=if(time==null) tr("Đặt giờ") else tr("Đổi giờ")+": "+timePill.text
                every(said).let { everyPill.text=if(it==RepeatUnit.NONE) tr("Lặp lại") else StudyPlan.everyName(it);everyPill.contentDescription=tr("Lặp lại")+": "+StudyPlan.everyName(it);everyPill.setTextColor(if(it==RepeatUnit.NONE) ReferenceUi.LINE_MUTED else ReferenceUi.TEXT) }
                timePill.setTextColor(if(time==null) ReferenceUi.LINE_MUTED else ReferenceUi.TEXT);dayPill.setTextColor(if(day==null) ReferenceUi.LINE_MUTED else ReferenceUi.TEXT)
            }
            // The keyboard comes back by itself: what was picked belongs to the task being written.
            fun back() { said();input.requestFocus();input.postDelayed({ if(input.isAttachedToWindow) activity.getSystemService(InputMethodManager::class.java).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT) },450L) }
            fun pickTime()=askTime(activity,tr("Đặt giờ"),time(read(input.text.toString()))) { pickedTime=it;back() }
            dayPill.setOnClickListener { ReferenceUi.press(it);ReferenceUi.date(activity,tr("Đổi hạn"),day(read(input.text.toString())) ?: end) { day -> pickedDay=day;back() } }
            timePill.setOnClickListener { pill -> ReferenceUi.press(pill)
                if(pickedTime==null) pickTime()
                else ReferenceUi.menu(activity,pill,listOf(ReferenceUi.Action(tr("Đổi giờ"),ReferenceUi.TEXT) { pickTime() },ReferenceUi.Action(tr("Bỏ giờ"),ReferenceUi.TEXT) { pickedTime=null;back() }))
            }
            everyPill.setOnClickListener { pill -> ReferenceUi.press(pill);val now=every(read(input.text.toString()))
                ReferenceUi.menu(activity,pill,StudyPlan.EVERY.map { every -> ReferenceUi.Action(StudyPlan.everyName(every)+(if(every==now) "\n✓" else ""),ReferenceUi.TEXT) { pickedEvery=every;back() } })
            }
            input.addTextChangedListener(object:android.text.TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int) {}
                override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int) {}
                override fun afterTextChanged(s:android.text.Editable?) { said() }
            })
            submit={
                val said=read(input.text.toString())
                if(said!=null && (if(own) items.count { !it.done } else items.size)<Event.MAX_CHECKLIST_ITEMS) {
                    val day=day(said);val time=time(said)
                    val fresh=(if(day==null) CheckItem(said.title) else item(event,said.title,day,time)).copy(note=remark.text.toString().trim(),every=every(said))
                    pickedDay=null;pickedTime=null;pickedEvery=null;input.setText("");remark.setText("");if(remark.hasFocus()) input.requestFocus()
                    arrange(items+fresh,listOf(fresh))
                    if(time!=null) onTimed()
                }
            }
            for(field in listOf(input,remark)) field.setOnEditorActionListener { _,_,key -> if(key?.action==android.view.KeyEvent.ACTION_UP) Unit /* a real keyboard reports Enter twice */ else if(input.text.isBlank()) field.clearFocus().also { ReferenceUi.hideKeyboard(activity) } else submit();true } // the keyboard stays up for the next one
            val bar=LinearLayout(activity).apply { gravity=Gravity.BOTTOM }
            val card=LinearLayout(activity).apply {
                orientation=LinearLayout.VERTICAL;background=ReferenceUi.shape(activity,if(light) Color.WHITE else ReferenceUi.CONTROL,ReferenceUi.R_CARD).apply { setStroke(dp(1f),ReferenceUi.SEPARATOR) }
            }
            card.addView(input,LinearLayout.LayoutParams(-1,dp(48f)));card.addView(remark,LinearLayout.LayoutParams(-1,dp(36f)))
            bar.addView(card,LinearLayout.LayoutParams(0,-2,1f))
            bar.addView(CircleAction(activity,"+",ReferenceUi.ACCENT,ReferenceUi.ON_ACCENT,0).apply {
                tag="sheet_add_button";text=tr("Thêm việc")
                setOnClickListener {
                    if(input.text.isNotBlank()) submit()
                    else { input.requestFocus();activity.getSystemService(InputMethodManager::class.java).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT) }
                }
            },LinearLayout.LayoutParams(dp(48f),dp(48f)).apply { marginStart=dp(8f) })
            // Pinned under the list, where the home screen has its search. The two buttons are there while you write.
            val place=LinearLayout.LayoutParams(-1,-2).apply { setMargins(dp(16f),dp(8f),dp(16f),dp(12f)) }
            val pills=LinearLayout(activity).apply { tag="sheet_add_when";visibility=View.GONE }
            pills.addView(dayPill,LinearLayout.LayoutParams(-2,dp(36f)));for(more in listOf(timePill,everyPill)) pills.addView(more,LinearLayout.LayoutParams(-2,dp(36f)).apply { marginStart=dp(8f) })
            // Later: on the way from one line to the other neither has the focus.
            val writing=Runnable {
                val on=if(input.hasFocus() || remark.hasFocus() || input.text.isNotBlank() || remark.text.isNotBlank() || pickedDay!=null || pickedTime!=null || pickedEvery!=null) View.VISIBLE else View.GONE
                pills.visibility=on;remark.visibility=on
            }
            for(field in listOf(input,remark)) field.setOnFocusChangeListener { _,_ -> field.post(writing) }
            if(restore!=null) writing.run()
            said()
            snapshot={
                Draft(
                    eventId=event.id,
                    text=input.text.toString(),
                    note=remark.text.toString(),
                    day=pickedDay,
                    time=pickedTime,
                    every=pickedEvery,
                    typing=typing || input.hasFocus() || remark.hasFocus()
                )
            }
            val page=(body.parent as View).parent as LinearLayout
            page.addView(pills,LinearLayout.LayoutParams(-1,-2).apply { setMargins(dp(16f),dp(8f),dp(16f),0) })
            page.addView(bar,place)
            if(Build.VERSION.SDK_INT>=30) {
                bar.setOnApplyWindowInsetsListener { _,insets ->
                    place.bottomMargin=dp(12f)+if(insets.isVisible(WindowInsets.Type.ime())) 0 else insets.getInsets(WindowInsets.Type.systemBars()).bottom
                    bar.layoutParams=place;insets
                }
                bar.requestApplyInsets()
            }
        }
        openSessions[activity]={ if(dialog.isShowing) snapshot() else null }
        ReferenceUi.setDone(dialog) { submit();dialog.dismiss() }
        if(typing || restore?.typing==true) dialog.window?.decorView?.let { root ->
            root.postDelayed({
                if(dialog.isShowing) {
                    val field=root.findViewWithTag<EditText>("sheet_add")
                    if(field!=null) {
                        field.requestFocus()
                        field.setSelection(field.length())
                        activity.getSystemService(InputMethodManager::class.java)?.showSoftInput(field,InputMethodManager.SHOW_IMPLICIT)
                    }
                }
            },300L)
        }
        return dialog
    }

    /** Ticks still waiting for their circle to close, oldest first. */
    private val waiting=LinkedHashSet<Runnable>()
    /** Writes them now: before the screen is left, saved for a rotation, or its list is read again. */
    fun flush() { waiting.toList().forEach { it.run() } }

    /** One task on its thread: the tick, what it is, and the days that are left; on the day itself the hours, if it has a time. */
    private fun row(context:Context,thread:TaskThread?,item:CheckItem,day:LocalDate?,from:String,tag:String,onDays:()->Unit,offers:()->List<ReferenceUi.Action>,onTick:(Boolean)->Unit):View {
        fun dp(v:Float)=ReferenceUi.dp(context,v)
        fun sp(v:Float)=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,v,context.resources.displayMetrics).toInt()
        val name=StudyPlan.stripPrefix(item.text);val left=day?.let { ChronoUnit.DAYS.between(today(),it) }
        val time=StudyPlan.time(item);val minutes=if(left==0L && time!=null) ChronoUnit.MINUTES.between(nowTime().withSecond(0).withNano(0),time) else null
        val detail=listOfNotNull(from.ifEmpty { null },day?.takeIf { thread!=null || left!=0L }?.let { Countdown.shortDate(it) },time?.format(StudyPlan.CLOCK),item.every.takeIf { it!=RepeatUnit.NONE }?.let { StudyPlan.everyName(it).lowercase() }).joinToString(" · ").let { if(thread==null) it.replaceFirstChar(Char::uppercase) else it }
        val small=if(thread==null) 14f else 12f // on the page the rows stand alone, without a thread (c2-6)
        val row=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(60f) }
        val days=LinearLayout(context).apply {
            this.tag="pick_days";gravity=Gravity.CENTER_VERTICAL or Gravity.END;minimumWidth=dp(76f);isFocusable=true
            if(day!=null) contentDescription=tr("Đổi hạn")+": "+Countdown.shortDate(day)
            setOnClickListener { ReferenceUi.press(this);onDays() }
            when {
                left==null -> visibility=View.GONE
                left<0L || minutes!=null && minutes<0L -> addView(ReferenceUi.text(context,when {
                    left<0L -> tr("Trễ %s ngày",-left);minutes!!<=-60L -> tr("Trễ %s giờ",-minutes/60);else -> tr("Trễ %s phút",-minutes)
                },14f,late()).apply { typeface=MEDIUM })
                left==0L && (minutes==null || minutes==0L) -> addView(ReferenceUi.text(context,tr(if(minutes==null) "Hôm nay" else "Bây giờ"),14f,ReferenceUi.TEXT).apply { typeface=MEDIUM })
                else -> {
                    val unit=if(minutes==null) CountUnit.DAYS else if(minutes>=60L) CountUnit.HOURS else CountUnit.MINUTES
                    val count=if(minutes==null) left else if(minutes>=60L) minutes/60 else minutes
                    addView(LinearLayout(context).apply { // number and unit stand on one line
                        addView(ReferenceUi.text(context,count.toString(),28f).apply { typeface=thin();fontFeatureSettings="tnum";letterSpacing=-.025f })
                        addView(ReferenceUi.text(context,Lang.unit(unit,count),small,ReferenceUi.LINE_MUTED),LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(4f) })
                    })
                }
            }
        }
        lateinit var swipe:SwipeEventRow
        val box=ReferenceUi.tickBox(context,atStart=true).apply {
            this.tag=tag;minHeight=dp(60f);setLineSpacing(dp(2f).toFloat(),1f);setPadding(dp(if(thread==null) 0f else 4f),dp(8f),dp(8f),dp(8f));isChecked=item.done
        }
        fun paint(done:Boolean) {
            box.text=SpannableString(listOf(name,detail,item.note).filter { it.isNotEmpty() }.joinToString("\n")).apply {
                setSpan(AbsoluteSizeSpan(sp(16f)),0,name.length,0)
                setSpan(TypefaceSpan("sans-serif-medium"),0,name.length,0)
                setSpan(ForegroundColorSpan(if(done) ReferenceUi.LINE_MUTED else ReferenceUi.TEXT),0,name.length,0)
                if(done) setSpan(StrikethroughSpan(),0,name.length,0)
                if(length>name.length) { setSpan(AbsoluteSizeSpan(sp(small)),name.length+1,length,0);setSpan(ForegroundColorSpan(ReferenceUi.LINE_MUTED),name.length+1,length,0) }
                if(item.note.isNotEmpty()) (length-item.note.length).let { setSpan(AbsoluteSizeSpan(sp(14f)),it,length,0);if(!done) setSpan(ForegroundColorSpan((ReferenceUi.TEXT and 0xFFFFFF) or (0xCC shl 24)),it,length,0) }
            }
            // What is done has no days left to count.
            if(day!=null) days.visibility=if(done) View.INVISIBLE else View.VISIBLE
        }
        fun menu() { ReferenceUi.menu(context,box,offers()) }
        fun offer(name:String)=offers().first { it.title==tr(name) }.action()
        // Q-204: a tap ticks, a swipe shows what else there is, in the order of the home screen. A long press goes straight to the menu.
        swipe=SwipeEventRow(context,row,listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete") { offer("Xóa") },
            SwipeEventRow.Action(tr("Đặt giờ"),"clock") { offer(if(time==null) "Đặt giờ" else "Đổi giờ") },
            SwipeEventRow.Action(tr("Tuỳ chọn"),"more") { menu() }),Color.TRANSPARENT,Color.TRANSPARENT,
            onOpen={ now -> opened?.get()?.takeIf { it!==now }?.close();opened=java.lang.ref.WeakReference(now) },onHold={ menu() }) {}
        paint(item.done);thread?.light(swipe,item.done,animate=false)
        var committedDone=item.done
        var pendingCommit:Runnable?=null
        fun dropPending() {
            pendingCommit?.let { box.removeCallbacks(it);waiting.remove(it) }
            pendingCommit=null
        }
        fun flushPending() { pendingCommit?.run() }
        box.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v:View) {}
            override fun onViewDetachedFromWindow(v:View) { flushPending() }
        })
        box.setOnCheckedChangeListener { _,on ->
            if(on) box.performHapticFeedback(if(Build.VERSION.SDK_INT>=30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            paint(on);thread?.light(swipe,on)
            dropPending()
            if(on==committedDone) return@setOnCheckedChangeListener
            val wait=ReferenceUi.motion(if(on) ReferenceUi.TICK_CLOSE_MS else ReferenceUi.TICK_OPEN_MS)
            if(wait==0L) {
                committedDone=on;onTick(on)
            } else {
                val commit=Runnable {
                    dropPending()
                    if(committedDone!=on) { committedDone=on;onTick(on) }
                }
                pendingCommit=commit
                waiting.add(commit)
                box.postDelayed(commit,wait)
            }
        }
        box.setOnLongClickListener { menu();true }
        row.addView(box,LinearLayout.LayoutParams(0,-2,1f));row.addView(days,LinearLayout.LayoutParams(-2,-1))
        return swipe
    }

    /**
     * Q-181, c2-6: your own tasks first, then day by day: the scene of an event and right under it what that event still needs.
     * [change] swaps one task (null: deletes it), [open] shows the list of one event.
     */
    fun page(activity:Activity,body:LinearLayout,events:List<Event>,change:(Event,CheckItem,CheckItem?)->Unit,open:(Event,Boolean)->Unit,openDay:((Event,SceneThumbView)->Unit)?=null) {
        body.removeAllViews()
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        val now=today();val light=ReferenceUi.theme==AppTheme.LIGHT
        var index=0
        fun rows(tasks:List<StudyPlan.Task>) = tasks.forEach { task ->
            var item=task.item // as it is stored now, so a second tap finds it
            body.addView(row(activity,null,item,task.day,"","task_${index++}",{ move(activity,task.event,item) { change(task.event,item,it) } },{
                listOf(ReferenceUi.Action(tr("Mở danh sách"),ReferenceUi.TEXT) { open(task.event,false) })+actions(activity,task.event,item) { change(task.event,item,it) }
            }) { on -> val next=item.copy(done=on);change(task.event,item,next);item=next },LinearLayout.LayoutParams(-1,-2))
        }
        val (mine,days)=events.filter { it.checklist.isNotEmpty() }.partition(::own)
        val (today,later)=mine.flatMap { shown(it,now) }.partition { it.day<=now }
        for((title,tasks) in listOf("Hôm nay" to today,"Việc riêng" to later)) if(tasks.isNotEmpty()) {
            body.addView(ReferenceUi.text(activity,tr(title),ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED).apply {
                tag=if(tasks===today) "tasks_today" else "tasks_own";typeface=MEDIUM;setPadding(0,dp(if(body.childCount==0) 4f else 12f),0,dp(4f))
            },LinearLayout.LayoutParams(-1,-2))
            rows(tasks)
        }
        for(event in days) {
            body.addView(dayRow(activity,event,now,light,{ open(event,false) },openDay),LinearLayout.LayoutParams(-1,-2).apply { if(body.childCount>0) topMargin=dp(12f) })
            rows(shown(event,now))
        }
        if(index==0) ReferenceUi.lineNote(body,tr("Chạm + rồi gõ như nói: “gọi khách 19:00”, “gửi báo cáo mai 8h30”. Tới giờ máy sẽ nhắc.")).setPadding(0,dp(8f),0,0)
        // A day with things to prepare: pick it, then write.
        val rest=events.filter { it.checklist.isEmpty() && !own(it) }
        if(rest.isNotEmpty()) {
            val box=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
            ReferenceUi.lineRow(box,tr("Việc cho một sự kiện"),"",R.drawable.ic_line_plus) {
                ReferenceUi.choices(activity,tr("Việc cho sự kiện nào?"),rest.map { it.title }) { open(rest[it],true) }
            }.apply { tag="tasks_other";setPadding(0,paddingTop,0,paddingBottom) }
            body.addView(box,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16f) })
        }
    }

    /** What is still to do, soonest first, then what was done today. A repeating task ticked today is not shown again for its next turn. */
    private fun shown(event:Event,now:LocalDate):List<StudyPlan.Task> {
        val end=Countdown.last(event,currentClock())
        val all=StudyPlan.all(listOf(event)) { _,item -> StudyPlan.due(item,end)==now }
        fun key(item:CheckItem)=Triple(StudyPlan.stripPrefix(item.text),item.every,StudyPlan.time(item))
        val ticked=all.filter { it.item.done && it.item.every!=RepeatUnit.NONE }.map { key(it.item) }.toSet()
        return all.filter { it.item.done || key(it.item) !in ticked || it.day<=now }.sortedBy { it.item.done }
    }

    /** The head of one day on the tasks page: its scene, its name, how long is left. */
    private fun dayRow(activity:Activity,event:Event,now:LocalDate,light:Boolean,open:()->Unit,openDay:((Event,SceneThumbView)->Unit)?=null):View {
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        val c=currentClock()
        val left=ChronoUnit.DAYS.between(now,Countdown.occurrence(event,c).date);val done=event.checklist.count { it.done }
        val wait=if(Countdown.under(event,c)!=null) tr("Còn %s ngày",ChronoUnit.DAYS.between(now,Countdown.last(event,c))).takeIf { Countdown.last(event,c)>now } ?: tr("Ngày cuối")
            else if(left<=0L) tr("Hôm nay") else tr("Còn %s ngày",left)
        val line=listOfNotNull(wait,if(done>0) tr("%s/%s việc",done,event.checklist.size) else null).joinToString(" · ")
        return LinearLayout(activity).apply {
            tag="tasks_event_${event.id}";gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(64f);background=ReferenceUi.rowBackground();setPadding(0,dp(4f),0,dp(4f))
            isFocusable=true;contentDescription="${event.title}, $line, ${tr("Mở danh sách")}"
            setOnClickListener { ReferenceUi.press(this);open() }
            val thumb=SceneThumbView(activity).apply {
                tag="tasks_thumb_${event.id}"
                bind(event,light)
                if(openDay!=null) {
                    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    contentDescription=event.title
                    isClickable=true;isFocusable=true
                    setOnClickListener { openDay(event,this) }
                }
            }
            addView(thumb,LinearLayout.LayoutParams(dp(52f),dp(52f)).apply { marginEnd=dp(16f) })
            addView(LinearLayout(activity).apply {
                orientation=LinearLayout.VERTICAL
                addView(ReferenceUi.text(activity,event.title,ReferenceUi.TEXT_PAGE_TITLE).apply { typeface=MEDIUM;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END })
                addView(ReferenceUi.text(activity,line,ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED),LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4f) })
            },LinearLayout.LayoutParams(0,-2,1f))
            addView(ChevronView(activity,ReferenceUi.LINE_CHEVRON),LinearLayout.LayoutParams(dp(10f),dp(14f)).apply { marginStart=dp(12f) })
        }
    }
}

/** Rows whose ticks hang on one thread, coloured like the one on the home screen: faint ahead, bright between two things that are done. */
private class TaskThread(context:Context,light:Boolean):LinearLayout(context) {
    private val d=resources.displayMetrics.density
    private val glow=HashMap<View,Float>()
    private val faint=if(light) 130 else 90
    private val shader=android.graphics.LinearGradient(0f,0f,0f,1f,V7UpcomingListLayout.colors(light),floatArrayOf(0f,.4f,.75f,1f),Shader.TileMode.CLAMP)
    private val matrix=android.graphics.Matrix()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND;this.shader=this@TaskThread.shader }
    init { orientation=VERTICAL }

    fun light(row:View,on:Boolean,animate:Boolean=true) {
        val to=if(on) 1f else 0f
        if(!animate || ReferenceUi.duration()==0L) { glow[row]=to;invalidate();return }
        ValueAnimator.ofFloat(glow[row] ?: 0f,to).apply {
            duration=ReferenceUi.duration();interpolator=ReferenceUi.EASE_OUT
            addUpdateListener { glow[row]=it.animatedValue as Float;invalidate() };start()
        }
    }
    override fun onViewRemoved(child:View) { super.onViewRemoved(child);glow.remove(child) }

    override fun dispatchDraw(canvas:Canvas) {
        matrix.setScale(1f,height.toFloat().coerceAtLeast(1f));shader.setLocalMatrix(matrix)
        val x=16*d;val air=16*d
        for(i in 1 until childCount) {
            val a=getChildAt(i-1);val b=getChildAt(i)
            val from=a.top+a.height/2f+air;val to=b.top+b.height/2f-air
            if(to<=from) continue
            val lit=minOf(glow[a] ?: 0f,glow[b] ?: 0f)
            paint.alpha=(faint+(255-faint)*lit).toInt();paint.strokeWidth=(1.2f+.8f*lit)*d
            canvas.drawLine(x,from,x,to,paint)
        }
        super.dispatchDraw(canvas)
    }
}

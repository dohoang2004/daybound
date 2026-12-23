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

    private data class Read(val title:String,val day:LocalDate?,val time:LocalTime?)
    /** "gọi khách mai 19:00" taken apart. */
    private fun read(text:String):Read? = NoteImport.read(text).tasks.firstOrNull()?.let { task ->
        Read(task.title,task.date?.let { LocalDate.of(it.year,it.month.ordinal+1,it.day) },task.time?.let { LocalTime.of(it.hour,it.minute) })
    }
    private fun own(event:Event)=event.id==Event.INBOX
    private fun end(event:Event)=Countdown.occurrence(event).date
    /** [from]: the task it was, whose tick and note it keeps. */
    private fun item(event:Event,title:String,day:LocalDate,time:LocalTime?,from:CheckItem?=null)=
        StudyPlan.dated(title,if(own(event)) day else minOf(day,end(event)),from?.done==true,time,year=own(event)).copy(note=from?.note.orEmpty())
    /** The day of a task that names none: that of its event. A task of its own is for today, or for tomorrow when its time has passed. */
    private fun day(event:Event,time:LocalTime?):LocalDate = if(!own(event)) end(event) else if(time==null) LocalDate.now() else QuickAdd.next(time)
    private fun askTime(activity:Activity,title:String,time:LocalTime?,onApply:(LocalTime)->Unit)=
        ReferenceUi.time(activity,title,time ?: LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0),onApply)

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
                    write(if(on==null) item.copy(text=new.title.take(Event.MAX_CHECKLIST_ITEM_LENGTH)) else item(event,new.title,on,at,item)) }
            } },
            action("Ghi chú") { ReferenceUi.input(activity,name,item.note,tr("Ghi chú")) { write(item.copy(note=it.trim().take(Event.MAX_TASK_NOTE_LENGTH))) } },
            action("Đổi hạn") { move(activity,event,item,write) },
            action(if(time==null) "Đặt giờ" else "Đổi giờ") { askTime(activity,name,time) { write(item(event,name,day ?: day(event,it),it,item)) } },
            if(time==null || day==null) null else action("Bỏ giờ") { write(item(event,name,day,null,item)) },
            action("Xóa",ReferenceUi.RED) { write(null) })
    }

    /** [onChange] gets every new list, soonest first; [onTimed] is told when a task got a time. [typing]: with the keyboard up, ready for a new task. */
    fun show(activity:Activity,event:Event,typing:Boolean=false,onTimed:()->Unit={},onChange:(List<CheckItem>)->Unit):Dialog {
        val end=end(event);val own=own(event);val light=ReferenceUi.theme==AppTheme.LIGHT
        var items=StudyPlan.sorted(event.checklist,end)
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        lateinit var submit:()->Unit
        val dialog=ReferenceUi.sheet(activity,tr("Việc cần làm")) { body,_ ->
            val head=LinearLayout(activity).apply { gravity=Gravity.CENTER_VERTICAL }
            val names=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
            names.addView(ReferenceUi.text(activity,event.title.ifBlank { tr("Sự kiện") },20f).apply { typeface=MEDIUM;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END })
            val meta=ReferenceUi.text(activity,"",13f,ReferenceUi.LINE_MUTED)
            names.addView(meta,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(5f) })
            head.addView(names,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(12f) })
            val total=ReferenceUi.text(activity,"",36f).apply { tag="tasks_done";typeface=thin();fontFeatureSettings="tnum";letterSpacing=-.02f }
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
            fun keep(list:List<CheckItem>) { items=list;onChange(list);refresh() }
            fun arrange(list:List<CheckItem>,fresh:List<CheckItem> = emptyList()) { keep(StudyPlan.sorted(list,end));render(fresh) }
            fun change(index:Int,item:CheckItem?) {
                arrange(items.toMutableList().apply { if(item==null) removeAt(index) else set(index,item) })
                if(item!=null && StudyPlan.time(item)!=null) onTimed()
            }
            fun row(index:Int):View {
                val item=items[index]
                return row(activity,thread,item,StudyPlan.due(item,end),"","sheet_check_$index",{ move(activity,event,items[index]) { change(index,it) } },
                    { actions(activity,event,items[index]) { change(index,it) } }) { on -> keep(items.mapIndexed { i,it -> if(i==index) it.copy(done=on) else it }) }
            }
            render={ fresh ->
                thread.removeAllViews()
                items.indices.forEach { index ->
                    val row=row(index);thread.addView(row,LinearLayout.LayoutParams(-1,-2))
                    if(fresh.any { it===items[index] }) {
                        if(ReferenceUi.duration()>0L) { row.alpha=0f;row.translationY=dp(10f).toFloat();row.animate().alpha(1f).translationY(0f).setDuration(ReferenceUi.duration()).setInterpolator(ReferenceUi.EASE_OUT) }
                        row.post { row.requestRectangleOnScreen(android.graphics.Rect(0,0,row.width,row.height)) }
                    }
                }
            }
            refresh();render(emptyList())

            val input=EditText(activity).apply {
                tag="sheet_add";background=null;hint=tr(if(own) "Ví dụ: gọi khách 19:00" else "Ví dụ: đặt vé 26/12 8h");textSize=15f;setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED)
                inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;setSingleLine();imeOptions=EditorInfo.IME_ACTION_DONE
                filters=arrayOf(InputFilter.LengthFilter(Event.MAX_CHECKLIST_ITEM_LENGTH));setPadding(dp(18f),0,dp(18f),0)
            }
            // Q-201: stays empty unless you have something to add; Enter in the line above already makes the task.
            val remark=EditText(activity).apply {
                tag="sheet_add_note";background=null;hint=tr("Ghi chú (có thể bỏ trống)");textSize=13.5f;setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED);visibility=View.GONE
                inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;setSingleLine();imeOptions=EditorInfo.IME_ACTION_DONE
                filters=arrayOf(InputFilter.LengthFilter(Event.MAX_TASK_NOTE_LENGTH));setPadding(dp(18f),0,dp(18f),dp(8f))
            }
            // What the sentence says, unless one of the two buttons says otherwise.
            var pickedDay:LocalDate?=null;var pickedTime:LocalTime?=null
            fun time(said:Read?)=pickedTime ?: said?.time
            fun day(said:Read?):LocalDate? = (pickedDay ?: said?.day)?.let { if(own) it else minOf(it,end) }
                ?: if(time(said)==null && items.any { StudyPlan.due(it,end)==null }) null else day(event,time(said))
            fun pill(name:String)=ReferenceUi.text(activity,"",13.5f).apply {
                tag=name;gravity=Gravity.CENTER;minWidth=dp(64f);setPadding(dp(14f),0,dp(14f),0);isFocusable=true;fontFeatureSettings="tnum"
                background=ReferenceUi.shape(activity,if(light) Color.WHITE else ReferenceUi.CONTROL,18f).apply { setStroke(dp(1f),ReferenceUi.SEPARATOR) }
            }
            val dayPill=pill("sheet_add_day");val timePill=pill("sheet_add_time")
            fun said() {
                val said=read(input.text.toString());val day=day(said);val time=time(said);val now=LocalDate.now()
                dayPill.text=when(day) { null -> tr("Chọn ngày");now -> tr("Hôm nay");now.plusDays(1) -> tr("Ngày mai");else -> Countdown.shortDate(day) }
                timePill.text=time?.format(StudyPlan.CLOCK) ?: tr("Đặt giờ")
                dayPill.contentDescription=tr("Đổi hạn")+": "+dayPill.text;timePill.contentDescription=if(time==null) tr("Đặt giờ") else tr("Đổi giờ")+": "+timePill.text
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
            input.addTextChangedListener(object:android.text.TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int) {}
                override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int) {}
                override fun afterTextChanged(s:android.text.Editable?) { said() }
            })
            submit={
                val said=read(input.text.toString())
                if(said!=null && (if(own) items.count { !it.done } else items.size)<Event.MAX_CHECKLIST_ITEMS) {
                    val day=day(said);val time=time(said)
                    val fresh=(if(day==null) CheckItem(said.title) else item(event,said.title,day,time)).copy(note=remark.text.toString().trim())
                    pickedDay=null;pickedTime=null;input.setText("");remark.setText("");if(remark.hasFocus()) input.requestFocus()
                    arrange(items+fresh,listOf(fresh))
                    if(time!=null) onTimed()
                }
            }
            for(field in listOf(input,remark)) field.setOnEditorActionListener { _,_,key -> if(key?.action==android.view.KeyEvent.ACTION_UP) Unit /* a real keyboard reports Enter twice */ else if(input.text.isBlank()) field.clearFocus().also { ReferenceUi.hideKeyboard(activity) } else submit();true } // the keyboard stays up for the next one
            val bar=LinearLayout(activity).apply { gravity=Gravity.BOTTOM }
            val card=LinearLayout(activity).apply {
                orientation=LinearLayout.VERTICAL;background=ReferenceUi.shape(activity,if(light) Color.WHITE else ReferenceUi.CONTROL,24f).apply { setStroke(dp(1f),ReferenceUi.SEPARATOR) }
            }
            card.addView(input,LinearLayout.LayoutParams(-1,dp(48f)));card.addView(remark,LinearLayout.LayoutParams(-1,dp(36f)))
            bar.addView(card,LinearLayout.LayoutParams(0,-2,1f))
            bar.addView(CircleAction(activity,"+",ReferenceUi.ACCENT,ReferenceUi.ON_ACCENT,0).apply {
                tag="sheet_add_button";text=tr("Thêm việc")
                setOnClickListener {
                    if(input.text.isNotBlank()) submit()
                    else { input.requestFocus();activity.getSystemService(InputMethodManager::class.java).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT) }
                }
            },LinearLayout.LayoutParams(dp(48f),dp(48f)).apply { marginStart=dp(10f) })
            // Pinned under the list, where the home screen has its search. The two buttons are there while you write.
            val place=LinearLayout.LayoutParams(-1,-2).apply { setMargins(dp(16f),dp(8f),dp(16f),dp(12f)) }
            val pills=LinearLayout(activity).apply { tag="sheet_add_when";visibility=View.GONE }
            pills.addView(dayPill,LinearLayout.LayoutParams(-2,dp(36f)));pills.addView(timePill,LinearLayout.LayoutParams(-2,dp(36f)).apply { marginStart=dp(8f) })
            // Later: on the way from one line to the other neither has the focus.
            val writing=Runnable { val on=if(input.hasFocus() || remark.hasFocus() || input.text.isNotBlank()) View.VISIBLE else View.GONE;pills.visibility=on;remark.visibility=on }
            for(field in listOf(input,remark)) field.setOnFocusChangeListener { _,_ -> field.post(writing) }
            said()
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
        ReferenceUi.setDone(dialog) { submit();dialog.dismiss() }
        if(typing) dialog.window?.decorView?.let { root -> root.postDelayed({ if(dialog.isShowing) root.findViewWithTag<View>("sheet_add_button")?.performClick() },300L) }
        return dialog
    }

    /** One task on its thread: the tick, what it is, and the days that are left; on the day itself the hours, if it has a time. */
    private fun row(context:Context,thread:TaskThread,item:CheckItem,day:LocalDate?,from:String,tag:String,onDays:()->Unit,offers:()->List<ReferenceUi.Action>,onTick:(Boolean)->Unit):View {
        fun dp(v:Float)=ReferenceUi.dp(context,v)
        fun sp(v:Float)=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,v,context.resources.displayMetrics).toInt()
        val name=StudyPlan.stripPrefix(item.text);val left=day?.let { ChronoUnit.DAYS.between(LocalDate.now(),it) }
        val time=StudyPlan.time(item);val minutes=if(left==0L && time!=null) ChronoUnit.MINUTES.between(LocalTime.now().withSecond(0).withNano(0),time) else null
        val detail=listOfNotNull(from.ifEmpty { null },day?.let { Countdown.shortDate(it) },time?.format(StudyPlan.CLOCK)).joinToString(" · ")
        val row=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(60f) }
        val days=LinearLayout(context).apply {
            this.tag="pick_days";gravity=Gravity.CENTER_VERTICAL or Gravity.END;minimumWidth=dp(76f);isFocusable=true
            if(day!=null) contentDescription=tr("Đổi hạn")+": "+Countdown.shortDate(day)
            setOnClickListener { ReferenceUi.press(this);onDays() }
            when {
                left==null -> visibility=View.GONE
                left<0L || minutes!=null && minutes<0L -> addView(ReferenceUi.text(context,when {
                    left<0L -> tr("Trễ %s ngày",-left);minutes!!<=-60L -> tr("Trễ %s giờ",-minutes/60);else -> tr("Trễ %s phút",-minutes)
                },13.5f,late()).apply { typeface=MEDIUM })
                left==0L && (minutes==null || minutes==0L) -> addView(ReferenceUi.text(context,tr(if(minutes==null) "Hôm nay" else "Bây giờ"),13.5f,ReferenceUi.TEXT).apply { typeface=MEDIUM })
                else -> {
                    val unit=if(minutes==null) CountUnit.DAYS else if(minutes>=60L) CountUnit.HOURS else CountUnit.MINUTES
                    val count=if(minutes==null) left else if(minutes>=60L) minutes/60 else minutes
                    addView(ReferenceUi.text(context,count.toString(),26f).apply { typeface=thin();fontFeatureSettings="tnum";letterSpacing=-.025f })
                    addView(ReferenceUi.text(context,Lang.unit(unit,count),12f,ReferenceUi.LINE_MUTED),LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(6f);topMargin=dp(7f) })
                }
            }
        }
        lateinit var swipe:SwipeEventRow
        val box=ReferenceUi.tickBox(context,atStart=true).apply {
            this.tag=tag;minHeight=dp(60f);setLineSpacing(dp(2f).toFloat(),1f);setPadding(dp(4f),dp(10f),dp(8f),dp(10f));isChecked=item.done
        }
        fun paint(done:Boolean) {
            box.text=SpannableString(listOf(name,detail,item.note).filter { it.isNotEmpty() }.joinToString("\n")).apply {
                setSpan(AbsoluteSizeSpan(sp(15.5f)),0,name.length,0)
                setSpan(TypefaceSpan("sans-serif-medium"),0,name.length,0)
                setSpan(ForegroundColorSpan(if(done) ReferenceUi.LINE_MUTED else ReferenceUi.TEXT),0,name.length,0)
                if(done) setSpan(StrikethroughSpan(),0,name.length,0)
                if(length>name.length) { setSpan(AbsoluteSizeSpan(sp(12f)),name.length+1,length,0);setSpan(ForegroundColorSpan(ReferenceUi.LINE_MUTED),name.length+1,length,0) }
                if(item.note.isNotEmpty()) (length-item.note.length).let { setSpan(AbsoluteSizeSpan(sp(13f)),it,length,0);if(!done) setSpan(ForegroundColorSpan((ReferenceUi.TEXT and 0xFFFFFF) or (0xCC shl 24)),it,length,0) }
            }
            // What is done has no days left to count.
            if(day!=null) days.visibility=if(done) View.INVISIBLE else View.VISIBLE
        }
        fun menu() { ReferenceUi.menu(context,box,offers()) }
        fun offer(name:String)=offers().first { it.title==tr(name) }.action()
        // Q-204: a tap ticks, a swipe shows what else there is, in the order of the home screen. A long press goes straight to the menu.
        swipe=SwipeEventRow(context,row,listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) { offer("Xóa") },
            SwipeEventRow.Action(tr("Đặt giờ"),"clock",Color.rgb(65,96,146)) { offer(if(time==null) "Đặt giờ" else "Đổi giờ") },
            SwipeEventRow.Action(tr("Tuỳ chọn"),"more",Color.rgb(99,99,102)) { menu() }),Color.TRANSPARENT,Color.TRANSPARENT,
            onOpen={ now -> opened?.get()?.takeIf { it!==now }?.close();opened=java.lang.ref.WeakReference(now) },onHold={ menu() }) {}
        paint(item.done);thread.light(swipe,item.done,animate=false)
        box.setOnCheckedChangeListener { _,on -> ReferenceUi.press(box);paint(on);thread.light(swipe,on);onTick(on) }
        box.setOnLongClickListener { menu();true }
        row.addView(box,LinearLayout.LayoutParams(0,-2,1f));row.addView(days,LinearLayout.LayoutParams(-2,-1))
        return swipe
    }

    /**
     * Q-181: the tasks of every event on one page, soonest first, and under them how far each event has come.
     * [change] swaps one task (null: deletes it), [open] shows the list of one event.
     */
    fun page(activity:Activity,body:LinearLayout,events:List<Event>,change:(Event,CheckItem,CheckItem?)->Unit,open:(Event,Boolean)->Unit) {
        body.removeAllViews()
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        val now=LocalDate.now();val light=ReferenceUi.theme==AppTheme.LIGHT
        val tasks=StudyPlan.all(events)
        fun header(title:String)=body.addView(ReferenceUi.text(activity,title,11.5f,if(body.childCount==0) ReferenceUi.TEXT else ReferenceUi.MUTED).apply { // the first one stands on the sky
            typeface=MEDIUM;isAllCaps=true;letterSpacing=.18f;setPadding(dp(4f),dp(if(body.childCount==0) 4f else 22f),dp(4f),dp(4f))
        },LinearLayout.LayoutParams(-1,-2))
        var index=0
        for((title,group) in tasks.groupBy { task -> val left=ChronoUnit.DAYS.between(now,task.day)
            when { left<0L -> "TRỄ HẠN";left==0L -> "HÔM NAY";left<=7L -> "TUẦN NÀY";else -> "XA HƠN" } }) {
            header(tr(title))
            val thread=TaskThread(activity,light);body.addView(thread,LinearLayout.LayoutParams(-1,-2))
            for(task in group) {
                var item=task.item // as it is stored now, so a second tap finds it
                thread.addView(row(activity,thread,item,task.day,if(own(task.event)) "" else task.event.title,"task_${index++}",{ move(activity,task.event,item) { change(task.event,item,it) } },{
                    listOf(ReferenceUi.Action(tr("Mở danh sách"),ReferenceUi.TEXT) { open(task.event,false) })+actions(activity,task.event,item) { change(task.event,item,it) }
                }) { on -> val next=item.copy(done=on);change(task.event,item,next);item=next },LinearLayout.LayoutParams(-1,-2))
            }
        }
        if(tasks.isEmpty()) ReferenceUi.lineNote(body,tr("Chạm + rồi gõ như nói: “gọi khách 19:00”, “gửi báo cáo mai 8h30”. Tới giờ máy sẽ nhắc."))
        val listed=events.filter { it.checklist.isNotEmpty() };val rest=events.filter { it.checklist.isEmpty() && !own(it) }
        if(listed.isNotEmpty() || rest.isNotEmpty()) {
            header(tr("DANH SÁCH"))
            val rows=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(6f) }
            for(event in listed) ReferenceUi.lineRow(rows,event.title,"${event.checklist.count { it.done }}/${event.checklist.size}",R.drawable.ic_line_check) { open(event,false) }.tag="tasks_event_${event.id}"
            // A day with things to prepare: pick it, then write.
            if(rest.isNotEmpty()) ReferenceUi.lineRow(rows,tr("Việc cho một sự kiện"),"",R.drawable.ic_line_plus) {
                ReferenceUi.choices(activity,tr("Việc cho sự kiện nào?"),rest.map { it.title }) { open(rest[it],true) }
            }.tag="tasks_other"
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

package vn.ngayden.countdown

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** BL-13: a name and a date on top of whatever is on screen, opened from the Quick Settings tile. */
class QuickAddActivity:Activity() {
    private lateinit var store:EventStore
    private lateinit var input:EditText
    private lateinit var date:LocalDate
    private var sheet:Dialog?=null

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        store=EventStore(this)
        date=state?.getString("date")?.let(LocalDate::parse) ?: LocalDate.now().plusDays(1)
        val typed=state?.getString("title").orEmpty()
        val dialog=ReferenceUi.bottomSheet(this,tr("Thêm nhanh"),tr("Lưu"),onDone=::save) { body,sheet -> build(body,sheet,typed) }
        dialog.setOnDismissListener { if(!isChangingConfigurations) finish() }
        sheet=dialog
    }
    override fun onSaveInstanceState(out:Bundle) {
        super.onSaveInstanceState(out)
        out.putString("date",date.toString())
        out.putString("title",input.text.toString())
    }
    override fun onDestroy() { sheet?.dismiss();super.onDestroy() }
    override fun finish() { super.finish();@Suppress("DEPRECATION") overridePendingTransition(0,0) }

    /** "Họp mai 9h" carries its own date and time; anything else takes the chosen day. */
    private fun draft():Event {
        val text=input.text.toString().trim()
        val base=store.newEvent()
        val read=QuickAdd.parse(text) ?: return StudyPlan.every(text).let { (said,every) -> (QuickAdd.timed(said) ?: (said to base.time)).let { (title,time) -> base.copy(title=title,date=date,time=time,repeat=if(every==RepeatUnit.NONE) base.repeat else every) } }
        return base.copy(title=read.title,date=read.date,time=read.time,lunar=read.lunar,repeat=read.repeat,lasts=read.lasts)
    }

    private fun build(body:LinearLayout,dialog:Dialog,typed:String) {
        fun dp(value:Int)=ReferenceUi.dp(this,value.toFloat())
        val done=requireNotNull(dialog.window).decorView.findViewWithTag<Button>("sheet_done")
        val summary=ReferenceUi.text(this,"",14f,ReferenceUi.MUTED).apply { tag="quick_add_summary" }
        val choices=listOf(0L to tr("Hôm nay"),1L to tr("Ngày mai"),7L to tr("1 tuần"),30L to tr("1 tháng"))
        val days=choices.map { LocalDate.now().plusDays(it.first) };var row:LinearLayout?=null
        fun refresh() {
            val event=draft()
            val ready=event.title.isNotBlank()
            done.isEnabled=ready
            done.alpha=if(ready) 1f else .45f
            row?.let(ReferenceUi::remark)
            val day=event.date.format(DateTimeFormatter.ofPattern(if(Lang.english) "EEEE, MMM d, yyyy" else "EEEE, d 'tháng' M, yyyy",Lang.locale))
                .replaceFirstChar { it.titlecase(Lang.locale) }
            summary.text=listOfNotNull(if(event.lasts>0) day.substringBeforeLast(", ")+" – "+Countdown.shortDate(Countdown.last(event)) else day,event.time?.format(DateTimeFormatter.ofPattern("HH:mm")),if(event.lunar) tr("âm lịch") else event.repeat.takeIf { it!=RepeatUnit.NONE }?.let { StudyPlan.everyName(it).lowercase() }).joinToString(" · ")
        }
        input=EditText(this).apply {
            tag="quick_add_title"
            hint=tr("Tên, hoặc: họp mai 9h")
            textSize=16f
            setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED)
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions=EditorInfo.IME_ACTION_DONE
            setText(typed)
            addTextChangedListener(object:TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
                override fun afterTextChanged(s:Editable?) { refresh() }
            })
            setOnEditorActionListener { _,_,_ -> if(done.isEnabled) done.performClick();true }
        }
        ReferenceUi.addField(body,input)
        fun pick(day:LocalDate) {
            // A date typed in the sentence would win over the button, so keep only the name and the time.
            QuickAdd.parse(input.text.toString())?.let { input.setText(listOfNotNull(it.title,it.time,it.repeat.takeIf { r -> r!=RepeatUnit.NONE && !it.lunar }?.let { r -> StudyPlan.everyName(r).lowercase() }).joinToString(" "));input.setSelection(input.length()) }
            date=day
            refresh()
        }
        body.addView(android.widget.Space(this),LinearLayout.LayoutParams(-1,dp(12)))
        row=ReferenceUi.picks(body,choices.map { it.second }+"…",5,{ i -> draft().date.let { if(i<days.size) it==days[i] else it !in days } }) { i ->
            if(i<days.size) pick(days[i]) else ReferenceUi.date(this,tr("Ngày sự kiện"),draft().date) { pick(it) }
        }.apply { tag="quick_add_days";findViewWithTag<android.view.View>("pick_${days.size}").contentDescription=tr("Chọn ngày khác") }
        body.addView(summary,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })
        body.addView(ReferenceUi.text(this,tr("Thêm chi tiết"),16f,ReferenceUi.ACCENT).apply {
            tag="quick_add_more"
            gravity=Gravity.CENTER_VERTICAL;minHeight=dp(44);isFocusable=true
            setOnClickListener {
                ReferenceUi.press(this)
                startActivity(Intent(this@QuickAddActivity,EventEditorActivity::class.java)
                    .putExtra("prefill_event",EventCodec.encode(draft()).toString()))
                dialog.dismiss()
            }
        },LinearLayout.LayoutParams(-2,-2))
        refresh()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        input.post { input.requestFocus();input.setSelection(input.length())
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(input,0) }
    }

    private fun save() {
        val event=draft()
        if(event.title.isBlank()) return
        runCatching {
            val saved=store.save(event)
            CalendarSync.syncSingleEvent(this,saved.id)
            WidgetEngine.refreshSoon(this,"Thêm nhanh")
            ReminderScheduler.reschedule(this)
        }.onSuccess { Toast.makeText(this,tr("Đã thêm %s",event.title),Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(this,it.localizedMessage ?: tr("Vui lòng thử lại"),Toast.LENGTH_LONG).show() }
    }
}

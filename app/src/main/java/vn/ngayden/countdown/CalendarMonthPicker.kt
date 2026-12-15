package vn.ngayden.countdown

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.time.LocalDate
import java.time.YearMonth

internal object CalendarMonthPicker {
    /** One date: a small floating calendar that picks on tap. Several dates: a sheet with an Apply button. */
    fun show(
        context:Context,
        title:String,
        initial:LocalDate,
        selected:Set<LocalDate>,
        multiple:Boolean,
        onApply:(Set<LocalDate>)->Unit
    ):Dialog {
        val chosen=selected.toMutableSet()
        val today=LocalDate.now()
        var month=YearMonth.from(initial)
        lateinit var dialog:Dialog
        fun dp(value:Int)=ReferenceUi.dp(context,value.toFloat())
        fun button(label:String,description:String=label,size:Float=16f)=Button(context).apply {
            text=label
            contentDescription=description
            isAllCaps=false
            textSize=size
            minimumWidth=0;minWidth=0;minimumHeight=0;minHeight=0
            setPadding(0,0,0,0)
            stateListAnimator=null
            background=null
            setTextColor(ReferenceUi.ACCENT)
        }
        val summary=ReferenceUi.text(context,"",13f,ReferenceUi.MUTED).apply {
            gravity=Gravity.CENTER
            maxLines=1
            setPadding(0,dp(10),0,dp(12))
        }
        lateinit var render:()->Unit
        var wheelsOpen=false
        var closeWheels:()->Unit={}
        var backCallback:Any?=null
        fun syncBack(open:Boolean) {
            wheelsOpen=open
            if(Build.VERSION.SDK_INT>=33) {
                if(open && backCallback==null) {
                    val cb=OnBackInvokedCallback { closeWheels() }
                    dialog.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY,cb)
                    backCallback=cb
                } else if(!open && backCallback!=null) {
                    dialog.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
                    backCallback=null
                }
            }
        }
        fun bindBack(target:Dialog) {
            target.setOnKeyListener { _,keyCode,event ->
                if(keyCode==KeyEvent.KEYCODE_BACK && wheelsOpen) {
                    if(event.action==KeyEvent.ACTION_UP && !event.isCanceled) closeWheels()
                    true
                } else false
            }
        }
        fun card(card:LinearLayout) {
            val navigation=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
            val heading=button("",tr("Chọn tháng và năm"),17f).apply {
                gravity=Gravity.CENTER_VERTICAL or Gravity.START;setPadding(dp(10),0,0,0)
                maxLines=1;ellipsize=TextUtils.TruncateAt.END
            }
            val previous=button("‹",tr("Tháng trước"),26f)
            val next=button("›",tr("Tháng sau"),26f)
            val done=button(tr("Xong"),tr("Xong"),16f).apply {
                typeface=Typeface.create("sans-serif",Typeface.BOLD)
                setPadding(dp(12),0,dp(10),0)
                visibility=View.GONE
            }
            navigation.addView(heading,LinearLayout.LayoutParams(0,dp(48),1f))
            navigation.addView(previous,LinearLayout.LayoutParams(dp(44),dp(48)))
            navigation.addView(next,LinearLayout.LayoutParams(dp(44),dp(48)))
            navigation.addView(done,LinearLayout.LayoutParams(-2,dp(48)))
            card.addView(navigation,LinearLayout.LayoutParams(-1,dp(48)))
            val weekdaysHeight=dp(28);val rowHeight=dp(42)
            val days=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
            val weekdays=LinearLayout(context)
            listOf(tr("T2"),tr("T3"),tr("T4"),tr("T5"),tr("T6"),tr("T7"),tr("CN")).forEach { label ->
                val day=ReferenceUi.text(context,label,11f,ReferenceUi.MUTED,true)
                day.gravity=Gravity.CENTER
                weekdays.addView(day,LinearLayout.LayoutParams(0,weekdaysHeight,1f))
            }
            days.addView(weekdays,LinearLayout.LayoutParams(-1,weekdaysHeight))
            val grid=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
            days.addView(grid,LinearLayout.LayoutParams(-1,6*rowHeight))
            // Fixed 6-row height so stepping through months or switching to wheels never resizes the popup.
            val stack=FrameLayout(context).apply { addView(days,FrameLayout.LayoutParams(-1,-1)) }
            card.addView(stack,LinearLayout.LayoutParams(-1,weekdaysHeight+6*rowHeight))
            var wheels:LinearLayout?=null
            var monthWheel:NumberPicker?=null
            var yearWheel:NumberPicker?=null

            render={
                heading.text=(if(Lang.english) month.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy",Lang.locale)) else tr("Tháng %s, %s",month.monthValue,month.year))+if(wheelsOpen) "" else "  ›"
                if(wheelsOpen) {
                    if(monthWheel?.value!=month.monthValue) monthWheel?.value=month.monthValue
                    if(yearWheel?.value!=month.year) yearWheel?.value=month.year
                }
                previous.isEnabled=month>YearMonth.of(1900,1)
                next.isEnabled=month<YearMonth.of(2200,12)
                grid.removeAllViews()
                val offset=month.atDay(1).dayOfWeek.value-1
                for(week in 0 until 6) {
                    val row=LinearLayout(context)
                    for(column in 0..6) {
                        val number=week*7+column-offset+1
                        val cell=FrameLayout(context)
                        if(number in 1..month.lengthOfMonth()) {
                            val date=month.atDay(number)
                            val active=date in chosen
                            val day=button(number.toString(),
                                Countdown.formatDate(date)+if(active) tr(", đã chọn") else "",17f).apply {
                                tag="calendar_$date"
                                isSelected=active
                                setTextColor(when { active -> Color.BLACK; date==today -> ReferenceUi.ACCENT; else -> ReferenceUi.TEXT })
                                if(active || date==today) background=ReferenceUi.shape(context,
                                    if(active) ReferenceUi.ACCENT else ReferenceUi.CONTROL,20f)
                                setOnClickListener {
                                    if(!multiple) { onApply(setOf(date));dialog.dismiss();return@setOnClickListener }
                                    if(!chosen.add(date)) chosen.remove(date)
                                    render()
                                }
                            }
                            cell.setPadding(dp(2),dp(2),dp(2),dp(2))
                            cell.addView(day,FrameLayout.LayoutParams(-1,-1))
                        }
                        row.addView(cell,LinearLayout.LayoutParams(0,rowHeight,1f))
                    }
                    grid.addView(row,LinearLayout.LayoutParams(-1,rowHeight))
                }
                summary.text=if(multiple) tr("Đã chọn %s ngày",chosen.size) else ""
            }
            fun setWheels(open:Boolean) {
                if(open) {
                    val box=wheels ?: LinearLayout(context).apply {
                        gravity=Gravity.CENTER
                        val mw=ReferenceUi.wheel(context,1,12,month.monthValue).apply { displayedValues=Array(12) { if(Lang.english) java.time.Month.of(it+1).getDisplayName(java.time.format.TextStyle.FULL,Lang.locale) else tr("Tháng %s",it+1) } }
                        val yw=ReferenceUi.wheel(context,1900,2200,month.year)
                        val update=NumberPicker.OnValueChangeListener { _,_,_ -> month=YearMonth.of(yw.value,mw.value);render() }
                        mw.setOnValueChangedListener(update);yw.setOnValueChangedListener(update)
                        addView(mw,LinearLayout.LayoutParams(0,-1,1.3f));addView(yw,LinearLayout.LayoutParams(0,-1,1f))
                        visibility=View.GONE
                        stack.addView(this,FrameLayout.LayoutParams(-1,-1))
                        monthWheel=mw;yearWheel=yw
                    }.also { wheels=it }
                    monthWheel?.value=month.monthValue
                    yearWheel?.value=month.year
                    box.visibility=View.VISIBLE
                } else {
                    val mw=monthWheel;val yw=yearWheel
                    if(wheelsOpen && mw!=null && yw!=null) {
                        mw.clearFocus();yw.clearFocus()
                        month=YearMonth.of(yw.value,mw.value)
                    }
                    wheels?.visibility=View.GONE
                }
                days.visibility=if(open) View.INVISIBLE else View.VISIBLE
                val navVis=if(open) View.GONE else View.VISIBLE
                previous.visibility=navVis;next.visibility=navVis
                done.visibility=if(open) View.VISIBLE else View.GONE
                syncBack(open)
                render()
            }
            closeWheels={ if(wheelsOpen) setWheels(false) }
            previous.setOnClickListener { month=month.minusMonths(1);render() }
            next.setOnClickListener { month=month.plusMonths(1);render() }
            done.setOnClickListener { closeWheels() }
            heading.setOnClickListener { setWheels(!wheelsOpen) }
            navigation.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v:View) {}
                override fun onViewDetachedFromWindow(v:View) { syncBack(false) }
            })
            if(wheels==null) render()
        }

        if(!multiple) {
            dialog=Dialog(context)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val body=LinearLayout(context).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(8),dp(8),dp(8),dp(12))
                contentDescription=title
            }
            card(body)
            dialog.setContentView(body)
            dialog.setCanceledOnTouchOutside(true)
            bindBack(dialog)
            dialog.window?.apply {
                // Liquid-glass card like the reference: the window itself blurs what is behind it (Android 12+); solid card otherwise.
                val blur=ReferenceUi.theme!=AppTheme.LIGHT && !DeviceTier.low && Build.VERSION.SDK_INT>=31 && windowManager.isCrossWindowBlurEnabled
                setBackgroundDrawable(GradientDrawable().apply {
                    cornerRadius=dp(22).toFloat()
                    setColor(if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SURFACE else if(blur) Color.argb(150,46,48,58) else if(ReferenceUi.theme==AppTheme.GLASS) Color.rgb(40,44,66) else ReferenceUi.ELEVATED)
                    setStroke(dp(1),if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SEPARATOR else Color.argb(60,255,255,255))
                })
                if(blur) setBackgroundBlurRadius(dp(28))
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                attributes=attributes.apply { dimAmount=.4f;gravity=Gravity.CENTER }
            }
            dialog.show()
            dialog.window?.setLayout(minOf(dp(360),context.resources.displayMetrics.widthPixels-dp(32)),-2)
            return dialog
        }
        dialog=ReferenceUi.sheet(context,title) { body,_ ->
            val group=ReferenceUi.group(body).apply { setPadding(dp(5),dp(5),dp(5),dp(5)) }
            card(group)
            group.addView(summary)
            val tools=ReferenceUi.group(body)
            ReferenceUi.row(tools,tr("Về tháng hiện tại"),color=ReferenceUi.ACCENT) { month=YearMonth.from(today);render() }
            ReferenceUi.row(tools,tr("Bỏ chọn tất cả"),color=ReferenceUi.MUTED) { chosen.clear();render() }
            render()
        }
        bindBack(dialog)
        ReferenceUi.setDone(dialog,tr("Áp dụng")) {
            onApply(chosen.toSet())
            dialog.dismiss()
        }
        return dialog
    }
}

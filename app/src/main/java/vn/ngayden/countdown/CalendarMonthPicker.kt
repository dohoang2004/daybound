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
        val summary=ReferenceUi.text(context,"",14f,ReferenceUi.MUTED).apply {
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
            val heading=button("",tr("Chọn tháng và năm"),16f).apply {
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
                val day=ReferenceUi.text(context,label,12f,ReferenceUi.MUTED,true)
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
                                Countdown.formatDate(date)+if(active) tr(", đã chọn") else "",16f).apply {
                                tag="calendar_$date"
                                isSelected=active
                                setTextColor(when { active -> ReferenceUi.ON_ACCENT; date==today -> ReferenceUi.ACCENT; else -> ReferenceUi.TEXT })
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
                    val box=wheels ?: ReferenceUi.Wheels(context).apply {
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
                // Solid: ColorOS says it blurs behind windows and then does not, so the words underneath ran through the days.
                setBackgroundDrawable(GradientDrawable().apply {
                    cornerRadius=dp(22).toFloat()
                    setColor(if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SURFACE else if(ReferenceUi.theme==AppTheme.GLASS) Color.rgb(40,44,66) else ReferenceUi.ELEVATED)
                    setStroke(dp(1),if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SEPARATOR else Color.argb(60,255,255,255))
                })
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                attributes=attributes.apply { dimAmount=.4f;gravity=Gravity.CENTER }
            }
            dialog.show()
            dialog.window?.setLayout(minOf(dp(360),context.resources.displayMetrics.widthPixels-dp(32)),-2)
            return dialog
        }
        dialog=ReferenceUi.sheet(context,title) { body,_ ->
            val group=ReferenceUi.lineGroup(body).apply {
                setPadding(dp(5),dp(5),dp(5),dp(5))
                (layoutParams as LinearLayout.LayoutParams).bottomMargin=dp(16)
            }
            card(group)
            group.addView(summary)
            val tools=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(tools,tr("Về tháng hiện tại"),chevron=false,titleColor=ReferenceUi.ACCENT) { month=YearMonth.from(today);render() }
            ReferenceUi.lineRow(tools,tr("Bỏ chọn tất cả"),chevron=false,titleColor=ReferenceUi.MUTED) { chosen.clear();render() }
            render()
        }
        bindBack(dialog)
        ReferenceUi.setDone(dialog) {
            onApply(chosen.toSet())
            dialog.dismiss()
        }
        return dialog
    }

    /** Single-date bottom sheet (3c / Q-74): quick chips, month calendar + wheels, summary, and Cancel–Done bar. */
    fun showBottomSheet(
        context:Context,
        title:String,
        initial:LocalDate,
        lunar:Boolean=false,
        /** Choosing a last day (BL-38): nothing before [from], and the days since then are counted. */
        from:LocalDate?=null,
        onApply:(LocalDate)->Unit
    ):Dialog {
        var selected=initial
        val today=LocalDate.now()
        var month=YearMonth.from(initial)
        fun dp(value:Int)=ReferenceUi.dp(context,value.toFloat())
        fun flatBtn(label:String,description:String=label,size:Float=16f)=Button(context).apply {
            text=label;contentDescription=description;isAllCaps=false;textSize=size
            minimumWidth=0;minWidth=0;minimumHeight=0;minHeight=0;setPadding(0,0,0,0)
            stateListAnimator=null;background=null;setTextColor(ReferenceUi.ACCENT)
        }
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val trackColor=if(isLight) Color.argb(20,30,25,20) else Color.argb(30,255,255,255)
        var wheelsOpen=false
        var closeWheels:()->Unit={}
        lateinit var render:()->Unit
        val quickButtons=mutableListOf<Pair<LocalDate,Button>>()
        val summaryTitle=ReferenceUi.text(context,"",16f,ReferenceUi.TEXT,bold=true).apply {
            tag="date_sheet_summary_title";gravity=Gravity.CENTER
        }
        val summarySub=ReferenceUi.text(context,"",14f,ReferenceUi.MUTED).apply {
            tag="date_sheet_summary_sub";gravity=Gravity.CENTER
        }
        val dialog=ReferenceUi.bottomSheet(context,title,doneLabel=tr("Xong"),onDone={ onApply(selected) }) { body,_ ->
            // Quick date chips.
            val chipRow=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
            val quickPicks=if(from!=null) listOf(from to tr("Một ngày"))+listOf(2,3,4,5).map { from.plusDays(it-1L) to tr("%s ngày",it) }+listOf(from.plusDays(6) to tr("1 tuần"),from.plusDays(13) to tr("2 tuần"))
            else listOf(
                today to tr("Hôm nay"),
                today.plusDays(1) to tr("Ngày mai"),
                today.plusDays(7) to tr("1 tuần"),
                today.plusDays(30) to tr("1 tháng"),
                today.plusDays(100) to tr("100 ngày"),
                today.plusDays(365) to tr("1 năm")
            )
            quickPicks.forEachIndexed { idx,(d,label) ->
                val chip=Button(context).apply {
                    tag="date_quick_$idx";text=label;isAllCaps=false;textSize=14f
                    minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=dp(34) // grows with large text instead of cutting its feet
                    setPadding(dp(14),dp(6),dp(14),dp(6))
                    setOnClickListener {
                        ReferenceUi.press(this)
                        selected=d;month=YearMonth.from(d);render()
                    }
                }
                quickButtons.add(d to chip)
                chipRow.addView(chip,LinearLayout.LayoutParams(-2,-2).apply { if(idx>0) marginStart=dp(8) })
            }
            body.addView(android.widget.HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled=false;clipToPadding=false;isHorizontalFadingEdgeEnabled=true;setFadingEdgeLength(dp(28))
                addView(chipRow)
            },LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(12) })

            val navigation=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
            val heading=flatBtn("",tr("Chọn tháng và năm"),16f).apply {
                typeface=Typeface.create("sans-serif",Typeface.BOLD)
                setTextColor(ReferenceUi.TEXT)
                gravity=Gravity.CENTER_VERTICAL or Gravity.START;setPadding(dp(4),0,0,0)
                maxLines=1;ellipsize=TextUtils.TruncateAt.END
            }
            val previous=flatBtn("‹",tr("Tháng trước"),24f).apply { setTextColor(ReferenceUi.TEXT) }
            val next=flatBtn("›",tr("Tháng sau"),24f).apply { setTextColor(ReferenceUi.TEXT) }
            val wheelDone=flatBtn(tr("Xong"),tr("Xong"),16f).apply {
                tag="calendar_wheel_done"
                typeface=Typeface.create("sans-serif",Typeface.BOLD)
                setPadding(dp(12),0,dp(4),0);visibility=View.GONE
            }
            navigation.addView(heading,LinearLayout.LayoutParams(0,dp(44),1f))
            navigation.addView(previous,LinearLayout.LayoutParams(dp(40),dp(44)))
            navigation.addView(next,LinearLayout.LayoutParams(dp(40),dp(44)))
            navigation.addView(wheelDone,LinearLayout.LayoutParams(-2,dp(44)))
            body.addView(navigation,LinearLayout.LayoutParams(-1,dp(44)))

            val weekdaysHeight=dp(26);val rowHeight=dp(40)
            val days=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
            val weekdays=LinearLayout(context)
            listOf(tr("T2"),tr("T3"),tr("T4"),tr("T5"),tr("T6"),tr("T7"),tr("CN")).forEach { label ->
                val day=ReferenceUi.text(context,label,12f,ReferenceUi.MUTED,true)
                day.gravity=Gravity.CENTER
                weekdays.addView(day,LinearLayout.LayoutParams(0,weekdaysHeight,1f))
            }
            days.addView(weekdays,LinearLayout.LayoutParams(-1,weekdaysHeight))
            val grid=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
            days.addView(grid,LinearLayout.LayoutParams(-1,6*rowHeight))
            val stack=FrameLayout(context).apply { addView(days,FrameLayout.LayoutParams(-1,-1)) }
            body.addView(stack,LinearLayout.LayoutParams(-1,weekdaysHeight+6*rowHeight))

            val daysByDate=mutableMapOf<LocalDate,Button>()
            var displayedMonth:YearMonth?=null
            var previousDate:LocalDate?=null
            fun bindDay(date:LocalDate) {
                val day=daysByDate[date] ?: return
                val active=date==selected
                day.isSelected=active
                day.contentDescription=Countdown.formatDate(date)+if(active) tr(", đã chọn") else ""
                day.typeface=Typeface.create("sans-serif",if(active || date==today) Typeface.BOLD else Typeface.NORMAL)
                day.setTextColor(when { active -> ReferenceUi.ON_ACCENT; date==today -> ReferenceUi.ACCENT; else -> ReferenceUi.TEXT })
                day.isEnabled=from==null || !date.isBefore(from);day.alpha=if(day.isEnabled) 1f else .35f
                day.background=if(from!=null && !active && !date.isBefore(from) && date.isBefore(selected)) ReferenceUi.shape(context,trackColor,19f)
                    else if(active || date==today) ReferenceUi.shape(context,if(active) ReferenceUi.ACCENT else trackColor,19f) else null
            }
            val cells=List(6) {
                val row=LinearLayout(context)
                grid.addView(row,LinearLayout.LayoutParams(-1,rowHeight))
                List(7) {
                    flatBtn("","",16f).apply {
                        row.addView(this,LinearLayout.LayoutParams(0,dp(38),1f).apply { setMargins(dp(1),dp(1),dp(1),dp(1)) })
                    }
                }
            }.flatten()
            var wheels:LinearLayout?=null;var monthWheel:NumberPicker?=null;var yearWheel:NumberPicker?=null
            render={
                quickButtons.forEach { (d,btn) ->
                    val active=d==selected
                    btn.setTextColor(if(active) ReferenceUi.ON_ACCENT else ReferenceUi.TEXT)
                    btn.background=ReferenceUi.shape(context,if(active) ReferenceUi.ACCENT else trackColor,17f)
                }
                heading.text=(if(Lang.english) month.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy",Lang.locale)) else tr("Tháng %s, %s",month.monthValue,month.year))+if(wheelsOpen) "" else "  ›"
                if(wheelsOpen) {
                    if(monthWheel?.value!=month.monthValue) monthWheel?.value=month.monthValue
                    if(yearWheel?.value!=month.year) yearWheel?.value=month.year
                }
                previous.isEnabled=month>YearMonth.of(1900,1)
                next.isEnabled=month<YearMonth.of(2200,12)
                if(displayedMonth!=month) {
                    displayedMonth=month
                    daysByDate.clear()
                    val offset=month.atDay(1).dayOfWeek.value-1
                    cells.forEachIndexed { index,day ->
                        val number=index-offset+1
                        if(number in 1..month.lengthOfMonth()) {
                            val date=month.atDay(number)
                            day.visibility=View.VISIBLE
                            day.tag="calendar_$date"
                            day.text=number.toString()
                            day.setOnClickListener { selected=date;render() }
                            daysByDate[date]=day
                            bindDay(date)
                        } else {
                            day.tag=null
                            day.visibility=View.INVISIBLE
                        }
                    }
                } else {
                    if(from!=null) daysByDate.keys.toList().forEach(::bindDay) else { previousDate?.let(::bindDay);bindDay(selected) }
                }
                previousDate=selected
                summaryTitle.text=Countdown.shortDateWithYear(selected)
                val diff=Countdown.daysUntil(selected)
                val rel=if(from!=null) tr("%s ngày",java.time.temporal.ChronoUnit.DAYS.between(from,selected)+1) else when {
                    diff>0 -> tr("còn %s ngày",diff)
                    diff<0 -> tr("đã %s ngày",-diff)
                    else -> tr("Chính là hôm nay")
                }
                summarySub.text=if(lunar) "$rel · ${Lunar.shortLabel(selected)}" else rel
            }
            fun setWheels(open:Boolean) {
                wheelsOpen=open
                if(open) {
                    val box=wheels ?: ReferenceUi.Wheels(context).apply {
                        val mw=ReferenceUi.wheel(context,1,12,month.monthValue).apply { displayedValues=Array(12) { if(Lang.english) java.time.Month.of(it+1).getDisplayName(java.time.format.TextStyle.FULL,Lang.locale) else tr("Tháng %s",it+1) } }
                        val yw=ReferenceUi.wheel(context,1900,2200,month.year)
                        val update=NumberPicker.OnValueChangeListener { _,_,_ -> month=YearMonth.of(yw.value,mw.value);render() }
                        mw.setOnValueChangedListener(update);yw.setOnValueChangedListener(update)
                        addView(mw,LinearLayout.LayoutParams(0,-1,1.3f));addView(yw,LinearLayout.LayoutParams(0,-1,1f))
                        visibility=View.GONE
                        stack.addView(this,FrameLayout.LayoutParams(-1,-1))
                        monthWheel=mw;yearWheel=yw
                    }.also { wheels=it }
                    monthWheel?.value=month.monthValue;yearWheel?.value=month.year
                    box.visibility=View.VISIBLE
                } else {
                    val mw=monthWheel;val yw=yearWheel
                    if(mw!=null && yw!=null) { mw.clearFocus();yw.clearFocus();month=YearMonth.of(yw.value,mw.value) }
                    wheels?.visibility=View.GONE
                }
                days.visibility=if(open) View.INVISIBLE else View.VISIBLE
                val navVis=if(open) View.GONE else View.VISIBLE
                previous.visibility=navVis;next.visibility=navVis
                wheelDone.visibility=if(open) View.VISIBLE else View.GONE
                render()
            }
            closeWheels={ if(wheelsOpen) setWheels(false) }
            previous.setOnClickListener { month=month.minusMonths(1);render() }
            next.setOnClickListener { month=month.plusMonths(1);render() }
            wheelDone.setOnClickListener { closeWheels() }
            heading.setOnClickListener { setWheels(!wheelsOpen) }
            render()

            body.addView(summaryTitle,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(10) })
            body.addView(summarySub,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(2);bottomMargin=dp(4) })
        }
        dialog.setOnKeyListener { _,keyCode,event ->
            if(keyCode==KeyEvent.KEYCODE_BACK && wheelsOpen) {
                if(event.action==KeyEvent.ACTION_UP && !event.isCanceled) closeWheels()
                true
            } else false
        }
        return dialog
    }
}

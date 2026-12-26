package vn.ngayden.countdown

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Q-231: a home with few days offers the next three of the year, one tap each. It leaves by itself once there are [ENOUGH] days. */
internal object HomeSoon {
    const val ENOUGH=4
    /** Days people count to. The others stay under "Ngày lễ" in the form. */
    private val KEYS=setOf("tet_duong","tet_am","valentine","quoc_te_phu_nu","gio_to","giai_phong","thieu_nhi","quoc_khanh","trung_thu","phu_nu_vn","nha_giao","giang_sinh")

    /** Without the days that are there already, by date: a holiday typed by hand has another name. */
    fun picks(events:List<Event>,today:LocalDate=LocalDate.now()):List<Pair<QuickPick,LocalDate>> {
        if(events.size>=ENOUGH) return emptyList()
        val there=events.mapTo(hashSetOf()) { Countdown.occurrence(it).date }
        return QuickPicks.all.filter { it.key in KEYS }.map { it to QuickPicks.nextDate(it,today) }.filter { (_,day) -> day>today && day !in there }.sortedBy { it.second }.take(3)
    }

    /** The button after the tap: filled, with a tick. */
    fun done(face:ImageView) {
        face.background=ReferenceUi.shape(face.context,ReferenceUi.ACCENT,ReferenceUi.ROUND)
        face.setImageDrawable(ReferenceUi.tintedLineDrawable(face.context,R.drawable.ic_line_tick,ReferenceUi.ON_ACCENT))
    }

    /** [inset] is where the names above begin. [add] gets the button, so that it can answer before the list changes. */
    fun view(context:Context,picks:List<Pair<QuickPick,LocalDate>>,inset:Float,today:LocalDate=LocalDate.now(),hide:()->Unit,open:(QuickPick)->Unit,add:(QuickPick,ImageView)->Unit)=LinearLayout(context).apply {
        fun dp(n:Float)=ReferenceUi.dp(context,n)
        fun round(icon:Int,tint:Int,label:String,side:Float,name:String,on:(ImageView)->Unit)=FrameLayout(context).apply {
            tag=name;contentDescription=label;isClickable=true;isFocusable=true
            val face=ImageView(context).apply {
                setImageDrawable(ReferenceUi.tintedLineDrawable(context,icon,tint));scaleType=ImageView.ScaleType.CENTER_INSIDE;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if(side>30f) { background=ReferenceUi.shape(context,ReferenceUi.QUIET,ReferenceUi.ROUND);dp(8f).let { setPadding(it,it,it,it) } }
            }
            addView(face,FrameLayout.LayoutParams(dp(side),dp(side),Gravity.CENTER))
            setOnClickListener { ReferenceUi.press(this);on(face) }
        }
        tag="home_soon";orientation=LinearLayout.VERTICAL
        val close=round(R.drawable.ic_line_x,ReferenceUi.MUTED,tr("Ẩn gợi ý"),16f,"home_soon_hide") { hide() }
        ReferenceUi.lineSection(this,tr("SẮP TỚI TRONG NĂM"),topDp=0f).apply {
            setPadding(dp(inset),0,0,0);addView(close,LinearLayout.LayoutParams(dp(48f),dp(48f)))
        }
        picks.forEachIndexed { i,(pick,day) ->
            val left=ChronoUnit.DAYS.between(today,day)
            if(i>0) addView(View(context).apply { setBackgroundColor(ReferenceUi.LINE_DIVIDER) },LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(inset);marginEnd=dp(4f) })
            addView(LinearLayout(context).apply {
                tag="home_soon_${pick.key}";gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(60f);setPadding(dp(inset),dp(4f),0,dp(4f));isClickable=true;isFocusable=true
                contentDescription="${pick.label}, $left ${Lang.unit(CountUnit.DAYS,left)}"
                val sub=Countdown.shortDate(day)+(if(pick.lunar) " · "+Lunar.shortLabel(day) else "")
                addView(LinearLayout(context).apply {
                    orientation=LinearLayout.VERTICAL
                    addView(ReferenceUi.text(context,pick.label,16f,ReferenceUi.TEXT).apply { typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL);maxLines=2 })
                    addView(ReferenceUi.text(context,sub,12f,ReferenceUi.MUTED),LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4f) })
                },LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8f) })
                addView(ReferenceUi.text(context,left.toString(),28f,ReferenceUi.TEXT).apply {
                    typeface=if(ReferenceUi.theme==AppTheme.LIGHT) DawnArt.lightTypeface else DawnArt.thinNumberTypeface;fontFeatureSettings="tnum";letterSpacing=-.025f;maxLines=1
                })
                addView(ReferenceUi.text(context,Lang.unit(CountUnit.DAYS,left),12f,ReferenceUi.MUTED).apply { maxLines=1;setPadding(dp(4f),dp(8f),dp(4f),0) })
                addView(round(R.drawable.ic_line_plus,ReferenceUi.TEXT,tr("Thêm %s",pick.label),34f,"home_soon_add_${pick.key}") { add(pick,it) },LinearLayout.LayoutParams(dp(48f),dp(48f)))
                setOnClickListener { ReferenceUi.press(this);open(pick) }
            },LinearLayout.LayoutParams(-1,-2))
        }
    }
}

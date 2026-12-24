package vn.ngayden.countdown

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Button
import android.widget.LinearLayout
import java.time.LocalDate

/** Q-210: the first minute of someone new. One question, one real day, then the widget the app is about. Phones that had the app before never see it. */
object Welcome {
    /** Tests open the app hundreds of times on an empty phone. */
    var on=true
    private const val STEP="welcome"
    private fun prefs(context:Context)=context.applicationContext.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
    private fun step(context:Context,to:String) { prefs(context).edit().putString(STEP,to).apply() }
    private val keys=listOf("tet_am","birthday","exam","trip","anniversary")

    /** What the picked line becomes. Only Tết is complete by itself; the others go through the form. */
    internal fun event(blank:Event,key:String,today:LocalDate=LocalDate.now()):Event=QuickPicks.applyTo(blank,QuickPicks.all.first { it.key==key },today).let {
        if(key=="anniversary") it.copy(title=tr("Bên nhau"),date=today,after=AfterPolicy.FIRST_DAY) else it
    }
    /** Asks at the right moment; true when a sheet came up. */
    fun next(activity:Activity,store:EventStore,saved:()->Unit):Boolean {
        if(!on || activity.isFinishing || activity.isDestroyed) return false
        return when(prefs(activity).getString(STEP,"")) {
            "new" -> { ask(activity,store,saved);true }
            "picked" -> if(store.placeholder()) false else { step(activity,"done");offerWidget(activity) }
            else -> false
        }
    }
    private fun ask(activity:Activity,store:EventStore,saved:()->Unit) {
        step(activity,"picked")
        fun form(event:Event?) = activity.startActivity(Intent(activity,EventEditorActivity::class.java).apply { if(event!=null) putExtra("prefill_event",EventCodec.encode(event).toString()) })
        ReferenceUi.bottomSheet(activity,tr("Bạn đang chờ ngày nào?"),tr("Ngày khác"),onDone={ form(null) }) { body,dialog ->
            val group=ReferenceUi.lineGroup(body);val today=LocalDate.now()
            for(key in keys) {
                val pick=QuickPicks.all.first { it.key==key }
                val icon=when(key) { "tet_am" -> R.drawable.ic_line_moon;"birthday" -> R.drawable.ic_line_star;"exam" -> R.drawable.ic_line_doc;"trip" -> R.drawable.ic_line_pin;else -> R.drawable.ic_line_flag }
                val days=if(key=="tet_am") java.time.temporal.ChronoUnit.DAYS.between(today,QuickPicks.nextDate(pick,today)) else -1L
                ReferenceUi.lineRow(group,if(key=="anniversary") tr("Ngày của hai người") else pick.label,if(days>=0L) tr("còn %s ngày",days) else "",icon) {
                    val event=event(store.newEvent(),key,today)
                    if(key=="tet_am") { store.save(event);saved() } else form(event)
                    dialog.dismiss()
                }.tag="welcome_$key"
            }
            dialog.window?.decorView?.findViewWithTag<Button>("sheet_cancel")?.text=tr("Để sau")
            (group.layoutParams as LinearLayout.LayoutParams).bottomMargin=ReferenceUi.dp(activity,8f)
        }
    }
    private fun offerWidget(activity:Activity):Boolean {
        val manager=AppWidgetManager.getInstance(activity)
        if(!manager.isRequestPinAppWidgetSupported || WidgetEngine.active(activity).isNotEmpty()) return false
        ReferenceUi.confirm(activity,tr("Đặt ra màn hình chính?"),tr("Liếc là thấy còn mấy ngày, không cần mở app. Muốn cỡ khác thì vào trang Widget."),tr("Thêm widget"),false) {
            manager.requestPinAppWidget(ComponentName(activity,Widget2x2::class.java),null,null)
        }
        return true
    }
}

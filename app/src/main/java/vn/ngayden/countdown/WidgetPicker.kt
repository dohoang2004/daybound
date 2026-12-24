package vn.ngayden.countdown

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** Q-211: the size is picked by looking. Every widget is drawn with the person's own days, all at one scale; a tap hands it to the launcher. */
object WidgetPicker {
    /** By shape: flat, square, tall. */
    private val shapes=listOf(
        listOf(WidgetPreset.SMALL_BAR,WidgetPreset.BAR,WidgetPreset.MEDIUM),
        listOf(WidgetPreset.SQUARE,WidgetPreset.LARGE_SQUARE,WidgetPreset.DASHBOARD),
        listOf(WidgetPreset.TALL,WidgetPreset.LARGE_TALL,WidgetPreset.TASKS))

    fun show(activity:Activity,title:String,later:String=tr("Hủy")) {
        val store=EventStore(activity);val config=store.defaultWidgetConfig()
        val visible=store.events().filter { Countdown.visible(it) }
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        val metrics=activity.resources.displayMetrics
        val column=((metrics.widthPixels/metrics.density-36f)/3f).coerceAtMost(132f)
        // The widest is four cells of 72dp less the gap.
        val scale=(column-10f)/272f
        ReferenceUi.bottomSheet(activity,title,onDone={}) { body,dialog ->
            body.addView(ReferenceUi.text(activity,tr("Chạm để đặt. Sau này kéo giãn được."),15f,ReferenceUi.MUTED).apply { gravity=Gravity.CENTER },
                LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(14f) })
            for(kinds in shapes) {
                val row=LinearLayout(activity).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM }
                for(kind in kinds) row.addView(tile(activity,store,visible,config,kind,scale) { dialog.dismiss();pin(activity,kind) },LinearLayout.LayoutParams(0,-2,1f))
                body.addView(row,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(12f) })
            }
            // A tap is the answer, so there is nothing to confirm.
            dialog.window?.decorView?.apply {
                findViewWithTag<View>("sheet_done")?.visibility=View.GONE
                findViewWithTag<Button>("sheet_cancel")?.apply { text=later;(layoutParams as LinearLayout.LayoutParams).marginEnd=0 }
            }
        }
    }
    private fun tile(activity:Activity,store:EventStore,visible:List<Event>,config:WidgetConfig,kind:WidgetPreset,scale:Float,onPick:()->Unit):View {
        val tasks=kind==WidgetPreset.TASKS;val size=WidgetEngine.sizes(Bundle.EMPTY,kind).first()
        val events=store.selectedEvents(0,visible,tasks).let { if(tasks) it else WidgetEngine.withTasks(it,config) }
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        val image=ImageView(activity).apply { scaleType=ImageView.ScaleType.FIT_XY;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        image.post {
            if(!activity.isDestroyed && !activity.isFinishing) ArtworkQueue.preview(image) {
                if(tasks) TaskWidget.render(events,size.width,size.height,config,activity,PIXELS) else WidgetRenderer.render(events,size.width,size.height,config,activity,maxPixels=PIXELS)
            }
        }
        val frame=FrameLayout(activity).apply {
            // Glass needs something behind it to be seen.
            if(config.seeThrough()) { val p=dp(3f);setPadding(p,p,p,p);background=ReferenceUi.wallpaper(activity,9f) }
            addView(image,FrameLayout.LayoutParams(dp(size.width*scale),dp(size.height*scale)))
        }
        return LinearLayout(activity).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;tag="pick_${kind.name}"
            contentDescription=kind.label;isClickable=true;isFocusable=true;setPadding(0,dp(4f),0,dp(4f))
            addView(frame,LinearLayout.LayoutParams(-2,-2))
            addView(ReferenceUi.text(activity,kind.label,14f,ReferenceUi.TEXT).apply { gravity=Gravity.CENTER;maxLines=2;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(7f) })
            setOnClickListener { ReferenceUi.press(it);onPick() }
        }
    }
    private fun pin(activity:Activity,kind:WidgetPreset) { AppWidgetManager.getInstance(activity).requestPinAppWidget(ComponentName(activity,kind.provider),null,null) }
    private const val PIXELS=140_000
}

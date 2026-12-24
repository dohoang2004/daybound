package vn.ngayden.countdown

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

object AppAppearance {
    private class Icon(val vi:String,val art:Int,vararg val aliases:String)
    /**
     * Q-64: one mark, ten materials. The picker turns on the first alias. The others only stay so that a phone that
     * chose them in an older version keeps its launcher icon after updating.
     */
    private val icons=listOf(
        Icon("Nhật thực",R.drawable.icon_eclipse,"LauncherDefault","LauncherEclipse"),
        Icon("Bình minh",R.drawable.icon_sunrise,"LauncherSun","LauncherRose","LauncherSunset"),
        Icon("Poster",R.drawable.icon_poster,"LauncherRainbow"),
        Icon("Con tem",R.drawable.icon_stamp,"LauncherStamp"),
        Icon("Vệt sáng",R.drawable.icon_flutes,"LauncherOcean","LauncherForest"),
        Icon("Trời sao",R.drawable.icon_stars,"LauncherNight"),
        Icon("Dấu bưu điện",R.drawable.icon_postmark,"LauncherGold"),
        Icon("Tối giản đen",R.drawable.icon_black,"LauncherGraphite"),
        Icon("Tối giản trắng",R.drawable.icon_white,"LauncherPaper"),
        Icon("Kính",R.drawable.icon_glass,"LauncherPurpleCheck")
    )
    internal val aliases=icons.flatMap { it.aliases.toList() }
    internal val labels get()=icons.map { tr(it.vi) }
    private fun component(context:Context,alias:String)=ComponentName(context,"${context.packageName}.$alias")
    private var chosen=-1
    private fun active(context:Context):Int=icons.indexOfFirst { icon -> icon.aliases.any { alias ->
        val state=context.packageManager.getComponentEnabledSetting(component(context,alias))
        state==PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (state==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias==aliases.first())
    } }.coerceAtLeast(0)
    fun selected(context:Context):Int=if(chosen>=0) chosen else active(context)
    /** Android closes the app when the alias it was opened from is turned off, so the change waits for [commit]. */
    fun choose(index:Int) { chosen=index }
    /** Called when the app leaves the screen. Not while a file picker or share sheet of another app covers it: the app is coming back. */
    fun commit(context:Context) {
        val index=chosen
        if(index<0) return
        val tasks=context.getSystemService(android.app.ActivityManager::class.java)?.appTasks.orEmpty()
        if(tasks.any { task -> runCatching { task.taskInfo.topActivity }.getOrNull()?.let { it.packageName!=context.packageName }==true }) return
        chosen=-1
        if(index==active(context)) return
        // The real MainActivity stays enabled; only launcher aliases change.
        val next=icons[index].aliases.first();val manager=context.packageManager
        manager.setComponentEnabledSetting(component(context,next),PackageManager.COMPONENT_ENABLED_STATE_ENABLED,PackageManager.DONT_KILL_APP)
        aliases.filter { it!=next }.forEach { manager.setComponentEnabledSetting(component(context,it),PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP) }
    }
    internal fun art(index:Int)=icons[index].art
    internal fun tile(context:Context,index:Int,ringed:Boolean=false)=IconTileView(context,ringed).also { it.art=art(index) }
    /** Q-63: a grid with a piece of home screen on top. Trying an icon keeps the grid open; "Xong" closes it. */
    fun showIcons(activity:Activity,anchor:View,onSelected:(Int)->Unit={}) {
        fun dp(value:Float)=ReferenceUi.dp(activity,value)
        val names=labels
        ReferenceUi.choicePopup(activity,anchor,270f,540f) { popup ->
            LinearLayout(activity).apply {
                orientation=LinearLayout.VERTICAL;tag="app_icon_grid"
                setPadding(dp(10f),dp(10f),dp(10f),dp(10f))
                val live=tile(activity,selected(activity))
                addView(homeScreen(activity,live),LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(10f) })
                val cells=mutableListOf<LinearLayout>()
                fun show(index:Int) {
                    live.art=icons[index].art
                    cells.forEachIndexed { i,cell ->
                        cell.isSelected=i==index
                        (cell.getChildAt(1) as TextView).setTextColor(if(i==index) ReferenceUi.TEXT else ReferenceUi.MUTED)
                    }
                }
                icons.indices.chunked(3).forEach { indices ->
                    val row=LinearLayout(activity)
                    for(col in 0 until 3) {
                        val index=indices.getOrNull(col)
                        if(index==null) { row.addView(View(activity),LinearLayout.LayoutParams(0,1,1f));continue }
                        val cell=LinearLayout(activity).apply {
                            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;isFocusable=true
                            tag="app_icon_$index";contentDescription=names[index]
                            addView(tile(activity,index,ringed=true),LinearLayout.LayoutParams(dp(62f),dp(62f)))
                            addView(ReferenceUi.text(activity,names[index],12f,ReferenceUi.MUTED).apply {
                                gravity=Gravity.CENTER;maxLines=2;ellipsize=TextUtils.TruncateAt.END
                                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            },LinearLayout.LayoutParams(-1,-2))
                            setOnClickListener {
                                ReferenceUi.press(this)
                                choose(index);show(index);onSelected(index)
                            }
                        }
                        cells+=cell
                        row.addView(cell,LinearLayout.LayoutParams(0,-2,1f))
                    }
                    addView(row,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8f) })
                }
                show(selected(activity))
                addView(ReferenceUi.text(activity,tr("Xong"),14f,ReferenceUi.ON_ACCENT,true).apply {
                    gravity=Gravity.CENTER;background=ReferenceUi.shape(activity,ReferenceUi.ACCENT,12f);tag="app_icon_done"
                    isFocusable=true
                    setOnClickListener {
                        popup.dismiss()
                        if(selected(activity)!=active(activity)) Toast.makeText(activity,tr("Biểu tượng mới hiện khi bạn ra màn hình chính."),Toast.LENGTH_SHORT).show()
                    }
                },LinearLayout.LayoutParams(-1,dp(44f)).apply { topMargin=dp(2f) })
            }
        }
    }
    private fun homeScreen(context:Context,live:IconTileView)=LinearLayout(context).apply {
        fun dp(value:Float)=ReferenceUi.dp(context,value)
        val day=ReferenceUi.theme==AppTheme.LIGHT
        background=GradientDrawable(GradientDrawable.Orientation.TL_BR,
            if(day) intArrayOf(0xFF9CC0EE.toInt(),0xFFE8EEF7.toInt(),0xFFF5B996.toInt()) else intArrayOf(0xFF3B4F9A.toInt(),0xFF1B1D2E.toInt(),0xFF8A4569.toInt())).apply { cornerRadius=dp(16f).toFloat() }
        setPadding(dp(6f),dp(14f),dp(6f),dp(10f))
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        repeat(3) { addView(LinearLayout(context).apply {
            gravity=Gravity.CENTER_HORIZONTAL
            addView(View(context).apply { background=ReferenceUi.shape(context,0x26FFFFFF,12f) },LinearLayout.LayoutParams(dp(44f),dp(44f)))
        },LinearLayout.LayoutParams(0,-2,1f)) }
        addView(LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
            addView(live,LinearLayout.LayoutParams(dp(44f),dp(44f)))
            addView(ReferenceUi.text(context,"Daybound",12f,if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.TEXT else Color.WHITE).apply { setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,12f);maxLines=1;if(ReferenceUi.theme!=AppTheme.LIGHT) setShadowLayer(dp(2f).toFloat(),0f,dp(1f).toFloat(),0x80000000.toInt()) },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(4f) })
        },LinearLayout.LayoutParams(0,-2,1f))
    }
}

/** An app icon as a launcher shows it: the middle 72 of its 108dp, rounded. [ringed] leaves room for the selection ring. */
internal class IconTileView(context:Context,private val ringed:Boolean):View(context) {
    private var picture:Bitmap?=null
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box=RectF()
    var art=0
        set(value) {
            if(field==value) return
            field=value
            ArtworkQueue.worker.execute {
                val icon=runCatching { BitmapFactory.decodeResource(resources,value,BitmapFactory.Options().apply { inScaled=false }) }.getOrNull()
                post { if(art==value) { picture=icon;invalidate() } }
            }
        }
    override fun onDraw(canvas:Canvas) {
        val icon=picture ?: return
        val d=resources.displayMetrics.density;val gap=if(ringed) 5f*d else 0f
        box.set(gap,gap,width-gap,height-gap)
        val r=box.width()*.25f;val scale=box.width()*1.5f/icon.width
        paint.style=Paint.Style.FILL
        paint.shader=BitmapShader(icon,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(scale,scale);postTranslate(box.left-box.width()*.25f,box.top-box.height()*.25f) })
        }
        canvas.drawRoundRect(box,r,r,paint)
        // A white icon on a white sheet still has an edge.
        paint.shader=null;paint.style=Paint.Style.STROKE;paint.strokeWidth=d;paint.color=ReferenceUi.SEPARATOR
        canvas.drawRoundRect(box,r,r,paint)
        paint.shader=null
        // [isSelected] comes from the cell, which passes it on to its children.
        if(ringed && isSelected) {
            paint.style=Paint.Style.STROKE;paint.strokeWidth=2f*d;paint.color=ReferenceUi.ACCENT
            box.set(d,d,width-d,height-d)
            canvas.drawRoundRect(box,r+4f*d,r+4f*d,paint)
        }
    }
}

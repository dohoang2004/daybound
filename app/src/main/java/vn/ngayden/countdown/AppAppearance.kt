package vn.ngayden.countdown

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

object AppAppearance {
    internal val aliases=listOf(
        "LauncherDefault","LauncherOcean","LauncherNight","LauncherRose",
        "LauncherRainbow","LauncherSunset","LauncherForest","LauncherSun",
        "LauncherGraphite","LauncherGold","LauncherPaper","LauncherPurpleCheck",
        "LauncherEclipse","LauncherStamp"
    )
    internal val mipmaps=listOf(
        R.mipmap.ic_launcher,R.mipmap.ic_launcher_ocean,R.mipmap.ic_launcher_night,R.mipmap.ic_launcher_rose,
        R.mipmap.ic_launcher_rainbow,R.mipmap.ic_launcher_sunset,R.mipmap.ic_launcher_forest,R.mipmap.ic_launcher_sun,
        R.mipmap.ic_launcher_graphite,R.mipmap.ic_launcher_gold,R.mipmap.ic_launcher_paper,R.mipmap.ic_launcher_purple_check,
        R.mipmap.ic_launcher_eclipse,R.mipmap.ic_launcher_stamp
    )
    internal val labels get()=listOf(
        tr("Mặc định"),tr("Đại dương"),tr("Nửa đêm"),tr("Hồng san hô"),
        tr("Cầu vồng"),tr("Hoàng hôn"),tr("Rừng"),tr("Nắng"),
        tr("Than chì"),tr("Vàng kim"),tr("Giấy trắng"),tr("Ca rô tím"),
        tr("Nhật thực"),tr("Tem")
    )
    fun applyAlias(activity:Activity,aliasName:String):Boolean {
        val index=aliases.indexOf(aliasName)
        if(index<0) return false
        val manager=activity.packageManager
        // The real MainActivity stays enabled; only launcher aliases change.
        manager.setComponentEnabledSetting(ComponentName(activity,"${activity.packageName}.${aliases[index]}"),PackageManager.COMPONENT_ENABLED_STATE_ENABLED,PackageManager.DONT_KILL_APP)
        aliases.filterIndexed { i,_ -> i!=index }.forEach { name -> manager.setComponentEnabledSetting(ComponentName(activity,"${activity.packageName}.$name"),PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP) }
        return true
    }
    fun selected(activity:Activity):Int=aliases.indexOfFirst { alias ->
        val state=activity.packageManager.getComponentEnabledSetting(ComponentName(activity,"${activity.packageName}.$alias"))
        state==PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (state==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias==aliases.first())
    }.coerceAtLeast(0)
    fun showIcons(activity:Activity) {
        ReferenceUi.sheet(activity,tr("Biểu tượng ứng dụng")) { body,_ ->
            val names=labels
            var current=selected(activity)
            val gapH=ReferenceUi.dp(activity,15f)
            val gapV=ReferenceUi.dp(activity,16f)
            val cells=mutableListOf<Triple<LinearLayout,IconTileView,TextView>>()
            fun syncSelection() {
                cells.forEachIndexed { i,(cell,tile,caption) ->
                    val active=i==current
                    cell.isSelected=active
                    tile.isSelected=active
                    tile.invalidate()
                    caption.setTextColor(if(active) ReferenceUi.TEXT else ReferenceUi.MUTED)
                }
            }
            aliases.indices.chunked(3).forEachIndexed { rowIndex,indices ->
                val row=LinearLayout(activity).apply { orientation=LinearLayout.HORIZONTAL }
                for(col in 0 until 3) {
                    val index=indices.getOrNull(col)
                    if(index==null) {
                        row.addView(View(activity),LinearLayout.LayoutParams(0,1,1f).apply { if(col>0) marginStart=gapH })
                        continue
                    }
                    val cell=LinearLayout(activity).apply {
                        orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
                        isClickable=true;isFocusable=true
                        tag="app_icon_${aliases[index]}"
                        contentDescription=names[index]
                    }
                    val tile=IconTileView(activity,mipmaps[index])
                    val caption=ReferenceUi.text(activity,names[index],12f,ReferenceUi.MUTED).apply {
                        gravity=Gravity.CENTER;maxLines=1;ellipsize=TextUtils.TruncateAt.END
                        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                    cell.addView(tile,LinearLayout.LayoutParams(-1,-2))
                    cell.addView(caption,LinearLayout.LayoutParams(-1,-2).apply { topMargin=ReferenceUi.dp(activity,6f) })
                    cell.setOnClickListener {
                        ReferenceUi.press(cell)
                        current=index
                        syncSelection()
                        applyAlias(activity,aliases[index])
                        Toast.makeText(activity,tr("Đã đổi biểu tượng. Launcher có thể cần một lúc để cập nhật."),Toast.LENGTH_SHORT).show()
                    }
                    cells.add(Triple(cell,tile,caption))
                    row.addView(cell,LinearLayout.LayoutParams(0,-2,1f).apply { if(col>0) marginStart=gapH })
                }
                body.addView(row,LinearLayout.LayoutParams(-1,-2).apply { if(rowIndex>0) topMargin=gapV })
            }
            syncSelection()
        }
    }
}

private class IconTileView(context:Context,mipmapRes:Int):View(context) {
    private val drawable=context.getDrawable(mipmapRes)?.mutate()
    private val clipPath=Path()
    private val strokePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private val rect=RectF()
    private val inner=RectF()

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val size=MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(size,size)
    }

    override fun onDraw(canvas:Canvas) {
        val s=minOf(width,height).toFloat();if(s<=0f) return
        val d=resources.displayMetrics.density
        val border=3f*d
        val inset=border+2f*d
        inner.set(inset,inset,s-inset,s-inset)
        val innerR=inner.width()*.22f
        canvas.save()
        clipPath.reset();clipPath.addRoundRect(inner,innerR,innerR,Path.Direction.CW)
        canvas.clipPath(clipPath)
        val icon=drawable
        if(icon is AdaptiveIconDrawable) {
            // Adaptive layers are 108dp for a 72dp viewport: expand by 25% on each side so the safe zone fills the tile.
            val padX=inner.width()*.25f;val padY=inner.height()*.25f
            val l=(inner.left-padX).roundToInt();val t=(inner.top-padY).roundToInt()
            val r=(inner.right+padX).roundToInt();val b=(inner.bottom+padY).roundToInt()
            icon.background?.apply { setBounds(l,t,r,b);draw(canvas) }
            icon.foreground?.apply { setBounds(l,t,r,b);draw(canvas) }
        } else if(icon!=null) {
            icon.setBounds(inner.left.roundToInt(),inner.top.roundToInt(),inner.right.roundToInt(),inner.bottom.roundToInt())
            icon.draw(canvas)
        }
        canvas.restore()
        if(isSelected) {
            strokePaint.strokeWidth=border;strokePaint.color=ReferenceUi.TEXT
            rect.set(border/2,border/2,s-border/2,s-border/2)
            val outerR=innerR+(inset-border/2)
            canvas.drawRoundRect(rect,outerR,outerR,strokePaint)
        } else {
            strokePaint.strokeWidth=d;strokePaint.color=if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SEPARATOR else Color.argb(42,255,255,255)
            canvas.drawRoundRect(inner,innerR,innerR,strokePaint)
        }
    }
}

package vn.ngayden.countdown

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.SizeF
import android.util.TypedValue
import java.time.Clock
import kotlin.math.*

object WidgetRenderer {
    const val MAX_BITMAP_PIXELS=600000
    const val MIN_TEXT_SP=12f
    const val SEPARATOR_GAP=10f
    internal fun outerMargin(w:Float,h:Float):Float=when {
        w>=240f && h>=100f -> 16f
        w>=150f && h>=120f -> 14f
        w>=120f && h>=120f -> 12f
        else -> (min(w,h)*.10f).coerceIn(8f,12f)
    }
    internal fun separatorGap(w:Float):Float=if(w<150f) 8f else SEPARATOR_GAP
    internal fun minTextSize(context:Context?=null):Float {
        val dm=context?.resources?.displayMetrics ?: return MIN_TEXT_SP
        val scaled=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,MIN_TEXT_SP,dm)/dm.density
        return scaled.coerceAtLeast(MIN_TEXT_SP)
    }
    private fun footerReserve(minText:Float,w:Float=128f,h:Float=128f):Float=max(22f,textHeight(minText)+outerMargin(w,h))
    private fun isCompactCell(w:Float,h:Float):Boolean =
        (w>=80f && h<=68f) || (h<96f && w/h>=1.9f) || (w>=140f && h<=118f && w/h>=1.25f)
    private fun cellFitsMinimum(w:Float,h:Float,minText:Float):Boolean {
        val compact=isCompactCell(w,h)
        val titleH=textHeight(minText,true)
        val labelH=textHeight(minText,false)
        val minNumberH=max(digitHeight("0",minText),minText*1.1f)
        return if(compact) {
            val padX=if(w<80f) 6f else if(w<=110f) 8f else (w*.085f).coerceIn(10f,17f)
            val padY=(h*.12f).coerceIn(6f,10f)
            val minW=padX*2+minText*3.8f+5f+minText*2.4f
            val minH=padY*2+max(titleH,labelH+2f+minNumberH)
            w>=minW && h>=minH
        } else {
            val padX=if(w<80f) 6f else (w*.09f).coerceIn(10f,23f)
            val padY=(h*.065f).coerceIn(6f,20f)
            val minW=padX*2+minText*4.5f
            val minH=padY*2+titleH+3f+labelH+2f+minNumberH
            w>=minW && h>=minH
        }
    }
    data class Palette(val name:String,val start:Int,val end:Int)
    val palettes=listOf(
        // Same hue order as earlier releases (stored as an index), brightened to the reference's vivid gradients.
        Palette("Đại dương",Color.rgb(64,156,255),Color.rgb(88,86,214)),Palette("Ngọc lam",Color.rgb(70,200,110),Color.rgb(64,200,224)),
        Palette("Hoàng hôn",Color.rgb(232,48,92),Color.rgb(240,72,58)),Palette("Tử đinh hương",Color.rgb(112,134,255),Color.rgb(176,92,240)),
        Palette("Hổ phách",Color.rgb(240,82,40),Color.rgb(250,186,56)),Palette("Đêm",Color.rgb(58,58,64),Color.rgb(28,28,32)),
        Palette("Đào",Color.rgb(255,154,139),Color.rgb(255,106,136)),Palette("Bạc hà",Color.rgb(67,233,123),Color.rgb(56,249,215)),
        Palette("Bầu trời",Color.rgb(79,172,254),Color.rgb(0,242,254)),Palette("Hồng phấn",Color.rgb(247,140,160),Color.rgb(249,116,143)),
        Palette("Rừng",Color.rgb(19,78,94),Color.rgb(113,178,128)),Palette("Than chì",Color.rgb(67,67,67),Color.rgb(0,0,0)),
        Palette("Kem nâu",Color.rgb(245,239,230),Color.rgb(217,194,167)),Palette("Cực quang",Color.rgb(11,26,58),Color.rgb(47,216,160)),
        Palette("Neon",Color.rgb(255,46,147),Color.rgb(123,47,247)),Palette("Oải hương",Color.rgb(232,223,245),Color.rgb(195,177,225)),
        Palette("Đất nung",Color.rgb(224,122,95),Color.rgb(156,74,47)),Palette("Rêu",Color.rgb(91,123,74),Color.rgb(47,74,42)),
        Palette("Mận",Color.rgb(142,44,90),Color.rgb(74,18,56)),Palette("Băng",Color.rgb(224,247,255),Color.rgb(143,211,244)),
        Palette("Nắng",Color.rgb(255,214,10),Color.rgb(255,149,0)),Palette("Biển sâu",Color.rgb(30,60,114),Color.rgb(42,82,152)),
        Palette("Chanh",Color.rgb(166,226,46),Color.rgb(86,171,47)),
        Palette("Bình minh",DawnArt.ACCENT_SOLID,DawnArt.BLUE))
    /** Index of the procedural Dawn stamp palette appended at the end so existing 0..22 indices never shift. */
    const val DAWN_PALETTE_INDEX=23
    fun isDawnPalette(e:Event):Boolean = e.palette==DAWN_PALETTE_INDEX && e.colorStart==null && e.colorEnd==null && e.colorMid==null
    /** Near-duplicate indices hidden from the picker while kept in [palettes] so existing events keep rendering identically. */
    val HIDDEN_PALETTES=setOf(7,9,11)
    /** [scene], [glass] and [sceneLayout]: a poster widget drawn as one place in the landscape (Q-153, Q-255..Q-257, Q-263). */
    data class Plan(val slots:List<Slot>,val style:WidgetStyle,val hidden:Int,val footer:RectF?,val scene:WidgetScenes.Scene?=null,val glass:Int=0,val sceneLayout:WidgetScenes.SceneLayout?=null,val timelineEvents:List<Event> = emptyList()) {
        val label get()=sceneLayout?.label ?: scene?.takeIf { it!=WidgetScenes.Scene.LAND && it!=WidgetScenes.Scene.CARDS }?.label ?: style.label
        val count get()=slots.size
    }
    enum class Role { FEATURE,COMPACT }
    data class Slot(val event:Event,val x:Float,val y:Float,val w:Float,val h:Float,val role:Role=Role.FEATURE,val alignIcons:Boolean=true)
    /** Rendering and native hit targets use exactly the same bounded host dimensions. */
    fun normalizeSize(width:Float,height:Float)=SizeF(
        if(width.isFinite()) width.coerceIn(48f,1200f) else 128f,
        if(height.isFinite()) height.coerceIn(34f,1400f) else 128f)

    fun slots(events:List<Event>,w:Float,h:Float,style:WidgetStyle):List<Slot> =
        plan(events,w,h,WidgetConfig(style=style)).slots

    private fun resolvedStyle(count:Int,width:Float,height:Float,config:WidgetConfig,minText:Float=MIN_TEXT_SP):WidgetStyle {
        if(config.style==WidgetStyle.RING || config.style==WidgetStyle.MINIMAL)
            return if(count>1 && height>=216f && config.expandToList) WidgetStyle.LIST else config.style
        if(count<=1) return WidgetStyle.SINGLE
        if(height>=216f && (config.style==WidgetStyle.AUTO || config.expandToList)) return WidgetStyle.LIST
        if(config.style!=WidgetStyle.AUTO) return config.style
        if(width<150f && height<175f) return WidgetStyle.SINGLE
        val reserve=footerReserve(minText,width,height)
        val gridH=if(count>4 && height>=124f+reserve) height-reserve else height
        return when {
            count>=3 && ((width>=180f && height>=124f) || (width>=150f && height>=146f)) && cellFitsMinimum(width/2f,gridH/2f,minText) -> WidgetStyle.GRID
            // Smallest sizes show one event; split only once there is room for two readable cells.
            width>=200f || height>=96f -> WidgetStyle.PAIR
            else -> WidgetStyle.SINGLE
        }
    }

    internal fun dawnListHeaderHeight(w:Float,h:Float,theme:WidgetTheme,mode:WidgetStyle):Float =
        if(theme==WidgetTheme.DAWN && mode==WidgetStyle.LIST && h>=196f && w>=120f) {
            when {
                h>=240f && w>=190f -> 42f
                h>=196f && w>=190f -> 36f
                else -> 32f
            }
        } else 0f

    private fun arrange(events:List<Event>,width:Float,height:Float,mode:WidgetStyle,automatic:Boolean,minText:Float=MIN_TEXT_SP,listTopOffset:Float=0f):List<Slot> {
        if(events.isEmpty()) return emptyList()
        val first=Slot(events.first(),0f,0f,width,height)
        val canSplit=width>=140f
        val wideHero=width>=200f && height>=100f
        return when(mode) {
            WidgetStyle.SINGLE,WidgetStyle.RING,WidgetStyle.MINIMAL -> listOf(first)
            WidgetStyle.LIST -> {
                val listH=(height-listTopOffset).coerceAtLeast(1f)
                // Rows run edge to edge (below the optional Dawn header): a top/bottom inset showed as an empty band.
                listSlots(events,0f,listTopOffset,width,listH,7).takeIf { it.size>1 }
                    ?: if(canSplit) pairSlots(events,width,height) else listOf(first)
            }
            WidgetStyle.PAIR -> pairSlots(events,width,height,preferColumns=automatic)
            WidgetStyle.GRID -> {
                val columns=if(canSplit) 2 else 1
                var rows=if(canSplit && height in 108f..<148f) 2 else (height/74f).toInt().coerceIn(1,4)
                if(columns==2 && rows>=2 && events.size>=3) {
                    val reserve=footerReserve(minText,width,height)
                    val minFooter=if(automatic) 124f+reserve else 124f
                    val projectedH=if(events.size>columns*rows && height>=minFooter) height-reserve else height
                    while(rows>=2 && !cellFitsMinimum(width/2f,projectedH/rows,minText)) rows--
                }
                if((events.size==2 || rows==1) && columns==2) pairSlots(events,width,height)
                else if(columns==1 && rows==1) pairSlots(events,width,height)
                else {
                    val capacity=columns*rows
                    val tiles=events.take(if(automatic) min(capacity,4) else capacity)
                    val tileHeight=height/ceil(tiles.size.toFloat()/columns)
                    tiles.mapIndexed { i,event ->
                        val alone=columns==2 && tiles.size%2==1 && i==tiles.lastIndex
                        val tileWidth=if(alone) width else width/columns
                        val role=if(alone && tileHeight<116f) Role.COMPACT else Role.FEATURE
                        Slot(event,i%columns*tileWidth,i/columns*tileHeight,tileWidth,tileHeight,role)
                    }
                }
            }
            WidgetStyle.HERO -> when {
                wideHero -> {
                    val split=(width*.43f).coerceIn(82f,width-112f)
                    listOf(first.copy(w=split))+listSlots(events.drop(1),split,0f,width-split,height,5,featuredColumn=true)
                }
                height>=134f -> {
                    val featuredHeight=(height*.42f).coerceIn(90f,138f)
                    listOf(first.copy(h=featuredHeight))+listSlots(events.drop(1),0f,featuredHeight,width,height-featuredHeight,5)
                }
                else -> pairSlots(events,width,height)
            }
            WidgetStyle.AUTO -> error("Automatic layout was not resolved")
        }
    }

    private fun listSlots(events:List<Event>,x:Float,y:Float,w:Float,h:Float,limit:Int,featuredColumn:Boolean=false):List<Slot> {
        val minimum=min(h,when {
            h in 80f..<96f -> 42f
            h>=170f && events.size<=6 && h>=events.size*52f -> 52f
            else -> 48f
        })
        val capacity=(h/minimum).toInt().coerceIn(1,limit)
        val visible=events.take(capacity)
        // Rows keep the reference height and stack from the top; a uniform surface fills what is left.
        val rowHeight=min(h/visible.size.coerceAtLeast(1),66f)
        return visible.mapIndexed { index,event ->
            Slot(event,x,y+index*rowHeight,w,rowHeight,Role.COMPACT,visible.any { it.icon.isNotBlank() })
        }
    }

    private fun pairSlots(events:List<Event>,width:Float,height:Float,preferColumns:Boolean=false):List<Slot> {
        val first=Slot(events.first(),0f,0f,width,height)
        return when {
            width>=140f || (width>=120f && height>=50f && (height<80f || preferColumns)) -> listOf(first.copy(w=width/2),
                Slot(events[1],width/2,0f,width/2,height))
            height>=80f -> {
                val tileHeight=height/2
                listOf(first.copy(h=tileHeight),Slot(events[1],0f,tileHeight,width,tileHeight))
            }
            else -> listOf(first)
        }
    }
    fun plan(events:List<Event>,w:Float,h:Float,style:WidgetStyle):Plan=plan(events,w,h,WidgetConfig(style=style))

    fun plan(events:List<Event>,w:Float,h:Float,config:WidgetConfig,context:Context?=null):Plan {
        val size=normalizeSize(w,h)
        val minText=minTextSize(context)
        if(config.theme.poster && events.isNotEmpty()) return WidgetScenes.plan(if(config.style==WidgetStyle.MINIMAL) events.map { it.copy(showDate=false) } else events,size.width,size.height,config.style,config.expandToList,config.theme.scenic,config.liquid)
        val automatic=config.style==WidgetStyle.AUTO
        val mode=resolvedStyle(events.size,size.width,size.height,config,minText)
        val listHeader=dawnListHeaderHeight(size.width,size.height,config.theme,mode)
        val slots=arrange(events,size.width,size.height,mode,automatic,minText,listTopOffset=listHeader)
        val hidden=events.size-slots.size
        // Keep at least 62 dp per row in the automatic two-row grid.
        val reserve=footerReserve(minText,size.width,size.height)
        val minFooterHeight=if(automatic && mode==WidgetStyle.GRID) 124f+reserve else 124f
        val footer=if(hidden==0 || slots.size<2 || size.height<minFooterHeight) null
            else RectF(0f,size.height-reserve,size.width,size.height)
        val topLimit=footer?.top ?: size.height
        var arranged=if(slots.isEmpty()) slots else if(listHeader>0f && slots.first().y>=listHeader-.5f) {
            val usedH=(slots.maxOf { it.y+it.h }-listHeader).coerceAtLeast(1f)
            val availH=(topLimit-listHeader).coerceAtLeast(1f)
            val scale=min(1f,availH/usedH)
            if(scale==1f) slots else slots.map { it.copy(y=listHeader+(it.y-listHeader)*scale,h=it.h*scale) }
        } else {
            val scale=min(1f,topLimit/slots.maxOf { it.y+it.h })
            if(scale==1f) slots else slots.map { it.copy(y=it.y*scale,h=it.h*scale) }
        }
        // Give edge rows extra height for outer margins so every packed list row keeps equal inner room.
        if(mode==WidgetStyle.LIST && arranged.size>=2 && arranged.first().h<56f) {
            val margin=outerMargin(size.width,size.height)
            val hasHeader=listHeader>0f && arranged.first().y>=listHeader-.5f
            val topExtra=if(hasHeader) 0f else (margin-6f).coerceAtLeast(0f)
            val touchesBottom=footer==null && arranged.last().let { it.y+it.h>=size.height-.5f }
            val bottomExtra=if(touchesBottom) (margin-6f).coerceAtLeast(0f) else 0f
            val totalH=arranged.sumOf { it.h.toDouble() }.toFloat()
            val baseH=((totalH-topExtra-bottomExtra)/arranged.size).coerceAtLeast(24f)
            var cursor=if(hasHeader) listHeader else 0f
            arranged=arranged.mapIndexed { index,slot ->
                val h=baseH+(if(index==0) topExtra else 0f)+(if(index==arranged.lastIndex) bottomExtra else 0f)
                slot.copy(y=cursor,h=h).also { cursor+=h }
            }
        }
        return Plan(arranged,mode,hidden,footer)
    }
    fun colors(e:Event):Pair<Int,Int> { val p=palettes[e.palette.coerceIn(0,palettes.lastIndex)];return (e.colorStart ?: p.start) to (e.colorEnd ?: p.end) }
    private fun opaque(color:Int)=(color and 0x00ffffff) or (0xff shl 24)
    private fun withAlpha(color:Int,alpha:Int)=Color.argb(alpha.coerceIn(0,255),Color.red(color),Color.green(color),Color.blue(color))
    private fun darken(color:Int,fraction:Float)=Color.rgb(
        (Color.red(color)*(1f-fraction)).roundToInt().coerceIn(0,255),
        (Color.green(color)*(1f-fraction)).roundToInt().coerceIn(0,255),
        (Color.blue(color)*(1f-fraction)).roundToInt().coerceIn(0,255)
    )
    internal fun fillBackground(p:Paint,w:Float,h:Float,start:Int,end:Int,style:GradientStyle,mid:Int?=null) {
        val m=mid ?: ColorHarmony.blend(start,end)
        when(style) {
            GradientStyle.DIAGONAL -> p.shader=LinearGradient(0f,0f,w,h,start,end,Shader.TileMode.CLAMP)
            GradientStyle.VERTICAL -> p.shader=LinearGradient(0f,0f,0f,h,start,end,Shader.TileMode.CLAMP)
            GradientStyle.HORIZONTAL -> p.shader=LinearGradient(0f,0f,w,0f,start,end,Shader.TileMode.CLAMP)
            GradientStyle.RADIAL -> p.shader=RadialGradient(0f,0f,kotlin.math.hypot(w,h).coerceAtLeast(1f),start,end,Shader.TileMode.CLAMP)
            GradientStyle.SOLID -> { p.shader=null;p.color=start }
            GradientStyle.TRI -> p.shader=LinearGradient(0f,0f,w,h,intArrayOf(start,m,end),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
            GradientStyle.MESH -> { p.shader=null;p.color=darken(end,.35f) }
            GradientStyle.AURORA -> p.shader=LinearGradient(0f,0f,0f,h,intArrayOf(Color.rgb(11,26,58),start,m,blend(end,Color.WHITE,.35f)),floatArrayOf(0f,.55f,.80f,1f),Shader.TileMode.CLAMP)
            GradientStyle.SWEEP -> p.shader=SweepGradient(w*.70f,h*.30f,intArrayOf(start,m,end,start),floatArrayOf(0f,1f/3f,2f/3f,1f))
            GradientStyle.STAMP -> { p.shader=null;p.color=DawnArt.BG }
        }
    }
    internal fun drawBackground(c:Canvas,p:Paint,w:Float,h:Float,start:Int,end:Int,style:GradientStyle,mid:Int?=null) {
        if(style==GradientStyle.STAMP) {
            val dawnColors=start==DawnArt.ACCENT_SOLID && end==DawnArt.BLUE && mid==null
            DawnArt.drawStamp(c,w,h,lowTier=DeviceTier.low,readabilityScrim=false,
                startColor=if(dawnColors) null else start,
                endColor=if(dawnColors) null else end,
                midColor=if(dawnColors) null else mid,
                dawnDefault=dawnColors,
                mini=min(w,h)<56f)
            return
        }
        fillBackground(p,w,h,start,end,style,mid)
        c.drawRect(0f,0f,w,h,p)
        p.shader=null
        if(style==GradientStyle.MESH) {
            val m=mid ?: ColorHarmony.blend(start,end)
            val radius=max(w,h).coerceAtLeast(1f)*.72f
            fun blob(cx:Float,cy:Float,color:Int) {
                p.shader=RadialGradient(cx,cy,radius,intArrayOf(withAlpha(color,210),withAlpha(color,95),withAlpha(color,0)),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
                c.drawRect(0f,0f,w,h,p)
            }
            blob(w*.20f,h*.25f,start);blob(w*.80f,h*.30f,m);blob(w*.55f,h*.90f,end)
            p.shader=null
        }
    }
    internal fun gradientDrawable(start:Int,end:Int,style:GradientStyle,radius:Float=0f,oval:Boolean=false,mid:Int?=null):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private val clip=Path()
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat()
            if(w<=0f || h<=0f) return
            clip.reset()
            if(oval) clip.addOval(0f,0f,w,h,Path.Direction.CW) else clip.addRoundRect(0f,0f,w,h,radius,radius,Path.Direction.CW)
            canvas.save();canvas.translate(b.left.toFloat(),b.top.toFloat());canvas.clipPath(clip)
            paint.style=Paint.Style.FILL;paint.color=Color.BLACK
            drawBackground(canvas,paint,w,h,start,end,style,mid)
            canvas.restore()
        }
        override fun setAlpha(alpha:Int) { paint.alpha=alpha }
        override fun setColorFilter(cf:ColorFilter?) { paint.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
    }
    private val normal=Typeface.create("sans-serif",Typeface.NORMAL)
    private val light=if(android.os.Build.VERSION.SDK_INT>=28) Typeface.create(Typeface.SANS_SERIF,300,false) else Typeface.create("sans-serif-light",Typeface.NORMAL)
    private val semibold=if(android.os.Build.VERSION.SDK_INT>=28) Typeface.create(Typeface.SANS_SERIF,600,false) else Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private val condensed=Typeface.create("sans-serif-condensed",Typeface.BOLD)
    private val serif=Typeface.create(Typeface.SERIF,Typeface.BOLD)
    private val mono=Typeface.create(Typeface.MONOSPACE,Typeface.BOLD)
    internal fun numberTypeface(font:NumberFont):Typeface=when(font) {
        NumberFont.DEFAULT -> condensed
        NumberFont.LIGHT -> light
        NumberFont.CONDENSED -> condensed
        NumberFont.SERIF -> serif
        NumberFont.MONO -> mono
        NumberFont.STAMP -> DawnArt.thinNumberTypeface
    }
    internal fun widgetDate(e:Event,clock:Clock=Clock.systemDefaultZone()):String =
        Countdown.shortDate(Countdown.occurrence(e,clock).date)
    private fun accentTypeface(font:NumberFont,size:Float):Typeface=
        if(font==NumberFont.STAMP && size<24f) DawnArt.lightTypeface else numberTypeface(font)
    private fun paint(size:Float,color:Int,strong:Boolean=false,accent:Boolean=false,numberFont:NumberFont=NumberFont.DEFAULT)=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize=size;this.color=color
        typeface=when { accent -> accentTypeface(numberFont,size); strong -> semibold; else -> normal }
        if(accent) { fontFeatureSettings="tnum";letterSpacing=if(numberFont==NumberFont.MONO) 0f else -.03f }
    }
    private fun bitmap(w:Float,h:Float,maxPixels:Int=MAX_BITMAP_PIXELS,draw:(Canvas,Float)->Unit):Bitmap {
        val scale=min(2f,sqrt(maxPixels.coerceAtLeast(1).toFloat()/(w*h)))
        val out=Bitmap.createBitmap(max(1,floor(w*scale).toInt()),max(1,floor(h*scale).toInt()),Bitmap.Config.ARGB_8888)
        Canvas(out).apply { scale(out.width/w,out.height/h);draw(this,w/out.width) };return out
    }
    private fun outline(w:Float,h:Float)=Path().apply { val r=minOf(17f,h/3,w/3);addRoundRect(RectF(0f,0f,w,h),r,r,Path.Direction.CW) }
    /** Surface of multi-event widgets in the event theme, as in the reference. Dark event colours are lifted against it. */
    private val NEUTRAL=Color.rgb(28,28,30)
    private fun surface(theme:WidgetTheme,glass:Int=55,bgColor:Int=0xFF1C1C1E.toInt())=when(theme) {
        WidgetTheme.LIGHT -> Color.rgb(235,244,250)
        WidgetTheme.GRAY -> Color.rgb(28,28,30)
        // shortcut: RemoteViews cannot blur the wallpaper, so "glass" is a translucent tint + sheen; revisit if launchers expose backdrop blur.
        WidgetTheme.GLASS -> Color.argb(glassAlpha(glass),28,28,30)
        WidgetTheme.GLASS_LIGHT -> Color.argb(glassAlpha(glass),255,255,255)
        WidgetTheme.CUSTOM -> opaque(bgColor)
        WidgetTheme.DAWN -> DawnArt.BG
        else -> Color.BLACK
    }
    internal fun isLightSurface(theme:WidgetTheme,bgColor:Int=0xFF1C1C1E.toInt()):Boolean=when(theme) {
        WidgetTheme.LIGHT,WidgetTheme.GLASS_LIGHT,WidgetTheme.DAY -> true
        WidgetTheme.CUSTOM -> Color.luminance(opaque(bgColor))>.22f
        else -> false
    }
    private fun surfaceFill(theme:WidgetTheme,glass:Int,bgColor:Int,bgOpacity:Int):Int {
        val base=surface(theme,glass,bgColor)
        return if(theme in setOf(WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.GRAY,WidgetTheme.CUSTOM))
            withAlpha(base,(255f*bgOpacity.coerceIn(0,100)/100f).roundToInt())
        else base
    }
    private fun drawBorder(c:Canvas,w:Float,h:Float,lightBg:Boolean) {
        val r=minOf(17f,h/3,w/3)
        val stroke=1.5f;val inset=stroke/2f
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.STROKE;strokeWidth=stroke
            color=if(lightBg) Color.argb((255*.18f).roundToInt(),0,0,0) else Color.argb((255*.55f).roundToInt(),255,255,255)
        }
        c.drawRoundRect(inset,inset,w-inset,h-inset,(r-inset).coerceAtLeast(0f),(r-inset).coerceAtLeast(0f),p)
    }
    private fun drawProgressBar(c:Canvas,left:Float,right:Float,bottom:Float,progress:Float,fg:Int,fill:Int,gradient:IntArray?=null,style:ProgressStyle=ProgressStyle.BAR) {
        val w=right-left;if(w<=4f) return
        val frac=progress.coerceIn(0f,1f)
        if(style==ProgressStyle.CONSTELLATION) {
            val cy=bottom-3f
            val trackPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeWidth=1.2f
                color=withAlpha(fg,56)
            }
            c.drawLine(left,cy,right,cy,trackPaint)
            val tipX=left+w*frac
            if(frac>0f) {
                val linePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeWidth=2.0f
                    shader=LinearGradient(left,cy,right,cy,DawnArt.ACCENT_GRADIENT,null,Shader.TileMode.CLAMP)
                }
                c.drawLine(left,cy,tipX,cy,linePaint)
                if(w>=56f) {
                    val dotPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style=Paint.Style.FILL;color=withAlpha(DawnArt.STAR_CREAM,180) }
                    for(stop in listOf(0.25f,0.55f)) {
                        if(frac>stop+0.08f) c.drawCircle(left+w*stop,cy,1.4f,dotPaint)
                    }
                }
            }
            val haloR=6.5f
            val halo=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader=RadialGradient(tipX,cy,haloR,intArrayOf(withAlpha(DawnArt.STAR_CREAM,190),withAlpha(DawnArt.ORANGE,65),0),floatArrayOf(0f,0.48f,1f),Shader.TileMode.CLAMP)
            }
            c.drawCircle(tipX,cy,haloR,halo)
            val star=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style=Paint.Style.FILL;color=DawnArt.STAR_CREAM }
            DawnArt.drawFourPointStar(c,tipX,cy,4.2f,star)
            return
        }
        val top=bottom-3f;val r=1.5f
        val rect=RectF(left,top,right,bottom)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style=Paint.Style.FILL;color=withAlpha(fg,(255*.25f).roundToInt()) }
        c.drawRoundRect(rect,r,r,p)
        if(frac>0f) {
            c.save();c.clipPath(Path().apply { addRoundRect(rect,r,r,Path.Direction.CW) })
            if(gradient!=null) {
                p.shader=LinearGradient(left,top,right,top,gradient,null,Shader.TileMode.CLAMP)
                p.color=Color.WHITE
            } else p.color=fill
            c.drawRoundRect(left,top,left+w*frac,bottom,r,r,p)
            p.shader=null
            c.restore()
        }
    }
    /** Widget settings → glass strength 0..100 maps to tint opacity; floor 122 keeps white text ≥3:1 even over pure white. */
    internal fun glassAlpha(level:Int)=(122+level.coerceIn(0,100)*1.13f).toInt()
    private fun glass(c:Canvas,w:Float,h:Float,level:Int,style:GlassStyle,sheen:GlassSheen,light:Boolean=false) {
        val alpha=glassAlpha(level)
        val tint=Paint(Paint.ANTI_ALIAS_FLAG)
        if(light) {
            when(style) {
                GlassStyle.EVEN -> tint.color=Color.argb(alpha,255,255,255)
                GlassStyle.VIGNETTE -> tint.shader=RadialGradient(0f,0f,1f,
                    intArrayOf(Color.argb((alpha*.35f).toInt(),255,255,255),Color.argb((alpha*.68f).toInt(),255,255,255),Color.argb(min(245,(alpha*1.12f).toInt()),255,255,255)),
                    floatArrayOf(0f,.55f,1f),Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(w*.58f,h*.58f);postTranslate(w/2,h/2) })
                }
                GlassStyle.BOTTOM -> tint.shader=LinearGradient(0f,0f,0f,h,
                    intArrayOf(Color.argb((alpha*.35f).toInt(),255,255,255),Color.argb((alpha*.68f).toInt(),255,255,255),Color.argb(min(245,(alpha*1.12f).toInt()),255,255,255)),
                    floatArrayOf(0f,.45f,1f),Shader.TileMode.CLAMP)
                GlassStyle.GRAIN -> tint.shader=LinearGradient(0f,0f,w,h,
                    intArrayOf(Color.argb(min(244,(alpha*1.05f).toInt()),250,250,254),Color.argb(min(248,(alpha*1.10f).toInt()),236,236,242)),
                    floatArrayOf(0f,1f),Shader.TileMode.CLAMP)
            }
        } else {
            when(style) {
                GlassStyle.EVEN -> tint.color=Color.argb(alpha,28,28,30)
                GlassStyle.VIGNETTE -> tint.shader=RadialGradient(0f,0f,1f,
                    intArrayOf(Color.argb((alpha*.18f).toInt(),28,28,30),Color.argb((alpha*.55f).toInt(),28,28,30),Color.argb(min(245,(alpha*1.15f).toInt()),28,28,30)),
                    floatArrayOf(0f,.55f,1f),Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(w*.58f,h*.58f);postTranslate(w/2,h/2) })
                }
                GlassStyle.BOTTOM -> tint.shader=LinearGradient(0f,0f,0f,h,
                    intArrayOf(Color.argb((alpha*.15f).toInt(),28,28,30),Color.argb((alpha*.55f).toInt(),28,28,30),Color.argb(min(245,(alpha*1.15f).toInt()),28,28,30)),
                    floatArrayOf(0f,.45f,1f),Shader.TileMode.CLAMP)
                GlassStyle.GRAIN -> tint.shader=LinearGradient(0f,0f,w,h,
                    intArrayOf(Color.argb(min(244,(alpha*1.08f).toInt()),14,14,20),Color.argb(min(248,(alpha*1.14f).toInt()),7,7,11)),
                    floatArrayOf(0f,1f),Shader.TileMode.CLAMP)
            }
        }
        c.drawRect(0f,0f,w,h,tint)
        if(style==GlassStyle.GRAIN) DawnArt.drawGrain(c,w,h,if(light) 22 else 28)
        when(sheen) {
            GlassSheen.NONE -> {}
            GlassSheen.SOFT -> c.drawRect(0f,0f,w,h,Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader=LinearGradient(0f,0f,w*.6f,h,Color.argb(if(light) 72 else 46,255,255,255),Color.TRANSPARENT,Shader.TileMode.CLAMP)
            })
            GlassSheen.RIM -> {
                val r=minOf(17f,h/3,w/3)
                val topRim=LinearGradient(w*.08f,0f,w*.92f,0f,
                    intArrayOf(0,withAlpha(DawnArt.BLUE,225),withAlpha(DawnArt.ORANGE,235),withAlpha(DawnArt.CREAM,245),0),
                    floatArrayOf(0f,0.24f,0.56f,0.80f,1f),Shader.TileMode.CLAMP)
                val glow=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style=Paint.Style.STROKE;strokeWidth=4f;shader=topRim;this.alpha=125
                }
                val core=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style=Paint.Style.STROKE;strokeWidth=1.5f;shader=topRim
                }
                c.save()
                c.clipRect(0f,0f,w,min(h*.32f,r+6f))
                c.drawRoundRect(1f,1f,w-1f,h-1f,(r-1f).coerceAtLeast(0f),(r-1f).coerceAtLeast(0f),glow)
                c.drawRoundRect(.75f,.75f,w-.75f,h-.75f,(r-.75f).coerceAtLeast(0f),(r-.75f).coerceAtLeast(0f),core)
                c.restore()
            }
        }
        if(light) {
            val r=minOf(17f,h/3,w/3)
            val stroke=1f;val inset=stroke/2f
            val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style=Paint.Style.STROKE;strokeWidth=stroke;color=Color.argb(140,255,255,255)
            }
            c.drawRoundRect(inset,inset,w-inset,h-inset,(r-inset).coerceAtLeast(0f),(r-inset).coerceAtLeast(0f),rim)
        }
    }
    internal fun lightAccent(color:Int,surfaceColor:Int):Int = accessibleAccent(darken(color,.30f),opaque(surfaceColor))
    internal fun accessibleAccent(color:Int,surface:Int,least:Float=4.5f):Int {
        val background=Color.luminance(surface)
        fun contrast(value:Int):Float {
            val foreground=Color.luminance(value)
            return (max(background,foreground)+.05f)/(min(background,foreground)+.05f)
        }
        val endpoint=if(background>.18f) 0 else 255
        fun mix(fraction:Float)=Color.rgb(
            (Color.red(color)+(endpoint-Color.red(color))*fraction).roundToInt(),
            (Color.green(color)+(endpoint-Color.green(color))*fraction).roundToInt(),
            (Color.blue(color)+(endpoint-Color.blue(color))*fraction).roundToInt()
        )
        if(contrast(color)>=least) return color
        var low=0f
        var high=1f
        repeat(7) {
            val mid=(low+high)/2
            if(contrast(mix(mid))>=least) high=mid else low=mid
        }
        return mix(high)
    }
    private fun blend(fg:Int,bg:Int,alpha:Float):Int=Color.rgb(
        (Color.red(bg)+(Color.red(fg)-Color.red(bg))*alpha).roundToInt(),
        (Color.green(bg)+(Color.green(fg)-Color.green(bg))*alpha).roundToInt(),
        (Color.blue(bg)+(Color.blue(fg)-Color.blue(bg))*alpha).roundToInt()
    )
    // Default white ink turns dark on very light fills (white under 2:1, e.g. Bạc hà, Bầu trời), as iOS does on light widgets; a picked colour is kept.
    // shortcut: an explicitly picked pure white is indistinguishable from the default, store a flag if users ask for white on light fills.
    internal fun eventInk(e:Event,start:Int,end:Int):Int {
        if(e.textColor!=Color.WHITE) return e.textColor
        if(isDawnPalette(e) || e.gradientStyle==GradientStyle.STAMP) return Color.WHITE
        val fill=if(e.gradientStyle==GradientStyle.SOLID) start else blend(start,end,.5f)
        return if(1.05f/(Color.luminance(fill)+.05f)<2f) Color.rgb(25,34,52) else Color.WHITE
    }
    internal fun secondaryInk(fg:Int,start:Int,end:Int,theme:WidgetTheme,seamless:Boolean,photoBackground:Boolean=false,glass:Int=55,bgColor:Int=0xFF1C1C1E.toInt()):Int {
        if(theme==WidgetTheme.DAWN && !photoBackground) return DawnArt.MUTED
        if(theme==WidgetTheme.GLASS && !photoBackground) return Color.argb(220,Color.red(fg),Color.green(fg),Color.blue(fg))
        if(theme==WidgetTheme.GLASS_LIGHT && !photoBackground) return Color.argb(153,0x3C,0x3C,0x43)
        if(theme==WidgetTheme.LIGHT && !photoBackground) return Color.rgb(0x6E,0x6E,0x73)
        val bg=when {
            photoBackground -> Color.BLACK
            theme==WidgetTheme.EVENT && !seamless -> {
                val ls=Color.luminance(start);val le=Color.luminance(end)
                when {
                    ls>.18f && le>.18f -> if(ls<=le) start else end
                    ls<=.18f && le<=.18f -> if(ls>=le) start else end
                    else -> blend(start,end,.5f)
                }
            }
            theme==WidgetTheme.EVENT -> NEUTRAL
            else -> surface(theme,glass,bgColor)
        }
        // Soft white reads cleaner on colour than a darkened tint; 3:1 is the large-text bar, below it fall back to 4.5:1 ink.
        val soft=blend(fg,bg,.86f)
        val lf=Color.luminance(soft);val lb=Color.luminance(bg)
        if((max(lf,lb)+.05f)/(min(lf,lb)+.05f)>=3f) return soft
        return accessibleAccent(blend(fg,bg,205f/255f),bg)
    }
    internal fun footerRegion(plan:Plan,widthDp:Float,minText:Float=MIN_TEXT_SP):TextRegion?=plan.footer?.let { footer ->
        val margin=outerMargin(widthDp,footer.bottom)
        val textH=textHeight(minText)
        val bottom=footer.bottom-margin
        val top=(bottom-textH).coerceAtLeast(footer.top)
        TextRegion(tr("+%s sự kiện",plan.hidden),RectF(margin,top,max(margin+1f,widthDp-margin),min(bottom,top+textH)),minText,secondary=true,centered=true)
    }
    internal fun slotInsets(slot:Slot,plan:Plan,widgetW:Float,widgetH:Float):RectF {
        val margin=outerMargin(widgetW,widgetH)
        val sep=separatorGap(widgetW)
        val touchesLeft=slot.x<=.5f
        val touchesRight=slot.x+slot.w>=widgetW-.5f
        val touchesTop=slot.y<=.5f
        val touchesBottom=slot.y+slot.h>=widgetH-.5f
        val aboveFooter=plan.footer!=null && abs(slot.y+slot.h-plan.footer.top)<=.5f
        val left=if(touchesLeft) margin else sep
        val right=if(touchesRight) margin else sep
        val compactList=plan.style==WidgetStyle.LIST && slot.role==Role.COMPACT
        val compactGrid=plan.style==WidgetStyle.GRID && slot.h<80f
        val vertOuter=if(widgetH>=120f) margin else (slot.h*.12f).coerceIn(6f,margin)
        val vertSep=when {
            compactGrid -> 3.5f
            compactList -> 6f
            slot.h>=60f -> sep
            else -> 6f
        }
        val top=if(touchesTop) vertOuter else vertSep
        val bottom=when {
            touchesBottom -> vertOuter
            aboveFooter -> if(compactList) 6f else 1f
            else -> vertSep
        }
        return RectF(left,top,right,bottom)
    }
    private fun isFeaturedSlot(plan:Plan,slot:Slot):Boolean =
        plan.slots.size<=1 || plan.style==WidgetStyle.SINGLE || (plan.style==WidgetStyle.HERO && slot===plan.slots.firstOrNull())
    internal data class SharedScale(val titleSize:Float?,val numberSize:Float?,val labelSize:Float?)
    private fun rawSlotLayout(slot:Slot,plan:Plan,widgetW:Float,widgetH:Float,liveSeconds:Boolean,minText:Float,clock:Clock,shared:SharedScale?=null,numberFont:NumberFont=NumberFont.DEFAULT,progressBar:Boolean=false):ContentLayout {
        val base=slotInsets(slot,plan,widgetW,widgetH)
        val showBar=progressBar && slot.h>=100f && (plan.style==WidgetStyle.SINGLE || (plan.style==WidgetStyle.HERO && isFeaturedSlot(plan,slot)))
        val insets=if(showBar) RectF(base.left,base.top,base.right,base.bottom+9f) else base
        return contentLayout(slot.event,slot.w,slot.h,slot.role,liveSeconds,includePhotoFrame=plan.slots.size<=1,alignIcons=slot.alignIcons,minText=minText,
            insets=insets,widgetHeight=widgetH,clock=clock,featured=isFeaturedSlot(plan,slot),
            sharedTitleSize=shared?.titleSize,sharedNumberSize=shared?.numberSize,sharedLabelSize=shared?.labelSize,numberFont=numberFont)
    }
    private fun sharedScale(plan:Plan,widgetW:Float,widgetH:Float,liveSeconds:Boolean,minText:Float,clock:Clock,numberFont:NumberFont=NumberFont.DEFAULT):SharedScale? {
        val peers=plan.slots.filter { !isFeaturedSlot(plan,it) }
        if(peers.size<=1) return null
        fun measure(seed:SharedScale?):SharedScale {
            val layouts=peers.map { rawSlotLayout(it,plan,widgetW,widgetH,liveSeconds,minText,clock,seed,numberFont) }
            return SharedScale(
                titleSize=layouts.minOf { it.titleSize }.takeIf { it>0f },
                numberSize=layouts.mapNotNull { it.numberSize }.minOrNull(),
                labelSize=layouts.mapNotNull { it.labelSize }.minOrNull()
            )
        }
        val first=measure(null)
        val second=measure(first)
        return SharedScale(
            titleSize=listOfNotNull(first.titleSize,second.titleSize).minOrNull(),
            numberSize=listOfNotNull(first.numberSize,second.numberSize).minOrNull(),
            labelSize=listOfNotNull(first.labelSize,second.labelSize).minOrNull()
        )
    }
    internal fun slotLayout(slot:Slot,plan:Plan,widgetW:Float,widgetH:Float,liveSeconds:Boolean=false,minText:Float=MIN_TEXT_SP,clock:Clock=Clock.systemDefaultZone(),numberFont:NumberFont=NumberFont.DEFAULT,progressBar:Boolean=false,theme:WidgetTheme=WidgetTheme.DARK):ContentLayout {
        if(plan.style==WidgetStyle.RING) return ringLayout(slot.event,slot.w,slot.h,liveSeconds,minText,clock,numberFont,progressBar).layout
        if(plan.style==WidgetStyle.MINIMAL) return minimalLayout(slot.event,slot.w,slot.h,liveSeconds,minText,clock,numberFont)
        if(theme==WidgetTheme.DAWN && plan.slots.size>1 && plan.style==WidgetStyle.LIST) {
            val sharedTitle=dawnListSharedTitleSize(plan,widgetW,widgetH,liveSeconds,minText,clock)
            val sharedDiscR=dawnListSharedDiscR(plan)
            return dawnListRowLayout(slot,widgetW,widgetH,liveSeconds,minText,clock,sharedTitle,sharedDiscR).content
        }
        if(theme!=WidgetTheme.DAWN && plan.slots.size>1 && plan.style==WidgetStyle.LIST) {
            return classicListMetrics(plan,widgetW,widgetH,liveSeconds,minText,clock,numberFont)
                .first { it.slot===slot }.content
        }
        val dawnMulti=theme==WidgetTheme.DAWN && plan.slots.size>1
        val effFont=if(dawnMulti && numberFont==NumberFont.DEFAULT) NumberFont.LIGHT else numberFont
        val shared=if(isFeaturedSlot(plan,slot)) null else sharedScale(plan,widgetW,widgetH,liveSeconds,minText,clock,effFont)
        return rawSlotLayout(slot,plan,widgetW,widgetH,liveSeconds,minText,clock,shared,effFont,progressBar)
    }

    private const val LIST_FIRST_SCALE=1.18f
    private const val LIST_BAR_HEIGHT=3f
    private const val LIST_BAR_GAP=8f

    internal data class ClassicListRowMetrics(
        val slot:Slot,
        val content:ContentLayout,
        val barRect:RectF?,
        val progress:Float
    )

    internal fun listTimelineProgress(event:Event,clock:Clock=Clock.systemDefaultZone()):Float {
        val days=Countdown.countedDays(event,clock).coerceAtLeast(0L)
        return min(days/60f,1f)
    }

    internal fun classicListMetrics(
        plan:Plan,
        widgetW:Float,
        widgetH:Float,
        liveSeconds:Boolean=false,
        minText:Float=MIN_TEXT_SP,
        clock:Clock=Clock.systemDefaultZone(),
        numberFont:NumberFont=NumberFont.DEFAULT
    ):List<ClassicListRowMetrics> {
        val slots=plan.slots
        if(slots.isEmpty()) return emptyList()
        val insetsList=slots.map { slotInsets(it,plan,widgetW,widgetH) }
        val availHList=slots.mapIndexed { i,s -> (s.h-insetsList[i].top-insetsList[i].bottom).coerceAtLeast(1f) }
        val expectedBase=(0.105f*widgetH).coerceIn(13f,19f)
        val minAvailH=availHList.min()
        var restTitleSize=max(minText,min((0.088f*widgetH).coerceIn(12.5f,15.5f),expectedBase/LIST_FIRST_SCALE))
        while(restTitleSize>minText && textHeight(restTitleSize,true)+3f+LIST_BAR_HEIGHT>minAvailH) {
            restTitleSize=(restTitleSize-.5f).coerceAtLeast(minText)
        }
        val maxFirstTitle=max(expectedBase,minText*LIST_FIRST_SCALE)
        var firstTitleSize=(restTitleSize*LIST_FIRST_SCALE).coerceAtMost(maxFirstTitle)
        while(firstTitleSize>restTitleSize && textHeight(firstTitleSize,true)+3f+LIST_BAR_HEIGHT>availHList[0]) {
            firstTitleSize=(firstTitleSize-.5f).coerceAtLeast(restTitleSize)
        }
        val labelSize=max(minText,(restTitleSize*.80f)).coerceAtMost(restTitleSize)
        val labelH=textHeight(labelSize)
        val minDigitH=digitHeight("0",minText,numberFont)

        fun measureNumW(text:String,size:Float):Float {
            val numPaint=paint(size,Color.WHITE,strong=true,accent=true,numberFont=numberFont)
            val plain=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=size;typeface=accentTypeface(numberFont,size) }
            return ceil(max(numPaint.measureText(text),plain.measureText(text)))+1f
        }
        fun measureLblW(text:String,size:Float):Float = ceil(paint(size,Color.WHITE).measureText(text))+2f
        fun minColW(c:CountComponent):Float = max(measureNumW(c.text,minText),measureLblW(c.label,minText))

        // Step 1: Resolve components per row and trim multi-unit rows when tight.
        val shownList=slots.mapIndexed { i,slot ->
            val ins=insetsList[i]
            val availH=availHList[i]
            val innerW=(slot.w-ins.left-ins.right).coerceAtLeast(24f)
            val minLeftW=if(slot.w<=130f) 46f else min(80f,innerW*.48f)
            val maxCountW=(innerW-minLeftW-LIST_BAR_GAP).coerceAtLeast(24f)
            val hardMaxCountW=(innerW-28f-LIST_BAR_GAP).coerceAtLeast(24f)
            var shown=Countdown.components(slot.event,clock=clock,seconds=liveSeconds)
            fun multiFits(items:List<CountComponent>):Boolean {
                if(items.size<=1) return true
                val gap=3f
                val need=items.sumOf { minColW(it).toDouble() }.toFloat()+gap*(items.size-1)
                return need<=maxCountW && availH>=labelH+2f+minDigitH
            }
            while(shown.size>1 && !multiFits(shown)) shown=shown.dropLast(1)
            if(shown.size==1 && minColW(shown[0])>hardMaxCountW) {
                shown[0].unit?.let { u -> shown=listOf(shown[0].copy(label=Lang.shortUnit(u))) }
            }
            shown
        }

        // Step 2: Determine shared number size for rows 1..N and boosted size for row 0.
        fun rowMaxNumFit(i:Int,targetHeightDivisor:Float,titleCap:Float):Float {
            val slot=slots[i];val ins=insetsList[i];val availH=availHList[i]
            val innerW=(slot.w-ins.left-ins.right).coerceAtLeast(24f)
            val minLeftW=if(slot.w<=130f) 46f else min(80f,innerW*.48f)
            val maxCountW=(innerW-minLeftW-LIST_BAR_GAP).coerceAtLeast(24f)
            val gap=if(availH>=labelH+3f+minDigitH) 3f else 1.5f
            val rawNumH=(availH-labelH-gap).coerceAtLeast(minDigitH.coerceAtMost(availH*.55f))
            val targetH=(rawNumH/targetHeightDivisor).coerceAtLeast(minDigitH.coerceAtMost(rawNumH))
            val items=shownList[i]
            val cap=titleCap*2.4f
            if(items.isEmpty()) return fitCounter("00",targetH*1.6f,maxCountW,targetH,numberFont).coerceAtMost(cap)
            val cols=items.size
            val colGap=if(cols>1) 3f else 0f
            val groupW=((maxCountW-colGap*(cols-1))/cols).coerceAtLeast(12f)
            return items.minOf { fitCounter(it.text,targetH*1.6f,groupW,targetH,numberFont) }.coerceAtMost(cap)
        }
        val restIndices=(1 until slots.size).filter { shownList[it].isNotEmpty() }
        val firstFit=rowMaxNumFit(0,1f,firstTitleSize)
        val restFit=if(restIndices.isNotEmpty()) {
            restIndices.minOf { rowMaxNumFit(it,LIST_FIRST_SCALE,restTitleSize) }
        } else {
            rowMaxNumFit(min(1,slots.lastIndex),LIST_FIRST_SCALE,restTitleSize)
        }
        val restNumSize=min(restFit,firstFit/LIST_FIRST_SCALE).coerceAtLeast(minText)
        val firstNumSize=min(restNumSize*LIST_FIRST_SCALE,firstFit).coerceAtLeast(restNumSize)

        // Step 3: Shared counter column width so all dates and bars align cleanly on the right.
        val minUnitW=measureNumW("00",restNumSize)
        val sharedCountColW=slots.indices.maxOf { i ->
            val slot=slots[i];val ins=insetsList[i];val availH=availHList[i]
            val innerW=(slot.w-ins.left-ins.right).coerceAtLeast(24f)
            val hardMaxCountW=(innerW-28f-LIST_BAR_GAP).coerceAtLeast(24f)
            val items=shownList[i]
            val rowTitle=if(i==0) firstTitleSize else restTitleSize
            val rowNum=if(i==0) firstNumSize else restNumSize
            val needed=when {
                items.isEmpty() -> {
                    val todayText=Countdown.counter(slot.event,clock=clock,seconds=liveSeconds).number
                    val todaySize=fitCounter(todayText,min(availH*1.3f,rowTitle*1.5f),hardMaxCountW,availH,numberFont).coerceAtMost(rowTitle*2.4f)
                    measureNumW(todayText,todaySize)+1f
                }
                items.size==1 -> maxOf(measureNumW(items[0].text,rowNum),measureLblW(items[0].label,labelSize),minUnitW)
                else -> {
                    val cw=items.maxOf { max(measureNumW(it.text,rowNum),measureLblW(it.label,labelSize)) }
                    cw*items.size+3f*(items.size-1)
                }
            }
            needed.coerceIn(24f,hardMaxCountW)
        }

        // Step 4: Lay out every row.
        return slots.mapIndexed { i,slot ->
            val ins=insetsList[i]
            val availH=availHList[i]
            val rowTitle=if(i==0) firstTitleSize else restTitleSize
            val rowNum=if(i==0) firstNumSize else restNumSize
            val countRight=slot.w-ins.right
            val countLeft=(countRight-sharedCountColW).coerceAtLeast(ins.left+24f+LIST_BAR_GAP)
            val barRight=(countLeft-LIST_BAR_GAP).coerceAtLeast(ins.left+12f)
            val leftAvailW=(barRight-ins.left).coerceAtLeast(12f)

            val regions=mutableListOf<TextRegion>()
            val titleH=textHeight(rowTitle,true).coerceAtMost((availH-LIST_BAR_HEIGHT-1f).coerceAtLeast(10f))
            val spareLeft=(availH-titleH-LIST_BAR_HEIGHT).coerceAtLeast(0f)
            val barGap=when { spareLeft>=6f -> 6f; spareLeft>=4f -> 4f; else -> spareLeft.coerceAtLeast(1f) }
            val leftBlockH=titleH+barGap+LIST_BAR_HEIGHT
            val titleTop=ins.top+((availH-leftBlockH)/2f).coerceAtLeast(0f)

            val dateText=widgetDate(slot.event,clock)
            val dateSize=max(minText,min(rowTitle*.80f,12.5f)).coerceAtMost(rowTitle)
            val datePaint=paint(dateSize,Color.WHITE,strong=false)
            val dateW=ceil(datePaint.measureText(dateText))+1f
            val dateH=textHeight(dateSize)
            val titleDateGap=6f
            val showDate=slot.event.showDate && leftAvailW>=dateW+titleDateGap+28f
            val titleRight=if(showDate) barRight-dateW-titleDateGap else barRight
            regions+=TextRegion(slot.event.title,RectF(ins.left,titleTop,titleRight,titleTop+titleH),rowTitle,strong=true,lines=1)
            if(showDate) {
                val titleFm=paint(rowTitle,Color.WHITE,strong=true).fontMetrics
                val dateFm=datePaint.fontMetrics
                val maxDateTop=(slot.h-ins.bottom-LIST_BAR_HEIGHT-1f-dateH).coerceAtLeast(ins.top)
                val dateTop=(titleTop-titleFm.ascent+dateFm.ascent).coerceIn(ins.top,maxDateTop)
                regions+=TextRegion(dateText,RectF(barRight-dateW,dateTop,barRight,dateTop+dateH),dateSize,secondary=true,lines=1,end=true)
            }
            val barTop=(titleTop+titleH+barGap).coerceAtMost(slot.h-ins.bottom-LIST_BAR_HEIGHT)
            val barRect=if(barRight-ins.left>=8f && barTop>=titleTop+titleH) RectF(ins.left,barTop,barRight,barTop+LIST_BAR_HEIGHT) else null

            val countBounds=RectF(countLeft,ins.top,countRight,slot.h-ins.bottom)
            val items=shownList[i]
            val resolvedNum:Float?
            val resolvedLbl:Float?
            if(items.isEmpty()) {
                val todayText=Countdown.counter(slot.event,clock=clock,seconds=liveSeconds).number
                val todaySize=fitCounter(todayText,min(availH*1.3f,rowTitle*1.5f),countBounds.width(),availH,numberFont).coerceAtMost(rowTitle*2.4f)
                val ink=digitHeight(todayText,todaySize,numberFont).coerceAtMost(availH)
                val top=countBounds.centerY()-ink/2f
                regions+=TextRegion(todayText,RectF(countBounds.left,top,countBounds.right,top+ink),todaySize,strong=true,accent=true,end=true)
                resolvedNum=null
                resolvedLbl=null
            } else {
                val cols=items.size
                val colGap=if(cols>1) 3f else 0f
                val groupW=(countBounds.width()-colGap*(cols-1))/cols
                val finalItems=items.map { comp ->
                    if(measureLblW(comp.label,minText)>groupW && comp.unit!=null) comp.copy(label=Lang.shortUnit(comp.unit)) else comp
                }
                val effLblSize=finalItems.minOf { fitAtLeast(it.label,labelSize,minText,(groupW-1f).coerceAtLeast(1f),availH*.48f) }
                val effLblH=min(textHeight(effLblSize),availH*.50f)
                val lblGap=if(availH>=effLblH+3f+minDigitH) 3f else 1.5f
                val maxNumH=(availH-effLblH-lblGap).coerceAtLeast(1f)
                val effNumSize=finalItems.minOf { fitCounter(it.text,rowNum,groupW,maxNumH,numberFont) }.coerceAtMost(rowNum)
                val inkH=finalItems.maxOf { digitHeight(it.text,effNumSize,numberFont) }.coerceAtMost(maxNumH)
                val totalH=inkH+lblGap+effLblH
                val numTop=countBounds.top+((availH-totalH)/2f).coerceAtLeast(0f)
                val lblTop=numTop+inkH+lblGap
                finalItems.forEachIndexed { idx,comp ->
                    val x=countBounds.left+idx*(groupW+colGap)
                    regions+=TextRegion(comp.text,RectF(x,numTop,x+groupW,numTop+inkH),effNumSize,strong=true,accent=true,end=true)
                    regions+=TextRegion(comp.label,RectF(x,lblTop,x+groupW,lblTop+effLblH),effLblSize,secondary=true,end=true)
                }
                resolvedNum=effNumSize
                resolvedLbl=effLblSize
            }
            ClassicListRowMetrics(
                slot=slot,
                content=ContentLayout(regions,countBounds,Role.COMPACT,rowTitle,resolvedNum,resolvedLbl),
                barRect=barRect,
                progress=listTimelineProgress(slot.event,clock)
            )
        }
    }

    private fun renderClassicList(
        c:Canvas,
        w:Float,
        h:Float,
        plan:Plan,
        selectedTheme:WidgetTheme,
        config:WidgetConfig,
        context:Context?,
        liveSeconds:Boolean,
        clock:Clock,
        minText:Float
    ) {
        val lightBg=isLightSurface(selectedTheme,config.bgColor)
        val bg=if(selectedTheme==WidgetTheme.EVENT) NEUTRAL else surface(selectedTheme,config.glass,config.bgColor)
        val fg=if(lightBg) Color.rgb(0x11,0x11,0x13) else Color.WHITE
        val secondary=when {
            selectedTheme==WidgetTheme.GLASS_LIGHT -> Color.argb(153,0x3C,0x3C,0x43)
            selectedTheme==WidgetTheme.LIGHT -> Color.rgb(0x6E,0x6E,0x73)
            selectedTheme==WidgetTheme.GLASS -> secondaryInk(fg,bg,bg,selectedTheme,seamless=true,glass=config.glass,bgColor=config.bgColor)
            !lightBg -> Color.rgb(142,142,147)
            else -> secondaryInk(fg,bg,bg,selectedTheme,seamless=true,glass=config.glass,bgColor=config.bgColor)
        }
        val trackPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.FILL
            color=withAlpha(fg,(255*.12f).roundToInt())
        }
        val fillPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
        val rows=classicListMetrics(plan,w,h,liveSeconds,minText,clock,config.numberFont)
        val useThinDawn=config.numberFont==NumberFont.STAMP
        rows.forEach { row ->
            val slot=row.slot
            val (start,end)=colors(slot.event)
            val accent=when(selectedTheme) {
                WidgetTheme.EVENT -> accessibleAccent(start,NEUTRAL)
                WidgetTheme.LIGHT,WidgetTheme.GLASS_LIGHT -> lightAccent(start,bg)
                else -> accessibleAccent(start,bg)
            }
            c.save();c.translate(slot.x,slot.y);c.clipRect(0f,0f,slot.w,slot.h)
            row.barRect?.let { br ->
                val r=br.height()/2f
                c.drawRoundRect(br,r,r,trackPaint)
                if(row.progress>0f) {
                    val fillW=max(br.height(),br.width()*row.progress).coerceAtMost(br.width())
                    c.save()
                    c.clipPath(Path().apply { addRoundRect(br,r,r,Path.Direction.CW) })
                    fillPaint.color=accent
                    c.drawRoundRect(br.left,br.top,br.left+fillW,br.bottom,r,r,fillPaint)
                    c.restore()
                }
            }
            row.content.regions.forEach { region ->
                val color=if(region.accent) accent else if(region.secondary) secondary else fg
                drawRegion(
                    c,region,color,context,
                    if(region.accent && selectedTheme==WidgetTheme.EVENT) intArrayOf(accessibleAccent(start,NEUTRAL),accessibleAccent(end,NEUTRAL),slot.event.pattern) else null,
                    numberFont=config.numberFont,thinDawn=useThinDawn
                )
            }
            c.restore()
        }
    }
    internal fun resolvedTheme(theme:WidgetTheme,context:Context?):WidgetTheme {
        if(theme!=WidgetTheme.AUTO) return theme
        if(context==null) return WidgetTheme.NIGHT
        val app=EventStore(context).shownTheme()
        if(app==AppTheme.RAIN) return WidgetTheme.RAIN
        val night=context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK!=Configuration.UI_MODE_NIGHT_NO
        return if(app.resolve(night)==AppTheme.LIGHT) WidgetTheme.DAY else WidgetTheme.NIGHT
    }
    private fun dawnCornerRadius(w:Float,h:Float)=minOf(24f,h/3f,w/3f)
    private fun dawnOutline(w:Float,h:Float)=Path().apply { val r=dawnCornerRadius(w,h);addRoundRect(RectF(0f,0f,w,h),r,r,Path.Direction.CW) }

    internal data class DawnDiscCellMetrics(
        val cx:Float,val cy:Float,val r:Float,
        val peakDeg:Float,val glowScale:Float,
        val discLayout:DawnArt.DiscTextLayout,
        val titleText:String,val titleSize:Float,val titleLines:Int,val titleRect:RectF,
        val dateText:String?,val dateSize:Float,val dateRect:RectF?,
        val kickerY:Float?,val postmarkCenter:PointF?,val postmarkR:Float,val postmarkWavesRight:Boolean,
        val textCentered:Boolean=false
    )

    internal fun dawnSingleMetrics(event:Event,w:Float,h:Float,liveSeconds:Boolean=false,clock:Clock=Clock.systemDefaultZone(),showBar:Boolean=false):DawnDiscCellMetrics {
        val copy=DawnArt.stampCounter(event,clock,seconds=liveSeconds)
        val rawDate=Countdown.displayDate(event,clock)
        val aspect=w/h
        val barExtra=if(showBar) 10f else 0f
        if(aspect>1.35f) {
            // Wide single card (4x2, 3x2, 3x1, 2x1): whole ring on right with equal top/bottom/right margins, text vertically centred on left.
            val tallEnough=h>=96f
            val r=min(h*.36f,w*.21f)
            val marginR=h*.50f-r
            val cx=w-marginR-r
            val cy=h*.50f
            val prefNum=if(tallEnough) (r*.72f).coerceIn(22f,52f) else (r*.76f).coerceIn(14f,28f)
            val prefUnit=if(tallEnough) (r*.20f).coerceIn(10f,13.5f) else (r*.26f).coerceIn(8.5f,11f)
            val discLayout=DawnArt.fitDiscCounter(cx,cy,r,w,h,copy.main,copy.unit,copy.pastBadge,prefNum,prefUnit,dx=0f,dy=0f)
            val padX=marginR.coerceIn(16f,max(16f,w*.08f))
            val gapToDisc=if(w>=240f) 14f else 10f
            val textMaxW=(cx-r-padX-gapToDisc).coerceAtLeast(36f)
            val hasKicker=h>=120f
            val kickerH=if(hasKicker) 11f else 0f
            val kickerGap=if(hasKicker) 7f else 0f
            val titleLines=if(tallEnough) 2 else 1
            val prefTitle=when {
                w>=280f && h>=140f -> 18.5f
                tallEnough -> 15.5f
                else -> 13.5f
            }
            val titleSize=fitTitleSize(event.title,prefTitle,11f,textMaxW,titleLines)
            val availH=(h-barExtra-12f).coerceAtLeast(14f)
            val titleH=titleHeight(event.title,titleSize,textMaxW,titleLines).coerceAtMost((availH-kickerH-kickerGap).coerceAtLeast(12f))
            val dateSize=if(tallEnough) 11.5f else 10f
            val dateLine=if(event.showDate) {
                val withRep=if(event.repeat!=RepeatUnit.NONE) "$rawDate · ${Countdown.repeatLabel(event)}" else rawDate
                // Drop the repeat label rather than clip it with "…".
                if(paint(dateSize,Color.WHITE).measureText(withRep)<=textMaxW) withRep else rawDate
            } else null
            val dateH=if(dateLine!=null) textHeight(dateSize) else 0f
            val dateGap=if(tallEnough) 5f else 2f
            val dateFits=dateLine!=null && kickerH+kickerGap+titleH+dateGap+dateH<=availH
            val blockH=kickerH+kickerGap+titleH+(if(dateFits) dateGap+dateH else 0f)
            val blockTop=((h-barExtra-blockH)/2f).coerceAtLeast(6f)
            val kickerY=if(hasKicker) blockTop+kickerH/2f else null
            val titleTop=blockTop+kickerH+kickerGap
            val titleRect=RectF(padX,titleTop,padX+textMaxW,titleTop+titleH)
            val dateRect=if(dateFits) RectF(padX,titleRect.bottom+dateGap,padX+textMaxW,titleRect.bottom+dateGap+dateH) else null
            return DawnDiscCellMetrics(cx,cy,r,156f,1.15f,discLayout,event.title,titleSize,titleLines,titleRect,if(dateFits) dateLine else null,dateSize,dateRect,kickerY,null,0f,false,textCentered=false)
        } else if(aspect<0.78f) {
            // Portrait single card (2x4, 3x4): ring centred horizontally at ~40% height, title + date centred below.
            val r=min(w*.37f,h*.22f)
            val cx=w*.50f
            val cy=h*.40f
            val prefNum=(r*.72f).coerceIn(22f,48f)
            val prefUnit=(r*.22f).coerceIn(10f,13.5f)
            val discLayout=DawnArt.fitDiscCounter(cx,cy,r,w,h,copy.main,copy.unit,copy.pastBadge,prefNum,prefUnit,dx=0f,dy=0f)
            val pad=outerMargin(w,h)
            val textW=(w-pad*2).coerceAtLeast(36f)
            val titleSize=fitTitleSize(event.title,16.5f,11.5f,textW,2)
            val titleH=titleHeight(event.title,titleSize,textW,2)
            val dateSize=11.5f
            val dateH=if(event.showDate) textHeight(dateSize) else 0f
            val dateGap=4f
            val blockH=titleH+(if(event.showDate) dateGap+dateH else 0f)
            val spaceTop=cy+r+14f
            val spaceBottom=h-pad-barExtra
            val titleTop=(spaceTop+((spaceBottom-spaceTop-blockH)*.45f).coerceAtLeast(0f)).coerceAtMost((spaceBottom-blockH).coerceAtLeast(spaceTop))
            val titleRect=RectF(pad,titleTop,pad+textW,(titleTop+titleH).coerceAtMost(spaceBottom))
            val dateRect=if(event.showDate) RectF(pad,titleRect.bottom+dateGap,pad+textW,(titleRect.bottom+dateGap+dateH).coerceAtMost(h-4f)) else null
            return DawnDiscCellMetrics(cx,cy,r,148f,1.15f,discLayout,event.title,titleSize,2,titleRect,if(event.showDate) rawDate else null,dateSize,dateRect,null,null,0f,false,textCentered=true)
        } else {
            // Square-ish single card (2x2, 3x3, 4x4): ring centred horizontally in upper space, title + date centred below.
            val unit=min(w,h)
            val pad=(unit*.088f).coerceIn(10f,18f)
            val textW=(w-pad*2).coerceAtLeast(36f)
            val dateSize=(unit*.068f).coerceIn(10f,12.5f)
            val dateH=if(event.showDate) textHeight(dateSize) else 0f
            val dateGap=3f
            val titleSize=fitTitleSize(event.title,(unit*.086f).coerceIn(12.5f,17f),11f,textW,1)
            val titleH=textHeight(titleSize,true)
            val textBlockH=titleH+(if(event.showDate) dateGap+dateH else 0f)
            val blockBottom=h-pad-barExtra
            val textTop=(blockBottom-textBlockH).coerceAtLeast(h*.56f)
            val titleRect=RectF(pad,textTop,pad+textW,textTop+titleH)
            val dateRect=if(event.showDate) RectF(pad,titleRect.bottom+dateGap,pad+textW,(titleRect.bottom+dateGap+dateH).coerceAtMost(h-4f)) else null
            val gap=(unit*.06f).coerceIn(8f,14f)
            val topPad=max(pad,h*.075f)
            val availH=(textTop-topPad-gap).coerceAtLeast(24f)
            val maxRFromTop=(textTop-gap)/2.14f
            val maxRFromSides=w/(2f*1.16f)
            val r=minOf(availH/2f,maxRFromTop,maxRFromSides,unit*.34f).coerceAtLeast(16f)
            val cx=w*.50f
            val cy=(topPad+availH/2f).coerceIn(r*1.14f,(textTop-gap-r).coerceAtLeast(r*1.14f))
            val prefNum=(r*.74f).coerceIn(18f,48f)
            val prefUnit=(r*.22f).coerceIn(9.5f,13.5f)
            val discLayout=DawnArt.fitDiscCounter(cx,cy,r,w,h,copy.main,copy.unit,copy.pastBadge,prefNum,prefUnit,dx=0f,dy=0f)
            return DawnDiscCellMetrics(cx,cy,r,148f,1.12f,discLayout,event.title,titleSize,1,titleRect,if(event.showDate) rawDate else null,dateSize,dateRect,null,null,0f,false,textCentered=true)
        }
    }

    internal fun dawnGridCellMetrics(event:Event,w:Float,h:Float,liveSeconds:Boolean=false,clock:Clock=Clock.systemDefaultZone()):DawnDiscCellMetrics {
        val copy=DawnArt.stampCounter(event,clock,seconds=liveSeconds)
        val rawDate=Countdown.displayDate(event,clock)
        val pad=if(min(w,h)>=110f) 16f else (min(w,h)*.10f).coerceIn(8f,16f)
        val textW=(w-pad*2).coerceAtLeast(24f)
        val titleSize=fitTitleSize(event.title,if(w>=140f) 13.5f else 12f,10.5f,textW,1)
        val titleH=textHeight(titleSize,true)
        val showDate=event.showDate && h>=96f
        val dateSize=if(w>=140f) 11f else 9.8f
        val dateH=if(showDate) textHeight(dateSize) else 0f
        val dateGap=3f
        val textBlockH=titleH+(if(showDate) dateGap+dateH else 0f)
        val textTop=(h-pad-textBlockH).coerceAtLeast(h*.55f)
        val titleRect=RectF(pad,textTop,w-pad,textTop+titleH)
        val dateRect=if(showDate) RectF(pad,titleRect.bottom+dateGap,w-pad,(titleRect.bottom+dateGap+dateH).coerceAtMost(h-4f)) else null

        val discTopPad=pad.coerceAtMost(h*.14f)
        val availW=(w-pad*2).coerceAtLeast(24f)
        val availH=(textTop-discTopPad-8f).coerceAtLeast(24f)
        // Subtract 2.5dp margin so the 2-3dp corona ring stays cleanly inside the cell without clipping.
        val maxR=(min(availW,availH)/2f-2.5f).coerceAtLeast(12f)
        val r=min(36f,maxR)
        val cx=w/2f
        val cy=(discTopPad+availH/2f).coerceIn(r+2.5f,(textTop-r-4f).coerceAtLeast(r+2.5f))
        val prefNum=(r*.735f).coerceIn(13f,26f)
        val prefUnit=(r*.28f).coerceIn(8.5f,10.5f)
        val discLayout=DawnArt.fitDiscCounter(cx,cy,r,w,h,copy.main,copy.unit,copy.pastBadge,prefNum,prefUnit,dx=0f,dy=-1f)
        return DawnDiscCellMetrics(cx,cy,r,-38f,1.04f,discLayout,event.title,titleSize,1,titleRect,if(showDate) rawDate else null,dateSize,dateRect,null,null,0f,false)
    }

    internal data class DawnListRowMetrics(
        val content:ContentLayout,
        val discCx:Float,val discCy:Float,val discR:Float,
        val discLayout:DawnArt.DiscTextLayout,
        val isToday:Boolean,
        val pillRect:RectF?,
        val padX:Float
    )

    private fun dawnListSharedDiscR(plan:Plan):Float {
        val minW=plan.slots.minOfOrNull { it.w } ?: 160f
        val minH=plan.slots.minOfOrNull { it.h } ?: 48f
        val narrow=minW<155f
        return min(if(narrow) 12.5f else 17.5f,((minH-10f)*.44f).coerceAtLeast(10f))
    }

    private fun dawnListSharedTitleSize(plan:Plan,widgetW:Float,widgetH:Float,liveSeconds:Boolean,minText:Float,clock:Clock):Float {
        val discR=dawnListSharedDiscR(plan)
        val raw=plan.slots.map { dawnListRowLayout(it,widgetW,widgetH,liveSeconds,minText,clock,null,discR).content.titleSize }
        return raw.minOrNull() ?: minText
    }

    internal fun dawnListRowLayout(slot:Slot,widgetW:Float,widgetH:Float,liveSeconds:Boolean,minText:Float,clock:Clock,sharedTitleSize:Float?,sharedDiscR:Float?=null):DawnListRowMetrics {
        val e=slot.event
        val w=slot.w;val h=slot.h
        val narrow=w<155f
        val padX=if(w>=220f) 18f else if(w>=160f) 14f else 8f
        val discR=sharedDiscR ?: min(if(narrow) 12.5f else 17.5f,((h-10f)*.44f).coerceAtLeast(10f))
        val discCx=padX+discR
        val discCy=h/2f
        val gapAfterDisc=if(narrow) 6f else 13f
        val gapBeforeRight=if(narrow) 4f else 8f

        val copy=DawnArt.stampCounter(e,clock,seconds=liveSeconds)
        val discMain=if(copy.isToday) "0" else copy.main
        val prefDiscNum=if(copy.isToday) (discR*.83f) else if(discMain.length>=2) (discR*.83f) else (discR*.89f)
        val discLayout=DawnArt.fitDiscCounter(discCx,discCy,discR,w,h,discMain,"","",prefDiscNum,0f,forceLight=true)

        // Right-aligned unit or "Hôm nay" pill, vertically aligned with the disc centre.
        // Narrow rows have no room for a right column: the unit moves to the second line instead of being clipped.
        val rightLabelRaw=if(copy.isToday) tr("Hôm nay") else if(narrow) "" else copy.unit
        val pillPadH=if(narrow) 4f else 10f
        val pillPadV=if(narrow) 2f else 3.5f
        val unitPref=if(copy.isToday) max(minText.coerceAtMost(if(narrow) 9.2f else 12f),if(narrow) 8.6f else 10.8f) else max(minText,if(narrow) 10.8f else 11.8f)
        val availAfterDisc=(w-padX-discR*2-gapAfterDisc-padX).coerceAtLeast(24f)
        val minMiddleW=if(narrow) 44f else 56f
        val maxRightW=(availAfterDisc-minMiddleW-gapBeforeRight).coerceAtLeast(16f)

        var rightText=rightLabelRaw
        var rightSize=unitPref
        if(rightText.isNotBlank()) {
            val rp=paint(rightSize,Color.WHITE,strong=false)
            val needed=ceil(rp.measureText(rightText))+2f+(if(copy.isToday) pillPadH*2 else 0f)
            if(needed>maxRightW) {
                if(!copy.isToday) {
                    val primaryUnit=Countdown.components(e,Countdown.eventClock(e,clock),seconds=liveSeconds).firstOrNull()?.unit
                    if(primaryUnit!=null) {
                        val shortU=Lang.shortUnit(primaryUnit)
                        if(shortU.isNotBlank()) rightText=shortU
                    }
                }
                val floorRight=if(narrow && copy.isToday) 8.2f else min(minText,9.5f)
                rightSize=fitAtLeast(rightText,rightSize,floorRight,(maxRightW-(if(copy.isToday) pillPadH*2 else 0f)).coerceAtLeast(10f),h*.6f)
            }
        }
        val rightTextW=if(rightText.isNotBlank()) ceil(paint(rightSize,Color.WHITE).measureText(rightText))+2f else 0f
        val rightTextH=if(rightText.isNotBlank()) textHeight(rightSize) else 0f
        val pillRect=if(copy.isToday && rightText.isNotBlank()) {
            val pw=rightTextW+pillPadH*2
            val ph=(rightTextH+pillPadV*2).coerceAtMost(h-6f)
            RectF((w-padX-pw).coerceAtLeast(discCx+discR+gapAfterDisc+16f),discCy-ph/2f,w-padX,discCy+ph/2f)
        } else null
        val rightBlockW=if(pillRect!=null) pillRect.width() else rightTextW
        val rightLeft=(w-padX-rightBlockW).coerceAtLeast(discCx+discR+gapAfterDisc+16f)

        val midLeft=discCx+discR+gapAfterDisc
        val midRight=(rightLeft-gapBeforeRight).coerceAtLeast(midLeft+12f)
        val midW=(midRight-midLeft).coerceAtLeast(12f)

        val prefTitle=sharedTitleSize ?: max(minText,if(narrow) 12f else 13.8f)
        val titleSize=if(sharedTitleSize!=null) sharedTitleSize else fitTitleSize(e.title,prefTitle,minText,midW,1)
        val titleH=textHeight(titleSize,true).coerceAtMost(h-6f)
        val plainDate=Countdown.displayDate(e,clock)
        val narrowUnit=narrow && !copy.isToday && copy.unit.isNotBlank()
        val datePref=if(narrow) 10f else 11.2f
        val dateSize=max(minText.coerceAtMost(datePref),datePref).coerceAtMost(titleSize)
        val dateH=textHeight(dateSize)
        val dateGap=2f
        val withUnit=if(e.showDate) "${copy.unit} · $plainDate" else copy.unit
        val dateText=if(!narrowUnit) plainDate else if(paint(dateSize,Color.WHITE).measureText(withUnit)<=midW) withUnit else copy.unit
        val showDate=(e.showDate||narrowUnit) && titleH+dateGap+dateH<=h-6f && paint(dateSize,Color.WHITE).measureText(dateText)<=midW+14f
        val textBlockH=titleH+(if(showDate) dateGap+dateH else 0f)
        val textTop=((h-textBlockH)/2f).coerceAtLeast(2f)
        val titleRect=RectF(midLeft,textTop,midRight,(textTop+titleH).coerceAtMost(h-2f))
        val dateRect=if(showDate) RectF(midLeft,titleRect.bottom+dateGap,midRight,(titleRect.bottom+dateGap+dateH).coerceAtMost(h-2f)) else null

        val regions=mutableListOf<TextRegion>()
        regions+=TextRegion(e.title,titleRect,titleSize,strong=true,lines=1)
        if(dateRect!=null) regions+=TextRegion(dateText,dateRect,dateSize,secondary=true,lines=1)
        val counterBounds=RectF(rightLeft,max(2f,discCy-rightTextH/2f),w-padX,min(h-2f,discCy+rightTextH/2f))
        if(rightText.isNotBlank()) {
            val textBounds=if(pillRect!=null) {
                RectF(pillRect.left+pillPadH,(discCy-rightTextH/2f).coerceAtLeast(pillRect.top+1f),pillRect.right-pillPadH,(discCy+rightTextH/2f).coerceAtMost(pillRect.bottom-1f))
            } else {
                RectF((w-padX-rightTextW).coerceAtLeast(rightLeft),(discCy-rightTextH/2f).coerceAtLeast(2f),w-padX,(discCy+rightTextH/2f).coerceAtMost(h-2f))
            }
            regions+=TextRegion(rightText,textBounds,rightSize,secondary=true,centered=pillRect!=null,end=pillRect==null)
        }
        return DawnListRowMetrics(
            ContentLayout(regions,counterBounds,Role.COMPACT,titleSize,discLayout.numSize,if(rightText.isNotBlank()) rightSize else null),
            discCx,discCy,discR,discLayout,copy.isToday,pillRect,padX
        )
    }

    private fun drawDawnSingleCard(c:Canvas,event:Event?,w:Float,h:Float,context:Context?,liveSeconds:Boolean,clock:Clock,progressBar:ProgressStyle,border:WidgetBorder,rx:Float) {
        val low=DeviceTier.low
        if(event==null) {
            DawnArt.drawRisingSky(c,w,h,0.35f,lowTier=low)
            val m=outerMargin(w,h)
            drawRegion(c,TextRegion(tr("Daybound"),RectF(m,m,w-m,m+textHeight(15f,true)),15f,true),DawnArt.STAR_CREAM)
            if(h>65f) drawRegion(c,TextRegion(tr("Chạm để chọn sự kiện"),RectF(m,m+24f,w-m,m+24f+textHeight(12f)),12f),Color.argb(204,0xFF,0xE9,0xD6))
            if(border==WidgetBorder.NONE) DawnArt.drawCardBorder(c,w,h,rx,DawnArt.DAWN_PALETTE)
            return
        }
        val pal=DawnArt.paletteFor(event)
        val photo=if(event.photoEnabled && event.photoFile.isNotBlank()) PhotoStorage.bitmap(context,event.photoFile) else null
        val photoBg=photo!=null && event.photoAsBackground
        val progress=Countdown.progress(event,clock)
        if(photoBg && photo!=null) {
            val ratio=max(w/photo.width,h/photo.height)
            val pw=photo.width*ratio;val ph=photo.height*ratio
            c.drawBitmap(photo,null,RectF((w-pw)/2f,(h-ph)/2f,(w+pw)/2f,(h+ph)/2f),null)
            c.drawRect(0f,0f,w,h,Paint().apply { color=Color.argb(148,8,12,24) })
            val fillH=h*progress.coerceIn(0f,1f)
            if(fillH>1f) {
                val horizonY=(h-fillH).coerceIn(2f,(h-2f).coerceAtLeast(2f))
                c.drawRect(0f,horizonY,w,h,Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader=LinearGradient(0f,h,0f,horizonY,
                        intArrayOf(DawnArt.alpha(0xFFFF6A3D.toInt(),140),DawnArt.alpha(0xFFD9556B.toInt(),115),DawnArt.alpha(DawnArt.BLUE,95),0),
                        floatArrayOf(0f,0.18f,0.62f,1f),Shader.TileMode.CLAMP)
                })
            }
        } else {
            DawnArt.drawRisingSky(c,w,h,progress,lowTier=low)
        }
        if(event.pattern!=0) pattern(c,w,h,event,Color.WHITE)

        val m=outerMargin(w,h)
        val copy=DawnArt.stampCounter(event,clock,seconds=liveSeconds)
        val titleInk=if(event.textColor!=Color.WHITE) event.textColor else DawnArt.STAR_CREAM
        val dateInk=Color.argb(214,0xFF,0xE9,0xD6)
        val unitInk=Color.argb(226,0xFF,0xF4,0xEA)
        val showBar=progressBar!=ProgressStyle.NONE && h>=100f
        val bottomLimit=if(showBar) h-m-9f else h-m
        val dateText=if(event.showDate) widgetDate(event,clock) else ""
        val unitLine=listOf(copy.unit,copy.pastBadge).filter { it.isNotBlank() }.joinToString(" ")

        if(h<76f) {
            val numPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color=DawnArt.STAR_CREAM;typeface=DawnArt.lightTypeface;fontFeatureSettings="tnum"
                textAlign=Paint.Align.RIGHT
                textSize=(h*0.48f).coerceIn(14f,28f)
            }
            val maxNumW=(w-m*2)*0.44f
            while(numPaint.textSize>11f && numPaint.measureText(copy.main)>maxNumW) numPaint.textSize-=1f
            val unitPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color=unitInk;typeface=normal;textAlign=Paint.Align.RIGHT
                textSize=(numPaint.textSize*0.42f).coerceIn(8.5f,11.5f)
            }
            val rightW=max(numPaint.measureText(copy.main),if(unitLine.isNotBlank()) unitPaint.measureText(unitLine) else 0f)
            val leftW=(w-m*2-rightW-8f).coerceAtLeast(24f)
            val titleSize=(h*0.24f).coerceIn(10.5f,14f)
            val titleH=textHeight(titleSize,true)
            val dateSize=(titleSize*0.80f).coerceIn(8.5f,11f)
            val dateH=textHeight(dateSize)
            val showD=dateText.isNotBlank() && titleH+2f+dateH<=h-m*1.2f
            val blockH=titleH+(if(showD) 2f+dateH else 0f)
            val topY=(h-blockH)/2f
            drawRegion(c,TextRegion(event.title,RectF(m,topY,m+leftW,topY+titleH),titleSize,strong=true,lines=1),titleInk)
            if(showD) drawRegion(c,TextRegion(dateText,RectF(m,topY+titleH+2f,m+leftW,topY+blockH),dateSize,secondary=true,lines=1),dateInk)

            val nfm=numPaint.fontMetrics;val nh=nfm.descent-nfm.ascent
            val ufm=unitPaint.fontMetrics;val uh=if(unitLine.isNotBlank()) ufm.descent-ufm.ascent else 0f
            val rBlockH=nh+(if(uh>0f) 1f+uh else 0f)
            val rTop=(h-rBlockH)/2f
            c.drawText(copy.main,w-m,rTop-nfm.ascent,numPaint)
            if(unitLine.isNotBlank()) c.drawText(unitLine,w-m,rTop+nh+1f-ufm.ascent,unitPaint)
        } else {
            val minSide=min(w,h)
            val textW=(w-m*2).coerceAtLeast(24f)
            val titleSize=(minSide*0.105f).coerceIn(11f,16.5f)
            val titleLines=if(h>=140f) 2 else 1
            val titleLayout=titleStaticLayout(event.title,titleSize,textW,titleLines,paintOverride=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.textSize=titleSize;color=titleInk;typeface=DawnArt.semiboldTypeface
            })
            val titleRect=RectF(m,m,m+textW,(m+titleLayout.height).coerceAtMost(bottomLimit-20f))
            c.save();c.translate(titleRect.left,titleRect.top);titleLayout.draw(c);c.restore()

            val dateSize=(minSide*0.078f).coerceIn(9.5f,12.5f)
            val dateH=if(dateText.isNotBlank()) textHeight(dateSize) else 0f
            val dateTop=if(dateText.isNotBlank()) bottomLimit-dateH else bottomLimit
            if(dateText.isNotBlank()) {
                drawRegion(c,TextRegion(dateText,RectF(m,dateTop,m+textW,bottomLimit),dateSize,secondary=true,lines=1),dateInk)
            }

            val availTop=titleRect.bottom+4f
            val availBottom=(dateTop-4f).coerceAtLeast(availTop+12f)
            val availH=(availBottom-availTop).coerceAtLeast(14f)
            val hasPhotoRight=photo!=null && !event.photoAsBackground && h>110f && w/h>1.35f
            val numMaxW=if(hasPhotoRight) (textW-min(42f,h*.28f)-10f).coerceAtLeast(36f) else textW
            val numPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color=DawnArt.STAR_CREAM;fontFeatureSettings="tnum"
                letterSpacing=if(copy.main.any { it.isLetter() }) -0.01f else -0.03f
                setShadowLayer(6f,0f,1.5f,Color.argb(95,5,5,7))
            }
            val unitPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color=unitInk;typeface=DawnArt.lightTypeface
            }
            var ns=min(availH*0.74f,minSide*0.44f).coerceIn(16f,76f)
            var us=(ns*0.24f).coerceIn(9.5f,14f)
            val bounds=Rect()
            while(ns>12f) {
                numPaint.textSize=ns
                numPaint.typeface=if(ns<24f || copy.main.length>=5) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
                numPaint.getTextBounds(copy.main,0,copy.main.length,bounds)
                val nw=max(numPaint.measureText(copy.main),bounds.width().toFloat())
                val nh=max(bounds.height().toFloat(),ns*0.72f)
                us=(ns*0.24f).coerceIn(9.5f,14f)
                unitPaint.textSize=us
                val uh=if(unitLine.isNotBlank()) textHeight(us)+3f else 0f
                if(nw<=numMaxW && nh+uh<=availH) break
                ns=(ns-2f).coerceAtLeast(12f)
            }
            numPaint.getTextBounds(copy.main,0,copy.main.length,bounds)
            val nh=max(bounds.height().toFloat(),ns*0.72f)
            val uh=if(unitLine.isNotBlank()) textHeight(us) else 0f
            val gap=if(unitLine.isNotBlank()) 3f else 0f
            val totalBlockH=nh+gap+uh
            val blockTop=availTop+((availH-totalBlockH)*0.55f).coerceAtLeast(0f)
            val numBase=blockTop-bounds.top.toFloat()
            c.drawText(copy.main,m-min(0,bounds.left),numBase,numPaint)
            if(unitLine.isNotBlank()) {
                val ellipsized=TextUtils.ellipsize(unitLine,unitPaint,numMaxW,TextUtils.TruncateAt.END).toString()
                c.drawText(ellipsized,m,blockTop+nh+gap-unitPaint.fontMetrics.ascent,unitPaint)
            }
            if(hasPhotoRight && photo!=null) {
                val side=minOf(38f,h*.28f)
                drawFramedPhoto(c,photo,RectF(w-m-side,dateTop-side-4f,w-m,dateTop-4f),event,clock)
            }
        }
        if(showBar) {
            drawProgressBar(c,m,w-m,h-m,progress,Color.WHITE,Color.WHITE,DawnArt.ACCENT_GRADIENT,progressBar)
        }
        if(border==WidgetBorder.NONE) DawnArt.drawCardBorder(c,w,h,rx,pal)
    }

    private fun drawDawnRisingListRow(c:Canvas,slot:Slot,context:Context?,liveSeconds:Boolean,clock:Clock,minText:Float,padX:Float,showDivider:Boolean) {
        val e=slot.event
        val w=slot.w;val h=slot.h
        val progress=Countdown.progress(e,clock)
        val baseColor=if(isDawnPalette(e)) DawnArt.ACCENT_SOLID else colors(e).first
        val evColor=accessibleAccent(baseColor,DawnArt.SKY_B)
        val reserve=min(96f,w*0.36f)
        DawnArt.drawRisingRowGlow(c,w,h,progress,evColor,reserve,top=2f,bottom=(h-2f).coerceAtLeast(3f))

        val copy=DawnArt.stampCounter(e,clock,seconds=liveSeconds)
        val numText=copy.main
        val unitText=if(copy.isToday) "" else copy.unit
        val numPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color=evColor;typeface=DawnArt.lightTypeface;fontFeatureSettings="tnum";textAlign=Paint.Align.RIGHT
            textSize=(h*0.42f).coerceIn(13f,22f)
        }
        val unitPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.argb(155,0xFF,0xE9,0xD6);typeface=normal;textAlign=Paint.Align.RIGHT
            textSize=(h*0.20f).coerceIn(8.5f,11f)
        }
        val maxRightW=(reserve-padX*0.6f).coerceAtLeast(24f)
        while(numPaint.textSize>10f && numPaint.measureText(numText)>maxRightW) numPaint.textSize-=1f
        val unitW=if(unitText.isNotBlank()) unitPaint.measureText(unitText) else 0f
        val numW=numPaint.measureText(numText)
        val inlineUnit=unitText.isNotBlank() && numW+3f+unitW<=maxRightW
        val rightBlockW=if(inlineUnit) numW+3f+unitW else max(numW,unitW)
        val rightX=w-padX
        if(inlineUnit) {
            val nfm=numPaint.fontMetrics
            val baseY=h/2f-(nfm.ascent+nfm.descent)/2f
            c.drawText(unitText,rightX,baseY,unitPaint)
            c.drawText(numText,rightX-unitW-3f,baseY,numPaint)
        } else if(unitText.isNotBlank()) {
            val nfm=numPaint.fontMetrics;val nh=nfm.descent-nfm.ascent
            val ufm=unitPaint.fontMetrics;val uh=ufm.descent-ufm.ascent
            val topY=(h-(nh+1f+uh))/2f
            c.drawText(numText,rightX,topY-nfm.ascent,numPaint)
            val uDraw=TextUtils.ellipsize(unitText,unitPaint,maxRightW,TextUtils.TruncateAt.END).toString()
            c.drawText(uDraw,rightX,topY+nh+1f-ufm.ascent,unitPaint)
        } else {
            val nfm=numPaint.fontMetrics
            c.drawText(numText,rightX,h/2f-(nfm.ascent+nfm.descent)/2f,numPaint)
        }

        val leftW=(w-padX*2-rightBlockW-8f).coerceAtLeast(24f)
        val titleSize=(h*0.26f).coerceIn(minText.coerceAtMost(12f),14.5f)
        val titleH=textHeight(titleSize,true)
        val dateText=if(e.showDate) widgetDate(e,clock) else ""
        val dateSize=(titleSize*0.80f).coerceIn(9f,11.5f)
        val dateH=textHeight(dateSize)
        val showDate=dateText.isNotBlank() && titleH+2f+dateH<=h-6f
        val textBlockH=titleH+(if(showDate) 2f+dateH else 0f)
        val textTop=(h-textBlockH)/2f
        drawRegion(c,TextRegion(e.title,RectF(padX,textTop,padX+leftW,textTop+titleH),titleSize,strong=true,lines=1),DawnArt.STAR_CREAM,context)
        if(showDate) {
            drawRegion(c,TextRegion(dateText,RectF(padX,textTop+titleH+2f,padX+leftW,textTop+textBlockH),dateSize,secondary=true,lines=1),Color.argb(155,0xFF,0xE9,0xD6),context)
        }
        if(showDivider) {
            val divPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.argb(22,255,255,255);strokeWidth=1f }
            c.drawLine(padX,h-.5f,w-padX,h-.5f,divPaint)
        }
    }

    private fun renderDawnMulti(c:Canvas,w:Float,h:Float,events:List<Event>,plan:Plan,config:WidgetConfig,context:Context?,liveSeconds:Boolean,clock:Clock,minText:Float,rx:Float) {
        val low=DeviceTier.low
        val slots=plan.slots
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader=LinearGradient(0f,0f,w*.78f,h,intArrayOf(DawnArt.BG,0xFF07080E.toInt(),DawnArt.SKY_D),floatArrayOf(0f,0.56f,1f),Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,w,h,p)
        p.shader=null
        if(!low) DawnArt.drawGrain(c,w,h,8)

        when(plan.style) {
            WidgetStyle.LIST -> {
                val headerH=dawnListHeaderHeight(w,h,WidgetTheme.DAWN,WidgetStyle.LIST)
                val padX=if(w>=220f) 18f else if(w>=160f) 14f else 10f
                if(headerH>0f) {
                    val hy=headerH*.54f
                    val starR=if(w>=190f) 4.4f else 3.4f
                    val starGap=if(w>=190f) 14f else 11f
                    val starPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL;color=DawnArt.DISC_CREAM }
                    DawnArt.drawFourPointStar(c,padX+starR,hy,starR,starPaint)
                    val kicker=tr("DAYBOUND · SẮP TỚI").uppercase(Lang.locale)
                    val maxKickerW=(w-padX*2-starGap).coerceAtLeast(40f)
                    val headPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color=DawnArt.CREAM;textSize=if(w>=190f) 10.5f else 8.8f;typeface=DawnArt.semiboldTypeface
                        letterSpacing=if(w>=190f) 0.12f else 0.04f
                    }
                    while(headPaint.textSize>7.2f && headPaint.measureText(kicker)>maxKickerW) headPaint.textSize-=0.4f
                    val fm=headPaint.fontMetrics
                    c.drawText(kicker,padX+starGap,hy-(fm.ascent+fm.descent)/2f,headPaint)
                    val metaText=tr("%s sự kiện",events.size)
                    val metaPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color=Color.argb(180,0xFF,0xE9,0xD6);textSize=11f;typeface=normal;textAlign=Paint.Align.RIGHT
                    }
                    val kickerRight=padX+starGap+headPaint.measureText(kicker)
                    val metaLeft=w-padX-metaPaint.measureText(metaText)
                    if(metaLeft>kickerRight+8f) {
                        val mfm=metaPaint.fontMetrics
                        c.drawText(metaText,w-padX,hy-(mfm.ascent+mfm.descent)/2f,metaPaint)
                    }
                    val hLine=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=DawnArt.alpha(DawnArt.CREAM,48);strokeWidth=1f }
                    c.drawLine(padX,headerH-1f,w-padX,headerH-1f,hLine)
                }
                slots.forEachIndexed { idx,slot ->
                    c.save();c.translate(slot.x,slot.y);c.clipRect(0f,0f,slot.w,slot.h)
                    drawDawnRisingListRow(c,slot,context,liveSeconds,clock,minText,padX,idx<slots.lastIndex && abs(slot.x-slots[idx+1].x)<1f)
                    c.restore()
                }
            }
            WidgetStyle.HERO -> {
                val first=slots.first()
                c.save();c.translate(first.x,first.y);c.clipRect(0f,0f,first.w,first.h)
                drawDawnSingleCard(c,first.event,first.w,first.h,context,liveSeconds,clock,config.progressBar,WidgetBorder.THIN,0f)
                c.restore()
                val rest=slots.drop(1)
                val padX=if(rest.firstOrNull()?.w ?: w>=180f) 14f else 10f
                rest.forEachIndexed { idx,slot ->
                    c.save();c.translate(slot.x,slot.y);c.clipRect(0f,0f,slot.w,slot.h)
                    drawDawnRisingListRow(c,slot,context,liveSeconds,clock,minText,padX,idx<rest.lastIndex)
                    c.restore()
                }
            }
            else -> {
                slots.forEach { slot ->
                    c.save();c.translate(slot.x,slot.y);c.clipRect(0f,0f,slot.w,slot.h)
                    drawDawnSingleCard(c,slot.event,slot.w,slot.h,context,liveSeconds,clock,ProgressStyle.NONE,WidgetBorder.THIN,0f)
                    c.restore()
                }
                slots.forEach { slot ->
                    if(slot.x>0.5f) {
                        val divP=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth=1f;color=DawnArt.alpha(DawnArt.CREAM,36) }
                        c.drawLine(slot.x,slot.y,slot.x,slot.y+slot.h,divP)
                    }
                    if(slot.y>0.5f) {
                        val divP=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth=1f;color=DawnArt.alpha(DawnArt.CREAM,36) }
                        c.drawLine(slot.x,slot.y,slot.x+slot.w,slot.y,divP)
                    }
                }
            }
        }
        footerRegion(plan,w,minText)?.let { label ->
            drawRegion(c,label,Color.argb(194,0xFF,0xE9,0xD6))
        }
        if(config.border==WidgetBorder.NONE) {
            DawnArt.drawCardBorder(c,w,h,rx,DawnArt.DAWN_PALETTE)
        } else if(config.border==WidgetBorder.THIN) {
            drawBorder(c,w,h,false)
        }
    }

    data class PosterText(val kind:String,val text:String,val box:RectF,val ink:TextPaint,
                                   val deadline:Long?=null,val marker:Int?=null,val alignRight:Boolean=false)

    private val nightAccents=intArrayOf(0x4f8bff,0x1fb894,0xff5a65,0xa274f2,0xe8902f,0x45c2dc)
    private val dayAccents=intArrayOf(0x2457d6,0x0b7f68,0xcf3743,0x7a45c9,0xad5f10,0x17819c)
    internal fun posterAccent(e:Event,day:Boolean):Int {
        if(e.colorStart==null && e.palette in nightAccents.indices)
            return opaque((if(day) dayAccents else nightAccents)[e.palette])
        return accessibleAccent(opaque(colors(e).first),if(day) 0xfff5ebdd.toInt() else 0xff121935.toInt())
    }

    /** What a poster widget says about a day: [ends] only when its last hours tick. */
    internal class PosterCount(val value:String,val unit:String,val past:Boolean,val ends:Long?,val rest:String="")
    internal fun posterCount(e:Event,clock:Clock):PosterCount {
        val occ=Countdown.occurrence(e,clock)
        val ms=occ.instant.toEpochMilli()-clock.millis()
        val under=Countdown.under(e,clock)!=null;val live=ms in 1L until 86400000L && !under
        val days=abs(Countdown.countedDays(e,clock))
        // Whole hours left, the same as inside the app.
        val n=if(live) (ms/3600000).coerceAtLeast(1) else if(occ.past && e.after==AfterPolicy.ZERO) 0L else days
        val today=occ.date==java.time.LocalDate.now(Countdown.eventClock(e,clock))
        if(occ.past && today) return PosterCount(tr("Đã qua"),"",false,null)
        // Same words as in the app; a long custom message has no room beside a title.
        if(!live && !occ.past && days==0L && today)
            return PosterCount(if(under) tr("Ngày cuối") else tr(e.todayMessage.trim().takeIf { it.length in 1..9 } ?: "Hôm nay"),"",false,null)
        if(!live && n>0) Countdown.far(e,clock)?.let { (value,unit,rest) -> return PosterCount(value.toString(),Lang.unit(unit,value),occ.past,null,rest) }
        return PosterCount(n.toString(),Lang.unit(if(live) CountUnit.HOURS else CountUnit.DAYS,n),occ.past && n>0,
            if(live && (e.liveLastDay || e.display==DisplayMode.LIVE)) occ.instant.toEpochMilli() else null)
    }
    internal fun posterText(plan:Plan,w:Float,h:Float,day:Boolean,clock:Clock,rain:Boolean=false,context:Context?=null):List<PosterText> =
        WidgetScenes.texts(plan,w,h,if(rain) WidgetTheme.RAIN else if(day) WidgetTheme.DAY else WidgetTheme.NIGHT,clock,context)

    /** The square beside the editor: the widget itself. */
    internal fun editorPoster(event:Event,side:Float,pixels:Int,config:WidgetConfig,context:Context?=null):Bitmap {
        val size=sqrt(pixels.toDouble()).toInt().coerceAtLeast(1)
        val bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
        val clock=Clock.systemDefaultZone()
        WidgetScenes.draw(bitmap,plan(listOf(event),side,side,config),side,side,config.theme,ProgressStyle.BAR,Clock.fixed(clock.instant(),clock.zone),null,context)
        return bitmap
    }

    fun render(events:List<Event>,widthDp:Float,heightDp:Float,config:WidgetConfig=WidgetConfig(theme=WidgetTheme.EVENT),context:Context?=null,liveSeconds:Boolean=false,maxPixels:Int=MAX_BITMAP_PIXELS,clock:Clock=Clock.systemDefaultZone(),onClock:((PosterText)->Unit)?=null):Bitmap {
        val size=normalizeSize(widthDp,heightDp);val w=size.width;val h=size.height
        val minText=minTextSize(context)
        val plan=plan(events,w,h,config,context)
        val layout=plan.slots
        val selectedTheme=resolvedTheme(config.theme,context)
        if(selectedTheme.poster) {
            val still=Clock.fixed(clock.instant(),clock.zone)
            // As sharp as the screen where the budget allows it; launchers scale anything smaller up.
            val scale=min((context?.resources?.displayMetrics?.density ?: 2f).coerceIn(2f,4f),sqrt(maxPixels.coerceAtLeast(1)/(w*h)))
            val out=Bitmap.createBitmap(max(1,floor(w*scale).toInt()),max(1,floor(h*scale).toInt()),Bitmap.Config.ARGB_8888)
            if(layout.isEmpty()) WidgetScenes.drawEmpty(out,w,h,selectedTheme,config.liquid,still,context)
            else WidgetScenes.draw(out,plan,w,h,selectedTheme,if(config.style==WidgetStyle.RING) ProgressStyle.CONSTELLATION else config.progressBar,still,onClock,context)
            return out
        }
        if(layout.size<=1) return cell(events.firstOrNull(),w,h,selectedTheme,context,liveSeconds,maxPixels=maxPixels,glass=config.glass,glassStyle=config.glassStyle,glassSheen=config.glassSheen,clock=clock,style=plan.style,progressBar=config.progressBar,bgColor=config.bgColor,bgOpacity=config.bgOpacity,border=config.border,numberFont=config.numberFont)
        return bitmap(w,h,maxPixels) { c,px ->
            val stampBorder=config.border==WidgetBorder.STAMP
            val isDawnMulti=selectedTheme==WidgetTheme.DAWN
            if(stampBorder) {
                val notchR=(min(w,h)*.021f).coerceIn(1.5f,3.0f)
                val pitch=(notchR*4.2f).coerceIn(7.2f,12.6f)
                val paperPad=(min(w,h)*.042f).coerceIn(3.5f,6f)
                c.save()
                c.clipPath(DawnArt.stampPerforatedPath(w,h,notchR,pitch))
                c.drawColor(DawnArt.PAPER_CREAM)
                c.translate(paperPad,paperPad)
                c.scale((w-paperPad*2)/w,(h-paperPad*2)/h)
                c.clipRect(0f,0f,w,h)
            } else {
                c.save();c.clipPath(if(isDawnMulti) dawnOutline(w,h) else outline(w,h))
            }
            if(isDawnMulti) {
                renderDawnMulti(c,w,h,events,plan,config,context,liveSeconds,clock,minText,dawnCornerRadius(w,h))
                c.restore()
                return@bitmap
            }
            if(selectedTheme==WidgetTheme.GLASS || selectedTheme==WidgetTheme.GLASS_LIGHT)
                glass(c,w,h,config.glass,config.glassStyle,config.glassSheen,light=selectedTheme==WidgetTheme.GLASS_LIGHT)
            else c.drawColor(if(selectedTheme==WidgetTheme.EVENT) NEUTRAL else surfaceFill(selectedTheme,config.glass,config.bgColor,config.bgOpacity))
            // Multi-event widgets follow the reference: one neutral surface; with "Theo màu sự kiện" each number is filled with its event gradient and pattern.
            val theme=when(selectedTheme) {
                WidgetTheme.LIGHT -> WidgetTheme.LIGHT
                WidgetTheme.GLASS_LIGHT -> WidgetTheme.GLASS_LIGHT
                WidgetTheme.EVENT -> WidgetTheme.EVENT
                WidgetTheme.CUSTOM -> WidgetTheme.CUSTOM
                else -> WidgetTheme.DARK
            }
            val lightBg=isLightSurface(selectedTheme,config.bgColor)
            if(plan.style==WidgetStyle.LIST) {
                renderClassicList(c,w,h,plan,selectedTheme,config,context,liveSeconds,clock,minText)
            } else {
                val shared=sharedScale(plan,w,h,liveSeconds,minText,clock,config.numberFont)
                layout.forEach { slot ->
                    val isFeatured=isFeaturedSlot(plan,slot)
                    val cellInsets=slotInsets(slot,plan,w,h)
                    c.save();c.translate(slot.x,slot.y);c.clipRect(0f,0f,slot.w,slot.h)
                    drawCell(c,slot.event,slot.w,slot.h,theme,context,liveSeconds,true,slot.role,slot.alignIcons,insets=cellInsets,widgetHeight=h,clock=clock,featured=isFeatured,shared=if(isFeatured) null else shared,style=plan.style,progressBar=if(plan.style==WidgetStyle.HERO && isFeatured) config.progressBar else ProgressStyle.NONE,bgColor=config.bgColor,bgOpacity=config.bgOpacity,border=WidgetBorder.NONE,numberFont=config.numberFont);c.restore()
                }
            }
            drawSeparators(c,w,h,lightBg,layout,px,outerMargin(w,h))
            footerRegion(plan,w,minText)?.let { label ->
                val bg=if(selectedTheme==WidgetTheme.EVENT) NEUTRAL else surface(selectedTheme,config.glass,config.bgColor)
                val fg=if(selectedTheme==WidgetTheme.LIGHT || selectedTheme==WidgetTheme.GLASS_LIGHT) Color.rgb(0x11,0x11,0x13) else if(lightBg) Color.rgb(25,34,52) else Color.WHITE
                val ink=secondaryInk(fg,bg,bg,selectedTheme,seamless=true,glass=config.glass,bgColor=config.bgColor)
                drawRegion(c,label,ink)
            }
            if(config.border==WidgetBorder.THIN) drawBorder(c,w,h,lightBg)
            c.restore()
        }
    }
    private fun drawSeparators(c:Canvas,w:Float,h:Float,lightBg:Boolean,slots:List<Slot>,pixelWidth:Float,margin:Float) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=if(lightBg) Color.argb(31,0,0,0) else Color.argb(31,255,255,255)
            strokeWidth=pixelWidth
        }
        slots.forEach { slot ->
            if(slot.x>0) {
                val top=max(slot.y,margin)
                val bottom=min(slot.y+slot.h,h-margin)
                if(bottom>top) c.drawLine(slot.x,top,slot.x,bottom,p)
            }
            if(slots.any { previous ->
                previous!==slot && abs(previous.y+previous.h-slot.y)<.1f &&
                    previous.x<slot.x+slot.w && slot.x<previous.x+previous.w
            }) {
                val left=max(slot.x,margin)
                val right=min(slot.x+slot.w,w-margin)
                if(right>left) c.drawLine(left,slot.y,right,slot.y,p)
            }
        }
    }
    fun cell(e:Event?,widthDp:Float,heightDp:Float,theme:WidgetTheme=WidgetTheme.EVENT,context:Context?=null,liveSeconds:Boolean=false,seamless:Boolean=false,role:Role=Role.FEATURE,maxPixels:Int=MAX_BITMAP_PIXELS,glass:Int=55,glassStyle:GlassStyle=GlassStyle.EVEN,glassSheen:GlassSheen=GlassSheen.SOFT,clock:Clock=Clock.systemDefaultZone(),style:WidgetStyle=WidgetStyle.SINGLE,progressBar:ProgressStyle=ProgressStyle.NONE,bgColor:Int=0xFF1C1C1E.toInt(),bgOpacity:Int=100,border:WidgetBorder=WidgetBorder.NONE,numberFont:NumberFont=NumberFont.DEFAULT,liquid:Int=0):Bitmap {
        val size=normalizeSize(widthDp,heightDp)
        if(theme.poster && e!=null) return render(listOf(e),widthDp,heightDp,WidgetConfig(theme=theme,style=style,liquid=liquid),context,liveSeconds,maxPixels,clock)
        return bitmap(size.width,size.height,maxPixels) { c,_ -> drawCell(c,e,size.width,size.height,resolvedTheme(theme,context),context,liveSeconds,seamless,role,glass=glass,glassStyle=glassStyle,glassSheen=glassSheen,clock=clock,style=style,progressBar=progressBar,bgColor=bgColor,bgOpacity=bgOpacity,border=border,numberFont=numberFont) }
    }

    /** Ink regions are used directly by the renderer, including the reserved footer. */
    data class TextRegion(val text:String,val bounds:RectF,val size:Float,val strong:Boolean=false,val accent:Boolean=false,val secondary:Boolean=false,val lines:Int=1,val centered:Boolean=false,val end:Boolean=false,val tight:Boolean=false)
    data class ContentLayout(val regions:List<TextRegion>,val counterBounds:RectF,val role:Role,val titleSize:Float=0f,val numberSize:Float?=null,val labelSize:Float?=null)
    private fun textHeight(size:Float,strong:Boolean=false):Float=paint(size,Color.WHITE,strong).fontMetrics.let { ceil(it.descent-it.ascent) }
    private fun fitAtLeast(text:String,maximum:Float,minimum:Float,width:Float,height:Float,strong:Boolean=false):Float {
        val floor=minimum.coerceAtLeast(1f)
        var size=maximum.coerceAtLeast(floor)
        while(size>floor && (paint(size,Color.WHITE,strong).measureText(text)>width || textHeight(size,strong)>height)) {
            size=(size-.5f).coerceAtLeast(floor)
        }
        return size
    }
    internal fun titleStaticLayout(title:String,size:Float,width:Float,lines:Int,tight:Boolean=false,paintOverride:TextPaint?=null,alignment:Layout.Alignment=Layout.Alignment.ALIGN_NORMAL):StaticLayout=
        StaticLayout.Builder.obtain(title,0,title.length,paintOverride ?: paint(size,Color.WHITE,true),width.toInt().coerceAtLeast(1))
            .setAlignment(alignment).setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
            .apply { if(tight && lines>1) setLineSpacing(0f,.92f) }.build()
    private fun fitTitleSize(title:String,preferred:Float,minimum:Float,width:Float,lines:Int,tight:Boolean=false):Float {
        val floor=minimum.coerceAtLeast(1f)
        var size=preferred.coerceAtLeast(floor)
        while(size>floor) {
            val fits=if(lines<=1) paint(size,Color.WHITE,strong=true).measureText(title)<=width
                else titleStaticLayout(title,size,width,lines,tight).let { it.lineCount<=lines && it.getEllipsisCount(it.lineCount-1)==0 }
            if(fits) break
            size=(size-.5f).coerceAtLeast(floor)
        }
        return size
    }
    private fun titleHeight(title:String,size:Float,width:Float,lines:Int,tight:Boolean=false):Float =
        titleStaticLayout(title,size,width,lines,tight).height.toFloat()

    private fun digitHeight(value:String,size:Float,numberFont:NumberFont=NumberFont.DEFAULT):Float {
        val ink=Rect()
        paint(size,Color.WHITE,strong=true,accent=true,numberFont=numberFont).getTextBounds(value,0,value.length,ink)
        return ink.height().toFloat().coerceAtLeast(1f)
    }

    private fun fitCounter(value:String,limit:Float,width:Float,height:Float,numberFont:NumberFont=NumberFont.DEFAULT):Float {
        val probe=paint(limit,Color.WHITE,strong=true,accent=true,numberFont=numberFont)
        val plain=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=limit;typeface=accentTypeface(numberFont,limit) }
        val maxWidth=(width-.5f).coerceAtLeast(1f)
        val measured=max(probe.measureText(value),plain.measureText(value)).coerceAtLeast(1f)
        var size=(limit*minOf(1f,maxWidth/measured,height/digitHeight(value,limit,numberFont))).coerceAtLeast(1f)
        fun sync() {
            val tf=accentTypeface(numberFont,size)
            probe.textSize=size;probe.typeface=tf
            plain.textSize=size;plain.typeface=tf
        }
        sync()
        while(size>1f && (max(probe.measureText(value),plain.measureText(value))>maxWidth || digitHeight(value,size,numberFont)>height)) {
            size=(size-.5f).coerceAtLeast(1f)
            sync()
        }
        return size
    }

    fun contentLayout(e:Event,widthDp:Float,heightDp:Float,role:Role=Role.FEATURE,liveSeconds:Boolean=false,includePhotoFrame:Boolean=true,alignIcons:Boolean=true,minText:Float=MIN_TEXT_SP,insets:RectF?=null,widgetHeight:Float=heightDp,clock:Clock=Clock.systemDefaultZone(),featured:Boolean=true,sharedTitleSize:Float?=null,sharedNumberSize:Float?=null,sharedLabelSize:Float?=null,numberFont:NumberFont=NumberFont.DEFAULT):ContentLayout {
        val size=normalizeSize(widthDp,heightDp)
        val w=size.width
        val h=size.height
        val compact=role==Role.COMPACT || isCompactCell(w,h)
        val numberCap=if(!compact && featured && h>=140f) 3.1f else 2.4f
        // shortcut: ColorOS scales reported widget sizes down unevenly (2×2 129×147→1.00, 3×2 244×179→0.79, 4×2 290×158→0.90, 5×2 416×179→0.80, 3×1 189×87→1.00), so title scales with widgetHeight to keep real sp uniform; revisit if OplusLauncher stops scaling.
        val baseTitle=(0.105f*widgetHeight).coerceIn(13f,19f)
        val preferredTitle=max(minText,if(compact) baseTitle*.95f else baseTitle)
        val effectivePreferredTitle=sharedTitleSize?.let { min(preferredTitle,it).coerceAtLeast(minText) } ?: preferredTitle
        val padLeft=insets?.left ?: when {
            w>=240f && h>=100f -> 16f
            w>=150f && h>=120f -> 14f
            w>=120f && h>=120f -> 12f
            w<80f -> 6f
            compact && w<=110f -> 8f
            compact -> (w*.085f).coerceIn(10f,16f)
            else -> (w*.09f).coerceIn(10f,16f)
        }
        val padRight=insets?.right ?: padLeft
        val padTop=insets?.top ?: when {
            w>=240f && h>=100f -> 16f
            w>=150f && h>=120f -> 14f
            w>=120f && h>=120f -> 12f
            compact -> (h*.12f).coerceIn(6f,10f)
            else -> (h*.065f).coerceIn(6f,16f)
        }
        val padBottom=insets?.bottom ?: padTop
        val allComponents=Countdown.components(e,clock=clock,seconds=liveSeconds)
        val date=widgetDate(e,clock=clock)
        val dateDesired=max(minText,effectivePreferredTitle*.86f)
        val minLabelH=textHeight(minText)
        val minDigitH=digitHeight("0",minText,numberFont)
        val minRowH=minLabelH+4f+minDigitH
        fun columnsFor(count:Int,availW:Float):Int=when {
            count<=1 -> 1
            compact -> minOf(count,if(count>4 && availW>=57f) 3 else 2)
            count>4 -> minOf(count,maxOf(2,(availW/23f).toInt()).coerceAtMost(4))
            availW/count>=25f -> count
            else -> minOf(count,2)
        }
        fun columnGap(cols:Int,availW:Float):Float=if(cols<=1) 0f else if(compact) 3f else (availW*.05f).coerceIn(3f,16f)
        fun componentsFit(items:List<CountComponent>,availW:Float,availH:Float):Boolean {
            if(items.isEmpty()) return true
            val cols=columnsFor(items.size,availW)
            val rows=ceil(items.size.toFloat()/cols).toInt()
            val rowH=availH/rows
            if(rowH<minRowH) return false
            val gap=columnGap(cols,availW)
            val groupW=(availW-gap*(cols-1))/cols
            val numPaint=paint(minText,Color.WHITE,strong=true,accent=true,numberFont=numberFont)
            val lblPaint=paint(minText,Color.WHITE,false)
            return items.all { ceil(numPaint.measureText(it.text))+1f<=groupW && ceil(lblPaint.measureText(it.label))+1f<=groupW }
        }
        val inlineGap=3.5f
        fun minStackedWidth(c:CountComponent):Float {
            val minNumW=ceil(paint(minText,Color.WHITE,strong=true,accent=true,numberFont=numberFont).measureText(c.text))
            val minLblW=ceil(paint(minText,Color.WHITE).measureText(c.label))
            return max(minNumW,minLblW)+2f
        }
        fun inlineWidth(c:CountComponent,labelSize:Float,numSize:Float):Float {
            val numW=ceil(paint(numSize,Color.WHITE,strong=true,accent=true,numberFont=numberFont).measureText(c.text))+1f
            val lblW=ceil(paint(labelSize,Color.WHITE).measureText(c.label))+2f
            return numW+inlineGap+lblW
        }
        val regions=mutableListOf<TextRegion>()
        // One type scale: counter ≤ ~3× the title, unit and date ≈ .86× it, so nothing balloons or shrinks alone.
        var titleRef=minText
        var resolvedTitleSize=minText
        var resolvedNumberSize:Float?=null
        var resolvedLabelSize:Float?=null
        val countBounds:RectF
        val components:List<CountComponent>
        val useInlineStamp:Boolean
        if(compact) {
            val availH=(h-padTop-padBottom).coerceAtLeast(1f)
            val labelBase=(if(availH>=42f) dateDesired else minText).let { b -> sharedLabelSize?.let { min(b,it).coerceAtLeast(minText) } ?: b }
            val labelBaseH=textHeight(labelBase)
            val estGap=if(availH>=labelBaseH+4f+minDigitH) 4f else 2f
            val numEstH=(availH-labelBaseH-estGap).coerceAtLeast(minDigitH)
            val numEstCap=(effectivePreferredTitle*numberCap).let { cap -> sharedNumberSize?.let { min(cap,it) } ?: cap }
            val numEstSize=fitCounter("00",numEstH*1.6f,w*.4f,numEstH,numberFont).coerceAtMost(numEstCap).coerceAtLeast(minText)
            // Same column width for every row up to two digits, so list values line up.
            fun unit(c:CountComponent):Float {
                val numPaint=paint(numEstSize,Color.WHITE,strong=true,accent=true,numberFont=numberFont)
                val numText=if(role==Role.COMPACT) max(numPaint.measureText("00"),numPaint.measureText(c.text))
                    else numPaint.measureText(c.text)
                val lblPaint=paint(labelBase,Color.WHITE)
                val lblText=if(role==Role.COMPACT) max(lblPaint.measureText(c.label),lblPaint.measureText(tr("tháng")))
                    else lblPaint.measureText(c.label)
                return max(numText,lblText)+(if(role==Role.COMPACT) 4f else 2f)
            }
            val leadingIcon=role==Role.COMPACT && e.icon.isNotBlank() && w>=175 && h>=40
            val iconSlot=leadingIcon || (alignIcons && role==Role.COMPACT && w>=230 && h>=40)
            // Keep the slot even without an icon so list titles line up, but only when some row has one.
            val left=padLeft+if(iconSlot) 23f else 0f
            val minLeftW=if(w<=110f) 46f else min(56f,(w-left-padRight)*.45f)
            val totalAvailW=(w-padRight-left-6f).coerceAtLeast(22f)
            val maxCountW=(totalAvailW-minLeftW).coerceAtLeast(22f)
            val hardMaxCountW=(totalAvailW-22f).coerceAtLeast(22f)
            fun desiredStacked(items:List<CountComponent>)=when(items.size) {
                0 -> min(w*.46f,104f)
                1 -> unit(items.single())
                2 -> items.maxOf { unit(it) }*2+3f
                else -> min(152f,w*.48f)
            }
            var shown=allComponents
            while(shown.size>1 && !componentsFit(shown,desiredStacked(shown).coerceAtMost(maxCountW),availH)) {
                shown=shown.dropLast(1)
            }
            if(!featured && shown.size>1) {
                val cw=desiredStacked(shown).coerceAtLeast(22f).coerceAtMost(maxCountW)
                val lw=(w-padRight-cw-left-6f).coerceAtLeast(1f)
                if(paint(effectivePreferredTitle,Color.WHITE,strong=true).measureText(e.title)>lw) shown=shown.take(1)
            }
            val worstMinInline=ceil(paint(minText,Color.WHITE,strong=true,accent=true,numberFont=numberFont).measureText("00"))+1f+
                inlineGap+ceil(paint(minText,Color.WHITE).measureText(tr("tháng")))+2f
            val inlineOk=numberFont==NumberFont.STAMP && shown.size==1 &&
                (totalAvailW>=max(worstMinInline,inlineWidth(shown.single(),minText,minText))+30f || availH<minRowH)
            if(shown.size==1 && (if(inlineOk) inlineWidth(shown.single(),minText,minText) else minStackedWidth(shown.single()))>hardMaxCountW) {
                shown.single().unit?.let { u -> shown=listOf(shown.single().copy(label=Lang.shortUnit(u))) }
            }
            useInlineStamp=inlineOk
            val minRequiredW=when {
                shown.isEmpty() -> {
                    val todayText=Countdown.counter(e,clock=clock,seconds=liveSeconds).number
                    min(ceil(paint(minText,Color.WHITE,strong=true,accent=true,numberFont=numberFont).measureText(todayText))+2f,hardMaxCountW)
                }
                inlineOk -> inlineWidth(shown.single(),minText,minText)
                shown.size==1 -> minStackedWidth(shown.single())
                else -> {
                    val cols=columnsFor(shown.size,maxCountW)
                    shown.maxOf { minStackedWidth(it) }*cols+columnGap(cols,maxCountW)*(cols-1)
                }
            }
            val desiredW=if(inlineOk) {
                val c=shown.single()
                val inlineLblDesired=max(minText,effectivePreferredTitle*.74f).let { d -> sharedLabelSize?.let { min(d,it).coerceAtLeast(minText) } ?: d }
                val inlineNumMaxH=min(availH,max(minDigitH,effectivePreferredTitle*1.2f))
                val inlineNumEst=fitCounter(c.text,inlineNumMaxH*1.6f,w*.35f,inlineNumMaxH,numberFont).coerceAtMost(numEstCap).coerceAtLeast(minText)
                inlineWidth(c,inlineLblDesired,inlineNumEst)
            } else desiredStacked(shown)
            val countMaxW=max(maxCountW,minRequiredW.coerceAtMost(hardMaxCountW))
            val countWidth=desiredW.coerceAtLeast(minRequiredW.coerceAtMost(hardMaxCountW)).coerceAtLeast(22f).coerceAtMost(countMaxW)
            val countLeft=w-padRight-countWidth
            val leftWidth=(countLeft-left-6f).coerceAtLeast(1f)
            val dateGap=2f
            val titleSize1=fitTitleSize(e.title,effectivePreferredTitle,minText,leftWidth,1)
            val titleLineH=textHeight(titleSize1,true)
            val rawDateSize=fitAtLeast(date,max(minText,titleSize1*.86f),minText,leftWidth,(availH-titleLineH-dateGap).coerceAtLeast(1f))
            val dateH=textHeight(rawDateSize)
            val dateVisible=e.showDate &&
                (shown.size==allComponents.size || (w>=150f && h>=80f)) &&
                paint(minText,Color.WHITE).measureText(date)<=leftWidth+.5f &&
                titleLineH+dateGap+dateH<=availH
            val beforeDate=if(dateVisible) dateH+dateGap else 0f
            val maxTitleHeight=(availH-beforeDate).coerceAtLeast(1f)
            val minTwoLineH=titleHeight(e.title,minText,leftWidth,2,tight=true)
            val lines=if(leftWidth>=44f && (titleLineH*2<=maxTitleHeight || minTwoLineH<=maxTitleHeight)) 2 else 1
            var titleSize=fitTitleSize(e.title,effectivePreferredTitle,minText,leftWidth,lines,tight=lines>1)
            var tightCompact=false
            if(lines>1) {
                while(titleSize>minText && titleHeight(e.title,titleSize,leftWidth,2,tight=true)>maxTitleHeight) {
                    titleSize=(titleSize-.5f).coerceAtLeast(minText)
                }
                tightCompact=titleHeight(e.title,titleSize,leftWidth,2,tight=false)>maxTitleHeight
            }
            val dateSize=min(rawDateSize,max(minText,titleSize*.86f)).coerceAtLeast(minText)
            val finalDateH=textHeight(dateSize)
            val finalBeforeDate=if(dateVisible) finalDateH+dateGap else 0f
            titleRef=titleSize
            resolvedTitleSize=titleSize
            val titleH=min(titleHeight(e.title,titleSize,leftWidth,lines,tight=tightCompact),maxTitleHeight)
            val top=padTop+((availH-titleH-finalBeforeDate)/2f).coerceAtLeast(0f)
            regions+=TextRegion(e.title,RectF(left,top,left+leftWidth,top+titleH),titleSize,true,lines=lines,tight=tightCompact)
            if(leadingIcon) regions+=TextRegion(e.icon,RectF(padLeft,padTop+(availH-20f)/2f,padLeft+20,padTop+(availH+20f)/2f),14f)
            if(dateVisible) {
                val dateTop=top+titleH+dateGap
                regions+=TextRegion(date,RectF(left,dateTop,left+leftWidth,dateTop+finalDateH),dateSize,secondary=true)
            }
            countBounds=RectF(countLeft,padTop,w-padRight,h-padBottom)
            components=shown
        } else {
            val bodyWidth=(w-padLeft-padRight).coerceAtLeast(1f)
            val candidateIconW=if(e.icon.isNotBlank() && w>=90 && h>=78) 22f else 0f
            val titleGap=if(h<110f) 2f else if(h<=140f) 3f else 6f
            val framedPhoto=includePhotoFrame && e.photoEnabled && e.photoFile.isNotBlank() && !e.photoAsBackground && h>100
            val countRight=if(framedPhoto) w-minOf(54f,w*.30f)-max(20f,padRight+5f) else w-padRight
            val countW=(countRight-padLeft).coerceAtLeast(1f)
            val dateTextMinW=if(e.showDate) paint(minText,Color.WHITE).measureText(date) else 0f
            val dateFitsFull=e.showDate && dateTextMinW<=bodyWidth+.5f
            val iconFitsNextToDate=candidateIconW>0f && (!dateFitsFull || dateTextMinW<=(bodyWidth-candidateIconW).coerceAtLeast(1f)+.5f)
            val dateWidth=if(iconFitsNextToDate) (bodyWidth-candidateIconW).coerceAtLeast(1f) else bodyWidth
            val dateSize=fitAtLeast(date,dateDesired,minText,dateWidth,h*.25f)
            val dateH=textHeight(dateSize)
            val dateGap=8f
            val singleTitleSize=fitTitleSize(e.title,effectivePreferredTitle,minText,bodyWidth,1)
            val fitsOneLine=paint(singleTitleSize,Color.WHITE,strong=true).measureText(e.title)<=bodyWidth+.5f
            val tightTitle=w<80f
            val oneLineH=titleHeight(e.title,singleTitleSize,bodyWidth,1)
            val maxNumberInk=digitHeight("0",preferredTitle*numberCap,numberFont)
            val singlePrimaryTarget=if(allComponents.size<=1 && h>=90f) min(maxNumberInk,min(widgetHeight*.305f,h*.42f))+minLabelH+4f else minRowH
            val twoLineTarget=min(singlePrimaryTarget,max(minRowH*1.4f,min(widgetHeight,h)*.28f))
            var twoTitleSize=fitTitleSize(e.title,effectivePreferredTitle,minText,bodyWidth,2,tightTitle)
            var twoLineH=if(h>=88f && w>=40f) titleHeight(e.title,twoTitleSize,bodyWidth,2,tightTitle) else oneLineH
            val maxNoDateForTwo=h-padTop-padBottom-titleGap-twoLineTarget
            while(twoTitleSize>minText && twoLineH>maxNoDateForTwo) {
                twoTitleSize=(twoTitleSize-.5f).coerceAtLeast(minText)
                twoLineH=titleHeight(e.title,twoTitleSize,bodyWidth,2,tightTitle)
            }
            val dateReserve=if(dateFitsFull) dateH+dateGap else 0f
            var useTightTwo=tightTitle
            if(!useTightTwo && h>=88f && w>=40f && h-padTop-padBottom-twoLineH-titleGap-dateReserve<twoLineTarget) {
                val tightH=titleHeight(e.title,twoTitleSize,bodyWidth,2,tight=true)
                if(tightH<twoLineH) { useTightTwo=true;twoLineH=tightH }
            }
            val availableWithTwoAndDate=h-padTop-padBottom-twoLineH-titleGap-dateReserve
            val availableWithTwoNoDate=h-padTop-padBottom-twoLineH-titleGap
            val titleLines=when {
                twoLineH>oneLineH && availableWithTwoAndDate>=twoLineTarget -> 2
                !fitsOneLine && h>=88f && w>=40f && availableWithTwoNoDate>=twoLineTarget -> 2
                else -> 1
            }
            val titleSize=if(titleLines==2) twoTitleSize else singleTitleSize
            titleRef=titleSize
            resolvedTitleSize=titleSize
            val finalDateSize=min(dateSize,max(minText,titleSize*.86f)).coerceAtLeast(minText)
            val finalDateH=textHeight(finalDateSize)
            val titleH=if(titleLines==2) twoLineH else min(oneLineH,h*.33f)
            regions+=TextRegion(e.title,RectF(padLeft,padTop,w-padRight,padTop+titleH),titleSize,true,lines=titleLines,tight=if(titleLines==2) useTightTwo else tightTitle)
            val countTop=padTop+titleH+titleGap
            val availWithDate=(h-padBottom-finalDateH-dateGap-countTop).coerceAtLeast(0f)
            val availNoDate=(h-padBottom-countTop).coerceAtLeast(0f)
            // On narrow or short cards the date outranks minor components (minutes go first).
            val narrowFeature=w<140f
            // The date outranks the last bit of digit height on wide cards or 2-line titles so 2x2 cards with a progress bar keep the date.
            val dateTarget=when {
                w>=140f -> min(singlePrimaryTarget,minRowH*1.3f)
                titleLines==2 -> min(singlePrimaryTarget,max(minRowH*1.3f,twoLineTarget))
                else -> min(singlePrimaryTarget,max(minRowH*1.5f,h*.34f))
            }
            val dateVisible=dateFitsFull &&
                availWithDate>=dateTarget &&
                (allComponents.isEmpty() ||
                    if(narrowFeature) componentsFit(allComponents.take(1),countW,availWithDate)
                    else (componentsFit(allComponents,countW,availWithDate) || !componentsFit(allComponents,countW,availNoDate)))
            // Icon never displaces date or counter units; drop it first when tight.
            val showIcon=candidateIconW>0f && if(dateVisible) iconFitsNextToDate
                else (!e.showDate && availWithDate>=singlePrimaryTarget &&
                    (allComponents.isEmpty() || componentsFit(allComponents,countW,availWithDate)))
            val iconWidth=if(showIcon) candidateIconW else 0f
            val dateTop=h-padBottom-finalDateH
            if(dateVisible) regions+=TextRegion(date,RectF(padLeft,dateTop,w-padRight-iconWidth,dateTop+finalDateH),finalDateSize,secondary=true)
            if(showIcon) regions+=TextRegion(e.icon,RectF(w-padRight-iconWidth,dateTop-3,w-padRight,dateTop+finalDateH),15f)
            val bottom=if(dateVisible || showIcon) dateTop-dateGap else h-padBottom
            countBounds=RectF(padLeft,countTop,countRight,bottom.coerceAtLeast(countTop+1f))
            var shown=allComponents
            while(shown.size>1 && !componentsFit(shown,countBounds.width(),countBounds.height())) {
                shown=shown.dropLast(1)
            }
            components=shown
            useInlineStamp=numberFont==NumberFont.STAMP && shown.size==1 && inlineWidth(shown.single(),minText,minText)<=countBounds.width()
        }
        if(components.isEmpty()) {
            val value=Countdown.counter(e,clock=clock,seconds=liveSeconds).number
            val rawValueSize=fitCounter(value,countBounds.height()*1.6f,countBounds.width(),countBounds.height(),numberFont).coerceAtMost(titleRef*2.2f).coerceAtLeast(minText)
            val valueSize=sharedNumberSize?.let { min(rawValueSize,it).coerceAtLeast(minText) } ?: rawValueSize
            val ink=digitHeight(value,valueSize,numberFont).coerceAtMost(countBounds.height().coerceAtLeast(1f))
            val top=if(compact) countBounds.centerY()-ink/2 else countBounds.bottom-ink
            regions+=TextRegion(value,RectF(countBounds.left,top,countBounds.right,top+ink),valueSize,true,true,end=compact)
        } else if(useInlineStamp) {
            val comp=components.single()
            val availableWidth=countBounds.width().coerceAtLeast(1f)
            val availH=countBounds.height().coerceAtLeast(1f)
            val minNumW=ceil(paint(minText,Color.WHITE,strong=true,accent=true,numberFont=numberFont).measureText(comp.text))+1f
            val unitMaxW=(availableWidth-minNumW-inlineGap-2f).coerceAtLeast(1f)
            val unitDesired=max(minText,titleRef*.74f)
            val rawUnitSize=fitAtLeast(comp.label,unitDesired,minText,if(compact) unitMaxW else min(unitMaxW,availableWidth*.55f),availH*.52f)
            val unitSize=sharedLabelSize?.let { min(rawUnitSize,it).coerceAtLeast(minText) } ?: rawUnitSize
            val unitW=ceil(paint(unitSize,Color.WHITE).measureText(comp.label))+2f
            val unitH=min(textHeight(unitSize),availH)
            val numAvailW=(availableWidth-unitW-inlineGap).coerceAtLeast(1f)
            val maxInkH=if(compact) min(availH,max(minDigitH,titleRef*1.2f))
                else min(availH,widgetHeight*.38f).coerceAtLeast(minDigitH.coerceAtMost(availH))
            val rawNumberSize=fitCounter(comp.text,maxInkH*1.6f,numAvailW,maxInkH,numberFont).coerceAtMost(titleRef*numberCap)
            val numberSize=sharedNumberSize?.let { min(rawNumberSize,it).coerceAtLeast(1f) } ?: rawNumberSize
            resolvedNumberSize=numberSize
            resolvedLabelSize=unitSize
            val numPaint=paint(numberSize,Color.WHITE,strong=true,accent=true,numberFont=numberFont)
            val plainNum=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=numberSize;typeface=accentTypeface(numberFont,numberSize) }
            val numW=(ceil(max(numPaint.measureText(comp.text),plainNum.measureText(comp.text)))+1f).coerceAtMost(numAvailW)
            val inkHeight=digitHeight(comp.text,numberSize,numberFont).coerceAtMost(maxInkH)
            val totalW=numW+inlineGap+unitW
            val numLeft=if(compact) (countBounds.right-totalW).coerceAtLeast(countBounds.left) else countBounds.left
            val spare=(availH-inkHeight).coerceAtLeast(0f)
            val numTop=countBounds.top+if(compact) spare*.5f else spare
            val numBounds=RectF(numLeft,numTop,numLeft+numW,numTop+inkHeight)
            val unitLeft=numBounds.right+inlineGap
            val unitTop=(numBounds.bottom-unitH).coerceAtLeast(countBounds.top)
            regions+=TextRegion(comp.text,numBounds,numberSize,true,true,centered=false,end=false)
            regions+=TextRegion(comp.label,RectF(unitLeft,unitTop,(unitLeft+unitW).coerceAtMost(countBounds.right),numBounds.bottom),unitSize,secondary=true,centered=false,end=false)
        } else {
            val availableWidth=countBounds.width()
            val columns=columnsFor(components.size,availableWidth)
            val rowCount=ceil(components.size.toFloat()/columns).toInt()
            val rowHeight=countBounds.height().coerceAtLeast(1f)/rowCount
            val gap=columnGap(columns,availableWidth)
            val groupWidth=(availableWidth-gap*(columns-1))/columns
            val labelDesired=max(minText,titleRef*.86f)
            val rawLabelSize=components.minOf { fitAtLeast(it.label,labelDesired,minText,(groupWidth-1f).coerceAtLeast(1f),rowHeight*.48f) }
            val labelSize=sharedLabelSize?.let { min(rawLabelSize,it).coerceAtLeast(minText) } ?: rawLabelSize
            val labelH=min(textHeight(labelSize),rowHeight*.55f)
            val labelGap=if(rowHeight>=labelH+4f+minDigitH) 4f else if(rowHeight>=labelH+2f+minDigitH) 2f else 1f
            val numberH=(rowHeight-labelH-labelGap).coerceAtLeast(1f)
            val maxInkH=if(compact) numberH
                else min(numberH,widgetHeight*(if(columns==1 && rowCount==1) .36f else .32f)).coerceAtLeast(minDigitH.coerceAtMost(numberH))
            val rawNumberSize=components.minOf { fitCounter(it.text,maxInkH*1.6f,groupWidth,maxInkH,numberFont) }.coerceAtMost(titleRef*numberCap)
            val numberSize=sharedNumberSize?.let { min(rawNumberSize,it).coerceAtLeast(1f) } ?: rawNumberSize
            resolvedNumberSize=numberSize
            resolvedLabelSize=labelSize
            val inkHeight=components.maxOf { digitHeight(it.text,numberSize,numberFont) }.coerceAtMost(maxInkH)
            val packed:Pair<List<Float>,Float>?=if(!compact && w/h>=1.8f && components.size>1 && rowCount==1) {
                val numPaint=paint(numberSize,Color.WHITE,strong=true,accent=true,numberFont=numberFont)
                val plainNum=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=numberSize;typeface=accentTypeface(numberFont,numberSize) }
                val lblPaint=paint(labelSize,Color.WHITE)
                val widths=components.map { c ->
                    ceil(maxOf(numPaint.measureText(c.text),plainNum.measureText(c.text),lblPaint.measureText(c.label)))+1f
                }
                val packGap=when {
                    widths.sum()+15f*(components.size-1)<=availableWidth -> 15f
                    widths.sum()+14f*(components.size-1)<=availableWidth -> 14f
                    else -> null
                }
                packGap?.let { widths to it }
            } else null
            var packedX=countBounds.left
            components.forEachIndexed { index,component ->
                val cw=packed?.first?.get(index) ?: groupWidth
                val x=if(packed!=null) packedX.also { packedX+=cw+packed.second } else countBounds.left+(index%columns)*(groupWidth+gap)
                val rowTop=countBounds.top+(index/columns)*rowHeight
                val spare=(rowHeight-inkHeight-labelH-labelGap).coerceAtLeast(0f)
                // A card reads top-down: title, then the counter resting on the date (or right below title when packed left); list rows centre it.
                val top=rowTop+if(packed!=null) min(spare,4f) else spare*(if(compact || rowCount>1) .5f else 1f)
                val labelTop=top+inkHeight+labelGap
                val center=packed==null && !compact && columns>1
                regions+=TextRegion(component.text,RectF(x,top,x+cw,top+inkHeight),numberSize,true,true,centered=center,end=compact)
                regions+=TextRegion(component.label,RectF(x,labelTop,x+cw,labelTop+labelH),
                    fitAtLeast(component.label,labelSize,minText,(cw-1f).coerceAtLeast(1f),labelH),secondary=true,centered=center,end=compact)
            }
        }
        return ContentLayout(regions,countBounds,if(compact) Role.COMPACT else Role.FEATURE,resolvedTitleSize,resolvedNumberSize,resolvedLabelSize)
    }
    internal data class RingLayout(val layout:ContentLayout,val cx:Float,val cy:Float,val radius:Float,val stroke:Float)
    internal fun ringLayout(e:Event,widthDp:Float,heightDp:Float,liveSeconds:Boolean=false,minText:Float=MIN_TEXT_SP,clock:Clock=Clock.systemDefaultZone(),numberFont:NumberFont=NumberFont.DEFAULT,progressBar:Boolean=false):RingLayout {
        val size=normalizeSize(widthDp,heightDp);val w=size.width;val h=size.height
        val m=outerMargin(w,h)
        val barReserve=if(progressBar && h>=100f) 10f else 0f
        val availLeft=m;val availRight=(w-m).coerceAtLeast(availLeft+1f)
        val availTop=m;val availBottom=(h-m-barReserve).coerceAtLeast(availTop+1f)
        val availW=availRight-availLeft;val availH=availBottom-availTop
        val stroke=(0.07f*min(w,h)).coerceIn(3f,14f)
        val regions=mutableListOf<TextRegion>()
        val showTitle=h>=150f
        val wide=showTitle && w>=220f && w>=h*1.15f
        val baseTitle=max(minText,(0.105f*h).coerceIn(13f,19f))
        val ringCx:Float;val ringCy:Float;val diameter:Float
        var resolvedTitleSize=0f
        if(wide) {
            diameter=min(availH,availW*.48f).coerceAtLeast(24f)
            ringCx=availLeft+diameter/2f;ringCy=availTop+availH/2f
            val gap=if(w>=300f) 16f else 12f
            val textLeft=availLeft+diameter+gap
            val textW=(availRight-textLeft).coerceAtLeast(1f)
            val date=widgetDate(e,clock=clock)
            val showDate=e.showDate && paint(minText,Color.WHITE).measureText(date)<=textW+.5f
            val dateGap=6f
            val dateSize=if(showDate) fitAtLeast(date,max(minText,baseTitle*.86f),minText,textW,availH*.28f) else minText
            val dateH=if(showDate) textHeight(dateSize) else 0f
            val maxTitleH=(availH-if(showDate) dateH+dateGap else 0f).coerceAtLeast(textHeight(minText,true))
            val lines=if(titleHeight(e.title,minText,textW,2)<=maxTitleH && textW>=56f) 2 else 1
            var titleSize=fitTitleSize(e.title,baseTitle,minText,textW,lines)
            var titleH=titleHeight(e.title,titleSize,textW,lines)
            while(titleSize>minText && titleH>maxTitleH) { titleSize=(titleSize-.5f).coerceAtLeast(minText);titleH=titleHeight(e.title,titleSize,textW,lines) }
            titleH=min(titleH,maxTitleH)
            resolvedTitleSize=titleSize
            val blockH=titleH+if(showDate) dateGap+dateH else 0f
            val top=availTop+((availH-blockH)/2f).coerceAtLeast(0f)
            regions+=TextRegion(e.title,RectF(textLeft,top,textLeft+textW,top+titleH),titleSize,strong=true,lines=lines)
            if(showDate) regions+=TextRegion(date,RectF(textLeft,top+titleH+dateGap,textLeft+textW,top+blockH),dateSize,secondary=true)
        } else if(showTitle) {
            val titleSize=fitTitleSize(e.title,baseTitle,minText,availW,1)
            val titleH=min(titleHeight(e.title,titleSize,availW,1),availH*.25f)
            resolvedTitleSize=titleSize
            val gap=6f
            regions+=TextRegion(e.title,RectF(availLeft,availTop,availRight,availTop+titleH),titleSize,strong=true,lines=1,centered=true)
            val remTop=availTop+titleH+gap
            val remH=(availBottom-remTop).coerceAtLeast(24f)
            diameter=min(availW,remH).coerceAtLeast(24f)
            ringCx=availLeft+availW/2f;ringCy=remTop+remH/2f
        } else {
            diameter=min(availW,availH).coerceAtLeast(24f)
            ringCx=availLeft+availW/2f;ringCy=availTop+availH/2f
        }
        val radius=(diameter/2f-stroke/2f).coerceAtLeast(6f)
        val innerD=(diameter-stroke*2f-4f).coerceAtLeast(12f)
        val innerW=(innerD*.78f).coerceAtLeast(8f)
        val innerH=(innerD*.66f).coerceAtLeast(8f)
        val comp=Countdown.components(e,clock=clock,seconds=liveSeconds).firstOrNull()
        val numText=comp?.text ?: Countdown.counter(e,clock=clock,seconds=liveSeconds).number
        val unitText=comp?.label ?: ""
        val numBounds:RectF
        val numSize:Float
        val unitSize:Float?
        if(unitText.isNotBlank()) {
            val uMax=min(14f,max(minText,innerD*.16f))
            val uMin=min(minText,(innerH*.28f).coerceAtLeast(8f))
            val uSize=fitAtLeast(unitText,uMax,uMin,innerW,innerH*.34f)
            val uH=min(textHeight(uSize),innerH*.38f)
            val gap=(innerH*.06f).coerceIn(1f,4f)
            val numMaxH=(innerH-uH-gap).coerceAtLeast(6f)
            numSize=fitCounter(numText,numMaxH*1.5f,innerW,numMaxH,numberFont)
            val numH=digitHeight(numText,numSize,numberFont).coerceAtMost(numMaxH)
            val totalH=numH+gap+uH
            val numTop=ringCy-totalH/2f
            numBounds=RectF(ringCx-innerW/2f,numTop,ringCx+innerW/2f,numTop+numH)
            regions+=TextRegion(numText,numBounds,numSize,strong=true,accent=true,centered=true)
            regions+=TextRegion(unitText,RectF(ringCx-innerW/2f,numTop+numH+gap,ringCx+innerW/2f,numTop+totalH),uSize,secondary=true,centered=true)
            unitSize=uSize
        } else {
            numSize=fitCounter(numText,innerH*1.3f,innerW,innerH,numberFont)
            val numH=digitHeight(numText,numSize,numberFont).coerceAtMost(innerH)
            numBounds=RectF(ringCx-innerW/2f,ringCy-numH/2f,ringCx+innerW/2f,ringCy+numH/2f)
            regions+=TextRegion(numText,numBounds,numSize,strong=true,accent=true,centered=true)
            unitSize=null
        }
        return RingLayout(ContentLayout(regions,numBounds,Role.FEATURE,resolvedTitleSize,numSize,unitSize),ringCx,ringCy,radius,stroke)
    }
    internal fun minimalLayout(e:Event,widthDp:Float,heightDp:Float,liveSeconds:Boolean=false,minText:Float=MIN_TEXT_SP,clock:Clock=Clock.systemDefaultZone(),numberFont:NumberFont=NumberFont.DEFAULT):ContentLayout {
        val size=normalizeSize(widthDp,heightDp);val w=size.width;val h=size.height
        val m=outerMargin(w,h)
        val availW=(w-m*2f).coerceAtLeast(1f);val availH=(h-m*2f).coerceAtLeast(1f)
        val font=if(numberFont==NumberFont.DEFAULT) NumberFont.LIGHT else numberFont
        val comp=Countdown.components(e,clock=clock,seconds=liveSeconds).firstOrNull()
        val numText=comp?.text ?: Countdown.counter(e,clock=clock,seconds=liveSeconds).number
        val caption=if(comp!=null) "${comp.label} · ${e.title}" else e.title
        val capDesired=max(minText,(0.105f*h).coerceIn(13f,17f))
        val capSize=fitAtLeast(caption,capDesired,minText,availW,max(textHeight(minText),availH*.30f))
        val capH=min(textHeight(capSize),availH*.35f)
        val gap=if(availH>70f) 6f else 3f
        val numMaxH=(availH-capH-gap).coerceAtLeast(1f)
        val numLimit=min(numMaxH*1.5f,h*.62f)
        val numSize=fitCounter(numText,numLimit,availW,numMaxH,font)
        val numH=digitHeight(numText,numSize,font).coerceAtMost(numMaxH)
        val totalH=numH+gap+capH
        val top=m+((availH-totalH)/2f).coerceAtLeast(0f)
        val numBounds=RectF(m,top,w-m,top+numH)
        val regions=listOf(
            TextRegion(numText,numBounds,numSize,strong=true,accent=true,centered=false,end=false),
            TextRegion(caption,RectF(m,top+numH+gap,w-m,top+totalH),capSize,secondary=true,lines=1)
        )
        return ContentLayout(regions,numBounds,Role.FEATURE,capSize,numSize,capSize)
    }
    private fun drawCell(c:Canvas,e:Event?,w:Float,h:Float,theme:WidgetTheme,context:Context?,liveSeconds:Boolean,seamless:Boolean,role:Role,alignIcons:Boolean=true,glass:Int=55,glassStyle:GlassStyle=GlassStyle.EVEN,glassSheen:GlassSheen=GlassSheen.SOFT,insets:RectF?=null,widgetHeight:Float=h,clock:Clock=Clock.systemDefaultZone(),featured:Boolean=!seamless,shared:SharedScale?=null,style:WidgetStyle=WidgetStyle.SINGLE,progressBar:ProgressStyle=ProgressStyle.NONE,bgColor:Int=0xFF1C1C1E.toInt(),bgOpacity:Int=100,border:WidgetBorder=WidgetBorder.NONE,numberFont:NumberFont=NumberFont.DEFAULT) {
        val event=e ?: Event(0,tr("Chọn sự kiện"),java.time.LocalDate.now());val (start,end)=colors(event)
        val isEvent=theme==WidgetTheme.EVENT
        val isDawn=theme==WidgetTheme.DAWN
        val isDawnSingle=isDawn && !seamless
        val isStampBorder=!seamless && border==WidgetBorder.STAMP
        val isDawnStamp=isEvent && !seamless && (isDawnPalette(event) || event.gradientStyle==GradientStyle.STAMP)
        if(isDawnSingle && style !in setOf(WidgetStyle.RING,WidgetStyle.MINIMAL)) {
            c.save()
            if(isStampBorder) {
                val notchR=(min(w,h)*.021f).coerceIn(1.5f,3.0f)
                val pitch=(notchR*4.2f).coerceIn(7.2f,12.6f)
                val paperPad=(min(w,h)*.046f).coerceIn(3.5f,6.5f)
                c.clipPath(DawnArt.stampPerforatedPath(w,h,notchR,pitch))
                c.drawColor(DawnArt.PAPER_CREAM)
                val iw=(w-paperPad*2).coerceAtLeast(1f)
                val ih=(h-paperPad*2).coerceAtLeast(1f)
                c.translate(paperPad,paperPad)
                c.clipRect(0f,0f,iw,ih)
                drawDawnSingleCard(c,e,iw,ih,context,liveSeconds,clock,progressBar,WidgetBorder.STAMP,0f)
            } else {
                val rx=dawnCornerRadius(w,h)
                c.clipPath(dawnOutline(w,h))
                drawDawnSingleCard(c,e,w,h,context,liveSeconds,clock,progressBar,border,rx)
                if(border==WidgetBorder.THIN) drawBorder(c,w,h,false)
            }
            c.restore()
            return
        }
        val effNumberFont=if(isDawn && numberFont==NumberFont.DEFAULT) NumberFont.LIGHT else numberFont
        val dawnBarGradient=if(isDawn || progressBar==ProgressStyle.CONSTELLATION) DawnArt.ACCENT_GRADIENT else null
        val minText=minTextSize(context)
        val photo=if(!seamless && event.photoEnabled && event.photoFile.isNotBlank()) PhotoStorage.bitmap(context,event.photoFile) else null
        val photoBg=photo!=null && event.photoAsBackground
        val lightSurface=isLightSurface(theme,bgColor)
        val fg=when {
            isEvent && !seamless -> eventInk(event,start,end)
            theme==WidgetTheme.LIGHT || theme==WidgetTheme.GLASS_LIGHT -> Color.rgb(0x11,0x11,0x13)
            lightSurface -> Color.rgb(25,34,52)
            else -> Color.WHITE
        }
        val titleInk=if(isDawn || lightSurface || (isEvent && !seamless && !isDawnStamp && Color.luminance(start)>.18f && Color.luminance(end)>.18f)) fg
            else Color.argb(230,Color.red(fg),Color.green(fg),Color.blue(fg))
        val secondary=if((isDawnSingle || isDawnStamp) && !photoBg && event.textColor==Color.WHITE) Color.argb(245,0xFF,0xF8,0xF0)
            else secondaryInk(fg,start,end,theme,seamless,photoBg,glass,bgColor)
        val accent=when {
            isDawn -> Color.WHITE
            isEvent && !seamless -> fg
            theme==WidgetTheme.LIGHT || theme==WidgetTheme.GLASS_LIGHT -> lightAccent(start,surface(theme,glass,bgColor))
            else -> accessibleAccent(start,surface(theme,glass,bgColor))
        }
        val lightBg=if(isEvent && !seamless) (event.textColor==Color.WHITE && fg!=Color.WHITE) else lightSurface
        val paperPad=if(isStampBorder) (min(w,h)*.046f).coerceIn(3.5f,6.5f) else 0f
        c.save()
        if(!seamless) {
            val p=Paint(Paint.ANTI_ALIAS_FLAG)
            fun paintInterior(iw:Float,ih:Float) {
                val isDefault=isDawnPalette(event)
                when {
                    isDawnSingle -> DawnArt.drawCardSky(c,iw,ih,DawnArt.paletteFor(event),lowTier=DeviceTier.low,stars=true)
                    theme==WidgetTheme.GLASS || theme==WidgetTheme.GLASS_LIGHT -> glass(c,iw,ih,glass,glassStyle,glassSheen,light=theme==WidgetTheme.GLASS_LIGHT)
                    isDawnStamp -> DawnArt.drawStamp(c,iw,ih,lowTier=DeviceTier.low,readabilityScrim=true,
                        startColor=if(isDefault) null else start,
                        endColor=if(isDefault) null else end,
                        midColor=if(isDefault) null else event.colorMid,
                        dawnDefault=isDefault)
                    isEvent -> drawBackground(c,p,iw,ih,start,end,event.gradientStyle,event.colorMid)
                    else -> {
                        p.color=surfaceFill(theme,glass,bgColor,bgOpacity)
                        c.drawRect(0f,0f,iw,ih,p)
                    }
                }
                photo?.let { bitmap ->
                    if(event.photoAsBackground) {
                        drawPhoto(c,bitmap,RectF(0f,0f,iw,ih));p.color=Color.argb(152,0,0,0);c.drawRect(0f,0f,iw,ih,p)
                        if(event.photoFrame==PhotoFrame.STAMP && min(iw,ih)>=80f) {
                            DawnArt.drawPostmark(c,iw-min(iw,ih)*.20f,min(iw,ih)*.22f,min(iw,ih)*.14f,Countdown.displayDate(event,clock),DawnArt.STAR_CREAM,0.55f,waves=false,rotationDeg=-14f)
                        }
                    } else if(ih>90 && style!=WidgetStyle.MINIMAL && style!=WidgetStyle.RING) {
                        val side=minOf(if(isStampBorder) 48f else 54f,iw*.29f);val bottom=ih-(if(isStampBorder) 26f else 30f)
                        val dest=RectF(iw-side-10f,bottom-side,iw-10f,bottom)
                        drawFramedPhoto(c,bitmap,dest,event,clock)
                    }
                }
                if(style!=WidgetStyle.MINIMAL) pattern(c,iw,ih,event,fg)
            }
            if(isStampBorder) {
                val notchR=(min(w,h)*.021f).coerceIn(1.5f,3.0f)
                val pitch=(notchR*4.2f).coerceIn(7.2f,12.6f)
                c.clipPath(DawnArt.stampPerforatedPath(w,h,notchR,pitch))
                c.drawColor(DawnArt.PAPER_CREAM)
                val iw=(w-paperPad*2).coerceAtLeast(1f)
                val ih=(h-paperPad*2).coerceAtLeast(1f)
                c.save()
                c.translate(paperPad,paperPad)
                c.clipRect(0f,0f,iw,ih)
                paintInterior(iw,ih)
                c.restore()
            } else {
                c.clipPath(outline(w,h))
                paintInterior(w,h)
            }
        }
        val showBar=e!=null && progressBar!=ProgressStyle.NONE && h>=100f && (style==WidgetStyle.SINGLE || style==WidgetStyle.RING || (style==WidgetStyle.HERO && featured))
        val useThinDawn=(isDawn && numberFont==NumberFont.DEFAULT) || effNumberFont==NumberFont.STAMP
        val dawnShadow=(isDawnSingle || isDawnStamp) && !photoBg
        if(e==null) {
            val m=outerMargin(w,h)+paperPad
            drawRegion(c,TextRegion(tr("Daybound"),RectF(m,m,w-m,m+textHeight(max(14f,minText),true)),max(14f,minText),true),titleInk,textShadow=dawnShadow)
            if(h>65) drawRegion(c,TextRegion(tr("Chạm để chọn sự kiện"),RectF(m,m+24f,w-m,m+24f+textHeight(minText)),minText),secondary,textShadow=dawnShadow)
        } else if(style==WidgetStyle.RING) {
            c.save()
            val rw=if(isStampBorder) (w-paperPad*2).coerceAtLeast(24f) else w
            val rh=if(isStampBorder) (h-paperPad*2).coerceAtLeast(24f) else h
            if(isStampBorder) c.translate(paperPad,paperPad)
            val ring=ringLayout(e,rw,rh,liveSeconds,minText,clock,effNumberFont,progressBar=showBar)
            val progress=Countdown.progress(e,clock)
            val rp=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style=Paint.Style.STROKE;strokeWidth=ring.stroke;strokeCap=Paint.Cap.ROUND
                color=withAlpha(fg,(255*.25f).roundToInt())
            }
            c.drawCircle(ring.cx,ring.cy,ring.radius,rp)
            if(progress>0f) {
                val oval=RectF(ring.cx-ring.radius,ring.cy-ring.radius,ring.cx+ring.radius,ring.cy+ring.radius)
                if(dawnBarGradient!=null) {
                    rp.shader=LinearGradient(oval.left,oval.top,oval.right,oval.bottom,dawnBarGradient,null,Shader.TileMode.CLAMP)
                    rp.color=Color.WHITE
                } else rp.color=accent
                c.drawArc(oval,-90f,360f*progress,false,rp)
                rp.shader=null
            }
            ring.layout.regions.forEach { region ->
                val color=if(region.accent) accent else if(region.secondary) secondary else if(region.strong) titleInk else fg
                drawRegion(c,region,color,context,numberFont=effNumberFont,thinDawn=useThinDawn,textShadow=dawnShadow)
            }
            c.restore()
        } else if(style==WidgetStyle.MINIMAL) {
            c.save()
            val mw=if(isStampBorder) (w-paperPad*2).coerceAtLeast(24f) else w
            val mh=if(isStampBorder) (h-paperPad*2).coerceAtLeast(24f) else h
            if(isStampBorder) c.translate(paperPad,paperPad)
            val minFont=if(effNumberFont==NumberFont.DEFAULT) NumberFont.LIGHT else effNumberFont
            minimalLayout(e,mw,mh,liveSeconds,minText,clock,effNumberFont).regions.forEach { region ->
                val color=if(region.accent) accent else if(region.secondary) secondary else fg
                drawRegion(c,region,color,context,numberFont=minFont,thinDawn=useThinDawn,textShadow=dawnShadow)
            }
            c.restore()
        } else {
            val stampInsets=if(isStampBorder) {
                val ix=paperPad+(if(w<135f) 6f else 8f)
                val iy=paperPad+(if(h<70f) 4f else 7f)
                RectF(ix,iy,ix,iy)
            } else insets
            val effInsets=if(showBar) {
                val base=stampInsets ?: outerMargin(w,h).let { RectF(it,it,it,it) }
                RectF(base.left,base.top,base.right,base.bottom+9f)
            } else stampInsets
            contentLayout(e,w,h,role,liveSeconds,includePhotoFrame=!seamless,alignIcons=alignIcons,minText=minText,insets=effInsets,widgetHeight=widgetHeight,clock=clock,featured=featured,sharedTitleSize=shared?.titleSize,sharedNumberSize=shared?.numberSize,sharedLabelSize=shared?.labelSize,numberFont=effNumberFont).regions.forEach { region ->
                val color=if(region.accent) accent else if(region.secondary) secondary else if(region.strong) titleInk else fg
                drawRegion(c,region,color,context,if(region.accent && isEvent && seamless) intArrayOf(accessibleAccent(start,NEUTRAL),accessibleAccent(end,NEUTRAL),event.pattern) else null,numberFont=effNumberFont,thinDawn=useThinDawn,textShadow=dawnShadow)
            }
        }
        if(showBar) {
            val m=outerMargin(w,h)+paperPad
            val barL=insets?.left ?: m;val barR=w-(insets?.right ?: m);val barB=h-(insets?.bottom ?: m)
            drawProgressBar(c,barL,barR,barB,Countdown.progress(e!!,clock),fg,accent,dawnBarGradient,progressBar)
        }
        if(!seamless && border==WidgetBorder.THIN && !isStampBorder) drawBorder(c,w,h,lightBg)
        c.restore()
    }
    internal fun drawFramedPhoto(c:Canvas,photo:Bitmap,dest:RectF,event:Event,clock:Clock=Clock.systemDefaultZone()) {
        if(event.photoFrame==PhotoFrame.STAMP) {
            val w=dest.width();val h=dest.height()
            val notchR=(min(w,h)*.045f).coerceIn(1.2f,2.6f)
            val pitch=(notchR*4.2f).coerceIn(5.0f,10.5f)
            val pad=(min(w,h)*.085f).coerceIn(2.2f,5.5f)
            c.save()
            c.translate(dest.left,dest.top)
            c.clipPath(DawnArt.stampPerforatedPath(w,h,notchR,pitch))
            c.drawColor(DawnArt.PAPER_CREAM)
            val inner=RectF(pad,pad,(w-pad).coerceAtLeast(pad+1f),(h-pad).coerceAtLeast(pad+1f))
            c.save()
            c.clipRect(inner)
            drawPhoto(c,photo,inner)
            c.restore()
            c.restore()
            val markR=(min(w,h)*.24f).coerceIn(7f,18f)
            DawnArt.drawPostmark(c,dest.right-markR*.35f,dest.top+markR*.55f,markR,Countdown.displayDate(event,clock),DawnArt.STAR_CREAM,0.80f,waves=false,rotationDeg=-15f)
        } else {
            c.save();c.clipPath(Path().apply { addRoundRect(dest,8f,8f,Path.Direction.CW) });drawPhoto(c,photo,dest);c.restore()
        }
    }
    internal fun drawPhoto(c:Canvas,photo:Bitmap,dest:RectF) {
        val ratio=max(dest.width()/photo.width,dest.height()/photo.height);val pw=photo.width*ratio;val ph=photo.height*ratio
        c.drawBitmap(photo,null,RectF(dest.centerX()-pw/2,dest.centerY()-ph/2,dest.centerX()+pw/2,dest.centerY()+ph/2),null)
    }
    /** [fill] = start colour, end colour, pattern index: paints the glyphs with the event gradient and its pattern. */
    private fun drawRegion(c:Canvas,region:TextRegion,color:Int,context:Context?=null,fill:IntArray?=null,numberFont:NumberFont=NumberFont.DEFAULT,gradient:IntArray?=null,thinDawn:Boolean=false,textShadow:Boolean=false) {
        val bounds=region.bounds
        if(bounds.width()<=0 || bounds.height()<=0) return
        if(region.text.startsWith(Event.ICON_IMAGE)) {
            val image=PhotoStorage.bitmap(context,region.text.removePrefix(Event.ICON_IMAGE)) ?: return
            val side=min(bounds.width(),bounds.height());val dest=RectF(bounds.centerX()-side/2,bounds.centerY()-side/2,bounds.centerX()+side/2,bounds.centerY()+side/2)
            c.save();c.clipPath(Path().apply { addRoundRect(dest,side*.22f,side*.22f,Path.Direction.CW) });drawPhoto(c,image,dest);c.restore();return
        }
        val p=paint(region.size,color,region.strong,region.accent,numberFont)
        if(thinDawn && region.accent) p.typeface=if(region.size>=24f) DawnArt.thinNumberTypeface else DawnArt.lightTypeface
        if(textShadow && fill==null && gradient==null) p.setShadowLayer(4.2f,0f,1.1f,Color.argb(215,4,5,10))
        // Vertical slack: emoji glyphs are taller than the font's line box.
        c.save();c.clipRect(bounds.left-2,bounds.top-region.size*.35f,bounds.right+2,bounds.bottom+region.size*.35f)
        if(region.lines>1) {
            val align=if(region.centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
            val layout=titleStaticLayout(region.text,region.size,bounds.width(),region.lines,region.tight,p,align)
            c.translate(bounds.left,bounds.top);layout.draw(c)
        } else {
            val text=TextUtils.ellipsize(region.text,p,bounds.width(),TextUtils.TruncateAt.END).toString()
            val width=p.measureText(text)
            val ink=if(region.accent) Rect().also { p.getTextBounds(text,0,text.length,it) } else null
            val x=when {
                region.end -> if(ink!=null) bounds.right-ink.right else bounds.right-width
                region.centered -> if(ink!=null) bounds.centerX()-ink.exactCenterX() else bounds.centerX()-width/2
                else -> if(ink!=null) bounds.left-ink.left else bounds.left
            }
            val baseline=if(ink!=null) bounds.centerY()-ink.exactCenterY() else bounds.top-p.fontMetrics.ascent
            if(fill==null && gradient==null) c.drawText(text,x,baseline,p)
            else if(fill==null && gradient!=null) {
                val gx=if(ink!=null) x+ink.left else x
                val gw=if(ink!=null) ink.width().toFloat().coerceAtLeast(1f) else width.coerceAtLeast(1f)
                p.shader=LinearGradient(gx,bounds.top,gx+gw,bounds.top,gradient,null,Shader.TileMode.CLAMP)
                p.color=Color.WHITE
                c.drawText(text,x,baseline,p)
            } else if(fill!=null) {
                val gx=if(ink!=null) x+ink.left else x
                val gw=if(ink!=null) ink.width().toFloat().coerceAtLeast(1f) else width.coerceAtLeast(1f)
                p.shader=LinearGradient(gx,bounds.top,gx+gw,bounds.bottom,fill[0],fill[1],Shader.TileMode.CLAMP)
                val layer=c.saveLayer(gx-2,bounds.top-region.size*.35f,gx+gw+2,bounds.bottom+region.size*.35f,null)
                c.drawText(text,x,baseline,p)
                c.translate(gx,bounds.top)
                drawPattern(c,gw,bounds.height(),fill[2],Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color=Color.argb(80,255,255,255);strokeWidth=1.2f;xfermode=PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) })
                c.restoreToCount(layer)
            }
        }
        c.restore()
    }
    private fun pattern(c:Canvas,w:Float,h:Float,event:Event,color:Int) {
        drawPattern(c,w,h,event.pattern,if(event.patternColor!=null || event.pattern>=WidgetPatterns.FIRST) WidgetPatterns.ink(event,color) else Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=Color.argb(22,Color.red(color),Color.green(color),Color.blue(color));strokeWidth=1.1f })
    }
    /** Names in stored index order; the editor tiles draw the same shapes at half scale. */
    val PATTERNS get()=listOf(tr("Không"),tr("Sọc chéo"),tr("Chấm bi"),tr("Vòng tròn"),tr("Lưới"),tr("Sóng"),tr("Răng cưa"),tr("Dấu cộng"),tr("Lấp lánh"),tr("Tổ ong"),
        tr("Tết"),tr("Giáng sinh"),tr("Sinh nhật"),tr("Trung thu"),"Valentine",tr("Năm mới"),tr("Tuyết"),tr("Sao"),tr("Hoa"))+WidgetPatterns.NAMES.map { tr(it) }
    /** A themed pattern that suits the chosen icon, for events that have none yet. */
    fun themeFor(icon:String):Int? = when(icon) { "🎂","🎁" -> 12;"❤️","💍" -> 14;"🎉" -> 15;"🎄","❄","❄️" -> 16;"⭐" -> 17;"🌸" -> 18;"🌳","🌲" -> 19;"🌷","🌻","🍀" -> 21;"🌴" -> 24;"🌹" -> 25;else -> null }
    internal fun drawPattern(c:Canvas,w:Float,h:Float,kind:Int,p:Paint) {
        fun rows(step:Float,each:(Float)->Unit) { var y=step/2;while(y<h+step){each(y);y+=step} }
        fun cols(step:Float,each:(Float)->Unit) { var x=step/2;while(x<w+step){each(x);x+=step} }
        when(kind) {
            1 -> { var x=-h;while(x<w){c.drawLine(x,0f,x+h,h,p);x+=18} }
            2 -> { var x=12f;while(x<w){var y=12f;while(y<h){c.drawCircle(x,y,1.6f,p);y+=18};x+=18} }
            3 -> { p.style=Paint.Style.STROKE;for(i in 0..7)c.drawCircle(w*.9f,h*.1f,30f+i*18,p) }
            4 -> { cols(18f) { x -> c.drawLine(x,0f,x,h,p) };rows(18f) { y -> c.drawLine(0f,y,w,y,p) } }
            5 -> { p.style=Paint.Style.STROKE;rows(16f) { y -> c.drawPath(Path().apply { moveTo(-12f,y);var x=-12f;while(x<w){quadTo(x+6,y-5,x+12,y);quadTo(x+18,y+5,x+24,y);x+=24} },p) } }
            6 -> { p.style=Paint.Style.STROKE;rows(16f) { y -> c.drawPath(Path().apply { moveTo(-10f,y);var x=-10f;var up=true;while(x<w){x+=9;lineTo(x,if(up) y-5 else y+5);up=!up} },p) } }
            7 -> rows(20f) { y -> cols(20f) { x -> c.drawLine(x-3,y,x+3,y,p);c.drawLine(x,y-3,x,y+3,p) } }
            8 -> { var i=0;rows(26f) { y -> cols(26f) { x -> val ox=if(i++%2==0) 0f else 9f;val s=if(i%3==0) 4.5f else 2.5f
                c.drawLine(x+ox-s,y,x+ox+s,y,p);c.drawLine(x+ox,y-s,x+ox,y+s,p) } } }
            9 -> { p.style=Paint.Style.STROKE;var row=0;rows(15f) { y -> val shift=if(row++%2==0) 0f else 9f
                cols(18f) { x -> c.drawPath(Path().apply { val cx=x+shift;moveTo(cx-9,y);lineTo(cx-4.5f,y-7.5f);lineTo(cx+4.5f,y-7.5f);lineTo(cx+9,y);lineTo(cx+4.5f,y+7.5f);lineTo(cx-4.5f,y+7.5f);close() },p) } } }
            in WidgetPatterns.FIRST..99 -> WidgetPatterns.draw(c,w,h,kind,p)
            in THEMES.keys -> themed(c,w,h,THEMES.getValue(kind),p)
        }
    }

    // Themed sets: line-art motifs placed in one tile, repeated with every other row shifted half a tile.
    // Each entry: motif, x, y, size, rotation in degrees.
    private const val TILE=112f
    private val THEMES=mapOf(
        10 to listOf(floatArrayOf(0f,26f,28f,28f,10f),floatArrayOf(1f,84f,36f,36f,-6f),floatArrayOf(0f,62f,90f,18f,-24f),floatArrayOf(0f,14f,80f,11f,30f)),
        11 to listOf(floatArrayOf(2f,26f,28f,26f,0f),floatArrayOf(3f,82f,44f,36f,0f),floatArrayOf(2f,58f,92f,14f,15f),floatArrayOf(4f,14f,84f,12f,-10f),floatArrayOf(4f,100f,96f,9f,12f)),
        12 to listOf(floatArrayOf(5f,28f,34f,34f,-8f),floatArrayOf(7f,84f,80f,30f,6f),floatArrayOf(5f,86f,22f,22f,10f),floatArrayOf(6f,38f,88f,26f,0f),floatArrayOf(6f,70f,50f,18f,40f)),
        13 to listOf(floatArrayOf(9f,30f,30f,32f,-20f),floatArrayOf(1f,84f,48f,34f,4f),floatArrayOf(4f,52f,92f,10f,0f),floatArrayOf(4f,18f,80f,8f,20f)),
        14 to listOf(floatArrayOf(8f,28f,30f,26f,-12f),floatArrayOf(8f,82f,56f,34f,10f),floatArrayOf(8f,46f,94f,16f,-4f)),
        15 to listOf(floatArrayOf(10f,30f,32f,36f,0f),floatArrayOf(10f,86f,76f,26f,15f),floatArrayOf(6f,84f,24f,22f,0f),floatArrayOf(6f,30f,92f,22f,30f),floatArrayOf(4f,62f,58f,8f,0f)),
        16 to listOf(floatArrayOf(2f,28f,30f,32f,0f),floatArrayOf(2f,84f,46f,22f,20f),floatArrayOf(2f,54f,90f,26f,10f),floatArrayOf(2f,16f,86f,14f,30f)),
        17 to listOf(floatArrayOf(4f,28f,28f,30f,-10f),floatArrayOf(4f,84f,42f,24f,15f),floatArrayOf(4f,56f,88f,26f,-18f),floatArrayOf(4f,16f,84f,14f,25f),floatArrayOf(4f,96f,92f,12f,5f)),
        18 to listOf(floatArrayOf(0f,30f,30f,32f,8f),floatArrayOf(0f,84f,48f,26f,-14f),floatArrayOf(0f,52f,90f,24f,22f),floatArrayOf(0f,16f,82f,16f,-25f)))
    private fun themed(c:Canvas,w:Float,h:Float,items:List<FloatArray>,p:Paint) {
        val alpha=p.alpha;p.alpha=min(255,(alpha*1.6f).toInt()) // thin line art needs a little more ink than the textures
        p.strokeCap=Paint.Cap.ROUND;p.strokeJoin=Paint.Join.ROUND
        var row=-1
        while(row*TILE<h+TILE) {
            var x0=-TILE+if(row%2!=0) TILE/2 else 0f
            while(x0<w+TILE) {
                items.forEach { m -> c.save();c.translate(x0+m[1],row*TILE+m[2]);c.rotate(m[4]);motif(c,m[0].toInt(),m[3],p);c.restore() }
                x0+=TILE
            }
            row++
        }
        p.alpha=alpha;p.style=Paint.Style.FILL
    }
    /** One motif of edge [s] around the origin. */
    private fun motif(c:Canvas,kind:Int,s:Float,p:Paint) {
        fun stroke() { p.style=Paint.Style.STROKE }
        fun fill() { p.style=Paint.Style.FILL }
        val path=Path()
        when(kind) {
            0 -> { stroke();val r=s/2;for(i in 0..4) { val a=Math.toRadians(i*72.0-90);c.drawCircle((cos(a)*r*.42).toFloat(),(sin(a)*r*.42).toFloat(),r*.34f,p) };fill();c.drawCircle(0f,0f,r*.13f,p) } // hoa mai
            1 -> { stroke();c.drawOval(-s*.32f,-s*.36f,s*.32f,s*.3f,p);c.drawOval(-s*.13f,-s*.36f,s*.13f,s*.3f,p) // lantern
                c.drawRect(-s*.14f,-s*.44f,s*.14f,-s*.36f,p);c.drawRect(-s*.12f,s*.3f,s*.12f,s*.36f,p);c.drawLine(0f,-s*.44f,0f,-s*.6f,p)
                for(dx in -1..1) c.drawLine(dx*s*.05f,s*.36f,dx*s*.07f,s*.56f,p) }
            2 -> { stroke();val l=s/2;for(i in 0..5) { c.save();c.rotate(i*60f);c.drawLine(0f,0f,0f,-l,p);c.drawLine(0f,-l*.6f,-l*.2f,-l*.8f,p);c.drawLine(0f,-l*.6f,l*.2f,-l*.8f,p);c.restore() } } // snowflake
            3 -> { stroke();val pts=floatArrayOf(0f,-.5f,.18f,-.2f,.1f,-.2f,.28f,.08f,.18f,.08f,.36f,.36f,-.36f,.36f,-.18f,.08f,-.28f,.08f,-.1f,-.2f,-.18f,-.2f) // pine
                path.moveTo(pts[0]*s,pts[1]*s);for(i in 2 until pts.size step 2) path.lineTo(pts[i]*s,pts[i+1]*s);path.close();c.drawPath(path,p);c.drawLine(0f,s*.36f,0f,s*.5f,p) }
            4 -> { stroke();for(i in 0 until 10) { val r=if(i%2==0) s*.5f else s*.21f;val a=Math.toRadians(i*36.0-90) // star
                val x=(cos(a)*r).toFloat();val y=(sin(a)*r).toFloat();if(i==0) path.moveTo(x,y) else path.lineTo(x,y) };path.close();c.drawPath(path,p) }
            5 -> { stroke();c.drawOval(-s*.3f,-s*.5f,s*.3f,s*.22f,p);path.moveTo(0f,s*.22f);path.lineTo(-s*.05f,s*.29f);path.lineTo(s*.05f,s*.29f);path.close() // balloon
                path.moveTo(0f,s*.29f);path.cubicTo(s*.1f,s*.38f,-s*.1f,s*.44f,0f,s*.56f);c.drawPath(path,p) }
            6 -> { stroke();c.drawLine(-s*.1f,s*.25f,s*.02f,s*.15f,p);c.drawLine(s*.2f,-s*.3f,s*.32f,-s*.22f,p);c.drawLine(-s*.36f,s*.18f,-s*.3f,s*.32f,p);c.drawLine(-s*.12f,-s*.38f,-s*.02f,-s*.42f,p) // confetti
                fill();c.drawCircle(-s*.3f,-s*.18f,s*.05f,p);c.drawCircle(s*.26f,s*.3f,s*.045f,p);c.drawCircle(s*.06f,-s*.06f,s*.035f,p) }
            7 -> { stroke();c.drawRect(-s*.4f,-s*.18f,s*.4f,s*.42f,p);c.drawRect(-s*.46f,-s*.32f,s*.46f,-s*.18f,p);c.drawLine(0f,-s*.32f,0f,s*.42f,p) // gift
                path.moveTo(0f,-s*.32f);path.cubicTo(-s*.3f,-s*.6f,-s*.34f,-s*.3f,0f,-s*.32f);path.cubicTo(s*.34f,-s*.3f,s*.3f,-s*.6f,0f,-s*.32f);c.drawPath(path,p) }
            8 -> { stroke();path.moveTo(0f,s*.42f);path.cubicTo(-s*.6f,0f,-s*.38f,-s*.5f,0f,-s*.2f);path.cubicTo(s*.38f,-s*.5f,s*.6f,0f,0f,s*.42f);path.close();c.drawPath(path,p) } // heart
            9 -> { stroke();path.addCircle(0f,0f,s*.5f,Path.Direction.CW);path.op(Path().apply { addCircle(s*.22f,-s*.14f,s*.42f,Path.Direction.CW) },Path.Op.DIFFERENCE);c.drawPath(path,p) } // crescent
            10 -> { stroke();for(i in 0 until 12) { val a=Math.toRadians(i*30.0);val out=if(i%2==0) s*.48f else s*.38f // firework
                c.drawLine((cos(a)*s*.16f).toFloat(),(sin(a)*s*.16f).toFloat(),(cos(a)*out).toFloat(),(sin(a)*out).toFloat(),p) }
                fill();for(i in 0 until 12 step 2) { val a=Math.toRadians(i*30.0+15);c.drawCircle((cos(a)*s*.5f).toFloat(),(sin(a)*s*.5f).toFloat(),s*.03f,p) } }
        }
    }
}

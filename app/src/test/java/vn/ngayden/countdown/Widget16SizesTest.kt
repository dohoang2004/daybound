package vn.ngayden.countdown

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.os.Looper
import android.text.TextPaint
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Q-255..Q-257, Q-259: 20 kept widget sizes (2..5 cols × 1..5 rows), 4 layouts, 2 densities, 3 themes, 2 languages, stress cases & visual sheets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Widget16SizesTest {
    private val app:Context get()=RuntimeEnvironment.getApplication()
    private val zone=ZoneId.of("Asia/Ho_Chi_Minh")
    // 2026-12-25 -> +12d = T4 06/01/2027 (matching gon-1-dem.jpg & gon-2-ngay.jpg).
    private val clock=Clock.fixed(Instant.parse("2026-12-25T02:00:00Z"),zone)
    private val today=LocalDate.of(2026,12,25)

    private fun ev(id:Long,title:String,days:Long,palette:Int=0)=
        Event(id,title,today.plusDays(days),palette=palette,startDate=today.minusDays(20),zoneId=zone.id)

    private val sampleEvents by lazy {
        listOf(
            ev(1,"Đà Lạt",12,0),
            ev(2,"Sinh nhật mẹ",19,2),
            ev(3,"Thi IELTS",61,1),
            ev(4,"Ngày cưới",120,4),
            ev(5,"Giỗ ông",136,3)
        )
    }

    private val stressEvents by lazy {
        listOf(
            ev(11,"Kỷ niệm ngày cưới lần thứ mười lăm của ba mẹ",1204,0),
            ev(12,"Sinh nhật lần thứ sáu mươi của mẹ ở quê nhà",1019,2),
            ev(13,"Thi IELTS học thuật lần hai tại Hội đồng Anh",1361,1),
            ev(14,"Đám cưới Lan và Minh tổ chức bên bờ biển",2120,4),
            ev(15,"Ngày giỗ ông nội năm nay cả nhà sum họp",3136,3)
        )
    }

    /** ColorOS 16 measured cell formula (Find X5 Pro, base 480 dpi): width = (272n-48)/3, height = (317m-117)/3. */
    private fun rw(cols:Int)=((272*cols-48)/3f).roundToInt().toFloat()
    private fun rh(rows:Int)=((317*rows-117)/3f).roundToInt().toFloat()
    /** Real dp of a slot. One row on Find X5 Pro at 640 dpi was read from the launcher itself (BUG-113): 120, 188, 256 × 73. */
    private fun real(cols:Int,rows:Int,k:Float)=if(rows==1 && k<1f) (68f*cols-16f) to 73f else (rw(cols)*k).roundToInt().toFloat() to (rh(rows)*k).roundToInt().toFloat()
    private val keptSizes=(1..5).flatMap { m -> (2..5).map { n -> n to m } }

    @Before fun setup() {
        app.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(app).setLanguage("vi")
        Lang.load(app)
        Weather.save(app,Weather.Config())
        SceneArt.clearCache()
    }

    @After fun tearDown() {
        EventStore(app).setLanguage("vi")
        Lang.load(app)
        Weather.save(app,Weather.Config())
    }

    private fun scaledContext(fontScale:Float):Context {
        val cfg=Configuration(app.resources.configuration).apply { this.fontScale=fontScale }
        return app.createConfigurationContext(cfg)
    }

    private fun contrast(fg:Int,bg:Int):Float {
        val l1=Color.luminance(fg);val l2=Color.luminance(bg)
        return (max(l1,l2)+0.05f)/(min(l1,l2)+0.05f)
    }

    @Test fun layoutThresholdsOversizedAndThreeByTwoRules() {
        // Strip: one row.
        assertEquals(WidgetScenes.SceneLayout.STRIP,WidgetScenes.layoutOf(165f,67f))
        assertEquals(WidgetScenes.SceneLayout.STRIP,WidgetScenes.layoutOf(437f,89.9f))
        // Two rows: one ticket, or two halves side by side where both hold a name and a number (4×2 at any density, including ColorOS X5/X9).
        for((w,h) in listOf(165f to 90f,256f to 172f,192f to 129f,244f to 179f,256f to 165f)) assertEquals("$w×$h",WidgetScenes.SceneLayout.SQUARE,WidgetScenes.layoutOf(w,h))
        for((w,h) in listOf(347f to 172f,260f to 129f,235f to 134f,244f to 140f,272f to 160f,437f to 172f)) assertEquals("$w×$h",WidgetScenes.SceneLayout.WIDE,WidgetScenes.layoutOf(w,h))
        // Three rows and more: stubs below, however wide.
        for((w,h) in listOf(165f to 278f,347f to 278f,437f to 384f,347f to 489f,437f to 701f)) assertEquals("$w×$h",WidgetScenes.SceneLayout.TALL,WidgetScenes.layoutOf(w,h))

        // 3×2 MUST have NO list (only 1 event).
        for(k in listOf(1f,0.75f)) {
            val plan=WidgetRenderer.plan(sampleEvents,rw(3)*k,rh(2)*k,WidgetConfig(theme=WidgetTheme.NIGHT),app)
            assertEquals("3×2 @ k=$k must be SQUARE",WidgetScenes.SceneLayout.SQUARE,plan.sceneLayout)
            assertEquals("3×2 @ k=$k must have no list",1,plan.count)
        }

        // XML resize bounds: minResizeWidth = 110dp, maxResizeHeight = 470dp on all 8 day widget xml-v31 files; providers intact.
        assertEquals(9,WidgetPreset.entries.size)
        val xmlDir=File("src/main/res/xml-v31")
        for(name in listOf("widget_2x1.xml","widget_2x2.xml","widget_2x4.xml","widget_3x1.xml","widget_3x2.xml","widget_3x3.xml","widget_3x4.xml","widget_4x4.xml")) {
            val xml=File(xmlDir,name).readText()
            assertTrue("$name keeps minResizeWidth=110dp",xml.contains("android:minResizeWidth=\"110dp\""))
            assertTrue("$name caps maxResizeHeight=470dp",xml.contains("android:maxResizeHeight=\"470dp\""))
        }

        // Total bitmap memory for a widget stays under 1.5 screen pixels.
        val dm=app.resources.displayMetrics
        val screenPx=dm.widthPixels.toLong()*dm.heightPixels.toLong()
        for(sizeCount in listOf(1,2,4,8,16)) {
            val total=WidgetEngine.pixelBudget(sizeCount,app).toLong()*sizeCount
            assertTrue("sizeCount=$sizeCount total=$total must be < 1.5 screens (${screenPx*3/2})",total<screenPx*3/2)
        }
    }

    @Test fun allKeptSizesTwoDensitiesThreeThemesTwoLanguagesAndStressCases() {
        val problems=mutableListOf<String>()
        val themes=listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)
        val densities=listOf("480" to 1f,"640" to 0.75f)
        val ctx130=scaledContext(1.3f)

        for(lang in listOf("vi","en")) {
            EventStore(app).setLanguage(lang);Lang.load(app)
            for(theme in themes) {
                val config=WidgetConfig(theme=theme)
                for((dpi,k) in densities) {
                    for((cols,rows) in keptSizes) {
                        val (w,h)=real(cols,rows,k)
                        val cases=listOf(
                            Triple("normal",sampleEvents,app),
                            Triple("stress",stressEvents,app),
                            Triple("font130",sampleEvents,ctx130),
                            Triple("stress130",stressEvents,ctx130)
                        )
                        for((kind,evs,ctx) in cases) {
                            val tag="$lang-$theme-${dpi}dpi-${cols}x${rows}-$kind"
                            val plan=WidgetRenderer.plan(evs,w,h,config,ctx)
                            val items=WidgetRenderer.posterText(plan,w,h,theme==WidgetTheme.DAY,clock,rain=theme==WidgetTheme.RAIN,context=ctx)
                            if(items.none { it.kind=="number" }) problems+="$tag: missing number"
                            for((i,item) in items.withIndex()) {
                                if(!RectF(-0.5f,-0.5f,w+0.5f,h+0.5f).contains(item.box))
                                    problems+="$tag: overflow ${item.kind} '${item.text}' ${item.box} in ${w}x${h}"
                                if(item.ink.textSize<12.95f)
                                    problems+="$tag: text below 13 (${item.ink.textSize}) '${item.text}'"
                                for(other in items.take(i)) {
                                    val inter=RectF(item.box)
                                    if(inter.intersect(other.box) && inter.width()>0.5f && inter.height()>0.8f)
                                        problems+="$tag: overlap '${item.text}' ${item.box} vs '${other.text}' ${other.box}"
                                }
                            }
                            // Contrast check on real rendered bitmap for normal + stress across all kept sizes & 3 themes (480 dpi vi).
                            if(lang=="vi" && dpi=="480" && kind=="normal") {
                                val bmp=WidgetRenderer.render(evs,w,h,config,ctx,maxPixels=360_000,clock=clock)
                                val sx=bmp.width/w;val sy=bmp.height/h
                                for(item in items) {
                                    val fg=item.ink.color
                                    // Sample backdrop pixel right beside text box edge (outside glyph ink) inside the card.
                                    val px=((item.box.left-2f).coerceIn(2f,w-3f)*sx).toInt().coerceIn(1,bmp.width-2)
                                    val py=(item.box.centerY().coerceIn(2f,h-3f)*sy).toInt().coerceIn(1,bmp.height-2)
                                    val bg=bmp.getPixel(px,py)
                                    val ratio=contrast(fg,bg)
                                    if(ratio<4.5f) problems+="$tag: low contrast $ratio for '${item.text}' fg=${Integer.toHexString(fg)} bg=${Integer.toHexString(bg)}"
                                }
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
        }
        assertEquals(problems.take(25).joinToString("\n"),0,problems.size)
    }

    /** BUG-112: words in the place of the number ("Ngày cuối", "Hôm nay") are never cut to "Ngày…" on any kept size. */
    @Test fun lastDayAndTodayWordsAreNeverCut() {
        val events=listOf(ev(21,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2),ev(22,"Trại hè",0).copy(date=today.minusDays(1),lasts=1),ev(23,"Đà Lạt",0))
        val problems=mutableListOf<String>()
        for(lang in listOf("vi","en")) {
            EventStore(app).setLanguage(lang);Lang.load(app)
            for(k in listOf(1f,.75f)) for((cols,rows) in keptSizes) for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                val (w,h)=real(cols,rows,k)
                val tag="$lang-k$k-${cols}x$rows-$font"
                val plan=WidgetRenderer.plan(events,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=ctx)
                val words=items.filter { it.kind=="number" }.map { it.text }
                if(words.isEmpty() || words.any { it.contains('…') }) problems+="$tag: $words"
                for((i,item) in items.withIndex()) {
                    if(!RectF(-.5f,-.5f,w+.5f,h+.5f).contains(item.box)) problems+="$tag: overflow '${item.text}' ${item.box}"
                    for(other in items.take(i)) {
                        val inter=RectF(item.box)
                        if(inter.intersect(other.box) && inter.width()>.5f && inter.height()>.8f) problems+="$tag: overlap '${item.text}' vs '${other.text}'"
                    }
                }
            }
        }
        assertEquals(problems.take(40).joinToString("\n"),0,problems.size)
    }

    /**
     * Q-261: number, name and date of the nearest day stand on one margin at every size, and none of them is missing: until when, and in what unit.
     * Names of everyday length are whole on every size but the lowest two cells wide.
     */
    @Test fun oneMarginAndNothingLeftOut() {
        val problems=mutableListOf<String>()
        for(lang in listOf("vi","en")) {
            EventStore(app).setLanguage(lang);Lang.load(app)
            for(first in listOf(ev(21,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2),ev(23,"Đà Lạt",0),ev(24,"Thi IELTS",61),ev(25,"Đóng học phí",33),stressEvents[0]))
                for(count in 1..5) for(k in listOf(1f,.75f)) for((cols,rows) in keptSizes) for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                    val (w,h)=real(cols,rows,k);val plan=WidgetRenderer.plan((listOf(first)+sampleEvents).take(count),w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                    val frame=WidgetScenes.frame(plan.sceneLayout!!,w,h,plan.slots.size,first.title);val tag="$lang ${first.title} x$count k$k ${cols}x$rows $font"
                    val own=WidgetRenderer.posterText(plan,w,h,false,clock,context=ctx).filter { frame.head.contains(it.box.centerX(),it.box.centerY()) }
                    val word=Countdown.occurrence(first,clock).date==today
                    // Q-263 R1 #3: 2x1 drops date first (then axis) when tight rather than shrinking text below 13 or cramping <7dp margins.
                    if(own.none { it.kind=="date" } && !(plan.sceneLayout==WidgetScenes.SceneLayout.STRIP && w<176f)) problems+="$tag: no date in ${own.map { it.text }}"
                    if(!word && own.none { it.kind=="unit" }) problems+="$tag: no unit"
                    val stripTwoCol=plan.sceneLayout==WidgetScenes.SceneLayout.STRIP && w>=176f
                    val ownTitles=own.filter { it.kind=="title" }
                    val ownDates=own.filter { it.kind=="date" && !it.text.startsWith("·") }
                    if(stripTwoCol) {
                        // Q-263 (Fix #6): 3x1/4x1/5x1 puts number on the left margin and stacks title over date flush on the right column.
                        val tLeft=ownTitles.firstOrNull()?.box?.left;val dLeft=ownDates.firstOrNull()?.box?.left
                        if(tLeft!=null && dLeft!=null && kotlin.math.abs(tLeft-dLeft)>.6f && own.none { it.kind=="unit" && it.box.left==tLeft })
                            problems+="$tag: strip title ($tLeft) and date ($dLeft) not flush"
                    } else {
                        for(item in ownTitles) if(item.box.left>frame.x+.6f) problems+="$tag: '${item.text}' at ${item.box.left}, margin ${frame.x}"
                        // On 2x1 (w<176, h<90) a short date may sit flush-right beside a short title; everywhere else date stays on frame.x.
                        val allowRightDate=plan.sceneLayout==WidgetScenes.SceneLayout.STRIP && w<176f
                        if(!allowRightDate) for(item in ownDates) if(item.box.left>frame.x+.6f && own.none { it.kind=="unit" && it.box.left<frame.x+1f }) problems+="$tag: '${item.text}' at ${item.box.left}, margin ${frame.x}"
                    }
                    val number=own.first { it.kind=="number" };if(kotlin.math.abs(number.box.left-frame.x)>4f) problems+="$tag: number at ${number.box.left}, margin ${frame.x}"
                    if(font=="100" && first!==stressEvents[0] && !(plan.sceneLayout==WidgetScenes.SceneLayout.STRIP && w<176f)) own.firstOrNull { it.kind=="title" && it.text.contains('…') }?.let { problems+="$tag: '${it.text}'" }
                }
        }
        EventStore(app).setLanguage("vi");Lang.load(app)
        assertEquals(problems.take(30).joinToString("\n"),0,problems.size)
    }

    /** Q-261: far days change their unit by themselves until someone picks one. */
    @Test fun farDaysPickTheirOwnUnit() {
        val store=EventStore(app);store.setLongUnit(null)
        fun said(days:Long)=Countdown.far(ev(1,"Xa",days),clock)?.let { (n,unit,rest) -> "$n ${Lang.unit(unit,n)} $rest".trim() } ?: "$days ngày"
        assertEquals(listOf("33 ngày","42 ngày","6 tuần 1 ngày","8 tuần 5 ngày","4 tháng","1 năm","3 năm 3 tháng"),listOf(33L,42L,43L,61L,120L,365L,1204L).map(::said).map { it.replace(Regex("(3 năm 3 tháng).*"),"$1") })
        for(days in 1L..4000L) { val far=Countdown.far(ev(1,"Xa",days),clock);assertTrue("$days",(far?.first ?: days)<100) }
        // Counted in working days there is nothing to turn into months.
        assertNull(Countdown.far(ev(1,"Xa",400).copy(skipHolidays=true),clock))
        store.setLongUnit(CountUnit.DAYS);assertNull(Countdown.far(ev(1,"Xa",1204),clock));assertEquals(CountUnit.DAYS,store.longUnit())
        store.setLongUnit(CountUnit.MONTHS);assertEquals(CountUnit.MONTHS,Countdown.far(ev(1,"Xa",1204),clock)!!.second)
        store.loadUnits();assertEquals("It is remembered",CountUnit.MONTHS,store.longUnit())
        store.setLongUnit(null);store.loadUnits();assertNull(store.longUnit());assertTrue(Countdown.autoUnits)
    }

    /** Without a word that tells, a day still has a picture, always the same one; its own photo and scene stay. */
    @Test fun everyDayHasAPicture() {
        val plain=ev(31,"Hội thảo ở Huế",3);val scene=StampArt.sceneOf(SceneArt.pictured(plain))
        assertEquals(StampArt.Scene.DAY,StampArt.sceneOf(plain));assertNotEquals(StampArt.Scene.DAY,scene)
        assertEquals(scene,StampArt.sceneOf(SceneArt.pictured(plain.copy(id=99,date=today.plusDays(300)))))
        val own=ev(32,"Đám cưới",3);assertSame(own,SceneArt.pictured(own))
        assertTrue((1..40).map { StampArt.sceneOf(SceneArt.pictured(ev(1,"Việc $it",3))) }.toSet().size==4)
    }

    /** 21-char title "Lich hop tong ket Q 4" fits whole on two lines at 2×2 and 4×2 across both densities (100% font scale). */
    @Test fun longTitleFitsTwoLinesOnTwoByTwoAndFourByTwo() {
        val title="Lich hop tong ket Q 4"
        val lastDay=ev(41,title,0).copy(date=today.minusDays(2),lasts=2)
        val numbered=ev(42,title,12)
        val oneYear=ev(43,title,365)
        val sizes=listOf(
            "2x2@480" to real(2,2,1f),
            "2x2@640" to real(2,2,.75f),
            "4x2@480" to real(4,2,1f),
            "4x2@640" to real(4,2,.75f),
            "4x2@x5" to (244f to 140f),
            "4x2@x5min" to (235f to 134f)
        )
        for(first in listOf(lastDay,numbered,oneYear)) for((label,sz) in sizes) {
            val (w,h)=sz
            val evs=listOf(first)+sampleEvents
            val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),app)
            val frame=WidgetScenes.frame(plan.sceneLayout!!,w,h,plan.slots.size,first.title)
            val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=app)
            val own=items.filter { frame.head.contains(it.box.centerX(),it.box.centerY()) }
            val titles=own.filter { it.kind=="title" }
            assertTrue("$label ${first.id}: missing title",titles.isNotEmpty())
            assertFalse("$label ${first.id}: title truncated in ${titles.map { it.text }}",titles.any { it.text.contains('…') })
            assertEquals("$label ${first.id}: joined title",title,titles.joinToString(" ") { it.text })
            val num=own.first { it.kind=="number" }
            assertTrue("$label ${first.id}: number (${num.ink.textSize}) must stay larger than title (${titles.maxOf { it.ink.textSize }})",
                num.ink.textSize>titles.maxOf { it.ink.textSize })
            assertTrue("$label ${first.id}: missing date",own.any { it.kind=="date" })
            for((i,a) in items.withIndex()) {
                assertTrue("$label: text below 13 (${a.ink.textSize}) '${a.text}'",a.ink.textSize>=12.95f)
                assertTrue("$label: overflow '${a.text}' ${a.box}",RectF(-.5f,-.5f,w+.5f,h+.5f).contains(a.box))
                for(b in items.take(i)) {
                    val inter=RectF(a.box)
                    assertFalse("$label: overlap '${a.text}' vs '${b.text}'",inter.intersect(b.box) && inter.width()>.5f && inter.height()>.8f)
                }
            }
        }
    }

    /** Actual inked pixel gap between number and unit stays uniform across 1, 3, 11, 12 in both hero and narrow list rows. */
    @Test fun numberAndUnitGapIsUniformAcrossDigits() {
        fun inkGapDp(bmp:Bitmap,w:Float,numBox:RectF,unitBox:RectF):Float {
            val sx=bmp.width/w;val sy=bmp.height/(w*bmp.height/bmp.width)
            // Q-263: units and row counts use WCAG-calibrated accent colors (>=4.6:1 on #0B0B0E), so detect any foreground ink by luminance.
            fun isBright(px:Int)=Color.luminance(px)>0.18f
            val y0=(numBox.top*sy).toInt().coerceIn(0,bmp.height-1)
            val y1=(numBox.bottom*sy).toInt().coerceIn(0,bmp.height-1)
            val nx0=((numBox.left-2f)*sx).toInt().coerceIn(0,bmp.width-1)
            val nx1=((numBox.right+2f)*sx).toInt().coerceIn(0,bmp.width-1)
            var numRight=-1
            for(x in nx0..nx1) for(y in y0..y1) if(isBright(bmp.getPixel(x,y))) numRight=max(numRight,x)
            val uy0=(unitBox.top*sy).toInt().coerceIn(0,bmp.height-1)
            val uy1=(unitBox.bottom*sy).toInt().coerceIn(0,bmp.height-1)
            val ux0=((unitBox.left-2f)*sx).toInt().coerceIn(0,bmp.width-1)
            val ux1=((unitBox.right+2f)*sx).toInt().coerceIn(0,bmp.width-1)
            var unitLeft=bmp.width
            for(x in ux0..ux1) for(y in uy0..uy1) if(isBright(bmp.getPixel(x,y))) unitLeft=min(unitLeft,x)
            assertTrue("Missing ink numRight=$numRight unitLeft=$unitLeft",numRight>=0 && unitLeft<bmp.width && unitLeft>numRight)
            return (unitLeft-numRight-1)/sx
        }
        // 1. Hero across 1 (365d -> 1 năm), 3 (1204d -> 3 năm), 11 (11 ngày), 12 (12 ngày) on 2×2 and 3×3
        for((cols,rows) in listOf(2 to 2,3 to 3)) {
            val (w,h)=real(cols,rows,.75f)
            val gaps=listOf(365L to "1",1204L to "3",11L to "11",12L to "12").map { (days,expected) ->
                val evs=listOf(ev(51,"Đà Lạt",days))+sampleEvents
                val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),app)
                val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=app)
                val num=items.first { it.kind=="number" && it.text==expected }
                val unit=items.first { it.kind=="unit" && kotlin.math.abs(it.box.bottom-num.box.bottom)<6f }
                val bmp=WidgetRenderer.render(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),app,maxPixels=(w*h*4).toInt(),clock=clock)
                try { expected to inkGapDp(bmp,w,num.box,unit.box) } finally { bmp.recycle() }
            }
            val minG=gaps.minOf { it.second };val maxG=gaps.maxOf { it.second }
            assertTrue("${cols}×${rows} hero gaps too small or uneven: $gaps",minG>=7.5f && maxG-minG<=1.5f)
        }
        // 2. Narrow list rows (2×4) across 1 (365d -> 1 năm), 3 (3 ngày), 11 (11 ngày), 12 (12 ngày)
        val (w,h)=real(2,4,.75f)
        val rowEvents=listOf(ev(60,"Mốc đầu",20),ev(61,"Việc A",365),ev(62,"Việc B",3),ev(63,"Việc C",11),ev(64,"Việc D",12))
        val plan=WidgetRenderer.plan(rowEvents,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),app)
        val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=app)
        val bmp=WidgetRenderer.render(rowEvents,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),app,maxPixels=(w*h*4).toInt(),clock=clock)
        try {
            val rowGaps=listOf("1","3","11","12").map { digit ->
                val num=items.first { it.kind=="number" && it.text==digit }
                val unit=items.first { it.kind=="unit" && kotlin.math.abs(it.box.bottom-num.box.bottom)<5f }
                digit to inkGapDp(bmp,w,num.box,unit.box)
            }
            val minR=rowGaps.minOf { it.second };val maxR=rowGaps.maxOf { it.second }
            assertTrue("2×4 narrow row gaps too small or uneven: $rowGaps",minR>=4.5f && maxR-minR<=1.5f)
        } finally { bmp.recycle() }
    }

    /** Q-262: Night is true neutral black (#0B0B0E), Day is true white (#FFFFFF) with neutral grey subtext (>=4.5:1), and glass keeps both true on dark/white/busy wallpapers; Rain/Legacy/Tasks stay unchanged. */
    @Test fun sceneWidgetsUseNeutralBlackAndWhiteGroundsAndHighGlassOpacity() {
        val (w,h)=real(3,3,.75f)
        fun samplePane(theme:WidgetTheme,liquid:Int):Int {
            val bmp=WidgetRenderer.render(sampleEvents,w,h,WidgetConfig(theme=theme,liquid=liquid),app,maxPixels=(w*h*4).toInt(),clock=clock)
            return try { bmp.getPixel((bmp.width*.06f).toInt(),(bmp.height*.50f).toInt()) } finally { bmp.recycle() }
        }
        fun composite(fg:Int,bg:Int):Int {
            val a=Color.alpha(fg)/255f
            return Color.rgb((Color.red(fg)*a+Color.red(bg)*(1-a)).roundToInt(),(Color.green(fg)*a+Color.green(bg)*(1-a)).roundToInt(),(Color.blue(fg)*a+Color.blue(bg)*(1-a)).roundToInt())
        }
        // Opaque (glass off): exact #0B0B0E and #FFFFFF
        val nightOpaque=samplePane(WidgetTheme.NIGHT,0)
        assertEquals(255,Color.alpha(nightOpaque))
        assertEquals(0xff0b0b0e.toInt(),nightOpaque)
        val dayOpaque=samplePane(WidgetTheme.DAY,0)
        assertEquals(255,Color.alpha(dayOpaque))
        assertEquals(Color.WHITE,dayOpaque)
        // Day text & subtext are neutral (no brown/navy cast) and meet 4.5:1 contrast even on dark wallpaper with glass on
        val dayItems=WidgetRenderer.posterText(WidgetRenderer.plan(sampleEvents,w,h,WidgetConfig(theme=WidgetTheme.DAY,liquid=100),app),w,h,true,clock,context=app)
        val daySub=dayItems.first { it.kind=="date" }.ink.color
        assertTrue("Day subtext must be neutral grey, got #${Integer.toHexString(daySub)}",
            kotlin.math.abs(Color.red(daySub)-Color.blue(daySub))<=12 && kotlin.math.abs(Color.red(daySub)-Color.green(daySub))<=12)
        // Glass on (100%): still translucent (<255) and steps decrease, yet high opacity keeps Night black & Day white across all 3 wallpapers
        val nightGlass=samplePane(WidgetTheme.NIGHT,100)
        val dayGlass=samplePane(WidgetTheme.DAY,100)
        assertTrue("Night glass alpha ${Color.alpha(nightGlass)} must stay in 225..245",Color.alpha(nightGlass) in 225..245)
        assertTrue("Day glass alpha ${Color.alpha(dayGlass)} must stay in 225..245",Color.alpha(dayGlass) in 225..245)
        for(wp in listOf(0xff101010.toInt(),0xffffffff.toInt(),0xffb8a89a.toInt())) {
            val nOut=composite(nightGlass,wp)
            val dOut=composite(dayGlass,wp)
            assertTrue("Night on #${Integer.toHexString(wp)} became too light: #${Integer.toHexString(nOut)}",Color.luminance(nOut)<0.04f)
            assertTrue("Day on #${Integer.toHexString(wp)} became too dark: #${Integer.toHexString(dOut)}",Color.luminance(dOut)>0.75f)
            assertTrue("Day subtext contrast on #${Integer.toHexString(wp)} below 4.5",contrast(daySub,dOut)>=4.5f)
        }
        // Rain keeps its original slate-blue ground (#1F2A48)
        val rainOpaque=samplePane(WidgetTheme.RAIN,0)
        assertEquals(0xff1f2a48.toInt(),rainOpaque)
    }

    /** Q-263: Timeline dots never overlap, preserve real-day monotonic order, never collide with text/labels, and never use abbreviated labels like "2 th". */
    @Test fun timelineDotsNeverOverlapStayOrderedAndClearOfText() {
        val problems=mutableListOf<String>()
        val datasets=listOf(
            "normal" to sampleEvents,
            "close" to listOf(ev(71,"Đà Lạt",12),ev(72,"Sinh nhật mẹ",19),ev(73,"Đóng học phí",33),ev(74,"Thi IELTS",56),ev(75,"Đám cưới Lan và Minh",120),ev(76,"Kỷ niệm 3 năm",1185)),
            "sameDay" to listOf(ev(81,"Đà Lạt",12),ev(82,"Họp lớp",12),ev(83,"Sinh nhật mẹ",19),ev(84,"Đóng học phí",33)),
            "lastDay" to listOf(ev(85,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2))+sampleEvents,
            "multiYear" to listOf(ev(86,"Đà Lạt",12),ev(87,"Sinh nhật mẹ",19),ev(88,"Đám cưới",120),ev(89,"Kỷ niệm 10 năm",3652))
        )
        for((dname,evs) in datasets) for(lang in listOf("vi","en")) {
            EventStore(app).setLanguage(lang);Lang.load(app)
            for(k in listOf(1f,.75f)) for((cols,rows) in keptSizes) for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                val (w,h)=real(cols,rows,k)
                val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                val axis=WidgetScenes.timelineOf(plan,w,h,WidgetTheme.NIGHT,clock,ctx) ?: continue
                val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=ctx)
                val tag="$dname-$lang-k$k-${cols}x${rows}-$font"
                // 1. Dots strictly ordered left-to-right matching monotonic days & never overlapping.
                for(i in 0 until axis.dots.lastIndex) {
                    val a=axis.dots[i];val b=axis.dots[i+1]
                    if(a.days>b.days) problems+="$tag: day order ${a.days}>${b.days}"
                    val sep=b.x-a.x
                    if(sep<a.r+b.r+1.5f) problems+="$tag: dots overlap sep=$sep (${a.r}+${b.r}) days=${a.days},${b.days}"
                }
                // 2. Every dot stays strictly inside the widget bounds & clear of all text boxes.
                for(dot in axis.dots) {
                    if(dot.x-dot.r<-0.5f || dot.x+dot.r>w+0.5f || dot.y-dot.r<-0.5f || dot.y+dot.r>h+0.5f)
                        problems+="$tag: dot out of bounds $dot in ${w}x${h}"
                    val dotBox=RectF(dot.x-dot.r-1f,dot.y-dot.r-1f,dot.x+dot.r+1f,dot.y+dot.r+1f)
                    for(it in items) {
                        val inter=RectF(dotBox)
                        if(inter.intersect(it.box) && inter.width()>0.5f && inter.height()>0.5f)
                            problems+="$tag: text '${it.text}' ${it.box} hits dot $dotBox"
                    }
                }
                // 3. Axis labels stay >= 4 dp below dot edge and NEVER abbreviate "th" like "2 th".
                val maxDotBot=axis.dots.maxOf { it.y+it.r }
                for(it in items.filter { it.kind=="axis" }) {
                    if(it.box.top<maxDotBot+3.5f) problems+="$tag: axis label '${it.text}' top=${it.box.top} too close to dot bottom $maxDotBot"
                    if(it.text.matches(Regex(".*\\b\\d+\\s+th(\\s|$).*"))) problems+="$tag: abbreviated label '${it.text}'"
                }
            }
        }
        EventStore(app).setLanguage("vi");Lang.load(app)
        assertEquals(problems.take(30).joinToString("\n"),0,problems.size)
    }

    /** Q-263 Item 8: Single event, past event, Today, Last day, same-day events, multi-year span, custom accent color, adjacent distinctness, and Rain theme. */
    @Test fun timelineEdgeCasesCustomColorAdjacentDistinctnessAndRain() {
        val edgeLists=listOf(
            "singleFuture" to listOf(ev(1,"Đà Lạt",12)),
            "singlePast" to listOf(ev(2,"Ngày tốt nghiệp",-18)),
            "singleToday" to listOf(ev(3,"Tết Nguyên Đán",0)),
            "singleLastDay" to listOf(ev(4,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2)),
            "sameDay" to listOf(ev(5,"Đà Lạt",12),ev(6,"Họp lớp",12)),
            "multiYear" to listOf(ev(7,"Đà Lạt",12),ev(8,"Kỷ niệm 10 năm",3652)),
            "mixedPastFuture" to listOf(ev(9,"Đã qua",-18),ev(10,"Đà Lạt",12),ev(11,"Sinh nhật mẹ",19))
        )
        for((name,evs) in edgeLists) for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)) {
            for((cols,rows) in listOf(2 to 1,3 to 1,2 to 2,3 to 2,4 to 2,3 to 3,4 to 4)) {
                val (w,h)=real(cols,rows,.75f)
                val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=theme),app)
                val items=WidgetRenderer.posterText(plan,w,h,theme==WidgetTheme.DAY,clock,rain=theme==WidgetTheme.RAIN,context=app)
                assertTrue("$name $theme ${cols}x${rows}: missing number",items.any { it.kind=="number" })
                assertTrue("$name $theme ${cols}x${rows}: missing title",items.any { it.kind=="title" })
                val axis=WidgetScenes.timelineOf(plan,w,h,theme,clock,app)
                if(plan.sceneLayout==WidgetScenes.SceneLayout.SQUARE || (plan.sceneLayout==WidgetScenes.SceneLayout.TALL && w>=176f)) {
                    assertNotNull("$name $theme ${cols}x${rows}: expected timeline axis",axis)
                    assertTrue("$name $theme ${cols}x${rows}: axis must have >= 1 dot",axis!!.dots.isNotEmpty())
                }
                for((i,a) in items.withIndex()) {
                    assertTrue("$name $theme ${cols}x${rows}: overflow '${a.text}' ${a.box}",RectF(-.5f,-.5f,w+.5f,h+.5f).contains(a.box))
                    assertTrue("$name $theme ${cols}x${rows}: text<13 '${a.text}' ${a.ink.textSize}",a.ink.textSize>=12.95f)
                    for(b in items.take(i)) {
                        val inter=RectF(a.box)
                        assertFalse("$name $theme ${cols}x${rows}: overlap '${a.text}' vs '${b.text}'",inter.intersect(b.box) && inter.width()>.5f && inter.height()>.8f)
                    }
                }
            }
        }
        // Custom user color takes priority over scene palette and meets >= 4.5:1 contrast.
        val customGreen=0xFF28C740.toInt()
        val customEv=ev(90,"Quán cà phê",20).copy(colorStart=customGreen)
        val nightAcc=WidgetScenes.sceneAccents(listOf(customEv),false,0xff0b0b0e.toInt()).first()
        val dayAcc=WidgetScenes.sceneAccents(listOf(customEv),true,Color.WHITE).first()
        assertTrue("Custom night accent must keep green hue",WidgetScenes.hueDistance(nightAcc,customGreen)<20f)
        assertTrue("Custom day accent must keep green hue",WidgetScenes.hueDistance(dayAcc,customGreen)<20f)
        assertTrue("Custom night contrast >= 4.5",contrast(nightAcc,0xff0b0b0e.toInt())>=4.5f)
        assertTrue("Custom day contrast >= 4.5",contrast(dayAcc,Color.WHITE)>=4.5f)

        // Two adjacent events with identical scene never share near-identical hues.
        val sameScene=listOf(ev(91,"Đà Lạt 1",12),ev(92,"Đà Lạt 2",19),ev(93,"Đà Lạt 3",33))
        for((isDay,ground) in listOf(false to 0xff0b0b0e.toInt(),true to Color.WHITE,false to 0xff1f2a48.toInt())) {
            val accs=WidgetScenes.sceneAccents(sameScene,isDay,ground)
            for(i in 0 until accs.lastIndex) {
                assertTrue("Adjacent hues too close: ${accs[i]} vs ${accs[i+1]}",WidgetScenes.hueDistance(accs[i],accs[i+1])>=28f)
                assertTrue("Accent contrast >= 4.5 on $ground",contrast(accs[i],ground)>=4.5f)
            }
        }
    }

    /** Q-263: Tapping every row in list widgets (4x2, 3x3, 2x4, 4x4, 3x5) still opens that exact event. */
    @Test fun timelineListRowsKeepDistinctTapTargetsPerEvent() {
        val store=EventStore(app)
        val saved=sampleEvents.map { store.save(it.copy(id=0)) }
        val manager=AppWidgetManager.getInstance(app)
        val host=shadowOf(manager)
        val id=host.createWidget(Widget3x3::class.java,R.layout.widget_countdown)
        store.setConfig(id,WidgetConfig(saved.map { it.id },WidgetStyle.AUTO,WidgetTheme.NIGHT))
        for((cols,rows) in listOf(4 to 2,3 to 3,2 to 4,4 to 4,3 to 5)) {
            val (w,h)=real(cols,rows,.75f)
            WidgetEngine.update(app,id,WidgetPreset.LARGE_SQUARE,"tap-check",Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(SizeF(w,h)))
            })
            val plan=WidgetRenderer.plan(saved,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),app)
            assertTrue("${cols}×${rows} must have multiple clickable slots",plan.slots.size>=2)
            val view=host.getViewFor(id)
            val rowHost=view.findViewById<ViewGroup>(R.id.widget_rows)
            assertNotNull("${cols}×${rows} must use overlay row targets",rowHost)
            assertEquals("${cols}×${rows} clickable targets must match plan.slots",plan.slots.size,rowHost.childCount)
            for(i in plan.slots.indices) {
                val cell=rowHost.getChildAt(i).findViewById<ImageView>(R.id.widget_cell_image)
                assertEquals("${cols}×${rows} slot $i description",Countdown.describe(plan.slots[i].event),cell.contentDescription)
            }
        }
    }

    /** Sheets to look at, real sizes of Find X5 Pro: artifacts/0.3.0-thu/s9. */
    @Test fun exportFiveRowsAndLastDaySheets() {
        val outDir=File("../artifacts/0.3.0-thu/s9").apply { mkdirs() }
        val last=listOf(ev(21,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2))+sampleEvents
        fun sheet(file:String,shown:List<Triple<List<Event>,WidgetTheme,Pair<Float,Float>>>) {
            val placed=mutableListOf<RectF>();var x=20f;var y=20f;var high=0f
            for((_,_,size) in shown) {
                val (w,h)=size
                if(x+w*2>1900f) { x=20f;y+=high+20f;high=0f }
                placed+=RectF(x,y,x+w*2,y+h*2);x+=w*2+20f;high=max(high,h*2)
            }
            val out=Bitmap.createBitmap(1900,(y+high+20f).toInt(),Bitmap.Config.ARGB_8888);val canvas=Canvas(out);canvas.drawColor(0xFF3A3A3A.toInt())
            shown.forEachIndexed { i,(events,theme,size) ->
                val bmp=WidgetRenderer.render(events,size.first,size.second,WidgetConfig(theme=theme),app,maxPixels=(size.first*size.second*4).toInt(),clock=clock)
                canvas.drawBitmap(bmp,null,placed[i],null);bmp.recycle()
            }
            File(outDir,file).outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) };out.recycle()
        }
        val wide=2..5;val both=listOf(WidgetTheme.NIGHT to "dem",WidgetTheme.DAY to "ngay")
        for((theme,name) in both) {
            sheet("ngay-cuoi-$name.png",listOf(2 to 2,3 to 2,4 to 2,2 to 3,3 to 3,4 to 3,2 to 4,3 to 4,4 to 4,2 to 1,3 to 1,4 to 1).map { (c,r) -> Triple(last,theme,real(c,r,.75f)) })
            sheet("5-hang-$name.png",wide.map { Triple(sampleEvents,theme,real(it,5,.75f)) }+wide.map { Triple(last,theme,real(it,5,.75f)) })
        }
        sheet("5-hang-khac.png",wide.map { Triple(stressEvents,WidgetTheme.NIGHT,real(it,5,.75f)) }+wide.map { Triple(sampleEvents.take(2),WidgetTheme.NIGHT,real(it,5,.75f)) }+wide.map { Triple(sampleEvents.take(1),WidgetTheme.DAY,real(it,5,.75f)) })
        sheet("so-dai.png",listOf(2 to 2,3 to 2,3 to 3,4 to 4).flatMap { (c,r) -> listOf(12L,365L,1204L).map { Triple(listOf(ev(31,"Hội thảo ở Huế",it))+sampleEvents,WidgetTheme.NIGHT,real(c,r,.75f)) } })
        sheet("mua.png",listOf(2 to 1,3 to 1,2 to 2,3 to 2,4 to 2,2 to 3,3 to 3,4 to 3,2 to 4,3 to 4,4 to 4,3 to 5).map { (c,r) -> Triple(sampleEvents,WidgetTheme.RAIN,real(c,r,.75f)) })
    }

    @Test fun legacyClassicAndTaskWidgetsRemainUnchanged() {
        // Legacy keeps Scene.CARDS and sceneLayout == null.
        val legacyPlan=WidgetRenderer.plan(sampleEvents,rw(4),rh(2),WidgetConfig(theme=WidgetTheme.LEGACY),app)
        assertEquals(WidgetScenes.Scene.CARDS,legacyPlan.scene)
        assertNull("Legacy must not use SceneLayout",legacyPlan.sceneLayout)
        val legacyBmp=WidgetRenderer.render(sampleEvents,rw(4),rh(2),WidgetConfig(theme=WidgetTheme.LEGACY),app,clock=clock)
        assertTrue(legacyBmp.width>0 && legacyBmp.height>0);legacyBmp.recycle()

        // Classic themes keep scene == null and sceneLayout == null.
        for(theme in listOf(WidgetTheme.EVENT,WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.GRAY,WidgetTheme.GLASS,WidgetTheme.GLASS_LIGHT,WidgetTheme.CUSTOM,WidgetTheme.DAWN)) {
            val plan=WidgetRenderer.plan(sampleEvents,rw(3),rh(2),WidgetConfig(theme=theme),app)
            assertNull("$theme must stay classic (scene==null)",plan.scene)
            assertNull("$theme must stay classic (sceneLayout==null)",plan.sceneLayout)
        }

        // TaskWidget renders tasks unchanged.
        val withTasks=sampleEvents.first().copy(checklist=listOf(CheckItem("Đặt vé tàu"),CheckItem("Gói đồ")))
        val taskBmp=TaskWidget.render(listOf(withTasks),rw(3),rh(3),WidgetConfig(theme=WidgetTheme.NIGHT),app)
        assertTrue(taskBmp.width>0 && taskBmp.height>0);taskBmp.recycle()
    }

    @Test fun screenReaderDescribesTitleNumberAndDateAtAllSizes() {
        val store=EventStore(app)
        val saved=sampleEvents.map { store.save(it.copy(id=0)) }
        val manager=AppWidgetManager.getInstance(app)
        val host=shadowOf(manager)
        val id=host.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setConfig(id,WidgetConfig(theme=WidgetTheme.NIGHT))

        for((cols,rows) in listOf(2 to 1,4 to 1,2 to 2,3 to 2,4 to 2,3 to 3,4 to 4)) {
            val size=SizeF(rw(cols),rh(rows))
            WidgetEngine.update(app,id,WidgetPreset.SQUARE,"a11y",Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(size))
            })
            val view=host.getViewFor(id)
            val descriptions=mutableListOf<String>()
            fun collect(v:View) {
                v.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { descriptions+=it }
                if(v is ViewGroup) for(i in 0 until v.childCount) collect(v.getChildAt(i))
            }
            collect(view)
            val expected=Countdown.describe(saved[0])
            assertTrue("${cols}×${rows} must describe title, number & date ($expected) in $descriptions",
                descriptions.any { it.contains(saved[0].title) && it.contains(expected.substringBeforeLast(",")) })
        }
    }

    @Test fun exportSixteenSizeContactSheetsAndWidgetTabForVisualReview() {
        val outDir=File("../artifacts/0.3.0-thu/s5").apply { mkdirs() }
        // Exact same display order as gon-1-dem.jpg and gon-2-ngay.jpg.
        val order=listOf(
            5 to 1,4 to 1,3 to 1,2 to 1,
            5 to 2,4 to 2,3 to 2,2 to 2,
            3 to 3,2 to 3,4 to 3,5 to 3,
            4 to 4,3 to 4,2 to 4,5 to 4
        )
        fun renderSheet(theme:WidgetTheme,fileName:String) {
            val isDay=theme==WidgetTheme.DAY
            val scale=2f;val pad=20f;val gap=16f;val capH=22f;val sheetW=980f
            // Flow-pack widgets just like flex-wrap in widget-moi-co.html.
            data class Placed(val cols:Int,val rows:Int,val x:Float,val y:Float,val w:Float,val h:Float,val label:String,val bmp:Bitmap)
            val placed=mutableListOf<Placed>()
            var x=pad;var y=72f;var rowH=0f
            for((c,r) in order) {
                val w=rw(c);val h=rh(r)
                if(x+w>sheetW-pad && x>pad) { x=pad;y+=rowH+capH+gap;rowH=0f }
                val bmp=WidgetRenderer.render(sampleEvents,w,h,WidgetConfig(theme=theme),app,maxPixels=600_000,clock=clock)
                val label="${c}×${r} · ${WidgetScenes.layoutOf(w,h).label}"
                placed+=Placed(c,r,x,y,w,h,label,bmp)
                x+=w+gap;rowH=max(rowH,h)
            }
            val totalH=y+rowH+capH+pad
            val out=Bitmap.createBitmap((sheetW*scale).toInt(),(totalH*scale).toInt(),Bitmap.Config.ARGB_8888)
            val canvas=Canvas(out).apply { scale(scale,scale) }
            val bgPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader=LinearGradient(0f,0f,sheetW,totalH,
                    if(isDay) intArrayOf(0xffb9cbe2.toInt(),0xffe2d9d6.toInt(),0xffecc9ad.toInt())
                    else intArrayOf(0xff2b3350.toInt(),0xff4a3f58.toInt(),0xff775456.toInt()),
                    floatArrayOf(0f,0.6f,1f),Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f,0f,sheetW,totalH,bgPaint)
            val headPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize=22f;typeface=Typeface.create("sans-serif",Typeface.BOLD)
                color=if(isDay) 0xff1b1a22.toInt() else 0xfff2f0ec.toInt()
            }
            canvas.drawText("16 cỡ thực tế · ${if(isDay) "Ngày" else "Đêm"}",pad,38f,headPaint)
            val subPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize=12.5f;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                color=if(isDay) 0xff1b1a22.toInt() else 0xfff2f0ec.toInt()
            }
            canvas.drawText("Dải · Vuông · Ngang · Đứng — vẽ trực tiếp bằng WidgetRenderer + SceneArt",pad,56f,subPaint)
            val bmpPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            for(p in placed) {
                canvas.drawBitmap(p.bmp,null,RectF(p.x,p.y,p.x+p.w,p.y+p.h),bmpPaint)
                canvas.drawText(p.label,p.x,p.y+p.h+15f,subPaint)
                p.bmp.recycle()
            }
            File(outDir,fileName).outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) }
            out.recycle()
        }
        renderSheet(WidgetTheme.NIGHT,"bang-16-co-dem.png")
        renderSheet(WidgetTheme.DAY,"bang-16-co-ngay.png")
        assertTrue(File(outDir,"bang-16-co-dem.png").length()>10_000)
        assertTrue(File(outDir,"bang-16-co-ngay.png").length()>10_000)
    }

    /** Exact inked vertical bounds (top, bottom) in dp for a PosterText item, accounting for Vietnamese diacritics and descenders. */
    private fun inkedVerticalBounds(item:WidgetRenderer.PosterText):Pair<Float,Float> {
        if(item.kind=="number" && item.text.all { it.isDigit() }) return item.box.top to item.box.bottom
        val probe=TextPaint(item.ink)
        val orig=probe.textSize
        probe.textSize=orig*8f
        val r=android.graphics.Rect()
        probe.getTextBounds(item.text,0,item.text.length,r)
        val base=item.box.top-item.ink.ascent()
        return (base+r.top/8f) to (base+r.bottom/8f)
    }

    /** Q-263 R1 #1: TALL wide sizes keep >= 8 dp from date bottom to hero dot halo top and balance above-axis vs below-label gaps (<= 1.55x). */
    @Test fun q263R1_tallWideAxisSpacingIsBalanced() {
        val problems=mutableListOf<String>()
        val last=listOf(ev(21,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2))+sampleEvents
        for((dname,evs) in listOf("normal" to sampleEvents,"lastDay" to last))
            for(k in listOf(1f,.75f))
                for(cols in 3..5) for(rows in 3..5)
                    for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                        val (w,h)=real(cols,rows,k)
                        val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                        if(plan.sceneLayout!=WidgetScenes.SceneLayout.TALL || w<176f) continue
                        val frame=WidgetScenes.frame(plan.sceneLayout!!,w,h,plan.slots.size,evs[0].title)
                        if(frame.rows.isEmpty()) continue
                        val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=ctx)
                        val axis=WidgetScenes.timelineOf(plan,w,h,WidgetTheme.NIGHT,clock,ctx)
                        val tag="$dname-k$k-${cols}x${rows}-$font"
                        if(axis==null) { problems+="$tag: missing axis";continue }
                        val heroDot=axis.dots.first { it.hero }
                        val haloR=heroDot.r+2.8f
                        val heroItems=items.filter { it.kind!="axis" && frame.head.contains(it.box.centerX(),it.box.centerY()) }
                        val heroBot=heroItems.maxOf { it.box.bottom }
                        val topGap=(axis.railY-haloR)-heroBot
                        if(topGap<7.8f) problems+="$tag: topGap=$topGap < 8dp (heroBot=$heroBot, haloTop=${axis.railY-haloR})"
                        val axisLabels=items.filter { it.kind=="axis" }
                        if(axisLabels.isNotEmpty()) {
                            val labelBot=axisLabels.maxOf { it.box.bottom }
                            val row0Items=items.filter { frame.rows[0].contains(it.box.centerX(),it.box.centerY()) }
                            val row0Top=row0Items.minOfOrNull { it.box.top } ?: frame.rows[0].top
                            val botGap=row0Top-labelBot
                            if(botGap<6.0f) problems+="$tag: botGap=$botGap < 6dp (labelBot=$labelBot, row0Top=$row0Top)"
                            val hi=max(topGap,botGap);val lo=min(topGap,botGap).coerceAtLeast(0.1f)
                            if(hi/lo>1.55f) problems+="$tag: unbalanced topGap=$topGap vs botGap=$botGap (ratio=${hi/lo})"
                        }
                    }
        assertEquals(problems.take(25).joinToString("\n"),0,problems.size)
    }

    /** Q-263 R1 #2: Compact narrow rows keep >= 3 dp between inked bottom of Vietnamese diacritics (ị, ợ, g, y) and inked top of row number. */
    @Test fun q263R1_compactNarrowRowsKeepDescenderClearOfNumber() {
        val diacriticEvents=listOf(
            ev(101,"Đà Lạt",12,0),
            ev(102,"Tết Dương lịch",2,2),
            ev(103,"Họp chợ sớm",19,1),
            ev(104,"Gửi giấy tờ",33,3),
            ev(105,"Đợi gọi điện",61,4),
            ev(106,"Kỷ niệm quý",120,0)
        )
        val problems=mutableListOf<String>()
        for(k in listOf(1f,.75f))
            for((cols,rows) in keptSizes)
                for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                    val (w,h)=real(cols,rows,k)
                    val plan=WidgetRenderer.plan(diacriticEvents,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                    val frame=WidgetScenes.frame(plan.sceneLayout!!,w,h,plan.slots.size,diacriticEvents[0].title)
                    if(frame.rows.isEmpty()) continue
                    val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=ctx)
                    val tag="k$k-${cols}x${rows}-$font"
                    for((ri,rowBox) in frame.rows.withIndex()) {
                        val rowItems=items.filter { rowBox.contains(it.box.centerX(),it.box.centerY()) }
                        val title=rowItems.firstOrNull { it.kind=="title" } ?: continue
                        val num=rowItems.firstOrNull { it.kind=="number" } ?: continue
                        if(num.box.top>title.box.top && num.box.left<title.box.right) {
                            val (_,titleInkBot)=inkedVerticalBounds(title)
                            val (numInkTop,_)=inkedVerticalBounds(num)
                            val gap=numInkTop-titleInkBot
                            if(gap<3.0f) problems+="$tag row$ri '${title.text}': ink gap=$gap < 3dp (titleInkBot=$titleInkBot, numInkTop=$numInkTop)"
                        }
                    }
                }
        assertEquals(problems.take(25).joinToString("\n"),0,problems.size)
    }

    /** Q-263 R1 #3: Strip sizes (2x1..5x1) keep >= 7 dp top & bottom margins (balanced), text >= 13, and axis dots clear of rounded corners. */
    @Test fun q263R1_stripMarginsBalancedAndDotsClearRoundedCorners() {
        val problems=mutableListOf<String>()
        val last=listOf(ev(21,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2))+sampleEvents
        for((dname,evs) in listOf("normal" to sampleEvents,"stress" to stressEvents,"lastDay" to last))
            for(k in listOf(1f,.75f))
                for(cols in 2..5)
                    for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                        val (w,h)=real(cols,1,k)
                        val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                        val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=ctx)
                        val axis=WidgetScenes.timelineOf(plan,w,h,WidgetTheme.NIGHT,clock,ctx)
                        val tag="$dname-k$k-${cols}x1-$font"
                        var minTop=h
                        var maxBot=0f
                        for(it in items) {
                            if(it.ink.textSize<12.95f) problems+="$tag: textSize=${it.ink.textSize} < 13 '${it.text}'"
                            val (t,b)=inkedVerticalBounds(it)
                            minTop=min(minTop,t);maxBot=max(maxBot,b)
                        }
                        val round=min(24f,min(w,h)*.3f)
                        if(axis!=null) {
                            for(dot in axis.dots) {
                                val haloR=if(dot.hero) dot.r+2.8f else dot.r+1.1f
                                minTop=min(minTop,dot.y-haloR)
                                maxBot=max(maxBot,dot.y+haloR)
                                if(dot.y>h-round) {
                                    val dy=dot.y-(h-round)
                                    val cornerX=round-kotlin.math.sqrt((round*round-dy*dy).coerceAtLeast(0f))
                                    if(dot.x-haloR<cornerX+2.0f)
                                        problems+="$tag: left dot enters rounded corner (dotX=${dot.x}, haloR=$haloR, cornerX=$cornerX)"
                                    if(axis.railRight>w-round && dot.x+haloR>w-cornerX-2.0f)
                                        problems+="$tag: right dot enters rounded corner (dotX=${dot.x}, haloR=$haloR, cornerRight=${w-cornerX})"
                                }
                            }
                        }
                        val topMargin=minTop
                        val botMargin=h-maxBot
                        if(topMargin<6.9f) problems+="$tag: topMargin=$topMargin < 7dp"
                        if(botMargin<6.9f) problems+="$tag: botMargin=$botMargin < 7dp"
                        if(kotlin.math.abs(topMargin-botMargin)>5.5f)
                            problems+="$tag: topMargin=$topMargin vs botMargin=$botMargin unbalanced"
                    }
        assertEquals(problems.take(25).joinToString("\n"),0,problems.size)
    }

    /** Q-263 R1 #5: Single Today/Last-day puts dot on the left with no full volume-bar fill; Widget tab preview matches real multi-event widget. */
    @Test fun q263R1_singleTodayOrLastDayStartsLeftAndWidgetTabMatchesRealWidget() {
        val problems=mutableListOf<String>()
        val singleCases=listOf(
            "today" to listOf(ev(201,"Tết Nguyên Đán",0)),
            "lastDay" to listOf(ev(202,"Hội thảo ở Huế",0).copy(date=today.minusDays(2),lasts=2))
        )
        for((name,evs) in singleCases)
            for(k in listOf(1f,.75f))
                for((cols,rows) in keptSizes)
                    for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                        val (w,h)=real(cols,rows,k)
                        val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                        val axis=WidgetScenes.timelineOf(plan,w,h,WidgetTheme.NIGHT,clock,ctx) ?: continue
                        val tag="$name-k$k-${cols}x${rows}-$font"
                        val hero=axis.dots.first { it.hero }
                        if(hero.x>axis.railLeft+18f || hero.x>=w*0.35f)
                            problems+="$tag: Today/LastDay hero dot not at left start (x=${hero.x}, railLeft=${axis.railLeft}, w=$w)"
                        val filledLen=axis.activeRight-axis.activeLeft
                        if(filledLen>4.0f)
                            problems+="$tag: Today/LastDay axis filled like volume slider (len=$filledLen)"
                    }
        assertEquals(problems.take(25).joinToString("\n"),0,problems.size)

        // Widget tab preview must render the same visible event list & timeline as the real widget, NOT shown.take(1).
        val store=EventStore(app)
        val liveToday=LocalDate.now()
        store.save(Event(0,"Hội thảo ở Huế",liveToday.minusDays(2),lasts=2,startDate=liveToday.minusDays(20),zoneId=zone.id))
        store.save(Event(0,"Đà Lạt",liveToday.plusDays(12),startDate=liveToday.minusDays(10),zoneId=zone.id))
        store.save(Event(0,"Sinh nhật mẹ",liveToday.plusDays(19),startDate=liveToday.minusDays(10),zoneId=zone.id))
        store.save(Event(0,"Thi IELTS",liveToday.plusDays(61),startDate=liveToday.minusDays(10),zoneId=zone.id))
        store.setDefaultWidgetConfig(WidgetConfig(theme=WidgetTheme.NIGHT))
        val shown=store.events().filter { Countdown.visible(it) }.let { Countdown.sorted(it).take(6) }
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            fun collectViews(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { collectViews(v.getChildAt(it)) } else emptyList()
            collectViews(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Widget" }.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val sample=collectViews(activity.window.decorView).first { it.tag=="widget_style_sample" } as ImageView
            val d=activity.resources.displayMetrics.density
            if(sample.width<=0 || sample.height<=0) {
                val pw=(380f*d).roundToInt();val ph=(178f*d).roundToInt()
                sample.measure(View.MeasureSpec.makeMeasureSpec(pw,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(ph,View.MeasureSpec.EXACTLY))
                sample.layout(0,0,pw,ph)
            }
            shadowOf(Looper.getMainLooper()).idle()
            ArtworkQueue.worker.submit {}.get(10,java.util.concurrent.TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            val drawable=sample.drawable as? android.graphics.drawable.BitmapDrawable
            assertNotNull("Widget tab preview must render a bitmap",drawable)
            val actual=drawable!!.bitmap
            val expected=WidgetRenderer.render(shown,sample.width/d,sample.height/d,store.defaultWidgetConfig(),activity)
            val singleWrong=WidgetRenderer.render(shown.take(1),sample.width/d,sample.height/d,store.defaultWidgetConfig(),activity)
            try {
                assertEquals(expected.width,actual.width)
                assertEquals(expected.height,actual.height)
                var diffExpected=0.0;var diffSingle=0.0
                val nPx=actual.width*actual.height
                for(y in 0 until actual.height) for(x in 0 until actual.width) {
                    val a=actual.getPixel(x,y);val b=expected.getPixel(x,y);val s=singleWrong.getPixel(x,y)
                    diffExpected+=(kotlin.math.abs(Color.red(a)-Color.red(b))+kotlin.math.abs(Color.green(a)-Color.green(b))+kotlin.math.abs(Color.blue(a)-Color.blue(b)))/3.0
                    diffSingle+=(kotlin.math.abs(Color.red(a)-Color.red(s))+kotlin.math.abs(Color.green(a)-Color.green(s))+kotlin.math.abs(Color.blue(a)-Color.blue(s)))/3.0
                }
                assertTrue("Widget tab preview diverged from real multi-event widget (meanDiff=${diffExpected/nPx})",diffExpected/nPx<2.0)
                assertTrue("Widget tab preview must NOT look like single-event preview (diffSingle=${diffSingle/nPx})",diffSingle/nPx>2.0)
            } finally { expected.recycle();singleWrong.recycle() }
        }
    }

    /** Q-263 R1 #6: Rows in the same widget either ALL show a date or NONE do; sceneAccents never overrides user-set custom colorStart. */
    @Test fun q263R1_rowDateConsistencyAndCustomColorPreservation() {
        val problems=mutableListOf<String>()
        val mixed=listOf(
            ev(301,"Đà Lạt",12,0),
            ev(302,"Kỷ niệm ngày cưới",19,2),
            ev(303,"Đi chơi",61,1),
            ev(304,"Họp gia đình lớn",120,4),
            ev(305,"Thi",136,3)
        )
        for((dname,evs) in listOf("sample" to sampleEvents,"mixed" to mixed))
            for(k in listOf(1f,.75f))
                for((cols,rows) in keptSizes)
                    for((font,ctx) in listOf("100" to app,"130" to scaledContext(1.3f))) {
                        val (w,h)=real(cols,rows,k)
                        val plan=WidgetRenderer.plan(evs,w,h,WidgetConfig(theme=WidgetTheme.NIGHT),ctx)
                        val frame=WidgetScenes.frame(plan.sceneLayout!!,w,h,plan.slots.size,evs[0].title)
                        if(frame.rows.size<2) continue
                        val items=WidgetRenderer.posterText(plan,w,h,false,clock,context=ctx)
                        val datedRows=frame.rows.count { rBox ->
                            items.any { it.kind=="date" && rBox.contains(it.box.centerX(),it.box.centerY()) }
                        }
                        if(datedRows!=0 && datedRows!=frame.rows.size)
                            problems+="$dname-k$k-${cols}x${rows}-$font: inconsistent row dates ($datedRows/${frame.rows.size})"
                    }
        assertEquals(problems.take(25).joinToString("\n"),0,problems.size)

        // Custom colorStart must NEVER be replaced even when its hue clashes with the previous non-custom item; shift the non-custom neighbor instead!
        val customOrange=0xFFFF8C42.toInt()
        val withCustomMiddle=listOf(
            ev(311,"Đà Lạt",12),
            ev(312,"Cà phê",19).copy(colorStart=customOrange),
            ev(313,"Đồi thông",33)
        )
        for((isDay,ground) in listOf(false to 0xff0b0b0e.toInt(),true to Color.WHITE,false to 0xff1f2a48.toInt())) {
            val accs=WidgetScenes.sceneAccents(withCustomMiddle,isDay,ground)
            assertTrue("Custom event 1 lost its orange hue on $ground: #${Integer.toHexString(accs[1])}",
                WidgetScenes.hueDistance(accs[1],customOrange)<20f)
            assertTrue("Non-custom neighbor 0 must shift away from custom event 1 on $ground",
                WidgetScenes.hueDistance(accs[0],accs[1])>=28f)
            assertTrue("Non-custom neighbor 2 must shift away from custom event 1 on $ground",
                WidgetScenes.hueDistance(accs[1],accs[2])>=28f)
            for(c in accs) assertTrue("Accent contrast >= 4.5 on $ground",contrast(c,ground)>=4.5f)
        }
        // Two adjacent user-set custom colors are BOTH preserved untouched.
        val c1=0xFFFF7A3C.toInt();val c2=0xFFFF8844.toInt()
        val bothCustom=listOf(ev(321,"A",12).copy(colorStart=c1),ev(322,"B",19).copy(colorStart=c2))
        val bothAccs=WidgetScenes.sceneAccents(bothCustom,false,0xff0b0b0e.toInt())
        assertTrue("First custom color preserved",WidgetScenes.hueDistance(bothAccs[0],c1)<20f)
        assertTrue("Second custom color preserved",WidgetScenes.hueDistance(bothAccs[1],c2)<20f)
    }

    /** Item 2 (hoan-thien-sua-1): Hero icon must NEVER intersect or paint over any list row text box on any 2x1..5x5 size (Night & Day), while remaining drawn on non-overlapping sizes. */
    @Test fun heroIconNeverOverlapsListTextAcrossAll20Sizes() {
        val plain=listOf(
            ev(401,"Đi Đà Lạt",33,1),
            ev(402,"Thi IELTS",61,4),
            ev(403,"Kỷ niệm ngày cưới",120,3),
            ev(404,"Ngày đi làm đầu tiên",-1204,5)
        )
        val iconed=listOf(plain[0].copy(icon="✈️"))+plain.drop(1)
        val problems=mutableListOf<String>()
        var nonSideIconDrawn=false
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY))
            for(k in listOf(1f,.75f))
                for((cols,rows) in keptSizes) {
                    val (w,h)=real(cols,rows,k)
                    val cfg=WidgetConfig(theme=theme)
                    val planPlain=WidgetRenderer.plan(plain,w,h,cfg,app)
                    val planIcon=WidgetRenderer.plan(iconed,w,h,cfg,app)
                    val frame=WidgetScenes.frame(planIcon.sceneLayout!!,w,h,planIcon.slots.size,iconed[0].title)
                    val items=WidgetRenderer.posterText(planIcon,w,h,theme==WidgetTheme.DAY,clock,context=app)
                    val listItems=items.filter { item -> frame.rows.any { rBox -> rBox.contains(item.box.centerX(),item.box.centerY()) } }
                    val bmpPlain=WidgetRenderer.render(plain,w,h,cfg,app,clock=clock)
                    val bmpIcon=WidgetRenderer.render(iconed,w,h,cfg,app,clock=clock)
                    val sx=bmpIcon.width/w;val sy=bmpIcon.height/h
                    if(listItems.isNotEmpty()) {
                        for(item in listItems) {
                            val x0=(item.box.left*sx).toInt().coerceIn(0,bmpIcon.width-1)
                            val y0=(item.box.top*sy).toInt().coerceIn(0,bmpIcon.height-1)
                            val x1=(item.box.right*sx).toInt().coerceIn(x0+1,bmpIcon.width)
                            val y1=(item.box.bottom*sy).toInt().coerceIn(y0+1,bmpIcon.height)
                            var diff=0
                            for(y in y0 until y1) for(x in x0 until x1) if(bmpIcon.getPixel(x,y)!=bmpPlain.getPixel(x,y)) diff++
                            if(diff>0) problems+="$theme-k$k-${cols}x${rows}: hero icon overlapped list item '${item.text}' (${item.box}, $diff px)"
                        }
                    }
                    // On 3x3 k=1 (non-side layout), icon MUST still be rendered identically in top-right art area.
                    if(cols==3 && rows==3 && k==1f && theme==WidgetTheme.NIGHT) {
                        var iconDiff=0
                        for(y in (10*sy).toInt() until (34*sy).toInt())
                            for(x in ((w-34)*sx).toInt() until ((w-10)*sx).toInt())
                                if(bmpIcon.getPixel(x,y)!=bmpPlain.getPixel(x,y)) iconDiff++
                        if(iconDiff>20) nonSideIconDrawn=true
                    }
                    bmpPlain.recycle();bmpIcon.recycle()
                }
        assertTrue("Non-overlapping sizes (e.g. 3x3) must keep drawing the hero icon",nonSideIconDrawn)
        assertEquals(problems.take(20).joinToString("\n"),0,problems.size)
    }
}

package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomOptionsTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val zone=ZoneId.of("Asia/Ho_Chi_Minh")
    private fun clockAt(date:LocalDate):Clock=Clock.fixed(date.atStartOfDay(zone).toInstant(),zone)
    private fun contrast(fg:Int,bg:Int):Float {
        val lf=Color.luminance(fg);val lb=Color.luminance(bg)
        return (max(lf,lb)+.05f)/(min(lf,lb)+.05f)
    }
    private fun hueDiff(a:Float,b:Float):Float { val d=abs(a-b)%360f;return if(d>180f) 360f-d else d }
    private fun hsvOf(color:Int)=FloatArray(3).also { Color.colorToHSV(color,it) }
    private fun sampleDir()=File(System.getenv("TEMP") ?: System.getProperty("java.io.tmpdir"),"ngayden-0.9.0-L").apply { mkdirs() }
    private fun savePng(name:String,bmp:Bitmap) { File(sampleDir(),name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) } }

    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();Lang.load(context) }

    @Test fun progressCoversBeforeMiddlePastAndRecurring() {
        val single=Event(1,"Kỳ nghỉ",LocalDate.of(2026,6,20),startDate=LocalDate.of(2026,6,10))
        assertEquals(0f,Countdown.progress(single,clockAt(LocalDate.of(2026,6,5))),0.001f)
        assertEquals(0.5f,Countdown.progress(single,clockAt(LocalDate.of(2026,6,15))),0.02f)
        assertEquals(1f,Countdown.progress(single,clockAt(LocalDate.of(2026,6,25))),0.001f)

        val recurring=Event(2,"Trả tiền nhà",LocalDate.of(2026,1,1),repeat=RepeatUnit.DAYS,interval=10,startDate=LocalDate.of(2026,12,1))
        // Previous occurrence is 2026-01-11, next is 2026-01-21; 2026-01-16 is halfway.
        assertEquals(0.5f,Countdown.progress(recurring,clockAt(LocalDate.of(2026,1,16))),0.02f)
        assertEquals(0.2f,Countdown.progress(recurring,clockAt(LocalDate.of(2026,1,13))),0.02f)
    }

    @Test fun ringAndMinimalHaveSingleFullTouchSlotAndFitNumbers() {
        val clock=clockAt(LocalDate.of(2026,6,15))
        val events=listOf(
            Event(1,"Chuyến đi Đà Lạt",LocalDate.of(2026,6,25),palette=1,startDate=LocalDate.of(2026,6,5),icon="🏔️",pattern=16),
            Event(2,"Sinh nhật",LocalDate.of(2026,7,10),palette=2,startDate=LocalDate.of(2026,6,1))
        )
        val sizes=listOf(129f to 147f,244f to 179f,416f to 179f)
        for(style in listOf(WidgetStyle.RING,WidgetStyle.MINIMAL)) {
            for((w,h) in sizes) {
                val cfg=WidgetConfig(style=style,theme=WidgetTheme.EVENT)
                val plan=WidgetRenderer.plan(events,w,h,cfg,context)
                assertEquals(style,plan.style)
                assertEquals("$style at ${w}x${h} must have 1 slot",1,plan.slots.size)
                val slot=plan.slots.single()
                assertEquals(0f,slot.x,0.01f);assertEquals(0f,slot.y,0.01f)
                assertEquals(w,slot.w,0.01f);assertEquals(h,slot.h,0.01f)

                val layout=WidgetRenderer.slotLayout(slot,plan,w,h,clock=clock)
                val num=layout.regions.first { it.accent }
                assertTrue("Number left >= 0: ${num.bounds}",num.bounds.left>=0f)
                assertTrue("Number top >= 0: ${num.bounds}",num.bounds.top>=0f)
                assertTrue("Number right <= w: ${num.bounds} vs $w",num.bounds.right<=w+0.5f)
                assertTrue("Number bottom <= h: ${num.bounds} vs $h",num.bounds.bottom<=h+0.5f)
                val font=if(style==WidgetStyle.MINIMAL) NumberFont.LIGHT else NumberFont.DEFAULT
                val tp=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=num.size;typeface=WidgetRenderer.numberTypeface(font) }
                assertTrue("Number text must fit width (${tp.measureText(num.text)} <= ${num.bounds.width()})",
                    tp.measureText(num.text)<=num.bounds.width()+1f)

                val bmp=WidgetRenderer.render(events,w,h,cfg,context,clock=clock)
                savePng("${style.name.lowercase()}-${w.toInt()}x${h.toInt()}.png",bmp)
            }
            // AUTO must never pick RING or MINIMAL
            for((w,h) in sizes) {
                val autoPlan=WidgetRenderer.plan(events,w,h,WidgetConfig(style=WidgetStyle.AUTO),context)
                assertNotEquals(WidgetStyle.RING,autoPlan.style)
                assertNotEquals(WidgetStyle.MINIMAL,autoPlan.style)
            }
        }
    }

    @Test fun newGradientStylesAreNonMonochromeAndRenderDistinctly() {
        val clock=clockAt(LocalDate.of(2026,6,15))
        val base=Event(1,"Cực quang",LocalDate.of(2026,6,29),colorStart=Color.rgb(32,120,240),colorEnd=Color.rgb(240,80,40),startDate=LocalDate.of(2026,6,1))
        val newStyles=listOf(GradientStyle.TRI,GradientStyle.MESH,GradientStyle.AURORA,GradientStyle.SWEEP)
        for(style in newStyles) {
            val bmp=Bitmap.createBitmap(240,240,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(bmp)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            WidgetRenderer.drawBackground(canvas,paint,240f,240f,base.colorStart!!,base.colorEnd!!,style,base.colorMid)
            val p1=bmp.getPixel(30,30)
            val p2=bmp.getPixel(180,90)
            val p3=bmp.getPixel(120,210)
            assertEquals("Style $style must have 3 distinct sampled colours: ${listOf(p1,p2,p3).map { Integer.toHexString(it) }}",
                3,setOf(p1,p2,p3).size)

            val widget=WidgetRenderer.render(listOf(base.copy(gradientStyle=style)),170f,170f,WidgetConfig(theme=WidgetTheme.EVENT),context,clock=clock)
            savePng("gradient-${style.name.lowercase()}.png",widget)
        }
    }

    @Test fun legacyJsonAndUnknownEnumValuesFallBackToDefaults() {
        val oldEvent=EventCodec.decode(JSONObject("""{"id":7,"title":"Cũ","date":"2026-12-25"}"""))
        assertNull(oldEvent.colorMid)
        assertEquals(GradientStyle.DIAGONAL,oldEvent.gradientStyle)

        val unknownEvent=EventCodec.decode(JSONObject("""{"id":8,"title":"Lạ","date":"2026-12-25","gradientStyle":"UNKNOWN_STYLE"}"""))
        assertEquals(GradientStyle.DIAGONAL,unknownEvent.gradientStyle)

        val oldWidget=EventCodec.widget(JSONObject("""{"ids":[1],"style":"SINGLE","theme":"DARK"}"""))
        assertEquals(100,oldWidget.bgOpacity)
        assertEquals(NumberFont.DEFAULT,oldWidget.numberFont)
        assertEquals(WidgetBorder.NONE,oldWidget.border)
        assertEquals(ProgressStyle.NONE,oldWidget.progressBar)
        assertEquals(0xFF1C1C1E.toInt(),oldWidget.bgColor)

        val unknownWidget=EventCodec.widget(JSONObject("""{"style":"FUTURE_STYLE","theme":"FUTURE_THEME","numberFont":"FUTURE_FONT"}"""))
        assertEquals(WidgetStyle.AUTO,unknownWidget.style)
        assertEquals(WidgetTheme.EVENT,unknownWidget.theme)
        assertEquals(NumberFont.DEFAULT,unknownWidget.numberFont)

        // Round-trip new fields
        val customEvent=oldEvent.copy(gradientStyle=GradientStyle.AURORA,colorMid=Color.rgb(40,210,160))
        val decodedEvent=EventCodec.decode(EventCodec.encode(customEvent))
        assertEquals(GradientStyle.AURORA,decodedEvent.gradientStyle)
        assertEquals(Color.rgb(40,210,160),decodedEvent.colorMid)

        val customWidget=WidgetConfig(style=WidgetStyle.RING,theme=WidgetTheme.CUSTOM,bgColor=Color.rgb(240,235,220),bgOpacity=75,border=WidgetBorder.THIN,progressBar=ProgressStyle.BAR,numberFont=NumberFont.SERIF)
        assertEquals(customWidget,EventCodec.widget(EventCodec.widget(customWidget)))
    }

    @Test fun newLightPalettesKeepAccessibleDarkInkContrast() {
        val lightNames=listOf("Kem nâu","Băng","Oải hương")
        for(name in lightNames) {
            val idx=WidgetRenderer.palettes.indexOfFirst { it.name==name }
            assertTrue("Missing palette $name",idx>=12)
            val p=WidgetRenderer.palettes[idx]
            val e=Event(1,name,LocalDate.of(2026,12,25),palette=idx)
            val ink=WidgetRenderer.eventInk(e,p.start,p.end)
            assertNotEquals("Light palette $name should use dark ink",Color.WHITE,ink)
            val mid=Color.rgb((Color.red(p.start)+Color.red(p.end))/2,(Color.green(p.start)+Color.green(p.end))/2,(Color.blue(p.start)+Color.blue(p.end))/2)
            assertTrue("Contrast on $name mid < 4.5 (${contrast(ink,mid)})",contrast(ink,mid)>=4.5f)
            assertTrue("Contrast on $name start < 4.5 (${contrast(ink,p.start)})",contrast(ink,p.start)>=4.5f)
            assertTrue("Contrast on $name end < 4.5 (${contrast(ink,p.end)})",contrast(ink,p.end)>=4.5f)
        }
    }

    @Test fun allNumberFontsFitIn2x1WidgetAndSaveRenders() {
        val clock=clockAt(LocalDate.of(2026,6,15))
        val event=Event(1,"Kỳ thi cuối kỳ",LocalDate.of(2026,10,15),palette=0,startDate=LocalDate.of(2026,5,1))
        val w=189f;val h=87f
        for(font in NumberFont.entries) {
            val cfg=WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.EVENT,numberFont=font)
            val plan=WidgetRenderer.plan(listOf(event),w,h,cfg,context)
            val layout=WidgetRenderer.slotLayout(plan.slots.single(),plan,w,h,clock=clock,numberFont=font)
            val num=layout.regions.first { it.accent }
            assertTrue("$font left >= 0",num.bounds.left>=0f)
            assertTrue("$font right <= $w",num.bounds.right<=w+0.5f)
            assertTrue("$font top >= 0",num.bounds.top>=0f)
            assertTrue("$font bottom <= $h",num.bounds.bottom<=h+0.5f)
            val tp=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=num.size;typeface=WidgetRenderer.numberTypeface(font) }
            assertTrue("$font text must fit width (${tp.measureText(num.text)} <= ${num.bounds.width()})",
                tp.measureText(num.text)<=num.bounds.width()+1f)
            val bmp=WidgetRenderer.render(listOf(event),w,h,cfg,context,clock=clock)
            savePng("font-${font.name.lowercase()}.png",bmp)
        }
    }

    @Test fun harmonyTriadicSplitBlendAndNewPatternsWork() {
        val start=Color.HSVToColor(floatArrayOf(210f,0.8f,0.9f))
        val sHsv=hsvOf(start)
        assertEquals(120f,hueDiff(sHsv[0],hsvOf(ColorHarmony.end(start,ColorHarmony.Kind.TRIADIC))[0]),1f)
        assertEquals(150f,hueDiff(sHsv[0],hsvOf(ColorHarmony.end(start,ColorHarmony.Kind.SPLIT))[0]),1f)
        val mid=ColorHarmony.blend(Color.rgb(32,120,240),Color.rgb(240,80,40))
        assertNotEquals(Color.rgb(32,120,240),mid)
        assertNotEquals(Color.rgb(240,80,40),mid)

        assertEquals(19,WidgetRenderer.PATTERNS.size)
        assertEquals("Tuyết",WidgetRenderer.PATTERNS[16])
        assertEquals("Sao",WidgetRenderer.PATTERNS[17])
        assertEquals("Hoa",WidgetRenderer.PATTERNS[18])
        assertEquals(16,WidgetRenderer.themeFor("🎄"))
        assertEquals(16,WidgetRenderer.themeFor("❄"))
        assertEquals(16,WidgetRenderer.themeFor("❄️"))
        assertEquals(17,WidgetRenderer.themeFor("⭐"))
        assertEquals(18,WidgetRenderer.themeFor("🌸"))
    }

    @Test fun progressBarAndCustomThemeWithBorderRenderSamples() {
        val clock=clockAt(LocalDate.of(2026,6,15))
        val e1=Event(1,"Tết Nguyên Đán",LocalDate.of(2026,7,5),palette=13,startDate=LocalDate.of(2026,5,25),gradientStyle=GradientStyle.AURORA)
        val e2=Event(2,"Sinh nhật",LocalDate.of(2026,7,20),palette=14,startDate=LocalDate.of(2026,6,1))
        val e3=Event(3,"Du lịch",LocalDate.of(2026,8,1),palette=16,startDate=LocalDate.of(2026,6,1))

        savePng("progressbar-single.png",WidgetRenderer.render(listOf(e1),170f,170f,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.EVENT,progressBar=ProgressStyle.BAR),context,clock=clock))
        savePng("progressbar-hero.png",WidgetRenderer.render(listOf(e1,e2,e3),290f,158f,WidgetConfig(style=WidgetStyle.HERO,theme=WidgetTheme.DARK,progressBar=ProgressStyle.BAR),context,clock=clock))
        savePng("progressbar-ring.png",WidgetRenderer.render(listOf(e1),244f,179f,WidgetConfig(style=WidgetStyle.RING,theme=WidgetTheme.EVENT,progressBar=ProgressStyle.BAR),context,clock=clock))

        val customDark=WidgetRenderer.render(listOf(e1),244f,179f,
            WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.CUSTOM,bgColor=Color.rgb(24,36,64),bgOpacity=85,border=WidgetBorder.THIN,numberFont=NumberFont.SERIF,progressBar=ProgressStyle.BAR),
            context,clock=clock)
        val customLight=WidgetRenderer.render(listOf(e1),244f,179f,
            WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.CUSTOM,bgColor=Color.rgb(245,239,230),bgOpacity=90,border=WidgetBorder.THIN,numberFont=NumberFont.MONO,progressBar=ProgressStyle.BAR),
            context,clock=clock)
        savePng("custom-border-dark.png",customDark)
        savePng("custom-border-light.png",customLight)

        // Verify bgOpacity reduces alpha on custom background corners/interior
        val transparentBg=WidgetRenderer.render(listOf(e1),170f,170f,
            WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.CUSTOM,bgColor=Color.rgb(24,36,64),bgOpacity=50),context,clock=clock)
        val samplePixel=transparentBg.getPixel(transparentBg.width-20,20)
        assertTrue("Expected translucent pixel alpha ~128, got ${Color.alpha(samplePixel)}",Color.alpha(samplePixel) in 110..145)
    }
}

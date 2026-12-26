package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import org.json.JSONObject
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
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.Duration
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorsAndGradientTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun rowText(view:View)=when(view) { is Button -> view.text.toString();is LineRow -> if(view.value.isBlank()) view.title else "${view.title}\n${view.value}";else -> "" }
    private fun button(root:View,prefix:String)=views(root).first { (it is Button || it is LineRow) && rowText(it).startsWith(prefix) }
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350)) }
    private fun hueDiff(a:Float,b:Float):Float { val d=abs(a-b)%360f;return if(d>180f) 360f-d else d }
    private fun hsvOf(color:Int)=FloatArray(3).also { Color.colorToHSV(color,it) }

    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();Lang.load(context) }

    @Test fun legacyFormatKeepsOldPaletteColorsAndDefaultsToDiagonal() {
        val expectedOld=listOf(
            Color.rgb(64,156,255) to Color.rgb(88,86,214),
            Color.rgb(70,200,110) to Color.rgb(64,200,224),
            Color.rgb(232,48,92) to Color.rgb(240,72,58),
            Color.rgb(112,134,255) to Color.rgb(176,92,240),
            Color.rgb(240,82,40) to Color.rgb(250,186,56),
            Color.rgb(58,58,64) to Color.rgb(28,28,32)
        )
        assertEquals(24,WidgetRenderer.palettes.size)
        for(i in 0..5) {
            val legacy=JSONObject("""{"id":${i+1},"title":"Cũ $i","date":"2026-12-25","palette":$i}""")
            val decoded=EventCodec.decode(legacy)
            assertEquals(i,decoded.palette)
            assertEquals(GradientStyle.DIAGONAL,decoded.gradientStyle)
            assertEquals(expectedOld[i],WidgetRenderer.colors(decoded))
        }
    }

    @Test fun newPalettesAndGradientStylesSurviveCodecAndStore() {
        val store=EventStore(context)
        val styles=GradientStyle.entries
        for(palette in 6..11) {
            val style=styles[(palette-6)%styles.size]
            val event=Event(0,"Màu $palette",LocalDate.now().plusDays(10),palette=palette,gradientStyle=style)
            val decoded=EventCodec.decode(EventCodec.encode(event))
            assertEquals(palette,decoded.palette)
            assertEquals(style,decoded.gradientStyle)
            val saved=store.save(event)
            val reloaded=store.events().first { it.id==saved.id }
            assertEquals(palette,reloaded.palette)
            assertEquals(style,reloaded.gradientStyle)
        }
    }

    @Test fun colorHarmonyComputesAnalogousComplementaryMonochromeAndRandom() {
        val start=Color.HSVToColor(floatArrayOf(210f,0.8f,0.9f))
        val sHsv=hsvOf(start)

        val analogous=hsvOf(ColorHarmony.end(start,ColorHarmony.Kind.ANALOGOUS))
        assertEquals(30f,hueDiff(sHsv[0],analogous[0]),1f)

        val wrapStart=Color.HSVToColor(floatArrayOf(350f,0.8f,0.9f))
        val wrapEnd=hsvOf(ColorHarmony.end(wrapStart,ColorHarmony.Kind.ANALOGOUS))
        assertEquals(20f,wrapEnd[0],1f)

        val comp=hsvOf(ColorHarmony.end(start,ColorHarmony.Kind.COMPLEMENTARY))
        assertEquals(180f,hueDiff(sHsv[0],comp[0]),1f)
        assertEquals(sHsv[1]*0.85f,comp[1],0.02f)

        val mono=hsvOf(ColorHarmony.end(start,ColorHarmony.Kind.MONOCHROME))
        assertEquals(0f,hueDiff(sHsv[0],mono[0]),1f)
        assertTrue("Expected darker value: ${mono[2]} < ${sHsv[2]}",mono[2]<sHsv[2])
        assertEquals(sHsv[2]*0.7f,mono[2],0.02f)

        val rng=Random(42)
        repeat(20) {
            val (rs,re)=ColorHarmony.random(rng)
            val rh=hsvOf(rs)
            assertTrue("S out of range: ${rh[1]}",rh[1] in 0.53f..0.87f)
            assertTrue("V out of range: ${rh[2]}",rh[2] in 0.73f..0.97f)
            assertTrue(ColorHarmony.Kind.entries.any { ColorHarmony.end(rs,it)==re })
        }
    }

    @Test fun solidGradientDrawsUniformColorInOppositeCornersAndAllStylesDiffer() {
        val base=Event(1,"Tết",LocalDate.now().plusDays(12),colorStart=Color.rgb(32,120,240),colorEnd=Color.rgb(240,80,40),gradientStyle=GradientStyle.SOLID)
        val solid=WidgetRenderer.render(listOf(base),170f,170f,WidgetConfig(theme=WidgetTheme.EVENT),context)
        val topRight=solid.getPixel(solid.width-24,24)
        val bottomLeft=solid.getPixel(24,solid.height-24)
        val topLeft=solid.getPixel(24,24)
        val bottomRight=solid.getPixel(solid.width-24,solid.height-24)
        assertEquals(base.colorStart!!,topRight)
        assertEquals(topRight,bottomLeft)
        assertEquals(topLeft,bottomRight)

        val dir=File(System.getenv("TEMP") ?: System.getProperty("java.io.tmpdir"),"ngayden-0.8.0-H-colors").apply { mkdirs() }
        val renders=GradientStyle.entries.map { style ->
            val bmp=WidgetRenderer.render(listOf(base.copy(gradientStyle=style)),170f,170f,WidgetConfig(theme=WidgetTheme.EVENT),context)
            File(dir,"widget-2x2-${style.name.lowercase()}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
            IntArray(bmp.width*bmp.height).also { bmp.getPixels(it,0,bmp.width,0,0,bmp.width,bmp.height) }.toList()
        }
        assertEquals("Every gradient style must render distinctly",GradientStyle.entries.size,renders.toSet().size)
    }

    @Test fun editorLetsUserPickNewPaletteGradientStyleHarmonyAndSavesEvidence() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            settle()
            root.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            root.layout(0,0,1179,2556)
            val bitmap=Bitmap.createBitmap(1179,2556,Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val dir=File(System.getenv("TEMP") ?: System.getProperty("java.io.tmpdir"),"ngayden-0.8.0-H-colors").apply { mkdirs() }
            File(dir,"editor-colors-after.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }

            views(root).filterIsInstance<EditText>().first().setText("Sự kiện phối màu")
            button(root,"Rừng").performClick();settle()
            views(root).first { it.tag=="editor_color_custom" }.performClick();settle()
            button(ShadowDialog.getLatestDialog().window!!.decorView,"Kiểu chuyển màu").performClick();settle()
            button(ShadowDialog.getLatestDialog().window!!.decorView,"Toả tròn").performClick();settle()

            views(root).first { it.tag=="editor_color_custom" }.performClick();settle()
            button(ShadowDialog.getLatestDialog().window!!.decorView,"Phối màu").performClick();settle()
            button(ShadowDialog.getLatestDialog().window!!.decorView,"Tương đồng").performClick();settle()
            views(root).first { it.tag=="editor_save" }.performClick()

            val saved=EventStore(context).events().first { it.title=="Sự kiện phối màu" }
            assertEquals(10,saved.palette)
            assertEquals(GradientStyle.RADIAL,saved.gradientStyle)
            val forestStart=WidgetRenderer.palettes[10].start
            assertEquals(forestStart,saved.colorStart)
            assertEquals(ColorHarmony.end(forestStart,ColorHarmony.Kind.ANALOGOUS),saved.colorEnd)
        }
    }

    @Test fun defaultInkTurnsDarkOnlyOnVeryLightFills() {
        val today=LocalDate.now()
        fun ink(e:Event)=WidgetRenderer.colors(e).let { (s,t) -> WidgetRenderer.eventInk(e,s,t) }
        // The six original palettes keep white text, so existing widgets look the same.
        for(p in 0..5) assertEquals("palette $p",Color.WHITE,ink(Event(1,"A",today,palette=p)))
        for(p in listOf(7,8)) assertNotEquals("palette $p",Color.WHITE,ink(Event(1,"A",today,palette=p)))
        val pale=Event(1,"A",today,colorStart=Color.rgb(255,245,200),colorEnd=Color.rgb(40,40,120),gradientStyle=GradientStyle.SOLID)
        assertNotEquals(Color.WHITE,ink(pale))
        assertEquals(Color.WHITE,ink(pale.copy(gradientStyle=GradientStyle.DIAGONAL,colorStart=Color.rgb(40,40,120))))
        assertEquals(Color.RED,ink(Event(1,"A",today,palette=7,textColor=Color.RED)))
    }

    private fun paletteDistance(a:WidgetRenderer.Palette,b:WidgetRenderer.Palette):Double {
        val v=intArrayOf(
            Color.red(a.start)-Color.red(b.start),Color.green(a.start)-Color.green(b.start),Color.blue(a.start)-Color.blue(b.start),
            Color.red(a.end)-Color.red(b.end),Color.green(a.end)-Color.green(b.end),Color.blue(a.end)-Color.blue(b.end)
        )
        return sqrt(v.sumOf { (it*it).toDouble() })
    }

    @Test fun paletteCatalogPreservesOldNamesAndSeparatesVisibleSwatches() {
        val expectedOldNames=listOf(
            "Đại dương","Ngọc lam","Hoàng hôn","Tử đinh hương","Hổ phách","Đêm",
            "Đào","Bạc hà","Bầu trời","Hồng phấn","Rừng","Than chì",
            "Kem nâu","Cực quang","Neon","Oải hương","Đất nung","Rêu","Mận","Băng"
        )
        assertEquals(24,WidgetRenderer.palettes.size)
        assertEquals(expectedOldNames,WidgetRenderer.palettes.take(20).map { it.name })
        assertEquals(listOf("Nắng","Biển sâu","Chanh","Bình minh"),WidgetRenderer.palettes.drop(20).map { it.name })
        assertEquals(setOf(7,9,11),WidgetRenderer.HIDDEN_PALETTES)

        val visible=WidgetRenderer.palettes.indices.filter { it !in WidgetRenderer.HIDDEN_PALETTES }
        for(i in visible.indices) {
            for(j in i+1 until visible.size) {
                val a=WidgetRenderer.palettes[visible[i]];val b=WidgetRenderer.palettes[visible[j]]
                val d=paletteDistance(a,b)
                assertTrue("Visible palettes ${visible[i]} (${a.name}) and ${visible[j]} (${b.name}) too close: $d",d>=65.0)
            }
        }
        for((kept,hidden) in listOf(6 to 9,5 to 11,1 to 7)) {
            val d=paletteDistance(WidgetRenderer.palettes[kept],WidgetRenderer.palettes[hidden])
            assertTrue("Hidden pair ($kept, $hidden) expected < 65, got $d",d<65.0)
        }
    }

    @Test fun editorShowsHorizontalSwatchStripHidingDuplicatesAndRevealingSelected() {
        fun swatchScroll(root:View)=views(root).filterIsInstance<HorizontalScrollView>().first { sv ->
            views(sv).filterIsInstance<Button>().any { it.contentDescription=="Đại dương" }
        }
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            val scroll=swatchScroll(root)
            assertFalse(scroll.isHorizontalScrollBarEnabled)
            val swatches=views(scroll).filterIsInstance<Button>()
            assertEquals(EventEditorActivity.FEATURED_PALETTES.size,swatches.size)
            val names=swatches.map { it.contentDescription.toString() }
            assertFalse("Bạc hà" in names);assertFalse("Hồng phấn" in names);assertFalse("Than chì" in names)
            assertTrue("Đại dương" in names);assertTrue("Rừng" in names);assertTrue("Bình minh" in names)
        }

        val store=EventStore(context)
        val hiddenEvent=store.save(Event(0,"Màu ẩn",LocalDate.now().plusDays(5),palette=7))
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent().putExtra("event_id",hiddenEvent.id)).setup().use { controller ->
            val scroll=swatchScroll(controller.get().window.decorView)
            val swatches=views(scroll).filterIsInstance<Button>()
            assertEquals(EventEditorActivity.FEATURED_PALETTES.size+1,swatches.size)
            val mint=swatches.first { it.contentDescription=="Bạc hà" }
            assertTrue(mint.isSelected)
        }

        val farEvent=store.save(Event(0,"Màu cuối",LocalDate.now().plusDays(5),palette=22))
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent().putExtra("event_id",farEvent.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            root.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            root.layout(0,0,1179,2556)
            settle()
            val scroll=swatchScroll(root)
            assertTrue("Expected horizontal strip to auto-scroll to far selected swatch, scrollX=${scroll.scrollX}",scroll.scrollX>0)
        }
    }
}

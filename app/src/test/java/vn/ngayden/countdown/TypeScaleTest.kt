package vn.ngayden.countdown

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Text sizes scale proportionally with reported widgetHeight so ColorOS per-size scaling produces uniform on-screen sp. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypeScaleTest {
    private val context=RuntimeEnvironment.getApplication()
    private val today=LocalDate.now()
    private val events=listOf(Event(1,"Chuyến đi",today.plusDays(2),palette=0),Event(2,"Sinh nhật",today.plusDays(6),palette=1),
        Event(3,"Hẹn bạn",today.plusDays(9),palette=2),Event(4,"Hạn nộp",today.plusDays(14),palette=3))

    @Test fun counterStaysWithinRoleCapAndSmallTextFollowsProportionalScale() {
        val cases=listOf(Event(5,"Tết",today,palette=3),Event(6,"Chuyến đi",today.plusDays(12),palette=0),
            Event(7,"Tết",today,palette=3,display=DisplayMode.LIVE))
        for(event in cases) for((w,h) in listOf(128f to 128f,170f to 170f,230f to 230f,300f to 160f)) {
            val regions=WidgetRenderer.contentLayout(event,w,h,liveSeconds=true).regions
            val title=regions.first { it.strong && !it.accent }
            val expectedTitle=(0.105f*h).coerceIn(13f,19f)
            assertTrue("$w×$h title ${title.size} outside 12..$expectedTitle sp",title.size in 12f..expectedTitle+.01f)
            val maxRatio=if(h>=140f) 3.1f else 2.4f
            regions.filter { it.accent }.forEach {
                assertTrue("$w×$h ${event.title}: counter ${it.size} > ${maxRatio}× title ${title.size}",it.size<=title.size*maxRatio+.01f)
            }
            val expectedSecondary=maxOf(12f,title.size*.86f)
            regions.filter { it.secondary }.forEach {
                assertTrue("$w×$h: '${it.text}' ${it.size} outside 12..$expectedSecondary sp",it.size in 12f..expectedSecondary+.01f)
            }
        }
    }

    @Test fun colorOsFourSizesKeepEffectiveTitleUniform() {
        val clock=Clock.fixed(Instant.parse("2026-12-08T08:46:00Z"),ZoneOffset.UTC)
        val single=Event(1,"Lương Về",LocalDate.parse("2026-12-09"),time=LocalTime.of(0,0),palette=0,icon="💰",showDate=true)
        // Measured on OPPO Find X9 Pro (ColorOS 17.0.1, 5-col grid): reported dp and launcher scale factor.
        val colorOsSizes=listOf(
            Triple("2x2",129f to 147f,1.00f),
            Triple("3x2",244f to 179f,0.79f),
            Triple("4x2",290f to 158f,0.90f),
            Triple("5x2",416f to 179f,0.80f)
        )
        for((label,dims,scale) in colorOsSizes) {
            val (w,h)=dims
            val layout=WidgetRenderer.contentLayout(single,w,h,minText=WidgetRenderer.minTextSize(context),clock=clock)
            val title=layout.regions.first { it.text==single.title && it.strong && !it.accent }
            val effective=title.size*scale
            assertTrue("$label (${w.toInt()}×${h.toInt()}): title ${title.size} × $scale = $effective sp outside 15 ± 0.8 sp",
                effective in 14.2f..15.8f)
        }
    }

    @Test fun gridSharesNumberTitleAndUnitSizeAcrossCells() {
        val clock=Clock.fixed(Instant.parse("2026-12-08T08:46:00Z"),ZoneOffset.UTC)
        val mixed=listOf(
            Event(1,"Lương Về",LocalDate.parse("2026-12-09"),time=LocalTime.of(0,0),palette=0,icon="💰",showDate=true),
            Event(2,"Sinh nhật",LocalDate.parse("2026-12-22"),display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS),palette=1,showDate=true),
            Event(3,"Chuyến đi",LocalDate.parse("2026-12-22"),display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS),palette=2,showDate=true),
            Event(4,"Hạn nộp",LocalDate.parse("2026-12-22"),display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS),palette=3,showDate=true)
        )
        assertEquals(listOf("15","14"),Countdown.components(mixed[0],clock,seconds=false).map { it.text })
        assertEquals(listOf("2"),Countdown.components(mixed[1],clock,seconds=false).map { it.text })

        val minText=WidgetRenderer.minTextSize(context)
        val plan=WidgetRenderer.plan(mixed,244f,179f,WidgetConfig(style=WidgetStyle.GRID,theme=WidgetTheme.DARK),context)
        assertEquals(WidgetStyle.GRID,plan.style)
        assertEquals(4,plan.slots.size)
        val layouts=plan.slots.map { WidgetRenderer.slotLayout(it,plan,244f,179f,minText=minText,clock=clock) }
        val numberSizes=layouts.map { it.regions.first { r -> r.accent }.size }
        val titleSizes=layouts.map { it.regions.first { r -> r.strong && !r.accent }.size }
        val labelSizes=layouts.map { it.labelSize!! }
        assertTrue("All 4 GRID cells must share one numberSize: $numberSizes",numberSizes.max()-numberSizes.min()<=.01f)
        assertTrue("All 4 GRID cells must share one titleSize: $titleSizes",titleSizes.max()-titleSizes.min()<=.01f)
        assertTrue("All 4 GRID cells must share one labelSize: $labelSizes",labelSizes.max()-labelSizes.min()<=.01f)
        // Also verify every individual accent region in every cell matches the shared numberSize.
        layouts.forEach { layout ->
            layout.regions.filter { it.accent }.forEach { r ->
                assertEquals(numberSizes.first(),r.size,.01f)
            }
        }

        // PAIR and HERO secondary slots also share scales across peer slots.
        val pairPlan=WidgetRenderer.plan(mixed.take(2),244f,179f,WidgetConfig(style=WidgetStyle.PAIR,theme=WidgetTheme.DARK),context)
        val pairNums=pairPlan.slots.map { WidgetRenderer.slotLayout(it,pairPlan,244f,179f,minText=minText,clock=clock).numberSize!! }
        assertEquals(pairNums[0],pairNums[1],.01f)

        val heroPlan=WidgetRenderer.plan(mixed,320f,179f,WidgetConfig(style=WidgetStyle.HERO,theme=WidgetTheme.DARK),context)
        val heroSecondaryNums=heroPlan.slots.drop(1).map { WidgetRenderer.slotLayout(it,heroPlan,320f,179f,minText=minText,clock=clock).numberSize!! }
        assertTrue("HERO secondary slots must share numberSize: $heroSecondaryNums",heroSecondaryNums.max()-heroSecondaryNums.min()<=.01f)
    }

    @Test fun multiEventCellsKeepProportionalCapsAcrossPairGridAndList() {
        val target=events[1] // "Sinh nhật", 6 days
        val sample=listOf(target,events[0],events[2],events[3])
        val configs=listOf(
            Triple("PAIR 300×101",WidgetStyle.PAIR,300f to 101f),
            Triple("GRID 272×128",WidgetStyle.GRID,272f to 128f),
            Triple("LIST 286×437",WidgetStyle.LIST,286f to 437f),
            Triple("PAIR 300×160",WidgetStyle.PAIR,300f to 160f),
            Triple("GRID 300×300",WidgetStyle.GRID,300f to 300f)
        )
        for((label,style,dims) in configs) {
            val (w,h)=dims
            val plan=WidgetRenderer.plan(sample,w,h,WidgetConfig(style=style,theme=WidgetTheme.DARK),context)
            val expectedBase=(0.105f*h).coerceIn(13f,19f)
            val layouts=plan.slots.map { WidgetRenderer.slotLayout(it,plan,w,h,minText=WidgetRenderer.minTextSize(context)) }
            layouts.forEach { layout ->
                val title=layout.regions.first { it.strong && !it.accent }
                assertTrue("$label title ${title.size} > $expectedBase",title.size<=expectedBase+.01f)
                layout.regions.filter { it.accent }.forEach { num ->
                    assertTrue("$label counter ${num.size} > 2.4× title ${title.size}",num.size<=title.size*2.4f+.01f)
                }
            }
            val nums=layouts.mapNotNull { it.numberSize }
            if(style==WidgetStyle.LIST && nums.size>=2) {
                val rest=nums.drop(1)
                assertTrue("$label secondary list rows must share numberSize: $nums",rest.max()-rest.min()<=.01f)
                assertTrue("$label first row number must be 15-20% larger than rest: $nums",nums[0]/rest[0] in 1.14f..1.22f)
                val titles=layouts.map { it.titleSize }
                assertTrue("$label first row title must be 15-20% larger than rest: $titles",titles[0]/titles[1] in 1.14f..1.22f)
            } else {
                assertTrue("$label peer cells must share numberSize: $nums",nums.max()-nums.min()<=.01f)
            }
        }
    }

    @Test fun renderTypeScaleSheetAndColorOsAfterEvidence() {
        val dir=File("build/test-evidence/type-scale").apply { mkdirs() }
        fun saveTo(folder:File,name:String,b:Bitmap) { try { File(folder,name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { b.recycle() } }
        val dark=WidgetConfig(theme=WidgetTheme.DARK)
        saveTo(dir,"2x2-pair.png",WidgetRenderer.render(events,150f,150f,dark,context))
        saveTo(dir,"2x2-single.png",WidgetRenderer.render(listOf(events[1]),150f,150f,WidgetConfig(),context))
        saveTo(dir,"4x2-grid.png",WidgetRenderer.render(events,300f,150f,dark,context))
        saveTo(dir,"4x4-list.png",WidgetRenderer.render(events,300f,300f,dark,context))
        saveTo(dir,"editor-today.png",WidgetRenderer.render(listOf(Event(8,"Tết",today,palette=3)),230f,230f,WidgetConfig(),context))
        saveTo(dir,"editor-live.png",WidgetRenderer.render(listOf(Event(9,"Tết",today.plusDays(1),palette=3,display=DisplayMode.LIVE)),230f,230f,WidgetConfig(),context,liveSeconds=true))

        val clock=Clock.fixed(Instant.parse("2026-12-08T08:46:00Z"),ZoneOffset.UTC)
        val sample=listOf(
            Event(1,"Lương Về",LocalDate.parse("2026-12-09"),time=LocalTime.of(0,0),palette=0,icon="💰",showDate=true),
            Event(2,"Sinh nhật",LocalDate.parse("2026-12-22"),display=DisplayMode.WEEKS,palette=1,showDate=true),
            Event(3,"Chuyến đi",LocalDate.parse("2026-12-22"),display=DisplayMode.WEEKS,palette=2,showDate=true),
            Event(4,"Hạn nộp",LocalDate.parse("2026-12-22"),display=DisplayMode.WEEKS,palette=3,showDate=true),
            Event(5,"Về nhà",LocalDate.parse("2026-12-29"),palette=4,showDate=true),
            Event(6,"Nghỉ lễ",LocalDate.parse("2027-01-05"),palette=5,showDate=true)
        )
        val out=File(System.getenv("TEMP") ?: System.getProperty("java.io.tmpdir"),"ngayden-0.8.2-K").apply { mkdirs() }
        for((label,w,h) in listOf(Triple("2x2",129f,147f),Triple("3x2",244f,179f),Triple("4x2",290f,158f),Triple("5x2",416f,179f))) {
            saveTo(out,"after-$label-${w.toInt()}x${h.toInt()}.png",WidgetRenderer.render(sample,w,h,dark,context,clock=clock))
            saveTo(out,"after-single-$label-${w.toInt()}x${h.toInt()}.png",WidgetRenderer.render(sample.take(1),w,h,WidgetConfig(theme=WidgetTheme.EVENT),context,clock=clock))
        }
    }
}

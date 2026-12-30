package vn.ngayden.countdown

import android.content.Context
import android.content.res.Configuration
import android.app.AlarmManager
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Looper
import android.text.TextPaint
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.xmlpull.v1.XmlPullParser
import java.time.Duration
import java.time.LocalDate
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetLayoutRegressionTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()

    @Test fun smallSingleWidgetSeparatesUnitFromDate() {
        val event=Event(1,"Lương về",LocalDate.now().plusDays(3),display=DisplayMode.WEEKS,
            colorStart=Color.BLACK,colorEnd=Color.BLACK)
        val regions=WidgetRenderer.contentLayout(event,128f,88f).regions
        val date=regions.single { it.text==WidgetRenderer.widgetDate(event) }
        val units=regions.filter { it.text in listOf("tuần","ngày") }
        assertEquals(2,units.size)
        assertTrue(units.all { date.bounds.top-it.bounds.bottom>=8f })
    }

    @Test fun multiPhotoCannotPaintSquareOuterCorners() {
        val file=PhotoStorage.file(context,"widget-regression.jpg")!!
        file.parentFile!!.mkdirs()
        Bitmap.createBitmap(30,30,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            .let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG,95,it) } }
        val events=listOf(
            Event(1,"Lương về",LocalDate.now().plusDays(3),pattern=2),
            Event(2,"Ảnh",LocalDate.now().plusDays(14),photo=file.name,pattern=1))
        val bitmap=WidgetRenderer.render(events,160f,180f,WidgetConfig(style=WidgetStyle.LIST),context)
        assertEquals("Shared surface must clip the lower left photo",0,Color.alpha(bitmap.getPixel(0,bitmap.height-1)))
        assertEquals("Shared surface must clip the lower right photo",0,Color.alpha(bitmap.getPixel(bitmap.width-1,bitmap.height-1)))
        val pixel=bitmap.getPixel(bitmap.width/2,bitmap.height-10)
        assertTrue("A photo belongs to the single event presentation, not a multi card background",Color.red(pixel)<80)
    }

    @Test fun sharedWidgetCountersMaintainContrastOnBothSurfaces() {
        for(surface in listOf(Color.rgb(235,244,250),Color.BLACK)) {
            val background=Color.luminance(surface)
            for(color in listOf(Color.BLACK,Color.WHITE,Color.rgb(54,27,126),Color.YELLOW)) {
                val accent=Color.luminance(WidgetRenderer.accessibleAccent(color,surface))
                val contrast=(maxOf(accent,background)+.05f)/(minOf(accent,background)+.05f)
                assertTrue("Contrast was ${contrast} against ${surface}",contrast>=4.5f)
            }
        }
    }

    @Test fun liveAndIndependentUnitsKeepTheirValuesAndLabelsInsideDisjointRegions() {
        val base=Event(1,"Một sự kiện tên dài cần giữ ngày và các đơn vị",LocalDate.now().plusYears(4).plusDays(4))
        val events=listOf(base.copy(display=DisplayMode.LIVE),base.copy(display=DisplayMode.WEEKS),base.copy(display=DisplayMode.YEARS),
            base.copy(display=DisplayMode.CUSTOM,units=CountUnit.entries.toSet()))
        for(event in events) for((w,h) in listOf(128f to 88f,128f to 128f,300f to 160f,360f to 120f,128f to 56f)) {
            // The renderer reads the clock itself; redo the pair if a second ticked in between.
            var layout:WidgetRenderer.ContentLayout;var components:List<CountComponent>
            do {
                val before=Countdown.components(event,seconds=true)
                layout=WidgetRenderer.contentLayout(event,w,h,liveSeconds=true)
                components=Countdown.components(event,seconds=true)
            } while(before!=components)
            val shownValues=layout.regions.filter { it.accent }.map { it.text }
            assertTrue("$w × $h: must render at least one counter value",shownValues.isNotEmpty())
            assertEquals("$w × $h: rendered values must keep primary unit order",
                components.take(shownValues.size).map { it.text },shownValues)
            if(w>=300f) assertEquals("$w × $h: roomy card keeps all units",components.size,shownValues.size)
            components.take(shownValues.size).forEach { component ->
                assertTrue("$w × $h: missing label ${component.label}",layout.regions.any { it.text==component.label })
            }
            for((i,a) in layout.regions.withIndex()) {
                assertTrue("$w × $h: ${a.text} size ${a.size} below minimum",a.size>=WidgetRenderer.MIN_TEXT_SP || a.accent)
                assertTrue("$w × $h: ${a.text} outside host",a.bounds.left>=0 && a.bounds.top>=0 && a.bounds.right<=w && a.bounds.bottom<=h)
                layout.regions.drop(i+1).forEach { b ->
                    assertFalse("$w × $h: ${a.text} intersects ${b.text}",RectF.intersects(a.bounds,b.bounds))
                }
                if(a.accent) {
                    val paint=TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize=a.size;typeface=WidgetRenderer.numberTypeface(NumberFont.DEFAULT) }
                    assertTrue("$w × $h: ${a.text} must fit in ${a.bounds.width()} dp",paint.measureText(a.text)<=a.bounds.width()+.1f)
                }
            }
        }
    }

    @Test fun heroRowsStayCompactAndEightPresetsProduceRoundedBoundedEvidence() {
        val events=listOf(
            Event(1,"Đóng tiền Shopee",LocalDate.now(),palette=2,icon="🎮"),
            Event(2,"Nhận lương Eyyy",LocalDate.now().plusDays(3),palette=1),
            Event(3,"Đóng tiền điện thoại",LocalDate.now().plusDays(8),palette=0),
            Event(4,"Chuyến đi",LocalDate.now().plusDays(14),palette=3,display=DisplayMode.LIVE))
        for(h in listOf(128f,300f,600f)) {
            val slots=WidgetRenderer.slots(events,320f,h,WidgetStyle.HERO)
            assertEquals(WidgetRenderer.Role.FEATURE,slots.first().role)
            assertTrue(slots.drop(1).all { it.role==WidgetRenderer.Role.COMPACT })
            slots.drop(1).forEach { slot ->
                val title=WidgetRenderer.contentLayout(slot.event,slot.w,slot.h,slot.role).regions.first()
                assertTrue("Compact rows retain meaningful title width",title.bounds.width()>=50)
            }
        }
        val two=WidgetRenderer.slots(events.take(2),320f,160f,WidgetStyle.AUTO)
        assertEquals(2,two.size);assertEquals(160f,two[0].w);assertEquals(160f,two[1].x)
        val directory=File("build/test-evidence/widget-parity").apply { mkdirs() }
        val sizes=WidgetPreset.days.map { "${it.columns}x${it.rows}" to SizeF(it.columns*72f-16,it.rows*72f-16) }+
            listOf("oppo-small" to SizeF(128f,88f),"oppo-wide" to SizeF(360f,120f),"reference" to SizeF(340f,160f))
        sizes.forEach { (name,size) ->
            val bitmap=WidgetRenderer.render(events,size.width,size.height,context=context)
            assertTrue(bitmap.width.toLong()*bitmap.height<=WidgetRenderer.MAX_BITMAP_PIXELS)
            assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
            assertEquals(0,Color.alpha(bitmap.getPixel(bitmap.width-1,bitmap.height-1)))
            File(directory,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }

    @Test fun suppliedHostSizesArePreservedAndMinMaxFallbackProvidesResponsiveCandidates() {
        val supplied=ArrayList((0..6).map { SizeF(120f+it*20,80f+it*10) })
        val options=Bundle().apply { putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,supplied) }
        assertEquals(supplied,WidgetEngine.sizes(options,WidgetPreset.SQUARE))
        val minMax=Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,128);putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,200)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,240);putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,100)
        }
        assertEquals(
            listOf(SizeF(128f,100f),SizeF(128f,200f),SizeF(240f,100f),SizeF(240f,200f)),
            WidgetEngine.sizes(minMax,WidgetPreset.SQUARE)
        )
        val dedup=Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,320);putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,320)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,101);putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,140)
        }
        assertEquals(listOf(SizeF(320f,101f),SizeF(320f,140f)),WidgetEngine.sizes(dedup,WidgetPreset.BAR))
        val manager=AppWidgetManager.getInstance(context)
        val id=shadowOf(manager).createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        manager.updateAppWidgetOptions(id,minMax)
        assertEquals(SizeF(128f,100f),WidgetEngine.currentSize(context,id,WidgetPreset.SQUARE))
        assertEquals(WidgetRenderer.normalizeSize(40f,30f),WidgetRenderer.slots(listOf(Event(1,"x",LocalDate.now())),40f,30f,WidgetStyle.SINGLE).single().let { SizeF(it.w,it.h) })
    }

    @Test fun automaticLayoutChangesWithAvailableSpace() {
        val events=(1L..12).map { Event(it,"Sự kiện $it",LocalDate.now().plusDays(it)) }
        assertEquals(WidgetStyle.SINGLE,WidgetRenderer.plan(events,128f,56f,WidgetStyle.AUTO).style)
        assertEquals(WidgetStyle.SINGLE,WidgetRenderer.plan(events,128f,128f,WidgetStyle.AUTO).style)
        for((width,height) in listOf(150f to 128f,214f to 96f)) {
            val pair=WidgetRenderer.plan(events,width,height,WidgetStyle.AUTO)
            assertEquals(WidgetStyle.PAIR,pair.style)
            assertEquals(events.take(2),pair.slots.map { it.event })
            assertEquals(width/2,pair.slots.last().x)
            assertEquals(0f,pair.slots.last().y)
        }
        for((width,height) in listOf(200f to 128f,150f to 146f,214f to 155f,200f to 200f)) {
            val grid=WidgetRenderer.plan(events,width,height,WidgetStyle.AUTO)
            assertEquals(WidgetStyle.GRID,grid.style)
            assertEquals(events.take(4),grid.slots.map { it.event })
            assertTrue(grid.slots.all { it.h>=62f && it.y+it.h<=(grid.footer?.top ?: height) })
        }
        for(width in listOf(128f,214f,290f)) {
            val list=WidgetRenderer.plan(events,width,272f,WidgetStyle.AUTO)
            assertEquals(WidgetStyle.LIST,list.style)
            assertTrue(list.count>=5)
            assertTrue(list.slots.all { it.x==0f && it.role==WidgetRenderer.Role.COMPACT })
        }
        assertEquals(WidgetStyle.SINGLE,WidgetRenderer.plan(events,110f,50f,WidgetStyle.AUTO).style)
        assertEquals(WidgetStyle.SINGLE,WidgetRenderer.plan(events.take(1),214f,155f,WidgetStyle.AUTO).style)
        assertEquals(WidgetStyle.HERO,WidgetRenderer.plan(events,214f,155f,WidgetStyle.HERO).style)
        val gridTitle=WidgetRenderer.contentLayout(
            events.first().copy(title="Hạn nộp",date=LocalDate.now().plusDays(14)),100f,64f
        ).regions.first()
        val titleLayout=WidgetRenderer.titleStaticLayout(gridTitle.text,gridTitle.size,gridTitle.bounds.width(),gridTitle.lines,gridTitle.tight)
        assertEquals(0,titleLayout.getEllipsisCount(titleLayout.lineCount-1))
    }

    @Test fun automaticWidgetShowsTheNextOccurrencesEvenWithOlderManualOrder() {
        val store=EventStore(context)
        val today=LocalDate.now()
        fun save(title:String,days:Long)=store.save(Event(0,title,today.plusDays(days)))
        val late=save("Tháng sau",30)
        val yesterday=save("Hôm qua",-1)
        // Days, not the automatic clock: a ticking second would race the description check below.
        val soon=store.save(Event(0,"Ngày mai",today.plusDays(1),display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS)))
        val current=save("Hôm nay",0)
        val recurring=store.save(Event(0,"Lặp mỗi tuần",today.minusDays(5),repeat=RepeatUnit.WEEKS))
        val extra=store.save(Event(0,"Có ngày bổ sung",today.plusDays(40),extraDates=listOf(today.plusDays(3))))
        val older=save("Tháng trước",-30)
        val original=listOf(late,yesterday,older,extra,soon,recurring,current)
        val expected=listOf(current,soon,recurring,extra,late,yesterday,older).map { it.id }
        val config=WidgetConfig(original.map { it.id },WidgetStyle.AUTO,chronological=false)
        val manager=AppWidgetManager.getInstance(context)
        val host=shadowOf(manager)
        val id=host.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setConfig(id,config)
        assertEquals(expected,store.selectedEvents(id).map { it.id })
        for((size,count) in listOf(SizeF(214f,96f) to 2,SizeF(214f,155f) to 4)) {
            val options=Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(size))
            }
            Widget2x2().onAppWidgetOptionsChanged(context,manager,id,options)
            val rows=host.getViewFor(id).findViewById<ViewGroup>(R.id.widget_rows)
            assertEquals(count+(if(size.height>=146f) 1 else 0),rows.childCount)
            val descriptions=(0 until count).map { rows.getChildAt(it).findViewById<ImageView>(R.id.widget_cell_image).contentDescription }
            assertEquals(listOf(current,soon,recurring,extra).take(count).map { Countdown.describe(it) },descriptions)
        }
        store.setConfig(id,config.copy(style=WidgetStyle.PAIR))
        assertEquals(config.ids,store.selectedEvents(id).map { it.id })
    }

    @Test fun rendersLauncherPreviewSamplesAtAllEightSizes() {
        val today=LocalDate.now()
        val events=listOf("Chuyến đi","Sinh nhật","Hẹn bạn","Hạn nộp","Về nhà","Nghỉ lễ")
            .zip(listOf(2L,6L,9L,14L,21L,30L))
            .mapIndexed { index,(title,days) -> Event(index.toLong(),title,today.plusDays(days),palette=index) }
        val directory=File("build/test-evidence/widget-picker").apply { mkdirs() }
        for(preset in WidgetPreset.days) {
            val size=WidgetEngine.sizes(Bundle(),preset).single()
            val bitmap=WidgetRenderer.render(events,size.width,size.height,WidgetConfig(theme=WidgetTheme.NIGHT),context)
            assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
            val file=File(directory,"widget_preview_${preset.columns}x${preset.rows}.png")
            try {
                assertTrue(file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) })
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test fun allWidgetProvidersExposeTheirOwnPickerPreview() {
        val manager=context.packageManager
        val previews=mutableSetOf<Int>()
        for(preset in WidgetPreset.days) {
            val receiver=manager.getReceiverInfo(ComponentName(context,preset.provider),
                PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
            receiver.loadXmlMetaData(manager,AppWidgetManager.META_DATA_APPWIDGET_PROVIDER)!!.use { xml ->
                while(xml.eventType!=XmlPullParser.START_TAG && xml.eventType!=XmlPullParser.END_DOCUMENT) xml.next()
                assertEquals(XmlPullParser.START_TAG,xml.eventType)
                assertEquals("appwidget-provider",xml.name)
                val attributes=context.obtainStyledAttributes(xml,intArrayOf(android.R.attr.previewImage,android.R.attr.previewLayout))
                val previewImage=attributes.getResourceId(0,0)
                val previewLayout=attributes.getResourceId(1,0)
                attributes.recycle()
                val name="widget_preview_${preset.columns}x${preset.rows}"
                assertNotEquals("Missing picker image for $name",0,previewImage)
                assertNotEquals("Missing picker layout for $name",0,previewLayout)
                assertTrue(previews.add(previewImage))
                assertEquals(name,context.resources.getResourceEntryName(previewImage))
                val preview=RemoteViews(context.packageName,previewLayout).apply(context,FrameLayout(context)) as ImageView
                val dimensions=WidgetEngine.sizes(Bundle(),preset).single()
                assertEquals(dimensions.width*2,preview.drawable.intrinsicWidth.toFloat())
                assertEquals(dimensions.height*2,preview.drawable.intrinsicHeight.toFloat())
            }
        }
    }

    @Test fun largeListsStayPackedAndSmallerWidgetsCanSplitWithoutChangingTheStoredLayout() {
        val events=(1..12).map { Event(it.toLong(),"Sự kiện số $it",LocalDate.now().plusDays(it.toLong())) }
        val list=WidgetRenderer.slots(events.take(3),362f,382f,WidgetStyle.LIST)
        assertEquals(listOf(0f,66f,132f),list.map { it.y }) // reference-height rows stacked from the top
        assertEquals(7,WidgetRenderer.slots(events,362f,382f,WidgetStyle.LIST).size)
        // List widgets drop emoji icons so every row title starts flush at the left margin.
        val withIconEvents=events.take(3).mapIndexed { i,e -> if(i==0) e.copy(icon="🎄") else e }
        val plainPlan=WidgetRenderer.plan(events.take(3),362f,382f,WidgetStyle.LIST)
        val iconPlan=WidgetRenderer.plan(withIconEvents,362f,382f,WidgetStyle.LIST)
        fun listTitleX(p:WidgetRenderer.Plan,idx:Int)=WidgetRenderer.slotLayout(p.slots[idx],p,362f,382f).regions.first().bounds.left
        assertEquals(listTitleX(plainPlan,0),listTitleX(iconPlan,0),.01f)
        assertEquals(listTitleX(plainPlan,1),listTitleX(iconPlan,1),.01f)
        assertTrue(WidgetRenderer.slotLayout(iconPlan.slots[0],iconPlan,362f,382f).regions.none { it.text=="🎄" })
        // The "ngày" column sits at the same x whether a row shows one unit or months + days.
        fun dayX(e:Event)=WidgetRenderer.contentLayout(e,362f,60f,WidgetRenderer.Role.COMPACT).regions.last { it.text=="ngày" }.bounds.centerX()
        assertEquals(dayX(events[1]),dayX(events[1].copy(date=LocalDate.now().plusDays(40),display=DisplayMode.MONTHS)),.5f)
        assertEquals(dayX(events[1]),dayX(events[1].copy(date=LocalDate.now().plusDays(12),display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS))),.5f)
        val pair=WidgetRenderer.slots(events,214f,72f,WidgetStyle.PAIR)
        assertEquals(2,pair.size)
        assertEquals(107f,pair.last().x)
        assertEquals(2,WidgetRenderer.slots(events,128f,56f,WidgetStyle.PAIR).size)
        val narrow=WidgetRenderer.slots(events.take(2),122f,158f,WidgetStyle.PAIR)
        assertEquals(2,narrow.size)
        assertEquals(79f,narrow.last().y)
        val grid=WidgetRenderer.slots(events.take(4),290f,158f,WidgetStyle.GRID)
        assertEquals(4,grid.size)
        assertEquals(79f,grid.last().y)
        val featured=WidgetRenderer.slots(events,122f,255f,WidgetStyle.HERO)
        assertEquals(WidgetRenderer.Role.FEATURE,featured.first().role)
        assertEquals(featured.first().h,featured[1].y)
        val feature=events.first().copy(display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS)) // one-number layout
        val medium=WidgetRenderer.contentLayout(feature,224f,158f).regions
        val tall=WidgetRenderer.contentLayout(feature,356f,382f).regions
        // Height-proportional type scale: title caps at 19 sp and tall single cards cap counter at 3.1× title.
        assertTrue(medium.single { it.accent }.size<=medium.first { it.strong && !it.accent }.size*3.1f+.01f)
        assertTrue(tall.single { it.accent }.size<=19f*3.1f+.01f)
        val tallDate=tall.single { it.text==WidgetRenderer.widgetDate(feature) }
        val tallUnit=tall.single { it.text=="ngày" }
        assertTrue(tallDate.bounds.bottom>=360f)
        assertTrue(tallDate.bounds.top-tallUnit.bounds.bottom>=8f)
        for((width,height,role) in listOf(362f to 52f,166f to 52f,145f to 136f,320f to 320f).map { (w,h) ->
            Triple(w,h,if(h==52f) WidgetRenderer.Role.COMPACT else WidgetRenderer.Role.FEATURE)
        }) {
            val ink=WidgetRenderer.contentLayout(feature,width,height,role).regions
            assertTrue(ink.all { it.bounds.left>=10f && it.bounds.right<=width-10f })
            assertTrue(ink.all { it.bounds.top>=6f && it.bounds.bottom<=height-6f })
        }
        val directory=File("build/test-evidence/widget-0.4.2").apply { mkdirs() }
        val titled=events.mapIndexed { index,event -> event.copy(
            title=listOf("Đón gia đình ở sân bay", "Hạn nộp báo cáo tổng kết dự án thiết kế", "Hoàn thành bàn giao hồ sơ")[index%3],
            palette=index%WidgetRenderer.palettes.size
        ) }
        val cases=listOf(
            Triple("list-tall",SizeF(362f,382f),WidgetStyle.LIST),
            Triple("hero-medium",SizeF(290f,158f),WidgetStyle.HERO),
            Triple("pair-medium",SizeF(290f,158f),WidgetStyle.PAIR),
            Triple("grid-medium",SizeF(290f,158f),WidgetStyle.GRID),
            Triple("pair-small",SizeF(128f,56f),WidgetStyle.PAIR),
            Triple("hero-tall",SizeF(122f,255f),WidgetStyle.HERO)
        )
        for((name,size,style) in cases) {
            val bitmap=WidgetRenderer.render(titled.take(3),size.width,size.height,WidgetConfig(style=style,theme=WidgetTheme.DARK),context)
            File(directory,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        val single=WidgetRenderer.render(titled.take(1),320f,320f,WidgetConfig(style=WidgetStyle.SINGLE),context)
        File(directory,"single-large.png").outputStream().use { single.compress(Bitmap.CompressFormat.PNG,100,it) }
        val auto=WidgetRenderer.render(titled.take(6),362f,382f,WidgetConfig(style=WidgetStyle.AUTO,theme=WidgetTheme.DARK),context)
        File(directory,"auto-expanded.png").outputStream().use { auto.compress(Bitmap.CompressFormat.PNG,100,it) }
        val three=WidgetRenderer.plan(titled.take(3),290f,250f,WidgetStyle.GRID)
        assertEquals(3,three.count)
        assertEquals(290f,three.slots.last().w)
        assertEquals(0f,three.slots.last().x)
    }

    @Test fun resizeUsesCallbackDimensionsAndKeepsVisualAndTouchTargetsInTheSameFrame() {
        val store=EventStore(context)
        val events=(1..4).map { store.save(Event(0,"Mốc $it",LocalDate.now().plusDays(it.toLong()))) }
        val manager=AppWidgetManager.getInstance(context)
        val host=shadowOf(manager)
        val id=host.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setConfig(id,WidgetConfig(events.map { it.id },WidgetStyle.PAIR,tapToConfigure=true))
        for(size in listOf(SizeF(290f,158f),SizeF(214f,72f),SizeF(122f,158f))) {
            val options=Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(size))
            }
            Widget2x2().onAppWidgetOptionsChanged(context,manager,id,options)
            val root=host.getViewFor(id)
            val content=root.findViewById<View>(R.id.widget_content)
            val density=context.resources.displayMetrics.density
            assertEquals((size.width*density).toInt(),content.layoutParams.width)
            assertEquals((size.height*density).toInt(),content.layoutParams.height)
            val px=(size.width*density).toInt()
            val py=(size.height*density).toInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(px+60,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(py+30,View.MeasureSpec.EXACTLY))
            root.layout(0,0,px+60,py+30)
            assertEquals(px,content.width)
            assertEquals(py,content.height)
            assertEquals(px,content.findViewById<View>(R.id.widget_rows).width)
            assertEquals(px,content.findViewById<View>(R.id.widget_background).width)
            root.findViewById<View>(R.id.widget_cell_image).performClick()
            val opened=shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
            assertEquals(WidgetConfigureActivity::class.java.name,opened.component?.className)
            assertEquals(id,opened.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1))
        }
        assertEquals(WidgetStyle.PAIR,store.config(id).style)
    }

    @Test fun savedSingleWidgetExpandsToListAndShrinksBackWithTheSameEvents() {
        val store=EventStore(context)
        val events=(1..10).map { store.save(Event(0,"Mốc $it",LocalDate.now().plusDays(it.toLong()))) }
        val manager=AppWidgetManager.getInstance(context)
        val host=shadowOf(manager)
        val id=host.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        val previous=EventCodec.widget(WidgetConfig(events.map { it.id },WidgetStyle.SINGLE)).apply { remove("expandToList") }
        val config=EventCodec.widget(previous)
        assertTrue(config.expandToList)
        store.setConfig(id,config)
        fun resize(width:Float,height:Float):View {
            val options=Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(SizeF(width,height)))
            }
            Widget2x2().onAppWidgetOptionsChanged(context,manager,id,options)
            return host.getViewFor(id)
        }
        assertNotNull(resize(128f,88f).findViewById<View>(R.id.widget_image))
        val expanded=resize(362f,360f).findViewById<ViewGroup>(R.id.widget_rows)
        assertEquals(8,expanded.childCount)
        // BUG-62: no gap between two rows of a list where a tap would open the widget settings.
        val tall=360f*context.resources.displayMetrics.density
        for(i in 1 until 8) assertEquals(expanded.getChildAt(i).paddingTop.toFloat(),tall-expanded.getChildAt(i-1).paddingBottom,1.5f)
        val overflow=expanded.getChildAt(7).findViewById<View>(R.id.widget_cell_image)
        assertTrue(overflow.contentDescription.startsWith("Còn 3 sự kiện"))
        overflow.performClick()
        assertEquals(MainActivity::class.java.name,shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity.component?.className)
        assertNotNull(resize(128f,88f).findViewById<View>(R.id.widget_image))
        assertEquals(config,store.config(id))
        assertEquals(WidgetStyle.LIST,WidgetRenderer.plan(events.take(2),362f,360f,WidgetStyle.AUTO).style)
        assertEquals(WidgetStyle.SINGLE,WidgetRenderer.plan(events,362f,360f,config.copy(expandToList=false)).style)
    }

    @Test fun transparentOverlaysRouteRealTouchesToEverySlotWithoutBlockingEarlierItems() {
        val store=EventStore(context)
        val events=(1..3).map { store.save(Event(0,"Touch $it",LocalDate.now().plusDays(it.toLong()))) }
        val manager=AppWidgetManager.getInstance(context);val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget4x4::class.java,R.layout.widget_countdown)
        store.setConfig(id,WidgetConfig(events.map { it.id },WidgetStyle.HERO,WidgetTheme.DARK,false))
        for((w,h) in listOf(320 to 160,320 to 300,240 to 180)) {
            Robolectric.buildActivity(Activity::class.java).setup().use { host ->
                manager.updateAppWidgetOptions(id,Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,w);putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,h)
                })
                WidgetEngine.update(context,id,WidgetPreset.DASHBOARD,"Touch regression")
                val root=shadow.getViewFor(id);val density=context.resources.displayMetrics.density
                host.get().setContentView(root)
                shadowOf(android.os.Looper.getMainLooper()).idle()
                assertTrue(root.isAttachedToWindow)
                root.measure(View.MeasureSpec.makeMeasureSpec((w*density).toInt(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec((h*density).toInt(),View.MeasureSpec.EXACTLY))
                root.layout(0,0,root.measuredWidth,root.measuredHeight)
                fun images(view:View):List<ImageView> = if(view is ViewGroup) (0 until view.childCount).flatMap { images(view.getChildAt(it)) } else if(view is ImageView && view.id==R.id.widget_cell_image) listOf(view) else emptyList()
                assertEquals(events.size,images(root).size)
                WidgetRenderer.slots(events,w.toFloat(),h.toFloat(),WidgetStyle.HERO).forEach { slot ->
                    val x=(slot.x+slot.w/2)*density;val y=(slot.y+slot.h/2)*density
                    val down=android.os.SystemClock.uptimeMillis()
                    MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,x,y,0).let { event ->
                        assertTrue(root.dispatchTouchEvent(event));event.recycle()
                    }
                    MotionEvent.obtain(down,down+20,MotionEvent.ACTION_UP,x,y,0).let { event ->
                        assertTrue(root.dispatchTouchEvent(event));event.recycle()
                    }
                    shadowOf(android.os.Looper.getMainLooper()).idle()
                    val intent=shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
                    assertNotNull("Slot ${slot.event.title} at ${w}×${h} should receive a native touch",intent)
                    assertEquals(slot.event.id,intent.getLongExtra("event_id",0))
                }
                (root.parent as ViewGroup).removeView(root)
            }
        }
    }

    @Test fun liveWidgetsScheduleAnInexactNonWakeupMinuteRefresh() {
        val clock=Clock.fixed(Instant.parse("2026-12-07T13:01:25Z"),ZoneOffset.UTC)
        val event=Event(1,"Live",LocalDate.parse("2026-12-10"),display=DisplayMode.LIVE)
        assertEquals(Instant.parse("2026-12-07T13:02:00Z").toEpochMilli(),WidgetEngine.nextRefresh(listOf(event),clock))
        assertEquals(Countdown.nextMidnight(clock),WidgetEngine.nextRefresh(listOf(event.copy(display=DisplayMode.AUTO)),clock))
        // An auto counter ticks per minute once its clock phase is near.
        assertEquals(Instant.parse("2026-12-07T13:02:00Z").toEpochMilli(),WidgetEngine.nextRefresh(listOf(event.copy(date=LocalDate.parse("2026-12-08"),display=DisplayMode.AUTO)),clock))
        assertEquals(WidgetEngine.nextRefresh(listOf(event),clock),WidgetEngine.nextRefresh(listOf(event.copy(display=DisplayMode.CUSTOM,units=setOf(CountUnit.MINUTES))),clock))
        val store=EventStore(context);val saved=store.save(event.copy(id=0))
        val manager=AppWidgetManager.getInstance(context);val id=shadowOf(manager).createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setWidget(id,saved.id);WidgetEngine.schedule(context)
        val alarm=shadowOf(context.getSystemService(AlarmManager::class.java)).nextScheduledAlarm
        assertEquals(AlarmManager.RTC,requireNotNull(alarm).type)
        assertTrue(requireNotNull(alarm).triggerAtTime<=System.currentTimeMillis()+60000)
    }

    @Test fun automaticThemeFollowsTheAppBackgroundEvenWhenThePhoneDiffers() {
        val store=EventStore(context)
        val event=Event(1,"Đỏ",LocalDate.now().plusDays(3))
        for(mode in listOf(Configuration.UI_MODE_NIGHT_NO,Configuration.UI_MODE_NIGHT_YES)) {
            val themed=context.createConfigurationContext(Configuration(context.resources.configuration).apply { uiMode=(uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode })
            for((app,theme) in listOf(AppTheme.DAWN to WidgetTheme.NIGHT,AppTheme.LIGHT to WidgetTheme.DAY,AppTheme.RAIN to WidgetTheme.RAIN)) {
                store.setAppTheme(app)
                // The sun moves with every moment, so both pictures need the same one.
                val now=Clock.fixed(Instant.now(),ZoneOffset.UTC)
                fun render(t:WidgetTheme)=WidgetRenderer.render(listOf(event),160f,160f,WidgetConfig(theme=t),themed,clock=now)
                assertTrue("$app mode=$mode",render(theme).sameAs(render(WidgetTheme.AUTO)))
            }
        }
    }

    @Test fun automaticThemeUsesDeviceAppearanceForSingleAndSharedWidgets() {
        EventStore(context).setAppTheme(AppTheme.SYSTEM)
        val events=listOf(Event(1,"Đỏ",LocalDate.now().plusDays(3)),Event(2,"Xanh",LocalDate.now().plusDays(8)))
        for((mode,theme) in listOf(Configuration.UI_MODE_NIGHT_NO to WidgetTheme.DAY,Configuration.UI_MODE_NIGHT_YES to WidgetTheme.NIGHT)) {
            val cfg=Configuration(context.resources.configuration).apply { uiMode=(uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode }
            val themed=context.createConfigurationContext(cfg)
            for(count in 1..2) {
                val now=Clock.fixed(Instant.now(),ZoneOffset.UTC)
                fun render(t:WidgetTheme)=WidgetRenderer.render(events.take(count),160f*count,160f,WidgetConfig(theme=t),themed,clock=now)
                assertTrue(render(theme).sameAs(render(WidgetTheme.AUTO)))
            }
        }
    }

    @Test fun posterClockRunsInRemoteViewsAndDisappearsAfterChangingEvent() {
        val store=EventStore(context)
        val target=java.time.ZonedDateTime.now(ZoneOffset.UTC).plusHours(17).withSecond(0).withNano(0)
        val soon=store.save(Event(0,"Đi bay",target.toLocalDate(),time=target.toLocalTime(),zoneId="UTC",liveLastDay=true))
        val later=store.save(Event(0,"Đi chơi",target.toLocalDate().plusDays(5)))
        val host=shadowOf(AppWidgetManager.getInstance(context))
        val id=host.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        fun update(vararg events:Event):android.widget.Chronometer? {
            store.setConfig(id,WidgetConfig(events.map { it.id },if(events.size==1) WidgetStyle.SINGLE else WidgetStyle.PAIR,WidgetTheme.NIGHT))
            WidgetEngine.update(context,id,WidgetPreset.SQUARE,"test",Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(SizeF(200f,128f)))
            })
            return host.getViewFor(id).findViewById(R.id.widget_clock)
        }
        for(clock in listOf(update(soon),update(soon,later))) {
            val timer=requireNotNull(clock)
            assertTrue(timer.isCountDown)
            val remaining=timer.base-android.os.SystemClock.elapsedRealtime()
            assertTrue(remaining in Duration.ofHours(16).toMillis()..Duration.ofHours(17).toMillis())
        }
        assertNull(update(later))
    }

    @Test fun posterShowsPassedAfterLocalDeadlineEvenWithZeroPolicy() {
        val clock=Clock.fixed(Instant.parse("2026-12-18T20:00:00Z"),ZoneOffset.UTC)
        val event=Event(1L,"Đi bay",LocalDate.of(2026,12,19),time=java.time.LocalTime.of(2,0),
            zoneId="Asia/Ho_Chi_Minh",after=AfterPolicy.ZERO)
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)) {
            val plan=WidgetRenderer.plan(listOf(event),184f,184f,WidgetConfig(theme=theme))
            val items=WidgetRenderer.posterText(plan,184f,184f,theme==WidgetTheme.DAY,clock,rain=theme==WidgetTheme.RAIN)
            assertEquals(tr("Đã qua"),items.single { it.kind=="number" }.text)
            assertFalse(items.any { it.kind=="unit" || it.deadline!=null })
        }
    }

    @Test fun theDayItselfSaysTodayAndNotZeroDays() {
        val clock=Clock.fixed(Instant.parse("2026-12-22T05:00:00Z"),ZoneOffset.UTC)
        val today=Event(1L,"Đi bay",LocalDate.of(2026,12,22));val next=List(3) { Event(it+2L,"Đi học",LocalDate.of(2026,12,30)) }
        for((w,h) in listOf(189f to 87f,291f to 87f,184f to 184f,243f to 165f,184f to 376f,380f to 380f)) for(events in listOf(listOf(today),listOf(today)+next)) {
            val items=WidgetRenderer.posterText(WidgetRenderer.plan(events,w,h,WidgetConfig(theme=WidgetTheme.NIGHT)),w,h,false,clock)
            assertTrue("$w x $h",items.filter { it.kind=="number" }.joinToString(" ") { it.text }.startsWith(tr("Hôm nay")))
            assertTrue("$w x $h",items.first { it.kind=="number" }.ink.textSize>=11f)
        }
        val long=WidgetRenderer.posterText(WidgetRenderer.plan(listOf(today.copy(todayMessage="Chúc mừng sinh nhật mẹ")),184f,184f,WidgetConfig(theme=WidgetTheme.NIGHT)),184f,184f,false,clock)
        assertEquals(tr("Hôm nay"),long.filter { it.kind=="number" }.joinToString(" ") { it.text })
    }

    @Test fun aPassedEventNeverReadsAsStillToCome() {
        val clock=Clock.fixed(Instant.parse("2026-12-22T05:00:00Z"),ZoneOffset.UTC)
        val passed=Event(1L,"Đi bay",LocalDate.of(2026,12,18));val next=List(2) { Event(it+2L,"Đi học",LocalDate.of(2026,12,30)) }
        fun texts(events:List<Event>,w:Float,h:Float)=WidgetRenderer.posterText(
            WidgetRenderer.plan(events,w,h,WidgetConfig(theme=WidgetTheme.NIGHT)),w,h,false,clock).filter { it.kind=="unit" || it.kind=="date" }.map { it.text }
        for((w,h) in listOf(68f to 80f,136f to 80f,204f to 80f,184f to 184f,136f to 300f,204f to 160f,204f to 240f,272f to 300f))
            for(event in listOf(passed,passed.copy(showDate=false))) assertTrue("$w x $h",texts(listOf(event),w,h).any { it.endsWith(tr("đã qua")) })
        val list=texts(next+passed,192f,290f)
        assertEquals(1,list.count { it==tr("%s · đã qua","18/12/26") })
        assertTrue(list.none { it.contains("30/12") && it.contains("qua") })
    }

    /** Q-153: every shape is another place, and a resize never loses the nearest day. */
    @Test fun everyShapeIsItsOwnPlace() {
        val events=List(6) { Event(it+1L,"Đi bay $it",LocalDate.now().plusDays(3L+it)) }
        val shapes=mapOf(WidgetScenes.Scene.GROVE to (136f to 80f),WidgetScenes.Scene.RIDGE to (204f to 80f),WidgetScenes.Scene.ECLIPSE to (136f to 160f),
            WidgetScenes.Scene.AURORA to (136f to 300f),WidgetScenes.Scene.DUNES to (204f to 160f),WidgetScenes.Scene.RIVER to (204f to 240f),
            WidgetScenes.Scene.PEAKS to (204f to 300f),WidgetScenes.Scene.BAY to (272f to 300f),WidgetScenes.Scene.HORIZON to (340f to 160f))
        assertEquals(WidgetScenes.Scene.entries.toSet()-WidgetScenes.Scene.LAND-WidgetScenes.Scene.CARDS,shapes.keys)
        for((scene,size) in shapes) for(liquid in listOf(0,50)) {
            val (w,h)=size
            val plan=WidgetRenderer.plan(events,w,h,WidgetConfig(theme=WidgetTheme.NIGHT,liquid=liquid))
            assertEquals(scene,plan.scene)
            assertEquals(events.take(plan.count),plan.slots.map { it.event })
            assertEquals(events.size,plan.count+plan.hidden)
            // The nearest day on top or at the left, the rows under each other, nothing left over between them.
            for((a,b) in plan.slots.zipWithNext()) if(a.x!=b.x) { assertEquals(a.x+a.w,b.x,.01f);assertEquals(h,a.h,.01f) } else assertEquals(a.y+a.h,b.y,.01f)
            assertEquals(w*h,plan.slots.sumOf { (it.w*it.h).toDouble() }.toFloat(),w*h*.12f)
            assertTrue(plan.slots.all { it.w>=60f && it.h>=26f && it.x>=0f && it.y>=0f && it.x+it.w<=w+.01f && it.y+it.h<=h+.01f })
        }
        assertEquals(WidgetScenes.Scene.CARDS,WidgetRenderer.plan(events,272f,300f,WidgetConfig(theme=WidgetTheme.LEGACY)).scene)
        for(w in 48..420 step 12) for(h in 34..440 step 14) for(count in listOf(1,2,6)) for(style in WidgetStyle.entries) {
            val plan=WidgetRenderer.plan(events.take(count),w.toFloat(),h.toFloat(),WidgetConfig(style=style,theme=WidgetTheme.DAY))
            assertEquals("$w x $h $count $style",events.first().id,plan.slots.first().event.id)
        }
    }

    @Test fun posterVietnameseSketchEvidence() {
        val dir=File("build/test-evidence/widget-2e").apply { mkdirs() }
        val clock=Clock.fixed(Instant.parse("2026-12-16T16:00:00Z"),ZoneOffset.UTC)
        val names=listOf("Hạn thẻ tín dụng","Giáng sinh","Lương về","Du lịch Đà Lạt","Sinh nhật mẹ","Tết Nguyên Đán")
        val events=names.mapIndexed { i,name -> Event(i+1L,name,LocalDate.now(clock).plusDays(listOf(1L,8L,9L,11L,27L,52L)[i]),
            palette=i,time=if(i==0) java.time.LocalTime.of(9,0) else null,zoneId="UTC",
            startDate=LocalDate.now(clock).minusDays(11),display=if(i==4) DisplayMode.WEEKS else DisplayMode.AUTO) }
        val store=EventStore(context)
        val original=store.language()
        try {
            store.setLanguage("vi")
            Lang.load(context)
            for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN))
                for(size in listOf("1x1","2x1","3x1","2x2","3x2","3x3","2x4","3x4","4x4","4x2","4x3")) {
                    val w=size.first().digitToInt()*98f-12
                    val h=size.last().digitToInt()*98f-12
                    val style=when(size) {
                        "3x2" -> WidgetStyle.PAIR
                        "3x3","4x2" -> WidgetStyle.GRID
                        "2x4","3x4","4x4","4x3" -> WidgetStyle.LIST
                        else -> WidgetStyle.SINGLE
                    }
                    val selected=when(size) {
                        "1x1" -> listOf(events[2])
                        "2x1" -> listOf(events[1])
                        "3x2" -> events.take(2)
                        "3x1","2x2" -> events.take(1)
                        else -> events
                    }
                    val config=WidgetConfig(theme=theme,style=style,expandToList=false)
                    val plan=WidgetRenderer.plan(selected,w,h,config,context)
                    val items=WidgetRenderer.posterText(plan,w,h,theme==WidgetTheme.DAY,clock,rain=theme==WidgetTheme.RAIN)
                    if(selected.first()==events.first()) {
                        val number=items.first { it.kind=="number" }
                        assertEquals("17",number.text)
                        assertEquals(when { plan.sceneLayout!=null && theme==WidgetTheme.DAY -> 0xff111114.toInt();plan.sceneLayout!=null && theme==WidgetTheme.NIGHT -> 0xfff5f5f7.toInt();theme==WidgetTheme.DAY -> 0xff1b2239.toInt();else -> 0xfffaf7f4.toInt() },number.ink.color)
                        assertEquals("giờ",items.first { it.kind=="unit" }.text)
                    }
                    assertFalse(items.any { it.text.contains("…") })
                    val bitmap=WidgetRenderer.render(selected,w,h,config,context,clock=clock)
                    File(dir,"$theme-$size-vi.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                    bitmap.recycle()
                }
        } finally {
            store.setLanguage(original)
            Lang.load(context)
        }
    }

    /** Q-146: sizes real launchers report. ColorOS then shrinks some of them by up to 21 %, so the floors are generous. */
    @Test fun widgetTextStaysReadableAtRealSizes()=checkRealSizes(false)
    /** Q-126: the forecast joins the date without touching anything else. */
    @Test fun weatherFitsNextToTheDateAtRealSizes() {
        val days=(0..6).map { LocalDate.of(2026,12,16).plusDays(it.toLong()) }
        fun list(value:(Int)->Any)=days.indices.joinToString(",","[","]") { i -> value(i).let { if(it is String) "\"$it\"" else "$it" } }
        val raw="""{"timezone":"UTC","hourly":{"time":["2026-12-16T00:00"],"weather_code":[3]},"daily":{"time":${list { "${days[it]}" }},
            "weather_code":${list { listOf(3,0,61,95,1,3,63)[it] }},"temperature_2m_max":${list { 18+it }},"temperature_2m_min":${list { 12 }},
            "precipitation_probability_max":${list { listOf(0,5,70,100,0,10,55)[it] }},"sunrise":${list { "${days[it]}T06:30" }},"sunset":${list { "${days[it]}T17:20" }}}}"""
        context.getSharedPreferences("weather",Context.MODE_PRIVATE).edit().putBoolean("on",true).putString("forecast",raw).putLong("fetched",1L).commit()
        Weather.load(context)
        try { checkRealSizes(true) } finally { Weather.save(context,Weather.Config()) }
    }
    private fun checkRealSizes(weather:Boolean) {
        val dir=File("build/test-evidence/widget-real").apply { mkdirs() }
        val clock=Clock.fixed(Instant.parse("2026-12-16T02:00:00Z"),ZoneOffset.UTC)
        val names=listOf("Hạn thẻ tín dụng","Giáng sinh","Ngày đặc biệt","Đóng tiền điện thoại","Sinh nhật mẹ","Tết Nguyên Đán")
        val events=names.mapIndexed { i,name -> Event(i+1L,name,LocalDate.now(clock).plusDays((if(weather) listOf(2L,3L,4L,5L,6L,365L) else listOf(2L,8L,14L,46L,127L,365L))[i]),palette=i,zoneId="UTC") }
        val sizes=mapOf("1x1" to (86f to 86f),"2x1" to (189f to 87f),"3x1" to (291f to 87f),"2x2" to (184f to 184f),"2x2s" to (155f to 155f),
            "3x2" to (243f to 165f),"4x2" to (416f to 179f),"4x2s" to (320f to 150f),"2x4" to (184f to 376f),"3x3" to (282f to 282f),"3x4" to (243f to 360f),"4x4" to (380f to 380f))
        val problems=mutableListOf<String>();var chips=0
        fun assertTrue(message:String,ok:Boolean) { if(!ok) problems+=message }
        fun assertFalse(message:String,bad:Boolean)=assertTrue(message,!bad)
        /** The chip shares the date's line, so with weather the inked part counts and not the whole line. */
        fun taken(item:WidgetRenderer.PosterText)=RectF(item.box).apply {
            if(weather && item.kind in listOf("date","weather","header")) {
                val ink=item.ink.measureText(item.text)
                if(item.alignRight) left=right-ink else right=left+ink
                if(item.kind=="weather") left-=item.ink.textSize+3
            }
        }
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)) for((name,size) in sizes) for(count in listOf(1,2,3,6)) for(liquid in listOf(0,75)) {
            val (w,h)=size
            val config=WidgetConfig(theme=theme,liquid=liquid)
            val shown=events.take(count)
            val plan=WidgetRenderer.plan(shown,w,h,config,context)
            val tag="$theme-$name-$count"+(if(liquid>0) "-g" else "")+if(weather) "-w" else ""
            val bitmap=WidgetRenderer.render(shown,w,h,config,context,clock=clock)
            File(dir,"$tag.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            bitmap.recycle()
            val items=WidgetRenderer.posterText(plan,w,h,theme==WidgetTheme.DAY,clock,rain=theme==WidgetTheme.RAIN)
            chips+=items.count { it.kind=="weather" }
            for((i,item) in items.withIndex()) {
                val msg="$tag ${item.kind} '${item.text}' ${item.ink.textSize} ${item.box}"
                assertTrue(msg,RectF(-.5f,-.5f,w+.5f,h+.5f).contains(item.box))
                assertTrue(msg,item.ink.textSize>=when(item.kind) { "number" -> 17.9f;"mark" -> 1f;"title" -> 11.8f;"header" -> 10.5f;else -> 11.4f })
                assertFalse(msg,item.text.contains("…"))
                for(other in items.take(i)) {
                    val overlap=taken(item)
                    assertFalse("$msg vs ${other.text} ${other.box}",overlap.intersect(taken(other)) && overlap.width()>.1f && overlap.height()>.6f)
                }
            }
        }
        if(weather) assertTrue("no chip at all",chips>0)
        assertEquals(problems.joinToString("\n"),0,problems.size)
    }

    @Test fun nightAndDayWidgetEvidence() {
        val dir=File("build/test-evidence/widget-2a").apply { mkdirs() }
        val clock=Clock.fixed(Instant.parse("2026-12-18T16:00:00Z"),ZoneOffset.UTC)
        val sizes=mapOf("1x1" to 1,"2x1" to 1,"2x2" to 1,"3x1" to 1,"3x2" to 2,"4x2" to 4,
            "4x3" to 7,"4x4" to 7,"2x4" to 7,"3x3" to 4,"3x4" to 7)
        val store=EventStore(context)
        val original=store.language()
        try {
            for(lang in listOf("vi","en")) {
                store.setLanguage(lang)
                Lang.load(context)
                for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)) for((size,count) in sizes) for(live in listOf(false,true)) {
                    val tag="$theme-$size-$lang-$live"
                    val w=size.first().digitToInt()*72f-16
                    val h=size.last().digitToInt()*72f-16
                    val config=WidgetConfig(theme=theme,style=when(count) {
                        7 -> WidgetStyle.LIST
                        4 -> WidgetStyle.GRID
                        2 -> WidgetStyle.PAIR
                        else -> WidgetStyle.SINGLE
                    })
                    val events=List(count) { i ->
                        val title=if(i==0) (if(lang=="en") "Flight" else "Đi bay") else if(lang=="en") "Credit card due" else "Hạn thẻ tín dụng"
                        Event(i+1L,title,LocalDate.now(clock).plusDays(if(live && i==0) 1L else 8L+i),palette=i,
                            time=java.time.LocalTime.of(9,0),zoneId="UTC",liveLastDay=live)
                    }
                    val plan=WidgetRenderer.plan(events,w,h,config,context)
                    val items=WidgetRenderer.posterText(plan,w,h,theme==WidgetTheme.DAY,clock,rain=theme==WidgetTheme.RAIN)
                    assertEquals(tag,plan.count,items.count { it.kind=="number" })
                    // No room for the running clock in a small square cell, or in the disc of the smallest widget: whole hours do.
                    val cramped=size=="3x3" || size=="1x1" || size in listOf("2x1","3x1","2x4")
                    if(!cramped) assertEquals(tag,if(live) 1 else 0,items.count { it.deadline!=null })
                    if(live) assertTrue(tag,items.first { it.kind=="number" }.text in listOf("17","17:00:00"))
                    for((i,item) in items.withIndex()) {
                        val b=item.box
                        val msg="$tag ${item.text} $b"
                        assertTrue(msg,RectF(0f,0f,w,h).contains(b))
                        if(item.kind!="number" || item.deadline!=null) {
                            assertTrue(msg,item.ink.measureText(item.text)<=b.width()+.1f)
                            assertTrue(msg,item.ink.descent()-item.ink.ascent()<=b.height()+.1f)
                        }
                        for(other in items.take(i)) {
                            val overlap=RectF(b)
                            assertFalse("$msg vs ${other.text}",overlap.intersect(other.box) && overlap.width()>.1f && overlap.height()>.1f)
                        }
                    }
                    val bitmap=WidgetRenderer.render(events,w,h,config,context,clock=clock)
                    File(dir,"$tag.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                }
            }
        } finally {
            store.setLanguage(original)
            Lang.load(context)
        }
    }

    @Test fun hiddenDateAndDisabledPhotoPreserveTheirStoredSettingsWithoutReservingArtwork() {
        val event=Event(1,"Ảnh trong khung",LocalDate.now().plusDays(12345),photo="preserved.jpg",photoAsBackground=false)
        val frame=RectF(100f,82f,148f,130f)
        WidgetRenderer.contentLayout(event,160f,160f).regions.filter { it.accent }.forEach {
            assertFalse("Counter must leave room for its photo frame",RectF.intersects(it.bounds,frame))
        }
        val hidden=event.copy(photoEnabled=false,showDate=false)
        val layout=WidgetRenderer.contentLayout(hidden,160f,160f)
        assertFalse(layout.regions.any { it.text==WidgetRenderer.widgetDate(hidden) })
        assertEquals("preserved.jpg",hidden.photo)
        assertEquals(WidgetRenderer.contentLayout(event.copy(photo="",showDate=false),160f,160f).counterBounds,layout.counterBounds)
        val bitmap=WidgetRenderer.cell(hidden,160f,160f,context=context)
        assertTrue(bitmap.sameAs(WidgetRenderer.cell(hidden.copy(photo=""),160f,160f,context=context)))
    }

    @Test fun widgetConfiguratorAndListFollowResizedDimensionsPerWidgetId() {
        val store=EventStore(context)
        (1..4).forEach { store.save(Event(0,"Mốc $it",LocalDate.now().plusDays(it.toLong()))) }
        val manager=AppWidgetManager.getInstance(context)
        val shadow=shadowOf(manager)
        val first=shadow.createWidget(Widget4x4::class.java,R.layout.widget_countdown)
        val second=shadow.createWidget(Widget4x4::class.java,R.layout.widget_countdown)
        val providerInfo=AppWidgetProviderInfo().apply { provider=ComponentName(context,Widget4x4::class.java) }
        shadow.putWidgetInfo(first,providerInfo)
        shadow.putWidgetInfo(second,providerInfo)
        // Simulate a ColorOS-like resize callback with MIN/MAX dimensions only (no OPTION_APPWIDGET_SIZES).
        val wideOptions=Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,320)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,150)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,360)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,120)
        }
        Widget4x4().onAppWidgetOptionsChanged(context,manager,first,wideOptions)
        fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
        fun layout(root:View) {
            shadowOf(Looper.getMainLooper()).idle()
            root.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            root.layout(0,0,1179,2556)
        }
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,first)).setup().use { controller ->
            val root=controller.get().window.decorView
            layout(root)
            val sizeLabel=views(root).filterIsInstance<TextView>().first { it.tag=="widget_config_size" }
            val preview=views(root).filterIsInstance<ImageView>().first { it.tag=="widget_config_preview" }
            assertEquals("3×1 ô",sizeLabel.text.toString())
            assertEquals("Xem trước widget 3×1 ô",preview.contentDescription.toString())
            assertEquals(320f/120f,preview.width.toFloat()/preview.height,.05f)
            // Resize again via OPTION_APPWIDGET_SIZES while paused; onResume must pick up the new dimensions.
            controller.pause()
            val tallOptions=Bundle().apply {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(SizeF(128f,272f)))
            }
            Widget4x4().onAppWidgetOptionsChanged(context,manager,first,tallOptions)
            controller.resume()
            val resumedRoot=controller.get().window.decorView
            layout(resumedRoot)
            val updatedSize=views(resumedRoot).filterIsInstance<TextView>().first { it.tag=="widget_config_size" }
            val updatedPreview=views(resumedRoot).filterIsInstance<ImageView>().first { it.tag=="widget_config_preview" }
            assertEquals("1×3 ô",updatedSize.text.toString())
            assertEquals("Xem trước widget 1×3 ô",updatedPreview.contentDescription.toString())
            assertEquals(128f/272f,updatedPreview.width.toFloat()/updatedPreview.height,.05f)
        }
        // Restore first to 4×2 for the widget list check, while the second 4×4 keeps its original preset size.
        Widget4x4().onAppWidgetOptionsChanged(context,manager,first,wideOptions)
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,second)).setup().use { controller ->
            val root=controller.get().window.decorView
            layout(root)
            val sizeLabel=views(root).filterIsInstance<TextView>().first { it.tag=="widget_config_size" }
            val preview=views(root).filterIsInstance<ImageView>().first { it.tag=="widget_config_preview" }
            assertEquals("3×3 ô",sizeLabel.text.toString())
            assertEquals("Xem trước widget 3×3 ô",preview.contentDescription.toString())
            assertEquals(1f,preview.width.toFloat()/preview.height,.05f)
        }
        // "Widget của bạn" distinguishes the two 4×4 widgets by current size and layout thumbnail.
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            views(root).filterIsInstance<Button>().first { it.text.toString()=="Widget" }.performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            val widgetsSheet=openTab(controller.get())
            val texts=views(widgetsSheet).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue("Expected resized Ngang 3×1 widget in list: $texts","Ngang 3×1" in texts)
            assertTrue("Expected untouched Đứng 3×3 widget in list: $texts","Đứng 3×3" in texts)
            awaitArtwork()
            val firstThumb=(views(widgetsSheet).filterIsInstance<ImageView>().first { it.tag=="widget_thumb_$first" }.drawable as BitmapDrawable).bitmap
            val secondThumb=(views(widgetsSheet).filterIsInstance<ImageView>().first { it.tag=="widget_thumb_$second" }.drawable as BitmapDrawable).bitmap
            // c2-9: "Đang dùng" thumbnails are clean 1:1 square scene/legacy tiles without clipped widget text.
            assertEquals(1f,firstThumb.width.toFloat()/firstThumb.height,.05f)
            assertEquals(1f,secondThumb.width.toFloat()/secondThumb.height,.05f)
            views(widgetsSheet).first { it.tag=="widget_item_$first" }.performClick()
            val opened=shadowOf(controller.get()).nextStartedActivity
            assertEquals(WidgetConfigureActivity::class.java.name,opened.component?.className)
            assertEquals(first,opened.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1))
        }
        // c2-9: Legacy widget thumbnail uses the event's solid/gradient color tile with centered number, distinct from a scenic scene tile.
        store.setConfig(first,WidgetConfig(theme=WidgetTheme.LEGACY))
        store.setConfig(second,WidgetConfig(theme=WidgetTheme.NIGHT))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            views(root).filterIsInstance<Button>().first { it.text.toString()=="Widget" }.performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            val widgetsSheet=openTab(controller.get())
            awaitArtwork()
            val legacyThumb=(views(widgetsSheet).filterIsInstance<ImageView>().first { it.tag=="widget_thumb_$first" }.drawable as BitmapDrawable).bitmap
            val scenicThumb=(views(widgetsSheet).filterIsInstance<ImageView>().first { it.tag=="widget_thumb_$second" }.drawable as BitmapDrawable).bitmap
            assertEquals(1f,legacyThumb.width.toFloat()/legacyThumb.height,.05f)
            assertEquals(1f,scenicThumb.width.toFloat()/scenicThumb.height,.05f)
            assertNotEquals("Legacy color+number tile must differ from scenic SceneArt tile",legacyThumb.getPixel(4,4),scenicThumb.getPixel(4,4))
        }
    }

    @Test fun glassStylesRenderWithoutBorderAndMatchExpectedPixelProfile() {
        val event=Event(1,"T",LocalDate.now().plusDays(5),display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS),showDate=false)
        fun render(style:GlassStyle,sheen:GlassSheen,events:List<Event> = listOf(event))=
            WidgetRenderer.render(events,272f,128f,WidgetConfig(theme=WidgetTheme.GLASS,glass=55,glassStyle=style,glassSheen=sheen),context)

        val evenNoSheen=render(GlassStyle.EVEN,GlassSheen.NONE)
        val expected=WidgetRenderer.glassAlpha(55)
        assertEquals(expected,Color.alpha(evenNoSheen.getPixel(evenNoSheen.width/2,evenNoSheen.height/2)))
        assertEquals(expected,Color.alpha(evenNoSheen.getPixel(evenNoSheen.width/2,4)))
        assertEquals(expected,Color.alpha(evenNoSheen.getPixel(evenNoSheen.width/2,evenNoSheen.height-5)))
        assertEquals(expected,Color.alpha(evenNoSheen.getPixel(evenNoSheen.width-5,evenNoSheen.height/2)))
        // No border stroke: 1 px from the edge has the same opacity as the interior right beside it.
        assertEquals(Color.alpha(evenNoSheen.getPixel(evenNoSheen.width/2,6)),Color.alpha(evenNoSheen.getPixel(evenNoSheen.width/2,1)))
        assertEquals(Color.alpha(evenNoSheen.getPixel(evenNoSheen.width/2,evenNoSheen.height-7)),Color.alpha(evenNoSheen.getPixel(evenNoSheen.width/2,evenNoSheen.height-2)))
        assertEquals(Color.alpha(evenNoSheen.getPixel(evenNoSheen.width-7,evenNoSheen.height/2)),Color.alpha(evenNoSheen.getPixel(evenNoSheen.width-2,evenNoSheen.height/2)))

        val evenSheen=render(GlassStyle.EVEN,GlassSheen.SOFT)
        assertTrue("Sheen must brighten the upper-left corner",Color.alpha(evenSheen.getPixel(12,12))>Color.alpha(evenNoSheen.getPixel(12,12)))
        assertEquals(Color.alpha(evenSheen.getPixel(evenSheen.width/2,evenSheen.height-7)),Color.alpha(evenSheen.getPixel(evenSheen.width/2,evenSheen.height-2)))
        assertTrue("No border spike at top edge",kotlin.math.abs(Color.alpha(evenSheen.getPixel(evenSheen.width/2,1))-Color.alpha(evenSheen.getPixel(evenSheen.width/2,4)))<=2)

        for(sheen in listOf(GlassSheen.NONE,GlassSheen.SOFT)) {
            val vignette=render(GlassStyle.VIGNETTE,sheen)
            val center=Color.alpha(vignette.getPixel(vignette.width/2,vignette.height/2))
            for((x,y) in listOf(vignette.width/2 to 4,vignette.width/2 to vignette.height-5,4 to vignette.height/2,vignette.width-5 to vignette.height/2)) {
                assertTrue("Vignette center ($center) must be more transparent than edge ($x,$y)",center<Color.alpha(vignette.getPixel(x,y)))
            }
            val bottom=render(GlassStyle.BOTTOM,sheen)
            val top=Color.alpha(bottom.getPixel(bottom.width/2,6))
            val mid=Color.alpha(bottom.getPixel(bottom.width/2,bottom.height/2))
            val low=Color.alpha(bottom.getPixel(bottom.width/2,bottom.height-6))
            assertTrue("Bottom fade must darken from top ($top) through mid ($mid) to bottom ($low)",top<mid && mid<low)
        }

        val pair=listOf(event,event.copy(id=2))
        val multiEven=render(GlassStyle.EVEN,GlassSheen.NONE,pair)
        assertEquals(Color.alpha(multiEven.getPixel(multiEven.width*3/4,6)),Color.alpha(multiEven.getPixel(multiEven.width*3/4,1)))
        val multiVignette=render(GlassStyle.VIGNETTE,GlassSheen.NONE,pair)
        assertTrue(Color.alpha(multiVignette.getPixel(multiVignette.width/2+12,multiVignette.height/2))<Color.alpha(multiVignette.getPixel(multiVignette.width-4,multiVignette.height/2)))
    }

    @Test fun legacyGlassConfigDefaultsAndWidgetConfiguratorUpdatesPreviewLive() {
        val legacy=EventCodec.widget(org.json.JSONObject("{\"theme\":\"GLASS\",\"glass\":40}"))
        assertEquals(GlassStyle.EVEN,legacy.glassStyle)
        assertEquals(GlassSheen.SOFT,legacy.glassSheen)
        val roundTrip=WidgetConfig(theme=WidgetTheme.GLASS,glass=72,glassStyle=GlassStyle.BOTTOM,glassSheen=GlassSheen.NONE)
        assertEquals(roundTrip,EventCodec.widget(EventCodec.widget(roundTrip)))

        val store=EventStore(context)
        store.save(Event(0,"Kính mờ",LocalDate.now().plusDays(5),showDate=false))
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit()
            .putString("widget_91_config","{\"theme\":\"GLASS\"}").commit()
        assertEquals(GlassStyle.EVEN,store.config(91).glassStyle)
        assertEquals(GlassSheen.SOFT,store.config(91).glassSheen)

        val manager=AppWidgetManager.getInstance(context)
        val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget4x4::class.java,R.layout.widget_countdown)
        shadow.putWidgetInfo(id,AppWidgetProviderInfo().apply { provider=ComponentName(context,Widget4x4::class.java) })
        store.setConfig(id,WidgetConfig(theme=WidgetTheme.GLASS))
        manager.updateAppWidgetOptions(id,Bundle().apply {
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(SizeF(272f,128f)))
        })
        fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
        fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val root=controller.get().window.decorView
            val glassOptions=views(root).first { it.tag=="widget_glass_options" }
            val preview=views(root).filterIsInstance<ImageView>().first { it.tag=="widget_config_preview" }
            assertEquals(View.VISIBLE,glassOptions.visibility)

            choice(openFold(views(root).filterIsInstance<LineRow>().first { it.title=="Màu nền" }),WidgetTheme.GLASS.label).performClick()
            settle()
            assertEquals(View.VISIBLE,glassOptions.visibility)
            awaitArtwork()
            val initialBitmap=(preview.drawable as BitmapDrawable).bitmap.copy(Bitmap.Config.ARGB_8888,false)

            val styleButton=views(root).filterIsInstance<LineRow>().first { it.title=="Kiểu kính" }
            choice(openFold(styleButton),GlassStyle.VIGNETTE.label).performClick()
            settle()
            assertEquals(GlassStyle.VIGNETTE.label,styleButton.value)
            awaitArtwork()
            val vignetteBitmap=(preview.drawable as BitmapDrawable).bitmap.copy(Bitmap.Config.ARGB_8888,false)
            assertFalse("Preview must update immediately when glass style changes",initialBitmap.sameAs(vignetteBitmap))

            val sheenButton=views(root).filterIsInstance<LineRow>().first { it.title=="Ánh phản chiếu" }
            choice(openFold(sheenButton),GlassSheen.NONE.label).performClick()
            settle()
            awaitArtwork()
            val noSheenBitmap=(preview.drawable as BitmapDrawable).bitmap.copy(Bitmap.Config.ARGB_8888,false)
            assertFalse("Preview must update immediately when sheen changes",vignetteBitmap.sameAs(noSheenBitmap))

            views(root).filterIsInstance<Button>().first { it.text.toString()=="Lưu" }.performClick()
            val saved=store.config(id)
            assertEquals(WidgetTheme.GLASS,saved.theme)
            assertEquals(GlassStyle.VIGNETTE,saved.glassStyle)
            assertEquals(GlassSheen.NONE,saved.glassSheen)
        }
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val root=controller.get().window.decorView
            choice(openFold(views(root).filterIsInstance<LineRow>().first { it.title=="Màu nền" }),WidgetTheme.DAY.label).performClick()
            settle()
            assertEquals(View.GONE,views(root).first { it.tag=="widget_glass_options" }.visibility)
        }
    }

    @Test fun pickerWidgetTypographyMeetsMinimumSpProminent2x2GridFallbackAndLightGradientContrast() {
        val today=LocalDate.now()
        val events=listOf("Chuyến đi","Sinh nhật","Hẹn bạn","Hạn nộp","Về nhà","Nghỉ lễ")
            .zip(listOf(2L,6L,9L,14L,21L,30L))
            .mapIndexed { index,(title,days) -> Event(index.toLong()+1,title,today.plusDays(days),palette=index) }
        val amberSingle=listOf(Event(10,"Sinh nhật",today.plusDays(6),palette=4))
        val minText=WidgetRenderer.minTextSize(context)
        assertTrue(minText>=12f)

        // 1. Picker sizes 2x2 (single + multi), 4x2, 4x4: every drawn text region >= 12 sp converted.
        val pickerCases=listOf(
            Triple("2x2",SizeF(128f,128f),events),
            Triple("2x2-single",SizeF(128f,128f),amberSingle),
            Triple("4x2",SizeF(272f,128f),events),
            Triple("4x4",SizeF(272f,272f),events)
        )
        for((name,size,sample) in pickerCases) {
            val plan=WidgetRenderer.plan(sample,size.width,size.height,WidgetConfig(theme=WidgetTheme.DARK),context)
            val drawn=plan.slots.flatMap { slot ->
                WidgetRenderer.slotLayout(slot,plan,size.width,size.height,minText=minText).regions
            }+listOfNotNull(WidgetRenderer.footerRegion(plan,size.width,minText))
            assertTrue("$name must draw text regions",drawn.isNotEmpty())
            drawn.forEach { region ->
                assertTrue("$name: '${region.text}' size ${region.size} < $minText sp",region.size>=minText)
            }
            if(name.startsWith("2x2")) {
                val numbers=drawn.filter { it.accent }
                assertTrue("$name must have countdown numbers",numbers.isNotEmpty())
                numbers.forEach { number ->
                    val ratio=number.bounds.height()/size.height
                    assertTrue("$name: number '${number.text}' ink height ${number.bounds.height()} (${ratio*100}%) outside 18%..40% of ${size.height}",
                        number.bounds.height() in size.height*.18f..size.height*.40f)
                }
            }
        }

        // 2. When cramped, drop date first, then secondary units — never shrink labels below minimum sp.
        val multiUnit=Event(20,"Sự kiện nhiều đơn vị",today.plusYears(2).plusDays(25),display=DisplayMode.YEARS)
        val tight=WidgetRenderer.contentLayout(multiUnit,128f,56f,minText=minText)
        assertFalse("Date should be dropped first in a cramped 128x56 cell",tight.regions.any { it.text==WidgetRenderer.widgetDate(multiUnit) })
        assertTrue("Secondary units should be trimmed before shrinking text",tight.regions.count { it.accent }<3)
        assertTrue("All text remains >= 12 sp",tight.regions.all { it.size>=minText })

        // 3. Medium 4-slot grid falls back to 2 slots when 4 cells cannot fit minimum typography.
        val narrowGrid=WidgetRenderer.plan(events,180f,124f,WidgetStyle.AUTO)
        assertEquals(WidgetStyle.PAIR,narrowGrid.style)
        assertEquals(2,narrowGrid.count)
        val crampedManualGrid=WidgetRenderer.plan(events,140f,112f,WidgetStyle.GRID)
        assertEquals(2,crampedManualGrid.count)
        val largeFontConfig=Configuration(context.resources.configuration).apply { fontScale=1.25f }
        val largeFontContext=context.createConfigurationContext(largeFontConfig)
        val scaledMin=WidgetRenderer.minTextSize(largeFontContext)
        assertEquals(15f,scaledMin,.1f)
        val scaledMedium=WidgetRenderer.plan(events,200f,128f,WidgetConfig(style=WidgetStyle.AUTO),largeFontContext)
        assertEquals(2,scaledMedium.count)

        // 4. Secondary text on light gradients keeps WCAG contrast >= 4.5:1.
        fun contrast(a:Int,b:Int):Float {
            val la=Color.luminance(a);val lb=Color.luminance(b)
            return (maxOf(la,lb)+.05f)/(minOf(la,lb)+.05f)
        }
        val lightGradients=listOf(
            WidgetRenderer.palettes[1].let { it.start to it.end },
            WidgetRenderer.palettes[4].let { it.start to it.end },
            Color.rgb(255,240,120) to Color.rgb(255,250,180),
            Color.rgb(180,245,235) to Color.rgb(220,250,255)
        )
        for((start,end) in lightGradients) {
            val ink=WidgetRenderer.secondaryInk(Color.WHITE,start,end,WidgetTheme.EVENT,seamless=false)
            assertTrue("Contrast vs start (${contrast(ink,start)}) < 4.5",contrast(ink,start)>=4.5f)
            assertTrue("Contrast vs end (${contrast(ink,end)}) < 4.5",contrast(ink,end)>=4.5f)
        }

        // Save after-change comparison images into %TEMP% (outside artifacts/).
        val out=File(System.getProperty("java.io.tmpdir"),"ngayden-0.8.0-F-widget-type").apply { mkdirs() }
        fun save(name:String,bitmap:Bitmap) {
            try { File(out,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { bitmap.recycle() }
        }
        save("after-2x2.png",WidgetRenderer.render(events,128f,128f,WidgetConfig(theme=WidgetTheme.DARK),context))
        save("after-2x2-single.png",WidgetRenderer.render(amberSingle,128f,128f,WidgetConfig(theme=WidgetTheme.EVENT),context))
        save("after-4x2.png",WidgetRenderer.render(events,272f,128f,WidgetConfig(theme=WidgetTheme.DARK),context))
        save("after-4x4.png",WidgetRenderer.render(events,272f,272f,WidgetConfig(theme=WidgetTheme.DARK),context))
    }

    @Test fun widgetMarginsLiveTwoColumnClockAndEditorPreviewRefinements() {
        val clock=Clock.fixed(Instant.parse("2026-12-08T16:49:51Z"),ZoneOffset.UTC)
        val today=LocalDate.now(clock)
        val events=listOf("Chuyến đi","Sinh nhật","Hẹn bạn","Hạn nộp","Về nhà","Nghỉ lễ")
            .zip(listOf(2L,6L,9L,14L,21L,30L))
            .mapIndexed { index,(title,days) -> Event(index.toLong()+1,title,today.plusDays(days),palette=index) }
        val liveEvent=Event(10,"Tết",LocalDate.parse("2026-12-08"),time=java.time.LocalTime.of(17,0,0),palette=3,display=DisplayMode.LIVE)
        val autoClockEvent=liveEvent.copy(display=DisplayMode.AUTO)
        val minText=WidgetRenderer.minTextSize(context)

        // 1. LIVE and AUTO final-day clock strip leading zero units while keeping at least 2 units and 2-digit trailing min/sec.
        for(sample in listOf(liveEvent,autoClockEvent)) {
            val parts=Countdown.components(sample,clock,seconds=true)
            assertEquals(listOf("10","09"),parts.map { it.text })
            assertEquals(listOf("phút","giây"),parts.map { it.label })
        }
        val underMinute=liveEvent.copy(time=java.time.LocalTime.of(16,50,0))
        assertEquals(listOf("0","09"),Countdown.components(underMinute,clock,seconds=true).map { it.text })

        val liveLayout=WidgetRenderer.contentLayout(liveEvent,160f,160f,liveSeconds=true,minText=minText,clock=clock)
        val liveNumbers=liveLayout.regions.filter { it.accent }
        val liveUnits=liveLayout.regions.filter { it.text in listOf("phút","giây") }
        val liveDate=liveLayout.regions.single { it.text==WidgetRenderer.widgetDate(liveEvent,clock) }
        assertEquals(listOf("10","09"),liveNumbers.map { it.text })
        assertEquals(listOf("phút","giây"),liveUnits.map { it.text })
        assertEquals(liveNumbers[0].bounds.width(),liveNumbers[1].bounds.width(),.1f)
        assertTrue(liveNumbers.all { it.centered } && liveUnits.all { it.centered })
        assertEquals(liveNumbers[0].bounds.centerX(),liveUnits[0].bounds.centerX(),.1f)
        assertEquals(liveNumbers[1].bounds.centerX(),liveUnits[1].bounds.centerX(),.1f)
        assertTrue(liveUnits.all { liveDate.bounds.top-it.bounds.bottom>=8f })

        // 2. Every text region stays within outer margin (12 dp <150 dp, 14 dp 150..239 dp, 16 dp >=240 dp)
        //    and >= separatorGap (8 dp <150 dp, 10 dp >=150 dp) from vertical dividers.
        val cases=listOf(
            Triple("2x2-pair",SizeF(128f,128f),events),
            Triple("2x2-wide-pair",SizeF(160f,160f),events),
            Triple("2x2-live",SizeF(128f,128f),listOf(liveEvent)),
            Triple("4x2",SizeF(272f,128f),events),
            Triple("4x4",SizeF(272f,272f),events)
        )
        for((name,size,sample) in cases) {
            val margin=WidgetRenderer.outerMargin(size.width,size.height)
            val sepGap=WidgetRenderer.separatorGap(size.width)
            val plan=WidgetRenderer.plan(sample,size.width,size.height,WidgetConfig(theme=WidgetTheme.DARK),context)
            val verticalDividers=plan.slots.map { it.x }.filter { it>0f }.distinct()
            val regions=plan.slots.flatMap { slot ->
                val layout=WidgetRenderer.slotLayout(slot,plan,size.width,size.height,liveSeconds=name=="2x2-live",minText=minText,clock=clock)
                for((i,a) in layout.regions.withIndex()) {
                    layout.regions.drop(i+1).forEach { b ->
                        assertFalse("$name: '${a.text}' intersects '${b.text}'",RectF.intersects(a.bounds,b.bounds))
                    }
                }
                layout.regions.map { region ->
                    region.copy(bounds=RectF(region.bounds.left+slot.x,region.bounds.top+slot.y,region.bounds.right+slot.x,region.bounds.bottom+slot.y))
                }
            }+listOfNotNull(WidgetRenderer.footerRegion(plan,size.width,minText))
            assertTrue("$name must render regions",regions.isNotEmpty())
            regions.forEach { r ->
                assertTrue("$name '${r.text}' left ${r.bounds.left} < $margin",r.bounds.left>=margin-.05f)
                assertTrue("$name '${r.text}' top ${r.bounds.top} < $margin",r.bounds.top>=margin-.05f)
                assertTrue("$name '${r.text}' right ${r.bounds.right} > ${size.width-margin}",r.bounds.right<=size.width-margin+.05f)
                assertTrue("$name '${r.text}' bottom ${r.bounds.bottom} > ${size.height-margin}",r.bounds.bottom<=size.height-margin+.05f)
                assertTrue("$name '${r.text}' size ${r.size} < $minText",r.size>=minText)
                if(!r.centered || r.bounds.width()<size.width/2f) {
                    verticalDividers.forEach { sep ->
                        val clear=r.bounds.right<=sep-sepGap+.05f || r.bounds.left>=sep+sepGap-.05f
                        assertTrue("$name '${r.text}' [${r.bounds.left}..${r.bounds.right}] too close to divider $sep",clear)
                    }
                }
            }
        }

        // 2b. At 150x128 AUTO PAIR (128x128 AUTO is now SINGLE), "Chuyến đi" and "Sinh nhật" render in full (no ellipsis) with prominent numbers.
        val pairPlan=WidgetRenderer.plan(events,150f,128f,WidgetConfig(theme=WidgetTheme.DARK),context)
        assertEquals(WidgetStyle.PAIR,pairPlan.style)
        assertEquals(2,pairPlan.slots.size)
        pairPlan.slots.forEach { slot ->
            val layout=WidgetRenderer.slotLayout(slot,pairPlan,150f,128f,minText=minText,clock=clock)
            val title=layout.regions.first { it.text==slot.event.title }
            val staticLayout=WidgetRenderer.titleStaticLayout(title.text,title.size,title.bounds.width(),title.lines,title.tight)
            assertTrue("Expected '${title.text}' <= 2 lines, got ${staticLayout.lineCount}",staticLayout.lineCount<=2)
            assertEquals("Title '${title.text}' must not ellipsize in 150x128 pair",0,staticLayout.getEllipsisCount(staticLayout.lineCount-1))
            val number=layout.regions.single { it.accent }
            assertTrue("Number '${number.text}' height ${number.bounds.height()} < 18% of 128",number.bounds.height()>=128f*.18f)
        }

        // 2c. In 4x2 GRID (272x128), every cell's number is prominent but proportional and never collides with title or date.
        val gridPlan=WidgetRenderer.plan(events,272f,128f,WidgetConfig(theme=WidgetTheme.DARK),context)
        assertEquals(WidgetStyle.GRID,gridPlan.style)
        assertEquals(4,gridPlan.slots.size)
        gridPlan.slots.forEach { slot ->
            val layout=WidgetRenderer.slotLayout(slot,gridPlan,272f,128f,minText=minText,clock=clock)
            val number=layout.regions.single { it.accent }
            val title=layout.regions.first { it.text==slot.event.title }
            // Prominent but proportional: the counter stays between 1.8× and 2.4× the title.
            assertTrue("4x2 cell '${slot.event.title}': number ${number.size} vs title ${title.size}",
                number.size in title.size*1.8f..title.size*2.4f+.01f)
            val date=layout.regions.single { it.text==WidgetRenderer.widgetDate(slot.event,clock) }
            assertFalse("Number must not overlap title",RectF.intersects(number.bounds,title.bounds))
            assertFalse("Number must not overlap date",RectF.intersects(number.bounds,date.bounds))
        }

        // 3. Save after-change comparison images into %TEMP%\ngayden-0.8.0-G-visual\.
        val out=File(System.getProperty("java.io.tmpdir"),"ngayden-0.8.0-G-visual").apply { mkdirs() }
        fun save(name:String,bitmap:Bitmap) {
            try { File(out,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { bitmap.recycle() }
        }
        save("after-2x2-pair.png",WidgetRenderer.render(events,128f,128f,WidgetConfig(theme=WidgetTheme.DARK),context,clock=clock))
        save("after-2x2-live.png",WidgetRenderer.render(listOf(liveEvent),128f,128f,WidgetConfig(theme=WidgetTheme.EVENT),context,liveSeconds=true,clock=clock))
        save("after-4x2.png",WidgetRenderer.render(events,272f,128f,WidgetConfig(theme=WidgetTheme.DARK),context,clock=clock))
        save("after-4x4.png",WidgetRenderer.render(events,272f,272f,WidgetConfig(theme=WidgetTheme.DARK),context,clock=clock))
    }

    @Test fun widePairAndCompactGridKeepTitlesUnitsAndDatesWithoutOverlapOrEmojiLoss() {
        val clock=Clock.fixed(Instant.parse("2026-12-08T06:47:00Z"),ZoneOffset.UTC)
        val underDay=Event(1,"Lương Về",LocalDate.parse("2026-12-09"),time=java.time.LocalTime.of(0,0),palette=0,icon="💰",showDate=true)
        val weeks=Event(2,"Uaikq",LocalDate.parse("2026-12-16"),palette=1,showDate=true)
        val more=listOf(
            underDay,
            weeks,
            Event(3,"Chuyến đi",LocalDate.parse("2026-12-22"),palette=2,icon="✈️",showDate=true),
            Event(4,"Sinh nhật",LocalDate.parse("2026-12-30"),palette=3,showDate=true)
        )
        val minText=WidgetRenderer.minTextSize(context)
        fun assertSlotReadable(tag:String,slot:WidgetRenderer.Slot,plan:WidgetRenderer.Plan,widgetW:Float,widgetH:Float) {
            val layout=WidgetRenderer.slotLayout(slot,plan,widgetW,widgetH,minText=minText,clock=clock)
            val regions=layout.regions
            assertTrue("$tag: missing title '${slot.event.title}'",regions.any { it.text==slot.event.title && it.strong && !it.accent })
            val components=Countdown.components(slot.event,clock,seconds=false)
            val numbers=regions.filter { it.accent }
            assertTrue("$tag: must show at least one counter number",numbers.isNotEmpty())
            val expectedLabels=components.take(numbers.size).map { it.label }
            expectedLabels.forEach { label ->
                assertTrue("$tag: missing unit '$label' for numbers ${numbers.map { it.text }}",regions.any { it.text==label && it.secondary })
            }
            if(slot.w>=150f && slot.event.showDate) {
                val date=WidgetRenderer.widgetDate(slot.event,clock)
                assertTrue("$tag: slot ${slot.w}x${slot.h} must show date '$date'",regions.any { it.text==date })
            }
            for((i,a) in regions.withIndex()) {
                assertTrue("$tag: '${a.text}' outside ${slot.w}x${slot.h}: ${a.bounds}",
                    a.bounds.left>=0f && a.bounds.top>=0f && a.bounds.right<=slot.w+.05f && a.bounds.bottom<=slot.h+.05f)
                regions.drop(i+1).forEach { b ->
                    assertFalse("$tag: '${a.text}' intersects '${b.text}'",RectF.intersects(a.bounds,b.bounds))
                }
            }
        }

        // 1. Wide 1-row PAIR widgets (380x101 and 300x101) use compact layout and preserve title, units, and date.
        val out=File(System.getenv("TEMP") ?: System.getProperty("java.io.tmpdir"),"ngayden-0.8.0-I1").apply { mkdirs() }
        for((w,h) in listOf(380f to 101f,300f to 101f)) {
            val plan=WidgetRenderer.plan(listOf(underDay,weeks),w,h,WidgetConfig(style=WidgetStyle.PAIR,theme=WidgetTheme.DARK),context)
            assertEquals(WidgetStyle.PAIR,plan.style)
            assertEquals(2,plan.slots.size)
            plan.slots.forEach { slot ->
                val layout=WidgetRenderer.slotLayout(slot,plan,w,h,minText=minText,clock=clock)
                assertEquals("${w.toInt()}x${h.toInt()} '${slot.event.title}' must use COMPACT",WidgetRenderer.Role.COMPACT,layout.role)
                assertSlotReadable("PAIR ${w.toInt()}x${h.toInt()} ${slot.event.title}",slot,plan,w,h)
            }
            // Launchers report slightly different sizes per device and edit mode: sweep around the measured ones.
            val sweepFailures=mutableListOf<String>()
            for(sw in 260..400 step 20) for(sh in 84..130 step 6) {
                val swept=WidgetRenderer.plan(listOf(underDay,weeks),sw.toFloat(),sh.toFloat(),WidgetConfig(style=WidgetStyle.PAIR,theme=WidgetTheme.DARK),context)
                swept.slots.forEach { slot -> runCatching { assertSlotReadable("PAIR sweep ${sw}x$sh ${slot.event.title}",slot,swept,sw.toFloat(),sh.toFloat()) }.onFailure { sweepFailures+=it.message.orEmpty() } }
            }
            assertTrue(sweepFailures.joinToString("; "),sweepFailures.isEmpty())
            val bmp=WidgetRenderer.render(listOf(underDay,weeks),w,h,WidgetConfig(style=WidgetStyle.PAIR,theme=WidgetTheme.DARK),context,clock=clock)
            try { File(out,"after-${w.toInt()}x${h.toInt()}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { bmp.recycle() }
        }

        // 2. Lowest 2-row 5x6 grid sizes (272x128, 290x158, 300x202, 380x202) keep every cell readable and unit-labelled.
        for((w,h) in listOf(272f to 128f,290f to 158f,300f to 202f,380f to 202f)) {
            val plan=WidgetRenderer.plan(more,w,h,WidgetConfig(style=WidgetStyle.GRID,theme=WidgetTheme.DARK),context)
            assertEquals(WidgetStyle.GRID,plan.style)
            assertEquals(4,plan.slots.size)
            plan.slots.forEach { slot -> assertSlotReadable("GRID ${w.toInt()}x${h.toInt()} ${slot.event.title}",slot,plan,w,h) }
        }

        // 3. Narrow FEATURE cells (<140 dp) keep unit labels and drop emoji before date or units.
        for((w,h) in listOf(107f to 96f,115f to 88f,95f to 88f)) {
            val layout=WidgetRenderer.contentLayout(underDay,w,h,minText=minText,clock=clock)
            assertEquals("${w.toInt()}x${h.toInt()} stays FEATURE",WidgetRenderer.Role.FEATURE,layout.role)
            val numbers=layout.regions.filter { it.accent }
            assertTrue("${w.toInt()}x${h.toInt()} must show number",numbers.isNotEmpty())
            val parts=Countdown.components(underDay,clock,seconds=false)
            parts.take(numbers.size).forEach { part ->
                assertTrue("${w.toInt()}x${h.toInt()} missing unit '${part.label}'",layout.regions.any { it.text==part.label && it.secondary })
            }
            // Emoji cannot remain if the date had to be dropped.
            val hasDate=layout.regions.any { it.text==WidgetRenderer.widgetDate(underDay,clock) }
            val hasIcon=layout.regions.any { it.text==underDay.icon }
            if(!hasDate) assertFalse("${w.toInt()}x${h.toInt()} emoji must not survive without date",hasIcon)
            for((i,a) in layout.regions.withIndex()) {
                assertTrue("${w.toInt()}x${h.toInt()} '${a.text}' outside bounds",
                    a.bounds.left>=0f && a.bounds.top>=0f && a.bounds.right<=w+.05f && a.bounds.bottom<=h+.05f)
                layout.regions.drop(i+1).forEach { b ->
                    assertFalse("${w.toInt()}x${h.toInt()} '${a.text}' intersects '${b.text}'",RectF.intersects(a.bounds,b.bounds))
                }
            }
        }
    }

    @Test fun glassFloorsKeepAppSheetsAndWidgetsLegibleAtZeroPercent() {
        fun compositeOverWhite(alpha:Int,r:Int,g:Int,b:Int):Int {
            val a=alpha/255f
            return Color.rgb(
                (255f*(1f-a)+r*a).toInt(),
                (255f*(1f-a)+g*a).toInt(),
                (255f*(1f-a)+b*a).toInt()
            )
        }
        fun contrast(fg:Int,bg:Int):Float {
            val lf=Color.luminance(fg);val lb=Color.luminance(bg)
            return (maxOf(lf,lb)+.05f)/(minOf(lf,lb)+.05f)
        }

        // Widget glass floor: white text over glassAlpha(0) tint on pure white achieves >= 3:1.
        val minAlpha=WidgetRenderer.glassAlpha(0)
        val maxAlpha=WidgetRenderer.glassAlpha(100)
        val overWhite=compositeOverWhite(minAlpha,28,28,30)
        val whiteContrast=contrast(Color.WHITE,overWhite)
        assertTrue("glassAlpha(0)=$minAlpha contrast on white was $whiteContrast < 3.0",whiteContrast>=3f)
        assertTrue("glassAlpha(100)=$maxAlpha must be more opaque than glassAlpha(0)=$minAlpha",maxAlpha>minAlpha)
        assertTrue("glassAlpha(100)=$maxAlpha stays around 235",maxAlpha in 225..245)

        // secondaryInk at glass=0 retains existing alpha & readable contrast.
        val sec=WidgetRenderer.secondaryInk(Color.WHITE,Color.BLACK,Color.BLACK,WidgetTheme.GLASS,seamless=false,glass=0)
        assertEquals(220,Color.alpha(sec))
        assertTrue("secondaryInk contrast on white-backed glass >= 3:1",contrast(sec,overWhite)>=3f)
        assertTrue("secondaryInk contrast on dark glass >= 4.5:1",contrast(sec,Color.rgb(28,28,30))>=4.5f)

        // App glass floors: surface alpha >= 205, blur radius >= 30, monotonic up to 100%.
        assertTrue("App surface alpha floor >= 205",ReferenceUi.glassSurfaceAlpha(0)>=205)
        assertTrue("App surface alpha increases with level",ReferenceUi.glassSurfaceAlpha(100)>ReferenceUi.glassSurfaceAlpha(0))
        assertTrue("App blur radius floor >= 30",ReferenceUi.glassBlurRadius(0)>=30)
        assertTrue("App blur radius increases with level",ReferenceUi.glassBlurRadius(100)>ReferenceUi.glassBlurRadius(0))
        assertTrue("App group alpha floor lifted and monotonic",
            ReferenceUi.glassGroupAlpha(0)>=.09f && ReferenceUi.glassGroupAlpha(100)>ReferenceUi.glassGroupAlpha(0))
        assertTrue("App elevated alpha floor lifted and monotonic",
            ReferenceUi.glassElevatedAlpha(0)>=.11f && ReferenceUi.glassElevatedAlpha(100)>ReferenceUi.glassElevatedAlpha(0))

        val store=EventStore(context)
        store.setAppTheme(AppTheme.RAIN)
        store.setGlassLevel(0)
        ReferenceUi.applyTheme(context)
        assertEquals(255,Color.alpha(ReferenceUi.SURFACE))
    }

    @Test fun wideSingleCardPacksComponentsLeftAndLayoutSheetWithAutoHidingWorks() {
        val clock=Clock.fixed(Instant.parse("2026-12-08T07:48:00Z"),ZoneOffset.UTC)
        val underDay=Event(1,"Lương Về",LocalDate.parse("2026-12-09"),time=java.time.LocalTime.of(0,0),palette=0,icon="💰",showDate=true)
        val minText=WidgetRenderer.minTextSize(context)

        // 1. Wide FEATURE single card (330x140) packs multi-unit counters from left right under title.
        val wide=WidgetRenderer.contentLayout(underDay,330f,140f,minText=minText,clock=clock)
        assertEquals(WidgetRenderer.Role.FEATURE,wide.role)
        val wideTitle=wide.regions.first { it.text==underDay.title }
        val wideNums=wide.regions.filter { it.accent }
        assertEquals(listOf("16","12"),wideNums.map { it.text })
        assertTrue("Wide FEATURE components must not be centered",wideNums.none { it.centered })
        assertEquals(16f,wideNums[0].bounds.left,.1f)
        val colGap=wideNums[1].bounds.left-wideNums[0].bounds.right
        assertTrue("Column gap $colGap must be in 14..16 dp",colGap in 14f..16f)
        assertTrue("Packed columns stay left instead of spanning across halves",wideNums[1].bounds.right<330f*.6f)
        assertTrue("Counter sits directly under title",wideNums[0].bounds.top-wideTitle.bounds.bottom<=10f)
        assertTrue("Date stays visible",wide.regions.any { it.text==WidgetRenderer.widgetDate(underDay,clock) })
        assertTrue("Emoji stays visible",wide.regions.any { it.text==underDay.icon })
        for((i,a) in wide.regions.withIndex()) {
            wide.regions.drop(i+1).forEach { b -> assertFalse("'${a.text}' intersects '${b.text}'",RectF.intersects(a.bounds,b.bounds)) }
        }

        // 2. Short wide single card (330x101) uses compact horizontal layout cleanly.
        val shortWide=WidgetRenderer.contentLayout(underDay,330f,101f,minText=minText,clock=clock)
        assertEquals(WidgetRenderer.Role.COMPACT,shortWide.role)
        for((i,a) in shortWide.regions.withIndex()) {
            shortWide.regions.drop(i+1).forEach { b -> assertFalse("'${a.text}' intersects '${b.text}'",RectF.intersects(a.bounds,b.bounds)) }
        }

        val out=File(System.getenv("TEMP") ?: System.getProperty("java.io.tmpdir"),"ngayden-0.8.1-J").apply { mkdirs() }
        for((w,h) in listOf(330f to 140f,330f to 101f)) {
            val bmp=WidgetRenderer.render(listOf(underDay),w,h,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.EVENT),context,clock=clock)
            try { File(out,"after-${w.toInt()}x${h.toInt()}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { bmp.recycle() }
        }

        // 3. Layout chooser button contrast in OLED/GRAY/GLASS + auto-mode hides inapplicable toggles.
        val store=EventStore(context)
        store.save(underDay.copy(id=0))
        store.save(Event(0,"Sinh nhật",LocalDate.now().plusDays(6),palette=1))
        val manager=AppWidgetManager.getInstance(context)
        val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget4x4::class.java,R.layout.widget_countdown)
        shadow.putWidgetInfo(id,AppWidgetProviderInfo().apply { provider=ComponentName(context,Widget4x4::class.java) })
        fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
        fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }

        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT,AppTheme.SYSTEM)) {
            store.setAppTheme(theme)
            store.setConfig(id,WidgetConfig(style=WidgetStyle.AUTO))
            Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
                val root=controller.get().window.decorView
                val manualOptions=views(root).first { it.tag=="widget_manual_options" }
                for(title in listOf(tr("Phông số"),tr("Viền"))) {
                    val option=views(root).filterIsInstance<LineRow>().first { it.title==title }
                    assertEquals(if(store.config(id).theme.poster) View.GONE else View.VISIBLE,option.visibility)
                }
                val expand=views(root).filterIsInstance<android.widget.Switch>().first { it.text.toString()=="Kéo cao thành danh sách" }
                val chrono=views(root).filterIsInstance<android.widget.Switch>().first { it.text.toString()=="Sắp xếp theo ngày" }
                assertEquals("$theme AUTO must hide manual options container",View.GONE,manualOptions.visibility)
                assertEquals("$theme AUTO must hide expand toggle",View.GONE,expand.visibility)
                assertEquals("$theme AUTO must hide chronological toggle",View.GONE,chrono.visibility)

                val fold=openFold(views(root).filterIsInstance<LineRow>().first { it.title=="Bố cục" })
                fun name(style:WidgetStyle)=(choice(fold,style.label) as ViewGroup).getChildAt(0) as TextView
                assertEquals(listOf(WidgetStyle.AUTO),WidgetStyle.entries.filter { choice(fold,it.label).isSelected })
                val ink=name(WidgetStyle.AUTO).currentTextColor
                assertEquals("$theme selected text alpha must be 255",255,Color.alpha(ink))
                assertNotEquals("$theme selected text must differ from accent",ReferenceUi.ACCENT,ink)
                assertNotEquals("$theme selected and other text differ",name(WidgetStyle.PAIR).currentTextColor,ink)

                val preview=views(root).filterIsInstance<ImageView>().first { it.tag=="widget_config_preview" }
                awaitArtwork()
                val autoBmp=(preview.drawable as BitmapDrawable).bitmap.copy(Bitmap.Config.ARGB_8888,false)
                choice(fold,WidgetStyle.PAIR.label).performClick()
                assertEquals(listOf(WidgetStyle.PAIR),WidgetStyle.entries.filter { choice(fold,it.label).isSelected })
                awaitArtwork()
                val pairBmp=(preview.drawable as BitmapDrawable).bitmap.copy(Bitmap.Config.ARGB_8888,false)
                assertFalse("$theme preview must update immediately on layout click",autoBmp.sameAs(pairBmp))
                settle()
                assertEquals("$theme manual style must show manual options container",View.VISIBLE,manualOptions.visibility)
                assertEquals("$theme manual style must show expand toggle",View.VISIBLE,expand.visibility)
                assertEquals("$theme manual style must show chronological toggle",View.VISIBLE,chrono.visibility)
            }
        }
        store.setAppTheme(AppTheme.DAWN)
        ReferenceUi.applyTheme(context)
    }

    /** A name that fits its row when set a little smaller is never cut: "Ngày đặc…" beside its date in a Legacy list. */
    @Test fun aNameThatNearlyFitsIsNotCut() {
        for(theme in listOf(WidgetTheme.LEGACY,WidgetTheme.NIGHT)) for(w in 196..212) for(name in listOf("Ngày đặc biệt","Sinh nhật mẹ","Lương về")) {
            val events=(1L..3L).map { Event(it,name,LocalDate.now().plusDays(it*7),showDate=true,icon=if(it==2L) "🧧" else "") };val size=w.toFloat()
            val titles=WidgetScenes.texts(WidgetRenderer.plan(events,size,211f,WidgetConfig(theme=theme,style=WidgetStyle.LIST)),size,211f,theme,java.time.Clock.systemDefaultZone()).filter { it.kind=="title" }
            assertFalse("$theme $w $name: ${titles.map { it.text }}",titles.any { "…" in it.text })
        }
    }

    /** Q-192: one pane, as sheer under the list as in the sky, and no light running round its edge. */
    @Test fun glassIsOnePaneWithoutABrightRim() {
        val events=(1L..3L).map { Event(it,"Mốc $it",LocalDate.now().plusDays(it*9),palette=it.toInt()) };val w=204f;val h=240f
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN,WidgetTheme.LEGACY)) {
            var before=256
            val clear=WidgetRenderer.render(events,w,h,WidgetConfig(theme=theme),maxPixels=400_000);val numbers=mutableListOf<Pair<Int,Int>>()
            // Q-194: every pixel inside a digit of the plain widget, away from its soft edge.
            for(item in WidgetScenes.texts(WidgetRenderer.plan(events,w,h,WidgetConfig(theme=theme)),w,h,theme,java.time.Clock.systemDefaultZone()).filter { it.kind=="number" }) {
                val k=clear.width/w;val middle=((item.box.top+item.box.bottom)/2*k).toInt()
                for(x in (item.box.left*k).toInt()+2 until (item.box.right*k).toInt()-2) {
                    val hsv=FloatArray(3);val core=clear.getPixel(x,middle)
                    // Bright, coloured and the same all around: the middle of a stroke, not its edge and not the land.
                    val near=-1..1 // the digits of a Legacy list are small
                    // Q-218, Q-262: on a landscape a digit is a thin line in the colour of the words (neutral black/white on Night/Day, cream on Rain).
                    if(theme.scenic) { val ink=when(theme) { WidgetTheme.DAY -> 0x111114;WidgetTheme.NIGHT -> 0xf5f5f7;else -> 0xfaf7f4 };if(listOf(16,8,0).all { s -> kotlin.math.abs((ink ushr s and 255)-(core ushr s and 255))<=1 }) numbers+=x to middle }
                    else if(near.all { a -> near.all { b -> val p=clear.getPixel(x+a,middle+b);Color.colorToHSV(p,hsv)
                        hsv[1]>.45f && hsv[2]>.5f && listOf(16,8,0).all { s -> kotlin.math.abs((p ushr s and 255)-(core ushr s and 255))<=10 } } }) numbers+=x to middle
                }
            }
            assertTrue("$theme: no digits found",numbers.size>8)
            for((step,_) in LiquidGlass.STEPS) {
                val image=WidgetRenderer.render(events,w,h,WidgetConfig(theme=theme,liquid=step),maxPixels=400_000);val k=image.width/w
                fun at(x:Float,y:Float)=image.getPixel((x*k).toInt(),(y*k).toInt())
                for((x,y) in numbers) { val was=clear.getPixel(x,y);val now=image.getPixel(x,y);assertTrue("$theme $step: a number changed its colour at $x,$y from ${Integer.toHexString(was)} to ${Integer.toHexString(now)}",listOf(24,16,8,0).all { kotlin.math.abs((was ushr it and 255)-(now ushr it and 255))<=2 }) }
                // Q-261: in its corner the picture is whole; the pane is what the words stand on.
                if(theme.scenic) assertEquals("$theme $step: the picture",255,Color.alpha(at(w*.94f,h*.1f)))
                val sky=Color.alpha(at(w*.5f,if(theme.scenic) h*.5f else h*.38f));val list=Color.alpha(at(w/2,h-12f))
                assertTrue("$theme $step: sky $sky, list $list",kotlin.math.abs(sky-list)<=12)
                assertTrue("$theme $step is not sheerer than the step before",sky<before);before=sky
                for(y in if(theme.scenic) listOf(h*.6f,h*.72f) else listOf(h*.3f,h*.6f,h*.8f)) for((edge,inner) in listOf(1.8f to 16f,w-1.8f to w-16f)) {
                    val rise=Color.luminance(at(edge,y))-Color.luminance(at(inner,y))
                    assertTrue("$theme $step: a bright rim at $edge x $y ($rise)",rise<.14f)
                }
            }
        }
    }

    /** Q-191, Q-223: the row opens its levels in place, "Tắt" first; one control for a line. */
    @Test fun liquidGlassOpensInPlace() {
        val store=EventStore(context);store.save(Event(0,"Mốc",LocalDate.now().plusDays(5)))
        val manager=AppWidgetManager.getInstance(context);val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        shadow.putWidgetInfo(id,android.appwidget.AppWidgetProviderInfo().apply { provider=android.content.ComponentName(context,Widget2x2::class.java) })
        store.setConfig(id,WidgetConfig(theme=WidgetTheme.NIGHT))
        fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
        fun open(work:(View)->Unit) = Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use {
            work(it.get().window.decorView);@Suppress("DEPRECATION") it.get().onBackPressed();shadowOf(Looper.getMainLooper()).idle()
        }
        open { root ->
            val row=root.findViewWithTag<LineRow>("widget_liquid");assertEquals("Tắt",row.value);val fold=openFold(row)
            assertFalse(ReferenceUi.hasOpenSheets(row.context as android.app.Activity))
            choice(fold,"100%").performClick();assertEquals("100%",row.value)
        }
        assertEquals(100,store.config(id).liquid)
        open { root ->
            val row=root.findViewWithTag<LineRow>("widget_liquid");choice(openFold(row),"Tắt").performClick();assertEquals("Tắt",row.value)
        }
        assertEquals(0,store.config(id).liquid)
    }

    @Test fun widgetSettingsEntriesAndSmallAutoSingleLayout() {
        val store=EventStore(context)
        val first=store.save(Event(0,"Lương Về",LocalDate.now().plusDays(3),palette=0,showDate=true))
        val second=store.save(Event(0,"Sinh nhật",LocalDate.now().plusDays(10),palette=1,showDate=true))
        fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()

        // A1: DayActivity opened from widget shows "Cài đặt widget này" in ⋯ menu that opens WidgetConfigureActivity.
        val withWidget=DayActivity.intent(context,first.id,widgetId=42)
        Robolectric.buildActivity(DayActivity::class.java,withWidget).setup().use { controller ->
            controller.get().window.decorView.findViewWithTag<View>("day_more").performClick()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            val btn=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().firstOrNull { it.title==tr("Cài đặt widget này") }
            assertNotNull("Expected Cài đặt widget này in DayActivity menu when appWidgetId is present",btn)
            btn!!.performClick()
            val opened=shadowOf(controller.get()).nextStartedActivity
            assertNotNull(opened)
            assertEquals(WidgetConfigureActivity::class.java.name,opened.component?.className)
            assertEquals(42,opened.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID))
        }

        // A2: DayActivity without appWidgetId hides "Cài đặt widget này" from ⋯ menu.
        val withoutWidget=DayActivity.intent(context,first.id)
        Robolectric.buildActivity(DayActivity::class.java,withoutWidget).setup().use { controller ->
            controller.get().window.decorView.findViewWithTag<View>("day_more").performClick()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNull("Must not show Cài đặt widget này without appWidgetId",
                views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().firstOrNull { it.title==tr("Cài đặt widget này") })
            ReferenceUi.lastMenu?.dismiss()
        }

        // A1b: MainActivity forwards appWidgetId from ngayden://widget/<id>/event/<eid> through DayActivity to EventEditorActivity.
        val tapEvent=Intent(context,MainActivity::class.java)
            .setData(android.net.Uri.parse("ngayden://widget/77/event/${first.id}"))
            .putExtra("event_id",first.id)
        Robolectric.buildActivity(MainActivity::class.java,tapEvent).setup().use { controller ->
            val opened=shadowOf(controller.get()).nextStartedActivity
            assertNotNull(opened)
            assertEquals(DayActivity::class.java.name,opened.component?.className)
            assertEquals(first.id,opened.getLongExtra("event_id",0L))
            assertEquals(77,opened.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID))
            Robolectric.buildActivity(DayActivity::class.java,opened).setup().use { dayController ->
                dayController.get().window.decorView.findViewWithTag<View>("day_edit").performClick()
                val editIntent=shadowOf(dayController.get()).nextStartedActivity
                assertNotNull(editIntent)
                assertEquals(EventEditorActivity::class.java.name,editIntent.component?.className)
                assertEquals(first.id,editIntent.getLongExtra("event_id",0L))
                assertEquals(77,editIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID))
            }
        }

        // A3: MainActivity opened via ngayden://widget/<id>/events shows "Cài đặt widget này" row at top.
        val tapOverflow=Intent(context,MainActivity::class.java)
            .setData(android.net.Uri.parse("ngayden://widget/88/events"))
        Robolectric.buildActivity(MainActivity::class.java,tapOverflow).setup().use { controller ->
            val banner=views(controller.get().window.decorView).filterIsInstance<LineRow>().firstOrNull { it.tag=="widget_settings_banner" }
            assertNotNull("Expected widget_settings_banner row for /events deep link",banner)
            assertEquals("Cài đặt widget này",banner!!.title)
            banner.performClick()
            val opened=shadowOf(controller.get()).nextStartedActivity
            assertNotNull(opened)
            assertEquals(WidgetConfigureActivity::class.java.name,opened.component?.className)
            assertEquals(88,opened.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID))
        }
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            assertNull("Normal launch must not show widget_settings_banner",
                views(controller.get().window.decorView).firstOrNull { it.tag=="widget_settings_banner" })
        }

        // A4: shortcuts.xml parses with id widget_settings; all 12 launcher aliases declare android.app.shortcuts; action opens showWidgets().
        var foundShortcut=false
        context.resources.getXml(R.xml.shortcuts).use { xml ->
            while(xml.eventType!=XmlPullParser.END_DOCUMENT) {
                if(xml.eventType==XmlPullParser.START_TAG && xml.name=="shortcut") {
                    val id=xml.getAttributeValue("http://schemas.android.com/apk/res/android","shortcutId")
                    if(id=="widget_settings") foundShortcut=true
                }
                xml.next()
            }
        }
        assertTrue("shortcuts.xml must define shortcutId widget_settings",foundShortcut)
        val pm=context.packageManager
        val aliases=listOf("LauncherDefault","LauncherOcean","LauncherNight","LauncherRose","LauncherRainbow",
            "LauncherSunset","LauncherForest","LauncherSun","LauncherGraphite","LauncherGold","LauncherPaper","LauncherPurpleCheck","LauncherEclipse","LauncherStamp")
        for(alias in aliases) {
            @Suppress("DEPRECATION")
            val info=pm.getActivityInfo(ComponentName(context,"${context.packageName}.$alias"),
                PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS)
            assertEquals("$alias missing shortcuts meta-data",R.xml.shortcuts,info.metaData?.getInt("android.app.shortcuts",0))
        }
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_WIDGET_SETTINGS)).setup().use {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            val sheet=openTab(it.get())
            assertEquals("The shortcut leads to the Widget tab","tab_page_${TabBar.WIDGETS}",sheet.tag)
        }

        // D: AUTO at 129x147 chooses SINGLE with date region; manual PAIR stays PAIR.
        val sample=listOf(first,second,Event(3,"Mốc 3",LocalDate.now().plusDays(15)),Event(4,"Mốc 4",LocalDate.now().plusDays(20)))
        val autoPlan=WidgetRenderer.plan(sample,129f,147f,WidgetConfig(style=WidgetStyle.AUTO,theme=WidgetTheme.DARK),context)
        assertEquals(WidgetStyle.SINGLE,autoPlan.style)
        assertEquals(1,autoPlan.slots.size)
        val singleLayout=WidgetRenderer.slotLayout(autoPlan.slots.single(),autoPlan,129f,147f,minText=WidgetRenderer.minTextSize(context))
        assertTrue("129x147 SINGLE must show title",singleLayout.regions.any { it.text==first.title })
        assertTrue("129x147 SINGLE must show counter",singleLayout.regions.any { it.accent })
        assertTrue("129x147 SINGLE must show date",singleLayout.regions.any { it.text==WidgetRenderer.widgetDate(first) })
        assertEquals(WidgetStyle.PAIR,WidgetRenderer.plan(sample,129f,147f,WidgetConfig(style=WidgetStyle.PAIR),context).style)
    }

    @Test fun compactGridTrimsMultiUnitToKeepTitleAndWidgetLabelsDropSizePrefix() {
        val clock=Clock.fixed(Instant.parse("2026-12-08T10:12:00Z"),ZoneOffset.UTC)
        val payday=Event(1,"Lương Về",LocalDate.parse("2026-12-09"),time=java.time.LocalTime.of(0,0),palette=0,icon="💰",showDate=true)
        assertEquals(listOf("13" to "giờ","48" to "phút"),Countdown.components(payday,clock,seconds=false).map { it.text to it.label })
        val events=listOf(
            payday,
            Event(2,"Chuyến đi",LocalDate.parse("2026-12-15"),display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS),palette=1,showDate=true),
            Event(3,"Sinh nhật",LocalDate.parse("2026-12-22"),display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS),palette=2,showDate=true),
            Event(4,"Hạn nộp",LocalDate.parse("2026-12-29"),display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS),palette=3,showDate=true)
        )
        val minText=WidgetRenderer.minTextSize(context)

        // GRID 291x158 trims multi-unit compact cell to its first component so "Lương Về" fits on 1 line with no ellipsis.
        val gridPlan=WidgetRenderer.plan(events,291f,158f,WidgetConfig(style=WidgetStyle.GRID,theme=WidgetTheme.DARK),context)
        assertEquals(WidgetStyle.GRID,gridPlan.style)
        assertEquals(4,gridPlan.slots.size)
        val gridLayout=WidgetRenderer.slotLayout(gridPlan.slots.first(),gridPlan,291f,158f,minText=minText,clock=clock)
        assertEquals(listOf("13"),gridLayout.regions.filter { it.accent }.map { it.text })
        assertTrue(gridLayout.regions.any { it.text=="giờ" && it.secondary })
        assertFalse(gridLayout.regions.any { it.text=="phút" })
        val titleRegion=gridLayout.regions.first { it.text==payday.title && it.strong && !it.accent }
        val titleLayout=WidgetRenderer.titleStaticLayout(titleRegion.text,titleRegion.size,titleRegion.bounds.width(),titleRegion.lines,titleRegion.tight)
        assertEquals("GRID 291x158 title must fit on 1 line",1,titleLayout.lineCount)
        assertEquals("GRID 291x158 title must not ellipsize",0,titleLayout.getEllipsisCount(titleLayout.lineCount-1))
        val drawnTitle=android.text.TextUtils.ellipsize(titleRegion.text,titleLayout.paint,titleRegion.bounds.width(),android.text.TextUtils.TruncateAt.END).toString()
        assertEquals(payday.title,drawnTitle)
        assertFalse("Title must not contain ellipsis: $drawnTitle","…" in drawnTitle)

        // SINGLE 291x158 (and compact single card 291x90) keep both "giờ" and "phút".
        for((w,h) in listOf(291f to 158f,291f to 90f)) {
            val singlePlan=WidgetRenderer.plan(listOf(payday),w,h,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.EVENT),context)
            assertEquals(WidgetStyle.SINGLE,singlePlan.style)
            val singleLayout=WidgetRenderer.slotLayout(singlePlan.slots.single(),singlePlan,w,h,minText=minText,clock=clock)
            assertEquals("SINGLE ${w.toInt()}x${h.toInt()} must keep both numbers",listOf("13","48"),singleLayout.regions.filter { it.accent }.map { it.text })
            assertTrue(singleLayout.regions.any { it.text=="giờ" && it.secondary })
            assertTrue(singleLayout.regions.any { it.text=="phút" && it.secondary })
        }

        // No widget_* label in values, values-vi, or values-en contains "×".
        val widgetStringIds=listOf(R.string.widget_2x2,R.string.widget_2x1,R.string.widget_2x4,R.string.widget_3x2,
            R.string.widget_3x1,R.string.widget_3x3,R.string.widget_3x4,R.string.widget_4x4)
        for(tag in listOf("vi","en")) {
            val cfg=Configuration(context.resources.configuration).apply { setLocale(java.util.Locale.forLanguageTag(tag)) }
            val res=context.createConfigurationContext(cfg).resources
            widgetStringIds.forEach { id ->
                val value=res.getString(id)
                assertFalse("$tag widget label '$value' must not contain ×","×" in value)
                assertFalse("$tag widget label '$value' must not contain ·","·" in value)
            }
        }
        val widgetRegex=Regex("""<string name="widget_[^"]+">([^<]+)</string>""")
        for(dir in listOf("values","values-vi","values-en")) {
            val xml=File("src/main/res/$dir/strings.xml").readText()
            val matches=widgetRegex.findAll(xml).toList()
            assertTrue("$dir must define at least 8 widget_* strings",matches.size>=8)
            matches.forEach { m ->
                val value=m.groupValues[1]
                assertFalse("$dir '${m.value}' must not contain ×","×" in value)
            }
        }
    }

    @Test fun listWidgetNeverTruncatesCounterUnitsAndKeepsUniformTitleSize() {
        val clock=Clock.fixed(Instant.parse("2026-12-10T09:41:00Z"),ZoneOffset.UTC)
        val today=LocalDate.now(clock)
        val events=listOf(
            Event(1,"Payday",today,palette=1,icon="💰",showDate=true),
            Event(2,"Trip to Japan",today.plusDays(14),palette=0,icon="✈️",display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS),showDate=true),
            Event(3,"Final exams",today.plusDays(17),palette=2,icon="📚",showDate=true),
            Event(4,"Mom's birthday",today.plusDays(36),palette=3,icon="🎂",showDate=true),
            Event(5,"Lunar New Year",today.plusDays(58),palette=4,icon="🧧",showDate=true),
            Event(6,"Summer holiday",today.plusMonths(5),palette=5,icon="🌴",showDate=true)
        )
        val sizes=listOf(122f to 255f,128f to 272f,180f to 272f,220f to 300f,240f to 320f,290f to 360f)
        val configs=listOf(
            WidgetTheme.DAWN to NumberFont.STAMP,
            WidgetTheme.DAWN to NumberFont.DEFAULT,
            WidgetTheme.DARK to NumberFont.STAMP,
            WidgetTheme.DARK to NumberFont.DEFAULT,
            WidgetTheme.LIGHT to NumberFont.DEFAULT,
            WidgetTheme.GLASS_LIGHT to NumberFont.DEFAULT,
            WidgetTheme.EVENT to NumberFont.DEFAULT,
            WidgetTheme.GLASS to NumberFont.STAMP
        )
        try {
            for(lang in listOf("en","vi")) {
                EventStore(context).setLanguage(lang)
                Lang.load(context)
                for((theme,font) in configs) {
                    val effFont=if(theme==WidgetTheme.DAWN && font==NumberFont.DEFAULT) NumberFont.LIGHT else font
                    for((w,h) in sizes) {
                        val cfg=WidgetConfig(style=WidgetStyle.LIST,theme=theme,numberFont=font)
                        val plan=WidgetRenderer.plan(events,w,h,cfg,context)
                        assertEquals(WidgetStyle.LIST,plan.style)
                        val layouts=plan.slots.map { slot ->
                            slot to WidgetRenderer.slotLayout(slot,plan,w,h,minText=WidgetRenderer.minTextSize(context),clock=clock,numberFont=font,theme=theme)
                        }
                        val titleSizes=layouts.map { (slot,layout) ->
                            layout.regions.first { it.text==slot.event.title && it.strong && !it.accent }.size
                        }
                        if(theme==WidgetTheme.DAWN) {
                            assertTrue("$lang $theme $font ${w.toInt()}x${h.toInt()}: title sizes must be uniform, got $titleSizes",
                                titleSizes.max()-titleSizes.min()<=.01f)
                        } else if(titleSizes.size>=2) {
                            val rest=titleSizes.drop(1)
                            assertTrue("$lang $theme $font ${w.toInt()}x${h.toInt()}: secondary list rows must share title size, got $titleSizes",
                                rest.max()-rest.min()<=.01f)
                            assertTrue("$lang $theme $font ${w.toInt()}x${h.toInt()}: first row title must be >= rest, got $titleSizes",
                                titleSizes.first()>=rest.first()-.01f)
                        }
                        for((slot,layout) in layouts) {
                            val tag="$lang $theme $font ${w.toInt()}x${h.toInt()} '${slot.event.title}'"
                            for((i,a) in layout.regions.withIndex()) {
                                assertTrue("$tag: '${a.text}' outside slot ${slot.w}x${slot.h}: ${a.bounds}",
                                    a.bounds.left>=-.05f && a.bounds.top>=-.05f && a.bounds.right<=slot.w+.05f && a.bounds.bottom<=slot.h+.05f)
                                layout.regions.drop(i+1).forEach { b ->
                                    assertFalse("$tag: '${a.text}' intersects '${b.text}'",RectF.intersects(a.bounds,b.bounds))
                                }
                                val isCounter=a.accent || (a.secondary && a.bounds.left>=layout.counterBounds.left-.5f)
                                if(isCounter) {
                                    val p=TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                        textSize=a.size
                                        typeface=if(a.accent) {
                                            if(effFont==NumberFont.STAMP && a.size<24f) DawnArt.lightTypeface else WidgetRenderer.numberTypeface(effFont)
                                        } else Typeface.create("sans-serif",Typeface.NORMAL)
                                        if(a.accent) { fontFeatureSettings="tnum";letterSpacing=if(effFont==NumberFont.MONO) 0f else -.03f }
                                    }
                                    val drawn=android.text.TextUtils.ellipsize(a.text,p,a.bounds.width(),android.text.TextUtils.TruncateAt.END).toString()
                                    assertEquals("$tag: counter text '${a.text}' was truncated to '$drawn' in ${a.bounds.width()} dp",a.text,drawn)
                                    assertFalse("$tag: counter text must not ellipsize: '$drawn'","…" in drawn)
                                }
                            }
                        }
                    }
                }
                // Extreme narrow + large font scale: unit still never truncates (falls back cleanly to short unit if needed).
                val largeCtx=context.createConfigurationContext(Configuration(context.resources.configuration).apply { fontScale=1.35f })
                val largeMin=WidgetRenderer.minTextSize(largeCtx)
                val narrowCfg=WidgetConfig(style=WidgetStyle.LIST,theme=WidgetTheme.DAWN,numberFont=NumberFont.STAMP)
                val narrowPlan=WidgetRenderer.plan(events,128f,272f,narrowCfg,largeCtx)
                narrowPlan.slots.forEach { slot ->
                    val layout=WidgetRenderer.slotLayout(slot,narrowPlan,128f,272f,minText=largeMin,clock=clock,numberFont=NumberFont.STAMP,theme=WidgetTheme.DAWN)
                    layout.regions.filter { it.secondary && it.bounds.left>=layout.counterBounds.left-.5f }.forEach { unit ->
                        val p=TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize=unit.size;typeface=Typeface.create("sans-serif",Typeface.NORMAL) }
                        val drawn=android.text.TextUtils.ellipsize(unit.text,p,unit.bounds.width(),android.text.TextUtils.TruncateAt.END).toString()
                        assertEquals("$lang narrow 1.35x: unit '${unit.text}' truncated to '$drawn'",unit.text,drawn)
                    }
                }
            }
        } finally {
            EventStore(context).setLanguage("vi")
            Lang.load(context)
        }
    }

    @Test fun wave2WidgetsCountDaysShowListDatesLightGlassAndTwoLineTiles() {
        val clock=Clock.fixed(Instant.parse("2026-12-15T06:00:00Z"),java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
        val repeating=Event(1,"Hạn đóng tiền thẻ tín dụng hàng tháng",LocalDate.of(2026,11,20),repeat=RepeatUnit.MONTHS,palette=2,icon="💳",startDate=LocalDate.of(2026,11,20))
        val events=listOf(
            repeating,
            Event(2,"Giáng sinh",LocalDate.of(2026,12,24),palette=6,icon="🎄",startDate=LocalDate.of(2026,12,1)),
            Event(3,"Lương về",LocalDate.of(2026,12,25),palette=1,icon="💰",startDate=LocalDate.of(2026,11,25)),
            Event(4,"Tết Đinh Mùi",LocalDate.of(2027,2,6),palette=3,icon="🧧",startDate=LocalDate.of(2026,11,1))
        )

        // A: Default font is condensed bold; widgetDate uses short weekday + day/month of next occurrence.
        assertEquals(WidgetRenderer.numberTypeface(NumberFont.CONDENSED),WidgetRenderer.numberTypeface(NumberFont.DEFAULT))
        assertEquals("CN 20/12",WidgetRenderer.widgetDate(repeating,clock))
        try {
            EventStore(context).setLanguage("en");Lang.load(context)
            assertEquals("Sun 20/12",WidgetRenderer.widgetDate(repeating,clock))
        } finally {
            EventStore(context).setLanguage("vi");Lang.load(context)
        }

        // B: Classic list has short date on title line, 3dp 60-day timeline bar, boosted first row, no emoji icons.
        val listPlan=WidgetRenderer.plan(events,300f,240f,WidgetConfig(style=WidgetStyle.AUTO,theme=WidgetTheme.DARK),context)
        assertEquals(WidgetStyle.LIST,listPlan.style)
        val rows=WidgetRenderer.classicListMetrics(listPlan,300f,240f,clock=clock)
        assertEquals(4,rows.size)
        assertEquals(5f/60f,WidgetRenderer.listTimelineProgress(events[0],clock),0.001f)
        assertEquals(53f/60f,WidgetRenderer.listTimelineProgress(events[3],clock),0.001f)
        assertEquals(1f,WidgetRenderer.listTimelineProgress(Event(9,"Xa",LocalDate.of(2027,4,1)),clock),0.001f)
        assertEquals(0f,WidgetRenderer.listTimelineProgress(Event(10,"Qua",LocalDate.of(2026,12,10)),clock),0.001f)
        assertTrue("First list row title must be 15-20% larger",rows[0].content.titleSize/rows[1].content.titleSize in 1.14f..1.22f)
        assertTrue("First list row number must be 15-20% larger",rows[0].content.numberSize!!/rows[1].content.numberSize!! in 1.14f..1.22f)
        rows.forEach { row ->
            val titleRegion=row.content.regions.first { it.text==row.slot.event.title }
            val dateText=WidgetRenderer.widgetDate(row.slot.event,clock)
            val dateRegion=row.content.regions.single { it.text==dateText }
            assertTrue("Title must stop before date",titleRegion.bounds.right<dateRegion.bounds.left)
            val dp=TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize=dateRegion.size;typeface=Typeface.create("sans-serif",Typeface.NORMAL) }
            assertEquals("Date must never truncate",dateText,android.text.TextUtils.ellipsize(dateText,dp,dateRegion.bounds.width(),android.text.TextUtils.TruncateAt.END).toString())
            assertTrue("List must omit emoji icons",row.content.regions.none { it.text==row.slot.event.icon })
            val bar=row.barRect!!
            assertEquals(3f,bar.height(),0.01f)
            assertEquals(row.content.counterBounds.left-8f,bar.right,0.5f)
            assertTrue("Bar must sit below title",bar.top>=titleRegion.bounds.bottom)
        }

        // C: GLASS_LIGHT is appended at end, light surface, translucent white, darkened event accents, preview works.
        assertEquals(WidgetTheme.GLASS_LIGHT,WidgetTheme.entries[8])
        assertTrue(WidgetRenderer.isLightSurface(WidgetTheme.GLASS_LIGHT))
        val secLightGlass=WidgetRenderer.secondaryInk(Color.rgb(0x11,0x11,0x13),Color.WHITE,Color.WHITE,WidgetTheme.GLASS_LIGHT,seamless=false)
        assertEquals(Color.argb(153,0x3C,0x3C,0x43),secLightGlass)
        val glassLightBmp=WidgetRenderer.render(events,300f,240f,WidgetConfig(style=WidgetStyle.LIST,theme=WidgetTheme.GLASS_LIGHT,glass=55),context,clock=clock)
        val cornerPx=glassLightBmp.getPixel(glassLightBmp.width/2,glassLightBmp.height-6)
        assertTrue("Light glass must be translucent",Color.alpha(cornerPx) in 1..254)
        assertTrue("Light glass tint must be bright",Color.red(cornerPx)>200 && Color.green(cornerPx)>200 && Color.blue(cornerPx)>200)
        val vividRed=WidgetRenderer.colors(repeating).first
        val darkRed=WidgetRenderer.lightAccent(vividRed,Color.WHITE)
        assertTrue("Light-bg accent must darken vivid colour",Color.luminance(darkRed)<Color.luminance(vividRed))
        assertNotNull(ReferenceUi.widgetThemePreview(context,WidgetTheme.GLASS_LIGHT,repeating,55))

        // D: Default progressBar is BAR for new configs, saved NONE stays NONE; long titles wrap to 2 lines in 2x2 and 4x2 grid.
        assertEquals(ProgressStyle.BAR,WidgetConfig().progressBar)
        assertEquals(ProgressStyle.NONE,EventCodec.widget(org.json.JSONObject("""{"theme":"DARK","progressBar":"NONE"}""")).progressBar)
        assertEquals(ProgressStyle.NONE,EventCodec.widget(org.json.JSONObject("""{"theme":"DARK"}""")).progressBar)
        for((w,h) in listOf(129f to 147f,168f to 168f)) {
            val sqPlan=WidgetRenderer.plan(listOf(repeating),w,h,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.GLASS_LIGHT),context)
            val sqLayout=WidgetRenderer.slotLayout(sqPlan.slots.single(),sqPlan,w,h,clock=clock,progressBar=true,theme=WidgetTheme.GLASS_LIGHT)
            val titleRegion=sqLayout.regions.first { it.text==repeating.title }
            assertEquals("${w.toInt()}x${h.toInt()} single tile must allow 2 title lines",2,titleRegion.lines)
            val sl=WidgetRenderer.titleStaticLayout(titleRegion.text,titleRegion.size,titleRegion.bounds.width(),titleRegion.lines,titleRegion.tight)
            assertEquals("${w.toInt()}x${h.toInt()} long title must wrap to 2 lines",2,sl.lineCount)
            assertTrue("${w.toInt()}x${h.toInt()} must keep short date",sqLayout.regions.any { it.text=="CN 20/12" })
            for((i,a) in sqLayout.regions.withIndex()) {
                sqLayout.regions.drop(i+1).forEach { b ->
                    assertFalse("${w.toInt()}x${h.toInt()} '${a.text}' intersects '${b.text}'",RectF.intersects(a.bounds,b.bounds))
                }
            }
        }
        val gridPlan=WidgetRenderer.plan(events,290f,158f,WidgetConfig(style=WidgetStyle.GRID,theme=WidgetTheme.DARK),context)
        val gridFirst=WidgetRenderer.slotLayout(gridPlan.slots.first(),gridPlan,290f,158f,clock=clock)
        val gridTitle=gridFirst.regions.first { it.text==repeating.title }
        assertEquals("4x2 grid tile must allow 2 title lines",2,gridTitle.lines)
        assertEquals("4x2 grid long title must wrap to 2 lines",2,
            WidgetRenderer.titleStaticLayout(gridTitle.text,gridTitle.size,gridTitle.bounds.width(),gridTitle.lines,gridTitle.tight).lineCount)
        assertTrue("4x2 grid tile must show short date",gridFirst.regions.any { it.text=="CN 20/12" })
    }
}

package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DawnThemeTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        DeviceTier.override=null
        ShadowToast.reset()
    }

    @After fun cleanup() {
        DeviceTier.override=null
    }

    @Test fun emptyPrefsKeepClassicDefaultsAndDawnSetSwitchesEverything() {
        val store=EventStore(context)
        assertEquals(AppTheme.OLED,store.appTheme())
        assertEquals(0,store.accentIndex())
        assertEquals(WidgetTheme.AUTO,store.defaultWidgetTheme())
        store.applyDawnSet()
        assertEquals(AppTheme.DAWN,store.appTheme())
        assertEquals(ReferenceUi.DAWN_ACCENT_INDEX,store.accentIndex())
        assertEquals(WidgetTheme.DAWN,store.defaultWidgetTheme())
        assertEquals(WidgetTheme.DAWN,store.config(909).theme)

        ReferenceUi.applyTheme(context)
        assertEquals(AppTheme.DAWN,ReferenceUi.theme)
        assertEquals(DawnArt.ACCENT_SOLID,ReferenceUi.ACCENT)
        assertNotNull(ReferenceUi.ACCENT_GRADIENT)
        assertArrayEquals(DawnArt.ACCENT_GRADIENT,ReferenceUi.ACCENT_GRADIENT)

        // Existing saved choices must stay intact.
        store.setAppTheme(AppTheme.OLED)
        store.setAccentIndex(0)
        store.setDefaultWidgetTheme(WidgetTheme.DARK)
        ReferenceUi.applyTheme(context)
        assertEquals(AppTheme.OLED,store.appTheme())
        assertEquals(0,store.accentIndex())
        assertEquals(WidgetTheme.DARK,store.defaultWidgetTheme())
        assertNull(ReferenceUi.ACCENT_GRADIENT)
    }

    @Test fun accentsKeepOriginalOrderAndAppendDawnAtEnd() {
        val accents=ReferenceUi.ACCENTS
        assertEquals(7,accents.size)
        assertEquals(
            listOf("Xanh dương","Cam","Xanh lá","Tím","Hồng","Xanh ngọc","Bình minh"),
            accents.map { it.first }
        )
        assertEquals(Color.rgb(10,132,255),accents[0].second)
        assertEquals(DawnArt.ACCENT_SOLID,accents[ReferenceUi.DAWN_ACCENT_INDEX].second)
    }

    @Test fun dawnWidgetRendersAcrossAllEightSizesAndArtworkSavesToPhotoStorage() {
        val events=listOf(
            Event(1,"Tết Nguyên Đán",LocalDate.now().plusDays(23),palette=0),
            Event(2,"Sinh nhật",LocalDate.now().plusDays(5),palette=2),
            Event(3,"Chuyến đi Đà Lạt",LocalDate.now().plusDays(42),palette=4)
        )
        val outDir=java.io.File("build/test-evidence/dawn-widgets").apply { mkdirs() }
        for(preset in WidgetPreset.entries) {
            val size=WidgetEngine.sizes(android.os.Bundle(),preset).single()
            val config=WidgetConfig(theme=WidgetTheme.DAWN)
            val plan=WidgetRenderer.plan(events,size.width,size.height,config,context)
            val bmp=WidgetRenderer.render(events,size.width,size.height,config,context)
            assertTrue("Widget ${preset.name} must render non-empty",bmp.width>0 && bmp.height>0)
            if(plan.slots.size<=1) {
                // Single-event Dawn widget has smooth cream paper border (holes punched inside) and dark eclipse interior.
                assertTrue("Single Dawn widget ${preset.name} should have cream stamp frame",(bmp.width/3 until bmp.width*2/3).any { Color.luminance(bmp.getPixel(it,1))>.7f })
                var darkPixels=0;var totalSampled=0
                val x0=bmp.width/6;val x1=bmp.width*5/6;val y0=bmp.height/6;val y1=bmp.height*5/6
                var y=y0
                while(y<y1) {
                    var x=x0
                    while(x<x1) {
                        totalSampled++
                        if(Color.luminance(bmp.getPixel(x,y))<.18f) darkPixels++
                        x+=4
                    }
                    y+=4
                }
                assertTrue("Single Dawn widget ${preset.name} should keep dark eclipse interior ($darkPixels/$totalSampled)",darkPixels*5>=totalSampled)
            } else {
                // Multi-event Dawn widget uses dark rounded container.
                assertTrue("Multi Dawn widget ${preset.name} background should remain dark",Color.luminance(bmp.getPixel(bmp.width/2,bmp.height-6))<.25f)
            }
            java.io.File(outDir,"dawn-${preset.columns}x${preset.rows}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
            bmp.recycle()
        }
        // Explicit 4x2 list widget with mini stamps on left and thin numbers on right.
        val list4x2=WidgetRenderer.render(events,290f,158f,WidgetConfig(style=WidgetStyle.LIST,theme=WidgetTheme.DAWN),context)
        assertTrue(list4x2.width>0 && list4x2.height>0)
        assertTrue("Dawn list widget surface should stay dark",Color.luminance(list4x2.getPixel(list4x2.width-12,list4x2.height-12))<.25f)
        java.io.File(outDir,"dawn-list-4x2.png").outputStream().use { list4x2.compress(Bitmap.CompressFormat.PNG,100,it) }
        list4x2.recycle()

        // Low-tier device skips grain/stars cleanly without throwing
        DeviceTier.override=true
        val lowBmp=Bitmap.createBitmap(180,320,Bitmap.Config.ARGB_8888)
        DawnArt.drawBackground(Canvas(lowBmp),180f,320f,lowTier=true)
        assertEquals(255,Color.alpha(lowBmp.getPixel(10,300)))

        // Artwork renders 1080x1920 and persists via PhotoStorage
        val art=DawnArt.render(270,480)
        assertEquals(270,art.width);assertEquals(480,art.height)
        val saved=PhotoStorage.saveBitmap(context,art)
        assertNotNull(PhotoStorage.file(context,saved)?.takeIf { it.exists() })
    }

    @Test fun dawnSetOneTapAppliesBundleWithoutChangingLauncherIcon() {
        val store=EventStore(context)
        store.setAppTheme(AppTheme.OLED)
        store.setAccentIndex(0)
        store.setDefaultWidgetTheme(WidgetTheme.DARK)
        store.setShareStyle(ShareStyle.CARD)
        store.setDefaults(Event(0,"Cũ",LocalDate.now().plusDays(14),palette=0,gradientStyle=GradientStyle.DIAGONAL,photoFrame=PhotoFrame.ROUNDED))
        store.setDefaultWidgetConfig(WidgetConfig(theme=WidgetTheme.DARK,glassStyle=GlassStyle.EVEN,glassSheen=GlassSheen.SOFT,border=WidgetBorder.NONE,progressBar=ProgressStyle.NONE,numberFont=NumberFont.DEFAULT))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val iconBefore=AppAppearance.selected(activity)
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=ShadowDialog.getLatestDialog().window!!.decorView
            views(settings).filterIsInstance<ReferenceRow>().first { it.titleView.text.toString()==tr("Bộ Bình minh") }.performClick()
            settle()

            assertEquals(AppTheme.DAWN,store.appTheme())
            assertEquals(ReferenceUi.DAWN_ACCENT_INDEX,store.accentIndex())
            assertEquals(WidgetTheme.DAWN,store.defaultWidgetTheme())
            assertEquals(ShareStyle.STAMP,store.shareStyle())
            val defEvent=store.newEvent()
            assertEquals(WidgetRenderer.DAWN_PALETTE_INDEX,defEvent.palette)
            assertEquals(GradientStyle.STAMP,defEvent.gradientStyle)
            assertEquals(PhotoFrame.STAMP,defEvent.photoFrame)
            val defWidget=store.config(777)
            assertEquals(WidgetTheme.DAWN,defWidget.theme)
            assertEquals(NumberFont.STAMP,defWidget.numberFont)
            assertEquals(GlassStyle.GRAIN,defWidget.glassStyle)
            assertEquals(GlassSheen.RIM,defWidget.glassSheen)
            assertEquals(WidgetBorder.STAMP,defWidget.border)
            assertEquals(ProgressStyle.CONSTELLATION,defWidget.progressBar)
            assertEquals("Dawn set must not auto-change launcher icon alias",iconBefore,AppAppearance.selected(activity))

            // Icon is only suggested via confirmation dialog "Đổi biểu tượng sang Tem?"
            val prompt=ShadowDialog.getLatestDialog()
            val promptTexts=views(prompt.window!!.decorView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            assertTrue("Expected icon suggestion dialog, got $promptTexts",tr("Đổi biểu tượng sang Tem?") in promptTexts)
            prompt.dismiss();settle()
            assertEquals("Dismissing icon prompt keeps previous icon",iconBefore,AppAppearance.selected(activity))
        }
    }

    @Test fun dawnEventPaletteDefaultsNewAndSampleEventsAndSurvivesBackupRoundTrip() {
        val store=EventStore(context)
        // Fresh install keeps the classic sample and new-event palette; Dawn is opt-in.
        val classic=store.events().single()
        assertEquals("Ngày đặc biệt",classic.title)
        assertFalse(WidgetRenderer.isDawnPalette(classic))
        assertFalse(WidgetRenderer.isDawnPalette(store.newEvent()))
        store.applyDawnSet()
        val fresh=store.newEvent()
        val sample=fresh.copy(id=classic.id,title=classic.title)
        assertEquals(WidgetRenderer.DAWN_PALETTE_INDEX,fresh.palette)
        assertTrue(WidgetRenderer.isDawnPalette(fresh))

        // Existing saved event with old palette index stays untouched
        val legacy=store.save(Event(0,"Sự kiện cũ",LocalDate.now().plusDays(10),palette=2))
        assertEquals(2,store.events().first { it.id==legacy.id }.palette)
        assertFalse(WidgetRenderer.isDawnPalette(legacy))

        // EventCodec & BackupArchive preserve Dawn palette and legacy palette across export/import
        val json=BackupArchive.export(context,listOf(sample,legacy))
        val parsedSample=EventCodec.decode(EventCodec.encode(sample))
        assertEquals(WidgetRenderer.DAWN_PALETTE_INDEX,parsedSample.palette)
        assertTrue(WidgetRenderer.isDawnPalette(parsedSample))

        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        val restoredStore=EventStore(context)
        restoredStore.events().forEach { restoredStore.delete(it.id) }
        val importedCount=restoredStore.importJson(json)
        assertEquals(2,importedCount)
        val restored=restoredStore.events()
        assertEquals(WidgetRenderer.DAWN_PALETTE_INDEX,restored.first { it.title=="Ngày đặc biệt" }.palette)
        assertEquals(2,restored.first { it.title=="Sự kiện cũ" }.palette)

        // Custom user event default palette is respected
        restoredStore.setDefaults(restoredStore.defaults().copy(palette=4))
        assertEquals(4,restoredStore.newEvent().palette)

        // Dawn stamp palette renders cleanly in EVENT widget theme (normal and low-tier)
        val outDir=java.io.File("build/test-evidence/dawn-widgets").apply { mkdirs() }
        val stampCard=WidgetRenderer.render(listOf(sample),220f,220f,WidgetConfig(theme=WidgetTheme.EVENT),context)
        assertTrue(stampCard.width>0 && stampCard.height>0)
        java.io.File(outDir,"dawn-stamp-event-square.png").outputStream().use { stampCard.compress(Bitmap.CompressFormat.PNG,100,it) }
        stampCard.recycle()

        DeviceTier.override=true
        val lowCard=WidgetRenderer.render(listOf(sample),290f,158f,WidgetConfig(theme=WidgetTheme.EVENT),context)
        assertTrue(lowCard.width>0 && lowCard.height>0)
        java.io.File(outDir,"dawn-stamp-event-wide-low.png").outputStream().use { lowCard.compress(Bitmap.CompressFormat.PNG,100,it) }
        lowCard.recycle()
        DeviceTier.override=null

        // Dawn is available (not first, not default) in the EventEditorActivity palette strip
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            val paletteNames=WidgetRenderer.palettes.map { tr(it.name) }.toSet()
            val swatches=views(root).filterIsInstance<Button>().filter { it.text.toString() in paletteNames }
            assertTrue("Expected palette swatches in editor",swatches.isNotEmpty())
            assertTrue(swatches.any { it.text.toString()==tr("Bình minh") })
        }
    }

    @Test fun dawnAlbumLayoutAppliesOnlyWhenDawnThemeIsActiveAndPreservesInteractions() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val first=store.save(Event(0,"Năm mới 2027",LocalDate.now().plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX))
        val second=store.save(Event(0,"Sinh nhật mẹ",LocalDate.now().plusDays(14),palette=2))
        val third=store.save(Event(0,"Lương tháng 12",LocalDate.now().plusDays(5),palette=1))
        store.save(Event(0,"Du lịch Đà Lạt",LocalDate.now().plusDays(30),palette=0))

        // 1. In DAWN theme: hero stamp + "SẮP TỚI" header + 2-column stamp grid; no SwipeEventRow in main list.
        store.setAppTheme(AppTheme.DAWN)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1179,2556)
            val all=views(decor)
            assertNotNull("DAWN home must render stamp album",all.firstOrNull { it.tag=="dawn_stamp_album" })
            val hero=all.firstOrNull { it.tag=="dawn_hero_stamp" }
            assertNotNull("DAWN home must render hero stamp",hero)
            assertNotNull("DAWN home must render upcoming header",all.firstOrNull { it.tag=="dawn_upcoming_header" })
            assertNotNull("DAWN home must render 2-col stamp grid",all.firstOrNull { it.tag=="dawn_stamp_grid" })
            assertTrue("DAWN album replaces flat SwipeEventRow list",all.filterIsInstance<SwipeEventRow>().isEmpty())

            // Capture visual evidence screenshot.
            val bmp=Bitmap.createBitmap(1179,2556,Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(bmp))
            val outDir=java.io.File("build/test-evidence/dawn-b1").apply { mkdirs() }
            java.io.File(outDir,"dawn-home-album.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
            bmp.recycle()

            // Tap hero opens EventEditorActivity for the nearest event (third = 5 days).
            hero!!.performClick()
            val started=shadowOf(activity).nextStartedActivity
            assertNotNull(started)
            assertEquals(EventEditorActivity::class.java.name,started.component?.className)
            assertEquals(third.id,started.getLongExtra("event_id",0))

            // Long-press opens action menu (Chia sẻ / Lưu trữ / Xóa).
            assertTrue(hero.performLongClick())
            val menu=ReferenceUi.lastMenu
            assertNotNull("Long press on stamp should open action menu",menu)
            val menuTexts=views(menu!!.contentView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            assertTrue(tr("Chia sẻ") in menuTexts)
            assertTrue(tr("Lưu trữ") in menuTexts)
            assertTrue(tr("Xóa") in menuTexts)
            menu.dismiss()

            // Search filters stamps cleanly.
            val search=all.filterIsInstance<android.widget.EditText>().first()
            search.setText("Đà Lạt")
            val filteredTexts=views(decor).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            assertTrue("Du lịch Đà Lạt" in filteredTexts)
            assertFalse("Sinh nhật mẹ" in filteredTexts)
        }

        // 2. Detail screen in DAWN renders portrait stamp & section header (normal & low-tier).
        for(low in listOf(false,true)) {
            DeviceTier.override=low
            val intent=android.content.Intent(context,EventEditorActivity::class.java).putExtra("event_id",first.id)
            Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
                val decor=controller.get().window.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1179,2556)
                settle()
                val all=views(decor)
                assertNotNull(all.firstOrNull { it.tag=="editor_preview_card" })
                assertTrue(all.filterIsInstance<android.widget.TextView>().any { it.text.toString()==tr("Thiết lập sự kiện") })
                if(!low) {
                    val bmp=Bitmap.createBitmap(1179,2556,Bitmap.Config.ARGB_8888)
                    decor.draw(Canvas(bmp))
                    val outDir=java.io.File("build/test-evidence/dawn-b1").apply { mkdirs() }
                    java.io.File(outDir,"dawn-detail.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
                    bmp.recycle()
                }
            }
        }
        DeviceTier.override=null

        // 3. Non-DAWN themes MUST keep the original SwipeEventRow list layout (never stamp album).
        for(other in listOf(AppTheme.OLED,AppTheme.GRAY,AppTheme.GLASS)) {
            store.setAppTheme(other)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val all=views(controller.get().window.decorView)
                assertNull("$other must not use dawn_stamp_album",all.firstOrNull { it.tag=="dawn_stamp_album" })
                assertEquals("$other must keep SwipeEventRow list",4,all.filterIsInstance<SwipeEventRow>().size)
            }
        }
        assertEquals(second.title,store.events().first { it.id==second.id }.title)
    }

    @Test fun dawnStampHandlesAllCountdownStatesWithoutOverlapOrCreamCollision() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now()
        // Test hero = TODAY (long custom message + repeat), plus grid stamps covering upcoming, past, live clock, and today.
        store.save(Event(0,"Ngày nhận lương tháng này",today,palette=1,repeat=RepeatUnit.MONTHS,todayMessage="Ngày bạn mong đợi đã đến rồi đó nha bạn ơi"))
        store.save(Event(0,"Du lịch Nhật Bản",today.plusDays(14),palette=0))
        store.save(Event(0,"Kỳ thi cuối kỳ",today.plusDays(18),palette=WidgetRenderer.DAWN_PALETTE_INDEX))
        store.save(Event(0,"Hạn đã qua",today.minusDays(5),palette=2,after=AfterPolicy.COUNT_UP))
        store.save(Event(0,"Đếm ngược trực tiếp",today.plusDays(2),palette=4,display=DisplayMode.LIVE))
        store.setAppTheme(AppTheme.DAWN)

        for(lang in listOf("vi","en")) {
            store.setLanguage(lang)
            Lang.load(context)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val decor=controller.get().window.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1179,2556)
                val all=views(decor)
                val stamps=all.filter { it.tag=="dawn_hero_stamp" || it.tag?.toString()?.startsWith("dawn_grid_stamp_")==true }
                assertEquals(5,stamps.size)
                val density=context.resources.displayMetrics.density
                for(stamp in stamps) {
                    val counter=views(stamp).first { it.tag=="dawn_stamp_counter" }
                    val info=views(stamp).first { it.tag=="dawn_stamp_info" }
                    val num=views(stamp).first { it.tag=="dawn_stamp_num" } as android.widget.TextView
                    val counterRect=android.graphics.Rect(counter.left,counter.top,counter.right,counter.bottom)
                    val infoRect=android.graphics.Rect(info.left,info.top,info.right,info.bottom)
                    assertFalse("$lang ${stamp.tag}: counter $counterRect must not overlap info $infoRect",
                        android.graphics.Rect.intersects(counterRect,infoRect))
                    val pad=(if(stamp.tag=="dawn_hero_stamp") 7f else 6f)*density
                    val innerH=(stamp.height-pad*2).coerceAtLeast(1f)
                    val creamLine=(pad+innerH*0.70f).toInt()+2
                    assertTrue("$lang ${stamp.tag}: info bottom ${info.bottom} must stay above cream $creamLine",info.bottom<=creamLine)
                    assertTrue("$lang ${stamp.tag}: counter right ${counter.right} must fit inside stamp ${stamp.width}",counter.right<=stamp.width)
                    val scaledDensity=context.resources.displayMetrics.scaledDensity
                    assertTrue("$lang ${stamp.tag}: num textSize <= 44sp",num.textSize/scaledDensity<=44.1f)
                }
                val hero=stamps.first { it.tag=="dawn_hero_stamp" }
                val heroNum=views(hero).first { it.tag=="dawn_stamp_num" } as android.widget.TextView
                assertEquals(tr("Hôm nay"),heroNum.text.toString())
                val heroNote=views(hero).firstOrNull { it.tag=="dawn_stamp_today_note" } as? android.widget.TextView
                assertNotNull("Today hero stamp must show today message on its own line",heroNote)
                assertEquals(1,heroNote!!.maxLines)
            }
        }
    }

    @Test fun unifiedDrawStampHasDarkPlanetVibrantGlowAndBrightCreamBottom() {
        for((w,h) in listOf(346 to 180,160 to 160,156 to 290)) {
            val bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            DawnArt.drawStamp(Canvas(bmp),w.toFloat(),h.toFloat(),lowTier=true,readabilityScrim=true,dawnDefault=true)
            // Upper-left planet stays deep black for high-contrast title/date text.
            val planetPx=bmp.getPixel((w*0.20f).toInt(),(h*0.28f).toInt())
            assertTrue("${w}x${h} planet must be dark (lum=${Color.luminance(planetPx)})",Color.luminance(planetPx)<0.08f)
            // Bottom 30% transitions to bright luminous warm cream even with readabilityScrim=true.
            val bottomPx=bmp.getPixel((w*0.50f).toInt(),(h*0.95f).toInt())
            assertTrue("${w}x${h} bottom cream must stay bright (lum=${Color.luminance(bottomPx)})",Color.luminance(bottomPx)>0.65f)
            // Right flank contains both cobalt blue and vivid red-orange hues.
            var sawBlue=false;var sawOrange=false
            for(y in (h*0.10f).toInt() until (h*0.85f).toInt() step 2) {
                for(x in (w*0.45f).toInt() until (w*0.95f).toInt() step 2) {
                    val px=bmp.getPixel(x,y)
                    val r=Color.red(px);val g=Color.green(px);val b=Color.blue(px)
                    if(b>r+35 && b>110) sawBlue=true
                    if(r>b+45 && r>150 && g<r) sawOrange=true
                }
            }
            assertTrue("${w}x${h} Dawn stamp must glow with cobalt blue",sawBlue)
            assertTrue("${w}x${h} Dawn stamp must glow with red-orange",sawOrange)
            // Top-right corner where the counter numeral + unit sit must stay dark for clear readability.
            val counterZonePx=bmp.getPixel((w*0.86f).toInt(),(h*0.14f).toInt())
            assertTrue("${w}x${h} top-right counter zone must stay dark (lum=${Color.luminance(counterZonePx)})",Color.luminance(counterZonePx)<0.18f)
            bmp.recycle()
        }
    }

    @Test fun dawnOptionsAreAtEndOfEnumsAndLegacyJsonDecodesCompatibly() {
        // Every Dawn display option must be appended at the END of its enum so existing ordinals/saved choices never shift.
        assertEquals(AppTheme.DAWN,AppTheme.entries.last())
        assertEquals(WidgetTheme.DAWN,WidgetTheme.entries.last())
        assertEquals(GradientStyle.STAMP,GradientStyle.entries.last())
        assertEquals(ColorHarmony.Kind.DAWN,ColorHarmony.Kind.entries.last())
        assertEquals(NumberFont.STAMP,NumberFont.entries.last())
        assertEquals(GlassStyle.GRAIN,GlassStyle.entries.last())
        assertEquals(GlassSheen.RIM,GlassSheen.entries.last())
        assertEquals(WidgetBorder.STAMP,WidgetBorder.entries.last())
        assertEquals(PhotoFrame.STAMP,PhotoFrame.entries.last())
        assertEquals(ProgressStyle.CONSTELLATION,ProgressStyle.entries.last())
        assertEquals(ShareStyle.STAMP,ShareStyle.entries.last())
        assertEquals("LauncherStamp",AppAppearance.aliases.last())
        assertEquals(tr("Tem"),AppAppearance.labels.last())

        // ColorHarmony Dawn triad matches spec (#2F6BFF, #FF4A2A, #FFE9D6).
        assertEquals(Triple(DawnArt.BLUE,DawnArt.ORANGE,DawnArt.CREAM),ColorHarmony.triad(Color.BLUE,ColorHarmony.Kind.DAWN))

        // Legacy boolean JSON fields (glassSheen, border, progressBar) decode cleanly to old equivalents.
        val legacyTrue=EventCodec.widget(org.json.JSONObject("""{"theme":"GLASS","glassSheen":true,"border":true,"progressBar":true}"""))
        assertEquals(GlassSheen.SOFT,legacyTrue.glassSheen)
        assertEquals(WidgetBorder.THIN,legacyTrue.border)
        assertEquals(ProgressStyle.BAR,legacyTrue.progressBar)

        val legacyFalse=EventCodec.widget(org.json.JSONObject("""{"theme":"GLASS","glassSheen":false,"border":false,"progressBar":false}"""))
        assertEquals(GlassSheen.NONE,legacyFalse.glassSheen)
        assertEquals(WidgetBorder.NONE,legacyFalse.border)
        assertEquals(ProgressStyle.NONE,legacyFalse.progressBar)

        val legacyMissing=EventCodec.widget(org.json.JSONObject("""{"theme":"DARK"}"""))
        assertEquals(GlassSheen.SOFT,legacyMissing.glassSheen)
        assertEquals(WidgetBorder.NONE,legacyMissing.border)
        assertEquals(ProgressStyle.NONE,legacyMissing.progressBar)
        assertEquals(GlassStyle.EVEN,legacyMissing.glassStyle)
        assertEquals(NumberFont.DEFAULT,legacyMissing.numberFont)

        // New Dawn enum values round-trip cleanly.
        val dawnCfg=WidgetConfig(
            theme=WidgetTheme.GLASS,
            glassStyle=GlassStyle.GRAIN,
            glassSheen=GlassSheen.RIM,
            border=WidgetBorder.STAMP,
            progressBar=ProgressStyle.CONSTELLATION,
            numberFont=NumberFont.STAMP
        )
        assertEquals(dawnCfg,EventCodec.widget(EventCodec.widget(dawnCfg)))

        val legacyEvent=EventCodec.decode(org.json.JSONObject("""{"id":5,"title":"Cũ","date":"2026-12-25"}"""))
        assertEquals(GradientStyle.DIAGONAL,legacyEvent.gradientStyle)
        assertEquals(PhotoFrame.ROUNDED,legacyEvent.photoFrame)

        val dawnEvent=legacyEvent.copy(gradientStyle=GradientStyle.STAMP,photoFrame=PhotoFrame.STAMP)
        assertEquals(dawnEvent,EventCodec.decode(EventCodec.encode(dawnEvent)))

        // Fresh install keeps classic options; the Dawn set switches store, new event, new widget, and share style.
        val store=EventStore(context)
        assertEquals(ShareStyle.CARD,store.shareStyle())
        assertFalse(store.config(998).border==WidgetBorder.STAMP)
        store.applyDawnSet()
        assertEquals(ShareStyle.STAMP,store.shareStyle())
        assertEquals(GradientStyle.STAMP,store.newEvent().gradientStyle)
        assertEquals(PhotoFrame.STAMP,store.newEvent().photoFrame)
        val freshWidget=store.config(999)
        assertEquals(WidgetTheme.DAWN,freshWidget.theme)
        assertEquals(NumberFont.STAMP,freshWidget.numberFont)
        assertEquals(GlassStyle.GRAIN,freshWidget.glassStyle)
        assertEquals(GlassSheen.RIM,freshWidget.glassSheen)
        assertEquals(WidgetBorder.STAMP,freshWidget.border)
        assertEquals(ProgressStyle.CONSTELLATION,freshWidget.progressBar)
    }

    @Test fun dawnNotificationColorSharePosterAndTopRightCounterReadabilityAcrossPalettes() {
        val store=EventStore(context)
        assertNull(ReminderScheduler.notificationColor(context))
        store.applyDawnSet()
        // Notification tint = #FF6A3D when Dawn theme or accent is active; null otherwise.
        assertEquals(DawnArt.ACCENT_SOLID,ReminderScheduler.notificationColor(context))
        store.setAppTheme(AppTheme.OLED);store.setAccentIndex(0)
        assertNull(ReminderScheduler.notificationColor(context))
        store.setAccentIndex(ReferenceUi.DAWN_ACCENT_INDEX)
        assertEquals(DawnArt.ACCENT_SOLID,ReminderScheduler.notificationColor(context))

        // EventShare stamp poster renders 1080x1350 with perforated cream stamp & dark sky.
        val event=Event(1,"Tết Nguyên Đán",LocalDate.now().plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX)
        val poster=EventShare.renderStampPoster(context,event)
        assertEquals(1080,poster.width)
        assertEquals(1350,poster.height)
        assertTrue("Poster outer sky should be dark",Color.luminance(poster.getPixel(40,40))<0.10f)
        poster.recycle()

        // Top-right counter region stays dark across bright event palettes too (teal, sunset, amber).
        for(paletteIdx in listOf(1,2,4,WidgetRenderer.DAWN_PALETTE_INDEX)) {
            val (s,e)=WidgetRenderer.colors(event.copy(palette=paletteIdx))
            val bmp=Bitmap.createBitmap(180,180,Bitmap.Config.ARGB_8888)
            DawnArt.drawStamp(Canvas(bmp),180f,180f,lowTier=true,readabilityScrim=true,
                startColor=if(paletteIdx==WidgetRenderer.DAWN_PALETTE_INDEX) null else s,
                endColor=if(paletteIdx==WidgetRenderer.DAWN_PALETTE_INDEX) null else e,
                dawnDefault=paletteIdx==WidgetRenderer.DAWN_PALETTE_INDEX)
            val topRightLum=Color.luminance(bmp.getPixel(154,24))
            assertTrue("Palette $paletteIdx top-right counter zone must stay dark (lum=$topRightLum)",topRightLum<0.20f)
            bmp.recycle()
        }

        // New Dawn widget options render cleanly without throwing.
        val dawnWidget=WidgetRenderer.render(
            listOf(event),220f,180f,
            WidgetConfig(theme=WidgetTheme.GLASS,glassStyle=GlassStyle.GRAIN,glassSheen=GlassSheen.RIM,border=WidgetBorder.STAMP,progressBar=ProgressStyle.CONSTELLATION,numberFont=NumberFont.STAMP),
            context
        )
        assertTrue(dawnWidget.width>0 && dawnWidget.height>0)
        assertTrue("Stamp widget border should be cream paper",(dawnWidget.width/3 until dawnWidget.width*2/3).any { Color.luminance(dawnWidget.getPixel(it,1))>0.7f })
        dawnWidget.recycle()
    }
}

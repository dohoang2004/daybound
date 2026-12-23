package vn.ngayden.countdown

import android.content.Context
import android.content.res.Configuration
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
import kotlin.math.pow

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

    @Test fun legacyThemesAndRainSwitchMigrateOnce() {
        val prefs=context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
        val store=EventStore(context)
        for(saved in listOf(null,"","OLED","GRAY","GLASS","DAWN","LIGHT","SYSTEM")) {
            prefs.edit().putString("app_theme",saved).remove("rain_glass").apply()
            val expected=when(saved) {
                "LIGHT" -> AppTheme.LIGHT
                "SYSTEM" -> AppTheme.SYSTEM
                "GLASS" -> AppTheme.RAIN
                else -> AppTheme.DAWN
            }
            assertEquals(saved,expected,store.appTheme())
            assertEquals(expected.name,prefs.getString("app_theme",null))
            prefs.edit().putBoolean("rain_glass",true).apply()
            assertEquals(AppTheme.RAIN,store.appTheme())
            assertFalse(prefs.contains("rain_glass"))
            store.setAppTheme(AppTheme.LIGHT)
            assertEquals("The old switch must not win twice",AppTheme.LIGHT,store.appTheme())
        }
    }

    @Test fun systemFollowsConfigurationWithoutOverwritingPreference() {
        val store=EventStore(context)
        store.setAppTheme(AppTheme.SYSTEM)
        for((mode,expected) in listOf(Configuration.UI_MODE_NIGHT_YES to AppTheme.DAWN,Configuration.UI_MODE_NIGHT_NO to AppTheme.LIGHT)) {
            val config=Configuration(context.resources.configuration)
            config.uiMode=(config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
            ReferenceUi.applyTheme(context.createConfigurationContext(config))
            assertEquals(expected,ReferenceUi.theme)
            assertEquals(AppTheme.SYSTEM,store.appTheme())
        }
    }

    @Test fun bothThemesMeetWcagContrast() {
        fun linear(value:Int):Double {
            val v=value/255.0
            return if(v<=0.04045) v/12.92 else ((v+0.055)/1.055).pow(2.4)
        }
        fun luminance(c:Int)=0.2126*linear(Color.red(c))+0.7152*linear(Color.green(c))+0.0722*linear(Color.blue(c))
        fun contrast(a:Int,b:Int):Double {
            val x=luminance(a);val y=luminance(b)
            return (maxOf(x,y)+0.05)/(minOf(x,y)+0.05)
        }
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT)) {
            EventStore(context).setAppTheme(theme)
            ReferenceUi.applyTheme(context)
            assertTrue(contrast(ReferenceUi.TEXT,ReferenceUi.BACKGROUND)>=4.5)
            assertTrue(contrast(ReferenceUi.MUTED,ReferenceUi.BACKGROUND)>=3.0)
            assertTrue(contrast(ReferenceUi.ON_ACCENT,ReferenceUi.ACCENT)>=4.5)
        }
    }

    @Test fun emptyPrefsUseNightAndDawnSetSwitchesEverything() {
        val store=EventStore(context)
        assertEquals(AppTheme.DAWN,store.appTheme())
        assertEquals(0,store.accentIndex())
        assertEquals(WidgetTheme.AUTO,store.defaultWidgetTheme())
        store.applyDawnSet()
        assertEquals(AppTheme.DAWN,store.appTheme())
        assertEquals(ReferenceUi.DAWN_ACCENT_INDEX,store.accentIndex())
        assertEquals(WidgetTheme.DAWN,store.defaultWidgetTheme())
        assertEquals(WidgetTheme.DAWN,store.config(909).theme)

        ReferenceUi.applyTheme(context)
        assertEquals(AppTheme.DAWN,ReferenceUi.theme)
        assertEquals(0xFFECE6DA.toInt(),ReferenceUi.ACCENT)
        assertNull(ReferenceUi.ACCENT_GRADIENT)

        // Existing saved choices must stay intact.
        store.setAppTheme(AppTheme.LIGHT)
        store.setAccentIndex(0)
        store.setDefaultWidgetTheme(WidgetTheme.DARK)
        ReferenceUi.applyTheme(context)
        assertEquals(AppTheme.LIGHT,store.appTheme())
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
        for(preset in WidgetPreset.days) {
            val size=WidgetEngine.sizes(android.os.Bundle(),preset).single()
            val config=WidgetConfig(theme=WidgetTheme.DAWN)
            val plan=WidgetRenderer.plan(events,size.width,size.height,config,context)
            val bmp=WidgetRenderer.render(events,size.width,size.height,config,context)
            assertTrue("Widget ${preset.name} must render non-empty",bmp.width>0 && bmp.height>0)
            if(plan.slots.size<=1) {
                // Single-event Dawn widget uses smooth dark rounded card (no cream paper edge) and dark eclipse disc interior.
                assertTrue("Single Dawn widget ${preset.name} must NOT have cream paper border",
                    Color.luminance(bmp.getPixel(bmp.width/2,2))<0.35f)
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
                assertTrue("Single Dawn widget ${preset.name} should keep dark sky & eclipse disc ($darkPixels/$totalSampled)",darkPixels*5>=totalSampled)
            } else {
                // Multi-event Dawn widget keeps dark night sky at the top (rising dawn light rises from the bottom).
                assertTrue("Multi Dawn widget ${preset.name} top night sky should remain dark",Color.luminance(bmp.getPixel(bmp.width/2,6))<.25f)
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
        store.setAppTheme(AppTheme.LIGHT)
        store.setAccentIndex(0)
        store.setDefaultWidgetTheme(WidgetTheme.DARK)
        store.setShareStyle(ShareStyle.CARD)
        store.setDefaults(Event(0,"Cũ",LocalDate.now().plusDays(14),palette=0,gradientStyle=GradientStyle.DIAGONAL,photoFrame=PhotoFrame.ROUNDED))
        store.setDefaultWidgetConfig(WidgetConfig(theme=WidgetTheme.DARK,glassStyle=GlassStyle.EVEN,glassSheen=GlassSheen.SOFT,border=WidgetBorder.NONE,progressBar=ProgressStyle.NONE,numberFont=NumberFont.DEFAULT))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            AppAppearance.choose(4)
            val iconBefore=AppAppearance.selected(activity)
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(activity)
            views(openFold(settings,"settings_look")).first { it.tag=="settings_home_style" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="home_style_dawn" }.performClick()
            settle()

            assertEquals(AppTheme.DAWN,store.appTheme())
            assertEquals(ReferenceUi.DAWN_ACCENT_INDEX,store.accentIndex())
            assertEquals(WidgetTheme.DAWN,store.defaultWidgetTheme())
            assertEquals(ShareStyle.DAWN,store.shareStyle())
            val defEvent=store.newEvent()
            assertEquals(WidgetRenderer.DAWN_PALETTE_INDEX,defEvent.palette)
            assertEquals(GradientStyle.STAMP,defEvent.gradientStyle)
            assertEquals(PhotoFrame.ROUNDED,defEvent.photoFrame)
            val defWidget=store.config(777)
            assertEquals(WidgetTheme.DAWN,defWidget.theme)
            assertEquals(NumberFont.STAMP,defWidget.numberFont)
            assertEquals(GlassStyle.GRAIN,defWidget.glassStyle)
            assertEquals(GlassSheen.RIM,defWidget.glassSheen)
            assertEquals(WidgetBorder.NONE,defWidget.border)
            assertEquals(ProgressStyle.CONSTELLATION,defWidget.progressBar)
            assertEquals("Dawn set must not auto-change launcher icon alias",iconBefore,AppAppearance.selected(activity))

            // Icon is only suggested via confirmation dialog "Đổi biểu tượng sang Nhật thực?"
            val prompt=ShadowDialog.getLatestDialog()
            val promptTexts=views(prompt.window!!.decorView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            assertTrue("Expected Eclipse icon suggestion dialog, got $promptTexts",tr("Đổi biểu tượng sang Nhật thực?") in promptTexts)
            prompt.dismiss();settle()
            assertEquals("Dismissing icon prompt keeps previous icon",iconBefore,AppAppearance.selected(activity))
        }
    }

    @Test fun dawnSetConfirmSwitchesIconToEclipse() {
        val store=EventStore(context)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            AppAppearance.choose(4)
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(activity)
            views(openFold(settings,"settings_look")).first { it.tag=="settings_home_style" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="home_style_dawn" }.performClick()
            settle()
            val prompt=ShadowDialog.getLatestDialog().window!!.decorView
            val confirmBtn=views(prompt).filterIsInstance<ReferenceRow>().first { it.titleView.text.toString()==tr("Đổi biểu tượng") }
            confirmBtn.performClick()
            settle()
            assertEquals(0,AppAppearance.selected(activity))
        }
        assertEquals(ShareStyle.DAWN,store.effectiveShareStyle())
    }

    @Test fun newEventsTakeTheLeastUsedColour() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        fun add()=store.save(store.newEvent().copy(title="Sự kiện"))
        assertEquals(listOf(0,1,2,3,4,0),List(6) { add().palette })
        // A colour freed by a deleted or archived event comes back first; custom colours do not count.
        store.delete(store.events().first { it.palette==3 }.id)
        assertEquals(3,store.newEvent().palette)
        val events=store.events()
        store.save(events.first { it.palette==2 }.copy(colorStart=android.graphics.Color.RED))
        store.archive(events.first { it.palette==4 },true)
        assertEquals(listOf(2,3,4),List(3) { store.saveNew(Event(0,"Từ lịch",LocalDate.now())).palette })
        // The Dawn stamp stays the default only while the Dawn home is on.
        store.applyDawnSet()
        assertEquals(WidgetRenderer.DAWN_PALETTE_INDEX,store.newEvent().palette)
        store.setHomeStyle(HomeStyle.V7)
        assertTrue(store.newEvent().palette in 0..4)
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

        // 1. In DAWN theme: rising-sky hero card + SẮP TỚI header + SwipeEventRow progress rows.
        store.setAppTheme(AppTheme.DAWN)
        store.setHomeStyle(HomeStyle.DAWN)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1179,2556)
            val all=views(decor)
            val hero=all.firstOrNull { it.tag=="dawn_hero_card" }
            assertNotNull("DAWN home must render rising-sky hero card",hero)
            assertEquals("DAWN upcoming rows use SwipeEventRow",3,all.filterIsInstance<SwipeEventRow>().size)
            assertNotNull("DAWN upcoming row renders progress view",all.firstOrNull { it.tag=="dawn_row_${second.id}" })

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
            assertNotNull("Long press on hero should open action menu",menu)
            val menuTexts=views(menu!!.contentView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            assertTrue(tr("Chia sẻ") in menuTexts)
            assertTrue(tr("Lưu trữ") in menuTexts)
            assertTrue(tr("Xóa") in menuTexts)
            menu.dismiss()

            // Search filters events cleanly.
            val search=all.filterIsInstance<android.widget.EditText>().first()
            search.setText("Đà Lạt")
            val filteredTexts=views(decor).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            assertTrue("Du lịch Đà Lạt" in filteredTexts)
            assertFalse("Sinh nhật mẹ" in filteredTexts)
        }

        // 2. Detail screen in DAWN renders rising-sky preview card & section header (normal & low-tier).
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
                assertTrue(all.filterIsInstance<android.widget.TextView>().any { it.text.toString()==tr("Khi nào") })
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

        // Calendar layout remains available with every background.
        store.setHomeStyle(HomeStyle.CALENDAR)
        for(other in listOf(AppTheme.DAWN,AppTheme.LIGHT,AppTheme.SYSTEM)) {
            store.setAppTheme(other)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val all=views(controller.get().window.decorView)
                assertNull("$other must not use dawn_hero_card",all.firstOrNull { it.tag=="dawn_hero_card" })
                assertNotNull("$other must render calendar_hero_card",all.firstOrNull { it.tag=="calendar_hero_card" })
                assertEquals("$other must keep SwipeEventRow list for upcoming events",3,all.filterIsInstance<SwipeEventRow>().size)
            }
        }
        assertEquals(second.title,store.events().first { it.id==second.id }.title)
    }

    @Test fun dawnStampHandlesAllCountdownStatesWithoutOverlapOrCreamCollision() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now()
        store.save(Event(0,"Ngày nhận lương tháng này",today,palette=1,repeat=RepeatUnit.MONTHS,todayMessage="Ngày bạn mong đợi đã đến rồi đó nha bạn ơi"))
        store.save(Event(0,"Du lịch Nhật Bản",today.plusDays(14),palette=0))
        store.save(Event(0,"Kỳ thi cuối kỳ",today.plusDays(18),palette=WidgetRenderer.DAWN_PALETTE_INDEX))
        store.save(Event(0,"Hạn đã qua",today.minusDays(5),palette=2,after=AfterPolicy.COUNT_UP))
        store.save(Event(0,"Đếm ngược trực tiếp",today.plusDays(2),palette=4,display=DisplayMode.LIVE))
        store.setAppTheme(AppTheme.DAWN)
        store.setHomeStyle(HomeStyle.DAWN)

        for(lang in listOf("vi","en")) {
            store.setLanguage(lang)
            Lang.load(context)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val decor=controller.get().window.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1179,2556)
                val all=views(decor)
                val hero=all.firstOrNull { it.tag=="dawn_hero_card" } as? DawnSkyHeroCard
                assertNotNull("$lang missing dawn_hero_card",hero)
                assertEquals("$lang expected 4 upcoming swipe rows",4,all.filterIsInstance<SwipeEventRow>().size)
                val heroNum=views(hero!!).first { it.tag=="dawn_sky_number" } as android.widget.TextView
                assertTrue("$lang today hero must render today message",heroNum.text.toString().isNotBlank())
                assertTrue("$lang hero must have non-zero size",hero.width>0 && hero.height>0)
            }
        }
        // Rising sky bar width never overlaps the 96dp counter reserve and scales with progress.
        assertEquals(0f,DawnArt.risingBarWidth(360f,0f,96f),0.01f)
        assertEquals(132f,DawnArt.risingBarWidth(360f,0.5f,96f),0.01f)
        assertEquals(264f,DawnArt.risingBarWidth(360f,1f,96f),0.01f)
        assertEquals(0f,DawnArt.risingBarWidth(80f,1f,96f),0.01f)
    }

    @Test fun unifiedDrawStampHasDarkDiscVibrantEclipseRimAndNightSky() {
        for((w,h) in listOf(340 to 162,164 to 164,194 to 296)) {
            val bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            DawnArt.drawStamp(Canvas(bmp),w.toFloat(),h.toFloat(),lowTier=false,readabilityScrim=true,dawnDefault=true)
            // Left night sky stays dark (no cream paper bottom).
            val skyPx=bmp.getPixel((w*0.12f).toInt(),(h*0.20f).toInt())
            assertTrue("${w}x${h} night sky must stay dark (lum=${Color.luminance(skyPx)})",Color.luminance(skyPx)<0.10f)
            val bottomPx=bmp.getPixel((w*0.25f).toInt(),(h*0.95f).toInt())
            assertTrue("${w}x${h} bottom must stay night sky, not cream paper (lum=${Color.luminance(bottomPx)})",Color.luminance(bottomPx)<0.22f)
            // Centred orb interior stays dark so white numerals read.
            val aspect=w.toFloat()/h
            val discX=when { aspect>1.35f -> w-h*0.50f; else -> w*0.50f }.toInt()
            val discY=when { aspect>1.35f -> h*0.50f; aspect<0.78f -> h*0.40f; else -> h*0.42f }.toInt()
            val discPx=bmp.getPixel(discX,discY)
            assertTrue("${w}x${h} orb must stay saturated enough for white numerals (lum=${Color.luminance(discPx)})",Color.luminance(discPx)<0.3f)
            // Eclipse corona & stripes contain both cobalt blue and vivid red-orange hues.
            var sawBlue=false;var sawOrange=false
            for(y in (h*0.05f).toInt() until (h*0.95f).toInt() step 2) {
                for(x in (w*0.15f).toInt() until (w*0.98f).toInt() step 2) {
                    val px=bmp.getPixel(x,y)
                    val r=Color.red(px);val g=Color.green(px);val b=Color.blue(px)
                    if(b>r+30 && b>110) sawBlue=true
                    if(r>b+40 && r>150 && g<r) sawOrange=true
                }
            }
            assertTrue("${w}x${h} Dawn disc art must glow with cobalt blue",sawBlue)
            assertTrue("${w}x${h} Dawn disc art must glow with red-orange",sawOrange)
            bmp.recycle()
        }
    }

    @Test fun dawnDiscCounterFitsStrictlyInsideCircleAcrossStates() {
        val clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-10T09:41:12Z"),java.time.ZoneOffset.UTC)
        val today=LocalDate.now(clock)
        val cases=listOf(
            Event(1,"Tết Nguyên Đán",today.plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX),
            Event(2,"Đếm dài",today.plusDays(365),palette=0),
            Event(3,"Ngày lương",today,palette=1),
            Event(4,"Đếm giây",today.plusDays(1),time=java.time.LocalTime.of(23,4,30),display=DisplayMode.LIVE,palette=2),
            Event(5,"Đã qua",today.minusDays(5),after=AfterPolicy.COUNT_UP,palette=4)
        )
        fun assertInsideDisc(tag:String,layout:DawnArt.DiscTextLayout,w:Float,h:Float) {
            val r2=layout.discR*layout.discR
            fun checkRect(name:String,rect:android.graphics.RectF) {
                assertTrue("$tag $name outside card ${w}x${h}: $rect",
                    rect.left>=0f && rect.top>=0f && rect.right<=w && rect.bottom<=h)
                for(x in floatArrayOf(rect.left,rect.right)) {
                    for(y in floatArrayOf(rect.top,rect.bottom)) {
                        val dx=x-layout.discCx;val dy=y-layout.discCy
                        assertTrue("$tag $name corner ($x,$y) outside disc (${layout.discCx},${layout.discCy},r=${layout.discR})",
                            dx*dx+dy*dy<=r2+0.5f)
                    }
                }
            }
            checkRect("num '${layout.mainText}'",layout.numRect)
            layout.unitRect?.let { checkRect("unit '${layout.unitText}'",it) }
            layout.badgeRect?.let { checkRect("badge '${layout.badgeText}'",it) }
            assertFalse("$tag main must not contain ellipsis","…" in layout.mainText)
            assertFalse("$tag unit must not contain ellipsis","…" in layout.unitText)
        }

        for(lang in listOf("vi","en")) {
            EventStore(context).setLanguage(lang)
            Lang.load(context)
            for(ev in cases) {
                for((w,h) in listOf(164f to 164f,340f to 162f,220f to 158f,160f to 280f)) {
                    val m=WidgetRenderer.dawnSingleMetrics(ev,w,h,liveSeconds=true,clock=clock)
                    assertInsideDisc("$lang single ${w.toInt()}x${h.toInt()} '${ev.title}'",m.discLayout,w,h)
                }
                for((w,h) in listOf(170f to 162f,170f to 168f,110f to 120f)) {
                    val m=WidgetRenderer.dawnGridCellMetrics(ev,w,h,liveSeconds=true,clock=clock)
                    assertInsideDisc("$lang grid ${w.toInt()}x${h.toInt()} '${ev.title}'",m.discLayout,w,h)
                }
                val listSlot=WidgetRenderer.Slot(ev,0f,0f,340f,56f,WidgetRenderer.Role.COMPACT)
                val listRow=WidgetRenderer.dawnListRowLayout(listSlot,340f,336f,liveSeconds=true,minText=12f,clock=clock,sharedTitleSize=13.5f)
                assertInsideDisc("$lang list '${ev.title}'",listRow.discLayout,340f,56f)
            }
        }
        EventStore(context).setLanguage("vi")
        Lang.load(context)
    }

    @Test fun dawnSplitAndGridCellsKeepWholeUnclippedDiscs() {
        val clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-10T09:41:00Z"),java.time.ZoneOffset.UTC)
        val today=LocalDate.now(clock)
        val events=listOf(
            Event(1,"Du lịch Đà Lạt",today.plusDays(14),palette=0),
            Event(2,"Sinh nhật mẹ",today.plusMonths(1),palette=2),
            Event(3,"Thi cuối kỳ",today.plusWeeks(2),palette=4),
            Event(4,"Tết Nguyên Đán",today.plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX)
        )
        val cases=listOf(
            Triple(340f,162f,WidgetStyle.PAIR),
            Triple(220f,158f,WidgetStyle.PAIR),
            Triple(340f,336f,WidgetStyle.GRID),
            Triple(220f,220f,WidgetStyle.GRID)
        )
        for((w,h,style) in cases) {
            val plan=WidgetRenderer.plan(events,w,h,WidgetConfig(style=style,theme=WidgetTheme.DAWN),context)
            assertTrue("$style ${w.toInt()}x${h.toInt()} must have multiple slots",plan.slots.size>=2)
            for(slot in plan.slots) {
                val m=WidgetRenderer.dawnGridCellMetrics(slot.event,slot.w,slot.h,clock=clock)
                assertTrue("$style ${w.toInt()}x${h.toInt()} disc left ${m.cx-m.r} clipped in slot ${slot.w}x${slot.h}",m.cx-m.r>=0f)
                assertTrue("$style ${w.toInt()}x${h.toInt()} disc right ${m.cx+m.r} clipped in slot ${slot.w}x${slot.h}",m.cx+m.r<=slot.w)
                assertTrue("$style ${w.toInt()}x${h.toInt()} disc top ${m.cy-m.r} clipped in slot ${slot.w}x${slot.h}",m.cy-m.r>=0f)
                assertTrue("$style ${w.toInt()}x${h.toInt()} disc bottom ${m.cy+m.r} clipped in slot ${slot.w}x${slot.h}",m.cy+m.r<=slot.h)
                assertTrue("$style ${w.toInt()}x${h.toInt()} disc must not overlap title (${m.cy+m.r} vs ${m.titleRect.top})",m.cy+m.r<=m.titleRect.top)
            }
        }
    }

    @Test fun renderDawnDiscEvidenceSuite() {
        val clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-10T09:41:00Z"),java.time.ZoneOffset.UTC)
        val today=LocalDate.now(clock)
        val evTet=Event(1,"Tết Nguyên Đán",today.plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX,repeat=RepeatUnit.YEARS)
        val evDalat=Event(2,"Du lịch Đà Lạt",today.plusDays(14),palette=0)
        val evMom=Event(3,"Sinh nhật mẹ",today.plusDays(31),palette=2,display=DisplayMode.CUSTOM,units=setOf(CountUnit.MONTHS))
        val evExam=Event(4,"Thi cuối kỳ",today.plusDays(14),palette=4,display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS))
        val evPayday=Event(5,"Ngày lương",today,palette=1)
        val all=listOf(evTet,evDalat,evMom,evExam,evPayday)
        val outDir=java.io.File("build/test-evidence/dawn-disc").apply { mkdirs() }
        fun save(name:String,bmp:Bitmap) {
            assertTrue("$name empty",bmp.width>0 && bmp.height>0)
            java.io.File(outDir,name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
            bmp.recycle()
        }
        save("2x2.png",WidgetRenderer.render(listOf(evTet),164f,164f,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.DAWN),context,clock=clock))
        save("4x2-single.png",WidgetRenderer.render(listOf(evTet),340f,162f,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.DAWN),context,clock=clock))
        save("3x1.png",WidgetRenderer.render(listOf(evTet),200f,56f,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.DAWN),context,clock=clock))
        save("portrait-2x4.png",WidgetRenderer.render(listOf(evTet),128f,272f,WidgetConfig(style=WidgetStyle.SINGLE,theme=WidgetTheme.DAWN),context,clock=clock))
        save("4x2-split.png",WidgetRenderer.render(listOf(evDalat,evMom),340f,162f,WidgetConfig(style=WidgetStyle.PAIR,theme=WidgetTheme.DAWN),context,clock=clock))
        save("4x4-list.png",WidgetRenderer.render(all,340f,336f,WidgetConfig(style=WidgetStyle.LIST,theme=WidgetTheme.DAWN),context,clock=clock))
        save("4x4-grid.png",WidgetRenderer.render(all.take(4),340f,336f,WidgetConfig(style=WidgetStyle.GRID,theme=WidgetTheme.DAWN),context,clock=clock))
        save("list-2x4.png",WidgetRenderer.render(all,128f,272f,WidgetConfig(style=WidgetStyle.AUTO,theme=WidgetTheme.DAWN),context,clock=clock))
        save("list-3x3.png",WidgetRenderer.render(all,200f,200f,WidgetConfig(style=WidgetStyle.LIST,theme=WidgetTheme.DAWN),context,clock=clock))
        save("list-3x4.png",WidgetRenderer.render(all,200f,272f,WidgetConfig(style=WidgetStyle.AUTO,theme=WidgetTheme.DAWN),context,clock=clock))
        save("list-4x4.png",WidgetRenderer.render(all,272f,272f,WidgetConfig(style=WidgetStyle.AUTO,theme=WidgetTheme.DAWN),context,clock=clock))
        save("list-3x2.png",WidgetRenderer.render(all,290f,158f,WidgetConfig(style=WidgetStyle.LIST,theme=WidgetTheme.DAWN),context,clock=clock))
        save("share.png",EventShare.renderDawnPoster(context,evTet,clock=clock))
    }

    @Test fun dawnListCoversAllSizesSmallCardsDropPostmarkAndDetailCounterNeverTruncates() {
        val clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-10T09:41:12Z"),java.time.ZoneOffset.UTC)
        val today=LocalDate.now(clock)
        val events=listOf(
            Event(1,"Tết Nguyên Đán",today.plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX,repeat=RepeatUnit.YEARS),
            Event(2,"Du lịch Đà Lạt",today.plusDays(14),palette=0),
            Event(3,"Sinh nhật mẹ",today.plusDays(31),palette=2),
            Event(4,"Thi cuối kỳ",today.plusDays(18),palette=4),
            Event(5,"Ngày lương",today,palette=1)
        )
        // 1. Dawn LIST works across 2x4, 3x4, 4x4 (auto) and 3x3, 3x2, 2x2 (manual).
        val listSizes=listOf(
            Triple("2x4",128f to 272f,WidgetStyle.AUTO),
            Triple("3x4",200f to 272f,WidgetStyle.AUTO),
            Triple("4x4",272f to 272f,WidgetStyle.AUTO),
            Triple("3x3-auto",240f to 240f,WidgetStyle.AUTO),
            Triple("3x3-manual",200f to 200f,WidgetStyle.LIST),
            Triple("3x2-manual",200f to 128f,WidgetStyle.LIST),
            Triple("2x2-manual",128f to 128f,WidgetStyle.LIST)
        )
        for((label,dims,style) in listSizes) {
            val (w,h)=dims
            val cfg=WidgetConfig(style=style,theme=WidgetTheme.DAWN)
            val plan=WidgetRenderer.plan(events,w,h,cfg,context)
            assertEquals("$label must plan as LIST",WidgetStyle.LIST,plan.style)
            assertTrue("$label must have >=2 list rows",plan.slots.size>=2)
            val bmp=WidgetRenderer.render(events,w,h,cfg,context,clock=clock)
            assertTrue("$label must stay dark Dawn list without cream edge",Color.luminance(bmp.getPixel(bmp.width/2,2))<0.30f)
            assertTrue("$label background must stay dark",Color.luminance(bmp.getPixel(bmp.width-8,bmp.height-8))<0.25f)
            bmp.recycle()
        }

        // 2. Postmarks are removed on ALL Dawn ring single cards (no postmark on any size).
        val evTet=events.first()
        for((w,h) in listOf(164f to 164f,128f to 128f,200f to 56f,200f to 128f,244f to 179f,200f to 200f,128f to 272f,200f to 272f,340f to 162f,290f to 158f,340f to 336f)) {
            val m=WidgetRenderer.dawnSingleMetrics(evTet,w,h,clock=clock)
            assertNull("${w.toInt()}x${h.toInt()} must not draw a postmark",m.postmarkCenter)
        }

        // 3. Wide 4x2 card keeps clean blue-black night sky behind the left text column (no muddy red bleed).
        val wideSky=Bitmap.createBitmap(340,162,Bitmap.Config.ARGB_8888)
        DawnArt.drawDiscCardArtwork(
            Canvas(wideSky),340f,162f,DawnArt.DAWN_PALETTE,
            discCx=259f,discCy=81f,discR=58.32f,peakDeg=156f,glowScale=1.15f,lowTier=false
        )
        for(y in 35..105 step 10) {
            for(x in 20..120 step 10) {
                val px=wideSky.getPixel(x,y)
                val r=Color.red(px);val b=Color.blue(px)
                assertTrue("Left text sky ($x,$y) must stay clean dark blue-black, got rgb($r,${Color.green(px)},$b)",
                    r-b<=16 && Color.luminance(px)<0.06f)
            }
        }
        wideSky.recycle()

        // 4. Detail editor preview renders 2×2 widget preview cleanly in VI and EN.
        val store=EventStore(context)
        store.setAppTheme(AppTheme.DAWN)
        val liveEv=store.save(Event(0,"Du lịch Đà Lạt",today.plusDays(13),time=java.time.LocalTime.of(6,30),display=DisplayMode.LIVE,palette=0))
        for(lang in listOf("vi","en")) {
            store.setLanguage(lang)
            Lang.load(context)
            val intent=android.content.Intent(context,EventEditorActivity::class.java).putExtra("event_id",liveEv.id)
            Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
                val decor=controller.get().window.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1179,2556)
                settle()
                val previewCard=views(decor).firstOrNull { it.tag=="editor_preview_card" } as? ViewGroup
                assertNotNull("$lang editor must render 2×2 preview card",previewCard)
                val img=previewCard!!.getChildAt(0) as android.widget.ImageView
                awaitArtwork()
                assertNotNull("$lang preview bitmap must be non-null",img.drawable)
                assertTrue("$lang preview description must contain event title",img.contentDescription.toString().contains("Du lịch Đà Lạt"))
            }
        }
        store.setLanguage("vi");Lang.load(context)
    }

    @Test fun dawnOptionsAreAtEndOfEnumsAndLegacyJsonDecodesCompatibly() {
        // Every Dawn display option must be appended at the END of its enum so existing ordinals/saved choices never shift.
        assertEquals(AppTheme.DAWN,AppTheme.entries[3])
        assertEquals(AppTheme.LIGHT,AppTheme.entries[4])
        assertEquals(AppTheme.SYSTEM,AppTheme.entries[5])
        assertEquals(AppTheme.RAIN,AppTheme.entries.last())
        assertEquals(WidgetTheme.DAWN,WidgetTheme.entries[7])
        assertEquals(WidgetTheme.GLASS_LIGHT,WidgetTheme.entries[8])
        assertEquals(GradientStyle.STAMP,GradientStyle.entries.last())
        assertEquals(ColorHarmony.Kind.DAWN,ColorHarmony.Kind.entries.last())
        assertEquals(NumberFont.STAMP,NumberFont.entries.last())
        assertEquals(GlassStyle.GRAIN,GlassStyle.entries.last())
        assertEquals(GlassSheen.RIM,GlassSheen.entries.last())
        assertEquals(WidgetBorder.STAMP,WidgetBorder.entries.last())
        assertEquals(PhotoFrame.STAMP,PhotoFrame.entries.last())
        assertEquals(ProgressStyle.CONSTELLATION,ProgressStyle.entries.last())
        assertEquals(ShareStyle.DAWN,ShareStyle.entries.last())
        assertTrue(ShareStyle.STAMP in ShareStyle.entries)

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
        assertEquals(ShareStyle.DAWN,store.effectiveShareStyle())
        assertEquals(ShareStyle.DAWN,store.effectiveShareStyle(Event(0,"Tết",LocalDate.now().plusDays(10),palette=WidgetRenderer.DAWN_PALETTE_INDEX)))
        assertFalse(store.config(998).border==WidgetBorder.STAMP)
        store.applyDawnSet()
        assertEquals(ShareStyle.DAWN,store.shareStyle())
        assertEquals(ShareStyle.DAWN,store.effectiveShareStyle())
        assertEquals(GradientStyle.STAMP,store.newEvent().gradientStyle)
        assertEquals(PhotoFrame.ROUNDED,store.newEvent().photoFrame)
        val freshWidget=store.config(999)
        assertEquals(WidgetTheme.DAWN,freshWidget.theme)
        assertEquals(NumberFont.STAMP,freshWidget.numberFont)
        assertEquals(GlassStyle.GRAIN,freshWidget.glassStyle)
        assertEquals(GlassSheen.RIM,freshWidget.glassSheen)
        assertEquals(WidgetBorder.NONE,freshWidget.border)
        assertEquals(ProgressStyle.CONSTELLATION,freshWidget.progressBar)
    }

    @Test fun dawnNotificationColorSharePosterAndTopRightCounterReadabilityAcrossPalettes() {
        val store=EventStore(context)
        assertNull(ReminderScheduler.notificationColor(context))
        store.applyDawnSet()
        // Notification tint = #FF6A3D only when the user picked the Bình minh accent (Q-104: system header otherwise).
        assertEquals(DawnArt.ACCENT_SOLID,ReminderScheduler.notificationColor(context))
        store.setAppTheme(AppTheme.LIGHT);store.setAccentIndex(0)
        assertNull(ReminderScheduler.notificationColor(context))
        store.setAccentIndex(ReferenceUi.DAWN_ACCENT_INDEX)
        assertEquals(DawnArt.ACCENT_SOLID,ReminderScheduler.notificationColor(context))

        // EventShare Dawn disc poster renders 1080x1350 with dark night sky (no cream paper edge); manual Stamp poster still works.
        val event=Event(1,"Tết Nguyên Đán",LocalDate.now().plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX)
        val poster=EventShare.renderDawnPoster(context,event)
        assertEquals(1080,poster.width)
        assertEquals(1350,poster.height)
        assertTrue("Dawn poster outer sky should be dark",Color.luminance(poster.getPixel(40,40))<0.10f)
        assertTrue("Dawn poster card border must not be cream paper",Color.luminance(poster.getPixel(540,120))<0.35f)
        poster.recycle()
        val stampPoster=EventShare.renderStampPoster(context,event)
        assertEquals(1080,stampPoster.width)
        assertEquals(1350,stampPoster.height)
        // The stamp moved with the moments layout (lát 4): look for its cream edge anywhere down the centre column.
        assertTrue("Manual stamp poster keeps cream paper frame",(0 until stampPoster.height/2 step 2).any { y -> (400..680 step 20).any { Color.luminance(stampPoster.getPixel(it,y))>0.70f } })
        stampPoster.recycle()

        // Black eclipse disc stays deep dark across all event palettes so white counter numbers read crisply.
        for(paletteIdx in listOf(1,2,4,WidgetRenderer.DAWN_PALETTE_INDEX)) {
            val (s,e)=WidgetRenderer.colors(event.copy(palette=paletteIdx))
            val bmp=Bitmap.createBitmap(180,180,Bitmap.Config.ARGB_8888)
            DawnArt.drawStamp(Canvas(bmp),180f,180f,lowTier=true,readabilityScrim=true,
                startColor=if(paletteIdx==WidgetRenderer.DAWN_PALETTE_INDEX) null else s,
                endColor=if(paletteIdx==WidgetRenderer.DAWN_PALETTE_INDEX) null else e,
                dawnDefault=paletteIdx==WidgetRenderer.DAWN_PALETTE_INDEX)
            val discLum=Color.luminance(bmp.getPixel((180f*0.50f).toInt(),(180f*0.42f).toInt()))
            assertTrue("Palette $paletteIdx orb center must keep white numerals readable (lum=$discLum)",discLum<0.3f)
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

    @Test fun dawnWindowHasNoTopRightArcSharedArtworkGlowsOnLowTierAndClockKeepsTenPercentDiscMargin() {
        // 1. Window background must be plain dark blue-black + light grain with NO top-right eclipse arc.
        val winBmp=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888)
        DawnArt.drawBackground(Canvas(winBmp),393f,852f,lowTier=false)
        for(y in 0 until 180 step 6) {
            for(x in 220 until 393 step 6) {
                val lum=Color.luminance(winBmp.getPixel(x,y))
                assertTrue("Window top-right ($x,$y) must not draw bright eclipse arc (lum=$lum)",lum<0.10f)
            }
        }
        winBmp.recycle()

        // 2. Shared drawDiscCardArtwork must render glowing corona & cream flare even when lowTier=true.
        val cardBmp=Bitmap.createBitmap(340,162,Bitmap.Config.ARGB_8888)
        DawnArt.drawDiscCardArtwork(
            Canvas(cardBmp),340f,162f,DawnArt.DAWN_PALETTE,
            discCx=259f,discCy=81f,discR=58f,peakDeg=156f,glowScale=1.18f,lowTier=true
        )
        var sawOrange=false;var sawBlue=false;var sawCreamFlare=false
        for(y in 8 until 154 step 2) {
            for(x in 120 until 338 step 2) {
                val px=cardBmp.getPixel(x,y)
                val r=Color.red(px);val g=Color.green(px);val b=Color.blue(px)
                if(r>b+40 && r>150 && g<r) sawOrange=true
                if(b>r+30 && b>110) sawBlue=true
                if(r>225 && g>200 && b>175) sawCreamFlare=true
            }
        }
        assertTrue("Shared card artwork must keep orange glow on lowTier",sawOrange)
        assertTrue("Shared card artwork must keep blue corona on lowTier",sawBlue)
        assertTrue("Shared card artwork must keep cream flare point on lowTier",sawCreamFlare)
        cardBmp.recycle()

        // 3. Clock counter (HH:MM:SS) in fitDiscCounter keeps >= 10% radius margin, and Dawn rising-sky home renders upcoming rows.
        val fitClock=DawnArt.fitDiscCounter(124f,62f,52f,164f,164f,"13:22:26")
        val maxAllowedFit=fitClock.discR*0.90f
        for(x in floatArrayOf(fitClock.numRect.left,fitClock.numRect.right)) {
            for(y in floatArrayOf(fitClock.numRect.top,fitClock.numRect.bottom)) {
                val dist=kotlin.math.hypot((x-fitClock.discCx).toDouble(),(y-fitClock.discCy).toDouble()).toFloat()
                assertTrue("fitDiscCounter '13:22:26' corner dist=$dist must be <= 90% of r=${fitClock.discR} ($maxAllowedFit)",dist<=maxAllowedFit+0.5f)
            }
        }

        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now()
        store.save(Event(0,"Hero",today.plusDays(1),palette=WidgetRenderer.DAWN_PALETTE_INDEX))
        val liveEvent=store.save(Event(0,"Du lịch Đà Lạt",today.plusDays(14),time=java.time.LocalTime.of(6,30),palette=0,display=DisplayMode.LIVE))
        store.setAppTheme(AppTheme.DAWN)
        store.setHomeStyle(HomeStyle.DAWN)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1179,2556)
            val row=views(decor).firstOrNull { it.tag=="dawn_row_${liveEvent.id}" } as? DawnProgressRowView
            assertNotNull("Dawn home must render DawnProgressRowView",row)
            assertTrue("DawnProgressRowView must measure cleanly",row!!.width>0 && row.height>0)
        }
    }

    @Test fun dawnSettingsHasNoMotionOption() {
        EventStore(context).setAppTheme(AppTheme.DAWN)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(activity)
            val titles=views(settings).filterIsInstance<ReferenceRow>().map { it.titleView.text.toString() }
            assertFalse("Dawn motion option was removed: $titles",titles.any { it.contains("Hiệu ứng") })
        }
    }

    @Test fun dawnSingleRingFitsInsideCardAndCentersCounterAcrossAspects() {
        val clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-10T09:41:12Z"),java.time.ZoneOffset.UTC)
        val today=LocalDate.now(clock)
        val events=listOf(
            Event(1,"Tết Nguyên Đán",today.plusDays(23),palette=WidgetRenderer.DAWN_PALETTE_INDEX,repeat=RepeatUnit.YEARS),
            Event(2,"Đếm dài",today.plusDays(365),palette=0),
            Event(3,"Ngày lương",today,palette=1),
            Event(4,"Đếm giây",today.plusDays(1),time=java.time.LocalTime.of(23,4,30),display=DisplayMode.LIVE,palette=2),
            Event(5,"Đã qua",today.minusDays(5),after=AfterPolicy.COUNT_UP,palette=4)
        )
        val sizes=listOf(
            Triple("2x2",164f,164f),
            Triple("4x2",340f,162f),
            Triple("2x4",128f,272f),
            Triple("3x1",200f,56f),
            Triple("2x1",128f,56f),
            Triple("3x2",244f,179f),
            Triple("4x4",340f,336f)
        )
        for((label,w,h) in sizes) {
            for(ev in events) {
                val m=WidgetRenderer.dawnSingleMetrics(ev,w,h,liveSeconds=true,clock=clock)
                assertTrue("$label '${ev.title}': cx-r=${m.cx-m.r} < 0",m.cx-m.r>=0f)
                assertTrue("$label '${ev.title}': cx+r=${m.cx+m.r} > w=$w",m.cx+m.r<=w)
                assertTrue("$label '${ev.title}': cy-r=${m.cy-m.r} < 0",m.cy-m.r>=0f)
                assertTrue("$label '${ev.title}': cy+r=${m.cy+m.r} > h=$h",m.cy+m.r<=h)
                // Center must stay >= r*1.12 from every edge so the outer halo fades cleanly.
                val minEdge=m.r*1.12f-0.01f
                assertTrue("$label '${ev.title}': cx=${m.cx} < 1.12*r=${m.r*1.12f}",m.cx>=minEdge)
                assertTrue("$label '${ev.title}': w-cx=${w-m.cx} < 1.12*r=${m.r*1.12f}",w-m.cx>=minEdge)
                assertTrue("$label '${ev.title}': cy=${m.cy} < 1.12*r=${m.r*1.12f}",m.cy>=minEdge)
                assertTrue("$label '${ev.title}': h-cy=${h-m.cy} < 1.12*r=${m.r*1.12f}",h-m.cy>=minEdge)
                // Counter block center must match ring center within ±1.5dp.
                val lay=m.discLayout
                val blockTop=lay.numRect.top
                val blockBottom=(lay.badgeRect ?: lay.unitRect ?: lay.numRect).bottom
                val blockCx=lay.tx
                val blockCy=(blockTop+blockBottom)/2f
                assertTrue("$label '${ev.title}': counter cx=$blockCx vs disc cx=${m.cx}",
                    kotlin.math.abs(blockCx-m.cx)<=1.5f)
                assertTrue("$label '${ev.title}': counter cy=$blockCy vs disc cy=${m.cy}",
                    kotlin.math.abs(blockCy-m.cy)<=1.5f)
                // Horizontal cards must keep top, bottom, and right ring margins equal.
                if(w/h>1.35f) {
                    val topM=m.cy-m.r;val botM=h-(m.cy+m.r);val rightM=w-(m.cx+m.r)
                    assertEquals("$label top vs bottom margin",topM,botM,0.1f)
                    assertEquals("$label top vs right margin",topM,rightM,0.1f)
                }
            }
        }
    }

    @Test fun leavingDawnHomeRestoresPreviousAccent() {
        val store=EventStore(context)
        store.setAccentIndex(3)
        store.applyDawnSet()
        assertEquals(ReferenceUi.DAWN_ACCENT_INDEX,store.accentIndex())
        store.restoreAccentAfterDawn()
        assertEquals(3,store.accentIndex())
        store.restoreAccentAfterDawn()
        assertEquals("non-Dawn accent stays as chosen",3,store.accentIndex())
    }
}

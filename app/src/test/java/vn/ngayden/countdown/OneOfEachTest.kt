package vn.ngayden.countdown

import android.Manifest
import android.content.Context
import android.graphics.Outline
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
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
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.Duration
import java.time.LocalDate

/**
 * Kiểm lát 2b (s4-2b): một kiểu hàng, một menu nổi, một nút lưu, một bảng hỏi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w411dp-h891dp-xxhdpi")
class OneOfEachTest {
    private val app get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }

    private fun sourceDir():File = listOf(
        File("src/main/java/vn/ngayden/countdown"),
        File("app/src/main/java/vn/ngayden/countdown")
    ).first { it.isDirectory }

    private fun popupRadius(card:View):Float {
        val bg=card.background
        if(bg.bounds.isEmpty) bg.setBounds(0,0,200,200)
        val outline=Outline()
        bg.getOutline(outline)
        return outline.radius
    }

    @Before fun reset() {
        app.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(app).setLanguage("vi")
        Lang.load(app)
        ShadowDialog.reset()
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
    }

    @After fun cleanup() {
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
    }

    @Test fun a_noLegacyRowOrGroupNamesRemainInMainSource() {
        val forbidden=listOf("ReferenceRow","ReferenceUi.row(","ReferenceUi.group(")
        val hits=mutableListOf<String>()
        sourceDir().listFiles { f -> f.extension=="kt" }.orEmpty().sortedBy { it.name }.forEach { file ->
            file.readLines().forEachIndexed { idx,line ->
                for(token in forbidden) if(token in line) hits+="${file.name}:${idx+1}: $token"
            }
        }
        assertEquals("Còn tên linh kiện cũ trong mã nguồn:\n${hits.joinToString("\n")}",emptyList<String>(),hits)
    }

    @Test fun b_moreMenuAndLanguageMenuSharePopupRadiusAndRowType() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val root=activity.window.decorView

            // 1. Menu từ nút ⋯ ở trang chủ
            views(root).filterIsInstance<Button>().first { it.text.toString()=="Menu" }.performClick()
            settle()
            val moreMenu=checkNotNull(ReferenceUi.lastMenu)
            val moreCard=moreMenu.contentView
            assertEquals("choice_menu_card",moreCard.tag)
            val moreRadius=popupRadius(moreCard)
            val moreRows=views(moreCard).filterIsInstance<LineRow>()
            assertTrue("Menu ⋯ phải dùng LineRow",moreRows.isNotEmpty())
            assertTrue(moreRows.all { it.minimumHeight>=ReferenceUi.dp(app,48f) && !it.contentDescription.isNullOrBlank() })
            moreMenu.dismiss()
            settle()

            // 2. Menu chọn Ngôn ngữ trong Cài đặt
            views(root).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(activity)
            views(settings).first { it.tag=="settings_language" }.performClick()
            settle()
            val langMenu=checkNotNull(ReferenceUi.lastMenu)
            val langCard=langMenu.contentView
            assertEquals("choice_menu_card",langCard.tag)
            val langRadius=popupRadius(langCard)
            val langRows=views(langCard).filterIsInstance<LineRow>()
            assertTrue("Menu Ngôn ngữ phải dùng LineRow",langRows.isNotEmpty())
            assertTrue(langRows.all { it.minimumHeight>=ReferenceUi.dp(app,48f) && !it.contentDescription.isNullOrBlank() })
            langMenu.dismiss()

            val expected=ReferenceUi.R_CARD*app.resources.displayMetrics.density
            assertEquals(expected,moreRadius,.01f)
            assertEquals(moreRadius,langRadius,.01f)
        }
    }

    @Test fun c_longPressDeleteOpensConfirmAndHandlesCancelAndArchiveInstead() {
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }
        val event=store.save(Event(0,"Kỷ niệm năm mới",LocalDate.now().plusDays(15)))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            fun openDeleteConfirm():View {
                val hero=views(root).first { it.tag=="home_hero_card" }
                assertTrue(hero.performLongClick())
                settle()
                val menu=checkNotNull(ReferenceUi.lastMenu)
                views(menu.contentView).filterIsInstance<LineRow>().first { it.title==tr("Xóa") }.performClick()
                settle()
                val dialogRoot=ShadowDialog.getLatestDialog().window!!.decorView
                assertNotNull("Xóa phải mở bảng confirm() (bottom_sheet_panel)",dialogRoot.findViewWithTag<View>("bottom_sheet_panel"))
                // BUG-103: canh giữa cộng lề trên đẩy tiêu đề lấn vào đệm dưới, chân chữ g và dấu nặng bị xén.
                val head=dialogRoot.findViewWithTag<View>("sheet_head");val name=head.findViewWithTag<View>(ReferenceUi.TAG_PAGE_TITLE)
                assertTrue("Tiêu đề bảng hỏi bị xén: ${name.bottom} > ${head.height-head.paddingBottom}",name.height>0 && name.bottom<=head.height-head.paddingBottom)
                return dialogRoot
            }

            // Bấm Hủy: sự kiện còn nguyên và chưa lưu trữ.
            val firstConfirm=openDeleteConfirm()
            firstConfirm.findViewWithTag<Button>("sheet_cancel").performClick()
            settle()
            val afterCancel=EventStore(app).events().firstOrNull { it.id==event.id }
            assertNotNull("Bấm Hủy không được xóa sự kiện",afterCancel)
            assertFalse("Bấm Hủy không được lưu trữ sự kiện",afterCancel!!.archived)

            // Bấm "Lưu trữ thay thế": sự kiện được đưa vào Lưu trữ.
            val secondConfirm=openDeleteConfirm()
            val archiveBtn=secondConfirm.findViewWithTag<Button>("sheet_extra")
            assertNotNull("Sự kiện chưa lưu trữ phải có nút phụ Lưu trữ thay thế",archiveBtn)
            assertEquals(tr("Lưu trữ thay thế"),archiveBtn.text.toString())
            archiveBtn.performClick()
            settle()
            val afterArchive=EventStore(app).events().firstOrNull { it.id==event.id }
            assertNotNull("Lưu trữ thay thế phải giữ sự kiện trong kho",afterArchive)
            assertTrue("Lưu trữ thay thế phải đánh dấu đã lưu trữ",afterArchive!!.archived)
        }
    }

    @Test fun d_turningOffCalendarSyncThenPressingBackDeletesNoEvents() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR)
        val store=EventStore(app)
        val event=store.save(Event(0,"Họp dự án",LocalDate.now().plusDays(10)))
        store.setSyncEnabled(true)
        store.setSyncCalendarId(7L)
        store.setSyncCalendarName("Daybound")
        store.putCalMapEntry(EventStore.CalMapEntry(event.id,999L,"db1","cal1"))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val syncRoot=openFold(openTab(activity),"settings_calendar_sync")
            val toggle=views(syncRoot).filterIsInstance<Switch>().first { it.tag=="sync_toggle_enabled" }
            assertTrue(toggle.isChecked)

            toggle.isChecked=false
            settle()

            val dialog=ShadowDialog.getLatestDialog()
            val confirmRoot=dialog.window!!.decorView
            assertNotNull("Tắt đồng bộ phải mở bảng confirm() (bottom_sheet_panel)",confirmRoot.findViewWithTag<View>("bottom_sheet_panel"))
            assertTrue(views(confirmRoot).filterIsInstance<TextView>().any { it.text.toString()==tr("Xoá các sự kiện Daybound đã thêm vào lịch?") })

            // Quẹt lùi (Back): huỷ, không xoá sự kiện nào và giữ đồng bộ bật.
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK))
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK))
            settle()

            assertFalse(dialog.isShowing)
            assertTrue("Quẹt lùi không được xoá sự kiện trong app",store.events().any { it.id==event.id })
            assertTrue("Quẹt lùi không được xoá ánh xạ lịch đã đồng bộ",store.calMap().containsKey(event.id))
            assertTrue("Quẹt lùi phải giữ đồng bộ bật",store.syncEnabled())
            assertEquals(7L,store.syncCalendarId())
        }
    }
}

package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class MapsLinkTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun encodesVietnameseAddressAndPreservesDirectHttpLinks() {
        val search=MapsLink.openIntent("Hồ Gươm, Hà Nội")
        assertEquals(Intent.ACTION_VIEW,search.action)
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=H%E1%BB%93+G%C6%B0%C6%A1m%2C+H%C3%A0+N%E1%BB%99i",
            search.dataString
        )

        val dir=MapsLink.directionsIntent("Hồ Gươm, Hà Nội")
        assertEquals(Intent.ACTION_VIEW,dir.action)
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=H%E1%BB%93+G%C6%B0%C6%A1m%2C+H%C3%A0+N%E1%BB%99i",
            dir.dataString
        )

        val shortLink="https://maps.app.goo.gl/abc123XYZ"
        assertEquals(shortLink,MapsLink.openIntent(shortLink).dataString)
        assertEquals(shortLink,MapsLink.directionsIntent(shortLink).dataString)
    }

    @Test fun codecShareAndHeroCardLongPressMenuSupportLocation() {
        val original=Event(8,"Du lịch",LocalDate.now().plusDays(12),location="Hồ Gươm, Hà Nội")
        val encoded=EventCodec.encode(original)
        assertEquals("Hồ Gươm, Hà Nội",encoded.getString("location"))
        assertEquals(original,EventCodec.decode(encoded))
        assertEquals("Hồ Gươm, Hà Nội",EventShare.decodePayload(EventShare.payload(original)).location)

        val legacy=JSONObject(encoded.toString()).apply { remove("location") }
        assertEquals("",EventCodec.decode(legacy).location)

        // Home hero long-press menu offers "Mở bản đồ", and DayActivity renders the clickable location line.
        val store=EventStore(context).apply { setAppTheme(AppTheme.DAWN) }
        store.events().forEach { store.delete(it.id) }
        val saved=store.save(original.copy(id=0))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            val hero=views(root).first { it.tag=="home_hero_card" }
            assertTrue(hero.performLongClick())
            val menuTexts=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(tr("Mở bản đồ") in menuTexts)
            ReferenceUi.lastMenu?.dismiss()
        }
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,saved.id)).setup().use { controller ->
            val activity=controller.get()
            val locRow=activity.window.decorView.findViewWithTag<View>("day_location")
            assertNotNull(locRow)
            assertEquals("📍 Hồ Gươm, Hà Nội",views(locRow).filterIsInstance<TextView>().first().text.toString())
            locRow.performClick()
            val launched=shadowOf(activity).nextStartedActivity
            assertNotNull(launched)
            assertEquals(Intent.ACTION_VIEW,launched.action)
            assertTrue(launched.dataString!!.contains("maps/search"))
        }
    }
}

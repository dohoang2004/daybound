package vn.ngayden.countdown

import android.content.Context
import android.net.Uri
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
import java.time.LocalDate

/** Slice 4-3 Part A: manually chosen scenes stored in Event.photo as "scene:<NAME>". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SceneSelectionTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val future:LocalDate get()=LocalDate.now().plusDays(20)

    @Before fun clean() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
    }

    @Test fun encodeDecodeChosenSceneWithoutNewJsonFieldAndCompatWithOldReader() {
        val ev=Event(1,"Gặp Minh",future,photo="${Event.SCENE_PREFIX}SEA")
        assertEquals("SEA",ev.chosenScene)
        assertEquals("",ev.photoFile)
        assertNull("0.2.7 PhotoStorage.file must ignore scene: values",PhotoStorage.file(context,ev.photo))

        val encoded=EventCodec.encode(ev)
        assertEquals("scene:SEA",encoded.getString("photo"))
        assertFalse(encoded.has("scene"))
        assertFalse(encoded.has("chosenScene"))

        val decoded=EventCodec.decode(encoded)
        assertEquals("scene:SEA",decoded.photo)
        assertEquals("SEA",decoded.chosenScene)
        assertEquals("",decoded.photoFile)
    }

    @Test fun sceneOfUsesValidChosenSceneFallsBackOnUnknownAndPreservesLegacyEvents() {
        val birthday=Event(1,"Sinh nhật mẹ",future)
        assertEquals(StampArt.Scene.BIRTHDAY,StampArt.sceneOf(birthday))

        val overridden=birthday.copy(photo="${Event.SCENE_PREFIX}SEA")
        assertEquals(StampArt.Scene.SEA,StampArt.sceneOf(overridden))
        assertEquals(StampArt.Scene.BIRTHDAY,StampArt.autoSceneOf(overridden))

        val unknown=birthday.copy(photo="${Event.SCENE_PREFIX}NOT_A_REAL_SCENE")
        assertEquals(StampArt.Scene.BIRTHDAY,StampArt.sceneOf(unknown))

        val emptyScene=birthday.copy(photo=Event.SCENE_PREFIX)
        assertEquals(StampArt.Scene.BIRTHDAY,StampArt.sceneOf(emptyScene))

        val withPhoto=Event(2,"Đi Đà Lạt",future,photo="custom_123.jpg")
        assertEquals("",withPhoto.chosenScene)
        assertEquals("custom_123.jpg",withPhoto.photoFile)
        assertEquals(StampArt.Scene.HILLS,StampArt.sceneOf(withPhoto))
        assertFalse(SceneArt.hasCustomPhoto(context,overridden))
    }

    @Test fun backupExportAndRestoreKeepChosenSceneWithoutMissingPhotoError() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Gặp Minh",future,photo="${Event.SCENE_PREFIX}LOTUS"))
        val raw=BackupArchive.export(context,listOf(saved))
        val root=JSONObject(raw)
        assertEquals(0,root.getJSONObject("photos").length())

        val file=File(context.cacheDir,"scene-backup.json").apply { writeText(raw) }
        store.delete(saved.id)
        val imported=BackupArchive.read(context,Uri.fromFile(file))
        assertEquals(1,imported)
        val restored=store.events().single { it.title=="Gặp Minh" }
        assertEquals("${Event.SCENE_PREFIX}LOTUS",restored.photo)
        assertEquals(StampArt.Scene.LOTUS,StampArt.sceneOf(restored))
    }

    @Test fun shareQrAndFileKeepChosenSceneAndDropCustomPhoto() {
        val withScene=Event(1,"Đêm nhạc",future,photo="${Event.SCENE_PREFIX}FESTIVAL")
        val qrPayload=EventShare.payload(withScene)
        val fromQr=EventShare.decodePayload(qrPayload)
        assertEquals("${Event.SCENE_PREFIX}FESTIVAL",fromQr.photo)
        assertEquals(StampArt.Scene.FESTIVAL,StampArt.sceneOf(fromQr))

        val withCustom=Event(2,"Đêm nhạc",future,photo="private_photo.jpg")
        val fromCustomQr=EventShare.decodePayload(EventShare.payload(withCustom))
        assertEquals("",fromCustomQr.photo)

        val sharedJson=BackupArchive.export(context,listOf(withScene.copy(id=0)),includeLeave=false)
        val sharedFile=File(context.cacheDir,"share-scene.json").apply { writeText(sharedJson) }
        val fromFile=EventShare.read(context,Uri.fromFile(sharedFile))
        assertEquals("${Event.SCENE_PREFIX}FESTIVAL",fromFile.photo)
        assertEquals(StampArt.Scene.FESTIVAL,StampArt.sceneOf(fromFile))
    }

    @Test fun legacyAndClassicWidgetsDoNotReserveOrDrawEmptyPhotoFrameForChosenScene() {
        val plain=Event(1,"Hẹn bạn",future,photo="",photoEnabled=true,photoAsBackground=false)
        val chosen=plain.copy(photo="${Event.SCENE_PREFIX}SEA")

        val plainLayout=WidgetRenderer.contentLayout(plain,220f,180f,includePhotoFrame=true)
        val chosenLayout=WidgetRenderer.contentLayout(chosen,220f,180f,includePhotoFrame=true)
        assertEquals(plainLayout.counterBounds,chosenLayout.counterBounds)

        val legacyConfig=WidgetConfig(theme=WidgetTheme.LEGACY,style=WidgetStyle.SINGLE)
        val b1=WidgetRenderer.render(listOf(plain),180f,180f,config=legacyConfig,context=context)
        val b2=WidgetRenderer.render(listOf(chosen),180f,180f,config=legacyConfig,context=context)
        assertEquals(b1.width,b2.width)
        assertEquals(b1.height,b2.height)
        val p1=IntArray(b1.width*b1.height).also { b1.getPixels(it,0,b1.width,0,0,b1.width,b1.height) }
        val p2=IntArray(b2.width*b2.height).also { b2.getPixels(it,0,b2.width,0,0,b2.width,b2.height) }
        assertTrue("Legacy widget with chosen scene must not draw an empty photo frame",p1.contentEquals(p2))
        b1.recycle();b2.recycle()
    }
}

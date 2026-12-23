package vn.ngayden.countdown

import android.app.Activity
import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.ImageView
import android.widget.LinearLayout
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import java.io.*
import java.util.UUID
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import org.json.JSONObject

/** Shares actual selected event data, without relying on the iOS app's private service. */
object EventShare {
    private const val PREFIX="ngayden://event?data="
    fun payload(event:Event):String {
        val json=EventCodec.encode(event.copy(id=0,photo="",icon=event.iconText,notify=false,archived=false)).toString().toByteArray(Charsets.UTF_8)
        require(json.size<=16_384) { tr("Sự kiện quá dài cho mã QR. Hãy dùng tệp sao lưu.") }
        val output=ByteArrayOutputStream();DeflaterOutputStream(output).use { it.write(json) }
        val value=PREFIX+Base64.encodeToString(output.toByteArray(),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        require(value.length<=2200) { tr("Sự kiện quá dài cho mã QR. Hãy dùng tệp sao lưu.") }
        return value
    }
    /** Library errors (zlib, JSON, dates) carry English technical text; show one plain message instead. */
    private fun damaged(cause:Throwable):Nothing = throw IllegalArgumentException(tr("Mã hoặc tệp sự kiện bị hỏng"),cause)
    private inline fun <T> parsing(block:()->T):T = try { block() }
        catch(e:org.json.JSONException) { damaged(e) } catch(e:java.io.IOException) { damaged(e) } catch(e:java.time.DateTimeException) { damaged(e) }
    fun decodePayload(value:String):Event {
        require(value.startsWith(PREFIX)) { tr("Đây không phải mã QR sự kiện Daybound") }
        require(value.length<=2400) { tr("Mã QR quá dài") }
        val zipped=runCatching { Base64.decode(value.removePrefix(PREFIX),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }.getOrElse { damaged(it) }
        val raw=parsing { InflaterInputStream(ByteArrayInputStream(zipped)).use { input ->
            val data=PhotoStorage.readBounded(input,16_384);data.toString(Charsets.UTF_8)
        } }
        return parsing { EventCodec.decode(JSONObject(raw)) }.copy(id=0,photo="",notify=false,archived=false).also { require(it.title.isNotBlank()) }
    }
    fun qr(event:Event,size:Int=600):Bitmap {
        val matrix=QRCodeWriter().encode(payload(event),BarcodeFormat.QR_CODE,size,size,mapOf(EncodeHintType.MARGIN to 4,EncodeHintType.CHARACTER_SET to "UTF-8"))
        val pixels=IntArray(size*size) { i -> if(matrix[i%size,i/size]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels,size,size,Bitmap.Config.ARGB_8888)
    }
    const val STORY_WIDTH=1080
    const val STORY_HEIGHT=1920

    internal fun fitTitleLayout(
        title:String,
        maxSize:Float,
        minSize:Float,
        width:Float,
        maxLines:Int,
        paintTemplate:android.text.TextPaint,
        alignment:android.text.Layout.Alignment=android.text.Layout.Alignment.ALIGN_CENTER
    ):android.text.StaticLayout {
        val safeW=width.toInt().coerceAtLeast(1)
        var size=maxSize
        var layout=buildTitleLayout(title,size,safeW,maxLines,paintTemplate,alignment)
        while(size>minSize && (layout.lineCount>maxLines || hasEllipsis(layout))) {
            size=(size-1.5f).coerceAtLeast(minSize)
            layout=buildTitleLayout(title,size,safeW,maxLines,paintTemplate,alignment)
        }
        return layout
    }

    private fun buildTitleLayout(
        title:String,
        size:Float,
        widthPx:Int,
        maxLines:Int,
        template:android.text.TextPaint,
        alignment:android.text.Layout.Alignment
    ):android.text.StaticLayout {
        val paint=android.text.TextPaint(template).apply { textSize=size }
        return android.text.StaticLayout.Builder.obtain(title,0,title.length,paint,widthPx)
            .setAlignment(alignment)
            .setLineSpacing(size*0.14f,1f)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
    }

    internal fun hasEllipsis(layout:android.text.StaticLayout):Boolean =
        (0 until layout.lineCount).any { layout.getEllipsisCount(it)>0 }

    fun render(
        context:Context,
        event:Event,
        style:ShareStyle,
        format:ShareFormat=ShareFormat.SQUARE,
        clock:java.time.Clock=java.time.Clock.systemDefaultZone()
    ):Bitmap = when(format) {
        ShareFormat.SQUARE -> when(style) {
            ShareStyle.DAWN -> renderDawnPoster(context,event,1080,1350,clock)
            ShareStyle.STAMP -> renderStampPoster(context,event,1080,1350,clock)
            ShareStyle.CARD -> WidgetRenderer.render(listOf(event),360f,360f,context=context)
        }
        ShareFormat.STORY -> when(style) {
            ShareStyle.DAWN -> renderDawnPoster(context,event,STORY_WIDTH,STORY_HEIGHT,clock)
            ShareStyle.STAMP -> renderStampPoster(context,event,STORY_WIDTH,STORY_HEIGHT,clock)
            ShareStyle.CARD -> renderCardStory(context,event,STORY_WIDTH,STORY_HEIGHT,clock)
        }
    }

    /** Renders the vertical 9:16 (1080×1920) Card style for Stories: big centered number, title & date below, Daybound at bottom. */
    fun renderCardStory(
        context:Context,
        event:Event,
        width:Int=STORY_WIDTH,
        height:Int=STORY_HEIGHT,
        clock:java.time.Clock=java.time.Clock.systemDefaultZone()
    ):Bitmap {
        val bw=width.coerceAtLeast(1);val bh=height.coerceAtLeast(1)
        val out=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        val w=bw.toFloat();val h=bh.toFloat()
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val (startColor,endColor)=WidgetRenderer.colors(event)
        val photo=if(event.photoEnabled && event.photo.isNotBlank()) PhotoStorage.bitmap(context,event.photo) else null
        if(photo!=null && event.photoAsBackground) {
            val ratio=maxOf(w/photo.width,h/photo.height)
            val pw=photo.width*ratio;val ph=photo.height*ratio
            c.drawBitmap(photo,null,RectF((w-pw)/2f,(h-ph)/2f,(w+pw)/2f,(h+ph)/2f),null)
            c.drawRect(0f,0f,w,h,Paint().apply { color=Color.argb(135,8,8,12) })
        } else {
            WidgetRenderer.drawBackground(c,paint,w,h,startColor,endColor,event.gradientStyle,event.colorMid)
            if(event.pattern!=0) {
                paint.shader=null;paint.color=Color.argb(28,255,255,255)
                WidgetRenderer.drawPattern(c,w,h,event.pattern,if(event.pattern>=WidgetPatterns.FIRST) WidgetPatterns.ink(event.pattern,Color.WHITE) else paint)
            }
            if(photo!=null && !event.photoAsBackground) {
                val side=w*0.26f
                WidgetRenderer.drawFramedPhoto(c,photo,RectF((w-side)/2f,h*0.14f,(w+side)/2f,h*0.14f+side),event,clock)
            }
        }
        val fg=if(event.textColor!=-1 && event.textColor!=0) event.textColor else Color.WHITE
        val mutedFg=Color.argb(215,Color.red(fg),Color.green(fg),Color.blue(fg))
        val count=Countdown.counter(event,clock,seconds=false)
        val numPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=fg;textSize=w*0.27f;textAlign=Paint.Align.CENTER
            typeface=ReferenceUi.NUM_TYPEFACE;fontFeatureSettings="tnum"
        }
        val maxNumW=w*0.86f
        while(numPaint.textSize>w*0.09f && numPaint.measureText(count.number)>maxNumW) numPaint.textSize-=6f
        val numY=h*0.46f
        c.drawText(count.number,w/2f,numY,numPaint)

        val unitPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=mutedFg;textSize=w*0.048f;textAlign=Paint.Align.CENTER
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        }
        val unitText=android.text.TextUtils.ellipsize(count.unit,android.text.TextPaint(unitPaint),w*0.86f,android.text.TextUtils.TruncateAt.END).toString()
        val unitY=numY+w*0.085f
        c.drawText(unitText,w/2f,unitY,unitPaint)

        val titleW=w*0.82f
        val titleTemplate=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color=fg;typeface=Typeface.create("sans-serif",Typeface.BOLD)
        }
        val titleLayout=fitTitleLayout(event.title,w*0.062f,w*0.036f,titleW,4,titleTemplate)
        val titleTop=h*0.59f
        c.save();c.translate((w-titleW)/2f,titleTop);titleLayout.draw(c);c.restore()

        if(event.showDate) {
            val dateText=Countdown.displayDate(event,clock)
            val rep=if(event.repeat!=RepeatUnit.NONE) " · ${Countdown.repeatLabel(event)}" else ""
            val datePaint=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color=mutedFg;textSize=w*0.036f;textAlign=Paint.Align.CENTER
                typeface=Typeface.create("sans-serif",Typeface.NORMAL)
            }
            val meta=android.text.TextUtils.ellipsize(dateText+rep,datePaint,titleW,android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(meta,w/2f,titleTop+titleLayout.height+w*0.042f-datePaint.fontMetrics.ascent,datePaint)
        }

        val brandPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.argb(180,Color.red(fg),Color.green(fg),Color.blue(fg))
            textSize=w*0.028f;textAlign=Paint.Align.CENTER
            letterSpacing=0.18f;typeface=Typeface.create("sans-serif",Typeface.NORMAL)
        }
        c.drawText(tr("Daybound"),w/2f,h*0.945f,brandPaint)
        return out
    }

    /** Renders the 4:5 (1080×1350) or 9:16 (1080×1920) Dawn "Đĩa lệch" share poster via the shared Dawn card renderer. */
    fun renderDawnPoster(context:Context,event:Event,width:Int=1080,height:Int=1350,clock:java.time.Clock=java.time.Clock.systemDefaultZone()):Bitmap {
        val bw=width.coerceAtLeast(1);val bh=height.coerceAtLeast(1)
        val out=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        val vW=360f
        val vH=vW*bh.toFloat()/bw.toFloat()
        c.scale(bw/vW,bh/vH)
        val low=DeviceTier.low
        val pal=DawnArt.paletteFor(event)
        DawnArt.drawBackground(c,vW,vH,lowTier=low,widget=false,quiet=true)

        val cardW=vW*0.845f
        val cardH=vH*0.775f
        val sx=(vW-cardW)/2f
        val sy=vH*0.085f
        val rx=26f
        val dateText=Countdown.displayDate(event,clock)
        val copy=DawnArt.stampCounter(event,clock)
        val photo=if(event.photoEnabled && event.photo.isNotBlank()) PhotoStorage.bitmap(context,event.photo) else null

        c.save()
        c.translate(sx,sy)
        c.clipPath(Path().apply { addRoundRect(0f,0f,cardW,cardH,rx,rx,Path.Direction.CW) })
        val discR=minOf(cardW*0.34f,cardH*0.25f)
        val discCx=cardW*0.50f
        val discCy=cardH*0.40f
        val discLayout=DawnArt.fitDiscCounter(
            discCx,discCy,discR,cardW,cardH,
            copy.main,copy.unit,copy.pastBadge,
            preferredNumSize=discR*0.72f,preferredUnitSize=discR*0.20f,dx=0f,dy=0f
        )
        val sx0=(discCx-discR*1.30f).coerceAtLeast(cardW*0.24f)
        val sx1=(discCx-discR*0.12f).coerceAtLeast(sx0+24f)
        DawnArt.drawDiscCardArtwork(
            c,cardW,cardH,pal,
            discCx=discCx,discCy=discCy,discR=discR,
            peakDeg=148f,glowScale=1.15f,
            photo=photo,photoAsBackground=event.photoAsBackground,
            stars=false,bottomFade=true,
            postmarkCenter=null,postmarkR=0f,
            stripeX0=sx0,stripeX1=sx1,
            seed=41,lowTier=low
        )
        DawnArt.drawDiscCounter(c,discLayout)

        // Event title + date centred below the ring.
        val pad=22f
        val textW=(cardW-pad*2).coerceAtLeast(60f)
        val datePaint=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.argb(204,255,255,255);textSize=13f;typeface=Typeface.create("sans-serif",Typeface.NORMAL)
            textAlign=Paint.Align.CENTER
        }
        val isStory=bh>bw*1.5f
        val titlePaint=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.WHITE;textSize=if(isStory) 21f else 22f;typeface=DawnArt.semiboldTypeface
        }
        val titleLayout=fitTitleLayout(event.title,if(isStory) 21f else 22f,13f,textW,if(isStory) 4 else 3,titlePaint,android.text.Layout.Alignment.ALIGN_CENTER)
        val dateH=if(event.showDate) datePaint.fontMetrics.let { it.descent-it.ascent } else 0f
        val dateGap=if(event.showDate) 6f else 0f
        val blockH=titleLayout.height+dateGap+dateH
        val spaceTop=discCy+discR+14f
        val spaceBottom=cardH-pad
        val titleTop=(spaceTop+((spaceBottom-spaceTop-blockH)*0.45f).coerceAtLeast(0f)).coerceAtMost((spaceBottom-blockH).coerceAtLeast(spaceTop))
        c.save();c.translate(pad,titleTop);titleLayout.draw(c);c.restore()
        if(event.showDate) {
            val rep=if(event.repeat!=RepeatUnit.NONE) " · ${Countdown.repeatLabel(event)}" else ""
            val meta=android.text.TextUtils.ellipsize(dateText+rep,datePaint,textW,android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(meta,cardW/2f,titleTop+titleLayout.height+dateGap-datePaint.fontMetrics.ascent,datePaint)
        }
        if(photo!=null && !event.photoAsBackground) {
            val side=52f
            WidgetRenderer.drawFramedPhoto(c,photo,RectF(pad,cardH*0.14f,pad+side,cardH*0.14f+side),event,clock)
        }
        DawnArt.drawCardBorder(c,cardW,cardH,rx,pal,strokeWidth=1f)
        c.restore()

        // Small minimalist "✦ Daybound" signature below the card.
        val sigY=sy+cardH+(vH-(sy+cardH))*0.52f
        val brandPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.argb(185,0xFF,0xF4,0xEA);textSize=11.5f
            letterSpacing=0.14f;typeface=DawnArt.lightTypeface
        }
        val sigText=tr("Daybound")
        val textW2=brandPaint.measureText(sigText)
        val starR=4.2f
        val gap=7f
        val totalW=starR*2+gap+textW2
        val startX=(vW-totalW)/2f
        val starPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL;color=DawnArt.DISC_CREAM;alpha=205 }
        DawnArt.drawFourPointStar(c,startX+starR,sigY,starR,starPaint)
        val fm=brandPaint.fontMetrics
        c.drawText(sigText,startX+starR*2+gap,sigY-(fm.ascent+fm.descent)/2f,brandPaint)
        return out
    }

    internal enum class StampSize(val ratio:String,val width:Int,val height:Int,val frame:RectF,val seal:RectF) {
        STORY("9:16",1080,1920,RectF(95f,96f,265f,486f),RectF(20f,50f,108f,138f)),
        SQUARE("1:1",1080,1080,RectF(55f,48f,305f,248f),RectF(2f,6f,76f,80f)),
        LANDSCAPE("4:3",1440,1080,RectF(75f,26f,285f,176f),RectF(14f,0f,78f,64f))
    }

    private const val GIF_END=1750f
    private const val GIF_STEP=60
    /** Finished poster first, so chats that show only the first frame still show it; then stamp and postmark land. */
    private val gifTimes=listOf(GIF_END)+generateSequence(0f) { it+GIF_STEP }.takeWhile { it<GIF_END }
    private val stick=android.view.animation.PathInterpolator(.2f,.9f,.25f,1f)
    private val slamIn=android.view.animation.PathInterpolator(.5f,0f,.9f,.45f)
    private val slamOut=android.view.animation.PathInterpolator(.2f,.7f,.3f,1f)
    private fun mix(a:Float,b:Float,t:Float)=a+(b-a)*t
    private fun part(ms:Float,start:Float,length:Float)=((ms-start)/length).coerceIn(0f,1f)

    internal fun writeStampGif(context:Context,event:Event,size:StampSize,out:java.io.OutputStream) {
        val width=if(size==StampSize.LANDSCAPE) 640 else 540
        val height=width*size.height/size.width
        fun pixels(ms:Float):IntArray {
            val image=renderStampPoster(context,event,width,height,ms=ms)
            return IntArray(width*height).also { image.getPixels(it,0,width,0,0,width,height);image.recycle() }
        }
        val whole=pixels(GIF_END)
        val gif=GifEncoder(out,width,height,listOf(whole))
        gifTimes.forEachIndexed { i,ms -> gif.frame(if(i==0) whole else pixels(ms),if(i==0) 1100 else GIF_STEP) }
        gif.finish()
    }

    /** Geometry is in the 360-unit coordinate space of moments.html; [ms] is the moment of the stamping animation. */
    fun renderStampPoster(context:Context,event:Event,width:Int=1080,height:Int=1350,clock:java.time.Clock=java.time.Clock.systemDefaultZone(),ms:Float=GIF_END):Bitmap {
        val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        val size=when {
            height>width -> StampSize.STORY
            height==width -> StampSize.SQUARE
            else -> StampSize.LANDSCAPE
        }
        val story=size==StampSize.STORY
        val light=ReferenceUi.theme==AppTheme.LIGHT
        val scale=minOf(width/360f,height*size.width/(360f*size.height))
        c.drawColor(if(light) 0xfff4e8d8.toInt() else 0xff0b0e1c.toInt())
        c.translate((width-360*scale)/2f,0f)
        c.scale(scale,scale)
        val box=size.frame
        val local=Countdown.eventClock(event,clock)
        val today=ArrivalMoment.due(event,local)
        val date=if(today) java.time.LocalDate.now(local) else Countdown.occurrence(event,local).date
        val days=Countdown.daysUntil(date,local)
        val counter=DawnArt.stampCounter(event,local)
        val ink=if(light) 0xff1f2a55.toInt() else DawnArt.STAR_CREAM
        val paint=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color=ink;textAlign=Paint.Align.CENTER }
        if(story) {
            val kick=when {
                today -> tr("Hôm nay là ngày đó")
                days>0 -> tr("Còn %s ngày nữa",days)
                else -> tr("Đã qua")
            }
            paint.textSize=12f
            paint.letterSpacing=.1f
            val glyph=if(light) "☁" else "✦"
            c.drawText("$glyph  ${kick.uppercase(Lang.locale)}  $glyph",180f,39f,paint)
            paint.letterSpacing=0f
            c.drawText(tr("Daybound"),180f,619f,paint)
        }
        val fall=stick.getInterpolation(part(ms,0f,412f))
        val rest=stick.getInterpolation(part(ms,412f,338f))
        val thump=part(ms,1030f,280f).let { 1f-.008f*if(it<.35f) it/.35f else (1f-it)/.65f }
        if(fall<1f) c.saveLayerAlpha(null,(255*fall).toInt()) else c.save()
        c.translate(0f,mix(mix(-22f,2f,fall),0f,rest))
        c.rotate(mix(mix(-5f,.5f,fall),0f,rest),box.centerX(),box.centerY())
        val grow=mix(mix(1.1f,.995f,fall),1f,rest)*thump
        c.scale(grow,grow,box.centerX(),box.centerY())
        c.translate(box.left,box.top)
        val path=DawnArt.stampPerforatedPath(box.width(),box.height(),3f,10f)
        paint.color=DawnArt.PAPER_CREAM
        paint.setShadowLayer(12f,0f,5f,0x55000000)
        c.drawPath(path,paint)
        paint.clearShadowLayer()
        c.translate(9f,9f)
        val w=box.width()-18f
        val ah=box.height()-18f
        c.clipRect(0f,0f,w,ah)
        val x=w*if(story) .20f else .16f
        val r=w*if(story) .75f else .42f
        val y=r-ah*if(story) .03f else .62f
        if(light) {
            paint.shader=LinearGradient(0f,0f,0f,ah,intArrayOf(0xff1d36a4.toInt(),0xff3556d4.toInt(),
                0xff7f99f0.toInt(),0xffffab80.toInt(),0xfff7ece2.toInt()),null,Shader.TileMode.CLAMP)
            c.drawRect(0f,0f,w,ah,paint)
            paint.shader=null
            DawnArt.drawDaySunDisc(c,x,y,r)
        } else {
            DawnArt.drawCardSky(c,w,ah,warmCxFrac=.82f,warmCyFrac=.58f)
            DawnArt.drawEclipseDisc(c,x,y,r,peakDeg=40f)
        }
        paint.color=0x42ffffff
        for(i in (w*.58f).toInt() until w.toInt() step 4) c.drawLine(i.toFloat(),ah*.2f,i.toFloat(),ah*.86f,paint)
        paint.color=ink
        paint.textAlign=Paint.Align.RIGHT
        paint.typeface=DawnArt.lightTypeface
        val count=if(today) tr("Hôm nay") else listOf(counter.main,counter.unit,counter.pastBadge).joinToString(" ").trim()
        paint.textSize=if(today) 23f else 28f
        paint.textSize*=minOf(1f,(w-18f)/paint.measureText(count).coerceAtLeast(1f))
        paint.setShadowLayer(2f,0f,1f,if(light) 0x99ffffff.toInt() else 0x99000000.toInt())
        c.drawText(count,w-9f,32f,paint)
        paint.textAlign=Paint.Align.LEFT
        paint.color=Color.WHITE
        paint.textSize=10f
        if(story) { c.translate(14f,ah*.56f);c.rotate(90f) } else c.translate(12f,ah-12f)
        c.drawText("○  ${tr("Daybound").uppercase(Lang.locale)}  ─  Nº ${kotlin.math.abs(days).toString().padStart(3,'0')}",0f,0f,paint)
        c.restore()
        val seal=size.seal
        val down=slamIn.getInterpolation(part(ms,700f,342f))
        val back=slamOut.getInterpolation(part(ms,1042f,234f))
        val calm=part(ms,1276f,324f).let { it*it*(3-2*it) }
        if(down>0f) {
            c.save()
            c.translate(mix(-16f,0f,down),mix(-46f,0f,down))
            c.rotate(mix(-18f,0f,down),seal.centerX(),seal.centerY())
            val press=mix(mix(mix(2.3f,.9f,down),1.03f,back),1f,calm)
            c.scale(press,press,seal.centerX(),seal.centerY())
            DawnArt.drawPostmark(c,seal.centerX(),seal.centerY(),seal.width()*.48f,Countdown.formatDate(date),ink,down)
            c.restore()
            val spread=part(ms,1030f,700f)
            if(spread>0f && spread<1f) {
                paint.clearShadowLayer()
                paint.style=Paint.Style.STROKE
                paint.strokeWidth=2f
                paint.color=ink
                paint.alpha=(140*(1f-spread)).toInt()
                c.drawCircle(seal.centerX(),seal.centerY(),seal.width()*.48f*mix(.7f,1.9f,spread),paint)
                paint.style=Paint.Style.FILL
            }
        }
        paint.clearShadowLayer()
        paint.color=ink
        paint.typeface=DawnArt.semiboldTypeface
        val title=fitTitleLayout(event.title,if(story) 26f else 20f,12f,320f,if(story) 4 else 2,paint)
        val top=box.bottom+if(story) 17f else 12f
        c.save();c.translate(20f,top);title.draw(c);c.restore()
        if(event.showDate) {
            paint.typeface=DawnArt.lightTypeface
            paint.textSize=13f
            paint.textAlign=Paint.Align.CENTER
            c.drawText(date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).withLocale(Lang.locale)),180f,top+title.height+20f,paint)
        }
        return out
    }

    internal fun showStamp(activity:Activity,event:Event,initial:StampSize=StampSize.STORY) {
        val store=EventStore(activity)
        var gif=store.shareGif()
        ReferenceUi.sheet(activity,tr("Chia sẻ dạng ảnh")) { body,close ->
            var selected=initial
            val preview=ImageView(activity).apply { scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription=event.title }
            body.addView(preview,LinearLayout.LayoutParams(-1,ReferenceUi.dp(activity,236f)))
            ReferenceUi.section(body,tr("Cỡ"))
            val sizes=LinearLayout(activity)
            body.addView(sizes,LinearLayout.LayoutParams(-1,ReferenceUi.dp(activity,48f)).apply { bottomMargin=ReferenceUi.dp(activity,20f) })
            fun select(size:StampSize) {
                selected=size
                ArtworkQueue.render(preview,{ renderStampPoster(activity,event,720,720*size.height/size.width).apply { prepareToDraw() } }) {
                    preview.setImageBitmap(it)
                    if(gif) ArtworkQueue.render(preview,{
                        val width=if(DeviceTier.low) 160 else 240
                        android.graphics.drawable.AnimationDrawable().apply {
                            gifTimes.forEachIndexed { i,ms ->
                                addFrame(android.graphics.drawable.BitmapDrawable(activity.resources,renderStampPoster(activity,event,width,width*size.height/size.width,ms=ms)),if(i==0) 1100 else GIF_STEP)
                            }
                        }
                    }) { moving -> preview.setImageDrawable(moving);if(android.animation.ValueAnimator.areAnimatorsEnabled()) moving.start() }
                }
                StampSize.entries.forEachIndexed { i,item ->
                    val button=sizes.getChildAt(i) as android.widget.TextView
                    button.isSelected=item==size
                    button.background=ReferenceUi.shape(activity,if(item==size) ReferenceUi.ACCENT else ReferenceUi.CONTROL,14f)
                    button.setTextColor(if(item==size) ReferenceUi.ON_ACCENT else ReferenceUi.TEXT)
                }
            }
            StampSize.entries.forEach { size ->
                sizes.addView(ReferenceUi.text(activity,size.ratio,15f).apply {
                    gravity=android.view.Gravity.CENTER
                    setOnClickListener { select(size) }
                },LinearLayout.LayoutParams(0,-1,1f).apply { marginEnd=ReferenceUi.dp(activity,3f) })
            }
            select(initial)
            ReferenceUi.section(body,tr("Định dạng"))
            val formats=ReferenceUi.group(body)
            lateinit var rows:List<ReferenceRow>
            fun choose(moving:Boolean) {
                gif=moving;store.setShareGif(moving)
                rows.forEachIndexed { i,row -> row.text=tr(if(i==0) "Ảnh tĩnh · PNG" else "Ảnh động · GIF")+(if((i==1)==moving) "\n✓" else "") }
                select(selected)
            }
            rows=listOf(
                ReferenceUi.row(formats,tr("Ảnh tĩnh · PNG"),if(gif) "" else "✓") { choose(false) },
                ReferenceUi.row(formats,tr("Ảnh động · GIF"),if(gif) "✓" else "") { choose(true) }
            ).onEach { it.showChevron=false }
            val actions=ReferenceUi.group(body)
            fun export(save:Boolean) {
                close()
                val moving=gif
                val extension=if(moving) "gif" else "png"
                if(moving) android.widget.Toast.makeText(activity,tr("Đang tạo ảnh động…"),android.widget.Toast.LENGTH_SHORT).show()
                fun write(out:java.io.OutputStream) {
                    if(moving) writeStampGif(activity,event,selected,out)
                    else check(renderStampPoster(activity,event,selected.width,selected.height).compress(Bitmap.CompressFormat.PNG,100,out))
                }
                exportImage(activity) {
                    if(save && android.os.Build.VERSION.SDK_INT>=29) {
                        val resolver=activity.contentResolver
                        val values=ContentValues().apply {
                            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,"Daybound-${System.currentTimeMillis()}.$extension")
                            put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"image/$extension")
                            put(android.provider.MediaStore.MediaColumns.IS_PENDING,1)
                        }
                        val uri=checkNotNull(resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values))
                        try {
                            checkNotNull(resolver.openOutputStream(uri)).buffered().use { write(it) }
                            values.clear()
                            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING,0)
                            check(resolver.update(uri,values,null,null)>0)
                        } catch(e:Exception) { resolver.delete(uri,null,null);throw e }
                        activity.runOnUiThread { android.widget.Toast.makeText(activity,tr("Đã lưu ảnh"),android.widget.Toast.LENGTH_SHORT).show() }
                    } else shareImage(activity,extension,event.title,::write)
                }
            }
            if(android.os.Build.VERSION.SDK_INT>=29) ReferenceUi.row(actions,tr("Lưu vào máy")) { export(true) }
            ReferenceUi.row(actions,tr("Chia sẻ…")) { export(false) }
        }
    }
    fun show(activity:Activity,event:Event) {
        ReferenceUi.sheet(activity,tr("Chia sẻ sự kiện")) { body,close ->
            val group=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(group,tr("Ảnh tem và ảnh động"),icon=R.drawable.ic_line_star) { close();showStamp(activity,event) }.apply { tag="share_stamp";subtitle=tr("PNG, GIF để đăng Story hoặc gửi bạn") }
            listOf(tr("Chia sẻ dạng ảnh") to R.drawable.ic_line_image,tr("Mã QR sự kiện") to R.drawable.ic_line_layers,tr("Chia sẻ tệp sự kiện") to R.drawable.ic_line_doc)
                .forEachIndexed { i,(label,icon) -> ReferenceUi.lineRow(group,label,icon=icon) { close();choose(activity,event,i) } }
        }
    }
    private fun choose(activity:Activity,event:Event,choice:Int) {
        runCatching {
            when(choice) {
                0 -> {
                    val store=EventStore(activity)
                    var format=store.shareFormat()
                    val selectedStyle=store.effectiveShareStyle(event)
                    ReferenceUi.sheet(activity,tr("Mẫu ảnh chia sẻ")) { body,close ->
                        val d=activity.resources.displayMetrics.density
                        fun dp(v:Float)=(v*d).toInt()
                        val isLight=ReferenceUi.theme==AppTheme.LIGHT
                        ReferenceUi.section(body,tr("Khổ ảnh"))
                        val seg=LinearLayout(activity).apply {
                            orientation=LinearLayout.HORIZONTAL
                            background=android.graphics.drawable.GradientDrawable().apply {
                                setColor(if(isLight) ReferenceUi.CONTROL else Color.rgb(28,28,30))
                                cornerRadius=dp(12f).toFloat()
                            }
                            setPadding(dp(3f),dp(3f),dp(3f),dp(3f))
                        }
                        val formatButtons=mutableListOf<android.widget.Button>()
                        fun refreshFormat() {
                            formatButtons.forEachIndexed { idx,btn ->
                                val active=ShareFormat.entries[idx]==format
                                btn.isSelected=active
                                btn.setTextColor(if(active) ReferenceUi.TEXT else ReferenceUi.LINE_MUTED)
                                btn.typeface=Typeface.create("sans-serif",if(active) Typeface.BOLD else Typeface.NORMAL)
                                btn.background=if(active) android.graphics.drawable.GradientDrawable().apply {
                                    setColor(if(isLight) Color.WHITE else Color.rgb(58,58,60))
                                    cornerRadius=dp(10f).toFloat()
                                } else null
                            }
                        }
                        ShareFormat.entries.forEach { fmt ->
                            val btn=android.widget.Button(activity).apply {
                                tag="share_format_${fmt.name}"
                                text=fmt.label;isAllCaps=false;textSize=13f
                                minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
                                setPadding(dp(6f),dp(10f),dp(6f),dp(10f))
                                setOnClickListener {
                                    ReferenceUi.press(this)
                                    format=fmt
                                    store.setShareFormat(fmt)
                                    refreshFormat()
                                }
                            }
                            formatButtons.add(btn)
                            seg.addView(btn,LinearLayout.LayoutParams(0,-2,1f))
                        }
                        refreshFormat()
                        body.addView(seg,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(14f) })

                        ReferenceUi.section(body,tr("Kiểu ảnh"))
                        val styleGroup=ReferenceUi.group(body)
                        ShareStyle.entries.forEach { style ->
                            ReferenceUi.row(styleGroup,style.label,if(style==selectedStyle) "✓" else "") {
                                store.setShareStyle(style)
                                store.setShareFormat(format)
                                close()
                                runCatching {
                                    if(style==ShareStyle.STAMP) {
                                        showStamp(activity,event,if(format==ShareFormat.STORY) StampSize.STORY else StampSize.SQUARE)
                                        return@runCatching
                                    }
                                    val selectedFormat=format
                                    exportImage(activity) { shareBitmap(activity,render(activity,event,style,selectedFormat),event.title) }
                                }.onFailure { ReferenceUi.showMessage(activity,tr("Chưa chia sẻ được"),it.localizedMessage ?: tr("Vui lòng thử lại")) }
                            }.apply {
                                tag="share_style_${style.name}"
                                showChevron=false
                                leadingPreview=ReferenceUi.shareStylePreview(activity,style,event)
                            }
                        }
                    }
                }
                1 -> {
                    val bitmap=qr(event)
                    ReferenceUi.sheet(activity,tr("Mã QR sự kiện")) { body,_ ->
                        body.addView(ImageView(activity).apply { setImageBitmap(bitmap);scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription=tr("Mã QR của %s",event.title) },LinearLayout.LayoutParams(-1,ReferenceUi.dp(activity,300f)))
                        ReferenceUi.help(body,tr("Mở bằng Daybound để nhập sự kiện. Ảnh nền được chuyển qua tệp sao lưu."))
                        ReferenceUi.row(ReferenceUi.group(body),tr("Chia sẻ mã QR"),color=ReferenceUi.ACCENT) { shareBitmap(activity,bitmap,event.title) }
                    }
                }
                else -> exportImage(activity) {
                    val data=BackupArchive.export(activity,listOf(event.copy(id=0,notify=false,archived=false)),includeLeave=false)
                    val file=file(activity,"json").apply { writeText(data,Charsets.UTF_8) }
                    activity.runOnUiThread { if(!activity.isDestroyed && !activity.isFinishing) share(activity,file,"application/json",event.title) }
                }
            }
        }.onFailure { ReferenceUi.showMessage(activity,tr("Chưa chia sẻ được"),it.localizedMessage ?: tr("Vui lòng thử lại")) }
    }
    private fun file(context:Context,extension:String):File=File(File(context.cacheDir,"shared-events").apply { mkdirs() },"event_${UUID.randomUUID()}.$extension")
    private fun exportImage(activity:Activity,work:()->Unit) {
        Lanes.files.execute {
            runCatching(work).onFailure {
                activity.runOnUiThread {
                    if(!activity.isDestroyed && !activity.isFinishing)
                        ReferenceUi.showMessage(activity,tr("Chưa chia sẻ được"),tr("Vui lòng thử lại"))
                }
            }
        }
    }
    private fun shareBitmap(activity:Activity,bitmap:Bitmap,title:String)=
        shareImage(activity,"png",title) { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
    private fun shareImage(activity:Activity,extension:String,title:String,write:(java.io.OutputStream)->Unit) {
        val file=file(activity,extension);file.outputStream().buffered().use(write)
        activity.runOnUiThread {
            if(!activity.isDestroyed && !activity.isFinishing) runCatching { share(activity,file,"image/$extension",title) }
                .onFailure { ReferenceUi.showMessage(activity,tr("Chưa chia sẻ được"),tr("Vui lòng thử lại")) }
        }
    }
    private fun share(activity:Activity,file:File,mime:String,title:String) {
        val uri=Uri.Builder().scheme("content").authority("${activity.packageName}.share").appendPath("event").appendPath(file.name).build()
        val intent=Intent(Intent.ACTION_SEND).apply { type=mime;putExtra(Intent.EXTRA_STREAM,uri);putExtra(Intent.EXTRA_TITLE,title);clipData=ClipData.newRawUri(title,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        activity.startActivity(Intent.createChooser(intent,tr("Chia sẻ sự kiện")))
    }
    fun read(context:Context,uri:Uri):Event {
        if(uri.scheme=="ngayden") return decodePayload(uri.toString())
        require(uri.scheme in setOf("content","file")) { tr("Nguồn sự kiện không được hỗ trợ") }
        val mime=context.contentResolver.getType(uri).orEmpty()
        if(mime.startsWith("image/")) {
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,bounds) }
            require(bounds.outWidth>0 && bounds.outHeight>0) { tr("Ảnh không hợp lệ") }
            var sample=1;while(bounds.outWidth/sample>1800 || bounds.outHeight/sample>1800) sample*=2
            val bitmap=context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample }) } ?: error(tr("Không đọc được ảnh"))
            val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            val source=RGBLuminanceSource(bitmap.width,bitmap.height,pixels)
            val value=MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)),mapOf(DecodeHintType.TRY_HARDER to true,DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))).text
            return decodePayload(value)
        }
        val data=context.contentResolver.openInputStream(uri)?.use { PhotoStorage.readBounded(it,5*1024*1024) } ?: error(tr("Không đọc được tệp"))
        val raw=data.toString(Charsets.UTF_8)
        if(raw.startsWith(PREFIX)) return decodePayload(raw.trim())
        val root=parsing { JSONObject(raw) }
        val obj=parsing { if(root.optString("app")=="NgayDen") {
            val events=root.getJSONArray("events");require(events.length()==1) { tr("Tệp nhiều sự kiện cần nhập ở Sao lưu và khôi phục") };events.getJSONObject(0)
        } else root }
        val event=parsing { EventCodec.decode(obj) }
        require(event.title.isNotBlank()) { tr("Sự kiện cần có tên") }
        val photoData=root.optJSONObject("photos")?.optString(event.photo).orEmpty()
        val photo=if(photoData.isNotBlank()) PhotoStorage.importBytes(context,Base64.decode(photoData,Base64.DEFAULT)) else ""
        val iconData=event.iconImage.takeIf { it.isNotBlank() }?.let { root.optJSONObject("photos")?.optString(it) }.orEmpty()
        val icon=if(iconData.isNotBlank()) Event.ICON_IMAGE+PhotoStorage.importBytes(context,Base64.decode(iconData,Base64.DEFAULT),png=true) else event.iconText
        return event.copy(id=0,photo=photo,icon=icon,notify=false,archived=false)
    }
}

class EventShareProvider:ContentProvider() {
    override fun onCreate()=true
    private fun file(uri:Uri):File {
        require(uri.pathSegments.size==2 && uri.pathSegments[0]=="event")
        val name=uri.pathSegments[1]
        require(name.matches(Regex("event_[a-fA-F0-9-]+\\.(png|json)")))
        val parent=File(requireNotNull(context).cacheDir,"shared-events").canonicalFile
        return File(parent,name).canonicalFile.also { require(it.parentFile==parent && it.isFile) }
    }
    override fun getType(uri:Uri)=if(uri.lastPathSegment.orEmpty().endsWith(".png")) "image/png" else if(uri.lastPathSegment.orEmpty().endsWith(".gif")) "image/gif" else "application/json"
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,order:String?):Cursor {
        val file=file(uri);val columns=projection ?: arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(columns).apply { addRow(columns.map { when(it) { OpenableColumns.DISPLAY_NAME->file.name;OpenableColumns.SIZE->file.length();else->null } }) }
    }
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor { require(mode=="r");return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun insert(uri:Uri,values:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun delete(uri:Uri,selection:String?,args:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun update(uri:Uri,values:ContentValues?,selection:String?,args:Array<out String>?):Int=throw UnsupportedOperationException()
}

class SharedEventImportActivity:Screen() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val shared=when(intent.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT).takeIf { intent.type?.startsWith("text/plain")==true }
            else -> null
        }?.toString()
        if(!shared.isNullOrBlank()) {
            val note=NoteImport.read(shared,intent.getStringExtra(Intent.EXTRA_SUBJECT))
            if(note.tasks.isEmpty()) ReferenceUi.showMessage(this,tr("Không nhập được"),tr("Không thấy việc nào trong đoạn chữ này.")).setOnDismissListener { finish() }
            else NoteImport.review(this,note,
                onImported={ startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));finish() },
                onDismiss={ if(!isFinishing) finish() })
            return
        }
        runCatching {
            val source=intent.data ?: (if(android.os.Build.VERSION.SDK_INT>=33) intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)) ?: error(tr("Không có sự kiện để nhập"))
            require(source.scheme in setOf("content","file","ngayden")) { tr("Nguồn chia sẻ không hợp lệ") }
            if(IcsImport.isIcsSource(this,intent,source)) offScreen({ IcsImport.readUri(this,source) },::refuse) { events ->
                IcsImport.showSelectionSheet(
                    this,
                    events,
                    onImported={ startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));finish() },
                    onDismiss={ if(!isFinishing) finish() }
                )
            } else {
                require(source.scheme in setOf("content","ngayden")) { tr("Nguồn chia sẻ không hợp lệ") }
                offScreen({ EventShare.read(this,source) },::refuse) { event ->
                    ReferenceUi.confirm(this,tr("Nhập sự kiện"),event.title+"\n"+Countdown.eventDate(event),tr("Thêm sự kiện"),false) {
                        EventStore(this).save(event.copy(id=0));WidgetEngine.refreshSoon(this,"Nhập sự kiện chia sẻ");ReminderScheduler.reschedule(this)
                        startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));finish()
                    }.setOnDismissListener { if(!isFinishing) finish() }
                }
            }
        }.onFailure(::refuse)
    }
    private fun refuse(error:Throwable) { ReferenceUi.showMessage(this,tr("Không nhập được"),error.localizedMessage ?: tr("Tệp không hợp lệ")).setOnDismissListener { finish() } }
}

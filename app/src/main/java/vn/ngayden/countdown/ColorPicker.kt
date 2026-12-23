package vn.ngayden.countdown

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.*
import java.util.Locale
import kotlin.math.abs

object ColorPicker {
    internal const val GRID_COLS = 12
    internal const val GRID_ROWS = 10
    // 359° avoids wrapping 360° back to 0° (red) at the right edge so drags stay under the finger.
    private const val MAX_HUE = 359f

    private fun rgb(r:Int,g:Int,b:Int)=(0xff shl 24) or (r.coerceIn(0,255) shl 16) or (g.coerceIn(0,255) shl 8) or b.coerceIn(0,255)
    private fun isGray(color:Int):Boolean {
        val r=(color shr 16) and 0xff;val g=(color shr 8) and 0xff;val b=color and 0xff
        return r==g && g==b
    }
    private fun hsvToRgb(h:Float,s:Float,v:Float):Int {
        val hue=((h%360f)+360f)%360f
        val c=v*s;val x=c*(1f-abs((hue/60f)%2f-1f));val m=v-c
        val rf:Float;val gf:Float;val bf:Float
        when((hue/60f).toInt()) {
            0 -> { rf=c;gf=x;bf=0f }
            1 -> { rf=x;gf=c;bf=0f }
            2 -> { rf=0f;gf=c;bf=x }
            3 -> { rf=0f;gf=x;bf=c }
            4 -> { rf=x;gf=0f;bf=c }
            else -> { rf=c;gf=0f;bf=x }
        }
        return rgb(((rf+m)*255f+.5f).toInt(),((gf+m)*255f+.5f).toInt(),((bf+m)*255f+.5f).toInt())
    }

    internal fun colorAt(x:Float,y:Float,width:Float=1f,height:Float=1f):Int {
        if(width<=0f || height<=0f) return Color.WHITE
        val nx=(x/width).coerceIn(0f,1f);val ny=(y/height).coerceIn(0f,1f)
        return hsvToRgb(nx*MAX_HUE,(ny*2f).coerceAtMost(1f),(2f-2f*ny).coerceIn(0f,1f))
    }

    internal fun positionOf(color:Int,width:Float=1f,height:Float=1f):Pair<Float,Float> {
        val r=((color shr 16) and 0xff)/255f;val g=((color shr 8) and 0xff)/255f;val b=(color and 0xff)/255f
        val max=maxOf(r,g,b);val min=minOf(r,g,b);val delta=max-min
        val hue=when {
            delta==0f -> 0f
            max==r -> 60f*(((g-b)/delta+6f)%6f)
            max==g -> 60f*((b-r)/delta+2f)
            else -> 60f*((r-g)/delta+4f)
        }
        val nx=(hue/MAX_HUE).coerceIn(0f,1f)
        val ny=(1f-(max+min)/2f).coerceIn(0f,1f)
        return (nx*width) to (ny*height)
    }

    internal fun gridCell(col:Int,row:Int):Int {
        val c=col.coerceIn(0,GRID_COLS-1);val r=row.coerceIn(0,GRID_ROWS-1)
        return if(r==0) { val v=255-c*255/(GRID_COLS-1);rgb(v,v,v) }
        else hsvToRgb(c*360f/GRID_COLS,(.25f+r*.075f).coerceAtMost(1f),(1.08f-r*.085f).coerceIn(.15f,1f))
    }

    internal fun gridColorAt(x:Float,y:Float,width:Float,height:Float):Int {
        if(width<=0f || height<=0f) return gridCell(0,0)
        val col=((x/width).coerceIn(0f,1f)*GRID_COLS).toInt().coerceIn(0,GRID_COLS-1)
        val row=((y/height).coerceIn(0f,1f)*GRID_ROWS).toInt().coerceIn(0,GRID_ROWS-1)
        return gridCell(col,row)
    }

    internal fun gridCellOf(color:Int):Pair<Int,Int>? {
        val opaque=color or (0xff shl 24)
        for(row in 0 until GRID_ROWS) for(col in 0 until GRID_COLS) if(gridCell(col,row)==opaque) return col to row
        return null
    }

    fun show(context:Context,title:String,initial:Int,resetLabel:String?=null,onReset:(()->Unit)?=null,onColor:(Int)->Unit) {
        if(context is Activity) ReferenceUi.hideKeyboard(context)
        var color=initial;var syncing=false;var mode=0
        lateinit var hex:EditText;lateinit var preview:View;lateinit var plane:ColorPlane
        val sliders=mutableListOf<SeekBar>();val numbers=mutableListOf<EditText>();val tabs=mutableListOf<Button>()
        fun dp(v:Float)=ReferenceUi.dp(context,v)
        fun displayHex(value:Int)=if(Color.alpha(value)==255) String.format(Locale.ROOT,"#%06X",value and 0xffffff) else String.format(Locale.ROOT,"#%08X",value)
        fun update(value:Int) {
            color=value;if(syncing) return
            syncing=true;hex.setText(displayHex(color));preview.background=ReferenceUi.shape(context,color,10f).apply { setStroke(dp(1f),ReferenceUi.SEPARATOR) } // white on white
            val channels=intArrayOf(Color.red(color),Color.green(color),Color.blue(color),Color.alpha(color))
            sliders.forEachIndexed { i,b -> b.progress=channels[i] };numbers.forEachIndexed { i,n -> if(n.text.toString()!=channels[i].toString()) n.setText(channels[i].toString()) }
            plane.selected=color;plane.invalidate();syncing=false
        }
        val dialog=Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)
        val card=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(18f),dp(8f),dp(18f),dp(20f)) }
        card.addView(View(context).apply { background=ReferenceUi.shape(context,ReferenceUi.SEPARATOR,3f) },
            LinearLayout.LayoutParams(dp(38f),dp(5f)).apply { gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(10f) })
        val bar=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
        bar.addView(CircleAction(context,"×",ReferenceUi.CONTROL,ReferenceUi.TEXT).apply { text=tr("Hủy");setOnClickListener { dialog.dismiss() } },LinearLayout.LayoutParams(dp(34f),dp(34f)))
        bar.addView(ReferenceUi.text(context,title,17f,bold=true).apply { gravity=Gravity.CENTER;ReferenceUi.fitLine(this) },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(8f);marginEnd=dp(8f) })
        bar.addView(Button(context).apply {
            text=tr("Áp dụng");isAllCaps=false;textSize=16f;setTextColor(ReferenceUi.ACCENT)
            background=null;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(dp(6f),0,0,0)
            setOnClickListener {
                val raw=hex.text.toString().removePrefix("#")
                if(!raw.matches(Regex("([0-9a-fA-F]{6}|[0-9a-fA-F]{8})"))) hex.error=tr("Nhập 6 hoặc 8 ký tự HEX")
                else { onColor(Color.parseColor("#$raw"));dialog.dismiss() }
            }
        },LinearLayout.LayoutParams(-2,dp(36f)))
        card.addView(bar,LinearLayout.LayoutParams(-1,dp(44f)).apply { bottomMargin=dp(10f) })

        val body=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        val header=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;background=ReferenceUi.shape(context,ReferenceUi.GROUP,12f);setPadding(dp(8f),dp(6f),dp(10f),dp(6f)) }
        preview=View(context).apply { contentDescription=tr("Màu đang chọn") }
        header.addView(preview,LinearLayout.LayoutParams(dp(38f),dp(38f)).apply { marginEnd=dp(10f) })
        hex=EditText(context).apply { hint="#RRGGBB / #AARRGGBB";setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED);textSize=16f;setSingleLine();setPadding(dp(4f),dp(6f),dp(4f),dp(6f));background=null }
        header.addView(hex,LinearLayout.LayoutParams(0,-2,1f))
        if(resetLabel!=null && onReset!=null) header.addView(Button(context).apply {
            text=resetLabel;isAllCaps=false;textSize=13f;setTextColor(ReferenceUi.ACCENT)
            background=ReferenceUi.shape(context,ReferenceUi.CONTROL,9f)
            minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
            setPadding(dp(12f),dp(10f),dp(12f),dp(10f))
            setOnClickListener { onReset();dialog.dismiss() }
        },LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(6f) })
        body.addView(header,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(12f) })

        val tabBar=LinearLayout(context).apply { background=ReferenceUi.shape(context,if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SEPARATOR else ReferenceUi.GROUP,12f);setPadding(dp(3f),dp(3f),dp(3f),dp(3f)) }
        body.addView(tabBar,LinearLayout.LayoutParams(-1,dp(44f)).apply { bottomMargin=dp(12f) })
        val planeHolder=FrameLayout(context);body.addView(planeHolder,LinearLayout.LayoutParams(-1,dp(220f)))
        plane=ColorPlane(context) { chosen -> update((chosen and 0xffffff) or (Color.alpha(color) shl 24)) }.apply { tag="color_plane";selected=color }
        planeHolder.addView(plane,FrameLayout.LayoutParams(-1,-1))
        val channelGroup=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;background=ReferenceUi.shape(context,ReferenceUi.GROUP,12f);clipToOutline=true }
        body.addView(channelGroup,LinearLayout.LayoutParams(-1,-2))
        fun select(index:Int) {
            mode=index;plane.grid=index==0;plane.contentDescription=if(index==0) tr("Ô màu") else tr("Quang phổ");plane.invalidate()
            planeHolder.visibility=if(index==2) View.GONE else View.VISIBLE
            channelGroup.visibility=if(index==2) View.VISIBLE else View.GONE
            tabs.forEachIndexed { i,b -> b.background=ReferenceUi.shape(context,if(i==index) (if(ReferenceUi.theme==AppTheme.LIGHT) Color.WHITE else Color.rgb(95,95,100)) else Color.TRANSPARENT,9f) }
        }
        listOf(tr("Ô màu"),tr("Quang phổ"),tr("Thanh trượt")).forEachIndexed { i,label ->
            val button=Button(context).apply { text=label;isAllCaps=false;textSize=13f;setTextColor(ReferenceUi.TEXT);setPadding(0,0,0,0);minWidth=0;minimumWidth=0;setOnClickListener { select(i) } }
            tabs.add(button);tabBar.addView(button,LinearLayout.LayoutParams(0,-1,1f))
        }
        val channelColors=listOf(Color.rgb(255,90,90),Color.rgb(48,209,88),Color.rgb(10,132,255),if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.MUTED else Color.WHITE)
        listOf(tr("Đỏ"),tr("Lục"),tr("Lam"),tr("Độ mờ")).forEachIndexed { i,label ->
            val row=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(12f),dp(6f),dp(10f),dp(6f)) }
            row.addView(ReferenceUi.text(context,label,13f),LinearLayout.LayoutParams(dp(52f),-2))
            val barSeek=SeekBar(context).apply { max=255;progressTintList=android.content.res.ColorStateList.valueOf(channelColors[i]);thumbTintList=android.content.res.ColorStateList.valueOf(if(ReferenceUi.theme==AppTheme.LIGHT) channelColors[i] else Color.WHITE) }
            sliders.add(barSeek);row.addView(barSeek,LinearLayout.LayoutParams(0,dp(38f),1f))
            val number=EditText(context).apply { inputType=android.text.InputType.TYPE_CLASS_NUMBER;setSingleLine();textSize=14f;setTextColor(ReferenceUi.TEXT);gravity=Gravity.CENTER;background=ReferenceUi.shape(context,if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.CONTROL else Color.rgb(66,66,69),9f);setPadding(0,0,0,0);contentDescription=tr("%s từ 0 đến 255",label) }
            numbers.add(number);row.addView(number,LinearLayout.LayoutParams(dp(48f),dp(34f)));channelGroup.addView(row)
            barSeek.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seek:SeekBar?,value:Int,fromUser:Boolean) { if(fromUser && !syncing && sliders.size==4) update(Color.argb(sliders[3].progress,sliders[0].progress,sliders[1].progress,sliders[2].progress)) }
                override fun onStartTrackingTouch(seek:SeekBar?) {};override fun onStopTrackingTouch(seek:SeekBar?) {}
            })
            number.addTextChangedListener(object:TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {
                    if(syncing || numbers.size!=4) return
                    val values=numbers.map { it.text.toString().toIntOrNull() }
                    if(values.all { it!=null && it in 0..255 }) update(Color.argb(values[3]!!,values[0]!!,values[1]!!,values[2]!!))
                }
                override fun afterTextChanged(e:Editable?) {}
            })
        }
        select(mode);update(color)
        hex.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {
                if(syncing) return
                val raw=s.toString().removePrefix("#")
                if(raw.matches(Regex("([0-9a-fA-F]{6}|[0-9a-fA-F]{8})"))) {
                    val value=Color.parseColor("#$raw");val pos=hex.selectionStart
                    update(value);hex.setSelection(pos.coerceIn(0,hex.length()));hex.error=null
                }
            }
            override fun afterTextChanged(e:Editable?) {}
        })
        val scroll=ScrollView(context).apply { isVerticalScrollBarEnabled=false;addView(body,FrameLayout.LayoutParams(-1,-2)) }
        card.addView(scroll,LinearLayout.LayoutParams(-1,-2))
        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(GradientDrawable().apply {
                val r=dp(28f).toFloat()
                cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
                setColor(if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SURFACE else if(ReferenceUi.theme==AppTheme.GLASS) Color.rgb(40,44,66) else ReferenceUi.ELEVATED)
                setStroke(dp(1f),if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.SEPARATOR else Color.argb(60,255,255,255))
            })
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes=attributes.apply { dimAmount=.4f;gravity=Gravity.BOTTOM }
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            // Down to the edge of the screen like the other sheets: the page behind showed in a strip under this one.
            if(android.os.Build.VERSION.SDK_INT>=30) {
                ReferenceUi.applySystemBars(this);ReferenceUi.drawBehindBars(this)
                card.setOnApplyWindowInsetsListener { v,insets ->
                    val low=insets.getInsets(android.view.WindowInsets.Type.navigationBars() or android.view.WindowInsets.Type.ime()).bottom
                    v.setPadding(v.paddingLeft,v.paddingTop,v.paddingRight,dp(20f)+low);insets
                }
            }
        }
        dialog.show()
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
        if(ReferenceUi.duration()>0L) {
            card.translationY=context.resources.displayMetrics.heightPixels*.5f
            card.animate().translationY(0f).setDuration(420L)
                .setInterpolator(android.view.animation.PathInterpolator(.32f,.72f,0f,1f)).start()
        }
    }

    private class ColorPlane(context:Context,val onColor:(Int)->Unit):View(context) {
        var selected:Int=Color.WHITE
        var grid=true
        private var touchX=Float.NaN
        private var lastEmitted=0
        private var spectrum:Bitmap?=null
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private val clip=Path()
        private val rect=RectF()

        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
            super.onSizeChanged(w,h,oldw,oldh)
            clip.reset()
            if(w>0 && h>0) {
                val radius=ReferenceUi.dp(context,12f).toFloat()
                rect.set(0f,0f,w.toFloat(),h.toFloat())
                clip.addRoundRect(rect,radius,radius,Path.Direction.CW)
            }
        }

        private fun spectrumBitmap(w:Int,h:Int):Bitmap {
            spectrum?.let { if(it.width==w && it.height==h) return it }
            val pixels=IntArray(w*h);val wf=w.toFloat();val hf=h.toFloat()
            for(y in 0 until h) {
                val offset=y*w
                for(x in 0 until w) pixels[offset+x]=colorAt(x.toFloat(),y.toFloat(),wf,hf)
            }
            return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888).also { spectrum?.recycle();spectrum=it }
        }

        override fun onDetachedFromWindow() { spectrum?.recycle();spectrum=null;super.onDetachedFromWindow() }

        override fun onDraw(canvas:Canvas) {
            val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
            canvas.save()
            canvas.clipPath(clip)
            paint.style=Paint.Style.FILL
            if(grid) {
                for(row in 0 until GRID_ROWS) for(col in 0 until GRID_COLS) {
                    paint.color=gridCell(col,row)
                    canvas.drawRect(col*w/GRID_COLS,row*h/GRID_ROWS,(col+1)*w/GRID_COLS,(row+1)*h/GRID_ROWS,paint)
                }
                gridCellOf(selected)?.let { (col,row) ->
                    rect.set(col*w/GRID_COLS,row*h/GRID_ROWS,(col+1)*w/GRID_COLS,(row+1)*h/GRID_ROWS)
                    val inset=ReferenceUi.dp(context,1.5f).toFloat();rect.inset(inset,inset)
                    val cr=ReferenceUi.dp(context,3f).toFloat()
                    paint.style=Paint.Style.STROKE
                    paint.color=Color.argb(160,0,0,0);paint.strokeWidth=ReferenceUi.dp(context,3.5f).toFloat();canvas.drawRoundRect(rect,cr,cr,paint)
                    paint.color=Color.WHITE;paint.strokeWidth=ReferenceUi.dp(context,2f).toFloat();canvas.drawRoundRect(rect,cr,cr,paint)
                    paint.style=Paint.Style.FILL
                }
            } else {
                canvas.drawBitmap(spectrumBitmap(width,height),0f,0f,null)
                val (px,py)=positionOf(selected,w,h)
                val cx=if(isGray(selected) && (selected and 0xffffff)==(lastEmitted and 0xffffff) && !touchX.isNaN()) touchX else px
                val dot=ReferenceUi.dp(context,7f).toFloat()
                paint.style=Paint.Style.STROKE
                paint.color=Color.argb(140,0,0,0);paint.strokeWidth=ReferenceUi.dp(context,4f).toFloat();canvas.drawCircle(cx,py,dot,paint)
                paint.color=Color.WHITE;paint.strokeWidth=ReferenceUi.dp(context,2f).toFloat();canvas.drawCircle(cx,py,dot,paint)
                paint.style=Paint.Style.FILL
            }
            canvas.restore()
        }

        override fun onTouchEvent(event:MotionEvent):Boolean {
            if(width==0 || height==0) return false
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val x=event.x.coerceIn(0f,width.toFloat());val y=event.y.coerceIn(0f,height.toFloat())
                    val chosen=if(grid) gridColorAt(x,y,width.toFloat(),height.toFloat()) else colorAt(x,y,width.toFloat(),height.toFloat())
                    touchX=x;lastEmitted=chosen;onColor(chosen)
                    if(event.actionMasked==MotionEvent.ACTION_UP) { performClick();parent?.requestDisallowInterceptTouchEvent(false) }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> { parent?.requestDisallowInterceptTouchEvent(false);return true }
            }
            return super.onTouchEvent(event)
        }
        override fun performClick():Boolean { super.performClick();return true }
    }
}

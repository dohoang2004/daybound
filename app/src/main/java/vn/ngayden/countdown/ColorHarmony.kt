package vn.ngayden.countdown

import android.graphics.Color
import kotlin.random.Random

object ColorHarmony {
    enum class Kind(val vi:String) {
        ANALOGOUS("Tương đồng"),
        COMPLEMENTARY("Bổ sung"),
        MONOCHROME("Đơn sắc"),
        TRIADIC("Bộ ba"),
        SPLIT("Tách bổ sung");
        val label get()=tr(vi)
    }

    fun end(start:Int,kind:Kind):Int {
        val hsv=FloatArray(3)
        Color.colorToHSV(start,hsv)
        when(kind) {
            Kind.ANALOGOUS -> hsv[0]=(hsv[0]+30f)%360f
            Kind.COMPLEMENTARY -> { hsv[0]=(hsv[0]+180f)%360f;hsv[1]=(hsv[1]*0.85f).coerceIn(0f,1f) }
            Kind.MONOCHROME -> hsv[2]=(hsv[2]*0.7f).coerceIn(0f,1f)
            Kind.TRIADIC -> hsv[0]=(hsv[0]+120f)%360f
            Kind.SPLIT -> hsv[0]=(hsv[0]+150f)%360f
        }
        return Color.HSVToColor(Color.alpha(start),hsv)
    }

    /** Midpoint colour shifted slightly in hue so complementary ends do not turn muddy. */
    fun blend(start:Int,end:Int,hueShift:Float=25f):Int {
        val mid=Color.rgb((Color.red(start)+Color.red(end))/2,(Color.green(start)+Color.green(end))/2,(Color.blue(start)+Color.blue(end))/2)
        val hsv=FloatArray(3)
        Color.colorToHSV(mid,hsv)
        hsv[0]=(hsv[0]+hueShift+360f)%360f
        return Color.HSVToColor(hsv)
    }

    fun random(rng:Random=Random):Pair<Int,Int> {
        val start=Color.HSVToColor(floatArrayOf(rng.nextFloat()*360f,0.55f+rng.nextFloat()*0.30f,0.75f+rng.nextFloat()*0.20f))
        val kind=Kind.entries[rng.nextInt(Kind.entries.size)]
        return start to end(start,kind)
    }
}

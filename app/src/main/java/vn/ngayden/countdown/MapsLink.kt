package vn.ngayden.countdown

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.net.URLEncoder

object MapsLink {
    fun isHttpUrl(raw:String):Boolean {
        val s=raw.trim().lowercase()
        return s.startsWith("http://") || s.startsWith("https://")
    }

    fun openUrl(location:String):String {
        val loc=location.trim()
        return if(isHttpUrl(loc)) loc
        else "https://www.google.com/maps/search/?api=1&query=${URLEncoder.encode(loc,"UTF-8")}"
    }

    fun directionsUrl(location:String):String {
        val loc=location.trim()
        return if(isHttpUrl(loc)) loc
        else "https://www.google.com/maps/dir/?api=1&destination=${URLEncoder.encode(loc,"UTF-8")}"
    }

    fun openIntent(location:String):Intent = Intent(Intent.ACTION_VIEW,Uri.parse(openUrl(location)))

    fun directionsIntent(location:String):Intent = Intent(Intent.ACTION_VIEW,Uri.parse(directionsUrl(location)))

    fun open(context:Context,location:String) = launch(context,openIntent(location))

    fun directions(context:Context,location:String) = launch(context,directionsIntent(location))

    private fun launch(context:Context,intent:Intent) {
        try {
            context.startActivity(intent)
        } catch(_:ActivityNotFoundException) {
            Toast.makeText(context,tr("Không có ứng dụng bản đồ"),Toast.LENGTH_SHORT).show()
        }
    }

    fun shortName(location:String,maxLen:Int=32):String {
        val loc=location.trim().replace(Regex("\\s+")," ")
        val shown=if(isHttpUrl(loc)) loc.removePrefix("https://").removePrefix("http://") else loc
        return if(shown.length>maxLen) shown.take(maxLen-1)+"…" else shown
    }
}

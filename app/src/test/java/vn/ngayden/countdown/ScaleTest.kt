package vn.ngayden.countdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Kiểm tĩnh thang góc bo và khoảng cách (s4-2a): mọi số viết thẳng trong phạm vi phải thuộc
 * [ReferenceUi.RADII] / [ReferenceUi.ROUND] và [ReferenceUi.SPACES], trừ danh sách ngoại lệ bên dưới.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ScaleTest {
    private val files=listOf(
        "ReferenceUi.kt","ReferenceControls.kt","MainActivity.kt","EventEditorActivity.kt",
        "TaskSheet.kt","Screen.kt","Sheets.kt","Folds.kt","HomeSoon.kt","LookBack.kt",
        "Welcome.kt","ColorPicker.kt","MonthSheet.kt","WidgetConfigureActivity.kt",
        "WidgetPicker.kt","TabBar.kt","SceneArt.kt","DayActivity.kt"
    )

    private data class ExceptionEntry(val file:String,val marker:String,val reason:String)
    private val exceptions=listOf(
        ExceptionEntry("ReferenceUi.kt","topMargin=dp(panel.context,60f)+top","đẩy scroll xuống dưới thanh đầu trang cao 60dp"),
        ExceptionEntry("ReferenceUi.kt","topMargin=dp(scroll.context,60f)","đẩy scroll xuống dưới thanh đầu trang cao 60dp"),
        ExceptionEntry("ReferenceUi.kt","topMargin=-dp(panel.context,108f)","hạ nền trời xuống để dải sáng nằm sau đầu trang"),
        ExceptionEntry("ReferenceUi.kt","marginStart=dp(context,74f)","thụt đường kẻ sau cột số ngày rộng 74dp trong pickRow"),
        ExceptionEntry("ReferenceUi.kt","if(parent.inForm()) 44f else 54f","thụt đường kẻ thẳng mép chữ sau icon (44dp trong form, 54dp ngoài form)"),
        ExceptionEntry("ReferenceUi.kt","thumbDrawable=shape(context,Color.TRANSPARENT,0f)","núm ẩn trong suốt của Switch, vẽ núm thật trên trackDrawable"),
        ExceptionEntry("ReferenceUi.kt","coerceAtLeast(dp(context,48f))","chừa tối thiểu 48dp dưới thanh trạng thái cho bảng kéo lên"),
        ExceptionEntry("MainActivity.kt","edgeBottom+dp(TabBar.HEIGHT.toInt()+24)","đệm đáy trang chủ né thanh tab nổi cao 60dp"),
        ExceptionEntry("MainActivity.kt","dp(TabBar.HEIGHT.toInt()+24)","đệm đáy trang chủ né thanh tab nổi cao 60dp"),
        ExceptionEntry("EventEditorActivity.kt","marginStart=dp(52)","thụt đường kẻ thẳng mép chữ sau icon"),
        ExceptionEntry("EventEditorActivity.kt","marginStart=dp(54)","thụt đường kẻ thẳng mép chữ sau icon trong mục mở rộng"),
        ExceptionEntry("WidgetConfigureActivity.kt","marginStart=dp(54)","thụt đường kẻ thẳng mép chữ sau icon")
    )

    private fun sourceDir():File = listOf(
        File("src/main/java/vn/ngayden/countdown"),
        File("app/src/main/java/vn/ngayden/countdown")
    ).first { it.isDirectory }

    private fun stripCommentsAndStrings(line:String):String {
        val out=StringBuilder(line.length)
        var i=0;var inString=false
        while(i<line.length) {
            val c=line[i]
            if(!inString && c=='/' && i+1<line.length && line[i+1]=='/') break
            if(!inString && c=='/' && i+1<line.length && line[i+1]=='*') {
                val end=line.indexOf("*/",i+2)
                if(end<0) break
                i=end+2;continue
            }
            if(c=='"' && (i==0 || line[i-1]!='\\')) { inString=!inString;out.append(' ');i++;continue }
            out.append(if(inString) ' ' else c)
            i++
        }
        return out.toString()
    }

    private fun balancedArgs(text:String,openParen:Int):String? {
        if(openParen<0 || openParen>=text.length || text[openParen]!='(') return null
        var depth=0
        for(i in openParen until text.length) {
            when(text[i]) {
                '(' -> depth++
                ')' -> { depth--;if(depth==0) return text.substring(openParen+1,i) }
            }
        }
        return text.substring(openParen+1)
    }

    private fun splitTopLevelCommas(args:String):List<String> {
        val parts=mutableListOf<String>()
        var depth=0;var start=0
        for(i in args.indices) {
            when(args[i]) {
                '(','[','{' -> depth++
                ')',']','}' -> depth--
                ',' -> if(depth==0) { parts+=args.substring(start,i).trim();start=i+1 }
            }
        }
        parts+=args.substring(start).trim()
        return parts
    }

    /** Xoá biểu thức điều kiện trong if(...) và biểu thức màu/kích thước trước khi tách số dp. */
    private fun stripConditions(expr:String):String {
        val sb=StringBuilder()
        var i=0
        while(i<expr.length) {
            if(expr.startsWith("if(",i) && (i==0 || !expr[i-1].isLetterOrDigit())) {
                var depth=0;var j=i+2
                while(j<expr.length) {
                    if(expr[j]=='(') depth++
                    else if(expr[j]==')') { depth--;if(depth==0) { j++;break } }
                    j++
                }
                sb.append("if()");i=j
            } else {
                sb.append(expr[i]);i++
            }
        }
        return sb.toString()
    }

    private val numberRe=Regex("""(?<![\w.])(-?\d+(?:\.\d+)?)f?(?![\w])""")
    private val hexRe=Regex("""0[xX][0-9a-fA-F]+""")
    private val fracScaleRe=Regex("""\b(?:widthPixels|heightPixels|density)\s*\*\s*\.?\d+(?:\.\d+)?f?""")
    private val shapeCallRe=Regex("""\bshape\s*\(""")
    private val cornerRadiusRe=Regex("""\bcornerRadius\s*=\s*([^;}\n]+)""")
    private val padMarginCallRe=Regex("""\b(setPaddingRelative|setPadding|setMargins|space)\s*\(""")
    private val marginPropRe=Regex("""\b(?:topMargin|bottomMargin|leftMargin|rightMargin|marginStart|marginEnd|compoundDrawablePadding)\s*=\s*([^;}\n]+)""")

    private fun extractNumbers(expr:String):List<Float> {
        val clean=stripConditions(expr).replace(hexRe," ").replace(fracScaleRe," ")
        return numberRe.findAll(clean).map { kotlin.math.abs(it.groupValues[1].toFloat()) }.toList()
    }

    private fun validRadius(v:Float):Boolean = v in ReferenceUi.RADII || v==ReferenceUi.ROUND
    private fun validSpace(v:Float):Boolean = v==0f || (v==v.toInt().toFloat() && v.toInt() in ReferenceUi.SPACES)

    @Test fun scaleConstantsMatchSpec() {
        assertEquals(setOf(8f,16f,22f,36f),ReferenceUi.RADII)
        assertEquals(999f,ReferenceUi.ROUND,0f)
        assertEquals(8f,ReferenceUi.R_THUMB,0f)
        assertEquals(16f,ReferenceUi.R_TILE,0f)
        assertEquals(22f,ReferenceUi.R_CARD,0f)
        assertEquals(36f,ReferenceUi.R_SHEET,0f)
        assertEquals(setOf(4,8,12,16,20,24,32),ReferenceUi.SPACES)
        assertEquals(24f,ReferenceUi.GROUP_GAP,0f)
    }

    @Test fun allFilesInScopeStayOnScale() {
        val dir=sourceDir()
        val violations=mutableListOf<String>()
        val usedExceptions=HashSet<ExceptionEntry>()
        for(fileName in files) {
            val file=File(dir,fileName)
            assertTrue("Thiếu tệp $fileName",file.isFile)
            val lines=file.readLines()
            lines.forEachIndexed { idx,raw ->
                val lineNo=idx+1
                val code=stripCommentsAndStrings(raw)
                if(code.isBlank()) return@forEachIndexed
                val matchedException=exceptions.firstOrNull { it.file==fileName && it.marker in raw }
                if(matchedException!=null) { usedExceptions+=matchedException;return@forEachIndexed }

                // 1. shape(…)
                for(m in shapeCallRe.findAll(code)) {
                    // Bỏ qua khai báo hàm fun shape(...)
                    val before=code.substring(0,m.range.first).trimEnd()
                    if(before.endsWith("fun")) continue
                    val openIdx=code.indexOf('(',m.range.first)
                    val args=balancedArgs(code,openIdx) ?: continue
                    val parts=splitTopLevelCommas(args)
                    val radiusArg=if(parts.size>=3) parts[2] else if(parts.size==2) parts[1] else continue
                    for(n in extractNumbers(radiusArg)) {
                        if(!validRadius(n)) violations+="$fileName:$lineNo: góc ngoài thang ($n) ở shape($args)"
                    }
                }

                // 2. cornerRadius = …
                for(m in cornerRadiusRe.findAll(code)) {
                    val rhs=m.groupValues[1]
                    for(n in extractNumbers(rhs)) {
                        if(!validRadius(n)) violations+="$fileName:$lineNo: góc ngoài thang ($n) ở cornerRadius=$rhs"
                    }
                }

                // 3. setPadding / setPaddingRelative / setMargins / space(…)
                for(m in padMarginCallRe.findAll(code)) {
                    val fn=m.groupValues[1]
                    val before=code.substring(0,m.range.first).trimEnd()
                    if(before.endsWith("fun") || before.endsWith("fun LinearLayout.")) continue
                    val openIdx=code.indexOf('(',m.range.first)
                    val args=balancedArgs(code,openIdx) ?: continue
                    for(n in extractNumbers(args)) {
                        if(!validSpace(n)) violations+="$fileName:$lineNo: khoảng cách ngoài thang ($n) ở $fn($args)"
                    }
                }

                // 4. *Margin / compoundDrawablePadding = …
                for(m in marginPropRe.findAll(code)) {
                    val rhs=m.groupValues[1]
                    for(n in extractNumbers(rhs)) {
                        if(!validSpace(n)) violations+="$fileName:$lineNo: khoảng cách ngoài thang ($n) ở ${m.value.trim()}"
                    }
                }
            }
        }
        val unused=exceptions.filter { it !in usedExceptions }
        assertEquals("Ngoại lệ thừa không còn khớp dòng nào: $unused",emptyList<ExceptionEntry>(),unused)
        assertEquals("Số ngoài thang:\n${violations.joinToString("\n")}",emptyList<String>(),violations)
    }
}

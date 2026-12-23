package vn.ngayden.countdown

import java.io.OutputStream

/**
 * Looping GIF89a writer. All frames share one 255-colour palette; after the first frame only the
 * changed rectangle is stored, with unchanged pixels transparent, which keeps a poster near 1 MB.
 */
internal class GifEncoder(private val out:OutputStream,private val width:Int,private val height:Int,samples:List<IntArray>) {
    private val palette=palette(samples)
    private val nearest=ShortArray(1 shl 18) { -1 }
    private var previous:ByteArray?=null

    init {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(width);short(height)
        out.write(0xF7);out.write(CLEAR);out.write(0)
        for(i in 0..255) { val c=palette.getOrElse(i) { 0 };out.write(c shr 16 and 255);out.write(c shr 8 and 255);out.write(c and 255) }
        out.write(byteArrayOf(0x21,0xFF.toByte(),11));out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3,1,0,0,0))
    }

    fun frame(pixels:IntArray,delayMs:Int) {
        val now=ByteArray(pixels.size)
        for(y in 0 until height) for(x in 0 until width) {
            val i=y*width+x
            // Ordered dither hides the bands a 255-colour sky would show.
            val d=BAYER[(y and 3)*4+(x and 3)]
            val c=pixels[i]
            now[i]=index((c shr 16 and 255)+d,(c shr 8 and 255)+d,(c and 255)+d).toByte()
        }
        val old=previous
        var left=0;var top=0;var right=width-1;var bottom=height-1
        if(old!=null) {
            left=width;top=height;right=-1;bottom=-1
            for(y in 0 until height) for(x in 0 until width) if(now[y*width+x]!=old[y*width+x]) {
                if(x<left) left=x
                if(x>right) right=x
                if(y<top) top=y
                bottom=y
            }
            if(right<0) { left=0;top=0;right=0;bottom=0 }
        }
        val w=right-left+1;val h=bottom-top+1
        val part=ByteArray(w*h) { k ->
            val i=(top+k/w)*width+left+k%w
            if(old!=null && now[i]==old[i]) CLEAR.toByte() else now[i]
        }
        out.write(byteArrayOf(0x21,0xF9.toByte(),4,if(old==null) 4 else 5));short(delayMs/10);out.write(CLEAR);out.write(0)
        out.write(0x2C);short(left);short(top);short(w);short(h);out.write(0)
        lzw(part)
        previous=now
    }
    fun finish() { out.write(0x3B) }

    private fun short(value:Int) { out.write(value and 255);out.write(value shr 8 and 255) }

    private fun index(r0:Int,g0:Int,b0:Int):Int {
        val r=r0.coerceIn(0,255);val g=g0.coerceIn(0,255);val b=b0.coerceIn(0,255)
        val key=(r shr 2 shl 12) or (g shr 2 shl 6) or (b shr 2)
        val known=nearest[key].toInt()
        if(known>=0) return known
        var best=0;var distance=Int.MAX_VALUE
        for(i in palette.indices) {
            val p=palette[i]
            val dr=(p shr 16 and 255)-r;val dg=(p shr 8 and 255)-g;val db=(p and 255)-b
            val d=3*dr*dr+4*dg*dg+2*db*db
            if(d<distance) { distance=d;best=i }
        }
        nearest[key]=best.toShort()
        return best
    }

    private fun lzw(data:ByteArray) {
        out.write(8)
        val block=ByteArray(255);var used=0
        var bits=0;var count=0
        fun put(code:Int,size:Int) {
            bits=bits or (code shl count);count+=size
            while(count>=8) {
                block[used++]=bits.toByte();bits=bits ushr 8;count-=8
                if(used==255) { out.write(255);out.write(block);used=0 }
            }
        }
        val keys=IntArray(HASH);val codes=IntArray(HASH)
        var next=258;var size=9
        fun reset() { keys.fill(-1);next=258;size=9 }
        reset();put(256,9)
        var prefix=data[0].toInt() and 255
        for(i in 1 until data.size) {
            val c=data[i].toInt() and 255
            val key=(prefix shl 8) or c
            var slot=(key*-1640531527 ushr 19)
            while(keys[slot]!=-1 && keys[slot]!=key) slot=(slot+1) and (HASH-1)
            if(keys[slot]==key) { prefix=codes[slot];continue }
            put(prefix,size)
            if(next<4096) {
                keys[slot]=key;codes[slot]=next
                if(next++==(1 shl size)) size++
            } else { put(256,size);reset() }
            prefix=c
        }
        put(prefix,size)
        if(next==(1 shl size) && size<12) size++ // the decoder has widened its codes by now
        put(257,size)
        if(count>0) block[used++]=bits.toByte()
        if(used>0) { out.write(used);out.write(block,0,used) }
        out.write(0)
    }

    companion object {
        private const val CLEAR=255
        private const val HASH=1 shl 13
        private val BAYER=intArrayOf(-4,0,-3,1,2,-2,3,-1,-3,1,-4,0,3,-1,2,-2)

        /** Median cut over a sparse sample of the given frames. */
        internal fun palette(samples:List<IntArray>):IntArray {
            val total=samples.sumOf { it.size }
            val step=(total/60_000).coerceAtLeast(1)
            val colors=samples.flatMap { s -> s.indices.step(step).map { s[it] and 0xFFFFFF } }.toIntArray()
            class Box(val from:Int,val to:Int) {
                var shift=0;var spread=0
                init {
                    for(s in listOf(16,8,0)) {
                        var lo=255;var hi=0
                        for(i in from until to) { val v=colors[i] shr s and 255;if(v<lo) lo=v;if(v>hi) hi=v }
                        if(hi-lo>spread) { spread=hi-lo;shift=s }
                    }
                }
                val weight get()=spread.toLong()*spread*(to-from)
            }
            val boxes=mutableListOf(Box(0,colors.size))
            while(boxes.size<255) {
                val box=boxes.filter { it.spread>0 && it.to-it.from>1 }.maxByOrNull { it.weight } ?: break
                val sorted=colors.copyOfRange(box.from,box.to).sortedBy { it shr box.shift and 255 }
                sorted.forEachIndexed { i,c -> colors[box.from+i]=c }
                val middle=(box.from+box.to)/2
                boxes.remove(box);boxes+=Box(box.from,middle);boxes+=Box(middle,box.to)
            }
            return IntArray(boxes.size) { k ->
                val b=boxes[k];var r=0L;var g=0L;var bl=0L
                for(i in b.from until b.to) { r+=colors[i] shr 16 and 255;g+=colors[i] shr 8 and 255;bl+=colors[i] and 255 }
                val n=(b.to-b.from).toLong()
                ((r/n).toInt() shl 16) or ((g/n).toInt() shl 8) or (bl/n).toInt()
            }
        }
    }
}

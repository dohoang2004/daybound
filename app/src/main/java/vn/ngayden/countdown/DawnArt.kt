package vn.ngayden.countdown

import android.content.Context
import android.content.ContextWrapper
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.view.View
import java.time.Clock
import java.time.LocalDate
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Shared procedural renderer and visual motifs for the Dawn ("Bình minh — Đĩa lệch") theme. */
object DawnArt {
    const val BG = 0xFF060608.toInt()
    const val BLUE = 0xFF2F6BFF.toInt()
    const val ORANGE = 0xFFFF4A2A.toInt()
    const val CREAM = 0xFFFFE9D6.toInt()
    const val STAR_CREAM = 0xFFFFF4EA.toInt()
    const val PAPER_CREAM = 0xFFF5F4F1.toInt()
    const val MUTED = 0xFF8E8C96.toInt()
    const val ACCENT_SOLID = 0xFFFF6A3D.toInt()
    // Blue -> orange -> warm peach (never purple).
    val ACCENT_GRADIENT = intArrayOf(BLUE, ORANGE, 0xFFFFB38A.toInt())
    const val CARD_BG = 0xFF121216.toInt()
    const val CARD_ELEVATED = 0xFF141418.toInt()
    const val CARD_STROKE = 0x14FFFFFF
    const val SURFACE = CARD_ELEVATED
    const val CONTROL = CARD_ELEVATED

    // v4-B2 "Đĩa lệch" approved palette.
    const val DISC_BLUE = 0xFF3D7BFF.toInt()
    const val DISC_RED = 0xFFFF5A36.toInt()
    const val DISC_CREAM = 0xFFFFE9D6.toInt()
    const val SKY_A = 0xFF05070C.toInt()
    const val SKY_B = 0xFF080D18.toInt()
    const val SKY_C = 0xFF070A12.toInt()
    const val SKY_D = 0xFF0A0F1C.toInt()

    /** Resolved hue set for a Dawn disc card (either iconic Dawn or an event's custom colours). */
    data class Palette(
        val blue: Int,
        val red: Int,
        val kem: Int,
        val hot: Int,
        val skyA: Int,
        val skyB: Int,
        val skyC: Int
    )

    val DAWN_PALETTE = Palette(
        blue = DISC_BLUE,
        red = DISC_RED,
        kem = DISC_CREAM,
        hot = Color.WHITE,
        skyA = SKY_A,
        skyB = SKY_B,
        skyC = SKY_C
    )

    /** Ultra-light display typeface (weight 200) for DAWN countdown numerals. */
    val thinNumberTypeface: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, 200, false)
        else Typeface.create("sans-serif-thin", Typeface.NORMAL)
    }

    /** Light typeface (weight 300) for DAWN units and compact counters. */
    val lightTypeface: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, 300, false)
        else Typeface.create("sans-serif-light", Typeface.NORMAL)
    }

    /** Semibold typeface (weight 600) for DAWN card titles and kickers. */
    val mediumTypeface: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, 500, false)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    val semiboldTypeface: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, 600, false)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private const val GRAIN_SIZE = 128
    @Volatile private var cachedGrain: Bitmap? = null

    fun clearCache() {
        // A worker may still be drawing through a BitmapShader that owns this tile.
        cachedGrain = null
    }

    private fun grainBitmap(): Bitmap {
        cachedGrain?.takeIf { !it.isRecycled }?.let { return it }
        val rng = Random(0xDA012)
        val pixels = IntArray(GRAIN_SIZE * GRAIN_SIZE)
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val a = if (v > 140) ((v - 140) * 2).coerceAtMost(255) else (v / 2)
            pixels[i] = Color.argb(a, v, v, v)
        }
        return Bitmap.createBitmap(pixels, GRAIN_SIZE, GRAIN_SIZE, Bitmap.Config.ARGB_8888).also {
            cachedGrain = it
        }
    }

    internal fun alpha(color: Int, a: Int) =
        Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    internal fun blend(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) * (1f - f) + Color.red(b) * f).roundToInt().coerceIn(0, 255),
            (Color.green(a) * (1f - f) + Color.green(b) * f).roundToInt().coerceIn(0, 255),
            (Color.blue(a) * (1f - f) + Color.blue(b) * f).roundToInt().coerceIn(0, 255)
        )
    }

    /** Keeps event hues vivid while lifting near-black palettes (Đêm, Than chì) so the eclipse still glows. */
    private fun refineTone(color: Int, fallback: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        if (hsv[2] < 0.24f) {
            return blend(fallback, 0xFF9EB4D4.toInt(), 0.55f)
        }
        hsv[1] = hsv[1].coerceIn(0.36f, 0.96f)
        hsv[2] = hsv[2].coerceIn(0.62f, 0.99f)
        return Color.HSVToColor(hsv)
    }

    /** Resolves rim/glow/stripe/sky colours from an event palette (or Dawn's signature set). */
    fun palette(
        startColor: Int? = null,
        endColor: Int? = null,
        midColor: Int? = null,
        dawnDefault: Boolean = (startColor == null && endColor == null && midColor == null)
    ): Palette {
        if (dawnDefault || (startColor == null && endColor == null && midColor == null)) {
            return DAWN_PALETTE
        }
        val blue = refineTone(startColor ?: endColor ?: DISC_BLUE, DISC_BLUE)
        val rawRed = midColor ?: endColor ?: startColor ?: DISC_RED
        val red = refineTone(rawRed, DISC_RED)
        val kem = blend(0xFFFFF4EA.toInt(), red, 0.16f)
        val skyA = blend(0xFF05070C.toInt(), blue, 0.05f)
        val skyB = blend(0xFF080D18.toInt(), blue, 0.07f)
        val skyC = blend(0xFF070A12.toInt(), red, 0.05f)
        return Palette(blue = blue, red = red, kem = kem, hot = Color.WHITE, skyA = skyA, skyB = skyB, skyC = skyC)
    }

    fun paletteFor(event: Event): Palette {
        if (WidgetRenderer.isDawnPalette(event)) return DAWN_PALETTE
        val (s, e) = WidgetRenderer.colors(event)
        return palette(s, e, event.colorMid, dawnDefault = false)
    }

    /** Normalized counter copy shared by Dawn widgets, home album cards, detail card, and share poster. */
    data class StampCounter(
        val main: String,
        val unit: String,
        val pastBadge: String,
        val todayNote: String,
        val isToday: Boolean
    )

    fun stampCounter(event: Event, clock: Clock = Clock.systemDefaultZone(), seconds: Boolean = false): StampCounter {
        val c = Countdown.eventClock(event, clock)
        val occ = Countdown.occurrence(event, c)
        val parts = Countdown.components(event, c, seconds = seconds)
        if (occ.past && event.after == AfterPolicy.ZERO) {
            return StampCounter("0", Countdown.dayUnit(event, 0), "", "", false)
        }
        if (parts.isEmpty()) {
            if (Countdown.under(event, c) != null) return StampCounter(tr("Ngày cuối"), "", "", tr("Hôm nay"), true)
            val customMsg = event.todayMessage.trim()
            val todayLabel = tr("Hôm nay")
            val note = if (customMsg.isNotBlank() && customMsg != "Hôm nay" && tr(customMsg) != todayLabel) {
                tr(customMsg)
            } else {
                tr("Ngày bạn mong đợi")
            }
            return StampCounter(todayLabel, "", "", note, true)
        }
        val isClock = event.display == DisplayMode.LIVE ||
            (event.display == DisplayMode.AUTO && Countdown.inAutoClockWindow(event, c, occ)) ||
            (event.display == DisplayMode.CUSTOM && parts.size > 1 &&
                event.units.any { it in setOf(CountUnit.HOURS, CountUnit.MINUTES, CountUnit.SECONDS) })
        val pastBadge = if (occ.past) tr("đã qua") else ""
        if (isClock && parts.size >= 2) {
            val clockParts = if (parts.size >= 4 && parts.first().unit == CountUnit.DAYS && parts.first().text == "0") {
                parts.drop(1).take(3)
            } else {
                parts.take(3)
            }
            val formatted = clockParts.mapIndexed { index, part ->
                if (index > 0) part.text.padStart(2, '0') else part.text
            }.joinToString(":")
            return StampCounter(formatted, "", pastBadge, "", false)
        }
        val primary = parts.first()
        return StampCounter(primary.text, primary.label, pastBadge, "", false)
    }

    /** Geometry of counter text guaranteed to fit strictly inside the black eclipse disc and visible card. */
    data class DiscTextLayout(
        val discCx: Float,
        val discCy: Float,
        val discR: Float,
        val tx: Float,
        val mainText: String,
        val unitText: String,
        val badgeText: String,
        val numSize: Float,
        val unitSize: Float,
        val badgeSize: Float,
        val numBaseline: Float,
        val unitBaseline: Float,
        val badgeBaseline: Float,
        val numRect: RectF,
        val unitRect: RectF?,
        val badgeRect: RectF?,
        val useLightWeight: Boolean
    )

    private fun rectInsideCircle(rect: RectF, cx: Float, cy: Float, maxR: Float): Boolean {
        val r2 = maxR * maxR
        val xs = floatArrayOf(rect.left, rect.right)
        val ys = floatArrayOf(rect.top, rect.bottom)
        for (x in xs) {
            for (y in ys) {
                val dx = x - cx
                val dy = y - cy
                if (dx * dx + dy * dy > r2) return false
            }
        }
        return true
    }

    /**
     * Sizes and centres the counter numeral, optional unit, and optional past badge strictly inside
     * the eclipse circle (cx, cy, r) and within [0..cardW, 0..cardH], without ever truncating with "…".
     */
    fun fitDiscCounter(
        cx: Float,
        cy: Float,
        r: Float,
        cardW: Float,
        cardH: Float,
        mainText: String,
        unitText: String = "",
        badgeText: String = "",
        preferredNumSize: Float = r * 0.82f,
        preferredUnitSize: Float = max(9.5f, preferredNumSize * 0.30f),
        dx: Float = 0f,
        dy: Float = 0f,
        forceLight: Boolean = false
    ): DiscTextLayout {
        // Fill the ring: start big and let the fit loop shrink; callers' caps were tuned for the old thin disc.
        val wantNum = max(preferredNumSize, r * (if (mainText.length >= 3) 0.9f else 1.08f))
        val wantUnit = max(preferredUnitSize, wantNum * 0.22f).coerceAtMost(max(preferredUnitSize, 20f))
        val marginFrac = if (':' in mainText || mainText.length >= 5) 0.14f else 0.105f
        val safeR = (r - max(2.4f, r * marginFrac)).coerceAtLeast(4f)
        val pad = min(4f, r * 0.14f)
        val cardLeft = pad
        val cardRight = (cardW - pad).coerceAtLeast(cardLeft + 2f)
        val cardTop = pad
        val cardBottom = (cardH - pad).coerceAtLeast(cardTop + 2f)

        val visLeft = max(cardLeft, cx - safeR)
        val visRight = min(cardRight, cx + safeR)
        val defaultTx = if (dx != 0f) cx + dx else (visLeft + visRight) / 2f
        val tx = defaultTx.coerceIn(visLeft + 2f, (visRight - 2f).coerceAtLeast(visLeft + 2f))
        val ty = (cy + dy).coerceIn(max(cardTop, cy - safeR) + 2f, min(cardBottom, cy + safeR) - 2f)

        val hasUnit = unitText.isNotBlank()
        val hasBadge = badgeText.isNotBlank()
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            letterSpacing = 0.02f
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val bounds = Rect()

        fun build(scale: Float): DiscTextLayout {
            val ns = (wantNum * scale).coerceAtLeast(6.5f)
            val useLight = true
            numPaint.typeface = if (useLight) lightTypeface else thinNumberTypeface
            numPaint.textSize = ns
            numPaint.fontFeatureSettings = "tnum"
            numPaint.letterSpacing = if (mainText.any { it.isLetter() }) -0.01f else -0.035f
            numPaint.getTextBounds(mainText, 0, mainText.length, bounds)
            val numW = max(numPaint.measureText(mainText), bounds.width().toFloat())
            val numInkH = max(bounds.height().toFloat(), ns * 0.72f)
            val numOffset = -(bounds.top + bounds.bottom) / 2f

            val us = if (hasUnit) (wantUnit * scale.coerceAtLeast(0.62f)).coerceAtLeast(7f) else 0f
            val bs = if (hasBadge) (wantUnit * 0.82f * scale.coerceAtLeast(0.62f)).coerceAtLeast(6.5f) else 0f

            var unitW = 0f
            var unitH = 0f
            var uAscent = 0f
            if (hasUnit) {
                unitPaint.textSize = us
                unitPaint.getTextBounds(unitText, 0, unitText.length, bounds)
                val fm = unitPaint.fontMetrics
                unitW = max(unitPaint.measureText(unitText), bounds.width().toFloat())
                unitH = max(bounds.height().toFloat(), fm.descent - fm.ascent)
                uAscent = fm.ascent
            }
            var badgeW = 0f
            var badgeH = 0f
            var bAscent = 0f
            if (hasBadge) {
                badgePaint.textSize = bs
                badgePaint.getTextBounds(badgeText, 0, badgeText.length, bounds)
                val fm = badgePaint.fontMetrics
                badgeW = max(badgePaint.measureText(badgeText), bounds.width().toFloat())
                badgeH = max(bounds.height().toFloat(), fm.descent - fm.ascent)
                bAscent = fm.ascent
            }

            val gap1 = if (hasUnit) (us * 0.24f).coerceIn(1.5f, 5f) else 0f
            val gap2 = if (hasBadge) (bs * 0.16f).coerceIn(1f, 3.5f) else 0f
            val totalH = numInkH + (if (hasUnit) gap1 + unitH else 0f) + (if (hasBadge) gap2 + badgeH else 0f)
            val blockTop = ty - totalH / 2f

            val numRect = RectF(tx - numW / 2f, blockTop, tx + numW / 2f, blockTop + numInkH)
            val numBaseline = numRect.centerY() + numOffset

            val unitRect = if (hasUnit) {
                RectF(tx - unitW / 2f, numRect.bottom + gap1, tx + unitW / 2f, numRect.bottom + gap1 + unitH)
            } else null
            val unitBaseline = unitRect?.let { it.top - uAscent } ?: 0f

            val badgeTop = (unitRect?.bottom ?: numRect.bottom) + gap2
            val badgeRect = if (hasBadge) {
                RectF(tx - badgeW / 2f, badgeTop, tx + badgeW / 2f, badgeTop + badgeH)
            } else null
            val badgeBaseline = badgeRect?.let { it.top - bAscent } ?: 0f

            return DiscTextLayout(
                discCx = cx, discCy = cy, discR = r, tx = tx,
                mainText = mainText, unitText = unitText, badgeText = badgeText,
                numSize = ns, unitSize = us, badgeSize = bs,
                numBaseline = numBaseline, unitBaseline = unitBaseline, badgeBaseline = badgeBaseline,
                numRect = numRect, unitRect = unitRect, badgeRect = badgeRect,
                useLightWeight = useLight
            )
        }

        fun fits(layout: DiscTextLayout): Boolean {
            fun ok(rect: RectF): Boolean =
                rect.left >= cardLeft && rect.right <= cardRight &&
                    rect.top >= cardTop && rect.bottom <= cardBottom &&
                    rectInsideCircle(rect, cx, cy, safeR)
            if (!ok(layout.numRect)) return false
            if (layout.unitRect != null && !ok(layout.unitRect)) return false
            if (layout.badgeRect != null && !ok(layout.badgeRect)) return false
            return true
        }

        var scale = 1.0f
        var best = build(scale)
        while (scale > 0.15f && !fits(best)) {
            scale *= 0.92f
            best = build(scale)
        }
        return best
    }

    fun drawDiscCounter(
        canvas: Canvas,
        layout: DiscTextLayout,
        numColor: Int = Color.WHITE,
        unitColor: Int = Color.argb(214, 255, 255, 255)
    ) {
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = numColor
            textSize = layout.numSize
            textAlign = Paint.Align.CENTER
            typeface = if (layout.useLightWeight) lightTypeface else thinNumberTypeface
            fontFeatureSettings = "tnum"
            letterSpacing = if (layout.mainText.any { it.isLetter() }) -0.01f else -0.035f
        }
        canvas.drawText(layout.mainText, layout.tx, layout.numBaseline, numPaint)

        if (layout.unitRect != null && layout.unitText.isNotBlank()) {
            val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = unitColor
                textSize = layout.unitSize
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                letterSpacing = 0.02f
            }
            canvas.drawText(layout.unitText, layout.tx, layout.unitBaseline, unitPaint)
        }

        if (layout.badgeRect != null && layout.badgeText.isNotBlank()) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = alpha(DISC_CREAM, 210)
                textSize = layout.badgeSize
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            }
            canvas.drawText(layout.badgeText, layout.tx, layout.badgeBaseline, badgePaint)
        }
    }

    fun drawGrain(canvas: Canvas, w: Float, h: Float, alphaValue: Int = 22) {
        if (w <= 0f || h <= 0f) return
        val grainPaint = Paint().apply {
            shader = BitmapShader(grainBitmap(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = alphaValue.coerceIn(0, 255)
        }
        canvas.drawRect(0f, 0f, w, h, grainPaint)
    }

    /** Near-black sky with a faint blue cast (#05070C -> #080D18 -> #070A12) with warm radial glow, faint dust & 4-point stars. */
    fun drawCardSky(
        canvas: Canvas,
        w: Float,
        h: Float,
        pal: Palette = DAWN_PALETTE,
        lowTier: Boolean = DeviceTier.low,
        warmCxFrac: Float = 0.68f,
        warmCyFrac: Float = 0.50f,
        stars: Boolean = true,
        bottomFade: Boolean = false,
        seed: Int = 15
    ) {
        if (w <= 0f || h <= 0f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val skyEnd = blend(pal.skyB, pal.skyA, 0.35f)
        p.shader = LinearGradient(
            0f, h * 0.08f, w, h * 0.72f,
            intArrayOf(pal.skyA, pal.skyB, pal.skyC, skyEnd),
            floatArrayOf(0f, 0.48f, 0.80f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)

        val aspect = w / h
        val warmR = (if (aspect > 1.35f) min(h * 0.85f, w * 0.34f) else min(w, h) * 0.56f).coerceAtLeast(1f)
        val warmRedA = if (aspect > 1.35f) 34 else 40
        p.shader = RadialGradient(
            w * warmCxFrac, h * warmCyFrac, warmR,
            intArrayOf(alpha(pal.red, warmRedA), alpha(pal.blue, 18), 0),
            floatArrayOf(0f, 0.44f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null

        val unit = min(w, h)
        if (stars && unit >= 76f) {
            if (!lowTier) drawDust(canvas, w * 0.62f, h, if (unit >= 150f) 16 else 10, seed)
            if (unit >= 115f) {
                val sx = w * 0.44f
                val sy = h * 0.14f
                val sr = (unit * 0.022f).coerceIn(3.2f, 5.2f)
                drawStarWithHalo(canvas, sx, sy, sr, pal.kem, 0.62f)
            }
        }

        if (bottomFade) {
            p.shader = LinearGradient(
                0f, h * 0.62f, 0f, h,
                intArrayOf(0, alpha(0xFF0D142C.toInt(), 118), alpha(0xFF0D142C.toInt(), 174)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, h * 0.62f, w, h, p)
            p.shader = null
        }
    }

    /** Delicate fluted vertical colour pinstripes behind/left of the eclipse disc (from v4-B2). */
    fun drawFlutedStripes(
        canvas: Canvas,
        x0: Float,
        x1: Float,
        y0: Float,
        y1: Float,
        pal: Palette = DAWN_PALETTE,
        step: Float = 3.2f,
        strokeW: Float = 0.92f,
        opacity: Float = 0.86f
    ) {
        return // v5 orb look: stripes read as cheap next to the soft orb; kept as a no-op for callers.

        val span = x1 - x0
        if (span <= 2f || y1 <= y0 + 4f) return
        val effStep = step.coerceAtLeast(1.8f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val gradA = LinearGradient(
            0f, y0, 0f, y1,
            intArrayOf(
                alpha(pal.blue, 0),
                alpha(pal.blue, 235),
                alpha(pal.red, 255),
                alpha(pal.kem, 220),
                alpha(pal.kem, 0)
            ),
            floatArrayOf(0f, 0.20f, 0.54f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )
        val gradB = LinearGradient(
            0f, y0, 0f, y1,
            intArrayOf(
                alpha(pal.kem, 0),
                alpha(pal.kem, 174),
                alpha(pal.red, 184),
                alpha(pal.blue, 0)
            ),
            floatArrayOf(0f, 0.28f, 0.66f, 1f),
            Shader.TileMode.CLAMP
        )
        var x = x0
        var i = 0
        while (x <= x1) {
            val t = ((x - x0) / span).coerceIn(0f, 1f)
            val env = sin(t * PI).toFloat().coerceIn(0f, 1f).pow(1.45f)
            val lineOp = (env * (if (i % 2 == 0) 1f else 0.64f) * opacity).coerceIn(0f, 1f)
            val topOff = ((i * 7) % 5) * 2.0f
            val botOff = ((i * 11) % 4) * 1.6f
            val top = y0 + topOff
            val bot = (y1 - botOff).coerceAtLeast(top + 4f)
            p.shader = if (i % 3 == 0) gradB else gradA
            p.alpha = (lineOp * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawRect(x, top, x + strokeW, bot, p)
            x += effStep
            i++
        }
        p.shader = null
    }

    /** List-row mini ring: near-black centre, violet light on the rim, a touch of icy light at the bottom. No halo. */
    fun drawQuietDisc(canvas: Canvas, cx: Float, cy: Float, r: Float, pal: Palette = DAWN_PALETTE, lowTier: Boolean = DeviceTier.low) {
        if (r <= 2f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFF030409.toInt() }
        canvas.drawCircle(cx, cy, r, p)
        val violet = blend(pal.blue, 0xFF9C8CFF.toInt(), 0.45f)
        p.shader = RadialGradient(cx, cy, r, intArrayOf(0, 0, alpha(violet, 200)), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, p)
        canvas.save()
        canvas.clipPath(Path().apply { addCircle(cx, cy, r, Path.Direction.CW) })
        val light = blend(pal.kem, Color.WHITE, 0.5f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.2f
        p.shader = SweepGradient(cx, cy, intArrayOf(alpha(light, 0), alpha(light, 190), alpha(light, 0)), floatArrayOf(40f / 360f, 90f / 360f, 140f / 360f))
        canvas.drawArc(RectF(cx - r + 1.2f, cy - r + 1.2f, cx + r - 1.2f, cy + r - 1.2f), 40f, 100f, false, p)
        p.style = Paint.Style.FILL
        canvas.restore()
        p.shader = null
    }

    /**
     * Eclipse horizon for list widgets: a huge black planet whose lower rim glows across the header,
     * replacing the divider line. Only the header sits on the planet; rows stay on plain sky.
     */
    fun drawHorizonArc(canvas: Canvas, w: Float, rimY: Float, pal: Palette = DAWN_PALETTE, lowTier: Boolean = DeviceTier.low) {
        if (w <= 0f || rimY <= 4f) return
        val bigR = w * 1.1f
        val cx = w * 0.70f
        val cy = rimY - bigR
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFF020305.toInt() }
        canvas.drawCircle(cx, cy, bigR, p)
        // Visible rim runs ~74° (right) to ~130° (left): cream peak right, red middle, blue fading left.
        val sweep = SweepGradient(cx, cy, intArrayOf(pal.kem, pal.red, pal.blue, alpha(pal.blue, 0)), floatArrayOf(76f / 360f, 92f / 360f, 112f / 360f, 132f / 360f))
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.BUTT
        p.shader = sweep
        val oval = RectF(cx - bigR, cy - bigR, cx + bigR, cy + bigR)
        if (!lowTier) {
            p.maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
            for ((width, a) in listOf(14f to 60, 6f to 110)) {
                p.strokeWidth = width
                p.alpha = a
                canvas.drawArc(oval, 60f, 80f, false, p)
            }
            p.maskFilter = null
        }
        p.alpha = 255
        p.strokeWidth = 1.6f
        canvas.drawArc(oval, 60f, 80f, false, p)
        p.shader = null
        val a = Math.toRadians(78.0)
        val dx = cx + bigR * cos(a).toFloat(); val dy = cy + bigR * sin(a).toFloat()
        p.style = Paint.Style.FILL
        if (!lowTier) {
            p.shader = RadialGradient(dx, dy, 16f, intArrayOf(alpha(pal.kem, 150), alpha(pal.kem, 0)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(dx, dy, 16f, p)
            p.shader = null
        }
    }

    /**
     * Luminous orb (Bình minh v6): hollow glowing ring with violet/red-orange outer halo,
     * near-black centre, inner violet rim, thin icy bottom light and thin red upper-left crescent.
     */
    fun drawEclipseDisc(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        pal: Palette = DAWN_PALETTE,
        peakDeg: Float = 156f,
        arcSpan: Float = 138f,
        glowScale: Float = 1.15f,
        compactGlow: Boolean = false,
        lowTier: Boolean = DeviceTier.low
    ) {
        if (r <= 2f) return

        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val body = pal.blue
        val warm = pal.red
        val light = blend(pal.kem, Color.WHITE, 0.55f)
        val violet = blend(body, 0xFF9C8CFF.toInt(), 0.45f)

        // 1. Outer halo: violet hugging the rim, then red-orange, fading into the sky.
        val auraR = r * (if (compactGlow) 1.28f else (1.36f + (glowScale - 1f) * 0.6f).coerceIn(1.3f, 1.6f))
        val e = r / auraR
        val hx = cx
        val hy = cy + r * 0.04f
        p.shader = RadialGradient(hx, hy, auraR,
            intArrayOf(alpha(violet, 210), alpha(violet, 210), alpha(blend(violet, warm, 0.55f), 175), alpha(warm, 150), alpha(warm, 55), alpha(warm, 0)),
            floatArrayOf(0f, e * 0.98f, e * 1.06f, e * 1.13f, e * 1.22f + (1f - e * 1.22f) * 0.45f, 1f),
            Shader.TileMode.CLAMP)
        if (!lowTier) p.maskFilter = BlurMaskFilter((r * 0.06f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
        canvas.drawCircle(hx, hy, auraR, p)
        p.maskFilter = null

        // 2. Hollow centre: the orb's glow lives only on the rim, the inside stays near-black.
        p.shader = null
        p.color = 0xFF030409.toInt()
        if (!lowTier) p.maskFilter = BlurMaskFilter((r * 0.03f).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
        canvas.drawCircle(cx, cy, r, p)
        p.maskFilter = null
        canvas.save()
        canvas.clipPath(Path().apply { addCircle(cx, cy, r, Path.Direction.CW) })
        // 3. Violet light bleeding inward from the rim.
        p.shader = RadialGradient(cx, cy, r, intArrayOf(alpha(violet, 0), alpha(violet, 0), alpha(violet, 120), alpha(violet, 215)), floatArrayOf(0f, 0.74f, 0.93f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, p)
        // 4. Thin icy light along the bottom inner edge (the reference is lit from below).
        p.style = Paint.Style.STROKE
        p.strokeWidth = (r * 0.035f).coerceIn(0.8f, 3f)
        p.shader = SweepGradient(cx, cy, intArrayOf(alpha(light, 0), alpha(light, 200), alpha(light, 0)), floatArrayOf(40f / 360f, 90f / 360f, 140f / 360f))
        if (!lowTier) p.maskFilter = BlurMaskFilter((r * 0.025f).coerceAtLeast(0.6f), BlurMaskFilter.Blur.NORMAL)
        val ii = p.strokeWidth
        canvas.drawArc(RectF(cx - r + ii, cy - r + ii, cx + r - ii, cy + r - ii), 40f, 100f, false, p)
        p.maskFilter = null
        p.style = Paint.Style.FILL
        canvas.restore()
        p.shader = null

        // 5. Thin red crescent on the upper-left rim, fading at both ends.
        val sw = (r * 0.05f).coerceIn(1f, 5f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = sw
        p.strokeCap = Paint.Cap.ROUND
        p.shader = SweepGradient(cx, cy, intArrayOf(alpha(warm, 0), alpha(warm, 235), alpha(warm, 235), alpha(warm, 0)),
            floatArrayOf(170f / 360f, 205f / 360f, 250f / 360f, 300f / 360f))
        if (!lowTier) p.maskFilter = BlurMaskFilter((sw * 0.6f).coerceAtLeast(0.6f), BlurMaskFilter.Blur.NORMAL)
        val inset = sw * 0.9f
        canvas.drawArc(RectF(cx - r + inset, cy - r + inset, cx + r - inset, cy + r - inset), 170f, 130f, false, p)
        p.maskFilter = null
        p.shader = null
    }

    /** Smooth 1dp inner rounded border (~10-26% white/cream tinted with event glow). */
    fun drawCardBorder(canvas: Canvas, w: Float, h: Float, rx: Float, pal: Palette = DAWN_PALETTE, strokeWidth: Float = 1f) {
        if (w <= 2f || h <= 2f) return
        val inset = strokeWidth * 0.5f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(alpha(STAR_CREAM, 66), alpha(Color.WHITE, 26), alpha(pal.red, 70)),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val rr = (rx - inset).coerceAtLeast(0f)
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, rr, rr, p)
    }

    /** Draws the delicate "○— LABEL" kicker used on album hero and wide cards. */
    fun drawKicker(canvas: Canvas, left: Float, centerY: Float, label: String, textSize: Float = 9.5f) {
        val circleR = (textSize * 0.23f).coerceIn(1.8f, 3.2f)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(DISC_CREAM, 232)
            strokeWidth = (textSize * 0.10f).coerceIn(0.8f, 1.4f)
        }
        val cx = left + circleR + 1f
        canvas.drawCircle(cx, centerY, circleR, linePaint)
        val lineStart = cx + circleR + textSize * 0.38f
        val lineEnd = lineStart + textSize * 1.55f
        linePaint.color = alpha(DISC_CREAM, 155)
        canvas.drawLine(lineStart, centerY, lineEnd, centerY, linePaint)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(204, 255, 255, 255)
            this.textSize = textSize
            typeface = semiboldTypeface
            letterSpacing = 0.14f
        }
        val fm = tp.fontMetrics
        canvas.drawText(label, lineEnd + textSize * 0.65f, centerY - (fm.ascent + fm.descent) / 2f, tp)
    }

    /** Draws a glowing 4-point cream star with soft radial halo. */
    fun drawStarWithHalo(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int = DISC_CREAM, haloAlpha: Float = 0.62f) {
        val haloR = (r * 2.2f).coerceAtLeast(1f)
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, haloR,
                intArrayOf(alpha(color, (255 * haloAlpha).roundToInt()), alpha(color, (72 * haloAlpha).roundToInt()), 0),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, haloR, halo)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = color }
        drawFourPointStar(canvas, cx, cy, r, p)
    }

    internal fun drawDust(canvas: Canvas, w: Float, h: Float, count: Int, seed: Int) {
        val rng = Random(seed * 9301 + 17)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val scale = (min(w, h) / 160f).coerceIn(0.65f, 1.45f)
        for (i in 0 until count) {
            val sx = rng.nextFloat() * w
            val sy = rng.nextFloat() * h
            val r = (0.45f + rng.nextFloat() * 0.55f) * scale
            val a = (44 + rng.nextInt(76)).coerceIn(0, 255)
            p.color = alpha(STAR_CREAM, a)
            canvas.drawCircle(sx, sy, r, p)
        }
    }

    /**
     * Shared artwork renderer for every single-event Dawn "Đĩa lệch" card:
     * single-event widgets (2×2, 4×2, 2×4…), home album hero & 2-col grid cards,
     * and the event detail preview card. Expects [canvas] in DP coordinates (0..w, 0..h).
     */
    fun drawDiscCardArtwork(
        canvas: Canvas,
        w: Float,
        h: Float,
        pal: Palette,
        discCx: Float,
        discCy: Float,
        discR: Float,
        peakDeg: Float,
        glowScale: Float = 1.15f,
        photo: Bitmap? = null,
        photoAsBackground: Boolean = false,
        stars: Boolean = (w / h) > 1.35f,
        bottomFade: Boolean = false,
        postmarkCenter: PointF? = null,
        postmarkR: Float = 0f,
        postmarkDate: String = "",
        postmarkWavesRight: Boolean = false,
        stripeX0: Float? = null,
        stripeX1: Float? = null,
        stripeY0: Float = h * 0.025f,
        stripeY1: Float = h * 0.975f,
        seed: Int = 17,
        lowTier: Boolean = DeviceTier.low,
        drawDisc: Boolean = true
    ) {
        if (w <= 0f || h <= 0f) return
        val aspect = w / h
        val hasPhotoBg = photo != null && photoAsBackground
        if (hasPhotoBg && photo != null) {
            val ratio = max(w / photo.width, h / photo.height)
            val pw = photo.width * ratio
            val ph = photo.height * ratio
            canvas.drawBitmap(photo, null, RectF((w - pw) / 2f, (h - ph) / 2f, (w + pw) / 2f, (h + ph) / 2f), null)
            canvas.drawRect(0f, 0f, w, h, Paint().apply { color = Color.argb(148, 8, 12, 24) })
        } else {
            drawCardSky(
                canvas, w, h, pal, lowTier = lowTier,
                warmCxFrac = (discCx / w).coerceIn(0.15f, 0.85f),
                warmCyFrac = (discCy / h).coerceIn(0.15f, 0.85f),
                stars = stars, bottomFade = false, seed = seed
            )
            val defaultSx0 = if (aspect > 1.35f) (discCx - discR * 1.34f).coerceAtLeast(w * 0.48f)
                else (discCx - discR * 1.38f).coerceAtLeast(w * 0.30f)
            val sx0 = stripeX0 ?: defaultSx0
            val defaultSx1 = if (aspect > 1.35f) (discCx - discR * 0.28f).coerceAtLeast(sx0 + 18f)
                else (discCx + discR * 0.65f).coerceAtMost(w * 0.96f)
            val sx1 = stripeX1 ?: defaultSx1
            drawFlutedStripes(
                canvas, sx0, sx1, stripeY0, stripeY1, pal,
                step = (min(w, h) * 0.020f).coerceIn(2.8f, 3.6f),
                strokeW = if (aspect > 1.35f) 0.95f else 0.9f,
                opacity = if (aspect > 1.35f) 0.88f else 0.84f
            )
        }

        if (postmarkCenter != null && postmarkR > 6f) {
            drawPostmark(
                canvas, postmarkCenter.x, postmarkCenter.y, postmarkR, postmarkDate,
                inkColor = STAR_CREAM, alphaScale = 0.25f,
                waves = postmarkWavesRight,
                rotationDeg = if (postmarkWavesRight) -12f else -14f,
                wavesRight = postmarkWavesRight
            )
        }

        if (!lowTier && !hasPhotoBg) drawGrain(canvas, w, h, 10)

        if (drawDisc) {
            drawEclipseDisc(
                canvas, discCx, discCy, discR, pal,
                peakDeg = peakDeg, arcSpan = 138f, glowScale = glowScale,
                compactGlow = discR < 24f, lowTier = lowTier
            )
        }

        if (bottomFade && !hasPhotoBg) {
            val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, h * 0.64f, 0f, h,
                    intArrayOf(0, alpha(0xFF0D142C.toInt(), 118), alpha(0xFF0D142C.toInt(), 174)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, h * 0.64f, w, h, fadePaint)
        }
    }

    /** Pure width calculation for a Dawn rising-sky progress strip that never overlaps the right-side counter. */
    fun risingBarWidth(rowWidth: Float, progress: Float, reserve: Float): Float =
        (rowWidth - reserve).coerceAtLeast(0f) * progress.coerceIn(0f, 1f)

    /**
     * Rising-sky artwork ("Bình minh Sáng dần"): dark night sky at top, orange -> rose -> blue light
     * rising from the bottom proportional to [progress] (0..1), topped by a glowing cream horizon hairline.
     */
    fun drawRisingSky(
        canvas: Canvas,
        w: Float,
        h: Float,
        progress: Float,
        lowTier: Boolean = DeviceTier.low
    ) {
        if (w <= 0f || h <= 0f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        p.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(BG, 0xFF07080E.toInt(), SKY_D),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)

        val frac = progress.coerceIn(0f, 1f)
        val fillH = h * frac
        val horizonY = (h - fillH).coerceIn(2f, (h - 2f).coerceAtLeast(2f))
        if (fillH > 1f) {
            p.shader = LinearGradient(
                0f, h, 0f, horizonY,
                intArrayOf(0xFFFF6A3D.toInt(), 0xFFD9556B.toInt(), BLUE, alpha(BLUE, 0)),
                floatArrayOf(0f, 0.18f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, horizonY, w, h, p)
        }
        val glowHalf = (h * 0.045f).coerceIn(4f, 12f)
        p.shader = LinearGradient(
            0f, horizonY - glowHalf, 0f, horizonY + glowHalf,
            intArrayOf(alpha(CREAM, 0), alpha(CREAM, 96), alpha(CREAM, 0)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, (horizonY - glowHalf).coerceAtLeast(0f), w, (horizonY + glowHalf).coerceAtMost(h), p)
        p.shader = null
        p.color = alpha(CREAM, 185)
        val lineH = (min(w, h) * 0.005f).coerceIn(1f, 1.8f)
        canvas.drawRect(0f, horizonY - lineH * 0.5f, w, horizonY + lineH * 0.5f, p)
        if (!lowTier) drawGrain(canvas, w, h, 8)
    }

    /** Horizontal fading progress glow behind a Dawn upcoming list row (never enters the [reserve] counter zone). */
    fun drawRisingRowGlow(
        canvas: Canvas,
        w: Float,
        h: Float,
        progress: Float,
        color: Int,
        reserve: Float,
        top: Float = 0f,
        bottom: Float = h
    ) {
        val barW = risingBarWidth(w, progress, reserve)
        if (barW <= 1f || bottom <= top) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 0f, barW, 0f,
                intArrayOf(alpha(color, 14), alpha(color, 72), alpha(color, 44), alpha(color, 0)),
                floatArrayOf(0f, 0.72f, 0.90f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, top, barW, bottom, p)
    }

    /**
     * Window background for AppTheme.DAWN: clean near-black night sky with subtle blue cast
     * and very light grain (no corner eclipse arc overlapping top-right buttons).
     */
    fun drawBackground(
        canvas: Canvas,
        w: Float,
        h: Float,
        lowTier: Boolean = DeviceTier.low,
        widget: Boolean = false,
        quiet: Boolean = false
    ) {
        if (w <= 0f || h <= 0f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 0f, w * 0.35f, h,
                intArrayOf(SKY_A, SKY_B, SKY_C),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, paint)
        drawGrain(canvas, w, h, if (lowTier || quiet || widget) 10 else 12)
    }

    /** Shared disc placement for Night eclipse and Day sun inside stamp artwork. */
    data class StampDiscGeometry(val cx: Float, val cy: Float, val r: Float, val peakDeg: Float)

    fun stampDiscGeometry(w: Float, h: Float, mini: Boolean = false): StampDiscGeometry {
        val unit = min(w, h)
        val isMini = mini || unit < 56f
        val aspect = if (h > 0f) w / h else 1f
        return when {
            aspect > 1.35f -> StampDiscGeometry(w - h * 0.50f, h * 0.50f, min(h * 0.36f, w * 0.21f), 156f)
            aspect < 0.78f -> StampDiscGeometry(w * 0.50f, h * 0.40f, min(w * 0.36f, h * 0.23f), 148f)
            else -> StampDiscGeometry(w * 0.50f, if (isMini) h * 0.50f else h * 0.42f, unit * 0.30f, 148f)
        }
    }

    /** Day stamp sun disc (Q-123): cream #FFFAF0 core, crisp orange rims (#FFC98A, #FF9A5CCC), soft rose-peach halo. */
    fun drawDaySunDisc(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        if (r <= 2f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        val peachR = r + max(26f, r * 0.95f)
        p.shader = RadialGradient(
            cx, cy, peachR,
            intArrayOf(0x33FFB47E, 0x33FFB47E, 0x00FFB47E),
            floatArrayOf(0f, (r / peachR).coerceIn(0f, 0.95f), 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, peachR, p)

        val roseR = r + max(18f, r * 0.58f)
        p.shader = RadialGradient(
            cx, cy, roseR,
            intArrayOf(0x45F07899, 0x40F07899, 0x00F07899),
            floatArrayOf(0f, ((r + 5f) / roseR).coerceIn(0f, 0.95f), 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, roseR, p)

        val softOrangeR = r + 8f
        p.shader = RadialGradient(
            cx, cy, softOrangeR,
            intArrayOf(0x44FF9A5C, 0x44FF9A5C, 0x00FF9A5C),
            floatArrayOf(0f, ((r + 3.5f) / softOrangeR).coerceIn(0f, 0.95f), 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, softOrangeR, p)

        p.shader = null
        p.color = 0xCCFF9A5C.toInt()
        canvas.drawCircle(cx, cy, r + 3.5f, p)

        p.color = 0xFFFFC98A.toInt()
        canvas.drawCircle(cx, cy, r + 1.5f, p)

        p.color = 0xFFFFFAF0.toInt()
        canvas.drawCircle(cx, cy, r, p)
    }

    /**
     * Unified Dawn ("Đĩa lệch") background artwork shared across GradientStyle.STAMP,
     * Bình minh swatches, editor wallpaper export, and previews: deep night sky gradient,
     * vertical fluted stripes, and a right-offset black eclipse planet with glowing corona rim.
     */
    fun drawStamp(
        canvas: Canvas,
        w: Float,
        h: Float,
        lowTier: Boolean = DeviceTier.low,
        readabilityScrim: Boolean = false,
        startColor: Int? = null,
        endColor: Int? = null,
        midColor: Int? = null,
        dawnDefault: Boolean = (startColor == null && endColor == null && midColor == null),
        mini: Boolean = false
    ) {
        if (w <= 0f || h <= 0f) return
        val pal = palette(startColor, endColor, midColor, dawnDefault)
        val unit = min(w, h)
        val isMini = mini || unit < 56f
        val aspect = w / h

        val disc = stampDiscGeometry(w, h, mini)
        val discCx = disc.cx
        val discCy = disc.cy
        val discR = disc.r
        val peakDeg = disc.peakDeg

        drawCardSky(
            canvas, w, h, pal,
            lowTier = lowTier || isMini,
            warmCxFrac = (discCx / w).coerceIn(0.15f, 0.85f),
            warmCyFrac = (discCy / h).coerceIn(0.15f, 0.85f),
            stars = !isMini, bottomFade = readabilityScrim && aspect <= 1.35f, seed = 17
        )

        if (!isMini) {
            val stripeX0 = if (aspect > 1.35f) (discCx - discR * 1.34f).coerceAtLeast(w * 0.48f)
                else (discCx - discR * 1.38f).coerceAtLeast(w * 0.30f)
            val stripeX1 = (discCx - discR * 0.15f).coerceAtMost(w * 0.96f)
            drawFlutedStripes(
                canvas, stripeX0, stripeX1, h * 0.03f, h * 0.97f, pal,
                step = (unit * 0.020f).coerceIn(2.6f, 6.5f),
                strokeW = (unit * 0.006f).coerceIn(0.8f, 2.2f),
                opacity = 0.86f
            )
        }

        if (!lowTier && !isMini) {
            drawGrain(canvas, w, h, 10)
        }

        drawEclipseDisc(
            canvas, discCx, discCy, discR, pal,
            peakDeg = peakDeg, arcSpan = 138f,
            glowScale = if (isMini) 1.0f else 1.15f,
            compactGlow = isMini,
            lowTier = lowTier
        )
    }

    /**
     * Draws a circular postal cancellation stamp with upright top & bottom text arcs,
     * centered date between hairlines, and optional wavy lines to the left or right.
     */
    fun drawPostmark(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        outerR: Float,
        dateText: String,
        inkColor: Int = STAR_CREAM,
        alphaScale: Float = 0.85f,
        waves: Boolean = true,
        rotationDeg: Float = -13f,
        wavesRight: Boolean = false
    ) {
        if (outerR <= 6f) return
        val innerR = outerR * 0.60f
        val ringAlpha = (225 * alphaScale).toInt().coerceIn(0, 255)
        val textAlpha = (240 * alphaScale).toInt().coerceIn(0, 255)
        val waveAlpha = (190 * alphaScale).toInt().coerceIn(0, 255)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(inkColor, ringAlpha)
            strokeWidth = (outerR * 0.032f).coerceIn(0.75f, 2.2f)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = alpha(inkColor, textAlpha)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            letterSpacing = 0.12f
        }
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = alpha(inkColor, textAlpha)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
        }

        canvas.save()
        canvas.rotate(rotationDeg, cx, cy)

        if (waves) {
            val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = (outerR * 0.028f).coerceIn(0.7f, 1.8f)
                color = alpha(inkColor, waveAlpha)
            }
            val dir = if (wavesRight) 1f else -1f
            val amp = outerR * 0.085f
            val hSeg = outerR * 0.24f
            val wp = Path()
            for (k in floatArrayOf(-0.36f, -0.12f, 0.12f, 0.36f)) {
                val wy = cy + k * outerR
                val sx = cx + dir * (outerR * 1.08f)
                wp.reset()
                wp.moveTo(sx, wy)
                for (step in 0 until 4) {
                    val x0 = sx + dir * hSeg * step
                    val xMid = sx + dir * hSeg * (step + 0.5f)
                    val x1 = sx + dir * hSeg * (step + 1)
                    val sign = if (step % 2 == 0) -1f else 1f
                    wp.quadTo(xMid, wy + sign * amp, x1, wy)
                }
                canvas.drawPath(wp, wavePaint)
            }
        }

        canvas.drawCircle(cx, cy, outerR, ringPaint)
        ringPaint.strokeWidth *= 0.80f
        canvas.drawCircle(cx, cy, innerR, ringPaint)

        // Two upright arcs: top arc clockwise, bottom arc counter-clockwise so text stays upright.
        val textR = (outerR + innerR) / 2f
        textPaint.textSize = (outerR - innerR) * 0.56f
        val fm = textPaint.fontMetrics
        val vOffTop = -(fm.ascent + fm.descent) / 2f
        val topArc = Path().apply {
            addArc(RectF(cx - textR, cy - textR, cx + textR, cy + textR), 195f, 150f)
        }
        canvas.drawTextOnPath("DAYBOUND", topArc, 0f, vOffTop, textPaint)

        val bottomArc = Path().apply {
            addArc(RectF(cx - textR, cy - textR, cx + textR, cy + textR), 165f, -150f)
        }
        canvas.drawTextOnPath(tr("GỬI TỚI NGÀY ẤY"), bottomArc, 0f, vOffTop, textPaint)

        // Center date framed by two hairlines.
        datePaint.textSize = innerR * 0.34f
        val dfm = datePaint.fontMetrics
        canvas.drawText(dateText, cx, cy - (dfm.ascent + dfm.descent) / 2f, datePaint)
        val lineHalf = innerR * 0.72f
        val lineGap = innerR * 0.34f
        canvas.drawLine(cx - lineHalf, cy - lineGap, cx + lineHalf, cy - lineGap, ringPaint)
        canvas.drawLine(cx - lineHalf, cy + lineGap, cx + lineHalf, cy + lineGap, ringPaint)

        canvas.restore()
    }

    /** Draws the delicate gradient constellation curve & glowing 4-point stars around detail/share cards. */
    fun drawConstellation(canvas: Canvas, w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        val d = min(w, h) / 360f
        fun sx(f: Float) = w * f
        fun sy(f: Float) = h * f

        val curve = Path().apply {
            moveTo(sx(0.08f), sy(0.91f))
            cubicTo(sx(0.16f), sy(0.83f), sx(0.21f), sy(0.76f), sx(0.20f), sy(0.66f))
            cubicTo(sx(0.19f), sy(0.56f), sx(0.12f), sy(0.49f), sx(0.15f), sy(0.39f))
            cubicTo(sx(0.19f), sy(0.28f), sx(0.32f), sy(0.24f), sx(0.50f), sy(0.24f))
            cubicTo(sx(0.70f), sy(0.23f), sx(0.83f), sy(0.19f), sx(0.85f), sy(0.30f))
            cubicTo(sx(0.87f), sy(0.41f), sx(0.77f), sy(0.51f), sx(0.81f), sy(0.62f))
            cubicTo(sx(0.85f), sy(0.73f), sx(0.91f), sy(0.83f), sx(0.82f), sy(0.92f))
        }

        val grad = LinearGradient(
            sx(0.08f), sy(0.88f), sx(0.90f), sy(0.18f),
            intArrayOf(alpha(DISC_BLUE, 20), alpha(DISC_BLUE, 185), alpha(DISC_RED, 205), alpha(DISC_CREAM, 235)),
            floatArrayOf(0f, 0.24f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = (4.2f * d).coerceAtLeast(2.5f)
            shader = grad
            alpha = 34
        }
        canvas.drawPath(curve, glowPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = (1.15f * d).coerceAtLeast(1f)
            shader = grad
        }
        canvas.drawPath(curve, linePaint)

        val starPts = listOf(
            Triple(0.15f, 0.39f, 5.5f),
            Triple(0.20f, 0.66f, 4.4f),
            Triple(0.85f, 0.30f, 5.5f),
            Triple(0.81f, 0.62f, 4.2f)
        )
        for ((fx, fy, size) in starPts) {
            drawStarWithHalo(canvas, sx(fx), sy(fy), (size * d).coerceAtLeast(3.5f), STAR_CREAM, 0.56f)
        }

        val dustPts = listOf(0.12f to 0.53f, 0.16f to 0.82f, 0.89f to 0.48f, 0.87f to 0.82f)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = alpha(STAR_CREAM, 135) }
        for ((fx, fy) in dustPts) canvas.drawCircle(sx(fx), sy(fy), (1.0f * d).coerceAtLeast(0.8f), dotPaint)
    }

    /** Renders the exclusive full-frame Dawn artwork (e.g. 1080×1920). */
    fun render(w: Int, h: Int): Bitmap {
        val bw = w.coerceAtLeast(1)
        val bh = h.coerceAtLeast(1)
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        drawStamp(Canvas(out), bw.toFloat(), bh.toFloat(), lowTier = DeviceTier.low, readabilityScrim = false)
        return out
    }

    /** Rounded or oval Dawn artwork drawable for swatches and editor gradient bars. */
    fun stampDrawable(radius: Float = 0f, oval: Boolean = false): Drawable = object : Drawable() {
        private val clip = Path()
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            clip.reset()
            if (oval) clip.addOval(0f, 0f, w, h, Path.Direction.CW)
            else clip.addRoundRect(0f, 0f, w, h, radius, radius, Path.Direction.CW)
            canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            canvas.clipPath(clip)
            drawStamp(canvas, w, h, lowTier = true, readabilityScrim = false)
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Window background drawable for AppTheme.DAWN. */
    fun windowDrawable(quiet: Boolean = false): Drawable = object : Drawable() {
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            drawBackground(canvas, w, h, lowTier = DeviceTier.low, widget = false, quiet = quiet)
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.OPAQUE
    }

    /** Draws a sharp 4-point star (✦) centered at (cx, cy). */
    fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint, path: Path = Path()) {
        val inner = r * 0.22f
        path.apply {
            rewind()
            moveTo(cx, cy - r)
            quadTo(cx + inner * 0.45f, cy - inner * 0.45f, cx + r, cy)
            quadTo(cx + inner * 0.45f, cy + inner * 0.45f, cx, cy + r)
            quadTo(cx - inner * 0.45f, cy + inner * 0.45f, cx - r, cy)
            quadTo(cx - inner * 0.45f, cy - inner * 0.45f, cx, cy - r)
            close()
        }
        canvas.drawPath(path, paint)
    }

    /**
     * Postage-stamp outline: a single closed contour along [0..w, 0..h] with one uniform row
     * of semicircular notches carved inward along all four outer edges (solid interior, no inner holes).
     */
    fun stampPerforatedPath(w: Float, h: Float, notchR: Float, pitch: Float): Path {
        val p = Path()
        if (w <= 0f || h <= 0f) return p
        val r = notchR.coerceAtLeast(0.5f)
        val step = pitch.coerceAtLeast(r * 2.4f)
        val maxCols = (w / (r * 2.2f)).toInt()
        val maxRows = (h / (r * 2.2f)).toInt()
        if (maxCols < 1 || maxRows < 1) {
            p.addRect(0f, 0f, w, h, Path.Direction.CW)
            return p
        }
        val cols = (w / step).roundToInt().coerceIn(1, maxCols)
        val rows = (h / step).roundToInt().coerceIn(1, maxRows)
        val stepX = w / cols
        val stepY = h / rows
        val oval = RectF()

        p.moveTo(0f, 0f)
        for (i in 0 until cols) {
            val cx = (i + 0.5f) * stepX
            p.lineTo(cx - r, 0f)
            oval.set(cx - r, -r, cx + r, r)
            p.arcTo(oval, 180f, -180f, false)
        }
        p.lineTo(w, 0f)
        for (j in 0 until rows) {
            val cy = (j + 0.5f) * stepY
            p.lineTo(w, cy - r)
            oval.set(w - r, cy - r, w + r, cy + r)
            p.arcTo(oval, 270f, -180f, false)
        }
        p.lineTo(w, h)
        for (i in (cols - 1) downTo 0) {
            val cx = (i + 0.5f) * stepX
            p.lineTo(cx + r, h)
            oval.set(cx - r, h - r, cx + r, h + r)
            p.arcTo(oval, 0f, -180f, false)
        }
        p.lineTo(0f, h)
        for (j in (rows - 1) downTo 0) {
            val cy = (j + 0.5f) * stepY
            p.lineTo(0f, cy + r)
            oval.set(-r, cy - r, r, cy + r)
            p.arcTo(oval, 90f, -180f, false)
        }
        p.close()
        return p
    }

    /** Small 4-point orange star view used beside section headers in DAWN theme. */
    class StarGlyphView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFFFF865A.toInt()
        }
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            val r = min(width, height) / 2f
            if (r <= 0f) return
            drawFourPointStar(canvas, width / 2f, height / 2f, r, paint)
        }
    }

    /** Small rain drop used beside section headers in the "Mưa" theme (Q-95). */
    fun drawDrop(canvas: Canvas, left: Float, top: Float, width: Float, height: Float, paint: Paint) {
        val x = width / 16f
        val y = height / 22f
        val path = Path()
        path.moveTo(8f * x, .8f * y)
        path.cubicTo(6.6f * x, 3.4f * y, 1.8f * x, 9.6f * y, 1.8f * x, 14.2f * y)
        path.cubicTo(1.8f * x, 22.4f * y, 14.2f * x, 22.4f * y, 14.2f * x, 14.2f * y)
        path.cubicTo(14.2f * x, 9.6f * y, 9.4f * x, 3.4f * y, 8f * x, .8f * y)
        path.close()
        path.offset(left, top)
        canvas.drawPath(path, paint)
    }
    class DropGlyphView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFBCD4FF.toInt() }
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            drawDrop(canvas, 0f, 0f, width.toFloat(), height.toFloat(), paint)
        }
    }

    /** Small warm cloud silhouette used beside section headers in Day (LIGHT) theme (Q-49). */
    class CloudGlyphView(context: Context, private val tint: Int = 0xFFC9692F.toInt()) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = tint
        }
        private val path = Path()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            paint.color = tint
            val sx = w / 24f
            val sy = h / 16f
            path.reset()
            path.addCircle(6.2f * sx, 10.6f * sy, 5.2f * min(sx, sy), Path.Direction.CW)
            path.addCircle(12.2f * sx, 8.2f * sy, 6.2f * min(sx, sy), Path.Direction.CW)
            path.addCircle(18.2f * sx, 11.2f * sy, 4.6f * min(sx, sy), Path.Direction.CW)
            path.addRect(6.2f * sx, 10.6f * sy, 18.2f * sx, 15.8f * sy, Path.Direction.CW)
            canvas.drawPath(path, paint)
        }
    }

    /** Circular postmark cancellation stamp shown on the empty list screen. */
    class PostmarkView(context: Context, private val inkColor: Int = STAR_CREAM) : View(context) {
        init {
            tag = "dawn_postmark"
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val outerR = min(w * 0.29f, h * 0.42f)
            val cx = w * 0.58f
            val cy = h * 0.50f
            drawPostmark(canvas, cx, cy, outerR, Countdown.formatDate(LocalDate.now()), inkColor, 0.85f, waves = true, rotationDeg = -10f)
        }
    }
}

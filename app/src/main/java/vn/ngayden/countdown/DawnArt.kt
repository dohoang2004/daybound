package vn.ngayden.countdown

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import java.time.Clock
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Shared procedural renderer and visual motifs for the Dawn ("Bình minh") theme. */
object DawnArt {
    const val BG = 0xFF050507.toInt()
    const val BLUE = 0xFF2F6BFF.toInt()
    const val ORANGE = 0xFFFF4A2A.toInt()
    const val CREAM = 0xFFFFE9D6.toInt()
    const val STAR_CREAM = 0xFFFFF4EA.toInt()
    const val PAPER_CREAM = 0xFFF5F4F1.toInt()
    const val MUTED = 0xFF9A9AA2.toInt()
    const val ACCENT_SOLID = 0xFFFF6A3D.toInt()
    // Blue -> orange -> warm peach (never purple).
    val ACCENT_GRADIENT = intArrayOf(BLUE, ORANGE, 0xFFFFB38A.toInt())
    val CARD_BG = Color.argb(235, 0x12, 0x12, 0x16)
    val CARD_ELEVATED = Color.argb(238, 0x14, 0x14, 0x1A)
    val CARD_STROKE = Color.argb(22, 255, 255, 255)
    val SURFACE = Color.rgb(0x09, 0x09, 0x0D)
    val CONTROL = Color.argb(228, 0x16, 0x16, 0x1C)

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

    private const val GRAIN_SIZE = 128
    private var cachedGrain: Bitmap? = null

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

    private fun alpha(color: Int, a: Int) =
        Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun blend(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) * (1f - f) + Color.red(b) * f).roundToInt().coerceIn(0, 255),
            (Color.green(a) * (1f - f) + Color.green(b) * f).roundToInt().coerceIn(0, 255),
            (Color.blue(a) * (1f - f) + Color.blue(b) * f).roundToInt().coerceIn(0, 255)
        )
    }

    /** Keeps event hues vivid while lifting near-black palettes (Đêm, Than chì) so the eclipse still glows. */
    private fun refineStampTone(color: Int, fallback: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        if (hsv[2] < 0.24f) {
            return blend(fallback, 0xFF9EB4D4.toInt(), 0.55f)
        }
        hsv[1] = hsv[1].coerceIn(0.30f, 0.96f)
        hsv[2] = hsv[2].coerceIn(0.56f, 0.98f)
        return Color.HSVToColor(hsv)
    }

    /** Normalized stamp counter copy shared by home album (hero & grid) and detail stamp across all states. */
    data class StampCounter(
        val main: String,
        val unit: String,
        val pastBadge: String,
        val todayNote: String,
        val isToday: Boolean
    )

    fun stampCounter(event: Event, clock: Clock = Clock.systemDefaultZone()): StampCounter {
        val c = Countdown.eventClock(event, clock)
        val occ = Countdown.occurrence(event, c)
        val parts = Countdown.components(event, c, seconds = false)
        if (occ.past && event.after == AfterPolicy.ZERO) {
            return StampCounter("0", Lang.unit(CountUnit.DAYS, 0), "", "", false)
        }
        if (parts.isEmpty()) {
            // Event is TODAY (date-only): place "Hôm nay"/"Today" in the counter slot and the message on its own line.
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
            val formatted = parts.take(3).mapIndexed { index, part ->
                if (index > 0) part.text.padStart(2, '0') else part.text
            }.joinToString(":")
            return StampCounter(formatted, "", pastBadge, "", false)
        }
        val primary = parts.first()
        return StampCounter(primary.text, primary.label, pastBadge, "", false)
    }

    /** True when the upper-right stamp glow is bright enough that white counter text benefits from a soft dark shadow. */
    fun needsCounterShadow(startColor: Int?, endColor: Int?, midColor: Int?, dawnDefault: Boolean): Boolean {
        if (dawnDefault || (startColor == null && endColor == null && midColor == null)) return true
        val s = refineStampTone(startColor ?: endColor ?: BLUE, BLUE)
        val e = refineStampTone(endColor ?: startColor ?: ORANGE, ORANGE)
        val m = midColor?.let { refineStampTone(it, e) } ?: e
        return maxOf(Color.luminance(s), Color.luminance(e), Color.luminance(m)) > 0.20f
    }

    fun drawGrain(canvas: Canvas, w: Float, h: Float, alphaValue: Int = 22) {
        if (w <= 0f || h <= 0f) return
        val grainPaint = Paint().apply {
            shader = BitmapShader(grainBitmap(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = alphaValue.coerceIn(0, 255)
        }
        canvas.drawRect(0f, 0f, w, h, grainPaint)
    }

    /**
     * Pure-black sky with a SMALL eclipse tucked into the upper-right corner and a tight,
     * razor-sharp crescent rim (no oversized blurred colour wash), plus subtle grain & stars.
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
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.FILL
        paint.color = BG
        canvas.drawRect(0f, 0f, w, h, paint)

        val unit = min(w, h)
        // Small planet tucked neatly past the upper-right corner so its thin rim stays clear of UI text.
        val planetR = if (widget) (unit * 0.22f).coerceIn(20f, 58f) else (unit * 0.155f).coerceIn(44f, 145f)
        val cx = w + planetR * 0.20f
        val cy = planetR * 0.14f
        val intensity = if (quiet) 0.30f else if (widget) 0.52f else 1f

        // 1. Tight outer cobalt-blue halo closely hugging the lower-left limb (no big wash).
        val blueR = planetR * 1.24f
        paint.shader = RadialGradient(
            cx - planetR * 0.04f, cy + planetR * 0.05f, blueR.coerceAtLeast(1f),
            intArrayOf(0, alpha(BLUE, (145 * intensity).toInt()), alpha(BLUE, (46 * intensity).toInt()), 0),
            floatArrayOf(0.76f, 0.84f, 0.92f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx - planetR * 0.04f, cy + planetR * 0.05f, blueR, paint)

        // 2. Tight coral-orange + crisp cream inner crescent seamlessly hugging the planet limb.
        val orangeR = planetR * 1.12f
        paint.shader = RadialGradient(
            cx - planetR * 0.025f, cy + planetR * 0.032f, orangeR.coerceAtLeast(1f),
            intArrayOf(
                0xFF040406.toInt(),
                alpha(0xFFFFF4DF.toInt(), (242 * intensity).toInt()),
                alpha(ORANGE, (212 * intensity).toInt()),
                alpha(ORANGE, (68 * intensity).toInt()),
                0
            ),
            floatArrayOf(0.84f, 0.885f, 0.92f, 0.96f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx - planetR * 0.025f, cy + planetR * 0.032f, orangeR, paint)
        paint.shader = null

        // 3. Solid dark eclipse sphere cutting the inner edge razor-clean.
        paint.color = 0xFF040406.toInt()
        canvas.drawCircle(cx, cy, planetR * 0.99f, paint)

        if (!lowTier) {
            drawStars(canvas, w, h, if (widget) 8 else if (quiet) 10 else 16, includeFourPoint = !widget && !quiet)
            drawGrain(canvas, w, h, if (widget) 16 else 22)
        }
    }

    private fun drawStars(canvas: Canvas, w: Float, h: Float, count: Int, includeFourPoint: Boolean) {
        val rng = Random(0x57A42026)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val unit = min(w, h)
        for (i in 0 until count) {
            val sx = rng.nextFloat() * w
            val sy = rng.nextFloat() * h
            val r = (0.45f + rng.nextFloat() * 0.55f) * (unit / 380f).coerceIn(0.6f, 1.8f)
            val a = 50 + rng.nextInt(95)
            p.color = alpha(STAR_CREAM, a)
            canvas.drawCircle(sx, sy, r, p)
        }
        if (includeFourPoint) {
            val starSize = (unit * 0.015f).coerceIn(3.5f, 12f)
            val sx = w * 0.69f
            val sy = min(h * 0.11f, unit * 0.24f)
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    sx, sy, (starSize * 2.2f).coerceAtLeast(1f),
                    intArrayOf(alpha(STAR_CREAM, 115), alpha(STAR_CREAM, 28), 0),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(sx, sy, starSize * 2.2f, halo)
            p.color = alpha(STAR_CREAM, 225)
            drawFourPointStar(canvas, sx, sy, starSize, p)
        }
    }

    /**
     * Unified interior stamp renderer shared across the home album (hero & grid), detail screen,
     * and widgets: black eclipse planet (~0.55× width, offset upper-left over title/date),
     * razor-sharp crescent rim along the right-bottom limb, vivid event-coloured aurora glow,
     * coloured vertical reed pinstripes (event end colour; #FF4A2A for Dawn), and a luminous
     * bottom 30% warm cream horizon lightly tinted with the event's start colour.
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
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val unit = min(w, h)
        val isMini = mini || unit < 56f

        val isDawn = dawnDefault || (startColor == null && endColor == null && midColor == null)
        val outerGlow: Int
        val outerBright: Int
        val rimWarm: Int
        val rimCore: Int
        val horizonMid: Int
        val horizonBot: Int
        val stripeHue: Int

        if (isDawn) {
            // Iconic Dawn poster palette: cobalt blue #2F6BFF / red-orange #FF4A2A / luminous warm cream.
            outerGlow = BLUE
            outerBright = 0xFF3C96FF.toInt()
            rimWarm = ORANGE
            rimCore = 0xFFFFF4DF.toInt()
            horizonMid = 0xFFF2D4CA.toInt()
            horizonBot = 0xFFF7ECE3.toInt()
            stripeHue = ORANGE
        } else {
            val s = refineStampTone(startColor ?: endColor ?: BLUE, BLUE)
            val e = refineStampTone(endColor ?: startColor ?: ORANGE, ORANGE)
            val m = midColor?.let { refineStampTone(it, e) }
            outerGlow = s
            outerBright = blend(s, Color.WHITE, 0.20f)
            rimWarm = m ?: e
            rimCore = blend(0xFFFFF6E8.toInt(), rimWarm, 0.12f)
            // Bottom 30% cream horizon lightly tinted with the event's start colour.
            horizonMid = blend(0xFFF2E2D8.toInt(), s, 0.22f)
            horizonBot = blend(0xFFF8F1EA.toInt(), s, 0.11f)
            // Vertical pinstripes carry the event's end colour.
            stripeHue = e
        }

        // Unified planet placement: ~0.55× width, offset upper-left so title & date rest on pure black
        // while the right flank and bottom 30% stay open for glow, stripes, and cream horizon.
        val aspect = w / h
        val wide = aspect > 1.28f
        val tall = aspect < 0.78f
        val planetCx: Float
        val planetCy: Float
        val planetR: Float
        when {
            wide -> {
                planetR = min(w * 0.55f, h * 0.66f)
                planetCx = w * 0.20f
                planetCy = h * 0.14f
            }
            tall -> {
                planetR = w * 0.58f
                planetCx = w * 0.08f
                planetCy = h * 0.18f
            }
            else -> {
                planetR = w * 0.55f
                planetCx = w * 0.14f
                planetCy = h * 0.24f
            }
        }

        // 1. Deep night sky transitioning smoothly into event midtone and luminous warm cream bottom.
        val deepTint = blend(BG, outerGlow, 0.42f)
        val midBridge = blend(horizonMid, rimWarm, 0.24f)
        p.shader = LinearGradient(
            0f, 0f, w * 0.28f, h,
            intArrayOf(0xFF040507.toInt(), 0xFF070B14.toInt(), deepTint, midBridge, horizonMid, horizonBot),
            floatArrayOf(0f, 0.36f, 0.60f, 0.75f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)

        // 2. Vivid event-coloured aurora filling the LOWER-right region outside the black planet,
        // keeping the top-right sky dark so the white counter numeral + unit always read crisply.
        val lowerAuraCx = w * (if (wide) 0.84f else 0.86f)
        val lowerAuraCy = h * (if (tall) 0.56f else 0.56f)
        val lowerAuraR = (max(w, h) * (if (tall) 0.42f else 0.48f)).coerceAtLeast(1f)
        p.shader = RadialGradient(
            lowerAuraCx, lowerAuraCy, lowerAuraR,
            intArrayOf(alpha(outerBright, if (isMini) 245 else 225), alpha(outerGlow, 185), alpha(outerGlow, 60), 0),
            floatArrayOf(0f, 0.44f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)

        // Lower-right incandescent flare hugging the planet's lower-right limb (below the counter).
        val flareCx = planetCx + planetR * (if (wide) 0.86f else 0.84f)
        val flareCy = planetCy + planetR * (if (tall) 0.90f else 0.78f)
        val flareR = (planetR * (if (tall) 1.08f else 0.82f)).coerceAtLeast(1f)
        val flareCore = blend(rimCore, rimWarm, 0.42f)
        p.shader = RadialGradient(
            flareCx, flareCy, flareR,
            intArrayOf(alpha(flareCore, if (isMini) 235 else 215), alpha(rimWarm, 235), alpha(rimWarm, 110), 0),
            floatArrayOf(0f, 0.32f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)

        // Lower-left plume peeking beneath the planet curve before melting into the cream horizon.
        val lowPlumeCx = planetCx + planetR * (if (wide) 0.32f else 0.18f)
        val lowPlumeCy = planetCy + planetR * (if (tall) 1.18f else 1.06f)
        val lowPlumeR = (planetR * (if (wide) 1.02f else 0.90f)).coerceAtLeast(1f)
        p.shader = RadialGradient(
            lowPlumeCx, lowPlumeCy, lowPlumeR,
            intArrayOf(alpha(outerBright, 220), alpha(outerGlow, 130), 0),
            floatArrayOf(0f, 0.54f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)

        // 3. Luminous bottom 30% warm cream horizon (never covered by a dark scrim).
        val creamTop = h * 0.68f
        p.shader = LinearGradient(
            0f, creamTop, 0f, h,
            intArrayOf(0, alpha(horizonMid, 168), alpha(horizonBot, 238), alpha(horizonBot, 255)),
            floatArrayOf(0f, 0.40f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, creamTop, w, h, p)

        // 4. Fine coloured vertical reed pinstripes across the glowing lower-right flank
        // (start below the top-right counter zone so digits stay unobstructed).
        if (!isMini) {
            val stripeStartX = w * (if (wide) 0.48f else 0.52f)
            val stripeEndX = w * 0.96f
            val step = (w * 0.022f).coerceIn(2.6f, 10f)
            val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (step * 0.32f).coerceIn(0.8f, 2.4f)
            }
            val stripeHighlight = blend(stripeHue, CREAM, 0.28f)
            val stripeDark = blend(0xFF050914.toInt(), stripeHue, 0.22f)
            var sx = stripeStartX
            var idx = 0
            while (sx <= stripeEndX) {
                val t = ((sx - stripeStartX) / (stripeEndX - stripeStartX).coerceAtLeast(1f)).coerceIn(0f, 1f)
                val envelope = (0.30f + 0.70f * sin(t * PI).toFloat()).coerceIn(0f, 1f)
                val topY = h * (if (tall) 0.28f else 0.34f) + h * (idx % 3) * 0.025f
                val botY = h * (0.90f + (idx % 2) * 0.04f)
                if (idx % 2 == 0) {
                    val hiA = (176f * envelope).toInt().coerceIn(0, 198)
                    val colorA = (195f * envelope).toInt().coerceIn(0, 215)
                    stripePaint.shader = LinearGradient(
                        sx, topY, sx, botY,
                        intArrayOf(0, alpha(stripeHighlight, hiA), alpha(stripeHue, colorA), alpha(stripeHue, (colorA * 0.35f).toInt()), 0),
                        floatArrayOf(0f, 0.30f, 0.64f, 0.86f, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else {
                    val darkA = (92f * envelope).toInt().coerceIn(0, 108)
                    stripePaint.shader = LinearGradient(
                        sx, topY, sx, botY,
                        intArrayOf(0, alpha(stripeDark, darkA), alpha(stripeDark, (darkA * 0.42f).toInt()), 0),
                        floatArrayOf(0f, 0.34f, 0.78f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawLine(sx, topY, sx, botY, stripePaint)
                sx += step
                idx++
            }
        }

        // 5. Razor-sharp crescent rim light hugging the right-bottom limb of the planet (below top-right counter).
        val rimOuterR = (planetR * 1.15f).coerceAtLeast(1f)
        val rimCx = planetCx + planetR * 0.028f
        val rimCy = planetCy + planetR * 0.042f
        p.shader = RadialGradient(
            rimCx, rimCy, rimOuterR,
            intArrayOf(
                alpha(rimCore, 255),
                alpha(rimCore, 245),
                alpha(rimWarm, 228),
                alpha(outerGlow, 122),
                0
            ),
            floatArrayOf(0.81f, 0.848f, 0.892f, 0.948f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(rimCx, rimCy, rimOuterR, p)
        p.shader = null

        val arcStroke = (planetR * 0.030f).coerceIn(1.2f, 4.2f)
        val arcR = planetR + arcStroke * 0.35f
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = arcStroke
            color = alpha(rimCore, 240)
        }
        canvas.drawArc(
            RectF(planetCx - arcR, planetCy - arcR, planetCx + arcR, planetCy + arcR),
            -8f, 122f, false, arcPaint
        )

        // 6. Solid deep-black eclipse planet disc carving the inner crescent edge razor-clean.
        p.shader = RadialGradient(
            planetCx - planetR * 0.22f, planetCy - planetR * 0.22f, (planetR * 1.12f).coerceAtLeast(1f),
            intArrayOf(0xFF0A0A10.toInt(), 0xFF040406.toInt()),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(planetCx, planetCy, planetR, p)
        p.shader = null

        // 7. Keep top-right sky dark behind the counter (smooth elliptical falloff; zero hard edge, cream untouched).
        if (!isMini) {
            val topAlpha = if (readabilityScrim) 232 else 175
            val midAlpha = if (readabilityScrim) 160 else 102
            val scrim = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(alpha(0xFF04050A.toInt(), topAlpha), alpha(0xFF04050A.toInt(), midAlpha), alpha(0xFF04050A.toInt(), 32), 0),
                floatArrayOf(0f, 0.45f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            scrim.setLocalMatrix(Matrix().apply {
                setScale((w * 0.62f).coerceAtLeast(1f), (h * 0.52f).coerceAtLeast(1f))
                postTranslate(w * 0.88f, h * 0.10f)
            })
            p.shader = scrim
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null
        }

        if (!lowTier && !isMini) {
            // Subtle micro specks & fine film grain across the stamp.
            drawStars(canvas, w, h, if (unit < 180f) 10 else 20, includeFourPoint = false)
            drawGrain(canvas, w, h, 18)
        }
    }

    /** Draws tiny dark postal hairlines in the bottom-left of a stamp over the light cream horizon. */
    fun drawPostalHairlines(canvas: Canvas, left: Float, bottom: Float, unit: Float, darkInk: Boolean = true) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (unit * 0.006f).coerceIn(0.8f, 1.8f)
            color = if (darkInk) alpha(0xFF24242C.toInt(), 125) else alpha(STAR_CREAM, 110)
        }
        val y1 = bottom - (unit * 0.105f).coerceIn(10f, 22f)
        val y2 = y1 + (unit * 0.036f).coerceIn(3.5f, 7f)
        val l1 = (unit * 0.11f).coerceIn(12f, 24f)
        val l2 = l1 * 1.75f
        canvas.drawLine(left, y1, left + l1, y1, p)
        canvas.drawLine(left, y2, left + l2, y2, p)
    }

    /**
     * Draws a circular postal cancellation stamp with upright top & bottom text arcs,
     * centered date between hairlines, and 3 wavy lines to the left.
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
        rotationDeg: Float = -13f
    ) {
        if (outerR <= 6f) return
        val innerR = outerR * 0.62f
        val ringAlpha = (210 * alphaScale).toInt().coerceIn(0, 255)
        val textAlpha = (235 * alphaScale).toInt().coerceIn(0, 255)
        val waveAlpha = (165 * alphaScale).toInt().coerceIn(0, 255)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(inkColor, ringAlpha)
            strokeWidth = (outerR * 0.032f).coerceIn(0.85f, 2.2f)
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
                strokeWidth = (outerR * 0.026f).coerceIn(0.75f, 1.8f)
                color = alpha(inkColor, waveAlpha)
            }
            val waveStart = cx - outerR * 1.92f
            val waveEnd = cx - outerR * 1.08f
            val amp = outerR * 0.085f
            val seg = (waveEnd - waveStart) / 3f
            val wp = Path()
            for (row in -1..1) {
                val wy = cy + row * outerR * 0.23f
                wp.reset()
                wp.moveTo(waveStart, wy)
                wp.cubicTo(waveStart + seg * 0.5f, wy - amp, waveStart + seg, wy + amp, waveStart + seg * 1.5f, wy)
                wp.cubicTo(waveStart + seg * 2f, wy - amp, waveStart + seg * 2.5f, wy + amp, waveEnd, wy)
                canvas.drawPath(wp, wavePaint)
            }
        }

        canvas.drawCircle(cx, cy, outerR, ringPaint)
        ringPaint.strokeWidth *= 0.78f
        canvas.drawCircle(cx, cy, innerR, ringPaint)

        // Two upright arcs: top arc clockwise (-160°..+140°), bottom arc counter-clockwise so text stays upright!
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
        datePaint.textSize = innerR * 0.32f
        val dfm = datePaint.fontMetrics
        canvas.drawText(dateText, cx, cy - (dfm.ascent + dfm.descent) / 2f, datePaint)
        val lineHalf = innerR * 0.72f
        val lineGap = innerR * 0.34f
        canvas.drawLine(cx - lineHalf, cy - lineGap, cx + lineHalf, cy - lineGap, ringPaint)
        canvas.drawLine(cx - lineHalf, cy + lineGap, cx + lineHalf, cy + lineGap, ringPaint)

        canvas.restore()
    }

    /** Draws the delicate gradient constellation curve & glowing 4-point stars around the detail stamp. */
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
            intArrayOf(alpha(BLUE, 20), alpha(BLUE, 185), alpha(ORANGE, 205), alpha(CREAM, 235)),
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

        // Four glowing 4-point stars along the constellation curve.
        val starPts = listOf(
            Triple(0.15f, 0.39f, 5.5f),
            Triple(0.20f, 0.66f, 4.4f),
            Triple(0.85f, 0.30f, 5.5f),
            Triple(0.81f, 0.62f, 4.2f)
        )
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = STAR_CREAM }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for ((fx, fy, size) in starPts) {
            val px = sx(fx)
            val py = sy(fy)
            val r = (size * d).coerceAtLeast(3.5f)
            haloPaint.shader = RadialGradient(
                px, py, (r * 2.1f).coerceAtLeast(1f),
                intArrayOf(alpha(STAR_CREAM, 145), alpha(STAR_CREAM, 36), 0),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, r * 2.1f, haloPaint)
            drawFourPointStar(canvas, px, py, r, starPaint)
        }

        // Tiny dust specks + subtle HUD crosshair reticle.
        val dustPts = listOf(0.12f to 0.53f, 0.16f to 0.82f, 0.89f to 0.48f, 0.87f to 0.82f)
        starPaint.color = alpha(STAR_CREAM, 135)
        for ((fx, fy) in dustPts) canvas.drawCircle(sx(fx), sy(fy), (1.0f * d).coerceAtLeast(0.8f), starPaint)

        val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (0.85f * d).coerceAtLeast(0.8f)
            color = alpha(Color.WHITE, 55)
        }
        val rx = sx(0.90f)
        val ry = sy(0.14f)
        val rr = (7.2f * d).coerceAtLeast(5f)
        canvas.drawCircle(rx, ry, rr, hudPaint)
        canvas.drawLine(rx, ry - rr * 1.55f, rx, ry - rr * 0.7f, hudPaint)
        canvas.drawLine(rx, ry + rr * 0.7f, rx, ry + rr * 1.55f, hudPaint)
        canvas.drawLine(rx - rr * 1.55f, ry, rx - rr * 0.7f, ry, hudPaint)
        canvas.drawLine(rx + rr * 0.7f, ry, rx + rr * 1.55f, ry, hudPaint)
    }

    /** Renders the exclusive full-frame Dawn artwork (e.g. 1080×1920) inspired by poster-daybound-v7. */
    fun render(w: Int, h: Int): Bitmap {
        val bw = w.coerceAtLeast(1)
        val bh = h.coerceAtLeast(1)
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        drawStamp(Canvas(out), bw.toFloat(), bh.toFloat(), lowTier = DeviceTier.low, readabilityScrim = false)
        return out
    }

    /** Rounded or oval stamp-inner drawable for swatches and editor gradient bars. */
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
    fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        val inner = r * 0.22f
        val path = Path().apply {
            moveTo(cx, cy - r)
            quadTo(cx + inner * 0.45f, cy - inner * 0.45f, cx + r, cy)
            quadTo(cx + inner * 0.45f, cy + inner * 0.45f, cx, cy + r)
            quadTo(cx - inner * 0.45f, cy + inner * 0.45f, cx - r, cy)
            quadTo(cx - inner * 0.45f, cy - inner * 0.45f, cx, cy - r)
            close()
        }
        canvas.drawPath(path, paint)
    }

    /** Builds a postage-stamp outline with semicircular perforations along all four edges. */
    fun stampPerforatedPath(w: Float, h: Float, notchR: Float, pitch: Float): Path {
        val p = Path()
        if (w <= notchR * 4 || h <= notchR * 4) {
            p.addRect(0f, 0f, w, h, Path.Direction.CW)
            return p
        }
        val step = pitch.coerceAtLeast(notchR * 2.4f)
        val countX = ((w - step) / step).toInt().coerceAtLeast(2)
        val spacingX = (w - step) / countX
        val startX = step / 2f
        val countY = ((h - step) / step).toInt().coerceAtLeast(2)
        val spacingY = (h - step) / countY
        val startY = step / 2f
        val arc = RectF()

        p.moveTo(0f, 0f)
        for (i in 0..countX) {
            val cx = startX + i * spacingX
            p.lineTo(cx - notchR, 0f)
            arc.set(cx - notchR, -notchR, cx + notchR, notchR)
            p.arcTo(arc, 180f, -180f, false)
        }
        p.lineTo(w, 0f)
        for (i in 0..countY) {
            val cy = startY + i * spacingY
            p.lineTo(w, cy - notchR)
            arc.set(w - notchR, cy - notchR, w + notchR, cy + notchR)
            p.arcTo(arc, 270f, -180f, false)
        }
        p.lineTo(w, h)
        for (i in countX downTo 0) {
            val cx = startX + i * spacingX
            p.lineTo(cx + notchR, h)
            arc.set(cx - notchR, h - notchR, cx + notchR, h + notchR)
            p.arcTo(arc, 0f, -180f, false)
        }
        p.lineTo(0f, h)
        for (i in countY downTo 0) {
            val cy = startY + i * spacingY
            p.lineTo(0f, cy + notchR)
            arc.set(-notchR, cy - notchR, notchR, cy + notchR)
            p.arcTo(arc, 90f, -180f, false)
        }
        p.close()
        return p
    }

    /** Small 4-point cream star view used beside section headers in DAWN theme. */
    class StarGlyphView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = STAR_CREAM
        }
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            val r = min(width, height) / 2f
            if (r <= 0f) return
            drawFourPointStar(canvas, width / 2f, height / 2f, r, paint)
        }
    }

    /** Circular postmark cancellation stamp shown on the empty list screen in DAWN theme. */
    class PostmarkView(context: Context) : View(context) {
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
            drawPostmark(canvas, cx, cy, outerR, Countdown.formatDate(LocalDate.now()), STAR_CREAM, 0.85f, waves = true, rotationDeg = -10f)
        }
    }
}

package id.posecare.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.max
import kotlin.math.min

/** Menggambar kerangka tubuh hasil deteksi di atas tampilan kamera dengan gaya HUD optik kontras tinggi. */
class OverlayView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private var lm: List<Pt>? = null
    private var imgW = 1
    private var imgH = 1
    private var mirror = false
    private var hi = intArrayOf()
    private var labels: Map<Int, Float> = emptyMap()
    private val d = resources.displayMetrics.density

    private val boneGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4D2DD4BF")
        strokeWidth = 9 * d
        strokeCap = Paint.Cap.ROUND
    }
    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2DD4BF")
        strokeWidth = 3.6f * d
        strokeCap = Paint.Cap.ROUND
    }
    private val dotOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2DD4BF") }
    private val dotInner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val hiHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4DEA580C") }
    private val hiCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EA580C") }
    private val hiRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * d
    }
    private val labBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E60F172A") }
    private val labStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4DFFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    }
    private val labTx = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13.5f * d
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    fun set(lm: List<Pt>?, w: Int, h: Int, mirror: Boolean, hi: IntArray, labels: Map<Int, Float>) {
        this.lm = lm
        imgW = max(1, w)
        imgH = max(1, h)
        this.mirror = mirror
        this.hi = hi
        this.labels = labels
        postInvalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val l = lm ?: return
        val s = min(width / imgW.toFloat(), height / imgH.toFloat())
        val ox = (width - imgW * s) / 2f
        val oy = (height - imgH * s) / 2f
        fun px(i: Int): Float {
            val x = ox + l[i].x * s
            return if (mirror) width - x else x
        }
        fun py(i: Int) = oy + l[i].y * s

        for ((a, b) in Exercises.bones) {
            if (l[a].v < 0.4f || l[b].v < 0.4f) continue
            val ax = px(a); val ay = py(a); val bx = px(b); val by = py(b)
            c.drawLine(ax, ay, bx, by, boneGlow)
            c.drawLine(ax, ay, bx, by, bone)
        }
        for (i in Exercises.joints) {
            if (l[i].v < 0.4f) continue
            val x = px(i); val y = py(i)
            if (i in hi) {
                c.drawCircle(x, y, 14 * d, hiHalo)
                c.drawCircle(x, y, 7.5f * d, hiCore)
                c.drawCircle(x, y, 7.5f * d, hiRing)
            } else {
                c.drawCircle(x, y, 5.5f * d, dotOuter)
                c.drawCircle(x, y, 3.2f * d, dotInner)
            }
        }
        for ((i, v) in labels) {
            if (v.isNaN()) continue
            val t = "${v.toInt()}°"
            val tw = labTx.measureText(t)
            val pw = tw + 16 * d
            val ph = 26 * d
            val rawX = px(i) + 14 * d
            val rawY = py(i) - ph / 2f
            val x = rawX.coerceIn(8 * d, max(8 * d, width - pw - 8 * d))
            val y = rawY.coerceIn(8 * d, max(8 * d, height - ph - 8 * d))
            val rect = RectF(x, y, x + pw, y + ph)
            c.drawRoundRect(rect, 9 * d, 9 * d, labBg)
            c.drawRoundRect(rect, 9 * d, 9 * d, labStroke)
            val baseline = rect.centerY() - (labTx.descent() + labTx.ascent()) / 2f
            c.drawText(t, x + 8 * d, baseline, labTx)
        }
    }
}

/**
 * Pose acuan bergerak (figur sendi) yang mendukung tema terang/gelap dan sinkronisasi penuh dengan jam sesi.
 */
class ReferenceView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var ex: ExDef = Exercises.U9
    var running = true
    var staticPhase = -1f
    var darkMode = false
        set(value) {
            field = value
            applyThemeColors()
            invalidate()
        }
    var showGuideArc = false

    /** Jika >= 0, fase animasi mengikuti waktu sesi eksternal (100% sinkron saat Jeda/Lanjut). */
    var externalTimeSec: Float = -1f
        set(value) {
            field = value
            invalidate()
        }

    private var t0Ns = System.nanoTime()
    private var pausedAtNs = 0L
    private var pausedTotalNs = 0L

    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    private val chair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val activeDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EA580C") }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2DD4BF")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }

    init {
        applyThemeColors()
    }

    private fun applyThemeColors() {
        if (darkMode) {
            bone.color = Color.parseColor("#F8FAFC")
            chair.color = Color.parseColor("#475569")
            dot.color = Color.parseColor("#2DD4BF")
            arcPaint.color = Color.parseColor("#2DD4BF")
        } else {
            bone.color = Color.parseColor("#0F172A")
            chair.color = Color.parseColor("#CBD5E1")
            dot.color = Color.parseColor("#1D4ED8")
            arcPaint.color = Color.parseColor("#0D9488")
        }
    }

    fun restart() {
        t0Ns = System.nanoTime()
        pausedAtNs = 0L
        pausedTotalNs = 0L
        externalTimeSec = -1f
        invalidate()
    }

    fun pauseAnim() {
        if (running) {
            running = false
            pausedAtNs = System.nanoTime()
        }
    }

    fun resumeAnim() {
        if (!running) {
            if (pausedAtNs > 0L) {
                pausedTotalNs += System.nanoTime() - pausedAtNs
                pausedAtNs = 0L
            }
            running = true
            invalidate()
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val tSec = if (externalTimeSec >= 0f) {
            externalTimeSec
        } else {
            val now = if (!running && pausedAtNs > 0L) pausedAtNs else System.nanoTime()
            max(0L, now - t0Ns - pausedTotalNs) / 1e9f
        }
        val p = when {
            staticPhase >= 0f -> staticPhase
            externalTimeSec >= 0f || running -> Exercises.ease(((tSec % ex.period) + ex.period) % ex.period / ex.period)
            else -> 0f
        }

        val (pts, bones) = RefFigure.pose(ex, p)
        val box = if (ex.front) floatArrayOf(40f, 260f, -8f, 300f) else floatArrayOf(60f, 262f, 22f, 300f)
        val pad = 0.08f * height
        val s = min((height - 2 * pad) / (box[3] - box[2]), width * 0.86f / (box[1] - box[0]))
        val ox = (width - (box[1] - box[0]) * s) / 2f - box[0] * s
        val oy = pad + ((height - 2 * pad) - (box[3] - box[2]) * s) / 2f - box[2] * s

        fun xOf(k: String) = ox + pts.getValue(k).x * s
        fun yOf(k: String) = oy + pts.getValue(k).y * s

        bone.strokeWidth = 7.5f * s
        chair.strokeWidth = 6f * s
        arcPaint.strokeWidth = 4.5f * s

        if (!ex.front) {
            c.drawLine(xOf("c1"), yOf("c1"), xOf("c2"), yOf("c2"), chair)
            c.drawLine(xOf("c3"), yOf("c3"), xOf("c4"), yOf("c4"), chair)
            c.drawLine(xOf("c5"), yOf("c5"), xOf("c6"), yOf("c6"), chair)
        }

        if (showGuideArc) {
            when (ex.code) {
                "U9" -> {
                    val rL = 78f * s
                    c.drawArc(RectF(xOf("sL") - rL, yOf("sL") - rL, xOf("sL") + rL, yOf("sL") + rL), 105f, 130f, false, arcPaint)
                    c.drawArc(RectF(xOf("sR") - rL, yOf("sR") - rL, xOf("sR") + rL, yOf("sR") + rL), 305f, 130f, false, arcPaint)
                }
                "U3" -> {
                    val rE = 50f * s
                    c.drawArc(RectF(xOf("el") - rE, yOf("el") - rE, xOf("el") + rE, yOf("el") + rE), 285f, 105f, false, arcPaint)
                }
                else -> {
                    val rK = 66f * s
                    c.drawArc(RectF(xOf("kn") - rK, yOf("kn") - rK, xOf("kn") + rK, yOf("kn") + rK), 0f, 82f, false, arcPaint)
                }
            }
        }

        for ((a, b) in bones) c.drawLine(xOf(a), yOf(a), xOf(b), yOf(b), bone)
        c.drawCircle(xOf("head"), yOf("head"), 17f * s, bone)

        val dots = if (ex.front) listOf("sL", "sR", "eL", "eR", "wL", "wR", "hL", "hR", "kL", "kR", "aL", "aR")
        else listOf("sh", "el", "wr", "hip", "kn", "an")
        val targetKeys = when (ex.code) {
            "U9" -> setOf("sL", "sR")
            "U3" -> setOf("el")
            else -> setOf("kn")
        }
        for (k in dots) {
            val isTarget = showGuideArc && k in targetKeys
            c.drawCircle(xOf(k), yOf(k), (if (isTarget) 6.5f else 5f) * s, if (isTarget) activeDot else dot)
        }

        if (staticPhase < 0f && externalTimeSec < 0f && running) {
            postInvalidateOnAnimation()
        }
    }
}

/**
 * Indikator cincin / busur progres animasi untuk Hero Beranda (360°) & Hero Ringkasan (220°).
 */
class ArcGaugeView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }
    var fullCircle: Boolean = true
        set(value) {
            field = value
            invalidate()
        }
    var strokeDp: Float = 9f
        set(value) {
            field = value
            updateStrokes()
            invalidate()
        }
    var trackColor: Int = Color.parseColor("#29FFFFFF")
        set(value) {
            field = value
            trackPaint.color = value
            invalidate()
        }
    var fillColor: Int = Color.parseColor("#2DD4BF")
        set(value) {
            field = value
            fillPaint.color = value
            invalidate()
        }
    var centerText: String = ""
        set(value) {
            field = value
            invalidate()
        }
    var subText: String = ""
        set(value) {
            field = value
            invalidate()
        }
    var centerTextSizeSp: Float = 24f
        set(value) {
            field = value
            textPaint.textSize = value * resources.displayMetrics.scaledDensity
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = trackColor
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = fillColor
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 24f * sp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textSize = 11f * sp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val oval = RectF()

    init {
        updateStrokes()
    }

    private fun updateStrokes() {
        trackPaint.strokeWidth = strokeDp * d
        fillPaint.strokeWidth = strokeDp * d
    }

    fun animateTo(target: Float, durationMs: Long = 650L) {
        animator?.cancel()
        val clamped = target.coerceIn(0f, 1f)
        animator = ValueAnimator.ofFloat(0f, clamped).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { progress = it.animatedValue as Float }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val inset = strokeDp * d / 2f + 2 * d
        val size = min(width, height).toFloat()
        val left = (width - size) / 2f + inset
        val top = (height - size) / 2f + inset
        oval.set(left, top, left + size - 2 * inset, top + size - 2 * inset)

        if (fullCircle) {
            c.drawArc(oval, 0f, 360f, false, trackPaint)
            if (progress > 0f) c.drawArc(oval, -90f, 360f * progress, false, fillPaint)
        } else {
            // Busur terbuka 220° (gaya Opsi B Ringkasan)
            c.drawArc(oval, 160f, 220f, false, trackPaint)
            if (progress > 0f) c.drawArc(oval, 160f, 220f * progress, false, fillPaint)
        }

        if (centerText.isNotEmpty()) {
            val cy = if (subText.isEmpty()) oval.centerY() else oval.centerY() - 5 * d
            val base = cy - (textPaint.descent() + textPaint.ascent()) / 2f
            c.drawText(centerText, oval.centerX(), base, textPaint)
            if (subText.isNotEmpty()) {
                val subY = cy + textPaint.textSize * 0.55f + 6 * d
                c.drawText(subText, oval.centerX(), subY, subPaint)
            }
        }
    }
}

/** Diagram batang skor tiap repetisi dengan angka skor, label R1..Rn, dan garis target 80%. */
class BarsView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var values: List<Int> = emptyList()
        set(v) {
            field = v
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val barCobalt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1D4ED8") }
    private val barMint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0D9488") }
    private val barCoral = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EA580C") }
    private val targetLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        strokeWidth = 1.2f * d
        pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
    }
    private val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#475569")
        textSize = 10f * sp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 10.5f * sp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (values.isEmpty()) return

        val topPad = 18 * d
        val bottomPad = 20 * d
        val chartH = max(24f, height - topPad - bottomPad)
        val baseY = topPad + chartH

        // Garis target 80%
        val y80 = baseY - chartH * 0.80f
        c.drawLine(0f, y80, width.toFloat(), y80, targetLine)

        val count = values.size
        val gap = (if (count > 10) 4f else 7f) * d
        val bw = max(8f * d, (width - gap * (count - 1)) / count)
        val totalW = bw * count + gap * (count - 1)
        val startX = (width - totalW) / 2f
        val radius = min(8 * d, bw / 2f)

        values.forEachIndexed { i, raw ->
            val v = raw.coerceIn(0, 100)
            val bh = max(6 * d, chartH * v / 100f)
            val x = startX + i * (bw + gap)
            val top = baseY - bh
            val paint = when {
                v >= 85 -> barMint
                v >= 70 -> barCobalt
                else -> barCoral
            }
            c.drawRoundRect(RectF(x, top, x + bw, baseY), radius, radius, paint)
            if (count <= 12) {
                c.drawText("$v", x + bw / 2f, top - 4 * d, valPaint)
            }
            c.drawText("R${i + 1}", x + bw / 2f, height - 4 * d, lblPaint)
        }
    }
}

/** Grafik tren skor 7 sesi terakhir di tab Riwayat. */
class TrendChartView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var points: List<Pair<String, Int>> = emptyList()
        set(v) {
            field = v
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
        strokeWidth = 1f * d
    }
    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        strokeWidth = 1.2f * d
        pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0D9488")
        strokeWidth = 2.8f * d
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1D4ED8") }
    private val dotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * d
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#475569")
        textSize = 10f * sp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 13f * sp
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (points.size < 2) {
            val base = height / 2f - (emptyPaint.descent() + emptyPaint.ascent()) / 2f
            c.drawText("Selesaikan minimal 2 sesi untuk melihat tren skor", width / 2f, base, emptyPaint)
            return
        }

        val padL = 18 * d
        val padR = 18 * d
        val padT = 22 * d
        val padB = 22 * d
        val chartW = max(1f, width - padL - padR)
        val chartH = max(1f, height - padT - padB)
        val baseY = padT + chartH

        // Garis bantu 50% dan 80%
        c.drawLine(padL, baseY - chartH * 0.5f, width - padR, baseY - chartH * 0.5f, gridPaint)
        c.drawLine(padL, baseY, width - padR, baseY, gridPaint)
        c.drawLine(padL, baseY - chartH * 0.8f, width - padR, baseY - chartH * 0.8f, targetPaint)

        val stepX = chartW / max(1, points.size - 1)
        val coords = points.mapIndexed { i, (_, score) ->
            val x = padL + i * stepX
            val y = baseY - chartH * (score.coerceIn(0, 100) / 100f)
            x to y
        }

        val area = Path().apply {
            moveTo(coords.first().first, baseY)
            coords.forEach { (x, y) -> lineTo(x, y) }
            lineTo(coords.last().first, baseY)
            close()
        }
        areaPaint.shader = LinearGradient(
            0f, padT, 0f, baseY,
            Color.parseColor("#380D9488"), Color.parseColor("#000D9488"),
            Shader.TileMode.CLAMP
        )
        c.drawPath(area, areaPaint)

        val line = Path().apply {
            moveTo(coords.first().first, coords.first().second)
            for (i in 1 until coords.size) lineTo(coords[i].first, coords[i].second)
        }
        c.drawPath(line, linePaint)

        coords.forEachIndexed { i, (x, y) ->
            c.drawCircle(x, y, 4.8f * d, dotFill)
            c.drawCircle(x, y, 4.8f * d, dotRing)
            c.drawText("${points[i].second}%", x, y - 9 * d, textPaint)
            c.drawText(points[i].first, x, height - 4 * d, textPaint)
        }
    }
}

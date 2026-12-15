package id.posecare.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Menggambar kerangka tubuh hasil deteksi di atas tampilan kamera. */
class OverlayView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private var lm: List<Pt>? = null
    private var imgW = 1; private var imgH = 1
    private var mirror = false
    private var hi = intArrayOf()
    private var labels: Map<Int, Float> = emptyMap()
    private val d = resources.displayMetrics.density
    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 4 * d; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2DD4A7") }
    private val dotHi = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF7A45") }
    private val labBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C80A141E") }
    private val labTx = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13 * d; isFakeBoldText = true }

    fun set(lm: List<Pt>?, w: Int, h: Int, mirror: Boolean, hi: IntArray, labels: Map<Int, Float>) {
        this.lm = lm; imgW = max(1, w); imgH = max(1, h); this.mirror = mirror; this.hi = hi; this.labels = labels
        postInvalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val l = lm ?: return
        // PreviewView memakai FIT_CENTER, jadi skala sama untuk kedua sumbu
        val s = min(width / imgW.toFloat(), height / imgH.toFloat())
        val ox = (width - imgW * s) / 2; val oy = (height - imgH * s) / 2
        fun px(i: Int): Float { val x = ox + l[i].x * s; return if (mirror) width - x else x }
        fun py(i: Int) = oy + l[i].y * s
        for ((a, b) in Exercises.bones) {
            if (l[a].v < 0.4f || l[b].v < 0.4f) continue
            c.drawLine(px(a), py(a), px(b), py(b), bone)
        }
        for (i in Exercises.joints) {
            if (l[i].v < 0.4f) continue
            val isHi = i in hi
            c.drawCircle(px(i), py(i), (if (isHi) 8 else 5) * d, if (isHi) dotHi else dot)
        }
        for ((i, v) in labels) {
            if (v.isNaN()) continue
            val t = "${v.toInt()}°"; val w = labTx.measureText(t) + 10 * d
            val x = px(i) + 10 * d; val y = py(i) - 22 * d
            c.drawRoundRect(RectF(x, y, x + w, y + 20 * d), 6 * d, 6 * d, labBg)
            c.drawText(t, x + 5 * d, y + 15 * d, labTx)
        }
    }
}

/** Pose acuan bergerak (figur tongkat) yang diikuti pasien. */
class ReferenceView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var ex: ExDef = Exercises.U9
    var running = true
    var staticPhase = -1f
    private var t0 = System.nanoTime()
    private val d = resources.displayMetrics.density
    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#13232B"); strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private val chair = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C7D8D4"); strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#14A38B") }

    fun restart() { t0 = System.nanoTime(); invalidate() }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val t = (System.nanoTime() - t0) / 1e9f
        val p = if (staticPhase >= 0) staticPhase else if (running) Exercises.ease((t % ex.period) / ex.period) else 0f
        val (pts, bones) = RefFigure.pose(ex, p)
        val box = if (ex.front) floatArrayOf(40f, 260f, -8f, 300f) else floatArrayOf(60f, 262f, 22f, 300f)
        val pad = 0.08f * height
        val s = min((height - 2 * pad) / (box[3] - box[2]), width * 0.86f / (box[1] - box[0]))
        val ox = (width - (box[1] - box[0]) * s) / 2 - box[0] * s
        val oy = pad + ((height - 2 * pad) - (box[3] - box[2]) * s) / 2 - box[2] * s
        fun X(k: String) = ox + pts.getValue(k).x * s
        fun Y(k: String) = oy + pts.getValue(k).y * s
        bone.strokeWidth = 7 * s; chair.strokeWidth = 6 * s
        if (!ex.front) {
            c.drawLine(X("c1"), Y("c1"), X("c2"), Y("c2"), chair); c.drawLine(X("c3"), Y("c3"), X("c4"), Y("c4"), chair)
            c.drawLine(X("c5"), Y("c5"), X("c6"), Y("c6"), chair)
        }
        for ((a, b) in bones) c.drawLine(X(a), Y(a), X(b), Y(b), bone)
        c.drawCircle(X("head"), Y("head"), 17 * s, bone)
        val dots = if (ex.front) listOf("sL", "sR", "eL", "eR", "wL", "wR", "hL", "hR", "kL", "kR", "aL", "aR")
                   else listOf("sh", "el", "wr", "hip", "kn", "an")
        for (k in dots) c.drawCircle(X(k), Y(k), 5 * s, dot)
        if (staticPhase < 0 && running) postInvalidateOnAnimation()
    }
}

/** Diagram batang skor tiap repetisi. */
class BarsView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var values: List<Int> = emptyList(); set(v) { field = v; invalidate() }
    private val ok = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#14A38B") }
    private val lo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F4A62A") }
    override fun onDraw(c: Canvas) {
        if (values.isEmpty()) return
        val gap = 6 * resources.displayMetrics.density
        val bw = (width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val h = height * max(6, v) / 100f; val x = i * (bw + gap)
            c.drawRoundRect(RectF(x, height - h, x + bw, height.toFloat()), 8f, 8f, if (v < 70) lo else ok)
        }
    }
}

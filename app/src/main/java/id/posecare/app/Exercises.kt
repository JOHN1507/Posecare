package id.posecare.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/** Titik tubuh dalam koordinat piksel citra. v = visibility (0..1). */
data class Pt(val x: Float, val y: Float, val v: Float = 1f)

/**
 * Definisi latihan. Indeks titik mengikuti MediaPipe Pose:
 * 11/12 bahu, 13/14 siku, 15/16 pergelangan tangan, 23/24 pinggul, 25/26 lutut, 27/28 pergelangan kaki.
 */
data class ExDef(
    val code: String,
    val nama: String,
    val posisi: String,
    val sudutHp: String,
    val sendi: String,
    val lo: Float,          // sudut posisi awal
    val hi: Float,          // sudut target
    val period: Float,      // durasi satu siklus pose acuan (detik)
    val both: Boolean,      // dinilai kiri & kanan sekaligus
    val left: IntArray,
    val right: IntArray,
    val needLeft: IntArray,
    val needRight: IntArray,
    val front: Boolean,     // tampak depan (true) atau samping (false)
    val shortCue: String,
    val phaseUpCue: String,
    val phaseDownCue: String
)

object Exercises {
    val U9 = ExDef(
        "U9", "Angkat kedua lengan bersamaan", "Berdiri / duduk", "Depan", "Bahu kiri & kanan",
        15f, 160f, 4.2f, true, intArrayOf(23, 11, 13), intArrayOf(24, 12, 14),
        intArrayOf(11, 12, 13, 14, 23, 24), intArrayOf(11, 12, 13, 14, 23, 24),
        true, "Angkat lengan lebih tinggi.", "Angkat pelan", "Turunkan pelan"
    )
    val U3 = ExDef(
        "U3", "Fleksi–ekstensi siku", "Duduk", "Samping", "Siku",
        165f, 55f, 3.6f, false, intArrayOf(11, 13, 15), intArrayOf(12, 14, 16),
        intArrayOf(11, 13, 15, 23), intArrayOf(12, 14, 16, 24),
        false, "Tekuk siku lebih dalam.", "Tekuk pelan", "Luruskan pelan"
    )
    val L2 = ExDef(
        "L2", "Meluruskan lutut", "Duduk", "Samping", "Lutut",
        95f, 165f, 4.0f, false, intArrayOf(23, 25, 27), intArrayOf(24, 26, 28),
        intArrayOf(11, 23, 25, 27), intArrayOf(12, 24, 26, 28),
        false, "Luruskan lutut lebih penuh.", "Luruskan pelan", "Turunkan pelan"
    )
    val program = listOf(U9, U3, L2)
    fun byCode(c: String) = program.firstOrNull { it.code == c } ?: U9

    val bones = listOf(
        11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16,
        11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28
    )
    val joints = intArrayOf(11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)

    /** θ = arccos[(u·v)/(|u||v|)] dalam derajat, sudut di titik b. */
    fun angle(a: Pt, b: Pt, c: Pt): Float {
        val ux = a.x - b.x; val uy = a.y - b.y; val vx = c.x - b.x; val vy = c.y - b.y
        val d = (hypot(ux, uy) * hypot(vx, vy)).let { if (it == 0f) 1f else it }
        return (acos(((ux * vx + uy * vy) / d).coerceIn(-1f, 1f)) * 180.0 / PI).toFloat()
    }

    /** Kurva gerak pose acuan 0 → 1 → 0 dalam satu periode. */
    fun ease(p: Float): Float = (0.5 - 0.5 * cos(p * PI * 2)).toFloat()
}

/** Hasil satu sesi latihan, disimpan ke riwayat lokal. */
data class SessionResult(
    val code: String,
    val nama: String,
    val date: Long,
    val avg: Int,
    val reps: Int,
    val target: Int,
    val durSec: Int,
    val romL: Int,
    val romR: Int?,
    val sym: Int?,
    val repScores: List<Int>,
    val stopped: Boolean,
    val tau: Int,
    val side: String? = null // "B" (kedua sisi), "L" (kiri), "R" (kanan), null (data lama)
) {
    fun sideLabel(): String = when (side) {
        "B" -> "Kedua sisi"
        "L" -> "Sisi kiri"
        "R" -> "Sisi kanan"
        else -> if (romR != null) "Kedua sisi" else "Satu sisi"
    }
}

/**
 * Mesin penilaian sesuai proposal (Bab 2.3):
 * s_j = max(0, 1 − |θ_j − θ_acuan,j| / τ) × 100%,  skor = Σ w_j s_j / Σ w_j
 * Dilengkapi EMA smoothing ringan (alpha = 0.45f) dan histeresis 2-frame agar noise 1 frame
 * tidak memicu repetisi palsu atau lonjakan ROM. Postur batang tubuh dinilai dengan bobot 0,6.
 */
class Scorer(
    val ex: ExDef,
    private val tau: Float,
    val target: Int,
    val preferredSide: Char? = null
) {
    var side: Char = if (!ex.both && (preferredSide == 'L' || preferredSide == 'R')) preferredSide else 'L'
    var live = 0f
    var display = 0f
    var reps = 0
    val repScores = mutableListOf<Float>()
    var romL = 0f
    var romR = 0f
    var lastAngles: FloatArray? = null

    private var smoothAL = Float.NaN
    private var smoothAR = Float.NaN
    private var smoothLean = Float.NaN
    private var up = false
    private var upStreak = 0
    private var downStreak = 0
    private var peakL = 0f
    private var peakR = 0f
    private var peakAL = 0f
    private var peakAR = 0f
    private var peakLean = 0f
    private val repLive = mutableListOf<Float>()

    data class Cue(val text: String, val kind: Int) // 0 info, 1 bagus, 2 peringatan

    fun sideLabel(): String = when {
        ex.both -> "Kedua sisi"
        side == 'R' -> "Sisi kanan"
        else -> "Sisi kiri"
    }

    fun phaseCue(t: Float): String {
        val phase = (((t % ex.period) + ex.period) % ex.period) / ex.period
        return if (phase < 0.5f) ex.phaseUpCue else ex.phaseDownCue
    }

    fun need(): IntArray = if (ex.both) ex.needLeft else if (side == 'R') ex.needRight else ex.needLeft

    fun chooseSide(lm: List<Pt>) {
        if (ex.both) return
        if (preferredSide == 'L' || preferredSide == 'R') {
            side = preferredSide
            return
        }
        val vl = ex.needLeft.sumOf { lm[it].v.toDouble() }
        val vr = ex.needRight.sumOf { lm[it].v.toDouble() }
        side = if (vr > vl) 'R' else 'L'
    }

    fun visible(lm: List<Pt>?, thr: Float = 0.5f) = lm != null && need().all { lm[it].v > thr }

    private fun refAngle(t: Float, lag: Float): Float {
        val p = (((t - lag) % ex.period) + ex.period) % ex.period / ex.period
        return ex.lo + (ex.hi - ex.lo) * Exercises.ease(p)
    }

    private fun jointScore(th: Float, t: Float): Float {
        var best = Float.MAX_VALUE
        var lag = 0f
        while (lag <= 0.8f) {
            best = min(best, abs(th - refAngle(t, lag)))
            lag += 0.1f
        }
        return max(0f, 1f - best / tau) * 100f
    }

    private fun prog(th: Float) = (th - ex.lo) / (ex.hi - ex.lo)

    private fun ema(prev: Float, raw: Float): Float =
        if (prev.isNaN()) raw else prev * (1f - EMA_ALPHA) + raw * EMA_ALPHA

    /** Proses satu frame. Mengembalikan aba-aba bila satu repetisi selesai. */
    fun onFrame(lm: List<Pt>, t: Float): Cue? {
        val tri = { idx: IntArray -> Exercises.angle(lm[idx[0]], lm[idx[1]], lm[idx[2]]) }
        val rawAL = tri(if (ex.both || side == 'L') ex.left else ex.right)
        val rawAR = if (ex.both) tri(ex.right) else Float.NaN

        val (sx, sy, hx, hy) = if (ex.both)
            listOf((lm[11].x + lm[12].x) / 2, (lm[11].y + lm[12].y) / 2, (lm[23].x + lm[24].x) / 2, (lm[23].y + lm[24].y) / 2)
        else {
            val s = if (side == 'R') 12 else 11
            val h = if (side == 'R') 24 else 23
            listOf(lm[s].x, lm[s].y, lm[h].x, lm[h].y)
        }
        val rawLean = abs((atan2((sx - hx).toDouble(), (hy - sy).toDouble()) * 180 / PI).toFloat())

        val aL = ema(smoothAL, rawAL).also { smoothAL = it }
        val aR = if (ex.both) ema(smoothAR, rawAR).also { smoothAR = it } else Float.NaN
        val lean = ema(smoothLean, rawLean).also { smoothLean = it }
        lastAngles = floatArrayOf(aL, aR, lean)

        var ws = jointScore(aL, t); var w = 1f
        if (ex.both) { ws += jointScore(aR, t); w += 1f }
        ws += 0.6f * max(0f, 1f - max(0f, lean - 8f) / 20f) * 100f; w += 0.6f
        live = ws / w
        display = if (display == 0f) live else display * 0.82f + live * 0.18f

        // Mesin keadaan repetisi dengan histeresis 2 frame
        val pL = prog(aL)
        val pR = if (ex.both) prog(aR) else pL
        repLive.add(live)
        peakLean = max(peakLean, lean)
        if (pL > peakL) { peakL = pL; peakAL = aL }
        if (ex.both && pR > peakR) { peakR = pR; peakAR = aR }
        val pm = max(pL, pR)

        if (!up) {
            if (pm > 0.62f) {
                upStreak++
                if (upStreak >= 2) { up = true; upStreak = 0; downStreak = 0 }
            } else {
                upStreak = 0
            }
        } else {
            if (pm < 0.25f) {
                downStreak++
                if (downStreak >= 2) {
                    up = false
                    downStreak = 0
                    reps++
                    val sgn = sign(ex.hi - ex.lo)
                    val peakScore = { a: Float -> max(0f, 1f - max(0f, (ex.hi - a) * sgn) / tau) * 100f }
                    var s = peakScore(peakAL); var sw = 1f
                    if (ex.both) { s += peakScore(peakAR); sw += 1f }
                    s += 0.6f * max(0f, 1f - max(0f, peakLean - 8f) / 20f) * 100f; sw += 0.6f
                    val meanLive = repLive.average().toFloat()
                    repScores.add(0.6f * (s / sw) + 0.4f * meanLive)
                    romL = max(romL, abs(peakAL - ex.lo))
                    if (ex.both) romR = max(romR, abs(peakAR - ex.lo))
                    val cue = when {
                        peakLean > 12f -> Cue("Tegakkan badan, jangan condong.", 2)
                        ex.both && peakL < peakR * 0.8f -> Cue("Angkat lengan kiri lebih tinggi.", 2)
                        ex.both && peakR < peakL * 0.8f -> Cue("Angkat lengan kanan lebih tinggi.", 2)
                        min(peakL, if (ex.both) peakR else 1f) < 0.8f -> Cue(ex.shortCue, 2)
                        else -> Cue("Bagus! Pertahankan gerakan ini.", 1)
                    }
                    peakL = 0f; peakR = 0f; peakLean = 0f; repLive.clear()
                    return cue
                }
            } else {
                downStreak = 0
            }
        }
        return null
    }

    fun result(durSec: Int, stopped: Boolean): SessionResult {
        val avg = if (repScores.isEmpty()) 0 else repScores.average().toInt()
        val sym = if (ex.both && romL > 0 && romR > 0) (min(romL, romR) / max(romL, romR) * 100).toInt() else null
        val sideCode = if (ex.both) "B" else side.toString()
        return SessionResult(
            ex.code, ex.nama, System.currentTimeMillis(), avg, reps, target, max(1, durSec),
            romL.toInt(), if (ex.both) romR.toInt() else null, sym,
            repScores.map { it.toInt() }, stopped, tau.toInt(), sideCode
        )
    }

    companion object {
        private const val EMA_ALPHA = 0.45f
    }
}

/** Kerangka figur untuk pose acuan. Koordinat dalam kotak 300×300. */
object RefFigure {
    private val D = (PI / 180).toFloat()

    fun pose(ex: ExDef, p: Float): Pair<Map<String, Pt>, List<Pair<String, String>>> = when (ex.code) {
        "U9" -> front(15f + 145f * p)
        "U3" -> side(elbow = 170f - 120f * p, knee = 90f)
        else -> side(elbow = 165f, knee = 90f + 80f * p)
    }

    private fun front(a: Float): Pair<Map<String, Pt>, List<Pair<String, String>>> {
        val sL = Pt(125f, 90f); val sR = Pt(175f, 90f)
        fun arm(s: Pt, side: Int): Pair<Pt, Pt> {
            val r = a * side * D; val vx = sin(r); val vy = cos(r)
            val e = Pt(s.x + vx * 46, s.y + vy * 46); return e to Pt(e.x + vx * 42, e.y + vy * 42)
        }
        val (eL, wL) = arm(sL, -1); val (eR, wR) = arm(sR, 1)
        val m = mapOf(
            "head" to Pt(150f, 57f), "neck" to Pt(150f, 83f), "sL" to sL, "sR" to sR, "eL" to eL, "eR" to eR, "wL" to wL, "wR" to wR,
            "hL" to Pt(135f, 175f), "hR" to Pt(165f, 175f), "kL" to Pt(133f, 232f), "kR" to Pt(167f, 232f), "aL" to Pt(131f, 288f), "aR" to Pt(169f, 288f),
            "mS" to Pt(150f, 90f), "mH" to Pt(150f, 175f)
        )
        val b = listOf(
            "sL" to "sR", "sL" to "eL", "eL" to "wL", "sR" to "eR", "eR" to "wR", "mS" to "mH", "hL" to "hR",
            "hL" to "kL", "kL" to "aL", "hR" to "kR", "kR" to "aR", "mS" to "neck"
        )
        return m to b
    }

    private fun side(elbow: Float, knee: Float): Pair<Map<String, Pt>, List<Pair<String, String>>> {
        val hip = Pt(130f, 192f); val sh = Pt(130f, 110f)
        val ur = 8f * D; val el = Pt(sh.x + sin(ur) * 46, sh.y + cos(ur) * 46)
        val fr = ur + (180f - elbow) * D; val wr = Pt(el.x + sin(fr) * 42, el.y + cos(fr) * 42)
        val kn = Pt(hip.x + 56, hip.y)
        val kr = (knee - 90f) * D; val an = Pt(kn.x + sin(kr) * 58, kn.y + cos(kr) * 58)
        val m = mapOf(
            "head" to Pt(136f, 74f), "neck" to Pt(133f, 98f), "sh" to sh, "el" to el, "wr" to wr, "hip" to hip, "kn" to kn, "an" to an,
            "c1" to Pt(100f, 202f), "c2" to Pt(190f, 202f), "c3" to Pt(108f, 120f), "c4" to Pt(108f, 290f), "c5" to Pt(182f, 202f), "c6" to Pt(182f, 290f)
        )
        val b = listOf("sh" to "el", "el" to "wr", "sh" to "hip", "hip" to "kn", "kn" to "an", "sh" to "neck")
        return m to b
    }
}

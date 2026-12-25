package id.posecare.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class PosecareCoreTest {

    private fun blankLandmarks(vis: Float = 0.9f): MutableList<Pt> =
        MutableList(33) { Pt(100f, 100f, vis) }

    /** Bangun 33 titik pose sintetis untuk U3 (fleksi siku kanan) pada sudut siku tertentu. */
    private fun u3Frame(elbowDeg: Float, side: Char = 'R'): List<Pt> {
        val pts = blankLandmarks(0.95f)
        val shIdx = if (side == 'R') 12 else 11
        val elIdx = if (side == 'R') 14 else 13
        val wrIdx = if (side == 'R') 16 else 15
        val hipIdx = if (side == 'R') 24 else 23
        // Bahu tegak lurus di atas pinggul (lean = 0°)
        val sh = Pt(200f, 100f, 0.95f)
        val hip = Pt(200f, 260f, 0.95f)
        val el = Pt(200f, 200f, 0.95f) // lengan atas lurus ke bawah
        // Sudut di siku antara vektor ke bahu (0, -100) dan vektor ke pergelangan
        val rad = elbowDeg * PI / 180.0
        val wr = Pt(
            (el.x + sin(rad) * 100.0).toFloat(),
            (el.y - cos(rad) * 100.0).toFloat(),
            0.95f
        )
        pts[shIdx] = sh
        pts[hipIdx] = hip
        pts[elIdx] = el
        pts[wrIdx] = wr
        return pts
    }

    @Test
    fun angle_computesRightAndStraightAngles() {
        val right = Exercises.angle(Pt(0f, 10f), Pt(0f, 0f), Pt(10f, 0f))
        assertEquals(90f, right, 0.05f)
        val straight = Exercises.angle(Pt(-10f, 0f), Pt(0f, 0f), Pt(10f, 0f))
        assertEquals(180f, straight, 0.05f)
    }

    @Test
    fun scorer_respectsExplicitPreferredSideLock() {
        val scorer = Scorer(Exercises.U3, 35f, 10, preferredSide = 'R')
        val lm = blankLandmarks(0.2f).apply {
            // Sisi kiri lebih jelas daripada kanan, tetapi preferredSide = 'R' harus tetap terkunci
            for (i in Exercises.U3.needLeft) this[i] = Pt(100f, 100f, 0.99f)
            for (i in Exercises.U3.needRight) this[i] = Pt(100f, 100f, 0.65f)
        }
        scorer.chooseSide(lm)
        assertEquals('R', scorer.side)
        assertEquals("Sisi kanan", scorer.sideLabel())
    }

    @Test
    fun scorer_autoSelectsMoreVisibleSide() {
        val scorer = Scorer(Exercises.U3, 35f, 10, preferredSide = null)
        val lm = blankLandmarks(0.2f).apply {
            for (i in Exercises.U3.needLeft) this[i] = Pt(100f, 100f, 0.3f)
            for (i in Exercises.U3.needRight) this[i] = Pt(100f, 100f, 0.95f)
        }
        scorer.chooseSide(lm)
        assertEquals('R', scorer.side)
    }

    @Test
    fun scorer_ignoresSingleFrameSpikeAndCountsRealRep() {
        val scorer = Scorer(Exercises.U3, 35f, 5, preferredSide = 'R')
        // Posisi awal (lurus 165°), lalu 1 frame noise ekstrem (50°), lalu kembali lurus
        scorer.onFrame(u3Frame(165f), 0.1f)
        scorer.onFrame(u3Frame(50f), 0.2f)
        scorer.onFrame(u3Frame(165f), 0.3f)
        scorer.onFrame(u3Frame(165f), 0.4f)
        assertEquals("Single-frame spike should not trigger a rep", 0, scorer.reps)

        // Gerakan sungguhan: tekuk beberapa frame hingga puncak (~55°) lalu kembali lurus (~165°)
        var cue: Scorer.Cue? = null
        val seq = listOf(155f, 120f, 80f, 58f, 55f, 56f, 85f, 130f, 160f, 165f, 165f)
        seq.forEachIndexed { idx, deg ->
            val c = scorer.onFrame(u3Frame(deg), 1.0f + idx * 0.25f)
            if (c != null) cue = c
        }
        assertEquals(1, scorer.reps)
        assertNotNull(cue)
        val res = scorer.result(12, stopped = false)
        assertEquals("R", res.side)
        assertEquals(1, res.reps)
        assertTrue(res.avg in 1..100)
        assertTrue(res.romL >= 80)
    }

    @Test
    fun store_parsesLegacyJsonWithoutSideAndFormatsReport() {
        val legacy = """
            [
              {
                "code":"U3","nama":"Fleksi–ekstensi siku","date":1735100000000,
                "avg":84,"reps":10,"target":10,"dur":75,"romL":108,
                "romR":null,"sym":null,"repScores":[80,85,87],"stopped":false,"tau":35
              }
            ]
        """.trimIndent()
        val parsed = Store.parseHistoryJson(legacy)
        assertEquals(1, parsed.size)
        assertNull(parsed[0].side)
        assertEquals("Satu sisi", parsed[0].sideLabel())

        val withSide = parsed[0].copy(side = "R")
        val roundTrip = Store.parseHistoryJson("[${Store.toJson(withSide)}]")
        assertEquals("R", roundTrip[0].side)
        assertEquals("Sisi kanan", roundTrip[0].sideLabel())

        val single = Store.formatSingleSession("Pak Budi", withSide)
        assertTrue(single.contains("Pak Budi"))
        assertTrue(single.contains("Sisi kanan"))
        assertTrue(single.contains("84%"))

        val report = Store.formatReport("Pak Budi", listOf(withSide))
        assertTrue(report.contains("Total sesi: 1"))
        assertTrue(report.contains("U3"))
    }
}

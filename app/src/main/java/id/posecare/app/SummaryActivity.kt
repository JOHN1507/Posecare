package id.posecare.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

/**
 * Ringkasan sesi: busur skor animasi, grid metrik 2x2, grafik batang repetisi, catatan klinis.
 * Mendukung pembukaan ulang sesi tertentu dari tab Riwayat via EXTRA_SESSION_INDEX.
 */
class SummaryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_summary)

        val hero = findViewById<View>(R.id.heroSummary)
        val footer = findViewById<View>(R.id.summaryFooter)
        val baseTop = hero.paddingTop
        val baseBottom = footer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootSummary)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            hero.setPadding(hero.paddingLeft, baseTop + bars.top, hero.paddingRight, hero.paddingBottom)
            footer.setPadding(footer.paddingLeft, footer.paddingTop, footer.paddingRight, baseBottom + bars.bottom)
            insets
        }

        val store = Store(this)
        val all = store.history()
        val requestedIdx = intent.getIntExtra(EXTRA_SESSION_INDEX, -1)
        val fromHistory = intent.getBooleanExtra(EXTRA_FROM_HISTORY, false)
        val r = if (requestedIdx in all.indices) all[requestedIdx] else all.lastOrNull()
        if (r == null) {
            finish()
            return
        }
        val ex = Exercises.byCode(r.code)

        findViewById<ImageButton>(R.id.btnSumBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvEx).text = "${r.code} · ${r.nama}"

        val arcColor = ContextCompat.getColor(
            this,
            when {
                r.avg >= 80 -> R.color.vital_mint_bright
                r.avg >= 60 -> R.color.amber_warn
                else -> R.color.vivid_coral
            }
        )
        findViewById<ArcGaugeView>(R.id.scoreArc).apply {
            fullCircle = false
            strokeDp = 12f
            centerTextSizeSp = 36f
            centerText = "${r.avg}%"
            subText = "Kemiripan gerak"
            fillColor = arcColor
            animateTo(r.avg / 100f, 750L)
        }

        findViewById<TextView>(R.id.tvStatusBadge).apply {
            if (r.stopped) {
                text = "Dihentikan lebih awal"
                setTextColor(ContextCompat.getColor(this@SummaryActivity, R.color.amber_warn))
            } else {
                text = "Latihan selesai"
                setTextColor(ContextCompat.getColor(this@SummaryActivity, R.color.vital_mint_bright))
            }
        }

        findViewById<TextView>(R.id.tvVerdict).text = when {
            r.stopped && r.avg >= 75 -> "Gerakan sudah baik. Istirahat cukup lalu lanjutkan saat siap."
            r.stopped -> "Sesi berhenti lebih awal. Tidak masalah, berlatih pelan-pelan saja."
            r.avg >= 80 -> "Gerakan sudah mendekati pose acuan. Pertahankan!"
            r.avg >= 60 -> "Cukup baik. Perhatikan aba-aba postur pada sesi berikutnya."
            else -> "Gerakan masih jauh dari acuan. Lakukan perlahan sesuai kemampuan."
        }

        findViewById<TextView>(R.id.tvStatReps).text = "${r.reps}/${r.target}"
        findViewById<TextView>(R.id.tvStatDur).text = "${r.durSec / 60}:${"%02d".format(r.durSec % 60)}"

        val romText = if (r.romR != null) "${r.romL}° / ${r.romR}°" else "${r.romL}°"
        val romLabel = if (r.romR != null) "ROM kiri / kanan" else "ROM ${r.sideLabel().lowercase()}"
        findViewById<TextView>(R.id.tvStatRom).text = romText
        findViewById<TextView>(R.id.tvStatRomLabel).text = romLabel

        if (r.sym != null) {
            findViewById<TextView>(R.id.tvStatSym).text = "${r.sym}%"
            findViewById<TextView>(R.id.tvStatSymLabel).text = "Simetri kiri–kanan"
        } else {
            findViewById<TextView>(R.id.tvStatSym).text = "${r.tau}°"
            findViewById<TextView>(R.id.tvStatSymLabel).text = "Toleransi τ"
        }

        findViewById<BarsView>(R.id.bars).values = r.repScores

        val ivAlert = findViewById<ImageView>(R.id.ivAlertIcon)
        val tvAlert = findViewById<TextView>(R.id.tvAlert)
        val cardAlert = findViewById<View>(R.id.cardAlert)
        when {
            r.sym != null && r.sym < 80 -> {
                cardAlert.setBackgroundResource(R.drawable.bg_badge_amber)
                ivAlert.setImageResource(R.drawable.ic_alert)
                ivAlert.setColorFilter(ContextCompat.getColor(this, R.color.vivid_coral))
                tvAlert.text = "Jangkauan kedua lengan belum seimbang (${r.sym}%). Tunjukkan hasil ini ke fisioterapis saat kontrol."
            }
            r.avg < 70 -> {
                cardAlert.setBackgroundResource(R.drawable.bg_badge_amber)
                ivAlert.setImageResource(R.drawable.ic_alert)
                ivAlert.setColorFilter(ContextCompat.getColor(this, R.color.vivid_coral))
                tvAlert.text = "${ex.sendi} belum mencapai rentang acuan penuh. Fisioterapis dapat menyesuaikan toleransi τ atau program."
            }
            else -> {
                cardAlert.setBackgroundResource(R.drawable.bg_thumb_stage)
                ivAlert.setImageResource(R.drawable.ic_shield_check)
                ivAlert.setColorFilter(ContextCompat.getColor(this, R.color.primary_cobalt))
                tvAlert.text = "Latihan berjalan baik. Tetap jaga postur batang tubuh tegak dan berlatih bersama pendamping."
            }
        }

        val btnNext = findViewById<MaterialButton>(R.id.btnNext)
        val btnHome = findViewById<MaterialButton>(R.id.btnHome)

        if (fromHistory) {
            btnNext.visibility = View.VISIBLE
            btnNext.text = "Bagikan sesi ini"
            btnNext.setIconResource(R.drawable.ic_share)
            btnNext.setOnClickListener {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Laporan Sesi POSECARE (${r.code})")
                    putExtra(Intent.EXTRA_TEXT, store.formatSingleSessionText(r))
                }
                startActivity(Intent.createChooser(send, "Bagikan hasil sesi"))
            }
            btnHome.text = "Tutup"
            btnHome.setOnClickListener { finish() }
        } else {
            val done = store.completedToday(all)
            val next = Exercises.program.firstOrNull { it.code !in done }
            if (next == null) {
                btnNext.visibility = View.GONE
            } else {
                btnNext.visibility = View.VISIBLE
                btnNext.text = "Lanjut: ${next.nama}"
                btnNext.setIconResource(R.drawable.ic_play)
                btnNext.setOnClickListener {
                    startActivity(Intent(this, SetupActivity::class.java).putExtra("code", next.code))
                    finish()
                }
            }
            btnHome.text = "Kembali ke beranda"
            btnHome.setOnClickListener { finish() }
        }
    }

    companion object {
        const val EXTRA_SESSION_INDEX = "session_index"
        const val EXTRA_FROM_HISTORY = "from_history"
    }
}

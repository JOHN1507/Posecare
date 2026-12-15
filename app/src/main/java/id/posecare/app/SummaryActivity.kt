package id.posecare.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.util.Calendar

/** Ringkasan sesi: skor, repetisi, durasi, jangkauan gerak, simetri. */
class SummaryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_summary)
        val store = Store(this)
        val h = store.history()
        val r = h.lastOrNull() ?: run { finish(); return }
        val ex = Exercises.byCode(r.code)

        findViewById<TextView>(R.id.tvEx).text = "${r.code} · ${r.nama}"
        findViewById<TextView>(R.id.tvAvg).apply {
            text = "${r.avg}%"
            setTextColor(ContextCompat.getColor(this@SummaryActivity, if (r.avg >= 80) R.color.good else if (r.avg >= 60) R.color.amber else R.color.orange))
        }
        findViewById<TextView>(R.id.tvVerdict).text = when {
            r.avg >= 80 -> "Gerakan sudah mendekati pose acuan. Pertahankan!"
            r.avg >= 60 -> "Cukup baik. Perhatikan aba-aba saat latihan."
            else -> "Gerakan masih jauh dari acuan. Pelan-pelan saja."
        }
        val rom = if (r.romR != null) "${r.romL}° (kiri) / ${r.romR}° (kanan)" else "${r.romL}°"
        findViewById<TextView>(R.id.tvStats).text = buildString {
            append("Repetisi: ${r.reps}/${r.target}\n")
            append("Durasi: ${r.durSec / 60}:${"%02d".format(r.durSec % 60)} menit\n")
            append("Jangkauan gerak ${ex.sendi.lowercase()}: $rom\n")
            append("Simetri kiri–kanan: ${r.sym?.let { "$it%" } ?: "— (satu sisi)"}")
        }
        findViewById<BarsView>(R.id.bars).values = r.repScores
        findViewById<TextView>(R.id.tvAlert).text = "⚠  " + when {
            r.sym != null && r.sym < 80 -> "Jangkauan kedua lengan belum seimbang. Tunjukkan hasil ini ke fisioterapis."
            r.avg < 70 -> "${ex.sendi} belum mencapai rentang acuan. Fisioterapis dapat menyesuaikan program."
            else -> "Latihan berjalan baik. Tetap jaga badan tegak dan berlatih bersama pendamping."
        }

        val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
        val done = h.filter { it.date >= start }.map { it.code }.toSet()
        val next = Exercises.program.firstOrNull { it.code !in done }
        findViewById<MaterialButton>(R.id.btnNext).apply {
            visibility = if (next == null) View.GONE else View.VISIBLE
            setOnClickListener { startActivity(Intent(this@SummaryActivity, SetupActivity::class.java).putExtra("code", next!!.code)); finish() }
        }
        findViewById<MaterialButton>(R.id.btnHome).setOnClickListener { finish() }
    }
}

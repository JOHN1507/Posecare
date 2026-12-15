package id.posecare.app

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Calendar

class MainActivity : AppCompatActivity() {
    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = Store(this)
        findViewById<MaterialButton>(R.id.btnRiwayat).setOnClickListener { startActivity(Intent(this, HistoryActivity::class.java)) }
        findViewById<MaterialButton>(R.id.btnSetelan).setOnClickListener { showSettings() }
        if (!store.consent) showConsent()
    }

    override fun onResume() { super.onResume(); render() }

    private fun doneToday(): Set<String> {
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
        return store.history().filter { it.date >= c.timeInMillis }.map { it.code }.toSet()
    }

    private fun render() {
        findViewById<TextView>(R.id.tvGreet).text = if (store.name.isBlank()) "Selamat datang 👋" else "Halo, ${store.name} 👋"
        val done = doneToday()
        val list = findViewById<LinearLayout>(R.id.exList); list.removeAllViews()
        Exercises.program.forEach { ex ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_exercise, list, false)
            row.findViewById<ReferenceView>(R.id.fig).apply { this.ex = ex; staticPhase = 0.7f }
            row.findViewById<TextView>(R.id.tvNama).text = ex.nama
            row.findViewById<TextView>(R.id.tvInfo).text = "${ex.code} · ${ex.posisi} · HP dari ${ex.sudutHp.lowercase()}"
            row.findViewById<TextView>(R.id.tvStatus).text = if (ex.code in done) "✓ Hari ini" else "Mulai ›"
            row.setOnClickListener { openSetup(ex.code) }
            list.addView(row)
        }
        val h = store.history()
        findViewById<TextView>(R.id.tvSesi).text = h.size.toString()
        val week = h.filter { System.currentTimeMillis() - it.date < 7L * 86_400_000 }
        findViewById<TextView>(R.id.tvSkor).text = if (week.isEmpty()) "–" else "${week.map { it.avg }.average().toInt()}%"
        val next = Exercises.program.firstOrNull { it.code !in done }
        findViewById<MaterialButton>(R.id.btnMulai).apply {
            text = if (next == null) "✓ Program hari ini selesai" else "▶ Mulai: ${next.nama}"
            setOnClickListener { openSetup((next ?: Exercises.program[0]).code) }
        }
    }

    private fun openSetup(code: String) = startActivity(Intent(this, SetupActivity::class.java).putExtra("code", code))

    private fun showConsent() {
        val items = arrayOf(
            "Saya sudah diizinkan fisioterapis atau dokter untuk berlatih",
            "Pendamping hadir selama latihan (berdiri selalu dengan pegangan)",
            "Saya setuju skor latihan disimpan di HP ini. Video tidak disimpan maupun diunggah."
        )
        val checked = BooleanArray(items.size)
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("Sebelum mulai latihan")
            .setMultiChoiceItems(items, checked) { d, i, v ->
                checked[i] = v
                (d as androidx.appcompat.app.AlertDialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE).isEnabled = checked.all { it }
            }
            .setPositiveButton("Lanjut") { _, _ -> store.consent = true }
            .setNegativeButton("Keluar") { _, _ -> finish() }
            .setCancelable(false)
            .create()
        dlg.setOnShowListener { dlg.getButton(android.content.DialogInterface.BUTTON_POSITIVE).isEnabled = false }
        dlg.show()
    }

    private fun showSettings() {
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        val et = v.findViewById<EditText>(R.id.etName).apply { setText(store.name) }
        val tv = v.findViewById<TextView>(R.id.tvTau)
        val sb = v.findViewById<SeekBar>(R.id.sbTau)
        fun lab(t: Int) { tv.text = "Toleransi penilaian τ = $t°" }
        sb.progress = store.tau - 15; lab(store.tau)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = lab(p + 15)
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val rg = v.findViewById<RadioGroup>(R.id.rgReps)
        rg.check(when (store.targetReps) { 5 -> R.id.r5; 15 -> R.id.r15; else -> R.id.r10 })
        val sw = v.findViewById<MaterialSwitch>(R.id.swVoice).apply { isChecked = store.voice }
        MaterialAlertDialogBuilder(this).setTitle("Setelan").setView(v)
            .setPositiveButton("Simpan") { _, _ ->
                store.name = et.text.toString().trim(); store.tau = sb.progress + 15; store.voice = sw.isChecked
                store.targetReps = when (rg.checkedRadioButtonId) { R.id.r5 -> 5; R.id.r15 -> 15; else -> 10 }
                render()
            }
            .setNegativeButton("Batal", null).show()
    }
}

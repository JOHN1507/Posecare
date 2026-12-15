package id.posecare.app

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Riwayat sesi yang tersimpan di HP, bisa disalin untuk fisioterapis. */
class HistoryActivity : AppCompatActivity() {
    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        store = Store(this)
        findViewById<MaterialButton>(R.id.btnCopy).setOnClickListener {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("POSECARE", store.exportJson()))
            Toast.makeText(this, "Data disalin. Tempel di chat/email ke fisioterapis.", Toast.LENGTH_LONG).show()
        }
        findViewById<MaterialButton>(R.id.btnClear).setOnClickListener {
            MaterialAlertDialogBuilder(this).setTitle("Hapus semua riwayat?")
                .setMessage("Data yang dihapus tidak bisa dikembalikan.")
                .setPositiveButton("Hapus") { _, _ -> store.clear(); render() }
                .setNegativeButton("Batal", null).show()
        }
        render()
    }

    private fun render() {
        val list = findViewById<LinearLayout>(R.id.list); list.removeAllViews()
        val fmt = SimpleDateFormat("d MMM yyyy, HH.mm", Locale("id", "ID"))
        val h = store.history().reversed()
        if (h.isEmpty()) {
            list.addView(TextView(this).apply { text = "Belum ada latihan tersimpan."; textSize = 15f; setPadding(8, 24, 8, 24) })
            return
        }
        h.forEach { r ->
            list.addView(TextView(this).apply {
                text = "${r.code} · ${r.nama}   —   ${r.avg}%\n${fmt.format(Date(r.date))} · ${r.reps}/${r.target} repetisi" + if (r.stopped) " · dihentikan" else ""
                textSize = 15f; setPadding(8, 20, 8, 20)
                setTextColor(ContextCompat.getColor(this@HistoryActivity, R.color.ink))
            })
        }
    }
}

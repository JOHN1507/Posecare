package id.posecare.app

import android.content.Intent
import android.os.Bundle
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

/** Panduan penempatan HP sebelum latihan. */
class SetupActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        val store = Store(this)
        val ex = Exercises.byCode(intent.getStringExtra("code") ?: "U9")
        findViewById<ReferenceView>(R.id.fig).apply { this.ex = ex; staticPhase = 0.6f }
        findViewById<TextView>(R.id.tvEx).text = "Latihan: ${ex.code} · ${ex.nama}\nArah HP: " +
            if (ex.front) "Depan (HP menghadap wajah pasien)" else "Samping (HP di sisi tubuh yang dilatih)"
        val rg = findViewById<RadioGroup>(R.id.rgCam)
        rg.check(if (store.frontCamera) R.id.rbFront else R.id.rbBack)
        rg.setOnCheckedChangeListener { _, id -> store.frontCamera = id == R.id.rbFront }
        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener {
            startActivity(Intent(this, ExerciseActivity::class.java).putExtra("code", ex.code))
            finish()
        }
    }
}

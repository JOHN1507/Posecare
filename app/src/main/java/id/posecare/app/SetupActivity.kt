package id.posecare.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup

/** Panduan penempatan HP sebelum latihan dengan animasi pose hidup, pilih kamera, dan pilih sisi tubuh. */
class SetupActivity : AppCompatActivity() {
    private lateinit var fig: ReferenceView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        val store = Store(this)
        val ex = Exercises.byCode(intent.getStringExtra("code") ?: "U9")

        val hero = findViewById<View>(R.id.heroSetup)
        val footer = findViewById<View>(R.id.setupFooter)
        val baseTop = hero.paddingTop
        val baseBottom = footer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootSetup)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            hero.setPadding(hero.paddingLeft, baseTop + bars.top, hero.paddingRight, hero.paddingBottom)
            footer.setPadding(footer.paddingLeft, footer.paddingTop, footer.paddingRight, baseBottom + bars.bottom)
            insets
        }

        findViewById<ImageButton>(R.id.btnSetupBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvSetupTitle).text = "${ex.code} · ${ex.nama}"
        findViewById<TextView>(R.id.tvSetupOrient).text =
            if (ex.front) "Arah depan (hadap wajah) · Jarak ± 2 m"
            else "Arah samping (sisi yang dilatih) · Jarak ± 2 m"

        fig = findViewById<ReferenceView>(R.id.fig).apply {
            this.ex = ex
            darkMode = true
            showGuideArc = true
            staticPhase = -1f
            running = true
            restart()
        }

        val toggleCam = findViewById<MaterialButtonToggleGroup>(R.id.toggleCam)
        toggleCam.check(if (store.frontCamera) R.id.btnCamFront else R.id.btnCamBack)
        toggleCam.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) store.frontCamera = checkedId == R.id.btnCamFront
        }

        val sideWrap = findViewById<View>(R.id.sideGroupWrap)
        if (ex.both) {
            sideWrap.visibility = View.GONE
        } else {
            sideWrap.visibility = View.VISIBLE
            val toggleSide = findViewById<MaterialButtonToggleGroup>(R.id.toggleSide)
            toggleSide.check(
                when (store.preferredSide) {
                    "L" -> R.id.btnSideLeft
                    "R" -> R.id.btnSideRight
                    else -> R.id.btnSideAuto
                }
            )
            toggleSide.addOnButtonCheckedListener { _, checkedId, isChecked ->
                if (!isChecked) return@addOnButtonCheckedListener
                store.preferredSide = when (checkedId) {
                    R.id.btnSideLeft -> "L"
                    R.id.btnSideRight -> "R"
                    else -> "AUTO"
                }
            }
        }

        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener {
            startActivity(Intent(this, ExerciseActivity::class.java).putExtra("code", ex.code))
            finish()
        }
    }

    override fun onPause() {
        super.onPause()
        fig.pauseAnim()
    }

    override fun onResume() {
        super.onResume()
        fig.resumeAnim()
    }
}

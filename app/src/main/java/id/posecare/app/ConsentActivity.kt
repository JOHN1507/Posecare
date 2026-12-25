package id.posecare.app

import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

/**
 * Layar onboarding keselamatan layar penuh (menggantikan dialog pop-up).
 * Juga dapat dibuka ulang dalam mode tinjauan dari tab Setelan.
 */
class ConsentActivity : AppCompatActivity() {
    private lateinit var store: Store
    private var reviewOnly = false
    private val checked = booleanArrayOf(false, false, false)

    private lateinit var cards: List<View>
    private lateinit var boxes: List<View>
    private lateinit var icons: List<ImageView>
    private lateinit var tvProgress: TextView
    private lateinit var btnContinue: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_consent)
        store = Store(this)
        reviewOnly = intent.getBooleanExtra(EXTRA_REVIEW_ONLY, false)

        val hero = findViewById<View>(R.id.heroConsent)
        val footer = findViewById<View>(R.id.consentFooter)
        val baseTop = hero.paddingTop
        val baseBottom = footer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootConsent)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            hero.setPadding(hero.paddingLeft, baseTop + bars.top, hero.paddingRight, hero.paddingBottom)
            footer.setPadding(footer.paddingLeft, footer.paddingTop, footer.paddingRight, baseBottom + bars.bottom)
            insets
        }

        tvProgress = findViewById(R.id.tvConsentProgress)
        btnContinue = findViewById(R.id.btnConsentContinue)
        val btnExit = findViewById<MaterialButton>(R.id.btnConsentExit)

        cards = listOf(findViewById(R.id.cardCheck1), findViewById(R.id.cardCheck2), findViewById(R.id.cardCheck3))
        boxes = listOf(findViewById(R.id.boxCheck1), findViewById(R.id.boxCheck2), findViewById(R.id.boxCheck3))
        icons = listOf(findViewById(R.id.icCheck1), findViewById(R.id.icCheck2), findViewById(R.id.icCheck3))

        if (reviewOnly) {
            for (i in checked.indices) checked[i] = true
            btnContinue.text = "Kembali ke setelan"
            btnExit.visibility = View.GONE
        }

        cards.forEachIndexed { i, card ->
            card.setOnClickListener {
                if (!reviewOnly) {
                    checked[i] = !checked[i]
                    card.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    render()
                }
            }
        }

        btnContinue.setOnClickListener {
            if (!reviewOnly) {
                store.consent = true
                startActivity(Intent(this, MainActivity::class.java))
            }
            finish()
        }

        btnExit.setOnClickListener { finishAffinity() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (reviewOnly) finish() else finishAffinity()
            }
        })

        render()
    }

    private fun render() {
        val count = checked.count { it }
        tvProgress.text = if (count == 3) "Semua syarat terpenuhi (3/3)" else "$count dari 3 disetujui"
        btnContinue.isEnabled = count == 3
        btnContinue.alpha = if (count == 3) 1f else 0.45f

        for (i in checked.indices) {
            val isOn = checked[i]
            cards[i].setBackgroundResource(if (isOn) R.drawable.bg_card_active else R.drawable.bg_card)
            boxes[i].setBackgroundResource(if (isOn) R.drawable.bg_score else R.drawable.bg_code_tag)
            icons[i].visibility = if (isOn) View.VISIBLE else View.INVISIBLE
            boxes[i].background.mutate().setTint(
                ContextCompat.getColor(this, if (isOn) R.color.vital_mint else R.color.surface_subtle)
            )
        }
    }

    companion object {
        const val EXTRA_REVIEW_ONLY = "review_only"
    }
}

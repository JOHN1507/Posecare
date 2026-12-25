package id.posecare.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var store: Store
    private lateinit var tabHome: View
    private lateinit var tabHistory: View
    private lateinit var tabSettings: View
    private lateinit var bottomNav: BottomNavigationView

    private var activeFilter: String? = null // null = Semua, "U9", "U3", "L2"
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var bindingSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        if (!store.consent) {
            startActivity(Intent(this, ConsentActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        tabHome = findViewById(R.id.tabHome)
        tabHistory = findViewById(R.id.tabHistory)
        tabSettings = findViewById(R.id.tabSettings)
        bottomNav = findViewById(R.id.bottomNav)

        applySafeAreaInsets()
        setupBottomNav()
        setupHistoryActions()
        setupSettingsControls()

        tts = TextToSpeech(this, this)

        val initialTab = intent.getIntExtra(EXTRA_TAB, 0)
        bottomNav.selectedItemId = when (initialTab) {
            1 -> R.id.nav_history
            2 -> R.id.nav_settings
            else -> R.id.nav_home
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val tab = intent.getIntExtra(EXTRA_TAB, -1)
        if (tab == 1) bottomNav.selectedItemId = R.id.nav_history
        else if (tab == 2) bottomNav.selectedItemId = R.id.nav_settings
        else if (tab == 0) bottomNav.selectedItemId = R.id.nav_home
    }

    override fun onResume() {
        super.onResume()
        if (!store.consent) return
        renderHome()
        renderHistory()
        bindSettingsValues()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val r = tts?.setLanguage(Locale("id", "ID"))
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    private fun applySafeAreaInsets() {
        val heroes = listOf(
            findViewById<View>(R.id.heroHome),
            findViewById<View>(R.id.heroHistory),
            findViewById<View>(R.id.heroSettings)
        )
        val baseTops = heroes.map { it.paddingTop }
        val baseNavBottom = bottomNav.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootMain)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            heroes.forEachIndexed { i, v ->
                v.setPadding(v.paddingLeft, baseTops[i] + bars.top, v.paddingRight, v.paddingBottom)
            }
            bottomNav.setPadding(bottomNav.paddingLeft, bottomNav.paddingTop, bottomNav.paddingRight, baseNavBottom + bars.bottom)
            insets
        }
    }

    private fun setupBottomNav() {
        bottomNav.setOnItemSelectedListener { item ->
            tabHome.visibility = if (item.itemId == R.id.nav_home) View.VISIBLE else View.GONE
            tabHistory.visibility = if (item.itemId == R.id.nav_history) View.VISIBLE else View.GONE
            tabSettings.visibility = if (item.itemId == R.id.nav_settings) View.VISIBLE else View.GONE
            when (item.itemId) {
                R.id.nav_home -> renderHome()
                R.id.nav_history -> renderHistory()
                R.id.nav_settings -> bindSettingsValues()
            }
            true
        }
    }

    private fun renderHome() {
        val all = store.history()
        val done = store.completedToday(all)
        val partial = store.partialToday(all)

        findViewById<TextView>(R.id.tvGreet).text =
            if (store.name.isBlank()) "Selamat datang" else "Halo, ${store.name}"
        findViewById<TextView>(R.id.tvTotalSesiPill).text = "${all.size} sesi"

        val remaining = Exercises.program.size - done.size
        findViewById<TextView>(R.id.tvHeroSub).text = when {
            remaining == 0 -> "Seluruh target hari ini sudah selesai."
            done.isEmpty() -> "Siap memulai 3 gerakan program hari ini."
            else -> "$remaining gerakan tersisa bersama pendamping."
        }

        val week = all.filter { System.currentTimeMillis() - it.date < 7L * 86_400_000 }
        findViewById<TextView>(R.id.tvWeekScorePill).text =
            if (week.isEmpty()) "Skor 7 hari: —" else "Skor 7 hari: ${week.map { it.avg }.average().toInt()}%"

        val ring = findViewById<ArcGaugeView>(R.id.ringDaily)
        ring.fullCircle = true
        ring.strokeDp = 8f
        ring.centerTextSizeSp = 21f
        ring.centerText = "${done.size}/${Exercises.program.size}"
        ring.subText = ""
        ring.fillColor = ContextCompat.getColor(this, R.color.vital_mint_bright)
        ring.animateTo(done.size.toFloat() / Exercises.program.size, 520L)

        val next = Exercises.program.firstOrNull { it.code !in done }
        findViewById<MaterialButton>(R.id.btnMulai).apply {
            text = if (next == null) "Ulangi program latihan" else "Lanjut: ${next.nama}"
            setOnClickListener { openSetup((next ?: Exercises.program.first()).code) }
        }

        val list = findViewById<LinearLayout>(R.id.exList)
        list.removeAllViews()
        Exercises.program.forEach { ex ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_exercise, list, false)
            val isDone = ex.code in done
            val isPartial = ex.code in partial
            val isNext = next != null && next.code == ex.code

            row.setBackgroundResource(if (isNext) R.drawable.bg_card_active else R.drawable.bg_card)
            row.findViewById<ReferenceView>(R.id.fig).apply {
                this.ex = ex
                darkMode = false
                staticPhase = 0.68f
            }
            row.findViewById<TextView>(R.id.tvCode).text = ex.code
            row.findViewById<TextView>(R.id.tvNama).text = ex.nama
            row.findViewById<TextView>(R.id.tvTagPos).text = ex.posisi
            row.findViewById<TextView>(R.id.tvTagCam).text = "HP ${ex.sudutHp.lowercase()}"

            val tvStatus = row.findViewById<TextView>(R.id.tvStatus)
            val ivChevron = row.findViewById<ImageView>(R.id.ivChevron)
            when {
                isDone -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = "Selesai"
                    tvStatus.setBackgroundResource(R.drawable.bg_badge_mint)
                    tvStatus.setTextColor(ContextCompat.getColor(this, R.color.vital_mint_dark))
                    ivChevron.visibility = View.GONE
                }
                isPartial -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = "Sebagian"
                    tvStatus.setBackgroundResource(R.drawable.bg_badge_amber)
                    tvStatus.setTextColor(ContextCompat.getColor(this, R.color.amber_warn))
                    ivChevron.visibility = View.GONE
                }
                isNext -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = "Berikutnya"
                    tvStatus.setBackgroundResource(R.drawable.bg_badge_cobalt)
                    tvStatus.setTextColor(ContextCompat.getColor(this, R.color.white))
                    ivChevron.visibility = View.GONE
                }
                else -> {
                    tvStatus.visibility = View.GONE
                    ivChevron.visibility = View.VISIBLE
                }
            }
            row.setOnClickListener { openSetup(ex.code) }
            list.addView(row)
        }
    }

    private fun setupHistoryActions() {
        findViewById<ChipGroup>(R.id.chipFilterGroup).setOnCheckedStateChangeListener { _, checkedIds ->
            activeFilter = when (checkedIds.firstOrNull()) {
                R.id.chipU9 -> "U9"
                R.id.chipU3 -> "U3"
                R.id.chipL2 -> "L2"
                else -> null
            }
            renderHistory()
        }

        findViewById<MaterialButton>(R.id.btnEmptyStart).setOnClickListener {
            openSetup(Exercises.program.first().code)
        }

        findViewById<MaterialButton>(R.id.btnShareReport).setOnClickListener {
            val report = store.formatReportText()
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Laporan Latihan POSECARE")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            startActivity(Intent.createChooser(send, "Bagikan laporan ke fisioterapis"))
        }

        findViewById<MaterialButton>(R.id.btnCopyJson).setOnClickListener {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("POSECARE JSON", store.exportJson()))
            Snackbar.make(findViewById(R.id.rootMain), "Data JSON disalin ke papan klip.", Snackbar.LENGTH_SHORT).show()
        }

        findViewById<MaterialButton>(R.id.btnClearHist).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Hapus semua riwayat?")
                .setMessage("Seluruh sesi yang tersimpan di HP ini akan dihapus permanen dan tidak bisa dikembalikan.")
                .setPositiveButton("Hapus") { _, _ ->
                    store.clear()
                    renderHome()
                    renderHistory()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun renderHistory() {
        val all = store.history()
        findViewById<TextView>(R.id.tvHistTotal).text = all.size.toString()
        findViewById<TextView>(R.id.tvHistAvg).text =
            if (all.isEmpty()) "—" else "${all.map { it.avg }.average().toInt()}%"

        // Pasangkan setiap sesi dengan indeks aslinya di Store agar ketuk item membuka sesi yang tepat
        val indexed = all.mapIndexed { idx, session -> idx to session }
        val filtered = if (activeFilter == null) indexed else indexed.filter { it.second.code == activeFilter }

        val trend = findViewById<TrendChartView>(R.id.trendChart)
        val last7 = filtered.takeLast(7)
        val shortDate = SimpleDateFormat("d/M", Locale("id", "ID"))
        trend.points = last7.mapIndexed { i, (_, s) ->
            val lbl = if (last7.size <= 5) shortDate.format(Date(s.date)) else "S${i + 1}"
            lbl to s.avg
        }

        val list = findViewById<LinearLayout>(R.id.histList)
        val empty = findViewById<View>(R.id.histEmpty)
        val actions = findViewById<View>(R.id.histActions)
        list.removeAllViews()

        actions.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
        if (filtered.isEmpty()) {
            empty.visibility = View.VISIBLE
            return
        }
        empty.visibility = View.GONE

        val fmt = SimpleDateFormat("d MMM yyyy, HH.mm", Locale("id", "ID"))
        filtered.reversed().forEach { (origIdx, r) ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_history, list, false)
            row.findViewById<TextView>(R.id.tvHistCode).text = r.code
            row.findViewById<TextView>(R.id.tvHistName).text = r.nama

            val sidePart = if (r.side != null && r.side != "B") " · ${r.sideLabel()}" else ""
            val stopPart = if (r.stopped) " · Dihentikan" else ""
            row.findViewById<TextView>(R.id.tvHistMeta).text =
                "${fmt.format(Date(r.date))} · ${r.reps}/${r.target} rep$sidePart$stopPart"

            val tvScore = row.findViewById<TextView>(R.id.tvHistScore)
            tvScore.text = "${r.avg}%"
            when {
                r.avg >= 80 -> {
                    tvScore.setBackgroundResource(R.drawable.bg_badge_mint)
                    tvScore.setTextColor(ContextCompat.getColor(this, R.color.vital_mint_dark))
                }
                r.avg >= 60 -> {
                    tvScore.setBackgroundResource(R.drawable.bg_badge_amber)
                    tvScore.setTextColor(ContextCompat.getColor(this, R.color.amber_warn))
                }
                else -> {
                    tvScore.setBackgroundResource(R.drawable.bg_code_tag)
                    tvScore.setTextColor(ContextCompat.getColor(this, R.color.vivid_coral))
                }
            }

            row.setOnClickListener {
                startActivity(
                    Intent(this, SummaryActivity::class.java)
                        .putExtra(SummaryActivity.EXTRA_SESSION_INDEX, origIdx)
                        .putExtra(SummaryActivity.EXTRA_FROM_HISTORY, true)
                )
            }
            list.addView(row)
        }
    }

    private fun setupSettingsControls() {
        val etName = findViewById<TextInputEditText>(R.id.etSetName)
        findViewById<MaterialButton>(R.id.btnSaveName).setOnClickListener {
            store.name = etName.text?.toString()?.trim().orEmpty()
            renderHome()
            Snackbar.make(findViewById(R.id.rootMain), "Nama pasien disimpan.", Snackbar.LENGTH_SHORT).show()
        }

        val slider = findViewById<Slider>(R.id.sliderTau)
        val tvTau = findViewById<TextView>(R.id.tvSetTauVal)
        slider.addOnChangeListener { _, value, fromUser ->
            val v = value.toInt()
            tvTau.text = formatTauBadge(v)
            if (fromUser && !bindingSettings) store.tau = v
        }

        findViewById<MaterialButtonToggleGroup>(R.id.toggleReps).addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || bindingSettings) return@addOnButtonCheckedListener
            store.targetReps = when (checkedId) {
                R.id.btnRep5 -> 5
                R.id.btnRep15 -> 15
                else -> 10
            }
        }

        findViewById<MaterialSwitch>(R.id.swSetVoice).setOnCheckedChangeListener { _, isChecked ->
            if (!bindingSettings) store.voice = isChecked
        }

        findViewById<MaterialButton>(R.id.btnTestVoice).setOnClickListener {
            if (!ttsReady) {
                Toast.makeText(this, "Suara Bahasa Indonesia belum terpasang di setelan Text-to-Speech HP.", Toast.LENGTH_LONG).show()
            } else {
                tts?.speak("Halo, suara aba-aba POSECARE siap mendampingi latihan Anda.", TextToSpeech.QUEUE_FLUSH, null, "test")
            }
        }

        findViewById<MaterialButtonToggleGroup>(R.id.toggleSetCam).addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || bindingSettings) return@addOnButtonCheckedListener
            store.frontCamera = checkedId == R.id.btnSetCamFront
        }

        findViewById<MaterialButtonToggleGroup>(R.id.toggleSetSide).addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || bindingSettings) return@addOnButtonCheckedListener
            store.preferredSide = when (checkedId) {
                R.id.btnSetSideLeft -> "L"
                R.id.btnSetSideRight -> "R"
                else -> "AUTO"
            }
        }

        findViewById<MaterialButton>(R.id.btnReviewSafety).setOnClickListener {
            startActivity(Intent(this, ConsentActivity::class.java).putExtra(ConsentActivity.EXTRA_REVIEW_ONLY, true))
        }
    }

    private fun bindSettingsValues() {
        bindingSettings = true
        findViewById<TextInputEditText>(R.id.etSetName).setText(store.name)
        val t = store.tau
        findViewById<Slider>(R.id.sliderTau).value = t.toFloat()
        findViewById<TextView>(R.id.tvSetTauVal).text = formatTauBadge(t)

        findViewById<MaterialButtonToggleGroup>(R.id.toggleReps).check(
            when (store.targetReps) {
                5 -> R.id.btnRep5
                15 -> R.id.btnRep15
                else -> R.id.btnRep10
            }
        )
        findViewById<MaterialSwitch>(R.id.swSetVoice).isChecked = store.voice
        findViewById<MaterialButtonToggleGroup>(R.id.toggleSetCam).check(
            if (store.frontCamera) R.id.btnSetCamFront else R.id.btnSetCamBack
        )
        findViewById<MaterialButtonToggleGroup>(R.id.toggleSetSide).check(
            when (store.preferredSide) {
                "L" -> R.id.btnSetSideLeft
                "R" -> R.id.btnSetSideRight
                else -> R.id.btnSetSideAuto
            }
        )
        bindingSettings = false
    }

    private fun formatTauBadge(tau: Int): String {
        val level = when {
            tau <= 25 -> "Ketat"
            tau <= 40 -> "Standar"
            else -> "Longgar"
        }
        return "$tau° · $level"
    }

    private fun openSetup(code: String) {
        startActivity(Intent(this, SetupActivity::class.java).putExtra("code", code))
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}

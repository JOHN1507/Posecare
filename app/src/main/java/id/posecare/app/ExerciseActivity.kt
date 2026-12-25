package id.posecare.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Layar latihan penuh: kamera CameraX + deteksi pose MediaPipe + HUD optik kontras tinggi
 * + sinkronisasi pose acuan saat Jeda/Lanjut + aba-aba suara Bahasa Indonesia.
 */
class ExerciseActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private enum class Phase { LOADING, CHECK, COUNTDOWN, RUN, DONE, ERROR }

    private lateinit var store: Store
    private lateinit var ex: ExDef
    private lateinit var scorer: Scorer
    private lateinit var helper: PoseHelper
    private lateinit var executor: ExecutorService
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var voiceEnabled = true
    private var announcedCheck = false

    private lateinit var preview: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var ref: ReferenceView
    private lateinit var tvHudTitle: TextView
    private lateinit var tvReps: TextView
    private lateinit var pbReps: ProgressBar
    private lateinit var tvScore: TextView
    private lateinit var tvScoreVerdict: TextView
    private lateinit var scoreBox: View
    private lateinit var tvRefPhase: TextView
    private lateinit var tvCue: TextView
    private lateinit var cueIconWrap: View
    private lateinit var ivCueIcon: ImageView
    private lateinit var overlayPanel: View
    private lateinit var calibRing: ArcGaugeView
    private lateinit var tvCountdownBig: TextView
    private lateinit var tvOverlay: TextView
    private lateinit var btnOverlayBack: MaterialButton
    private lateinit var btnPause: MaterialButton
    private lateinit var btnMute: ImageButton

    @Volatile
    private var phase = Phase.LOADING
    private var okSince = 0L
    private var lostSince = 0L
    private var lostCue = false
    private var runStart = 0L
    private var pausedTotal = 0L
    private var pausedAt = 0L
    private var paused = false
    private var front = true
    private val ui = Handler(Looper.getMainLooper())

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera()
        else {
            Toast.makeText(this, "Izin kamera diperlukan untuk latihan.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_exercise)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        store = Store(this)
        ex = Exercises.byCode(intent.getStringExtra("code") ?: "U9")
        scorer = Scorer(ex, store.tau.toFloat(), store.targetReps, store.preferredSideChar())
        front = store.frontCamera
        voiceEnabled = store.voice

        bindViews()
        applySafeAreaInsets()

        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        ref.ex = ex
        ref.darkMode = true
        ref.showGuideArc = true
        ref.running = false
        ref.externalTimeSec = 0f

        tvHudTitle.text = "${ex.code} · ${scorer.sideLabel()}"
        tvReps.text = "0/${scorer.target}"
        pbReps.progress = 0
        updateMuteButton()

        calibRing.fullCircle = true
        calibRing.strokeDp = 8f
        calibRing.centerTextSizeSp = 22f
        calibRing.fillColor = ContextCompat.getColor(this, R.color.vital_mint_bright)

        findViewById<ImageButton>(R.id.btnClose).setOnClickListener { confirmExit() }
        findViewById<ImageButton>(R.id.btnFlipCam).setOnClickListener {
            front = !front
            store.frontCamera = front
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            startCamera()
        }
        btnMute.setOnClickListener {
            voiceEnabled = !voiceEnabled
            updateMuteButton()
            if (!voiceEnabled) tts?.stop()
        }
        btnPause.setOnClickListener { togglePause() }
        findViewById<MaterialButton>(R.id.btnStop).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (scorer.reps > 0) finishSession(stopped = true)
            else {
                speak("Latihan dihentikan.")
                finish()
            }
        }
        btnOverlayBack.setOnClickListener { finish() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmExit()
        })

        tts = TextToSpeech(this, this)
        executor = Executors.newSingleThreadExecutor()
        helper = PoseHelper(this, ::onPose) { msg ->
            runOnUiThread { showErrorState(msg) }
        }
        showLoadingOverlay("Memuat model deteksi pose…")
        executor.execute {
            val ok = helper.setup()
            if (ok) {
                phase = Phase.CHECK
                runOnUiThread {
                    if (!announcedCheck && !isFinishing) {
                        announcedCheck = true
                        speak("Posisikan seluruh tubuh di depan kamera.")
                    }
                }
            } else {
                phase = Phase.ERROR
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun bindViews() {
        preview = findViewById(R.id.preview)
        overlay = findViewById(R.id.overlay)
        ref = findViewById(R.id.ref)
        tvHudTitle = findViewById(R.id.tvHudTitle)
        tvReps = findViewById(R.id.tvReps)
        pbReps = findViewById(R.id.pbReps)
        tvScore = findViewById(R.id.tvScore)
        tvScoreVerdict = findViewById(R.id.tvScoreVerdict)
        scoreBox = findViewById(R.id.scoreBox)
        tvRefPhase = findViewById(R.id.tvRefPhase)
        tvCue = findViewById(R.id.tvCue)
        cueIconWrap = findViewById(R.id.cueIconWrap)
        ivCueIcon = findViewById(R.id.ivCueIcon)
        overlayPanel = findViewById(R.id.overlayPanel)
        calibRing = findViewById(R.id.calibRing)
        tvCountdownBig = findViewById(R.id.tvCountdownBig)
        tvOverlay = findViewById(R.id.tvOverlay)
        btnOverlayBack = findViewById(R.id.btnOverlayBack)
        btnPause = findViewById(R.id.btnPause)
        btnMute = findViewById(R.id.btnMute)
    }

    private fun applySafeAreaInsets() {
        val topBar = findViewById<View>(R.id.hudTopBar)
        val dock = findViewById<View>(R.id.controlDock)
        val baseTop = topBar.paddingTop
        val baseBottom = dock.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootExercise)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.setPadding(topBar.paddingLeft, baseTop + bars.top, topBar.paddingRight, topBar.paddingBottom)
            dock.setPadding(dock.paddingLeft, dock.paddingTop, dock.paddingRight, baseBottom + bars.bottom)
            insets
        }
    }

    private fun updateMuteButton() {
        btnMute.setImageResource(if (voiceEnabled) R.drawable.ic_volume_on else R.drawable.ic_volume_off)
        btnMute.alpha = if (voiceEnabled) 1f else 0.55f
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val r = tts?.setLanguage(Locale("id", "ID"))
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            if (ttsReady && phase == Phase.CHECK && !announcedCheck) {
                announcedCheck = true
                speak("Posisikan seluruh tubuh di depan kamera.")
            }
        }
    }

    private fun speak(t: String) {
        if (ttsReady && voiceEnabled) tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "cue")
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isFinishing || isDestroyed) return@addListener
            val provider = future.get()
            val rs = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
            val prev = Preview.Builder()
                .setResolutionSelector(rs)
                .build()
                .also { it.setSurfaceProvider(preview.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(rs)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
                if (phase == Phase.LOADING || phase == Phase.ERROR || phase == Phase.DONE || paused) {
                    proxy.close()
                } else {
                    helper.detect(proxy)
                }
            }
            val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, prev, analysis)
            } catch (e: Exception) {
                showErrorState("Kamera tidak dapat dibuka: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    /** Dipanggil dari thread MediaPipe untuk setiap hasil deteksi. */
    private fun onPose(lm: List<Pt>?, w: Int, h: Int) {
        runOnUiThread {
            if (phase == Phase.DONE || phase == Phase.ERROR || isFinishing) return@runOnUiThread
            val hi = if (ex.both) intArrayOf(11, 12) else intArrayOf((if (scorer.side == 'R') ex.right else ex.left)[1])
            when (phase) {
                Phase.CHECK -> {
                    overlay.set(lm, w, h, front, hi, emptyMap())
                    if (lm != null) {
                        scorer.chooseSide(lm)
                        tvHudTitle.text = "${ex.code} · ${scorer.sideLabel()}"
                    }
                    val need = scorer.need()
                    val seen = if (lm == null) 0 else need.count { lm[it].v > 0.6f }
                    overlayPanel.visibility = View.VISIBLE
                    calibRing.visibility = View.VISIBLE
                    tvCountdownBig.visibility = View.GONE
                    btnOverlayBack.visibility = View.GONE
                    calibRing.progress = seen.toFloat() / need.size
                    calibRing.centerText = "$seen/${need.size}"
                    calibRing.subText = "Sendi"
                    if (seen == need.size) {
                        tvOverlay.text = "Semua sendi terlihat.\nTahan posisi sebentar…"
                        if (okSince == 0L) okSince = SystemClock.elapsedRealtime()
                        if (SystemClock.elapsedRealtime() - okSince > 1000) countdown()
                    } else {
                        okSince = 0L
                        tvOverlay.text = "Mencari titik sendi…\nPastikan seluruh tubuh masuk kamera."
                    }
                }
                Phase.RUN -> step(lm, w, h, hi)
                else -> overlay.set(lm, w, h, front, hi, emptyMap())
            }
        }
    }

    private fun countdown() {
        phase = Phase.COUNTDOWN
        speak("Posisi sudah tepat. Tiga, dua, satu, mulai.")
        var n = 3
        val tick = object : Runnable {
            override fun run() {
                if (isFinishing || phase != Phase.COUNTDOWN) return
                if (n > 0) {
                    overlayPanel.visibility = View.VISIBLE
                    calibRing.visibility = View.GONE
                    btnOverlayBack.visibility = View.GONE
                    tvCountdownBig.visibility = View.VISIBLE
                    tvCountdownBig.text = n.toString()
                    tvOverlay.text = "Bersiap mengikuti pose acuan"
                    n--
                    ui.postDelayed(this, 900)
                } else {
                    overlayPanel.visibility = View.GONE
                    phase = Phase.RUN
                    runStart = SystemClock.elapsedRealtime()
                    pausedTotal = 0L
                    ref.externalTimeSec = 0f
                    tvRefPhase.text = scorer.phaseCue(0f)
                }
            }
        }
        ui.post(tick)
    }

    private fun elapsed(): Float =
        maxOf(0L, SystemClock.elapsedRealtime() - runStart - pausedTotal) / 1000f

    private fun step(lm: List<Pt>?, w: Int, h: Int, hi: IntArray) {
        if (paused) return
        val t = elapsed()
        // Sinkronisasi penuh pose acuan dengan waktu sesi (tidak melompat saat Jeda/Lanjut)
        ref.externalTimeSec = t
        tvRefPhase.text = scorer.phaseCue(t)

        if (scorer.visible(lm)) {
            lostSince = 0L
            if (lostCue) {
                lostCue = false
                setCue("Bagus, lanjutkan gerakan.", 1)
            }
            val cue = scorer.onFrame(lm!!, t)
            val a = scorer.lastAngles!!
            val labels = if (ex.both) mapOf(11 to a[0], 12 to a[1]) else mapOf(hi[0] to a[0])
            overlay.set(lm, w, h, front, hi, labels)
            if (cue != null) {
                tvReps.text = "${scorer.reps}/${scorer.target}"
                pbReps.progress = (scorer.reps * 100 / scorer.target).coerceIn(0, 100)
                tvReps.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                setCue(cue.text, cue.kind)
                if (scorer.reps >= scorer.target) {
                    finishSession(stopped = false)
                    return
                }
                speak(cue.text)
            }
        } else {
            overlay.set(lm, w, h, front, hi, emptyMap())
            if (lostSince == 0L) lostSince = SystemClock.elapsedRealtime()
            if (!lostCue && SystemClock.elapsedRealtime() - lostSince > 700) {
                lostCue = true
                setCue("Tubuh belum terlihat penuh. Mundur sedikit.", 2)
                speak("Mundur sedikit, tubuh belum terlihat.")
            }
        }

        val sc = scorer.display.toInt()
        tvScore.text = "$sc%"
        val (colorRes, verdict) = when {
            sc >= 80 -> R.color.vital_mint to "Bagus"
            sc >= 60 -> R.color.amber_warn to "Cukup"
            else -> R.color.vivid_coral to "Perbaiki"
        }
        tvScoreVerdict.text = verdict
        (scoreBox.background.mutate() as? GradientDrawable)?.setColor(ContextCompat.getColor(this, colorRes))
    }

    private fun setCue(text: String, kind: Int) {
        tvCue.text = text
        val (bgRes, icRes, tintRes) = when (kind) {
            1 -> Triple(R.drawable.bg_badge_mint, R.drawable.ic_check, R.color.vital_mint_dark)
            2 -> Triple(R.drawable.bg_badge_amber, R.drawable.ic_alert, R.color.vivid_coral)
            else -> Triple(R.drawable.bg_thumb_stage, R.drawable.ic_volume_on, R.color.primary_cobalt)
        }
        cueIconWrap.setBackgroundResource(bgRes)
        ivCueIcon.setImageResource(icRes)
        ivCueIcon.setColorFilter(ContextCompat.getColor(this, tintRes))
    }

    private fun togglePause() {
        if (phase != Phase.RUN) return
        paused = !paused
        btnPause.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if (paused) {
            pausedAt = SystemClock.elapsedRealtime()
            btnPause.text = "Lanjut"
            btnPause.setIconResource(R.drawable.ic_play)
            setCue("Latihan dijeda. Istirahat sebentar.", 0)
            speak("Istirahat dulu.")
        } else {
            pausedTotal += SystemClock.elapsedRealtime() - pausedAt
            btnPause.text = "Jeda"
            btnPause.setIconResource(R.drawable.ic_pause)
            setCue("Lanjutkan gerakan mengikuti acuan.", 1)
        }
    }

    private fun confirmExit() {
        if (phase != Phase.RUN || scorer.reps == 0) {
            finish()
            return
        }
        val wasPaused = paused
        if (!wasPaused) togglePause()
        MaterialAlertDialogBuilder(this)
            .setTitle("Akhiri latihan sekarang?")
            .setMessage("Kamu sudah menyelesaikan ${scorer.reps} dari ${scorer.target} repetisi. Hasil sementara dapat disimpan ke riwayat.")
            .setPositiveButton("Simpan & akhiri") { _, _ -> finishSession(stopped = true) }
            .setNegativeButton("Lanjutkan latihan") { _, _ -> if (!wasPaused && paused) togglePause() }
            .setNeutralButton("Keluar tanpa simpan") { _, _ -> finish() }
            .show()
    }

    private fun showLoadingOverlay(text: String) {
        overlayPanel.visibility = View.VISIBLE
        calibRing.visibility = View.VISIBLE
        calibRing.progress = 0.25f
        calibRing.centerText = "…"
        calibRing.subText = ""
        tvCountdownBig.visibility = View.GONE
        btnOverlayBack.visibility = View.GONE
        tvOverlay.text = text
    }

    private fun showErrorState(msg: String) {
        phase = Phase.ERROR
        overlayPanel.visibility = View.VISIBLE
        calibRing.visibility = View.GONE
        tvCountdownBig.visibility = View.GONE
        tvOverlay.text = msg
        btnOverlayBack.visibility = View.VISIBLE
    }

    private fun finishSession(stopped: Boolean) {
        if (phase == Phase.DONE) return
        phase = Phase.DONE
        val r = scorer.result(elapsed().toInt(), stopped)
        store.add(r)
        speak(if (stopped) "Latihan dihentikan. Istirahat dulu." else "Latihan selesai. Kerja bagus.")
        ui.postDelayed({
            startActivity(Intent(this, SummaryActivity::class.java))
            finish()
        }, 850)
    }

    override fun onPause() {
        super.onPause()
        if (phase == Phase.RUN && !paused) togglePause()
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        executor.execute { helper.close() }
        executor.shutdown()
        tts?.shutdown()
    }
}

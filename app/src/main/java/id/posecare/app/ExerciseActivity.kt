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
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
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
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Layar latihan: kamera + deteksi pose MediaPipe + skor real-time + hitung repetisi + aba-aba suara.
 * Alur: cek posisi (semua sendi terlihat ±1 dtk) → hitung mundur → latihan → ringkasan.
 */
class ExerciseActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private enum class Phase { LOADING, CHECK, COUNTDOWN, RUN, DONE }

    private lateinit var store: Store
    private lateinit var ex: ExDef
    private lateinit var scorer: Scorer
    private lateinit var helper: PoseHelper
    private lateinit var executor: ExecutorService
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private lateinit var preview: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var ref: ReferenceView
    private lateinit var tvReps: TextView
    private lateinit var tvScore: TextView
    private lateinit var tvCue: TextView
    private lateinit var tvOverlay: TextView
    private lateinit var scoreBox: View

    @Volatile private var phase = Phase.LOADING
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
        if (ok) startCamera() else { Toast.makeText(this, "Izin kamera diperlukan untuk latihan.", Toast.LENGTH_LONG).show(); finish() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_exercise)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = Store(this)
        ex = Exercises.byCode(intent.getStringExtra("code") ?: "U9")
        scorer = Scorer(ex, store.tau.toFloat(), store.targetReps)
        front = store.frontCamera

        preview = findViewById(R.id.preview); overlay = findViewById(R.id.overlay); ref = findViewById(R.id.ref)
        tvReps = findViewById(R.id.tvReps); tvScore = findViewById(R.id.tvScore); tvCue = findViewById(R.id.tvCue)
        tvOverlay = findViewById(R.id.tvOverlay); scoreBox = findViewById(R.id.scoreBox)
        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        ref.ex = ex; ref.running = false
        tvReps.text = "0/${scorer.target}"

        findViewById<MaterialButton>(R.id.btnPause).setOnClickListener { togglePause(it as MaterialButton) }
        findViewById<MaterialButton>(R.id.btnStop).setOnClickListener {
            if (scorer.reps > 0) finishSession(stopped = true) else { speak("Latihan dihentikan."); finish() }
        }

        if (store.voice) tts = TextToSpeech(this, this)
        executor = Executors.newSingleThreadExecutor()
        helper = PoseHelper(this, ::onPose) { msg -> runOnUiThread { tvOverlay.visibility = View.VISIBLE; tvOverlay.text = msg } }
        showOverlay("Memuat model deteksi pose…")
        executor.execute { helper.setup(); phase = Phase.CHECK }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else askCamera.launch(Manifest.permission.CAMERA)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val r = tts?.setLanguage(Locale("id", "ID"))
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    private fun speak(t: String) { if (ttsReady && store.voice) tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "cue") }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val rs = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
            val prev = Preview.Builder().setResolutionSelector(rs).build().also { it.setSurfaceProvider(preview.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(rs)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(executor) { proxy -> if (phase == Phase.LOADING || paused) proxy.close() else helper.detect(proxy) }
            val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, prev, analysis)
            } catch (e: Exception) {
                showOverlay("Kamera tidak bisa dibuka: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    /** Dipanggil dari thread MediaPipe untuk setiap hasil deteksi. */
    private fun onPose(lm: List<Pt>?, w: Int, h: Int) {
        runOnUiThread {
            if (phase == Phase.DONE) return@runOnUiThread
            val hi = if (ex.both) intArrayOf(11, 12) else intArrayOf((if (scorer.side == 'R') ex.right else ex.left)[1])
            when (phase) {
                Phase.CHECK -> {
                    overlay.set(lm, w, h, front, hi, emptyMap())
                    if (lm != null) scorer.chooseSide(lm)
                    val need = scorer.need()
                    val seen = if (lm == null) 0 else need.count { lm[it].v > 0.6f }
                    if (seen == need.size) {
                        showOverlay("✓ Semua sendi terlihat. Tahan posisi…")
                        if (okSince == 0L) okSince = SystemClock.elapsedRealtime()
                        if (SystemClock.elapsedRealtime() - okSince > 1000) countdown()
                    } else {
                        okSince = 0L
                        showOverlay("Mencari titik sendi… $seen/${need.size}\nPastikan seluruh tubuh masuk kamera.")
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
                if (isFinishing) return
                if (n > 0) { showOverlay(n.toString(), big = true); n--; ui.postDelayed(this, 900) }
                else {
                    tvOverlay.visibility = View.GONE
                    phase = Phase.RUN; runStart = SystemClock.elapsedRealtime(); pausedTotal = 0
                    ref.running = true; ref.restart()
                }
            }
        }
        ui.post(tick)
    }

    private fun elapsed() = (SystemClock.elapsedRealtime() - runStart - pausedTotal) / 1000f

    private fun step(lm: List<Pt>?, w: Int, h: Int, hi: IntArray) {
        if (paused) return
        val t = elapsed()
        if (scorer.visible(lm)) {
            lostSince = 0L
            if (lostCue) { lostCue = false; setCue("Bagus, lanjutkan gerakan.", 1) }
            val cue = scorer.onFrame(lm!!, t)
            val a = scorer.lastAngles!!
            val labels = if (ex.both) mapOf(11 to a[0], 12 to a[1]) else mapOf(hi[0] to a[0])
            overlay.set(lm, w, h, front, hi, labels)
            if (cue != null) {
                tvReps.text = "${scorer.reps}/${scorer.target}"
                setCue(cue.text, cue.kind)
                if (scorer.reps >= scorer.target) { finishSession(stopped = false); return }
                speak(cue.text)
            }
        } else {
            overlay.set(lm, w, h, front, hi, emptyMap())
            if (lostSince == 0L) lostSince = SystemClock.elapsedRealtime()
            if (!lostCue && SystemClock.elapsedRealtime() - lostSince > 700) {
                lostCue = true; setCue("Seluruh tubuh belum terlihat kamera. Mundur sedikit.", 2); speak("Mundur sedikit, tubuh belum terlihat.")
            }
        }
        val sc = scorer.display.toInt()
        tvScore.text = "$sc%"
        (scoreBox.background.mutate() as? GradientDrawable)?.setColor(
            ContextCompat.getColor(this, if (sc >= 80) R.color.good else if (sc >= 60) R.color.amber else R.color.orange))
    }

    private fun setCue(t: String, kind: Int) {
        val icon = when (kind) { 1 -> "✓  "; 2 -> "⚠  "; else -> "♪  " }
        tvCue.text = icon + t
    }

    private fun togglePause(b: MaterialButton) {
        if (phase != Phase.RUN) return
        paused = !paused
        if (paused) { pausedAt = SystemClock.elapsedRealtime(); ref.running = false; b.text = "▶ Lanjut"; speak("Istirahat dulu.") }
        else { pausedTotal += SystemClock.elapsedRealtime() - pausedAt; ref.running = true; ref.invalidate(); b.text = "❚❚ Jeda" }
    }

    private fun showOverlay(text: String, big: Boolean = false) {
        tvOverlay.visibility = View.VISIBLE; tvOverlay.text = text; tvOverlay.textSize = if (big) 96f else 20f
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
        }, 900)
    }

    override fun onPause() {
        super.onPause()
        if (phase == Phase.RUN && !paused) togglePause(findViewById(R.id.btnPause))
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        executor.execute { helper.close() }
        executor.shutdown()
        tts?.shutdown()
    }
}

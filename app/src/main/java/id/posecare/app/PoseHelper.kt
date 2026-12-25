package id.posecare.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult

/**
 * Pembungkus MediaPipe Pose Landmarker (mode LIVE_STREAM). Semua proses di HP, tanpa internet.
 * Hasil dikirim ke [onResult] dalam koordinat piksel citra yang sudah diputar tegak.
 */
class PoseHelper(
    private val context: Context,
    private val onResult: (landmarks: List<Pt>?, imgW: Int, imgH: Int) -> Unit,
    private val onError: (String) -> Unit
) {
    @Volatile
    private var landmarker: PoseLandmarker? = null

    /** Mengembalikan true jika model berhasil dimuat (GPU atau fallback CPU). */
    fun setup(): Boolean {
        landmarker = try {
            create(Delegate.GPU)
        } catch (e: Exception) {
            Log.w(TAG, "GPU tidak tersedia, pakai CPU", e)
            try {
                create(Delegate.CPU)
            } catch (e2: Exception) {
                onError("Gagal memuat model deteksi pose. Pastikan file pose_landmarker_lite.task tersedia.\n(${e2.message})")
                null
            }
        }
        return landmarker != null
    }

    private fun create(delegate: Delegate): PoseLandmarker {
        val base = BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(delegate).build()
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setResultListener(this::handleResult)
            .setErrorListener { e -> onError(e.message ?: "Kesalahan deteksi pose") }
            .build()
        return PoseLandmarker.createFromOptions(context, options)
    }

    /** Dipanggil dari analyzer CameraX untuk setiap frame. */
    fun detect(proxy: ImageProxy) {
        val lm = landmarker
        if (lm == null) {
            proxy.close()
            return
        }
        val frameTime = SystemClock.uptimeMillis()
        val rotation = proxy.imageInfo.rotationDegrees
        val bitmap = try {
            proxy.toBitmap()
        } catch (e: Exception) {
            Log.w(TAG, "toBitmap failed", e)
            null
        } finally {
            proxy.close()
        }
        if (bitmap == null) return

        val upright = if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        } else {
            bitmap
        }

        try {
            val mpImage = BitmapImageBuilder(upright).build()
            lm.detectAsync(mpImage, frameTime)
        } catch (e: Exception) {
            Log.w(TAG, "detectAsync", e)
            if (!upright.isRecycled) upright.recycle()
        }
    }

    private fun handleResult(result: PoseLandmarkerResult, input: MPImage) {
        val w = input.width
        val h = input.height
        val pose = result.landmarks().firstOrNull()
        val pts = pose?.map { p -> Pt(p.x() * w, p.y() * h, p.visibility().orElse(0f)) }
        onResult(pts, w, h)
    }

    fun close() {
        landmarker?.close()
        landmarker = null
    }

    companion object {
        const val MODEL = "pose_landmarker_lite.task"
        private const val TAG = "PoseHelper"
    }
}

package id.posecare.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Penyimpanan lokal di HP (SharedPreferences). Video tidak pernah disimpan, hanya skor. */
class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("posecare", Context.MODE_PRIVATE)

    var consent: Boolean
        get() = sp.getBoolean("consent", false)
        set(v) = sp.edit().putBoolean("consent", v).apply()
    var name: String
        get() = sp.getString("name", "") ?: ""
        set(v) = sp.edit().putString("name", v).apply()
    var tau: Int
        get() = sp.getInt("tau", 35).coerceIn(15, 60)
        set(v) = sp.edit().putInt("tau", v.coerceIn(15, 60)).apply()
    var targetReps: Int
        get() = sp.getInt("reps", 10)
        set(v) = sp.edit().putInt("reps", v).apply()
    var voice: Boolean
        get() = sp.getBoolean("voice", true)
        set(v) = sp.edit().putBoolean("voice", v).apply()
    var frontCamera: Boolean
        get() = sp.getBoolean("front", true)
        set(v) = sp.edit().putBoolean("front", v).apply()
    var preferredSide: String
        get() = sp.getString("preferred_side", "AUTO") ?: "AUTO"
        set(v) = sp.edit().putString("preferred_side", v).apply()

    fun preferredSideChar(): Char? = when (preferredSide) {
        "L" -> 'L'
        "R" -> 'R'
        else -> null
    }

    fun history(): List<SessionResult> = parseHistoryJson(sp.getString("history", "[]") ?: "[]")

    fun add(r: SessionResult) {
        val arr = JSONArray(sp.getString("history", "[]"))
        arr.put(toJson(r))
        sp.edit().putString("history", arr.toString()).apply()
    }

    fun clear() = sp.edit().putString("history", "[]").apply()

    fun todayStartMillis(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Kode latihan yang sudah selesai penuh hari ini (!stopped). */
    fun completedToday(sessions: List<SessionResult> = history()): Set<String> {
        val start = todayStartMillis()
        return sessions.filter { it.date >= start && !it.stopped }.map { it.code }.toSet()
    }

    /** Kode latihan yang hari ini baru dikerjakan sebagian (stopped dan belum selesai penuh). */
    fun partialToday(sessions: List<SessionResult> = history()): Set<String> {
        val start = todayStartMillis()
        val done = completedToday(sessions)
        return sessions.filter { it.date >= start && it.stopped && it.code !in done }.map { it.code }.toSet()
    }

    fun exportJson(): String = JSONObject()
        .put("aplikasi", "POSECARE Android")
        .put("pasien", name.ifBlank { JSONObject.NULL })
        .put("diekspor", System.currentTimeMillis())
        .put("sesi", JSONArray(history().map { toJson(it) }))
        .toString(2)

    fun formatReportText(sessions: List<SessionResult> = history()): String =
        formatReport(name, sessions)

    fun formatSingleSessionText(r: SessionResult): String =
        formatSingleSession(name, r)

    companion object {
        fun parseHistoryJson(raw: String): List<SessionResult> {
            val arr = JSONArray(raw)
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val rs = o.getJSONArray("repScores")
                val rawSide = if (o.isNull("side")) null else o.optString("side", "").ifBlank { null }
                SessionResult(
                    code = o.getString("code"),
                    nama = o.getString("nama"),
                    date = o.getLong("date"),
                    avg = o.getInt("avg"),
                    reps = o.getInt("reps"),
                    target = o.getInt("target"),
                    durSec = o.getInt("dur"),
                    romL = o.getInt("romL"),
                    romR = if (o.isNull("romR")) null else o.getInt("romR"),
                    sym = if (o.isNull("sym")) null else o.getInt("sym"),
                    repScores = (0 until rs.length()).map { rs.getInt(it) },
                    stopped = o.optBoolean("stopped"),
                    tau = o.optInt("tau", 35),
                    side = rawSide
                )
            }
        }

        fun toJson(r: SessionResult): JSONObject = JSONObject()
            .put("code", r.code)
            .put("nama", r.nama)
            .put("date", r.date)
            .put("avg", r.avg)
            .put("reps", r.reps)
            .put("target", r.target)
            .put("dur", r.durSec)
            .put("romL", r.romL)
            .put("romR", r.romR ?: JSONObject.NULL)
            .put("sym", r.sym ?: JSONObject.NULL)
            .put("repScores", JSONArray(r.repScores))
            .put("stopped", r.stopped)
            .put("tau", r.tau)
            .put("side", r.side ?: JSONObject.NULL)

        fun formatSingleSession(patientName: String, r: SessionResult): String {
            val fmt = SimpleDateFormat("d MMM yyyy, HH.mm", Locale("id", "ID"))
            val rom = if (r.romR != null) "${r.romL}° (kiri) / ${r.romR}° (kanan)" else "${r.romL}° (${r.sideLabel()})"
            val status = if (r.stopped) "Dihentikan lebih awal" else "Selesai"
            return buildString {
                appendLine("LAPORAN SESI POSECARE")
                if (patientName.isNotBlank()) appendLine("Pasien: $patientName")
                appendLine("Waktu: ${fmt.format(Date(r.date))}")
                appendLine("Latihan: ${r.code} - ${r.nama}")
                appendLine("Status: $status")
                appendLine("Skor kemiripan: ${r.avg}%")
                appendLine("Repetisi: ${r.reps}/${r.target}")
                appendLine("Durasi: ${r.durSec / 60}:${"%02d".format(r.durSec % 60)} menit")
                appendLine("Jangkauan gerak (ROM): $rom")
                if (r.sym != null) appendLine("Simetri kiri-kanan: ${r.sym}%")
                appendLine("Toleransi penilaian (tau): ${r.tau}°")
                if (r.repScores.isNotEmpty()) appendLine("Skor tiap repetisi: ${r.repScores.joinToString(", ") { "$it%" }}")
                append("Catatan: Data berasal dari alat bantu latihan non-diagnostik POSECARE.")
            }
        }

        fun formatReport(patientName: String, sessions: List<SessionResult>): String {
            val fmt = SimpleDateFormat("d MMM yyyy, HH.mm", Locale("id", "ID"))
            if (sessions.isEmpty()) return "LAPORAN POSECARE\nBelum ada sesi latihan tersimpan."
            val avgAll = sessions.map { it.avg }.average().toInt()
            return buildString {
                appendLine("RINGKASAN LATIHAN POSECARE")
                if (patientName.isNotBlank()) appendLine("Pasien: $patientName")
                appendLine("Total sesi: ${sessions.size} | Rata-rata skor: $avgAll%")
                appendLine()
                sessions.reversed().forEachIndexed { idx, r ->
                    val rom = if (r.romR != null) "${r.romL}°/${r.romR}°" else "${r.romL}° (${r.sideLabel()})"
                    val sym = r.sym?.let { " | Simetri $it%" } ?: ""
                    val st = if (r.stopped) " [Dihentikan]" else ""
                    appendLine("${idx + 1}. ${r.code} ${r.nama} — ${r.avg}%$st")
                    appendLine("   ${fmt.format(Date(r.date))} | Rep ${r.reps}/${r.target} | ROM $rom$sym")
                }
                appendLine()
                append("Catatan: POSECARE adalah alat bantu latihan non-diagnostik di bawah arahan fisioterapis.")
            }
        }
    }
}

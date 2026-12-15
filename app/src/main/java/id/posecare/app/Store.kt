package id.posecare.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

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
        get() = sp.getInt("tau", 35)
        set(v) = sp.edit().putInt("tau", v).apply()
    var targetReps: Int
        get() = sp.getInt("reps", 10)
        set(v) = sp.edit().putInt("reps", v).apply()
    var voice: Boolean
        get() = sp.getBoolean("voice", true)
        set(v) = sp.edit().putBoolean("voice", v).apply()
    var frontCamera: Boolean
        get() = sp.getBoolean("front", true)
        set(v) = sp.edit().putBoolean("front", v).apply()

    fun history(): List<SessionResult> {
        val arr = JSONArray(sp.getString("history", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val rs = o.getJSONArray("repScores")
            SessionResult(
                o.getString("code"), o.getString("nama"), o.getLong("date"), o.getInt("avg"), o.getInt("reps"), o.getInt("target"),
                o.getInt("dur"), o.getInt("romL"), if (o.isNull("romR")) null else o.getInt("romR"),
                if (o.isNull("sym")) null else o.getInt("sym"), (0 until rs.length()).map { rs.getInt(it) },
                o.optBoolean("stopped"), o.optInt("tau", 35)
            )
        }
    }

    fun add(r: SessionResult) {
        val arr = JSONArray(sp.getString("history", "[]"))
        arr.put(toJson(r))
        sp.edit().putString("history", arr.toString()).apply()
    }

    fun clear() = sp.edit().putString("history", "[]").apply()

    fun exportJson(): String = JSONObject()
        .put("aplikasi", "POSECARE Android")
        .put("pasien", name.ifBlank { JSONObject.NULL })
        .put("diekspor", System.currentTimeMillis())
        .put("sesi", JSONArray(history().map { toJson(it) }))
        .toString(1)

    private fun toJson(r: SessionResult) = JSONObject()
        .put("code", r.code).put("nama", r.nama).put("date", r.date).put("avg", r.avg).put("reps", r.reps)
        .put("target", r.target).put("dur", r.durSec).put("romL", r.romL).put("romR", r.romR ?: JSONObject.NULL)
        .put("sym", r.sym ?: JSONObject.NULL).put("repScores", JSONArray(r.repScores)).put("stopped", r.stopped).put("tau", r.tau)
}

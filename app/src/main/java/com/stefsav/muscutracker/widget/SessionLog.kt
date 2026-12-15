package com.stefsav.muscutracker.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

// Mêmes clés que MainActivity.kt (elles y sont privées).
private const val PREFS_NAME = "muscu_tracker_prefs"
private const val KEY_ACTIVE_SESSION = "active_session_json"
private const val KEY_BLUE_THEME = "pref_blue_theme"

// Nouveau : journal des séances terminées.
private const val KEY_FINISHED_LOG = "finished_sessions_log"
private const val KEEP_DAYS = 14L

data class FinishedSession(
    val dateIso: String,
    val name: String,
    val startTime: String,
    val endTime: String,
    val sets: Int,
    val reps: Int,
    val volumeKg: Double,
    val kcal: Int,
    val totalSec: Int
)

data class ActiveSession(
    val name: String,
    val startTime: String?,
    val sets: Int,
    val volumeKg: Double,
    val lastExercise: String?
)

object SessionLog {

    /** Enregistre une séance terminée (appelé au clic sur « Terminer »). */
    fun add(context: Context, s: FinishedSession) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val old = try {
            JSONArray(prefs.getString(KEY_FINISHED_LOG, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        val cutoff = LocalDate.now().minusDays(KEEP_DAYS).toString()
        val kept = JSONArray()
        for (i in 0 until old.length()) {
            val o = old.optJSONObject(i) ?: continue
            if (o.optString("date") >= cutoff) kept.put(o)
        }
        kept.put(
            JSONObject().apply {
                put("date", s.dateIso)
                put("name", s.name)
                put("start", s.startTime)
                put("end", s.endTime)
                put("sets", s.sets)
                put("reps", s.reps)
                put("volume", s.volumeKg)
                put("kcal", s.kcal)
                put("totalSec", s.totalSec)
            }
        )
        prefs.edit().putString(KEY_FINISHED_LOG, kept.toString()).apply()
    }

    /** Séances terminées aujourd'hui, la plus récente en premier. */
    fun today(context: Context): List<FinishedSession> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        val arr = try {
            JSONArray(prefs.getString(KEY_FINISHED_LOG, "[]"))
        } catch (_: Exception) {
            return emptyList()
        }
        val out = mutableListOf<FinishedSession>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("date") != today) continue
            out.add(
                FinishedSession(
                    dateIso = today,
                    name = o.optString("name", "Séance Muscu"),
                    startTime = o.optString("start", ""),
                    endTime = o.optString("end", ""),
                    sets = o.optInt("sets", 0),
                    reps = o.optInt("reps", 0),
                    volumeKg = o.optDouble("volume", 0.0),
                    kcal = o.optInt("kcal", 0),
                    totalSec = o.optInt("totalSec", 0)
                )
            )
        }
        return out.asReversed()
    }

    /** Séance en cours, lue dans la sauvegarde existante de l'appli (null si aucune). */
    fun active(context: Context): ActiveSession? {
        return try {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ACTIVE_SESSION, null) ?: return null
            val root = JSONObject(raw)
            if (root.isNull("startMillis")) return null
            val sets = root.optJSONArray("sets") ?: JSONArray()
            var volume = 0.0
            var last: String? = null
            for (i in 0 until sets.length()) {
                val o = sets.optJSONObject(i) ?: continue
                volume += o.optInt("reps", 0) * o.optDouble("weightKg", 0.0)
                last = o.optString("exercise", "").ifBlank { null }
            }
            ActiveSession(
                name = root.optString("sessionName", "Séance Muscu"),
                startTime = if (root.isNull("startTime")) null else root.optString("startTime"),
                sets = sets.length(),
                volumeKg = volume,
                lastExercise = last
            )
        } catch (_: Exception) {
            null
        }
    }

    fun isBlueTheme(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BLUE_THEME, false)
}

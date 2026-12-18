package com.stefsav.muscutracker

import android.Manifest
import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.exifinterface.media.ExifInterface
import com.stefsav.muscutracker.chat.FirebaseGeneralChatRepository
import com.stefsav.muscutracker.chat.GeneralChatScreen
import com.stefsav.muscutracker.chat.OnlineUsersBanner
import com.stefsav.muscutracker.chat.getOrCreateChatSenderId
import com.stefsav.muscutracker.chat.notifyIncomingChatMessage
import com.stefsav.muscutracker.chat.registerCurrentFcmToken
import com.stefsav.muscutracker.chat.registerUserPresence
import com.stefsav.muscutracker.widget.FinishedSession
import com.stefsav.muscutracker.widget.SessionLog
import com.stefsav.muscutracker.widget.TodaySessionsWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val GARMIN_IMPORT_URL = "https://connect.garmin.com/app/import-data"
private const val GARMIN_SUBFOLDER = "MuscuTracker"

// Liens directs Google Drive pour les mises à jour
private const val DRIVE_VERSION_JSON_URL = "https://drive.google.com/uc?export=download&id=1zvZLAP2tjKPWNj4V3MwTyY1l1YQFSWBU"
private const val DRIVE_DEFAULT_APK_URL = "https://drive.google.com/uc?export=download&id=16VqUlgME6aWwTxWogRO-Slz9UtSYV3tp"

private const val UPDATE_CHANNEL_ID = "muscu_tracker_updates_channel"
private const val UPDATE_NOTIF_ID = 4042
private const val KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_version_code"
private const val APK_DOWNLOAD_TIMEOUT_MS = 10 * 60 * 1000L

private const val PREFS_NAME = "muscu_tracker_prefs"
private const val KEY_EMAIL = "default_export_email"
private const val KEY_FIRST_NAME = "profile_first_name"
private const val KEY_WEIGHT_KG = "profile_weight_kg"
private const val KEY_HEIGHT_CM = "profile_height_cm"
private const val KEY_AGE_YEARS = "profile_age_years"
private const val KEY_IS_MALE = "profile_is_male"
private const val KEY_AVATAR_PATH = "profile_avatar_path"
private const val KEY_PROFILE_CONFIGURED = "profile_configured"
private const val KEY_ACTIVE_SESSION = "active_session_json"
private const val KEY_BLUE_THEME = "pref_blue_theme"
private const val KEY_WIDGET_CHAT = "widget_recent_chat_json"
private const val KEY_EXERCISE_RECORDS = "exercise_max_records_json"
private const val KEY_EXERCISE_WEIGHT_USAGE = "exercise_weight_usage_json"
private const val KEY_CALORIE_K = "profile_calorie_k"

private var activeApkReceiver: BroadcastReceiver? = null
private var activeApkTimeoutRunnable: Runnable? = null
private val apkMainHandler = Handler(Looper.getMainLooper())
private val gongAudioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private enum class GongCue {
    START_SET,
    END_SET,
    PLANK_DONE
}

private fun playGongSound(cue: GongCue) {
    gongAudioScope.launch {
        try {
            val sampleRate = 22050
            val durationSec = when (cue) {
                GongCue.START_SET -> 0.85
                GongCue.END_SET -> 1.05
                GongCue.PLANK_DONE -> 1.35
            }
            val numSamples = (sampleRate * durationSec).toInt().coerceAtLeast(1)
            val pcm = ShortArray(numSamples)

            val baseFreq = when (cue) {
                GongCue.START_SET -> 196.0
                GongCue.END_SET -> 164.81
                GongCue.PLANK_DONE -> 220.0
            }

            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                val attack = (t / 0.012).coerceIn(0.0, 1.0)
                val decayRate = when (cue) {
                    GongCue.START_SET -> 4.2
                    GongCue.END_SET -> 3.6
                    GongCue.PLANK_DONE -> 2.8
                }
                val env = attack * exp(-decayRate * t)

                val f1 = sin(2.0 * PI * baseFreq * t)
                val f2 = 0.55 * sin(2.0 * PI * (baseFreq * 1.498) * t + 0.3)
                val f3 = 0.30 * sin(2.0 * PI * (baseFreq * 2.412) * t + 0.8)
                val shimmer = 0.14 * sin(2.0 * PI * (baseFreq * 3.18) * t) * exp(-7.5 * t)

                val sample = ((f1 + f2 + f3 + shimmer) * 0.42 * env).coerceIn(-1.0, 1.0)
                pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
            }

            val track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                AudioTrack(
                    android.media.AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    pcm.size * 2,
                    AudioTrack.MODE_STATIC
                )
            }

            track.write(pcm, 0, pcm.size)
            track.play()
            delay((durationSec * 1000L).toLong() + 120L)
            track.stop()
            track.release()
        } catch (_: Exception) {
        }
    }
}

private val VaselineFontFamily = FontFamily(
    Font(R.font.vaseline_extra, FontWeight.Normal),
    Font(R.font.vaseline_extra, FontWeight.Medium),
    Font(R.font.vaseline_extra, FontWeight.SemiBold),
    Font(R.font.vaseline_extra, FontWeight.Bold),
    Font(R.font.vaseline_extra, FontWeight.Black)
)

private val CrimsonBgTop = Color(0xFFA81D17)
private val CrimsonBgBottom = Color(0xFF8C1410)
private val CrimsonCard = Color(0xFFC4332A)
private val CrimsonInner = Color(0xFFB3251D)

private val BlueBgTop = Color(0xFF102A43)
private val BlueBgBottom = Color(0xFF0A1929)
private val BlueCard = Color(0xFF1E4976)
private val BlueInner = Color(0xFF132F4C)

private val CreamSurface = Color(0xFFF6EAD1)
private val CreamMuted = Color(0xFFEBD9B7)
private val GoldPill = Color(0xFFF7B500)
private val ActionGreen = Color(0xFF16A34A)
private val ActionRed = Color(0xFFDC2626)
private val DisabledGreyPill = Color(0xFF9C9A96)
private val InkBlack = Color(0xFF121212)
private val WhiteText = Color(0xFFFFFFFF)

private data class AppPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val cardSurface: Color,
    val innerSurface: Color,
    val accentText: Color
)

private data class AppUpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

private sealed class UpdateCheckResult {
    data class UpdateFound(val info: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val remoteCode: Long, val localCode: Long) : UpdateCheckResult()
    data class Error(val reason: String) : UpdateCheckResult()
}

private fun paletteFor(blueTheme: Boolean): AppPalette = if (blueTheme) {
    AppPalette(
        bgTop = BlueBgTop,
        bgBottom = BlueBgBottom,
        cardSurface = BlueCard,
        innerSurface = BlueInner,
        accentText = CreamSurface
    )
} else {
    AppPalette(
        bgTop = CrimsonBgTop,
        bgBottom = CrimsonBgBottom,
        cardSurface = CrimsonCard,
        innerSurface = CrimsonInner,
        accentText = CrimsonInner
    )
}

private fun extractChatAuthor(msg: Any): String {
    val candidates = listOf("authorName", "author", "senderName", "sender", "userName", "pseudo", "name")
    for (prop in candidates) {
        try {
            val getterName = "get" + prop.replaceFirstChar { it.uppercaseChar() }
            val value = try {
                msg.javaClass.getMethod(getterName).invoke(msg)
            } catch (_: NoSuchMethodException) {
                msg.javaClass.getField(prop).get(msg)
            } as? String
            if (!value.isNullOrBlank()) {
                return value.trim()
            }
        } catch (_: Exception) {
        }
    }
    return "Membre"
}

enum class ShareFormat(val label: String, val width: Int, val height: Int) {
    STORY("Story (9:16)", 1080, 1920),
    FEED("Fil d'actualité (1:1)", 1080, 1080)
}

enum class WorkoutMode(val label: String) {
    FREE("Séance libre"),
    UPPER("Haut du corps"),
    LOWER("Bas du corps")
}

data class ProgramStep(
    val muscle: String,
    val defaultReps: Int,
    val defaultSets: Int = 3
)

data class ExerciseMaxRecord(
    val maxWeightKg: Double,
    val repsAtMax: Int,
    val lastReps: Int
)

data class SetEntry(
    val muscle: String,
    val exercise: String,
    val reps: Int,
    val weightKg: Double,
    val restSeconds: Int?,
    val timeStr: String,
    val timeMillis: Long
)

data class SerieCalorie(
    val exo: String,
    val chargeKg: Double,
    val reps: Int,
    val dureeSec: Int
)

data class PersistedSession(
    val sessionName: String,
    val sessionDateStr: String,
    val startTime: String?,
    val startMillis: Long?,
    val endTime: String?,
    val endMillis: Long?,
    val lastSetMillis: Long?,
    val pauseStartMillis: Long?,
    val pauseRunning: Boolean,
    val accumulatedPauseSec: Int,
    val lastCompletedRestSec: Int?,
    val accumulatedActiveWorkSec: Int = 0,
    val activeSegmentStartMillis: Long? = null,
    val sessionTimerRunning: Boolean = false,
    val workoutModeName: String = WorkoutMode.FREE.name,
    val programStepIndex: Int = 0,
    val targetSetsForStep: Int = 3,
    val setsDoneOnStep: Int = 0,
    val selectedMuscle: String? = null,
    val selectedExercise: String? = null,
    val sets: List<SetEntry>
)

class MainActivity : ComponentActivity() {
    private val requestedScreenState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedScreenState.value = intent?.getStringExtra("open_screen")
        setContent {
            MuscuTrackerApp(
                requestedScreen = requestedScreenState.value,
                onConsumeRequestedScreen = { requestedScreenState.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedScreenState.value = intent.getStringExtra("open_screen")
    }
}

private val exercisesByMuscle: Map<String, List<String>> = mapOf(
    "Quadriceps" to listOf("Squat barre", "Presse à cuisses", "Leg extension", "Fentes avant"),
    "Ischio-jambiers" to listOf("Leg curl allongé", "Leg curl assis", "Soulevé de terre jambes tendues"),
    "Fessiers" to listOf("Hip thrust", "Presse inclinée pieds hauts", "Fentes arrière", "Kickback poulie"),
    "Mollets" to listOf("Mollets debout", "Mollets assis", "Mollets à la presse"),
    "Pectoraux" to listOf("Développé couché", "Développé incliné haltères", "Développé machine", "Écarté / Peck deck"),
    "Dos" to listOf("Tirage vertical", "Rowing barre / haltère", "Tirage horizontal", "Pull-over poulie"),
    "Épaules" to listOf("Développé militaire", "Élévations latérales", "Oiseau / arrière d'épaule", "Face pull"),
    "Biceps" to listOf("Curl barre", "Curl haltères alterné", "Curl marteau", "Curl pupitre / poulie"),
    "Triceps" to listOf("Extension poulie haute", "Barre au front", "Développé couché prise serrée", "Dips"),
    "Abdominaux" to listOf("Crunch machine / sol", "Relevé de jambes", "Gainage", "Russian twist")
)

private val upperBodyProgram: List<ProgramStep> = listOf(
    ProgramStep("Pectoraux", 10, 3),
    ProgramStep("Dos", 10, 3),
    ProgramStep("Épaules", 12, 3),
    ProgramStep("Biceps", 12, 3),
    ProgramStep("Triceps", 12, 3),
    ProgramStep("Abdominaux", 15, 3)
)

private val lowerBodyProgram: List<ProgramStep> = listOf(
    ProgramStep("Quadriceps", 10, 3),
    ProgramStep("Ischio-jambiers", 12, 3),
    ProgramStep("Fessiers", 12, 3),
    ProgramStep("Mollets", 15, 3),
    ProgramStep("Abdominaux", 15, 3)
)

private val muscles = exercisesByMuscle.keys.toList()
private val repOptions = (1..30).map { it.toString() }
private val plankDurationOptions = listOf("15", "20", "30", "45", "60", "75", "90", "120")
private val weightOptions = (0..100 step 5).map { it.toString() }

private fun isGainageExercise(exercise: String): Boolean =
    exercise.trim().equals("Gainage", ignoreCase = true)

private fun formatMetricLabel(exercise: String, value: Int): String =
    if (isGainageExercise(exercise)) "${value}s" else "$value rép."

private fun formatWeightNumber(weightKg: Double): String =
    if (weightKg % 1.0 == 0.0) {
        weightKg.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", weightKg)
    }

private fun formatWeightDisplay(weightText: String): String {
    if (weightText.isBlank()) return "—"
    val parsed = weightText.replace(",", ".").toDoubleOrNull() ?: return weightText
    return if (parsed % 1.0 == 0.0) {
        parsed.toInt().toString()
    } else {
        String.format(Locale.FRANCE, "%.1f", parsed)
    }
}

private fun loadExerciseWeightUsage(context: Context): Map<String, Map<String, Int>> {
    return try {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_EXERCISE_WEIGHT_USAGE, "{}") ?: "{}"
        val root = JSONObject(raw)
        val result = mutableMapOf<String, Map<String, Int>>()
        val exKeys = root.keys()
        while (exKeys.hasNext()) {
            val exName = exKeys.next()
            val obj = root.optJSONObject(exName) ?: continue
            val counts = mutableMapOf<String, Int>()
            val wKeys = obj.keys()
            while (wKeys.hasNext()) {
                val wKey = wKeys.next()
                counts[wKey] = obj.optInt(wKey, 0)
            }
            result[exName] = counts
        }
        result
    } catch (_: Exception) {
        emptyMap()
    }
}

private fun saveExerciseWeightUsage(context: Context, usage: Map<String, Map<String, Int>>) {
    try {
        val root = JSONObject()
        usage.forEach { (exName, counts) ->
            val obj = JSONObject()
            counts.forEach { (wKey, count) ->
                obj.put(wKey, count)
            }
            root.put(exName, obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EXERCISE_WEIGHT_USAGE, root.toString())
            .apply()
    } catch (_: Exception) {
    }
}

private fun updateExerciseWeightUsage(
    context: Context,
    currentUsage: Map<String, Map<String, Int>>,
    exercise: String,
    weightKg: Double
): Map<String, Map<String, Int>> {
    if (exercise.isBlank() || isGainageExercise(exercise) || weightKg <= 0.0) return currentUsage
    val key = formatWeightNumber(weightKg)
    val exCounts = currentUsage[exercise].orEmpty().toMutableMap()
    exCounts[key] = (exCounts[key] ?: 0) + 1
    val nextUsage = currentUsage.toMutableMap().apply {
        put(exercise, exCounts)
    }
    saveExerciseWeightUsage(context, nextUsage)
    return nextUsage
}

private fun setReferenceWeightForExercise(
    context: Context,
    currentUsage: Map<String, Map<String, Int>>,
    exercise: String,
    weightKg: Double
): Map<String, Map<String, Int>> {
    if (exercise.isBlank() || isGainageExercise(exercise) || weightKg <= 0.0) return currentUsage
    val key = formatWeightNumber(weightKg)
    val exCounts = currentUsage[exercise].orEmpty().toMutableMap()
    val currentMaxCount = exCounts.values.maxOrNull() ?: 0
    exCounts[key] = max(exCounts[key] ?: 0, currentMaxCount + 10)
    val nextUsage = currentUsage.toMutableMap().apply {
        put(exercise, exCounts)
    }
    saveExerciseWeightUsage(context, nextUsage)
    return nextUsage
}

private fun getMostUsedWeightForExercise(
    usage: Map<String, Map<String, Int>>,
    exercise: String
): Double? {
    val counts = usage[exercise] ?: return null
    if (counts.isEmpty()) return null

    var bestKey: String? = null
    var bestCount = -1
    var bestWeight = -1.0

    for ((key, count) in counts) {
        val w = key.toDoubleOrNull() ?: 0.0
        if (count > bestCount || (count == bestCount && w > bestWeight)) {
            bestCount = count
            bestWeight = w
            bestKey = key
        }
    }
    return bestKey?.toDoubleOrNull()
}

private fun loadCalorieK(context: Context): Double =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getFloat(KEY_CALORIE_K, 1.0f)
        .toDouble()
        .coerceIn(0.5, 2.0)

private fun saveCalorieK(context: Context, k: Double) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putFloat(KEY_CALORIE_K, k.coerceIn(0.5, 2.0).toFloat())
        .apply()
}

fun kcalSeance(
    series: List<SerieCalorie>,
    dureeTotaleSec: Int,
    poidsKg: Double,
    tailleCm: Double,
    age: Int,
    homme: Boolean,
    rpe: Int = 6,
    k: Double = 1.0
): Double {
    if (dureeTotaleSec <= 0 && series.isEmpty()) return 0.0

    val m = (10.0 * poidsKg + 6.25 * tailleCm - 5.0 * age + if (homme) 5.0 else -161.0) / 24.0
    val ref = series.groupBy { it.exo }
        .mapValues { (exo, list) ->
            val max1Rm = list.maxOfOrNull { it.chargeKg * (1.0 + it.reps / 30.0) } ?: 0.0
            if (max1Rm > 0.0) max1Rm else if (isGainageExercise(exo)) 1.0 else 0.0
        }

    var tTravail = 0.0
    var sommeIT = 0.0
    for (s in series) {
        val denom = ref[s.exo] ?: 0.0
        val intensity = when {
            denom <= 0.0 -> 0.0
            isGainageExercise(s.exo) && s.chargeKg == 0.0 -> 0.45
            else -> (s.chargeKg / denom).coerceIn(0.0, 1.0)
        }
        val t = (s.dureeSec.coerceAtLeast(0)) / 3600.0
        tTravail += t
        sommeIT += intensity * t
    }

    val tTotal = (dureeTotaleSec.coerceAtLeast(0)) / 3600.0
    val tRepos = (tTotal - tTravail).coerceAtLeast(0.0)
    val iMoy = if (tTravail > 0.0) sommeIT / tTravail else 0.0
    val fRpe = (1.0 + 0.05 * (rpe - 6)).coerceIn(0.85, 1.25)
    val epoc = 0.05 + 0.10 * iMoy

    val surplus = 2.5 * tTravail + 5.0 * sommeIT + 1.0 * tRepos
    val raw = k * m * (tTotal + fRpe * surplus) * (1.0 + epoc)
    return if (raw.isFinite() && raw > 0.0) raw else 0.0
}

fun majK(kActuel: Double, kcalGarmin: Double, kcalSansK: Double): Double {
    if (kcalGarmin <= 0.0 || kcalSansK <= 0.0) return kActuel
    val ratio = (kcalGarmin / kcalSansK).coerceIn(0.5, 2.0)
    return (0.8 * kActuel + 0.2 * ratio).coerceIn(0.5, 2.0)
}

private fun estimateCaloriesWithModel(
    sets: List<SetEntry>,
    totalTimeSec: Int,
    workTimeSec: Int,
    profile: UserProfile,
    calorieK: Double
): Int {
    if (sets.isEmpty()) return 0
    val perSetSec = if (workTimeSec > 0) {
        (workTimeSec / sets.size).coerceAtLeast(15)
    } else {
        35
    }
    val series = sets.map { s ->
        val dur = if (isGainageExercise(s.exercise)) s.reps.coerceAtLeast(15) else perSetSec
        SerieCalorie(
            exo = s.exercise,
            chargeKg = s.weightKg,
            reps = s.reps,
            dureeSec = dur
        )
    }
    val totalSec = totalTimeSec.coerceAtLeast(workTimeSec).coerceAtLeast(sets.size * perSetSec)
    val kcal = kcalSeance(
        series = series,
        dureeTotaleSec = totalSec,
        poidsKg = profile.weightKg,
        tailleCm = profile.heightCm,
        age = profile.ageYears,
        homme = profile.isMale,
        rpe = 6,
        k = calorieK
    )
    return kcal.roundToInt().coerceAtLeast(0)
}

private fun loadExerciseRecords(context: Context): Map<String, ExerciseMaxRecord> {
    return try {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_EXERCISE_RECORDS, "{}") ?: "{}"
        val root = JSONObject(raw)
        val map = mutableMapOf<String, ExerciseMaxRecord>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val exName = keys.next()
            val obj = root.optJSONObject(exName) ?: continue
            map[exName] = ExerciseMaxRecord(
                maxWeightKg = obj.optDouble("maxWeightKg", 0.0),
                repsAtMax = obj.optInt("repsAtMax", 0),
                lastReps = obj.optInt("lastReps", 0)
            )
        }
        map
    } catch (_: Exception) {
        emptyMap()
    }
}

private fun saveExerciseRecords(context: Context, records: Map<String, ExerciseMaxRecord>) {
    try {
        val root = JSONObject()
        records.forEach { (exName, rec) ->
            root.put(
                exName,
                JSONObject().apply {
                    put("maxWeightKg", rec.maxWeightKg)
                    put("repsAtMax", rec.repsAtMax)
                    put("lastReps", rec.lastReps)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EXERCISE_RECORDS, root.toString())
            .apply()
    } catch (_: Exception) {
    }
}

private fun updateExerciseRecord(
    context: Context,
    currentMap: Map<String, ExerciseMaxRecord>,
    exercise: String,
    reps: Int,
    weightKg: Double
): Map<String, ExerciseMaxRecord> {
    if (exercise.isBlank()) return currentMap
    val existing = currentMap[exercise]
    val updatedRec = if (existing == null || weightKg > existing.maxWeightKg) {
        ExerciseMaxRecord(
            maxWeightKg = weightKg,
            repsAtMax = reps,
            lastReps = reps
        )
    } else if (weightKg == existing.maxWeightKg) {
        ExerciseMaxRecord(
            maxWeightKg = existing.maxWeightKg,
            repsAtMax = max(existing.repsAtMax, reps),
            lastReps = reps
        )
    } else {
        existing.copy(lastReps = reps)
    }
    val nextMap = currentMap.toMutableMap().apply {
        put(exercise, updatedRec)
    }
    saveExerciseRecords(context, nextMap)
    return nextMap
}

private fun setManualExerciseRecord(
    context: Context,
    currentMap: Map<String, ExerciseMaxRecord>,
    exercise: String,
    maxWeightKg: Double,
    repsAtMax: Int
): Map<String, ExerciseMaxRecord> {
    if (exercise.isBlank()) return currentMap
    val existing = currentMap[exercise]
    val updatedRec = ExerciseMaxRecord(
        maxWeightKg = maxWeightKg.coerceAtLeast(0.0),
        repsAtMax = repsAtMax.coerceAtLeast(0),
        lastReps = existing?.lastReps ?: repsAtMax.coerceAtLeast(0)
    )
    val nextMap = currentMap.toMutableMap().apply {
        put(exercise, updatedRec)
    }
    saveExerciseRecords(context, nextMap)
    return nextMap
}

private val jjMmAaFormatter = DateTimeFormatter.ofPattern("dd MM yy", Locale.FRANCE)

private fun finalizeSessionName(
    rawName: String,
    date: LocalDate = LocalDate.now()
): String {
    val cleanName = rawName.trim().ifEmpty { "Séance Muscu" }
    val dateSuffix = date.format(jjMmAaFormatter)
    if (Regex("""\b\d{2}\s\d{2}\s\d{2}$""").containsMatchIn(cleanName)) {
        return cleanName
    }
    return "$cleanName $dateSuffix"
}

private fun currentTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))

private fun currentShortTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

private fun currentDateShortString(): String =
    LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE))

private fun currentFileStamp(): String =
    LocalDateTime.now().format(DateTimeFormatter.ofPattern("ddMMyyHHmmss", Locale.FRANCE))

private fun formatSeconds(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    return String.format(Locale.FRANCE, "%02d:%02d", safe / 60, safe % 60)
}

private fun formatDurationHms(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) {
        String.format(Locale.FRANCE, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.FRANCE, "%02d:%02d", m, s)
    }
}

private fun loadBlueTheme(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_BLUE_THEME, false)

private fun saveBlueTheme(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_BLUE_THEME, enabled)
        .apply()
}

private fun getInstalledAppVersionCode(context: Context): Long {
    return try {
        val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pInfo.versionCode.toLong()
        }
    } catch (_: Exception) {
        1L
    }
}

private fun getInstalledAppVersionName(context: Context): String {
    return try {
        val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        pInfo.versionName ?: "1.0"
    } catch (_: Exception) {
        "1.0"
    }
}

private fun normalizeDriveDownloadUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    val idRegex = Regex("""/d/([a-zA-Z0-9_-]+)""")
    val match = idRegex.find(trimmed)
    return if (match != null) {
        "https://drive.google.com/uc?export=download&id=${match.groupValues[1]}"
    } else {
        trimmed
    }
}

private suspend fun checkAppUpdateDiagnostic(context: Context): UpdateCheckResult {
    return withContext(Dispatchers.IO) {
        try {
            val url = URL(DRIVE_VERSION_JSON_URL)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MuscuTracker-Android")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return@withContext UpdateCheckResult.Error("HTTP $code sur Drive")
            }

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val trimmed = body.trim()
            if (!trimmed.startsWith("{")) {
                return@withContext UpdateCheckResult.Error("Réponse Drive non-JSON (accès privé ou HTML)")
            }

            val json = JSONObject(trimmed)
            val remoteCode = json.optLong("versionCode", 0L)
            if (remoteCode <= 0L) {
                return@withContext UpdateCheckResult.Error("versionCode manquant ou invalide dans JSON")
            }

            val remoteName = json.optString("versionName", "").ifBlank { remoteCode.toString() }
            val rawApkUrl = json.optString("apkUrl", DRIVE_DEFAULT_APK_URL)
            val resolvedApkUrl = if (rawApkUrl.contains("REMPLACER_PAR_ID")) {
                DRIVE_DEFAULT_APK_URL
            } else {
                normalizeDriveDownloadUrl(rawApkUrl)
            }
            val notes = json.optString("notes", "")

            val localCode = getInstalledAppVersionCode(context)
            if (remoteCode > localCode) {
                UpdateCheckResult.UpdateFound(
                    AppUpdateInfo(
                        versionCode = remoteCode,
                        versionName = remoteName,
                        apkUrl = resolvedApkUrl,
                        notes = notes
                    )
                )
            } else {
                UpdateCheckResult.UpToDate(remoteCode = remoteCode, localCode = localCode)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
        }
    }
}

private fun showUpdateAvailableNotification(context: Context, update: AppUpdateInfo) {
    try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastNotified = prefs.getLong(KEY_LAST_NOTIFIED_VERSION_CODE, -1L)
        if (lastNotified >= update.versionCode) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                "Mises à jour Muscu Tracker",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerte lorsqu'une nouvelle version est disponible"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (update.notes.isNotBlank()) {
            "Version ${update.versionName} disponible : ${update.notes}"
        } else {
            "La version ${update.versionName} est prête à être téléchargée depuis le Menu."
        }

        val notif = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Mise à jour Muscu Tracker (${update.versionName})")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(UPDATE_NOTIF_ID, notif)
        prefs.edit().putLong(KEY_LAST_NOTIFIED_VERSION_CODE, update.versionCode).apply()
    } catch (_: Exception) {
    }
}

private fun safeUnregisterReceiver(context: Context, receiver: BroadcastReceiver?) {
    if (receiver == null) return
    try {
        context.unregisterReceiver(receiver)
    } catch (_: IllegalArgumentException) {
    } catch (_: Exception) {
    }
}

private fun cleanupApkDownloadWatcher(context: Context) {
    activeApkTimeoutRunnable?.let { apkMainHandler.removeCallbacks(it) }
    activeApkTimeoutRunnable = null
    safeUnregisterReceiver(context, activeApkReceiver)
    activeApkReceiver = null
}

private data class DownloadStatusSnapshot(
    val status: Int,
    val reason: Int
)

private fun queryDownloadStatus(dm: DownloadManager, downloadId: Long): DownloadStatusSnapshot? {
    return try {
        dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
            val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
            val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
            DownloadStatusSnapshot(status = status, reason = reason)
        }
    } catch (_: Exception) {
        null
    }
}

private fun downloadAndInstallApkUpdate(context: Context, update: AppUpdateInfo) {
    val appCtx = context.applicationContext
    cleanupApkDownloadWatcher(appCtx)

    try {
        val fileName = "MuscuTracker_v${update.versionName}.apk"
        val request = DownloadManager.Request(Uri.parse(update.apkUrl)).apply {
            setTitle("Mise à jour Muscu Tracker v${update.versionName}")
            setDescription("Téléchargement de la nouvelle version...")
            setMimeType("application/vnd.android.package-archive")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
        }

        val dm = appCtx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val downloadId = dm.enqueue(request)

        val timeoutRunnable = Runnable {
            val snap = queryDownloadStatus(dm, downloadId)
            cleanupApkDownloadWatcher(appCtx)
            if (snap == null || snap.status != DownloadManager.STATUS_SUCCESSFUL) {
                Toast.makeText(
                    context,
                    "Téléchargement interrompu ou expiré. Réessaie depuis le Menu.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        activeApkTimeoutRunnable = timeoutRunnable
        apkMainHandler.postDelayed(timeoutRunnable, APK_DOWNLOAD_TIMEOUT_MS)

        val onCompleteReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (id != downloadId) return

                val snap = queryDownloadStatus(dm, downloadId)
                cleanupApkDownloadWatcher(appCtx)

                when (snap?.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        try {
                            val apkUri = dm.getUriForDownloadedFile(downloadId)
                            if (apkUri != null) {
                                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                appCtx.startActivity(installIntent)
                            } else {
                                Toast.makeText(
                                    context,
                                    "APK enregistré dans Téléchargements ($fileName).",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        } catch (_: Exception) {
                            Toast.makeText(
                                context,
                                "APK téléchargé dans Téléchargements ($fileName). Ouvre-le pour installer.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }

                    DownloadManager.STATUS_FAILED -> {
                        Toast.makeText(
                            context,
                            "Échec du téléchargement de la v${update.versionName} (code ${snap.reason}).",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    else -> {
                        Toast.makeText(
                            context,
                            "Téléchargement annulé ou incomplet.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        activeApkReceiver = onCompleteReceiver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appCtx.registerReceiver(
                onCompleteReceiver,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                Context.RECEIVER_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            appCtx.registerReceiver(
                onCompleteReceiver,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            )
        }

        Toast.makeText(
            context,
            "Téléchargement de la v${update.versionName} lancé...",
            Toast.LENGTH_SHORT
        ).show()
    } catch (e: Exception) {
        cleanupApkDownloadWatcher(appCtx)
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl)))
        } catch (_: Exception) {
            Toast.makeText(context, "Erreur téléchargement : ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}

private fun buildAppTypography(base: Typography): Typography {
    val scale = 1.12f
    fun TextStyle.styled(): TextStyle {
        val currentSize = if (fontSize.isSp) fontSize.value else 14f
        return copy(
            fontFamily = VaselineFontFamily,
            fontSize = (currentSize * scale).sp
        )
    }
    return base.copy(
        displayLarge = base.displayLarge.styled(),
        displayMedium = base.displayMedium.styled(),
        displaySmall = base.displaySmall.styled(),
        headlineLarge = base.headlineLarge.styled(),
        headlineMedium = base.headlineMedium.styled(),
        headlineSmall = base.headlineSmall.styled(),
        titleLarge = base.titleLarge.styled(),
        titleMedium = base.titleMedium.styled(),
        titleSmall = base.titleSmall.styled(),
        bodyLarge = base.bodyLarge.styled(),
        bodyMedium = base.bodyMedium.styled(),
        bodySmall = base.bodySmall.styled(),
        labelLarge = base.labelLarge.styled(),
        labelMedium = base.labelMedium.styled(),
        labelSmall = base.labelSmall.styled()
    )
}

private fun saveActiveSession(context: Context, session: PersistedSession) {
    try {
        val setsArr = JSONArray()
        session.sets.forEach { s ->
            setsArr.put(JSONObject().apply {
                put("muscle", s.muscle)
                put("exercise", s.exercise)
                put("reps", s.reps)
                put("weightKg", s.weightKg)
                put("restSeconds", s.restSeconds ?: JSONObject.NULL)
                put("timeStr", s.timeStr)
                put("timeMillis", s.timeMillis)
            })
        }
        val root = JSONObject().apply {
            put("sessionName", session.sessionName)
            put("sessionDateStr", session.sessionDateStr)
            put("startTime", session.startTime ?: JSONObject.NULL)
            put("startMillis", session.startMillis ?: JSONObject.NULL)
            put("endTime", session.endTime ?: JSONObject.NULL)
            put("endMillis", session.endMillis ?: JSONObject.NULL)
            put("lastSetMillis", session.lastSetMillis ?: JSONObject.NULL)
            put("pauseStartMillis", session.pauseStartMillis ?: JSONObject.NULL)
            put("pauseRunning", session.pauseRunning)
            put("accumulatedPauseSec", session.accumulatedPauseSec)
            put("lastCompletedRestSec", session.lastCompletedRestSec ?: JSONObject.NULL)
            put("accumulatedActiveWorkSec", session.accumulatedActiveWorkSec)
            put("activeSegmentStartMillis", session.activeSegmentStartMillis ?: JSONObject.NULL)
            put("sessionTimerRunning", session.sessionTimerRunning)
            put("workoutModeName", session.workoutModeName)
            put("programStepIndex", session.programStepIndex)
            put("targetSetsForStep", session.targetSetsForStep)
            put("setsDoneOnStep", session.setsDoneOnStep)
            put("selectedMuscle", session.selectedMuscle ?: JSONObject.NULL)
            put("selectedExercise", session.selectedExercise ?: JSONObject.NULL)
            put("sets", setsArr)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_SESSION, root.toString())
            .apply()
    } catch (_: Exception) {
    }
}

private fun loadActiveSession(context: Context): PersistedSession? {
    return try {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_SESSION, null) ?: return null
        val root = JSONObject(raw)
        val setsArr = root.optJSONArray("sets") ?: JSONArray()
        val loadedSets = mutableListOf<SetEntry>()
        for (i in 0 until setsArr.length()) {
            val obj = setsArr.optJSONObject(i) ?: continue
            loadedSets.add(
                SetEntry(
                    muscle = obj.optString("muscle", "Quadriceps"),
                    exercise = obj.optString("exercise", "Exercice"),
                    reps = obj.optInt("reps", 1),
                    weightKg = obj.optDouble("weightKg", 0.0),
                    restSeconds = if (obj.isNull("restSeconds")) null else obj.optInt("restSeconds"),
                    timeStr = obj.optString("timeStr", ""),
                    timeMillis = obj.optLong("timeMillis", System.currentTimeMillis())
                )
            )
        }
        PersistedSession(
            sessionName = root.optString("sessionName", "Séance Muscu"),
            sessionDateStr = root.optString("sessionDateStr", currentDateShortString()),
            startTime = if (root.isNull("startTime")) null else root.optString("startTime"),
            startMillis = if (root.isNull("startMillis")) null else root.optLong("startMillis"),
            endTime = if (root.isNull("endTime")) null else root.optString("endTime"),
            endMillis = if (root.isNull("endMillis")) null else root.optLong("endMillis"),
            lastSetMillis = if (root.isNull("lastSetMillis")) null else root.optLong("lastSetMillis"),
            pauseStartMillis = if (root.isNull("pauseStartMillis")) null else root.optLong("pauseStartMillis"),
            pauseRunning = root.optBoolean("pauseRunning", false),
            accumulatedPauseSec = root.optInt("accumulatedPauseSec", 0),
            lastCompletedRestSec = if (root.isNull("lastCompletedRestSec")) null else root.optInt("lastCompletedRestSec"),
            accumulatedActiveWorkSec = root.optInt("accumulatedActiveWorkSec", 0),
            activeSegmentStartMillis = if (root.isNull("activeSegmentStartMillis")) null else root.optLong("activeSegmentStartMillis"),
            sessionTimerRunning = root.optBoolean("sessionTimerRunning", false),
            workoutModeName = root.optString("workoutModeName", WorkoutMode.FREE.name),
            programStepIndex = root.optInt("programStepIndex", 0),
            targetSetsForStep = root.optInt("targetSetsForStep", 3).coerceAtLeast(1),
            setsDoneOnStep = root.optInt("setsDoneOnStep", 0).coerceAtLeast(0),
            selectedMuscle = if (root.isNull("selectedMuscle")) null else root.optString("selectedMuscle"),
            selectedExercise = if (root.isNull("selectedExercise")) null else root.optString("selectedExercise"),
            sets = loadedSets
        )
    } catch (_: Exception) {
        null
    }
}

private fun clearActiveSession(context: Context) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_ACTIVE_SESSION)
        .apply()
}

private fun getSavedEmail(context: Context): String =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_EMAIL, "") ?: ""

private fun saveEmail(context: Context, email: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_EMAIL, email.trim())
        .apply()
}

private fun isProfileConfigured(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_PROFILE_CONFIGURED, false)

private fun loadUserProfile(context: Context): UserProfile {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return UserProfile(
        firstName = prefs.getString(KEY_FIRST_NAME, "") ?: "",
        weightKg = prefs.getFloat(KEY_WEIGHT_KG, 63.0f).toDouble(),
        heightCm = prefs.getFloat(KEY_HEIGHT_CM, 175.0f).toDouble(),
        ageYears = prefs.getInt(KEY_AGE_YEARS, 62),
        isMale = prefs.getBoolean(KEY_IS_MALE, true),
        avatarPath = prefs.getString(KEY_AVATAR_PATH, null)
    )
}

private fun saveUserProfile(context: Context, profile: UserProfile) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_PROFILE_CONFIGURED, true)
        .putString(KEY_FIRST_NAME, profile.firstName.trim())
        .putFloat(KEY_WEIGHT_KG, profile.weightKg.toFloat())
        .putFloat(KEY_HEIGHT_CM, profile.heightCm.toFloat())
        .putInt(KEY_AGE_YEARS, profile.ageYears)
        .putBoolean(KEY_IS_MALE, profile.isMale)
        .putString(KEY_AVATAR_PATH, profile.avatarPath)
        .apply()
}

private fun rotateBitmapIfNeeded(bitmap: Bitmap, exifPath: String): Bitmap {
    return try {
        val exif = ExifInterface(exifPath)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    } catch (_: Exception) {
        bitmap
    }
}

private fun loadCorrectedBitmapFromUri(context: Context, sourceUri: Uri): Bitmap? {
    return try {
        val tempFile = File(context.cacheDir, "temp_avatar_crop_source")
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxSide / (sampleSize * 2) >= 2048) {
            sampleSize *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            tempFile.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        ) ?: return null
        val corrected = rotateBitmapIfNeeded(decoded, tempFile.absolutePath)
        tempFile.delete()
        corrected
    } catch (_: Exception) {
        null
    }
}

private fun saveCroppedAvatarBitmap(
    context: Context,
    source: Bitmap,
    zoom: Float,
    panOffsetPx: Offset,
    previewBoxPx: Float,
    outputSizePx: Int = 512
): String? {
    return try {
        val srcW = source.width.coerceAtLeast(1).toFloat()
        val srcH = source.height.coerceAtLeast(1).toFloat()
        val safeBoxPx = previewBoxPx.coerceAtLeast(1f)
        val safeZoom = zoom.coerceAtLeast(1f)

        val previewBaseScale = maxOf(safeBoxPx / srcW, safeBoxPx / srcH)
        val previewScaledW = srcW * previewBaseScale * safeZoom
        val previewScaledH = srcH * previewBaseScale * safeZoom

        val maxPreviewPanX = ((previewScaledW - safeBoxPx) / 2f).coerceAtLeast(0f)
        val maxPreviewPanY = ((previewScaledH - safeBoxPx) / 2f).coerceAtLeast(0f)

        val clampedPanX = panOffsetPx.x.coerceIn(-maxPreviewPanX, maxPreviewPanX)
        val clampedPanY = panOffsetPx.y.coerceIn(-maxPreviewPanY, maxPreviewPanY)

        val ratioToOutput = outputSizePx.toFloat() / safeBoxPx
        val outScaledW = previewScaledW * ratioToOutput
        val outScaledH = previewScaledH * ratioToOutput
        val outPanX = clampedPanX * ratioToOutput
        val outPanY = clampedPanY * ratioToOutput

        val left = (outputSizePx - outScaledW) / 2f + outPanX
        val top = (outputSizePx - outScaledH) / 2f + outPanY

        val outBmp = Bitmap.createBitmap(outputSizePx, outputSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        canvas.drawColor(AndroidColor.BLACK)

        val destRect = RectF(left, top, left + outScaledW, top + outScaledH)
        canvas.drawBitmap(
            source,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )

        val outFile = File(context.filesDir, "profile_avatar.jpg")
        outFile.outputStream().use { out ->
            outBmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        outBmp.recycle()
        if (outFile.exists() && outFile.length() > 0L) outFile.absolutePath else null
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun AvatarCropDialog(
    source: Bitmap,
    innerSurfaceColor: Color,
    onDismiss: () -> Unit,
    onConfirm: (savedPath: String, outputSizePx: Int) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    var zoom by remember(source) { mutableFloatStateOf(1f) }
    var panOffsetPx by remember(source) { mutableStateOf(Offset.Zero) }
    var outputSizePx by remember(source) { mutableIntStateOf(512) }
    var previewBoxPx by remember(source) { mutableFloatStateOf(1f) }
    val imageBitmap = remember(source) { source.asImageBitmap() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = CreamSurface,
            border = BorderStroke(2.5.dp, InkBlack)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Recadrer en carré (1:1)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = InkBlack
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .size(280.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(InkBlack)
                        .border(2.dp, GoldPill, RoundedCornerShape(16.dp))
                ) {
                    val boxPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    LaunchedEffect(boxPx) { previewBoxPx = boxPx }

                    val srcW = source.width.coerceAtLeast(1).toFloat()
                    val srcH = source.height.coerceAtLeast(1).toFloat()
                    val baseScale = maxOf(boxPx / srcW, boxPx / srcH)
                    val baseWdp = with(density) { (srcW * baseScale).toDp() }
                    val baseHdp = with(density) { (srcH * baseScale).toDp() }

                    val scaledWpx = srcW * baseScale * zoom
                    val scaledHpx = srcH * baseScale * zoom
                    val maxPanX = ((scaledWpx - boxPx) / 2f).coerceAtLeast(0f)
                    val maxPanY = ((scaledHpx - boxPx) / 2f).coerceAtLeast(0f)
                    val clampedPan = Offset(
                        x = panOffsetPx.x.coerceIn(-maxPanX, maxPanX),
                        y = panOffsetPx.y.coerceIn(-maxPanY, maxPanY)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(source, zoom, boxPx) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 6f)
                                    val nextScale = maxOf(boxPx / srcW, boxPx / srcH) * nextZoom
                                    val nextMaxX = ((srcW * nextScale - boxPx) / 2f).coerceAtLeast(0f)
                                    val nextMaxY = ((srcH * nextScale - boxPx) / 2f).coerceAtLeast(0f)
                                    zoom = nextZoom
                                    panOffsetPx = Offset(
                                        x = (panOffsetPx.x + pan.x).coerceIn(-nextMaxX, nextMaxX),
                                        y = (panOffsetPx.y + pan.y).coerceIn(-nextMaxY, nextMaxY)
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Aperçu recadrage carré 1:1",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = baseWdp, height = baseHdp)
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = clampedPan.x
                                    translationY = clampedPan.y
                                }
                        )

                        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = Color.White.copy(alpha = 0.6f),
                                radius = size.minDimension * 0.46f,
                                style = Stroke(
                                    width = 3f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                                )
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(512 to "512 px", 768 to "768 px").forEach { (px, label) ->
                        FilterChip(
                            selected = outputSizePx == px,
                            onClick = { outputSizePx = px },
                            label = { Text(label) }
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = innerSurfaceColor,
                        modifier = Modifier.clickable {
                            zoom = 1f
                            panOffsetPx = Offset.Zero
                        }
                    ) {
                        Text(
                            "Centrer",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = WhiteText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CreamSelectorPill(
                        text = "-",
                        onClick = { zoom = (zoom - 0.5f).coerceIn(1f, 6f) },
                        modifier = Modifier.width(56.dp).height(40.dp)
                    )
                    Text(
                        text = "Zoom : ${String.format(Locale.FRANCE, "%.1f", zoom)}×",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = InkBlack,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center
                    )
                    GoldPillButton(
                        text = "+",
                        onClick = { zoom = (zoom + 0.5f).coerceIn(1f, 6f) },
                        modifier = Modifier.width(56.dp).height(40.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CreamSelectorPill(
                        text = "Annuler",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    GoldPillButton(
                        text = "Valider",
                        onClick = {
                            val savedPath = saveCroppedAvatarBitmap(
                                context = context,
                                source = source,
                                zoom = zoom,
                                panOffsetPx = panOffsetPx,
                                previewBoxPx = previewBoxPx,
                                outputSizePx = outputSizePx
                            )
                            if (savedPath != null) {
                                onConfirm(savedPath, outputSizePx)
                            } else {
                                Toast.makeText(context, "Erreur lors du recadrage", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileScreen(
    currentProfile: UserProfile,
    palette: AppPalette,
    onSaveProfile: (UserProfile) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current

    var firstName by remember { mutableStateOf(currentProfile.firstName) }
    var weightText by remember {
        mutableStateOf(String.format(Locale.US, "%.1f", currentProfile.weightKg))
    }
    var heightText by remember {
        mutableStateOf(String.format(Locale.US, "%.0f", currentProfile.heightCm))
    }
    var ageText by remember { mutableStateOf(currentProfile.ageYears.toString()) }
    var isMale by remember { mutableStateOf(currentProfile.isMale) }
    var avatarPath by remember { mutableStateOf(currentProfile.avatarPath) }
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val loaded = loadCorrectedBitmapFromUri(context, uri)
            if (loaded != null) {
                pendingCropBitmap = loaded
            } else {
                Toast.makeText(context, "Impossible de lire l'image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val capturedUri = pendingCameraUri
        pendingCameraUri = null
        if (success && capturedUri != null) {
            val loaded = loadCorrectedBitmapFromUri(context, capturedUri)
            if (loaded != null) {
                pendingCropBitmap = loaded
            } else {
                Toast.makeText(context, "Impossible de lire la photo prise", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingCameraUri?.let { cameraLauncher.launch(it) }
        } else {
            Toast.makeText(context, "Permission caméra refusée", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchCameraCapture() {
        try {
            val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(cameraDir, "avatar_capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            pendingCameraUri = uri

            val hasCameraPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED

            if (hasCameraPerm) {
                cameraLauncher.launch(uri)
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Caméra : ${e.javaClass.simpleName} (${e.message})",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val cropSource = pendingCropBitmap
    if (cropSource != null) {
        AvatarCropDialog(
            source = cropSource,
            innerSurfaceColor = palette.innerSurface,
            onDismiss = { pendingCropBitmap = null },
            onConfirm = { savedPath, outputSizePx ->
                avatarPath = savedPath
                Toast.makeText(
                    context,
                    "Photo recadrée en 1:1 ($outputSizePx px)",
                    Toast.LENGTH_SHORT
                ).show()
                pendingCropBitmap = null
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Profil & Calories",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = WhiteText
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = palette.cardSurface
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ProfileAvatarBadge(
                        firstName = firstName,
                        avatarPath = avatarPath,
                        onClick = { imagePickerLauncher.launch("image/*") },
                        modifier = Modifier.size(64.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Photo & Prénom",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = WhiteText
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CreamSelectorPill(
                                text = "Prendre photo",
                                onClick = { launchCameraCapture() },
                                modifier = Modifier.height(38.dp)
                            )
                            CreamSelectorPill(
                                text = "Importer",
                                onClick = { imagePickerLauncher.launch("image/*") },
                                modifier = Modifier.height(38.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = firstName,
                    onValueChange = { firstName = it },
                    label = { Text("Prénom") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        label = { Text("Poids (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = { Text("Taille (cm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = ageText,
                    onValueChange = { ageText = it },
                    label = { Text("Âge") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isMale,
                        onClick = { isMale = true },
                        label = { Text("Homme") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !isMale,
                        onClick = { isMale = false },
                        label = { Text("Femme") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CreamSelectorPill(
                text = "Annuler",
                onClick = onCancel,
                modifier = Modifier.weight(1f)
            )
            GoldPillButton(
                text = "Enregistrer",
                onClick = {
                    val weight = weightText.replace(",", ".").toDoubleOrNull() ?: currentProfile.weightKg
                    val height = heightText.replace(",", ".").toDoubleOrNull() ?: currentProfile.heightCm
                    val age = ageText.toIntOrNull() ?: currentProfile.ageYears
                    onSaveProfile(
                        UserProfile(
                            firstName = firstName.trim(),
                            weightKg = weight.coerceIn(35.0, 250.0),
                            heightCm = height.coerceIn(120.0, 230.0),
                            ageYears = age.coerceIn(14, 110),
                            isMale = isMale,
                            avatarPath = avatarPath
                        )
                    )
                },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

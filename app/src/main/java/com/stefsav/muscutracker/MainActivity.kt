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
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Geocoder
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
import android.util.Base64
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.stefsav.muscutracker.chat.ChatDirectoryRepository
import com.stefsav.muscutracker.chat.ChatMessage
import com.stefsav.muscutracker.chat.FirebaseGeneralChatRepository
import com.stefsav.muscutracker.chat.FirebasePrivateChatRepository
import com.stefsav.muscutracker.chat.GeneralChatScreen
import com.stefsav.muscutracker.chat.OnlineUsersBanner
import com.stefsav.muscutracker.chat.PrivateChatScreen
import com.stefsav.muscutracker.chat.encodeAvatarBase64FromPath
import com.stefsav.muscutracker.chat.getOrCreateChatSenderId
import com.stefsav.muscutracker.chat.notifyIncomingChatMessage
import com.stefsav.muscutracker.chat.notifyIncomingPrivateChatMessage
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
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
private const val KEY_USER_GYM_NAME = "profile_gym_name"
private const val KEY_ACTIVE_SESSION = "active_session_json"
private const val KEY_BLUE_THEME = "pref_blue_theme"
private const val KEY_WIDGET_CHAT = "widget_recent_chat_json"
private const val KEY_EXERCISE_RECORDS = "exercise_max_records_json"
private const val KEY_EXERCISE_WEIGHT_USAGE = "exercise_weight_usage_json"
private const val KEY_DIPLOMA_LOCATION = "diploma_location_label"
private const val KEY_PRIVATE_CHAT_RECIPIENT_ID = "private_chat_recipient_id"

private var activeApkReceiver: BroadcastReceiver? = null
private var activeApkTimeoutRunnable: Runnable? = null
private val apkMainHandler = Handler(Looper.getMainLooper())
private val gongAudioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private enum class GongCue {
    START_SET,
    END_SET,
    PLANK_DONE,
    COUNTDOWN_BEEP
}

private fun playGongSound(cue: GongCue) {
    gongAudioScope.launch {
        try {
            val sampleRate = 22050
            val durationSec = when (cue) {
                GongCue.START_SET -> 0.85
                GongCue.END_SET -> 1.05
                GongCue.PLANK_DONE -> 1.35
                GongCue.COUNTDOWN_BEEP -> 0.13
            }
            val numSamples = (sampleRate * durationSec).toInt().coerceAtLeast(1)
            val pcm = ShortArray(numSamples)

            val baseFreq = when (cue) {
                GongCue.START_SET -> 196.0
                GongCue.END_SET -> 164.81
                GongCue.PLANK_DONE -> 220.0
                GongCue.COUNTDOWN_BEEP -> 880.0
            }

            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                val sample = if (cue == GongCue.COUNTDOWN_BEEP) {
                    val fadeIn = (t / 0.008).coerceIn(0.0, 1.0)
                    val fadeOut = ((durationSec - t) / 0.03).coerceIn(0.0, 1.0)
                    val env = fadeIn * fadeOut
                    (sin(2.0 * PI * baseFreq * t) * 0.45 * env).coerceIn(-1.0, 1.0)
                } else {
                    val attack = (t / 0.012).coerceIn(0.0, 1.0)
                    val decayRate = when (cue) {
                        GongCue.START_SET -> 4.2
                        GongCue.END_SET -> 3.6
                        GongCue.PLANK_DONE -> 2.8
                        GongCue.COUNTDOWN_BEEP -> 4.2
                    }
                    val env = attack * exp(-decayRate * t)

                    val f1 = sin(2.0 * PI * baseFreq * t)
                    val f2 = 0.55 * sin(2.0 * PI * (baseFreq * 1.498) * t + 0.3)
                    val f3 = 0.30 * sin(2.0 * PI * (baseFreq * 2.412) * t + 0.8)
                    val shimmer = 0.14 * sin(2.0 * PI * (baseFreq * 3.18) * t) * exp(-7.5 * t)

                    ((f1 + f2 + f3 + shimmer) * 0.42 * env).coerceIn(-1.0, 1.0)
                }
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
            delay((durationSec * 1000L).toLong() + 40L)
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
    val lastReps: Int,
    val usedCount: Int = 0,
    val lastUpdatedMillis: Long = 0L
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

private val muscleByExercise: Map<String, String> = exercisesByMuscle
    .entries
    .flatMap { (muscle, list) -> list.map { ex -> ex to muscle } }
    .toMap()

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

private data class HomeAbsExercise(
    val name: String,
    val isTimedSeconds: Boolean,
    val defaultTarget: Int,
    val defaultWeightKg: Double = 0.0,
    val restAfterSec: Int = 30,
    val tip: String
)

private const val HOME_ABS_TOTAL_ROUNDS = 3

private val homeAbsProgram: List<HomeAbsExercise> = listOf(
    HomeAbsExercise("Roulage abdominaux à genoux", false, 10, 0.0, 30, "Ab wheel à genoux, bassin gainé, sans creuser les lombaires."),
    HomeAbsExercise("Planche", true, 60, 0.0, 30, "Gainage ventral 1:00, alignement tête-dos-talons."),
    HomeAbsExercise("Planche latérale avec mouvement du bras (Droite)", false, 10, 0.0, 5, "Côté droit • 10 mouvements de bras contrôlés (transition courte 5 s)."),
    HomeAbsExercise("Planche latérale avec mouvement du bras (Gauche)", false, 10, 0.0, 30, "Côté gauche • 10 mouvements de bras contrôlés."),
    HomeAbsExercise("Crunch bicyclette", false, 40, 0.0, 30, "Rythme maîtrisé, rotation complète sans tirer sur la nuque."),
    HomeAbsExercise("Relevé de jambes allongé", false, 20, 0.0, 30, "Bas du dos collé au sol à la montée comme à la descente."),
    HomeAbsExercise("Rotations russes pieds levés avec poids", false, 30, 7.5, 30, "Pieds décollés, charge de référence 7,5 kg.")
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

private fun formatRecordDate(millis: Long): String {
    if (millis <= 0L) return ""
    return Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("dd/MM/yy", Locale.FRANCE))
}

private fun loadUserGymName(context: Context): String =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_USER_GYM_NAME, "")
        .orEmpty()

private fun saveUserGymName(context: Context, gymName: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_USER_GYM_NAME, gymName.trim())
        .apply()
}

private fun openMapsSearchForGym(context: Context, query: String) {
    val cleanQuery = query.trim().ifBlank { "salle de sport" }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(cleanQuery)}"))
        context.startActivity(intent)
    } catch (_: Exception) {
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(cleanQuery)}")
        )
        context.startActivity(webIntent)
    }
}

private suspend fun resolveLiveLocationLabel(context: Context, status: GymPresenceStatus): String =
    withContext(Dispatchers.IO) {
        if (status.isAtGym) return@withContext "FP Diderot"

        val fromStatus = runCatching {
            val field = status.javaClass.declaredFields.firstOrNull {
                it.name in listOf("locationLabel", "placeName", "cityName", "locality")
            }
            field?.apply { isAccessible = true }?.get(status) as? String
        }.getOrNull().orEmpty().trim()
        if (fromStatus.isNotBlank()) return@withContext fromStatus.take(22)

        if (!hasLocationPermission(context)) return@withContext ""

        val loc = runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
            val providers = listOfNotNull(
                android.location.LocationManager.GPS_PROVIDER,
                android.location.LocationManager.NETWORK_PROVIDER,
                android.location.LocationManager.PASSIVE_PROVIDER
            )
            providers.mapNotNull { p ->
                runCatching { lm?.getLastKnownLocation(p) }.getOrNull()
            }.maxByOrNull { it.time }
        }.getOrNull() ?: return@withContext ""

        val place = runCatching {
            @Suppress("DEPRECATION")
            val geocoder = Geocoder(context, Locale.FRANCE)
            @Suppress("DEPRECATION")
            val addr = geocoder.getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
            addr?.subLocality?.takeIf { it.isNotBlank() }
                ?: addr?.locality?.takeIf { it.isNotBlank() }
                ?: addr?.thoroughfare?.takeIf { it.isNotBlank() }
                ?: ""
        }.getOrNull().orEmpty().trim()

        place.take(22)
    }

private fun loadDiplomaLocation(context: Context, fallbackIsAtGym: Boolean): String {
    val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_DIPLOMA_LOCATION, null)
    val profileGym = loadUserGymName(context)
    return when {
        !saved.isNullOrBlank() -> saved
        fallbackIsAtGym -> "Fitness Park Diderot"
        profileGym.isNotBlank() -> profileGym
        else -> "Saint-Maurice"
    }
}

private fun saveDiplomaLocation(context: Context, location: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_DIPLOMA_LOCATION, location.trim())
        .apply()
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

private fun saveFitBytesToDocuments(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    subFolder: String? = "MuscuTracker"
): String? {
    val relativePath = if (subFolder.isNullOrBlank()) {
        Environment.DIRECTORY_DOCUMENTS
    } else {
        "${Environment.DIRECTORY_DOCUMENTS}/$subFolder"
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, fileName)
            put(MediaStore.Files.FileColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Files.FileColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.Files.FileColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
        values.clear()
        values.put(MediaStore.Files.FileColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return "$relativePath/$fileName"
    }

    @Suppress("DEPRECATION")
    val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
    val targetDir = if (subFolder.isNullOrBlank()) baseDir else File(baseDir, subFolder)
    if (!targetDir.exists()) targetDir.mkdirs()
    val outFile = File(targetDir, fileName)
    outFile.writeBytes(bytes)
    return outFile.absolutePath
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

fun kcalSeance(
    series: List<SerieCalorie>,
    dureeTotaleSec: Int,
    poidsKg: Double,
    tailleCm: Double,
    age: Int,
    homme: Boolean,
    rpe: Int = 6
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
    val raw = m * (tTotal + fRpe * surplus) * (1.0 + epoc)
    return if (raw.isFinite() && raw > 0.0) raw else 0.0
}

private fun estimateCaloriesWithModel(
    sets: List<SetEntry>,
    totalTimeSec: Int,
    workTimeSec: Int,
    profile: UserProfile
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
    val baseKcal = kcalSeance(
        series = series,
        dureeTotaleSec = totalSec,
        poidsKg = profile.weightKg,
        tailleCm = profile.heightCm,
        age = profile.ageYears,
        homme = profile.isMale,
        rpe = 6
    )

    val bodyweightSets = sets.count {
        it.weightKg <= 0.0 || it.muscle.equals("Abdominaux", ignoreCase = true)
    }
    val weightFactor = (profile.weightKg / 63.0).coerceIn(0.75, 1.45)
    val circuitBonusKcal = bodyweightSets * 1.15 * weightFactor

    val calibrated = (baseKcal * 1.12) + circuitBonusKcal
    return calibrated.roundToInt().coerceAtLeast(0)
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
            val maxW = obj.optDouble("maxWeightKg", 0.0)
            val repsMax = obj.optInt("repsAtMax", 0)
            val lastReps = obj.optInt("lastReps", 0)
            val usedCount = obj.optInt(
                "usedCount",
                if (maxW > 0.0 || repsMax > 0 || lastReps > 0) 1 else 0
            )
            map[exName] = ExerciseMaxRecord(
                maxWeightKg = maxW,
                repsAtMax = repsMax,
                lastReps = lastReps,
                usedCount = usedCount,
                lastUpdatedMillis = obj.optLong("lastUpdatedMillis", 0L)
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
                    put("usedCount", rec.usedCount)
                    put("lastUpdatedMillis", rec.lastUpdatedMillis)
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
    weightKg: Double,
    timestampMillis: Long = System.currentTimeMillis()
): Map<String, ExerciseMaxRecord> {
    if (exercise.isBlank()) return currentMap
    val existing = currentMap[exercise]
    val nextCount = (existing?.usedCount ?: 0) + 1

    val updatedRec = when {
        existing == null || weightKg > existing.maxWeightKg -> ExerciseMaxRecord(
            maxWeightKg = weightKg,
            repsAtMax = reps,
            lastReps = reps,
            usedCount = nextCount,
            lastUpdatedMillis = timestampMillis
        )
        weightKg == existing.maxWeightKg && reps > existing.repsAtMax -> ExerciseMaxRecord(
            maxWeightKg = existing.maxWeightKg,
            repsAtMax = reps,
            lastReps = reps,
            usedCount = nextCount,
            lastUpdatedMillis = timestampMillis
        )
        else -> existing.copy(
            lastReps = reps,
            usedCount = nextCount,
            lastUpdatedMillis = timestampMillis
        )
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
    repsAtMax: Int,
    timestampMillis: Long = System.currentTimeMillis()
): Map<String, ExerciseMaxRecord> {
    if (exercise.isBlank()) return currentMap
    val existing = currentMap[exercise]
    val updatedRec = ExerciseMaxRecord(
        maxWeightKg = maxWeightKg.coerceAtLeast(0.0),
        repsAtMax = repsAtMax.coerceAtLeast(0),
        lastReps = existing?.lastReps ?: repsAtMax.coerceAtLeast(0),
        usedCount = max(existing?.usedCount ?: 0, 1),
        lastUpdatedMillis = timestampMillis
    )
    val nextMap = currentMap.toMutableMap().apply {
        put(exercise, updatedRec)
    }
    saveExerciseRecords(context, nextMap)
    return nextMap
}

private val jjMmAaFormatter = DateTimeFormatter.ofPattern("dd MM yy", Locale.FRANCE)

private fun buildAutoSessionName(
    mode: WorkoutMode,
    liveLocationLabel: String,
    isAbsProgram: Boolean = false,
    date: LocalDate = LocalDate.now()
): String {
    val label = when {
        isAbsProgram -> "Abdos"
        mode == WorkoutMode.UPPER -> "Haut"
        mode == WorkoutMode.LOWER -> "Bas"
        else -> "Libre"
    }
    val placeSuffix = if (liveLocationLabel.isNotBlank()) " ${liveLocationLabel.trim()}" else ""
    val dateSuffix = date.format(jjMmAaFormatter)
    return "Séance Muscu $label$placeSuffix $dateSuffix"
}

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

private fun saveCroppedAvatarBitmapFit(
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
        val safeZoom = zoom.coerceIn(1f, 6f)

        val fitScale = minOf(safeBoxPx / srcW, safeBoxPx / srcH)
        val fitW = srcW * fitScale
        val fitH = srcH * fitScale

        val maxPanX = ((fitW * safeZoom - safeBoxPx) / 2f).coerceAtLeast(0f)
        val maxPanY = ((fitH * safeZoom - safeBoxPx) / 2f).coerceAtLeast(0f)
        val clampedX = panOffsetPx.x.coerceIn(-maxPanX, maxPanX)
        val clampedY = panOffsetPx.y.coerceIn(-maxPanY, maxPanY)

        val ratio = outputSizePx.toFloat() / safeBoxPx
        val outW = fitW * safeZoom * ratio
        val outH = fitH * safeZoom * ratio
        val left = (outputSizePx - outW) / 2f + clampedX * ratio
        val top = (outputSizePx - outH) / 2f + clampedY * ratio

        val outBmp = Bitmap.createBitmap(outputSizePx, outputSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        canvas.drawColor(AndroidColor.BLACK)
        canvas.drawBitmap(
            source,
            null,
            RectF(left, top, left + outW, top + outH),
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

private fun writeBytesToDownloadsFolder(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    subFolder: String?
): Uri? {
    val mimeType = "application/octet-stream"
    val relativePath = if (subFolder.isNullOrBlank()) {
        Environment.DIRECTORY_DOWNLOADS
    } else {
        "${Environment.DIRECTORY_DOWNLOADS}/$subFolder"
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
    }

    val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val targetDir = if (subFolder.isNullOrBlank()) baseDir else File(baseDir, subFolder)
    if (!targetDir.exists()) targetDir.mkdirs()
    val outFile = File(targetDir, fileName)
    outFile.writeBytes(bytes)
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        outFile
    )
}

private fun saveFitToDownloadsAndSendEmail(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    recipientEmail: String,
    summaryText: String
) {
    try {
        val fileUri = writeBytesToDownloadsFolder(context, bytes, fileName, subFolder = null)
        Toast.makeText(context, "Sauvegardé dans Téléchargements : $fileName", Toast.LENGTH_SHORT).show()

        val emailIntent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_STREAM, fileUri)
            putExtra(Intent.EXTRA_SUBJECT, "Séance Muscu FIT - $fileName")
            putExtra(Intent.EXTRA_TEXT, summaryText)
            if (recipientEmail.isNotBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail.trim()))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, fileUri)
            putExtra(Intent.EXTRA_SUBJECT, "Séance Muscu FIT - $fileName")
            putExtra(Intent.EXTRA_TEXT, summaryText)
            if (recipientEmail.isNotBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail.trim()))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(
            if (emailIntent.resolveActivity(context.packageManager) != null) emailIntent else fallbackIntent,
            "Envoyer $fileName"
        )
        context.startActivity(chooser)
    } catch (e: Exception) {
        Toast.makeText(context, "Erreur export FIT : ${e.message}", Toast.LENGTH_LONG).show()
    }
}

private fun saveFitToAppFolderAndOpenGarminImport(
    context: Context,
    bytes: ByteArray,
    fileName: String
) {
    try {
        writeBytesToDownloadsFolder(context, bytes, fileName, subFolder = GARMIN_SUBFOLDER)
        Toast.makeText(
            context,
            "Enregistré dans Téléchargements/$GARMIN_SUBFOLDER/$fileName",
            Toast.LENGTH_LONG
        ).show()

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(GARMIN_IMPORT_URL))
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "Erreur export Garmin : ${e.message}", Toast.LENGTH_LONG).show()
    }
}

private fun loadVaselineTypeface(context: Context): Typeface {
    return try {
        ResourcesCompat.getFont(context, R.font.vaseline_extra) ?: Typeface.SANS_SERIF
    } catch (_: Exception) {
        Typeface.SANS_SERIF
    }
}

private fun loadSignatureTypeface(context: Context): Typeface {
    return try {
        ResourcesCompat.getFont(context, R.font.brittany_signature)
            ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
    } catch (_: Exception) {
        Typeface.create(Typeface.SERIF, Typeface.ITALIC)
    }
}

private fun createDiplomaStoryBitmap(
    context: Context,
    sessionName: String,
    firstName: String,
    avatarPath: String?,
    sets: List<SetEntry>,
    totalVolumeKg: Double,
    estimatedCalories: Int,
    totalTimeSec: Int,
    workTimeSec: Int,
    pauseTimeSec: Int,
    isMale: Boolean,
    blueTheme: Boolean,
    locationLabel: String = ""
): Bitmap {
    val w = 1080
    val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val vaselineTf = loadVaselineTypeface(context)

    val framePrimary = if (blueTheme) AndroidColor.parseColor("#1E4976") else AndroidColor.parseColor("#A81D17")
    val frameDark = if (blueTheme) AndroidColor.parseColor("#102A43") else AndroidColor.parseColor("#7E120E")
    val parchmentColor = AndroidColor.parseColor("#F5E7CE")
    val goldRibbon = AndroidColor.parseColor("#F7B500")
    val inkColor = AndroidColor.parseColor("#141414")

    canvas.drawColor(parchmentColor)

    val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = framePrimary
        style = Paint.Style.STROKE
        strokeWidth = 20f
    }
    canvas.drawRect(16f, 16f, w - 16f, h - 16f, outerBorderPaint)

    val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = frameDark
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    canvas.drawRect(40f, 40f, w - 40f, h - 40f, innerBorderPaint)

    val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = framePrimary
        style = Paint.Style.FILL
    }
    listOf(
        RectF(40f, 40f, 132f, 132f),
        RectF(w - 132f, 40f, w - 40f, 132f),
        RectF(40f, h - 132f, 132f, h - 40f),
        RectF(w - 132f, h - 132f, w - 40f, h - 40f)
    ).forEach { r ->
        canvas.drawRoundRect(r, 12f, 12f, cornerPaint)
    }

    val diplomaBannerRect = RectF(220f, 74f, w - 220f, 192f)
    canvas.drawRoundRect(
        diplomaBannerRect,
        36f,
        36f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = goldRibbon }
    )
    canvas.drawRoundRect(
        diplomaBannerRect,
        36f,
        36f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 7f
        }
    )

    val diplomaTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 74f
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.04f
    }
    canvas.drawText("DIPLÔME", w / 2f, 158f, diplomaTitlePaint)

    val sessionRibbonRect = RectF(100f, 206f, w - 100f, 306f)
    canvas.drawRoundRect(
        sessionRibbonRect,
        24f,
        24f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = framePrimary }
    )
    canvas.drawRoundRect(
        sessionRibbonRect,
        24f,
        24f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
    )

    val sessionLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        typeface = vaselineTf
        textSize = 44f
        textAlign = Paint.Align.CENTER
    }
    val upperSessionName = sessionName.trim().ifEmpty { "SÉANCE MUSCU" }.uppercase(Locale.FRANCE)
    canvas.drawText(upperSessionName, w / 2f, 271f, sessionLabelPaint)

    val medalCx = w / 2f
    val medalCy = 418f
    val medalRadius = 88f
    canvas.drawCircle(
        medalCx,
        medalCy,
        medalRadius + 8f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = goldRibbon }
    )
    canvas.drawCircle(
        medalCx,
        medalCy,
        medalRadius + 8f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
    )

    val avatarBmp = if (!avatarPath.isNullOrBlank()) {
        val f = File(avatarPath)
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    } else {
        null
    }

    val medalRect = RectF(
        medalCx - medalRadius,
        medalCy - medalRadius,
        medalCx + medalRadius,
        medalCy + medalRadius
    )
    if (avatarBmp != null) {
        val clipPath = Path().apply { addOval(medalRect, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        val srcRect = Rect(0, 0, avatarBmp.width, avatarBmp.height)
        canvas.drawBitmap(avatarBmp, srcRect, medalRect, null)
        canvas.restore()
    } else {
        canvas.drawCircle(
            medalCx,
            medalCy,
            medalRadius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = frameDark }
        )
        val initial = firstName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val initialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldRibbon
            typeface = vaselineTf
            textSize = 76f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(initial, medalCx, medalCy + 26f, initialPaint)
    }
    canvas.drawCircle(
        medalCx,
        medalCy,
        medalRadius,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameDark
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
    )

    val badgeSubRect = RectF(250f, medalCy + medalRadius + 10f, w - 250f, medalCy + medalRadius + 64f)
    canvas.drawRoundRect(
        badgeSubRect,
        16f,
        16f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = framePrimary }
    )
    canvas.drawRoundRect(
        badgeSubRect,
        16f,
        16f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
    )
    val validTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = goldRibbon
        typeface = vaselineTf
        textSize = 25f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("VALIDÉ • PERFORMANCE", medalCx, badgeSubRect.centerY() + 8f, validTextPaint)

    val certTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = frameDark
        typeface = vaselineTf
        textSize = 50f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("CERTIFICAT DE RÉUSSITE", w / 2f, 618f, certTitlePaint)

    val subMsgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 29f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("Nous certifions la réussite de la séance de musculation", w / 2f, 670f, subMsgPaint)

    val congratsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = framePrimary
        typeface = vaselineTf
        textSize = 32f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("FÉLICITATIONS ! SÉANCE COMPLÉTÉE", w / 2f, 718f, congratsPaint)
    canvas.drawText("AVEC DÉTERMINATION & EFFORT", w / 2f, 758f, congratsPaint)

    val summaryHeaderRect = RectF(190f, 792f, w - 190f, 862f)
    canvas.drawRoundRect(
        summaryHeaderRect,
        20f,
        20f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = goldRibbon }
    )
    canvas.drawRoundRect(
        summaryHeaderRect,
        20f,
        20f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
    )
    val summaryHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 36f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("RÉSUMÉ DE LA SÉANCE", w / 2f, 840f, summaryHeaderPaint)

    val statsBoxRect = RectF(92f, 880f, w - 92f, 1364f)
    canvas.drawRoundRect(
        statsBoxRect,
        24f,
        24f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#FBF2E2") }
    )
    canvas.drawRoundRect(
        statsBoxRect,
        24f,
        24f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameDark
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
    )

    val totalReps = sets.sumOf { it.reps }
    val statLines = listOf(
        "Durée totale : ${formatDurationHms(totalTimeSec)} – Temps complet : ${formatDurationHms(totalTimeSec)}",
        "Calories estimées : $estimatedCalories kcal",
        "Séries & Répétitions : ${sets.size} séries • $totalReps répétitions",
        "Poids & Calories : ${String.format(Locale.FRANCE, "%.0f", totalVolumeKg)} kg • $estimatedCalories kcal",
        "Temps de travail : ${formatDurationHms(workTimeSec)}",
        "Temps de repos : ${formatDurationHms(pauseTimeSec)}"
    )

    val statTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 29f
    }
    val bulletDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = framePrimary
    }

    statLines.forEachIndexed { idx, line ->
        val yPos = 936f + idx * 68f
        canvas.drawCircle(132f, yPos - 9f, 10f, bulletDotPaint)
        canvas.drawText(line, 158f, yPos, statTextPaint)
    }

    val leftSigRect = RectF(92f, 1388f, 524f, 1602f)
    val rightDateRect = RectF(556f, 1388f, w - 92f, 1602f)
    val boxBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#FBF2E2") }
    val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = frameDark
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    canvas.drawRoundRect(leftSigRect, 18f, 18f, boxBgPaint)
    canvas.drawRoundRect(leftSigRect, 18f, 18f, boxStrokePaint)
    canvas.drawRoundRect(rightDateRect, 18f, 18f, boxBgPaint)
    canvas.drawRoundRect(rightDateRect, 18f, 18f, boxStrokePaint)

    val boxTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 28f
        textAlign = Paint.Align.CENTER
    }
    val smallMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 21f
        textAlign = Paint.Align.CENTER
    }

    canvas.drawText("SIGNATURE", leftSigRect.centerX(), 1426f, boxTitlePaint)

    val signaturePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = frameDark
        typeface = loadSignatureTypeface(context)
        textSize = 58f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("Arnold Schwarzy", leftSigRect.centerX(), 1502f, signaturePaint)

    canvas.drawText("Coach / Responsable", leftSigRect.centerX(), 1554f, smallMetaPaint)
    canvas.drawText("MUSCU TRACKER", leftSigRect.centerX(), 1582f, smallMetaPaint)

    val nowDate = LocalDate.now()
    val nowTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.FRANCE))
    val formattedSlashDate = nowDate.format(DateTimeFormatter.ofPattern("dd / MM / yy", Locale.FRANCE))
    val placeLine = locationLabel.trim().ifEmpty { "Saint-Maurice" }

    val dateBigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = frameDark
        typeface = vaselineTf
        textSize = 38f
        textAlign = Paint.Align.CENTER
    }

    canvas.drawText("DATE & LIEU", rightDateRect.centerX(), 1430f, boxTitlePaint)
    canvas.drawText(formattedSlashDate, rightDateRect.centerX(), 1488f, dateBigPaint)
    canvas.drawText("$placeLine • $nowTime", rightDateRect.centerX(), 1538f, smallMetaPaint)

    val bottomBannerRect = RectF(76f, 1622f, w - 76f, 1738f)
    canvas.drawRoundRect(
        bottomBannerRect,
        20f,
        20f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = framePrimary }
    )
    canvas.drawRoundRect(
        bottomBannerRect,
        20f,
        20f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
    )

    val fortWord = if (isMale) "fort" else "forte"
    val bottomTopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = goldRibbon
        typeface = vaselineTf
        textSize = 28f
        textAlign = Paint.Align.CENTER
    }
    val bottomSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        typeface = vaselineTf
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }

    canvas.drawText("MUSCU TRACKER — Bravo !", w / 2f, 1666f, bottomTopPaint)
    canvas.drawText("Continuez à progresser, vous êtes plus $fortWord", w / 2f, 1712f, bottomSubPaint)

    val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 23f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("Ce diplôme atteste de votre performance et engagement.", w / 2f, 1784f, footerPaint)
    canvas.drawText("Progression enregistrée avec succès.", w / 2f, 1818f, footerPaint)

    return bmp
}

private fun createDiplomaFeedBitmap(
    context: Context,
    sessionName: String,
    firstName: String,
    avatarPath: String?,
    sets: List<SetEntry>,
    totalVolumeKg: Double,
    estimatedCalories: Int,
    totalTimeSec: Int,
    workTimeSec: Int,
    pauseTimeSec: Int,
    isMale: Boolean,
    blueTheme: Boolean,
    locationLabel: String = ""
): Bitmap {
    val w = 1080
    val h = 1080
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val vaselineTf = loadVaselineTypeface(context)

    val framePrimary = if (blueTheme) AndroidColor.parseColor("#1E4976") else AndroidColor.parseColor("#A81D17")
    val frameDark = if (blueTheme) AndroidColor.parseColor("#102A43") else AndroidColor.parseColor("#7E120E")
    val parchmentColor = AndroidColor.parseColor("#F5E7CE")
    val goldRibbon = AndroidColor.parseColor("#F7B500")
    val inkColor = AndroidColor.parseColor("#141414")

    canvas.drawColor(parchmentColor)

    val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = framePrimary
        style = Paint.Style.STROKE
        strokeWidth = 18f
    }
    canvas.drawRect(14f, 14f, w - 14f, h - 14f, outerBorderPaint)

    val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = frameDark
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    canvas.drawRect(34f, 34f, w - 34f, h - 34f, innerBorderPaint)

    val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = framePrimary
        style = Paint.Style.FILL
    }
    listOf(
        RectF(34f, 34f, 102f, 102f),
        RectF(w - 102f, 34f, w - 34f, 102f),
        RectF(34f, h - 102f, 102f, h - 34f),
        RectF(w - 102f, h - 102f, w - 34f, h - 34f)
    ).forEach { r ->
        canvas.drawRoundRect(r, 10f, 10f, cornerPaint)
    }

    val diplomaBannerRect = RectF(260f, 52f, w - 260f, 130f)
    canvas.drawRoundRect(diplomaBannerRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = goldRibbon })
    canvas.drawRoundRect(
        diplomaBannerRect,
        28f,
        28f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
    )
    canvas.drawText(
        "DIPLÔME",
        w / 2f,
        108f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            typeface = vaselineTf
            textSize = 52f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.04f
        }
    )

    val sessionRibbonRect = RectF(110f, 144f, w - 110f, 214f)
    canvas.drawRoundRect(sessionRibbonRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = framePrimary })
    canvas.drawRoundRect(
        sessionRibbonRect,
        18f,
        18f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
    )
    val upperSessionName = sessionName.trim().ifEmpty { "SÉANCE MUSCU" }.uppercase(Locale.FRANCE)
    canvas.drawText(
        upperSessionName,
        w / 2f,
        191f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            typeface = vaselineTf
            textSize = 32f
            textAlign = Paint.Align.CENTER
        }
    )

    val medalCx = w / 2f
    val medalCy = 296f
    val medalRadius = 62f
    canvas.drawCircle(medalCx, medalCy, medalRadius + 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = goldRibbon })
    canvas.drawCircle(
        medalCx,
        medalCy,
        medalRadius + 6f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
    )

    val avatarBmp = if (!avatarPath.isNullOrBlank()) {
        val f = File(avatarPath)
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    } else {
        null
    }
    val medalRect = RectF(medalCx - medalRadius, medalCy - medalRadius, medalCx + medalRadius, medalCy + medalRadius)
    if (avatarBmp != null) {
        val clipPath = Path().apply { addOval(medalRect, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(avatarBmp, Rect(0, 0, avatarBmp.width, avatarBmp.height), medalRect, null)
        canvas.restore()
    } else {
        canvas.drawCircle(medalCx, medalCy, medalRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = frameDark })
        val initial = firstName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        canvas.drawText(
            initial,
            medalCx,
            medalCy + 18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = goldRibbon
                typeface = vaselineTf
                textSize = 54f
                textAlign = Paint.Align.CENTER
            }
        )
    }

    canvas.drawText(
        "CERTIFICAT DE RÉUSSITE",
        w / 2f,
        408f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameDark
            typeface = vaselineTf
            textSize = 36f
            textAlign = Paint.Align.CENTER
        }
    )

    val statsBoxRect = RectF(74f, 434f, w - 74f, 704f)
    canvas.drawRoundRect(statsBoxRect, 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#FBF2E2") })
    canvas.drawRoundRect(
        statsBoxRect,
        20f,
        20f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameDark
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
    )

    val totalReps = sets.sumOf { it.reps }
    val leftLines = listOf(
        "Durée : ${formatDurationHms(totalTimeSec)}",
        "Travail : ${formatDurationHms(workTimeSec)}",
        "Repos : ${formatDurationHms(pauseTimeSec)}"
    )
    val rightLines = listOf(
        "Calories : $estimatedCalories kcal",
        "Séries / Rép. : ${sets.size} • $totalReps",
        "Volume : ${String.format(Locale.FRANCE, "%.0f", totalVolumeKg)} kg"
    )
    val statTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 27f
    }
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = framePrimary }

    leftLines.forEachIndexed { idx, line ->
        val y = 510f + idx * 66f
        canvas.drawCircle(110f, y - 8f, 8f, dotPaint)
        canvas.drawText(line, 130f, y, statTextPaint)
    }
    rightLines.forEachIndexed { idx, line ->
        val y = 510f + idx * 66f
        canvas.drawCircle(560f, y - 8f, 8f, dotPaint)
        canvas.drawText(line, 580f, y, statTextPaint)
    }

    val leftSigRect = RectF(74f, 728f, 524f, 892f)
    val rightDateRect = RectF(556f, 728f, w - 74f, 892f)
    val boxBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#FBF2E2") }
    val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = frameDark
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    canvas.drawRoundRect(leftSigRect, 16f, 16f, boxBgPaint)
    canvas.drawRoundRect(leftSigRect, 16f, 16f, boxStrokePaint)
    canvas.drawRoundRect(rightDateRect, 16f, 16f, boxBgPaint)
    canvas.drawRoundRect(rightDateRect, 16f, 16f, boxStrokePaint)

    val boxTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 24f
        textAlign = Paint.Align.CENTER
    }
    val smallMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        typeface = vaselineTf
        textSize = 19f
        textAlign = Paint.Align.CENTER
    }

    canvas.drawText("SIGNATURE", leftSigRect.centerX(), 764f, boxTitlePaint)
    canvas.drawText(
        "Arnold Schwarzy",
        leftSigRect.centerX(),
        826f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameDark
            typeface = loadSignatureTypeface(context)
            textSize = 48f
            textAlign = Paint.Align.CENTER
        }
    )
    canvas.drawText("MUSCU TRACKER", leftSigRect.centerX(), 868f, smallMetaPaint)

    val nowDate = LocalDate.now()
    val nowTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.FRANCE))
    val formattedSlashDate = nowDate.format(DateTimeFormatter.ofPattern("dd / MM / yy", Locale.FRANCE))
    val placeLine = locationLabel.trim().ifEmpty { "Saint-Maurice" }

    canvas.drawText("DATE & LIEU", rightDateRect.centerX(), 764f, boxTitlePaint)
    canvas.drawText(
        formattedSlashDate,
        rightDateRect.centerX(),
        818f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameDark
            typeface = vaselineTf
            textSize = 32f
            textAlign = Paint.Align.CENTER
        }
    )
    canvas.drawText("$placeLine • $nowTime", rightDateRect.centerX(), 862f, smallMetaPaint)

    val bottomBannerRect = RectF(74f, 912f, w - 74f, 1004f)
    canvas.drawRoundRect(bottomBannerRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = framePrimary })
    canvas.drawRoundRect(
        bottomBannerRect,
        18f,
        18f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
    )

    val fortWord = if (isMale) "fort" else "forte"
    val bottomTopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = goldRibbon
        typeface = vaselineTf
        textSize = 24f
        textAlign = Paint.Align.CENTER
    }
    val bottomSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        typeface = vaselineTf
        textSize = 26f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("MUSCU TRACKER — Bravo !", w / 2f, 950f, bottomTopPaint)
    canvas.drawText("Continuez à progresser, vous êtes plus $fortWord", w / 2f, 988f, bottomSubPaint)

    return bmp
}

private fun createWorkoutShareBitmap(
    context: Context,
    format: ShareFormat,
    sessionName: String,
    sessionDateStr: String,
    startTime: String?,
    endTime: String?,
    sets: List<SetEntry>,
    totalVolumeKg: Double,
    estimatedCalories: Int,
    totalTimeSec: Int,
    workTimeSec: Int,
    pauseTimeSec: Int,
    avatarPath: String?,
    firstName: String = "",
    isMale: Boolean = true,
    blueTheme: Boolean = false,
    locationLabel: String = ""
): Bitmap {
    if (format == ShareFormat.STORY) {
        return createDiplomaStoryBitmap(
            context = context,
            sessionName = sessionName,
            firstName = firstName,
            avatarPath = avatarPath,
            sets = sets,
            totalVolumeKg = totalVolumeKg,
            estimatedCalories = estimatedCalories,
            totalTimeSec = totalTimeSec,
            workTimeSec = workTimeSec,
            pauseTimeSec = pauseTimeSec,
            isMale = isMale,
            blueTheme = blueTheme,
            locationLabel = locationLabel
        )
    }

    return createDiplomaFeedBitmap(
        context = context,
        sessionName = sessionName,
        firstName = firstName,
        avatarPath = avatarPath,
        sets = sets,
        totalVolumeKg = totalVolumeKg,
        estimatedCalories = estimatedCalories,
        totalTimeSec = totalTimeSec,
        workTimeSec = workTimeSec,
        pauseTimeSec = pauseTimeSec,
        isMale = isMale,
        blueTheme = blueTheme,
        locationLabel = locationLabel
    )
}

private fun shareWorkoutImage(
    context: Context,
    bitmap: Bitmap,
    fileName: String
) {
    try {
        val dir = File(context.cacheDir, "shared_images")
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Partager le compte rendu"))
    } catch (e: Exception) {
        Toast.makeText(context, "Erreur partage image : ${e.message}", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun ProfileAvatarBadge(
    firstName: String,
    avatarPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(avatarPath) {
        if (!avatarPath.isNullOrBlank()) {
            val file = File(avatarPath)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
        } else {
            null
        }
    }

    Surface(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = CreamSurface,
        border = BorderStroke(2.dp, InkBlack)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Photo de profil",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CreamSurface),
                contentAlignment = Alignment.Center
            ) {
                val initial = firstName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = InkBlack
                )
            }
        }
    }
}

@Composable
private fun PillActionButton(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (enabled) containerColor else DisabledGreyPill,
        border = BorderStroke(2.5.dp, InkBlack)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = if (enabled) contentColor else InkBlack,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun GoldPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    PillActionButton(
        text = text,
        containerColor = GoldPill,
        contentColor = InkBlack,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
private fun GreenPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    PillActionButton(
        text = text,
        containerColor = ActionGreen,
        contentColor = WhiteText,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
private fun RedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    PillActionButton(
        text = text,
        containerColor = ActionRed,
        contentColor = WhiteText,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
private fun CreamSelectorPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = CreamSurface,
        border = BorderStroke(1.5.dp, CreamMuted)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = InkBlack
            )
        }
    }
}

@Composable
private fun RepsDropdownBox(
    label: String,
    value: String,
    options: List<String>,
    expanded: Boolean,
    onExpandChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    innerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = CreamSurface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = InkBlack
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onExpandChange(true) },
                    shape = RoundedCornerShape(10.dp),
                    color = innerColor
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val display = value.ifBlank { "—" }
                        Text(
                            text = display,
                            style = TextStyle(
                                fontFamily = VaselineFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 31.sp,
                                color = if (value.isBlank()) GoldPill.copy(alpha = 0.45f) else GoldPill,
                                textAlign = TextAlign.Center
                            )
                        )
                    }
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { onExpandChange(false) },
                    containerColor = CreamSurface,
                    modifier = Modifier.heightIn(max = 260.dp)
                ) {
                    options.forEach { option ->
                        DropdownMenuItem(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            text = {
                                Text(
                                    text = option,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = InkBlack
                                )
                            },
                            onClick = {
                                onSelect(option)
                                onExpandChange(false)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeightDropdownPlusBox(
    label: String,
    value: String,
    options: List<String>,
    expanded: Boolean,
    onExpandChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    onAddHalfStep: () -> Unit,
    innerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = CreamSurface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = InkBlack
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onExpandChange(true) },
                        shape = RoundedCornerShape(10.dp),
                        color = innerColor
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = formatWeightDisplay(value),
                                style = TextStyle(
                                    fontFamily = VaselineFontFamily,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 31.sp,
                                    color = if (value.isBlank()) GoldPill.copy(alpha = 0.45f) else GoldPill,
                                    textAlign = TextAlign.Center
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { onExpandChange(false) },
                        containerColor = CreamSurface,
                        modifier = Modifier.heightIn(max = 260.dp)
                    ) {
                        options.forEach { option ->
                            DropdownMenuItem(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                text = {
                                    Text(
                                        text = "$option kg",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = InkBlack
                                    )
                                },
                                onClick = {
                                    onSelect(option)
                                    onExpandChange(false)
                                }
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(width = 46.dp, height = 52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onAddHalfStep),
                    shape = RoundedCornerShape(10.dp),
                    color = GoldPill,
                    border = BorderStroke(2.dp, InkBlack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "+",
                            style = TextStyle(
                                fontFamily = VaselineFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 28.sp,
                                color = InkBlack,
                                textAlign = TextAlign.Center
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MuscuTrackerApp(
    requestedScreen: String? = null,
    onConsumeRequestedScreen: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    DisposableEffect(context) {
        onDispose {
            cleanupApkDownloadWatcher(context.applicationContext)
        }
    }

    var blueTheme by remember { mutableStateOf(loadBlueTheme(context)) }
    val palette = remember(blueTheme) { paletteFor(blueTheme) }
    val chatRepository = remember { FirebaseGeneralChatRepository() }
    val privateChatRepository = remember { FirebasePrivateChatRepository() }
    val chatDirectoryRepository = remember { ChatDirectoryRepository() }
    val myChatSenderId = remember(context) { getOrCreateChatSenderId(context) }

    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateStatusText by remember {
        mutableStateOf("Version actuelle : v${getInstalledAppVersionName(context)}")
    }

    suspend fun applyUpdateCheckResult(result: UpdateCheckResult) {
        when (result) {
            is UpdateCheckResult.UpdateFound -> {
                availableUpdate = result.info
                updateStatusText = "Nouvelle version v${result.info.versionName} disponible !"
                showUpdateAvailableNotification(context, result.info)
            }
            is UpdateCheckResult.UpToDate -> {
                availableUpdate = null
                updateStatusText = "À jour (v${getInstalledAppVersionName(context)} • local=${result.localCode}, drive=${result.remoteCode})"
            }
            is UpdateCheckResult.Error -> {
                availableUpdate = null
                updateStatusText = "Erreur MAJ : ${result.reason}"
            }
        }
    }

    val colorScheme = lightColorScheme(
        primary = GoldPill,
        onPrimary = InkBlack,
        primaryContainer = CreamSurface,
        onPrimaryContainer = InkBlack,
        secondary = CreamSurface,
        onSecondary = InkBlack,
        secondaryContainer = CreamSurface,
        onSecondaryContainer = InkBlack,
        background = palette.bgTop,
        onBackground = WhiteText,
        surface = palette.cardSurface,
        onSurface = WhiteText,
        surfaceVariant = CreamSurface,
        onSurfaceVariant = InkBlack
    )

    val typography = remember {
        buildAppTypography(Typography())
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.bgTop, palette.bgBottom)
                    )
                )
        ) {
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { }

            val restored = remember { loadActiveSession(context) }
            val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

            var currentScreen by remember { mutableStateOf("workout") }
            var initialChatBaselineDone by remember { mutableStateOf(false) }
            var lastSeenMsgTs by remember { mutableLongStateOf(0L) }
            var gymStatus by remember { mutableStateOf(GymPresenceStatus(isAtGym = false)) }
            var liveLocationLabel by remember { mutableStateOf("") }
            var profileGymName by remember { mutableStateOf(loadUserGymName(context)) }
            var diplomaLocation by remember {
                mutableStateOf(loadDiplomaLocation(context, fallbackIsAtGym = false))
            }

            var profile by remember { mutableStateOf(loadUserProfile(context)) }
            var profileConfigured by remember { mutableStateOf(isProfileConfigured(context)) }
            var exerciseRecords by remember { mutableStateOf(loadExerciseRecords(context)) }
            var exerciseWeightUsage by remember { mutableStateOf(loadExerciseWeightUsage(context)) }

            var sessionName by remember { mutableStateOf(restored?.sessionName ?: "Séance Muscu") }
            var sessionNameCustomizedByUser by remember { mutableStateOf(false) }
            var sessionDateStr by remember { mutableStateOf(restored?.sessionDateStr ?: currentDateShortString()) }

            var startTime by remember { mutableStateOf(restored?.startTime) }
            var startMillis by remember { mutableStateOf(restored?.startMillis) }
            var endTime by remember { mutableStateOf(restored?.endTime) }
            var endMillis by remember { mutableStateOf(restored?.endMillis) }
            var lastSetMillis by remember { mutableStateOf(restored?.lastSetMillis) }

            var accumulatedActiveWorkSec by remember { mutableStateOf(restored?.accumulatedActiveWorkSec ?: 0) }
            var activeSegmentStartMillis by remember { mutableStateOf(restored?.activeSegmentStartMillis) }
            var sessionTimerRunning by remember { mutableStateOf(restored?.sessionTimerRunning ?: false) }
            var currentSetStartSec by remember { mutableStateOf(restored?.accumulatedActiveWorkSec ?: 0) }
            var plankAutoRestTriggeredForSet by remember { mutableStateOf(false) }

            val restoredMode = remember(restored) {
                try {
                    WorkoutMode.valueOf(restored?.workoutModeName ?: WorkoutMode.FREE.name)
                } catch (_: Exception) {
                    WorkoutMode.FREE
                }
            }
            var workoutMode by remember { mutableStateOf(restoredMode) }
            var programStepIndex by remember { mutableStateOf(restored?.programStepIndex ?: 0) }
            var targetSetsForStep by remember { mutableStateOf(restored?.targetSetsForStep ?: 3) }
            var setsDoneOnStep by remember { mutableStateOf(restored?.setsDoneOnStep ?: 0) }

            val initialMuscle = remember(restored) {
                val candidate = restored?.selectedMuscle
                if (!candidate.isNullOrBlank() && exercisesByMuscle.containsKey(candidate)) {
                    candidate
                } else {
                    muscles.first()
                }
            }
            var selectedMuscle by remember { mutableStateOf(initialMuscle) }
            var muscleMenuOpen by remember { mutableStateOf(false) }
            val muscleExercises = remember(selectedMuscle) {
                exercisesByMuscle[selectedMuscle].orEmpty()
            }
            val initialExercise = remember(restored, initialMuscle) {
                val available = exercisesByMuscle[initialMuscle].orEmpty()
                val candidate = restored?.selectedExercise
                if (!candidate.isNullOrBlank() && available.contains(candidate)) {
                    candidate
                } else {
                    available.firstOrNull() ?: ""
                }
            }
            var selectedExercise by remember { mutableStateOf(initialExercise) }
            var exerciseMenuOpen by remember { mutableStateOf(false) }

            var repsText by remember { mutableStateOf("") }
            var repsMenuOpen by remember { mutableStateOf(false) }
            var weightText by remember { mutableStateOf("") }
            var weightMenuOpen by remember { mutableStateOf(false) }

            var pauseStartMillis by remember { mutableStateOf(restored?.pauseStartMillis) }
            var pauseRunning by remember { mutableStateOf(restored?.pauseRunning ?: false) }
            var accumulatedPauseSec by remember { mutableStateOf(restored?.accumulatedPauseSec ?: 0) }
            var elapsedPauseSec by remember {
                mutableStateOf(
                    if (restored?.pauseRunning == true && restored.pauseStartMillis != null) {
                        ((System.currentTimeMillis() - restored.pauseStartMillis) / 1000L).toInt().coerceAtLeast(0)
                    } else {
                        0
                    }
                )
            }
            var lastCompletedRestSec by remember { mutableStateOf(restored?.lastCompletedRestSec) }

            val sets = remember {
                mutableStateListOf<SetEntry>().apply {
                    if (restored != null) addAll(restored.sets)
                }
            }

            fun persistFullState() {
                saveActiveSession(
                    context,
                    PersistedSession(
                        sessionName = sessionName,
                        sessionDateStr = sessionDateStr,
                        startTime = startTime,
                        startMillis = startMillis,
                        endTime = endTime,
                        endMillis = endMillis,
                        lastSetMillis = lastSetMillis,
                        pauseStartMillis = pauseStartMillis,
                        pauseRunning = pauseRunning,
                        accumulatedPauseSec = accumulatedPauseSec,
                        lastCompletedRestSec = lastCompletedRestSec,
                        accumulatedActiveWorkSec = accumulatedActiveWorkSec,
                        activeSegmentStartMillis = activeSegmentStartMillis,
                        sessionTimerRunning = sessionTimerRunning,
                        workoutModeName = workoutMode.name,
                        programStepIndex = programStepIndex,
                        targetSetsForStep = targetSetsForStep,
                        setsDoneOnStep = setsDoneOnStep,
                        selectedMuscle = selectedMuscle,
                        selectedExercise = selectedExercise,
                        sets = sets.toList()
                    )
                )
            }

            LaunchedEffect(requestedScreen) {
                if (!requestedScreen.isNullOrBlank()) {
                    currentScreen = requestedScreen
                    onConsumeRequestedScreen()
                }
            }

            LaunchedEffect(Unit) {
                registerCurrentFcmToken(context)
                registerUserPresence(context, profile.firstName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                checkingUpdate = true
                val res = checkAppUpdateDiagnostic(context)
                checkingUpdate = false
                applyUpdateCheckResult(res)
            }

            LaunchedEffect(profile.firstName) {
                val cleanAuthor = profile.firstName.trim().ifBlank { "Athlète" }.take(28)
                while (true) {
                    registerUserPresence(context, cleanAuthor)
                    runCatching {
                        chatDirectoryRepository.publishMember(
                            senderId = myChatSenderId,
                            displayName = cleanAuthor
                        )
                    }
                    delay(45_000L)
                }
            }

            LaunchedEffect(currentScreen) {
                if (currentScreen == "workout") {
                    if (!hasLocationPermission(context)) {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                    val status = checkAtFitnessParkDiderot(context)
                    gymStatus = status
                    val resolvedPlace = resolveLiveLocationLabel(context, status)
                    liveLocationLabel = resolvedPlace

                    if (status.isAtGym) {
                        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .getString(KEY_DIPLOMA_LOCATION, null)
                        if (saved.isNullOrBlank()) {
                            diplomaLocation = "Fitness Park Diderot"
                        }
                    }
                    if (!sessionNameCustomizedByUser && startTime == null) {
                        sessionName = buildAutoSessionName(
                            mode = workoutMode,
                            liveLocationLabel = resolvedPlace
                        )
                        persistFullState()
                    }
                }
            }

            LaunchedEffect(chatRepository, blueTheme, palette) {
                chatRepository.observeMessages()?.collectLatest { latestList ->
                    if (latestList.isEmpty()) return@collectLatest

                    try {
                        val topMessages = latestList.sortedByDescending { it.timestampMs }.take(3)
                        val arr = JSONArray()
                        topMessages.forEach { m ->
                            arr.put(
                                JSONObject().apply {
                                    put("author", extractChatAuthor(m))
                                    put("text", m.text)
                                    put("ts", m.timestampMs)
                                }
                            )
                        }
                        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_WIDGET_CHAT, arr.toString())
                            .apply()
                        TodaySessionsWidgetUpdater.refresh(context)
                    } catch (_: Exception) {
                    }

                    val prefs = context.getSharedPreferences("muscu_tracker_chat_prefs", Context.MODE_PRIVATE)
                    val newestMsg = latestList.maxByOrNull { it.timestampMs } ?: return@collectLatest

                    if (!initialChatBaselineDone) {
                        lastSeenMsgTs = maxOf(lastSeenMsgTs, newestMsg.timestampMs)
                        if (prefs.getLong("last_notified_chat_timestamp_ms", 0L) == 0L) {
                            prefs.edit().putLong("last_notified_chat_timestamp_ms", newestMsg.timestampMs).apply()
                        }
                        initialChatBaselineDone = true
                        return@collectLatest
                    }

                    val isTrulyNew = newestMsg.timestampMs > lastSeenMsgTs
                    lastSeenMsgTs = maxOf(lastSeenMsgTs, newestMsg.timestampMs)
                    if (!isTrulyNew) return@collectLatest

                    if (currentScreen != "chat") {
                        prefs.edit().putLong("last_notified_chat_timestamp_ms", newestMsg.timestampMs - 1L).apply()
                        notifyIncomingChatMessage(
                            context = context,
                            message = newestMsg,
                            mySenderId = myChatSenderId,
                            mainActivityClass = MainActivity::class.java,
                            themeColorInt = palette.bgTop.toArgb(),
                            isBlueTheme = blueTheme
                        )
                    } else {
                        prefs.edit().putLong("last_notified_chat_timestamp_ms", newestMsg.timestampMs).apply()
                    }
                }
            }

            val privateRecipientId by remember(currentScreen, profileConfigured) {
                mutableStateOf(
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "")
                        .orEmpty()
                        .trim()
                )
            }

            LaunchedEffect(privateChatRepository, myChatSenderId, privateRecipientId, currentScreen, blueTheme, palette) {
                if (privateRecipientId.isBlank()) return@LaunchedEffect
                var baselineDone = false
                var lastSeenPrivateTs = 0L

                privateChatRepository.observePrivateMessages(myChatSenderId, privateRecipientId)
                    .collectLatest { latestList ->
                        if (latestList.isEmpty()) return@collectLatest
                        val newestMsg = latestList.maxByOrNull { it.timestampMs } ?: return@collectLatest
                        val prefs = context.getSharedPreferences("muscu_tracker_chat_prefs", Context.MODE_PRIVATE)

                        if (!baselineDone) {
                            lastSeenPrivateTs = maxOf(lastSeenPrivateTs, newestMsg.timestampMs)
                            if (prefs.getLong("last_notified_private_chat_timestamp_ms", 0L) == 0L) {
                                prefs.edit().putLong("last_notified_private_chat_timestamp_ms", newestMsg.timestampMs).apply()
                            }
                            baselineDone = true
                            return@collectLatest
                        }

                        val isTrulyNew = newestMsg.timestampMs > lastSeenPrivateTs
                        lastSeenPrivateTs = maxOf(lastSeenPrivateTs, newestMsg.timestampMs)
                        if (!isTrulyNew) return@collectLatest

                        if (currentScreen != "private_chat" && newestMsg.senderId != myChatSenderId) {
                            prefs.edit().putLong("last_notified_private_chat_timestamp_ms", newestMsg.timestampMs - 1L).apply()
                            notifyIncomingPrivateChatMessage(
                                context = context,
                                message = newestMsg,
                                mySenderId = myChatSenderId,
                                mainActivityClass = MainActivity::class.java,
                                themeColorInt = palette.bgTop.toArgb(),
                                isBlueTheme = blueTheme
                            )
                        } else {
                            prefs.edit().putLong("last_notified_private_chat_timestamp_ms", newestMsg.timestampMs).apply()
                        }
                    }
            }

            var summarySessionName by remember { mutableStateOf(sessionName) }
            var summarySessionDateStr by remember { mutableStateOf(sessionDateStr) }
            var summaryStartTime by remember { mutableStateOf(startTime) }
            var summaryEndTime by remember { mutableStateOf(endTime) }
            val summarySets = remember { mutableStateListOf<SetEntry>() }
            var summaryTotalVolumeKg by remember { mutableStateOf(0.0) }
            var summaryEstimatedCalories by remember { mutableStateOf(0) }
            var summaryTotalTimeSec by remember { mutableStateOf(0) }
            var summaryWorkTimeSec by remember { mutableStateOf(0) }
            var summaryPauseTimeSec by remember { mutableStateOf(0) }

            var recipientEmail by remember { mutableStateOf(getSavedEmail(context)) }

            fun applyExerciseDefaults(exercise: String, fallbackValue: Int? = null) {
                if (isGainageExercise(exercise)) {
                    weightText = "0"
                    val rec = exerciseRecords[exercise]
                    val targetVal = fallbackValue
                        ?: rec?.let { if (it.lastReps > 0) it.lastReps else it.repsAtMax }
                        ?: 30
                    repsText = if (targetVal > 0) targetVal.toString() else "30"
                    return
                }

                val mostUsedWeight = getMostUsedWeightForExercise(exerciseWeightUsage, exercise)
                val rec = exerciseRecords[exercise]
                val refWeight = mostUsedWeight ?: rec?.maxWeightKg?.takeIf { it > 0.0 }
                if (refWeight != null) {
                    weightText = formatWeightNumber(refWeight)
                }

                val targetVal = fallbackValue ?: rec?.let { if (it.lastReps > 0) it.lastReps else it.repsAtMax }
                if (targetVal != null && targetVal > 0) {
                    repsText = targetVal.toString()
                }
            }

            fun loadStepAt(index: Int, mode: WorkoutMode) {
                val steps = when (mode) {
                    WorkoutMode.UPPER -> upperBodyProgram
                    WorkoutMode.LOWER -> lowerBodyProgram
                    WorkoutMode.FREE -> return
                }
                if (steps.isEmpty()) return
                val safeIdx = ((index % steps.size) + steps.size) % steps.size
                programStepIndex = safeIdx
                val step = steps[safeIdx]
                targetSetsForStep = step.defaultSets
                setsDoneOnStep = 0
                selectedMuscle = step.muscle
                val firstEx = exercisesByMuscle[step.muscle].orEmpty().firstOrNull() ?: ""
                selectedExercise = firstEx
                val stepDefault = if (isGainageExercise(firstEx)) 30 else step.defaultReps
                applyExerciseDefaults(firstEx, fallbackValue = stepDefault)
                persistFullState()
            }

            fun activateProgramMode(mode: WorkoutMode) {
                workoutMode = mode
                if (!sessionNameCustomizedByUser) {
                    sessionName = buildAutoSessionName(
                        mode = mode,
                        liveLocationLabel = liveLocationLabel
                    )
                }
                if (mode != WorkoutMode.FREE) {
                    loadStepAt(0, mode)
                } else {
                    persistFullState()
                }
            }

            fun advanceProgramStep() {
                if (workoutMode == WorkoutMode.FREE) return
                loadStepAt(programStepIndex + 1, workoutMode)
            }

            LaunchedEffect(Unit) {
                val steps = when (workoutMode) {
                    WorkoutMode.UPPER -> upperBodyProgram
                    WorkoutMode.LOWER -> lowerBodyProgram
                    WorkoutMode.FREE -> null
                }
                val fallbackVal = steps?.getOrNull(programStepIndex % steps.size)?.let { step ->
                    if (isGainageExercise(selectedExercise)) 30 else step.defaultReps
                }
                applyExerciseDefaults(selectedExercise, fallbackValue = fallbackVal)
            }

            fun computeExercisesTimerSec(): Int {
                val liveSegmentSec = if (sessionTimerRunning && activeSegmentStartMillis != null) {
                    ((System.currentTimeMillis() - (activeSegmentStartMillis ?: 0L)) / 1000L)
                        .toInt()
                        .coerceAtLeast(0)
                } else {
                    0
                }
                return (accumulatedActiveWorkSec + liveSegmentSec).coerceAtLeast(0)
            }

            fun pauseExercisesTimer(now: Long) {
                if (sessionTimerRunning && activeSegmentStartMillis != null) {
                    val delta = ((now - (activeSegmentStartMillis ?: now)) / 1000L)
                        .toInt()
                        .coerceAtLeast(0)
                    accumulatedActiveWorkSec += delta
                }
                activeSegmentStartMillis = null
                sessionTimerRunning = false
            }

            fun resumeExercisesTimer(now: Long) {
                if (!sessionTimerRunning) {
                    activeSegmentStartMillis = now
                    sessionTimerRunning = true
                }
            }

            var liveSessionSec by remember { mutableStateOf(computeExercisesTimerSec()) }

            fun completeCurrentSet(playEndGong: Boolean, toastMessage: String? = null) {
                val reps = repsText.toIntOrNull()
                val weight = weightText.replace(",", ".").toDoubleOrNull()
                if (reps != null && reps > 0 && weight != null && weight >= 0.0) {
                    val nowMillis = System.currentTimeMillis()
                    if (startTime == null) {
                        startTime = currentTimeString()
                        startMillis = nowMillis
                        endTime = "En cours"
                    }

                    val restBeforeThisSet = lastCompletedRestSec
                        ?: lastSetMillis?.let { ((nowMillis - it) / 1000L).toInt() }

                    lastSetMillis = nowMillis
                    lastCompletedRestSec = null

                    val exName = selectedExercise.ifBlank {
                        muscleExercises.firstOrNull() ?: "Exercice"
                    }
                    val previousMax = exerciseRecords[exName]?.maxWeightKg ?: 0.0
                    val isNewMax = weight > previousMax && previousMax > 0.0

                    sets.add(
                        SetEntry(
                            muscle = selectedMuscle,
                            exercise = exName,
                            reps = reps,
                            weightKg = weight,
                            restSeconds = restBeforeThisSet,
                            timeStr = currentShortTimeString(),
                            timeMillis = nowMillis
                        )
                    )

                    exerciseRecords = updateExerciseRecord(
                        context = context,
                        currentMap = exerciseRecords,
                        exercise = exName,
                        reps = reps,
                        weightKg = weight,
                        timestampMillis = nowMillis
                    )
                    exerciseWeightUsage = updateExerciseWeightUsage(
                        context = context,
                        currentUsage = exerciseWeightUsage,
                        exercise = exName,
                        weightKg = weight
                    )

                    if (workoutMode != WorkoutMode.FREE) {
                        setsDoneOnStep += 1
                        if (setsDoneOnStep >= targetSetsForStep) {
                            advanceProgramStep()
                        }
                    }

                    pauseExercisesTimer(nowMillis)
                    plankAutoRestTriggeredForSet = false
                    liveSessionSec = computeExercisesTimerSec()
                    pauseStartMillis = nowMillis
                    elapsedPauseSec = 0
                    pauseRunning = true
                    if (playEndGong) {
                        playGongSound(GongCue.END_SET)
                    }
                    val finalToast = when {
                        !toastMessage.isNullOrBlank() -> toastMessage
                        isNewMax -> "Nouveau record $exName : ${formatWeightDisplay(weight.toString())} kg !"
                        else -> null
                    }
                    if (!finalToast.isNullOrBlank()) {
                        Toast.makeText(context, finalToast, Toast.LENGTH_SHORT).show()
                    }

                    persistFullState()
                    val newVol = sets.sumOf { it.reps * it.weightKg }
                    WorkoutForegroundService.startOrUpdate(context, sets.size, newVol)
                    TodaySessionsWidgetUpdater.refresh(context)
                } else {
                    val msg = if (isGainageExercise(selectedExercise)) {
                        "Saisis un timing (en secondes) et un poids valides"
                    } else {
                        "Saisis un nombre de répétitions et un poids valides"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }

            LaunchedEffect(sessionTimerRunning, liveSessionSec, selectedExercise, repsText) {
                if (
                    sessionTimerRunning &&
                    !plankAutoRestTriggeredForSet &&
                    isGainageExercise(selectedExercise)
                ) {
                    val targetSec = repsText.toIntOrNull() ?: 0
                    val activeSetElapsedSec = (liveSessionSec - currentSetStartSec).coerceAtLeast(0)
                    val remaining = targetSec - activeSetElapsedSec
                    if (targetSec > 0 && remaining in 1..5) {
                        playGongSound(GongCue.COUNTDOWN_BEEP)
                    }
                    if (targetSec > 0 && activeSetElapsedSec >= targetSec) {
                        plankAutoRestTriggeredForSet = true
                        playGongSound(GongCue.PLANK_DONE)
                        completeCurrentSet(
                            playEndGong = false,
                            toastMessage = "Timing gainage (${targetSec}s) terminé • Repos lancé"
                        )
                    }
                }
            }

            fun resetSessionForNextWorkout(startImmediately: Boolean = false) {
                val now = System.currentTimeMillis()
                sessionDateStr = currentDateShortString()
                sessionNameCustomizedByUser = false
                sessionName = buildAutoSessionName(
                    mode = workoutMode,
                    liveLocationLabel = liveLocationLabel
                )
                startTime = if (startImmediately) currentTimeString() else null
                startMillis = if (startImmediately) now else null
                endTime = if (startImmediately) "En cours" else null
                endMillis = null
                lastSetMillis = null
                pauseRunning = false
                pauseStartMillis = null
                accumulatedPauseSec = 0
                elapsedPauseSec = 0
                lastCompletedRestSec = null
                accumulatedActiveWorkSec = 0
                activeSegmentStartMillis = null
                sessionTimerRunning = false
                currentSetStartSec = 0
                plankAutoRestTriggeredForSet = false
                liveSessionSec = 0
                setsDoneOnStep = 0
                sets.clear()
            }

            LaunchedEffect(pauseRunning, pauseStartMillis) {
                while (pauseRunning && pauseStartMillis != null) {
                    elapsedPauseSec = ((System.currentTimeMillis() - (pauseStartMillis ?: 0L)) / 1000L).toInt()
                    delay(500L)
                }
            }

            LaunchedEffect(sessionTimerRunning, activeSegmentStartMillis, accumulatedActiveWorkSec) {
                liveSessionSec = computeExercisesTimerSec()
                while (sessionTimerRunning && activeSegmentStartMillis != null) {
                    liveSessionSec = computeExercisesTimerSec()
                    delay(250L)
                }
            }

            val totalVolume = sets.sumOf { it.reps * it.weightKg }
            val activePauseSec = if (pauseRunning && pauseStartMillis != null) {
                ((System.currentTimeMillis() - (pauseStartMillis ?: 0L)) / 1000L).toInt().coerceAtLeast(0)
            } else {
                0
            }
            val totalPauseSec = accumulatedPauseSec + activePauseSec
            val totalSessionSec = if (startMillis != null) {
                val endRef = endMillis ?: System.currentTimeMillis()
                ((endRef - (startMillis ?: 0L)) / 1000L).toInt().coerceAtLeast(0)
            } else {
                0
            }
            val workTimeSec = if (liveSessionSec > 0) liveSessionSec else (totalSessionSec - totalPauseSec).coerceAtLeast(0)

            val estimatedCalories = remember(
                sets.size,
                sets.sumOf { it.reps },
                totalVolume,
                totalSessionSec,
                workTimeSec,
                profile
            ) {
                estimateCaloriesWithModel(
                    sets = sets,
                    totalTimeSec = totalSessionSec,
                    workTimeSec = workTimeSec,
                    profile = profile
                )
            }

            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = CreamSurface,
                        drawerContentColor = InkBlack,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(16.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "Muscu Tracker",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = InkBlack
                            )
                            HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))

                            NavigationDrawerItem(
                                label = { Text("Séance", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "workout",
                                onClick = {
                                    currentScreen = "workout"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Références & Records", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "records",
                                onClick = {
                                    currentScreen = "records"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Programme abdos maison", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "abs_program",
                                onClick = {
                                    if (!sessionNameCustomizedByUser && startTime == null) {
                                        sessionName = buildAutoSessionName(
                                            mode = workoutMode,
                                            liveLocationLabel = liveLocationLabel,
                                            isAbsProgram = true
                                        )
                                    }
                                    currentScreen = "abs_program"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Profil", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "profile",
                                onClick = {
                                    currentScreen = "profile"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Compte rendu & Partage", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "summary",
                                onClick = {
                                    currentScreen = "summary"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Tchat général", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "chat",
                                onClick = {
                                    currentScreen = "chat"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Tchat privé", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "private_chat",
                                onClick = {
                                    currentScreen = "private_chat"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Mode d'emploi", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "guide",
                                onClick = {
                                    currentScreen = "guide"
                                    scope.launch { drawerState.close() }
                                }
                            )

                            HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                            Text(
                                "Affichage",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Thème bleu",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = InkBlack
                                )
                                Switch(
                                    checked = blueTheme,
                                    onCheckedChange = { checked ->
                                        blueTheme = checked
                                        saveBlueTheme(context, checked)
                                        TodaySessionsWidgetUpdater.refresh(context)
                                    }
                                )
                            }

                            HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                            Text(
                                "Mises à jour",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack
                            )

                            Text(
                                text = updateStatusText,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = InkBlack
                            )

                            val pendingUpdate = availableUpdate
                            if (pendingUpdate != null) {
                                if (pendingUpdate.notes.isNotBlank()) {
                                    Text(
                                        text = pendingUpdate.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkBlack.copy(alpha = 0.8f)
                                    )
                                }
                                GoldPillButton(
                                    text = "Télécharger la v${pendingUpdate.versionName}",
                                    onClick = {
                                        downloadAndInstallApkUpdate(context, pendingUpdate)
                                        scope.launch { drawerState.close() }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            OutlinedButton(
                                enabled = !checkingUpdate,
                                onClick = {
                                    scope.launch {
                                        checkingUpdate = true
                                        updateStatusText = "Vérification sur Drive..."
                                        val res = checkAppUpdateDiagnostic(context)
                                        checkingUpdate = false
                                        applyUpdateCheckResult(res)
                                        when (res) {
                                            is UpdateCheckResult.UpdateFound -> {
                                                downloadAndInstallApkUpdate(context, res.info)
                                                drawerState.close()
                                            }
                                            is UpdateCheckResult.UpToDate -> {
                                                Toast.makeText(
                                                    context,
                                                    "Application déjà à jour (v${getInstalledAppVersionName(context)})",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            is UpdateCheckResult.Error -> {
                                                Toast.makeText(
                                                    context,
                                                    "Erreur MAJ : ${res.reason}",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (checkingUpdate) "Recherche..." else "Vérifier la mise à jour",
                                    color = InkBlack,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            ) {
                when (currentScreen) {
                    "records" -> {
                        RecordsScreen(
                            palette = palette,
                            records = exerciseRecords,
                            weightUsage = exerciseWeightUsage,
                            onSaveExerciseData = { muscle, exercise, refWeightKg, maxWeightKg, repsAtMax ->
                                exerciseRecords = setManualExerciseRecord(
                                    context = context,
                                    currentMap = exerciseRecords,
                                    exercise = exercise,
                                    maxWeightKg = maxWeightKg,
                                    repsAtMax = repsAtMax
                                )
                                if (!isGainageExercise(exercise) && refWeightKg > 0.0) {
                                    exerciseWeightUsage = setReferenceWeightForExercise(
                                        context = context,
                                        currentUsage = exerciseWeightUsage,
                                        exercise = exercise,
                                        weightKg = refWeightKg
                                    )
                                }
                                if (selectedExercise == exercise) {
                                    selectedMuscle = muscle
                                    applyExerciseDefaults(exercise)
                                }
                                Toast.makeText(context, "Références enregistrées pour $exercise", Toast.LENGTH_SHORT).show()
                            },
                            onSelectExerciseForWorkout = { muscle, exercise ->
                                selectedMuscle = muscle
                                selectedExercise = exercise
                                applyExerciseDefaults(exercise)
                                persistFullState()
                                currentScreen = "workout"
                            },
                            onBackToWorkout = { currentScreen = "workout" }
                        )
                    }

                    "abs_program" -> {
                        HomeAbsProgramScreen(
                            palette = palette,
                            onLogAbsSet = { exName, targetValue, weightKg, restSec, workSec, nowMillis ->
                                if (startTime == null) {
                                    startTime = currentTimeString()
                                    startMillis = nowMillis
                                    endTime = "En cours"
                                }
                                val restBeforeThisSet = lastCompletedRestSec
                                    ?: lastSetMillis?.let { ((nowMillis - it) / 1000L).toInt() }
                                    ?: restSec
                                lastSetMillis = nowMillis
                                lastCompletedRestSec = restSec

                                accumulatedActiveWorkSec += workSec.coerceAtLeast(0)
                                if (restBeforeThisSet > 0) {
                                    accumulatedPauseSec += restBeforeThisSet
                                }
                                liveSessionSec = computeExercisesTimerSec()

                                sets.add(
                                    SetEntry(
                                        muscle = "Abdominaux",
                                        exercise = exName,
                                        reps = targetValue,
                                        weightKg = weightKg,
                                        restSeconds = restBeforeThisSet,
                                        timeStr = currentShortTimeString(),
                                        timeMillis = nowMillis
                                    )
                                )
                                exerciseRecords = updateExerciseRecord(
                                    context = context,
                                    currentMap = exerciseRecords,
                                    exercise = exName,
                                    reps = targetValue,
                                    weightKg = weightKg,
                                    timestampMillis = nowMillis
                                )
                                if (weightKg > 0.0) {
                                    exerciseWeightUsage = updateExerciseWeightUsage(
                                        context = context,
                                        currentUsage = exerciseWeightUsage,
                                        exercise = exName,
                                        weightKg = weightKg
                                    )
                                }
                                persistFullState()
                                WorkoutForegroundService.startOrUpdate(context, sets.size, sets.sumOf { it.reps * it.weightKg })
                                TodaySessionsWidgetUpdater.refresh(context)
                                Toast.makeText(context, "Ajouté : $exName ($targetValue)", Toast.LENGTH_SHORT).show()
                            },
                            onBackToWorkout = { currentScreen = "workout" }
                        )
                    }

                    "profile" -> {
                        val currentRecipientId = remember {
                            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                .getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "")
                                .orEmpty()
                        }
                        ProfileScreen(
                            currentProfile = profile,
                            currentGymName = profileGymName,
                            currentPrivateRecipientId = currentRecipientId,
                            myChatSenderId = myChatSenderId,
                            palette = palette,
                            directoryRepository = chatDirectoryRepository,
                            onSaveProfile = { updated, gymName, recipientId ->
                                saveUserProfile(context, updated)
                                saveUserGymName(context, gymName)
                                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                    .edit()
                                    .putString(KEY_PRIVATE_CHAT_RECIPIENT_ID, recipientId.trim())
                                    .apply()
                                profile = updated
                                profileGymName = gymName.trim()
                                if (profileGymName.isNotBlank()) {
                                    diplomaLocation = profileGymName
                                    saveDiplomaLocation(context, profileGymName)
                                }
                                profileConfigured = true
                                registerUserPresence(context, updated.firstName)
                                scope.launch {
                                    runCatching {
                                        chatDirectoryRepository.publishMember(
                                            senderId = myChatSenderId,
                                            displayName = updated.firstName
                                        )
                                    }
                                }
                                currentScreen = "workout"
                                Toast.makeText(context, "Profil enregistré", Toast.LENGTH_SHORT).show()
                            },
                            onCancel = { currentScreen = "workout" }
                        )
                    }

                    "summary" -> {
                        SummaryScreen(
                            profile = profile,
                            profileConfigured = profileConfigured,
                            palette = palette,
                            locationLabel = diplomaLocation,
                            onLocationChange = {
                                diplomaLocation = it
                                saveDiplomaLocation(context, it)
                            },
                            onOpenProfile = { currentScreen = "profile" },
                            sessionName = summarySessionName,
                            onSessionNameChange = { summarySessionName = it },
                            sessionDateStr = summarySessionDateStr,
                            startTime = summaryStartTime,
                            endTime = summaryEndTime,
                            sets = summarySets,
                            totalVolumeKg = summaryTotalVolumeKg,
                            estimatedCalories = summaryEstimatedCalories,
                            totalTimeSec = summaryTotalTimeSec,
                            workTimeSec = summaryWorkTimeSec,
                            pauseTimeSec = summaryPauseTimeSec,
                            recipientEmail = recipientEmail,
                            onEmailChange = {
                                recipientEmail = it
                                saveEmail(context, it)
                            },
                            onShareImageFormat = { format ->
                                val bmp = createWorkoutShareBitmap(
                                    context = context,
                                    format = format,
                                    sessionName = summarySessionName,
                                    sessionDateStr = summarySessionDateStr,
                                    startTime = summaryStartTime,
                                    endTime = summaryEndTime,
                                    sets = summarySets,
                                    totalVolumeKg = summaryTotalVolumeKg,
                                    estimatedCalories = summaryEstimatedCalories,
                                    totalTimeSec = summaryTotalTimeSec,
                                    workTimeSec = summaryWorkTimeSec,
                                    pauseTimeSec = summaryPauseTimeSec,
                                    avatarPath = profile.avatarPath,
                                    firstName = profile.firstName,
                                    isMale = profile.isMale,
                                    blueTheme = blueTheme,
                                    locationLabel = diplomaLocation
                                )
                                val suffix = if (format == ShareFormat.STORY) "story" else "feed"
                                shareWorkoutImage(
                                    context = context,
                                    bitmap = bmp,
                                    fileName = "muscu_${suffix}_${currentFileStamp()}.png"
                                )
                            },
                            onExportAndSendFit = {
                                if (summarySets.isEmpty()) {
                                    Toast.makeText(context, "Aucune série à exporter", Toast.LENGTH_SHORT).show()
                                    return@SummaryScreen
                                }
                                try {
                                    val fitBytes = buildWorkoutFit(context, summarySets, profile)
                                    val stamp = currentFileStamp()
                                    val fileName = "muscu_$stamp.fit"
                                    val summary = buildString {
                                        appendLine(summarySessionName.ifBlank { "Séance Muscu Tracker" })
                                        if (profile.firstName.isNotBlank()) {
                                            appendLine("Athlète : ${profile.firstName}")
                                        }
                                        appendLine("Date : $summarySessionDateStr")
                                        if (diplomaLocation.isNotBlank()) {
                                            appendLine("Lieu : $diplomaLocation")
                                        }
                                        appendLine("Début : ${summaryStartTime ?: "—"}")
                                        appendLine("Fin : ${summaryEndTime ?: "—"}")
                                        appendLine("Séries : ${summarySets.size}")
                                        appendLine("Volume total : ${String.format(Locale.FRANCE, "%.1f", summaryTotalVolumeKg)} kg")
                                        appendLine("Dépense calorique estimée : $summaryEstimatedCalories kcal")
                                        appendLine("Temps complet : ${formatDurationHms(summaryTotalTimeSec)}")
                                        appendLine("Temps de travail : ${formatDurationHms(summaryWorkTimeSec)}")
                                        appendLine("Temps de repos : ${formatDurationHms(summaryPauseTimeSec)}")
                                        appendLine("Fichier joint : $fileName")
                                    }
                                    saveFitToDownloadsAndSendEmail(
                                        context = context,
                                        bytes = fitBytes,
                                        fileName = fileName,
                                        recipientEmail = recipientEmail,
                                        summaryText = summary
                                    )
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Erreur génération .FIT : ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            },
                            onExportForGarminAndOpen = {
                                if (summarySets.isEmpty()) {
                                    Toast.makeText(context, "Aucune série à exporter", Toast.LENGTH_SHORT).show()
                                    return@SummaryScreen
                                }
                                try {
                                    val fitBytes = buildWorkoutFit(context, summarySets, profile)
                                    val fileName = "muscu_${currentFileStamp()}.fit"
                                    saveFitToAppFolderAndOpenGarminImport(
                                        context = context,
                                        bytes = fitBytes,
                                        fileName = fileName
                                    )
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Erreur génération .FIT : ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            },
                            onBackToWorkout = { currentScreen = "workout" }
                        )
                    }

                    "chat" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CreamSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                OnlineUsersBanner()
                            }
                            GeneralChatScreen(
                                defaultAuthorName = profile.firstName,
                                cardSurfaceColor = palette.cardSurface,
                                creamSurfaceColor = CreamSurface,
                                goldPillColor = GoldPill,
                                inkBlackColor = InkBlack,
                                whiteTextColor = WhiteText,
                                onBackToWorkout = { currentScreen = "workout" },
                                repository = chatRepository,
                                authorAvatarPath = profile.avatarPath
                            )
                        }
                    }

                    "private_chat" -> {
                        val savedRecipientId = remember(currentScreen) {
                            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                .getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "")
                                .orEmpty()
                        }
                        val directoryMembers by remember(chatDirectoryRepository, myChatSenderId) {
                            chatDirectoryRepository.observeMembers(excludeSenderId = myChatSenderId)
                        }.collectAsState(initial = emptyList())
                        val recipientDisplayName = directoryMembers
                            .firstOrNull { it.senderId == savedRecipientId }
                            ?.displayName
                            ?.ifBlank { null }
                            ?: savedRecipientId.take(8).ifBlank { "Destinataire" }

                        PrivateChatScreen(
                            recipientSenderId = savedRecipientId,
                            recipientName = recipientDisplayName,
                            defaultAuthorName = profile.firstName,
                            cardSurfaceColor = palette.cardSurface,
                            creamSurfaceColor = CreamSurface,
                            goldPillColor = GoldPill,
                            inkBlackColor = InkBlack,
                            whiteTextColor = WhiteText,
                            onBackToWorkout = { currentScreen = "workout" },
                            onOpenProfile = { currentScreen = "profile" },
                            repository = privateChatRepository,
                            authorAvatarPath = profile.avatarPath
                        )
                    }

                    "guide" -> {
                        GuideScreen(
                            palette = palette,
                            onBackToWorkout = { currentScreen = "workout" }
                        )
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    CreamSelectorPill(
                                        text = if (availableUpdate != null) "Menu • MAJ" else "Menu",
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.height(36.dp)
                                    )
                                    ProfileAvatarBadge(
                                        firstName = profile.firstName,
                                        avatarPath = profile.avatarPath,
                                        onClick = { currentScreen = "profile" },
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Muscu Tracker",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black,
                                            color = WhiteText,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        val statusLine = when {
                                            gymStatus.isAtGym -> "$sessionDateStr • FP Diderot"
                                            liveLocationLabel.isNotBlank() -> "$sessionDateStr • $liveLocationLabel"
                                            else -> "$sessionDateStr • ${startTime ?: "—"} → ${endTime ?: "—"}"
                                        }
                                        Text(
                                            text = statusLine,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (gymStatus.isAtGym) GoldPill else CreamSurface,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = CreamSurface,
                                    border = BorderStroke(1.5.dp, InkBlack)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        Text(
                                            text = "${String.format(Locale.FRANCE, "%.0f", totalVolume)} kg",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Black,
                                            color = InkBlack,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "$estimatedCalories kcal",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (blueTheme) BlueInner else CrimsonInner,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CreamSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { currentScreen = "chat" }
                            ) {
                                OnlineUsersBanner()
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CreamSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                    Text(
                                        text = "Nom de la séance",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (blueTheme) BlueInner else CrimsonInner
                                    )
                                    BasicTextField(
                                        value = sessionName,
                                        onValueChange = {
                                            sessionName = it
                                            sessionNameCustomizedByUser = true
                                            persistFullState()
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontFamily = VaselineFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                            color = InkBlack
                                        ),
                                        cursorBrush = SolidColor(InkBlack),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    )
                                }
                            }

                            if (!profileConfigured) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = CreamSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { currentScreen = "profile" }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Renseigne ton profil (poids, taille, âge) pour une meilleure comptabilité des calories.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = InkBlack,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = GoldPill,
                                            border = BorderStroke(2.dp, InkBlack)
                                        ) {
                                            Text(
                                                text = "Compléter →",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Black,
                                                color = InkBlack,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            val isSessionStarted = startTime != null
                            if (!isSessionStarted) {
                                GreenPillButton(
                                    text = "Démarrer la séance",
                                    onClick = {
                                        resetSessionForNextWorkout(startImmediately = true)
                                        persistFullState()
                                        WorkoutForegroundService.startOrUpdate(context, 0, 0.0)
                                        TodaySessionsWidgetUpdater.refresh(context)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                RedPillButton(
                                    text = "Terminer la séance",
                                    onClick = {
                                        val now = System.currentTimeMillis()
                                        val completedDate = LocalDate.now()
                                        val effectiveStartTime = startTime ?: currentTimeString()
                                        val effectiveStartMillis = startMillis ?: now

                                        pauseExercisesTimer(now)
                                        val finalWorkSec = computeExercisesTimerSec()

                                        val finalPauseSec = if (pauseRunning && pauseStartMillis != null) {
                                            val sec = ((now - (pauseStartMillis ?: now)) / 1000L)
                                                .toInt()
                                                .coerceAtLeast(1)
                                            accumulatedPauseSec + sec
                                        } else {
                                            accumulatedPauseSec
                                        }

                                        val finalTotalSec = ((now - effectiveStartMillis) / 1000L)
                                            .toInt()
                                            .coerceAtLeast(0)
                                        val finalName = finalizeSessionName(sessionName, completedDate)
                                        val finalEndTime = currentTimeString()

                                        summarySessionName = finalName
                                        summarySessionDateStr = sessionDateStr
                                        summaryStartTime = effectiveStartTime
                                        summaryEndTime = finalEndTime
                                        summarySets.clear()
                                        summarySets.addAll(sets)
                                        summaryTotalVolumeKg = totalVolume
                                        summaryEstimatedCalories = estimatedCalories
                                        summaryTotalTimeSec = finalTotalSec
                                        summaryWorkTimeSec = finalWorkSec
                                        summaryPauseTimeSec = finalPauseSec

                                        if (summarySets.isNotEmpty()) {
                                            SessionLog.add(
                                                context,
                                                FinishedSession(
                                                    dateIso = completedDate.toString(),
                                                    name = finalName,
                                                    startTime = effectiveStartTime,
                                                    endTime = finalEndTime,
                                                    sets = summarySets.size,
                                                    reps = summarySets.sumOf { it.reps },
                                                    volumeKg = totalVolume,
                                                    kcal = estimatedCalories,
                                                    totalSec = finalTotalSec
                                                )
                                            )
                                        }

                                        val recipientId = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                            .getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "")
                                            .orEmpty()
                                            .trim()

                                        if (summarySets.isNotEmpty() && recipientId.isNotBlank()) {
                                            val summaryText = buildString {
                                                appendLine("Bilan $finalName")
                                                appendLine("${summarySets.size} séries • ${summarySets.sumOf { it.reps }} rép. • ${String.format(Locale.FRANCE, "%.0f", totalVolume)} kg • $estimatedCalories kcal")
                                                append("Total ${formatDurationHms(finalTotalSec)} (travail ${formatDurationHms(finalWorkSec)}, repos ${formatDurationHms(finalPauseSec)})")
                                            }
                                            val fitFileName = "muscu_${currentFileStamp()}.fit"
                                            val fitBase64 = runCatching {
                                                val bytes = buildWorkoutFit(context, summarySets.toList(), profile)
                                                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                                                if (encoded.length <= 700_000) encoded else null
                                            }.getOrNull()

                                            scope.launch {
                                                runCatching {
                                                    val avatarB64 = encodeAvatarBase64FromPath(profile.avatarPath)
                                                    privateChatRepository.sendPrivateMessage(
                                                        mySenderId = myChatSenderId,
                                                        recipientSenderId = recipientId,
                                                        message = ChatMessage(
                                                            id = java.util.UUID.randomUUID().toString(),
                                                            senderId = myChatSenderId,
                                                            author = profile.firstName.ifBlank { "Athlète" },
                                                            text = summaryText,
                                                            timestampMs = now,
                                                            authorAvatarBase64 = avatarB64,
                                                            attachmentName = if (fitBase64 != null) fitFileName else null,
                                                            attachmentBase64 = fitBase64
                                                        )
                                                    )
                                                }
                                            }
                                        }

                                        if (summarySets.isNotEmpty()) {
                                            val fitFileName = "muscu_${currentFileStamp()}.fit"
                                            val setsSnapshot = summarySets.toList()
                                            scope.launch(Dispatchers.IO) {
                                                val savedPath = runCatching {
                                                    val fitBytes = buildWorkoutFit(context, setsSnapshot, profile)
                                                    saveFitBytesToDocuments(
                                                        context = context,
                                                        bytes = fitBytes,
                                                        fileName = fitFileName,
                                                        subFolder = "MuscuTracker"
                                                    )
                                                }.getOrNull()

                                                withContext(Dispatchers.Main) {
                                                    if (savedPath != null) {
                                                        Toast.makeText(context, "FIT enregistré : $savedPath", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "Échec sauvegarde auto .FIT dans Documents", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        }

                                        resetSessionForNextWorkout(startImmediately = false)
                                        clearActiveSession(context)
                                        WorkoutForegroundService.stop(context)
                                        TodaySessionsWidgetUpdater.refresh(context)
                                        currentScreen = "summary"
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = palette.cardSurface
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Série en cours",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black,
                                            color = WhiteText
                                        )
                                        Text(
                                            text = formatDurationHms(liveSessionSec),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black,
                                            color = if (sessionTimerRunning) GoldPill else WhiteText
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        WorkoutMode.entries.forEach { mode ->
                                            val selected = workoutMode == mode
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(40.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .clickable { activateProgramMode(mode) },
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (selected) GoldPill else CreamSurface,
                                                border = BorderStroke(if (selected) 2.dp else 1.dp, InkBlack)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                                    Text(
                                                        text = mode.label,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Black,
                                                        color = InkBlack,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (workoutMode != WorkoutMode.FREE) {
                                        val steps = if (workoutMode == WorkoutMode.UPPER) upperBodyProgram else lowerBodyProgram
                                        val currentStep = steps[programStepIndex % steps.size]
                                        val remainingSets = (targetSetsForStep - setsDoneOnStep).coerceAtLeast(0)
                                        val currentSetNumber = (setsDoneOnStep + 1).coerceAtMost(targetSetsForStep)
                                        val stepTargetLabel = formatMetricLabel(selectedExercise, currentStep.defaultReps)

                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = CreamSurface,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${workoutMode.label} (${programStepIndex + 1}/${steps.size}) • $stepTargetLabel",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = InkBlack,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = GoldPill,
                                                        border = BorderStroke(1.5.dp, InkBlack),
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .clickable { advanceProgramStep() }
                                                    ) {
                                                        Text(
                                                            text = "Suivant →",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.Black,
                                                            color = InkBlack,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "Série $currentSetNumber/$targetSetsForStep • $remainingSets restante(s)",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Black,
                                                        color = if (blueTheme) BlueInner else CrimsonInner
                                                    )
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = palette.innerSurface,
                                                            modifier = Modifier
                                                                .size(28.dp)
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable {
                                                                    if (targetSetsForStep > 1) {
                                                                        targetSetsForStep -= 1
                                                                        persistFullState()
                                                                    }
                                                                }
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Text(
                                                                    text = "-",
                                                                    style = MaterialTheme.typography.titleSmall,
                                                                    fontWeight = FontWeight.Black,
                                                                    color = WhiteText
                                                                )
                                                            }
                                                        }
                                                        Text(
                                                            text = "$targetSetsForStep sé.",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.Black,
                                                            color = InkBlack
                                                        )
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = palette.innerSurface,
                                                            modifier = Modifier
                                                                .size(28.dp)
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable {
                                                                    if (targetSetsForStep < 10) {
                                                                        targetSetsForStep += 1
                                                                        persistFullState()
                                                                    }
                                                                }
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Text(
                                                                    text = "+",
                                                                    style = MaterialTheme.typography.titleSmall,
                                                                    fontWeight = FontWeight.Black,
                                                                    color = WhiteText
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        CreamSelectorPill(
                                            text = "Muscle : $selectedMuscle",
                                            onClick = { muscleMenuOpen = true },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        DropdownMenu(
                                            expanded = muscleMenuOpen,
                                            onDismissRequest = { muscleMenuOpen = false },
                                            containerColor = CreamSurface,
                                            modifier = Modifier.heightIn(max = 280.dp)
                                        ) {
                                            muscles.forEach { muscle ->
                                                DropdownMenuItem(
                                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                                    text = {
                                                        Text(
                                                            text = muscle,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 20.sp,
                                                            color = InkBlack
                                                        )
                                                    },
                                                    onClick = {
                                                        selectedMuscle = muscle
                                                        val firstEx = exercisesByMuscle[muscle].orEmpty().firstOrNull() ?: ""
                                                        selectedExercise = firstEx
                                                        applyExerciseDefaults(firstEx)
                                                        persistFullState()
                                                        muscleMenuOpen = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        CreamSelectorPill(
                                            text = "Exercice : ${selectedExercise.ifBlank { "Choisir" }}",
                                            onClick = { exerciseMenuOpen = true },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        DropdownMenu(
                                            expanded = exerciseMenuOpen,
                                            onDismissRequest = { exerciseMenuOpen = false },
                                            containerColor = CreamSurface,
                                            modifier = Modifier.heightIn(max = 280.dp)
                                        ) {
                                            muscleExercises.forEach { exercise ->
                                                DropdownMenuItem(
                                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                                    text = {
                                                        Text(
                                                            text = exercise,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 20.sp,
                                                            color = InkBlack
                                                        )
                                                    },
                                                    onClick = {
                                                        selectedExercise = exercise
                                                        applyExerciseDefaults(exercise)
                                                        persistFullState()
                                                        exerciseMenuOpen = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    val mostUsedWeight = getMostUsedWeightForExercise(exerciseWeightUsage, selectedExercise)
                                    val currentRecord = exerciseRecords[selectedExercise]
                                    if (mostUsedWeight != null || (currentRecord != null && currentRecord.maxWeightKg > 0.0)) {
                                        val refTxt = mostUsedWeight?.let {
                                            "Réf. habituelle : ${formatWeightDisplay(it.toString())} kg"
                                        }
                                        val recTxt = currentRecord?.takeIf { it.maxWeightKg > 0.0 }?.let {
                                            "Max : ${formatWeightDisplay(it.maxWeightKg.toString())} kg × ${formatMetricLabel(selectedExercise, it.repsAtMax)}"
                                        }
                                        Text(
                                            text = listOfNotNull(refTxt, recTxt).joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = GoldPill
                                        )
                                    }

                                    val isGainage = isGainageExercise(selectedExercise)

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        RepsDropdownBox(
                                            label = if (isGainage) "Timing (s)" else "Répétitions",
                                            value = repsText,
                                            options = if (isGainage) plankDurationOptions else repOptions,
                                            expanded = repsMenuOpen,
                                            onExpandChange = { repsMenuOpen = it },
                                            onSelect = { repsText = it },
                                            innerColor = palette.innerSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        WeightDropdownPlusBox(
                                            label = "Poids (kg)",
                                            value = weightText,
                                            options = weightOptions,
                                            expanded = weightMenuOpen,
                                            onExpandChange = { weightMenuOpen = it },
                                            onSelect = { weightText = it },
                                            onAddHalfStep = {
                                                val current = weightText.replace(",", ".").toDoubleOrNull() ?: 0.0
                                                val next = current + 2.5
                                                weightText = String.format(Locale.US, "%.1f", next)
                                            },
                                            innerColor = palette.innerSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (!sessionTimerRunning) {
                                        GreenPillButton(
                                            text = "Démarrer la série",
                                            onClick = {
                                                val nowMillis = System.currentTimeMillis()
                                                if (startTime == null) {
                                                    startTime = currentTimeString()
                                                    startMillis = nowMillis
                                                    endTime = "En cours"
                                                }
                                                if (pauseRunning && pauseStartMillis != null) {
                                                    val restSec = ((nowMillis - (pauseStartMillis ?: nowMillis)) / 1000L)
                                                        .toInt()
                                                        .coerceAtLeast(1)
                                                    accumulatedPauseSec += restSec
                                                    lastCompletedRestSec = restSec
                                                }
                                                pauseRunning = false
                                                pauseStartMillis = null
                                                elapsedPauseSec = 0
                                                currentSetStartSec = accumulatedActiveWorkSec
                                                plankAutoRestTriggeredForSet = false
                                                resumeExercisesTimer(nowMillis)
                                                liveSessionSec = computeExercisesTimerSec()
                                                playGongSound(GongCue.START_SET)
                                                persistFullState()
                                                TodaySessionsWidgetUpdater.refresh(context)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        RedPillButton(
                                            text = "Terminer la série",
                                            onClick = {
                                                completeCurrentSet(playEndGong = true)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = CreamSurface
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                if (pauseRunning) "Repos en cours" else "Temps de repos",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Black,
                                                color = InkBlack
                                            )
                                            Text(
                                                text = formatSeconds(elapsedPauseSec),
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Black,
                                                color = if (pauseRunning) ActionRed else InkBlack
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = palette.cardSurface
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "Séries enregistrées (${sets.size})",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                        color = WhiteText
                                    )
                                    if (sets.isEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = CreamSurface,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                "Aucune série ajoutée pour l'instant.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = InkBlack,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    } else {
                                        sets.forEachIndexed { idx, item ->
                                            val pauseTxt = item.restSeconds?.let { " • repos ${it}s" } ?: ""
                                            val metricTxt = formatMetricLabel(item.exercise, item.reps)
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = CreamSurface,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "#${idx + 1} ${item.exercise} (${item.muscle}) : $metricTxt × ${item.weightKg} kg à ${item.timeStr}$pauseTxt",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = InkBlack,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }
}

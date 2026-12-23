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
import android.location.Location
import android.location.LocationManager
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
import android.view.HapticFeedbackConstants
import android.view.SoundEffectConstants
import android.view.View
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
import androidx.compose.ui.platform.LocalView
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
import com.stefsav.muscutracker.chat.ensureChatNotificationChannels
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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val GARMIN_IMPORT_URL = "https://connect.garmin.com/app/import-data"
private const val GARMIN_SUBFOLDER = "MuscuTracker"
private const val DEFAULT_GYM_SEARCH_RADIUS_KM = 25.0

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

private fun playChoiceClick(view: View? = null) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            view?.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
        view?.playSoundEffect(SoundEffectConstants.CLICK)
    }
    gongAudioScope.launch {
        try {
            val sampleRate = 22050
            val durationSec = 0.035
            val numSamples = (sampleRate * durationSec).toInt().coerceAtLeast(1)
            val pcm = ShortArray(numSamples)
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                val env = exp(-85.0 * t)
                val wave = sin(2.0 * PI * 1250.0 * t) * 0.35 * env
                pcm[i] = (wave * Short.MAX_VALUE).toInt().toShort()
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
            delay(45L)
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

private data class GymSearchSuggestion(
    val title: String,
    val subtitle: String,
    val distanceMeters: Float? = null,
    val lat: Double? = null,
    val lon: Double? = null
)

private data class GymSearchOutcome(
    val suggestions: List<GymSearchSuggestion>,
    val gpsAnchored: Boolean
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

private fun getLastKnownLocationSafe(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    return runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val providers = listOfNotNull(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        providers.mapNotNull { p -> runCatching { lm?.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
    }.getOrNull()
}

private fun distanceMetersBetween(
    lat1: Double,
    lon1: Double,
    lat2: Double,
    lon2: Double
): Float {
    val out = FloatArray(1)
    Location.distanceBetween(lat1, lon1, lat2, lon2, out)
    return out.firstOrNull() ?: Float.MAX_VALUE
}

private fun formatDistanceKm(meters: Float?): String {
    if (meters == null || !meters.isFinite()) return ""
    return if (meters < 1000f) "${meters.roundToInt()} m"
    else String.format(Locale.FRANCE, "%.1f km", meters / 1000f)
}

private fun isGymLikeQuery(text: String): Boolean {
    val q = text.lowercase(Locale.FRANCE)
    return listOf(
        "fitness", "park", "basic-fit", "basic fit", "on air", "neoness",
        "muscu", "musculation", "salle", "sport", "gym", "club", "training"
    ).any { it in q }
}

private fun escapeOverpassRegex(raw: String): String =
    raw.trim().replace(Regex("""[.*+?^${'$'}()|\[\]\\]"""), "")

private val gymBrandKeywords = listOf(
    "fitness park", "basic-fit", "basic fit", "on air", "neoness",
    "keep cool", "gigagym", "cmg", "cercles de la forme", "l'orange bleue",
    "salle de sport", "musculation", "fitness", "gym", "training"
)

private fun normalizeGymKey(title: String, subtitle: String, lat: Double?, lon: Double?): String {
    val cleanTitle = title.lowercase(Locale.FRANCE)
        .replace(Regex("""\b(salle de sport|club|centre)\b"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
    val geoBucket = if (lat != null && lon != null) {
        "${String.format(Locale.US, "%.2f", lat)},${String.format(Locale.US, "%.2f", lon)}"
    } else {
        subtitle.lowercase(Locale.FRANCE).take(24)
    }
    return "$cleanTitle|$geoBucket"
}

private fun scoreGymSuggestion(s: GymSearchSuggestion, query: String): Int {
    val q = query.trim().lowercase(Locale.FRANCE)
    val t = s.title.lowercase(Locale.FRANCE)
    var score = 0
    if (gymBrandKeywords.any { it in t }) score += 40
    if (q.isNotBlank() && q in t) score += 30
    if (s.subtitle.contains("•")) score += 10
    val distKm = (s.distanceMeters ?: 25_000f) / 1000f
    score += (25f - distKm.coerceIn(0f, 25f)).roundToInt()
    return score
}

private suspend fun fetchOverpassJson(ql: String): String? = withContext(Dispatchers.IO) {
    val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )
    for (endpoint in endpoints) {
        val result = runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("User-Agent", "MuscuTracker-Android")
            }
            conn.outputStream.use { it.write("data=${Uri.encode(ql)}".toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else null
            conn.disconnect()
            body
        }.getOrNull()
        if (!result.isNullOrBlank()) return@withContext result
    }
    null
}

private suspend fun searchNominatimGyms(
    query: String,
    lat: Double?,
    lon: Double?,
    radiusKm: Double
): List<GymSearchSuggestion> = withContext(Dispatchers.IO) {
    runCatching {
        val latDelta = radiusKm / 111.0
        val lonDelta = if (lat != null) {
            radiusKm / (111.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.25))
        } else 0.25
        val viewbox = if (lat != null && lon != null) {
            "&viewbox=${lon - lonDelta},${lat - latDelta},${lon + lonDelta},${lat + latDelta}&bounded=0"
        } else ""
        val qEncoded = Uri.encode(if (isGymLikeQuery(query)) query else "$query salle musculation")
        val url = "https://nominatim.openstreetmap.org/search?q=$qEncoded&format=jsonv2&addressdetails=1&limit=12$viewbox"

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 8000
            setRequestProperty("User-Agent", "MuscuTracker-Android")
            setRequestProperty("Accept-Language", "fr")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return@withContext emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()

        val arr = JSONArray(body)
        val out = mutableListOf<GymSearchSuggestion>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val display = obj.optString("display_name", "").substringBefore(",").trim()
            if (display.isBlank()) continue
            val itemLat = obj.optDouble("lat", Double.NaN)
            val itemLon = obj.optDouble("lon", Double.NaN)
            val distM = if (lat != null && lon != null && !itemLat.isNaN() && !itemLon.isNaN()) {
                distanceMetersBetween(lat, lon, itemLat, itemLon)
            } else null
            if (distM != null && distM > radiusKm * 1000.0 * 1.15) continue

            val addr = obj.optJSONObject("address")
            val road = addr?.optString("road", "").orEmpty()
            val city = addr?.optString("city", "")
                ?.ifBlank { addr.optString("town", "") }
                ?.ifBlank { addr.optString("municipality", "") }
                .orEmpty()
            val subtitle = listOfNotNull(
                distM?.let { formatDistanceKm(it) }?.ifBlank { null },
                road.ifBlank { null },
                city.ifBlank { null }
            ).joinToString(" • ")

            out.add(
                GymSearchSuggestion(
                    title = display.take(48),
                    subtitle = subtitle.ifBlank { "Salle de sport" },
                    distanceMeters = distM,
                    lat = if (!itemLat.isNaN()) itemLat else null,
                    lon = if (!itemLon.isNaN()) itemLon else null
                )
            )
        }
        out
    }.getOrElse { emptyList() }
}

private suspend fun searchGymsOverpassAround(
    lat: Double,
    lon: Double,
    radiusMeters: Int,
    queryFilter: String = ""
): List<GymSearchSuggestion> = withContext(Dispatchers.IO) {
    val safeFilter = escapeOverpassRegex(queryFilter)
    val nameRegex = if (safeFilter.length >= 2) """["name"~"$safeFilter",i]""" else ""
    val ql = """
        [out:json][timeout:10];
        (
          nwr(around:$radiusMeters,$lat,$lon)["leisure"="fitness_centre"]$nameRegex;
          nwr(around:$radiusMeters,$lat,$lon)["amenity"="gym"]$nameRegex;
          nwr(around:$radiusMeters,$lat,$lon)["sport"="fitness"]$nameRegex;
          nwr(around:$radiusMeters,$lat,$lon)["name"~"Fitness Park|Basic-Fit|ON AIR|Neoness|Keep Cool|GigaGym",i];
        );
        out center 40;
    """.trimIndent()

    val body = fetchOverpassJson(ql) ?: return@withContext emptyList()
    runCatching {
        val elements = JSONObject(body).optJSONArray("elements") ?: return@withContext emptyList()
        val list = mutableListOf<GymSearchSuggestion>()
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val name = tags.optString("name", "").trim()
            if (name.isBlank()) continue

            val center = el.optJSONObject("center")
            val elLat = el.optDouble("lat", center?.optDouble("lat", Double.NaN) ?: Double.NaN)
            val elLon = el.optDouble("lon", center?.optDouble("lon", Double.NaN) ?: Double.NaN)
            val distM = if (!elLat.isNaN() && !elLon.isNaN()) {
                distanceMetersBetween(lat, lon, elLat, elLon)
            } else null

            val street = listOfNotNull(
                tags.optString("addr:housenumber", "").ifBlank { null },
                tags.optString("addr:street", "").ifBlank { null }
            ).joinToString(" ")
            val city = listOfNotNull(
                tags.optString("addr:postcode", "").ifBlank { null },
                tags.optString("addr:city", "").ifBlank { null }
            ).joinToString(" ")
            val subtitle = listOfNotNull(
                distM?.let { formatDistanceKm(it) }?.ifBlank { null },
                street.ifBlank { null },
                city.ifBlank { null }
            ).joinToString(" • ")

            list.add(
                GymSearchSuggestion(
                    title = name.take(48),
                    subtitle = subtitle.ifBlank { "Salle de sport" },
                    distanceMeters = distM,
                    lat = if (!elLat.isNaN()) elLat else null,
                    lon = if (!elLon.isNaN()) elLon else null
                )
            )
        }
        list
    }.getOrElse { emptyList() }
}

private suspend fun searchGymsByQuery(
    context: Context,
    query: String,
    radiusKm: Double = DEFAULT_GYM_SEARCH_RADIUS_KM
): GymSearchOutcome = withContext(Dispatchers.IO) {
    val clean = query.trim()
    if (clean.length < 2) return@withContext GymSearchOutcome(emptyList(), gpsAnchored = false)

    val anchor = getLastKnownLocationSafe(context)
    val radiusMeters = (radiusKm * 1000.0).roundToInt()

    val overpassList = if (anchor != null) {
        val filter = if (isGymLikeQuery(clean) && !clean.equals("muscu", ignoreCase = true)) clean else ""
        searchGymsOverpassAround(anchor.latitude, anchor.longitude, radiusMeters, filter)
    } else emptyList()

    val nominatimList = searchNominatimGyms(
        query = clean,
        lat = anchor?.latitude,
        lon = anchor?.longitude,
        radiusKm = radiusKm
    )

    val geocoderFallback = if (overpassList.isEmpty() && nominatimList.isEmpty()) {
        runCatching {
            @Suppress("DEPRECATION")
            val geocoder = Geocoder(context, Locale.FRANCE)
            @Suppress("DEPRECATION")
            geocoder.getFromLocationName(clean, 8).orEmpty().map { addr ->
                val street = listOfNotNull(addr.subThoroughfare, addr.thoroughfare).joinToString(" ").trim()
                val city = listOfNotNull(addr.postalCode, addr.locality).joinToString(" ").trim()
                GymSearchSuggestion(
                    title = (addr.featureName ?: clean).take(48),
                    subtitle = listOf(street, city).filter { it.isNotBlank() }.joinToString(" • "),
                    lat = addr.latitude,
                    lon = addr.longitude
                )
            }
        }.getOrElse { emptyList() }
    } else emptyList()

    val merged = (overpassList + nominatimList + geocoderFallback)
        .distinctBy { normalizeGymKey(it.title, it.subtitle, it.lat, it.lon) }
        .sortedByDescending { scoreGymSuggestion(it, clean) }
        .take(20)

    GymSearchOutcome(suggestions = merged, gpsAnchored = anchor != null)
}

private suspend fun searchGymsAroundMe(
    context: Context,
    radiusKm: Double = DEFAULT_GYM_SEARCH_RADIUS_KM
): GymSearchOutcome = withContext(Dispatchers.IO) {
    if (!hasLocationPermission(context)) return@withContext GymSearchOutcome(emptyList(), gpsAnchored = false)
    val loc = getLastKnownLocationSafe(context) ?: return@withContext GymSearchOutcome(emptyList(), gpsAnchored = false)

    val overpassList = searchGymsOverpassAround(loc.latitude, loc.longitude, (radiusKm * 1000.0).roundToInt())
    val nominatimList = if (overpassList.size < 8) {
        searchNominatimGyms("Fitness Park musculation", loc.latitude, loc.longitude, radiusKm)
    } else emptyList()

    val merged = (overpassList + nominatimList)
        .distinctBy { normalizeGymKey(it.title, it.subtitle, it.lat, it.lon) }
        .sortedBy { it.distanceMeters ?: Float.MAX_VALUE }
        .take(20)

    GymSearchOutcome(suggestions = merged, gpsAnchored = true)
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

        val loc = getLastKnownLocationSafe(context) ?: return@withContext ""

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
    enabled: Boolean = true,
    playClick: Boolean = true
) {
    val view = LocalView.current
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled) {
                if (playClick) playChoiceClick(view)
                onClick()
            },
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
    enabled: Boolean = true,
    playClick: Boolean = true
) {
    PillActionButton(
        text = text,
        containerColor = GoldPill,
        contentColor = InkBlack,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        playClick = playClick
    )
}

@Composable
private fun GreenPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    playClick: Boolean = true
) {
    PillActionButton(
        text = text,
        containerColor = ActionGreen,
        contentColor = WhiteText,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        playClick = playClick
    )
}

@Composable
private fun RedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    playClick: Boolean = true
) {
    PillActionButton(
        text = text,
        containerColor = ActionRed,
        contentColor = WhiteText,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        playClick = playClick
    )
}

@Composable
private fun CreamSelectorPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playClick: Boolean = true
) {
    val view = LocalView.current
    Surface(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable {
                if (playClick) playChoiceClick(view)
                onClick()
            },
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
    val view = LocalView.current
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
                ensureChatNotificationChannels(context)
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
                                    playChoiceClick(view)
                                    currentScreen = "records"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Programme abdos maison", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "abs_program",
                                onClick = {
                                    playChoiceClick(view)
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
                                    playChoiceClick(view)
                                    currentScreen = "profile"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Compte rendu", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "summary",
                                onClick = {
                                    playChoiceClick(view)
                                    currentScreen = "summary"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Story & Partage", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "story_share",
                                onClick = {
                                    playChoiceClick(view)
                                    currentScreen = "story_share"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Tchat général", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "chat",
                                onClick = {
                                    playChoiceClick(view)
                                    currentScreen = "chat"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Tchat privé", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "private_chat",
                                onClick = {
                                    playChoiceClick(view)
                                    currentScreen = "private_chat"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Mode d'emploi", fontWeight = FontWeight.Bold, color = InkBlack) },
                                selected = currentScreen == "guide",
                                onClick = {
                                    playChoiceClick(view)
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
                                        playChoiceClick(view)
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
                                    playChoiceClick(view)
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
                            currentDiplomaLocation = diplomaLocation,
                            currentPrivateRecipientId = currentRecipientId,
                            myChatSenderId = myChatSenderId,
                            palette = palette,
                            directoryRepository = chatDirectoryRepository,
                            onSaveProfile = { updated, gymName, selectedDiplomaLocation, recipientId ->
                                saveUserProfile(context, updated)
                                saveUserGymName(context, gymName)
                                val cleanDiploma = selectedDiplomaLocation.trim().ifBlank { gymName.trim() }
                                if (cleanDiploma.isNotBlank()) {
                                    diplomaLocation = cleanDiploma
                                    saveDiplomaLocation(context, cleanDiploma)
                                }
                                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                    .edit()
                                    .putString(KEY_PRIVATE_CHAT_RECIPIENT_ID, recipientId.trim())
                                    .apply()
                                profile = updated
                                profileGymName = gymName.trim()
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
                            onOpenStoryShare = { currentScreen = "story_share" },
                            onBackToWorkout = { currentScreen = "workout" }
                        )
                    }

                    "story_share" -> {
                        StoryShareScreen(
                            profile = profile,
                            palette = palette,
                            blueTheme = blueTheme,
                            locationLabel = diplomaLocation,
                            onLocationChange = {
                                diplomaLocation = it
                                saveDiplomaLocation(context, it)
                            },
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
                            onBackToSummary = { currentScreen = "summary" },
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
                                    modifier = Modifier.fillMaxWidth(),
                                    playClick = false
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
                                    modifier = Modifier.fillMaxWidth(),
                                    playClick = false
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
                                            modifier = Modifier.fillMaxWidth(),
                                            playClick = false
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
                                            modifier = Modifier.fillMaxWidth(),
                                            playClick = false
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
                                            modifier = Modifier.fillMaxWidth(),
                                            playClick = false
                                        )
                                    } else {
                                        RedPillButton(
                                            text = "Terminer la série",
                                            onClick = {
                                                completeCurrentSet(playEndGong = true)
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            playClick = false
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

@Composable
private fun RecordsScreen(
    palette: AppPalette,
    records: Map<String, ExerciseMaxRecord>,
    weightUsage: Map<String, Map<String, Int>>,
    onSaveExerciseData: (
        muscle: String,
        exercise: String,
        refWeightKg: Double,
        maxWeightKg: Double,
        repsAtMax: Int
    ) -> Unit,
    onSelectExerciseForWorkout: (muscle: String, exercise: String) -> Unit,
    onBackToWorkout: () -> Unit
) {
    val view = LocalView.current
    var selectedFilter by remember { mutableStateOf("Utilisés") }
    var editingExercise by remember { mutableStateOf<Pair<String, String>?>(null) }

    val filterOptions = remember { listOf("Utilisés", "Tous") + muscles }

    val displayedEntries = remember(selectedFilter, records) {
        when (selectedFilter) {
            "Utilisés" -> records.entries
                .filter { (_, rec) -> rec.usedCount > 0 || rec.maxWeightKg > 0.0 || rec.repsAtMax > 0 }
                .sortedByDescending { (_, rec) -> rec.lastUpdatedMillis }
                .map { (exercise, _) ->
                    val muscle = muscleByExercise[exercise] ?: "Exercice"
                    muscle to exercise
                }
            "Tous" -> exercisesByMuscle.entries.flatMap { (m, exList) -> exList.map { m to it } }
            else -> exercisesByMuscle[selectedFilter].orEmpty().map { selectedFilter to it }
        }
    }

    val editTarget = editingExercise
    if (editTarget != null) {
        val (muscle, exercise) = editTarget
        val currentRec = records[exercise]
        val currentRef = if (isGainageExercise(exercise)) {
            0.0
        } else {
            getMostUsedWeightForExercise(weightUsage, exercise) ?: currentRec?.maxWeightKg ?: 0.0
        }
        var refWeightText by remember(exercise) { mutableStateOf(formatWeightNumber(currentRef)) }
        var maxWeightText by remember(exercise) {
            mutableStateOf(formatWeightNumber(currentRec?.maxWeightKg ?: 0.0))
        }
        var repsText by remember(exercise) {
            mutableStateOf((currentRec?.repsAtMax ?: 0).takeIf { it > 0 }?.toString() ?: "")
        }

        AlertDialog(
            onDismissRequest = { editingExercise = null },
            containerColor = CreamSurface,
            title = {
                Text(
                    exercise,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = InkBlack
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Muscle : $muscle",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = InkBlack
                    )
                    if (!isGainageExercise(exercise)) {
                        OutlinedTextField(
                            value = refWeightText,
                            onValueChange = { refWeightText = it },
                            label = { Text("Poids de référence (kg)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = maxWeightText,
                        onValueChange = { maxWeightText = it },
                        label = { Text("Charge maximale (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = repsText,
                        onValueChange = { repsText = it },
                        label = {
                            Text(if (isGainageExercise(exercise)) "Timing max (s)" else "Répétitions à la charge max")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                GoldPillButton(
                    text = "Valider",
                    onClick = {
                        val refW = if (isGainageExercise(exercise)) 0.0 else (refWeightText.replace(",", ".").toDoubleOrNull() ?: 0.0)
                        val maxW = maxWeightText.replace(",", ".").toDoubleOrNull() ?: 0.0
                        val reps = repsText.toIntOrNull() ?: 0
                        onSaveExerciseData(muscle, exercise, refW, maxW, reps)
                        editingExercise = null
                    }
                )
            },
            dismissButton = {
                CreamSelectorPill(
                    text = "Annuler",
                    onClick = { editingExercise = null }
                )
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Références & Records",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = WhiteText
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filterOptions.forEach { filter ->
                val selected = selectedFilter == filter
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) GoldPill else CreamSurface,
                    border = BorderStroke(if (selected) 2.dp else 1.dp, InkBlack),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            playChoiceClick(view)
                            selectedFilter = filter
                        }
                ) {
                    Text(
                        text = filter,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        color = InkBlack,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (displayedEntries.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = CreamSurface
            ) {
                Text(
                    text = if (selectedFilter == "Utilisés") {
                        "Aucun exercice utilisé pour l'instant. Les exercices et leurs poids max apparaîtront ici au fil de tes séances."
                    } else {
                        "Aucun exercice dans cette catégorie."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = InkBlack,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        displayedEntries.forEach { (muscle, exercise) ->
            val rec = records[exercise]
            val refWeight = if (isGainageExercise(exercise)) {
                0.0
            } else {
                getMostUsedWeightForExercise(weightUsage, exercise) ?: rec?.maxWeightKg ?: 0.0
            }
            val maxWeight = rec?.maxWeightKg ?: 0.0
            val repsAtMax = rec?.repsAtMax ?: 0
            val usedCount = rec?.usedCount ?: 0
            val dateLabel = formatRecordDate(rec?.lastUpdatedMillis ?: 0L)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.cardSurface
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = exercise,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = WhiteText
                            )
                            val metaLine = buildList {
                                add(muscle)
                                if (usedCount > 0) add("×$usedCount")
                                if (dateLabel.isNotBlank()) add("MAJ $dateLabel")
                            }.joinToString(" • ")
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = CreamSurface
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = GoldPill,
                            border = BorderStroke(1.5.dp, InkBlack),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    playChoiceClick(view)
                                    editingExercise = muscle to exercise
                                }
                        ) {
                            Text(
                                text = "Modifier",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Black,
                                color = InkBlack,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CreamSurface,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = "Poids référence",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkBlack.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = "${formatWeightDisplay(refWeight.toString())} kg",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Black,
                                    color = InkBlack
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CreamSurface,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = "Charge max & rép.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkBlack.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = if (maxWeight > 0.0 || repsAtMax > 0) {
                                        "${formatWeightDisplay(maxWeight.toString())} kg • ${formatMetricLabel(exercise, repsAtMax)}"
                                    } else {
                                        "—"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Black,
                                    color = InkBlack
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.innerSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                playChoiceClick(view)
                                onSelectExerciseForWorkout(muscle, exercise)
                            }
                    ) {
                        Text(
                            text = "Utiliser dans la séance →",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = GoldPill,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }

        CreamSelectorPill(
            text = "Retour à la séance",
            onClick = onBackToWorkout,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun HomeAbsProgramScreen(
    palette: AppPalette,
    onLogAbsSet: (
        exercise: String,
        targetValue: Int,
        weightKg: Double,
        restSec: Int,
        workSec: Int,
        timestampMillis: Long
    ) -> Unit,
    onBackToWorkout: () -> Unit
) {
    val view = LocalView.current
    var roundIndex by remember { mutableIntStateOf(1) }
    var stepIndex by remember { mutableIntStateOf(0) }
    var customTarget by remember { mutableIntStateOf(homeAbsProgram.first().defaultTarget) }
    var customWeightKg by remember { mutableDoubleStateOf(homeAbsProgram.first().defaultWeightKg) }
    var customRestSec by remember { mutableIntStateOf(homeAbsProgram.first().restAfterSec) }

    var phase by remember { mutableStateOf("IDLE") }
    var workElapsedSec by remember { mutableIntStateOf(0) }
    var restRemainingSec by remember { mutableIntStateOf(0) }
    var restElapsedSec by remember { mutableIntStateOf(0) }

    var totalWorkSec by remember { mutableIntStateOf(0) }
    var totalRestSec by remember { mutableIntStateOf(0) }
    var completedSetsCount by remember { mutableIntStateOf(0) }
    var circuitStartMillis by remember { mutableStateOf<Long?>(null) }
    var circuitEndMillis by remember { mutableStateOf<Long?>(null) }
    var nowTickMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val exercise = homeAbsProgram[stepIndex % homeAbsProgram.size]
    val pillListState = rememberLazyListState()
    val density = LocalDensity.current

    LaunchedEffect(stepIndex) {
        val layoutInfo = pillListState.layoutInfo
        val viewportWidth = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == stepIndex }
        val itemSizePx = targetItem?.size ?: with(density) { 220.dp.roundToPx() }
        val centerOffset = -((viewportWidth - itemSizePx) / 2).coerceAtLeast(0)
        pillListState.animateScrollToItem(index = stepIndex, scrollOffset = centerOffset)
    }

    fun loadStepDefaults(rIdx: Int, sIdx: Int) {
        val item = homeAbsProgram[sIdx % homeAbsProgram.size]
        roundIndex = rIdx
        stepIndex = sIdx
        customTarget = item.defaultTarget
        customWeightKg = item.defaultWeightKg
        customRestSec = item.restAfterSec
        workElapsedSec = 0
        restRemainingSec = 0
        restElapsedSec = 0
    }

    fun startCurrentExercise() {
        if (circuitStartMillis == null) {
            circuitStartMillis = System.currentTimeMillis()
        }
        circuitEndMillis = null
        workElapsedSec = 0
        restRemainingSec = 0
        restElapsedSec = 0
        phase = "WORK"
        playGongSound(GongCue.START_SET)
    }

    fun finishCurrentExerciseAndStartRest(isBonus: Boolean = false) {
        val now = System.currentTimeMillis()
        if (circuitStartMillis == null) circuitStartMillis = now

        val loggedTarget = if (exercise.isTimedSeconds && !isBonus) {
            workElapsedSec.coerceAtLeast(1)
        } else {
            customTarget
        }
        val loggedWorkSec = if (exercise.isTimedSeconds && !isBonus) {
            workElapsedSec.coerceAtLeast(1)
        } else {
            workElapsedSec.coerceAtLeast(0)
        }

        playGongSound(GongCue.END_SET)
        onLogAbsSet(exercise.name, loggedTarget, customWeightKg, customRestSec, loggedWorkSec, now)
        completedSetsCount += 1

        if (isBonus) {
            return
        }

        val isLastExerciseOfCircuit =
            roundIndex >= HOME_ABS_TOTAL_ROUNDS && (stepIndex + 1) >= homeAbsProgram.size

        if (isLastExerciseOfCircuit) {
            phase = "DONE"
            circuitEndMillis = now
            return
        }

        if (customRestSec > 0) {
            restRemainingSec = customRestSec
            restElapsedSec = 0
            phase = "REST"
        } else {
            val nextRound = if (stepIndex + 1 < homeAbsProgram.size) roundIndex else roundIndex + 1
            val nextStep = if (stepIndex + 1 < homeAbsProgram.size) stepIndex + 1 else 0
            loadStepDefaults(nextRound, nextStep)
            startCurrentExercise()
        }
    }

    LaunchedEffect(phase, circuitStartMillis) {
        while (phase == "WORK" || phase == "REST") {
            nowTickMillis = System.currentTimeMillis()
            delay(500L)
        }
        nowTickMillis = System.currentTimeMillis()
    }

    LaunchedEffect(phase, exercise.isTimedSeconds, customTarget) {
        if (phase != "WORK") return@LaunchedEffect
        while (phase == "WORK") {
            delay(1000L)
            workElapsedSec += 1
            totalWorkSec += 1
            if (exercise.isTimedSeconds) {
                val remaining = customTarget - workElapsedSec
                if (remaining in 1..5) {
                    playGongSound(GongCue.COUNTDOWN_BEEP)
                }
                if (workElapsedSec >= customTarget) {
                    playGongSound(GongCue.PLANK_DONE)
                    finishCurrentExerciseAndStartRest(isBonus = false)
                }
            }
        }
    }

    LaunchedEffect(phase) {
        if (phase != "REST") return@LaunchedEffect
        while (phase == "REST" && restRemainingSec > 0) {
            delay(1000L)
            restRemainingSec = (restRemainingSec - 1).coerceAtLeast(0)
            restElapsedSec += 1
            totalRestSec += 1
            if (restRemainingSec in 1..5) {
                playGongSound(GongCue.COUNTDOWN_BEEP)
            }
        }
        if (phase == "REST") {
            val nextRound = if (stepIndex + 1 < homeAbsProgram.size) roundIndex else roundIndex + 1
            val nextStep = if (stepIndex + 1 < homeAbsProgram.size) stepIndex + 1 else 0
            loadStepDefaults(nextRound, nextStep)
            startCurrentExercise()
        }
    }

    val totalElapsedSec = remember(circuitStartMillis, circuitEndMillis, phase, nowTickMillis) {
        val start = circuitStartMillis ?: return@remember 0
        val end = circuitEndMillis ?: nowTickMillis
        ((end - start) / 1000L).toInt().coerceAtLeast(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Programme abdos maison",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = WhiteText
        )

        LazyRow(
            state = pillListState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(homeAbsProgram) { idx, item ->
                val selected = idx == stepIndex
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) GoldPill else CreamSurface,
                    border = BorderStroke(if (selected) 2.dp else 1.dp, InkBlack),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            playChoiceClick(view)
                            phase = "IDLE"
                            loadStepDefaults(roundIndex, idx)
                        }
                ) {
                    Text(
                        text = "${idx + 1}. ${item.name}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        color = InkBlack,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (phase == "REST") "Repos avant : ${homeAbsProgram[(stepIndex + 1) % homeAbsProgram.size].name}" else exercise.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = WhiteText
                )
                Text(
                    text = "Tour $roundIndex/$HOME_ABS_TOTAL_ROUNDS • Exercice ${stepIndex + 1}/${homeAbsProgram.size} • $completedSetsCount série(s)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = GoldPill
                )
                Text(
                    text = exercise.tip,
                    style = MaterialTheme.typography.bodySmall,
                    color = CreamSurface
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CreamSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val phaseLabel = when (phase) {
                            "WORK" -> if (exercise.isTimedSeconds) "Travail (objectif ${customTarget}s)" else "Travail en cours"
                            "REST" -> "Repos auto (${customRestSec}s) • Départ auto"
                            "DONE" -> "Circuit terminé"
                            else -> "Prêt"
                        }
                        Text(
                            text = phaseLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = InkBlack
                        )
                        Text(
                            text = if (phase == "REST") formatSeconds(restRemainingSec) else formatSeconds(workElapsedSec),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                            color = if (phase == "REST") ActionRed else InkBlack
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.innerSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (exercise.isTimedSeconds) "Objectif : ${customTarget}s" else "Répétitions : $customTarget rép.",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = WhiteText,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(-5, -1, 1, 5, 10).forEach { delta ->
                                val label = if (delta > 0) "+$delta" else "$delta"
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (delta >= 5) GoldPill else CreamSurface,
                                    border = BorderStroke(1.5.dp, InkBlack),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            playChoiceClick(view)
                                            val minVal = if (exercise.isTimedSeconds) 10 else 1
                                            customTarget = (customTarget + delta).coerceIn(minVal, 300)
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Black,
                                            color = InkBlack
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.innerSurface,
                    modifier = Modifier.fillMaxWidth()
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
                                text = "Repos inter-exercices : ${customRestSec}s",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Black,
                                color = WhiteText
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = CreamSurface,
                                modifier = Modifier.clickable {
                                    playChoiceClick(view)
                                    customRestSec = exercise.restAfterSec
                                    if (phase == "REST") restRemainingSec = customRestSec
                                }
                            ) {
                                Text(
                                    text = "Auto (${exercise.restAfterSec}s)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Black,
                                    color = InkBlack,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(-10, -5, 5, 10, 15).forEach { delta ->
                                val label = if (delta > 0) "+${delta}s" else "${delta}s"
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (delta > 0) GoldPill else CreamSurface,
                                    border = BorderStroke(1.5.dp, InkBlack),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            playChoiceClick(view)
                                            customRestSec = (customRestSec + delta).coerceIn(0, 300)
                                            if (phase == "REST") restRemainingSec = customRestSec
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Black,
                                            color = InkBlack
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!exercise.isTimedSeconds) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CreamSelectorPill(
                            text = "-2,5 kg",
                            onClick = { customWeightKg = (customWeightKg - 2.5).coerceAtLeast(0.0) },
                            modifier = Modifier.weight(1f).height(40.dp)
                        )
                        Text(
                            text = "Charge : ${formatWeightDisplay(customWeightKg.toString())} kg",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = WhiteText,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1.2f)
                        )
                        GoldPillButton(
                            text = "+2,5 kg",
                            onClick = { customWeightKg = (customWeightKg + 2.5).coerceAtMost(150.0) },
                            modifier = Modifier.weight(1f).height(40.dp)
                        )
                    }
                }

                when (phase) {
                    "WORK" -> {
                        RedPillButton(
                            text = "Valider la série → Repos (${customRestSec}s)",
                            onClick = { finishCurrentExerciseAndStartRest(isBonus = false) },
                            modifier = Modifier.fillMaxWidth(),
                            playClick = false
                        )
                    }
                    "REST" -> {
                        GoldPillButton(
                            text = "Passer le repos & démarrer maintenant",
                            onClick = {
                                val nextRound = if (stepIndex + 1 < homeAbsProgram.size) roundIndex else roundIndex + 1
                                val nextStep = if (stepIndex + 1 < homeAbsProgram.size) stepIndex + 1 else 0
                                loadStepDefaults(nextRound, nextStep)
                                startCurrentExercise()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            playClick = false
                        )
                    }
                    "DONE" -> {
                        GreenPillButton(
                            text = "Relancer un circuit complet",
                            onClick = {
                                completedSetsCount = 0
                                totalWorkSec = 0
                                totalRestSec = 0
                                circuitStartMillis = null
                                circuitEndMillis = null
                                loadStepDefaults(1, 0)
                                startCurrentExercise()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            playClick = false
                        )
                    }
                    else -> {
                        GreenPillButton(
                            text = "Démarrer le programme abdos",
                            onClick = { startCurrentExercise() },
                            modifier = Modifier.fillMaxWidth(),
                            playClick = false
                        )
                    }
                }

                GoldPillButton(
                    text = "Ajouter série bonus ($customTarget ${if (exercise.isTimedSeconds) "s" else "rép."})",
                    onClick = { finishCurrentExerciseAndStartRest(isBonus = true) },
                    modifier = Modifier.fillMaxWidth(),
                    playClick = false
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = CreamSurface,
            border = BorderStroke(2.dp, InkBlack)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (phase == "DONE") "Résultat final du programme abdos" else "Résultat en cours",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = InkBlack
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.innerSurface,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Temps total", style = MaterialTheme.typography.labelSmall, color = CreamSurface)
                            Text(formatDurationHms(totalElapsedSec), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = GoldPill)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.innerSurface,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Travail", style = MaterialTheme.typography.labelSmall, color = CreamSurface)
                            Text(formatDurationHms(totalWorkSec), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = WhiteText)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.innerSurface,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Repos", style = MaterialTheme.typography.labelSmall, color = CreamSurface)
                            Text(formatDurationHms(totalRestSec), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = WhiteText)
                        }
                    }
                }
            }
        }

        CreamSelectorPill(
            text = "Terminer & retour à la séance",
            onClick = {
                if (circuitStartMillis != null && circuitEndMillis == null) {
                    circuitEndMillis = System.currentTimeMillis()
                }
                phase = "DONE"
                onBackToWorkout()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun GuideScreen(
    palette: AppPalette,
    onBackToWorkout: () -> Unit
) {
    @Composable
    fun GuideSectionCard(
        title: String,
        surfaceColor: Color,
        titleColor: Color,
        bodyColor: Color,
        items: List<Pair<String, String>>
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = surfaceColor,
            border = BorderStroke(1.5.dp, InkBlack.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = titleColor
                )
                items.forEach { (label, desc) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "• $label",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Black,
                            color = titleColor
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = bodyColor
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Mode d'emploi complet",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = WhiteText
        )

        GuideSectionCard(
            title = "1. Séance & chronomètres",
            surfaceColor = CreamSurface,
            titleColor = InkBlack,
            bodyColor = InkBlack.copy(alpha = 0.85f),
            items = listOf(
                "Nom de la séance" to "Modifiable à tout moment ; à la clôture, la date JJ MM AA est ajoutée automatiquement s'il n'y en a pas déjà une.",
                "Démarrer / Terminer la séance" to "Lance ou clôture le suivi global, met à jour le service d'arrière-plan et le widget, puis ouvre le compte rendu.",
                "Démarrer / Terminer la série" to "Déclenche un gong, gère le chrono de travail et bascule automatiquement sur le décompte de repos à la fin de la série.",
                "Gainage (timing auto)" to "Poids fixé à 0 kg et sélecteur en secondes : dès que le timing est atteint, un gong retentit, la série est enregistrée et le repos démarre.",
                "Poids & bouton +" to "Choisis une charge par paliers ou appuie sur + pour incrémenter de 2,5 kg."
            )
        )

        GuideSectionCard(
            title = "2. Modes de programme",
            surfaceColor = palette.cardSurface,
            titleColor = WhiteText,
            bodyColor = CreamSurface,
            items = listOf(
                "Séance libre" to "Choix manuel du muscle et de l'exercice sans contrainte d'enchaînement.",
                "Haut / Bas du corps" to "Propose l'enchaînement guidé, le compteur de séries restantes, les boutons - / + pour ajuster le nombre de séries cibles et Suivant →.",
                "Programme abdos maison" to "Circuit de 7 exercices sur 3 tours avec ajustement rapide des répétitions/secondes, charge optionnelle et série bonus."
            )
        )

        GuideSectionCard(
            title = "3. Références & Records",
            surfaceColor = CreamSurface,
            titleColor = InkBlack,
            bodyColor = InkBlack.copy(alpha = 0.85f),
            items = listOf(
                "Filtre Utilisés (par défaut)" to "Affiche au fur et à mesure les exercices pratiqués, triés par dernière évolution avec compteur et date de MAJ.",
                "Filtres Tous & par muscle" to "Permet de parcourir l'ensemble du catalogue ou de cibler un groupe musculaire.",
                "Poids de référence & charge max" to "Pré-remplissent la séance en cours et évoluent automatiquement à chaque série ; Modifier permet un ajustement manuel."
            )
        )

        GuideSectionCard(
            title = "4. Profil & recadrage avatar",
            surfaceColor = palette.cardSurface,
            titleColor = WhiteText,
            bodyColor = CreamSurface,
            items = listOf(
                "Données physiologiques" to "Prénom, poids, taille, âge et sexe alimentent l'estimation calorique et la personnalisation du tchat/diplôme.",
                "Prendre photo / Importer" to "Charge l'image dans son ratio d'origine puis ouvre le recadrage carré 1:1 (pincement ou - / + de 1× à 6×, Centrer, sortie 512 ou 768 px)."
            )
        )

        GuideSectionCard(
            title = "5. Compte rendu, .FIT & Story",
            surfaceColor = CreamSurface,
            titleColor = InkBlack,
            bodyColor = InkBlack.copy(alpha = 0.85f),
            items = listOf(
                "Compte rendu & export .FIT" to "Regroupe le bilan de la séance, le détail des séries et les boutons d'export vers Téléchargements/E-mail ou Garmin Connect.",
                "Story & Partage" to "Page dédiée au diplôme (Story 9:16 ou Fil 1:1) avec choix du lieu, aperçu visuel et partage d'image."
            )
        )

        GuideSectionCard(
            title = "6. Tchat, widget, thème & mises à jour",
            surfaceColor = palette.cardSurface,
            titleColor = WhiteText,
            bodyColor = CreamSurface,
            items = listOf(
                "Tchat & présence" to "Bannière des membres en ligne et salon général ; les notifications push fonctionnent app réduite ou fermée via FCM.",
                "Widget « Séances du jour »" to "Affiche la séance active, les bilans du jour et les derniers messages en suivant le thème choisi.",
                "Menu latéral" to "Bascule Thème bleu / cramoisi, vérifie et télécharge les mises à jour APK depuis Google Drive."
            )
        )

        CreamSelectorPill(
            text = "Retour à la séance",
            onClick = onBackToWorkout,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))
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
    val view = LocalView.current
    val density = LocalDensity.current

    var zoom by remember(source) { mutableFloatStateOf(1f) }
    var panOffsetPx by remember(source) { mutableStateOf(Offset.Zero) }
    var outputSizePx by remember(source) { mutableIntStateOf(512) }
    var previewBoxPx by remember(source) { mutableFloatStateOf(1f) }
    val imageBitmap = remember(source) { source.asImageBitmap() }

    val srcW = source.width.coerceAtLeast(1).toFloat()
    val srcH = source.height.coerceAtLeast(1).toFloat()
    val fitScale = minOf(previewBoxPx / srcW, previewBoxPx / srcH)
    val fitW = srcW * fitScale
    val fitH = srcH * fitScale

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

                    val localFitScale = minOf(boxPx / srcW, boxPx / srcH)
                    val localFitW = srcW * localFitScale
                    val localFitH = srcH * localFitScale

                    val maxPanX = ((localFitW * zoom - boxPx) / 2f).coerceAtLeast(0f)
                    val maxPanY = ((localFitH * zoom - boxPx) / 2f).coerceAtLeast(0f)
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
                                    val nextMaxX = ((localFitW * nextZoom - boxPx) / 2f).coerceAtLeast(0f)
                                    val nextMaxY = ((localFitH * nextZoom - boxPx) / 2f).coerceAtLeast(0f)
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
                            contentDescription = "Aperçu photo originale puis recadrage 1:1",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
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
                            onClick = {
                                playChoiceClick(view)
                                outputSizePx = px
                            },
                            label = { Text(label) }
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = innerSurfaceColor,
                        modifier = Modifier.clickable {
                            playChoiceClick(view)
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
                        onClick = {
                            val nextZoom = (zoom - 0.5f).coerceIn(1f, 6f)
                            val nextMaxX = ((fitW * nextZoom - previewBoxPx) / 2f).coerceAtLeast(0f)
                            val nextMaxY = ((fitH * nextZoom - previewBoxPx) / 2f).coerceAtLeast(0f)
                            zoom = nextZoom
                            panOffsetPx = Offset(
                                x = panOffsetPx.x.coerceIn(-nextMaxX, nextMaxX),
                                y = panOffsetPx.y.coerceIn(-nextMaxY, nextMaxY)
                            )
                        },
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
                            val savedPath = saveCroppedAvatarBitmapFit(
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
    currentGymName: String,
    currentDiplomaLocation: String,
    currentPrivateRecipientId: String,
    myChatSenderId: String,
    palette: AppPalette,
    directoryRepository: ChatDirectoryRepository = remember { ChatDirectoryRepository() },
    onSaveProfile: (UserProfile, String, String, String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var firstName by remember { mutableStateOf(currentProfile.firstName) }
    var gymName by remember { mutableStateOf(currentGymName) }
    var diplomaLocationDraft by remember { mutableStateOf(currentDiplomaLocation) }
    var selectedSuggestionTitle by remember { mutableStateOf(currentGymName.trim()) }
    var gymSuggestions by remember { mutableStateOf<List<GymSearchSuggestion>>(emptyList()) }
    var gpsAnchoredSearch by remember { mutableStateOf(true) }
    var hasSearchedGyms by remember { mutableStateOf(false) }
    var searchingGyms by remember { mutableStateOf(false) }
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
    var privateRecipientId by remember { mutableStateOf(currentPrivateRecipientId) }
    val directoryMembers by remember(directoryRepository, myChatSenderId) {
        directoryRepository.observeMembers(excludeSenderId = myChatSenderId)
    }.collectAsState(initial = emptyList())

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
                        onClick = {
                            playChoiceClick(view)
                            imagePickerLauncher.launch("image/*")
                        },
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

                OutlinedTextField(
                    value = gymName,
                    onValueChange = { gymName = it },
                    label = { Text("Ma salle préférée") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = diplomaLocationDraft,
                    onValueChange = { diplomaLocationDraft = it },
                    label = { Text("Lieu du moment / diplôme") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Fitness Park", "Basic-Fit", "ON AIR", "Muscu").forEach { brand ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = CreamSurface,
                            border = BorderStroke(1.dp, InkBlack),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    playChoiceClick(view)
                                    scope.launch {
                                        searchingGyms = true
                                        hasSearchedGyms = true
                                        val seed = gymName.trim().ifBlank { brand }
                                        val query = if (seed.contains(brand, ignoreCase = true)) seed else "$brand $seed"
                                        val outcome = searchGymsByQuery(
                                            context = context,
                                            query = query,
                                            radiusKm = DEFAULT_GYM_SEARCH_RADIUS_KM
                                        )
                                        gymSuggestions = outcome.suggestions
                                        gpsAnchoredSearch = outcome.gpsAnchored
                                        searchingGyms = false
                                    }
                                }
                        ) {
                            Text(
                                text = brand,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CreamSelectorPill(
                        text = if (searchingGyms) "Recherche..." else "Rechercher",
                        onClick = {
                            scope.launch {
                                searchingGyms = true
                                hasSearchedGyms = true
                                val outcome = searchGymsByQuery(
                                    context = context,
                                    query = gymName,
                                    radiusKm = DEFAULT_GYM_SEARCH_RADIUS_KM
                                )
                                gymSuggestions = outcome.suggestions
                                gpsAnchoredSearch = outcome.gpsAnchored
                                searchingGyms = false
                            }
                        },
                        modifier = Modifier.weight(1f).height(40.dp)
                    )
                    CreamSelectorPill(
                        text = "25 km",
                        onClick = {
                            scope.launch {
                                searchingGyms = true
                                hasSearchedGyms = true
                                val outcome = searchGymsAroundMe(
                                    context = context,
                                    radiusKm = DEFAULT_GYM_SEARCH_RADIUS_KM
                                )
                                gymSuggestions = outcome.suggestions
                                gpsAnchoredSearch = outcome.gpsAnchored
                                searchingGyms = false
                            }
                        },
                        modifier = Modifier.height(40.dp)
                    )
                    CreamSelectorPill(
                        text = "Maps",
                        onClick = { openMapsSearchForGym(context, gymName) },
                        modifier = Modifier.height(40.dp)
                    )
                }

                if (hasSearchedGyms && !gpsAnchoredSearch) {
                    Text(
                        text = "Position GPS indisponible : recherche élargie sans filtre de distance.",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = GoldPill
                    )
                }

                if (gymSuggestions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        gymSuggestions.forEach { s ->
                            val isSelected = selectedSuggestionTitle.equals(s.title, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) GoldPill else CreamSurface,
                                border = BorderStroke(if (isSelected) 2.dp else 1.5.dp, InkBlack),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        playChoiceClick(view)
                                        gymName = s.title
                                        selectedSuggestionTitle = s.title
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = s.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Black,
                                            color = InkBlack,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Text(
                                                text = "Sélectionnée",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Black,
                                                color = InkBlack
                                            )
                                        }
                                    }
                                    if (s.subtitle.isNotBlank()) {
                                        Text(
                                            text = s.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkBlack.copy(alpha = 0.75f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = palette.innerSurface,
                                            modifier = Modifier.clickable {
                                                playChoiceClick(view)
                                                gymName = s.title
                                                selectedSuggestionTitle = s.title
                                            }
                                        ) {
                                            Text(
                                                text = "Salle préférée",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = GoldPill,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = InkBlack,
                                            modifier = Modifier.clickable {
                                                playChoiceClick(view)
                                                diplomaLocationDraft = s.title
                                                selectedSuggestionTitle = s.title
                                            }
                                        ) {
                                            Text(
                                                text = "Lieu du moment",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = WhiteText,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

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
                        onClick = {
                            playChoiceClick(view)
                            isMale = true
                        },
                        label = { Text("Homme") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !isMale,
                        onClick = {
                            playChoiceClick(view)
                            isMale = false
                        },
                        label = { Text("Femme") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Text(
            text = "Choisir un membre (annuaire)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = WhiteText
        )
        if (directoryMembers.isEmpty()) {
            Text(
                text = "Aucun autre membre détecté pour l'instant.",
                style = MaterialTheme.typography.bodySmall,
                color = CreamSurface
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                directoryMembers.forEach { member ->
                    val isSelected = privateRecipientId == member.senderId
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) GoldPill else CreamSurface,
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, InkBlack),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                playChoiceClick(view)
                                privateRecipientId = member.senderId
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = member.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Black,
                                color = InkBlack
                            )
                            Text(
                                text = member.senderId.take(8),
                                style = MaterialTheme.typography.labelSmall,
                                color = InkBlack.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = privateRecipientId,
            onValueChange = { privateRecipientId = it.trim() },
            label = { Text("ID destinataire privé (bilan auto)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "Mon ID tchat : $myChatSenderId",
            style = MaterialTheme.typography.bodySmall,
            color = CreamSurface
        )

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
                        ),
                        gymName.trim(),
                        diplomaLocationDraft.trim(),
                        privateRecipientId
                    )
                },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SummaryScreen(
    profile: UserProfile,
    profileConfigured: Boolean,
    palette: AppPalette,
    onOpenProfile: () -> Unit,
    sessionName: String,
    onSessionNameChange: (String) -> Unit,
    sessionDateStr: String,
    startTime: String?,
    endTime: String?,
    sets: List<SetEntry>,
    totalVolumeKg: Double,
    estimatedCalories: Int,
    totalTimeSec: Int,
    workTimeSec: Int,
    pauseTimeSec: Int,
    recipientEmail: String,
    onEmailChange: (String) -> Unit,
    onExportAndSendFit: () -> Unit,
    onExportForGarminAndOpen: () -> Unit,
    onOpenStoryShare: () -> Unit,
    onBackToWorkout: () -> Unit
) {
    val view = LocalView.current
    val totalReps = sets.sumOf { it.reps }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProfileAvatarBadge(
                firstName = profile.firstName,
                avatarPath = profile.avatarPath,
                onClick = {}
            )
            Column {
                Text(
                    sessionName.ifBlank { "Compte rendu de séance" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = WhiteText
                )
                Text(
                    "$sessionDateStr • ${startTime ?: "—"} → ${endTime ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = CreamSurface
                )
            }
        }

        if (!profileConfigured) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CreamSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        playChoiceClick(view)
                        onOpenProfile()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Profil non renseigné : complète poids, taille et âge pour une meilleure comptabilité des calories.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = InkBlack,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Profil",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        color = palette.accentText
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = CreamSurface
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = sessionName,
                    onValueChange = onSessionNameChange,
                    label = { Text("Nom de la séance") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text("Date & heures : $sessionDateStr • ${startTime ?: "—"} → ${endTime ?: "—"}", style = MaterialTheme.typography.bodyMedium, color = InkBlack)
                Text("Séries : ${sets.size}  •  Répétitions : $totalReps", style = MaterialTheme.typography.bodyMedium, color = InkBlack)
                Text(
                    "Poids / Volume total : ${String.format(Locale.FRANCE, "%.1f", totalVolumeKg)} kg",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = InkBlack
                )
                Text(
                    "Calories estimées : $estimatedCalories kcal",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = InkBlack
                )
                Text("Temps complet : ${formatDurationHms(totalTimeSec)}", style = MaterialTheme.typography.bodyMedium, color = InkBlack)
                Text("Temps de travail : ${formatDurationHms(workTimeSec)}", style = MaterialTheme.typography.bodyMedium, color = InkBlack)
                Text("Temps de repos : ${formatDurationHms(pauseTimeSec)}", style = MaterialTheme.typography.bodyMedium, color = InkBlack)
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
                    "Détail des séries",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WhiteText
                )
                if (sets.isEmpty()) {
                    Text(
                        "Aucune série enregistrée.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CreamSurface
                    )
                } else {
                    sets.forEachIndexed { idx, item ->
                        val vol = item.reps * item.weightKg
                        val rest = item.restSeconds?.let { " • repos ${it}s" } ?: ""
                        val metricTxt = formatMetricLabel(item.exercise, item.reps)
                        Text(
                            "#${idx + 1} ${item.exercise} (${item.muscle}) : $metricTxt × ${item.weightKg} kg (${String.format(Locale.FRANCE, "%.0f", vol)} kg) à ${item.timeStr}$rest",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WhiteText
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Exportation & Garmin Connect (.FIT)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WhiteText
                )
                Text(
                    "L'option Garmin enregistre le .FIT dans Téléchargements/MuscuTracker puis ouvre la page d'importation Garmin Connect.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CreamSurface
                )
                OutlinedTextField(
                    value = recipientEmail,
                    onValueChange = onEmailChange,
                    label = { Text("Adresse e-mail destinataire") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = sets.isNotEmpty(),
                    onClick = {
                        playChoiceClick(view)
                        onExportAndSendFit()
                    },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(2.5.dp, InkBlack),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldPill,
                        contentColor = InkBlack,
                        disabledContainerColor = DisabledGreyPill,
                        disabledContentColor = InkBlack
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                ) {
                    Text(
                        text = "Exporter .FIT (Téléchargements + E-mail)",
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 20.sp,
                            textAlign = TextAlign.Center
                        )
                    )
                }
                Button(
                    enabled = sets.isNotEmpty(),
                    onClick = {
                        playChoiceClick(view)
                        onExportForGarminAndOpen()
                    },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(2.dp, InkBlack),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CreamSurface,
                        contentColor = InkBlack,
                        disabledContainerColor = DisabledGreyPill,
                        disabledContentColor = InkBlack
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                ) {
                    Text(
                        text = "Sauvegarder dans MuscuTracker & Ouvrir Garmin",
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 20.sp,
                            textAlign = TextAlign.Center
                        )
                    )
                }
            }
        }

        GoldPillButton(
            text = "Ouvrir Story & Partage →",
            onClick = onOpenStoryShare,
            modifier = Modifier.fillMaxWidth()
        )

        CreamSelectorPill(
            text = "Retour à la séance",
            onClick = onBackToWorkout,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun StoryShareScreen(
    profile: UserProfile,
    palette: AppPalette,
    blueTheme: Boolean,
    locationLabel: String,
    onLocationChange: (String) -> Unit,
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
    onShareImageFormat: (ShareFormat) -> Unit,
    onBackToSummary: () -> Unit,
    onBackToWorkout: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    var selectedFormat by remember { mutableStateOf(ShareFormat.STORY) }

    val previewBitmap = remember(
        selectedFormat,
        sessionName,
        sessionDateStr,
        startTime,
        endTime,
        sets.size,
        totalVolumeKg,
        estimatedCalories,
        totalTimeSec,
        workTimeSec,
        pauseTimeSec,
        profile,
        blueTheme,
        locationLabel
    ) {
        createWorkoutShareBitmap(
            context = context,
            format = selectedFormat,
            sessionName = sessionName,
            sessionDateStr = sessionDateStr,
            startTime = startTime,
            endTime = endTime,
            sets = sets,
            totalVolumeKg = totalVolumeKg,
            estimatedCalories = estimatedCalories,
            totalTimeSec = totalTimeSec,
            workTimeSec = workTimeSec,
            pauseTimeSec = pauseTimeSec,
            avatarPath = profile.avatarPath,
            firstName = profile.firstName,
            isMale = profile.isMale,
            blueTheme = blueTheme,
            locationLabel = locationLabel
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
            "Story & Partage",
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Partager l'image de séance",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WhiteText
                )
                Text(
                    "Choisis le format puis génère l'image avec photo ronde en haut, bandeau Muscu Tracker et statistiques.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CreamSurface
                )
                OutlinedTextField(
                    value = locationLabel,
                    onValueChange = onLocationChange,
                    label = { Text("Lieu du diplôme") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShareFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = {
                                playChoiceClick(view)
                                selectedFormat = fmt
                            },
                            label = { Text(fmt.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Aperçu du diplôme",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CreamSurface)
                )
                GoldPillButton(
                    text = "Partager (${selectedFormat.label})",
                    onClick = { onShareImageFormat(selectedFormat) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        CreamSelectorPill(
            text = "Voir le compte rendu (.FIT)",
            onClick = onBackToSummary,
            modifier = Modifier.fillMaxWidth()
        )
        CreamSelectorPill(
            text = "Retour à la séance",
            onClick = onBackToWorkout,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

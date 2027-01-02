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
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.ImageBitmap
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.stefsav.muscutracker.chat.ChatDirectoryRepository
import com.stefsav.muscutracker.chat.ChatMessage
import com.stefsav.muscutracker.chat.FirebaseGeneralChatRepository
import com.stefsav.muscutracker.chat.FirebasePrivateChatRepository
import com.stefsav.muscutracker.chat.GeneralChatScreen
import com.stefsav.muscutracker.chat.LiveAthleteRepository
import com.stefsav.muscutracker.chat.LiveAthleteRoute
import com.stefsav.muscutracker.chat.OnlineUser
import com.stefsav.muscutracker.chat.PrivateChatScreen
import com.stefsav.muscutracker.chat.clearUserPresence
import com.stefsav.muscutracker.chat.encodeAvatarBase64FromPath
import com.stefsav.muscutracker.chat.getOrCreateChatSenderId
import com.stefsav.muscutracker.chat.notifyIncomingChatMessage
import com.stefsav.muscutracker.chat.notifyIncomingPrivateChatMessage
import com.stefsav.muscutracker.chat.observeOnlineUsers
import com.stefsav.muscutracker.chat.registerCurrentFcmToken
import com.stefsav.muscutracker.chat.registerUserPresence
import com.stefsav.muscutracker.chat.removeOnlineUsersListener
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

private enum class GongCue { START_SET, END_SET, PLANK_DONE, COUNTDOWN_BEEP }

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
                    val env = (t / 0.008).coerceIn(0.0, 1.0) * ((durationSec - t) / 0.03).coerceIn(0.0, 1.0)
                    (sin(2.0 * PI * baseFreq * t) * 0.45 * env).coerceIn(-1.0, 1.0)
                } else {
                    val attack = (t / 0.012).coerceIn(0.0, 1.0)
                    val decay = if (cue == GongCue.START_SET) 4.2 else if (cue == GongCue.END_SET) 3.6 else 2.8
                    val env = attack * exp(-decay * t)
                    val f1 = sin(2.0 * PI * baseFreq * t)
                    val f2 = 0.55 * sin(2.0 * PI * (baseFreq * 1.498) * t + 0.3)
                    val f3 = 0.30 * sin(2.0 * PI * (baseFreq * 2.412) * t + 0.8)
                    val shimmer = 0.14 * sin(2.0 * PI * (baseFreq * 3.18) * t) * exp(-7.5 * t)
                    ((f1 + f2 + f3 + shimmer) * 0.42 * env).coerceIn(-1.0, 1.0)
                }
                pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) view?.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        view?.playSoundEffect(SoundEffectConstants.CLICK)
    }
    gongAudioScope.launch {
        try {
            val sampleRate = 22050
            val numSamples = (sampleRate * 0.035).toInt().coerceAtLeast(1)
            val pcm = ShortArray(numSamples)
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                pcm[i] = (sin(2.0 * PI * 1250.0 * t) * 0.35 * exp(-85.0 * t) * Short.MAX_VALUE).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(45L)
            track.stop()
            track.release()
        } catch (_: Exception) {
        }
    }
}

internal val VaselineFontFamily = FontFamily(
    Font(R.font.vaseline_extra, FontWeight.Normal),
    Font(R.font.vaseline_extra, FontWeight.Medium),
    Font(R.font.vaseline_extra, FontWeight.SemiBold),
    Font(R.font.vaseline_extra, FontWeight.Bold),
    Font(R.font.vaseline_extra, FontWeight.Black)
)

internal val CrimsonBgTop = Color(0xFFA81D17)
internal val CrimsonBgBottom = Color(0xFF8C1410)
internal val CrimsonCard = Color(0xFFC4332A)
internal val CrimsonInner = Color(0xFFB3251D)
private val BlueBgTop = Color(0xFF102A43)
private val BlueBgBottom = Color(0xFF0A1929)
private val BlueCard = Color(0xFF1E4976)
private val BlueInner = Color(0xFF132F4C)
internal val CreamSurface = Color(0xFFF6EAD1)
internal val CreamMuted = Color(0xFFEBD9B7)
internal val GoldPill = Color(0xFFF7B500)
internal val ActionGreen = Color(0xFF16A34A)
internal val ActionRed = Color(0xFFDC2626)
private val DisabledGreyPill = Color(0xFF9C9A96)
internal val InkBlack = Color(0xFF121212)
internal val WhiteText = Color(0xFFFFFFFF)

internal data class AppPalette(val bgTop: Color, val bgBottom: Color, val cardSurface: Color, val innerSurface: Color, val accentText: Color)
private data class AppUpdateInfo(val versionCode: Long, val versionName: String, val apkUrl: String, val notes: String)
private data class GymSearchSuggestion(val title: String, val subtitle: String, val distanceMeters: Float? = null, val lat: Double? = null, val lon: Double? = null)
private data class GymSearchOutcome(val suggestions: List<GymSearchSuggestion>, val gpsAnchored: Boolean)
private sealed class UpdateCheckResult {
    data class UpdateFound(val info: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val remoteCode: Long, val localCode: Long) : UpdateCheckResult()
    data class Error(val reason: String) : UpdateCheckResult()
}

private fun paletteFor(blueTheme: Boolean): AppPalette = if (blueTheme) {
    AppPalette(BlueBgTop, BlueBgBottom, BlueCard, BlueInner, CreamSurface)
} else {
    AppPalette(CrimsonBgTop, CrimsonBgBottom, CrimsonCard, CrimsonInner, CrimsonInner)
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

data class ProgramStep(val muscle: String, val defaultReps: Int, val defaultSets: Int = 3)
data class ExerciseMaxRecord(val maxWeightKg: Double, val repsAtMax: Int, val lastReps: Int, val usedCount: Int = 0, val lastUpdatedMillis: Long = 0L)
data class SetEntry(val muscle: String, val exercise: String, val reps: Int, val weightKg: Double, val restSeconds: Int?, val timeStr: String, val timeMillis: Long)
data class SerieCalorie(val exo: String, val chargeKg: Double, val reps: Int, val dureeSec: Int)
data class PersistedSession(
    val sessionName: String, val sessionDateStr: String, val startTime: String?, val startMillis: Long?,
    val endTime: String?, val endMillis: Long?, val lastSetMillis: Long?, val pauseStartMillis: Long?,
    val pauseRunning: Boolean, val accumulatedPauseSec: Int, val lastCompletedRestSec: Int?,
    val accumulatedActiveWorkSec: Int = 0, val activeSegmentStartMillis: Long? = null, val sessionTimerRunning: Boolean = false,
    val workoutModeName: String = WorkoutMode.FREE.name, val programStepIndex: Int = 0, val targetSetsForStep: Int = 3,
    val setsDoneOnStep: Int = 0, val selectedMuscle: String? = null, val selectedExercise: String? = null, val sets: List<SetEntry>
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
private val muscleByExercise: Map<String, String> = exercisesByMuscle.entries.flatMap { (m, l) -> l.map { it to m } }.toMap()
private val upperBodyProgram = listOf(ProgramStep("Pectoraux", 10, 3), ProgramStep("Dos", 10, 3), ProgramStep("Épaules", 12, 3), ProgramStep("Biceps", 12, 3), ProgramStep("Triceps", 12, 3), ProgramStep("Abdominaux", 15, 3))
private val lowerBodyProgram = listOf(ProgramStep("Quadriceps", 10, 3), ProgramStep("Ischio-jambiers", 12, 3), ProgramStep("Fessiers", 12, 3), ProgramStep("Mollets", 15, 3), ProgramStep("Abdominaux", 15, 3))

private data class HomeAbsExercise(val name: String, val isTimedSeconds: Boolean, val defaultTarget: Int, val defaultWeightKg: Double = 0.0, val restAfterSec: Int = 30, val tip: String)
private val homeAbsProgram = listOf(
    HomeAbsExercise("Roulage abdominaux à genoux", false, 10, 0.0, 30, "Ab wheel à genoux, bassin gainé."),
    HomeAbsExercise("Planche", true, 60, 0.0, 30, "Gainage ventral 1:00."),
    HomeAbsExercise("Planche latérale droite", false, 10, 0.0, 5, "10 mouvements de bras contrôlés."),
    HomeAbsExercise("Planche latérale gauche", false, 10, 0.0, 30, "10 mouvements de bras contrôlés."),
    HomeAbsExercise("Crunch bicyclette", false, 40, 0.0, 30, "Rotation complète sans tirer sur la nuque."),
    HomeAbsExercise("Relevé de jambes allongé", false, 20, 0.0, 30, "Bas du dos collé au sol."),
    HomeAbsExercise("Rotations russes", false, 30, 7.5, 30, "Pieds décollés, 7,5 kg.")
)
private val muscles = exercisesByMuscle.keys.toList()
private val repOptions = (1..30).map { it.toString() }
private val plankDurationOptions = listOf("15", "20", "30", "45", "60", "75", "90", "120")
private val weightOptions = (0..150 step 5).map { it.toString() }

private fun isGainageExercise(exercise: String): Boolean = exercise.trim().equals("Gainage", ignoreCase = true)
private fun formatMetricLabel(exercise: String, value: Int): String = if (isGainageExercise(exercise)) "${value}s" else "$value rép."
private fun formatWeightNumber(weightKg: Double): String = if (weightKg % 1.0 == 0.0) weightKg.toInt().toString() else String.format(Locale.US, "%.1f", weightKg)
private fun formatRecordDate(millis: Long): String = if (millis <= 0L) "" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("dd/MM/yy", Locale.FRANCE))
private fun loadUserGymName(context: Context): String = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_USER_GYM_NAME, "").orEmpty()
private fun saveUserGymName(context: Context, gymName: String) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_USER_GYM_NAME, gymName.trim()).apply()
private fun getSavedEmail(context: Context): String = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_EMAIL, "") ?: ""
private fun saveEmail(context: Context, email: String) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_EMAIL, email.trim()).apply()
private fun isProfileConfigured(context: Context): Boolean = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_PROFILE_CONFIGURED, false)
private fun loadUserProfile(context: Context): UserProfile {
    val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return UserProfile(p.getString(KEY_FIRST_NAME, "") ?: "", p.getFloat(KEY_WEIGHT_KG, 63.0f).toDouble(), p.getFloat(KEY_HEIGHT_CM, 175.0f).toDouble(), p.getInt(KEY_AGE_YEARS, 62), p.getBoolean(KEY_IS_MALE, true), p.getString(KEY_AVATAR_PATH, null))
}
private fun saveUserProfile(context: Context, profile: UserProfile) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_PROFILE_CONFIGURED, true).putString(KEY_FIRST_NAME, profile.firstName.trim()).putFloat(KEY_WEIGHT_KG, profile.weightKg.toFloat()).putFloat(KEY_HEIGHT_CM, profile.heightCm.toFloat()).putInt(KEY_AGE_YEARS, profile.ageYears).putBoolean(KEY_IS_MALE, profile.isMale).putString(KEY_AVATAR_PATH, profile.avatarPath).apply()
}
private fun buildUpdatedUserProfile(base: UserProfile, firstName: String, weightKg: Double, heightCm: Double, ageYears: Int, isMale: Boolean, avatarPath: String?): UserProfile =
    runCatching { base.copy(firstName = firstName, weightKg = weightKg, heightCm = heightCm, ageYears = ageYears, isMale = isMale, avatarPath = avatarPath ?: "") }
        .getOrElse { UserProfile(firstName, weightKg, heightCm, ageYears, isMale, avatarPath) }

private fun decodeMemberAvatarBitmap(member: Any): ImageBitmap? {
    val raw = listOf("avatarBase64", "photoBase64", "avatar", "photoUrl", "avatarPath").firstNotNullOfOrNull { prop ->
        runCatching {
            val getter = member.javaClass.getMethod("get${prop.replaceFirstChar { it.uppercase() }}")
            getter.invoke(member) as? String
        }.getOrNull()?.takeIf { it.isNotBlank() }
    } ?: return null
    return runCatching {
        val clean = raw.substringAfter("base64,", raw)
        val bytes = Base64.decode(clean, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

private fun loadBlueTheme(context: Context): Boolean = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_BLUE_THEME, false)
private fun saveBlueTheme(context: Context, enabled: Boolean) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_BLUE_THEME, enabled).apply()
private fun loadDiplomaLocation(context: Context, fallbackIsAtGym: Boolean): String = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_DIPLOMA_LOCATION, null)?.takeIf { it.isNotBlank() } ?: if (fallbackIsAtGym) "Fitness Park Diderot" else loadUserGymName(context).ifBlank { "Saint-Maurice" }
private fun saveDiplomaLocation(context: Context, location: String) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_DIPLOMA_LOCATION, location.trim()).apply()

private fun rotateBitmapDegrees(bitmap: Bitmap, degrees: Float): Bitmap {
    val norm = ((degrees % 360f) + 360f) % 360f
    if (norm == 0f) return bitmap
    val matrix = Matrix().apply { postRotate(norm) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

private fun loadCorrectedBitmapFromUri(context: Context, sourceUri: Uri): Bitmap? {
    return try {
        val tempFile = File(context.cacheDir, "temp_avatar_source")
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            tempFile.outputStream().use { output -> input.copyTo(output) }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxSide / (sampleSize * 2) >= 2048) sampleSize *= 2
        val raw = BitmapFactory.decodeFile(tempFile.absolutePath, BitmapFactory.Options().apply { inSampleSize = sampleSize }) ?: return null
        val exifDeg = try {
            when (ExifInterface(tempFile.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) { 0f }
        tempFile.delete()
        rotateBitmapDegrees(raw, exifDeg)
    } catch (_: Exception) { null }
}

private fun saveCroppedAvatarBitmap(context: Context, source: Bitmap, rotationDeg: Float, zoom: Float, panOffsetPx: Offset, previewBoxPx: Float, outputSizePx: Int): String? {
    return try {
        val rotated = rotateBitmapDegrees(source, rotationDeg)
        val srcW = rotated.width.coerceAtLeast(1).toFloat(); val srcH = rotated.height.coerceAtLeast(1).toFloat()
        val safeBox = previewBoxPx.coerceAtLeast(1f); val safeZoom = zoom.coerceIn(1f, 6f)
        val fitScale = minOf(safeBox / srcW, safeBox / srcH)
        val fitW = srcW * fitScale; val fitH = srcH * fitScale
        val maxPanX = ((fitW * safeZoom - safeBox) / 2f).coerceAtLeast(0f)
        val maxPanY = ((fitH * safeZoom - safeBox) / 2f).coerceAtLeast(0f)
        val clampedX = panOffsetPx.x.coerceIn(-maxPanX, maxPanX); val clampedY = panOffsetPx.y.coerceIn(-maxPanY, maxPanY)
        val ratio = outputSizePx.toFloat() / safeBox
        val outW = fitW * safeZoom * ratio; val outH = fitH * safeZoom * ratio
        val left = (outputSizePx - outW) / 2f + clampedX * ratio; val top = (outputSizePx - outH) / 2f + clampedY * ratio
        val outBmp = Bitmap.createBitmap(outputSizePx, outputSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp); canvas.drawColor(AndroidColor.BLACK)
        canvas.drawBitmap(rotated, null, RectF(left, top, left + outW, top + outH), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        if (rotated !== source) rotated.recycle()
        val outFile = File(context.filesDir, "profile_avatar.jpg")
        FileOutputStream(outFile).use { out -> outBmp.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        outBmp.recycle()
        if (outFile.exists() && outFile.length() > 0L) outFile.absolutePath else null
    } catch (_: Exception) { null }
}

private val jjMmAaFormatter = DateTimeFormatter.ofPattern("dd MM yy", Locale.FRANCE)
private fun buildAutoSessionName(mode: WorkoutMode, liveLocationLabel: String, isAbsProgram: Boolean = false, date: LocalDate = LocalDate.now()): String {
    val label = when { isAbsProgram -> "Abdos"; mode == WorkoutMode.UPPER -> "Haut"; mode == WorkoutMode.LOWER -> "Bas"; else -> "Libre" }
    val place = if (liveLocationLabel.isNotBlank()) " ${liveLocationLabel.trim()}" else ""
    return "Séance Muscu $label$place ${date.format(jjMmAaFormatter)}"
}
private fun finalizeSessionName(rawName: String, date: LocalDate = LocalDate.now()): String {
    val clean = rawName.trim().ifEmpty { "Séance Muscu" }
    return if (Regex("""\b\d{2}\s\d{2}\s\d{2}$""").containsMatchIn(clean)) clean else "$clean ${date.format(jjMmAaFormatter)}"
}
private fun currentTimeString(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
private fun currentShortTimeString(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
private fun currentDateShortString(): String = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE))
private fun currentFileStamp(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("ddMMyyHHmmss", Locale.FRANCE))
private fun formatSeconds(totalSec: Int): String = String.format(Locale.FRANCE, "%02d:%02d", totalSec.coerceAtLeast(0) / 60, totalSec.coerceAtLeast(0) % 60)
private fun formatDurationHms(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    return if (s >= 3600) String.format(Locale.FRANCE, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) else String.format(Locale.FRANCE, "%02d:%02d", s / 60, s % 60)
}

private fun getLastKnownLocationSafe(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    return runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        listOfNotNull(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm?.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }.getOrNull()
}
private suspend fun resolveLiveLocationLabel(context: Context, status: GymPresenceStatus): String = withContext(Dispatchers.IO) {
    if (status.isAtGym) return@withContext "FP Diderot"
    val loc = getLastKnownLocationSafe(context) ?: return@withContext ""
    runCatching { @Suppress("DEPRECATION") Geocoder(context, Locale.FRANCE).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.locality.orEmpty() }.getOrElse { "" }.take(22)
}
private fun openMapsSearchForGym(context: Context, query: String) {
    val q = query.trim().ifBlank { "salle de sport" }
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(q)}"))) }
        .onFailure { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(q)}"))) }
}

private fun distanceMetersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val out = FloatArray(1); Location.distanceBetween(lat1, lon1, lat2, lon2, out); return out.firstOrNull() ?: Float.MAX_VALUE
}
private fun formatDistanceKm(meters: Float?): String = if (meters == null || !meters.isFinite()) "" else if (meters < 1000f) "${meters.roundToInt()} m" else String.format(Locale.FRANCE, "%.1f km", meters / 1000f)
private fun isGymLikeQuery(text: String): Boolean = listOf("fitness", "park", "basic-fit", "basic fit", "on air", "neoness", "muscu", "musculation", "salle", "sport", "gym", "club", "training").any { it in text.lowercase(Locale.FRANCE) }
private fun escapeOverpassRegex(raw: String): String = raw.trim().replace(Regex("""[.*+?^${'$'}()|\[\]\\]"""), "")
private val gymBrandKeywords = listOf("fitness park", "basic-fit", "basic fit", "on air", "neoness", "keep cool", "gigagym", "cmg", "cercles de la forme", "l'orange bleue", "salle de sport", "musculation", "fitness", "gym", "training")
private fun normalizeGymKey(title: String, subtitle: String, lat: Double?, lon: Double?): String =
    "${title.lowercase(Locale.FRANCE).replace(Regex("""\b(salle de sport|club|centre)\b"""), "").trim()}|${if (lat != null && lon != null) "${String.format(Locale.US, "%.2f", lat)},${String.format(Locale.US, "%.2f", lon)}" else subtitle.lowercase(Locale.FRANCE).take(24)}"
private fun scoreGymSuggestion(s: GymSearchSuggestion, query: String): Int {
    var score = 0; val t = s.title.lowercase(Locale.FRANCE)
    if (gymBrandKeywords.any { it in t }) score += 40
    if (query.isNotBlank() && query.lowercase(Locale.FRANCE) in t) score += 30
    if (s.subtitle.contains("•")) score += 10
    score += (25f - ((s.distanceMeters ?: 25_000f) / 1000f).coerceIn(0f, 25f)).roundToInt(); return score
}
private suspend fun fetchOverpassJson(ql: String): String? = withContext(Dispatchers.IO) {
    for (endpoint in listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")) {
        val body = runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply { requestMethod = "POST"; connectTimeout = 6000; readTimeout = 8000; doOutput = true; setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8"); setRequestProperty("User-Agent", "MuscuTracker-Android") }
            conn.outputStream.use { it.write("data=${Uri.encode(ql)}".toByteArray(Charsets.UTF_8)) }
            val txt = if (conn.responseCode in 200..299) conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else null
            conn.disconnect(); txt
        }.getOrNull()
        if (!body.isNullOrBlank()) return@withContext body
    }
    null
}
private suspend fun searchNominatimGyms(query: String, lat: Double?, lon: Double?, radiusKm: Double): List<GymSearchSuggestion> = withContext(Dispatchers.IO) {
    runCatching {
        val latD = radiusKm / 111.0; val lonD = if (lat != null) radiusKm / (111.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.25)) else 0.25
        val vb = if (lat != null && lon != null) "&viewbox=${lon - lonD},${lat - latD},${lon + lonD},${lat + latD}&bounded=0" else ""
        val url = "https://nominatim.openstreetmap.org/search?q=${Uri.encode(if (isGymLikeQuery(query)) query else "$query salle musculation")}&format=jsonv2&addressdetails=1&limit=12$vb"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply { requestMethod = "GET"; connectTimeout = 6000; readTimeout = 8000; setRequestProperty("User-Agent", "MuscuTracker-Android"); setRequestProperty("Accept-Language", "fr") }
        if (conn.responseCode !in 200..299) { conn.disconnect(); return@withContext emptyList() }
        val arr = JSONArray(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }); conn.disconnect()
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = obj.optString("display_name", "").substringBefore(",").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val iLat = obj.optDouble("lat", Double.NaN); val iLon = obj.optDouble("lon", Double.NaN)
            val distM = if (lat != null && lon != null && !iLat.isNaN() && !iLon.isNaN()) distanceMetersBetween(lat, lon, iLat, iLon) else null
            if (distM != null && distM > radiusKm * 1000.0 * 1.15) return@mapNotNull null
            val addr = obj.optJSONObject("address")
            val sub = listOfNotNull(distM?.let { formatDistanceKm(it) }?.ifBlank { null }, addr?.optString("road", "")?.ifBlank { null }, addr?.optString("city", "")?.ifBlank { addr.optString("town", "") }?.ifBlank { null }).joinToString(" • ")
            GymSearchSuggestion(title.take(48), sub.ifBlank { "Salle de sport" }, distM, if (!iLat.isNaN()) iLat else null, if (!iLon.isNaN()) iLon else null)
        }
    }.getOrElse { emptyList() }
}
private suspend fun searchGymsOverpassAround(lat: Double, lon: Double, radiusMeters: Int, queryFilter: String = ""): List<GymSearchSuggestion> = withContext(Dispatchers.IO) {
    val safe = escapeOverpassRegex(queryFilter); val nameRegex = if (safe.length >= 2) """["name"~"$safe",i]""" else ""
    val ql = """[out:json][timeout:10];(nwr(around:$radiusMeters,$lat,$lon)["leisure"="fitness_centre"]$nameRegex;nwr(around:$radiusMeters,$lat,$lon)["amenity"="gym"]$nameRegex;nwr(around:$radiusMeters,$lat,$lon)["sport"="fitness"]$nameRegex;nwr(around:$radiusMeters,$lat,$lon)["name"~"Fitness Park|Basic-Fit|ON AIR|Neoness|Keep Cool|GigaGym",i];);out center 40;"""
    val body = fetchOverpassJson(ql) ?: return@withContext emptyList()
    runCatching {
        val els = JSONObject(body).optJSONArray("elements") ?: return@withContext emptyList()
        (0 until els.length()).mapNotNull { i ->
            val el = els.optJSONObject(i) ?: return@mapNotNull null
            val tags = el.optJSONObject("tags") ?: return@mapNotNull null
            val name = tags.optString("name", "").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val center = el.optJSONObject("center")
            val eLat = el.optDouble("lat", center?.optDouble("lat", Double.NaN) ?: Double.NaN)
            val eLon = el.optDouble("lon", center?.optDouble("lon", Double.NaN) ?: Double.NaN)
            val distM = if (!eLat.isNaN() && !eLon.isNaN()) distanceMetersBetween(lat, lon, eLat, eLon) else null
            val sub = listOfNotNull(distM?.let { formatDistanceKm(it) }?.ifBlank { null }, tags.optString("addr:street", "").ifBlank { null }, tags.optString("addr:city", "").ifBlank { null }).joinToString(" • ")
            GymSearchSuggestion(name.take(48), sub.ifBlank { "Salle de sport" }, distM, if (!eLat.isNaN()) eLat else null, if (!eLon.isNaN()) eLon else null)
        }
    }.getOrElse { emptyList() }
}
private suspend fun searchGymsByQuery(context: Context, query: String, radiusKm: Double = DEFAULT_GYM_SEARCH_RADIUS_KM): GymSearchOutcome = withContext(Dispatchers.IO) {
    val clean = query.trim(); if (clean.length < 2) return@withContext GymSearchOutcome(emptyList(), false)
    val anchor = getLastKnownLocationSafe(context)
    val overpass = if (anchor != null) searchGymsOverpassAround(anchor.latitude, anchor.longitude, (radiusKm * 1000.0).roundToInt(), if (isGymLikeQuery(clean) && !clean.equals("muscu", true)) clean else "") else emptyList()
    val nominatim = searchNominatimGyms(clean, anchor?.latitude, anchor?.longitude, radiusKm)
    val merged = (overpass + nominatim).distinctBy { normalizeGymKey(it.title, it.subtitle, it.lat, it.lon) }.sortedByDescending { scoreGymSuggestion(it, clean) }.take(20)
    GymSearchOutcome(merged, anchor != null)
}
private suspend fun searchGymsAroundMe(context: Context, radiusKm: Double = DEFAULT_GYM_SEARCH_RADIUS_KM): GymSearchOutcome = withContext(Dispatchers.IO) {
    val loc = getLastKnownLocationSafe(context) ?: return@withContext GymSearchOutcome(emptyList(), false)
    val overpass = searchGymsOverpassAround(loc.latitude, loc.longitude, (radiusKm * 1000.0).roundToInt())
    val nominatim = if (overpass.size < 8) searchNominatimGyms("Fitness Park musculation", loc.latitude, loc.longitude, radiusKm) else emptyList()
    GymSearchOutcome((overpass + nominatim).distinctBy { normalizeGymKey(it.title, it.subtitle, it.lat, it.lon) }.sortedBy { it.distanceMeters ?: Float.MAX_VALUE }.take(20), true)
}

private fun loadExerciseWeightUsage(context: Context): Map<String, Map<String, Int>> = runCatching {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_EXERCISE_WEIGHT_USAGE, "{}") ?: "{}"
    val root = JSONObject(raw); val out = mutableMapOf<String, Map<String, Int>>()
    root.keys().forEach { k -> val obj = root.optJSONObject(k) ?: return@forEach; out[k] = obj.keys().asSequence().associateWith { obj.optInt(it, 0) } }
    out
}.getOrElse { emptyMap() }
private fun saveExerciseWeightUsage(context: Context, usage: Map<String, Map<String, Int>>) = runCatching {
    val root = JSONObject(); usage.forEach { (k, m) -> root.put(k, JSONObject().apply { m.forEach { (wk, c) -> put(wk, c) } }) }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_EXERCISE_WEIGHT_USAGE, root.toString()).apply()
}
private fun updateExerciseWeightUsage(context: Context, current: Map<String, Map<String, Int>>, exercise: String, weightKg: Double): Map<String, Map<String, Int>> {
    if (exercise.isBlank() || isGainageExercise(exercise) || weightKg <= 0.0) return current
    val key = formatWeightNumber(weightKg); val m = current[exercise].orEmpty().toMutableMap(); m[key] = (m[key] ?: 0) + 1
    return current.toMutableMap().apply { put(exercise, m) }.also { saveExerciseWeightUsage(context, it) }
}
private fun setReferenceWeightForExercise(context: Context, current: Map<String, Map<String, Int>>, exercise: String, weightKg: Double): Map<String, Map<String, Int>> {
    if (exercise.isBlank() || isGainageExercise(exercise) || weightKg <= 0.0) return current
    val key = formatWeightNumber(weightKg); val m = current[exercise].orEmpty().toMutableMap(); m[key] = max(m[key] ?: 0, (m.values.maxOrNull() ?: 0) + 10)
    return current.toMutableMap().apply { put(exercise, m) }.also { saveExerciseWeightUsage(context, it) }
}
private fun getMostUsedWeightForExercise(usage: Map<String, Map<String, Int>>, exercise: String): Double? =
    usage[exercise]?.maxByOrNull { (_, c) -> c }?.key?.toDoubleOrNull()

private fun loadExerciseRecords(context: Context): Map<String, ExerciseMaxRecord> = runCatching {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_EXERCISE_RECORDS, "{}") ?: "{}"
    val root = JSONObject(raw)
    root.keys().asSequence().mapNotNull { k ->
        val obj = root.optJSONObject(k) ?: return@mapNotNull null
        k to ExerciseMaxRecord(obj.optDouble("maxWeightKg", 0.0), obj.optInt("repsAtMax", 0), obj.optInt("lastReps", 0), obj.optInt("usedCount", 1), obj.optLong("lastUpdatedMillis", 0L))
    }.toMap()
}.getOrElse { emptyMap() }
private fun saveExerciseRecords(context: Context, records: Map<String, ExerciseMaxRecord>) = runCatching {
    val root = JSONObject(); records.forEach { (k, r) -> root.put(k, JSONObject().put("maxWeightKg", r.maxWeightKg).put("repsAtMax", r.repsAtMax).put("lastReps", r.lastReps).put("usedCount", r.usedCount).put("lastUpdatedMillis", r.lastUpdatedMillis)) }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_EXERCISE_RECORDS, root.toString()).apply()
}
private fun updateExerciseRecord(context: Context, current: Map<String, ExerciseMaxRecord>, exercise: String, reps: Int, weightKg: Double, ts: Long = System.currentTimeMillis()): Map<String, ExerciseMaxRecord> {
    if (exercise.isBlank()) return current
    val ex = current[exercise]; val cnt = (ex?.usedCount ?: 0) + 1
    val rec = if (ex == null || weightKg > ex.maxWeightKg || (weightKg == ex.maxWeightKg && reps > ex.repsAtMax)) ExerciseMaxRecord(weightKg, reps, reps, cnt, ts) else ex.copy(lastReps = reps, usedCount = cnt, lastUpdatedMillis = ts)
    return current.toMutableMap().apply { put(exercise, rec) }.also { saveExerciseRecords(context, it) }
}
private fun setManualExerciseRecord(context: Context, current: Map<String, ExerciseMaxRecord>, exercise: String, maxWeightKg: Double, repsAtMax: Int, ts: Long = System.currentTimeMillis()): Map<String, ExerciseMaxRecord> {
    val ex = current[exercise]
    return current.toMutableMap().apply { put(exercise, ExerciseMaxRecord(maxWeightKg.coerceAtLeast(0.0), repsAtMax.coerceAtLeast(0), ex?.lastReps ?: repsAtMax, max(ex?.usedCount ?: 0, 1), ts)) }.also { saveExerciseRecords(context, it) }
}

fun kcalSeance(series: List<SerieCalorie>, dureeTotaleSec: Int, poidsKg: Double, tailleCm: Double, age: Int, homme: Boolean, rpe: Int = 6): Double {
    if (dureeTotaleSec <= 0 && series.isEmpty()) return 0.0
    val m = (10.0 * poidsKg + 6.25 * tailleCm - 5.0 * age + if (homme) 5.0 else -161.0) / 24.0
    val ref = series.groupBy { it.exo }.mapValues { (exo, list) -> val m1 = list.maxOfOrNull { it.chargeKg * (1.0 + it.reps / 30.0) } ?: 0.0; if (m1 > 0.0) m1 else if (isGainageExercise(exo)) 1.0 else 0.0 }
    var tTravail = 0.0; var sommeIT = 0.0
    series.forEach { s -> val d = ref[s.exo] ?: 0.0; val iten = if (d <= 0.0) 0.0 else if (isGainageExercise(s.exo) && s.chargeKg == 0.0) 0.45 else (s.chargeKg / d).coerceIn(0.0, 1.0); val t = s.dureeSec.coerceAtLeast(0) / 3600.0; tTravail += t; sommeIT += iten * t }
    val tTotal = dureeTotaleSec.coerceAtLeast(0) / 3600.0; val tRepos = (tTotal - tTravail).coerceAtLeast(0.0); val iMoy = if (tTravail > 0.0) sommeIT / tTravail else 0.0
    return (m * (tTotal + (1.0 + 0.05 * (rpe - 6)).coerceIn(0.85, 1.25) * (2.5 * tTravail + 5.0 * sommeIT + 1.0 * tRepos)) * (1.05 + 0.10 * iMoy)).coerceAtLeast(0.0)
}
private fun estimateCaloriesWithModel(sets: List<SetEntry>, totalTimeSec: Int, workTimeSec: Int, profile: UserProfile): Int {
    if (sets.isEmpty()) return 0
    val perSet = if (workTimeSec > 0) (workTimeSec / sets.size).coerceAtLeast(15) else 35
    val base = kcalSeance(sets.map { SerieCalorie(it.exercise, it.weightKg, it.reps, if (isGainageExercise(it.exercise)) it.reps.coerceAtLeast(15) else perSet) }, totalTimeSec.coerceAtLeast(workTimeSec).coerceAtLeast(sets.size * perSet), profile.weightKg, profile.heightCm, profile.ageYears, profile.isMale)
    return (base * 1.12 + sets.count { it.weightKg <= 0.0 } * 1.15 * (profile.weightKg / 63.0).coerceIn(0.75, 1.45)).roundToInt().coerceAtLeast(0)
}

private fun saveActiveSession(context: Context, s: PersistedSession) = runCatching {
    val arr = JSONArray().apply { s.sets.forEach { put(JSONObject().put("muscle", it.muscle).put("exercise", it.exercise).put("reps", it.reps).put("weightKg", it.weightKg).put("restSeconds", it.restSeconds ?: JSONObject.NULL).put("timeStr", it.timeStr).put("timeMillis", it.timeMillis)) } }
    val root = JSONObject().put("sessionName", s.sessionName).put("sessionDateStr", s.sessionDateStr).put("startTime", s.startTime ?: JSONObject.NULL).put("startMillis", s.startMillis ?: JSONObject.NULL).put("endTime", s.endTime ?: JSONObject.NULL).put("endMillis", s.endMillis ?: JSONObject.NULL).put("accumulatedActiveWorkSec", s.accumulatedActiveWorkSec).put("workoutModeName", s.workoutModeName).put("programStepIndex", s.programStepIndex).put("targetSetsForStep", s.targetSetsForStep).put("setsDoneOnStep", s.setsDoneOnStep).put("selectedMuscle", s.selectedMuscle ?: JSONObject.NULL).put("selectedExercise", s.selectedExercise ?: JSONObject.NULL).put("sets", arr)
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE_SESSION, root.toString()).apply()
}
private fun loadActiveSession(context: Context): PersistedSession? = runCatching {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_ACTIVE_SESSION, null) ?: return null
    val root = JSONObject(raw); val arr = root.optJSONArray("sets") ?: JSONArray()
    val sets = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> SetEntry(o.optString("muscle", "Quadriceps"), o.optString("exercise", "Exercice"), o.optInt("reps", 1), o.optDouble("weightKg", 0.0), if (o.isNull("restSeconds")) null else o.optInt("restSeconds"), o.optString("timeStr", ""), o.optLong("timeMillis", 0L)) } }
    PersistedSession(root.optString("sessionName", "Séance Muscu"), root.optString("sessionDateStr", currentDateShortString()), root.optString("startTime").takeIf { it.isNotBlank() && it != "null" }, if (root.isNull("startMillis")) null else root.optLong("startMillis"), root.optString("endTime").takeIf { it.isNotBlank() && it != "null" }, if (root.isNull("endMillis")) null else root.optLong("endMillis"), null, null, false, 0, null, root.optInt("accumulatedActiveWorkSec", 0), null, false, root.optString("workoutModeName", WorkoutMode.FREE.name), root.optInt("programStepIndex", 0), root.optInt("targetSetsForStep", 3).coerceAtLeast(1), root.optInt("setsDoneOnStep", 0), root.optString("selectedMuscle").takeIf { it.isNotBlank() && it != "null" }, root.optString("selectedExercise").takeIf { it.isNotBlank() && it != "null" }, sets)
}.getOrNull()
private fun clearActiveSession(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().remove(KEY_ACTIVE_SESSION).apply()

private fun writeBytesToDownloadsFolder(context: Context, bytes: ByteArray, fileName: String, subFolder: String?): Uri? {
    val rel = if (subFolder.isNullOrBlank()) Environment.DIRECTORY_DOWNLOADS else "${Environment.DIRECTORY_DOWNLOADS}/$subFolder"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, fileName); put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream"); put(MediaStore.Downloads.RELATIVE_PATH, rel); put(MediaStore.Downloads.IS_PENDING, 1) }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
        v.clear(); v.put(MediaStore.Downloads.IS_PENDING, 0); context.contentResolver.update(uri, v, null, null); return uri
    }
    @Suppress("DEPRECATION") val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), subFolder ?: "").apply { mkdirs() }
    val out = File(dir, fileName).apply { writeBytes(bytes) }
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
}
private fun saveFitBytesToDocuments(context: Context, bytes: ByteArray, fileName: String, subFolder: String? = "MuscuTracker"): String? {
    val rel = if (subFolder.isNullOrBlank()) Environment.DIRECTORY_DOCUMENTS else "${Environment.DIRECTORY_DOCUMENTS}/$subFolder"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val v = ContentValues().apply { put(MediaStore.Files.FileColumns.DISPLAY_NAME, fileName); put(MediaStore.Files.FileColumns.MIME_TYPE, "application/octet-stream"); put(MediaStore.Files.FileColumns.RELATIVE_PATH, rel); put(MediaStore.Files.FileColumns.IS_PENDING, 1) }
        val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), v) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
        v.clear(); v.put(MediaStore.Files.FileColumns.IS_PENDING, 0); context.contentResolver.update(uri, v, null, null); return "$rel/$fileName"
    }
    @Suppress("DEPRECATION") val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), subFolder ?: "").apply { mkdirs() }
    return File(dir, fileName).apply { writeBytes(bytes) }.absolutePath
}
private fun saveFitToDownloadsAndSendEmail(context: Context, bytes: ByteArray, fileName: String, recipientEmail: String, summaryText: String) {
    runCatching {
        val uri = writeBytesToDownloadsFolder(context, bytes, fileName, null)
        Toast.makeText(context, "Sauvegardé dans Téléchargements : $fileName", Toast.LENGTH_SHORT).show()
        val intent = Intent(Intent.ACTION_SEND).apply { type = "application/octet-stream"; putExtra(Intent.EXTRA_STREAM, uri); putExtra(Intent.EXTRA_SUBJECT, "Séance Muscu FIT - $fileName"); putExtra(Intent.EXTRA_TEXT, summaryText); if (recipientEmail.isNotBlank()) putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail.trim())); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.startActivity(Intent.createChooser(intent, "Envoyer $fileName"))
    }.onFailure { e -> Toast.makeText(context, "Erreur export FIT : ${e.message}", Toast.LENGTH_LONG).show() }
}
private fun saveFitToAppFolderAndOpenGarminImport(context: Context, bytes: ByteArray, fileName: String) {
    runCatching {
        writeBytesToDownloadsFolder(context, bytes, fileName, GARMIN_SUBFOLDER)
        Toast.makeText(context, "Enregistré dans Téléchargements/$GARMIN_SUBFOLDER/$fileName", Toast.LENGTH_LONG).show()
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GARMIN_IMPORT_URL)))
    }.onFailure { e -> Toast.makeText(context, "Erreur export Garmin : ${e.message}", Toast.LENGTH_LONG).show() }
}

private fun loadVaselineTypeface(context: Context): Typeface = runCatching { ResourcesCompat.getFont(context, R.font.vaseline_extra) }.getOrNull() ?: Typeface.SANS_SERIF

private fun drawRoundedAvatar(canvas: Canvas, avatarPath: String?, cx: Float, cy: Float, radius: Float, borderColor: Int) {
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = borderColor
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }
    val bmp = avatarPath?.takeIf { it.isNotBlank() }?.let { path ->
        runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
    }
    if (bmp != null) {
        val saveCount = canvas.save()
        val clipPath = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        canvas.clipPath(clipPath)
        val srcSize = minOf(bmp.width, bmp.height)
        val srcLeft = (bmp.width - srcSize) / 2
        val srcTop = (bmp.height - srcSize) / 2
        val srcRect = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
        val dstRect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawBitmap(bmp, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.restoreToCount(saveCount)
        bmp.recycle()
    } else {
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#EBD9B7")
            style = Paint.Style.FILL
        })
    }
    canvas.drawCircle(cx, cy, radius, borderPaint)
}

private fun drawStatCard(canvas: Canvas, rect: RectF, label: String, value: String, tf: Typeface, accentColor: Int) {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.FILL }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#121212"); style = Paint.Style.STROKE; strokeWidth = 5f }
    canvas.drawRoundRect(rect, 26f, 26f, fill)
    canvas.drawRoundRect(rect, 26f, 26f, stroke)
    canvas.drawText(value, rect.centerX(), rect.centerY() + 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor; typeface = tf; textSize = 54f; textAlign = Paint.Align.CENTER })
    canvas.drawText(label, rect.centerX(), rect.bottom - 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#121212"); typeface = tf; textSize = 26f; textAlign = Paint.Align.CENTER })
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
    locationLabel: String,
    sessionDateStr: String = "",
    startTime: String? = null,
    endTime: String? = null
): Bitmap = createWorkoutShareBitmap(
    context = context,
    format = ShareFormat.STORY,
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
    avatarPath = avatarPath,
    firstName = firstName,
    isMale = isMale,
    blueTheme = blueTheme,
    locationLabel = locationLabel
)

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
    firstName: String,
    isMale: Boolean,
    blueTheme: Boolean,
    locationLabel: String
): Bitmap {
    val w = format.width
    val h = format.height
    val isStory = format == ShareFormat.STORY
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val tf = loadVaselineTypeface(context)

    val primary = if (blueTheme) AndroidColor.parseColor("#1E4976") else AndroidColor.parseColor("#A81D17")
    val darkBg = if (blueTheme) AndroidColor.parseColor("#102A43") else AndroidColor.parseColor("#8C1410")
    val cream = AndroidColor.parseColor("#F6EAD1")
    val gold = AndroidColor.parseColor("#F7B500")
    val ink = AndroidColor.parseColor("#121212")

    c.drawColor(cream)
    c.drawRect(18f, 18f, w - 18f, h - 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; style = Paint.Style.STROKE; strokeWidth = 24f })
    c.drawRect(44f, 44f, w - 44f, h - 44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold; style = Paint.Style.STROKE; strokeWidth = 6f })

    val headerH = if (isStory) 270f else 185f
    c.drawRoundRect(RectF(64f, 64f, w - 64f, 64f + headerH), 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; style = Paint.Style.FILL })
    c.drawText("DIPLÔME MUSCU TRACKER", w / 2f, if (isStory) 160f else 135f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold; typeface = tf; textSize = if (isStory) 58f else 44f; textAlign = Paint.Align.CENTER })
    c.drawText(sessionName.uppercase(Locale.FRANCE).take(34), w / 2f, if (isStory) 232f else 192f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; typeface = tf; textSize = if (isStory) 34f else 26f; textAlign = Paint.Align.CENTER })

    val dateLine = buildString {
        if (sessionDateStr.isNotBlank()) append(sessionDateStr)
        if (!startTime.isNullOrBlank() && !endTime.isNullOrBlank()) {
            if (isNotEmpty()) append(" • ")
            append("${startTime.take(5)} → ${endTime.take(5)}")
        }
    }
    if (dateLine.isNotBlank()) {
        c.drawText(dateLine, w / 2f, if (isStory) 292f else 228f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cream; typeface = tf; textSize = if (isStory) 28f else 22f; textAlign = Paint.Align.CENTER })
    }

    val avatarCy = if (isStory) 480f else 355f
    val avatarR = if (isStory) 108f else 78f
    drawRoundedAvatar(c, avatarPath, w / 2f, avatarCy, avatarR, gold)

    val athleteLabel = firstName.trim().ifBlank { "Athlète" }
    val nameY = avatarCy + avatarR + if (isStory) 62f else 46f
    c.drawText(athleteLabel.uppercase(Locale.FRANCE), w / 2f, nameY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = tf; textSize = if (isStory) 48f else 36f; textAlign = Paint.Align.CENTER })
    c.drawText("Lieu : ${locationLabel.ifBlank { "Saint-Maurice" }}", w / 2f, nameY + if (isStory) 44f else 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkBg; typeface = tf; textSize = if (isStory) 30f else 24f; textAlign = Paint.Align.CENTER })

    val gridTop = nameY + if (isStory) 88f else 62f
    val cardH = if (isStory) 170f else 128f
    val gap = 24f; val side = 72f; val cardW = (w - side * 2 - gap) / 2f

    drawStatCard(c, RectF(side, gridTop, side + cardW, gridTop + cardH), "VOLUME TOTAL", "${totalVolumeKg.roundToInt()} kg", tf, primary)
    drawStatCard(c, RectF(side + cardW + gap, gridTop, w - side, gridTop + cardH), "CALORIES", "$estimatedCalories kcal", tf, primary)
    drawStatCard(c, RectF(side, gridTop + cardH + gap, side + cardW, gridTop + cardH * 2 + gap), "SÉRIES / RÉP.", "${sets.size} • ${sets.sumOf { it.reps }}", tf, primary)
    drawStatCard(c, RectF(side + cardW + gap, gridTop + cardH + gap, w - side, gridTop + cardH * 2 + gap), "DURÉE TOTALE", formatDurationHms(totalTimeSec), tf, primary)

    val durY = gridTop + cardH * 2 + gap + if (isStory) 56f else 44f
    c.drawText("Travail : ${formatDurationHms(workTimeSec)}  •  Repos : ${formatDurationHms(pauseTimeSec)}", w / 2f, durY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = tf; textSize = if (isStory) 32f else 24f; textAlign = Paint.Align.CENTER })

    if (isStory) {
        val listTop = durY + 52f
        val listRect = RectF(68f, listTop, w - 68f, h - 220f)
        c.drawRoundRect(listRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.FILL })
        c.drawRoundRect(listRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.STROKE; strokeWidth = 5f })
        c.drawText("DÉTAIL DE LA SÉANCE", w / 2f, listTop + 54f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; typeface = tf; textSize = 34f; textAlign = Paint.Align.CENTER })

        val grouped = sets.groupBy { it.exercise }.entries.toList().take(12)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = tf; textSize = 27f; textAlign = Paint.Align.LEFT }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; typeface = tf; textSize = 27f; textAlign = Paint.Align.RIGHT }
        if (grouped.isEmpty()) {
            c.drawText("Aucune série enregistrée", w / 2f, listTop + 140f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.GRAY; typeface = tf; textSize = 30f; textAlign = Paint.Align.CENTER })
        } else {
            grouped.forEachIndexed { i, (exo, list) ->
                val y = listTop + 114f + i * 52f
                if (y < listRect.bottom - 26f) {
                    val vol = list.sumOf { it.reps * it.weightKg }.roundToInt()
                    val bestW = list.maxOfOrNull { it.weightKg } ?: 0.0
                    c.drawText(exo.take(26), listRect.left + 32f, y, linePaint)
                    c.drawText("${list.size} sé. • max ${formatWeightNumber(bestW)} kg ($vol kg)", listRect.right - 32f, y, rightPaint)
                }
            }
        }
    }
    val sigY = if (isStory) h - 135f else h - 115f
    val sigPath = Path().apply {
        moveTo(w / 2f - 190f, sigY)
        cubicTo(w / 2f - 120f, sigY - 42f, w / 2f - 50f, sigY + 34f, w / 2f + 10f, sigY - 12f)
        cubicTo(w / 2f + 65f, sigY - 48f, w / 2f + 110f, sigY + 18f, w / 2f + 190f, sigY - 6f)
    }
    c.drawPath(sigPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
    })
    c.drawText("Signature du coach • Muscu Tracker", w / 2f, sigY + 42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = primary
        typeface = tf
        textSize = if (isStory) 24f else 20f
        textAlign = Paint.Align.CENTER
    })

    c.drawText("Muscu Tracker", w / 2f, h - 62f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; typeface = tf; textSize = if (isStory) 30f else 24f; textAlign = Paint.Align.CENTER })
    return bmp
}

private fun shareWorkoutImage(context: Context, bitmap: Bitmap, fileName: String) {
    val dir = File(context.cacheDir, "shared_images").apply { mkdirs() }
    val outFile = File(dir, fileName); FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "Partager"))
}

private fun getInstalledAppVersionCode(context: Context): Long = runCatching { val p = context.packageManager.getPackageInfo(context.packageName, 0); if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong() }.getOrDefault(1L)
private fun getInstalledAppVersionName(context: Context): String = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0" }.getOrDefault("1.0")
private suspend fun checkAppUpdateDiagnostic(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
    runCatching {
        val conn = (URL(DRIVE_VERSION_JSON_URL).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000; instanceFollowRedirects = true }
        val body = conn.inputStream.bufferedReader().use { it.readText() }; conn.disconnect()
        val json = JSONObject(body); val remote = json.optLong("versionCode", 0L); val local = getInstalledAppVersionCode(context)
        if (remote > local) UpdateCheckResult.UpdateFound(AppUpdateInfo(remote, json.optString("versionName", remote.toString()), DRIVE_DEFAULT_APK_URL, json.optString("notes", ""))) else UpdateCheckResult.UpToDate(remote, local)
    }.getOrElse { UpdateCheckResult.Error(it.message ?: "Erreur") }
}
private fun downloadAndInstallApkUpdate(context: Context, update: AppUpdateInfo) {
    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    dm.enqueue(DownloadManager.Request(Uri.parse(update.apkUrl)).setTitle("MuscuTracker v${update.versionName}").setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "MuscuTracker_v${update.versionName}.apk"))
    Toast.makeText(context, "Téléchargement v${update.versionName} lancé", Toast.LENGTH_SHORT).show()
}
private fun cleanupApkDownloadWatcher(context: Context) { activeApkTimeoutRunnable?.let { apkMainHandler.removeCallbacks(it) }; activeApkReceiver?.let { runCatching { context.unregisterReceiver(it) } } }

@Composable
internal fun VaselineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, containerColor: Color = GoldPill, contentColor: Color = InkBlack, fontSize: Int = 20) {
    Button(onClick = onClick, shape = RoundedCornerShape(999.dp), border = BorderStroke(2.dp, InkBlack), colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), modifier = modifier) {
        Text(text, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = fontSize.sp, textAlign = TextAlign.Center))
    }
}

@Composable
private fun OnlineAvatarsBar(
    directoryRepository: ChatDirectoryRepository,
    mySenderId: String,
    activeRecipientId: String,
    palette: AppPalette,
    onSelectMember: (String, String) -> Unit,
    onOpenGeneralChat: () -> Unit
) {
    val view = LocalView.current
    val members by remember(directoryRepository, mySenderId) {
        directoryRepository.observeMembers(excludeSenderId = mySenderId)
    }.collectAsState(initial = emptyList())

    var onlineUsers by remember { mutableStateOf<List<OnlineUser>>(emptyList()) }
    DisposableEffect(mySenderId) {
        val listener = observeOnlineUsers(maxInactiveMillis = 2 * 60 * 1000L) { users ->
            onlineUsers = users.filter { it.senderId != mySenderId }
        }
        onDispose { removeOnlineUsersListener(listener) }
    }

    val onlineById = remember(onlineUsers) { onlineUsers.associateBy { it.senderId } }
    val uniqueMembers = remember(members, onlineUsers, mySenderId) {
        val byId = linkedMapOf<String, Pair<String, String?>>()
        members.filter { it.senderId.isNotBlank() && it.senderId != mySenderId }.forEach { m ->
            byId[m.senderId] = m.displayName.trim().ifBlank { m.senderId.take(6) } to m.avatarBase64
        }
        onlineUsers.forEach { u ->
            val current = byId[u.senderId]
            val name = current?.first?.takeIf { it.isNotBlank() } ?: u.author.trim().ifBlank { u.senderId.take(6) }
            val avatar = current?.second ?: u.avatarBase64
            byId[u.senderId] = name to avatar
        }
        byId.entries.map { (id, pair) -> Triple(id, pair.first, pair.second) }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CreamSurface,
        border = BorderStroke(2.dp, InkBlack),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable { playChoiceClick(view); onOpenGeneralChat() }
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(GoldPill)
                        .border(2.dp, InkBlack, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Tous",
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            color = InkBlack
                        )
                    )
                }
                Text(
                    "Général",
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = InkBlack
                    )
                )
            }

            if (uniqueMembers.isEmpty()) {
                Text(
                    "Personne en ligne",
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = InkBlack.copy(0.7f)
                    )
                )
            } else {
                uniqueMembers.forEach { (senderId, label, avatarB64) ->
                    val isSelected = senderId == activeRecipientId
                    val isOnline = onlineById[senderId]?.online == true
                    val avatarBitmap = remember(avatarB64) {
                        avatarB64?.takeIf { it.isNotBlank() }?.let { raw ->
                            runCatching {
                                val clean = raw.substringAfter("base64,", raw)
                                val bytes = Base64.decode(clean, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                            }.getOrNull()
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { playChoiceClick(view); onSelectMember(senderId, label) }
                    ) {
                        Box(Modifier.size(50.dp)) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(if (isSelected) GoldPill else palette.cardSurface)
                                    .border(if (isSelected) 3.dp else 2.dp, InkBlack, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap,
                                        contentDescription = label,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        label.take(2).uppercase(Locale.FRANCE),
                                        style = TextStyle(
                                            fontFamily = VaselineFontFamily,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 17.sp,
                                            color = WhiteText
                                        )
                                    )
                                }
                            }
                            if (isOnline) {
                                Box(
                                    Modifier
                                        .size(13.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(ActionGreen)
                                        .border(2.dp, CreamSurface, CircleShape)
                                )
                            }
                        }
                        Text(
                            label,
                            maxLines = 1,
                            style = TextStyle(
                                fontFamily = VaselineFontFamily,
                                fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                                fontSize = 12.sp,
                                color = InkBlack
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenPickerDialog(title: String, items: List<String>, selectedItem: String, palette: AppPalette, onSelect: (String) -> Unit, onDismiss: () -> Unit, subtitleForItem: ((String) -> String)? = null) {
    val view = LocalView.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom))).statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            val headerHeight = 62.dp
            val listHeight = (maxHeight - headerHeight - 12.dp).coerceAtLeast(120.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().height(headerHeight), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = WhiteText), maxLines = 1, modifier = Modifier.weight(1f))
                    Surface(shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.5.dp, InkBlack), modifier = Modifier.height(50.dp).clickable { playChoiceClick(view); onDismiss() }) {
                        Box(Modifier.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) { Text("Fermer", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 20.sp, color = InkBlack)) }
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().height(listHeight), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp)) {
                    itemsIndexed(items) { _, item ->
                        val isSelected = item.equals(selectedItem, ignoreCase = true); val sub = subtitleForItem?.invoke(item)
                        Surface(shape = RoundedCornerShape(22.dp), color = if (isSelected) GoldPill else CreamSurface, border = BorderStroke(if (isSelected) 3.5.dp else 2.5.dp, InkBlack), modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 76.dp).clickable { playChoiceClick(view); onSelect(item); onDismiss() }) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Text(item, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 32.sp, color = InkBlack, textAlign = TextAlign.Center))
                                if (!sub.isNullOrBlank()) Text(sub, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkBlack.copy(0.78f), textAlign = TextAlign.Center))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WheelPickerBox(label: String, value: String, options: List<String>, onSelect: (String) -> Unit, innerColor: Color, modifier: Modifier = Modifier, trailingButton: (@Composable () -> Unit)? = null) {
    val view = LocalView.current; val scope = rememberCoroutineScope()
    val initialIndex = options.indexOfFirst { (it.toDoubleOrNull() ?: -999.0) == (value.toDoubleOrNull() ?: -999.0) }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex); val fling = rememberSnapFlingBehavior(lazyListState = listState)
    var userScrolledWheel by remember { mutableStateOf(false) }
    LaunchedEffect(value, options) {
        val td = value.toDoubleOrNull()
        val idx = if (td != null) options.indexOfFirst { (it.toDoubleOrNull() ?: -999.0) == td } else options.indexOfFirst { it.equals(value, ignoreCase = true) }
        if (idx >= 0 && !listState.isScrollInProgress && listState.firstVisibleItemIndex != idx) scope.launch { listState.scrollToItem(idx) }
    }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) userScrolledWheel = true
        else if (userScrolledWheel) {
            userScrolledWheel = false; val chosen = options[(listState.firstVisibleItemIndex + 1).coerceIn(0, options.lastIndex)]
            if (chosen != value) { playChoiceClick(view); onSelect(chosen) }
        }
    }
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack)) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 18.sp, color = InkBlack))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(140.dp).clip(RoundedCornerShape(14.dp)).background(innerColor).border(2.5.dp, GoldPill, RoundedCornerShape(14.dp))) {
                    LazyColumn(state = listState, flingBehavior = fling, contentPadding = PaddingValues(vertical = 46.dp), modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(options) { idx, opt ->
                            val vd = value.toDoubleOrNull(); val od = opt.toDoubleOrNull()
                            val sel = (vd != null && od != null && vd == od) || opt.equals(value, true) || (value.isBlank() && idx == 0)
                            Box(Modifier.fillMaxWidth().height(48.dp).clickable { playChoiceClick(view); userScrolledWheel = false; onSelect(opt) }, contentAlignment = Alignment.Center) {
                                Text(opt, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = if (sel) 38.sp else 25.sp, color = if (sel) GoldPill else WhiteText.copy(0.55f)))
                            }
                        }
                    }
                }
                trailingButton?.invoke()
            }
        }
    }
}

@Composable
fun MuscuTrackerApp(requestedScreen: String? = null, onConsumeRequestedScreen: () -> Unit = {}) {
    val context = LocalContext.current; val view = LocalView.current; val scope = rememberCoroutineScope(); val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(context) { onDispose { cleanupApkDownloadWatcher(context.applicationContext) } }

    var blueTheme by remember { mutableStateOf(loadBlueTheme(context)) }
    val palette = remember(blueTheme) { paletteFor(blueTheme) }
    val chatRepository = remember { FirebaseGeneralChatRepository() }
    val privateChatRepository = remember { FirebasePrivateChatRepository() }
    val chatDirectoryRepository = remember { ChatDirectoryRepository() }
    val liveRepository = remember { LiveAthleteRepository() }
    val myChatSenderId = remember(context) { getOrCreateChatSenderId(context) }

    val restored = remember { loadActiveSession(context) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var currentScreen by remember { mutableStateOf(requestedScreen ?: "workout") }
    var selectedLiveAthleteId by remember { mutableStateOf<String?>(null) }
    var activePrivateRecipientId by remember { mutableStateOf(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "").orEmpty()) }
    var activePrivateRecipientName by remember { mutableStateOf("Destinataire") }
    var gymStatus by remember { mutableStateOf(GymPresenceStatus(false)) }
    var liveLocationLabel by remember { mutableStateOf("") }
    var profileGymName by remember { mutableStateOf(loadUserGymName(context)) }
    var diplomaLocation by remember { mutableStateOf(loadDiplomaLocation(context, false)) }
    var profile by remember { mutableStateOf(loadUserProfile(context)) }
    var profileConfigured by remember { mutableStateOf(isProfileConfigured(context)) }
    var exerciseRecords by remember { mutableStateOf(loadExerciseRecords(context)) }
    var exerciseWeightUsage by remember { mutableStateOf(loadExerciseWeightUsage(context)) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }

    var workoutMode by remember { mutableStateOf(runCatching { WorkoutMode.valueOf(restored?.workoutModeName ?: WorkoutMode.FREE.name) }.getOrDefault(WorkoutMode.FREE)) }
    var programStepIndex by remember { mutableIntStateOf(restored?.programStepIndex ?: 0) }
    var targetSetsForStep by remember { mutableIntStateOf(restored?.targetSetsForStep ?: 3) }
    var setsDoneOnStep by remember { mutableIntStateOf(restored?.setsDoneOnStep ?: 0) }

    var sessionName by remember { mutableStateOf(restored?.sessionName ?: buildAutoSessionName(WorkoutMode.FREE, "")) }
    var sessionNameCustomizedByUser by remember { mutableStateOf(false) }
    val sessionDateStr = remember { restored?.sessionDateStr ?: currentDateShortString() }
    var startTime by remember { mutableStateOf(restored?.startTime) }; var startMillis by remember { mutableStateOf(restored?.startMillis) }
    var endTime by remember { mutableStateOf(restored?.endTime) }; var endMillis by remember { mutableStateOf(restored?.endMillis) }

    var selectedMuscle by remember { mutableStateOf<String>(restored?.selectedMuscle?.takeIf { exercisesByMuscle.containsKey(it) } ?: muscles.first()) }
    var muscleMenuOpen by remember { mutableStateOf(false) }
    val muscleExercises = remember(selectedMuscle) { exercisesByMuscle[selectedMuscle].orEmpty() }
    var selectedExercise by remember { mutableStateOf<String>(restored?.selectedExercise?.takeIf { it.isNotBlank() } ?: muscleExercises.firstOrNull().orEmpty()) }
    var exerciseMenuOpen by remember { mutableStateOf(false) }
    var repsText by remember { mutableStateOf("10") }; var weightText by remember { mutableStateOf("20") }

    var sessionTimerRunning by remember { mutableStateOf(false) }; var activeSegmentStartMillis by remember { mutableStateOf<Long?>(null) }
    var accumulatedActiveWorkSec by remember { mutableIntStateOf(restored?.accumulatedActiveWorkSec ?: 0) }; var liveSessionSec by remember { mutableIntStateOf(restored?.accumulatedActiveWorkSec ?: 0) }
    var pauseRunning by remember { mutableStateOf(false) }; var pauseStartMillis by remember { mutableStateOf<Long?>(null) }
    var accumulatedPauseSec by remember { mutableIntStateOf(0) }; var elapsedPauseSec by remember { mutableIntStateOf(0) }
    val sets = remember { mutableStateListOf<SetEntry>().apply { if (restored != null) addAll(restored.sets) } }

    var summarySessionName by remember { mutableStateOf(sessionName) }; var summaryStartTime by remember { mutableStateOf(startTime) }; var summaryEndTime by remember { mutableStateOf(endTime) }
    val summarySets = remember { mutableStateListOf<SetEntry>() }
    var summaryVolume by remember { mutableStateOf(0.0) }; var summaryKcal by remember { mutableIntStateOf(0) }
    var summaryTotalSec by remember { mutableIntStateOf(0) }; var summaryWorkSec by remember { mutableIntStateOf(0) }; var summaryPauseSec by remember { mutableIntStateOf(0) }
    var recipientEmail by remember { mutableStateOf(getSavedEmail(context)) }
    var showStopConfirm by remember { mutableStateOf(false) }
    val sessionRecordsBeaten = remember { mutableStateListOf<String>() }
    var summaryRecordsBeaten by remember { mutableStateOf<List<String>>(emptyList()) }

    fun persistCurrentState() = saveActiveSession(context, PersistedSession(sessionName, sessionDateStr, startTime, startMillis, endTime, endMillis, null, pauseStartMillis, pauseRunning, accumulatedPauseSec, null, accumulatedActiveWorkSec, activeSegmentStartMillis, sessionTimerRunning, workoutMode.name, programStepIndex, targetSetsForStep, setsDoneOnStep, selectedMuscle, selectedExercise, sets.toList()))
    fun applyExerciseDefaults(exercise: String, fallbackReps: Int? = null) {
        if (isGainageExercise(exercise)) { weightText = "0"; repsText = (fallbackReps ?: 30).toString(); return }
        val refW = getMostUsedWeightForExercise(exerciseWeightUsage, exercise) ?: exerciseRecords[exercise]?.maxWeightKg?.takeIf { it > 0.0 }
        if (refW != null) weightText = formatWeightNumber(refW)
        if (fallbackReps != null && fallbackReps > 0) repsText = fallbackReps.toString()
    }
    fun loadStepAt(index: Int, mode: WorkoutMode) {
        val steps = when (mode) { WorkoutMode.UPPER -> upperBodyProgram; WorkoutMode.LOWER -> lowerBodyProgram; WorkoutMode.FREE -> return }
        val safeIdx = ((index % steps.size) + steps.size) % steps.size; programStepIndex = safeIdx; val step = steps[safeIdx]
        targetSetsForStep = step.defaultSets; setsDoneOnStep = 0; selectedMuscle = step.muscle
        val firstEx = exercisesByMuscle[step.muscle].orEmpty().firstOrNull().orEmpty(); selectedExercise = firstEx
        applyExerciseDefaults(firstEx, fallbackReps = if (isGainageExercise(firstEx)) 30 else step.defaultReps); persistCurrentState()
    }
    fun activateProgramMode(mode: WorkoutMode) { workoutMode = mode; if (!sessionNameCustomizedByUser && startTime == null) sessionName = buildAutoSessionName(mode, liveLocationLabel); if (mode != WorkoutMode.FREE) loadStepAt(0, mode) else persistCurrentState() }
    fun advanceProgramStep() { if (workoutMode != WorkoutMode.FREE) loadStepAt(programStepIndex + 1, workoutMode) }

    LaunchedEffect(requestedScreen) { if (!requestedScreen.isNullOrBlank()) { currentScreen = requestedScreen; onConsumeRequestedScreen() } }
    LaunchedEffect(Unit) {
        registerCurrentFcmToken(context); val status = checkAtFitnessParkDiderot(context); gymStatus = status
        liveLocationLabel = resolveLiveLocationLabel(context, status)
        if (!sessionNameCustomizedByUser && startTime == null) sessionName = buildAutoSessionName(workoutMode, liveLocationLabel)
        val updRes = checkAppUpdateDiagnostic(context); if (updRes is UpdateCheckResult.UpdateFound) availableUpdate = updRes.info
    }
    LaunchedEffect(profile.firstName, profile.avatarPath, myChatSenderId) {
        val avatarB64 = encodeAvatarBase64FromPath(profile.avatarPath)
        val cleanName = profile.firstName.ifBlank { "Athlète" }
        registerUserPresence(context, cleanName, avatarB64)
        chatDirectoryRepository.publishMember(
            senderId = myChatSenderId,
            displayName = cleanName,
            avatarBase64 = avatarB64
        )
        while (true) {
            delay(60_000L)
            registerUserPresence(context, cleanName, avatarB64)
            chatDirectoryRepository.publishMember(
                senderId = myChatSenderId,
                displayName = cleanName,
                avatarBase64 = avatarB64
            )
        }
    }
    DisposableEffect(lifecycleOwner, profile.firstName, myChatSenderId) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    scope.launch {
                        val avatarB64 = encodeAvatarBase64FromPath(profile.avatarPath)
                        val cleanName = profile.firstName.ifBlank { "Athlète" }
                        registerUserPresence(context, cleanName, avatarB64)
                        chatDirectoryRepository.publishMember(
                            senderId = myChatSenderId,
                            displayName = cleanName,
                            avatarBase64 = avatarB64
                        )
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    clearUserPresence(context, profile.firstName.ifBlank { "Athlète" })
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs); onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(sessionTimerRunning, activeSegmentStartMillis, accumulatedActiveWorkSec) { while (sessionTimerRunning && activeSegmentStartMillis != null) { liveSessionSec = accumulatedActiveWorkSec + ((System.currentTimeMillis() - activeSegmentStartMillis!!) / 1000L).toInt().coerceAtLeast(0); delay(250L) } }
    LaunchedEffect(pauseRunning, pauseStartMillis) { while (pauseRunning && pauseStartMillis != null) { elapsedPauseSec = ((System.currentTimeMillis() - pauseStartMillis!!) / 1000L).toInt().coerceAtLeast(0); delay(500L) } }

    val totalVolume = sets.sumOf { it.reps * it.weightKg }
    val estimatedCalories = estimateCaloriesWithModel(sets, ((System.currentTimeMillis() - (startMillis ?: System.currentTimeMillis())) / 1000L).toInt().coerceAtLeast(0), liveSessionSec, profile)

    fun stopSessionAndOpenSummary() {
        val now = System.currentTimeMillis()
        if (sessionTimerRunning && activeSegmentStartMillis != null) accumulatedActiveWorkSec += ((now - activeSegmentStartMillis!!) / 1000L).toInt().coerceAtLeast(0)
        sessionTimerRunning = false; activeSegmentStartMillis = null; pauseRunning = false
        val finalName = finalizeSessionName(sessionName); val finalEnd = currentTimeString()
        val totalSec = if (startMillis != null) ((now - startMillis!!) / 1000L).toInt().coerceAtLeast(0) else liveSessionSec
        summarySessionName = finalName; summaryStartTime = startTime ?: currentTimeString(); summaryEndTime = finalEnd
        summarySets.clear(); summarySets.addAll(sets); summaryVolume = totalVolume; summaryKcal = estimatedCalories
        summaryTotalSec = totalSec; summaryWorkSec = liveSessionSec; summaryPauseSec = accumulatedPauseSec + elapsedPauseSec
        summaryRecordsBeaten = sessionRecordsBeaten.toList(); sessionRecordsBeaten.clear()
        if (sets.isNotEmpty()) {
            SessionLog.add(context, FinishedSession(LocalDate.now().toString(), finalName, summaryStartTime!!, finalEnd, sets.size, sets.sumOf { it.reps }, totalVolume, estimatedCalories, totalSec))
            val fitBytes = runCatching { buildWorkoutFit(context, sets.toList(), profile) }.getOrNull()
            val fitFileName = "muscu_${currentFileStamp()}.fit"
            if (fitBytes != null) scope.launch(Dispatchers.IO) { saveFitBytesToDocuments(context, fitBytes, fitFileName, GARMIN_SUBFOLDER) }
            val recipientId = activePrivateRecipientId.ifBlank { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "").orEmpty().trim() }
            if (recipientId.isNotBlank()) {
                val summaryText = "Bilan $finalName\n${sets.size} séries • ${sets.sumOf { it.reps }} rép. • ${totalVolume.roundToInt()} kg • $estimatedCalories kcal\nTotal ${formatDurationHms(totalSec)} (travail ${formatDurationHms(liveSessionSec)}, repos ${formatDurationHms(summaryPauseSec)})"
                // Limite relevée : à 700 000 caractères base64, le
                // fichier FIT des grosses séances n'était plus
                // joint au message du tchat privé.
                val fitBase64 = fitBytes?.let { b ->
                    Base64.encodeToString(b, Base64.NO_WRAP)
                        .takeIf { it.length <= 2_500_000 }
                }
                scope.launch { runCatching { privateChatRepository.sendPrivateMessage(myChatSenderId, recipientId, ChatMessage(java.util.UUID.randomUUID().toString(), myChatSenderId, profile.firstName.ifBlank { "Athlète" }, summaryText, now, encodeAvatarBase64FromPath(profile.avatarPath), if (fitBase64 != null) fitFileName else null, fitBase64)) } }
            }
        }
        scope.launch {
            liveRepository.publishSessionUpdate(
                senderId = myChatSenderId,
                active = false,
                workoutTitle = finalName,
                feedbackNote = "${sets.size} séries • ${totalVolume.roundToInt()} kg • $estimatedCalories kcal"
            )
        }
        clearActiveSession(context); WorkoutForegroundService.stop(context); TodaySessionsWidgetUpdater.refresh(context); currentScreen = "summary"
    }

    val drawerTextStyle = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 19.sp, color = InkBlack)

    MaterialTheme(colorScheme = lightColorScheme(primary = GoldPill, background = palette.bgTop, surface = palette.cardSurface)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(drawerContainerColor = CreamSurface, drawerContentColor = InkBlack) {
                        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Muscu Tracker", style = drawerTextStyle.copy(fontSize = 26.sp)); HorizontalDivider()
                            Text("Mode de séance", style = drawerTextStyle.copy(fontSize = 17.sp))
                            WorkoutMode.entries.forEach { mode -> NavigationDrawerItem(label = { Text(mode.label, style = drawerTextStyle) }, selected = workoutMode == mode, onClick = { playChoiceClick(view); activateProgramMode(mode); scope.launch { drawerState.close() } }) }
                            HorizontalDivider()
                            listOf("workout" to "Séance", "records" to "Références & Records", "abs_program" to "Programme abdos maison", "profile" to "Profil", "summary" to "Compte rendu", "story_share" to "Story & Partage", "chat" to "Tchat général", "private_chat" to "Tchat privé", "health_test" to "Santé Garmin", "aliments" to "Aliments", "guide" to "Mode d'emploi").forEach { (route, title) ->
                                NavigationDrawerItem(label = { Text(title, style = drawerTextStyle) }, selected = currentScreen == route, onClick = { playChoiceClick(view); currentScreen = route; scope.launch { drawerState.close() } })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Thème bleu", style = drawerTextStyle)
                                Switch(checked = blueTheme, onCheckedChange = { playChoiceClick(view); blueTheme = it; saveBlueTheme(context, it); TodaySessionsWidgetUpdater.refresh(context) })
                            }
                            availableUpdate?.let { upd -> VaselineButton("MAJ v${upd.versionName}", { downloadAndInstallApkUpdate(context, upd) }, modifier = Modifier.fillMaxWidth()) }
                        }
                    }
                }
            ) {
                when (currentScreen) {
                    "records" -> RecordsScreen(palette, exerciseRecords, exerciseWeightUsage, { _, ex, refW, maxW, r -> exerciseRecords = setManualExerciseRecord(context, exerciseRecords, ex, maxW, r); if (refW > 0.0) exerciseWeightUsage = setReferenceWeightForExercise(context, exerciseWeightUsage, ex, refW) }, { m, ex -> selectedMuscle = m; selectedExercise = ex; applyExerciseDefaults(ex); currentScreen = "workout" }, { currentScreen = "workout" })
                    "abs_program" -> HomeAbsProgramScreen(palette, { ex, t, w, rest, work, ts -> if (startTime == null) { startTime = currentTimeString(); startMillis = ts }; accumulatedActiveWorkSec += work; accumulatedPauseSec += rest; liveSessionSec = accumulatedActiveWorkSec; sets.add(SetEntry("Abdominaux", ex, t, w, rest, currentShortTimeString(), ts)) }, { currentScreen = "workout" })
                    "profile" -> {
                        val savedRecId = activePrivateRecipientId.ifBlank { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "").orEmpty() }
                        ProfileScreen(profile, profileGymName, diplomaLocation, savedRecId, myChatSenderId, palette, chatDirectoryRepository, { p, g, loc, recId ->
                            saveUserProfile(context, p); saveUserGymName(context, g); saveDiplomaLocation(context, loc)
                            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_PRIVATE_CHAT_RECIPIENT_ID, recId.trim()).apply()
                            activePrivateRecipientId = recId.trim(); profile = p; profileGymName = g; diplomaLocation = loc; profileConfigured = true
                            scope.launch {
                                val avatarB64 = encodeAvatarBase64FromPath(p.avatarPath)
                                val cleanName = p.firstName.ifBlank { "Athlète" }
                                registerUserPresence(context, cleanName, avatarB64)
                                chatDirectoryRepository.publishMember(
                                    senderId = myChatSenderId,
                                    displayName = cleanName,
                                    avatarBase64 = avatarB64
                                )
                            }
                            currentScreen = "workout"
                        }, { currentScreen = "workout" })
                    }
                    "summary" -> SummaryScreen(profile, profileConfigured, palette, { currentScreen = "profile" }, summarySessionName, { summarySessionName = it }, sessionDateStr, summaryStartTime, summaryEndTime, summarySets, summaryVolume, summaryKcal, summaryTotalSec, summaryWorkSec, summaryPauseSec, summaryRecordsBeaten, recipientEmail, { recipientEmail = it; saveEmail(context, it) }, {
                        if (summarySets.isEmpty()) { Toast.makeText(context, "Aucune série à exporter", Toast.LENGTH_SHORT).show(); return@SummaryScreen }
                        val bytes = runCatching { buildWorkoutFit(context, summarySets.toList(), profile) }.getOrNull()
                        if (bytes != null) saveFitToDownloadsAndSendEmail(context, bytes, "muscu_${currentFileStamp()}.fit", recipientEmail, "$summarySessionName • ${summaryVolume.roundToInt()} kg") else Toast.makeText(context, "Erreur génération .FIT", Toast.LENGTH_LONG).show()
                    }, {
                        if (summarySets.isEmpty()) { Toast.makeText(context, "Aucune série à exporter", Toast.LENGTH_SHORT).show(); return@SummaryScreen }
                        val bytes = runCatching { buildWorkoutFit(context, summarySets.toList(), profile) }.getOrNull()
                        if (bytes != null) saveFitToAppFolderAndOpenGarminImport(context, bytes, "muscu_${currentFileStamp()}.fit") else Toast.makeText(context, "Erreur génération .FIT", Toast.LENGTH_LONG).show()
                    }, { currentScreen = "story_share" }, { currentScreen = "workout" })
                    "story_share" -> StoryShareScreen(profile, palette, blueTheme, diplomaLocation, { diplomaLocation = it; saveDiplomaLocation(context, it) }, summarySessionName, sessionDateStr, summaryStartTime, summaryEndTime, summarySets, summaryVolume, summaryKcal, summaryTotalSec, summaryWorkSec, summaryPauseSec, { fmt -> shareWorkoutImage(context, createWorkoutShareBitmap(context, fmt, summarySessionName, sessionDateStr, summaryStartTime, summaryEndTime, summarySets, summaryVolume, summaryKcal, summaryTotalSec, summaryWorkSec, summaryPauseSec, profile.avatarPath, profile.firstName, profile.isMale, blueTheme, diplomaLocation), "muscu_${fmt.name.lowercase()}_${currentFileStamp()}.png") }, { currentScreen = "summary" }, { currentScreen = "workout" })
                    "live_athlete" -> {
                        val targetId = selectedLiveAthleteId.orEmpty()
                        if (targetId.isNotBlank()) {
                            LiveAthleteRoute(
                                targetSenderId = targetId,
                                mySenderId = myChatSenderId,
                                accentColor = GoldPill,
                                onOpenPrivateChat = { senderId ->
                                    activePrivateRecipientId = senderId
                                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                        .edit().putString(KEY_PRIVATE_CHAT_RECIPIENT_ID, senderId).apply()
                                    currentScreen = "private_chat"
                                },
                                onBack = { currentScreen = "workout" }
                            )
                        } else {
                            currentScreen = "workout"
                        }
                    }
                    "chat" -> GeneralChatScreen(profile.firstName, palette.cardSurface, CreamSurface, GoldPill, InkBlack, WhiteText, { currentScreen = "workout" }, chatRepository, profile.avatarPath)
                    "private_chat" -> {
                        val targetId = activePrivateRecipientId.ifBlank { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_PRIVATE_CHAT_RECIPIENT_ID, "").orEmpty() }
                        val members by remember(chatDirectoryRepository, myChatSenderId) { chatDirectoryRepository.observeMembers(excludeSenderId = myChatSenderId) }.collectAsState(initial = emptyList())
                        val recName = members.firstOrNull { it.senderId == targetId }?.displayName?.ifBlank { null } ?: activePrivateRecipientName.takeIf { it.isNotBlank() } ?: targetId.take(8).ifBlank { "Destinataire" }
                        PrivateChatScreen(targetId, recName, profile.firstName, palette.cardSurface, CreamSurface, GoldPill, InkBlack, WhiteText, { currentScreen = "workout" }, { currentScreen = "profile" }, privateChatRepository, profile.avatarPath)
                    }
                    "health_test" -> HealthConnectTestScreen { currentScreen = "workout" }
                    "aliments" -> AlimentsScreen { currentScreen = "workout" }
                    "guide" -> GuideScreen(palette) { currentScreen = "workout" }
                    else -> {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                val avatarBmp = remember(profile.avatarPath) {
                                    profile.avatarPath?.takeIf { it.isNotBlank() }?.let { p ->
                                        runCatching { BitmapFactory.decodeFile(p)?.asImageBitmap() }.getOrNull()
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = CreamSurface,
                                    border = BorderStroke(2.dp, InkBlack),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable { playChoiceClick(view); currentScreen = "profile" }
                                ) {
                                    if (avatarBmp != null) {
                                        Image(
                                            bitmap = avatarBmp,
                                            contentDescription = "Profil",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = profile.firstName.take(2).ifBlank { "PR" }.uppercase(Locale.FRANCE),
                                                style = TextStyle(
                                                    fontFamily = VaselineFontFamily,
                                                    fontWeight = FontWeight.Black,
                                                    fontSize = 16.sp,
                                                    color = InkBlack
                                                )
                                            )
                                        }
                                    }
                                }

                                Text("Muscu Tracker", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
                                Surface(shape = RoundedCornerShape(12.dp), color = CreamSurface, border = BorderStroke(1.5.dp, InkBlack)) {
                                    Column(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), horizontalAlignment = Alignment.End) {
                                        Text("${totalVolume.roundToInt()} kg", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 15.sp, color = InkBlack))
                                        Text("$estimatedCalories kcal", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = InkBlack))
                                    }
                                }
                            }
                            OnlineAvatarsBar(
                                directoryRepository = chatDirectoryRepository,
                                mySenderId = myChatSenderId,
                                activeRecipientId = activePrivateRecipientId,
                                palette = palette,
                                onSelectMember = { senderId, displayName ->
                                    selectedLiveAthleteId = senderId
                                    activePrivateRecipientId = senderId
                                    activePrivateRecipientName = displayName
                                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                        .edit().putString(KEY_PRIVATE_CHAT_RECIPIENT_ID, senderId).apply()
                                    currentScreen = "live_athlete"
                                },
                                onOpenGeneralChat = { currentScreen = "chat" }
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = RoundedCornerShape(16.dp), color = CreamSurface, modifier = Modifier.weight(1f)) {
                                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                        Text("Nom de la séance • ${workoutMode.label}", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkBlack))
                                        BasicTextField(value = sessionName, onValueChange = { sessionName = it; sessionNameCustomizedByUser = true }, singleLine = true, textStyle = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = InkBlack), cursorBrush = SolidColor(InkBlack), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                                    }
                                }
                                Surface(shape = CircleShape, color = ActionRed, border = BorderStroke(3.dp, InkBlack), modifier = Modifier.size(78.dp).clickable { playChoiceClick(view); showStopConfirm = true }) {
                                    Box(contentAlignment = Alignment.Center) { Text("Stop", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 22.sp, color = WhiteText)) }
                                }
                            }
                            if (showStopConfirm) {
                                Dialog(onDismissRequest = { showStopConfirm = false }) {
                                    Surface(shape = RoundedCornerShape(24.dp), color = CreamSurface, border = BorderStroke(3.dp, InkBlack), modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Terminer la séance ?", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = InkBlack, textAlign = TextAlign.Center))
                                            Text("${sets.size} série(s) enregistrée(s) • ${totalVolume.roundToInt()} kg", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkBlack, textAlign = TextAlign.Center))
                                            VaselineButton("Continuer la séance", { playChoiceClick(view); showStopConfirm = false }, Modifier.fillMaxWidth().height(58.dp), ActionGreen, WhiteText, 20)
                                            VaselineButton("Terminer", { playChoiceClick(view); showStopConfirm = false; stopSessionAndOpenSummary() }, Modifier.fillMaxWidth().height(58.dp), ActionRed, WhiteText, 20)
                                        }
                                    }
                                }
                            }
                            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = palette.cardSurface) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Série en cours", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
                                        Text(formatDurationHms(liveSessionSec), style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = if (sessionTimerRunning) GoldPill else WhiteText))
                                    }
                                    if (workoutMode != WorkoutMode.FREE) {
                                        val steps = if (workoutMode == WorkoutMode.UPPER) upperBodyProgram else lowerBodyProgram
                                        val currentStep = steps[programStepIndex % steps.size]; val remainingSets = (targetSetsForStep - setsDoneOnStep).coerceAtLeast(0)
                                        Surface(shape = RoundedCornerShape(12.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${workoutMode.label} (${programStepIndex + 1}/${steps.size}) • ${formatMetricLabel(selectedExercise, currentStep.defaultReps)}", style = drawerTextStyle.copy(fontSize = 15.sp), modifier = Modifier.weight(1f))
                                                    Surface(shape = RoundedCornerShape(999.dp), color = GoldPill, border = BorderStroke(1.5.dp, InkBlack), modifier = Modifier.clickable { playChoiceClick(view); advanceProgramStep() }) {
                                                        Text("Suivant →", style = drawerTextStyle.copy(fontSize = 14.sp), modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                                    }
                                                }
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Text("Série ${(setsDoneOnStep + 1).coerceAtMost(targetSetsForStep)}/$targetSetsForStep • $remainingSets restante(s)", style = drawerTextStyle.copy(fontSize = 14.sp, color = if (blueTheme) BlueInner else CrimsonInner))
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Surface(shape = RoundedCornerShape(8.dp), color = palette.innerSurface, modifier = Modifier.size(30.dp).clickable { if (targetSetsForStep > 1) targetSetsForStep-- }) { Box(contentAlignment = Alignment.Center) { Text("-", style = drawerTextStyle.copy(color = WhiteText)) } }
                                                        Text("$targetSetsForStep sé.", style = drawerTextStyle.copy(fontSize = 15.sp))
                                                        Surface(shape = RoundedCornerShape(8.dp), color = palette.innerSurface, modifier = Modifier.size(30.dp).clickable { if (targetSetsForStep < 10) targetSetsForStep++ }) { Box(contentAlignment = Alignment.Center) { Text("+", style = drawerTextStyle.copy(color = WhiteText)) } }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Surface(shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.5.dp, InkBlack), modifier = Modifier.fillMaxWidth().height(64.dp).clickable { playChoiceClick(view); muscleMenuOpen = true }) {
                                        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { Text("Muscle : $selectedMuscle", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = InkBlack), maxLines = 1, softWrap = false) }
                                    }
                                    if (muscleMenuOpen) FullscreenPickerDialog("Choisir un muscle", muscles, selectedMuscle, palette, { m: String -> selectedMuscle = m; val f = exercisesByMuscle[m].orEmpty().firstOrNull().orEmpty(); selectedExercise = f; applyExerciseDefaults(f); persistCurrentState() }, { muscleMenuOpen = false }, { m: String -> "${exercisesByMuscle[m].orEmpty().size} exercices" })
                                    Surface(shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.5.dp, InkBlack), modifier = Modifier.fillMaxWidth().height(64.dp).clickable { playChoiceClick(view); exerciseMenuOpen = true }) {
                                        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { Text("Exercice : $selectedExercise", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = InkBlack), maxLines = 1, softWrap = false) }
                                    }
                                    val exerciseSubtitle: (String) -> String = { ex ->
                                        val rec = exerciseRecords[ex]
                                        val refW = getMostUsedWeightForExercise(exerciseWeightUsage, ex) ?: rec?.maxWeightKg
                                        if (refW != null && refW > 0.0) "Réf. ${formatWeightNumber(refW)} kg" else ""
                                    }
                                    if (exerciseMenuOpen) FullscreenPickerDialog("Exercice • $selectedMuscle", muscleExercises, selectedExercise, palette, { ex: String -> selectedExercise = ex; applyExerciseDefaults(ex); persistCurrentState() }, { exerciseMenuOpen = false }, exerciseSubtitle)
                                    val currentWeightDouble = weightText.replace(",", ".").toDoubleOrNull() ?: 0.0
                                    val dynamicWeightOptions = remember(currentWeightDouble) { weightOptions.toMutableSet().apply { if (currentWeightDouble >= 0.0) add(formatWeightNumber(currentWeightDouble)) }.toList().sortedBy { it.toDoubleOrNull() ?: 0.0 } }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        WheelPickerBox(if (isGainageExercise(selectedExercise)) "Timing (s)" else "Répétitions", repsText, if (isGainageExercise(selectedExercise)) plankDurationOptions else repOptions, { repsText = it }, palette.innerSurface, Modifier.weight(1f))
                                        WheelPickerBox("Poids (kg)", weightText, dynamicWeightOptions, { weightText = it }, palette.innerSurface, Modifier.weight(1.35f)) {
                                            Surface(shape = RoundedCornerShape(14.dp), color = GoldPill, border = BorderStroke(2.5.dp, InkBlack), modifier = Modifier.size(width = 78.dp, height = 140.dp).clickable { playChoiceClick(view); weightText = formatWeightNumber((currentWeightDouble + 2.5).coerceAtMost(300.0)); persistCurrentState() }) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) { Text("+\n2,5 kg", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 23.sp, lineHeight = 25.sp, color = InkBlack, textAlign = TextAlign.Center)) }
                                            }
                                        }
                                    }
                                    Surface(shape = RoundedCornerShape(999.dp), color = if (!sessionTimerRunning) ActionGreen else ActionRed, border = BorderStroke(3.dp, InkBlack), modifier = Modifier.fillMaxWidth().height(68.dp).clickable {
                                        val now = System.currentTimeMillis()
                                        if (!sessionTimerRunning) {
                                            if (startTime == null) { startTime = currentTimeString(); startMillis = now }
                                            if (pauseRunning && pauseStartMillis != null) accumulatedPauseSec += ((now - pauseStartMillis!!) / 1000L).toInt().coerceAtLeast(1)
                                            pauseRunning = false; pauseStartMillis = null; elapsedPauseSec = 0; activeSegmentStartMillis = now; sessionTimerRunning = true
                                            playGongSound(GongCue.START_SET); WorkoutForegroundService.startOrUpdate(context, sets.size, totalVolume)
                                            scope.launch {
                                                liveRepository.publishSessionUpdate(
                                                    senderId = myChatSenderId,
                                                    active = true,
                                                    workoutTitle = sessionName,
                                                    currentExercise = selectedExercise
                                                )
                                            }
                                        } else {
                                            if (activeSegmentStartMillis != null) accumulatedActiveWorkSec += ((now - activeSegmentStartMillis!!) / 1000L).toInt().coerceAtLeast(0)
                                            sessionTimerRunning = false; activeSegmentStartMillis = null
                                            val reps = repsText.toIntOrNull() ?: 1; val w = weightText.replace(",", ".").toDoubleOrNull() ?: 0.0
                                            sets.add(SetEntry(selectedMuscle, selectedExercise, reps, w, null, currentShortTimeString(), now))
                                            val previousRecord = exerciseRecords[selectedExercise]
                                            if (w > 0.0 && previousRecord != null && previousRecord.maxWeightKg > 0.0 &&
                                                (w > previousRecord.maxWeightKg || (w == previousRecord.maxWeightKg && reps > previousRecord.repsAtMax))
                                            ) {
                                                sessionRecordsBeaten.add("$selectedExercise : ${formatWeightNumber(w)} kg × $reps (ancien max ${formatWeightNumber(previousRecord.maxWeightKg)} kg × ${previousRecord.repsAtMax})")
                                            }
                                            exerciseRecords = updateExerciseRecord(context, exerciseRecords, selectedExercise, reps, w, now)
                                            exerciseWeightUsage = updateExerciseWeightUsage(context, exerciseWeightUsage, selectedExercise, w)
                                            scope.launch {
                                                liveRepository.publishRecord(
                                                    senderId = myChatSenderId,
                                                    recordId = selectedExercise.lowercase(Locale.FRANCE).replace(Regex("[^a-z0-9]+"), "_"),
                                                    label = selectedExercise,
                                                    value = formatWeightNumber(w),
                                                    unit = if (isGainageExercise(selectedExercise)) "s" else "kg"
                                                )
                                            }
                                            if (workoutMode != WorkoutMode.FREE) { setsDoneOnStep += 1; if (setsDoneOnStep >= targetSetsForStep) advanceProgramStep() }
                                            pauseStartMillis = now; elapsedPauseSec = 0; pauseRunning = true; playGongSound(GongCue.END_SET)
                                            persistCurrentState(); WorkoutForegroundService.startOrUpdate(context, sets.size, sets.sumOf { it.reps * it.weightKg }); TodaySessionsWidgetUpdater.refresh(context)
                                        }
                                    }) {
                                        Box(contentAlignment = Alignment.Center) { Text(if (!sessionTimerRunning) "Démarrer la série" else "Terminer la série", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = WhiteText)) }
                                    }
                                    Surface(shape = RoundedCornerShape(16.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(if (pauseRunning) "Repos en cours" else "Temps de repos", style = drawerTextStyle)
                                            Text(formatSeconds(elapsedPauseSec), style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = if (pauseRunning) ActionRed else InkBlack))
                                        }
                                    }
                                }
                            }
                            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = palette.cardSurface) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Séries enregistrées (${sets.size})", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 22.sp, color = WhiteText))
                                    sets.forEachIndexed { idx, s -> Surface(shape = RoundedCornerShape(12.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) { Text("#${idx + 1} ${s.exercise} : ${formatMetricLabel(s.exercise, s.reps)} × ${s.weightKg} kg (${s.timeStr})", style = drawerTextStyle.copy(fontSize = 16.sp), modifier = Modifier.padding(12.dp)) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordsScreen(palette: AppPalette, records: Map<String, ExerciseMaxRecord>, weightUsage: Map<String, Map<String, Int>>, onSave: (String, String, Double, Double, Int) -> Unit, onSelect: (String, String) -> Unit, onBack: () -> Unit) {
    val view = LocalView.current; var filter by remember { mutableStateOf("Utilisés") }
    val entries = remember(filter, records) { when (filter) { "Utilisés" -> records.filterValues { it.usedCount > 0 || it.maxWeightKg > 0.0 }.keys.map { (muscleByExercise[it] ?: "Exercice") to it }; "Tous" -> exercisesByMuscle.flatMap { (m, l) -> l.map { m to it } }; else -> exercisesByMuscle[filter].orEmpty().map { filter to it } } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Références & Records", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf("Utilisés", "Tous") + muscles).forEach { f -> Surface(shape = RoundedCornerShape(999.dp), color = if (filter == f) GoldPill else CreamSurface, border = BorderStroke(1.5.dp, InkBlack), modifier = Modifier.clickable { playChoiceClick(view); filter = f }) { Text(f, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 16.sp, color = InkBlack), modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) } }
        }
        entries.forEach { (m, ex) ->
            val rec = records[ex]; val refW = getMostUsedWeightForExercise(weightUsage, ex) ?: rec?.maxWeightKg ?: 0.0
            Surface(shape = RoundedCornerShape(16.dp), color = palette.cardSurface, modifier = Modifier.fillMaxWidth().clickable { playChoiceClick(view); onSelect(m, ex) }) {
                Column(Modifier.padding(12.dp)) {
                    Text("$ex ($m)", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 18.sp, color = WhiteText))
                    Text("Réf: ${formatWeightNumber(refW)} kg • Max: ${formatWeightNumber(rec?.maxWeightKg ?: 0.0)} kg • ${formatRecordDate(rec?.lastUpdatedMillis ?: 0L)}", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CreamSurface))
                }
            }
        }
        VaselineButton("Retour", { playChoiceClick(view); onBack() }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun HomeAbsProgramScreen(palette: AppPalette, onLog: (String, Int, Double, Int, Int, Long) -> Unit, onBack: () -> Unit) {
    val view = LocalView.current; val totalRounds = 3; var roundIndex by remember { mutableIntStateOf(1) }; var idx by remember { mutableIntStateOf(0) }
    val ex = homeAbsProgram[idx % homeAbsProgram.size]
    var target by remember(idx) { mutableIntStateOf(ex.defaultTarget) }; var weightKg by remember(idx) { mutableDoubleStateOf(ex.defaultWeightKg) }; var restSec by remember(idx) { mutableIntStateOf(ex.restAfterSec) }
    var phase by remember { mutableStateOf("IDLE") }; var workElapsedSec by remember { mutableIntStateOf(0) }; var restRemainingSec by remember { mutableIntStateOf(0) }
    var totalWorkSec by remember { mutableIntStateOf(0) }; var totalRestSec by remember { mutableIntStateOf(0) }; var completedSets by remember { mutableIntStateOf(0) }
    var circuitStartMillis by remember { mutableStateOf<Long?>(null) }; var circuitEndMillis by remember { mutableStateOf<Long?>(null) }; var nowTickMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    fun startWork() { if (circuitStartMillis == null) circuitStartMillis = System.currentTimeMillis(); circuitEndMillis = null; workElapsedSec = 0; phase = "WORK"; playGongSound(GongCue.START_SET) }
    fun validateSet(isBonus: Boolean = false) {
        val now = System.currentTimeMillis(); val loggedTarget = if (ex.isTimedSeconds && !isBonus) workElapsedSec.coerceAtLeast(1) else target; val loggedWork = if (ex.isTimedSeconds && !isBonus) workElapsedSec.coerceAtLeast(1) else workElapsedSec.coerceAtLeast(0)
        playGongSound(GongCue.END_SET); onLog(ex.name, loggedTarget, weightKg, restSec, loggedWork, now); completedSets += 1; if (isBonus) return
        val isLast = roundIndex >= totalRounds && (idx + 1) >= homeAbsProgram.size
        if (isLast) { phase = "DONE"; circuitEndMillis = now } else if (restSec > 0) { restRemainingSec = restSec; phase = "REST" } else { if (idx + 1 < homeAbsProgram.size) idx += 1 else { roundIndex += 1; idx = 0 }; startWork() }
    }
    LaunchedEffect(phase, circuitStartMillis) { while (phase == "WORK" || phase == "REST") { nowTickMillis = System.currentTimeMillis(); delay(500L) }; nowTickMillis = System.currentTimeMillis() }
    LaunchedEffect(phase, ex.isTimedSeconds, target) { if (phase != "WORK") return@LaunchedEffect; while (phase == "WORK") { delay(1000L); workElapsedSec += 1; totalWorkSec += 1; if (ex.isTimedSeconds) { val rem = target - workElapsedSec; if (rem in 1..5) playGongSound(GongCue.COUNTDOWN_BEEP); if (workElapsedSec >= target) { playGongSound(GongCue.PLANK_DONE); validateSet(false) } } } }
    LaunchedEffect(phase) { if (phase != "REST") return@LaunchedEffect; while (phase == "REST" && restRemainingSec > 0) { delay(1000L); restRemainingSec -= 1; totalRestSec += 1; if (restRemainingSec in 1..5) playGongSound(GongCue.COUNTDOWN_BEEP) }; if (phase == "REST") { if (idx + 1 < homeAbsProgram.size) idx += 1 else { roundIndex += 1; idx = 0 }; startWork() } }
    val totalElapsedSec = remember(circuitStartMillis, circuitEndMillis, phase, nowTickMillis) { val s = circuitStartMillis ?: return@remember 0; val e = circuitEndMillis ?: nowTickMillis; ((e - s) / 1000L).toInt().coerceAtLeast(0) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Programme abdos maison", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { itemsIndexed(homeAbsProgram) { i, item -> Surface(shape = RoundedCornerShape(999.dp), color = if (i == idx) GoldPill else CreamSurface, border = BorderStroke(1.5.dp, InkBlack), modifier = Modifier.clickable { playChoiceClick(view); phase = "IDLE"; idx = i }) { Text("${i + 1}. ${item.name}", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 16.sp, color = InkBlack), maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) } } }
        Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(ex.name, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 22.sp, color = WhiteText))
                Text("Tour $roundIndex/$totalRounds • Exo ${idx + 1}/${homeAbsProgram.size} • $completedSets série(s)", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = GoldPill))
                Text(ex.tip, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = CreamSurface))
                Surface(shape = RoundedCornerShape(14.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(when (phase) { "WORK" -> if (ex.isTimedSeconds) "Travail (${target}s)" else "Travail en cours"; "REST" -> "Repos auto (${restSec}s)"; "DONE" -> "Circuit terminé"; else -> "Prêt" }, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 16.sp, color = InkBlack))
                        Text(if (phase == "REST") formatSeconds(restRemainingSec) else formatSeconds(workElapsedSec), style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 34.sp, color = if (phase == "REST") ActionRed else InkBlack))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) { listOf(-5, -1, 1, 5, 10).forEach { d -> Surface(shape = RoundedCornerShape(10.dp), color = if (d >= 5) GoldPill else CreamSurface, border = BorderStroke(1.5.dp, InkBlack), modifier = Modifier.weight(1f).height(42.dp).clickable { playChoiceClick(view); target = (target + d).coerceIn(if (ex.isTimedSeconds) 10 else 1, 300) }) { Box(contentAlignment = Alignment.Center) { Text(if (d > 0) "+$d" else "$d", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 16.sp, color = InkBlack)) } } } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) { listOf(-10, -5, 5, 10, 15).forEach { d -> Surface(shape = RoundedCornerShape(10.dp), color = if (d > 0) GoldPill else CreamSurface, border = BorderStroke(1.5.dp, InkBlack), modifier = Modifier.weight(1f).height(40.dp).clickable { playChoiceClick(view); restSec = (restSec + d).coerceIn(0, 300); if (phase == "REST") restRemainingSec = restSec }) { Box(contentAlignment = Alignment.Center) { Text(if (d > 0) "+${d}s" else "${d}s", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 15.sp, color = InkBlack)) } } } }
                if (!ex.isTimedSeconds) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { VaselineButton("-2,5 kg", { playChoiceClick(view); weightKg = (weightKg - 2.5).coerceAtLeast(0.0) }, Modifier.weight(1f), fontSize = 16); Text("Charge : ${formatWeightNumber(weightKg)} kg", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 15.sp, color = WhiteText)); VaselineButton("+2,5 kg", { playChoiceClick(view); weightKg = (weightKg + 2.5).coerceAtMost(150.0) }, Modifier.weight(1f), fontSize = 16) }
                when (phase) {
                    "WORK" -> VaselineButton("Valider série → Repos (${restSec}s)", { validateSet(false) }, Modifier.fillMaxWidth().height(56.dp), ActionRed, WhiteText)
                    "REST" -> VaselineButton("Passer le repos & démarrer", { if (idx + 1 < homeAbsProgram.size) idx += 1 else { roundIndex += 1; idx = 0 }; startWork() }, Modifier.fillMaxWidth().height(56.dp), GoldPill, InkBlack)
                    "DONE" -> VaselineButton("Relancer un circuit", { completedSets = 0; totalWorkSec = 0; totalRestSec = 0; roundIndex = 1; idx = 0; circuitStartMillis = null; startWork() }, Modifier.fillMaxWidth().height(56.dp), ActionGreen, WhiteText)
                    else -> VaselineButton("Démarrer le programme abdos", { startWork() }, Modifier.fillMaxWidth().height(56.dp), ActionGreen, WhiteText)
                }
                VaselineButton("Ajouter série bonus ($target ${if (ex.isTimedSeconds) "s" else "rép."})", { validateSet(true) }, Modifier.fillMaxWidth())
            }
        }
        Surface(shape = RoundedCornerShape(18.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Total ${formatDurationHms(totalElapsedSec)}", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 15.sp, color = InkBlack))
                Text("Travail ${formatDurationHms(totalWorkSec)}", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 15.sp, color = InkBlack))
                Text("Repos ${formatDurationHms(totalRestSec)}", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 15.sp, color = InkBlack))
            }
        }
        VaselineButton("Terminer & retour à la séance", { playChoiceClick(view); onBack() }, Modifier.fillMaxWidth(), CreamSurface, InkBlack)
    }
}

@Composable
private fun ProfileScreen(currentProfile: UserProfile, currentGymName: String, currentDiplomaLocation: String, currentPrivateRecipientId: String, myChatSenderId: String, palette: AppPalette, directoryRepository: ChatDirectoryRepository, onSave: (UserProfile, String, String, String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current; val view = LocalView.current; val scope = rememberCoroutineScope(); val density = LocalDensity.current
    var firstName by remember { mutableStateOf(currentProfile.firstName) }; var gym by remember { mutableStateOf(currentGymName) }; var loc by remember { mutableStateOf(currentDiplomaLocation) }
    var weight by remember { mutableStateOf(formatWeightNumber(currentProfile.weightKg)) }; var height by remember { mutableStateOf(formatWeightNumber(currentProfile.heightCm)) }; var age by remember { mutableStateOf(currentProfile.ageYears.toString()) }; var isMale by remember { mutableStateOf(currentProfile.isMale) }
    var avatarPath by remember { mutableStateOf(currentProfile.avatarPath) }; var privateRecipientId by remember { mutableStateOf(currentPrivateRecipientId) }
    val directoryMembers by remember(directoryRepository, myChatSenderId) { directoryRepository.observeMembers(excludeSenderId = myChatSenderId) }.collectAsState(initial = emptyList())
    val uniqueMembers = remember(directoryMembers, myChatSenderId) { directoryMembers.filter { it.senderId != myChatSenderId }.distinctBy { it.senderId } }
    var suggestions by remember { mutableStateOf<List<GymSearchSuggestion>>(emptyList()) }; var cropSrc by remember { mutableStateOf<Bitmap?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { loadCorrectedBitmapFromUri(context, it)?.let { b -> cropSrc = b } } }
    val style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkBlack)

    cropSrc?.let { src ->
        var zoom by remember(src) { mutableFloatStateOf(1f) }; var rotationDeg by remember(src) { mutableFloatStateOf(0f) }; var pan by remember(src) { mutableStateOf(Offset.Zero) }; var outputSizePx by remember(src) { mutableIntStateOf(512) }; var boxPx by remember(src) { mutableFloatStateOf(280f) }
        val imageBitmap = remember(src) { src.asImageBitmap() }
        Dialog(onDismissRequest = { cropSrc = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(color = CreamSurface, shape = RoundedCornerShape(22.dp), border = BorderStroke(2.5.dp, InkBlack), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Cadrage & rotation (1:1)", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 22.sp, color = InkBlack))
                    BoxWithConstraints(modifier = Modifier.size(280.dp).clip(RoundedCornerShape(16.dp)).background(InkBlack).border(2.5.dp, GoldPill, RoundedCornerShape(16.dp))) {
                        val currentBoxPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f); LaunchedEffect(currentBoxPx) { boxPx = currentBoxPx }
                        Box(Modifier.fillMaxSize().pointerInput(src) { detectTransformGestures { _, p, z, _ -> zoom = (zoom * z).coerceIn(1f, 6f); pan += p } }, contentAlignment = Alignment.Center) {
                            Image(bitmap = imageBitmap, contentDescription = "Aperçu avatar", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = rotationDeg; scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y })
                            ComposeCanvas(Modifier.fillMaxSize()) {
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.75f),
                                    radius = size.minDimension * 0.46f,
                                    center = center,
                                    style = Stroke(
                                        width = 3.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                                    )
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        VaselineButton("↺ -90°", { playChoiceClick(view); rotationDeg = (rotationDeg - 90f) % 360f }, Modifier.weight(1f), CreamSurface, InkBlack, 16)
                        VaselineButton("↻ +90°", { playChoiceClick(view); rotationDeg = (rotationDeg + 90f) % 360f }, Modifier.weight(1f), CreamSurface, InkBlack, 16)
                        VaselineButton("Centrer", { playChoiceClick(view); zoom = 1f; pan = Offset.Zero; rotationDeg = 0f }, Modifier.weight(1f), palette.innerSurface, WhiteText, 15)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(512 to "512 px", 768 to "768 px").forEach { (px, label) -> FilterChip(outputSizePx == px, { playChoiceClick(view); outputSizePx = px }, { Text(label, style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkBlack)) }) }
                        Text("${String.format(Locale.FRANCE, "%.1f", zoom)}×", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 16.sp, color = InkBlack))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        VaselineButton("Annuler", { playChoiceClick(view); cropSrc = null }, Modifier.weight(1f), CreamSurface, InkBlack, 18)
                        VaselineButton("Valider", { playChoiceClick(view); val saved = saveCroppedAvatarBitmap(context, src, rotationDeg, zoom, pan, boxPx, outputSizePx); if (saved != null) { avatarPath = saved; Toast.makeText(context, "Avatar enregistré ($outputSizePx px)", Toast.LENGTH_SHORT).show() } else Toast.makeText(context, "Erreur recadrage avatar", Toast.LENGTH_SHORT).show(); cropSrc = null }, Modifier.weight(1f), GoldPill, InkBlack, 18)
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Profil", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
        Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VaselineButton("Importer avatar", { playChoiceClick(view); picker.launch("image/*") }, Modifier.fillMaxWidth())
                OutlinedTextField(firstName, { firstName = it }, label = { Text("Prénom", style = style) }, textStyle = style, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(gym, { gym = it }, label = { Text("Salle préférée", style = style) }, textStyle = style, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(loc, { loc = it }, label = { Text("Lieu du diplôme", style = style) }, textStyle = style, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { VaselineButton("Rechercher", { scope.launch { suggestions = searchGymsByQuery(context, gym).suggestions } }, Modifier.weight(1f), fontSize = 15); VaselineButton("25 km", { scope.launch { suggestions = searchGymsAroundMe(context).suggestions } }, Modifier.weight(1f), fontSize = 15); VaselineButton("Maps", { openMapsSearchForGym(context, gym) }, Modifier.weight(1f), fontSize = 15) }
                suggestions.forEach { s -> Surface(color = CreamSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable { playChoiceClick(view); gym = s.title; loc = s.title }) { Text("${s.title} • ${s.subtitle}", style = style, modifier = Modifier.padding(10.dp)) } }
                OutlinedTextField(weight, { weight = it }, label = { Text("Poids (kg)", style = style) }, textStyle = style, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(height, { height = it }, label = { Text("Taille (cm)", style = style) }, textStyle = style, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(age, { age = it }, label = { Text("Âge", style = style) }, textStyle = style, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(isMale, { playChoiceClick(view); isMale = true }, { Text("Homme", style = style) }, modifier = Modifier.weight(1f)); FilterChip(!isMale, { playChoiceClick(view); isMale = false }, { Text("Femme", style = style) }, modifier = Modifier.weight(1f)) }
                Text("Destinataire tchat privé (bilan auto)", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 16.sp, color = WhiteText))
                uniqueMembers.forEach { m -> Surface(color = if (privateRecipientId == m.senderId) GoldPill else CreamSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable { playChoiceClick(view); privateRecipientId = m.senderId }) { Text("${m.displayName} (${m.senderId.take(8)})", style = style, modifier = Modifier.padding(10.dp)) } }
                OutlinedTextField(privateRecipientId, { privateRecipientId = it.trim() }, label = { Text("ID destinataire privé", style = style) }, textStyle = style, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Mon ID tchat : $myChatSenderId", style = TextStyle(fontFamily = VaselineFontFamily, fontSize = 13.sp, color = CreamSurface))
            }
        }
        VaselineButton("Enregistrer", { playChoiceClick(view); onSave(buildUpdatedUserProfile(currentProfile, firstName.trim(), weight.replace(",", ".").toDoubleOrNull() ?: currentProfile.weightKg, height.replace(",", ".").toDoubleOrNull() ?: currentProfile.heightCm, age.toIntOrNull() ?: currentProfile.ageYears, isMale, avatarPath), gym.trim(), loc.trim(), privateRecipientId) }, Modifier.fillMaxWidth())
        VaselineButton("Retour", { playChoiceClick(view); onBack() }, Modifier.fillMaxWidth(), CreamSurface, InkBlack)
    }
}

@Composable
private fun SummaryScreen(profile: UserProfile, profileConfigured: Boolean, palette: AppPalette, onOpenProfile: () -> Unit, sessionName: String, onSessionNameChange: (String) -> Unit, sessionDateStr: String, startTime: String?, endTime: String?, sets: List<SetEntry>, totalVolumeKg: Double, estimatedCalories: Int, totalTimeSec: Int, workTimeSec: Int, pauseTimeSec: Int, recordsBeaten: List<String>, recipientEmail: String, onEmailChange: (String) -> Unit, onExportAndSendFit: () -> Unit, onExportForGarminAndOpen: () -> Unit, onOpenStoryShare: () -> Unit, onBackToWorkout: () -> Unit) {
    val view = LocalView.current; val style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkBlack)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Compte rendu", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
        if (!profileConfigured) Surface(color = CreamSurface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable { playChoiceClick(view); onOpenProfile() }) { Text("Compléter le profil pour affiner les calories →", style = style, modifier = Modifier.padding(12.dp)) }
        Surface(shape = RoundedCornerShape(18.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(sessionName, onSessionNameChange, label = { Text("Nom de la séance", style = style) }, textStyle = style, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("$sessionDateStr • ${startTime ?: "—"} → ${endTime ?: "—"}", style = style)
                Text("Séries : ${sets.size} • Volume : ${totalVolumeKg.roundToInt()} kg • $estimatedCalories kcal", style = style.copy(fontWeight = FontWeight.Black))
                Text("Total ${formatDurationHms(totalTimeSec)} • Travail ${formatDurationHms(workTimeSec)} • Repos ${formatDurationHms(pauseTimeSec)}", style = style)
            }
        }
        CompteRenduSeanceCard(sessionName, sets, totalVolumeKg, totalTimeSec, workTimeSec, pauseTimeSec, recordsBeaten)
        Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(recipientEmail, onEmailChange, label = { Text("E-mail destinataire", style = style) }, textStyle = style, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                VaselineButton("Exporter .FIT (Téléchargements + E-mail)", { playChoiceClick(view); onExportAndSendFit() }, Modifier.fillMaxWidth().heightIn(min = 64.dp), GoldPill, InkBlack, 20)
                VaselineButton("Sauvegarder dans MuscuTracker & Ouvrir Garmin", { playChoiceClick(view); onExportForGarminAndOpen() }, Modifier.fillMaxWidth().heightIn(min = 64.dp), CreamSurface, InkBlack, 20)
            }
        }
        VaselineButton("Ouvrir Story & Partage →", { playChoiceClick(view); onOpenStoryShare() }, Modifier.fillMaxWidth().height(58.dp), GoldPill, InkBlack, 21)
        VaselineButton("Retour à la séance", { playChoiceClick(view); onBackToWorkout() }, Modifier.fillMaxWidth().height(54.dp), CreamSurface, InkBlack, 20)
    }
}

@Composable
private fun StoryShareScreen(profile: UserProfile, palette: AppPalette, blueTheme: Boolean, locationLabel: String, onLocationChange: (String) -> Unit, sessionName: String, sessionDateStr: String, startTime: String?, endTime: String?, sets: List<SetEntry>, totalVolumeKg: Double, estimatedCalories: Int, totalTimeSec: Int, workTimeSec: Int, pauseTimeSec: Int, onShareImageFormat: (ShareFormat) -> Unit, onBackToSummary: () -> Unit, onBackToWorkout: () -> Unit) {
    val context = LocalContext.current; val view = LocalView.current; var format by remember { mutableStateOf(ShareFormat.STORY) }
    val style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkBlack)
    val preview = remember(format, sessionName, sessionDateStr, startTime, endTime, sets.size, totalVolumeKg, estimatedCalories, blueTheme, locationLabel, profile.avatarPath, profile.firstName) {
        createWorkoutShareBitmap(context, format, sessionName, sessionDateStr, startTime, endTime, sets, totalVolumeKg, estimatedCalories, totalTimeSec, workTimeSec, pauseTimeSec, profile.avatarPath, profile.firstName, profile.isMale, blueTheme, locationLabel)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Story & Partage", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
        Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(locationLabel, onLocationChange, label = { Text("Lieu du diplôme", style = style) }, textStyle = style, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ShareFormat.entries.forEach { fmt -> FilterChip(format == fmt, { playChoiceClick(view); format = fmt }, { Text(fmt.label, style = style) }, modifier = Modifier.weight(1f)) } }
                Image(bitmap = preview.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(14.dp)).background(CreamSurface))
                VaselineButton("Partager (${format.label})", { playChoiceClick(view); onShareImageFormat(format) }, Modifier.fillMaxWidth())
            }
        }
        VaselineButton("Voir le compte rendu (.FIT)", { playChoiceClick(view); onBackToSummary() }, Modifier.fillMaxWidth(), CreamSurface, InkBlack)
        VaselineButton("Retour à la séance", { playChoiceClick(view); onBackToWorkout() }, Modifier.fillMaxWidth(), CreamSurface, InkBlack)
    }
}

@Composable
private fun GuideScreen(palette: AppPalette, onBackToWorkout: () -> Unit) {
    val view = LocalView.current; val style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkBlack)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Mode d'emploi", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
        Surface(shape = RoundedCornerShape(18.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("• Séance : barre d'avatars en ligne pour ouvrir un tchat privé direct ; bouton rond Stop puis confirmation pour clôturer (Continuer si appui par erreur).", style = style)
                Text("• Modes (Libre, Haut, Bas) : accessibles dans le menu latéral avec enchaînement guidé.", style = style)
                Text("• Tchat privé : sélection du destinataire dans Profil ou par avatar, envoi auto du bilan + .FIT à la fin.", style = style)
                Text("• Compte rendu : bilan et exports .FIT agrandis.", style = style)
                Text("• Story & Partage : diplôme, lieu, aperçu et partage d'image.", style = style)
            }
        }
        VaselineButton("Retour à la séance", { playChoiceClick(view); onBackToWorkout() }, Modifier.fillMaxWidth())
    }
}

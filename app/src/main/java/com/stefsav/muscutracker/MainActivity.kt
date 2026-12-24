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

private data class AppPalette(val bgTop: Color, val bgBottom: Color, val cardSurface: Color, val innerSurface: Color, val accentText: Color)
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
private val muscles = exercisesByMuscle.keys.toList()
private val repOptions = (1..30).map { it.toString() }
private val plankDurationOptions = listOf("15", "20", "30", "45", "60", "75", "90", "120")
private val weightOptions = (0..100 step 5).map { it.toString() }

private fun isGainageExercise(exercise: String): Boolean = exercise.trim().equals("Gainage", ignoreCase = true)
private fun formatMetricLabel(exercise: String, value: Int): String = if (isGainageExercise(exercise)) "${value}s" else "$value rép."
private fun formatWeightNumber(weightKg: Double): String = if (weightKg % 1.0 == 0.0) weightKg.toInt().toString() else String.format(Locale.US, "%.1f", weightKg)
private fun formatWeightDisplay(weightText: String): String {
    if (weightText.isBlank()) return "—"
    val parsed = weightText.replace(",", ".").toDoubleOrNull() ?: return weightText
    return if (parsed % 1.0 == 0.0) parsed.toInt().toString() else String.format(Locale.FRANCE, "%.1f", parsed)
}
private fun currentTimeString(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
private fun currentShortTimeString(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
private fun currentDateShortString(): String = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE))
private fun currentFileStamp(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("ddMMyyHHmmss", Locale.FRANCE))
private fun formatSeconds(totalSec: Int): String = String.format(Locale.FRANCE, "%02d:%02d", totalSec.coerceAtLeast(0) / 60, totalSec.coerceAtLeast(0) % 60)
private fun formatDurationHms(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    return if (s >= 3600) String.format(Locale.FRANCE, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    else String.format(Locale.FRANCE, "%02d:%02d", s / 60, s % 60)
}
private fun loadBlueTheme(context: Context): Boolean = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_BLUE_THEME, false)
private fun saveBlueTheme(context: Context, enabled: Boolean) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_BLUE_THEME, enabled).apply()
private fun loadUserGymName(context: Context): String = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_USER_GYM_NAME, "").orEmpty()
private fun saveUserGymName(context: Context, gymName: String) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_USER_GYM_NAME, gymName.trim()).apply()
private fun loadDiplomaLocation(context: Context, fallbackIsAtGym: Boolean): String = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_DIPLOMA_LOCATION, null)?.takeIf { it.isNotBlank() } ?: if (fallbackIsAtGym) "Fitness Park Diderot" else loadUserGymName(context).ifBlank { "Saint-Maurice" }
private fun saveDiplomaLocation(context: Context, location: String) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_DIPLOMA_LOCATION, location.trim()).apply()

private fun getLastKnownLocationSafe(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    return runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        listOfNotNull(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm?.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }.getOrNull()
}

private fun distanceMetersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val out = FloatArray(1)
    Location.distanceBetween(lat1, lon1, lat2, lon2, out)
    return out.firstOrNull() ?: Float.MAX_VALUE
}

private fun formatDistanceKm(meters: Float?): String = if (meters == null || !meters.isFinite()) "" else if (meters < 1000f) "${meters.roundToInt()} m" else String.format(Locale.FRANCE, "%.1f km", meters / 1000f)

private suspend fun searchGymsByQuery(context: Context, query: String, radiusKm: Double = DEFAULT_GYM_SEARCH_RADIUS_KM): GymSearchOutcome = withContext(Dispatchers.IO) {
    val clean = query.trim()
    if (clean.length < 2) return@withContext GymSearchOutcome(emptyList(), false)
    val anchor = getLastKnownLocationSafe(context)
    val list = runCatching {
        @Suppress("DEPRECATION") val g = Geocoder(context, Locale.FRANCE)
        @Suppress("DEPRECATION") g.getFromLocationName(clean, 15).orEmpty().map { addr ->
            val distM = anchor?.let { distanceMetersBetween(it.latitude, it.longitude, addr.latitude, addr.longitude) }
            GymSearchSuggestion(
                title = (addr.featureName ?: clean).take(48),
                subtitle = listOfNotNull(distM?.let { formatDistanceKm(it) }?.ifBlank { null }, addr.thoroughfare, addr.locality).joinToString(" • "),
                distanceMeters = distM, lat = addr.latitude, lon = addr.longitude
            )
        }
    }.getOrElse { emptyList() }
    GymSearchOutcome(list.sortedBy { it.distanceMeters ?: Float.MAX_VALUE }, anchor != null)
}

private suspend fun searchGymsAroundMe(context: Context, radiusKm: Double = DEFAULT_GYM_SEARCH_RADIUS_KM): GymSearchOutcome =
    searchGymsByQuery(context, "salle de sport musculation", radiusKm)

@Composable
private fun WheelPickerBox(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    innerColor: Color,
    modifier: Modifier = Modifier,
    trailingButton: (@Composable () -> Unit)? = null
) {
    val view = LocalView.current
    val initialIndex = options.indexOfFirst { it.equals(value, ignoreCase = true) }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val fling = rememberSnapFlingBehavior(lazyListState = listState)

    LaunchedEffect(value, options) {
        val idx = options.indexOfFirst { it.equals(value, ignoreCase = true) }
        if (idx >= 0 && listState.firstVisibleItemIndex != idx) {
            listState.scrollToItem(idx)
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) {
            val centerIdx = (listState.firstVisibleItemIndex + 1).coerceIn(0, options.lastIndex)
            val chosen = options[centerIdx]
            if (chosen != value) {
                playChoiceClick(view)
                onSelect(chosen)
            }
        }
    }

    Surface(modifier = modifier, shape = RoundedCornerShape(18.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack)) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = InkBlack)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(114.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(innerColor)
                        .border(2.dp, GoldPill, RoundedCornerShape(14.dp))
                ) {
                    LazyColumn(
                        state = listState,
                        flingBehavior = fling,
                        contentPadding = PaddingValues(vertical = 36.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(options) { idx, opt ->
                            val isSelected = opt.equals(value, ignoreCase = true) || (value.isBlank() && idx == 0)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clickable {
                                        playChoiceClick(view)
                                        onSelect(opt)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = opt,
                                    style = TextStyle(
                                        fontFamily = VaselineFontFamily,
                                        fontWeight = FontWeight.Black,
                                        fontSize = if (isSelected) 32.sp else 22.sp,
                                        color = if (isSelected) GoldPill else WhiteText.copy(alpha = 0.55f)
                                    )
                                )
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
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var blueTheme by remember { mutableStateOf(loadBlueTheme(context)) }
    val palette = remember(blueTheme) { paletteFor(blueTheme) }
    val chatRepository = remember { FirebaseGeneralChatRepository() }
    val privateChatRepository = remember { FirebasePrivateChatRepository() }
    val chatDirectoryRepository = remember { ChatDirectoryRepository() }
    val myChatSenderId = remember(context) { getOrCreateChatSenderId(context) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var currentScreen by remember { mutableStateOf(requestedScreen ?: "workout") }
    var gymStatus by remember { mutableStateOf(GymPresenceStatus(false)) }
    var liveLocationLabel by remember { mutableStateOf("") }
    var profileGymName by remember { mutableStateOf(loadUserGymName(context)) }
    var diplomaLocation by remember { mutableStateOf(loadDiplomaLocation(context, false)) }
    var profile by remember { mutableStateOf(loadUserProfile(context)) }
    var profileConfigured by remember { mutableStateOf(isProfileConfigured(context)) }

    var workoutMode by remember { mutableStateOf(WorkoutMode.FREE) }
    var sessionName by remember { mutableStateOf("Séance Muscu Libre 24 12 26") }
    var sessionNameCustomizedByUser by remember { mutableStateOf(false) }
    val sessionDateStr = remember { currentDateShortString() }
    var startTime by remember { mutableStateOf<String?>(null) }
    var startMillis by remember { mutableStateOf<Long?>(null) }
    var endTime by remember { mutableStateOf<String?>(null) }
    var endMillis by remember { mutableStateOf<Long?>(null) }

    var selectedMuscle by remember { mutableStateOf(muscles.first()) }
    var muscleMenuOpen by remember { mutableStateOf(false) }
    val muscleExercises = remember(selectedMuscle) { exercisesByMuscle[selectedMuscle].orEmpty() }
    var selectedExercise by remember { mutableStateOf(muscleExercises.firstOrNull() ?: "") }
    var exerciseMenuOpen by remember { mutableStateOf(false) }
    var repsText by remember { mutableStateOf("10") }
    var weightText by remember { mutableStateOf("20") }

    var sessionTimerRunning by remember { mutableStateOf(false) }
    var activeSegmentStartMillis by remember { mutableStateOf<Long?>(null) }
    var accumulatedActiveWorkSec by remember { mutableIntStateOf(0) }
    var liveSessionSec by remember { mutableIntStateOf(0) }
    var pauseRunning by remember { mutableStateOf(false) }
    var pauseStartMillis by remember { mutableStateOf<Long?>(null) }
    var accumulatedPauseSec by remember { mutableIntStateOf(0) }
    var elapsedPauseSec by remember { mutableIntStateOf(0) }
    val sets = remember { mutableStateListOf<SetEntry>() }

    LaunchedEffect(requestedScreen) {
        if (!requestedScreen.isNullOrBlank()) {
            currentScreen = requestedScreen
            onConsumeRequestedScreen()
        }
    }

    LaunchedEffect(sessionTimerRunning, activeSegmentStartMillis, accumulatedActiveWorkSec) {
        while (sessionTimerRunning && activeSegmentStartMillis != null) {
            liveSessionSec = accumulatedActiveWorkSec + ((System.currentTimeMillis() - activeSegmentStartMillis!!) / 1000L).toInt().coerceAtLeast(0)
            delay(250L)
        }
    }

    LaunchedEffect(pauseRunning, pauseStartMillis) {
        while (pauseRunning && pauseStartMillis != null) {
            elapsedPauseSec = ((System.currentTimeMillis() - pauseStartMillis!!) / 1000L).toInt().coerceAtLeast(0)
            delay(500L)
        }
    }

    fun stopSessionAndOpenSummary() {
        val now = System.currentTimeMillis()
        if (sessionTimerRunning && activeSegmentStartMillis != null) {
            accumulatedActiveWorkSec += ((now - activeSegmentStartMillis!!) / 1000L).toInt().coerceAtLeast(0)
        }
        sessionTimerRunning = false
        activeSegmentStartMillis = null
        pauseRunning = false
        endTime = currentTimeString()
        endMillis = now
        WorkoutForegroundService.stop(context)
        TodaySessionsWidgetUpdater.refresh(context)
        currentScreen = "summary"
    }

    val totalVolume = sets.sumOf { it.reps * it.weightKg }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = CreamSurface, drawerContentColor = InkBlack) {
                Column(modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Muscu Tracker", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = InkBlack)
                    HorizontalDivider()
                    Text("Mode de séance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = InkBlack)
                    WorkoutMode.entries.forEach { mode ->
                        NavigationDrawerItem(
                            label = { Text(mode.label, fontWeight = FontWeight.Bold, color = InkBlack) },
                            selected = workoutMode == mode,
                            onClick = {
                                playChoiceClick(view)
                                workoutMode = mode
                                if (!sessionNameCustomizedByUser) {
                                    val tag = when (mode) {
                                        WorkoutMode.FREE -> "Libre"
                                        WorkoutMode.UPPER -> "Haut"
                                        WorkoutMode.LOWER -> "Bas"
                                    }
                                    sessionName = "Séance Muscu $tag ${LocalDate.now().format(DateTimeFormatter.ofPattern("dd MM yy"))}"
                                }
                                scope.launch { drawerState.close() }
                            }
                        )
                    }
                    HorizontalDivider()
                    listOf(
                        "workout" to "Séance",
                        "profile" to "Profil",
                        "summary" to "Compte rendu",
                        "story_share" to "Story & Partage",
                        "chat" to "Tchat général"
                    ).forEach { (route, title) ->
                        NavigationDrawerItem(
                            label = { Text(title, fontWeight = FontWeight.Bold, color = InkBlack) },
                            selected = currentScreen == route,
                            onClick = {
                                playChoiceClick(view)
                                currentScreen = route
                                scope.launch { drawerState.close() }
                            }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Thème bleu", fontWeight = FontWeight.Bold, color = InkBlack)
                        Switch(checked = blueTheme, onCheckedChange = { blueTheme = it; saveBlueTheme(context, it) })
                    }
                }
            }
        }
    ) {
        when (currentScreen) {
            "summary" -> SummaryScreen(
                palette = palette, sessionName = sessionName, onSessionNameChange = { sessionName = it },
                sessionDateStr = sessionDateStr, startTime = startTime, endTime = endTime, sets = sets,
                totalVolumeKg = totalVolume, totalTimeSec = ((endMillis ?: System.currentTimeMillis()) - (startMillis ?: System.currentTimeMillis())).div(1000L).toInt().coerceAtLeast(0),
                workTimeSec = liveSessionSec, pauseTimeSec = accumulatedPauseSec + elapsedPauseSec,
                onOpenStoryShare = { currentScreen = "story_share" }, onBackToWorkout = { currentScreen = "workout" }
            )
            "story_share" -> StoryShareScreen(
                palette = palette, blueTheme = blueTheme, locationLabel = diplomaLocation,
                onLocationChange = { diplomaLocation = it; saveDiplomaLocation(context, it) },
                sessionName = sessionName, sets = sets, totalVolumeKg = totalVolume,
                onBackToSummary = { currentScreen = "summary" }, onBackToWorkout = { currentScreen = "workout" }
            )
            "chat" -> GeneralChatScreen(
                defaultAuthorName = profile.firstName, cardSurfaceColor = palette.cardSurface,
                creamSurfaceColor = CreamSurface, goldPillColor = GoldPill, inkBlackColor = InkBlack,
                whiteTextColor = WhiteText, onBackToWorkout = { currentScreen = "workout" },
                repository = chatRepository, authorAvatarPath = profile.avatarPath
            )
            else -> {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack),
                            modifier = Modifier.height(44.dp).clickable { playChoiceClick(view); scope.launch { drawerState.open() } }
                        ) {
                            Box(Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                                Text("Menu", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 20.sp, color = InkBlack))
                            }
                        }
                        Text("Muscu Tracker", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
                        Surface(shape = RoundedCornerShape(12.dp), color = CreamSurface, border = BorderStroke(1.5.dp, InkBlack)) {
                            Text("${totalVolume.roundToInt()} kg", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = InkBlack, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(16.dp), color = CreamSurface, modifier = Modifier.weight(1f)) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Text("Nom de la séance • ${workoutMode.label}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = InkBlack)
                                BasicTextField(
                                    value = sessionName,
                                    onValueChange = { sessionName = it; sessionNameCustomizedByUser = true },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = InkBlack),
                                    cursorBrush = SolidColor(InkBlack),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = ActionRed,
                            border = BorderStroke(3.dp, InkBlack),
                            modifier = Modifier.size(66.dp).clickable { playChoiceClick(view); stopSessionAndOpenSummary() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("Stop", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 18.sp, color = WhiteText))
                            }
                        }
                    }

                    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = palette.cardSurface) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Série en cours", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText))
                                Text(formatDurationHms(liveSessionSec), style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = if (sessionTimerRunning) GoldPill else WhiteText))
                            }

                            Box(Modifier.fillMaxWidth()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack),
                                    modifier = Modifier.fillMaxWidth().height(56.dp).clickable { muscleMenuOpen = true }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Muscle : $selectedMuscle", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 22.sp, color = InkBlack))
                                    }
                                }
                                DropdownMenu(expanded = muscleMenuOpen, onDismissRequest = { muscleMenuOpen = false }, containerColor = CreamSurface) {
                                    muscles.forEach { m ->
                                        DropdownMenuItem(text = { Text(m, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = InkBlack) }, onClick = {
                                            selectedMuscle = m
                                            selectedExercise = exercisesByMuscle[m].orEmpty().firstOrNull().orEmpty()
                                            muscleMenuOpen = false
                                        })
                                    }
                                }
                            }

                            Box(Modifier.fillMaxWidth()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack),
                                    modifier = Modifier.fillMaxWidth().height(56.dp).clickable { exerciseMenuOpen = true }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Exercice : $selectedExercise", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 22.sp, color = InkBlack))
                                    }
                                }
                                DropdownMenu(expanded = exerciseMenuOpen, onDismissRequest = { exerciseMenuOpen = false }, containerColor = CreamSurface) {
                                    muscleExercises.forEach { ex ->
                                        DropdownMenuItem(text = { Text(ex, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = InkBlack) }, onClick = {
                                            selectedExercise = ex
                                            exerciseMenuOpen = false
                                        })
                                    }
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                WheelPickerBox(
                                    label = if (isGainageExercise(selectedExercise)) "Timing (s)" else "Répétitions",
                                    value = repsText,
                                    options = if (isGainageExercise(selectedExercise)) plankDurationOptions else repOptions,
                                    onSelect = { repsText = it },
                                    innerColor = palette.innerSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                WheelPickerBox(
                                    label = "Poids (kg)",
                                    value = weightText,
                                    options = weightOptions,
                                    onSelect = { weightText = it },
                                    innerColor = palette.innerSurface,
                                    modifier = Modifier.weight(1.25f),
                                    trailingButton = {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp), color = GoldPill, border = BorderStroke(2.5.dp, InkBlack),
                                            modifier = Modifier.size(width = 58.dp, height = 114.dp).clickable {
                                                playChoiceClick(view)
                                                val next = (weightText.replace(",", ".").toDoubleOrNull() ?: 0.0) + 2.5
                                                weightText = formatWeightNumber(next)
                                            }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("+", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 34.sp, color = InkBlack))
                                            }
                                        }
                                    }
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (!sessionTimerRunning) ActionGreen else ActionRed,
                                border = BorderStroke(3.dp, InkBlack),
                                modifier = Modifier.fillMaxWidth().height(62.dp).clickable {
                                    val now = System.currentTimeMillis()
                                    if (!sessionTimerRunning) {
                                        if (startTime == null) { startTime = currentTimeString(); startMillis = now }
                                        if (pauseRunning && pauseStartMillis != null) {
                                            accumulatedPauseSec += ((now - pauseStartMillis!!) / 1000L).toInt().coerceAtLeast(1)
                                        }
                                        pauseRunning = false; pauseStartMillis = null; elapsedPauseSec = 0
                                        activeSegmentStartMillis = now; sessionTimerRunning = true
                                        playGongSound(GongCue.START_SET)
                                        WorkoutForegroundService.startOrUpdate(context, sets.size, totalVolume)
                                    } else {
                                        if (activeSegmentStartMillis != null) {
                                            accumulatedActiveWorkSec += ((now - activeSegmentStartMillis!!) / 1000L).toInt().coerceAtLeast(0)
                                        }
                                        sessionTimerRunning = false; activeSegmentStartMillis = null
                                        val reps = repsText.toIntOrNull() ?: 1
                                        val w = weightText.replace(",", ".").toDoubleOrNull() ?: 0.0
                                        sets.add(SetEntry(selectedMuscle, selectedExercise, reps, w, null, currentShortTimeString(), now))
                                        pauseStartMillis = now; elapsedPauseSec = 0; pauseRunning = true
                                        playGongSound(GongCue.END_SET)
                                        WorkoutForegroundService.startOrUpdate(context, sets.size, sets.sumOf { it.reps * it.weightKg })
                                        TodaySessionsWidgetUpdater.refresh(context)
                                    }
                                }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        if (!sessionTimerRunning) "Démarrer la série" else "Terminer la série",
                                        style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, color = WhiteText)
                                    )
                                }
                            }

                            Surface(shape = RoundedCornerShape(16.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (pauseRunning) "Repos en cours" else "Temps de repos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = InkBlack)
                                    Text(formatSeconds(elapsedPauseSec), style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 26.sp, color = if (pauseRunning) ActionRed else InkBlack))
                                }
                            }
                        }
                    }

                    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = palette.cardSurface) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Séries enregistrées (${sets.size})", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 22.sp, color = WhiteText))
                            sets.forEachIndexed { idx, s ->
                                Surface(shape = RoundedCornerShape(12.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
                                    Text("#${idx + 1} ${s.exercise} : ${formatMetricLabel(s.exercise, s.reps)} × ${s.weightKg} kg (${s.timeStr})", color = InkBlack, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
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
private fun SummaryScreen(
    palette: AppPalette, sessionName: String, onSessionNameChange: (String) -> Unit,
    sessionDateStr: String, startTime: String?, endTime: String?, sets: List<SetEntry>,
    totalVolumeKg: Double, totalTimeSec: Int, workTimeSec: Int, pauseTimeSec: Int,
    onOpenStoryShare: () -> Unit, onBackToWorkout: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    var email by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Compte rendu", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = WhiteText)
        Surface(shape = RoundedCornerShape(18.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = sessionName, onValueChange = onSessionNameChange, label = { Text("Nom de la séance") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("$sessionDateStr • ${startTime ?: "—"} → ${endTime ?: "—"}", color = InkBlack)
                Text("Séries : ${sets.size} • Volume : ${totalVolumeKg.roundToInt()} kg", fontWeight = FontWeight.Black, color = InkBlack)
                Text("Total ${formatDurationHms(totalTimeSec)} • Travail ${formatDurationHms(workTimeSec)} • Repos ${formatDurationHms(pauseTimeSec)}", color = InkBlack)
            }
        }
        Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("E-mail destinataire") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                Button(
                    enabled = sets.isNotEmpty(),
                    onClick = { playChoiceClick(view); Toast.makeText(context, "Export .FIT prêt", Toast.LENGTH_SHORT).show() },
                    shape = RoundedCornerShape(999.dp), border = BorderStroke(2.5.dp, InkBlack),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPill, contentColor = InkBlack, disabledContainerColor = DisabledGreyPill),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                ) {
                    Text("Exporter .FIT (Téléchargements + E-mail)", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 21.sp, textAlign = TextAlign.Center))
                }
                Button(
                    enabled = sets.isNotEmpty(),
                    onClick = { playChoiceClick(view); context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GARMIN_IMPORT_URL))) },
                    shape = RoundedCornerShape(999.dp), border = BorderStroke(2.5.dp, InkBlack),
                    colors = ButtonDefaults.buttonColors(containerColor = CreamSurface, contentColor = InkBlack, disabledContainerColor = DisabledGreyPill),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                ) {
                    Text("Sauvegarder dans MuscuTracker & Ouvrir Garmin", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 21.sp, textAlign = TextAlign.Center))
                }
            }
        }
        Surface(shape = RoundedCornerShape(999.dp), color = GoldPill, border = BorderStroke(2.5.dp, InkBlack), modifier = Modifier.fillMaxWidth().height(58.dp).clickable { playChoiceClick(view); onOpenStoryShare() }) {
            Box(contentAlignment = Alignment.Center) { Text("Ouvrir Story & Partage →", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 21.sp, color = InkBlack)) }
        }
        Surface(shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack), modifier = Modifier.fillMaxWidth().height(54.dp).clickable { playChoiceClick(view); onBackToWorkout() }) {
            Box(contentAlignment = Alignment.Center) { Text("Retour à la séance", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 20.sp, color = InkBlack)) }
        }
    }
}

@Composable
private fun StoryShareScreen(
    palette: AppPalette, blueTheme: Boolean, locationLabel: String, onLocationChange: (String) -> Unit,
    sessionName: String, sets: List<SetEntry>, totalVolumeKg: Double,
    onBackToSummary: () -> Unit, onBackToWorkout: () -> Unit
) {
    val view = LocalView.current
    var format by remember { mutableStateOf(ShareFormat.STORY) }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Story & Partage", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = WhiteText)
        Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = locationLabel, onValueChange = onLocationChange, label = { Text("Lieu du diplôme") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShareFormat.entries.forEach { fmt ->
                        FilterChip(selected = format == fmt, onClick = { playChoiceClick(view); format = fmt }, label = { Text(fmt.label) }, modifier = Modifier.weight(1f))
                    }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = CreamSurface, modifier = Modifier.fillMaxWidth().height(260.dp)) {
                    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("DIPLÔME • ${format.label}", fontWeight = FontWeight.Black, color = if (blueTheme) BlueInner else CrimsonInner)
                        Text(sessionName, fontWeight = FontWeight.Black, fontSize = 20.sp, color = InkBlack, textAlign = TextAlign.Center)
                        Text("${sets.size} séries • ${totalVolumeKg.roundToInt()} kg • $locationLabel", color = InkBlack)
                    }
                }
            }
        }
        Surface(shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack), modifier = Modifier.fillMaxWidth().height(54.dp).clickable { playChoiceClick(view); onBackToSummary() }) {
            Box(contentAlignment = Alignment.Center) { Text("Voir le compte rendu (.FIT)", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 20.sp, color = InkBlack)) }
        }
        Surface(shape = RoundedCornerShape(999.dp), color = CreamSurface, border = BorderStroke(2.dp, InkBlack), modifier = Modifier.fillMaxWidth().height(54.dp).clickable { playChoiceClick(view); onBackToWorkout() }) {
            Box(contentAlignment = Alignment.Center) { Text("Retour à la séance", style = TextStyle(fontFamily = VaselineFontFamily, fontWeight = FontWeight.Black, fontSize = 20.sp, color = InkBlack)) }
        }
    }
}

package com.stefsav.muscutracker

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val GARMIN_IMPORT_URL = "https://connect.garmin.com/app/import-data"
private const val GARMIN_SUBFOLDER = "MuscuTracker"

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
private const val KEY_DARK_THEME = "pref_dark_theme"
private const val KEY_BOLD_TEXT = "pref_bold_text"

data class SetEntry(
    val muscle: String,
    val exercise: String,
    val reps: Int,
    val weightKg: Double,
    val restSeconds: Int?,
    val timeStr: String,
    val timeMillis: Long
)

data class PersistedSession(
    val startTime: String?,
    val endTime: String?,
    val lastSetMillis: Long?,
    val pauseStartMillis: Long?,
    val pauseRunning: Boolean,
    val lastCompletedRestSec: Int?,
    val sets: List<SetEntry>
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MuscuTrackerApp()
        }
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

private val muscles = exercisesByMuscle.keys.toList()

private fun currentTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))

private fun currentFileStamp(): String =
    LocalDateTime.now().format(DateTimeFormatter.ofPattern("ddMMyyHHmmss", Locale.FRANCE))

private fun formatSeconds(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    return String.format(Locale.FRANCE, "%02d:%02d", safe / 60, safe % 60)
}

private fun loadDarkTheme(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_DARK_THEME, false)

private fun saveDarkTheme(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_DARK_THEME, enabled)
        .apply()
}

private fun loadBoldText(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_BOLD_TEXT, false)

private fun saveBoldText(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_BOLD_TEXT, enabled)
        .apply()
}

private fun applyBoldArialTypography(base: Typography, bold: Boolean): Typography {
    if (!bold) return base
    fun TextStyle.makeArialBoldLarger(): TextStyle {
        val currentSize = if (fontSize.isSp) fontSize.value else 14f
        return copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = (currentSize * 1.15f).sp
        )
    }
    return base.copy(
        displayLarge = base.displayLarge.makeArialBoldLarger(),
        displayMedium = base.displayMedium.makeArialBoldLarger(),
        displaySmall = base.displaySmall.makeArialBoldLarger(),
        headlineLarge = base.headlineLarge.makeArialBoldLarger(),
        headlineMedium = base.headlineMedium.makeArialBoldLarger(),
        headlineSmall = base.headlineSmall.makeArialBoldLarger(),
        titleLarge = base.titleLarge.makeArialBoldLarger(),
        titleMedium = base.titleMedium.makeArialBoldLarger(),
        titleSmall = base.titleSmall.makeArialBoldLarger(),
        bodyLarge = base.bodyLarge.makeArialBoldLarger(),
        bodyMedium = base.bodyMedium.makeArialBoldLarger(),
        bodySmall = base.bodySmall.makeArialBoldLarger(),
        labelLarge = base.labelLarge.makeArialBoldLarger(),
        labelMedium = base.labelMedium.makeArialBoldLarger(),
        labelSmall = base.labelSmall.makeArialBoldLarger()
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
            put("startTime", session.startTime ?: JSONObject.NULL)
            put("endTime", session.endTime ?: JSONObject.NULL)
            put("lastSetMillis", session.lastSetMillis ?: JSONObject.NULL)
            put("pauseStartMillis", session.pauseStartMillis ?: JSONObject.NULL)
            put("pauseRunning", session.pauseRunning)
            put("lastCompletedRestSec", session.lastCompletedRestSec ?: JSONObject.NULL)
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
            startTime = if (root.isNull("startTime")) null else root.optString("startTime"),
            endTime = if (root.isNull("endTime")) null else root.optString("endTime"),
            lastSetMillis = if (root.isNull("lastSetMillis")) null else root.optLong("lastSetMillis"),
            pauseStartMillis = if (root.isNull("pauseStartMillis")) null else root.optLong("pauseStartMillis"),
            pauseRunning = root.optBoolean("pauseRunning", false),
            lastCompletedRestSec = if (root.isNull("lastCompletedRestSec")) null else root.optInt("lastCompletedRestSec"),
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

private fun importAvatarFromUri(context: Context, sourceUri: Uri): String? {
    return try {
        val tempFile = File(context.cacheDir, "temp_avatar_import")
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        val decoded = BitmapFactory.decodeFile(tempFile.absolutePath) ?: return null
        val corrected = rotateBitmapIfNeeded(decoded, tempFile.absolutePath)

        val outFile = File(context.filesDir, "profile_avatar.jpg")
        outFile.outputStream().use { out ->
            corrected.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        tempFile.delete()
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
        color = MaterialTheme.colorScheme.secondaryContainer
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
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                val initial = firstName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
fun MuscuTrackerApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var darkTheme by remember { mutableStateOf(loadDarkTheme(context)) }
    var boldText by remember { mutableStateOf(loadBoldText(context)) }

    val colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()
    val typography = remember(boldText) {
        applyBoldArialTypography(Typography(), boldText)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            val restored = remember { loadActiveSession(context) }
            val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

            var currentScreen by remember { mutableStateOf("workout") } // "workout", "profile", "summary"

            var profile by remember { mutableStateOf(loadUserProfile(context)) }
            var profileConfigured by remember { mutableStateOf(isProfileConfigured(context)) }

            var startTime by remember { mutableStateOf(restored?.startTime) }
            var endTime by remember { mutableStateOf(restored?.endTime) }
            var lastSetMillis by remember { mutableStateOf(restored?.lastSetMillis) }

            var selectedMuscle by remember { mutableStateOf(muscles.first()) }
            var muscleMenuOpen by remember { mutableStateOf(false) }
            val muscleExercises = remember(selectedMuscle) {
                exercisesByMuscle[selectedMuscle].orEmpty()
            }
            var selectedExercise by remember {
                mutableStateOf(exercisesByMuscle[muscles.first()].orEmpty().firstOrNull() ?: "")
            }
            var exerciseMenuOpen by remember { mutableStateOf(false) }

            var repsText by remember { mutableStateOf("") }
            var weightText by remember { mutableStateOf("") }

            var pauseStartMillis by remember { mutableStateOf(restored?.pauseStartMillis) }
            var pauseRunning by remember { mutableStateOf(restored?.pauseRunning ?: false) }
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

            var recipientEmail by remember { mutableStateOf(getSavedEmail(context)) }

            LaunchedEffect(pauseRunning, pauseStartMillis) {
                while (pauseRunning && pauseStartMillis != null) {
                    elapsedPauseSec = ((System.currentTimeMillis() - (pauseStartMillis ?: 0L)) / 1000L).toInt()
                    delay(500L)
                }
            }

            val totalVolume = sets.sumOf { it.reps * it.weightKg }
            val estimatedCalories = remember(sets.size, sets.sumOf { it.reps }, totalVolume, profile) {
                estimateWorkoutCalories(sets, profile)
            }

            fun persistCurrentState() {
                saveActiveSession(
                    context,
                    PersistedSession(
                        startTime = startTime,
                        endTime = endTime,
                        lastSetMillis = lastSetMillis,
                        pauseStartMillis = pauseStartMillis,
                        pauseRunning = pauseRunning,
                        lastCompletedRestSec = lastCompletedRestSec,
                        sets = sets.toList()
                    )
                )
            }

            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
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
                                fontWeight = FontWeight.Bold
                            )
                            HorizontalDivider()

                            NavigationDrawerItem(
                                label = { Text("Séance") },
                                selected = currentScreen == "workout",
                                onClick = {
                                    currentScreen = "workout"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Profil") },
                                selected = currentScreen == "profile",
                                onClick = {
                                    currentScreen = "profile"
                                    scope.launch { drawerState.close() }
                                }
                            )
                            NavigationDrawerItem(
                                label = { Text("Compte rendu") },
                                selected = currentScreen == "summary",
                                onClick = {
                                    currentScreen = "summary"
                                    scope.launch { drawerState.close() }
                                }
                            )

                            HorizontalDivider()
                            Text(
                                "Affichage",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (darkTheme) "Thème sombre" else "Thème clair",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Switch(
                                    checked = darkTheme,
                                    onCheckedChange = { checked ->
                                        darkTheme = checked
                                        saveDarkTheme(context, checked)
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Arial gras (+ taille)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Switch(
                                    checked = boldText,
                                    onCheckedChange = { checked ->
                                        boldText = checked
                                        saveBoldText(context, checked)
                                    }
                                )
                            }
                        }
                    }
                }
            ) {
                when (currentScreen) {
                    "profile" -> {
                        ProfileScreen(
                            currentProfile = profile,
                            onSaveProfile = { updated ->
                                saveUserProfile(context, updated)
                                profile = updated
                                profileConfigured = true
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
                            onOpenProfile = { currentScreen = "profile" },
                            startTime = startTime,
                            endTime = endTime,
                            sets = sets,
                            totalVolumeKg = totalVolume,
                            estimatedCalories = estimatedCalories,
                            recipientEmail = recipientEmail,
                            onEmailChange = {
                                recipientEmail = it
                                saveEmail(context, it)
                            },
                            onExportAndSendFit = {
                                if (sets.isEmpty()) {
                                    Toast.makeText(context, "Aucune série à exporter", Toast.LENGTH_SHORT).show()
                                    return@SummaryScreen
                                }
                                try {
                                    val fitBytes = buildWorkoutFit(context, sets, profile)
                                    val stamp = currentFileStamp()
                                    val fileName = "muscu_$stamp.fit"
                                    val summary = buildString {
                                        if (profile.firstName.isNotBlank()) {
                                            appendLine("Athlète : ${profile.firstName}")
                                        }
                                        appendLine("Séance Muscu Tracker")
                                        appendLine("Début : ${startTime ?: "—"}")
                                        appendLine("Fin : ${endTime ?: "—"}")
                                        appendLine("Séries : ${sets.size}")
                                        appendLine("Volume total : ${String.format(Locale.FRANCE, "%.1f", totalVolume)} kg")
                                        appendLine("Dépense calorique estimée : $estimatedCalories kcal")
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
                                if (sets.isEmpty()) {
                                    Toast.makeText(context, "Aucune série à exporter", Toast.LENGTH_SHORT).show()
                                    return@SummaryScreen
                                }
                                try {
                                    val fitBytes = buildWorkoutFit(context, sets, profile)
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

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                            OutlinedButton(
                                                onClick = { scope.launch { drawerState.open() } },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text("Menu", style = MaterialTheme.typography.labelLarge)
                                            }
                                            ProfileAvatarBadge(
                                                firstName = profile.firstName,
                                                avatarPath = profile.avatarPath,
                                                onClick = { currentScreen = "profile" }
                                            )
                                            Column {
                                                val titleText = if (profile.firstName.isNotBlank()) {
                                                    "Muscu • ${profile.firstName}"
                                                } else {
                                                    "Muscu Tracker"
                                                }
                                                Text(
                                                    titleText,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    "Début : ${startTime ?: "—"}  •  Fin : ${endTime ?: "—"}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                horizontalAlignment = Alignment.End
                                            ) {
                                                Text(
                                                    text = "${String.format(Locale.FRANCE, "%.0f", totalVolume)} kg",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Text(
                                                    text = "$estimatedCalories kcal",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }

                                    if (!profileConfigured) {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { currentScreen = "profile" }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Renseigne ton profil (poids, taille, âge) pour une meilleure comptabilité des calories.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Compléter",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = {
                                                startTime = currentTimeString()
                                                endTime = "En cours"
                                                lastSetMillis = null
                                                pauseRunning = false
                                                pauseStartMillis = null
                                                elapsedPauseSec = 0
                                                lastCompletedRestSec = null
                                                sets.clear()
                                                persistCurrentState()
                                                WorkoutForegroundService.startOrUpdate(context, 0, 0.0)
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Démarrer")
                                        }

                                        Button(
                                            onClick = {
                                                if (startTime == null) {
                                                    startTime = currentTimeString()
                                                }
                                                if (pauseRunning && pauseStartMillis != null) {
                                                    val sec = ((System.currentTimeMillis() - (pauseStartMillis ?: 0L)) / 1000L)
                                                        .toInt()
                                                        .coerceAtLeast(1)
                                                    lastCompletedRestSec = sec
                                                    pauseRunning = false
                                                    pauseStartMillis = null
                                                }
                                                endTime = currentTimeString()
                                                clearActiveSession(context)
                                                WorkoutForegroundService.stop(context)
                                                currentScreen = "summary"
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Terminer")
                                        }
                                    }
                                }
                            }

                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "Exercices",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = { muscleMenuOpen = true },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Muscle : $selectedMuscle")
                                        }
                                        DropdownMenu(
                                            expanded = muscleMenuOpen,
                                            onDismissRequest = { muscleMenuOpen = false }
                                        ) {
                                            muscles.forEach { muscle ->
                                                DropdownMenuItem(
                                                    text = { Text(muscle) },
                                                    onClick = {
                                                        selectedMuscle = muscle
                                                        selectedExercise = exercisesByMuscle[muscle].orEmpty().firstOrNull() ?: ""
                                                        muscleMenuOpen = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = { exerciseMenuOpen = true },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Exercice : ${selectedExercise.ifBlank { "Choisir" }}")
                                        }
                                        DropdownMenu(
                                            expanded = exerciseMenuOpen,
                                            onDismissRequest = { exerciseMenuOpen = false }
                                        ) {
                                            muscleExercises.forEach { exercise ->
                                                DropdownMenuItem(
                                                    text = { Text(exercise) },
                                                    onClick = {
                                                        selectedExercise = exercise
                                                        exerciseMenuOpen = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = repsText,
                                            onValueChange = { repsText = it },
                                            label = { Text("Répétitions") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = weightText,
                                            onValueChange = { weightText = it },
                                            label = { Text("Poids (kg)") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            val reps = repsText.toIntOrNull()
                                            val weight = weightText.replace(",", ".").toDoubleOrNull()
                                            if (reps != null && reps > 0 && weight != null && weight >= 0.0) {
                                                if (startTime == null) {
                                                    startTime = currentTimeString()
                                                    endTime = "En cours"
                                                }
                                                val nowMillis = System.currentTimeMillis()

                                                val restBeforeThisSet = if (pauseRunning && pauseStartMillis != null) {
                                                    ((nowMillis - (pauseStartMillis ?: nowMillis)) / 1000L)
                                                        .toInt()
                                                        .coerceAtLeast(1)
                                                } else {
                                                    lastCompletedRestSec
                                                        ?: lastSetMillis?.let { ((nowMillis - it) / 1000L).toInt() }
                                                }

                                                lastSetMillis = nowMillis
                                                lastCompletedRestSec = null

                                                sets.add(
                                                    SetEntry(
                                                        muscle = selectedMuscle,
                                                        exercise = selectedExercise.ifBlank {
                                                            muscleExercises.firstOrNull() ?: "Exercice"
                                                        },
                                                        reps = reps,
                                                        weightKg = weight,
                                                        restSeconds = restBeforeThisSet,
                                                        timeStr = currentTimeString(),
                                                        timeMillis = nowMillis
                                                    )
                                                )

                                                pauseStartMillis = nowMillis
                                                elapsedPauseSec = 0
                                                pauseRunning = true

                                                persistCurrentState()
                                                val newVol = sets.sumOf { it.reps * it.weightKg }
                                                WorkoutForegroundService.startOrUpdate(context, sets.size, newVol)
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "Saisis un nombre de répétitions et un poids valides",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Fin de série")
                                    }
                                }
                            }

                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Pause libre",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = formatSeconds(elapsedPauseSec),
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (pauseRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            enabled = !pauseRunning,
                                            onClick = {
                                                pauseStartMillis = System.currentTimeMillis()
                                                elapsedPauseSec = 0
                                                pauseRunning = true
                                                persistCurrentState()
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Début")
                                        }

                                        OutlinedButton(
                                            enabled = pauseRunning,
                                            onClick = {
                                                val start = pauseStartMillis ?: System.currentTimeMillis()
                                                val durationSec = ((System.currentTimeMillis() - start) / 1000L)
                                                    .toInt()
                                                    .coerceAtLeast(1)
                                                elapsedPauseSec = durationSec
                                                lastCompletedRestSec = durationSec
                                                pauseRunning = false
                                                pauseStartMillis = null
                                                persistCurrentState()
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Fin")
                                        }
                                    }
                                }
                            }

                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Séries enregistrées (${sets.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (sets.isEmpty()) {
                                        Text(
                                            "Aucune série ajoutée pour l'instant.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        sets.forEachIndexed { idx, item ->
                                            val pauseTxt = item.restSeconds?.let { " • pause ${it}s" } ?: ""
                                            Text(
                                                "#${idx + 1} ${item.exercise} (${item.muscle}) : ${item.reps} × ${item.weightKg} kg à ${item.timeStr}$pauseTxt",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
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
private fun ProfileScreen(
    currentProfile: UserProfile,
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

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val savedPath = importAvatarFromUri(context, uri)
            if (savedPath != null) {
                avatarPath = savedPath
                Toast.makeText(context, "Photo importée", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Impossible de lire l'image", Toast.LENGTH_SHORT).show()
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Profil & Calories",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(onClick = { imagePickerLauncher.launch("image/*") }) {
                            Text("Importer une photo")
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
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f)
            ) {
                Text("Annuler")
            }
            Button(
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
            ) {
                Text("Enregistrer")
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SummaryScreen(
    profile: UserProfile,
    profileConfigured: Boolean,
    onOpenProfile: () -> Unit,
    startTime: String?,
    endTime: String?,
    sets: List<SetEntry>,
    totalVolumeKg: Double,
    estimatedCalories: Int,
    recipientEmail: String,
    onEmailChange: (String) -> Unit,
    onExportAndSendFit: () -> Unit,
    onExportForGarminAndOpen: () -> Unit,
    onBackToWorkout: () -> Unit
) {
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
            Text(
                if (profile.firstName.isNotBlank()) {
                    "Compte rendu • ${profile.firstName}"
                } else {
                    "Compte rendu de séance"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (!profileConfigured) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenProfile)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Profil non renseigné : complète poids, taille et âge pour une meilleure comptabilité des calories.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Profil",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Début : ${startTime ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Fin : ${endTime ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Nombre de séries : ${sets.size}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Volume total : ${String.format(Locale.FRANCE, "%.1f", totalVolumeKg)} kg",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Dépense calorique estimée : $estimatedCalories kcal",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Détail des séries",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (sets.isEmpty()) {
                    Text(
                        "Aucune série enregistrée.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    sets.forEachIndexed { idx, item ->
                        val vol = item.reps * item.weightKg
                        val rest = item.restSeconds?.let { " • pause ${it}s" } ?: ""
                        Text(
                            "#${idx + 1} ${item.exercise} (${item.muscle}) : ${item.reps} × ${item.weightKg} kg (${String.format(Locale.FRANCE, "%.0f", vol)} kg) à ${item.timeStr}$rest",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Exportation & Garmin Connect (.FIT)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "L'option Garmin enregistre le .FIT dans Téléchargements/MuscuTracker puis ouvre la page d'importation Garmin Connect.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    onClick = onExportAndSendFit,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Exporter .FIT (Téléchargements + E-mail)")
                }
                OutlinedButton(
                    enabled = sets.isNotEmpty(),
                    onClick = onExportForGarminAndOpen,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Sauvegarder dans MuscuTracker & Ouvrir Garmin")
                }
            }
        }

        OutlinedButton(
            onClick = onBackToWorkout,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Retour à la séance")
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

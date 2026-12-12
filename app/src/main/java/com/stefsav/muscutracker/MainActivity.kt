package com.stefsav.muscutracker

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val GITHUB_LATEST_RELEASE_URL =
    "https://api.github.com/repos/stefsav/Muscu-tracker-Android/releases/latest"

data class SetEntry(
    val muscle: String,
    val exercise: String,
    val reps: Int,
    val weightKg: Double,
    val restSeconds: Int?,
    val timeStr: String,
    val timeMillis: Long
)

data class ReleaseInfo(
    val tagName: String,
    val apkUrl: String?
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    WorkoutScreen()
                }
            }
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

private fun getInstalledVersionName(context: Context): String {
    return try {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        pkgInfo.versionName ?: "1.0"
    } catch (_: Exception) {
        "1.0"
    }
}

private fun normalizeVersion(v: String): List<Int> =
    v.trim()
        .removePrefix("v")
        .removePrefix("V")
        .split(".", "-", "_")
        .mapNotNull { it.toIntOrNull() }

private fun isRemoteNewer(currentVersion: String, remoteTag: String): Boolean {
    val cur = normalizeVersion(currentVersion)
    val rem = normalizeVersion(remoteTag)
    val maxLen = maxOf(cur.size, rem.size)
    for (i in 0 until maxLen) {
        val a = cur.getOrElse(i) { 0 }
        val b = rem.getOrElse(i) { 0 }
        if (b > a) return true
        if (b < a) return false
    }
    return false
}

private suspend fun fetchLatestRelease(): ReleaseInfo? = withContext(Dispatchers.IO) {
    val conn = (URL(GITHUB_LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "MuscuTracker-Android")
        connectTimeout = 8000
        readTimeout = 8000
    }
    try {
        if (conn.responseCode !in 200..299) return@withContext null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return@withContext null

        var apkUrl: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                    apkUrl = url
                    break
                }
            }
        }
        ReleaseInfo(tagName = tagName, apkUrl = apkUrl)
    } catch (_: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

private fun escapeCsv(value: String): String {
    val cleaned = value.replace("\"", "\"\"")
    return if (cleaned.contains(";") || cleaned.contains("\"") || cleaned.contains("\n")) {
        "\"$cleaned\""
    } else {
        cleaned
    }
}

private fun buildWorkoutCsv(
    startTime: String?,
    endTime: String?,
    sets: List<SetEntry>,
    totalVolumeKg: Double
): String {
    val sb = StringBuilder()
    sb.appendLine("Debut;Fin;Serie;Muscle;Exercice;Reps;Poids_kg;Volume_kg;Pause_s;Heure")
    sets.forEachIndexed { index, item ->
        val setVol = item.reps * item.weightKg
        sb.appendLine(
            listOf(
                escapeCsv(startTime ?: ""),
                escapeCsv(endTime ?: ""),
                (index + 1).toString(),
                escapeCsv(item.muscle),
                escapeCsv(item.exercise),
                item.reps.toString(),
                String.format(Locale.FRANCE, "%.1f", item.weightKg),
                String.format(Locale.FRANCE, "%.1f", setVol),
                item.restSeconds?.toString() ?: "",
                escapeCsv(item.timeStr)
            ).joinToString(";")
        )
    }
    sb.appendLine("Total_volume_kg;;;;;;;${String.format(Locale.FRANCE, "%.1f", totalVolumeKg)};;")
    return sb.toString()
}

private fun saveAndShareBytes(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    mimeType: String
) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri: Uri? = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Partager $fileName"))
                Toast.makeText(context, "Enregistré dans Téléchargements : $fileName", Toast.LENGTH_LONG).show()
                return
            }
        }

        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!downloadsDir.exists()) downloadsDir.mkdirs()
        val outFile = File(downloadsDir, fileName)
        outFile.writeBytes(bytes)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Partager $fileName"))
        Toast.makeText(context, "Enregistré : ${outFile.absolutePath}", Toast.LENGTH_LONG).show()
    } catch (e: Exception) {
        Toast.makeText(context, "Erreur export : ${e.message}", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun WorkoutScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val currentVersion = remember { getInstalledVersionName(context) }
    var updateStatus by remember { mutableStateOf("Version actuelle : v$currentVersion") }
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableDownloadUrl by remember { mutableStateOf<String?>(null) }

    var startTime by remember { mutableStateOf<String?>(null) }
    var endTime by remember { mutableStateOf<String?>(null) }
    var lastSetMillis by remember { mutableStateOf<Long?>(null) }

    var selectedMuscle by remember { mutableStateOf(muscles.first()) }
    var muscleMenuOpen by remember { mutableStateOf(false) }
    var exerciseName by remember { mutableStateOf("") }
    var repsText by remember { mutableStateOf("") }
    var weightText by remember { mutableStateOf("") }

    var restTargetText by remember { mutableStateOf("90") }
    var remainingRestSec by remember { mutableStateOf(90) }
    var timerRunning by remember { mutableStateOf(false) }

    val sets = remember { mutableStateListOf<SetEntry>() }

    LaunchedEffect(timerRunning) {
        while (timerRunning && remainingRestSec > 0) {
            delay(1000L)
            remainingRestSec -= 1
            if (remainingRestSec <= 0) {
                timerRunning = false
            }
        }
    }

    val totalVolume = sets.sumOf { it.reps * it.weightKg }
    val presetExercises = exercisesByMuscle[selectedMuscle].orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "Muscu Tracker",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Début ${startTime ?: "—"}  •  Fin ${endTime ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "${String.format(Locale.FRANCE, "%.0f", totalVolume)} kg",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Séance & Export",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            startTime = currentTimeString()
                            endTime = "En cours"
                            lastSetMillis = null
                            sets.clear()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Démarrer") }

                    OutlinedButton(
                        onClick = {
                            if (startTime == null) {
                                startTime = currentTimeString()
                            }
                            endTime = currentTimeString()
                            timerRunning = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Terminer") }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val csv = buildWorkoutCsv(
                                startTime = startTime,
                                endTime = endTime,
                                sets = sets,
                                totalVolumeKg = totalVolume
                            )
                            val stamp = currentFileStamp()
                            saveAndShareBytes(
                                context = context,
                                bytes = csv.toByteArray(Charsets.UTF_8),
                                fileName = "muscu_$stamp.csv",
                                mimeType = "text/csv"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export .CSV")
                    }

                    Button(
                        enabled = sets.isNotEmpty(),
                        onClick = {
                            try {
                                val fitBytes = buildWorkoutFit(context, sets)
                                val stamp = currentFileStamp()
                                saveAndShareBytes(
                                    context = context,
                                    bytes = fitBytes,
                                    fileName = "muscu_$stamp.fit",
                                    mimeType = "application/octet-stream"
                                )
                            } catch (e: Exception) {
                                Toast.makeText(context, "Erreur .FIT : ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export .FIT")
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
                    "Nouvelle série",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Box {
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
                                    muscleMenuOpen = false
                                }
                            )
                        }
                    }
                }

                if (presetExercises.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presetExercises.forEach { preset ->
                            FilterChip(
                                selected = exerciseName.equals(preset, ignoreCase = true),
                                onClick = { exerciseName = preset },
                                label = { Text(preset) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = exerciseName,
                    onValueChange = { exerciseName = it },
                    label = { Text("Exercice") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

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
                            val measuredRest = lastSetMillis?.let { ((nowMillis - it) / 1000L).toInt() }
                            lastSetMillis = nowMillis

                            sets.add(
                                SetEntry(
                                    muscle = selectedMuscle,
                                    exercise = exerciseName.ifBlank { presetExercises.firstOrNull() ?: "Exercice" },
                                    reps = reps,
                                    weightKg = weight,
                                    restSeconds = measuredRest,
                                    timeStr = currentTimeString(),
                                    timeMillis = nowMillis
                                )
                            )

                            val target = restTargetText.toIntOrNull()?.coerceAtLeast(1) ?: 90
                            remainingRestSec = target
                            timerRunning = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Valider série + lancer pause")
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
                        "Chrono de pause",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = String.format(Locale.FRANCE, "%02d:%02d", remainingRestSec / 60, remainingRestSec % 60),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (timerRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }

                OutlinedTextField(
                    value = restTargetText,
                    onValueChange = { restTargetText = it },
                    label = { Text("Pause cible (secondes)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            remainingRestSec = restTargetText.toIntOrNull()?.coerceAtLeast(1) ?: 90
                            timerRunning = true
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Lancer pause") }
                    OutlinedButton(
                        onClick = {
                            timerRunning = false
                            remainingRestSec = restTargetText.toIntOrNull()?.coerceAtLeast(1) ?: 90
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Reset") }
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Séries effectuées (${sets.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (sets.isEmpty()) {
                    Text(
                        "Aucune série enregistrée pour le moment.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    sets.forEachIndexed { index, item ->
                        val pauseInfo = item.restSeconds?.let { " • pause ${it}s" } ?: ""
                        val setVol = item.reps * item.weightKg
                        Text(
                            "#${index + 1} ${item.exercise} (${item.muscle}) : ${item.reps} × ${item.weightKg} kg = ${String.format(Locale.FRANCE, "%.0f", setVol)} kg à ${item.timeStr}$pauseInfo",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(updateStatus, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !checkingUpdate,
                        onClick = {
                            checkingUpdate = true
                            updateStatus = "Vérification sur GitHub..."
                            scope.launch {
                                val release = fetchLatestRelease()
                                checkingUpdate = false
                                if (release == null) {
                                    updateStatus = "Aucune release trouvée ou hors ligne (v$currentVersion)"
                                    availableDownloadUrl = null
                                } else if (isRemoteNewer(currentVersion, release.tagName)) {
                                    updateStatus = "Mise à jour disponible : ${release.tagName} (actuelle : v$currentVersion)"
                                    availableDownloadUrl = release.apkUrl
                                        ?: "https://github.com/stefsav/Muscu-tracker-Android/releases/latest"
                                } else {
                                    updateStatus = "À jour (${release.tagName})"
                                    availableDownloadUrl = null
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (checkingUpdate) "Recherche..." else "Vérifier MàJ")
                    }

                    Button(
                        enabled = availableDownloadUrl != null,
                        onClick = {
                            val targetUrl = availableDownloadUrl
                            if (!targetUrl.isNullOrBlank()) {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                context.startActivity(intent)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Télécharger APK")
                    }
                }
            }
        }
    }
}

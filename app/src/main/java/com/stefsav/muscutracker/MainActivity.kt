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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SetEntry(
    val muscle: String,
    val exercise: String,
    val reps: Int,
    val weightKg: Double,
    val restSeconds: Int?,
    val timeStr: String,
    val timestampInstant: Instant
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                WorkoutScreen()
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

private val tcxUtcFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).withZone(ZoneOffset.UTC)

private fun currentTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))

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

private fun formatTcxUtc(instant: Instant): String =
    tcxUtcFormatter.format(instant)

private fun buildWorkoutTcx(
    startInstant: Instant,
    endInstant: Instant,
    totalVolumeKg: Double
): String {
    val startIso = formatTcxUtc(startInstant)
    val safeEnd = if (endInstant.isAfter(startInstant)) endInstant else startInstant.plusSeconds(1)
    val endIso = formatTcxUtc(safeEnd)
    val totalSecStr = String.format(
        Locale.US,
        "%.1f",
        (safeEnd.epochSecond - startInstant.epochSecond).coerceAtLeast(1L).toDouble()
    )
    val totalCalories = (totalVolumeKg * 0.05).toInt().coerceIn(1, 9999)

    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">
          <Activities>
            <Activity Sport="Other">
              <Id>$startIso</Id>
              <Lap StartTime="$startIso">
                <TotalTimeSeconds>$totalSecStr</TotalTimeSeconds>
                <DistanceMeters>0.0</DistanceMeters>
                <Calories>$totalCalories</Calories>
                <Intensity>Active</Intensity>
                <TriggerMethod>Manual</TriggerMethod>
                <Track>
                  <Trackpoint>
                    <Time>$startIso</Time>
                    <DistanceMeters>0.0</DistanceMeters>
                  </Trackpoint>
                  <Trackpoint>
                    <Time>$endIso</Time>
                    <DistanceMeters>0.0</DistanceMeters>
                  </Trackpoint>
                </Track>
              </Lap>
            </Activity>
          </Activities>
        </TrainingCenterDatabase>
    """.trimIndent()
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

    var startTime by remember { mutableStateOf<String?>(null) }
    var endTime by remember { mutableStateOf<String?>(null) }
    var startInstant by remember { mutableStateOf<Instant?>(null) }
    var endInstant by remember { mutableStateOf<Instant?>(null) }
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Muscu Tracker Android", style = MaterialTheme.typography.headlineSmall)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Début : ${startTime ?: "—"}  |  Fin : ${endTime ?: "—"}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val now = Instant.now()
                            startInstant = now
                            endInstant = null
                            startTime = currentTimeString()
                            endTime = "En cours"
                            lastSetMillis = null
                            sets.clear()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Démarrer") }

                    OutlinedButton(
                        onClick = {
                            val now = Instant.now()
                            if (startInstant == null) {
                                startInstant = now
                                startTime = currentTimeString()
                            }
                            endInstant = now
                            endTime = currentTimeString()
                            timerRunning = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Terminer") }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val csv = buildWorkoutCsv(
                                startTime = startTime,
                                endTime = endTime,
                                sets = sets,
                                totalVolumeKg = totalVolume
                            )
                            val stamp = LocalDateTime.now()
                                .format(DateTimeFormatter.ofPattern("ddMMyyHHmmss", Locale.FRANCE))
                            saveAndShareBytes(
                                context = context,
                                bytes = csv.toByteArray(Charsets.UTF_8),
                                fileName = "muscu_$stamp.csv",
                                mimeType = "text/csv"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Exporter .CSV")
                    }

                    OutlinedButton(
                        onClick = {
                            val effectiveStart = startInstant ?: Instant.now().minusSeconds(60)
                            val effectiveEnd = endInstant ?: Instant.now()
                            val tcx = buildWorkoutTcx(
                                startInstant = effectiveStart,
                                endInstant = effectiveEnd,
                                totalVolumeKg = totalVolume
                            )
                            val stamp = LocalDateTime.now()
                                .format(DateTimeFormatter.ofPattern("ddMMyyHHmmss", Locale.FRANCE))
                            saveAndShareBytes(
                                context = context,
                                bytes = tcx.toByteArray(Charsets.UTF_8),
                                fileName = "muscu_$stamp.tcx",
                                mimeType = "application/vnd.garmin.tcx+xml"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Exporter .TCX")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(
                        onClick = { muscleMenuOpen = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Muscle ciblé : $selectedMuscle")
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        label = { Text("Poids (kg)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        val reps = repsText.toIntOrNull()
                        val weight = weightText.replace(",", ".").toDoubleOrNull()
                        if (reps != null && reps > 0 && weight != null && weight >= 0.0) {
                            val nowInstant = Instant.now()
                            if (startInstant == null) {
                                startInstant = nowInstant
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
                                    timestampInstant = nowInstant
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

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = restTargetText,
                    onValueChange = { restTargetText = it },
                    label = { Text("Pause cible (secondes)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = String.format(Locale.FRANCE, "%02d:%02d", remainingRestSec / 60, remainingRestSec % 60),
                    style = MaterialTheme.typography.headlineMedium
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

        Text(
            "Volume total : ${String.format(Locale.FRANCE, "%.1f", totalVolume)} kg",
            style = MaterialTheme.typography.titleMedium
        )

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(sets) { index, item ->
                val pauseInfo = item.restSeconds?.let { " • pause ${it}s" } ?: ""
                Text(
                    "#${index + 1} ${item.muscle} (${item.exercise}) : ${item.reps} x ${item.weightKg} kg à ${item.timeStr}$pauseInfo",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

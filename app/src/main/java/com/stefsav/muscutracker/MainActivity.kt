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
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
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

private fun currentTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))

private fun currentFileStamp(): String =
    LocalDateTime.now().format(DateTimeFormatter.ofPattern("ddMMyyHHmmss", Locale.FRANCE))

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

/**
 * Époque FIT : 31 décembre 1989 à 00:00:00 UTC.
 */
private const val FIT_EPOCH_SECONDS: Long = 631_065_600L

private fun toFitTimestamp(instant: Instant): Long =
    (instant.epochSecond - FIT_EPOCH_SECONDS).coerceAtLeast(0L)

private fun fitCrc16(bytes: ByteArray): Int {
    val crcTable = intArrayOf(
        0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
        0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C00, 0x8800, 0x4401
    )
    var crc = 0
    for (b in bytes) {
        val byteVal = b.toInt() and 0xFF
        var tmp = crcTable[crc and 0x0F]
        crc = (crc ushr 4) and 0x0FFF
        crc = crc xor tmp xor crcTable[byteVal and 0x0F]

        tmp = crcTable[crc and 0x0F]
        crc = (crc ushr 4) and 0x0FFF
        crc = crc xor tmp xor crcTable[(byteVal ushr 4) and 0x0F]
    }
    return crc and 0xFFFF
}

private fun writeUint16LE(out: ByteArrayOutputStream, value: Int) {
    val buf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
    buf.putShort((value and 0xFFFF).toShort())
    out.write(buf.array())
}

private fun writeUint32LE(out: ByteArrayOutputStream, value: Long) {
    val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
    buf.putInt((value and 0xFFFFFFFFL).toInt())
    out.write(buf.array())
}

private fun writeDefinition(
    out: ByteArrayOutputStream,
    localMsgType: Int,
    globalMsgNum: Int,
    fields: List<Triple<Int, Int, Int>>
) {
    out.write(0x40 or (localMsgType and 0x0F))
    out.write(0x00)
    out.write(0x00)
    writeUint16LE(out, globalMsgNum)
    out.write(fields.size)
    for ((fieldNum, size, baseType) in fields) {
        out.write(fieldNum)
        out.write(size)
        out.write(baseType)
    }
}

private fun buildWorkoutFitBytes(
    startInstant: Instant,
    endInstant: Instant,
    totalVolumeKg: Double
): ByteArray {
    val data = ByteArrayOutputStream()

    val createdFitSec = toFitTimestamp(Instant.now())
    val startFitSec = toFitTimestamp(startInstant)
    val safeEnd = if (endInstant.isAfter(startInstant)) endInstant else startInstant.plusSeconds(1)
    val endFitSec = toFitTimestamp(safeEnd)
    val elapsedSec = (safeEnd.epochSecond - startInstant.epochSecond).coerceAtLeast(1L)
    val elapsedMs = elapsedSec * 1000L
    val totalCalories = (totalVolumeKg * 0.05).toInt().coerceIn(1, 65534)

    // 1. file_id (global msg 0, local 0)
    writeDefinition(
        data,
        localMsgType = 0,
        globalMsgNum = 0,
        fields = listOf(
            Triple(0, 1, 0x00), // type (enum)
            Triple(1, 2, 0x84), // manufacturer (uint16)
            Triple(2, 2, 0x84), // product (uint16)
            Triple(4, 4, 0x86)  // time_created (uint32)
        )
    )
    data.write(0x00)
    data.write(4) // activity
    writeUint16LE(data, 1) // garmin
    writeUint16LE(data, 1)
    writeUint32LE(data, createdFitSec)

    // 2. event (global msg 21, local 1) : start & stop
    writeDefinition(
        data,
        localMsgType = 1,
        globalMsgNum = 21,
        fields = listOf(
            Triple(253, 4, 0x86), // timestamp
            Triple(0, 1, 0x00),   // event
            Triple(1, 1, 0x00)    // event_type
        )
    )
    data.write(0x01)
    writeUint32LE(data, startFitSec)
    data.write(0) // timer
    data.write(0) // start

    data.write(0x01)
    writeUint32LE(data, endFitSec)
    data.write(0) // timer
    data.write(1) // stop

    // 3. session (global msg 18, local 2) : sport = training (10), sub_sport = strength_training (20)
    writeDefinition(
        data,
        localMsgType = 2,
        globalMsgNum = 18,
        fields = listOf(
            Triple(253, 4, 0x86), // timestamp
            Triple(2, 4, 0x86),   // start_time
            Triple(7, 4, 0x86),   // total_elapsed_time (ms)
            Triple(8, 4, 0x86),   // total_timer_time (ms)
            Triple(11, 2, 0x84),  // total_calories
            Triple(5, 1, 0x00),   // sport
            Triple(6, 1, 0x00)    // sub_sport
        )
    )
    data.write(0x02)
    writeUint32LE(data, endFitSec)
    writeUint32LE(data, startFitSec)
    writeUint32LE(data, elapsedMs)
    writeUint32LE(data, elapsedMs)
    writeUint16LE(data, totalCalories)
    data.write(10) // training
    data.write(20) // strength_training

    // 4. activity (global msg 34, local 3)
    writeDefinition(
        data,
        localMsgType = 3,
        globalMsgNum = 34,
        fields = listOf(
            Triple(253, 4, 0x86), // timestamp
            Triple(0, 4, 0x86),   // total_timer_time (ms)
            Triple(1, 2, 0x84),  // num_sessions
            Triple(2, 1, 0x00),   // type
            Triple(3, 1, 0x00),   // event
            Triple(4, 1, 0x00)    // event_type
        )
    )
    data.write(0x03)
    writeUint32LE(data, endFitSec)
    writeUint32LE(data, elapsedMs)
    writeUint16LE(data, 1)
    data.write(0) // manual
    data.write(26) // activity
    data.write(1) // stop

    val dataBytes = data.toByteArray()

    // En-tête FIT de 14 octets : 12 octets d'en-tête + 2 octets CRC d'en-tête
    val headerCore = ByteArrayOutputStream().apply {
        write(14)
        write(0x10)
        writeUint16LE(this, 2070)
        writeUint32LE(this, dataBytes.size.toLong())
        write(".FIT".toByteArray(Charsets.US_ASCII))
    }.toByteArray()

    val headerCrc = fitCrc16(headerCore)
    val headerBytes = ByteArrayOutputStream().apply {
        write(headerCore)
        writeUint16LE(this, headerCrc)
    }.toByteArray()

    val fileCrcInput = ByteArrayOutputStream().apply {
        write(headerBytes)
        write(dataBytes)
    }.toByteArray()
    val fileCrc = fitCrc16(fileCrcInput)

    return ByteArrayOutputStream().apply {
        write(headerBytes)
        write(dataBytes)
        writeUint16LE(this, fileCrc)
    }.toByteArray()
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
                        Text("Exporter .CSV")
                    }

                    OutlinedButton(
                        onClick = {
                            val effectiveStart = startInstant ?: Instant.now().minusSeconds(60)
                            val effectiveEnd = endInstant ?: Instant.now()
                            val fitBytes = buildWorkoutFitBytes(
                                startInstant = effectiveStart,
                                endInstant = effectiveEnd,
                                totalVolumeKg = totalVolume
                            )
                            val stamp = currentFileStamp()
                            saveAndShareBytes(
                                context = context,
                                bytes = fitBytes,
                                fileName = "muscu_$stamp.fit",
                                mimeType = "application/octet-stream"
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Exporter .FIT")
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

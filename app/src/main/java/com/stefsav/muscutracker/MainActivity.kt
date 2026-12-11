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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SetEntry(
    val muscle: String,
    val exercise: String,
    val reps: Int,
    val weightKg: Double,
    val restSeconds: Int?,
    val timeStr: String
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

private val muscles = listOf(
    "Quadriceps", "Ischio-jambiers", "Fessiers", "Mollets",
    "Pectoraux", "Dos", "Épaules", "Biceps", "Triceps", "Abdominaux"
)

private fun currentTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))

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
    fields: List<Triple<Int, Int, Int>> // fieldNum, sizeBytes, baseType
) {
    out.write(0x40 or (localMsgType and 0x0F)) // Definition message header
    out.write(0x00) // Reserved
    out.write(0x00) // Architecture: little endian
    writeUint16LE(out, globalMsgNum)
    out.write(fields.size)
    for ((fieldNum, size, baseType) in fields) {
        out.write(fieldNum)
        out.write(size)
        out.write(baseType)
    }
}

/**
 * Construit un fichier FIT minimal valide de type Activity (sport = Training / strength).
 */
private fun buildWorkoutFitBytes(
    startInstant: Instant,
    endInstant: Instant,
    totalVolumeKg: Double
): ByteArray {
    val data = ByteArrayOutputStream()

    val createdFitSec = toFitTimestamp(Instant.now())
    val startFitSec = toFitTimestamp(startInstant)
    val endFitSec = toFitTimestamp(endInstant)
    val elapsedSec = (endInstant.epochSecond - startInstant.epochSecond).coerceAtLeast(1L)
    val elapsedMs = elapsedSec * 1000L
    val totalCalories = (totalVolumeKg * 0.05).toInt().coerceAtLeast(1)

    // 1. Message file_id (global num 0, local 0)
    // Champs : type(0, uint8, 0x00), manufacturer(1, uint16, 0x84), product(2, uint16, 0x84), time_created(4, uint32, 0x86)
    writeDefinition(
        data,
        localMsgType = 0,
        globalMsgNum = 0,
        fields = listOf(
            Triple(0, 1, 0x00),
            Triple(1, 2, 0x84),
            Triple(2, 2, 0x84),
            Triple(4, 4, 0x86)
        )
    )
    data.write(0x00) // data message local 0
    data.write(4) // file type = 4 (activity)
    writeUint16LE(data, 1) // manufacturer = garmin (1)
    writeUint16LE(data, 1) // product id
    writeUint32LE(data, createdFitSec)

    // 2. Message event (global num 21, local 1) - timer start
    // Champs : timestamp(253, uint32, 0x86), event(0, uint8, 0x00), event_type(1, uint8, 0x00)
    writeDefinition(
        data,
        localMsgType = 1,
        globalMsgNum = 21,
        fields = listOf(
            Triple(253, 4, 0x86),
            Triple(0, 1, 0x00),
            Triple(1, 1, 0x00)
        )
    )
    data.write(0x01)
    writeUint32LE(data, startFitSec)
    data.write(0) // event = timer (0)
    data.write(0) // event_type = start (0)

    // 3. Message event (local 1) - timer stop
    data.write(0x01)
    writeUint32LE(data, endFitSec)
    data.write(0) // event = timer (0)
    data.write(1) // event_type = stop (1)

    // 4. Message session (global num 18, local 2)
    // Champs : timestamp(253, uint32), start_time(2, uint32), total_elapsed_time(7, uint32),
    //          total_timer_time(8, uint32), total_calories(11, uint16), sport(5, uint8), sub_sport(6, uint8)
    writeDefinition(
        data,
        localMsgType = 2,
        globalMsgNum = 18,
        fields = listOf(
            Triple(253, 4, 0x86),
            Triple(2, 4, 0x86),
            Triple(7, 4, 0x86),
            Triple(8, 4, 0x86),
            Triple(11, 2, 0x84),
            Triple(5, 1, 0x00),
            Triple(6, 1, 0x00)
        )
    )
    data.write(0x02)
    writeUint32LE(data, endFitSec)
    writeUint32LE(data, startFitSec)
    writeUint32LE(data, elapsedMs) // scale 1000 => ms
    writeUint32LE(data, elapsedMs)
    writeUint16LE(data, totalCalories)
    data.write(10) // sport = training (10)
    data.write(20) // sub_sport = strength_training (20)

    // 5. Message activity (global num 34, local 3)
    // Champs : timestamp(253, uint32), total_timer_time(0, uint32), num_sessions(1, uint16),
    //          type(2, uint8), event(3, uint8), event_type(4, uint8)
    writeDefinition(
        data,
        localMsgType = 3,
        globalMsgNum = 34,
        fields = listOf(
            Triple(253, 4, 0x86),
            Triple(0, 4, 0x86),
            Triple(1, 2, 0x84),
            Triple(2, 1, 0x00),
            Triple(3, 1, 0x00),
            Triple(4, 1, 0x00)
        )
    )
    data.write(0x03)
    writeUint32LE(data, endFitSec)
    writeUint32LE(data, elapsedMs)
    writeUint16LE(data, 1) // 1 session
    data.write(0) // activity type = manual (0)
    data.write(26) // event = activity (26)
    data.write(1) // event_type = stop (1)

    val dataBytes = data.toByteArray()

    // En-tête FIT de 14 octets :
    // 0: header size (14), 1: protocol version (0x20), 2..3: profile version, 4..7: data size, 8..11: ".FIT", 12..13: header CRC
    val headerWithoutCrc = ByteArrayOutputStream()
    headerWithoutCrc.write(14)
    headerWithoutCrc.write(0x20)
    writeUint16LE(headerWithoutCrc, 2140)
    writeUint32LE(headerWithoutCrc, dataBytes.size.toLong())
    headerWithoutCrc.write(".FIT".toByteArray(Charsets.US_ASCII))
    val headerCore = headerWithoutCrc.toByteArray()
    val headerCrc = fitCrc16(headerCore)

    val fullHeader = ByteArrayOutputStream()
    fullHeader.write(headerCore)
    writeUint16LE(fullHeader, headerCrc)

    val headerBytes = fullHeader.toByteArray()
    val crcInput = ByteArrayOutputStream()
    crcInput.write(headerBytes)
    crcInput.write(dataBytes)
    val fileCrc = fitCrc16(crcInput.toByteArray())

    val finalFile = ByteArrayOutputStream()
    finalFile.write(headerBytes)
    finalFile.write(dataBytes)
    writeUint16LE(finalFile, fileCrc)
    return finalFile.toByteArray()
}

private fun saveAndShareFitFile(
    context: Context,
    fitBytes: ByteArray,
    fileName: String
) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri: Uri? = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { it.write(fitBytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Partager le fichier .FIT"))
                Toast.makeText(context, "Enregistré dans Téléchargements : $fileName", Toast.LENGTH_LONG).show()
                return
            }
        }

        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!downloadsDir.exists()) downloadsDir.mkdirs()
        val outFile = File(downloadsDir, fileName)
        outFile.writeBytes(fitBytes)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Partager le fichier .FIT"))
        Toast.makeText(context, "Enregistré : ${outFile.absolutePath}", Toast.LENGTH_LONG).show()
    } catch (e: Exception) {
        Toast.makeText(context, "Erreur export .FIT : ${e.message}", Toast.LENGTH_LONG).show()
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

                Button(
                    onClick = {
                        val effectiveStart = startInstant ?: Instant.now().minusSeconds(60)
                        val effectiveEnd = endInstant ?: Instant.now()
                        val bytes = buildWorkoutFitBytes(
                            startInstant = effectiveStart,
                            endInstant = effectiveEnd,
                            totalVolumeKg = totalVolume
                        )
                        val stamp = LocalDateTime.now()
                            .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.FRANCE))
                        saveAndShareFitFile(
                            context = context,
                            fitBytes = bytes,
                            fileName = "muscu_$stamp.fit"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Exporter séance en .FIT")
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
                            if (startInstant == null) {
                                val nowInst = Instant.now()
                                startInstant = nowInst
                                startTime = currentTimeString()
                                endTime = "En cours"
                            }
                            val nowMillis = System.currentTimeMillis()
                            val measuredRest = lastSetMillis?.let { ((nowMillis - it) / 1000L).toInt() }
                            lastSetMillis = nowMillis

                            sets.add(
                                SetEntry(
                                    muscle = selectedMuscle,
                                    exercise = exerciseName.ifBlank { "Exercice" },
                                    reps = reps,
                                    weightKg = weight,
                                    restSeconds = measuredRest,
                                    timeStr = currentTimeString()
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

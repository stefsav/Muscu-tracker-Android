package com.stefsav.muscutracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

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

@Composable
fun WorkoutScreen() {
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
                            startTime = currentTimeString()
                            endTime = "En cours"
                            lastSetMillis = null
                            sets.clear()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Démarrer") }

                    OutlinedButton(
                        onClick = {
                            if (startTime == null) startTime = currentTimeString()
                            endTime = currentTimeString()
                            timerRunning = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Terminer") }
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
                    text = String.format("%02d:%02d", remainingRestSec / 60, remainingRestSec % 60),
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

        Text("Volume total : ${"%.1f".format(totalVolume)} kg", style = MaterialTheme.typography.titleMedium)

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

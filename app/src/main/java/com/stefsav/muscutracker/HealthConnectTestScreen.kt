package com.stefsav.muscutracker

// TEST Health Connect (lecture seule) — écran autonome, à retirer après le test.
// But : voir ce que Garmin Connect écrit dans Health Connect sur le téléphone
// (source affichée pour chaque donnée : metadata.dataOrigin.packageName).
// Aucune écriture, aucun envoi réseau / Firebase.

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val healthTestPermissions: Set<String> = setOf(
    HealthPermission.getReadPermission(StepsRecord::class),
    HealthPermission.getReadPermission(HeartRateRecord::class),
    HealthPermission.getReadPermission(SleepSessionRecord::class),
    HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
    HealthPermission.getReadPermission(DistanceRecord::class),
    HealthPermission.getReadPermission(ElevationGainedRecord::class),
    HealthPermission.getReadPermission(WeightRecord::class),
    HealthPermission.getReadPermission(ExerciseSessionRecord::class)
)

private fun sourceLabel(packageName: String): String =
    if (packageName.contains("garmin", ignoreCase = true)) {
        "$packageName  ← GARMIN"
    } else {
        packageName
    }

private fun fmtTime(instant: Instant): String =
    DateTimeFormatter.ofPattern("dd/MM HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(instant)

private fun fmtDuration(duration: Duration): String {
    val h = duration.toHours()
    val m = duration.toMinutes() % 60
    return if (h > 0) "${h} h ${m} min" else "${m} min"
}

private suspend fun readHealthTestLines(
    client: HealthConnectClient,
    granted: Set<String>
): List<String> {
    val lines = mutableListOf<String>()
    val zone = ZoneId.systemDefault()
    val now = Instant.now()
    val startOfToday = LocalDate.now(zone).atStartOfDay(zone).toInstant()

    fun has(permission: String) = granted.contains(permission)

    // Pas du jour, total par source (évite les doublons entre apps)
    if (has(HealthPermission.getReadPermission(StepsRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records
            if (records.isEmpty()) {
                lines += "👟 Pas aujourd'hui : aucune donnée"
            } else {
                records.groupBy { it.metadata.dataOrigin.packageName }
                    .forEach { (source, list) ->
                        lines += "👟 Pas aujourd'hui : ${list.sumOf { it.count }} (${list.size} enregistrements)"
                        lines += "      source : ${sourceLabel(source)}"
                    }
            }
        }.onFailure { lines += "👟 Pas : erreur ${it.message}" }
    } else lines += "👟 Pas : autorisation non accordée"

    // Fréquence cardiaque du jour : dernier / min / max
    if (has(HealthPermission.getReadPermission(HeartRateRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records
            val samples = records.flatMap { it.samples }
            if (samples.isEmpty()) {
                lines += "❤️ FC aujourd'hui : aucune donnée"
            } else {
                val last = samples.maxByOrNull { it.time }
                lines += "❤️ FC aujourd'hui : dernier ${last?.beatsPerMinute} bpm à ${last?.time?.let { fmtTime(it) }}, " +
                    "min ${samples.minOf { it.beatsPerMinute }}, max ${samples.maxOf { it.beatsPerMinute }} (${samples.size} mesures)"
                records.map { it.metadata.dataOrigin.packageName }.distinct().forEach { source ->
                    lines += "      source : ${sourceLabel(source)}"
                }
            }
        }.onFailure { lines += "❤️ FC : erreur ${it.message}" }
    } else lines += "❤️ FC : autorisation non accordée"

    // Sommeil : dernière session sur 36 h
    if (has(HealthPermission.getReadPermission(SleepSessionRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(now.minus(Duration.ofHours(36)), now),
                    ascendingOrder = false
                )
            ).records
            val last = records.firstOrNull()
            if (last == null) {
                lines += "😴 Sommeil (36 h) : aucune donnée"
            } else {
                lines += "😴 Sommeil : ${fmtDuration(Duration.between(last.startTime, last.endTime))} " +
                    "(${fmtTime(last.startTime)} → ${fmtTime(last.endTime)}, ${last.stages.size} phases)"
                lines += "      source : ${sourceLabel(last.metadata.dataOrigin.packageName)}"
            }
        }.onFailure { lines += "😴 Sommeil : erreur ${it.message}" }
    } else lines += "😴 Sommeil : autorisation non accordée"

    // Calories totales du jour, par source
    if (has(HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    TotalCaloriesBurnedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records
            if (records.isEmpty()) {
                lines += "🔥 Calories totales aujourd'hui : aucune donnée"
            } else {
                records.groupBy { it.metadata.dataOrigin.packageName }
                    .forEach { (source, list) ->
                        val total = list.sumOf { it.energy.inKilocalories }
                        lines += "🔥 Calories totales aujourd'hui : ${total.toInt()} kcal (${list.size} enregistrements)"
                        lines += "      source : ${sourceLabel(source)}"
                    }
            }
        }.onFailure { lines += "🔥 Calories : erreur ${it.message}" }
    } else lines += "🔥 Calories : autorisation non accordée"

    // Distance du jour, par source
    if (has(HealthPermission.getReadPermission(DistanceRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    DistanceRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records
            if (records.isEmpty()) {
                lines += "📏 Distance aujourd'hui : aucune donnée"
            } else {
                records.groupBy { it.metadata.dataOrigin.packageName }
                    .forEach { (source, list) ->
                        val meters = list.sumOf { it.distance.inMeters }
                        lines += "📏 Distance aujourd'hui : ${"%.2f".format(meters / 1000.0)} km (${list.size} enregistrements)"
                        lines += "      source : ${sourceLabel(source)}"
                    }
            }
        }.onFailure { lines += "📏 Distance : erreur ${it.message}" }
    } else lines += "📏 Distance : autorisation non accordée"

    // Dénivelé du jour, par source
    if (has(HealthPermission.getReadPermission(ElevationGainedRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    ElevationGainedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records
            if (records.isEmpty()) {
                lines += "⛰️ Dénivelé aujourd'hui : aucune donnée"
            } else {
                records.groupBy { it.metadata.dataOrigin.packageName }
                    .forEach { (source, list) ->
                        val meters = list.sumOf { it.elevation.inMeters }
                        lines += "⛰️ Dénivelé aujourd'hui : ${meters.toInt()} m (${list.size} enregistrements)"
                        lines += "      source : ${sourceLabel(source)}"
                    }
            }
        }.onFailure { lines += "⛰️ Dénivelé : erreur ${it.message}" }
    } else lines += "⛰️ Dénivelé : autorisation non accordée"

    // Dernier poids sur 30 jours (limite d'historique par défaut)
    if (has(HealthPermission.getReadPermission(WeightRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    WeightRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(now.minus(Duration.ofDays(30)), now),
                    ascendingOrder = false
                )
            ).records
            val last = records.firstOrNull()
            if (last == null) {
                lines += "⚖️ Poids (30 j) : aucune donnée"
            } else {
                lines += "⚖️ Dernier poids : ${"%.1f".format(last.weight.inKilograms)} kg le ${fmtTime(last.time)}"
                lines += "      source : ${sourceLabel(last.metadata.dataOrigin.packageName)}"
            }
        }.onFailure { lines += "⚖️ Poids : erreur ${it.message}" }
    } else lines += "⚖️ Poids : autorisation non accordée"

    // Séances d'exercice du jour
    if (has(HealthPermission.getReadPermission(ExerciseSessionRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    ExerciseSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records
            if (records.isEmpty()) {
                lines += "🏃 Séances aujourd'hui : aucune donnée"
            } else {
                lines += "🏃 Séances aujourd'hui : ${records.size}"
                records.forEach { session ->
                    val title = session.title?.takeIf { it.isNotBlank() } ?: "type ${session.exerciseType}"
                    lines += "      • $title — ${fmtTime(session.startTime)}, ${fmtDuration(Duration.between(session.startTime, session.endTime))}"
                    lines += "        source : ${sourceLabel(session.metadata.dataOrigin.packageName)}"
                }
            }
        }.onFailure { lines += "🏃 Séances : erreur ${it.message}" }
    } else lines += "🏃 Séances : autorisation non accordée"

    return lines
}

@Composable
fun HealthConnectTestScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sdkStatus = remember { HealthConnectClient.getSdkStatus(context) }
    val client = remember {
        if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(context)
        } else {
            null
        }
    }
    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var status by remember { mutableStateOf("Vérification des autorisations…") }

    fun refresh() {
        val c = client ?: return
        scope.launch {
            status = "Lecture en cours…"
            runCatching {
                val current = c.permissionController.getGrantedPermissions()
                granted = current
                lines = readHealthTestLines(c, current)
                status = "Autorisations accordées : ${current.intersect(healthTestPermissions).size} / ${healthTestPermissions.size}"
            }.onFailure {
                status = "Erreur : ${it.message}"
            }
        }
    }

    val requestPermissions = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { result ->
        granted = result
        if (result.isEmpty()) {
            status = "Autorisations refusées. Tu peux réessayer avec le bouton ci-dessous."
        }
        refresh()
    }

    LaunchedEffect(Unit) {
        if (client != null) refresh() else status = "Health Connect indisponible sur ce téléphone."
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Test Health Connect", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            "Lecture seule. On regarde ce que Garmin Connect a écrit dans Health Connect. " +
                "La source de chaque donnée est affichée en dessous.",
            fontSize = 15.sp
        )
        Text(
            "Statut Health Connect : " + when (sdkStatus) {
                HealthConnectClient.SDK_AVAILABLE -> "disponible ✅"
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                    "mise à jour de Health Connect requise ⚠️"
                else -> "indisponible ❌"
            },
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Text(status, fontSize = 15.sp)

        if (client != null) {
            Button(
                onClick = { requestPermissions.launch(healthTestPermissions) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Demander les autorisations")
            }
            OutlinedButton(onClick = { refresh() }, modifier = Modifier.fillMaxWidth()) {
                Text("Relire les données")
            }
        }

        lines.forEach { line ->
            Text(line, fontSize = 16.sp)
        }

        if (lines.isNotEmpty()) {
            Text(
                "Si tout est « aucune donnée » : vérifie que le partage est activé dans " +
                    "Garmin Connect (Plus > Paramètres > Health Connect), puis synchronise la montre et relis.",
                fontSize = 14.sp
            )
        }

        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Retour")
        }
    }
}

// Écran « pourquoi ces autorisations » exigé par Health Connect
// (lien politique de confidentialité de l'écran d'autorisations).
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Test Health Connect — Muscu Tracker",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Cet écran de test lit, uniquement sur ton téléphone et avec ton autorisation, " +
                            "les données que Garmin Connect partage dans Health Connect : pas, fréquence " +
                            "cardiaque, sommeil, calories, distance, dénivelé, poids et séances. " +
                            "Rien n'est écrit, rien n'est envoyé sur internet. Tu peux retirer " +
                            "l'autorisation à tout moment dans les réglages Health Connect.",
                        fontSize = 16.sp
                    )
                    Button(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Fermer")
                    }
                }
            }
        }
    }
}

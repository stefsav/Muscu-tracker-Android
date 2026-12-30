package com.stefsav.muscutracker

// Santé Garmin — intégration Health Connect définitive (lecture seule).
// Remplace l'écran de test du 2026-12-30 : même fichier, même fonction
// HealthConnectTestScreen, donc MainActivity n'a pas à changer
// (seul le libellé du menu peut passer de « Test Health Connect »
// à « Santé Garmin »).
//
// On ne lit que les données écrites par Garmin Connect
// (com.garmin.android.apps.connectmobile) pour éviter les doublons
// Health Sync / Google Fit / Fitbit vus pendant le test.
// Exception : le poids, que Garmin n'écrit pas chez Stephane, est lu
// quelle que soit la source, avec la source indiquée en clair.
// Aucune écriture, aucun envoi réseau / Firebase.
// Pas de Body Battery / VFC / stress : Garmin ne les écrit pas dans
// Health Connect. Mise à jour à la synchro montre -> Garmin Connect,
// pas en continu.

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import java.util.Locale
import kotlinx.coroutines.launch

private const val GARMIN_PACKAGE = "com.garmin.android.apps.connectmobile"

// Design de l'app : police Vaseline (R.font.vaseline_extra) et
// couleurs exactes de MainActivity, rendues internal pour être
// partagées entre fichiers du même module.
private val SanteCream = CreamSurface
private val SanteGold = GoldPill
private val SanteInk = InkBlack
private val SanteWhite = WhiteText
private val SanteInner = CrimsonInner
private val SanteGreen = ActionGreen

// Mêmes 8 autorisations que le test : déjà accordées, rien à redemander.
private val healthConnectPermissions: Set<String> = setOf(
    HealthPermission.getReadPermission(StepsRecord::class),
    HealthPermission.getReadPermission(HeartRateRecord::class),
    HealthPermission.getReadPermission(SleepSessionRecord::class),
    HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
    HealthPermission.getReadPermission(DistanceRecord::class),
    HealthPermission.getReadPermission(ElevationGainedRecord::class),
    HealthPermission.getReadPermission(WeightRecord::class),
    HealthPermission.getReadPermission(ExerciseSessionRecord::class)
)

private data class SanteRow(val label: String, val value: String, val detail: String? = null)

private data class SanteSection(val title: String, val rows: List<SanteRow>)

private data class SanteSnapshot(
    val sections: List<SanteSection> = emptyList(),
    val lastGarminLabel: String? = null,
    val hasAnyGarminData: Boolean = false
)

private fun santeFmtTime(instant: Instant): String =
    DateTimeFormatter.ofPattern("dd/MM HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(instant)

private fun santeFmtHour(instant: Instant): String =
    DateTimeFormatter.ofPattern("HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(instant)

private fun santeFmtDuration(duration: Duration): String {
    val h = duration.toHours()
    val m = duration.toMinutes() % 60
    return if (h > 0) "${h} h ${m} min" else "${m} min"
}

// Nom lisible de la source du poids (jamais le nom de package).
private fun friendlySource(packageName: String): String = when {
    packageName == GARMIN_PACKAGE -> "Garmin"
    packageName.contains("appyhapps", ignoreCase = true) -> "Health Sync"
    packageName.contains("fitbit", ignoreCase = true) -> "Fitbit"
    packageName.contains("google", ignoreCase = true) -> "Google Fit"
    packageName.contains("samsung", ignoreCase = true) -> "Samsung Health"
    else -> "autre application"
}

private suspend fun readSanteGarmin(
    client: HealthConnectClient,
    granted: Set<String>
): SanteSnapshot {
    val zone = ZoneId.systemDefault()
    val now = Instant.now()
    val startOfToday = LocalDate.now(zone).atStartOfDay(zone).toInstant()
    fun has(permission: String) = granted.contains(permission)

    var lastGarmin: Instant? = null
    // Jamais d'heure future : les enregistrements d'intervalle
    // (calories du jour 00:00 -> 23:59, pas, distance) ne sont pas
    // notés ici, leur fin est la fin de journée, pas une mesure.
    // Seuls les instants réels comptent : fin de sommeil, dernier
    // échantillon FC, fin de séance Garmin, poids Garmin.
    fun noteGarmin(instant: Instant?) {
        val capped = instant?.let { if (it.isAfter(now)) now else it }
        if (capped != null && (lastGarmin == null || capped.isAfter(lastGarmin))) {
            lastGarmin = capped
        }
    }

    val recuperation = mutableListOf<SanteRow>()
    val aujourdHui = mutableListOf<SanteRow>()
    val poids = mutableListOf<SanteRow>()

    // Sommeil : dernière nuit Garmin sur 36 h, avec répartition des phases.
    if (has(HealthPermission.getReadPermission(SleepSessionRecord::class))) {
        runCatching {
            val last = client.readRecords(
                ReadRecordsRequest(
                    SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(now.minus(Duration.ofHours(36)), now),
                    ascendingOrder = false
                )
            ).records
                .filter { it.metadata.dataOrigin.packageName == GARMIN_PACKAGE }
                .firstOrNull()
            if (last == null) {
                recuperation += SanteRow("😴 Sommeil", "aucune donnée Garmin")
            } else {
                // Types de phases Health Connect : 1/7 éveillé, 4 léger, 5 profond, 6 paradoxal.
                fun phaseMinutes(vararg types: Int): Long = last.stages
                    .filter { it.stage in types }
                    .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
                val detailParts = mutableListOf<String>()
                val profond = phaseMinutes(5)
                val paradoxal = phaseMinutes(6)
                val leger = phaseMinutes(4)
                val eveille = phaseMinutes(1, 7)
                if (profond > 0) detailParts += "profond ${santeFmtDuration(Duration.ofMinutes(profond))}"
                if (paradoxal > 0) detailParts += "paradoxal ${santeFmtDuration(Duration.ofMinutes(paradoxal))}"
                if (leger > 0) detailParts += "léger ${santeFmtDuration(Duration.ofMinutes(leger))}"
                if (eveille > 0) detailParts += "éveillé ${santeFmtDuration(Duration.ofMinutes(eveille))}"
                recuperation += SanteRow(
                    "😴 Sommeil",
                    santeFmtDuration(Duration.between(last.startTime, last.endTime)),
                    "${santeFmtHour(last.startTime)} → ${santeFmtHour(last.endTime)}" +
                        if (detailParts.isEmpty()) "" else " • " + detailParts.joinToString(" • ")
                )
                noteGarmin(last.endTime)
            }
        }.onFailure { recuperation += SanteRow("😴 Sommeil", "lecture impossible") }
    }

    // Fréquence cardiaque du jour (Garmin uniquement) : dernier / min / max.
    if (has(HealthPermission.getReadPermission(HeartRateRecord::class))) {
        runCatching {
            val garminRecords = mutableListOf<HeartRateRecord>()
            var pageToken: String? = null
            do {
                val response = client.readRecords(
                    ReadRecordsRequest(
                        HeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startOfToday, now),
                        pageSize = 5000,
                        pageToken = pageToken
                    )
                )
                garminRecords += response.records
                    .filter { it.metadata.dataOrigin.packageName == GARMIN_PACKAGE }
                pageToken = response.pageToken
            } while (!pageToken.isNullOrEmpty())
            val samples = garminRecords.flatMap { it.samples }
                .filter { !it.time.isAfter(now) }
            if (samples.isEmpty()) {
                recuperation += SanteRow("❤️ Fréquence cardiaque", "aucune donnée Garmin aujourd'hui")
            } else {
                val last = samples.maxByOrNull { it.time }
                recuperation += SanteRow(
                    "❤️ Fréquence cardiaque",
                    "${last?.beatsPerMinute} bpm",
                    "dernier à ${last?.time?.let { santeFmtHour(it) }} • " +
                        "min ${samples.minOf { it.beatsPerMinute }} • max ${samples.maxOf { it.beatsPerMinute }}"
                )
                noteGarmin(last?.time)
            }
        }.onFailure { recuperation += SanteRow("❤️ Fréquence cardiaque", "lecture impossible") }
    }

    // Pas du jour (Garmin uniquement).
    if (has(HealthPermission.getReadPermission(StepsRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records.filter { it.metadata.dataOrigin.packageName == GARMIN_PACKAGE }
            if (records.isEmpty()) {
                aujourdHui += SanteRow("👟 Pas", "aucune donnée Garmin aujourd'hui")
            } else {
                aujourdHui += SanteRow("👟 Pas", "${records.sumOf { it.count }}")
            }
        }.onFailure { aujourdHui += SanteRow("👟 Pas", "lecture impossible") }
    }

    // Calories totales du jour (Garmin uniquement).
    if (has(HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    TotalCaloriesBurnedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records.filter { it.metadata.dataOrigin.packageName == GARMIN_PACKAGE }
            if (records.isEmpty()) {
                aujourdHui += SanteRow("🔥 Calories totales", "aucune donnée Garmin aujourd'hui")
            } else {
                val total = records.sumOf { it.energy.inKilocalories }
                aujourdHui += SanteRow("🔥 Calories totales", "${total.toInt()} kcal")
            }
        }.onFailure { aujourdHui += SanteRow("🔥 Calories totales", "lecture impossible") }
    }

    // Distance du jour (Garmin uniquement), affichée seulement si présente.
    if (has(HealthPermission.getReadPermission(DistanceRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    DistanceRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records.filter { it.metadata.dataOrigin.packageName == GARMIN_PACKAGE }
            val meters = records.sumOf { it.distance.inMeters }
            if (meters > 0) {
                aujourdHui += SanteRow("📏 Distance", "${String.format(Locale.FRANCE, "%.2f", meters / 1000.0)} km")
            }
        }
    }

    // Dénivelé du jour (Garmin uniquement), affiché seulement si présent.
    if (has(HealthPermission.getReadPermission(ElevationGainedRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    ElevationGainedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records.filter { it.metadata.dataOrigin.packageName == GARMIN_PACKAGE }
            val meters = records.sumOf { it.elevation.inMeters }
            if (meters > 0) {
                aujourdHui += SanteRow("⛰️ Dénivelé", "${meters.toInt()} m")
            }
        }
    }

    // Séances du jour (Garmin uniquement), affichées seulement si présentes.
    if (has(HealthPermission.getReadPermission(ExerciseSessionRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    ExerciseSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now),
                    ascendingOrder = true
                )
            ).records.filter { it.metadata.dataOrigin.packageName == GARMIN_PACKAGE }
            records.forEach { session ->
                val title = session.title?.takeIf { it.isNotBlank() } ?: "Séance Garmin"
                aujourdHui += SanteRow(
                    "🏃 $title",
                    santeFmtDuration(Duration.between(session.startTime, session.endTime)),
                    "à ${santeFmtHour(session.startTime)}"
                )
                noteGarmin(session.endTime)
            }
        }
    }

    // Dernier poids sur 30 jours, quelle que soit la source (indiquée).
    if (has(HealthPermission.getReadPermission(WeightRecord::class))) {
        runCatching {
            val last = client.readRecords(
                ReadRecordsRequest(
                    WeightRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(now.minus(Duration.ofDays(30)), now),
                    ascendingOrder = false
                )
            ).records.firstOrNull()
            if (last == null) {
                poids += SanteRow("⚖️ Poids", "aucune donnée sur 30 jours")
            } else {
                poids += SanteRow(
                    "⚖️ Poids",
                    "${String.format(Locale.FRANCE, "%.1f", last.weight.inKilograms)} kg",
                    "le ${santeFmtTime(last.time)} • via ${friendlySource(last.metadata.dataOrigin.packageName)}"
                )
                if (last.metadata.dataOrigin.packageName == GARMIN_PACKAGE) noteGarmin(last.time)
            }
        }.onFailure { poids += SanteRow("⚖️ Poids", "lecture impossible") }
    }

    val sections = mutableListOf<SanteSection>()
    if (recuperation.isNotEmpty()) sections += SanteSection("Récupération", recuperation)
    if (aujourdHui.isNotEmpty()) sections += SanteSection("Aujourd'hui", aujourdHui)
    if (poids.isNotEmpty()) sections += SanteSection("Poids", poids)

    return SanteSnapshot(
        sections = sections,
        lastGarminLabel = lastGarmin?.let { santeFmtTime(it) },
        hasAnyGarminData = lastGarmin != null
    )
}

@Composable
private fun SanteSectionCard(section: SanteSection) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = SanteCream,
        border = BorderStroke(3.dp, SanteInk)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = SanteGold,
                border = BorderStroke(2.dp, SanteInk)
            ) {
                Text(
                    section.title.uppercase(Locale.FRANCE),
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                        color = SanteInk
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                )
            }
            section.rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = SanteInk.copy(alpha = 0.2f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            row.label,
                            style = TextStyle(
                                fontFamily = VaselineFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 20.sp,
                                color = SanteInk
                            )
                        )
                        if (row.detail != null) {
                            Text(
                                row.detail,
                                style = TextStyle(
                                    fontFamily = VaselineFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    lineHeight = 19.sp,
                                    color = SanteInk.copy(alpha = 0.78f)
                                )
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SanteInner,
                        border = BorderStroke(2.5.dp, SanteInk)
                    ) {
                        Text(
                            row.value,
                            style = TextStyle(
                                fontFamily = VaselineFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 21.sp,
                                color = SanteGold,
                                textAlign = TextAlign.Center
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

// Même nom et même signature que l'écran de test : MainActivity inchangé
// côté route (seul le libellé du menu devient « Santé Garmin »).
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
    var snapshot by remember { mutableStateOf(SanteSnapshot()) }
    var status by remember { mutableStateOf<String?>("Vérification des autorisations…") }

    fun refresh() {
        val c = client ?: return
        scope.launch {
            runCatching {
                val current = c.permissionController.getGrantedPermissions()
                granted = current
                snapshot = readSanteGarmin(c, current)
                status = when {
                    !current.containsAll(healthConnectPermissions) ->
                        "Certaines autorisations manquent : touche le bouton ci-dessous " +
                            "pour les accorder et voir toutes tes données Garmin ici."
                    !snapshot.hasAnyGarminData ->
                        "Aucune donnée Garmin pour l'instant. Vérifie que le partage est " +
                            "activé dans Garmin Connect (Plus > Paramètres > Health Connect), " +
                            "synchronise ta montre, puis relis les données."
                    else -> null
                }
            }.onFailure {
                status = "Erreur Health Connect : ${it.message}"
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
        if (client != null) {
            refresh()
        } else {
            status = when (sdkStatus) {
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                    "Health Connect doit être mis à jour sur ce téléphone."
                else -> "Health Connect indisponible sur ce téléphone."
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Santé Garmin",
            style = TextStyle(
                fontFamily = VaselineFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 28.sp,
                color = SanteWhite
            )
        )
        Text(
            "Ton sommeil, ta fréquence cardiaque et ton activité du jour, " +
                "lus sur le téléphone depuis les données que ta montre partage. " +
                "Lecture seule, rien n'est envoyé.",
            style = TextStyle(
                fontFamily = VaselineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                color = SanteCream
            )
        )

        status?.let {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SanteCream,
                border = BorderStroke(2.5.dp, SanteInk),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    it,
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        color = SanteInk
                    ),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        snapshot.sections.forEach { section ->
            SanteSectionCard(section)
        }

        if (snapshot.lastGarminLabel != null) {
            Text(
                "Dernière donnée Garmin : ${snapshot.lastGarminLabel} " +
                    "(mise à jour quand la montre synchronise avec Garmin Connect).",
                style = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    color = SanteCream
                )
            )
        }

        if (client != null && !granted.containsAll(healthConnectPermissions)) {
            VaselineButton(
                "Demander les autorisations",
                { requestPermissions.launch(healthConnectPermissions) },
                Modifier.fillMaxWidth().height(58.dp),
                SanteGold,
                SanteInk,
                20
            )
        } else if (client != null) {
            VaselineButton(
                "Relire les données",
                { refresh() },
                Modifier.fillMaxWidth().height(58.dp),
                SanteGold,
                SanteInk,
                20
            )
        }

        VaselineButton(
            "Retour",
            onBack,
            Modifier.fillMaxWidth().height(54.dp),
            SanteCream,
            SanteInk,
            20
        )
    }
}

// Écran « pourquoi ces autorisations » exigé par Health Connect
// (lien politique de confidentialité de l'écran d'autorisations).
// Même nom de classe que pendant le test : le manifest n'a pas à changer.
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(SanteCream)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Santé Garmin — Muscu Tracker",
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 24.sp,
                            color = SanteInk
                        )
                    )
                    Text(
                        "Muscu Tracker lit, uniquement sur ton téléphone et avec ton " +
                            "autorisation, les données que Garmin Connect partage dans " +
                            "Health Connect : sommeil, fréquence cardiaque, pas, calories, " +
                            "distance, dénivelé, poids et séances. Rien n'est écrit, rien " +
                            "n'est envoyé sur internet. Tu peux retirer l'autorisation à " +
                            "tout moment dans les réglages Health Connect.",
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            color = SanteInk
                        )
                    )
                    VaselineButton(
                        "Fermer",
                        { finish() },
                        Modifier.fillMaxWidth().height(54.dp),
                        SanteGold,
                        SanteInk,
                        20
                    )
                }
            }
        }
    }
}

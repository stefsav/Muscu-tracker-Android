package com.stefsav.muscutracker

// Page « Aliments » — suivi simple calories + macros, demandé le
// 2026-12-30, refondue le même jour en 3 onglets : Alimentation
// (4 repas comme Cockpit), Hydratation selon le croquis de
// Stephane (pilule totale, 3 colonnes bouteille/tasse/mug,
// grosses quantités en pilules verticales, un seul écran)
// et Paramètres (tous les réglages regroupés, hors de la page).
// Tout est local (SharedPreferences) : aucun envoi
// Firebase. Trois appels réseau seulement, à la demande :
//  - Open Food Facts pour un code-barres (scan ou saisie manuelle)
//    et pour la recherche par nom de l'aliment
//  - Gemini (photo de l'assiette) avec la clé personnelle de
//    Stephane, collée dans les réglages de la page et stockée
//    uniquement sur le téléphone (jamais dans le code ni les logs).
//  - Sa base Ref_Micro (Sheet Cockpit) via l'adresse Apps Script
//    collée elle aussi dans les réglages, jamais dans le code :
//    seule la clé Ref_Micro de la réponse est lue, le reste est
//    ignoré, et la base est gardée en cache local pour chercher
//    hors-ligne.
// Ciqual (produits bruts et courants) est embarqué dans l'APK :
// assets/ciqual_mini.json, table ANSES 2025 complète, chargé
// localement et indexé en mémoire pour une recherche instantanée,
// sans aucun appel réseau. Open Food Facts reste la source des
// produits industriels et de marque.
// Besoin du jour : calories totales Garmin lues dans Health Connect
// (filtre source Garmin, comme Santé Garmin). La dépense monte au
// fil de la journée : l'objectif du matin est provisoire.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.text.Normalizer
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val ALIM_PREFS = "muscu_aliments"
private const val ALIM_GARMIN_PACKAGE = "com.garmin.android.apps.connectmobile"
// Photo assiette : modèle rapide vérifié dans la doc officielle
// ai.google.dev le 2026-12-30. gemini-3.5-flash-lite est stable,
// présenté comme le plus rapide de la gamme 3.5, vision comprise,
// et accepte thinkingLevel "minimal" (son niveau par défaut).
// Repli unique si le modèle est refusé (404/400 modèle) :
// gemini-3.6-flash, stable lui aussi et compatible "minimal".
// L'ancien gemini-3.8-flash réfléchissait au niveau medium par
// défaut et refusait "minimal" : d'où les lenteurs/timeouts.
private const val GEMINI_MODEL = "gemini-3.5-flash-lite"
private const val GEMINI_MODEL_FALLBACK = "gemini-3.6-flash"

// ---------- Modèle de données local ----------

private data class FoodEntry(
    val id: Long,
    val name: String,
    val grams: Double,
    val kcal100: Double,
    val prot100: Double,
    val gluc100: Double,
    val lip100: Double,
    val source: String,
    // Repas : petit_dejeuner / dejeuner / en_cas / diner.
    val meal: String = "en_cas"
) {
    val kcal: Double get() = kcal100 * grams / 100.0
    val prot: Double get() = prot100 * grams / 100.0
    val gluc: Double get() = gluc100 * grams / 100.0
    val lip: Double get() = lip100 * grams / 100.0

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("grams", grams)
        .put("kcal100", kcal100).put("prot100", prot100)
        .put("gluc100", gluc100).put("lip100", lip100)
        .put("source", source).put("meal", meal)

    companion object {
        fun fromJson(o: JSONObject): FoodEntry = FoodEntry(
            id = o.optLong("id", System.currentTimeMillis()),
            name = o.optString("name", "Aliment"),
            grams = o.optDouble("grams", 100.0),
            kcal100 = o.optDouble("kcal100", 0.0),
            prot100 = o.optDouble("prot100", 0.0),
            gluc100 = o.optDouble("gluc100", 0.0),
            lip100 = o.optDouble("lip100", 0.0),
            source = o.optString("source", "manuel"),
            // Migration douce : les anciens aliments sans repas sont
            // classés selon l'heure de saisie (id = horodatage),
            // sinon en En-cas. Rien n'est perdu.
            meal = o.optString("meal", "").ifBlank {
                mealForHour(
                    runCatching {
                        Instant.ofEpochMilli(o.optLong("id", 0L))
                            .atZone(ZoneId.systemDefault()).hour
                    }.getOrDefault(-1)
                )
            }
        )
    }
}

private data class DrinkEntry(val type: String, val ml: Int, val timeLabel: String) {
    fun toJson(): JSONObject =
        JSONObject().put("type", type).put("ml", ml).put("time", timeLabel)

    companion object {
        fun fromJson(o: JSONObject): DrinkEntry = DrinkEntry(
            o.optString("type", "Eau"), o.optInt("ml", 0), o.optString("time", "")
        )
    }
}

// Aliment en cours de saisie / correction (manuel, code-barres, photo).
private data class FoodDraft(
    var name: String = "",
    var grams: String = "100",
    var kcal100: String = "",
    var prot100: String = "",
    var gluc100: String = "",
    var lip100: String = "",
    var source: String = "manuel"
)

private fun parseNum(text: String): Double =
    text.trim().replace(',', '.').toDoubleOrNull() ?: 0.0

// Aliment de la base Ref_Micro de Stephane (macros seulement ici).
private data class RefMicroFood(
    val cle: String,
    val nom: String,
    val kcal100: Double,
    val prot100: Double,
    val gluc100: Double,
    val lip100: Double
) {
    fun toJson(): JSONObject = JSONObject()
        .put("cle", cle).put("nom", nom)
        .put("kcal100", kcal100).put("prot100", prot100)
        .put("gluc100", gluc100).put("lip100", lip100)

    companion object {
        fun fromJson(o: JSONObject): RefMicroFood = RefMicroFood(
            cle = o.optString("cle", ""),
            nom = o.optString("nom", "Aliment"),
            kcal100 = o.optDouble("kcal100", 0.0),
            prot100 = o.optDouble("prot100", 0.0),
            gluc100 = o.optDouble("gluc100", 0.0),
            lip100 = o.optDouble("lip100", 0.0)
        )
    }
}

// Aliment Ciqual embarqué (produits bruts et courants).
// Source : Anses, Table de composition nutritionnelle des
// aliments Ciqual 2025, Licence Ouverte Etalab 2.0.
// Valeurs pour 100 g ; null = non renseigné dans la table
// (jamais remplacé par un zéro inventé dans le fichier).
private data class CiqualFood(
    val code: String,
    val nom: String,
    val kcal100: Double?,
    val prot100: Double?,
    val gluc100: Double?,
    val lip100: Double?,
    val sucres100: Double?,
    val fibres100: Double?,
    val ags100: Double?,
    // Nom normalisé précalculé au chargement : recherche instantanée.
    val nomNormalise: String = normalizeSearch(nom)
)

// Minuscules sans accents, pour chercher « pate » et trouver « Pâtes ».
private fun normalizeSearch(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.FRANCE), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

private fun fmtNum(value: Double, decimals: Int = 0): String =
    String.format(Locale.FRANCE, "%.${decimals}f", value)

private fun todayKey(): String = LocalDate.now().toString()

// Les 4 repas, même principe et mêmes parts indicatives que Cockpit.
private val ALIM_MEALS = listOf(
    Triple("petit_dejeuner", "Petit-déjeuner", 0.25),
    Triple("dejeuner", "Déjeuner", 0.35),
    Triple("diner", "Dîner", 0.30),
    Triple("en_cas", "En-cas", 0.10)
)


// ----- Consommation alcool, même principe que Cockpit -----
private data class AlcoolDrink(
    val label: String, val emoji: String,
    val kcal: Int, val grammes: Double
)

private val ALCOOL_DRINKS = listOf(
    AlcoolDrink("Vin rouge", "🍷", 100, 12.3),
    AlcoolDrink("Vin blanc", "🥂", 95, 11.8),
    AlcoolDrink("Vin rosé", "🍷", 100, 12.3),
    AlcoolDrink("Demi-bière", "🍺", 110, 9.9),
    AlcoolDrink("Desperados", "🍺", 190, 15.4),
    AlcoolDrink("Spritz", "🍹", 160, 13.0),
    AlcoolDrink("Champagne", "🍾", 90, 11.8),
    AlcoolDrink("Gin tonic", "🍸", 140, 12.6),
    AlcoolDrink("Digestif", "🥃", 100, 12.6)
)

private data class AlcoolEntry(val drinkIndex: Int, val epochMs: Long)

private fun mealLabel(meal: String): String =
    ALIM_MEALS.firstOrNull { it.first == meal }?.second ?: "En-cas"

private fun mealForHour(hour: Int): String = when (hour) {
    in 0..10 -> "petit_dejeuner"
    in 11..14 -> "dejeuner"
    in 15..18 -> "en_cas"
    in 19..23 -> "diner"
    else -> "en_cas"
}

private fun currentMeal(): String = mealForHour(LocalTime.now().hour)

// ---------- Persistance locale ----------

private class AlimentsStore(context: Context) {
    private val prefs = context.getSharedPreferences(ALIM_PREFS, Context.MODE_PRIVATE)

    var mode: String
        get() = prefs.getString("mode", "maintien") ?: "maintien"
        set(v) = prefs.edit().putString("mode", v).apply()

    var activityLevel: String
        get() = prefs.getString("activity_level", "sportif") ?: "sportif"
        set(v) = prefs.edit().putString("activity_level", v).apply()

    var manualGoalKcal: Int
        get() = prefs.getInt("manual_goal", 2148)
        set(v) = prefs.edit().putInt("manual_goal", v).apply()

    var manualWeightKg: Double
        get() = prefs.getFloat("manual_weight", 63f).toDouble()
        set(v) = prefs.edit().putFloat("manual_weight", v.toFloat()).apply()

    var hydrationBaseMl: Int
        get() = prefs.getInt("hydration_base_ml", 2500)
        set(v) = prefs.edit().putInt("hydration_base_ml", v).apply()

    var alcoolEntries: List<AlcoolEntry>
        get() {
            val raw = prefs.getString("alcool_entries", "[]") ?: "[]"
            return runCatching {
                val arr = JSONArray(raw)
                List(arr.length()) {
                    val o = arr.getJSONObject(it)
                    AlcoolEntry(o.optInt("d"), o.optLong("t"))
                }
            }.getOrDefault(emptyList())
        }
        set(v) {
            val arr = JSONArray()
            v.forEach {
                arr.put(JSONObject().put("d", it.drinkIndex).put("t", it.epochMs))
            }
            prefs.edit().putString("alcool_entries", arr.toString()).apply()
        }

    var geminiKey: String
        get() = prefs.getString("gemini_key", "") ?: ""
        set(v) = prefs.edit().putString("gemini_key", v.trim()).apply()

    // Adresse Apps Script de sa base Ref_Micro : collée par
    // Stephane dans les réglages, jamais dans le code (dépôt public).
    var refMicroUrl: String
        get() = prefs.getString("refmicro_url", "") ?: ""
        set(v) = prefs.edit().putString("refmicro_url", v.trim()).apply()

    var refMicroUpdatedAt: Long
        get() = prefs.getLong("refmicro_updated_at", 0L)
        set(v) = prefs.edit().putLong("refmicro_updated_at", v).apply()

    fun refMicroCache(): List<RefMicroFood> {
        val raw = prefs.getString("refmicro_cache", null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return List(arr.length()) { RefMicroFood.fromJson(arr.getJSONObject(it)) }
    }

    fun saveRefMicroCache(foods: List<RefMicroFood>) {
        val arr = JSONArray()
        foods.forEach { arr.put(it.toJson()) }
        prefs.edit()
            .putString("refmicro_cache", arr.toString())
            .putLong("refmicro_updated_at", System.currentTimeMillis())
            .apply()
    }

    fun clearRefMicro() {
        prefs.edit()
            .remove("refmicro_url")
            .remove("refmicro_cache")
            .remove("refmicro_updated_at")
            .apply()
    }

    fun journalFor(dateKey: String): MutableList<FoodEntry> {
        val raw = prefs.getString("journal_$dateKey", null) ?: return mutableListOf()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return mutableListOf()
        return MutableList(arr.length()) { FoodEntry.fromJson(arr.getJSONObject(it)) }
    }

    fun saveJournal(dateKey: String, entries: List<FoodEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("journal_$dateKey", arr.toString()).apply()
    }

    fun drinksFor(dateKey: String): MutableList<DrinkEntry> {
        val raw = prefs.getString("drinks_$dateKey", null) ?: return mutableListOf()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return mutableListOf()
        return MutableList(arr.length()) { DrinkEntry.fromJson(arr.getJSONObject(it)) }
    }

    fun saveDrinks(dateKey: String, drinks: List<DrinkEntry>) {
        val arr = JSONArray()
        drinks.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("drinks_$dateKey", arr.toString()).apply()
    }

    // Récents : derniers aliments utilisés, dédoublonnés par nom.
    fun recents(): List<FoodEntry> {
        val raw = prefs.getString("recents", null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return List(arr.length()) { FoodEntry.fromJson(arr.getJSONObject(it)) }
    }

    fun pushRecent(entry: FoodEntry) {
        val list = recents().filterNot {
            it.name.equals(entry.name, ignoreCase = true)
        }.toMutableList()
        list.add(0, entry)
        val arr = JSONArray()
        list.take(12).forEach { arr.put(it.toJson()) }
        prefs.edit().putString("recents", arr.toString()).apply()
    }
}

// ---------- Health Connect : dépense + poids ----------

private data class AlimHealth(
    val garminKcalToday: Double? = null,
    val kcalSource: String? = null,
    val weightKg: Double? = null,
    val weightSource: String? = null,
    val lastLabel: String? = null,
    val permissionsMissing: Boolean = false,
    val unavailable: Boolean = false
)

private val alimHealthPermissions: Set<String> = setOf(
    HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
    HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
    HealthPermission.getReadPermission(WeightRecord::class)
)

private suspend fun readAlimHealth(
    client: HealthConnectClient,
    context: Context
): AlimHealth {
    val granted = client.permissionController.getGrantedPermissions()
    val zone = ZoneId.systemDefault()
    val now = Instant.now()
    val startOfToday = LocalDate.now(zone).atStartOfDay(zone).toInstant()
    var kcal: Double? = null
    var kcalSource: String? = null
    var weight: Double? = null
    var weightSource: String? = null

    // Calories d'ACTIVITE uniquement (sans le metabolisme de base,
    // deja compte dans la base 2148) : ActiveCaloriesBurned d'abord.
    if (granted.contains(HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    ActiveCaloriesBurnedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records.filter { it.metadata.dataOrigin.packageName == ALIM_GARMIN_PACKAGE }
            if (records.isNotEmpty()) {
                kcal = records.sumOf { it.energy.inKilocalories }
                kcalSource = "actives, ${records.size} enreg."
            }
        }
    }
    if (kcal == null && granted.contains(HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    TotalCaloriesBurnedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records.filter { it.metadata.dataOrigin.packageName == ALIM_GARMIN_PACKAGE }
            if (records.isNotEmpty()) {
                // Garmin n'ecrit pas toujours les calories actives :
                // on retire la part de metabolisme de base contenue
                // dans le total (base 2148 kcal / 24 h, au prorata de
                // la duree de chaque enregistrement).
                // Métabolisme de base PERSONNEL (Mifflin-St Jeor
                // depuis le profil), pas la base fixe 2148 : avec
                // 2148/24 on retirait ~90 kcal/h et un run de
                // 530 kcal disparaissait entièrement.
                val sp = context.getSharedPreferences(
                    "muscu_tracker_prefs", Context.MODE_PRIVATE
                )
                val pAge = sp.getInt("profile_age_years", 0)
                val pHeight = sp.getFloat("profile_height_cm", 0f).toInt()
                val pWeight = sp.getFloat("profile_weight_kg", 63f).toDouble()
                val pMale = sp.getBoolean("profile_is_male", true)
                val bmr = if (pAge > 0 && pHeight > 0) {
                    10.0 * pWeight + 6.25 * pHeight - 5.0 * pAge +
                        if (pMale) 5.0 else -161.0
                } else 1400.0
                val basalPerHour = bmr / 24.0
                val brut = records.sumOf { it.energy.inKilocalories }
                val heuresDepuisMinuit =
                    Duration.between(startOfToday, now).toMinutes() / 60.0
                kcal = (brut - basalPerHour * heuresDepuisMinuit)
                    .coerceAtLeast(0.0)
                kcalSource = "totales corrigées, brut ${records.sumOf { it.energy.inKilocalories }.roundToInt()} kcal, ${records.size} enreg."
            }
        }
    }
    if (granted.contains(HealthPermission.getReadPermission(WeightRecord::class))) {
        runCatching {
            val last = client.readRecords(
                ReadRecordsRequest(
                    WeightRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(now.minus(Duration.ofDays(30)), now),
                    ascendingOrder = false
                )
            ).records.filter {
                it.metadata.dataOrigin.packageName == ALIM_GARMIN_PACKAGE
            }.firstOrNull()
            if (last != null) {
                weight = last.weight.inKilograms
                weightSource = when {
                    last.metadata.dataOrigin.packageName == ALIM_GARMIN_PACKAGE -> "Garmin"
                    last.metadata.dataOrigin.packageName.contains("appyhapps", true) -> "Health Sync"
                    else -> "autre application"
                }
            }
        }
    }
    return AlimHealth(
        garminKcalToday = kcal,
        kcalSource = kcalSource,
        weightKg = weight,
        weightSource = weightSource,
        lastLabel = DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(now),
        permissionsMissing = !granted.containsAll(alimHealthPermissions)
    )
}

// ---------- Réseau : Open Food Facts + Gemini ----------

private fun httpGetJson(url: String): JSONObject {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 20000
    conn.setRequestProperty("User-Agent", "MuscuTracker/1.0 (usage personnel)")
    conn.setRequestProperty("Accept", "application/json")
    try {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        return JSONObject(body)
    } finally {
        conn.disconnect()
    }
}

// Table Ciqual embarquée dans l'APK (assets/ciqual_mini.json).
// Chargement 100 % local, aucun réseau : les 3 484 aliments de
// la table ANSES 2025, indexés en mémoire à la première ouverture
// de l'onglet Ciqual.
private fun loadCiqualFoods(context: Context): List<CiqualFood> {
    val body = try {
        context.assets.open("ciqual_mini.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (e: Exception) {
        throw IllegalStateException(
            "Base Ciqual introuvable dans l'application : le fichier " +
                "ciqual_mini.json doit être dans app/src/main/assets/ " +
                "du dépôt, puis l'APK reconstruit."
        )
    }
    val root = runCatching { JSONObject(body) }.getOrElse {
        throw IllegalStateException(
            "Base Ciqual illisible dans l'application. Remplace " +
                "ciqual_mini.json dans app/src/main/assets/, puis " +
                "reconstruis l'APK."
        )
    }
    val arr = root.optJSONArray("aliments")
        ?: throw IllegalStateException(
            "Base Ciqual incomplète dans l'application (aucun aliment)."
        )
    fun num(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optDouble(key, Double.NaN)
        return if (value.isNaN() || value < 0) null else value
    }
    val foods = mutableListOf<CiqualFood>()
    for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val nom = obj.optString("nom", "").trim()
        if (nom.isBlank()) continue
        foods.add(
            CiqualFood(
                code = obj.optString("code", "").trim(),
                nom = nom,
                kcal100 = num(obj, "kcal"),
                prot100 = num(obj, "proteines"),
                gluc100 = num(obj, "glucides"),
                lip100 = num(obj, "lipides"),
                sucres100 = num(obj, "sucres"),
                fibres100 = num(obj, "fibres"),
                ags100 = num(obj, "ags")
            )
        )
    }
    if (foods.isEmpty()) {
        throw IllegalStateException(
            "Base Ciqual vide dans l'application. Remplace " +
                "ciqual_mini.json dans app/src/main/assets/."
        )
    }
    return foods
}

// Base Ref_Micro depuis l'adresse Apps Script collée par Stephane.
// On ne lit QUE la clé Ref_Micro (repli refMicro, comme Cockpit) :
// tout le reste de la réponse est ignoré, rien d'autre n'est
// stocké ni affiché. L'adresse n'est jamais écrite dans les logs.
private fun fetchRefMicroBase(url: String): List<RefMicroFood> {
    val cleanUrl = url.trim()
    if (!cleanUrl.startsWith("https://")) {
        throw IllegalStateException(
            "Adresse de base invalide : elle doit commencer par https://"
        )
    }
    val root = try {
        httpGetJson(cleanUrl)
    } catch (e: Exception) {
        throw IllegalStateException(
            "Base Ref_Micro injoignable (réseau ou adresse ?). " +
                "Vérifie l'adresse collée dans les réglages."
        )
    }
    val arr = root.optJSONArray("Ref_Micro") ?: root.optJSONArray("refMicro")
        ?: throw IllegalStateException(
            "Réponse sans base Ref_Micro. Vérifie que l'adresse est " +
                "bien celle du déploiement Apps Script de Cockpit."
        )
    fun num(obj: JSONObject, vararg keys: String): Double {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val parsed = obj.opt(k)?.toString()
                ?.replace(" ", "")?.replace(',', '.')?.trim()
                ?.toDoubleOrNull()
            if (parsed != null) return parsed
        }
        return 0.0
    }
    val byCle = linkedMapOf<String, RefMicroFood>()
    for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val nom = obj.optString("Nom", obj.optString("nom", "")).trim()
        val cle = obj.optString("Cle", obj.optString("cle", ""))
            .trim().lowercase(Locale.FRANCE)
            .ifBlank { normalizeSearch(nom) }
        if (nom.isBlank() || cle.isBlank()) continue
        byCle[cle] = RefMicroFood(
            cle = cle,
            nom = nom,
            kcal100 = num(obj, "Kcal_100g", "kcal_100g", "Kcal", "kcal"),
            prot100 = num(obj, "Proteines_100g", "proteines_100g", "Proteines", "proteines"),
            gluc100 = num(obj, "Glucides_100g", "glucides_100g", "Glucides", "glucides"),
            lip100 = num(obj, "Lipides_100g", "lipides_100g", "Lipides", "lipides")
        )
    }
    if (byCle.isEmpty()) {
        throw IllegalStateException(
            "Base Ref_Micro vide pour l'instant. Ajoute des aliments " +
                "dans Cockpit, puis rafraîchis ici."
        )
    }
    return byCle.values.sortedBy { normalizeSearch(it.nom) }
}

// Produit Open Food Facts par code-barres ; null si introuvable.
private fun fetchOpenFoodFacts(code: String): FoodDraft? {
    val clean = code.filter { it.isDigit() }
    if (clean.isEmpty()) return null
    val root = httpGetJson("https://world.openfoodfacts.org/api/v2/product/$clean.json")
    if (root.optInt("status", 0) != 1) return null
    val product = root.optJSONObject("product") ?: return null
    val nutriments = product.optJSONObject("nutriments") ?: JSONObject()
    fun num(key: String): String {
        val v = nutriments.optDouble(key, Double.NaN)
        return if (v.isNaN()) "" else fmtNum(v, 1).replace(',', '.')
    }
    val name = listOf(
        product.optString("product_name_fr"),
        product.optString("product_name"),
        product.optString("generic_name_fr")
    ).firstOrNull { it.isNotBlank() } ?: "Produit $clean"
    val brand = product.optString("brands").substringBefore(',').trim()
    return FoodDraft(
        name = if (brand.isNotBlank() && !name.contains(brand, true)) "$name ($brand)" else name,
        grams = "100",
        kcal100 = num("energy-kcal_100g"),
        prot100 = num("proteins_100g"),
        gluc100 = num("carbohydrates_100g"),
        lip100 = num("fat_100g"),
        source = "code-barres"
    )
}

// Recherche Open Food Facts par nom (même principe que Cockpit :
// cgi/search.pl, 10 résultats, champs limités). Lève une exception
// avec un message français en cas d'échec réseau ; liste vide si
// aucun produit ne correspond.
private fun searchOpenFoodFactsByName(query: String): List<FoodDraft> {
    val q = query.trim()
    if (q.length < 3) return emptyList()
    val encoded = URLEncoder.encode(q, "UTF-8")
    val root = try {
        httpGetJson(
            "https://world.openfoodfacts.org/cgi/search.pl" +
                "?search_terms=$encoded&search_simple=1&action=process" +
                "&json=1&page_size=10" +
                "&fields=code,product_name,product_name_fr,brands,nutriments"
        )
    } catch (e: Exception) {
        throw IllegalStateException(
            "Recherche Open Food Facts impossible (réseau ?). " +
                "Vérifie ta connexion, ou cherche dans ta base Ref_Micro."
        )
    }
    val products = root.optJSONArray("products") ?: return emptyList()
    val out = mutableListOf<FoodDraft>()
    for (i in 0 until products.length()) {
        val product = products.optJSONObject(i) ?: continue
        val name = listOf(
            product.optString("product_name_fr"),
            product.optString("product_name")
        ).firstOrNull { it.isNotBlank() }?.trim() ?: continue
        val nutriments = product.optJSONObject("nutriments") ?: JSONObject()
        fun num(key: String): String {
            val v = nutriments.optDouble(key, Double.NaN)
            return if (v.isNaN() || v < 0) "" else fmtNum(v, 1).replace(',', '.')
        }
        val brand = product.optString("brands").substringBefore(',').trim()
        out.add(
            FoodDraft(
                name = if (brand.isNotBlank() && !name.contains(brand, true)) {
                    "$name ($brand)"
                } else name,
                grams = "100",
                kcal100 = num("energy-kcal_100g"),
                prot100 = num("proteins_100g"),
                gluc100 = num("carbohydrates_100g"),
                lip100 = num("fat_100g"),
                source = "Open Food Facts"
            )
        )
    }
    return out
}

// Réduit l'image avant envoi : 768 px max, JPEG 70. Une assiette
// reste parfaitement reconnaissable, et l'envoi passe de plusieurs
// centaines de Ko (1024 px, qualité 80) à quelques dizaines de Ko.
private fun bitmapToJpegBase64(
    bitmap: Bitmap,
    maxSide: Int = 768,
    quality: Int = 70
): String {
    val longest = max(bitmap.width, bitmap.height)
    val scaled = if (longest > maxSide) {
        val ratio = maxSide.toFloat() / longest
        Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
            (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
            true
        )
    } else bitmap
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

// Décodage échantillonné : on lit d'abord les dimensions, puis on
// décode directement en taille réduite (inSampleSize). La photo
// pleine résolution du S24 Ultra n'est jamais décodée en mémoire.
// Orientation EXIF respectée (photo prise en portrait).
private fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? = runCatching {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 768) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return@runCatching null
    val orientation = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        else -> return@runCatching decoded
    }
    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
}.getOrNull()

// Photo de l'assiette -> liste d'aliments estimés (JSON strict).
// Modèle rapide + réflexion minimale + image allégée : quelques
// secondes en temps normal. En cas de timeout ou d'erreur 504,
// UNE relance automatique avec une image encore plus petite
// (512 px). Lève une exception avec un message français en cas
// d'échec ; onConnection permet au bouton Annuler de couper
// l'appel réseau en cours.
private fun analyzePlateWithGemini(
    apiKey: String,
    bitmap: Bitmap,
    onConnection: (HttpURLConnection?) -> Unit = {}
): List<FoodDraft> {
    val prompt = """
        Tu es un nutritionniste. Analyse la photo de cette assiette et estime
        chaque aliment visible. Réponds UNIQUEMENT avec un objet JSON valide,
        sans texte autour, au format exact :
        {"aliments":[{"nom":"...","grammes":150,"kcal_100g":165,"proteines_100g":31,"glucides_100g":0,"lipides_100g":3.6}]}
        Règles : noms en français, grammes = quantité estimée dans l'assiette,
        valeurs nutritionnelles pour 100 g de l'aliment tel que servi
        (cuit). Si aucun aliment n'est identifiable, réponds {"aliments":[]}.
    """.trimIndent()

    // Base64 calculé une seule fois par taille d'image, réutilisé
    // pour le repli modèle éventuel.
    val image768 = bitmapToJpegBase64(bitmap, 768, 70)
    val image512 by lazy { bitmapToJpegBase64(bitmap, 512, 65) }

    fun callModel(model: String, imageBase64: String): Pair<Int, String> {
        val body = JSONObject()
            .put(
                "contents", JSONArray().put(
                    JSONObject().put(
                        "parts", JSONArray()
                            .put(JSONObject().put("text", prompt))
                            .put(
                                JSONObject().put(
                                    "inline_data", JSONObject()
                                        .put("mime_type", "image/jpeg")
                                        .put("data", imageBase64)
                                )
                            )
                    )
                )
            )
            .put(
                "generationConfig", JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("temperature", 0.2)
                    .put("maxOutputTokens", 1024)
                    // Réflexion quasi coupée : format REST officiel
                    // generationConfig.thinkingConfig.thinkingLevel.
                    .put(
                        "thinkingConfig", JSONObject()
                            .put("thinkingLevel", "minimal")
                    )
            )
        val conn = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        ).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 45000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        // Clé en en-tête uniquement, jamais dans l'URL ni les logs.
        conn.setRequestProperty("x-goog-api-key", apiKey)
        onConnection(conn)
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return code to (stream?.bufferedReader()?.readText().orEmpty())
        } finally {
            onConnection(null)
            conn.disconnect()
        }
    }

    fun callWithRetry(model: String): Pair<Int, String> {
        val first = try {
            callModel(model, image768)
        } catch (e: SocketTimeoutException) {
            // Relance unique, image plus petite.
            try {
                callModel(model, image512)
            } catch (e2: SocketTimeoutException) {
                throw IllegalStateException(
                    "L'analyse a pris trop de temps (délai dépassé), " +
                        "même après une relance avec une photo plus légère. " +
                        "Vérifie ta connexion et réessaie."
                )
            }
        }
        if (first.first == 504) {
            return try {
                callModel(model, image512)
            } catch (e: SocketTimeoutException) {
                throw IllegalStateException(
                    "L'analyse a pris trop de temps (délai dépassé), " +
                        "même après une relance avec une photo plus légère. " +
                        "Vérifie ta connexion et réessaie."
                )
            }
        }
        return first
    }

    var (code, responseBody) = try {
        callWithRetry(GEMINI_MODEL)
    } catch (e: UnknownHostException) {
        throw IllegalStateException(
            "Pas de connexion internet. Vérifie le Wi-Fi ou les " +
                "données mobiles, puis réessaie."
        )
    } catch (e: IOException) {
        // Inclut la coupure du bouton Annuler : l'écran vérifie
        // l'annulation avant d'afficher ce message.
        throw IllegalStateException(
            "Connexion interrompue pendant l'analyse. Réessaie."
        )
    }
    // Repli modèle uniquement si Google refuse le modèle rapide
    // (introuvable ou niveau de réflexion refusé), jamais dans le
    // cas normal : un seul appel suffit alors.
    val modelRefused = code == 404 ||
        (code == 400 && (responseBody.contains("thinking", true) ||
            responseBody.contains("model", true)))
    if (modelRefused) {
        val retry = try {
            callWithRetry(GEMINI_MODEL_FALLBACK)
        } catch (e: UnknownHostException) {
            throw IllegalStateException(
                "Pas de connexion internet. Vérifie le Wi-Fi ou les " +
                    "données mobiles, puis réessaie."
            )
        } catch (e: IOException) {
            throw IllegalStateException(
                "Connexion interrompue pendant l'analyse. Réessaie."
            )
        }
        code = retry.first
        responseBody = retry.second
    }
    when (code) {
        200 -> Unit
        400 -> throw IllegalStateException(
            if (responseBody.contains("API_KEY", true) ||
                responseBody.contains("api key", true)
            ) {
                "Clé Gemini refusée. Vérifie la clé collée dans l'onglet Paramètres."
            } else {
                "Gemini n'a pas accepté cette photo. Réessaie avec une " +
                    "photo de dessus, bien éclairée."
            }
        )
        401, 403 -> throw IllegalStateException(
            "Clé Gemini refusée. Vérifie la clé collée dans l'onglet Paramètres."
        )
        429 -> throw IllegalStateException(
            "Quota Gemini gratuit atteint pour le moment. Réessaie plus tard."
        )
        503, 504 -> throw IllegalStateException(
            "Gemini est saturé pour le moment (délai dépassé). " +
                "Réessaie dans une minute."
        )
        else -> throw IllegalStateException(
            "Gemini a répondu une erreur (code $code). Réessaie."
        )
    }

    val text = runCatching {
        JSONObject(responseBody)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
            .getJSONObject(0).getString("text")
    }.getOrNull() ?: throw IllegalStateException("Réponse Gemini illisible. Réessaie avec une photo plus nette.")

    // Le modèle peut entourer le JSON de ``` malgré la consigne.
    val jsonText = text.substringAfter('{', "").let { "{$it" }
        .substringBeforeLast('}', "") + "}"
    val aliments = runCatching { JSONObject(jsonText).optJSONArray("aliments") }
        .getOrNull() ?: throw IllegalStateException("Réponse Gemini illisible. Réessaie avec une photo plus nette.")

    return List(aliments.length()) { i ->
        val o = aliments.getJSONObject(i)
        FoodDraft(
            name = o.optString("nom", "Aliment"),
            grams = fmtNum(o.optDouble("grammes", 100.0)).replace(',', '.'),
            kcal100 = fmtNum(o.optDouble("kcal_100g", 0.0), 1).replace(',', '.'),
            prot100 = fmtNum(o.optDouble("proteines_100g", 0.0), 1).replace(',', '.'),
            gluc100 = fmtNum(o.optDouble("glucides_100g", 0.0), 1).replace(',', '.'),
            lip100 = fmtNum(o.optDouble("lipides_100g", 0.0), 1).replace(',', '.'),
            source = "photo"
        )
    }
}

// ---------- Composants design app ----------

@Composable
private fun AlimCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CreamSurface,
        border = BorderStroke(3.dp, InkBlack)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = GoldPill,
                border = BorderStroke(2.dp, InkBlack)
            ) {
                Text(
                    title.uppercase(Locale.FRANCE),
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                        color = InkBlack
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                )
            }
            content()
        }
    }
}

@Composable
private fun AlimText(
    text: String,
    size: Int = 16,
    color: Color = InkBlack,
    bold: Boolean = true,
    modifier: Modifier = Modifier
) {
    Text(
        text,
        modifier = modifier,
        style = TextStyle(
            fontFamily = VaselineFontFamily,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = size.sp,
            lineHeight = (size + 4).sp,
            color = color
        )
    )
}

@Composable
private fun AlimField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    numeric: Boolean = true,
    password: Boolean = false
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AlimText(label, 14)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(2.dp, InkBlack),
            modifier = Modifier.fillMaxWidth()
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                visualTransformation = if (password) PasswordVisualTransformation()
                else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text
                ),
                textStyle = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = InkBlack
                ),
                cursorBrush = SolidColor(InkBlack),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun AlimDraftForm(
    draft: FoodDraft,
    onChange: (FoodDraft) -> Unit,
    onValidate: () -> Unit,
    onCancel: () -> Unit,
    validateLabel: String = "Ajouter au journal"
) {
    val grams = parseNum(draft.grams)
    val kcal = parseNum(draft.kcal100) * grams / 100.0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AlimField("Nom de l'aliment", draft.name, { onChange(draft.copy(name = it)) }, numeric = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlimField("Grammes", draft.grams, { onChange(draft.copy(grams = it)) }, Modifier.weight(1f))
            AlimField("kcal / 100 g", draft.kcal100, { onChange(draft.copy(kcal100 = it)) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlimField("Protéines / 100 g", draft.prot100, { onChange(draft.copy(prot100 = it)) }, Modifier.weight(1f))
            AlimField("Glucides / 100 g", draft.gluc100, { onChange(draft.copy(gluc100 = it)) }, Modifier.weight(1f))
            AlimField("Lipides / 100 g", draft.lip100, { onChange(draft.copy(lip100 = it)) }, Modifier.weight(1f))
        }
        val notations = buildList {
            if (parseNum(draft.prot100) >= 10.0) add("💚 Bonne source de protéines")
            if (parseNum(draft.lip100) in 0.01..3.0) add("💚 Faible en matières grasses")
            if (parseNum(draft.kcal100) >= 400.0) add("❗ Très riche en calories")
            if (parseNum(draft.gluc100) >= 50.0) add("❗ Très riche en glucides")
        }
        if (notations.isNotEmpty()) {
            AlimText("Notation (pour 100 g) : " + notations.joinToString("  "), 14)
        }
        AlimText(
            "Pour ${fmtNum(grams)} g : ${fmtNum(kcal)} kcal • " +
                "P ${fmtNum(parseNum(draft.prot100) * grams / 100.0, 1)} g • " +
                "G ${fmtNum(parseNum(draft.gluc100) * grams / 100.0, 1)} g • " +
                "L ${fmtNum(parseNum(draft.lip100) * grams / 100.0, 1)} g",
            16
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VaselineButton(validateLabel, onValidate, Modifier.weight(1.4f), ActionGreen, WhiteText, 18)
            VaselineButton("Annuler", onCancel, Modifier.weight(1f), GoldPill, InkBlack, 18)
        }
    }
}

// ---------- Écran principal : 3 onglets ----------

// Petit badge d'état (configuré / non configuré, source…).
@Composable
private fun AlimBadge(text: String, ok: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (ok) ActionGreen else CreamMuted,
        border = BorderStroke(2.dp, InkBlack)
    ) {
        AlimText(
            text, 14,
            color = if (ok) WhiteText else InkBlack,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}


// Bouton pilule compact (hydratation / modes) : moins de hauteur que
// VaselineButton pour tenir sur un seul écran.
@Composable
private fun AlimCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = GoldPill,
    contentColor: Color = InkBlack,
    fontSize: Int = 14
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(2.dp, InkBlack),
        modifier = modifier.clickable { onClick() }
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = VaselineFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = fontSize.sp,
                color = contentColor,
                textAlign = TextAlign.Center
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
        )
    }
}

// Barre macro du résumé (esprit Cockpit) sur fond rouge.
@Composable
private fun AlimMacroBar(
    label: String,
    consumed: Double,
    target: Double,
    color: Color,
    modifier: Modifier = Modifier
) {
    val ratio = if (target > 0) (consumed / target).toFloat().coerceIn(0f, 1f) else 0f
    val over = target > 0 && consumed > target
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AlimText(label, 14, color = CreamSurface)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio)
                    .height(7.dp)
                    .background(if (over) ActionRed else color, RoundedCornerShape(999.dp))
            )
        }
        AlimText(
            "${fmtNum(consumed)} / ${fmtNum(target)} g",
            14,
            color = if (over) GoldPill else WhiteText
        )
    }
}

// Grande pilule verticale crème du croquis Hydratation : les
// quantités en très gros chiffres Vaseline, tappables, et un grand
// « + » en bas pour la quantité manuelle.
@Composable
private fun HydrationQuantityPill(
    quantities: List<Pair<Int, () -> Unit>>,
    onManual: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(236.dp),
        shape = RoundedCornerShape(54.dp),
        color = CreamSurface,
        border = BorderStroke(3.dp, InkBlack)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            quantities.forEach { (ml, onClick) ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clickable { onClick() },
                    contentAlignment = Alignment.Center
                ) {
                    AlimText("$ml", 31)
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = GoldPill,
                border = BorderStroke(2.5.dp, InkBlack),
                modifier = Modifier
                    .size(56.dp)
                    .clickable { onManual() }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AlimText("+", 38)
                }
            }
        }
    }
}

// Une colonne du croquis : badge, récipient réaliste qui se
// remplit, ml du jour, puis la pilule verticale des quantités.
@Composable
private fun HydrationDrinkColumn(
    title: String,
    totalMl: Int,
    countLabel: String,
    shapeType: String,
    fraction: Float,
    shapeWidth: Int,
    shapeHeight: Int,
    quantities: List<Pair<Int, () -> Unit>>,
    onManual: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = GoldPill,
            border = BorderStroke(2.dp, InkBlack)
        ) {
            AlimText(
                title, 14,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(146.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            DrinkShape(
                type = shapeType,
                fraction = fraction,
                modifier = Modifier.size(
                    width = shapeWidth.dp,
                    height = shapeHeight.dp
                )
            )
        }
        AlimText("$totalMl ml", 20)
        AlimText(countLabel, 12)
        HydrationQuantityPill(
            quantities = quantities,
            onManual = onManual,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// Contenant dessiné qui se remplit, formes réalistes inspirées des
// silhouettes fournies : bouteille élancée à col/épaules/bouchon,
// tasse arrondie sur soucoupe, petite tasse expresso, mug cylindrique
// à anse épaisse. Liquide coloré clippé dans la forme, surface
// elliptique, reflets. fraction 0..1 = niveau.
@Composable
private fun DrinkShape(type: String, fraction: Float, modifier: Modifier = Modifier) {
    val level = fraction.coerceIn(0f, 1f)
    val liquid = when (type) {
        "Eau" -> Color(0xFF2E9BD6)
        "Café" -> Color(0xFF7A4A21)
        "Expresso" -> Color(0xFF3E2412)
        // Infusion : vert, annotation du croquis de Stephane.
        else -> Color(0xFF2E9E4F)
    }
    val liquidLight = when (type) {
        "Eau" -> Color(0xFF8FD3F2)
        "Café" -> Color(0xFFB07A45)
        "Expresso" -> Color(0xFF7A4A21)
        else -> Color(0xFF7ED491)
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (minOf(w, h) * 0.045f).coerceIn(3.5f, 7f)

        fun liquidPath(left: Float, right: Float, topY: Float, bottomY: Float): Path {
            val wave = h * 0.012f
            return Path().apply {
                moveTo(left, topY)
                quadraticTo(
                    left + (right - left) * 0.25f, topY - wave,
                    left + (right - left) * 0.50f, topY
                )
                quadraticTo(
                    left + (right - left) * 0.75f, topY + wave,
                    right, topY
                )
                lineTo(right, bottomY)
                lineTo(left, bottomY)
                close()
            }
        }

        when (type) {
            "Eau" -> {
                // Bouteille élancée : bouchon, col, épaules, corps.
                val body = Path().apply {
                    moveTo(w * 0.395f, h * 0.115f)
                    lineTo(w * 0.395f, h * 0.245f)
                    cubicTo(
                        w * 0.395f, h * 0.315f,
                        w * 0.205f, h * 0.345f,
                        w * 0.205f, h * 0.465f
                    )
                    lineTo(w * 0.205f, h * 0.935f)
                    quadraticTo(w * 0.205f, h * 0.985f, w * 0.285f, h * 0.985f)
                    lineTo(w * 0.715f, h * 0.985f)
                    quadraticTo(w * 0.795f, h * 0.985f, w * 0.795f, h * 0.935f)
                    lineTo(w * 0.795f, h * 0.465f)
                    cubicTo(
                        w * 0.795f, h * 0.345f,
                        w * 0.605f, h * 0.315f,
                        w * 0.605f, h * 0.245f
                    )
                    lineTo(w * 0.605f, h * 0.115f)
                    close()
                }
                drawPath(body, Color.White.copy(alpha = 0.92f))
                if (level > 0f) {
                    val fillTop = h * 0.975f - (h * 0.975f - h * 0.17f) * level
                    clipPath(body) {
                        drawPath(
                            liquidPath(w * 0.16f, w * 0.84f, fillTop, h * 1.0f),
                            liquid
                        )
                        drawOval(
                            color = liquidLight,
                            topLeft = Offset(w * 0.24f, fillTop - h * 0.016f),
                            size = Size(w * 0.52f, h * 0.032f)
                        )
                        // Reflet vertical dans le liquide.
                        drawLine(
                            Color.White.copy(alpha = 0.38f),
                            Offset(w * 0.315f, max(fillTop + h * 0.05f, h * 0.48f)),
                            Offset(w * 0.315f, h * 0.90f),
                            strokeWidth = w * 0.055f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                drawPath(body, InkBlack, style = Stroke(stroke))
                // Anneau du col + bouchon strié.
                drawLine(
                    InkBlack, Offset(w * 0.375f, h * 0.125f),
                    Offset(w * 0.625f, h * 0.125f), stroke
                )
                drawRoundRect(
                    color = GoldPill,
                    topLeft = Offset(w * 0.355f, h * 0.018f),
                    size = Size(w * 0.29f, h * 0.085f),
                    cornerRadius = CornerRadius(7f, 7f)
                )
                drawRoundRect(
                    color = InkBlack,
                    topLeft = Offset(w * 0.355f, h * 0.018f),
                    size = Size(w * 0.29f, h * 0.085f),
                    cornerRadius = CornerRadius(7f, 7f),
                    style = Stroke(stroke)
                )
                listOf(0.425f, 0.50f, 0.575f).forEach { x ->
                    drawLine(
                        InkBlack.copy(alpha = 0.55f),
                        Offset(w * x, h * 0.032f), Offset(w * x, h * 0.09f),
                        stroke * 0.55f
                    )
                }
            }
            "Café", "Expresso" -> {
                // Tasse arrondie, ouverture elliptique, anse, soucoupe.
                val cupLeft = w * 0.08f
                val cupRight = w * 0.72f
                val cupTop = h * 0.18f
                val cupBottom = h * 0.76f
                val body = Path().apply {
                    moveTo(cupLeft, cupTop)
                    cubicTo(
                        cupLeft + w * 0.015f, h * 0.48f,
                        w * 0.17f, h * 0.68f,
                        w * 0.27f, cupBottom
                    )
                    quadraticTo(w * 0.40f, h * 0.80f, w * 0.53f, cupBottom)
                    cubicTo(
                        w * 0.63f, h * 0.68f,
                        cupRight - w * 0.015f, h * 0.48f,
                        cupRight, cupTop
                    )
                    quadraticTo(w * 0.40f, h * 0.26f, cupLeft, cupTop)
                    close()
                }
                // Anse derrière le corps.
                val handle = Path().apply {
                    moveTo(cupRight - w * 0.03f, h * 0.30f)
                    cubicTo(
                        w * 0.94f, h * 0.30f,
                        w * 0.96f, h * 0.58f,
                        w * 0.64f, h * 0.64f
                    )
                }
                drawPath(handle, InkBlack, style = Stroke(stroke * 1.55f, cap = StrokeCap.Round))
                drawPath(body, Color.White.copy(alpha = 0.95f))
                if (level > 0f) {
                    val fillTop = cupBottom - (cupBottom - h * 0.24f) * level
                    clipPath(body) {
                        drawPath(
                            liquidPath(w * 0.03f, w * 0.78f, fillTop, h * 0.84f),
                            liquid
                        )
                        drawOval(
                            color = liquidLight,
                            topLeft = Offset(w * 0.15f, fillTop - h * 0.028f),
                            size = Size(w * 0.50f, h * 0.056f)
                        )
                        drawLine(
                            Color.White.copy(alpha = 0.30f),
                            Offset(w * 0.22f, max(fillTop + h * 0.06f, h * 0.42f)),
                            Offset(w * 0.27f, h * 0.68f),
                            strokeWidth = w * 0.045f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                drawPath(body, InkBlack, style = Stroke(stroke))
                // Ouverture elliptique.
                drawOval(
                    color = if (level > 0.92f) liquid else CreamSurface,
                    topLeft = Offset(cupLeft, cupTop - h * 0.045f),
                    size = Size(cupRight - cupLeft, h * 0.09f)
                )
                drawOval(
                    color = InkBlack,
                    topLeft = Offset(cupLeft, cupTop - h * 0.045f),
                    size = Size(cupRight - cupLeft, h * 0.09f),
                    style = Stroke(stroke)
                )
                // Pied + soucoupe elliptique.
                drawLine(
                    InkBlack, Offset(w * 0.30f, h * 0.795f),
                    Offset(w * 0.50f, h * 0.795f), stroke
                )
                drawOval(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = Offset(w * 0.02f, h * 0.83f),
                    size = Size(w * 0.84f, h * 0.13f)
                )
                drawOval(
                    color = InkBlack,
                    topLeft = Offset(w * 0.02f, h * 0.83f),
                    size = Size(w * 0.84f, h * 0.13f),
                    style = Stroke(stroke)
                )
                drawArc(
                    color = InkBlack.copy(alpha = 0.45f),
                    startAngle = 15f, sweepAngle = 150f, useCenter = false,
                    topLeft = Offset(w * 0.16f, h * 0.855f),
                    size = Size(w * 0.56f, h * 0.075f),
                    style = Stroke(stroke * 0.65f)
                )
            }
            else -> {
                // Mug cylindrique, ouverture elliptique, anse épaisse.
                val left = w * 0.10f
                val right = w * 0.68f
                val top = h * 0.16f
                val bottom = h * 0.94f
                val handle = Path().apply {
                    moveTo(right - w * 0.02f, h * 0.32f)
                    cubicTo(
                        w * 0.97f, h * 0.32f,
                        w * 0.97f, h * 0.74f,
                        right - w * 0.02f, h * 0.76f
                    )
                }
                drawPath(handle, InkBlack, style = Stroke(stroke * 2.0f, cap = StrokeCap.Round))
                val body = Path().apply {
                    moveTo(left, top)
                    lineTo(left, h * 0.88f)
                    quadraticTo(left, bottom, w * 0.20f, bottom)
                    lineTo(w * 0.58f, bottom)
                    quadraticTo(right, bottom, right, h * 0.88f)
                    lineTo(right, top)
                    quadraticTo(w * 0.39f, h * 0.225f, left, top)
                    close()
                }
                drawPath(body, Color.White.copy(alpha = 0.95f))
                if (level > 0f) {
                    val fillTop = bottom - (bottom - h * 0.23f) * level
                    clipPath(body) {
                        drawPath(
                            liquidPath(w * 0.04f, w * 0.74f, fillTop, h * 1.0f),
                            liquid
                        )
                        drawOval(
                            color = liquidLight,
                            topLeft = Offset(w * 0.15f, fillTop - h * 0.024f),
                            size = Size(w * 0.48f, h * 0.048f)
                        )
                        drawLine(
                            Color.White.copy(alpha = 0.32f),
                            Offset(w * 0.205f, max(fillTop + h * 0.05f, h * 0.34f)),
                            Offset(w * 0.205f, h * 0.86f),
                            strokeWidth = w * 0.05f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                drawPath(body, InkBlack, style = Stroke(stroke))
                drawOval(
                    color = if (level > 0.92f) liquid else CreamSurface,
                    topLeft = Offset(left, top - h * 0.04f),
                    size = Size(right - left, h * 0.08f)
                )
                drawOval(
                    color = InkBlack,
                    topLeft = Offset(left, top - h * 0.04f),
                    size = Size(right - left, h * 0.08f),
                    style = Stroke(stroke)
                )
            }
        }
    }
}


@Composable
fun AlimentsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AlimentsStore(context) }
    val dateKey = remember { todayKey() }

    // Onglet affiché : alimentation / hydratation / parametres.
    // L'état vit ici, au-dessus des onglets : rien ne se perd en
    // changeant d'onglet.
    var tab by remember { mutableStateOf("alimentation") }
    var targetMeal by remember { mutableStateOf(currentMeal()) }
    var addSource by remember { mutableStateOf("recherche") }
    var showAddPage by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf("aliments") }

    var health by remember { mutableStateOf(AlimHealth()) }
    var mode by remember { mutableStateOf(store.mode) }
    var manualGoal by remember { mutableStateOf(store.manualGoalKcal.toString()) }
    var manualWeight by remember { mutableStateOf(fmtNum(store.manualWeightKg, 1)) }
    var hydrationBase by remember { mutableStateOf(store.hydrationBaseMl.toString()) }
    var geminiKeyInput by remember { mutableStateOf("") }
    var hasGeminiKey by remember { mutableStateOf(store.geminiKey.isNotBlank()) }
    var refUrlInput by remember { mutableStateOf("") }
    var hasRefUrl by remember { mutableStateOf(store.refMicroUrl.isNotBlank()) }
    var refFoods by remember { mutableStateOf(store.refMicroCache()) }
    var refUpdatedAt by remember { mutableStateOf(store.refMicroUpdatedAt) }
    var refQuery by remember { mutableStateOf("") }
    var refRefreshing by remember { mutableStateOf(false) }
    var offQuery by remember { mutableStateOf("") }
    var offResults by remember { mutableStateOf<List<FoodDraft>>(emptyList()) }
    var offSearched by remember { mutableStateOf(false) }
    // Ciqual embarqué : chargé localement à la première ouverture
    // de l'onglet, puis gardé indexé en mémoire.
    var ciqualFoods by remember { mutableStateOf<List<CiqualFood>>(emptyList()) }
    var ciqualQuery by remember { mutableStateOf("") }
    var ciqualLoading by remember { mutableStateOf(false) }
    var ciqualError by remember { mutableStateOf<String?>(null) }

    val journal = remember { mutableStateListOf<FoodEntry>().apply { addAll(store.journalFor(dateKey)) } }
    val drinks = remember { mutableStateListOf<DrinkEntry>().apply { addAll(store.drinksFor(dateKey)) } }
    var recents by remember { mutableStateOf(store.recents()) }

    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<FoodDraft?>(null) }
    var photoDrafts by remember { mutableStateOf<List<FoodDraft>>(emptyList()) }
    // Analyse photo en cours : secondes écoulées + annulation.
    var photoAnalyzing by remember { mutableStateOf(false) }
    var photoElapsedSec by remember { mutableStateOf(0) }
    var photoJob by remember { mutableStateOf<Job?>(null) }
    var activePhotoConnection by remember {
        mutableStateOf<HttpURLConnection?>(null)
    }
    var manualCode by remember { mutableStateOf("") }
    val manualDrinkMl = remember {
        androidx.compose.runtime.mutableStateMapOf<String, String>()
    }
    var manualDrinkType by remember { mutableStateOf<String?>(null) }
    // Dans le dialogue manuel de la colonne Café : Café ou Expresso.
    var manualCoffeeKind by remember { mutableStateOf("Café") }

    fun saveJournal() = store.saveJournal(dateKey, journal.toList())
    fun saveDrinks() = store.saveDrinks(dateKey, drinks.toList())

    fun addEntry(entry: FoodEntry) {
        journal.add(entry)
        saveJournal()
        store.pushRecent(entry)
        recents = store.recents()
    }

    fun draftToEntry(d: FoodDraft): FoodEntry? {
        val grams = parseNum(d.grams)
        if (d.name.isBlank() || grams <= 0) {
            message = "Donne un nom et des grammes supérieurs à 0."
            return null
        }
        return FoodEntry(
            id = System.currentTimeMillis() + (0..999).random(),
            name = d.name.trim(),
            grams = grams,
            kcal100 = parseNum(d.kcal100),
            prot100 = parseNum(d.prot100),
            gluc100 = parseNum(d.gluc100),
            lip100 = parseNum(d.lip100),
            source = d.source,
            meal = targetMeal
        )
    }

    // ----- Health Connect -----
    val sdkStatus = remember { HealthConnectClient.getSdkStatus(context) }
    val healthClient = remember {
        if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(context)
        } else null
    }

    fun refreshHealth() {
        val client = healthClient
        if (client == null) {
            health = AlimHealth(unavailable = true)
            return
        }
        scope.launch {
            health = runCatching { readAlimHealth(client, context) }
                .getOrElse { AlimHealth(unavailable = true) }
        }
    }

    val requestHealthPermissions = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { refreshHealth() }

    // ----- Base Ref_Micro (recherche par saisie) -----
    fun refreshRefMicro(announce: Boolean) {
        val url = store.refMicroUrl
        if (url.isBlank() || refRefreshing) return
        refRefreshing = true
        if (announce) message = "Téléchargement de ta base Ref_Micro…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { fetchRefMicroBase(url) }
            }
            refRefreshing = false
            result.onSuccess { foods ->
                store.saveRefMicroCache(foods)
                refFoods = foods
                refUpdatedAt = store.refMicroUpdatedAt
                if (announce) {
                    message = "Base Ref_Micro à jour : ${foods.size} aliments."
                }
            }.onFailure { e ->
                // Cache précédent conservé : la recherche continue.
                message = (e.message ?: "Base Ref_Micro injoignable.") +
                    if (refFoods.isNotEmpty()) {
                        " La copie déjà sur le téléphone reste utilisable."
                    } else ""
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshHealth()
        // Rafraîchissement discret si la copie locale a plus de 24 h.
        val stale = System.currentTimeMillis() - store.refMicroUpdatedAt >
            24L * 60 * 60 * 1000
        if (store.refMicroUrl.isNotBlank() && stale) {
            refreshRefMicro(announce = false)
        }
    }

    // ----- Ciqual embarqué : chargement local, aucun réseau -----
    fun loadCiqual() {
        if (ciqualLoading || ciqualFoods.isNotEmpty()) return
        ciqualLoading = true
        ciqualError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { loadCiqualFoods(context) }
            }
            ciqualLoading = false
            result.onSuccess { foods ->
                ciqualFoods = foods
            }.onFailure { e ->
                ciqualError = e.message
                    ?: "Base Ciqual introuvable dans l'application."
            }
        }
    }

    LaunchedEffect(addSource) {
        if (addSource == "ciqual" || addSource == "recherche") loadCiqual()
    }

    // ----- Open Food Facts : code-barres + recherche par nom -----
    fun lookupBarcode(code: String) {
        busy = true
        message = "Recherche du produit $code…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { fetchOpenFoodFacts(code) }
            }
            busy = false
            result.onSuccess { found ->
                if (found == null) {
                    message = "Produit introuvable dans Open Food Facts. " +
                        "Saisis-le à la main avec la source « Manuel »."
                    draft = FoodDraft(source = "code-barres")
                } else {
                    message = null
                    draft = found
                }
            }.onFailure {
                message = "Recherche impossible (réseau ?). Vérifie ta connexion, " +
                    "ou saisis l'aliment à la main."
            }
        }
    }

    fun searchOffByName(query: String = offQuery) {
        if (busy || query.trim().length < 3) return
        busy = true
        offSearched = false
        message = "Recherche « ${query.trim()} » dans Open Food Facts…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { searchOpenFoodFactsByName(query) }
            }
            busy = false
            offSearched = true
            result.onSuccess { found ->
                offResults = found
                message = if (found.isEmpty()) {
                    "Aucun produit Open Food Facts pour « ${query.trim()} ». " +
                        "Essaie un nom plus simple, ou cherche dans ta base."
                } else null
            }.onFailure { e ->
                offResults = emptyList()
                message = e.message ?: "Recherche Open Food Facts impossible."
            }
        }
    }

    fun startScan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E
            )
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { barcode ->
                val code = barcode.rawValue
                if (code.isNullOrBlank()) {
                    message = "Code illisible, réessaie ou saisis le code à la main."
                } else {
                    lookupBarcode(code)
                }
            }
            .addOnCanceledListener { /* annulé par Stephane : rien à dire */ }
            .addOnFailureListener {
                message = "Scanner indisponible sur ce téléphone. " +
                    "Saisis le code-barres à la main ci-dessous."
            }
    }

    // ----- Photo de l'assiette (Gemini) -----
    fun cancelPhotoAnalysis() {
        // Coupe l'appel réseau puis la coroutine : aucun résultat
        // fantôme ne sera appliqué.
        activePhotoConnection?.disconnect()
        photoJob?.cancel()
        photoJob = null
        photoAnalyzing = false
        busy = false
        message = "Analyse de la photo annulée."
    }

    fun analyzePhoto(uri: Uri) {
        val key = store.geminiKey
        if (key.isBlank()) {
            message = "Il faut d'abord coller ta clé Gemini gratuite dans " +
                "l'onglet Paramètres."
            tab = "parametres"
            return
        }
        if (photoAnalyzing) return
        busy = true
        photoAnalyzing = true
        photoElapsedSec = 0
        message = null
        photoJob = scope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    loadBitmapFromUri(context, uri)
                }
                if (bitmap == null) {
                    message = "Photo illisible, choisis-en une autre."
                    return@launch
                }
                val drafts = withContext(Dispatchers.IO) {
                    analyzePlateWithGemini(key, bitmap) { conn ->
                        activePhotoConnection = conn
                    }
                }
                if (!isActive) return@launch
                if (drafts.isEmpty()) {
                    message = "Gemini n'a reconnu aucun aliment sur la photo. " +
                        "Réessaie avec une photo de dessus, bien éclairée."
                } else {
                    message = null
                    photoDrafts = drafts
                }
            } catch (e: CancellationException) {
                // Annulé par Stephane : message déjà posé par
                // cancelPhotoAnalysis, rien à appliquer.
                throw e
            } catch (e: Exception) {
                if (isActive) {
                    message = e.message ?: "Analyse impossible. Réessaie."
                }
            } finally {
                if (isActive) {
                    photoAnalyzing = false
                    busy = false
                    photoJob = null
                    activePhotoConnection = null
                }
            }
        }
    }

    // Compteur de secondes pendant l'analyse.
    LaunchedEffect(photoAnalyzing) {
        if (photoAnalyzing) {
            photoElapsedSec = 0
            while (true) {
                delay(1000)
                photoElapsedSec += 1
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) analyzePhoto(uri)
    }

    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingPhotoUri
        if (success && uri != null) analyzePhoto(uri)
    }

    fun takePhoto() {
        runCatching {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "assiette_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
            pendingPhotoUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            message = "Appareil photo indisponible. Utilise « Galerie »."
        }
    }

    fun addDrink(type: String, ml: Int) {
        if (ml <= 0) return
        val time = DateTimeFormatter.ofPattern("HH:mm")
            .withZone(ZoneId.systemDefault()).format(Instant.now())
        drinks.add(DrinkEntry(type, ml, time))
        saveDrinks()
    }

    // ----- Calculs du jour -----
    val modeDelta = when (mode) {
        "seche" -> -250
        "prise" -> 250
        else -> 0
    }
    val modeLabel = when (mode) {
        "seche" -> "Sèche −250"
        "prise" -> "Prise +250"
        else -> "Maintien"
    }
    // Garmin n'écrit dans Health Connect que les calories des
    // périodes d'activité (218 kcal à 16 h 51 le 01/01/2027),
    // pas la dépense totale de la journée. Même formule que
    // Cockpit : base fixe (2 148 par défaut, réglable dans
    // Paramètres) + calories d'activité Garmin + mode.
    val garminKcal = health.garminKcalToday
    // Poids du PROFIL de l'utilisateur de l'appli en priorite :
    // Health Connect peut contenir la pesee d'une autre personne
    // (54,7 kg le 01/01/2027), ce qui faussait proteines/lipides.
    val profileWeightKg = remember {
        runCatching {
            context.getSharedPreferences("muscu_tracker_prefs", android.content.Context.MODE_PRIVATE)
                .getFloat("profile_weight_kg", 0f).toDouble().takeIf { it > 0 }
        }.getOrNull()
    }
    // Profil : âge, taille, sexe (muscu_tracker_prefs).
    val profileAge = remember {
        runCatching {
            context.getSharedPreferences("muscu_tracker_prefs", android.content.Context.MODE_PRIVATE)
                .getInt("profile_age_years", 0)
        }.getOrDefault(0)
    }
    val profileHeightCm = remember {
        runCatching {
            context.getSharedPreferences("muscu_tracker_prefs", android.content.Context.MODE_PRIVATE)
                .getFloat("profile_height_cm", 0f).toInt()
        }.getOrDefault(0)
    }
    val profileIsMale = remember {
        runCatching {
            context.getSharedPreferences("muscu_tracker_prefs", android.content.Context.MODE_PRIVATE)
                .getBoolean("profile_is_male", true)
        }.getOrDefault(true)
    }
    // Poids pris en compte : dernier poids GARMIN d'abord, sinon
    // poids du profil, sinon poids secours des Paramètres.
    val weightKg = health.weightKg ?: profileWeightKg
        ?: parseNum(manualWeight).takeIf { it > 0 } ?: 63.0
    // Besoin de base personnalisé (Mifflin-St Jeor) : métabolisme
    // de base x 1,55 (sportif : 4 sorties course, 2 aller-retour
    // vélo, renforcement et yoga par semaine), puis + calories
    // d'activité Garmin du jour + mode sèche/maintien/prise.
    // Profil incomplet (âge/taille absents) : base secours réglable.
    var activityLevel by remember { mutableStateOf(store.activityLevel) }
    val activityFactor = when (activityLevel) {
        "sedentaire" -> 1.2
        "leger" -> 1.375
        "modere" -> 1.55
        "sportif" -> 1.725
        "athlete" -> 1.9
        else -> 1.55
    }
    val baseKcal = if (profileAge > 0 && profileHeightCm > 0) {
        val bmr = 10.0 * weightKg + 6.25 * profileHeightCm -
            5.0 * profileAge + if (profileIsMale) 5.0 else -161.0
        bmr * activityFactor
    } else parseNum(manualGoal)
    val goalKcal = (baseKcal + (garminKcal ?: 0.0) + modeDelta)
        .roundToInt().coerceAtLeast(0)
    val targetProt = 2.0 * weightKg
    val targetLip = 1.0 * weightKg
    val targetGluc = max(
        0.0,
        (goalKcal - targetProt * 4 - targetLip * 9) / 4.0
    )
    var alcoolEntries by remember { mutableStateOf(store.alcoolEntries) }
    var alcoolNowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            alcoolNowMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L)
        }
    }
    // Jauge Widmark comme Cockpit : absorption ~15 min,
    // élimination 0,15 g/L/h, coefficient selon le sexe du profil.
    val alcoolCoef = if (profileIsMale) 0.68 else 0.55
    val alcoolGrammes = alcoolEntries.sumOf { e ->
        val ageMin = (alcoolNowMs - e.epochMs) / 60000.0
        if (ageMin < 0 || ageMin > 48 * 60) 0.0
        else ALCOOL_DRINKS[e.drinkIndex].grammes *
            (1.0 - kotlin.math.exp(-ageMin / 15.0))
    }
    val alcoolElimination = alcoolEntries.sumOf { e ->
        val ageH = (alcoolNowMs - e.epochMs) / 3600000.0
        if (ageH < 0 || ageH > 48) 0.0 else 0.15 * ageH *
            (alcoolCoef * weightKg)
    }
    val alcoolGL = ((alcoolGrammes - alcoolElimination) /
        (alcoolCoef * weightKg)).coerceAtLeast(0.0)
    val alcoolKcalToday = alcoolEntries.filter { e ->
        java.time.Instant.ofEpochMilli(e.epochMs)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate() ==
            LocalDate.now()
    }.sumOf { ALCOOL_DRINKS[it.drinkIndex].kcal }
    val eatenKcal = journal.sumOf { it.kcal } + alcoolKcalToday
    val eatenProt = journal.sumOf { it.prot }
    val eatenGluc = journal.sumOf { it.gluc }
    val eatenLip = journal.sumOf { it.lip }

    val drinkTotal = drinks.sumOf { it.ml }
    // Objectif hydratation : base réglable (2 500 ml par défaut),
    // +500 ml par tranche de 1 000 kcal de dépense au-delà de
    // 2 500 kcal, plafond 4 000 ml.
    val drinkBase = parseNum(hydrationBase).roundToInt().coerceIn(500, 4000)
    val drinkGoal = if (garminKcal != null && garminKcal > 2500) {
        (drinkBase + ((garminKcal - 2500) / 1000).toInt() * 500).coerceAtMost(4000)
    } else drinkBase

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Alimentation",
            style = TextStyle(
                fontFamily = VaselineFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 25.sp,
                color = WhiteText
            )
        )
        if (tab != "hydratation") {
            AlimText(
                "Repas, hydratation et paramètres. Tout reste sur ton téléphone.",
                15, color = CreamSurface
            )
        }

        // ----- Onglets -----
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "alimentation" to "🍽️ Alimentation",
                "hydratation" to "💧 Hydratation",
                "parametres" to "⚙️ Paramètres"
            ).forEach { (value, label) ->
                VaselineButton(
                    label,
                    { tab = value },
                    Modifier.weight(1f),
                    if (tab == value) GoldPill else CreamMuted,
                    InkBlack,
                    14
                )
            }
        }

        message?.let {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CreamSurface,
                border = BorderStroke(2.5.dp, InkBlack),
                modifier = Modifier.fillMaxWidth()
            ) {
                AlimText(it, 16, modifier = Modifier.padding(12.dp))
            }
        }

        if (photoAnalyzing) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CreamSurface,
                border = BorderStroke(2.5.dp, InkBlack),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlimText(
                        "Analyse de la photo… $photoElapsedSec s",
                        16,
                        modifier = Modifier.weight(1f)
                    )
                    VaselineButton(
                        "Annuler",
                        { cancelPhotoAnalysis() },
                        Modifier,
                        CreamMuted, InkBlack, 15
                    )
                }
            }
        }

        when (tab) {
            // ================= ALIMENTATION =================
            "alimentation" -> {
                // ----- Résumé du jour, esprit Cockpit -----
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "seche" to "Sèche",
                        "maintien" to "Maintien",
                        "prise" to "Prise"
                    ).forEach { (value, label) ->
                        AlimCompactButton(
                            label,
                            { mode = value; store.mode = value },
                            Modifier.weight(1f),
                            if (mode == value) GoldPill else CreamSurface,
                            InkBlack,
                            16
                        )
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = CrimsonInner,
                    border = BorderStroke(3.dp, InkBlack)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = GoldPill,
                                border = BorderStroke(2.dp, InkBlack)
                            ) {
                                AlimText(
                                    "RÉSUMÉ • " + LocalDate.now().format(
                                        DateTimeFormatter.ofPattern("dd/MM/yyyy")
                                    ),
                                    14,
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp, vertical = 4.dp
                                    )
                                )
                            }
                            AlimText(
                                "Objectif $goalKcal kcal = base " +
                                    "${fmtNum(baseKcal)} + act. " +
                                    fmtNum(garminKcal ?: 0.0),
                                14, color = WhiteText
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AlimText(fmtNum(eatenKcal), 27, color = WhiteText)
                                AlimText("Mangées", 14, color = CreamSurface)
                            }
                            Box(
                                modifier = Modifier.size(148.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val remaining = goalKcal - eatenKcal
                                val ringRatio = if (goalKcal > 0) {
                                    (eatenKcal / goalKcal).toFloat().coerceIn(0f, 1f)
                                } else 0f
                                Canvas(Modifier.fillMaxSize()) {
                                    val ringStroke = size.minDimension * 0.085f
                                    drawArc(
                                        color = Color.White.copy(alpha = 0.24f),
                                        startAngle = 135f,
                                        sweepAngle = 270f,
                                        useCenter = false,
                                        topLeft = Offset(ringStroke, ringStroke),
                                        size = Size(
                                            size.width - ringStroke * 2,
                                            size.height - ringStroke * 2
                                        ),
                                        style = Stroke(ringStroke, cap = StrokeCap.Round)
                                    )
                                    if (ringRatio > 0f) {
                                        drawArc(
                                            color = if (remaining < 0) ActionRed else GoldPill,
                                            startAngle = 135f,
                                            sweepAngle = 270f * ringRatio,
                                            useCenter = false,
                                            topLeft = Offset(ringStroke, ringStroke),
                                            size = Size(
                                                size.width - ringStroke * 2,
                                                size.height - ringStroke * 2
                                            ),
                                            style = Stroke(ringStroke, cap = StrokeCap.Round)
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    AlimText(
                                        fmtNum(remaining),
                                        34,
                                        color = if (remaining < 0) GoldPill else WhiteText
                                    )
                                    AlimText(
                                        if (remaining < 0) "Dépassées" else "Restantes",
                                        14, color = CreamSurface
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AlimText(
                                    fmtNum(garminKcal ?: 0.0), 27, color = GoldPill
                                )
                                AlimText("Act. Garmin", 14, color = CreamSurface)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            AlimMacroBar(
                                "Glucides", eatenGluc, targetGluc,
                                Color(0xFF38BDF8), Modifier.weight(1f)
                            )
                            AlimMacroBar(
                                "Protéines", eatenProt, targetProt,
                                Color(0xFF22C55E), Modifier.weight(1f)
                            )
                            AlimMacroBar(
                                "Lipides", eatenLip, targetLip,
                                GoldPill, Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlimText(
                                if (garminKcal != null) {
                                    "$modeLabel • act. Garmin (${health.kcalSource ?: "?"})" +
                                        (health.lastLabel?.let { " lue à $it" } ?: "") +
                                        " • ${fmtNum(weightKg, 1)} kg"
                                } else {
                                    "$modeLabel • objectif de secours • " +
                                        "${fmtNum(weightKg, 1)} kg"
                                },
                                13, color = CreamSurface,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            AlimCompactButton(
                                "Relire Garmin",
                                { refreshHealth() },
                                containerColor = CreamSurface,
                                fontSize = 13
                            )
                        }
                    }
                }

                // ----- Consommation alcool, comme Cockpit -----
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = CrimsonInner,
                    border = BorderStroke(3.dp, InkBlack)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = GoldPill,
                                border = BorderStroke(2.dp, InkBlack)
                            ) {
                                AlimText(
                                    "🍷 CONSO ALCOOL", 15,
                                    modifier = Modifier.padding(
                                        horizontal = 14.dp, vertical = 4.dp
                                    )
                                )
                            }
                            AlimText(
                                when {
                                    alcoolGL < 0.2 -> "🙂 Tout va bien"
                                    alcoolGL < 0.5 -> "🥴 Ça commence à piquer"
                                    else -> "😵 Limite atteinte — on arrête"
                                },
                                14, color = WhiteText
                            )
                        }
                        val gaugeColor = when {
                            alcoolGL < 0.2 -> Color(0xFF22C55E)
                            alcoolGL < 0.5 -> Color(0xFFF59E0B)
                            else -> ActionRed
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth().height(26.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(2.dp, InkBlack, RoundedCornerShape(999.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(
                                        (alcoolGL / 1.0).toFloat().coerceIn(0f, 1f)
                                    )
                                    .height(26.dp)
                                    .background(gaugeColor)
                            )
                            AlimText(
                                String.format(
                                    java.util.Locale.FRANCE,
                                    "%.3f g/L • %d kcal aujourd'hui",
                                    alcoolGL, alcoolKcalToday
                                ),
                                14, color = WhiteText,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        ALCOOL_DRINKS.chunked(3).forEach { rowDrinks ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowDrinks.forEach { drink ->
                                    val idx = ALCOOL_DRINKS.indexOf(drink)
                                    val count = alcoolEntries.count { e ->
                                        e.drinkIndex == idx &&
                                            java.time.Instant.ofEpochMilli(e.epochMs)
                                                .atZone(java.time.ZoneId.systemDefault())
                                                .toLocalDate() == LocalDate.now()
                                    }
                                    AlimCompactButton(
                                        "${drink.emoji} ${drink.label}" +
                                            if (count > 0) " ×$count" else "",
                                        {
                                            alcoolEntries = alcoolEntries +
                                                AlcoolEntry(
                                                    idx,
                                                    System.currentTimeMillis()
                                                )
                                            store.alcoolEntries = alcoolEntries
                                        },
                                        Modifier.weight(1f),
                                        CreamSurface, InkBlack, 13
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlimText(
                                "Estimation, ne pas conduire.",
                                12, color = CreamSurface
                            )
                            if (alcoolEntries.isNotEmpty()) {
                                AlimCompactButton(
                                    "↩️ Annuler le dernier",
                                    {
                                        alcoolEntries = alcoolEntries.dropLast(1)
                                        store.alcoolEntries = alcoolEntries
                                    },
                                    containerColor = CreamSurface,
                                    fontSize = 13
                                )
                            }
                        }
                    }
                }

                // ----- Les 4 repas, cartes crème compactes -----
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = CrimsonInner,
                    border = BorderStroke(3.dp, InkBlack)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = GoldPill,
                            border = BorderStroke(2.dp, InkBlack)
                        ) {
                            AlimText(
                                "ALIMENTATION", 15,
                                modifier = Modifier.padding(
                                    horizontal = 14.dp, vertical = 4.dp
                                )
                            )
                        }
                        ALIM_MEALS.forEach { (mealKey, label, share) ->
                            val entries = journal.filter { it.meal == mealKey }
                            val mealKcal = entries.sumOf { it.kcal }
                            val mealTarget = goalKcal * share
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = CreamSurface,
                                border = BorderStroke(
                                    if (targetMeal == mealKey) 3.dp else 2.dp,
                                    InkBlack
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(
                                        horizontal = 14.dp, vertical = 10.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                            AlimText("$label  →", 20)
                                            AlimText(
                                                "${fmtNum(mealKcal)} / " +
                                                    "${fmtNum(mealTarget)} kcal",
                                                16,
                                                color = if (mealKcal <= mealTarget) {
                                                    ActionGreen
                                                } else ActionRed
                                            )
                                            if (entries.isNotEmpty()) {
                                                AlimText(
                                                    "P ${fmtNum(entries.sumOf { it.prot }, 1)} g • " +
                                                        "G ${fmtNum(entries.sumOf { it.gluc }, 1)} g • " +
                                                        "L ${fmtNum(entries.sumOf { it.lip }, 1)} g",
                                                    13
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = GoldPill,
                                            border = BorderStroke(2.5.dp, InkBlack),
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clickable {
                                                    targetMeal = mealKey
                                                    addSource = "recherche"
                                                    showAddPage = true
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    "+",
                                                    style = TextStyle(
                                                        fontFamily = VaselineFontFamily,
                                                        fontWeight = FontWeight.Black,
                                                        fontSize = 30.sp,
                                                        color = InkBlack
                                                    )
                                                )
                                            }
                                        }
                                    }
                                    entries.forEach { entry ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                Modifier.weight(1f).padding(end = 8.dp)
                                            ) {
                                                AlimText(
                                                    "${entry.name} • ${fmtNum(entry.grams)} g",
                                                    16
                                                )
                                                AlimText(
                                                    "${fmtNum(entry.kcal)} kcal • " +
                                                        "P ${fmtNum(entry.prot, 1)} • " +
                                                        "G ${fmtNum(entry.gluc, 1)} • " +
                                                        "L ${fmtNum(entry.lip, 1)}",
                                                    13
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = ActionRed,
                                                border = BorderStroke(2.dp, InkBlack),
                                                modifier = Modifier.clickable {
                                                    journal.remove(entry)
                                                    saveJournal()
                                                }
                                            ) {
                                                Text(
                                                    "✕",
                                                    style = TextStyle(
                                                        fontFamily = VaselineFontFamily,
                                                        fontWeight = FontWeight.Black,
                                                        fontSize = 16.sp,
                                                        color = WhiteText
                                                    ),
                                                    modifier = Modifier.padding(
                                                        horizontal = 12.dp, vertical = 4.dp
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ----- Page dédiée de saisie, comme Cockpit -----
                if (showAddPage) {
                    Dialog(
                        onDismissRequest = { showAddPage = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false)
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = CreamSurface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                                    .navigationBarsPadding()
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = WhiteText,
                                        border = BorderStroke(2.dp, InkBlack),
                                        modifier = Modifier.size(48.dp)
                                            .clickable { showAddPage = false }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                "✕",
                                                style = TextStyle(
                                                    fontFamily = VaselineFontFamily,
                                                    fontWeight = FontWeight.Black,
                                                    fontSize = 22.sp,
                                                    color = InkBlack
                                                )
                                            )
                                        }
                                    }
                                    Column(Modifier.weight(1f)) {
                                        AlimText(mealLabel(targetMeal), 26)
                                        AlimText("Aujourd'hui", 14)
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = ActionGreen,
                                        border = BorderStroke(2.dp, InkBlack)
                                    ) {
                                        AlimText(
                                            fmtNum(
                                                journal.filter { it.meal == targetMeal }
                                                    .sumOf { it.kcal }
                                            ) + " kcal",
                                            17, color = WhiteText,
                                            modifier = Modifier.padding(
                                                horizontal = 14.dp, vertical = 6.dp
                                            )
                                        )
                                    }
                                }
                // ----- Ajouter un aliment au repas choisi -----
                AlimCard("Ajouter au ${mealLabel(targetMeal).lowercase(Locale.FRANCE)}") {
                    AlimText("Repas de destination :", 15)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ALIM_MEALS.forEach { (mealKey, label, _) ->
                            VaselineButton(
                                label,
                                { targetMeal = mealKey },
                                Modifier.weight(1f),
                                if (targetMeal == mealKey) ActionGreen else CreamMuted,
                                if (targetMeal == mealKey) WhiteText else InkBlack,
                                13
                            )
                        }
                    }
                    // Tuiles comme Cockpit : Recherche / Favoris /
                    // Code-barres / Photo, + Nouvel aliment en dessous.
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "recherche" to "🔍 Recherche",
                            "favoris" to "⭐ Favoris",
                            "code" to "📷 Code-barres",
                            "photo" to "🍽️ Photo"
                        ).forEach { (value, label) ->
                            VaselineButton(
                                label,
                                { addSource = value },
                                Modifier.weight(1f),
                                if (addSource == value) GoldPill else CreamMuted,
                                InkBlack,
                                12
                            )
                        }
                    }
                    VaselineButton(
                        "＋ Nouvel aliment (saisie manuelle)",
                        { addSource = "manuel" },
                        Modifier.fillMaxWidth(),
                        if (addSource == "manuel") GoldPill else CreamMuted,
                        InkBlack, 14
                    )

                    when (addSource) {
                        // --- Recherche unifiee : Ma base + Ciqual, OFF en renfort ---
                        "recherche" -> {
                            AlimField(
                                when (targetMeal) {
                                    "petit_dejeuner" -> "Qu'as-tu mangé ce matin ?"
                                    "dejeuner" -> "Qu'as-tu mangé ce midi ?"
                                    "diner" -> "Qu'as-tu mangé ce soir ?"
                                    else -> "Qu'as-tu grignoté ?"
                                },
                                searchQuery,
                                { searchQuery = it },
                                numeric = false
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    "aliments" to "Aliments",
                                    "frequents" to "Fréquents"
                                ).forEach { (value, label) ->
                                    VaselineButton(
                                        label,
                                        { searchFilter = value },
                                        Modifier.weight(1f),
                                        if (searchFilter == value) ActionGreen else CreamMuted,
                                        if (searchFilter == value) WhiteText else InkBlack,
                                        14
                                    )
                                }
                            }
                            // Ligne aliment : touche = fiche (portion modifiable),
                            // bouton vert + = ajout rapide de la portion affichee.
                            fun foodRow(
                                name: String, sourceLabel: String,
                                grams: Double, kcal100: Double,
                                prot100: Double, gluc100: Double, lip100: Double
                            ): @Composable () -> Unit = {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = CreamMuted,
                                    border = BorderStroke(2.dp, InkBlack),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        draft = FoodDraft(
                                            name = name,
                                            grams = fmtNum(grams).replace(',', '.'),
                                            kcal100 = fmtNum(kcal100, 1).replace(',', '.'),
                                            prot100 = fmtNum(prot100, 1).replace(',', '.'),
                                            gluc100 = fmtNum(gluc100, 1).replace(',', '.'),
                                            lip100 = fmtNum(lip100, 1).replace(',', '.'),
                                            source = sourceLabel
                                        )
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            AlimText(name, 16)
                                            AlimText(
                                                "${fmtNum(grams)} g • ${fmtNum(kcal100 * grams / 100.0)} kcal • " +
                                                    "P ${fmtNum(prot100, 1)} • G ${fmtNum(gluc100, 1)} • " +
                                                    "L ${fmtNum(lip100, 1)} /100 g • $sourceLabel",
                                                13
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = ActionGreen,
                                            border = BorderStroke(2.dp, InkBlack),
                                            modifier = Modifier.clickable {
                                                addEntry(
                                                    FoodEntry(
                                                        id = System.currentTimeMillis() + (0..999).random(),
                                                        name = name, grams = grams,
                                                        kcal100 = kcal100, prot100 = prot100,
                                                        gluc100 = gluc100, lip100 = lip100,
                                                        source = sourceLabel, meal = targetMeal
                                                    )
                                                )
                                                message = "$name ajouté au " +
                                                    mealLabel(targetMeal).lowercase(Locale.FRANCE) + "."
                                            }
                                        ) {
                                            Text(
                                                "＋",
                                                style = TextStyle(
                                                    fontFamily = VaselineFontFamily,
                                                    fontWeight = FontWeight.Black,
                                                    fontSize = 18.sp, color = WhiteText
                                                ),
                                                modifier = Modifier.padding(
                                                    horizontal = 14.dp, vertical = 4.dp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            val queryNorm = normalizeSearch(searchQuery)
                            val queryWords = queryNorm.split(" ").filter { it.isNotBlank() }
                            if (searchFilter == "frequents" && queryNorm.length < 2) {
                                // Frequents du type de repas : 30 derniers jours,
                                // portion habituelle, tries par frequence.
                                val history = (0..30).flatMap { offset ->
                                    if (offset == 0) journal.toList()
                                    else store.journalFor(
                                        LocalDate.now().minusDays(offset.toLong()).toString()
                                    )
                                }.filter { it.meal == targetMeal }
                                val frequents = history.groupBy { it.name.lowercase(Locale.FRANCE) }
                                    .map { (_, entries) -> entries.first() to entries.size }
                                    .sortedByDescending { it.second }
                                    .take(15)
                                if (frequents.isEmpty()) {
                                    AlimText(
                                        "Aucun fréquent pour ce repas pour l'instant : " +
                                            "cherche un aliment ci-dessus, il deviendra fréquent tout seul.",
                                        15
                                    )
                                } else {
                                    AlimText(
                                        "Fréquents du ${mealLabel(targetMeal).lowercase(Locale.FRANCE)} — " +
                                            "＋ pour ajouter ta portion habituelle, touche la ligne pour ajuster",
                                        15
                                    )
                                    frequents.forEach { (entry, _) ->
                                        foodRow(
                                            entry.name, entry.source, entry.grams,
                                            entry.kcal100, entry.prot100, entry.gluc100, entry.lip100
                                        )()
                                    }
                                }
                            } else if (queryNorm.length >= 2 && queryWords.isNotEmpty()) {
                                val baseResults = refFoods.filter { food ->
                                    val haystack = normalizeSearch("${food.cle} ${food.nom}")
                                    queryWords.all { haystack.contains(it) }
                                }.take(10)
                                val ciqualResults = ciqualFoods.filter { food ->
                                    queryWords.all { food.nomNormalise.contains(it) }
                                }.sortedWith(
                                    compareBy<CiqualFood> {
                                        if (it.nomNormalise.startsWith(queryNorm)) 0 else 1
                                    }.thenBy { it.nom.length }
                                ).take(15)
                                if (baseResults.isEmpty() && ciqualResults.isEmpty()) {
                                    AlimText(
                                        "Rien dans ta base ni dans Ciqual pour « $searchQuery ». " +
                                            "Essaie Open Food Facts ci-dessous.",
                                        15
                                    )
                                }
                                baseResults.forEach { food ->
                                    foodRow(
                                        food.nom, "Ma base", 100.0,
                                        food.kcal100, food.prot100, food.gluc100, food.lip100
                                    )()
                                }
                                ciqualResults.forEach { food ->
                                    foodRow(
                                        food.nom, "Ciqual", 100.0,
                                        food.kcal100 ?: 0.0, food.prot100 ?: 0.0,
                                        food.gluc100 ?: 0.0, food.lip100 ?: 0.0
                                    )()
                                }
                                VaselineButton(
                                    if (busy) "Recherche Open Food Facts…" else
                                        "Chercher aussi sur Open Food Facts",
                                    { searchOffByName(searchQuery) },
                                    Modifier.fillMaxWidth(), CreamMuted, InkBlack, 15
                                )
                                offResults.forEach { result ->
                                    foodRow(
                                        result.name, "Open Food Facts", 100.0,
                                        parseNum(result.kcal100), parseNum(result.prot100),
                                        parseNum(result.gluc100), parseNum(result.lip100)
                                    )()
                                }
                            } else {
                                AlimText(
                                    "Tape au moins 2 lettres : ta base Ref_Micro et " +
                                        "Ciqual (${ciqualFoods.size} aliments) répondent ensemble, " +
                                        "Open Food Facts en renfort. Ou passe sur « Fréquents ».",
                                    15
                                )
                                if (!hasRefUrl) {
                                    AlimText(
                                        "Ta base Ref_Micro n'est pas branchée : colle l'adresse " +
                                            "de ton Apps Script dans l'onglet Paramètres (elle reste " +
                                            "sur ton téléphone). Ciqual marche sans elle.",
                                        14
                                    )
                                }
                            }
                        }

                        // --- Favoris : repas types automatiques ---
                        "favoris" -> {
                            AlimText(
                                "Repas types — tes repas déjà enregistrés, touche pour " +
                                    "tout ajouter au ${mealLabel(targetMeal).lowercase(Locale.FRANCE)}",
                                15
                            )
                            val repasTypes = (1..14).flatMap { offset ->
                                val date = LocalDate.now().minusDays(offset.toLong())
                                store.journalFor(date.toString())
                                    .groupBy { it.meal }
                                    .map { (meal, entries) -> Triple(date, meal, entries) }
                            }.filter { it.third.isNotEmpty() }
                                .distinctBy { (_, _, entries) ->
                                    entries.map { it.name to it.grams }.toSet()
                                }
                                .sortedWith(
                                    compareByDescending<Triple<LocalDate, String, List<FoodEntry>>> {
                                        it.second == targetMeal
                                    }.thenByDescending { it.first }
                                )
                                .take(12)
                            if (repasTypes.isEmpty()) {
                                AlimText(
                                    "Aucun repas type pour l'instant : tes repas enregistrés " +
                                        "apparaîtront ici automatiquement.",
                                    15
                                )
                            }
                            val dateFmt = DateTimeFormatter.ofPattern("dd/MM", Locale.FRANCE)
                            repasTypes.forEach { (date, meal, entries) ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = CreamMuted,
                                    border = BorderStroke(2.dp, InkBlack),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        entries.forEach { entry ->
                                            addEntry(
                                                entry.copy(
                                                    id = System.currentTimeMillis() +
                                                        (0..999).random(),
                                                    meal = targetMeal
                                                )
                                            )
                                        }
                                        message = "${mealLabel(meal)} du ${date.format(dateFmt)} " +
                                            "ajouté au ${mealLabel(targetMeal).lowercase(Locale.FRANCE)}."
                                    }
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        AlimText(
                                            "${mealLabel(meal)} du ${date.format(dateFmt)} • " +
                                                "${fmtNum(entries.sumOf { it.kcal })} kcal",
                                            16
                                        )
                                        AlimText(
                                            entries.joinToString(", ") { it.name },
                                            13
                                        )
                                    }
                                }
                            }
                        }

                        // --- Code-barres ---
                        "code" -> {
                            AlimText(
                                "Source : Open Food Facts par code-barres " +
                                    "(produits industriels et de marque).",
                                15
                            )
                            VaselineButton(
                                "📷 Scanner le code-barres",
                                { if (!busy) startScan() },
                                Modifier.fillMaxWidth(), GoldPill, InkBlack, 17
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                AlimField(
                                    "Ou tape le code-barres",
                                    manualCode,
                                    { manualCode = it.filter { c -> c.isDigit() } },
                                    Modifier.weight(1.6f)
                                )
                                VaselineButton(
                                    "Chercher",
                                    {
                                        if (!busy && manualCode.isNotBlank()) {
                                            lookupBarcode(manualCode)
                                        }
                                    },
                                    Modifier.weight(1f), GoldPill, InkBlack, 17
                                )
                            }
                        }

                        // --- Photo de l'assiette ---
                        "photo" -> {
                            AlimText(
                                "Source : photo de l'assiette analysée par " +
                                    "Gemini (estimation ±20-30 %, à corriger).",
                                15
                            )
                            if (!hasGeminiKey) {
                                AlimText(
                                    "Il faut ta clé Gemini gratuite : " +
                                        "onglet Paramètres.",
                                    15
                                )
                                VaselineButton(
                                    "Ouvrir les Paramètres",
                                    { tab = "parametres" },
                                    Modifier.fillMaxWidth(), CreamMuted, InkBlack, 16
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VaselineButton(
                                    "🍽️ Photo de l'assiette",
                                    { if (!busy) takePhoto() },
                                    Modifier.weight(1f), ActionGreen, WhiteText, 16
                                )
                                VaselineButton(
                                    "🖼️ Galerie",
                                    { if (!busy) galleryLauncher.launch("image/*") },
                                    Modifier.weight(1f), GoldPill, InkBlack, 16
                                )
                            }
                            if (photoDrafts.isNotEmpty()) {
                                HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                                AlimText(
                                    "Estimation Gemini (±20-30 %) pour le " +
                                        "${mealLabel(targetMeal).lowercase(Locale.FRANCE)} : " +
                                        "corrige les quantités avant de valider.",
                                    16
                                )
                                photoDrafts.forEachIndexed { index, photoDraft ->
                                    AlimDraftForm(
                                        draft = photoDraft,
                                        onChange = { updated ->
                                            photoDrafts = photoDrafts.toMutableList()
                                                .also { it[index] = updated }
                                        },
                                        onValidate = {
                                            draftToEntry(photoDraft)?.let { entry ->
                                                addEntry(entry)
                                                photoDrafts = photoDrafts
                                                    .filterIndexed { i, _ -> i != index }
                                                message = "${entry.name} ajouté au " +
                                                    "${mealLabel(targetMeal).lowercase(Locale.FRANCE)}."
                                            }
                                        },
                                        onCancel = {
                                            photoDrafts = photoDrafts
                                                .filterIndexed { i, _ -> i != index }
                                        },
                                        validateLabel = "Ajouter au " +
                                            mealLabel(targetMeal).lowercase(Locale.FRANCE)
                                    )
                                    HorizontalDivider(
                                        color = InkBlack.copy(alpha = 0.15f)
                                    )
                                }
                                if (photoDrafts.size > 1) {
                                    VaselineButton(
                                        "Tout ajouter au " +
                                            mealLabel(targetMeal).lowercase(Locale.FRANCE),
                                        {
                                            photoDrafts.forEach { d ->
                                                draftToEntry(d)?.let { addEntry(it) }
                                            }
                                            photoDrafts = emptyList()
                                            message = "Aliments de la photo ajoutés au " +
                                                "${mealLabel(targetMeal).lowercase(Locale.FRANCE)}."
                                        },
                                        Modifier.fillMaxWidth(),
                                        ActionGreen, WhiteText, 18
                                    )
                                }
                            }
                        }

                        // --- Saisie manuelle ---
                        "manuel" -> {
                            AlimText(
                                "Source : saisie manuelle (nom, grammes, " +
                                    "valeurs pour 100 g).",
                                15
                            )
                            VaselineButton(
                                "✍️ Nouvel aliment manuel",
                                { draft = FoodDraft() },
                                Modifier.fillMaxWidth(), GoldPill, InkBlack, 17
                            )
                        }

                        else -> {
                            AlimText("Choisis une tuile ci-dessus.", 15)
                        }
                    }

                    // Brouillon pré-rempli (toutes sources sauf photo).
                    draft?.let { current ->
                        HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                        AlimText(
                            "Aliment à ajouter au " +
                                "${mealLabel(targetMeal).lowercase(Locale.FRANCE)} " +
                                "(source : ${current.source}) :",
                            16
                        )
                        AlimDraftForm(
                            draft = current,
                            onChange = { draft = it },
                            onValidate = {
                                draftToEntry(current)?.let { entry ->
                                    addEntry(entry)
                                    draft = null
                                    message = "${entry.name} ajouté au " +
                                        "${mealLabel(targetMeal).lowercase(Locale.FRANCE)}."
                                }
                            },
                            onCancel = { draft = null },
                            validateLabel = "Ajouter au " +
                                mealLabel(targetMeal).lowercase(Locale.FRANCE)
                        )
                    }
                }

                            }
                        }
                    }
                }

                // ----- 7 derniers jours -----
                AlimCard("7 derniers jours") {
                    val formatter =
                        DateTimeFormatter.ofPattern("EEE dd/MM", Locale.FRANCE)
                    (6 downTo 0).forEach { offset ->
                        val date = LocalDate.now().minusDays(offset.toLong())
                        val entries = if (offset == 0) journal.toList()
                        else store.journalFor(date.toString())
                        val dayDrinks = if (offset == 0) drinks.toList()
                        else store.drinksFor(date.toString())
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AlimText(
                                if (offset == 0) "Aujourd'hui"
                                else date.format(formatter),
                                16
                            )
                            AlimText(
                                "${fmtNum(entries.sumOf { it.kcal })} kcal • " +
                                    "P ${fmtNum(entries.sumOf { it.prot })} g • " +
                                    "${dayDrinks.sumOf { it.ml }} ml",
                                16
                            )
                        }
                    }
                }
            }

            // ================= HYDRATATION =================
            // Croquis de Stephane : grande pilule totale en haut,
            // puis 3 colonnes Eau (bouteille bleue) / Café (tasse
            // marron, café + expresso ensemble) / Infusion (mug
            // vert), grosses quantités en pilules verticales.
            // Tout tient sur un écran, sans descendre.
            "hydratation" -> {
                val waterMl = drinks.filter { it.type == "Eau" }.sumOf { it.ml }
                val waterCount = drinks.count { it.type == "Eau" }
                val coffeeMl = drinks.filter { it.type == "Café" }.sumOf { it.ml }
                val coffeeCount = drinks.count { it.type == "Café" }
                val espressoMl = drinks.filter { it.type == "Expresso" }.sumOf { it.ml }
                val espressoCount = drinks.count { it.type == "Expresso" }
                val coffeeTotalMl = coffeeMl + espressoMl
                val coffeeTotalCount = coffeeCount + espressoCount
                val infusionMl = drinks.filter { it.type == "Infusion" }.sumOf { it.ml }
                val infusionCount = drinks.count { it.type == "Infusion" }

                fun countLabel(count: Int): String = when (count) {
                    0 -> "aucune prise"
                    1 -> "1 prise"
                    else -> "$count prises"
                }

                // Grande pilule horizontale « Hydratation totale ».
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp),
                    color = CreamSurface,
                    border = BorderStroke(3.dp, InkBlack)
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = 20.dp, vertical = 10.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlimText("Hydratation totale", 20)
                            AlimText(
                                "$drinkTotal / $drinkGoal ml",
                                20,
                                color = if (drinkTotal >= drinkGoal) {
                                    ActionGreen
                                } else InkBlack
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .background(Color.White, RoundedCornerShape(999.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(
                                        if (drinkGoal > 0) {
                                            (drinkTotal.toFloat() / drinkGoal)
                                                .coerceIn(0f, 1f)
                                        } else 0f
                                    )
                                    .height(12.dp)
                                    .background(
                                        if (drinkTotal >= drinkGoal) {
                                            ActionGreen
                                        } else Color(0xFF2E9BD6),
                                        RoundedCornerShape(999.dp)
                                    )
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlimText(
                                if (drinkTotal >= drinkGoal) {
                                    "Objectif atteint, bravo."
                                } else {
                                    "Reste ${drinkGoal - drinkTotal} ml"
                                },
                                13
                            )
                            if (drinks.isNotEmpty()) {
                                AlimCompactButton(
                                    "Annuler la dernière",
                                    {
                                        drinks.removeAt(drinks.lastIndex)
                                        saveDrinks()
                                    },
                                    containerColor = CreamMuted,
                                    fontSize = 12
                                )
                            }
                        }
                    }
                }

                // Les 3 colonnes du croquis, côte à côte.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    HydrationDrinkColumn(
                        title = "EAU",
                        totalMl = waterMl,
                        countLabel = countLabel(waterCount),
                        shapeType = "Eau",
                        fraction = if (drinkGoal > 0) {
                            waterMl.toFloat() / drinkGoal
                        } else 0f,
                        shapeWidth = 76,
                        shapeHeight = 144,
                        quantities = listOf(
                            250 to { addDrink("Eau", 250) },
                            500 to { addDrink("Eau", 500) },
                            1000 to { addDrink("Eau", 1000) }
                        ),
                        onManual = { manualDrinkType = "Eau" },
                        modifier = Modifier.weight(1f)
                    )
                    HydrationDrinkColumn(
                        title = "CAFÉ",
                        totalMl = coffeeTotalMl,
                        countLabel = countLabel(coffeeTotalCount),
                        shapeType = "Café",
                        fraction = coffeeTotalMl / 500f,
                        shapeWidth = 112,
                        shapeHeight = 110,
                        quantities = listOf(
                            // 60 = expresso (double), 120/180 = café :
                            // types de données existants conservés.
                            60 to { addDrink("Expresso", 60) },
                            120 to { addDrink("Café", 120) },
                            180 to { addDrink("Café", 180) }
                        ),
                        onManual = {
                            manualCoffeeKind = "Café"
                            manualDrinkType = "Café"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    HydrationDrinkColumn(
                        title = "INFUSION",
                        totalMl = infusionMl,
                        countLabel = countLabel(infusionCount),
                        shapeType = "Infusion",
                        fraction = infusionMl / 750f,
                        shapeWidth = 98,
                        shapeHeight = 124,
                        quantities = listOf(
                            250 to { addDrink("Infusion", 250) }
                        ),
                        onManual = { manualDrinkType = "Infusion" },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Dernière prise, une seule ligne compacte.
                drinks.lastOrNull()?.let { last ->
                    AlimText(
                        "Dernière prise : ${last.type} ${last.ml} ml" +
                            if (last.timeLabel.isNotBlank()) {
                                " • ${last.timeLabel}"
                            } else "",
                        13,
                        color = CreamSurface,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // ================= PARAMÈTRES =================
            else -> {
                // ----- Objectif et mode -----
                AlimCard("Objectif et mode") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlimText("Dépense Garmin", 17)
                        AlimBadge(
                            if (garminKcal != null) {
                                "${fmtNum(garminKcal)} kcal lues ✔"
                            } else "non lue",
                            garminKcal != null
                        )
                    }
                    AlimText(
                        "Besoin du jour = base personnalisée (âge, " +
                            "taille, sexe du profil + dernier poids " +
                            "Garmin) + calories d'activité Garmin + " +
                            "mode ci-dessous. Protéines 2 g/kg, " +
                            "lipides 1 g/kg, glucides = le reste.",
                        15
                    )
                    AlimText("Niveau d'activité", 17)
                    listOf(
                        "sedentaire" to "Sédentaire ×1,2",
                        "leger" to "Léger ×1,375",
                        "modere" to "Modéré ×1,55",
                        "sportif" to "Sportif ×1,725",
                        "athlete" to "Athlète ×1,9"
                    ).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (value, label) ->
                                VaselineButton(
                                    label,
                                    {
                                        activityLevel = value
                                        store.activityLevel = value
                                    },
                                    Modifier.weight(1f),
                                    if (activityLevel == value) ActionGreen
                                    else CreamMuted,
                                    if (activityLevel == value) WhiteText
                                    else InkBlack,
                                    15
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    AlimText(
                        "Sportif = 4 sorties course, vélo, " +
                            "renforcement et yoga par semaine. " +
                            "La base = métabolisme × niveau, puis " +
                            "+ calories d'activité Garmin du jour.",
                        14
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "seche" to "Sèche −250",
                            "maintien" to "Maintien",
                            "prise" to "Prise +250"
                        ).forEach { (value, label) ->
                            VaselineButton(
                                label,
                                { mode = value; store.mode = value },
                                Modifier.weight(1f),
                                if (mode == value) ActionGreen else CreamMuted,
                                if (mode == value) WhiteText else InkBlack,
                                16
                            )
                        }
                    }
                    if (health.permissionsMissing && healthClient != null) {
                        VaselineButton(
                            "Autoriser Health Connect",
                            { requestHealthPermissions.launch(alimHealthPermissions) },
                            Modifier.fillMaxWidth(), GoldPill, InkBlack, 17
                        )
                    }
                    VaselineButton(
                        "Relire la dépense Garmin",
                        { refreshHealth() },
                        Modifier.fillMaxWidth(), GoldPill, InkBlack, 17
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AlimField(
                            "Objectif secours (kcal)",
                            manualGoal,
                            { value ->
                                manualGoal = value.filter { it.isDigit() }
                                manualGoal.toIntOrNull()
                                    ?.let { store.manualGoalKcal = it }
                            },
                            Modifier.weight(1f)
                        )
                        AlimField(
                            "Poids secours (kg)",
                            manualWeight,
                            { value ->
                                manualWeight = value
                                parseNum(value).takeIf { it > 0 }
                                    ?.let { store.manualWeightKg = it }
                            },
                            Modifier.weight(1f)
                        )
                    }
                    AlimText(
                        "Base actuelle : ${fmtNum(baseKcal)} kcal. " +
                            "Secours utilisés seulement si le profil " +
                            "est incomplet ou sans poids Garmin. " +
                            "Poids actuel pris en compte : " +
                            "${fmtNum(weightKg, 1)} kg" +
                            (health.weightSource?.let { " (via $it)" }
                                ?: " (manuel)") + ".",
                        15
                    )
                }

                // ----- Photo Gemini -----
                AlimCard("Photo de l'assiette (Gemini)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlimText("Clé Gemini", 17)
                        AlimBadge(
                            if (hasGeminiKey) "configurée ✔"
                            else "non configurée",
                            hasGeminiKey
                        )
                    }
                    AlimText(
                        "Crée ta clé gratuite sur Google AI Studio " +
                            "(aistudio.google.com/apikey) avec ton compte " +
                            "Google, puis colle-la ici. Elle reste sur ton " +
                            "téléphone : ne la partage jamais, pas de " +
                            "capture d'écran où on la voit, jamais dans " +
                            "le code GitHub (dépôt public).",
                        15
                    )
                    AlimField(
                        "Coller la clé Gemini",
                        geminiKeyInput,
                        { geminiKeyInput = it },
                        numeric = false,
                        password = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VaselineButton(
                            "Enregistrer la clé",
                            {
                                if (geminiKeyInput.isNotBlank()) {
                                    store.geminiKey = geminiKeyInput
                                    geminiKeyInput = ""
                                    hasGeminiKey = true
                                    message = "Clé Gemini enregistrée sur ce téléphone."
                                }
                            },
                            Modifier.weight(1f), ActionGreen, WhiteText, 16
                        )
                        if (hasGeminiKey) {
                            VaselineButton(
                                "Effacer la clé",
                                {
                                    store.geminiKey = ""
                                    hasGeminiKey = false
                                    message = "Clé Gemini effacée."
                                },
                                Modifier.weight(1f), ActionRed, WhiteText, 16
                            )
                        }
                    }
                }

                // ----- Base Ref_Micro -----
                AlimCard("Ma base Ref_Micro") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlimText("Adresse Apps Script", 17)
                        AlimBadge(
                            if (hasRefUrl) "configurée ✔"
                            else "non configurée",
                            hasRefUrl
                        )
                    }
                    val refDateLabel = if (refUpdatedAt > 0) {
                        DateTimeFormatter.ofPattern("dd/MM à HH:mm")
                            .withZone(ZoneId.systemDefault())
                            .format(Instant.ofEpochMilli(refUpdatedAt))
                    } else null
                    AlimText(
                        if (refFoods.isEmpty()) {
                            "Aucune copie de la base sur ce téléphone."
                        } else {
                            "Copie locale : ${refFoods.size} aliments" +
                                (refDateLabel?.let { ", mise à jour le $it" }
                                    ?: "") +
                                ". Recherche hors-ligne possible."
                        },
                        15
                    )
                    AlimText(
                        "Colle l'adresse du déploiement Apps Script déjà " +
                            "utilisée par Cockpit (celle de ton Sheet, qui " +
                            "finit par /exec). Elle reste uniquement sur " +
                            "ton téléphone : jamais dans un chat, pas de " +
                            "capture où on la voit, jamais dans le code. " +
                            "Seule la partie Ref_Micro de la réponse est lue.",
                        15
                    )
                    AlimField(
                        "Coller l'adresse Apps Script",
                        refUrlInput,
                        { refUrlInput = it },
                        numeric = false,
                        password = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VaselineButton(
                            "Enregistrer l'adresse",
                            {
                                val clean = refUrlInput.trim()
                                if (clean.startsWith("https://")) {
                                    store.refMicroUrl = clean
                                    refUrlInput = ""
                                    hasRefUrl = true
                                    refreshRefMicro(announce = true)
                                } else if (clean.isNotBlank()) {
                                    message = "Adresse invalide : elle doit " +
                                        "commencer par https://"
                                }
                            },
                            Modifier.weight(1f), ActionGreen, WhiteText, 15
                        )
                        if (hasRefUrl) {
                            VaselineButton(
                                "Effacer l'adresse",
                                {
                                    store.clearRefMicro()
                                    hasRefUrl = false
                                    refFoods = emptyList()
                                    refUpdatedAt = 0L
                                    refQuery = ""
                                    message = "Adresse et copie locale de la " +
                                        "base Ref_Micro effacées de ce téléphone."
                                },
                                Modifier.weight(1f), ActionRed, WhiteText, 15
                            )
                        }
                    }
                    if (hasRefUrl) {
                        VaselineButton(
                            if (refRefreshing) "Rafraîchissement…"
                            else "Rafraîchir ma base",
                            { refreshRefMicro(announce = true) },
                            Modifier.fillMaxWidth(), GoldPill, InkBlack, 16
                        )
                    }
                }

                // ----- Ciqual embarqué -----
                AlimCard("Ciqual (produits bruts et courants)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlimText("Table embarquée", 17)
                        AlimBadge(
                            if (ciqualFoods.isNotEmpty()) {
                                "${ciqualFoods.size} aliments ✔"
                            } else "embarquée ✔",
                            true
                        )
                    }
                    AlimText(
                        "La table complète est dans l'application " +
                            "(assets/ciqual_mini.json) : recherche " +
                            "instantanée, aucun téléchargement, aucun " +
                            "réseau. Open Food Facts reste pour les " +
                            "produits industriels et de marque.",
                        15
                    )
                    AlimText(
                        "Source : Anses, Table de composition " +
                            "nutritionnelle des aliments Ciqual 2025, " +
                            "Licence Ouverte Etalab 2.0.",
                        14
                    )
                    if (ciqualError != null) {
                        AlimText(ciqualError ?: "", 15)
                    }
                }

                // ----- Hydratation -----
                AlimCard("Hydratation") {
                    AlimField(
                        "Objectif de base (ml par jour)",
                        hydrationBase,
                        { value ->
                            hydrationBase = value.filter { it.isDigit() }
                            hydrationBase.toIntOrNull()
                                ?.takeIf { it in 500..4000 }
                                ?.let { store.hydrationBaseMl = it }
                        }
                    )
                    AlimText(
                        "Objectif du jour = base + 500 ml par tranche de " +
                            "1 000 kcal de dépense Garmin au-delà de " +
                            "2 500 kcal, plafond 4 000 ml. Aujourd'hui : " +
                            "$drinkGoal ml, déjà bu $drinkTotal ml.",
                        15
                    )
                }
            }
        }

        // Quantité manuelle d'une boisson, en dialogue compact.
        manualDrinkType?.let { type ->
            Dialog(onDismissRequest = { manualDrinkType = null }) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = CreamSurface,
                    border = BorderStroke(3.dp, InkBlack),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AlimText(
                            if (type == "Café") {
                                "Autre quantité — Café / Expresso"
                            } else {
                                "Autre quantité — $type"
                            },
                            19
                        )
                        if (type == "Café") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Café", "Expresso").forEach { kind ->
                                    AlimCompactButton(
                                        kind,
                                        { manualCoffeeKind = kind },
                                        Modifier.weight(1f),
                                        if (manualCoffeeKind == kind) {
                                            GoldPill
                                        } else CreamMuted,
                                        InkBlack, 16
                                    )
                                }
                            }
                        }
                        AlimField(
                            "Quantité (ml)",
                            manualDrinkMl[type] ?: "",
                            { value ->
                                manualDrinkMl[type] = value.filter { it.isDigit() }
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AlimCompactButton(
                                "Ajouter",
                                {
                                    addDrink(
                                        if (type == "Café") {
                                            manualCoffeeKind
                                        } else type,
                                        manualDrinkMl[type]?.toIntOrNull() ?: 0
                                    )
                                    manualDrinkMl[type] = ""
                                    manualDrinkType = null
                                },
                                Modifier.weight(1f),
                                ActionGreen, WhiteText, 16
                            )
                            AlimCompactButton(
                                "Annuler",
                                { manualDrinkType = null },
                                Modifier.weight(1f),
                                CreamMuted, InkBlack, 16
                            )
                        }
                    }
                }
            }
        }

        VaselineButton("Retour", onBack, Modifier.fillMaxWidth(), GoldPill, InkBlack, 17)
    }
}

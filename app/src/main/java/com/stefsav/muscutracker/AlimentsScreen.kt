package com.stefsav.muscutracker

// Page « Aliments » — suivi simple calories + macros, demandé le
// 2026-12-30, refondue le même jour en 3 onglets : Alimentation
// (4 repas comme Cockpit), Hydratation (bouteille/tasses visuelles)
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
// Besoin du jour : calories totales Garmin lues dans Health Connect
// (filtre source Garmin, comme Santé Garmin). La dépense monte au
// fil de la journée : l'objectif du matin est provisoire.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import androidx.core.content.FileProvider
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.io.ByteArrayOutputStream
import java.io.File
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val ALIM_PREFS = "muscu_aliments"
private const val ALIM_GARMIN_PACKAGE = "com.garmin.android.apps.connectmobile"
// Modèle Flash gratuit actuel (vérifié 2026-12-30) ; repli sur
// l'alias « latest » si Google renomme le modèle (erreur 404).
private const val GEMINI_MODEL = "gemini-3.8-flash"
private const val GEMINI_MODEL_FALLBACK = "gemini-flash-latest"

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
    Triple("en_cas", "En-cas", 0.10),
    Triple("diner", "Dîner", 0.30)
)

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

    var manualGoalKcal: Int
        get() = prefs.getInt("manual_goal", 2148)
        set(v) = prefs.edit().putInt("manual_goal", v).apply()

    var manualWeightKg: Double
        get() = prefs.getFloat("manual_weight", 63f).toDouble()
        set(v) = prefs.edit().putFloat("manual_weight", v.toFloat()).apply()

    var hydrationBaseMl: Int
        get() = prefs.getInt("hydration_base_ml", 2500)
        set(v) = prefs.edit().putInt("hydration_base_ml", v).apply()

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
    val weightKg: Double? = null,
    val weightSource: String? = null,
    val lastLabel: String? = null,
    val permissionsMissing: Boolean = false,
    val unavailable: Boolean = false
)

private val alimHealthPermissions: Set<String> = setOf(
    HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
    HealthPermission.getReadPermission(WeightRecord::class)
)

private suspend fun readAlimHealth(client: HealthConnectClient): AlimHealth {
    val granted = client.permissionController.getGrantedPermissions()
    val zone = ZoneId.systemDefault()
    val now = Instant.now()
    val startOfToday = LocalDate.now(zone).atStartOfDay(zone).toInstant()
    var kcal: Double? = null
    var weight: Double? = null
    var weightSource: String? = null

    if (granted.contains(HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class))) {
        runCatching {
            val records = client.readRecords(
                ReadRecordsRequest(
                    TotalCaloriesBurnedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfToday, now)
                )
            ).records.filter { it.metadata.dataOrigin.packageName == ALIM_GARMIN_PACKAGE }
            if (records.isNotEmpty()) {
                kcal = records.sumOf { it.energy.inKilocalories }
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
            ).records.firstOrNull()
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

private fun bitmapToJpegBase64(bitmap: Bitmap): String {
    // Réduit à 1024 px max : suffisant pour l'estimation, envoi léger.
    val maxSide = max(bitmap.width, bitmap.height)
    val scaled = if (maxSide > 1024) {
        val ratio = 1024f / maxSide
        Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
            (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
            true
        )
    } else bitmap
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

private fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
}.getOrNull()

// Photo de l'assiette -> liste d'aliments estimés (JSON strict).
// Lève une exception avec un message français en cas d'échec.
private fun analyzePlateWithGemini(apiKey: String, bitmap: Bitmap): List<FoodDraft> {
    val prompt = """
        Tu es un nutritionniste. Analyse la photo de cette assiette et estime
        chaque aliment visible. Réponds UNIQUEMENT avec un objet JSON valide,
        sans texte autour, au format exact :
        {"aliments":[{"nom":"...","grammes":150,"kcal_100g":165,"proteines_100g":31,"glucides_100g":0,"lipides_100g":3.6}]}
        Règles : noms en français, grammes = quantité estimée dans l'assiette,
        valeurs nutritionnelles pour 100 g de l'aliment tel que servi
        (cuit). Si aucun aliment n'est identifiable, réponds {"aliments":[]}.
    """.trimIndent()

    fun callModel(model: String): Pair<Int, String> {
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
                                        .put("data", bitmapToJpegBase64(bitmap))
                                )
                            )
                    )
                )
            )
            .put(
                "generationConfig", JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("temperature", 0.2)
            )
        val conn = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        ).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        // Clé en en-tête uniquement, jamais dans l'URL ni les logs.
        conn.setRequestProperty("x-goog-api-key", apiKey)
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return code to (stream?.bufferedReader()?.readText().orEmpty())
        } finally {
            conn.disconnect()
        }
    }

    var (code, responseBody) = callModel(GEMINI_MODEL)
    if (code == 404) {
        val retry = callModel(GEMINI_MODEL_FALLBACK)
        code = retry.first
        responseBody = retry.second
    }
    when (code) {
        200 -> Unit
        400, 401, 403 -> throw IllegalStateException(
            "Clé Gemini refusée. Vérifie la clé collée dans les réglages de la page."
        )
        429 -> throw IllegalStateException(
            "Quota Gemini gratuit atteint pour le moment. Réessaie plus tard."
        )
        else -> throw IllegalStateException("Gemini a répondu une erreur (code $code). Réessaie.")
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

// Jauge consommé / cible, rouge en dépassement.
@Composable
private fun AlimGauge(label: String, consumed: Double, target: Double, unit: String) {
    val ratio = if (target > 0) (consumed / target).toFloat() else 0f
    val over = consumed > target && target > 0
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AlimText(label, 17)
            AlimText(
                "${fmtNum(consumed)} / ${fmtNum(target)} $unit" +
                    if (over) "  (+${fmtNum(consumed - target)})"
                    else "  (reste ${fmtNum(target - consumed)})",
                16,
                color = if (over) ActionRed else InkBlack
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .background(Color.White, RoundedCornerShape(999.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.coerceIn(0f, 1f))
                    .height(18.dp)
                    .background(
                        if (over) ActionRed else ActionGreen,
                        RoundedCornerShape(999.dp)
                    )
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

// Contenant dessiné qui se remplit : bouteille (eau), tasse (café),
// petite tasse (expresso), mug (infusion). fraction 0..1 = niveau.
@Composable
private fun DrinkShape(type: String, fraction: Float, modifier: Modifier = Modifier) {
    val level = fraction.coerceIn(0f, 1f)
    val liquid = when (type) {
        "Eau" -> Color(0xFF2E9BD6)
        "Café" -> Color(0xFF7A4A21)
        "Expresso" -> Color(0xFF3E2412)
        else -> Color(0xFFB7791F)
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 5f
        when (type) {
            "Eau" -> {
                // Bouteille : bouchon, goulot, épaules, corps arrondi.
                val bodyTop = h * 0.22f
                val bodyLeft = w * 0.22f
                val bodyRight = w * 0.78f
                val bodyBottom = h * 0.97f
                // Liquide dans le corps.
                val fillTop = bodyBottom - (bodyBottom - bodyTop) * level
                if (level > 0f) {
                    drawRoundRect(
                        color = liquid,
                        topLeft = Offset(bodyLeft + stroke, fillTop),
                        size = Size(
                            bodyRight - bodyLeft - stroke * 2,
                            bodyBottom - fillTop - stroke
                        ),
                        cornerRadius = CornerRadius(18f, 18f)
                    )
                }
                // Contour du corps.
                drawRoundRect(
                    color = InkBlack,
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyRight - bodyLeft, bodyBottom - bodyTop),
                    cornerRadius = CornerRadius(22f, 22f),
                    style = Stroke(stroke)
                )
                // Goulot + bouchon.
                drawLine(
                    InkBlack,
                    Offset(w * 0.40f, bodyTop),
                    Offset(w * 0.40f, h * 0.10f),
                    stroke
                )
                drawLine(
                    InkBlack,
                    Offset(w * 0.60f, bodyTop),
                    Offset(w * 0.60f, h * 0.10f),
                    stroke
                )
                drawRoundRect(
                    color = GoldPill,
                    topLeft = Offset(w * 0.36f, h * 0.02f),
                    size = Size(w * 0.28f, h * 0.09f),
                    cornerRadius = CornerRadius(8f, 8f)
                )
                drawRoundRect(
                    color = InkBlack,
                    topLeft = Offset(w * 0.36f, h * 0.02f),
                    size = Size(w * 0.28f, h * 0.09f),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(stroke)
                )
            }
            "Expresso" -> {
                // Petite tasse évasée + anse + soucoupe.
                val top = h * 0.30f
                val bottom = h * 0.78f
                val leftTop = w * 0.14f
                val rightTop = w * 0.72f
                val leftBottom = w * 0.24f
                val rightBottom = w * 0.62f
                val fillTop = bottom - (bottom - top) * level
                if (level > 0f) {
                    val t = (fillTop - top) / (bottom - top)
                    val l = leftTop + (leftBottom - leftTop) * t
                    val r = rightTop + (rightBottom - rightTop) * t
                    val path = Path().apply {
                        moveTo(l + stroke, fillTop)
                        lineTo(r - stroke, fillTop)
                        lineTo(rightBottom - stroke, bottom - stroke)
                        lineTo(leftBottom + stroke, bottom - stroke)
                        close()
                    }
                    drawPath(path, liquid)
                }
                val outline = Path().apply {
                    moveTo(leftTop, top)
                    lineTo(rightTop, top)
                    lineTo(rightBottom, bottom)
                    lineTo(leftBottom, bottom)
                    close()
                }
                drawPath(outline, InkBlack, style = Stroke(stroke))
                // Anse.
                drawArc(
                    color = InkBlack,
                    startAngle = -70f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.66f, h * 0.38f),
                    size = Size(w * 0.30f, h * 0.32f),
                    style = Stroke(stroke)
                )
                // Soucoupe.
                drawLine(
                    InkBlack,
                    Offset(w * 0.08f, h * 0.90f),
                    Offset(w * 0.82f, h * 0.90f),
                    stroke
                )
            }
            "Café" -> {
                // Tasse évasée + anse + soucoupe, plus grande.
                val top = h * 0.16f
                val bottom = h * 0.80f
                val leftTop = w * 0.10f
                val rightTop = w * 0.74f
                val leftBottom = w * 0.22f
                val rightBottom = w * 0.62f
                val fillTop = bottom - (bottom - top) * level
                if (level > 0f) {
                    val t = (fillTop - top) / (bottom - top)
                    val l = leftTop + (leftBottom - leftTop) * t
                    val r = rightTop + (rightBottom - rightTop) * t
                    val path = Path().apply {
                        moveTo(l + stroke, fillTop)
                        lineTo(r - stroke, fillTop)
                        lineTo(rightBottom - stroke, bottom - stroke)
                        lineTo(leftBottom + stroke, bottom - stroke)
                        close()
                    }
                    drawPath(path, liquid)
                }
                val outline = Path().apply {
                    moveTo(leftTop, top)
                    lineTo(rightTop, top)
                    lineTo(rightBottom, bottom)
                    lineTo(leftBottom, bottom)
                    close()
                }
                drawPath(outline, InkBlack, style = Stroke(stroke))
                drawArc(
                    color = InkBlack,
                    startAngle = -70f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.68f, h * 0.26f),
                    size = Size(w * 0.30f, h * 0.40f),
                    style = Stroke(stroke)
                )
                drawLine(
                    InkBlack,
                    Offset(w * 0.04f, h * 0.92f),
                    Offset(w * 0.86f, h * 0.92f),
                    stroke
                )
            }
            else -> {
                // Mug : corps droit arrondi + grande anse.
                val top = h * 0.14f
                val bottom = h * 0.94f
                val left = w * 0.12f
                val right = w * 0.70f
                val fillTop = bottom - (bottom - top) * level
                if (level > 0f) {
                    drawRoundRect(
                        color = liquid,
                        topLeft = Offset(left + stroke, fillTop),
                        size = Size(right - left - stroke * 2, bottom - fillTop - stroke),
                        cornerRadius = CornerRadius(14f, 14f)
                    )
                }
                drawRoundRect(
                    color = InkBlack,
                    topLeft = Offset(left, top),
                    size = Size(right - left, bottom - top),
                    cornerRadius = CornerRadius(18f, 18f),
                    style = Stroke(stroke)
                )
                drawArc(
                    color = InkBlack,
                    startAngle = -75f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(w * 0.62f, h * 0.28f),
                    size = Size(w * 0.34f, h * 0.48f),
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
    var addSource by remember { mutableStateOf("base") }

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

    val journal = remember { mutableStateListOf<FoodEntry>().apply { addAll(store.journalFor(dateKey)) } }
    val drinks = remember { mutableStateListOf<DrinkEntry>().apply { addAll(store.drinksFor(dateKey)) } }
    var recents by remember { mutableStateOf(store.recents()) }

    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<FoodDraft?>(null) }
    var photoDrafts by remember { mutableStateOf<List<FoodDraft>>(emptyList()) }
    var manualCode by remember { mutableStateOf("") }
    val manualDrinkMl = remember {
        androidx.compose.runtime.mutableStateMapOf<String, String>()
    }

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
            health = runCatching { readAlimHealth(client) }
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

    fun searchOffByName() {
        if (busy || offQuery.trim().length < 3) return
        busy = true
        offSearched = false
        message = "Recherche « ${offQuery.trim()} » dans Open Food Facts…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { searchOpenFoodFactsByName(offQuery) }
            }
            busy = false
            offSearched = true
            result.onSuccess { found ->
                offResults = found
                message = if (found.isEmpty()) {
                    "Aucun produit Open Food Facts pour « ${offQuery.trim()} ». " +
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
    fun analyzePhoto(bitmap: Bitmap) {
        val key = store.geminiKey
        if (key.isBlank()) {
            message = "Il faut d'abord coller ta clé Gemini gratuite dans " +
                "l'onglet Paramètres."
            tab = "parametres"
            return
        }
        busy = true
        message = "Analyse de la photo par Gemini…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { analyzePlateWithGemini(key, bitmap) }
            }
            busy = false
            result.onSuccess { drafts ->
                if (drafts.isEmpty()) {
                    message = "Gemini n'a reconnu aucun aliment sur la photo. " +
                        "Réessaie avec une photo de dessus, bien éclairée."
                } else {
                    message = null
                    photoDrafts = drafts
                }
            }.onFailure { e ->
                message = e.message ?: "Analyse impossible. Réessaie."
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val bitmap = loadBitmapFromUri(context, uri)
            if (bitmap == null) message = "Photo illisible, choisis-en une autre."
            else analyzePhoto(bitmap)
        }
    }

    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingPhotoUri
        if (success && uri != null) {
            val bitmap = loadBitmapFromUri(context, uri)
            if (bitmap == null) message = "Photo illisible, réessaie."
            else analyzePhoto(bitmap)
        }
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
    val garminKcal = health.garminKcalToday
    val goalKcal = if (garminKcal != null) {
        (garminKcal + modeDelta).roundToInt().coerceAtLeast(0)
    } else {
        (parseNum(manualGoal).roundToInt() + modeDelta).coerceAtLeast(0)
    }
    val weightKg = health.weightKg ?: parseNum(manualWeight).takeIf { it > 0 } ?: 63.0
    val targetProt = 2.0 * weightKg
    val targetLip = 1.0 * weightKg
    val targetGluc = max(
        0.0,
        (goalKcal - targetProt * 4 - targetLip * 9) / 4.0
    )
    val eatenKcal = journal.sumOf { it.kcal }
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
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Alimentation",
            style = TextStyle(
                fontFamily = VaselineFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 28.sp,
                color = WhiteText
            )
        )
        AlimText(
            "Repas, hydratation et paramètres. Tout reste sur ton téléphone.",
            16, color = CreamSurface
        )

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
                    15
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

        when (tab) {
            // ================= ALIMENTATION =================
            "alimentation" -> {
                // ----- Résumé du jour -----
                AlimCard("Besoin du jour") {
                    if (garminKcal != null) {
                        AlimText(
                            "Dépense Garmin du jour : ${fmtNum(garminKcal)} kcal" +
                                (health.lastLabel?.let { " (lue à $it)" } ?: "")
                        )
                        AlimText(
                            "La dépense monte au fil de la journée : l'objectif " +
                                "du matin est provisoire, il grandit avec ton activité.",
                            15
                        )
                    } else {
                        AlimText(
                            "Pas de dépense Garmin lue pour l'instant" +
                                if (health.unavailable) " (Health Connect indisponible)."
                                else " (montre pas encore synchronisée ?)."
                        )
                        AlimText(
                            "Objectif de secours utilisé : ${fmtNum(parseNum(manualGoal))} kcal " +
                                "(modifiable dans l'onglet Paramètres).",
                            15
                        )
                    }
                    AlimText(
                        "Mode : $modeLabel • Objectif : $goalKcal kcal • " +
                            "Poids : ${fmtNum(weightKg, 1)} kg" +
                            (health.weightSource?.let { " (via $it)" } ?: " (manuel)"),
                        16
                    )
                    AlimGauge("🔥 Calories", eatenKcal, goalKcal.toDouble(), "kcal")
                    AlimGauge("🥩 Protéines (2 g/kg)", eatenProt, targetProt, "g")
                    AlimGauge("🍞 Glucides (le reste)", eatenGluc, targetGluc, "g")
                    AlimGauge("🥑 Lipides (1 g/kg)", eatenLip, targetLip, "g")
                    VaselineButton(
                        "Relire la dépense Garmin",
                        { refreshHealth() },
                        Modifier.fillMaxWidth(), GoldPill, InkBlack, 17
                    )
                }

                // ----- Les 4 repas -----
                ALIM_MEALS.forEach { (mealKey, label, share) ->
                    val entries = journal.filter { it.meal == mealKey }
                    val mealKcal = entries.sumOf { it.kcal }
                    val mealTarget = goalKcal * share
                    AlimCard(label) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlimText(
                                "${fmtNum(mealKcal)} / ${fmtNum(mealTarget)} kcal " +
                                    "(${fmtNum(share * 100)} % du jour)",
                                17
                            )
                            AlimBadge(
                                if (mealKcal <= mealTarget) "dans la cible"
                                else "+${fmtNum(mealKcal - mealTarget)} kcal",
                                mealKcal <= mealTarget
                            )
                        }
                        AlimText(
                            "P ${fmtNum(entries.sumOf { it.prot }, 1)} g • " +
                                "G ${fmtNum(entries.sumOf { it.gluc }, 1)} g • " +
                                "L ${fmtNum(entries.sumOf { it.lip }, 1)} g",
                            15
                        )
                        if (entries.isEmpty()) {
                            AlimText("Rien pour l'instant dans ce repas.", 15)
                        } else {
                            entries.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        AlimText("${entry.name} • ${fmtNum(entry.grams)} g", 17)
                                        AlimText(
                                            "${fmtNum(entry.kcal)} kcal • P ${fmtNum(entry.prot, 1)} • " +
                                                "G ${fmtNum(entry.gluc, 1)} • L ${fmtNum(entry.lip, 1)}",
                                            15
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
                                                fontSize = 18.sp,
                                                color = WhiteText
                                            ),
                                            modifier = Modifier.padding(
                                                horizontal = 14.dp, vertical = 6.dp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        VaselineButton(
                            "+ Ajouter au ${label.lowercase(Locale.FRANCE)}",
                            {
                                targetMeal = mealKey
                                message = "Ajout pour le repas « $label » : " +
                                    "choisis la source dans la carte ci-dessous."
                            },
                            Modifier.fillMaxWidth(),
                            if (targetMeal == mealKey) ActionGreen else GoldPill,
                            if (targetMeal == mealKey) WhiteText else InkBlack,
                            17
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
                    AlimText("Source de l'aliment :", 15)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "base" to "Ma base",
                            "off" to "Open Food Facts",
                            "code" to "Code-barres"
                        ).forEach { (value, label) ->
                            VaselineButton(
                                label,
                                { addSource = value },
                                Modifier.weight(1f),
                                if (addSource == value) GoldPill else CreamMuted,
                                InkBlack,
                                14
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "photo" to "Photo",
                            "manuel" to "Manuel",
                            "recents" to "Récents"
                        ).forEach { (value, label) ->
                            VaselineButton(
                                label,
                                { addSource = value },
                                Modifier.weight(1f),
                                if (addSource == value) GoldPill else CreamMuted,
                                InkBlack,
                                14
                            )
                        }
                    }

                    when (addSource) {
                        // --- Ma base Ref_Micro ---
                        "base" -> {
                            AlimText("Source : ta base Ref_Micro (Sheet Cockpit).", 15)
                            AlimField(
                                "Rechercher dans ma base Ref_Micro",
                                refQuery,
                                { refQuery = it },
                                numeric = false
                            )
                            if (!hasRefUrl) {
                                AlimText(
                                    "Pour chercher dans ta base, colle l'adresse " +
                                        "de ton Apps Script Cockpit dans l'onglet " +
                                        "Paramètres. Elle reste sur ton téléphone.",
                                    15
                                )
                                VaselineButton(
                                    "Ouvrir les Paramètres",
                                    { tab = "parametres" },
                                    Modifier.fillMaxWidth(), CreamMuted, InkBlack, 16
                                )
                            } else {
                                val refDateLabel = if (refUpdatedAt > 0) {
                                    DateTimeFormatter.ofPattern("dd/MM à HH:mm")
                                        .withZone(ZoneId.systemDefault())
                                        .format(Instant.ofEpochMilli(refUpdatedAt))
                                } else null
                                AlimText(
                                    if (refFoods.isEmpty()) {
                                        "Base Ref_Micro pas encore téléchargée sur ce téléphone."
                                    } else {
                                        "Ma base : ${refFoods.size} aliments" +
                                            (refDateLabel?.let { " • mise à jour le $it" } ?: "") +
                                            " • recherche possible hors-ligne."
                                    },
                                    15
                                )
                                val queryWords = normalizeSearch(refQuery)
                                    .split(" ").filter { it.isNotBlank() }
                                if (normalizeSearch(refQuery).length >= 2 &&
                                    queryWords.isNotEmpty()
                                ) {
                                    val results = refFoods.filter { food ->
                                        val haystack =
                                            normalizeSearch("${food.cle} ${food.nom}")
                                        queryWords.all { word -> haystack.contains(word) }
                                    }
                                    AlimText(
                                        if (results.isEmpty()) {
                                            "Aucun aliment de ta base ne correspond " +
                                                "à « $refQuery »."
                                        } else {
                                            "${results.size} sur ${refFoods.size} — " +
                                                "touche un aliment pour le pré-remplir :"
                                        },
                                        15
                                    )
                                    results.take(20).forEach { food ->
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = CreamMuted,
                                            border = BorderStroke(2.dp, InkBlack),
                                            modifier = Modifier.fillMaxWidth().clickable {
                                                draft = FoodDraft(
                                                    name = food.nom,
                                                    grams = "100",
                                                    kcal100 = fmtNum(food.kcal100, 1)
                                                        .replace(',', '.'),
                                                    prot100 = fmtNum(food.prot100, 1)
                                                        .replace(',', '.'),
                                                    gluc100 = fmtNum(food.gluc100, 1)
                                                        .replace(',', '.'),
                                                    lip100 = fmtNum(food.lip100, 1)
                                                        .replace(',', '.'),
                                                    source = "Ref_Micro"
                                                )
                                                refQuery = ""
                                                message = "${food.nom} pré-rempli depuis " +
                                                    "ta base Ref_Micro : ajuste les " +
                                                    "grammes ci-dessous, puis valide " +
                                                    "dans le ${mealLabel(targetMeal).lowercase(Locale.FRANCE)}."
                                            }
                                        ) {
                                            AlimText(
                                                "${food.nom} • ${fmtNum(food.kcal100)} kcal/100 g • " +
                                                    "P ${fmtNum(food.prot100, 1)} • " +
                                                    "G ${fmtNum(food.gluc100, 1)} • " +
                                                    "L ${fmtNum(food.lip100, 1)}",
                                                16,
                                                modifier = Modifier.padding(
                                                    horizontal = 14.dp, vertical = 8.dp
                                                )
                                            )
                                        }
                                    }
                                    if (results.size > 20) {
                                        AlimText(
                                            "… et ${results.size - 20} autres : " +
                                                "précise ta recherche.",
                                            15
                                        )
                                    }
                                }
                            }
                        }

                        // --- Open Food Facts par nom ---
                        "off" -> {
                            AlimText(
                                "Source : Open Food Facts, la base publique " +
                                    "des produits. Tape le nom de l'aliment :",
                                15
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                AlimField(
                                    "Nom de l'aliment (3 lettres min.)",
                                    offQuery,
                                    { offQuery = it },
                                    Modifier.weight(1.6f),
                                    numeric = false
                                )
                                VaselineButton(
                                    if (busy) "…" else "Chercher",
                                    { searchOffByName() },
                                    Modifier.weight(1f), GoldPill, InkBlack, 17
                                )
                            }
                            if (offSearched && offResults.isEmpty()) {
                                AlimText(
                                    "Aucun résultat. Essaie un nom plus simple " +
                                        "(ex. « yaourt nature »), ou passe par " +
                                        "ta base Ref_Micro.",
                                    15
                                )
                            }
                            offResults.forEach { result ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = CreamMuted,
                                    border = BorderStroke(2.dp, InkBlack),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        draft = result
                                        message = "${result.name} pré-rempli depuis " +
                                            "Open Food Facts : vérifie les valeurs, " +
                                            "ajuste les grammes, puis valide dans " +
                                            "le ${mealLabel(targetMeal).lowercase(Locale.FRANCE)}."
                                    }
                                ) {
                                    AlimText(
                                        "${result.name} • " +
                                            "${result.kcal100.ifBlank { "?" }} kcal/100 g • " +
                                            "P ${result.prot100.ifBlank { "?" }} • " +
                                            "G ${result.gluc100.ifBlank { "?" }} • " +
                                            "L ${result.lip100.ifBlank { "?" }}",
                                        16,
                                        modifier = Modifier.padding(
                                            horizontal = 14.dp, vertical = 8.dp
                                        )
                                    )
                                }
                            }
                        }

                        // --- Code-barres ---
                        "code" -> {
                            AlimText(
                                "Source : Open Food Facts par code-barres.",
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

                        // --- Récents ---
                        else -> {
                            AlimText(
                                "Source : tes aliments récents, touche " +
                                    "pour réutiliser.",
                                15
                            )
                            if (recents.isEmpty()) {
                                AlimText("Aucun aliment récent pour l'instant.", 15)
                            }
                            recents.take(8).forEach { recent ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = CreamMuted,
                                    border = BorderStroke(2.dp, InkBlack),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        draft = FoodDraft(
                                            name = recent.name,
                                            grams = fmtNum(recent.grams)
                                                .replace(',', '.'),
                                            kcal100 = fmtNum(recent.kcal100, 1)
                                                .replace(',', '.'),
                                            prot100 = fmtNum(recent.prot100, 1)
                                                .replace(',', '.'),
                                            gluc100 = fmtNum(recent.gluc100, 1)
                                                .replace(',', '.'),
                                            lip100 = fmtNum(recent.lip100, 1)
                                                .replace(',', '.'),
                                            source = recent.source
                                        )
                                    }
                                ) {
                                    AlimText(
                                        "${recent.name} • ${fmtNum(recent.grams)} g • " +
                                            "${fmtNum(recent.kcal)} kcal",
                                        16,
                                        modifier = Modifier.padding(
                                            horizontal = 14.dp, vertical = 8.dp
                                        )
                                    )
                                }
                            }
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
            "hydratation" -> {
                AlimCard("Hydratation du jour") {
                    AlimGauge(
                        "💧 Boissons du jour",
                        drinkTotal.toDouble(), drinkGoal.toDouble(), "ml"
                    )
                    AlimText(
                        "Objectif $drinkGoal ml (base $drinkBase ml" +
                            if (drinkGoal > drinkBase) {
                                " + bonus dépense Garmin"
                            } else "" +
                            "). Reste ${max(0, drinkGoal - drinkTotal)} ml " +
                            "toutes boissons confondues.",
                        15
                    )
                    if (drinks.isNotEmpty()) {
                        AlimText(
                            "Dernières prises : " + drinks.takeLast(6)
                                .joinToString(" • ") {
                                    "${it.type} ${it.ml} ml (${it.timeLabel})"
                                },
                            15
                        )
                        VaselineButton(
                            "Annuler la dernière boisson",
                            {
                                drinks.removeAt(drinks.lastIndex)
                                saveDrinks()
                            },
                            Modifier.fillMaxWidth(), CreamMuted, InkBlack, 16
                        )
                    }
                }

                // Une carte visuelle par boisson : contenant dessiné
                // qui se remplit, ml du jour, prises, boutons.
                // Échelles : eau vers l'objectif du jour ; café tasse
                // pleine à 500 ml, expresso à 120 ml, infusion mug
                // plein à 750 ml (repères visuels, pas des objectifs).
                val drinkDefs = listOf(
                    Triple("Eau", listOf(250, 500, 800, 1000), drinkGoal),
                    Triple("Café", listOf(160, 180), 500),
                    Triple("Expresso", listOf(30, 60), 120),
                    Triple("Infusion", listOf(250), 750)
                )
                drinkDefs.chunked(2).forEach { pair ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        pair.forEach { (type, amounts, scaleMl) ->
                            val typeDrinks = drinks.filter { it.type == type }
                            val typeMl = typeDrinks.sumOf { it.ml }
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp),
                                color = CreamSurface,
                                border = BorderStroke(3.dp, InkBlack)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = GoldPill,
                                        border = BorderStroke(2.dp, InkBlack)
                                    ) {
                                        AlimText(
                                            type.uppercase(Locale.FRANCE), 15,
                                            modifier = Modifier.padding(
                                                horizontal = 12.dp, vertical = 4.dp
                                            )
                                        )
                                    }
                                    DrinkShape(
                                        type = type,
                                        fraction = if (scaleMl > 0) {
                                            typeMl.toFloat() / scaleMl
                                        } else 0f,
                                        modifier = Modifier.size(
                                            width = 92.dp, height = 128.dp
                                        )
                                    )
                                    AlimText("$typeMl ml", 20)
                                    AlimText(
                                        when {
                                            typeDrinks.isEmpty() -> "aucune prise"
                                            typeDrinks.size == 1 -> "1 prise"
                                            else -> "${typeDrinks.size} prises"
                                        } + if (type == "Eau") {
                                            " • objectif $drinkGoal ml"
                                        } else "",
                                        14
                                    )
                                    amounts.chunked(2).forEach { rowAmounts ->
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.spacedBy(6.dp)
                                        ) {
                                            rowAmounts.forEach { ml ->
                                                VaselineButton(
                                                    "+$ml",
                                                    { addDrink(type, ml) },
                                                    Modifier.weight(1f),
                                                    GoldPill, InkBlack, 15
                                                )
                                            }
                                            if (rowAmounts.size == 1) {
                                                Box(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                    Row(
                                        horizontalArrangement =
                                            Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        AlimField(
                                            "Autre (ml)",
                                            manualDrinkMl[type] ?: "",
                                            { value ->
                                                manualDrinkMl[type] =
                                                    value.filter { it.isDigit() }
                                            },
                                            Modifier.weight(1.2f)
                                        )
                                        VaselineButton(
                                            "OK",
                                            {
                                                addDrink(
                                                    type,
                                                    manualDrinkMl[type]
                                                        ?.toIntOrNull() ?: 0
                                                )
                                                manualDrinkMl[type] = ""
                                            },
                                            Modifier.weight(1f),
                                            ActionGreen, WhiteText, 15
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                AlimText(
                    "La bouteille se remplit vers ton objectif du jour. " +
                        "Tasse, petite tasse et mug montrent le volume bu " +
                        "(repères : café plein à 500 ml, expresso à 120 ml, " +
                        "infusion à 750 ml) — ce ne sont pas des objectifs.",
                    15, color = CreamSurface
                )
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
                        "Besoin du jour = dépense Garmin totale (Health " +
                            "Connect, source Garmin) + mode ci-dessous. " +
                            "Protéines 2 g/kg, lipides 1 g/kg, glucides = " +
                            "le reste des calories.",
                        15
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
                        "Secours utilisés seulement si Garmin / Health " +
                            "Connect ne donne pas la dépense ou le poids. " +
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

        VaselineButton("Retour", onBack, Modifier.fillMaxWidth(), GoldPill, InkBlack, 19)
    }
}

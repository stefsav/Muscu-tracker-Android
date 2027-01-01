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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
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
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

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
    val hasAnyGarminData: Boolean = false,
    // Forme du jour (meme esprit que Cockpit, donnees Health Connect) :
    val sleepMinutes: Long? = null,
    val deepRemMinutes: Long? = null,
    val restingHr: Long? = null
)

// Points progressifs entre ancres (valeur -> points), comme Cockpit.
private fun formePoints(value: Double, anchors: List<Pair<Double, Double>>): Double {
    if (value <= anchors.first().first) return anchors.first().second
    if (value >= anchors.last().first) return anchors.last().second
    for (i in 1 until anchors.size) {
        val (x1, y1) = anchors[i - 1]
        val (x2, y2) = anchors[i]
        if (value <= x2) return y1 + (y2 - y1) * (value - x1) / (x2 - x1)
    }
    return anchors.last().second
}

// Score /100 : sommeil 55 %, phases profond+paradoxal 20 %, FC repos 25 %.
// Pas de Body Battery / VFC / stress dans Health Connect : score plus
// simple que Cockpit, renormalise si un indicateur manque.
private fun formeScore(snapshot: SanteSnapshot): Int? {
    var total = 0.0
    var weight = 0.0
    snapshot.sleepMinutes?.let { minutes ->
        total += 0.55 * formePoints(
            minutes / 60.0,
            listOf(3.0 to 5.0, 4.0 to 20.0, 5.0 to 40.0, 6.0 to 60.0, 7.0 to 80.0, 8.0 to 95.0, 9.0 to 100.0)
        )
        weight += 0.55
    }
    val sleep = snapshot.sleepMinutes
    val deepRem = snapshot.deepRemMinutes
    if (sleep != null && sleep > 0 && deepRem != null) {
        total += 0.20 * formePoints(
            deepRem * 100.0 / sleep,
            listOf(10.0 to 20.0, 20.0 to 50.0, 30.0 to 75.0, 40.0 to 95.0, 50.0 to 100.0)
        )
        weight += 0.20
    }
    snapshot.restingHr?.let { hr ->
        total += 0.25 * formePoints(
            hr.toDouble(),
            listOf(38.0 to 100.0, 43.0 to 90.0, 48.0 to 70.0, 53.0 to 50.0, 58.0 to 30.0, 65.0 to 10.0)
        )
        weight += 0.25
    }
    if (weight == 0.0) return null
    return (total / weight).toInt().coerceIn(0, 100)
}

@Composable
private fun FormeDuJourCard(snapshot: SanteSnapshot) {
    val score = formeScore(snapshot) ?: return
    val context = LocalContext.current
    val levels = listOf(
        Triple("pleine", R.drawable.forme_pleine, "Pleine"),
        Triple("moyenne", R.drawable.forme_moyenne, "Moyenne"),
        Triple("legere", R.drawable.forme_legere, "Légère"),
        Triple("repos", R.drawable.forme_repos, "Repos")
    )
    val levelKey = when {
        score >= 75 -> "pleine"
        score >= 60 -> "moyenne"
        score >= 45 -> "legere"
        else -> "repos"
    }
    val verdict = when (levelKey) {
        "pleine" -> "Prêt pour l'intensité"
        "moyenne" -> "Séance normale, écoute-toi"
        "legere" -> "Que du léger aujourd'hui"
        else -> "Récupération conseillée"
    }
    val imageRes = levels.first { it.first == levelKey }.second
    // Images personnalisees importees depuis la galerie (une par niveau),
    // stockees sur le telephone ; sinon les dessins par defaut.
    var imagesVersion by remember { mutableStateOf(0) }
    fun customFile(key: String) =
        File(File(context.filesDir, "forme").apply { mkdirs() }, "forme_$key.png")
    val customBitmap = remember(levelKey, imagesVersion) {
        val file = customFile(levelKey)
        if (file.exists()) runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        else null
    }
    val hasCustom = remember(imagesVersion) { levels.any { customFile(it.first).exists() } }
    var importKey by remember { mutableStateOf<String?>(null) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val key = importKey
        if (uri != null && key != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    customFile(key).outputStream().use { input.copyTo(it) }
                }
            }
            imagesVersion++
        }
        importKey = null
    }
    // Creation du personnage par Gemini (comme Tchin-Tchin) : photo du
    // visage -> 4 niveaux muscu/halteres, ecrits dans les memes fichiers
    // que l'import galerie. Cle reutilisee depuis Alimentation > Parametres.
    val scope = rememberCoroutineScope()
    var generating by remember { mutableStateOf(false) }
    // Genre du personnage : celui deja selectionne dans le profil de
    // l'app (muscu_tracker_prefs / profile_is_male). Tenue du prompt :
    // homme = debardeur rouge + short noir ; femme = brassiere rouge
    // + leggings noirs.
    val personnageFemme = remember {
        !context.getSharedPreferences("muscu_tracker_prefs", Context.MODE_PRIVATE)
            .getBoolean("profile_is_male", true)
    }
    var genMessage by remember { mutableStateOf<String?>(null) }
    var genError by remember { mutableStateOf(false) }
    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null && !generating) {
            val apiKey = context.getSharedPreferences("muscu_aliments", Context.MODE_PRIVATE)
                .getString("gemini_key", "")?.trim().orEmpty()
            if (apiKey.isBlank()) {
                genError = true
                genMessage = "Pas de clé Gemini : colle-la d'abord dans Alimentation > Paramètres, puis reviens ici."
            } else {
                generating = true
                genError = false
                genMessage = "Préparation de la photo…"
                scope.launch {
                    try {
                        val photoBase64 = withContext(Dispatchers.IO) {
                            prepareFormePhotoBase64(context, uri)
                        }
                        generateFormeCharacters(context, apiKey, photoBase64, personnageFemme) { msg ->
                            genMessage = msg
                        }
                        imagesVersion++
                        genError = false
                        genMessage = "✅ Ton personnage muscu est créé ! Il s'affiche selon ta forme du jour."
                    } catch (e: CancellationException) {
                        genError = true
                        genMessage = "Génération annulée."
                    } catch (e: Exception) {
                        genError = true
                        genMessage = e.message ?: "Génération impossible. Réessaie."
                    } finally {
                        generating = false
                    }
                }
            }
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = SanteCream,
        border = BorderStroke(3.dp, SanteInk)
    ) {
        Column {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Style Cockpit : pastille jaune, verdict + score, lignes
            // d'indicateurs avec point colore, grand personnage.
            Surface(shape = RoundedCornerShape(999.dp), color = SanteGold) {
                Text(
                    "♥  FORME DU JOUR",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 15.sp,
                        color = SanteInk
                    )
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    verdict,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 24.sp,
                        color = SanteInk
                    )
                )
                Text(
                    "$score/100",
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 34.sp,
                        color = when {
                            score >= 75 -> SanteGreen
                            score >= 60 -> Color(0xFFF59E0B)
                            score >= 45 -> Color(0xFFEA580C)
                            else -> Color(0xFFDC2626)
                        }
                    )
                )
            }
            val indicators = mutableListOf<Triple<String, String, Double>>()
            snapshot.sleepMinutes?.let { minutes ->
                indicators += Triple(
                    "Sommeil",
                    santeFmtDuration(Duration.ofMinutes(minutes)),
                    formePoints(
                        minutes / 60.0,
                        listOf(3.0 to 5.0, 4.0 to 20.0, 5.0 to 40.0, 6.0 to 60.0, 7.0 to 80.0, 8.0 to 95.0, 9.0 to 100.0)
                    )
                )
            }
            val sleepMin = snapshot.sleepMinutes
            val deepRemMin = snapshot.deepRemMinutes
            if (sleepMin != null && sleepMin > 0 && deepRemMin != null) {
                val share = deepRemMin * 100.0 / sleepMin
                indicators += Triple(
                    "Profond + paradoxal",
                    "${santeFmtDuration(Duration.ofMinutes(deepRemMin))} • ${share.toInt()} %",
                    formePoints(
                        share,
                        listOf(10.0 to 20.0, 20.0 to 50.0, 30.0 to 75.0, 40.0 to 95.0, 50.0 to 100.0)
                    )
                )
            }
            snapshot.restingHr?.let { hr ->
                indicators += Triple(
                    "FC repos",
                    "~$hr bpm",
                    formePoints(
                        hr.toDouble(),
                        listOf(38.0 to 100.0, 43.0 to 90.0, 48.0 to 70.0, 53.0 to 50.0, 58.0 to 30.0, 65.0 to 10.0)
                    )
                )
            }
            indicators.forEach { (label, value, points) ->
                val dotColor = when {
                    points >= 70 -> SanteGreen
                    points >= 45 -> Color(0xFFF59E0B)
                    else -> Color(0xFFDC2626)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(14.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(dotColor)
                    )
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = dotColor
                        )
                    )
                    Text(
                        value,
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = SanteInk
                        )
                    )
                }
            }
            if (customBitmap != null) {
                Image(
                    bitmap = customBitmap.asImageBitmap(),
                    contentDescription = "Forme du jour",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.75f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SanteWhite)
                )
            } else {
                Image(
                    painter = painterResource(imageRes),
                    contentDescription = "Forme du jour",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.75f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SanteWhite)
                )
            }
            Text(
                "Score simplifié Health Connect (sommeil + phases + FC repos) : " +
                    "Garmin n'y écrit ni Body Battery, ni VFC, ni stress. " +
                    "Cockpit reste la référence complète.",
                style = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = SanteInk.copy(alpha = 0.65f)
                )
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "🖼️ Tes images du personnage (galerie) :",
                style = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = SanteInk.copy(alpha = 0.8f)
                )
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                levels.forEach { (key, _, label) ->
                    VaselineButton(
                        label,
                        {
                            importKey = key
                            importLauncher.launch("image/*")
                        },
                        Modifier.weight(1f),
                        if (key == levelKey) SanteGold else SanteCream,
                        SanteInk,
                        13
                    )
                }
            }
            if (hasCustom) {
                VaselineButton(
                    "Revenir aux dessins par défaut",
                    {
                        levels.forEach { runCatching { customFile(it.first).delete() } }
                        imagesVersion++
                    },
                    Modifier.fillMaxWidth(),
                    SanteCream,
                    SanteInk,
                    14
                )
            }
            Text(
                "🎨 Créer mon personnage (Gemini) :",
                style = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = SanteInk.copy(alpha = 0.8f)
                )
            )
            Text(
                "À partir d'une photo de ton visage, Gemini dessine ton personnage " +
                    "muscu aux haltères pour les 4 niveaux de forme. La photo transite " +
                    "par Google pour la génération. Utilise ta clé Gemini d'Alimentation > " +
                    "Paramètres. Attention : les clés gratuites ont un quota image à 0 " +
                    "(facturation à activer sur le projet de la clé dans Google AI Studio) ; " +
                    "sinon, génère les images gratuitement dans l'app Gemini et importe-les " +
                    "avec les boutons galerie ci-dessus.",
                style = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = SanteInk.copy(alpha = 0.65f)
                )
            )
            Text(
                if (personnageFemme)
                    "Genre du profil : Femme — tenue brassière rouge et leggings noirs."
                else
                    "Genre du profil : Homme — tenue débardeur rouge et short noir.",
                style = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = SanteInk.copy(alpha = 0.65f)
                )
            )
            VaselineButton(
                if (generating) "⏳ Génération en cours…" else "📷 Photo de mon visage",
                { if (!generating) photoLauncher.launch("image/*") },
                Modifier.fillMaxWidth(),
                SanteGold,
                SanteInk,
                15
            )
            genMessage?.let { msg ->
                Text(
                    msg,
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = if (genError) Color(0xFFDC2626) else SanteInk
                    )
                )
            }
        }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────
// Creation du personnage Forme du jour par Gemini (comme Tchin-Tchin).
// Modele gemini-2.5-flash-image, repli gemini-3.1-flash-image sur 404,
// en-tete x-goog-api-key, parts texte + inlineData, responseModalities
// ["TEXT","IMAGE"], aspectRatio 3:4, image base64 dans la reponse.
// Cle : celle d'Alimentation > Parametres (muscu_aliments / gemini_key),
// jamais dans le code. La photo transite par Google (4 appels).
// Les 4 images ne sont ecrites que si tout reussit.
// ─────────────────────────────────────────────────────────────────────────

private class FormeGenerationException(message: String) : Exception(message)

private fun formeCharacterPrompt(levelKey: String, femme: Boolean): String {
    val subject = if (femme) "She" else "He"
    val outfit = if (femme)
        "She wears a red sports bra (brassière de sport), black leggings and running " +
            "shoes, like a women's gym outfit, athletic feminine build, hair tied up " +
            "in a ponytail if she has long hair. "
    else
        "He wears a red tank top, black shorts and running shoes, like a gym outfit. "
    val scene = when (levelKey) {
        "pleine" ->
            "$subject is lifting two BIG heavy dumbbells overhead with both arms fully extended, " +
                "huge proud smile, bursting with energy. " +
                "Speech bubble with the exact French text: « EN PLEINE FORME ! ». " +
                "Next to ${if (femme) "her" else "him"}, a green battery icon showing exactly: 100%"
        "moyenne" ->
            "$subject is lifting two medium dumbbells halfway up, elbows bent, tired but motivated " +
                "smile, one small sweat drop on the forehead. " +
                "Speech bubble with the exact French text: « EN FORME… MAIS PAS TROP ! ». " +
                "Next to ${if (femme) "her" else "him"}, a yellow battery icon showing exactly: 60%"
        "legere" ->
            "$subject is lifting two tiny light pink dumbbells with great effort, exhausted face, " +
                "heavy eyelids, a big sweat drop on the forehead. " +
                "Speech bubble with the exact French text: « ÇA VA… QUE DU LÉGER ! ». " +
                "Next to ${if (femme) "her" else "him"}, an orange battery icon showing exactly: 25%"
        else ->
            "$subject is slumped asleep on a gym weight bench, head tilted back, mouth open, " +
                "dumbbells dropped on the floor beside the bench, floating Zzz letters. " +
                "Speech bubble with the exact French text: « REPOS CONSEILLÉ - BATTERIE VIDE ! ». " +
                "Next to ${if (femme) "her" else "him"}, a red empty battery icon showing exactly: 0%"
    }
    return "Turn the person in this photo into a full-body Franco-Belgian comic book " +
        "caricature, clean black ink outlines, warm watercolor colors. Keep exactly the " +
        "same person: same recognizable face, same hair or baldness, same glasses if worn, " +
        "same skin and eye color. " + outfit + "Plain white background, full body visible, portrait orientation. " +
        "The speech bubble text must be written exactly as given, in French, clearly readable. " +
        scene
}

// Decode la photo, corrige l'orientation EXIF, reduit a 1024 px max,
// renvoie un JPEG base64. decodeStream renvoie null en mode
// inJustDecodeBounds : on teste l'ouverture du flux, pas le resultat.
private fun prepareFormePhotoBase64(context: Context, uri: Uri): String {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = resolver.openInputStream(uri)
        ?: throw FormeGenerationException("Impossible de lire la photo choisie.")
    boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw FormeGenerationException("Impossible de lire la photo choisie.")
    }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    var bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: throw FormeGenerationException("Impossible de lire la photo choisie.")
    val rotation = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    }.getOrDefault(0f)
    if (rotation != 0f) {
        val matrix = Matrix().apply { postRotate(rotation) }
        bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
    val maxSide = maxOf(bitmap.width, bitmap.height)
    if (maxSide > 1024) {
        val ratio = 1024f / maxSide
        bitmap = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

private suspend fun generateFormeCharacters(
    context: Context,
    apiKey: String,
    photoBase64: String,
    femme: Boolean,
    onProgress: (String) -> Unit
) {
    val levels = listOf(
        "pleine" to "pleine forme",
        "moyenne" to "forme moyenne",
        "legere" to "forme légère",
        "repos" to "repos"
    )
    val generated = mutableMapOf<String, ByteArray>()
    for ((index, level) in levels.withIndex()) {
        coroutineContext.ensureActive()
        onProgress("Génération ${index + 1}/4 : ${level.second}…")
        generated[level.first] = callFormeGeminiImage(
            apiKey, photoBase64, formeCharacterPrompt(level.first, femme)
        )
    }
    withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "forme").apply { mkdirs() }
        generated.forEach { (key, bytes) ->
            val target = File(dir, "forme_$key.png")
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
        }
    }
}

private class FormeModelNotFoundException : Exception()

private suspend fun callFormeGeminiImage(
    apiKey: String,
    photoBase64: String,
    prompt: String
): ByteArray {
    var lastError: FormeGenerationException? = null
    for (model in listOf("gemini-2.5-flash-image", "gemini-3.1-flash-image")) {
        try {
            return callFormeGeminiModel(model, apiKey, photoBase64, prompt)
        } catch (e: FormeModelNotFoundException) {
            lastError = FormeGenerationException(
                "Modèle image Gemini introuvable pour cette clé. Vérifie que la clé vient bien de Google AI Studio."
            )
        }
    }
    throw lastError ?: FormeGenerationException("Génération impossible.")
}

private suspend fun callFormeGeminiModel(
    model: String,
    apiKey: String,
    photoBase64: String,
    prompt: String
): ByteArray = withContext(Dispatchers.IO) {
    val body = JSONObject().apply {
        put("contents", JSONArray().put(JSONObject().apply {
            put("parts", JSONArray().apply {
                put(JSONObject().put("text", prompt))
                put(JSONObject().put("inlineData", JSONObject().apply {
                    put("mimeType", "image/jpeg")
                    put("data", photoBase64)
                }))
            })
        }))
        put("generationConfig", JSONObject().apply {
            put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
            put("imageConfig", JSONObject().put("aspectRatio", "3:4"))
        })
    }.toString()
    val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
    var connection: HttpURLConnection? = null
    try {
        connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        val conn = connection
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        when (code) {
            in 200..299 -> extractFormeImage(text)
            404 -> throw FormeModelNotFoundException()
            400 -> throw FormeGenerationException(
                "Gemini a refusé la demande (photo ou prompt). Essaie une photo de face, bien éclairée."
            )
            401, 403 -> throw FormeGenerationException(
                "Clé Gemini refusée. Vérifie la clé collée dans Alimentation > Paramètres."
            )
            429 -> throw FormeGenerationException(
                "Google refuse la génération d'images avec cette clé (quota image à 0 sur les clés gratuites). Active la facturation sur le projet de ta clé dans Google AI Studio, ou génère tes images dans l'app Gemini et importe-les avec les boutons galerie ci-dessus."
            )
            in 500..599 -> throw FormeGenerationException(
                "Gemini est saturé pour le moment. Réessaie dans quelques minutes."
            )
            else -> throw FormeGenerationException("Erreur Gemini (code $code). Réessaie.")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: FormeGenerationException) {
        throw e
    } catch (e: FormeModelNotFoundException) {
        throw e
    } catch (e: SocketTimeoutException) {
        throw FormeGenerationException("Gemini met trop de temps à répondre. Vérifie ta connexion et réessaie.")
    } catch (e: UnknownHostException) {
        throw FormeGenerationException("Pas de connexion internet. La génération du personnage en a besoin.")
    } catch (e: Exception) {
        throw FormeGenerationException("Connexion à Gemini interrompue. Réessaie.")
    } finally {
        connection?.disconnect()
    }
}

private fun extractFormeImage(responseJson: String): ByteArray {
    val root = runCatching { JSONObject(responseJson) }.getOrNull()
        ?: throw FormeGenerationException("Réponse Gemini illisible. Réessaie.")
    val candidates = root.optJSONArray("candidates")
    if (candidates != null) {
        for (i in 0 until candidates.length()) {
            val parts = candidates.optJSONObject(i)
                ?.optJSONObject("content")?.optJSONArray("parts") ?: continue
            for (j in 0 until parts.length()) {
                val part = parts.optJSONObject(j) ?: continue
                val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                val data = inline?.optString("data").orEmpty()
                if (data.isNotEmpty()) {
                    return runCatching { Base64.decode(data, Base64.DEFAULT) }
                        .getOrElse { throw FormeGenerationException("Image reçue illisible. Réessaie.") }
                }
            }
        }
    }
    throw FormeGenerationException(
        "Gemini n'a pas renvoyé d'image (refus possible). Essaie une autre photo, de face et bien éclairée."
    )
}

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

    var sleepMinutes: Long? = null
    var deepRemMinutes: Long? = null
    var restingHr: Long? = null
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
                sleepMinutes = Duration.between(last.startTime, last.endTime).toMinutes()
                deepRemMinutes = profond + paradoxal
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
                val sortedHr = samples.map { it.beatsPerMinute }.sorted()
                restingHr = sortedHr[(sortedHr.size * 0.05).toInt().coerceIn(0, sortedHr.lastIndex)]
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
        hasAnyGarminData = lastGarmin != null,
        sleepMinutes = sleepMinutes,
        deepRemMinutes = deepRemMinutes,
        restingHr = restingHr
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

        FormeDuJourCard(snapshot)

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

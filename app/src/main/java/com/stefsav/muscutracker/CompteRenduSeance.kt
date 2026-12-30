package com.stefsav.muscutracker

// Compte rendu de séance Muscu Tracker — analyse calculée dans l'app,
// sans IA externe, sans clé API, sans envoi réseau / Firebase.
// Affiché dans l'écran « Compte rendu » existant, juste après la
// confirmation « Terminer » du bouton Stop (et quand on rouvre cet
// écran depuis le menu avec une séance terminée en mémoire).
//
// Règles transparentes, volontairement simples :
// - Intensité : nombre de séries, durée totale, densité
//   (volume en kg par minute) et part de travail dans la durée.
//   Ce sont des repères, pas une mesure physiologique. Séance très
//   courte (< 6 séries ou < 10 minutes) : verdict « Séance courte »
//   et pas de densité, qui serait gonflée par la faible durée.
// - Comparaison : séance précédente du journal local des séances
//   terminées (14 jours, déjà tenu par SessionLog pour le widget),
//   en excluant la séance qui vient d'être enregistrée.
// - Groupes : séries et volume par muscle, équilibre poussée/tirage.
// - Enchaînement : ordre d'apparition des exercices, isolation avant
//   polyarticulaire du même groupe, bras avant dos/pectoraux,
//   écarts médians entre fins de séries (repos + série suivante).
// - Records : uniquement ceux détectés pendant la séance par
//   MainActivity (charge supérieure à l'ancien max, ou même charge
//   avec plus de répétitions). Rien n'est inventé si une donnée
//   manque : pas de FC de séance ici, Health Connect ne la donne
//   qu'après synchro montre et sans découpage fiable par série.

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private data class PreviousFinished(
    val dateIso: String,
    val name: String,
    val sets: Int,
    val volumeKg: Double,
    val totalSec: Int
)

// Lit le journal local déjà écrit par SessionLog (mêmes préférences,
// même clé). La séance qui vient d'être terminée y est déjà : on
// retire la dernière entrée identique pour comparer à la précédente.
private fun loadPreviousFinished(
    context: Context,
    currentName: String,
    currentSets: Int,
    currentVolumeKg: Double
): PreviousFinished? {
    val raw = context.getSharedPreferences("muscu_tracker_prefs", Context.MODE_PRIVATE)
        .getString("finished_sessions_log", "[]") ?: "[]"
    val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return null
    val all = mutableListOf<PreviousFinished>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val entry = PreviousFinished(
            dateIso = o.optString("date", ""),
            name = o.optString("name", "Séance Muscu"),
            sets = o.optInt("sets", 0),
            volumeKg = o.optDouble("volume", 0.0),
            totalSec = o.optInt("totalSec", 0)
        )
        if (entry.sets > 0) all += entry
    }
    val today = LocalDate.now().toString()
    val currentIndex = all.indexOfLast {
        it.dateIso == today && it.name == currentName && it.sets == currentSets &&
            abs(it.volumeKg - currentVolumeKg) < 1.0
    }
    val candidates = if (currentIndex >= 0) {
        all.filterIndexed { index, _ -> index != currentIndex }
    } else {
        all
    }
    return candidates.lastOrNull()
}

// Exercices d'isolation connus de l'app (le reste est considéré
// comme polyarticulaire ou de base pour l'ordre d'enchaînement).
private val isolationExercises = setOf(
    "Leg extension", "Leg curl allongé", "Leg curl assis", "Kickback poulie",
    "Mollets debout", "Mollets assis", "Mollets à la presse",
    "Écarté / Peck deck", "Pull-over poulie",
    "Élévations latérales", "Oiseau / arrière d'épaule", "Face pull",
    "Curl barre", "Curl haltères alterné", "Curl marteau", "Curl pupitre / poulie",
    "Extension poulie haute", "Barre au front",
    "Crunch machine / sol", "Relevé de jambes", "Gainage", "Russian twist"
)

private fun compteRenduFmtKg(value: Double): String =
    String.format(Locale.FRANCE, "%,d", value.roundToInt()).replace(' ', ' ')

private fun compteRenduFmtDuration(totalSec: Int): String {
    if (totalSec <= 0) return "—"
    if (totalSec < 60) return "$totalSec s"
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val sec = totalSec % 60
    return when {
        h > 0 -> "${h} h ${m} min"
        sec > 0 -> "$m min ${String.format(Locale.FRANCE, "%02d", sec)} s"
        else -> "$m min"
    }
}

private data class CompteRenduAnalysis(
    val verdict: String,
    val isShortSession: Boolean,
    val verdictDetail: String,
    val intensityLines: List<String>,
    val muscleLines: List<String>,
    val chainLines: List<String>,
    val advice: List<String>,
    val strengths: List<String>
)

private fun analyzeSession(
    sets: List<SetEntry>,
    totalVolumeKg: Double,
    totalTimeSec: Int,
    workTimeSec: Int,
    pauseTimeSec: Int,
    previous: PreviousFinished?,
    sessionName: String
): CompteRenduAnalysis {
    val setCount = sets.size
    val totalReps = sets.sumOf { it.reps }
    val minutes = if (totalTimeSec > 0) totalTimeSec / 60.0 else 0.0
    val density = if (minutes > 0) totalVolumeKg / minutes else 0.0
    val setsPerHour = if (minutes > 0) setCount / (minutes / 60.0) else 0.0
    val workShare = if (totalTimeSec > 0 && workTimeSec > 0) {
        (workTimeSec * 100.0 / totalTimeSec).roundToInt()
    } else {
        null
    }

    // Séance très courte : trop peu de séries ou trop brève pour
    // juger l'intensité (densité et séries/heure seraient gonflées).
    val isShortSession = setCount in 1..5 ||
        (setCount > 0 && totalTimeSec in 1 until 600)

    // Verdict d'intensité : repères simples et affichés tels quels.
    var score = 0
    if (setCount >= 18) score += 2 else if (setCount >= 12) score += 1
    if (setsPerHour >= 16) score += 2 else if (setsPerHour >= 11) score += 1
    if (density >= 180) score += 2 else if (density >= 90) score += 1
    if (workShare != null && workShare >= 45) score += 1
    val verdict = when {
        setCount == 0 -> "Séance vide"
        isShortSession -> "Séance courte"
        score >= 6 -> "Très bonne intensité"
        score >= 4 -> "Bonne intensité"
        score >= 2 -> "Intensité modérée"
        else -> "Séance légère"
    }
    val verdictDetail = when {
        setCount == 0 -> "Aucune série enregistrée : rien à évaluer."
        isShortSession ->
            "Séance courte : l'intensité se jugera mieux sur une séance complète."
        score >= 4 -> "Beau travail : volume et rythme sont au rendez-vous."
        score >= 2 -> "Séance correcte, il reste de la marge pour densifier."
        else -> "Séance douce : parfait en reprise ou en récupération active."
    }

    val intensity = mutableListOf<String>()
    intensity += "Volume total : ${compteRenduFmtKg(totalVolumeKg)} kg " +
        "($setCount séries • $totalReps répétitions)"
    if (totalTimeSec > 0) {
        intensity += "Durée : ${compteRenduFmtDuration(totalTimeSec)}" +
            if (workTimeSec > 0) {
                " • travail ${compteRenduFmtDuration(workTimeSec)}" +
                    " • repos ${compteRenduFmtDuration(pauseTimeSec)}"
            } else {
                ""
            }
        if (isShortSession) {
            intensity += "Densité non calculée : séance trop courte pour juger le rythme."
        } else {
            intensity += "Densité : ${density.roundToInt()} kg/min • " +
                "${String.format(Locale.FRANCE, "%.0f", setsPerHour)} séries/heure" +
                if (workShare != null) " • travail $workShare % du temps" else ""
        }
    }
    if (previous != null && previous.volumeKg > 0) {
        val diffPct = ((totalVolumeKg - previous.volumeKg) * 100.0 / previous.volumeKg).roundToInt()
        val comparable = listOf("Haut", "Bas").any { key ->
            sessionName.contains(key, ignoreCase = true) &&
                previous.name.contains(key, ignoreCase = true)
        }
        intensity += "Par rapport à la séance précédente" +
            (if (comparable) " comparable" else "") +
            " (${previous.dateIso} • ${compteRenduFmtKg(previous.volumeKg)} kg) : " +
            (if (diffPct >= 0) "+$diffPct %" else "$diffPct %") + " de volume"
    } else if (setCount > 0) {
        intensity += "Pas de séance précédente dans le journal local (14 jours) pour comparer."
    }

    // Groupes musculaires : séries et volume par muscle, dans l'ordre
    // de première apparition.
    val byMuscle = linkedMapOf<String, MutableList<SetEntry>>()
    sets.forEach { byMuscle.getOrPut(it.muscle) { mutableListOf() } += it }
    val muscleLines = byMuscle.map { (muscle, list) ->
        val vol = list.sumOf { it.reps * it.weightKg }
        "$muscle : ${list.size} série(s) • ${compteRenduFmtKg(vol)} kg"
    }
    val pushSets = listOf("Pectoraux", "Épaules", "Triceps").sumOf { byMuscle[it]?.size ?: 0 }
    val pullSets = listOf("Dos", "Biceps").sumOf { byMuscle[it]?.size ?: 0 }
    val legSets = listOf("Quadriceps", "Ischio-jambiers", "Fessiers", "Mollets")
        .sumOf { byMuscle[it]?.size ?: 0 }
    val balanceLines = mutableListOf<String>()
    if (pushSets > 0 || pullSets > 0) {
        balanceLines += "Équilibre haut du corps : poussée $pushSets série(s) • tirage $pullSets série(s)"
    }
    if (legSets > 0) balanceLines += "Bas du corps : $legSets série(s)"

    // Enchaînement : ordre des exercices (première apparition).
    val exerciseOrder = mutableListOf<Pair<String, String>>() // exercice -> muscle
    sets.forEach { s ->
        if (exerciseOrder.none { it.first == s.exercise }) exerciseOrder += s.exercise to s.muscle
    }
    val chain = mutableListOf<String>()
    if (exerciseOrder.isNotEmpty()) {
        chain += "Ordre : " + exerciseOrder.joinToString(" → ") { it.first }
    }
    // Isolation avant polyarticulaire du même groupe.
    val isolationFirst = mutableListOf<String>()
    exerciseOrder.forEachIndexed { index, (exercise, muscle) ->
        if (exercise in isolationExercises) {
            val laterCompound = exerciseOrder.drop(index + 1)
                .any { it.second == muscle && it.first !in isolationExercises }
            if (laterCompound) isolationFirst += "$exercise avant le gros exercice $muscle"
        }
    }
    if (isolationFirst.isNotEmpty()) {
        chain += "Isolation placée tôt : " + isolationFirst.joinToString(", ") +
            " — les muscles déjà fatigués limitent ensuite les charges lourdes."
    }
    // Bras avant les gros groupes qu'ils assistent.
    val firstIndexOfMuscle = byMuscle.keys.withIndex().associate { it.value to it.index }
    val bicepsIdx = firstIndexOfMuscle["Biceps"]
    val dosIdx = firstIndexOfMuscle["Dos"]
    val tricepsIdx = firstIndexOfMuscle["Triceps"]
    val pecIdx = firstIndexOfMuscle["Pectoraux"]
    if (bicepsIdx != null && dosIdx != null && bicepsIdx < dosIdx) {
        chain += "Biceps avant le dos : ils fatiguent avant les tirages, où ils sont déjà sollicités."
    }
    if (tricepsIdx != null && pecIdx != null && tricepsIdx < pecIdx) {
        chain += "Triceps avant les pectoraux : ils limitent ensuite les développés."
    }
    // Écarts entre fins de séries (repos + série suivante, approximatif).
    val gapsSec = sets.zipWithNext { a, b -> ((b.timeMillis - a.timeMillis) / 1000L).toInt() }
        .filter { it in 20..3600 }
    val medianGap = if (gapsSec.isNotEmpty()) gapsSec.sorted()[gapsSec.size / 2] else null
    if (medianGap != null) {
        chain += "Rythme : environ ${compteRenduFmtDuration(medianGap)} entre deux fins de séries (médiane)"
    }
    // Même groupe enchaîné longtemps sans alternance.
    var longestRun = 0
    var currentRun = 0
    var previousMuscle: String? = null
    sets.forEach { s ->
        currentRun = if (s.muscle == previousMuscle) currentRun + 1 else 1
        previousMuscle = s.muscle
        if (currentRun > longestRun) longestRun = currentRun
    }
    if (longestRun >= 7) {
        chain += "$longestRun séries d'affilée sur le même groupe : " +
            "alterner avec un groupe opposé peut garder plus de fraîcheur."
    }

    // Points forts et conseils (2-3, concrets et bienveillants).
    val strengths = mutableListOf<String>()
    val advice = mutableListOf<String>()
    if (previous != null && previous.volumeKg > 0 && totalVolumeKg > previous.volumeKg * 1.05) {
        strengths += "Volume en hausse par rapport à la séance précédente, belle progression."
    }
    if (pushSets > 0 && pullSets > 0 && abs(pushSets - pullSets) <= 2) {
        strengths += "Poussée et tirage bien équilibrés sur cette séance."
    }
    if (byMuscle.size >= 4) {
        strengths += "${byMuscle.size} groupes musculaires travaillés, séance complète."
    }
    if (isolationFirst.isNotEmpty()) {
        advice += "Commence par les gros exercices polyarticulaires, garde l'isolation pour la fin."
    }
    if (bicepsIdx != null && dosIdx != null && bicepsIdx < dosIdx) {
        advice += "Place le dos avant les biceps pour tirer plus lourd."
    }
    if (tricepsIdx != null && pecIdx != null && tricepsIdx < pecIdx) {
        advice += "Place les pectoraux avant les triceps pour pousser plus lourd."
    }
    // Charge stable avec beaucoup de répétitions : tenter +2,5 kg.
    val byExercise = sets.groupBy { it.exercise }
    byExercise.forEach { (exercise, list) ->
        if (advice.size < 3 && list.size >= 3 && list.all { it.weightKg > 0.0 } &&
            list.map { it.weightKg }.distinct().size == 1 &&
            list.all { it.reps >= 12 }
        ) {
            advice += "$exercise : ${list.size} séries à ${list.first().reps}+ répétitions " +
                "à charge égale, tu peux tenter +2,5 kg la prochaine fois."
        }
    }
    // Chute de répétitions sur un exercice : fatigue ou charge limite.
    byExercise.forEach { (exercise, list) ->
        if (advice.size < 3 && list.size >= 3) {
            val first = list.first().reps
            val last = list.last().reps
            if (first >= 8 && last <= first * 0.6) {
                advice += "$exercise : répétitions en forte baisse ($first → $last), " +
                    "charge un peu lourde ou repos un peu court sur la fin."
            }
        }
    }
    if (medianGap != null && medianGap > 300 && advice.size < 3) {
        advice += "Repos longs entre séries : viser 2 à 3 minutes peut densifier la séance " +
            "sans baisser les charges."
    }
    if (pushSets >= 6 && pullSets == 0 && advice.size < 3) {
        advice += "Aucun tirage (dos/biceps) dans cette séance : normal si c'était ciblé, " +
            "à équilibrer sur la semaine."
    }
    if (pullSets >= 6 && pushSets == 0 && advice.size < 3) {
        advice += "Aucune poussée (pectoraux/épaules/triceps) dans cette séance : normal si " +
            "c'était ciblé, à équilibrer sur la semaine."
    }
    if (legSets >= 6 && (byMuscle["Ischio-jambiers"] == null) && advice.size < 3) {
        advice += "Quadriceps travaillés sans ischio-jambiers : pense à équilibrer l'arrière " +
            "des cuisses (leg curl, soulevé jambes tendues)."
    }
    if (setCount in 1..7 && advice.size < 3) {
        advice += "Séance courte : ajouter 2 ou 3 séries sur le groupe principal " +
            "augmenterait le stimulus sans rallonger beaucoup."
    }
    if (advice.isEmpty() && setCount > 0) {
        advice += "Rien à corriger sur l'enchaînement : garde cette structure et " +
            "progresse par petites touches de charge ou de répétitions."
    }

    return CompteRenduAnalysis(
        verdict = verdict,
        isShortSession = isShortSession,
        verdictDetail = verdictDetail,
        intensityLines = intensity,
        muscleLines = muscleLines + balanceLines,
        chainLines = chain,
        advice = advice.take(3),
        strengths = strengths.take(3)
    )
}

@Composable
private fun CompteRenduSection(title: String, lines: List<String>) {
    if (lines.isEmpty()) return
    Box(
        modifier = Modifier
            .padding(bottom = 2.dp)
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
                    fontSize = 15.sp,
                    color = InkBlack
                ),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
    lines.forEach { line ->
        Text(
            "• $line",
            style = TextStyle(
                fontFamily = VaselineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                color = InkBlack
            )
        )
    }
}

/**
 * Carte « Analyse de la séance » affichée dans l'écran Compte rendu.
 * [recordsBeaten] : libellés des records battus pendant la séance,
 * détectés par MainActivity au moment de valider chaque série.
 */
@Composable
fun CompteRenduSeanceCard(
    sessionName: String,
    sets: List<SetEntry>,
    totalVolumeKg: Double,
    totalTimeSec: Int,
    workTimeSec: Int,
    pauseTimeSec: Int,
    recordsBeaten: List<String>
) {
    val context = LocalContext.current
    val analysis = remember(sessionName, sets.size, totalVolumeKg, totalTimeSec) {
        val previous = loadPreviousFinished(context, sessionName, sets.size, totalVolumeKg)
        analyzeSession(sets, totalVolumeKg, totalTimeSec, workTimeSec, pauseTimeSec, previous, sessionName)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CreamSurface,
        border = BorderStroke(3.dp, InkBlack),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Analyse de la séance",
                    style = TextStyle(
                        fontFamily = VaselineFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 22.sp,
                        color = InkBlack
                    ),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (analysis.isShortSession) GoldPill else ActionGreen,
                    border = BorderStroke(2.dp, InkBlack)
                ) {
                    Text(
                        analysis.verdict,
                        style = TextStyle(
                            fontFamily = VaselineFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            color = if (analysis.isShortSession) InkBlack else WhiteText
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            Text(
                analysis.verdictDetail,
                style = TextStyle(
                    fontFamily = VaselineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = InkBlack
                )
            )

            if (recordsBeaten.isNotEmpty()) {
                HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                CompteRenduSection(
                    "Records battus",
                    recordsBeaten.distinct().map { "🏆 $it" }
                )
            }

            HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
            CompteRenduSection("Intensité", analysis.intensityLines)

            HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
            CompteRenduSection("Groupes musculaires", analysis.muscleLines)

            if (analysis.chainLines.isNotEmpty()) {
                HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                CompteRenduSection("Enchaînement", analysis.chainLines)
            }

            if (analysis.strengths.isNotEmpty()) {
                HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                CompteRenduSection("Points forts", analysis.strengths)
            }

            if (analysis.advice.isNotEmpty()) {
                HorizontalDivider(color = InkBlack.copy(alpha = 0.2f))
                CompteRenduSection("À améliorer", analysis.advice)
            }
        }
    }
}

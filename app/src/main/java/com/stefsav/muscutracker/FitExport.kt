package com.stefsav.muscutracker

import android.content.Context
import com.garmin.fit.Activity
import com.garmin.fit.ActivityMesg
import com.garmin.fit.DateTime
import com.garmin.fit.Event
import com.garmin.fit.EventMesg
import com.garmin.fit.EventType
import com.garmin.fit.ExerciseCategory
import com.garmin.fit.FileEncoder
import com.garmin.fit.FileIdMesg
import com.garmin.fit.Fit
import com.garmin.fit.LapMesg
import com.garmin.fit.Manufacturer
import com.garmin.fit.SessionMesg
import com.garmin.fit.SetMesg
import com.garmin.fit.SetType
import com.garmin.fit.Sport
import com.garmin.fit.SubSport
import java.io.File
import java.util.Date
import com.garmin.fit.File as FitFileType

private const val MS_PER_REP = 3000L
private const val ACTIVE_SEC_PER_REP = 3.5

data class UserProfile(
    val firstName: String = "",
    val weightKg: Double = 63.0,
    val heightCm: Double = 175.0,
    val ageYears: Int = 62,
    val isMale: Boolean = true,
    val avatarPath: String? = null
)

fun estimateWorkoutCalories(
    sets: List<SetEntry>,
    profile: UserProfile = UserProfile(),
    calorieK: Double = 1.0
): Int {
    if (sets.isEmpty()) return 0

    val weight = profile.weightKg.coerceIn(35.0, 250.0)
    val height = profile.heightCm.coerceIn(120.0, 230.0)
    val age = profile.ageYears.coerceIn(14, 110)

    val sexOffset = if (profile.isMale) 5.0 else -161.0
    val bmrPerDay = (10.0 * weight) + (6.25 * height) - (5.0 * age) + sexOffset
    val bmrPerHour = (bmrPerDay / 24.0).coerceAtLeast(45.0)

    val orderedSets = sets.sortedBy { it.timeMillis }
    val totalReps = orderedSets.sumOf { it.reps }
    val totalVolume = orderedSets.sumOf { it.reps * it.weightKg }

    val activeHours = (totalReps * ACTIVE_SEC_PER_REP) / 3600.0
    val volumeBonusMet = (totalVolume / 8000.0).coerceAtMost(1.6)
    val liftingMet = 4.2 + volumeBonusMet
    val activeKcal = bmrPerHour * activeHours * liftingMet

    val firstMillis = orderedSets.first().timeMillis
    val lastMillis = orderedSets.last().timeMillis
    val spanHours = ((lastMillis - firstMillis).coerceAtLeast(0L) / 3_600_000.0).coerceAtMost(2.5)
    val recoveryHours = (spanHours - activeHours).coerceAtLeast(0.0)
    val recoveryKcal = bmrPerHour * recoveryHours * 0.45

    val mechanicalWorkKcal = (totalVolume / 1000.0) * 3.5

    val totalKcal = (activeKcal + recoveryKcal + mechanicalWorkKcal) * calorieK.coerceIn(0.5, 2.0)
    return totalKcal.toInt().coerceAtLeast(1)
}

private fun isPlankExercise(exercise: String): Boolean =
    exercise.trim().equals("Gainage", ignoreCase = true)

private fun fitCategory(exercise: String): Int = when (exercise) {
    "Squat barre", "Presse à cuisses" -> ExerciseCategory.SQUAT
    "Fentes avant", "Fentes arrière" -> ExerciseCategory.LUNGE
    "Leg curl allongé", "Leg curl assis" -> ExerciseCategory.LEG_CURL
    "Soulevé de terre jambes tendues" -> ExerciseCategory.DEADLIFT
    "Hip thrust", "Kickback poulie" -> ExerciseCategory.HIP_RAISE
    "Presse inclinée pieds hauts" -> ExerciseCategory.SQUAT
    "Mollets debout", "Mollets assis", "Mollets à la presse" -> ExerciseCategory.CALF_RAISE
    "Développé couché", "Développé incliné haltères", "Développé machine" -> ExerciseCategory.BENCH_PRESS
    "Écarté / Peck deck", "Oiseau / arrière d'épaule" -> ExerciseCategory.FLYE
    "Tirage vertical", "Pull-over poulie" -> ExerciseCategory.PULL_UP
    "Rowing barre / haltère", "Tirage horizontal", "Face pull" -> ExerciseCategory.ROW
    "Développé militaire" -> ExerciseCategory.SHOULDER_PRESS
    "Élévations latérales" -> ExerciseCategory.LATERAL_RAISE
    "Curl barre", "Curl haltères alterné", "Curl marteau", "Curl pupitre / poulie" -> ExerciseCategory.CURL
    "Extension poulie haute", "Barre au front", "Dips" -> ExerciseCategory.TRICEPS_EXTENSION
    "Développé couché prise serrée" -> ExerciseCategory.BENCH_PRESS
    "Crunch machine / sol" -> ExerciseCategory.CRUNCH
    "Relevé de jambes" -> ExerciseCategory.LEG_RAISE
    "Gainage" -> ExerciseCategory.PLANK
    "Russian twist" -> ExerciseCategory.CORE
    else -> ExerciseCategory.UNKNOWN
}

private fun fitTime(millis: Long) = DateTime(Date(millis))

fun buildWorkoutFit(
    context: Context,
    sets: List<SetEntry>,
    profile: UserProfile = UserProfile(),
    calorieK: Double = 1.0
): ByteArray {
    require(sets.isNotEmpty()) { "Aucune série à exporter" }

    val orderedSets = sets.sortedBy { it.timeMillis }
    val firstSet = orderedSets.first()
    val firstDurationMs = if (isPlankExercise(firstSet.exercise)) {
        firstSet.reps * 1000L
    } else {
        firstSet.reps * MS_PER_REP
    }

    val start = firstSet.timeMillis - firstDurationMs
    val end = maxOf(start + 1000L, orderedSets.last().timeMillis)
    val totalSeconds = maxOf(1f, (end - start) / 1000f)
    val estimatedCalories = estimateWorkoutCalories(orderedSets, profile, calorieK)

    val tmp = File(context.cacheDir, "export.fit")
    val encoder = FileEncoder(tmp, Fit.ProtocolVersion.V2_0)

    encoder.write(FileIdMesg().apply {
        setType(FitFileType.ACTIVITY)
        setManufacturer(Manufacturer.DEVELOPMENT)
        setProduct(1)
        setSerialNumber(1L)
        setTimeCreated(fitTime(start))
    })

    encoder.write(EventMesg().apply {
        setTimestamp(fitTime(start))
        setEvent(Event.TIMER)
        setEventType(EventType.START)
    })

    var index = 0
    var previousEnd = start
    orderedSets.forEach { set ->
        val isPlank = isPlankExercise(set.exercise)
        val activeDurationMs = if (isPlank) {
            set.reps.coerceAtLeast(1) * 1000L
        } else {
            set.reps.coerceAtLeast(1) * MS_PER_REP
        }
        val setStart = maxOf(previousEnd, set.timeMillis - activeDurationMs)
        val setEnd = maxOf(setStart + 1000L, set.timeMillis)

        if (setStart > previousEnd) {
            encoder.write(SetMesg().apply {
                setMessageIndex(index++)
                setTimestamp(fitTime(setStart))
                setStartTime(fitTime(previousEnd))
                setDuration(maxOf(1f, (setStart - previousEnd) / 1000f))
                setSetType(SetType.REST)
            })
        }

        encoder.write(SetMesg().apply {
            setMessageIndex(index++)
            setTimestamp(fitTime(setEnd))
            setStartTime(fitTime(setStart))
            setDuration(maxOf(1f, (setEnd - setStart) / 1000f))
            setSetType(SetType.ACTIVE)
            if (!isPlank) {
                setRepetitions(set.reps)
            }
            setWeight(set.weightKg.toFloat())
            setCategory(0, fitCategory(set.exercise))
        })

        previousEnd = setEnd
    }

    encoder.write(EventMesg().apply {
        setTimestamp(fitTime(end))
        setEvent(Event.TIMER)
        setEventType(EventType.STOP_ALL)
    })

    encoder.write(LapMesg().apply {
        setMessageIndex(0)
        setTimestamp(fitTime(end))
        setStartTime(fitTime(start))
        setTotalElapsedTime(totalSeconds)
        setTotalTimerTime(totalSeconds)
        setTotalCalories(estimatedCalories)
    })

    encoder.write(SessionMesg().apply {
        setMessageIndex(0)
        setTimestamp(fitTime(end))
        setStartTime(fitTime(start))
        setTotalElapsedTime(totalSeconds)
        setTotalTimerTime(totalSeconds)
        setTotalCalories(estimatedCalories)
        setSport(Sport.TRAINING)
        setSubSport(SubSport.STRENGTH_TRAINING)
        setFirstLapIndex(0)
        setNumLaps(1)
    })

    encoder.write(ActivityMesg().apply {
        setTimestamp(fitTime(end))
        setTotalTimerTime(totalSeconds)
        setNumSessions(1)
        setType(Activity.MANUAL)
        setEvent(Event.ACTIVITY)
        setEventType(EventType.STOP)
    })

    encoder.close()
    return tmp.readBytes()
}

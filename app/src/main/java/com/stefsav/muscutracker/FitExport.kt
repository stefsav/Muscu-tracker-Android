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
private const val STRENGTH_MET = 5.0

fun estimateWorkoutCalories(sets: List<SetEntry>, bodyWeightKg: Double = 63.0): Int {
    if (sets.isEmpty()) return 0
    val totalActiveSeconds = sets.sumOf { (it.reps * MS_PER_REP) / 1000.0 }
    val hours = totalActiveSeconds / 3600.0
    val kcal = STRENGTH_MET * bodyWeightKg * hours
    return kcal.toInt().coerceAtLeast(1)
}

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

fun buildWorkoutFit(context: Context, sets: List<SetEntry>): ByteArray {
    require(sets.isNotEmpty()) { "Aucune série à exporter" }

    val start = sets.first().timeMillis - sets.first().reps * MS_PER_REP
    val end = maxOf(start + 1000L, sets.last().timeMillis)
    val totalSeconds = maxOf(1f, (end - start) / 1000f)
    val estimatedCalories = estimateWorkoutCalories(sets)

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
    sets.forEach { set ->
        val setStart = maxOf(previousEnd, set.timeMillis - set.reps * MS_PER_REP)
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
            setRepetitions(set.reps)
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
        setTotalCalories(estimatedCalories)
        setNumSessions(1)
        setType(Activity.MANUAL)
        setEvent(Event.ACTIVITY)
        setEventType(EventType.STOP)
    })

    encoder.close()
    return tmp.readBytes()
}

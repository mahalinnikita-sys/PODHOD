package ru.podhod.app.core.domain

/** A persisted set fact in the unit used by its exercise. */
data class ProgressSetFact(
    val setId: String,
    val kind: String,
    val weightGrams: Int?,
    val reps: Int?,
    val durationSec: Int?,
    val weightMeaning: String,
    val sideMode: String,
)

/** Facts for one occurrence of an exercise in a finished session. */
data class ExerciseWorkoutFact(
    val sessionId: String,
    val exerciseId: String?,
    val measureMode: String,
    val startWallTimeEpochMs: Long,
    val sets: List<ProgressSetFact>,
)

data class RepetitionsAtWeight(
    val weightGrams: Int,
    val repetitions: Int,
)

data class ExerciseProgressMetrics(
    val bestWorkingSet: ProgressSetFact?,
    val workingSetCount: Int,
    /** `weightGrams × reps`, null when this exercise cannot yield a trustworthy tonnage. */
    val workingVolumeGramReps: Long?,
    val maxRepetitionsAtWeight: List<RepetitionsAtWeight>,
    val maxWorkingRepetitions: Int?,
    val maxWorkingDurationSec: Int?,
)

data class ExerciseProgressPoint(
    val sessionId: String,
    val startWallTimeEpochMs: Long,
    val finishTimeEpochMs: Long?,
    val sessionState: String,
    val measureMode: String,
    val metrics: ExerciseProgressMetrics,
    val recordChanges: RecordImprovements,
)

data class ExerciseProgressHistory(
    val exerciseId: String,
    val measureMode: String?,
    val pointsNewestFirst: List<ExerciseProgressPoint>,
    val personalRecords: PersonalRecords,
)

data class PersonalRecords(
    val maxWorkingWeightGrams: Int?,
    val maxRepetitionsAtWeight: List<RepetitionsAtWeight>,
)

data class RecordImprovements(
    /** True when this is the first saved exercise occurrence; it is a baseline, not a PR. */
    val isBaseline: Boolean,
    val maxWorkingWeightImproved: Boolean,
    val repetitionsImprovedAtWeights: List<RepetitionsAtWeight>,
) {
    val hasNewRecord: Boolean
        get() = maxWorkingWeightImproved || repetitionsImprovedAtWeights.isNotEmpty()
}

data class SharedWeightRepetitionsDelta(
    val weightGrams: Int,
    val previousRepetitions: Int,
    val currentRepetitions: Int,
) {
    val delta: Int get() = currentRepetitions - previousRepetitions
}

/** Numeric facts only; consumers must not turn these deltas into a quality judgment. */
data class ExerciseWorkoutComparison(
    val previous: ExerciseProgressMetrics,
    val current: ExerciseProgressMetrics,
    val bestWorkingWeightDeltaGrams: Int?,
    val workingSetCountDelta: Int,
    val workingVolumeDeltaGramReps: Long?,
    val repetitionsAtSharedWeights: List<SharedWeightRepetitionsDelta>,
)

object ProgressAnalytics {
    fun summarizeExerciseWorkouts(workouts: List<ExerciseWorkoutFact>): ExerciseProgressMetrics {
        val exerciseIds = workouts.map(ExerciseWorkoutFact::exerciseId).distinct()
        val measureModes = workouts.map(ExerciseWorkoutFact::measureMode).distinct()
        if (exerciseIds.size > 1 || measureModes.size > 1) return emptyMetrics()
        return summarizeSets(workouts.flatMap(ExerciseWorkoutFact::sets), measureModes.firstOrNull())
    }

    fun summarizeWorkout(workout: ExerciseWorkoutFact): ExerciseProgressMetrics =
        summarizeSets(workout.sets, workout.measureMode)

    fun personalRecords(workouts: List<ExerciseWorkoutFact>): PersonalRecords {
        val sameExercise = compatibleExerciseWorkouts(workouts)
        val mode = sameExercise.firstOrNull()?.measureMode
        if (mode == null) return PersonalRecords(null, emptyList())
        val sets = validWorkSets(sameExercise.flatMap(ExerciseWorkoutFact::sets), mode)
        return PersonalRecords(
            maxWorkingWeightGrams = if (mode == "WEIGHT_REPS") sets.mapNotNull(ProgressSetFact::weightGrams).maxOrNull() else null,
            maxRepetitionsAtWeight = repetitionsAtWeights(sets, mode),
        )
    }

    /** Selects one stable exercise and its latest compatible measurement/weight meaning for graphs and lifetime PRs. */
    fun compatibleExerciseWorkouts(workouts: List<ExerciseWorkoutFact>): List<ExerciseWorkoutFact> = compatibleWorkouts(workouts)

    /** Compares the latest saved occurrence against older actual history. First occurrence is baseline only. */
    fun recordChanges(
        latest: ExerciseWorkoutFact,
        previousHistory: List<ExerciseWorkoutFact>,
    ): RecordImprovements {
        if (previousHistory.isEmpty()) return RecordImprovements(true, false, emptyList())
        val previous = previousHistory.filter {
            it.sessionId != latest.sessionId && it.exerciseId == latest.exerciseId && it.exerciseId != null &&
                it.measureMode == latest.measureMode && weightMeaningSignature(it) == weightMeaningSignature(latest)
        }
        if (previous.isEmpty() || previous.none { summarizeWorkout(it).workingSetCount > 0 }) {
            return RecordImprovements(true, false, emptyList())
        }
        val previousRecords = personalRecords(previous)
        val latestMetrics = summarizeWorkout(latest)
        val weightImproved = latestMetrics.bestWorkingSet?.weightGrams?.let { weight ->
            val oldBest = previousRecords.maxWorkingWeightGrams
            oldBest != null && weight > oldBest
        } ?: false
        val previousReps = previousRecords.maxRepetitionsAtWeight.associate { it.weightGrams to it.repetitions }
        val repsImproved = latestMetrics.maxRepetitionsAtWeight.filter { item ->
            val prior = previousReps[item.weightGrams]
            prior != null && item.repetitions > prior
        }
        return RecordImprovements(false, weightImproved, repsImproved)
    }

    /** One-pass history recomputation after edit/delete; outputs align with the input order. */
    fun recordTimeline(workoutsOldestFirst: List<ExerciseWorkoutFact>): List<RecordImprovements> {
        var hasEarlierWorkingSet = false
        var previousMaxWeight: Int? = null
        val previousRepetitionsAtWeight = mutableMapOf<Int, Int>()
        return workoutsOldestFirst.map { workout ->
            val metrics = summarizeWorkout(workout)
            if (metrics.workingSetCount == 0) {
                RecordImprovements(!hasEarlierWorkingSet, false, emptyList())
            } else {
                val maxWeight = metrics.bestWorkingSet?.weightGrams
                val weightImproved = previousMaxWeight?.let { oldMax -> hasEarlierWorkingSet && maxWeight != null && maxWeight > oldMax } ?: false
                val repsImproved = if (hasEarlierWorkingSet) {
                    metrics.maxRepetitionsAtWeight.filter { current ->
                        previousRepetitionsAtWeight[current.weightGrams]?.let { current.repetitions > it } == true
                    }
                } else emptyList()
                if (maxWeight != null && (previousMaxWeight == null || maxWeight > previousMaxWeight!!)) previousMaxWeight = maxWeight
                metrics.maxRepetitionsAtWeight.forEach { current ->
                    val old = previousRepetitionsAtWeight[current.weightGrams]
                    if (old == null || current.repetitions > old) previousRepetitionsAtWeight[current.weightGrams] = current.repetitions
                }
                val result = RecordImprovements(!hasEarlierWorkingSet, weightImproved, repsImproved)
                hasEarlierWorkingSet = true
                result
            }
        }
    }

    /** Returns null for different or unknown source exercises / incompatible measurement modes. */
    fun compareExerciseWorkouts(
        previous: ExerciseWorkoutFact,
        current: ExerciseWorkoutFact,
    ): ExerciseWorkoutComparison? {
        if (previous.exerciseId == null || previous.exerciseId != current.exerciseId || previous.measureMode != current.measureMode ||
            weightMeaningSignature(previous) != weightMeaningSignature(current)
        ) return null
        val previousMetrics = summarizeWorkout(previous)
        val currentMetrics = summarizeWorkout(current)
        val previousWeight = previousMetrics.bestWorkingSet?.weightGrams
        val currentWeight = currentMetrics.bestWorkingSet?.weightGrams
        val previousReps = previousMetrics.maxRepetitionsAtWeight.associate { it.weightGrams to it.repetitions }
        val currentReps = currentMetrics.maxRepetitionsAtWeight.associate { it.weightGrams to it.repetitions }
        val sharedWeightDeltas = previousReps.keys.intersect(currentReps.keys).sorted().map { weight ->
            SharedWeightRepetitionsDelta(weight, previousReps.getValue(weight), currentReps.getValue(weight))
        }
        return ExerciseWorkoutComparison(
            previous = previousMetrics,
            current = currentMetrics,
            bestWorkingWeightDeltaGrams = if (previousWeight != null && currentWeight != null) currentWeight - previousWeight else null,
            workingSetCountDelta = currentMetrics.workingSetCount - previousMetrics.workingSetCount,
            workingVolumeDeltaGramReps = if (previousMetrics.workingVolumeGramReps != null && currentMetrics.workingVolumeGramReps != null) {
                currentMetrics.workingVolumeGramReps - previousMetrics.workingVolumeGramReps
            } else null,
            repetitionsAtSharedWeights = sharedWeightDeltas,
        )
    }

    private fun summarizeSets(sets: List<ProgressSetFact>, measureMode: String?): ExerciseProgressMetrics {
        val valid = validWorkSets(sets, measureMode)
        val weightRepsSets = valid.filter { it.weightGrams != null && it.reps != null }
        val volume = when {
            measureMode != "WEIGHT_REPS" -> null
            weightRepsSets.isEmpty() -> null
            valid.any { it.weightGrams != null && it.reps != null && volumeMultiplier(it) == null } -> null
            else -> weightRepsSets.sumOf { set ->
                set.weightGrams!!.toLong() * set.reps!!.toLong() * volumeMultiplier(set)!!.toLong()
            }
        }
        return ExerciseProgressMetrics(
            bestWorkingSet = when (measureMode) {
                "WEIGHT_REPS" -> weightRepsSets.maxWithOrNull(compareBy<ProgressSetFact> { it.weightGrams ?: -1 }.thenBy { it.reps ?: -1 })
                "REPS" -> valid.maxByOrNull { it.reps ?: 0 }
                "DURATION" -> valid.maxByOrNull { it.durationSec ?: 0 }
                else -> null
            },
            workingSetCount = valid.size,
            workingVolumeGramReps = volume,
            maxRepetitionsAtWeight = repetitionsAtWeights(valid, measureMode),
            maxWorkingRepetitions = valid.mapNotNull(ProgressSetFact::reps).maxOrNull(),
            maxWorkingDurationSec = valid.mapNotNull(ProgressSetFact::durationSec).maxOrNull(),
        )
    }

    private fun emptyMetrics() = ExerciseProgressMetrics(
        bestWorkingSet = null,
        workingSetCount = 0,
        workingVolumeGramReps = null,
        maxRepetitionsAtWeight = emptyList(),
        maxWorkingRepetitions = null,
        maxWorkingDurationSec = null,
    )

    private fun validWorkSets(sets: List<ProgressSetFact>, measureMode: String?): List<ProgressSetFact> = sets.filter { set ->
        set.kind == "WORK" && when (measureMode) {
            "WEIGHT_REPS" -> set.weightGrams != null && set.weightGrams >= 0 && set.reps != null && set.reps > 0 && set.durationSec == null
            "REPS" -> set.weightGrams == null && set.reps != null && set.reps > 0 && set.durationSec == null
            "DURATION" -> set.weightGrams == null && set.reps == null && set.durationSec != null && set.durationSec > 0
            else -> false
        }
    }

    private fun compatibleWorkouts(workouts: List<ExerciseWorkoutFact>): List<ExerciseWorkoutFact> {
        val latest = workouts.asSequence()
            .filter { validWorkSets(it.sets, it.measureMode).isNotEmpty() }
            .maxWithOrNull(compareBy<ExerciseWorkoutFact> { it.startWallTimeEpochMs }.thenBy { it.sessionId })
            ?: return emptyList()
        return workouts.filter {
            it.exerciseId != null && it.exerciseId == latest.exerciseId && it.measureMode == latest.measureMode &&
                weightMeaningSignature(it) == weightMeaningSignature(latest)
        }
    }

    private fun weightMeaningSignature(workout: ExerciseWorkoutFact): Set<String> =
        if (workout.measureMode != "WEIGHT_REPS") emptySet()
        else workout.sets.asSequence().filter { it.kind == "WORK" }.map { it.weightMeaning }.toSet()

    private fun repetitionsAtWeights(sets: List<ProgressSetFact>, measureMode: String?): List<RepetitionsAtWeight> =
        if (measureMode != "WEIGHT_REPS") emptyList()
        else sets.asSequence()
            .filter { it.kind == "WORK" && it.weightGrams != null && it.weightGrams >= 0 && it.reps != null && it.reps > 0 }
            .groupBy { it.weightGrams!! }
            .map { (weight, matching) -> RepetitionsAtWeight(weight, matching.maxOf { it.reps!! }) }
            .sortedBy { it.weightGrams }

    /** Known bilateral pairs double nominal volume once; per-side repetitions are not doubled. */
    private fun volumeMultiplier(set: ProgressSetFact): Int? {
        val fromMeaning = when (set.weightMeaning) {
            "TOTAL_LOAD", "SINGLE", "PER_SIDE" -> 1
            "BILATERAL_PAIR" -> 2
            else -> return null
        }
        val fromSide = when (set.sideMode) {
            "SINGLE", "PER_SIDE" -> 1
            "BILATERAL_PAIR" -> 2
            else -> return null
        }
        return maxOf(fromMeaning, fromSide)
    }
}

package ru.podhod.app.feature.screens

import android.content.Context
import android.net.Uri
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.podhod.app.R
import ru.podhod.app.core.data.local.HistoryRepository

internal suspend fun HistoryRepository.exportTrainingReport(context: Context, destination: Uri) {
    val workouts = finishedWorkoutsForReport()
    withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(destination, "wt")
            ?: error(context.getString(R.string.settings_backup_error))
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            val dateFormat = DateFormat.getDateTimeInstance()
            writer.appendLine(context.getString(R.string.settings_report_title))
            if (workouts.isEmpty()) writer.appendLine(context.getString(R.string.empty_history))
            for ((session, exercises) in workouts) {
                writer.newLine()
                val state = if (session.state == "COMPLETED") R.string.workout_finished else R.string.workout_finished_early
                writer.appendLine(dateFormat.format(Date(session.startWallTimeEpochMs)) + " · " + context.getString(state))
                for ((exercise, sets) in exercises) {
                    if (sets.isEmpty()) continue
                    writer.appendLine(exercise.snapshotName)
                    for (set in displayOrderedSets(sets)) {
                        val kind = if (set.kind == "WARMUP") R.string.set_kind_warmup else R.string.set_kind_work
                        val value = formatSet(context, exercise.snapshotMeasurement, set.weightGrams, set.reps, set.durationSec)
                        writer.appendLine("  " + context.getString(kind) + " · " + value)
                    }
                }
            }
        }
    }
}

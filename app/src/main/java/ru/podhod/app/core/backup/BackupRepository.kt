package ru.podhod.app.core.backup

import androidx.room.withTransaction
import java.time.Instant
import ru.podhod.app.core.data.local.PodhodDatabase
import ru.podhod.app.core.data.local.ProgramRepository

/** Room-only snapshot and replacement; SAF and DataStore coordination stay outside this class. */
class BackupRepository(private val database: PodhodDatabase) {
    suspend fun snapshot(
        settings: Map<String, String>,
        sourceDeviceInfo: BackupSourceDeviceInfo,
        exportedAt: String = Instant.now().toString(),
    ): BackupDocument = database.withTransaction {
        val dao = database.backupDao()
        BackupDocument(
            app = BackupCodec.APP_MARKER,
            backupFormatVersion = BackupCodec.FORMAT_VERSION,
            schemaVersion = BackupCodec.ROOM_SCHEMA_VERSION,
            exportedAt = exportedAt,
            sourceDeviceInfo = sourceDeviceInfo,
            workoutSessions = dao.backupSessions(),
            sessionExercises = dao.backupSessionExercises(),
            performedSets = dao.backupPerformedSets(),
            exercises = dao.backupExercises(),
            templates = dao.backupTemplates(),
            templateExercises = dao.backupTemplateExercises(),
            sequences = dao.backupSequences(),
            sequenceEntries = dao.backupSequenceEntries(),
            restTimers = dao.backupRestTimers().map { it.copy(durationSec = maxOf(it.durationSec, it.remainingSec)) },
            bodyWeightEntries = emptyList(),
            settings = settings.toMap(),
        ).also(BackupCodec::validate)
    }

    /** Replaces every app-owned table in one Room transaction. Timers are intentionally discarded. */
    suspend fun replace(plan: BackupImportPlan, restoredAtEpochMs: Long = System.currentTimeMillis()) {
        val document = plan.document
        BackupCodec.validate(document)
        val sessions = importedSessionsPaused(document.workoutSessions, restoredAtEpochMs)
        val dao = database.backupDao()
        database.withTransaction {
            dao.deletePerformedSets()
            dao.deleteRestTimers()
            dao.deleteSessionExercises()
            dao.deleteTemplateExercises()
            dao.deleteSequenceEntries()
            dao.deleteSessions()
            dao.deleteSequences()
            dao.deleteTemplates()
            dao.deleteExercises()

            dao.insertExercises(document.exercises)
            dao.insertTemplates(document.templates)
            dao.insertSequences(document.sequences)
            dao.insertSequenceEntries(document.sequenceEntries)
            dao.insertTemplateExercises(document.templateExercises)
            dao.insertSessions(sessions)
            dao.insertSessionExercises(document.sessionExercises)
            dao.insertPerformedSets(document.performedSets)
            ProgramRepository(database).pruneDeletedCatalogLinks()
            // Even if the backup includes a live timer, its monotonic deadline is device-local.
        }
    }
}

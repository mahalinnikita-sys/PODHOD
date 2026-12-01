package ru.podhod.app.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.RoomDatabase
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import androidx.room.RoomDatabase.Callback
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import ru.podhod.app.R

fun createPodhodDatabase(context: Context): PodhodDatabase =
    Room.databaseBuilder(
        context.applicationContext,
        PodhodDatabase::class.java,
        "podhod.db",
    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workout_session ADD COLUMN openSlot INTEGER DEFAULT NULL")
        db.execSQL("UPDATE workout_session SET openSlot = 1 WHERE state IN ('ACTIVE', 'PAUSED')")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_workout_session_openSlot ON workout_session(openSlot)")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workout_session ADD COLUMN sourceSequenceId TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE workout_session ADD COLUMN sourceSequenceEntryId TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE session_exercise ADD COLUMN weightIncrementGrams INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE session_exercise ADD COLUMN targetWeightGrams INTEGER DEFAULT NULL")
        db.execSQL("CREATE TABLE IF NOT EXISTS template_sequence (sequenceId TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, isActive INTEGER NOT NULL, nextIndex INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS sequence_entry (sequenceEntryId TEXT NOT NULL PRIMARY KEY, sequenceId TEXT NOT NULL, templateId TEXT NOT NULL, orderIndex INTEGER NOT NULL, FOREIGN KEY(sequenceId) REFERENCES template_sequence(sequenceId) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(templateId) REFERENCES workout_template(templateId) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sequence_entry_sequenceId_orderIndex ON sequence_entry(sequenceId, orderIndex)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sequence_entry_templateId ON sequence_entry(templateId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS rest_timer (timerId TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, status TEXT NOT NULL, durationSec INTEGER NOT NULL, remainingSec INTEGER NOT NULL, startElapsedRealtimeMs INTEGER NOT NULL, deadlineElapsedRealtimeMs INTEGER NOT NULL, deadlineWallTimeEpochMs INTEGER NOT NULL, revision INTEGER NOT NULL, FOREIGN KEY(sessionId) REFERENCES workout_session(sessionId) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_rest_timer_sessionId ON rest_timer(sessionId)")
    }
}

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercise WHERE isArchived = 0 ORDER BY name")
    fun observeActiveExercises(): Flow<List<ExerciseEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(exercise: ExerciseEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(exercises: List<ExerciseEntity>)

    @Query("SELECT * FROM exercise ORDER BY exerciseId")
    suspend fun allNow(): List<ExerciseEntity>

    @Query("SELECT * FROM exercise WHERE exerciseId = :id")
    suspend fun findById(id: String): ExerciseEntity?

    @Query("SELECT * FROM exercise WHERE isArchived = 0 AND name = :name COLLATE NOCASE ORDER BY exerciseId LIMIT 1")
    suspend fun findActiveByName(name: String): ExerciseEntity?

    @Query("SELECT * FROM exercise ORDER BY isArchived, name COLLATE NOCASE")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT e.exerciseId AS exerciseId, e.name AS exerciseName, e.measureMode AS measureMode, e.isArchived AS isArchived, COUNT(DISTINCT ws.sessionId) AS workoutCount, MAX(ws.startWallTimeEpochMs) AS latestStartWallTimeEpochMs FROM exercise e JOIN session_exercise se ON se.sourceExerciseId = e.exerciseId JOIN workout_session ws ON ws.sessionId = se.sessionId AND ws.state IN ('COMPLETED', 'ENDED_EARLY') WHERE EXISTS (SELECT 1 FROM performed_set ps WHERE ps.sessionExerciseId = se.sessionExerciseId) AND (:query = '' OR e.name LIKE '%' || :query || '%' COLLATE NOCASE) GROUP BY e.exerciseId, e.name, e.measureMode, e.isArchived ORDER BY e.name COLLATE NOCASE, e.exerciseId LIMIT :limit OFFSET :offset")
    fun observeHistoryCatalog(query: String, limit: Int, offset: Int): Flow<List<ExerciseHistoryCatalogRow>>

    @Query("UPDATE exercise SET name = :name, primaryMuscle = :primaryMuscle, equipment = :equipment, measureMode = :measureMode, defaultIncrementGrams = :incrementGrams, defaultRestSec = :restSec, weightMeaning = :weightMeaning, unilateralMode = :unilateralMode WHERE exerciseId = :id AND isArchived = 0")
    suspend fun updateDefinition(
        id: String,
        name: String,
        primaryMuscle: String?,
        equipment: String?,
        measureMode: String,
        incrementGrams: Int,
        restSec: Int,
        weightMeaning: String,
        unilateralMode: String,
    ): Int

    @Query("UPDATE exercise SET isArchived = :archived WHERE exerciseId = :id")
    suspend fun setArchived(id: String, archived: Boolean): Int
}

data class TemplateExerciseWithDefinition(
    @androidx.room.Embedded val templateExercise: TemplateExerciseEntity,
    @androidx.room.Relation(parentColumn = "exerciseId", entityColumn = "exerciseId")
    val exercise: ExerciseEntity,
)

data class ProgramSequenceRow(
    val sequenceId: String,
    val title: String,
    val isActive: Boolean,
    val nextIndex: Int,
    val sequenceEntryId: String?,
    val templateId: String?,
    val templateName: String?,
    val templateArchived: Boolean?,
    val templateExerciseCount: Int?,
)

data class ExerciseHistoryCatalogRow(
    val exerciseId: String,
    val exerciseName: String,
    val measureMode: String,
    val isArchived: Boolean,
    val workoutCount: Int,
    val latestStartWallTimeEpochMs: Long,
)

@Dao
interface ProgramDao {
    @Query("SELECT * FROM workout_template WHERE isArchived = 0 ORDER BY name COLLATE NOCASE")
    fun observeTemplates(): Flow<List<WorkoutTemplateEntity>>

    @Query("SELECT * FROM workout_template ORDER BY name COLLATE NOCASE")
    fun observeAllTemplates(): Flow<List<WorkoutTemplateEntity>>

    @Query("SELECT * FROM workout_template ORDER BY templateId")
    suspend fun allTemplatesNow(): List<WorkoutTemplateEntity>

    @Query("SELECT * FROM workout_template WHERE templateId = :id")
    suspend fun template(id: String): WorkoutTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplate(template: WorkoutTemplateEntity)

    @Query("UPDATE workout_template SET name = :name, description = :description WHERE templateId = :id AND isArchived = 0")
    suspend fun updateTemplate(id: String, name: String, description: String?): Int

    @Query("UPDATE workout_template SET isArchived = :archived WHERE templateId = :id")
    suspend fun setTemplateArchived(id: String, archived: Boolean): Int

    @Transaction
    @Query("SELECT * FROM template_exercise WHERE templateId = :templateId ORDER BY orderIndex")
    fun observeTemplateExercises(templateId: String): Flow<List<TemplateExerciseWithDefinition>>

    @Transaction
    @Query("SELECT * FROM template_exercise WHERE templateId = :templateId ORDER BY orderIndex")
    suspend fun templateExercises(templateId: String): List<TemplateExerciseWithDefinition>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplateExercise(item: TemplateExerciseEntity)

    @Query("UPDATE template_exercise SET targetWorkSets = :sets, targetRepsMin = :repsMin, targetRepsMax = :repsMax, defaultWeightGrams = :weightGrams, restSec = :restSec, perExerciseIncrementGrams = :incrementGrams WHERE templateExerciseId = :id")
    suspend fun updateTemplateExercise(
        id: String,
        sets: Int,
        repsMin: Int?,
        repsMax: Int?,
        weightGrams: Int?,
        restSec: Int?,
        incrementGrams: Int?,
    ): Int

    @Query("DELETE FROM template_exercise WHERE templateExerciseId = :id")
    suspend fun removeTemplateExercise(id: String): Int

    @Query("DELETE FROM template_exercise WHERE templateId = :templateId")
    suspend fun removeAllTemplateExercises(templateId: String): Int

    @Query("SELECT DISTINCT te.templateId FROM template_exercise te JOIN exercise e ON e.exerciseId = te.exerciseId JOIN workout_template t ON t.templateId = te.templateId WHERE e.isArchived = 1 OR t.isArchived = 1")
    suspend fun templatesWithDeletedLinks(): List<String>

    @Query("DELETE FROM template_exercise WHERE templateId = :templateId AND (exerciseId IN (SELECT exerciseId FROM exercise WHERE isArchived = 1) OR templateId IN (SELECT templateId FROM workout_template WHERE isArchived = 1))")
    suspend fun removeDeletedExerciseLinks(templateId: String): Int

    @Query("UPDATE template_exercise SET orderIndex = :orderIndex WHERE templateExerciseId = :id")
    suspend fun setTemplateExerciseOrder(id: String, orderIndex: Int): Int

    @Query("SELECT * FROM template_sequence WHERE isActive = 1 ORDER BY title LIMIT 1")
    fun observeActiveSequence(): Flow<TemplateSequenceEntity?>

    @Query("SELECT * FROM template_sequence ORDER BY title COLLATE NOCASE")
    fun observeSequences(): Flow<List<TemplateSequenceEntity>>

    @Query("SELECT s.sequenceId AS sequenceId, s.title AS title, s.isActive AS isActive, s.nextIndex AS nextIndex, e.sequenceEntryId AS sequenceEntryId, e.templateId AS templateId, t.name AS templateName, t.isArchived AS templateArchived, (SELECT COUNT(*) FROM template_exercise te WHERE te.templateId = t.templateId) AS templateExerciseCount FROM template_sequence s LEFT JOIN sequence_entry e ON e.sequenceId = s.sequenceId LEFT JOIN workout_template t ON t.templateId = e.templateId ORDER BY s.title COLLATE NOCASE, e.orderIndex")
    fun observeSequenceRows(): Flow<List<ProgramSequenceRow>>

    @Query("SELECT * FROM template_sequence WHERE sequenceId = :id")
    suspend fun sequence(id: String): TemplateSequenceEntity?

    @Query("SELECT * FROM template_sequence WHERE isActive = 1 ORDER BY title LIMIT 1")
    suspend fun activeSequence(): TemplateSequenceEntity?

    @Query("SELECT * FROM sequence_entry WHERE sequenceId = :id ORDER BY orderIndex")
    suspend fun sequenceEntries(id: String): List<SequenceEntryEntity>

    @Query("SELECT DISTINCT se.sequenceId FROM sequence_entry se JOIN workout_template t ON t.templateId = se.templateId WHERE t.isArchived = 1")
    suspend fun sequencesWithDeletedTemplates(): List<String>

    @Query("DELETE FROM sequence_entry WHERE sequenceId = :id AND templateId IN (SELECT templateId FROM workout_template WHERE isArchived = 1)")
    suspend fun removeDeletedTemplateLinks(id: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSequence(sequence: TemplateSequenceEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSequenceEntry(entry: SequenceEntryEntity)

    @Query("UPDATE template_sequence SET title = :title, nextIndex = :nextIndex WHERE sequenceId = :id")
    suspend fun updateSequence(id: String, title: String, nextIndex: Int): Int

    @Query("UPDATE template_sequence SET isActive = 0")
    suspend fun deactivateSequences()

    @Query("UPDATE template_sequence SET isActive = 1 WHERE sequenceId = :id")
    suspend fun activateSequence(id: String): Int

    @Query("UPDATE template_sequence SET nextIndex = :nextIndex WHERE sequenceId = :id")
    suspend fun setSequenceNextIndex(id: String, nextIndex: Int): Int

    @Query("DELETE FROM sequence_entry WHERE sequenceEntryId = :id")
    suspend fun removeSequenceEntry(id: String): Int

    @Query("UPDATE sequence_entry SET orderIndex = :orderIndex WHERE sequenceEntryId = :id")
    suspend fun setSequenceEntryOrder(id: String, orderIndex: Int): Int
}

@Dao
interface RestTimerDao {
    @Query("SELECT rt.* FROM rest_timer rt JOIN workout_session ws ON ws.sessionId = rt.sessionId WHERE ws.openSlot = 1 AND ws.state = 'ACTIVE' LIMIT 1")
    fun observeOpenTimer(): Flow<RestTimerEntity?>

    @Query("SELECT rt.* FROM rest_timer rt JOIN workout_session ws ON ws.sessionId = rt.sessionId WHERE ws.openSlot = 1 AND ws.state = 'ACTIVE' LIMIT 1")
    suspend fun getOpenTimer(): RestTimerEntity?

    @Query("SELECT se.snapshotName FROM session_exercise se JOIN performed_set ps ON ps.sessionExerciseId = se.sessionExerciseId WHERE se.sessionId = :sessionId ORDER BY ps.createdAtEpochMs DESC, ps.orderIndex DESC LIMIT 1")
    suspend fun exerciseName(sessionId: String): String?
    @Query("SELECT * FROM rest_timer WHERE sessionId = :sessionId LIMIT 1")
    fun observeForSession(sessionId: String): Flow<RestTimerEntity?>

    @Query("SELECT * FROM rest_timer WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getForSession(sessionId: String): RestTimerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(timer: RestTimerEntity)

    @Query("UPDATE rest_timer SET status = :status, durationSec = MAX(durationSec, :remainingSec), remainingSec = :remainingSec, startElapsedRealtimeMs = :startElapsed, deadlineElapsedRealtimeMs = :deadlineElapsed, deadlineWallTimeEpochMs = :deadlineWall, revision = revision + 1 WHERE sessionId = :sessionId")
    suspend fun updateState(
        sessionId: String,
        status: String,
        remainingSec: Int,
        startElapsed: Long,
        deadlineElapsed: Long,
        deadlineWall: Long,
    ): Int

    @Query("DELETE FROM rest_timer WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String): Int
}

@Dao
interface BackupDao {
    @Query("SELECT * FROM exercise ORDER BY exerciseId") suspend fun backupExercises(): List<ExerciseEntity>
    @Query("SELECT * FROM workout_template ORDER BY templateId") suspend fun backupTemplates(): List<WorkoutTemplateEntity>
    @Query("SELECT * FROM template_sequence ORDER BY sequenceId") suspend fun backupSequences(): List<TemplateSequenceEntity>
    @Query("SELECT * FROM sequence_entry ORDER BY sequenceId, orderIndex, sequenceEntryId") suspend fun backupSequenceEntries(): List<SequenceEntryEntity>
    @Query("SELECT * FROM template_exercise ORDER BY templateId, orderIndex, templateExerciseId") suspend fun backupTemplateExercises(): List<TemplateExerciseEntity>
    @Query("SELECT * FROM workout_session ORDER BY startWallTimeEpochMs, sessionId") suspend fun backupSessions(): List<WorkoutSessionEntity>
    @Query("SELECT * FROM session_exercise ORDER BY sessionId, orderIndex, sessionExerciseId") suspend fun backupSessionExercises(): List<SessionExerciseEntity>
    @Query("SELECT * FROM performed_set ORDER BY sessionExerciseId, kind, orderIndex, setId") suspend fun backupPerformedSets(): List<PerformedSetEntity>
    @Query("SELECT * FROM rest_timer ORDER BY sessionId") suspend fun backupRestTimers(): List<RestTimerEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertExercises(rows: List<ExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertTemplates(rows: List<WorkoutTemplateEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertSequences(rows: List<TemplateSequenceEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertSequenceEntries(rows: List<SequenceEntryEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertTemplateExercises(rows: List<TemplateExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertSessions(rows: List<WorkoutSessionEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertSessionExercises(rows: List<SessionExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertPerformedSets(rows: List<PerformedSetEntity>)

    @Query("DELETE FROM performed_set") suspend fun deletePerformedSets()
    @Query("DELETE FROM rest_timer") suspend fun deleteRestTimers()
    @Query("DELETE FROM session_exercise") suspend fun deleteSessionExercises()
    @Query("DELETE FROM template_exercise") suspend fun deleteTemplateExercises()
    @Query("DELETE FROM sequence_entry") suspend fun deleteSequenceEntries()
    @Query("DELETE FROM workout_session") suspend fun deleteSessions()
    @Query("DELETE FROM template_sequence") suspend fun deleteSequences()
    @Query("DELETE FROM workout_template") suspend fun deleteTemplates()
    @Query("DELETE FROM exercise") suspend fun deleteExercises()
}

@Dao
interface WorkoutSessionDao {
    @Query("UPDATE workout_session SET bootMarker = :mark WHERE sessionId = :sessionId")
    suspend fun updateTimerBootMarker(sessionId: String, mark: String?)
    @Query("SELECT * FROM workout_session WHERE state IN ('ACTIVE', 'PAUSED') LIMIT 1")
    fun observeOpenSession(): Flow<WorkoutSessionEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(session: WorkoutSessionEntity)

    @Query("SELECT * FROM workout_session WHERE state IN ('ACTIVE', 'PAUSED') ORDER BY startWallTimeEpochMs DESC LIMIT 1")
    suspend fun getOpenSession(): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE sessionId = :id")
    suspend fun getSession(id: String): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE sessionId = :id")
    fun observeFinishedSession(id: String): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_session WHERE state IN ('COMPLETED', 'ENDED_EARLY') ORDER BY startWallTimeEpochMs DESC")
    fun observeFinished(): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_session WHERE state IN ('COMPLETED', 'ENDED_EARLY') ORDER BY startWallTimeEpochMs DESC LIMIT :limit")
    fun observeRecentFinished(limit: Int): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT ws.*, (SELECT COUNT(*) FROM performed_set ps JOIN session_exercise se ON se.sessionExerciseId = ps.sessionExerciseId WHERE se.sessionId = ws.sessionId AND ps.kind = 'WORK') AS workSetCount, (SELECT COUNT(*) FROM session_exercise se WHERE se.sessionId = ws.sessionId) AS exerciseCount, (SELECT COALESCE(GROUP_CONCAT(ordered.snapshotName, ' · '), '') FROM (SELECT snapshotName FROM session_exercise WHERE sessionId = ws.sessionId ORDER BY orderIndex) AS ordered) AS exerciseSummary FROM workout_session ws WHERE ws.state IN ('COMPLETED', 'ENDED_EARLY') AND (:startInclusive IS NULL OR ws.startWallTimeEpochMs >= :startInclusive) AND (:endExclusive IS NULL OR ws.startWallTimeEpochMs < :endExclusive) AND (:query = '' OR COALESCE(ws.note, '') LIKE '%' || :query || '%' COLLATE NOCASE OR EXISTS (SELECT 1 FROM workout_template wt WHERE wt.templateId = ws.sourceTemplateId AND wt.name LIKE '%' || :query || '%' COLLATE NOCASE) OR EXISTS (SELECT 1 FROM session_exercise se WHERE se.sessionId = ws.sessionId AND se.snapshotName LIKE '%' || :query || '%' COLLATE NOCASE)) ORDER BY ws.startWallTimeEpochMs DESC, ws.sessionId DESC LIMIT :limit OFFSET :offset")
    fun observeFinishedPage(query: String, startInclusive: Long?, endExclusive: Long?, limit: Int, offset: Int): Flow<List<FinishedSessionSummary>>

    @Query("SELECT COUNT(*) FROM workout_session ws WHERE ws.state IN ('COMPLETED', 'ENDED_EARLY') AND (:startInclusive IS NULL OR ws.startWallTimeEpochMs >= :startInclusive) AND (:endExclusive IS NULL OR ws.startWallTimeEpochMs < :endExclusive) AND (:query = '' OR COALESCE(ws.note, '') LIKE '%' || :query || '%' COLLATE NOCASE OR EXISTS (SELECT 1 FROM workout_template wt WHERE wt.templateId = ws.sourceTemplateId AND wt.name LIKE '%' || :query || '%' COLLATE NOCASE) OR EXISTS (SELECT 1 FROM session_exercise se WHERE se.sessionId = ws.sessionId AND se.snapshotName LIKE '%' || :query || '%' COLLATE NOCASE))")
    fun observeFinishedCount(query: String, startInclusive: Long?, endExclusive: Long?): Flow<Int>

    @Query("SELECT date(startWallTimeEpochMs / 1000, 'unixepoch', 'localtime') AS localDate, COUNT(*) AS workoutCount FROM workout_session WHERE state IN ('COMPLETED', 'ENDED_EARLY') AND startWallTimeEpochMs >= :startInclusive AND startWallTimeEpochMs < :endExclusive GROUP BY localDate ORDER BY localDate")
    fun observeWorkoutDayCounts(startInclusive: Long, endExclusive: Long): Flow<List<WorkoutDayCount>>

    @Query("SELECT COUNT(*) AS finishedWorkoutCount, COUNT(DISTINCT date(startWallTimeEpochMs / 1000, 'unixepoch', 'localtime')) AS workoutDayCount, (SELECT COUNT(*) FROM performed_set ps JOIN session_exercise se ON se.sessionExerciseId = ps.sessionExerciseId JOIN workout_session child ON child.sessionId = se.sessionId WHERE child.state IN ('COMPLETED', 'ENDED_EARLY') AND ps.kind = 'WORK' AND child.startWallTimeEpochMs >= :startInclusive AND child.startWallTimeEpochMs < :endExclusive) AS workSetCount FROM workout_session WHERE state IN ('COMPLETED', 'ENDED_EARLY') AND startWallTimeEpochMs >= :startInclusive AND startWallTimeEpochMs < :endExclusive")
    fun observeOverviewAggregate(startInclusive: Long, endExclusive: Long): Flow<OverviewAggregate>

    @Query("UPDATE workout_session SET note = :note WHERE sessionId = :id AND state IN ('COMPLETED', 'ENDED_EARLY')")
    suspend fun updateFinishedNote(id: String, note: String?): Int

    @Query("DELETE FROM workout_session WHERE sessionId = :id AND state IN ('COMPLETED', 'ENDED_EARLY')")
    suspend fun deleteFinished(id: String): Int

    @Query("UPDATE workout_session SET state = :state, finishTimeEpochMs = :finish, openSlot = NULL WHERE sessionId = :id AND state IN ('ACTIVE', 'PAUSED')")
    suspend fun finishIfOpen(id: String, state: String, finish: Long): Int

    @Query("UPDATE workout_session SET state = :state, accumulatedPauseMs = :accumulated, pausedAtWallTimeEpochMs = :pausedAt WHERE sessionId = :id AND state = :expected")
    suspend fun transition(id: String, expected: String, state: String, accumulated: Long, pausedAt: Long?): Int
}

@Dao
interface PerformedSetDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(set: PerformedSetEntity)

    @Update
    suspend fun update(set: PerformedSetEntity)

    @Query("SELECT * FROM performed_set WHERE sessionExerciseId = :exerciseId ORDER BY orderIndex")
    fun observeForExercise(exerciseId: String): Flow<List<PerformedSetEntity>>

    @Query("SELECT * FROM performed_set WHERE sessionExerciseId = :exerciseId ORDER BY orderIndex")
    suspend fun getForExercise(exerciseId: String): List<PerformedSetEntity>

    @Query("SELECT * FROM performed_set WHERE setId = :setId")
    suspend fun getById(setId: String): PerformedSetEntity?

    @Query("SELECT COUNT(*) FROM performed_set ps JOIN session_exercise se ON se.sessionExerciseId = ps.sessionExerciseId WHERE se.sessionId = :sessionId")
    suspend fun countForSession(sessionId: String): Int

    @Query("SELECT ps.* FROM performed_set ps WHERE ps.sessionExerciseId = (SELECT prior.sessionExerciseId FROM session_exercise prior JOIN workout_session session ON session.sessionId = prior.sessionId WHERE prior.sourceExerciseId = :exerciseId AND prior.snapshotMeasurement = :measureMode AND prior.sessionId != :currentSessionId AND prior.status != 'SKIPPED' AND session.state IN ('COMPLETED', 'ENDED_EARLY') AND EXISTS (SELECT 1 FROM performed_set actual WHERE actual.sessionExerciseId = prior.sessionExerciseId) ORDER BY session.startWallTimeEpochMs DESC, session.finishTimeEpochMs DESC, session.sessionId DESC, prior.orderIndex DESC LIMIT 1) AND ps.kind = :kind AND (SELECT COUNT(*) FROM performed_set earlier WHERE earlier.sessionExerciseId = ps.sessionExerciseId AND earlier.kind = ps.kind AND earlier.orderIndex < ps.orderIndex) = :setIndex ORDER BY ps.orderIndex LIMIT 1")
    suspend fun latestRecordedForExercise(
        exerciseId: String,
        currentSessionId: String,
        measureMode: String,
        kind: String,
        setIndex: Int,
    ): PerformedSetEntity?
}

@Dao
interface SessionExerciseDao {
    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY orderIndex")
    fun observeForSession(sessionId: String): Flow<List<SessionExerciseEntity>>

    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY orderIndex")
    suspend fun getForSession(sessionId: String): List<SessionExerciseEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(exercise: SessionExerciseEntity)

    @Query("UPDATE session_exercise SET status = :status WHERE sessionExerciseId = :id AND status = 'PLANNED'")
    suspend fun markStatus(id: String, status: String): Int

    @Query("UPDATE session_exercise SET status = 'COMPLETED' WHERE sessionExerciseId = :id AND status = 'PLANNED'")
    suspend fun complete(id: String): Int
}

data class SessionExerciseWithSets(
    @androidx.room.Embedded val exercise: SessionExerciseEntity,
    @androidx.room.Relation(parentColumn = "sessionExerciseId", entityColumn = "sessionExerciseId")
    val sets: List<PerformedSetEntity>,
)

data class FinishedSessionSummary(
    @androidx.room.Embedded val session: WorkoutSessionEntity,
    val workSetCount: Int,
    val exerciseCount: Int,
    val exerciseSummary: String,
)

data class WorkoutDayCount(
    val localDate: String,
    val workoutCount: Int,
)

data class OverviewAggregate(
    val finishedWorkoutCount: Int,
    val workoutDayCount: Int,
    val workSetCount: Int,
)

data class ExerciseHistoryEntry(
    @androidx.room.Embedded val exercise: SessionExerciseEntity,
    @androidx.room.Relation(parentColumn = "sessionId", entityColumn = "sessionId")
    val session: WorkoutSessionEntity,
    @androidx.room.Relation(parentColumn = "sessionExerciseId", entityColumn = "sessionExerciseId")
    val sets: List<PerformedSetEntity>,
)

data class FinishedWorkoutDetails(
    val session: WorkoutSessionEntity,
    val exercises: List<SessionExerciseWithSets>,
)

@androidx.room.Dao
interface WorkoutTransactionDao {
    @Transaction
    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY orderIndex")
    fun observeExercisesWithSets(sessionId: String): Flow<List<SessionExerciseWithSets>>

    @Transaction
    @Query("SELECT se.* FROM session_exercise se JOIN workout_session ws ON ws.sessionId = se.sessionId WHERE se.sourceExerciseId = :exerciseId AND ws.state IN ('COMPLETED', 'ENDED_EARLY') AND (:startInclusive IS NULL OR ws.startWallTimeEpochMs >= :startInclusive) AND (:endExclusive IS NULL OR ws.startWallTimeEpochMs < :endExclusive) AND EXISTS (SELECT 1 FROM performed_set ps WHERE ps.sessionExerciseId = se.sessionExerciseId) ORDER BY ws.startWallTimeEpochMs DESC, ws.finishTimeEpochMs DESC, ws.sessionId DESC, se.orderIndex LIMIT :limit OFFSET :offset")
    fun observeExerciseHistory(exerciseId: String, startInclusive: Long?, endExclusive: Long?, limit: Int, offset: Int): Flow<List<ExerciseHistoryEntry>>

    @Transaction
    @Query("SELECT se.* FROM session_exercise se JOIN workout_session ws ON ws.sessionId = se.sessionId WHERE se.sourceExerciseId = :exerciseId AND ws.state IN ('COMPLETED', 'ENDED_EARLY') AND EXISTS (SELECT 1 FROM performed_set ps WHERE ps.sessionExerciseId = se.sessionExerciseId) ORDER BY ws.startWallTimeEpochMs, ws.finishTimeEpochMs, ws.sessionId, se.orderIndex")
    fun observeAllExerciseHistory(exerciseId: String): Flow<List<ExerciseHistoryEntry>>

    @Transaction
    suspend fun startFree(now: Long): WorkoutSessionEntity {
        if (openSession() != null) throw WorkoutFailure(R.string.session_open_exists)
        return WorkoutSessionEntity(
            sourceTemplateId = null, launchKind = "FREE", state = "ACTIVE", startWallTimeEpochMs = now,
            startElapsedRealtimeMs = null, bootMarker = null, finishTimeEpochMs = null,
            pausedAtWallTimeEpochMs = null, note = null, openSlot = 1,
        ).also { insertSession(it) }
    }

    @Query("SELECT * FROM template_exercise WHERE templateId = :templateId ORDER BY orderIndex")
    suspend fun templateExercises(templateId: String): List<TemplateExerciseEntity>

    @Query("SELECT * FROM exercise WHERE exerciseId = :id")
    suspend fun exerciseDefinition(id: String): ExerciseEntity?

    @Query("SELECT * FROM sequence_entry WHERE sequenceEntryId = :id")
    suspend fun sequenceEntry(id: String): SequenceEntryEntity?

    @Query("SELECT * FROM sequence_entry WHERE sequenceId = :sequenceId ORDER BY orderIndex")
    suspend fun sequenceEntries(sequenceId: String): List<SequenceEntryEntity>

    @Query("SELECT COUNT(*) FROM performed_set ps JOIN session_exercise se ON se.sessionExerciseId = ps.sessionExerciseId WHERE se.sessionId = :sessionId")
    suspend fun countForSession(sessionId: String): Int

    @Query("SELECT * FROM template_sequence WHERE sequenceId = :id")
    suspend fun sequence(id: String): TemplateSequenceEntity?

    @Query("UPDATE template_sequence SET nextIndex = :nextIndex WHERE sequenceId = :id")
    suspend fun advanceSequence(id: String, nextIndex: Int): Int

    @Query("SELECT * FROM workout_session WHERE state IN ('ACTIVE', 'PAUSED') LIMIT 1")
    suspend fun openSession(): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE sessionId = :id")
    suspend fun getSession(id: String): WorkoutSessionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: WorkoutSessionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExercise(exercise: ExerciseEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSessionExercise(exercise: SessionExerciseEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSet(set: PerformedSetEntity): Long

    @Update
    suspend fun updateSet(set: PerformedSetEntity)

    @Query("DELETE FROM performed_set WHERE setId = :setId")
    suspend fun deleteSet(setId: String): Int

    @Query("UPDATE performed_set SET orderIndex = :orderIndex WHERE setId = :setId")
    suspend fun updateSetOrder(setId: String, orderIndex: Int): Int

    @Query("SELECT * FROM performed_set WHERE setId = :id")
    suspend fun setById(id: String): PerformedSetEntity?

    @Query("SELECT * FROM session_exercise WHERE sessionExerciseId = :id")
    suspend fun sessionExercise(id: String): SessionExerciseEntity?

    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY orderIndex")
    suspend fun exercises(sessionId: String): List<SessionExerciseEntity>

    @Query("SELECT * FROM performed_set WHERE sessionExerciseId = :id ORDER BY orderIndex")
    suspend fun sets(id: String): List<PerformedSetEntity>

    @Query("UPDATE session_exercise SET status = :status WHERE sessionExerciseId = :id AND status = 'PLANNED'")
    suspend fun updateExerciseStatus(id: String, status: String): Int

    @Query("UPDATE session_exercise SET orderIndex = :orderIndex WHERE sessionExerciseId = :id")
    suspend fun updateExerciseOrder(id: String, orderIndex: Int): Int

    @Query("UPDATE workout_session SET state = :state, finishTimeEpochMs = :finish, openSlot = NULL WHERE sessionId = :id AND state IN ('ACTIVE', 'PAUSED')")
    suspend fun end(id: String, state: String, finish: Long): Int

    @Query("DELETE FROM workout_session WHERE sessionId = :id AND state IN ('ACTIVE', 'PAUSED')")
    suspend fun deleteOpen(id: String): Int
}

@Database(
    entities = [
        ExerciseEntity::class,
        WorkoutTemplateEntity::class,
        TemplateSequenceEntity::class,
        SequenceEntryEntity::class,
        TemplateExerciseEntity::class,
        WorkoutSessionEntity::class,
        SessionExerciseEntity::class,
        PerformedSetEntity::class,
        RestTimerEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class PodhodDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao
    abstract fun workoutSessionDao(): WorkoutSessionDao
    abstract fun performedSetDao(): PerformedSetDao
    abstract fun sessionExerciseDao(): SessionExerciseDao
    abstract fun workoutTransactionDao(): WorkoutTransactionDao
    abstract fun programDao(): ProgramDao
    abstract fun restTimerDao(): RestTimerDao
    abstract fun backupDao(): BackupDao
}

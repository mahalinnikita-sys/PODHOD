package ru.podhod.app.core.backup

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertThrows
import ru.podhod.app.core.data.local.ExerciseEntity
import ru.podhod.app.core.data.local.PerformedSetEntity
import ru.podhod.app.core.data.local.RestTimerEntity
import ru.podhod.app.core.data.local.SequenceEntryEntity
import ru.podhod.app.core.data.local.SessionExerciseEntity
import ru.podhod.app.core.data.local.TemplateExerciseEntity
import ru.podhod.app.core.data.local.TemplateSequenceEntity
import ru.podhod.app.core.data.local.WorkoutSessionEntity
import ru.podhod.app.core.data.local.WorkoutTemplateEntity

class BackupCodecTest {
    @Test
    fun roundTripsVersionedSnapshotWithNullsUnicodeAndLiveTimer() {
        val source = backup()

        val encoded = BackupCodec.encode(source)
        val decoded = BackupCodec.decode(encoded)

        assertEquals(source, decoded.document)
        assertEquals(BackupPreview(1, 1, 1, 1, 1_700_000_000_000), decoded.preview)
        assertTrue(encoded.contains("\"bodyWeightEntries\":[]"))
        assertTrue(encoded.contains("Жим"))
    }

    @Test
    fun unknownFormatAndSchemaVersionsAreRejected() {
        assertThrows(BackupFormatException::class.java) { BackupCodec.encode(backup().copy(backupFormatVersion = 2)) }
        assertThrows(BackupFormatException::class.java) { BackupCodec.encode(backup().copy(schemaVersion = 2)) }
    }

    @Test
    fun nonEmptyBodyWeightIsRejectedInsteadOfSilentlyDropped() {
        val error = assertThrows(BackupFormatException::class.java) {
            BackupCodec.decode(BackupCodec.encode(backup()).replace("\"bodyWeightEntries\":[]", "\"bodyWeightEntries\":[{}]"))
        }
        assertTrue(error.message.orEmpty().contains("массы тела"))
    }

    @Test
    fun brokenForeignKeyAndDuplicateIdsAreRejectedDuringStaging() {
        val invalidLink = backup().copy(
            templateExercises = listOf(backup().templateExercises.single().copy(exerciseId = uuid(20))),
        )
        assertThrows(BackupFormatException::class.java) { BackupCodec.encode(invalidLink) }

        val duplicate = backup().copy(exercises = listOf(backup().exercises.single(), backup().exercises.single()))
        assertThrows(BackupFormatException::class.java) { BackupCodec.encode(duplicate) }
    }

    @Test
    fun malformedTrailingAndDuplicateJsonFieldsAreRejected() {
        val valid = BackupCodec.encode(backup())
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode(valid + " garbage") }
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode(valid.replaceFirst("\"app\":\"PODHOD\"", "\"app\":\"PODHOD\",\"app\":\"PODHOD\"")) }
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode("{not-json}") }
    }

    @Test
    fun restorePausesOpenSessionAndClearsDeviceLocalClockMarkers() {
        val session = backup().workoutSessions.single()
        val restored = importedSessionsPaused(listOf(session), 1_700_000_100_000).single()

        assertEquals("PAUSED", restored.state)
        assertEquals(1, restored.openSlot)
        assertEquals(1_700_000_100_000, restored.pausedAtWallTimeEpochMs)
        assertNull(restored.startElapsedRealtimeMs)
        assertNull(restored.bootMarker)
        assertFalse(restored.finishTimeEpochMs != null)
    }

    private fun backup(): BackupDocument {
        val exerciseId = uuid(1)
        val templateId = uuid(2)
        val templateExerciseId = uuid(3)
        val sequenceId = uuid(4)
        val sequenceEntryId = uuid(5)
        val sessionId = uuid(6)
        val sessionExerciseId = uuid(7)
        val setId = uuid(8)
        val timerId = uuid(9)
        return BackupDocument(
            app = BackupCodec.APP_MARKER,
            backupFormatVersion = BackupCodec.FORMAT_VERSION,
            schemaVersion = BackupCodec.ROOM_SCHEMA_VERSION,
            exportedAt = "2026-11-19T12:00:00Z",
            sourceDeviceInfo = BackupSourceDeviceInfo("0.1.0", 37),
            workoutSessions = listOf(
                WorkoutSessionEntity(
                    sessionId = sessionId,
                    sourceTemplateId = templateId,
                    sourceSequenceId = sequenceId,
                    sourceSequenceEntryId = sequenceEntryId,
                    launchKind = "SEQUENCE",
                    state = "ACTIVE",
                    startWallTimeEpochMs = 1_700_000_000_000,
                    startElapsedRealtimeMs = 45_000,
                    bootMarker = "device-local-boot-marker",
                    finishTimeEpochMs = null,
                    accumulatedPauseMs = 10_000,
                    pausedAtWallTimeEpochMs = null,
                    note = "Пример \"подхода\"",
                    openSlot = 1,
                ),
            ),
            sessionExercises = listOf(
                SessionExerciseEntity(
                    sessionExerciseId = sessionExerciseId,
                    sessionId = sessionId,
                    sourceExerciseId = exerciseId,
                    sourceTemplateExerciseId = templateExerciseId,
                    snapshotName = "Жим лёжа",
                    snapshotMeasurement = "WEIGHT_REPS",
                    snapshotWeightMeaning = "TOTAL_LOAD",
                    orderIndex = 0,
                    status = "PLANNED",
                    targetWorkSets = 3,
                    targetRepsMin = 8,
                    targetRepsMax = 12,
                    restSec = 90,
                    weightIncrementGrams = 2_500,
                    targetWeightGrams = 60_000,
                ),
            ),
            performedSets = listOf(
                PerformedSetEntity(
                    setId = setId,
                    sessionExerciseId = sessionExerciseId,
                    orderIndex = 0,
                    kind = "WORK",
                    weightGrams = 60_000,
                    reps = 8,
                    durationSec = null,
                    sideMode = "SINGLE",
                    createdAtEpochMs = 1_700_000_000_100,
                    revision = 0,
                ),
            ),
            exercises = listOf(
                ExerciseEntity(
                    exerciseId = exerciseId,
                    name = "Жим лёжа",
                    primaryMuscle = null,
                    equipment = "Штанга",
                    measureMode = "WEIGHT_REPS",
                    defaultIncrementGrams = 2_500,
                    defaultRestSec = 90,
                    weightMeaning = "TOTAL_LOAD",
                    unilateralMode = "SINGLE",
                    isArchived = false,
                ),
            ),
            templates = listOf(WorkoutTemplateEntity(templateId, "Силовая", null, false)),
            templateExercises = listOf(TemplateExerciseEntity(templateExerciseId, templateId, exerciseId, 0, 3, 8, 12, 60_000, 90, 2_500)),
            sequences = listOf(TemplateSequenceEntity(sequenceId, "A/B", true, 0)),
            sequenceEntries = listOf(SequenceEntryEntity(sequenceEntryId, sequenceId, templateId, 0)),
            restTimers = listOf(RestTimerEntity(timerId, sessionId, "RUNNING", 90, 80, 45_000, 55_000, 1_700_000_010_000, 1)),
            settings = mapOf(
                "appearance_theme" to "quiet_forest",
                "rest_notifications_enabled" to "true",
                "copyTone" to "fizruk",
                "messageFrequency" to "often",
            ),
        )
    }

    private fun uuid(last: Long) = UUID(0, last).toString()
}

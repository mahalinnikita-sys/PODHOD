package ru.podhod.app.core.backup

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import kotlinx.coroutines.flow.first
import ru.podhod.app.core.data.local.PodhodDatabase
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore
import ru.podhod.app.core.copy.CopyTone
import ru.podhod.app.core.copy.MessageFrequency
import ru.podhod.app.core.design.PodhodThemeOption
import ru.podhod.app.core.timer.RestSignalMode
import ru.podhod.app.core.timer.RestVibrationIntensity

/** Coordinates SAF, Room, DataStore, and the verified private rollback snapshot. */
class BackupRestoreCoordinator(
    context: Context,
    private val database: PodhodDatabase,
    private val settings: PodhodSettingsDataStore,
) {
    private val appContext = context.applicationContext
    private val repository = BackupRepository(database)
    private val rollbackFile = File(appContext.filesDir, ROLLBACK_FILE_NAME)

    suspend fun exportTo(uri: Uri) {
        val document = repository.snapshot(
            settings = portableSettings(),
            sourceDeviceInfo = BackupSourceDeviceInfo(appVersion(), android.os.Build.VERSION.SDK_INT),
        )
        val bytes = BackupCodec.encode(document).toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= MAX_BACKUP_BYTES) { "Резервная копия превышает допустимый размер." }
        val output = appContext.contentResolver.openOutputStream(uri, "wt")
            ?: error("Не удалось открыть файл для записи.")
        output.use { it.write(bytes); it.flush() }
    }

    suspend fun readImport(uri: Uri): BackupImportPlan {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: error("Не удалось открыть выбранный файл.")
        val bytes = input.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_BACKUP_BYTES) { "Файл резервной копии слишком большой." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        return BackupCodec.decode(String(bytes, StandardCharsets.UTF_8))
    }

    suspend fun restore(plan: BackupImportPlan) {
        check(!rollbackFile.exists()) { "Не завершено восстановление предыдущей операции. Перезапустите приложение." }
        val rollback = repository.snapshot(
            settings = portableSettings(),
            sourceDeviceInfo = BackupSourceDeviceInfo(appVersion(), android.os.Build.VERSION.SDK_INT),
        )
        val rollbackJson = BackupCodec.encode(rollback)
        // Re-parse before committing the private rollback file so recovery is guaranteed to be usable.
        BackupCodec.decode(rollbackJson)
        writeRollbackAtomically(rollbackJson)
        try {
            repository.replace(plan)
            applyPortableSettings(plan.document.settings)
            check(rollbackFile.delete()) { "Не удалось завершить восстановление резервной копии." }
        } catch (failure: Throwable) {
            try {
                val verifiedRollback = BackupCodec.decode(rollbackJson)
                repository.replace(verifiedRollback)
                applyPortableSettings(verifiedRollback.document.settings)
                check(rollbackFile.delete()) { "Не удалось удалить контрольную копию после отката." }
            } catch (rollbackFailure: Throwable) {
                failure.addSuppressed(rollbackFailure)
            }
            throw failure
        }
    }

    /** Must run before starter data seeding and process-death workout recovery. */
    suspend fun recoverInterruptedRestore() {
        if (!rollbackFile.exists()) return
        val json = rollbackFile.readText(StandardCharsets.UTF_8)
        val rollback = BackupCodec.decode(json)
        repository.replace(rollback)
        applyPortableSettings(rollback.document.settings)
        check(rollbackFile.delete()) { "Не удалось удалить завершённый файл восстановления." }
    }

    private suspend fun portableSettings(): Map<String, String> {
        val signal = settings.restSignal.first()
        return mapOf(
        THEME_SETTING to settings.theme.first().storageKey,
        NOTIFICATIONS_SETTING to settings.backgroundRestNotificationsEnabled.first().toString(),
        COPY_TONE_SETTING to settings.copyTone.first().storageKey,
        MESSAGE_FREQUENCY_SETTING to settings.messageFrequency.first().storageKey,
        "defaultRestSeconds" to settings.defaultRestSeconds.first().toString(),
            "restVibrationEnabled" to signal.mode.vibration.toString(),
            "restSignalMode" to signal.mode.name,
            "restVibrationIntensity" to signal.intensity.name,
        )
    }

    private suspend fun applyPortableSettings(values: Map<String, String>) {
        val themeValue = values[THEME_SETTING]
        val theme = if (themeValue == null) PodhodThemeOption.LOCKER else
            PodhodThemeOption.entries.firstOrNull { it.storageKey == themeValue }
                ?: error("В резервной копии указана неизвестная тема.")
        val notifications = when (val value = values[NOTIFICATIONS_SETTING]) {
            null, "false" -> false
            "true" -> true
            else -> error("Некорректная настройка уведомлений: $value")
        }
        val copyTone = values[COPY_TONE_SETTING]?.let { value ->
            CopyTone.entries.firstOrNull { it.storageKey == value } ?: error("В резервной копии указан неизвестный тон.")
        } ?: CopyTone.FRIENDLY
        val messageFrequency = values[MESSAGE_FREQUENCY_SETTING]?.let { value ->
            MessageFrequency.entries.firstOrNull { it.storageKey == value }
                ?: error("В резервной копии указана неизвестная частота сообщений.")
        } ?: MessageFrequency.USUAL
        val restSeconds = values["defaultRestSeconds"]?.let { value ->
            value.toIntOrNull()?.takeIf { it in 0..3_600 } ?: error(appContext.getString(ru.podhod.app.R.string.settings_rest_invalid))
        } ?: 0
        val vibration = values["restVibrationEnabled"]?.let { value ->
            value.toBooleanStrictOrNull() ?: error(appContext.getString(ru.podhod.app.R.string.settings_backup_error))
        } ?: true
        settings.restorePortableSettings(theme, notifications, copyTone, messageFrequency, restSeconds, vibration,
            RestSignalMode.fromStorage(values["restSignalMode"], vibration),
            RestVibrationIntensity.fromStorage(values["restVibrationIntensity"]),
        )
    }

    private fun writeRollbackAtomically(json: String) {
        val temporary = File(appContext.filesDir, "$ROLLBACK_FILE_NAME.tmp")
        FileOutputStream(temporary).use { stream ->
            stream.write(json.toByteArray(StandardCharsets.UTF_8))
            stream.flush()
            stream.fd.sync()
        }
        check(temporary.renameTo(rollbackFile)) { "Не удалось сохранить контрольную копию перед восстановлением." }
    }

    @Suppress("DEPRECATION")
    private fun appVersion(): String = appContext.packageManager
        .getPackageInfo(appContext.packageName, 0).versionName.orEmpty()

    companion object {
        const val THEME_SETTING = "theme"
        const val NOTIFICATIONS_SETTING = "backgroundRestNotificationsEnabled"
        const val COPY_TONE_SETTING = "copyTone"
        const val MESSAGE_FREQUENCY_SETTING = "messageFrequency"
        private const val ROLLBACK_FILE_NAME = "g5_restore_rollback.json"
        private const val MAX_BACKUP_BYTES = BackupCodec.MAX_BACKUP_CHARS
    }
}

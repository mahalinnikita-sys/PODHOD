package ru.podhod.app.core.data.local

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import ru.podhod.app.core.backup.BackupRestoreCoordinator
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore
import ru.podhod.app.core.timer.RestTimerCoordinator
import ru.podhod.app.core.timer.RestTimerService
import android.provider.Settings
import android.util.Log
import ru.podhod.app.core.importing.CatalogImportRepository
import ru.podhod.app.core.importing.TemplateImportRepository

class PodhodApplication : Application() {
    lateinit var database: PodhodDatabase
        private set
    lateinit var workouts: WorkoutRepository
        private set
    lateinit var programs: ProgramRepository
        private set
    lateinit var catalogImport: CatalogImportRepository
        private set
    lateinit var templateImport: TemplateImportRepository
        private set
    lateinit var history: HistoryRepository
        private set
    lateinit var settings: PodhodSettingsDataStore
        private set
    lateinit var backupRestore: BackupRestoreCoordinator
        private set
    private val recoveryReady = CompletableDeferred<Unit>()
    internal lateinit var restTimers: RestTimerCoordinator
        private set
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun awaitRecovery() = recoveryReady.await()

    override fun onCreate() {
        super.onCreate()
        database = createPodhodDatabase(this)
        val bootMarker = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
        workouts = WorkoutRepository(database, bootMarker.takeIf { it >= 0 }?.toString())
        programs = ProgramRepository(database)
        catalogImport = CatalogImportRepository(database)
        templateImport = TemplateImportRepository(database)
        history = HistoryRepository(database)
        settings = PodhodSettingsDataStore(this)
        backupRestore = BackupRestoreCoordinator(this, database, settings)
        restTimers = RestTimerCoordinator(this, database, workouts, settings)
        appScope.launch {
            try {
                backupRestore.recoverInterruptedRestore()
                programs.ensureStarterPrograms()
                programs.pruneDeletedCatalogLinks()
                workouts.recoverAfterProcessDeath()
                recoveryReady.complete(Unit)
                restTimers.observe()
            }
            catch (failure: Throwable) { recoveryReady.completeExceptionally(failure) }
        }
    }

    fun refreshRestAlarm() {
        appScope.launch {
            try {
                awaitRecovery()
                restTimers.refresh(force = !RestTimerService.isRunning)
            } catch (failure: Exception) {
                Log.w("RestAlarm", "Could not refresh rest alarm", failure)
            }
        }
    }
}

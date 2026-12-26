package filehub.android.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import filehub.android.FileHubApplication
import filehub.android.R
import filehub.android.data.api.FileHubApi
import filehub.android.data.api.FileHubApiException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow

class FolderSyncRepository(
    private val context: Context,
    private val dao: FolderSyncDao,
    runDao: SyncRunDao,
    logDao: SyncLogDao,
    private val targetGuard: SyncTargetGuard,
) {
    val runs = SyncRunStore(runDao)
    val logs = SyncLogStore(logDao)

    fun tasksFlow(profileId: String): Flow<List<FolderSyncConfigEntity>> =
        dao.tasksFlow(profileId)

    fun taskFlow(taskId: String): Flow<FolderSyncConfigEntity?> = dao.taskFlow(taskId)

    suspend fun task(taskId: String): FolderSyncConfigEntity? = dao.task(taskId)

    suspend fun tasks(profileId: String): List<FolderSyncConfigEntity> = dao.tasks(profileId)

    suspend fun allTasks(): List<FolderSyncConfigEntity> = dao.allTasks()

    suspend fun save(
        config: FolderSyncConfigEntity,
        allowOverlap: Boolean = false,
    ) {
        if (config.id.isBlank()) error("folder sync task id missing")
        val named = config.copy(
            name = config.name.trim()
                .ifBlank { config.localName.trim() }
                .ifBlank { config.remotePath.trim('/') }
                .ifBlank { "Folder sync" },
        )
        if (named.enabled && !allowOverlap &&
            targetGuard.folderConflicts(
                profileId = named.profileId,
                taskId = named.id,
                rootId = named.rootId,
                remotePath = named.remotePath,
                localAccess = named.localAccess,
                localTreeUri = named.localTreeUri,
            )
        ) {
            throw SyncTargetOverlapException()
        }
        val previous = dao.task(named.id)
        val targetChanged = previous != null && (
            previous.profileId != named.profileId ||
                previous.rootId != named.rootId ||
                previous.remotePath.trim('/') != named.remotePath.trim('/') ||
                previous.localTreeUri != named.localTreeUri ||
                LocalFolderAccess.normalize(previous.localAccess) !=
                LocalFolderAccess.normalize(named.localAccess) ||
                previous.mode != named.mode
            )
        if (targetChanged) {
            FolderSyncScheduler.cancelAll(context, named.id)
            runs.current(named.profileId, SyncRunKind.FOLDER, named.id)?.let { run ->
                if (run.syncPhase.isActive) {
                    runs.finish(run, SyncPhase.CANCELLED, SyncCancelReason.TARGET_CHANGED)
                }
            }
            // The three-way baseline belongs to the old target; keeping it would
            // misreport every file as changed on the next run.
            dao.clearEntries(named.id)
        }
        val merged = named.copy(
            createdAt = previous?.createdAt?.takeIf { it > 0 }
                ?: named.createdAt.takeIf { it > 0 }
                ?: (System.currentTimeMillis() / 1000),
            lastRunAt = previous?.lastRunAt,
            lastResult = previous?.lastResult,
            lastError = previous?.lastError,
            pendingCount = previous?.pendingCount ?: 0,
            lastFullScanAt = if (targetChanged) {
                0
            } else {
                previous?.lastFullScanAt ?: named.lastFullScanAt
            },
        )
        dao.saveTask(merged)
        if (merged.enabled) {
            FolderSyncScheduler.schedulePeriodic(context, merged)
        } else {
            FolderSyncScheduler.cancelPeriodic(context, merged.id)
        }
    }

    suspend fun updateTask(config: FolderSyncConfigEntity) = dao.saveTask(config)

    suspend fun reconcileSchedules() {
        val staleTasks = runs.legacyIncompleteFolderTaskIds()
        runs.clearLegacyIncompleteFolderRuns()
        staleTasks.forEach { dao.clearOutcome(it) }
        val all = dao.allTasks()
        all.map { it.profileId }.distinct().forEach { profileId ->
            FolderSyncScheduler.cancelLegacy(context, profileId)
        }
        all.forEach { config ->
            if (config.enabled) {
                FolderSyncScheduler.ensurePeriodic(context, config)
            } else {
                FolderSyncScheduler.cancelPeriodic(context, config.id)
            }
        }
    }

    suspend fun reconcileSchedule(taskId: String) {
        val config = dao.task(taskId) ?: return
        if (config.enabled) {
            FolderSyncScheduler.ensurePeriodic(context, config)
        } else {
            FolderSyncScheduler.cancelPeriodic(context, taskId)
        }
    }

    suspend fun updateLastFullScan(taskId: String, lastFullScanAt: Long) =
        dao.updateLastFullScan(taskId, lastFullScanAt)

    suspend fun updateOutcome(
        taskId: String,
        lastRunAt: Long?,
        lastResult: String?,
        lastError: String?,
    ) {
        dao.updateOutcome(taskId, lastRunAt, lastResult, lastError, dao.pendingCount(taskId))
    }

    suspend fun setEnabledColumn(taskId: String, enabled: Boolean) =
        dao.setEnabled(taskId, enabled)

    suspend fun requestStop(taskId: String, cancel: Boolean) {
        val config = dao.task(taskId) ?: return
        val waitingBatch = runs.current(config.profileId, SyncRunKind.FOLDER, taskId)
            ?.takeIf { it.syncPhase == SyncPhase.CONTINUING }
        runs.requestStop(
            profileId = config.profileId,
            kind = SyncRunKind.FOLDER,
            stop = !cancel,
            cancel = cancel,
            taskId = taskId,
        )
        FolderSyncScheduler.cancelAll(context, taskId)
        if (waitingBatch != null) {
            val phase = if (cancel) SyncPhase.CANCELLED else SyncPhase.STOPPED
            val reason = if (cancel) SyncCancelReason.USER_CANCEL else SyncCancelReason.USER_STOP
            runs.finish(waitingBatch, phase, reason = reason)
            logs.log(
                config.profileId,
                SyncRunKind.FOLDER,
                context.getString(
                    if (cancel) R.string.sync_log_cancelled else R.string.sync_log_stopped,
                    SyncText.cancelReason(context, reason),
                ),
                SyncLogStore.LEVEL_WARN,
                taskId = taskId,
            )
            FolderSyncNotifications.cancel(context, taskId)
            FolderSyncNotifications.finished(
                context,
                SyncNotificationState(
                    phase = phase,
                    total = waitingBatch.total,
                    processed = waitingBatch.processed,
                    failed = waitingBatch.failed,
                    conflicts = waitingBatch.conflicts,
                    bytesTotal = waitingBatch.bytesTotal,
                    bytesDone = waitingBatch.bytesDone,
                    serverName = config.serverName,
                    taskName = config.name.ifBlank {
                        config.localName.ifBlank { config.rootAlias }
                    },
                    summary = context.getString(
                        if (cancel) R.string.sync_phase_cancelled else R.string.sync_phase_stopped,
                    ),
                ),
                config.profileId,
                taskId,
            )
        }
    }

    suspend fun setEnabled(taskId: String, enabled: Boolean) {
        val current = dao.task(taskId) ?: return
        save(current.copy(enabled = enabled))
        if (!enabled) {
            FolderSyncScheduler.cancelAll(context, taskId)
            runs.current(current.profileId, SyncRunKind.FOLDER, taskId)?.let { run ->
                if (run.syncPhase.isActive) {
                    runs.finish(run, SyncPhase.CANCELLED, SyncCancelReason.CONFIG_CHANGED)
                }
            }
        }
    }

    suspend fun syncNow(taskId: String, fullScan: Boolean = false) {
        val config = dao.task(taskId) ?: return
        if (!config.enabled) return
        FolderSyncScheduler.enqueueNow(context, config, fullScan)
    }

    suspend fun catchUp(taskId: String) {
        val config = dao.task(taskId) ?: return
        if (config.enabled) FolderSyncScheduler.enqueueCatchUp(context, config)
    }

    suspend fun disableAndCancel(profileId: String) {
        tasks(profileId).forEach { current ->
            if (current.enabled) save(current.copy(enabled = false))
            FolderSyncScheduler.cancelAll(context, current.id)
            runs.current(profileId, SyncRunKind.FOLDER, current.id)?.let { run ->
                if (run.syncPhase.isActive) {
                    runs.finish(run, SyncPhase.CANCELLED, SyncCancelReason.LOGOUT)
                }
            }
        }
        FolderSyncScheduler.cancelLegacy(context, profileId)
    }

    suspend fun cancel(profileId: String) {
        tasks(profileId).forEach { task ->
            FolderSyncScheduler.cancelAll(context, task.id)
        }
        FolderSyncScheduler.cancelLegacy(context, profileId)
    }

    suspend fun deleteTask(taskId: String): Boolean {
        val task = dao.task(taskId) ?: return false
        FolderSyncScheduler.cancelAll(context, taskId)
        runs.current(task.profileId, SyncRunKind.FOLDER, taskId)?.let { run ->
            if (run.syncPhase.isActive) {
                runs.finish(run, SyncPhase.CANCELLED, SyncCancelReason.CONFIG_CHANGED)
            }
        }
        FolderSyncNotifications.cancel(context, taskId)
        logs.clearTask(taskId)
        runs.clearTask(taskId)
        dao.clearEntries(taskId)
        dao.deleteTask(taskId)
        return true
    }

    suspend fun entries(taskId: String): List<FolderSyncEntryEntity> = dao.entries(taskId)

    suspend fun entry(taskId: String, relativePath: String): FolderSyncEntryEntity? =
        dao.entry(taskId, relativePath)

    suspend fun saveEntry(entry: FolderSyncEntryEntity) = dao.saveEntry(entry)

    suspend fun saveHash(
        taskId: String,
        relativePath: String,
        sha256: String,
        size: Long,
        mtime: Long,
        hashVersion: Int = PHOTO_HASH_VERSION,
    ) = dao.updateHash(taskId, relativePath, sha256, size, mtime, hashVersion)

    suspend fun updateEntry(
        taskId: String,
        relativePath: String,
        localUri: String,
        localSize: Long,
        localMtime: Long,
        remotePath: String,
        remoteSize: Long,
        remoteMtime: Long,
        baseLocalSize: Long,
        baseLocalMtime: Long,
        baseRemoteSize: Long,
        baseRemoteMtime: Long,
        hasBase: Boolean,
        status: String,
        uploadId: String?,
        bytesDone: Long,
        error: String?,
        conflict: String?,
    ) {
        dao.updateEntry(
            taskId = taskId,
            relativePath = relativePath,
            localUri = localUri,
            localSize = localSize,
            localMtime = localMtime,
            remotePath = remotePath,
            remoteSize = remoteSize,
            remoteMtime = remoteMtime,
            baseLocalSize = baseLocalSize,
            baseLocalMtime = baseLocalMtime,
            baseRemoteSize = baseRemoteSize,
            baseRemoteMtime = baseRemoteMtime,
            hasBase = hasBase,
            status = status,
            uploadId = uploadId,
            bytesDone = bytesDone,
            error = error,
            conflict = conflict,
            updatedAt = System.currentTimeMillis() / 1000,
        )
    }

    suspend fun deleteEntry(taskId: String, relativePath: String) =
        dao.deleteEntry(taskId, relativePath)

    suspend fun pendingCount(taskId: String): Int = dao.pendingCount(taskId)

    suspend fun conflictCount(taskId: String): Int = dao.conflictCount(taskId)

    /**
     * Resolves one conflict by keeping one side. The other side is deleted, the
     * baseline entry is dropped, and the next sync re-uploads or re-downloads the
     * kept version. Nothing is deleted if the delete call fails.
     */
    suspend fun resolveConflict(
        taskId: String,
        entry: FolderSyncEntryEntity,
        keepLocal: Boolean,
    ): Result<Unit> = runCatching {
        val config = dao.task(taskId) ?: error("folder sync task is not configured")
        if (keepLocal) {
            val (profile, token) = (context as FileHubApplication).container
                .profileAndToken(config.profileId)
                ?: error(context.getString(R.string.error_unauthorized))
            val api = FileHubApi(profile.baseUrl, token)
            val full = joinRemote(config.remotePath, entry.relativePath)
            try {
                val preview = api.deletePreview(config.rootId, listOf(full))
                api.deleteConfirm(
                    token = preview.token,
                    confirmCode = if (preview.requiresCode) preview.confirmCode else null,
                )
            } catch (error: FileHubApiException) {
                // The remote copy is already gone, which is what this choice wants.
                if (error.statusCode != 404) throw error
            }
        } else if (entry.localUri.isNotBlank()) {
            if (!LocalFolderFs.deleteUri(context, entry.localUri)) {
                error(context.getString(R.string.folder_sync_conflict_delete_failed))
            }
        }
        dao.deleteEntry(taskId, entry.relativePath)
    }

    private fun joinRemote(base: String, path: String): String {
        val a = base.trim('/')
        val b = path.trim('/')
        return when {
            a.isEmpty() -> b
            b.isEmpty() -> a
            else -> "$a/$b"
        }
    }

    suspend fun clearEntries(taskId: String) = dao.clearEntries(taskId)
}

object FolderSyncScheduler {
    private fun periodicName(taskId: String) = "folder-sync-periodic-$taskId"
    private fun nowName(taskId: String) = "folder-sync-now-$taskId"
    private fun catchUpName(taskId: String) = "folder-sync-catchup-$taskId"
    private fun batchName(taskId: String) = "folder-sync-batch-$taskId"
    private fun legacyPeriodicName(profileId: String) = "folder-sync-periodic-$profileId"
    private fun legacyNowName(profileId: String) = "folder-sync-now-$profileId"
    private fun legacyCatchUpName(profileId: String) = "folder-sync-catchup-$profileId"
    private fun legacyBatchName(profileId: String) = "folder-sync-batch-$profileId"

    fun schedulePeriodic(context: Context, config: FolderSyncConfigEntity) {
        val interval = scheduleIntervalMinutes(config.schedule)
        if (interval == null || !config.enabled) {
            cancelPeriodic(context, config.id)
            return
        }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            periodicName(config.id),
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest(context, config, interval),
        )
    }

    /** Startup reconciliation: update an existing schedule or rebuild it if missing. */
    fun ensurePeriodic(context: Context, config: FolderSyncConfigEntity) {
        val interval = scheduleIntervalMinutes(config.schedule)
        if (interval == null || !config.enabled) {
            cancelPeriodic(context, config.id)
            return
        }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            periodicName(config.id),
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest(context, config, interval),
        )
    }

    private fun periodicRequest(
        context: Context,
        config: FolderSyncConfigEntity,
        intervalMinutes: Long,
    ) = PeriodicWorkRequestBuilder<FolderSyncWorker>(
        intervalMinutes,
        TimeUnit.MINUTES,
    )
        .setConstraints(constraints(config))
        .setInputData(
            workDataOf(
                "taskId" to config.id,
                "profileId" to config.profileId,
                "trigger" to "periodic",
            ),
        )
        .build()

    fun periodicWorkName(taskId: String): String = periodicName(taskId)

    fun enqueueNow(
        context: Context,
        config: FolderSyncConfigEntity,
        fullScan: Boolean = false,
    ) {
        // A manual start supersedes any batch continuation waiting in the queue.
        WorkManager.getInstance(context).cancelUniqueWork(batchName(config.id))
        val request = OneTimeWorkRequestBuilder<FolderSyncWorker>()
            .setConstraints(constraints(config))
            .setInputData(
                workDataOf(
                    "taskId" to config.id,
                    "profileId" to config.profileId,
                    "trigger" to if (fullScan) "manual-full" else "manual",
                    "fullScan" to fullScan,
                ),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            nowName(config.id),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun enqueueCatchUp(context: Context, config: FolderSyncConfigEntity) {
        val request = OneTimeWorkRequestBuilder<FolderSyncWorker>()
            .setConstraints(constraints(config))
            .setInputData(
                workDataOf(
                    "taskId" to config.id,
                    "profileId" to config.profileId,
                    "trigger" to "catchup",
                ),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            catchUpName(config.id),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /** Continues a run that stopped at the 100-file/5-minute checkpoint. */
    fun enqueueBatchContinuation(
        context: Context,
        config: FolderSyncConfigEntity,
        runId: String,
        cursor: String,
    ) {
        if (!config.enabled) return
        val request = OneTimeWorkRequestBuilder<FolderSyncWorker>()
            .setConstraints(constraints(config))
            .setInputData(
                workDataOf(
                    "taskId" to config.id,
                    "profileId" to config.profileId,
                    "trigger" to "batch",
                    "runId" to runId,
                    "cursor" to cursor,
                ),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            batchName(config.id),
            // The current batch is still RUNNING when it schedules its successor;
            // APPEND_OR_REPLACE chains the next batch after it instead of dropping it.
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }

    fun cancelPeriodic(context: Context, taskId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(periodicName(taskId))
    }

    fun cancelAll(context: Context, taskId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(periodicName(taskId))
        WorkManager.getInstance(context).cancelUniqueWork(nowName(taskId))
        WorkManager.getInstance(context).cancelUniqueWork(catchUpName(taskId))
        WorkManager.getInstance(context).cancelUniqueWork(batchName(taskId))
    }

    /** Cancels the pre-multi-task work names keyed by profile id. */
    fun cancelLegacy(context: Context, profileId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(legacyPeriodicName(profileId))
        WorkManager.getInstance(context).cancelUniqueWork(legacyNowName(profileId))
        WorkManager.getInstance(context).cancelUniqueWork(legacyCatchUpName(profileId))
        WorkManager.getInstance(context).cancelUniqueWork(legacyBatchName(profileId))
    }

    private fun constraints(config: FolderSyncConfigEntity): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(if (config.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(config.chargingOnly)
            .build()
}

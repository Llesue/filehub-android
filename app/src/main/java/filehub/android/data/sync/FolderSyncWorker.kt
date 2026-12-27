package filehub.android.data.sync

import filehub.android.R
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import filehub.android.FileHubApplication
import filehub.android.data.api.FileHubApi
import filehub.android.data.api.FileHubApiException
import filehub.android.data.toUserMessage
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

class FolderSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private fun inputTaskId(): String =
        inputData.getString("taskId")?.takeIf { it.isNotBlank() }
            ?: inputData.getString("profileId")?.takeIf { it.isNotBlank() }
                ?.let(::legacyFolderTaskId)
                .orEmpty()

    private fun taskLabel(config: FolderSyncConfigEntity): String =
        config.name.ifBlank { config.localName.ifBlank { config.rootAlias } }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val taskId = inputTaskId()
        val config = (applicationContext as FileHubApplication)
            .container.folderSyncRepository.task(taskId)
        val profileId = config?.profileId.orEmpty()
        return FolderSyncNotifications.foregroundInfo(
            applicationContext,
            SyncNotificationState(
                phase = SyncPhase.PREPARING,
                serverName = config?.serverName.orEmpty(),
                taskName = config?.let(::taskLabel).orEmpty(),
                modeLabel = config?.let { modeLabel(it) },
            ),
            profileId,
            taskId,
        )
    }

    override suspend fun doWork(): Result {
        val taskId = inputTaskId()
        if (taskId.isBlank()) return Result.success()
        val trigger = inputData.getString("trigger") ?: "periodic"
        val forceFullScan = inputData.getBoolean("fullScan", false)
        val repo = (applicationContext as FileHubApplication).container.folderSyncRepository
        val initialConfig = repo.task(taskId) ?: return Result.success()
        val profileId = initialConfig.profileId

        val own = SyncLocks.folder(taskId)
        if (trigger == "batch") {
            // A continuation must not be dropped if another worker for the same task
            // is finishing; wait for it and then verify the run id.
            return try {
                own.withLock {
                    runWithSharedLock(
                        taskId,
                        trigger,
                        forceFullScan,
                        repo,
                        profileId,
                        initialConfig,
                    )
                }
            } catch (error: CancellationException) {
                withContext(NonCancellable) { finalizeCancelled(taskId) }
                throw error
            }
        }
        if (!own.tryLock()) return Result.success()
        return try {
            runWithSharedLock(
                taskId,
                trigger,
                forceFullScan,
                repo,
                profileId,
                initialConfig,
            )
        } catch (error: CancellationException) {
            withContext(NonCancellable) { finalizeCancelled(taskId) }
            throw error
        } finally {
            own.unlock()
        }
    }

    private suspend fun runWithSharedLock(
        taskId: String,
        trigger: String,
        forceFullScan: Boolean,
        repo: FolderSyncRepository,
        profileId: String,
        initialConfig: FolderSyncConfigEntity,
    ): Result {
        val shared = SyncLocks.shared(profileId)
        if (shared.isLocked && trigger != "batch") {
            val queued = repo.runs.begin(
                profileId,
                SyncRunKind.FOLDER,
                trigger,
                phase = SyncPhase.QUEUED,
                taskId = taskId,
            )
            repo.runs.progress(queued, blockReason = SyncBlockReason.ANOTHER_RUN)
            FolderSyncNotifications.update(
                applicationContext,
                SyncNotificationState(
                    phase = SyncPhase.QUEUED,
                    serverName = initialConfig.serverName,
                    taskName = taskLabel(initialConfig),
                    modeLabel = modeLabel(initialConfig),
                    blockReason = SyncBlockReason.ANOTHER_RUN,
                ),
                profileId,
                taskId,
            )
        }
        return shared.withLock { runSync(taskId, trigger, forceFullScan) }
    }

    private suspend fun runSync(
        taskId: String,
        trigger: String,
        forceFullScan: Boolean,
    ): Result {
        val app = applicationContext as FileHubApplication
        val repo = app.container.folderSyncRepository
        val config = repo.task(taskId) ?: return Result.success()
        val profileId = config.profileId
        val continuationRunId = if (trigger == "batch") {
            inputData.getString("runId")?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        if (trigger == "batch" && continuationRunId == null) return Result.success()
        if (!config.enabled) {
            repo.runs.current(profileId, SyncRunKind.FOLDER, taskId)?.let { run ->
                if (run.syncPhase.isActive) {
                    repo.runs.finish(run, SyncPhase.CANCELLED, SyncCancelReason.CONFIG_CHANGED)
                }
            }
            FolderSyncNotifications.cancel(applicationContext, taskId)
            return Result.success()
        }

        val continuationRun = if (continuationRunId != null) {
            val current = repo.runs.current(profileId, SyncRunKind.FOLDER, taskId)
            if (current == null || current.runId != continuationRunId) return Result.success()
            if (current.stopRequested || current.cancelRequested ||
                current.syncPhase == SyncPhase.STOPPING ||
                current.syncPhase == SyncPhase.CANCELLING
            ) {
                val cancel = current.cancelRequested ||
                    current.syncPhase == SyncPhase.CANCELLING
                return finishInterrupted(
                    repo,
                    current,
                    config,
                    if (cancel) SyncPhase.CANCELLED else SyncPhase.STOPPED,
                    if (cancel) SyncCancelReason.USER_CANCEL else SyncCancelReason.USER_STOP,
                    current.succeeded,
                    current.failed,
                    current.conflicts,
                    current.created,
                    current.updated,
                    current.deleted,
                    current.bytesDone,
                    uploaded = current.uploaded,
                    downloaded = current.downloaded,
                    skippedFiles = current.skipped,
                )
            }
            if (current.syncPhase != SyncPhase.CONTINUING) return Result.success()
            current
        } else {
            null
        }
        val continuation = continuationRun != null
        val cursor = if (continuation) inputData.getString("cursor").orEmpty() else ""
        val run = continuationRun ?: repo.runs.begin(
            profileId,
            SyncRunKind.FOLDER,
            trigger,
            taskId = taskId,
        )
        if (!continuation) {
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(
                    R.string.sync_log_started,
                    SyncText.trigger(applicationContext, trigger),
                    "${config.rootAlias}:${config.remotePath}",
                ),
                SyncLogStore.LEVEL_START, taskId = taskId
            )
        } else if (targetChanged(repo, config)) {
            return finishInterrupted(
                repo,
                run,
                config,
                SyncPhase.CANCELLED,
                SyncCancelReason.TARGET_CHANGED,
                run.succeeded,
                run.failed,
                run.conflicts,
                run.created,
                run.updated,
                run.deleted,
                run.bytesDone,
                uploaded = run.uploaded,
                downloaded = run.downloaded,
                skippedFiles = run.skipped,
            )
        }

        if (config.deleteSync && photoTargetOverlaps(profileId, config)) {
            return finishFailed(
                repo,
                run,
                config,
                applicationContext.getString(R.string.sync_block_delete_confirmation),
                SyncBlockReason.DELETE_CONFIRMATION_REQUIRED,
                retry = false,
            )
        }

        if (config.localTreeUri.isBlank()) {
            return finishFailed(
                repo,
                run,
                config,
                applicationContext.getString(R.string.folder_sync_error_no_local),
                SyncBlockReason.NO_LOCAL_FOLDER,
                retry = false,
            )
        }
        if (LocalFolderAccess.normalize(config.localAccess) == LocalFolderAccess.FILE &&
            !LocalFolderAccess.hasFileAccess(applicationContext)
        ) {
            return finishFailed(
                repo,
                run,
                config,
                applicationContext.getString(R.string.folder_sync_error_local_permission),
                SyncBlockReason.LOCAL_PERMISSION,
                retry = false,
            )
        }
        val localFs = runCatching { LocalFolderFs.open(applicationContext, config) }.getOrElse { error ->
            return finishFailed(
                repo,
                run,
                config,
                error.message ?: applicationContext.getString(R.string.folder_sync_error_no_local),
                SyncBlockReason.NO_LOCAL_FOLDER,
                retry = false,
            )
        }

        try {
            setForeground(
                FolderSyncNotifications.foregroundInfo(
                    applicationContext,
                    SyncNotificationState(
                        phase = SyncPhase.PREPARING,
                        serverName = config.serverName,
                        taskName = taskLabel(config),
                        modeLabel = modeLabel(config),
                    ),
                    profileId,
                    taskId,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Checkpointing still works without foreground promotion.
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(R.string.sync_log_foreground_failed),
                SyncLogStore.LEVEL_WARN, taskId = taskId
            )
        }

        val (profile, token) = app.container.profileAndToken(config.profileId)
            ?: return finishFailed(
                repo,
                run,
                config,
                applicationContext.getString(R.string.error_unauthorized),
                SyncBlockReason.AUTH_FAILED,
                retry = false,
                disable = true,
            )
        val baseUrl = app.container.sessionRepository.workingBaseUrl(profile, token)
            ?: return finishFailed(
                repo,
                run,
                config,
                applicationContext.getString(R.string.error_network),
                SyncBlockReason.NETWORK,
            )
        val api = FileHubApi(baseUrl, token)
        val roots = runCatching { api.roots() }
            .getOrElse { error ->
                if (error is FileHubApiException && error.statusCode == 401) {
                    return finishFailed(
                        repo,
                        run,
                        config,
                        applicationContext.getString(R.string.error_unauthorized),
                        SyncBlockReason.AUTH_FAILED,
                        retry = false,
                        disable = true,
                    )
                }
                return finishFailed(
                    repo,
                    run,
                    config,
                    error.toUserMessage(applicationContext),
                    SyncBlockReason.NETWORK,
                )
            }
        val root = roots.firstOrNull { it.id == config.rootId }
            ?: return finishFailed(
                repo,
                run,
                config,
                applicationContext.getString(R.string.sync_root_missing),
                SyncBlockReason.TARGET_MISSING,
                retry = false,
                disable = true,
            )
        if (root.isRemote && root.online == false) {
            return finishFailed(
                repo,
                run,
                config,
                applicationContext.getString(R.string.sync_remote_offline),
                SyncBlockReason.REMOTE_OFFLINE,
            )
        }
        val capabilities = runCatching { api.me().capabilities }.getOrNull()
        val hashSupported = !root.isRemote && capabilities?.hash == true &&
            capabilities.hashAlgo == "sha256"
        val hashBatch = hashSupported && capabilities?.hashBatch == true
        val uploadVerify = hashSupported && capabilities?.hashUploadVerify == true
        val remoteDirs = RemoteDirEnsurer(api, config.rootId)
        try {
            remoteDirs.ensure(config.remotePath)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            return finishFailure(repo, run, config, error)
        }

        val scanStartedAt = now()
        val fullScan = forceFullScan ||
            config.lastFullScanAt == 0L ||
            scanStartedAt - config.lastFullScanAt >= FULL_SCAN_INTERVAL_SECONDS
        repo.runs.progress(run, phase = SyncPhase.SCANNING, direction = "local", clearCurrentItem = true)
        val localResult = coroutineScope {
            val heartbeat = launch {
                while (isActive) {
                    delay(HEARTBEAT_MS)
                    repo.runs.progress(run, phase = SyncPhase.SCANNING)
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    localFs.scan()
                }
            } finally {
                heartbeat.cancel()
            }
        }
        val localScan = localResult.getOrElse { error ->
            return finishFailed(
                repo,
                run,
                config,
                error.toUserMessage(applicationContext),
                SyncBlockReason.NO_LOCAL_FOLDER,
                retry = false,
            )
        }
        if (!localScan.complete) {
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(R.string.sync_log_incomplete_scan, "local"),
                SyncLogStore.LEVEL_WARN, taskId = taskId
            )
        }
        val localFiles = localScan.nodes.filterNot { it.isDir }.associateBy { it.relativePath }
        repo.logs.log(
            profileId,
            SyncRunKind.FOLDER,
            applicationContext.getString(R.string.sync_log_scan_local, localFiles.size), taskId = taskId
        )
        val mediaExtensions = setOf(
            "jpg", "jpeg", "png", "heic", "heif", "webp", "dng",
            "mp4", "mov", "mkv", "3gp", "avi",
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            !MediaStreams.hasLocationPermission(applicationContext) &&
            localFiles.keys.any { it.substringAfterLast('.', "").lowercase() in mediaExtensions }
        ) {
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(R.string.folder_sync_location_log),
                SyncLogStore.LEVEL_WARN, taskId = taskId
            )
        }

        repo.runs.progress(run, phase = SyncPhase.SCANNING, direction = "remote")
        val remoteScan = runCatching { scanRemote(api, config.rootId, config.remotePath) }
            .getOrElse { error ->
                return finishFailed(
                    repo,
                    run,
                    config,
                    error.toUserMessage(applicationContext),
                    SyncBlockReason.NETWORK,
                )
            }
        if (!remoteScan.complete) {
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(R.string.sync_log_incomplete_scan, "remote"),
                SyncLogStore.LEVEL_WARN, taskId = taskId
            )
        }
        val allowDeletes = localScan.complete && remoteScan.complete
        if (fullScan && allowDeletes) {
            repo.updateLastFullScan(taskId, scanStartedAt)
        }
        val remoteFiles = remoteScan.nodes.filterNot { it.value.isDir }.mapValues { it.value }
        val entries = repo.entries(taskId).associateBy { it.relativePath }.toMutableMap()
        val paths = folderSyncCandidatePaths(
            mode = config.mode,
            localPaths = localFiles.keys,
            remotePaths = remoteFiles.keys,
            entryPaths = entries.keys,
        )
        val localHashes = mutableMapOf<String, String>()
        val localVersions = mutableMapOf<String, Int>()
        val verifiedPaths = mutableSetOf<String>()
        val sameContentPaths = if (!hashBatch) {
            emptySet()
        } else {
            coroutineScope {
                val heartbeat = launch {
                    while (isActive) {
                        delay(HEARTBEAT_MS)
                        repo.runs.progress(run, phase = SyncPhase.SCANNING)
                    }
                }
                try {
                    val candidates = paths.filter { path ->
                        val local = localFiles[path]
                        val remote = remoteFiles[path]
                        local != null && remote != null && local.size == remote.size &&
                            (fullScan || local.mtime != remote.mtime)
                    }
                    candidates.forEach { path ->
                        val local = localFiles[path] ?: return@forEach
                        val localVersion = MediaStreams.hashVersion(
                            applicationContext,
                            Uri.parse(local.uri),
                        )
                        localVersions[path] = localVersion
                        val cached = if (fullScan) {
                            null
                        } else {
                            entries[path]
                                ?.takeIf {
                                    it.hashVersion == localVersion &&
                                        it.sha256 != null && it.hashSize == local.size &&
                                        it.hashMtime == local.mtime
                                }
                                ?.sha256
                        }
                        val hash = cached ?: runCatching {
                            SyncHasher.sha256Saf(applicationContext, local.uri)
                        }.getOrNull()
                        if (hash != null) {
                            localHashes[path] = hash
                            if (cached == null) {
                                repo.saveHash(taskId,
                                    path,
                                    hash,
                                    local.size,
                                    local.mtime,
                                    localVersion,
                                )
                            }
                        }
                    }
                    val matched = mutableSetOf<String>()
                    val verified = mutableSetOf<String>()
                    localHashes.keys
                        .filter { remoteFiles[it] != null }
                        .chunked(100)
                        .forEach { chunk ->
                            val results = runCatching {
                                api.hashes(config.rootId, chunk)
                            }.getOrNull() ?: return@forEach
                            results.forEach { result ->
                                val localHash = localHashes[result.path]
                                if (result.status == "ready" && result.sha256 != null) {
                                    verified += result.path
                                    if (localHash == result.sha256) matched += result.path
                                }
                            }
                        }
                    verifiedPaths += verified
                    matched
                } finally {
                    heartbeat.cancel()
                }
            }
        }
        if (sameContentPaths.isNotEmpty()) {
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(
                    R.string.sync_log_hash_matched,
                    sameContentPaths.size,
                ), taskId = taskId
            )
        }
        repo.logs.log(
            profileId,
            SyncRunKind.FOLDER,
            applicationContext.getString(R.string.sync_log_scan_remote, remoteFiles.size), taskId = taskId
        )
        if (fullScan) {
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(R.string.folder_sync_full_scan_log), taskId = taskId
            )
        }
        val actions = paths.associateWith { path ->
            decide(
                config,
                localFiles[path],
                remoteFiles[path],
                entries[path],
                contentEqual = path in sameContentPaths,
                contentVerified = path in verifiedPaths,
                verifyContent = fullScan,
                allowDeletes = allowDeletes,
            )
        }
        val plan = folderSyncProgressPlan(
            paths = paths,
            actions = actions,
            localSizes = localFiles.mapValues { it.value.size },
            remoteSizes = remoteFiles.mapValues { it.value.size },
        )
        // A continuation keeps the original run totals so finished batches stay
        // inside the same denominator instead of shrinking the bar.
        val total = if (continuation) run.total else plan.total
        val bytesTotal = if (continuation) run.bytesTotal else plan.bytesTotal

        var plannedNew = 0
        var plannedUpdated = 0
        var plannedDeleted = 0
        var plannedConflicts = 0
        paths.forEach { path ->
            when (actions[path]) {
                FolderAction.UPLOAD, FolderAction.DOWNLOAD ->
                    if (entries[path] == null) plannedNew += 1 else plannedUpdated += 1
                FolderAction.DELETE_REMOTE, FolderAction.DELETE_LOCAL -> plannedDeleted += 1
                FolderAction.CONFLICT -> plannedConflicts += 1
                else -> Unit
            }
        }
        if (!continuation) {
            repo.logs.log(
                profileId,
                SyncRunKind.FOLDER,
                applicationContext.getString(
                    R.string.sync_log_plan,
                    plannedNew,
                    plannedUpdated,
                    plannedDeleted,
                    plannedConflicts,
                ), taskId = taskId
            )
        }

        repo.runs.progress(
            run,
            phase = SyncPhase.SYNCING,
            total = total,
            bytesTotal = bytesTotal,
            clearCurrentItem = true,
        )

        return executePlannedPaths(
            FolderSyncApply(
                repo = repo,
                api = api,
                config = config,
                run = run,
                localFs = localFs,
                remoteDirs = remoteDirs,
                paths = paths,
                cursor = cursor,
                actions = actions,
                localFiles = localFiles,
                remoteFiles = remoteFiles,
                entries = entries,
                localHashes = localHashes,
                localVersions = localVersions,
                sameContentPaths = sameContentPaths,
                verifiedPaths = verifiedPaths,
                fullScan = fullScan,
                allowDeletes = allowDeletes,
                hashSupported = hashSupported,
                uploadVerify = uploadVerify,
                total = total,
                bytesTotal = bytesTotal,
                actionBytes = plan.bytesByPath,
            ),
        )
    }

    private data class FolderSyncApply(
        val repo: FolderSyncRepository,
        val api: FileHubApi,
        val config: FolderSyncConfigEntity,
        val run: SyncRunEntity,
        val localFs: LocalFolderFs,
        val remoteDirs: RemoteDirEnsurer,
        val paths: List<String>,
        val cursor: String,
        val actions: Map<String, FolderAction>,
        val localFiles: Map<String, LocalNode>,
        val remoteFiles: Map<String, RemoteNode>,
        val entries: MutableMap<String, FolderSyncEntryEntity>,
        val localHashes: MutableMap<String, String>,
        val localVersions: MutableMap<String, Int>,
        val sameContentPaths: Set<String>,
        val verifiedPaths: Set<String>,
        val fullScan: Boolean,
        val allowDeletes: Boolean,
        val hashSupported: Boolean,
        val uploadVerify: Boolean,
        val total: Int,
        val bytesTotal: Long,
        val actionBytes: Map<String, Long>,
    )

    private suspend fun executePlannedPaths(spec: FolderSyncApply): Result {
        val repo = spec.repo
        val api = spec.api
        val config = spec.config
        val run = spec.run
        val profileId = config.profileId
        val taskId = config.id
        val localFs = spec.localFs
        val remoteDirs = spec.remoteDirs
        val paths = spec.paths
        val cursor = spec.cursor
        val actions = spec.actions
        val localFiles = spec.localFiles
        val remoteFiles = spec.remoteFiles
        val entries = spec.entries
        val localHashes = spec.localHashes
        val localVersions = spec.localVersions
        val sameContentPaths = spec.sameContentPaths
        val verifiedPaths = spec.verifiedPaths
        val fullScan = spec.fullScan
        val allowDeletes = spec.allowDeletes
        val hashSupported = spec.hashSupported
        val uploadVerify = spec.uploadVerify
        val total = spec.total
        val bytesTotal = spec.bytesTotal
        val actionBytesMap = spec.actionBytes

        var done = run.succeeded
        var conflicts = run.conflicts
        var failed = run.failed
        var created = run.created
        var updated = run.updated
        var deleted = run.deleted
        var uploaded = run.uploaded
        var downloaded = run.downloaded
        var skippedFiles = run.skipped
        var bytesDone = run.bytesDone
        var lastNotifyAt = 0L
        var lastNotifyBytes = bytesDone
        var lastTickAt = System.currentTimeMillis()
        var speed = 0L

        suspend fun publish(
            path: String,
            direction: String?,
            bytes: Long,
            force: Boolean,
            action: String? = direction,
        ) {
            val current = System.currentTimeMillis()
            if (!force && current - lastNotifyAt < NOTIFY_INTERVAL_MS) return
            val elapsed = current - lastTickAt
            if (elapsed > 0 && bytes >= lastNotifyBytes) {
                val instant = (bytes - lastNotifyBytes) * 1000 / elapsed
                speed = if (speed == 0L) instant else (speed * 3 + instant) / 4
            }
            lastTickAt = current
            lastNotifyBytes = bytes
            lastNotifyAt = current
            repo.runs.progress(
                run,
                processed = done + failed + conflicts,
                succeeded = done,
                uploaded = uploaded,
                downloaded = downloaded,
                skipped = skippedFiles,
                failed = failed,
                conflicts = conflicts,
                created = created,
                updated = updated,
                deleted = deleted,
                bytesDone = bytes,
                currentItem = path,
                currentAction = action,
                direction = direction,
            )
            val arrow = when (direction) {
                "upload" -> "↑ "
                "download" -> "↓ "
                "delete" -> "× "
                else -> ""
            }
            FolderSyncNotifications.update(
                applicationContext,
                SyncNotificationState(
                    phase = SyncPhase.SYNCING,
                    total = total,
                    processed = done + failed + conflicts,
                    failed = failed,
                    conflicts = conflicts,
                    bytesTotal = bytesTotal,
                    bytesDone = bytes,
                    currentItem = arrow + path,
                    speedBytesPerSecond = speed,
                    serverName = config.serverName,
                    taskName = taskLabel(config),
                    modeLabel = modeLabel(config),
                ),
                profileId,
                taskId,
            )
        }

        val remainingPaths = folderSyncRemainingPaths(paths, cursor)
        var lastProcessedPath: String? = null
        var batchWorkCount = 0
        val batchStartedAt = System.currentTimeMillis()
        for ((index, path) in remainingPaths.withIndex()) {
            val state = repo.runs.current(profileId, SyncRunKind.FOLDER, taskId)
            if (state == null || state.runId != run.runId || !state.syncPhase.isActive) {
                return Result.success()
            }
            if (state.cancelRequested || state.stopRequested) {
                val stop = state.stopRequested && !state.cancelRequested
                return finishInterrupted(
                    repo,
                    run,
                    config,
                    if (stop) SyncPhase.STOPPED else SyncPhase.CANCELLED,
                    if (stop) SyncCancelReason.USER_STOP else SyncCancelReason.USER_CANCEL,
                    done,
                    failed,
                    conflicts,
                    created,
                    updated,
                    deleted,
                    bytesDone,
                    uploaded = uploaded,
                    downloaded = downloaded,
                    skippedFiles = skippedFiles,
                )
            }
            if (targetChanged(repo, config)) {
                return finishInterrupted(
                    repo,
                    run,
                    config,
                    SyncPhase.CANCELLED,
                    SyncCancelReason.TARGET_CHANGED,
                    done,
                    failed,
                    conflicts,
                    created,
                    updated,
                    deleted,
                    bytesDone,
                    uploaded = uploaded,
                    downloaded = downloaded,
                    skippedFiles = skippedFiles,
                )
            }

            val local = localFiles[path]
            val remote = remoteFiles[path]
            val entry = entries[path]
            val action = actions[path] ?: decide(
                config,
                local,
                remote,
                entry,
                contentEqual = path in sameContentPaths,
                contentVerified = path in verifiedPaths,
                verifyContent = fullScan,
                allowDeletes = allowDeletes,
            )
            if (!action.countsAsWork()) {
                when (action) {
                    FolderAction.REMOVE -> {
                        repo.logs.log(
                            profileId,
                            SyncRunKind.FOLDER,
                            applicationContext.getString(R.string.sync_log_skipped, path), taskId = taskId
                        )
                        skippedFiles += 1
                        repo.deleteEntry(taskId, path)
                        entries.remove(path)
                    }
                    else -> {
                        if (local != null && remote != null) {
                            repo.saveEntry(
                                syncedEntry(
                                    taskId, profileId, path, local, remote, entry,
                                    sha256 = localHashes[path],
                                    hashVersion = localVersions[path] ?: 0,
                                ),
                            )
                        } else if (entry != null) {
                            repo.updateEntry(taskId = taskId,
                                relativePath = path,
                                localUri = entry.localUri,
                                localSize = entry.localSize,
                                localMtime = entry.localMtime,
                                remotePath = entry.remotePath,
                                remoteSize = entry.remoteSize,
                                remoteMtime = entry.remoteMtime,
                                baseLocalSize = entry.baseLocalSize,
                                baseLocalMtime = entry.baseLocalMtime,
                                baseRemoteSize = entry.baseRemoteSize,
                                baseRemoteMtime = entry.baseRemoteMtime,
                                hasBase = entry.hasBase,
                                status = "ignored",
                                uploadId = entry.uploadId,
                                bytesDone = entry.bytesDone,
                                error = null,
                                conflict = entry.conflict,
                            )
                        }
                        repo.logs.log(
                            profileId,
                            SyncRunKind.FOLDER,
                            applicationContext.getString(R.string.sync_log_skipped, path), taskId = taskId
                        )
                        skippedFiles += 1
                        publish(path, null, bytesDone, false, action = "skip")
                    }
                }
                lastProcessedPath = path
                continue
            }

            if (batchWorkCount > 0 && (
                    batchWorkCount >= BATCH_MAX_FILES ||
                        System.currentTimeMillis() - batchStartedAt >= BATCH_WINDOW_MS
                    )
            ) {
                return checkpointBatch(
                    repo = repo,
                    run = run,
                    config = config,
                    done = done,
                    failed = failed,
                    conflicts = conflicts,
                    created = created,
                    updated = updated,
                    deleted = deleted,
                    uploaded = uploaded,
                    downloaded = downloaded,
                    skippedFiles = skippedFiles,
                    bytesDone = bytesDone,
                    total = total,
                    bytesTotal = bytesTotal,
                    cursor = lastProcessedPath ?: cursor,
                )
            }

            val baseBytes = bytesDone
            val actionBytes = actionBytesMap[path]
                ?: action.progressBytes(local?.size, remote?.size)
            try {
                when (action) {
                    FolderAction.CONFLICT -> {
                        conflicts += 1
                        repo.logs.log(
                            profileId,
                            SyncRunKind.FOLDER,
                            applicationContext.getString(R.string.sync_log_conflict, path),
                            SyncLogStore.LEVEL_WARN, taskId = taskId
                        )
                        repo.saveEntry(
                            conflictEntry(
                                taskId, profileId, path, local, remote, entry,
                                sha256 = localHashes[path],
                                hashSize = local?.size ?: 0,
                                hashMtime = local?.mtime ?: 0,
                                hashVersion = localVersions[path] ?: 0,
                            ),
                        )
                    }
                    FolderAction.UPLOAD -> {
                        val uploadLocal = local ?: error("local file missing for upload: $path")
                        val localVersion = localVersions[path] ?: MediaStreams.hashVersion(
                            applicationContext,
                            Uri.parse(uploadLocal.uri),
                        )
                        localVersions[path] = localVersion
                        val localHash = if (hashSupported) {
                            localHashes[path] ?: runCatching {
                                SyncHasher.sha256Saf(applicationContext, uploadLocal.uri)
                            }.getOrNull()?.also { hash ->
                                localHashes[path] = hash
                                repo.saveHash(taskId,
                                    path,
                                    hash,
                                    uploadLocal.size,
                                    uploadLocal.mtime,
                                    localVersion,
                                )
                            }
                        } else {
                            null
                        }
                        uploadFile(
                            api = api,
                            profileId = profileId,
                            config = config,
                            local = uploadLocal,
                            existing = entry,
                            repo = repo,
                            remoteDirs = remoteDirs,
                            sha256 = localHash,
                            verifyUpload = uploadVerify,
                            hashVersion = localVersion,
                            onBytes = { bytes -> publish(path, "upload", baseBytes + bytes, false) },
                        )
                        repo.logs.log(
                            profileId,
                            SyncRunKind.FOLDER,
                            applicationContext.getString(R.string.sync_log_uploaded, path),
                            SyncLogStore.LEVEL_SUCCESS, taskId = taskId
                        )
                        uploaded += 1
                        entries[path] = uploadLocal.toEntry(
                            profileId, config, remote,
                            sha256 = localHash, hashSize = uploadLocal.size,
                            hashMtime = uploadLocal.mtime,
                            hashVersion = localVersion,
                        )
                        done += 1
                        if (entry == null) created += 1 else updated += 1
                    }
                    FolderAction.DOWNLOAD -> {
                        val downloadRemote = remote ?: error("remote file missing for download: $path")
                        downloadFile(
                            api = api,
                            config = config,
                            profileId = profileId,
                            path = path,
                            remote = downloadRemote,
                            repo = repo,
                            localFs = localFs,
                            onBytes = { bytes -> publish(path, "download", baseBytes + bytes, false) },
                        )
                        repo.logs.log(
                            profileId,
                            SyncRunKind.FOLDER,
                            applicationContext.getString(R.string.sync_log_downloaded, path),
                            SyncLogStore.LEVEL_SUCCESS, taskId = taskId
                        )
                        downloaded += 1
                        done += 1
                        if (entry == null) created += 1 else updated += 1
                    }
                    FolderAction.DELETE_REMOTE -> {
                        deleteRemote(api, config.rootId, remoteFull(config, path))
                        repo.deleteEntry(taskId, path)
                        entries.remove(path)
                        done += 1
                        deleted += 1
                        repo.logs.log(
                            profileId,
                            SyncRunKind.FOLDER,
                            applicationContext.getString(R.string.sync_log_deleted, path),
                            SyncLogStore.LEVEL_WARN, taskId = taskId
                        )
                    }
                    FolderAction.DELETE_LOCAL -> {
                        local?.let { localFs.delete(it.uri) }
                        repo.deleteEntry(taskId, path)
                        entries.remove(path)
                        done += 1
                        deleted += 1
                        repo.logs.log(
                            profileId,
                            SyncRunKind.FOLDER,
                            applicationContext.getString(R.string.sync_log_deleted, path),
                            SyncLogStore.LEVEL_WARN, taskId = taskId
                        )
                    }
                    FolderAction.IGNORE, FolderAction.REMOVE -> Unit
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: FileHubApiException) {
                if (error.code == "REMOTE_OFFLINE") {
                    return finishFailed(
                        repo,
                        run,
                        config,
                        applicationContext.getString(R.string.sync_remote_offline),
                        SyncBlockReason.REMOTE_OFFLINE,
                        done = done,
                        failed = failed,
                        conflicts = conflicts,
                        bytesDone = baseBytes,
                        uploaded = uploaded,
                        downloaded = downloaded,
                        skippedFiles = skippedFiles,
                        created = created,
                        updated = updated,
                        deleted = deleted,
                    )
                }
                failed += 1
                val failure = error.toUserMessage(applicationContext)
                repo.logs.log(
                    profileId,
                    SyncRunKind.FOLDER,
                    applicationContext.getString(R.string.sync_log_failed, path, failure),
                    SyncLogStore.LEVEL_ERROR, taskId = taskId
                )
                val current = repo.entry(taskId, path) ?: entry ?: blankEntry(taskId, profileId, path)
                repo.saveEntry(
                    current.copy(
                        status = "error",
                        error = failure,
                        updatedAt = now(),
                    ),
                )
                if (error.statusCode == 401 || error.statusCode == 403 || error.code == "QUOTA_EXCEEDED") {
                    return finishFailed(
                        repo,
                        run,
                        config,
                        error.toUserMessage(applicationContext),
                        if (error.statusCode == 401) {
                            SyncBlockReason.AUTH_FAILED
                        } else {
                            SyncBlockReason.QUOTA_EXCEEDED
                        },
                        retry = false,
                        disable = error.statusCode == 401,
                        done = done,
                        failed = failed,
                        conflicts = conflicts,
                        bytesDone = baseBytes,
                        uploaded = uploaded,
                        downloaded = downloaded,
                        skippedFiles = skippedFiles,
                        created = created,
                        updated = updated,
                        deleted = deleted,
                    )
                }
            } catch (error: Exception) {
                failed += 1
                val failure = error.toUserMessage(applicationContext)
                repo.logs.log(
                    profileId,
                    SyncRunKind.FOLDER,
                    applicationContext.getString(R.string.sync_log_failed, path, failure),
                    SyncLogStore.LEVEL_ERROR, taskId = taskId
                )
                val current = repo.entry(taskId, path) ?: entry ?: blankEntry(taskId, profileId, path)
                repo.saveEntry(
                    current.copy(
                        status = "error",
                        error = failure,
                        updatedAt = now(),
                    ),
                )
            }
            bytesDone = baseBytes + actionBytes
            batchWorkCount += 1
            lastProcessedPath = path
            if ((done + failed + conflicts) % 25 == 0) {
                repo.logs.log(
                    profileId,
                    SyncRunKind.FOLDER,
                    applicationContext.getString(
                        R.string.sync_log_progress,
                        done + failed + conflicts,
                        total,
                        path,
                    ), taskId = taskId
                )
            }
            publish(path, null, bytesDone, force = index == remainingPaths.lastIndex)
        }

        return finishCompleted(
            repo,
            run,
            config,
            done,
            failed,
            conflicts,
            created,
            updated,
            deleted,
            uploaded,
            downloaded,
            skippedFiles,
            bytesDone,
            total,
            bytesTotal,
        )
    }

    private suspend fun uploadFile(
        api: FileHubApi,
        profileId: String,
        config: FolderSyncConfigEntity,
        local: LocalNode,
        existing: FolderSyncEntryEntity?,
        repo: FolderSyncRepository,
        remoteDirs: RemoteDirEnsurer,
        sha256: String?,
        verifyUpload: Boolean,
        hashVersion: Int,
        onBytes: suspend (Long) -> Unit,
    ) {
        val taskId = config.id
        val uploadSha = if (verifyUpload) sha256 else null
        val parent = remoteParent(config, local.relativePath)
        remoteDirs.ensure(parent)
        var uploadId = existing?.uploadId
        var chunkSize = existing?.let { 4L * 1024 * 1024 } ?: UPLOAD_CHUNK
        if (uploadId != null) {
            val status = runCatching { api.uploadStatus(uploadId) }.getOrNull()
            if (status == null) {
                uploadId = null
            } else {
                chunkSize = status.chunkSize.takeIf { it > 0 } ?: chunkSize
                if (uploadSha != null && status.sha256Expected != null &&
                    status.sha256Expected != uploadSha
                ) {
                    uploadId = null
                }
            }
        }
        if (uploadId == null) {
            val created = api.createUpload(
                rootId = config.rootId,
                path = parent,
                filename = local.name,
                totalSize = local.size,
                chunkSize = chunkSize,
                mtime = local.mtime.takeIf { it > 0 },
                sha256 = uploadSha,
                verify = if (uploadSha != null) "auto" else null,
            )
            uploadId = created.uploadId
            chunkSize = created.chunkSize
        }
        val sessionId = uploadId ?: error("upload session missing")
        repo.saveEntry(
            local.toEntry(
                profileId, config, null,
                sha256 = sha256, hashSize = local.size, hashMtime = local.mtime,
                hashVersion = hashVersion,
            ).copy(status = "uploading", uploadId = sessionId),
        )
        val chunks = if (local.size == 0L) 0 else ((local.size + chunkSize - 1) / chunkSize).toInt()
        var received = runCatching { api.uploadStatus(sessionId).receivedChunks }
            .getOrDefault(emptyList())
            .toSet()
        for (index in 0 until chunks) {
            if (isStopped) throw CancellationException("sync stopped")
            if (index in received) continue
            val offset = index * chunkSize
            val length = min(chunkSize, local.size - offset)
            val data = readLocalChunk(local.uri, offset, length)
            api.uploadChunk(sessionId, index, data)
            received = received + index
            repo.updateEntry(taskId = taskId,
                relativePath = local.relativePath,
                localUri = local.uri,
                localSize = local.size,
                localMtime = local.mtime,
                remotePath = local.relativePath,
                remoteSize = local.size,
                remoteMtime = local.mtime,
                baseLocalSize = local.size,
                baseLocalMtime = local.mtime,
                baseRemoteSize = local.size,
                baseRemoteMtime = local.mtime,
                hasBase = true,
                status = "uploading",
                uploadId = sessionId,
                bytesDone = min(local.size, received.size.toLong() * chunkSize),
                error = null,
                conflict = null,
            )
            onBytes(min(local.size, received.size.toLong() * chunkSize))
        }
        val complete = api.completeUpload(sessionId)
        repo.saveEntry(
            local.toEntry(
                profileId, config, null,
                sha256 = sha256, hashSize = local.size, hashMtime = local.mtime,
                hashVersion = hashVersion,
            ).copy(
                remotePath = complete.path,
                remoteSize = local.size,
                remoteMtime = local.mtime,
                baseLocalSize = local.size,
                baseLocalMtime = local.mtime,
                baseRemoteSize = local.size,
                baseRemoteMtime = local.mtime,
                hasBase = true,
                status = "synced",
                uploadId = null,
                bytesDone = local.size,
                error = null,
                conflict = null,
                updatedAt = now(),
            ),
        )
        onBytes(local.size)
    }

    private suspend fun downloadFile(
        api: FileHubApi,
        config: FolderSyncConfigEntity,
        profileId: String,
        path: String,
        remote: RemoteNode,
        repo: FolderSyncRepository,
        localFs: LocalFolderFs,
        onBytes: suspend (Long) -> Unit,
    ) {
        val taskId = config.id
        val tempUri = localFs.createTempFile(path, remote.mimeType).getOrThrow()
        val container = (applicationContext as FileHubApplication).container
        val (profile, token) = container
            .profileAndToken(config.profileId) ?: error(applicationContext.getString(R.string.error_unauthorized))
        val downloadBase = container.sessionRepository.workingBaseUrl(profile, token)
            ?: profile.baseUrl
        val base = downloadBase.toHttpUrlOrNull() ?: error(applicationContext.getString(R.string.error_invalid_url))
        val url = base.newBuilder()
            .addPathSegments("api/v1/download")
            .addQueryParameter("root", config.rootId.toString())
            .addQueryParameter("path", remoteFull(config, path))
            .addQueryParameter("inline", "false")
            .build()
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build(),
                )
            }
            .build()
        try {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                localFs.openOutput(tempUri).use { output ->
                    response.body.byteStream().use { input ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER)
                        var copied = 0L
                        while (true) {
                            if (isStopped) throw CancellationException("sync stopped")
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            onBytes(copied)
                        }
                    }
                }
            }
            val file = localFs.replaceFile(tempUri, path, remote.mtime).getOrThrow()
            repo.saveEntry(
                FolderSyncEntryEntity(
                    taskId = taskId,
                    profileId = profileId,
                    relativePath = path,
                    localUri = file.uri,
                    localSize = remote.size,
                    localMtime = file.mtime,
                    remotePath = remoteFull(config, path),
                    remoteSize = remote.size,
                    remoteMtime = remote.mtime,
                    baseLocalSize = remote.size,
                    baseLocalMtime = file.mtime,
                    baseRemoteSize = remote.size,
                    baseRemoteMtime = remote.mtime,
                    hasBase = true,
                    status = "synced",
                    updatedAt = now(),
                ),
            )
            onBytes(remote.size)
        } catch (error: Exception) {
            // Never remove the previous local version on a failed download.
            localFs.delete(tempUri)
            throw error
        }
    }

    private suspend fun deleteRemote(api: FileHubApi, rootId: Long, path: String) {
        val preview = api.deletePreview(rootId, listOf(path))
        api.deleteConfirm(
            token = preview.token,
            confirmCode = if (preview.requiresCode) preview.confirmCode else null,
        )
    }

    private suspend fun scanRemote(
        api: FileHubApi,
        rootId: Long,
        base: String,
    ): RemoteScan {
        val result = linkedMapOf<String, RemoteNode>()
        suspend fun walk(fullPath: String, prefix: String, depth: Int): Boolean {
            if (depth > MAX_SCAN_DEPTH || result.size >= MAX_SCAN_ENTRIES) return false
            var cursor: String? = null
            var complete = true
            do {
                val listing = api.list(rootId, fullPath, cursor = cursor, limit = 1000)
                for (entry in listing.entries) {
                    if (result.size >= MAX_SCAN_ENTRIES) {
                        complete = false
                        break
                    }
                    if (entry.name.startsWith(".")) continue
                    val relative = if (prefix.isEmpty()) entry.name else "$prefix/${entry.name}"
                    result[relative] = RemoteNode(
                        relativePath = relative,
                        isDir = entry.isDir,
                        size = entry.size,
                        mtime = entry.modified,
                        mimeType = entry.mimeType,
                    )
                    if (entry.isDir && !walk(join(fullPath, entry.name), relative, depth + 1)) {
                        complete = false
                    }
                }
                cursor = listing.nextCursor
            } while (cursor != null && complete)
            return complete
        }
        val complete = walk(base, "", 0)
        return RemoteScan(result, complete)
    }

    private data class RemoteScan(
        val nodes: Map<String, RemoteNode>,
        val complete: Boolean,
    )

    private suspend fun readLocalChunk(uri: String, offset: Long, length: Long): ByteArray =
        withContext(Dispatchers.IO) {
            MediaStreams.open(applicationContext, Uri.parse(uri)).use { input ->
                skipFully(input, offset)
                val buffer = ByteArray(length.toInt())
                var read = 0
                while (read < buffer.size) {
                    val count = input.read(buffer, read, buffer.size - read)
                    if (count <= 0) break
                    read += count
                }
                if (read == buffer.size) buffer else buffer.copyOf(read)
            }
        }

    private fun skipFully(input: InputStream, offset: Long) {
        var remaining = offset
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) remaining -= skipped
            else if (input.read() < 0) break
            else remaining -= 1
        }
    }

    private fun decide(
        config: FolderSyncConfigEntity,
        local: LocalNode?,
        remote: RemoteNode?,
        entry: FolderSyncEntryEntity?,
        contentEqual: Boolean = false,
        contentVerified: Boolean = false,
        verifyContent: Boolean = false,
        allowDeletes: Boolean = false,
    ): FolderAction = decideFolderAction(
        mode = config.mode,
        deleteSync = config.deleteSync,
        allowDeletes = allowDeletes,
        local = local?.let { SyncSide(it.size, it.mtime) },
        remote = remote?.let { SyncSide(it.size, it.mtime) },
        base = entry?.let {
            SyncBase(
                localSize = it.baseLocalSize,
                localMtime = it.baseLocalMtime,
                remoteSize = it.baseRemoteSize,
                remoteMtime = it.baseRemoteMtime,
                hasBase = it.hasBase,
                status = it.status,
            )
        },
        contentEqual = contentEqual,
        contentVerified = contentVerified,
        verifyContent = verifyContent,
    )

    private fun LocalNode.toEntry(
        profileId: String,
        config: FolderSyncConfigEntity,
        remote: RemoteNode?,
        sha256: String? = null,
        hashSize: Long = 0,
        hashMtime: Long = 0,
        hashVersion: Int = 0,
    ): FolderSyncEntryEntity = FolderSyncEntryEntity(
        taskId = config.id,
        profileId = profileId,
        relativePath = relativePath,
        localUri = uri,
        localSize = size,
        localMtime = mtime,
        remotePath = remoteFull(config, relativePath),
        remoteSize = remote?.size ?: size,
        remoteMtime = remote?.mtime ?: mtime,
        baseLocalSize = size,
        baseLocalMtime = mtime,
        baseRemoteSize = remote?.size ?: size,
        baseRemoteMtime = remote?.mtime ?: mtime,
        hasBase = true,
        status = "synced",
        updatedAt = now(),
        sha256 = sha256,
        hashSize = hashSize,
        hashMtime = hashMtime,
        hashVersion = hashVersion,
    )

    private fun syncedEntry(
        taskId: String,
        profileId: String,
        path: String,
        local: LocalNode,
        remote: RemoteNode,
        existing: FolderSyncEntryEntity?,
        sha256: String? = null,
        hashVersion: Int = 0,
    ): FolderSyncEntryEntity = FolderSyncEntryEntity(
        taskId = taskId,
        profileId = profileId,
        relativePath = path,
        localUri = local.uri,
        localSize = local.size,
        localMtime = local.mtime,
        remotePath = remote.relativePath,
        remoteSize = remote.size,
        remoteMtime = remote.mtime,
        baseLocalSize = local.size,
        baseLocalMtime = local.mtime,
        baseRemoteSize = remote.size,
        baseRemoteMtime = remote.mtime,
        hasBase = true,
        status = "synced",
        updatedAt = now(),
        sha256 = sha256,
        hashSize = local.size,
        hashMtime = local.mtime,
        hashVersion = hashVersion,
    )

    private fun conflictEntry(
        taskId: String,
        profileId: String,
        path: String,
        local: LocalNode?,
        remote: RemoteNode?,
        existing: FolderSyncEntryEntity?,
        sha256: String? = null,
        hashSize: Long = 0,
        hashMtime: Long = 0,
        hashVersion: Int = 0,
    ): FolderSyncEntryEntity = FolderSyncEntryEntity(
        taskId = taskId,
        profileId = profileId,
        relativePath = path,
        localUri = local?.uri ?: existing?.localUri.orEmpty(),
        localSize = local?.size ?: existing?.localSize ?: 0,
        localMtime = local?.mtime ?: existing?.localMtime ?: 0,
        remotePath = remote?.relativePath ?: existing?.remotePath.orEmpty(),
        remoteSize = remote?.size ?: existing?.remoteSize ?: 0,
        remoteMtime = remote?.mtime ?: existing?.remoteMtime ?: 0,
        baseLocalSize = existing?.baseLocalSize ?: 0,
        baseLocalMtime = existing?.baseLocalMtime ?: 0,
        baseRemoteSize = existing?.baseRemoteSize ?: 0,
        baseRemoteMtime = existing?.baseRemoteMtime ?: 0,
        hasBase = existing?.hasBase ?: false,
        status = "conflict",
        conflict = "both sides changed",
        updatedAt = now(),
        sha256 = sha256,
        hashSize = hashSize,
        hashMtime = hashMtime,
    )

    private fun blankEntry(taskId: String, profileId: String, path: String): FolderSyncEntryEntity =
        FolderSyncEntryEntity(taskId = taskId, profileId = profileId, relativePath = path)

    private fun remoteFull(config: FolderSyncConfigEntity, path: String): String =
        join(config.remotePath, path)

    private fun remoteParent(config: FolderSyncConfigEntity, path: String): String =
        join(config.remotePath, path.substringBeforeLast('/', ""))

    private fun join(left: String, right: String): String {
        val a = left.trim('/')
        val b = right.trim('/')
        return when {
            a.isEmpty() -> b
            b.isEmpty() -> a
            else -> "$a/$b"
        }
    }

    private suspend fun targetChanged(
        repo: FolderSyncRepository,
        config: FolderSyncConfigEntity,
    ): Boolean {
        val current = repo.task(config.id) ?: return true
        return !current.enabled ||
            current.rootId != config.rootId ||
            current.remotePath.trim('/') != config.remotePath.trim('/') ||
            current.localTreeUri != config.localTreeUri ||
            current.localAccess != config.localAccess ||
            current.mode != config.mode
    }

    /** Delete sync must never touch files that photo sync owns. */
    private suspend fun photoTargetOverlaps(
        profileId: String,
        config: FolderSyncConfigEntity,
    ): Boolean {
        val photoRepository = (applicationContext as FileHubApplication).container
            .photoSyncRepository
        val photo = photoRepository.config(profileId) ?: return false
        if (!photo.enabled) return false
        return SyncTargets.folderOverlapsPhoto(
            config.rootId,
            config.remotePath,
            photo,
            photoRepository.activeRemotePaths(photo),
        )
    }

    private suspend fun checkpointBatch(
        repo: FolderSyncRepository,
        run: SyncRunEntity,
        config: FolderSyncConfigEntity,
        done: Int,
        failed: Int,
        conflicts: Int,
        created: Int,
        updated: Int,
        deleted: Int,
        uploaded: Int,
        downloaded: Int,
        skippedFiles: Int,
        bytesDone: Long,
        total: Int,
        bytesTotal: Long,
        cursor: String,
    ): Result {
        val taskId = config.id
        val processed = done + failed + conflicts
        repo.runs.progress(
            run,
            phase = SyncPhase.CONTINUING,
            total = total,
            bytesTotal = bytesTotal,
            processed = processed,
            succeeded = done,
            uploaded = uploaded,
            downloaded = downloaded,
            skipped = skippedFiles,
            failed = failed,
            conflicts = conflicts,
            created = created,
            updated = updated,
            deleted = deleted,
            bytesDone = bytesDone,
            clearCurrentItem = true,
            clearBlockReason = true,
        )
        repo.logs.log(
            config.profileId,
            SyncRunKind.FOLDER,
            applicationContext.getString(
                R.string.sync_log_batch_checkpoint,
                processed,
            ),
            SyncLogStore.LEVEL_START, taskId = taskId
        )
        FolderSyncNotifications.update(
            applicationContext,
            SyncNotificationState(
                phase = SyncPhase.CONTINUING,
                total = total,
                processed = processed,
                failed = failed,
                conflicts = conflicts,
                bytesTotal = bytesTotal,
                bytesDone = bytesDone,
                serverName = config.serverName,
                taskName = taskLabel(config),
                modeLabel = modeLabel(config),
            ),
            config.profileId,
            taskId,
        )
        FolderSyncScheduler.enqueueBatchContinuation(
            applicationContext,
            config,
            run.runId,
            cursor,
        )
        return Result.success()
    }

    private suspend fun finishCompleted(
        repo: FolderSyncRepository,
        run: SyncRunEntity,
        config: FolderSyncConfigEntity,
        done: Int,
        failed: Int,
        conflicts: Int,
        created: Int,
        updated: Int,
        deleted: Int,
        uploaded: Int,
        downloaded: Int,
        skippedFiles: Int,
        bytesDone: Long,
        total: Int,
        bytesTotal: Long,
    ): Result {
        val taskId = config.id
        val processed = done + failed + conflicts
        val finalTotal = total.takeIf { it > 0 } ?: processed
        val finalBytesDone = if (total > 0) bytesTotal else bytesDone
        val result = buildString {
            append(applicationContext.getString(R.string.folder_sync_result, done, processed))
            if (skippedFiles > 0) {
                append(" · ")
                append(applicationContext.getString(R.string.sync_counts_skipped, skippedFiles))
            }
            if (conflicts > 0) {
                append(" · ")
                append(applicationContext.getString(R.string.folder_sync_conflicts_count, conflicts))
            }
        }
        val error = if (failed > 0) {
            applicationContext.resources.getQuantityString(R.plurals.sync_failed_count, failed, failed)
        } else {
            null
        }
        repo.updateOutcome(config.id, now(), result, error)
        val brief = buildList {
            add(
                applicationContext.getString(
                    R.string.sync_brief_total,
                    finalTotal,
                    android.text.format.Formatter.formatShortFileSize(applicationContext, finalBytesDone),
                ),
            )
            add(applicationContext.getString(R.string.sync_brief_duration, durationText(run.startedAt)))
            if (uploaded > 0) {
                add(applicationContext.getString(R.string.sync_brief_uploaded, uploaded))
            }
            if (downloaded > 0) {
                add(applicationContext.getString(R.string.sync_brief_downloaded, downloaded))
            }
            if (skippedFiles > 0) {
                add(applicationContext.getString(R.string.sync_brief_skipped, skippedFiles))
            }
            if (conflicts > 0) {
                add(applicationContext.getString(R.string.sync_brief_conflicts, conflicts))
            }
            if (failed > 0) {
                add(applicationContext.getString(R.string.sync_brief_failed, failed))
            }
        }.joinToString("\n")
        repo.logs.log(
            config.profileId,
            SyncRunKind.FOLDER,
            brief,
            when {
                failed > 0 -> SyncLogStore.LEVEL_ERROR
                conflicts > 0 -> SyncLogStore.LEVEL_WARN
                else -> SyncLogStore.LEVEL_SUCCESS
            }, taskId = taskId
        )
        val phase = when {
            failed > 0 -> SyncPhase.PARTIAL
            conflicts > 0 -> SyncPhase.CONFLICTS_PENDING
            else -> SyncPhase.COMPLETED
        }
        repo.runs.finish(
            run,
            phase = phase,
            processed = processed,
            succeeded = done,
            uploaded = uploaded,
            downloaded = downloaded,
            skipped = skippedFiles,
            failed = failed,
            conflicts = conflicts,
            created = created,
            updated = updated,
            deleted = deleted,
            bytesDone = finalBytesDone,
        )
        FolderSyncNotifications.finished(
            applicationContext,
            SyncNotificationState(
                phase = phase,
                total = finalTotal,
                processed = processed,
                failed = failed,
                conflicts = conflicts,
                bytesTotal = finalBytesDone,
                bytesDone = finalBytesDone,
                serverName = config.serverName,
                taskName = taskLabel(config),
                modeLabel = modeLabel(config),
                summary = result,
            ),
            config.profileId,
            taskId,
        )
        return Result.success()
    }

    private suspend fun finishInterrupted(
        repo: FolderSyncRepository,
        run: SyncRunEntity,
        config: FolderSyncConfigEntity,
        phase: SyncPhase,
        reason: SyncCancelReason,
        done: Int,
        failed: Int,
        conflicts: Int,
        created: Int,
        updated: Int,
        deleted: Int,
        bytesDone: Long,
        uploaded: Int,
        downloaded: Int,
        skippedFiles: Int,
    ): Result {
        val taskId = config.id
        repo.logs.log(
            config.profileId,
            SyncRunKind.FOLDER,
            applicationContext.getString(
                if (phase == SyncPhase.STOPPED) {
                    R.string.sync_log_stopped
                } else {
                    R.string.sync_log_cancelled
                },
                SyncText.cancelReason(applicationContext, reason),
            ),
            SyncLogStore.LEVEL_WARN, taskId = taskId
        )
        repo.runs.finish(
            run,
            phase,
            reason = reason,
            processed = done + failed + conflicts,
            succeeded = done,
            uploaded = uploaded,
            downloaded = downloaded,
            skipped = skippedFiles,
            failed = failed,
            conflicts = conflicts,
            created = created,
            updated = updated,
            deleted = deleted,
            bytesDone = bytesDone,
        )
        FolderSyncNotifications.finished(
            applicationContext,
            SyncNotificationState(
                phase = phase,
                total = done + failed + conflicts,
                processed = done + failed + conflicts,
                failed = failed,
                conflicts = conflicts,
                bytesTotal = bytesDone,
                bytesDone = bytesDone,
                serverName = config.serverName,
                taskName = taskLabel(config),
                modeLabel = modeLabel(config),
                summary = applicationContext.getString(
                    when (phase) {
                        SyncPhase.STOPPED -> R.string.sync_phase_stopped
                        SyncPhase.CANCELLED -> R.string.sync_phase_cancelled
                        else -> R.string.sync_phase_interrupted
                    },
                ),
            ),
            config.profileId,
            taskId,
        )
        return Result.success()
    }

    private suspend fun finishFailure(
        repo: FolderSyncRepository,
        run: SyncRunEntity,
        config: FolderSyncConfigEntity,
        error: Throwable,
    ): Result {
        val code = (error as? FileHubApiException)?.code
        val message = error.toUserMessage(applicationContext)
        val permanent = code == "REMOTE_TOKEN_INVALID" ||
            code == "REMOTE_GRANT_REVOKED" ||
            code == "UNAUTHORIZED" ||
            code == "TOKEN_REVOKED" ||
            code == "TOKEN_EXPIRED"
        return finishFailed(
            repo,
            run,
            config,
            message,
            if (permanent) SyncBlockReason.AUTH_FAILED else SyncBlockReason.NETWORK,
            retry = !permanent,
            disable = permanent,
        )
    }

    private suspend fun finishFailed(
        repo: FolderSyncRepository,
        run: SyncRunEntity,
        config: FolderSyncConfigEntity,
        message: String,
        reason: SyncBlockReason,
        retry: Boolean = true,
        disable: Boolean = false,
        done: Int = run.succeeded,
        failed: Int = run.failed,
        conflicts: Int = run.conflicts,
        bytesDone: Long = run.bytesDone,
        uploaded: Int? = null,
        downloaded: Int? = null,
        skippedFiles: Int? = null,
        created: Int? = null,
        updated: Int? = null,
        deleted: Int? = null,
    ): Result {
        val taskId = config.id
        repo.updateOutcome(config.id, now(), null, message)
        repo.logs.log(
            config.profileId,
            SyncRunKind.FOLDER,
            applicationContext.getString(R.string.sync_log_error, message),
            SyncLogStore.LEVEL_ERROR, taskId = taskId
        )
        if (disable) {
            repo.setEnabledColumn(config.id, false)
            FolderSyncScheduler.cancelAll(applicationContext, config.id)
        }
        repo.runs.finish(
            run,
            SyncPhase.FAILED,
            blockReason = reason,
            processed = done + failed + conflicts,
            succeeded = done,
            uploaded = uploaded,
            downloaded = downloaded,
            skipped = skippedFiles,
            failed = failed,
            conflicts = conflicts,
            created = created,
            updated = updated,
            deleted = deleted,
            bytesDone = bytesDone,
        )
        FolderSyncNotifications.finished(
            applicationContext,
            SyncNotificationState(
                phase = SyncPhase.FAILED,
                total = run.total,
                processed = done + failed + conflicts,
                failed = failed,
                conflicts = conflicts,
                bytesTotal = run.bytesTotal,
                bytesDone = bytesDone,
                serverName = config.serverName,
                taskName = taskLabel(config),
                modeLabel = modeLabel(config),
                blockReason = reason,
                summary = message,
            ),
            config.profileId,
            taskId,
        )
        return if (retry) Result.retry() else Result.failure()
    }

    private suspend fun finalizeCancelled(taskId: String) {
        val repo = (applicationContext as FileHubApplication).container.folderSyncRepository
        val config = repo.task(taskId)
        val profileId = config?.profileId
            ?: inputData.getString("profileId").orEmpty()
        if (profileId.isBlank()) return
        val run = repo.runs.current(profileId, SyncRunKind.FOLDER, taskId) ?: return
        if (!run.syncPhase.isActive) return
        val reason = when {
            run.cancelRequested -> SyncCancelReason.USER_CANCEL
            run.stopRequested -> SyncCancelReason.USER_STOP
            else -> SyncCancelReason.SYSTEM_STOPPED
        }
        val phase = if (reason == SyncCancelReason.USER_STOP) {
            SyncPhase.STOPPED
        } else {
            SyncPhase.CANCELLED
        }
        repo.runs.finish(run, phase, reason = reason)
        repo.logs.log(
            profileId,
            SyncRunKind.FOLDER,
            applicationContext.getString(
                if (phase == SyncPhase.STOPPED) {
                    R.string.sync_log_stopped
                } else {
                    R.string.sync_log_cancelled
                },
                SyncText.cancelReason(applicationContext, reason),
            ),
            SyncLogStore.LEVEL_WARN,
            taskId = taskId,
        )
        FolderSyncNotifications.cancel(applicationContext, taskId)
        FolderSyncNotifications.finished(
            applicationContext,
            SyncNotificationState(
                phase = phase,
                taskName = config?.let(::taskLabel).orEmpty(),
                summary = applicationContext.getString(
                    if (phase == SyncPhase.STOPPED) R.string.sync_phase_stopped else R.string.sync_phase_cancelled,
                ),
            ),
            profileId,
            taskId,
        )
    }

    private fun modeLabel(config: FolderSyncConfigEntity): String =
        applicationContext.getString(
            when (config.mode) {
                "download" -> R.string.folder_sync_mode_download
                "two_way" -> R.string.folder_sync_mode_two_way
                else -> R.string.folder_sync_mode_upload
            },
        )

    private fun now(): Long = System.currentTimeMillis() / 1000

    private fun durationText(startedAt: Long): String {
        val total = (now() - startedAt).coerceAtLeast(0)
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return if (hours > 0) {
            "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        } else {
            "$minutes:${seconds.toString().padStart(2, '0')}"
        }
    }

    private data class RemoteNode(
        val relativePath: String,
        val isDir: Boolean,
        val size: Long,
        val mtime: Long,
        val mimeType: String = "",
    )

    companion object {
        private const val UPLOAD_CHUNK = 4L * 1024 * 1024
        private const val DOWNLOAD_BUFFER = 64 * 1024
        private const val NOTIFY_INTERVAL_MS = 800L
        private const val HEARTBEAT_MS = 30_000L
        private const val MAX_SCAN_DEPTH = 32
        private const val MAX_SCAN_ENTRIES = 20_000
        private const val BATCH_MAX_FILES = 100
        private const val BATCH_WINDOW_MS = 5L * 60 * 1000
        private const val FULL_SCAN_INTERVAL_SECONDS = 7L * 24 * 60 * 60
    }
}

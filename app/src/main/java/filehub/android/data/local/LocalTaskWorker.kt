package filehub.android.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import filehub.android.FileHubApplication
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val LOCAL_TASK_WORK_NAME = "local-storage-task"
private const val KEY_TASK_ID = "taskId"
internal const val KEY_TASK_PROGRESS = "progress"
internal const val KEY_TASK_LABEL = "label"
internal const val KEY_TASK_RESULT_TYPE = "resultType"
internal const val KEY_TASK_RESULT_COUNT = "resultCount"
internal const val KEY_TASK_RESULT_MOVE = "resultMove"
internal const val KEY_TASK_RESULT_ERROR = "resultError"

private const val LOCAL_TASK_DIR = "local-tasks"
private val LocalTaskJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

class LocalTaskWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val payload = File(
            File(applicationContext.filesDir, LOCAL_TASK_DIR),
            "$taskId.json",
        )
        val spec = withContext(Dispatchers.IO) {
            runCatching {
                LocalTaskJson.decodeFromString<LocalTaskSpec>(payload.readText())
            }.getOrNull()
        } ?: return Result.failure()
        val app = applicationContext as FileHubApplication
        val settings = app.container.settingsStore
        val reportProgress: suspend (Float, String) -> Unit = { progress, label ->
            setProgress(
                workDataOf(
                    KEY_TASK_PROGRESS to progress.coerceIn(0f, 1f),
                    KEY_TASK_LABEL to label,
                ),
            )
        }
        return try {
            val result = withContext(Dispatchers.IO) {
                when (spec.type) {
                    LOCAL_TASK_TRANSFER -> {
                        val source = LocalBrowserFsFactory.openLocalRoot(
                            applicationContext,
                            settings,
                            spec.sourceRootId,
                        ) ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
                        val target = if (spec.targetRootId == spec.sourceRootId) {
                            source
                        } else {
                            LocalBrowserFsFactory.openLocalRoot(
                                applicationContext,
                                settings,
                                spec.targetRootId,
                            ) ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
                        }
                        val entries = spec.sourceEntries.map { path ->
                            source.entry(source.keyForRelative(path))
                                ?: throw LocalFsException(LocalFsErrorKind.NotFound)
                        }
                        val targetKey = target.keyForRelative(spec.targetPath)
                        val targetEntry = target.entry(targetKey)
                            ?: throw LocalFsException(LocalFsErrorKind.NotFound)
                        if (!targetEntry.isDir) {
                            throw LocalFsException(LocalFsErrorKind.NotDirectory)
                        }
                        executeLocalTransfer(
                            source = source,
                            target = target,
                            entries = entries,
                            targetKey = targetKey,
                            move = spec.move,
                            overwrite = spec.overwrite,
                            onProgress = reportProgress,
                        )
                        workDataOf(
                            KEY_TASK_RESULT_TYPE to LOCAL_TASK_TRANSFER,
                            KEY_TASK_RESULT_COUNT to entries.size,
                            KEY_TASK_RESULT_MOVE to spec.move,
                        )
                    }
                    LOCAL_TASK_ZIP -> {
                        val current = LocalBrowserFsFactory.openLocalRoot(
                            applicationContext,
                            settings,
                            spec.sourceRootId,
                        ) ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
                        val dirKey = current.keyForRelative(spec.sourceDirPath)
                        val entries = spec.sourceEntries.map { path ->
                            current.entry(current.keyForRelative(path))
                                ?: throw LocalFsException(LocalFsErrorKind.NotFound)
                        }
                        val actualName = createLocalZip(
                            current = current,
                            dirKey = dirKey,
                            entries = entries,
                            zipName = spec.zipName,
                            overwrite = spec.overwrite,
                            onProgress = reportProgress,
                        )
                        workDataOf(
                            KEY_TASK_RESULT_TYPE to LOCAL_TASK_ZIP,
                            KEY_TASK_RESULT_COUNT to 1,
                            KEY_TASK_LABEL to actualName,
                        )
                    }
                    LOCAL_TASK_EXTRACT -> {
                        val current = LocalBrowserFsFactory.openLocalRoot(
                            applicationContext,
                            settings,
                            spec.sourceRootId,
                        ) ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
                        val dirKey = current.keyForRelative(spec.sourceDirPath)
                        val entry = current.entry(current.keyForRelative(spec.extractEntryPath))
                            ?: throw LocalFsException(LocalFsErrorKind.NotFound)
                        val folderName = extractLocalZip(
                            current = current,
                            dirKey = dirKey,
                            entry = entry,
                            targetName = spec.extractTargetName,
                            onProgress = reportProgress,
                        )
                        workDataOf(
                            KEY_TASK_RESULT_TYPE to LOCAL_TASK_EXTRACT,
                            KEY_TASK_RESULT_COUNT to 1,
                            KEY_TASK_LABEL to folderName,
                        )
                    }
                    else -> throw LocalFsException(LocalFsErrorKind.InvalidPath)
                }
            }
            Result.success(result)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(
                workDataOf(KEY_TASK_RESULT_ERROR to localTaskUserErrorKind(error).orEmpty()),
            )
        } finally {
            runCatching { payload.delete() }
        }
    }
}

internal object LocalTaskLauncher {
    suspend fun enqueue(
        context: Context,
        spec: LocalTaskSpec,
    ): String = withContext(Dispatchers.IO) {
        val taskId = UUID.randomUUID().toString()
        val dir = File(context.filesDir, LOCAL_TASK_DIR).apply { mkdirs() }
        val payload = File(dir, "$taskId.json")
        payload.writeText(LocalTaskJson.encodeToString(spec))
        val request = OneTimeWorkRequestBuilder<LocalTaskWorker>()
            .setInputData(workDataOf(KEY_TASK_ID to taskId))
            .addTag(LOCAL_TASK_WORK_NAME)
            .build()
        try {
            WorkManager.getInstance(context).enqueueUniqueWork(
                LOCAL_TASK_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        } catch (error: Exception) {
            runCatching { payload.delete() }
            throw error
        }
        request.id.toString()
    }

    fun workInfos(context: Context): Flow<List<WorkInfo>> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(LOCAL_TASK_WORK_NAME)

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(LOCAL_TASK_WORK_NAME)
    }
}

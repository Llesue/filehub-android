package filehub.android.data.sync

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo
import filehub.android.R

object FolderSyncNotifications {
    private const val CHANNEL_ID = "filehub_folder_sync"
    private const val ID = 5401

    fun idFor(taskId: String): Int = ID + (taskId.hashCode() and 0x0FFFFF)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.folder_sync_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
                enableVibration(false)
            },
        )
    }

    fun foregroundInfo(
        context: Context,
        state: SyncNotificationState,
        profileId: String,
        taskId: String,
    ): ForegroundInfo {
        ensureChannel(context)
        val notification = SyncNotificationBuilder.build(
            context = context,
            channelId = CHANNEL_ID,
            kind = SyncRunKind.FOLDER,
            dest = NotificationDest.FOLDER_SYNC,
            profileId = profileId,
            state = state,
            ongoing = true,
            taskId = taskId,
        )
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(
                idFor(taskId),
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(idFor(taskId), notification)
        }
    }

    @SuppressLint("MissingPermission") // guarded by canNotify()
    fun update(
        context: Context,
        state: SyncNotificationState,
        profileId: String,
        taskId: String,
    ) {
        if (!SyncNotificationBuilder.canNotify(context)) return
        ensureChannel(context)
        runCatching {
            NotificationManagerCompat.from(context).notify(
                idFor(taskId),
                SyncNotificationBuilder.build(
                    context,
                    CHANNEL_ID,
                    SyncRunKind.FOLDER,
                    NotificationDest.FOLDER_SYNC,
                    profileId,
                    state,
                    ongoing = true,
                    taskId = taskId,
                ),
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun finished(
        context: Context,
        state: SyncNotificationState,
        profileId: String,
        taskId: String,
    ) {
        if (!SyncNotificationBuilder.canNotify(context)) return
        ensureChannel(context)
        // Remove the foreground/ongoing notification before posting the summary.
        runCatching { NotificationManagerCompat.from(context).cancel(idFor(taskId)) }
        runCatching {
            NotificationManagerCompat.from(context).notify(
                idFor(taskId) + 1,
                SyncNotificationBuilder.build(
                    context,
                    CHANNEL_ID,
                    SyncRunKind.FOLDER,
                    NotificationDest.FOLDER_SYNC,
                    profileId,
                    state,
                    ongoing = false,
                    taskId = taskId,
                ),
            )
        }
    }

    fun cancel(context: Context, taskId: String) {
        runCatching { NotificationManagerCompat.from(context).cancel(idFor(taskId)) }
    }
}

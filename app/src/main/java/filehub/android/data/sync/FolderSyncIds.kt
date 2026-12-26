package filehub.android.data.sync

internal const val LEGACY_TASK_PREFIX = "legacy-"

/** Stable id assigned to the single pre-1.1 folder sync config during migration. */
internal fun legacyFolderTaskId(profileId: String): String = "$LEGACY_TASK_PREFIX$profileId"

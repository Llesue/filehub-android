package filehub.android.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.WorkManager
import filehub.android.FileHubApplication
import filehub.android.R
import filehub.android.core.model.FileRoot
import filehub.android.core.model.ServerProfile
import filehub.android.core.rethrowIfCancellation
import filehub.android.data.SessionRepository
import filehub.android.data.sync.FolderSyncConfigEntity
import filehub.android.data.sync.FolderSyncEntryEntity
import filehub.android.data.sync.FolderSyncRepository
import filehub.android.data.sync.FolderSyncScheduler
import filehub.android.data.sync.LocalFolderAccess
import filehub.android.data.sync.ScheduleStatus
import filehub.android.data.sync.SyncLogEntity
import filehub.android.data.sync.SyncRunEntity
import filehub.android.data.sync.SyncRunKind
import filehub.android.data.sync.SyncTargetOverlapException
import filehub.android.data.sync.toScheduleStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FolderSyncUiState(
    val saving: Boolean = false,
    val saved: Boolean = false,
    val error: String? = null,
    val pending: Int = 0,
    val conflicts: Int = 0,
    val queued: Boolean = false,
    val overlap: Boolean = false,
)

data class FolderSyncListUiState(
    val error: String? = null,
)

class FolderSyncViewModel(
    private val application: Application,
    private val repository: FolderSyncRepository,
    private val sessionRepository: SessionRepository,
    val taskId: String,
) : ViewModel() {

    val config: StateFlow<FolderSyncConfigEntity?> = repository.taskFlow(taskId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    val scheduleStatus: StateFlow<ScheduleStatus> = WorkManager.getInstance(application)
        .getWorkInfosForUniqueWorkFlow(FolderSyncScheduler.periodicWorkName(taskId))
        .map { it.toScheduleStatus() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ScheduleStatus(loading = true),
        )

    private val _state = MutableStateFlow(FolderSyncUiState())
    val state: StateFlow<FolderSyncUiState> = _state.asStateFlow()

    private val _conflicts = MutableStateFlow<List<FolderSyncEntryEntity>>(emptyList())
    val conflicts: StateFlow<List<FolderSyncEntryEntity>> = _conflicts.asStateFlow()

    val logs: StateFlow<List<SyncLogEntity>> = sessionRepository.state
        .map { it.active?.id }
        .distinctUntilChanged()
        .flatMapLatest { profileId ->
            if (profileId == null) {
                flowOf(emptyList())
            } else {
                repository.logs.flow(profileId, SyncRunKind.FOLDER, taskId)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val run: StateFlow<SyncRunEntity?> = sessionRepository.state
        .map { it.active?.id }
        .distinctUntilChanged()
        .flatMapLatest { profileId ->
            if (profileId == null) {
                flowOf(null)
            } else {
                repository.runs.flow(profileId, SyncRunKind.FOLDER, taskId)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun refreshStats() {
        viewModelScope.launch {
            val pending = repository.pendingCount(taskId)
            val conflicts = repository.conflictCount(taskId)
            _state.value = _state.value.copy(pending = pending, conflicts = conflicts)
        }
    }

    fun loadConflicts() {
        viewModelScope.launch {
            _conflicts.value = repository.entries(taskId).filter { it.status == "conflict" }
        }
    }

    fun resolveConflict(entry: FolderSyncEntryEntity, keepLocal: Boolean) {
        viewModelScope.launch {
            repository.resolveConflict(taskId, entry, keepLocal)
                .onSuccess {
                    _conflicts.value = repository.entries(taskId).filter { it.status == "conflict" }
                    refreshStats()
                    repository.syncNow(taskId)
                }
                .onFailure { error ->
                    error.rethrowIfCancellation()
                    _state.value = _state.value.copy(
                        error = error.message
                            ?: application.getString(R.string.folder_sync_conflict_delete_failed),
                    )
                }
        }
    }

    fun save(
        profile: ServerProfile,
        root: FileRoot,
        taskName: String,
        remotePath: String,
        localTreeUri: String,
        localName: String,
        localAccess: String = LocalFolderAccess.SAF,
        mode: String,
        deleteSync: Boolean,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        schedule: String,
        allowOverlap: Boolean = false,
    ) {
        if (_state.value.saving) return
        if (localTreeUri.isBlank()) {
            _state.value = _state.value.copy(error = application.getString(R.string.folder_sync_no_folder))
            return
        }
        _state.value = _state.value.copy(
            saving = true,
            error = null,
            saved = false,
            queued = false,
            overlap = false,
        )
        viewModelScope.launch {
            runCatching {
                repository.save(
                    FolderSyncConfigEntity(
                        id = taskId,
                        profileId = profile.id,
                        name = taskName.trim().ifBlank { localName.trim() },
                        createdAt = config.value?.createdAt ?: 0,
                        enabled = true,
                        serverName = profile.displayName,
                        rootId = root.id,
                        rootAlias = root.alias,
                        remotePath = remotePath.trim('/'),
                        localTreeUri = localTreeUri,
                        localAccess = LocalFolderAccess.normalize(localAccess),
                        localName = localName,
                        mode = mode,
                        deleteSync = deleteSync,
                        wifiOnly = wifiOnly,
                        chargingOnly = chargingOnly,
                        schedule = schedule,
                    ),
                    allowOverlap = allowOverlap,
                )
            }.onSuccess {
                _state.value = _state.value.copy(saving = false, saved = true)
                refreshStats()
            }.onFailure { error ->
                if (error is SyncTargetOverlapException) {
                    _state.value = _state.value.copy(saving = false, overlap = true)
                } else {
                    _state.value = _state.value.copy(
                        saving = false,
                        error = error.message
                            ?: application.getString(R.string.folder_sync_save_failed),
                    )
                }
            }
        }
    }

    fun clearLogs() {
        sessionRepository.state.value.active?.id?.let { profileId ->
            viewModelScope.launch {
                repository.logs.clear(profileId, SyncRunKind.FOLDER, taskId)
            }
        }
    }

    fun dismissOverlap() {
        _state.value = _state.value.copy(overlap = false)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun requestStop(cancel: Boolean) {
        viewModelScope.launch { repository.requestStop(taskId, cancel) }
    }

    fun syncNow() {
        viewModelScope.launch {
            repository.syncNow(taskId)
            _state.update { it.copy(queued = true) }
        }
    }

    fun fullSync() {
        viewModelScope.launch {
            repository.syncNow(taskId, fullScan = true)
            _state.update { it.copy(queued = true) }
        }
    }

    fun rebuildSchedule() {
        viewModelScope.launch { repository.reconcileSchedule(taskId) }
    }

    fun clearQueued() {
        _state.update { it.copy(queued = false) }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(taskId, enabled) }
    }

    fun resetSaved() {
        _state.value = _state.value.copy(saved = false)
    }

    companion object {
        fun factory(application: Application, taskId: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = application as FileHubApplication
                    FolderSyncViewModel(
                        app,
                        app.container.folderSyncRepository,
                        app.container.sessionRepository,
                        taskId,
                    )
                }
            }
    }
}

class FolderSyncListViewModel(
    private val application: Application,
    private val repository: FolderSyncRepository,
    private val sessionRepository: SessionRepository,
) : ViewModel() {

    val tasks: StateFlow<List<FolderSyncConfigEntity>> = sessionRepository.state
        .map { it.active?.id }
        .distinctUntilChanged()
        .flatMapLatest { profileId ->
            if (profileId == null) flowOf(emptyList()) else repository.tasksFlow(profileId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    private val _state = MutableStateFlow(FolderSyncListUiState())
    val state: StateFlow<FolderSyncListUiState> = _state.asStateFlow()

    fun setEnabled(taskId: String, enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setEnabled(taskId, enabled) }
                .onFailure { error ->
                    error.rethrowIfCancellation()
                    _state.value = FolderSyncListUiState(
                        error = if (error is SyncTargetOverlapException) {
                            application.getString(R.string.folder_sync_overlap_error)
                        } else {
                            error.message ?: application.getString(R.string.folder_sync_save_failed)
                        },
                    )
                }
        }
    }

    fun syncNow(taskId: String) {
        viewModelScope.launch { repository.syncNow(taskId) }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            runCatching { repository.deleteTask(taskId) }
                .onFailure { error ->
                    error.rethrowIfCancellation()
                    _state.value = FolderSyncListUiState(
                        error = application.getString(R.string.folder_sync_delete_failed),
                    )
                }
        }
    }

    fun clearError() {
        _state.value = FolderSyncListUiState()
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = application as FileHubApplication
                FolderSyncListViewModel(
                    app,
                    app.container.folderSyncRepository,
                    app.container.sessionRepository,
                )
            }
        }
    }
}

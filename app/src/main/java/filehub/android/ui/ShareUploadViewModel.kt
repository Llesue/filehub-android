package filehub.android.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import filehub.android.FileHubApplication
import filehub.android.R
import filehub.android.core.model.ServerProfile
import filehub.android.data.share.ShareIntentReader
import filehub.android.data.share.ShareStorage
import filehub.android.data.share.ShareStager
import filehub.android.data.share.ShareUploadUiState
import filehub.android.data.share.SharedUploadBatch
import filehub.android.data.transfer.TransferRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class ShareUploadViewModel(
    private val application: Application,
    private val transferRepository: TransferRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ShareUploadUiState())
    val state: StateFlow<ShareUploadUiState> = _state.asStateFlow()

    private var stageJob: Job? = null
    private var currentBatchId: String? = null

    fun acceptIntent(intent: Intent) {
        if (!ShareIntentReader.isShareIntent(intent)) return
        stageJob?.cancel()
        discardPending()
        val batchId = UUID.randomUUID().toString()
        currentBatchId = batchId
        _state.value = ShareUploadUiState(
            batch = SharedUploadBatch(id = batchId, preparing = true),
        )
        stageJob = viewModelScope.launch {
            try {
                val batch = ShareStager(application).stage(intent, batchId)
                if (currentBatchId == batchId) {
                    _state.value = ShareUploadUiState(batch = batch)
                } else {
                    deletePendingFiles(batch)
                }
            } catch (error: CancellationException) {
                ShareStorage.deleteBatch(application, batchId)
                throw error
            } catch (error: Exception) {
                ShareStorage.deleteBatch(application, batchId)
                if (currentBatchId == batchId) {
                    _state.value = ShareUploadUiState(
                        batch = SharedUploadBatch(
                            id = batchId,
                            error = error.message
                                ?: application.getString(R.string.share_upload_stage_failed),
                        ),
                    )
                }
            }
        }
    }

    fun dismiss() {
        if (_state.value.enqueueing) return
        stageJob?.cancel()
        stageJob = null
        discardPending()
        _state.value = ShareUploadUiState()
    }

    fun enqueue(
        profile: ServerProfile,
        rootId: Long,
        remoteDir: String,
        onQueued: (Int) -> Unit,
    ) {
        val current = _state.value
        val batch = current.batch ?: return
        if (current.enqueueing || batch.preparing) return
        val ready = batch.files.filter { it.ready }
        if (ready.isEmpty()) return
        _state.value = current.copy(enqueueing = true, error = null)
        viewModelScope.launch {
            val queued = mutableListOf<String>()
            try {
                for (file in ready) {
                    transferRepository.enqueueStagedUpload(
                        profile = profile,
                        rootId = rootId,
                        remoteDir = remoteDir,
                        file = file,
                    )
                    queued += file.id
                }
                currentBatchId = null
                _state.value = ShareUploadUiState()
                onQueued(ready.size)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                val remaining = batch.files.filterNot { it.id in queued }
                val message = application.getString(R.string.share_upload_enqueue_failed)
                if (remaining.none { it.ready }) {
                    currentBatchId = null
                    _state.value = ShareUploadUiState(batch = null, error = message)
                } else {
                    _state.value = ShareUploadUiState(
                        batch = batch.copy(files = remaining),
                        enqueueing = false,
                        error = message,
                    )
                }
            }
        }
    }

    private fun discardPending() {
        val batch = _state.value.batch
        if (batch != null) {
            if (batch.preparing) {
                ShareStorage.deleteBatch(application, batch.id)
            } else {
                deletePendingFiles(batch)
            }
        }
        currentBatchId = null
    }

    private fun deletePendingFiles(batch: SharedUploadBatch) {
        batch.files.forEach { file ->
            val path = file.path ?: return@forEach
            ShareStorage.deleteStagedFile(application, Uri.fromFile(File(path)).toString())
        }
    }

    override fun onCleared() {
        discardPending()
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = application as FileHubApplication
                ShareUploadViewModel(app, app.container.transferRepository)
            }
        }
    }
}

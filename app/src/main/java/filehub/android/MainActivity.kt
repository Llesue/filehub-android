package filehub.android

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.viewModels
import filehub.android.ui.AppViewModel
import filehub.android.data.sync.NotificationDest
import filehub.android.data.sync.legacyFolderTaskId
import filehub.android.ui.FileHubApp
import filehub.android.ui.NotificationDestination
import filehub.android.ui.NotificationNavigator
import filehub.android.ui.ShareUploadViewModel
import filehub.android.ui.theme.FileHubTheme

class MainActivity : AppCompatActivity() {
    private val viewModel: AppViewModel by viewModels {
        AppViewModel.factory(application)
    }
    private val shareUploadViewModel: ShareUploadViewModel by viewModels {
        ShareUploadViewModel.factory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        NotificationNavigator.destination.value = intent?.toNotificationDestination()
        if (savedInstanceState == null) {
            intent?.let(shareUploadViewModel::acceptIntent)
        }
        setContent {
            val theme by viewModel.theme.collectAsStateWithLifecycle()
            FileHubTheme(
                darkTheme = when (theme) {
                    "dark" -> true
                    "light" -> false
                    else -> isSystemInDarkTheme()
                },
            ) {
                FileHubApp(viewModel, shareUploadViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shareUploadViewModel.acceptIntent(intent)
        NotificationNavigator.destination.value = intent.toNotificationDestination()
    }

    private fun Intent.toNotificationDestination(): NotificationDestination? {
        val dest = getStringExtra(NotificationDest.EXTRA) ?: return null
        val profileId = getStringExtra(NotificationDest.EXTRA_PROFILE)?.takeIf { it.isNotBlank() }
        val taskId = getStringExtra(NotificationDest.EXTRA_TASK)?.takeIf { it.isNotBlank() }
            ?: profileId?.takeIf {
                dest == NotificationDest.FOLDER_SYNC || dest == NotificationDest.FOLDER_CONFLICTS
            }?.let(::legacyFolderTaskId)
        val route = when {
            dest == NotificationDest.FOLDER_SYNC && taskId != null -> "folderSync/$taskId"
            dest == NotificationDest.FOLDER_CONFLICTS && taskId != null -> "folderConflicts/$taskId"
            else -> dest
        }
        return NotificationDestination(route = route, profileId = profileId)
    }
}

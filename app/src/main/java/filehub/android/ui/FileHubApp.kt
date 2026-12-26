package filehub.android.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation.compose.currentBackStackEntryAsState
import filehub.android.data.sync.LocalFolderAccess
import androidx.core.net.toUri
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.provider.Settings
import android.content.Intent
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import java.util.UUID
import filehub.android.FileHubApplication
import filehub.android.R
import filehub.android.data.ServerConnectionStatus
import filehub.android.data.api.PublicLink
import filehub.android.core.model.FileRoot
import filehub.android.data.transfer.TransferStatus

enum class MainTab(
    val labelRes: Int,
    val icon: ImageVector,
) {
    Servers(R.string.tab_servers, Icons.Filled.Home),
    Browse(R.string.tab_browse, Icons.AutoMirrored.Filled.List),
    My(R.string.tab_my, Icons.Filled.Settings),
}

@Composable
private fun TransferPill(
    name: String,
    progress: Float,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            androidx.compose.material3.LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
    }
}

@Composable
internal fun FileHubApp(
    viewModel: AppViewModel,
    shareUploadViewModel: ShareUploadViewModel,
) {
    val navController = rememberNavController()
    val application = LocalContext.current.applicationContext as FileHubApplication
    val filesViewModel: FilesViewModel = viewModel(factory = FilesViewModel.factory(application))
    val searchViewModel: SearchViewModel = viewModel(factory = SearchViewModel.factory(application))
    val transferViewModel: TransferViewModel = viewModel(factory = TransferViewModel.factory(application))
    val photoSyncViewModel: PhotoSyncViewModel = viewModel(factory = PhotoSyncViewModel.factory(application))
    val folderSyncListViewModel: FolderSyncListViewModel = viewModel(
        factory = FolderSyncListViewModel.factory(application),
    )
    val directoryPickerViewModel: DirectoryPickerViewModel = viewModel(
        factory = DirectoryPickerViewModel.factory(application),
    )
    val shareViewModel: ShareViewModel = viewModel(factory = ShareViewModel.factory(application))
    val localFilesViewModel: LocalFilesViewModel = viewModel(
        factory = LocalFilesViewModel.factory(application),
    )
    val audioController = remember { application.container.audioPlayerController }
    val audioState by audioController.state.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(MainTab.Servers) }
    var myModal by remember { mutableStateOf(false) }
    var serverModal by remember { mutableStateOf(false) }
    val session by viewModel.session.collectAsStateWithLifecycle()
    val appLockEnabled by viewModel.appLockEnabled.collectAsStateWithLifecycle()
    val localDirectoryEnabled by viewModel.localDirectoryEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var localAccessPrompt by remember { mutableStateOf(false) }
    var localRootActive by rememberSaveable { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val shellMode = shellModeFor(
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.smallestScreenWidthDp,
    )
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    fun enterLocalDirectory() {
        if (shellMode == ShellMode.Compact) {
            navController.navigate("localFiles") { launchSingleTop = true }
        } else {
            localRootActive = true
        }
    }
    val localPermissionDeniedText = stringResource(R.string.local_directory_permission_denied)
    val localSettingsFailedText = stringResource(R.string.folder_sync_file_access_settings_failed)
    val localSafLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            coroutineScope.launch {
                application.container.settingsStore.setLocalDirectorySafUri(uri.toString())
                enterLocalDirectory()
            }
        }
    }
    val localAllFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (LocalFolderAccess.hasFileAccess(context)) {
            enterLocalDirectory()
        } else {
            Toast.makeText(context, localPermissionDeniedText, Toast.LENGTH_SHORT).show()
        }
    }
    val localLegacyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (LocalFolderAccess.hasFileAccess(context)) {
            enterLocalDirectory()
        } else {
            Toast.makeText(context, localPermissionDeniedText, Toast.LENGTH_SHORT).show()
        }
    }
    val appUnlocked by viewModel.appUnlocked.collectAsStateWithLifecycle()
    val browserState by filesViewModel.state.collectAsStateWithLifecycle()
    val shareUploadState by shareUploadViewModel.state.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val usage by viewModel.usage.collectAsStateWithLifecycle()
    val serverVersion by viewModel.serverVersion.collectAsStateWithLifecycle()
    val clientUpdate by viewModel.clientUpdate.collectAsStateWithLifecycle()
    val notificationDestination by NotificationNavigator.destination.collectAsStateWithLifecycle()
    val appImageLoader by viewModel.imageLoader.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val language = when {
        AppCompatDelegate.getApplicationLocales().isEmpty -> "system"
        AppCompatDelegate.getApplicationLocales().toLanguageTags().startsWith("zh") -> "zh"
        else -> "en"
    }
    val onShowHiddenChange: (Boolean) -> Unit = { enabled ->
        viewModel.setShowHidden(enabled) { ok ->
            if (ok) {
                filesViewModel.refresh()
            } else {
                Toast.makeText(
                    application,
                    R.string.operation_error,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val onLanguageChange: (String) -> Unit = { value ->
        AppCompatDelegate.setApplicationLocales(
            when (value) {
                "zh" -> LocaleListCompat.forLanguageTags("zh-CN")
                "en" -> LocaleListCompat.forLanguageTags("en")
                else -> LocaleListCompat.getEmptyLocaleList()
            },
        )
    }
    val transfers by transferViewModel.items.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val documentBackdrop = DocumentBackdrop.color
    val documentOpen = browserState.previewEntry?.let { entry ->
        !entry.isDir && (
            entry.kind == filehub.android.core.model.FileKind.Text ||
                entry.kind == filehub.android.core.model.FileKind.Code ||
                entry.kind == filehub.android.core.model.FileKind.Config ||
                entry.isMarkdown ||
                browserState.previewAsText
            )
    } == true

    val hostView = LocalView.current
    val hostActivity = remember(hostView) { hostView.context.findHostActivity() }
    DisposableEffect(shellMode, documentOpen, hostActivity) {
        val window = hostActivity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, hostView) }
        val hide = shellMode == ShellMode.Wide
        if (hide) {
            controller?.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    LaunchedEffect(session.error) {
        val message = session.error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearSessionError()
    }

    var previousAppLock by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(appLockEnabled) {
        val current = appLockEnabled ?: return@LaunchedEffect
        when {
            !current -> viewModel.setAppUnlocked(true)
            previousAppLock == false -> viewModel.setAppUnlocked(true)
        }
        previousAppLock = current
    }

    val lockEnabledNow by rememberUpdatedState(appLockEnabled)
    var backgroundedAt by remember { mutableStateOf(0L) }
    DisposableEffect(Unit) {
        val owner = ProcessLifecycleOwner.get()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> backgroundedAt = SystemClock.elapsedRealtime()
                Lifecycle.Event.ON_START -> {
                    if (lockEnabledNow == true &&
                        shouldRelock(backgroundedAt, SystemClock.elapsedRealtime())
                    ) {
                        viewModel.setAppUnlocked(false)
                    }
                    backgroundedAt = 0L
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(notificationDestination, appLockEnabled, appUnlocked) {
        if (appLockEnabled != false && !appUnlocked) return@LaunchedEffect
        val destination = notificationDestination ?: return@LaunchedEffect
        NotificationNavigator.destination.value = null
        destination.profileId?.let(viewModel::activateProfile)
        navController.navigate(destination.route) { launchSingleTop = true }
    }

    LaunchedEffect(session.active?.id) {
        if (session.active == null) audioController.stop()
    }

    LaunchedEffect(shellMode) {
        if (shellMode == ShellMode.Wide) tab = MainTab.Browse
    }

    BackHandler(enabled = shellMode == ShellMode.Landscape && tab == MainTab.My) {
        tab = MainTab.Browse
    }

    LaunchedEffect(shellMode, session.active?.id) {
        if (shellMode != ShellMode.Compact && session.active != null) {
            tab = MainTab.Browse
            viewModel.loadUsage()
            viewModel.loadServerVersion()
        }
    }

    LaunchedEffect(connection?.status, connection?.profileId) {
        val current = connection ?: return@LaunchedEffect
        if (current.status != ServerConnectionStatus.Success) return@LaunchedEffect
        delay(450)
        if (viewModel.connection.value?.profileId == current.profileId) {
            if (tab == MainTab.Servers) tab = MainTab.Browse
            viewModel.clearConnection()
        }
    }

    fun openLocalDirectory() {
        when {
            !LocalFolderAccess.canUseFileAccess() -> {
                coroutineScope.launch {
                    val saved = application.container.settingsStore.localDirectorySafUriValue()
                    val granted = saved.isNotBlank() && runCatching {
                        val parsed = saved.toUri()
                        context.contentResolver.persistedUriPermissions.any {
                            it.uri == parsed && it.isReadPermission && it.isWritePermission
                        }
                    }.getOrDefault(false)
                    if (granted) {
                        enterLocalDirectory()
                    } else {
                        localSafLauncher.launch(null)
                    }
                }
            }
            LocalFolderAccess.hasFileAccess(context) -> enterLocalDirectory()
            LocalFolderAccess.needsRuntimeStoragePermission() -> localLegacyLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ),
            )
            else -> localAccessPrompt = true
        }
    }

    LaunchedEffect(shellMode, currentRoute) {
        if (shellMode != ShellMode.Compact && currentRoute == "localFiles") {
            navController.popBackStack()
            localRootActive = true
        } else if (shellMode == ShellMode.Compact && localRootActive) {
            localRootActive = false
            navController.navigate("localFiles") { launchSingleTop = true }
        }
    }

    when {
        appLockEnabled == null -> {
            AppLockLoading()
            return
        }
        appLockEnabled == true && !appUnlocked -> {
            AppLockScreen(onUnlocked = { viewModel.setAppUnlocked(true) })
            return
        }
    }

    if (shareUploadState.batch != null) {
        ShareUploadScreen(
            viewModel = shareUploadViewModel,
            session = session,
            directoryPicker = directoryPickerViewModel,
            browserRootId = browserState.root?.id,
            browserPath = browserState.path,
            onRefreshRoots = viewModel::refreshRoots,
            onUploaded = { count ->
                Toast.makeText(
                    application,
                    application.resources.getQuantityString(
                        R.plurals.share_upload_queued,
                        count,
                        count,
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        )
        return
    }

    if (localAccessPrompt) {
        AlertDialog(
            onDismissRequest = { localAccessPrompt = false },
            title = { Text(stringResource(R.string.local_directory_authorize_title)) },
            text = { Text(stringResource(R.string.local_directory_authorize_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        localAccessPrompt = false
                        val appSettings = Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            "package:${context.packageName}".toUri(),
                        )
                        val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        val launched = runCatching {
                            localAllFilesLauncher.launch(appSettings)
                        }.isSuccess || runCatching {
                            localAllFilesLauncher.launch(fallback)
                        }.isSuccess
                        if (!launched) {
                            Toast.makeText(
                                context,
                                localSettingsFailedText,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                ) {
                    Text(stringResource(R.string.folder_sync_file_access_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { localAccessPrompt = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    NavHost(
        navController = navController,
        startDestination = "main",
        enterTransition = {
            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 5 } +
                fadeIn(tween(200, easing = FastOutSlowInEasing))
        },
        exitTransition = {
            slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 12 } +
                fadeOut(tween(160))
        },
        popEnterTransition = {
            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 12 } +
                fadeIn(tween(200, easing = FastOutSlowInEasing))
        },
        popExitTransition = {
            slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 5 } +
                fadeOut(tween(160))
        },
    ) {
        composable("main") {
            val showDrawer: (() -> Unit)? = null
            val renderTab: @Composable (MainTab, ShellMode) -> Unit = { currentTab, mode ->
                val drawerAction = if (mode != ShellMode.Compact) showDrawer else null
                when (currentTab) {
                    MainTab.Servers -> ServersScreen(
                        state = session,
                        connection = connection,
                        onAddServer = { navController.navigate("addServer") },
                        onSelect = viewModel::connectProfile,
                        onReauth = { id -> navController.navigate("reauth/$id") },
                        onRemove = viewModel::removeProfile,
                        onMoveProfile = viewModel::moveProfile,
                        onLoadVersions = viewModel::refreshServerVersions,
                        onEdit = { id -> navController.navigate("editServer/$id") },
                        onOpenDrawer = drawerAction,
                    )
                    MainTab.Browse -> BrowseScreen(
                        state = session,
                        filesViewModel = filesViewModel,
                        onAddServer = { navController.navigate("addServer") },
                        onReauth = { id -> navController.navigate("reauth/$id") },
                        onRetry = viewModel::refreshRoots,
                        onSearch = { rootId ->
                            val path = if (rootId != null && browserState.root?.id == rootId) {
                                browserState.path
                            } else {
                                ""
                            }
                            navController.navigate(
                                "search/${rootId ?: -1}?path=${Uri.encode(path)}",
                            )
                        },
                        onPauseAudio = audioController::pauseForVideo,
                        onResumeAudio = audioController::resumeAfterVideo,
                        directoryPicker = directoryPickerViewModel,
                        shell = mode,
                        onOpenDrawer = drawerAction,
                        onOpenMy = {
                            if (mode == ShellMode.Wide) myModal = true else tab = MainTab.My
                        },
                        onOpenServerPicker = if (mode != ShellMode.Compact) {
                            { serverModal = true }
                        } else {
                            null
                        },
                        onShares = { navController.navigate("shares") },
                        usage = usage,
                        serverVersion = serverVersion,
                        clientUpdate = clientUpdate,
                        theme = theme,
                        onToggleTheme = {
                            viewModel.setTheme(if (theme == "light") "dark" else "light")
                        },
                        imageLoader = appImageLoader,
                        localDirectoryEnabled = localDirectoryEnabled,
                        onOpenLocalDirectory = ::openLocalDirectory,
                        localFilesViewModel = localFilesViewModel,
                        localRootActive = localRootActive,
                        onLocalRootActiveChange = { localRootActive = it },
                        audioController = audioController,
                    )
                    MainTab.My -> MyScreen(
                        state = session,
                        imageLoader = viewModel.imageLoader.collectAsStateWithLifecycle().value,
                        onLogout = viewModel::logout,
                        onRefresh = viewModel::refreshRoots,
                        onTransfers = { navController.navigate("transfers") },
                        onPhotoSync = { navController.navigate("photoSync") },
                        onFolderSync = { navController.navigate("folderSync") },
                        onShares = { navController.navigate("shares") },
                        usage = usage,
                        serverVersion = serverVersion,
                        clientUpdate = clientUpdate,
                        onLoadUsage = viewModel::loadUsage,
                        onLoadServerVersion = viewModel::loadServerVersion,
                        onLoadClientUpdate = { viewModel.loadClientUpdate() },
                        theme = theme,
                        onThemeChange = viewModel::setTheme,
                        language = language,
                        onLanguageChange = onLanguageChange,
                        showHidden = session.showHidden,
                        localDirectoryEnabled = localDirectoryEnabled,
                        onLocalDirectoryChange = viewModel::setLocalDirectoryEnabled,
                        onShowHiddenChange = onShowHiddenChange,
                        appLockEnabled = appLockEnabled,
                        onAppLockChange = viewModel::setAppLockEnabled,
                        onOpenDrawer = drawerAction,
                        onBack = if (mode == ShellMode.Landscape) {
                            { tab = MainTab.Browse }
                        } else {
                            null
                        },
                    )
                }
            }
            val bottomBars: @Composable () -> Unit = {
                if (!documentOpen || shellMode == ShellMode.Wide) {
                    Column(
                        modifier = if (shellMode != ShellMode.Compact) {
                            Modifier.navigationBarsPadding()
                        } else {
                            Modifier
                        },
                    ) {
                        AudioPlayerBar(
                            state = audioState,
                            onTogglePlay = audioController::togglePlayPause,
                            onNext = audioController::next,
                            onPrevious = audioController::previous,
                            onSeek = audioController::seekTo,
                            onExpand = { audioController.setExpanded(true) },
                            onCollapse = { audioController.setExpanded(false) },
                            onClose = audioController::stop,
                        )
                        transfers.firstOrNull {
                            it.status == TransferStatus.QUEUED || it.status == TransferStatus.RUNNING
                        }?.let { active ->
                            TransferPill(
                                name = active.name,
                                progress = active.progress,
                                onClick = { navController.navigate("transfers") },
                            )
                        }
                    }
                }
            }

                val mainContent: @Composable () -> Unit = {
                    Scaffold(
                        containerColor = documentBackdrop ?: MaterialTheme.colorScheme.background,
                        contentWindowInsets = if (shellMode == ShellMode.Wide) {
                            WindowInsets(0, 0, 0, 0)
                        } else {
                            ScaffoldDefaults.contentWindowInsets
                        },
                        snackbarHost = { SnackbarHost(snackbar) },
                        bottomBar = {
                            Column {
                                bottomBars()
                                if (shellMode == ShellMode.Compact && !documentOpen) {
                                    MainTabBar(
                                        selected = tab,
                                        onSelect = { tab = it },
                                    )
                                }
                            }
                        },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            AnimatedContent(
                                targetState = tab,
                                transitionSpec = {
                                    val direction =
                                        if (targetState.ordinal > initialState.ordinal) 1 else -1
                                    (slideInHorizontally(
                                        tween(200, easing = FastOutSlowInEasing),
                                    ) { direction * it / 12 } +
                                        fadeIn(tween(180, easing = FastOutSlowInEasing)))
                                        .togetherWith(
                                            slideOutHorizontally(
                                                tween(160, easing = FastOutSlowInEasing),
                                            ) { -direction * it / 24 } +
                                                fadeOut(tween(140, easing = FastOutSlowInEasing)),
                                        )
                                },
                                label = "main-tab",
                                modifier = Modifier.fillMaxSize(),
                            ) { currentTab ->
                                renderTab(
                                    if (shellMode == ShellMode.Wide) MainTab.Browse else currentTab,
                                    shellMode,
                                )
                            }
                        }
                    }
                }
                mainContent()

                if (shellMode == ShellMode.Wide && myModal) {
                    MyAccountModal(
                        state = session,
                        imageLoader = appImageLoader,
                        usage = usage,
                        serverVersion = serverVersion,
                        clientUpdate = clientUpdate,
                        theme = theme,
                        language = language,
                        onThemeChange = viewModel::setTheme,
                        onLanguageChange = onLanguageChange,
                        appLockEnabled = appLockEnabled,
                        onAppLockChange = viewModel::setAppLockEnabled,
                        showHidden = session.showHidden,
                        onShowHiddenChange = onShowHiddenChange,
                        localDirectoryEnabled = localDirectoryEnabled,
                        onLocalDirectoryChange = viewModel::setLocalDirectoryEnabled,
                        onClose = { myModal = false },
                        onLogout = viewModel::logout,
                        onRefresh = viewModel::refreshRoots,
                        onTransfers = { navController.navigate("transfers") },
                        onPhotoSync = { navController.navigate("photoSync") },
                        onFolderSync = { navController.navigate("folderSync") },
                        onShares = { navController.navigate("shares") },
                        onLoadUsage = viewModel::loadUsage,
                        onLoadServerVersion = viewModel::loadServerVersion,
                        onLoadClientUpdate = { viewModel.loadClientUpdate() },
                    )
                }
                if (shellMode != ShellMode.Compact && serverModal) {
                    TabletServerPickerModal(
                        state = session,
                        connection = connection,
                        onSelect = { id ->
                            serverModal = false
                            viewModel.connectProfile(id)
                        },
                        onAddServer = { navController.navigate("addServer") },
                        onEditServer = { id -> navController.navigate("editServer/$id") },
                        onRemoveServer = viewModel::removeProfile,
                        onReauth = { id ->
                            serverModal = false
                            navController.navigate("reauth/$id")
                        },
                        onMoveProfile = viewModel::moveProfile,
                        onLoadVersions = viewModel::refreshServerVersions,
                        onClose = { serverModal = false },
                    )
                }
        }
        composable(
            route = "search/{rootId}?path={path}",
            arguments = listOf(navArgument("path") { defaultValue = "" }),
        ) { entry ->
            val rootId = entry.arguments?.getString("rootId")?.toLongOrNull()?.takeIf { it >= 0 }
            val scopeAlias = rootId?.let { id -> session.roots.firstOrNull { it.id == id }?.alias }
            val scopePath = entry.arguments?.getString("path").orEmpty()
            SearchScreen(
                viewModel = searchViewModel,
                scopeRootId = rootId,
                scopeRootAlias = scopeAlias,
                scopePath = scopePath,
                rootAliases = session.roots.associate { it.id to it.alias },
                remoteRootIds = session.roots.filter { it.isRemote }.map { it.id }.toSet(),
                onBack = {
                    searchViewModel.reset()
                    navController.popBackStack()
                },
                imageLoader = appImageLoader,
                onOpenResult = { result ->
                    val active = session.active
                    val root = session.roots.firstOrNull { it.id == result.rootId }
                    if (active != null && root != null) {
                        if (result.isDir) {
                            filesViewModel.open(active, root, result.path)
                        } else {
                            val parent = result.path.substringBeforeLast('/', "")
                            filesViewModel.open(active, root, parent)
                            val target = result.toEntry()
                            when (target.kind) {
                                filehub.android.core.model.FileKind.Audio -> {
                                    filesViewModel.requestAudioPlay(target)
                                }
                                filehub.android.core.model.FileKind.Video -> {
                                    audioController.pauseForVideo()
                                    filesViewModel.showPreview(target, pinImages = true)
                                }
                                else -> filesViewModel.showPreview(target, pinImages = true)
                            }
                        }
                        tab = MainTab.Browse
                    }
                    searchViewModel.reset()
                    navController.popBackStack()
                },
            )
        }
        composable("shares") {
            SharesScreen(
                viewModel = shareViewModel,
                faviconUrl = session.active?.iconUrl,
                onBack = { navController.popBackStack() },
            )
        }
        composable("publicShare/{base}/{token}") { entry ->
            val base = entry.arguments?.getString("base")
            val token = entry.arguments?.getString("token")
            if (base != null && token != null) {
                val publicViewModel: PublicShareViewModel = viewModel(
                    factory = PublicShareViewModel.factory(
                        LocalContext.current.applicationContext as android.app.Application,
                        PublicLink(base, token),
                    ),
                )
                PublicShareScreen(
                    viewModel = publicViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
        }
        composable("localFiles") {
            LocalFilesScreen(
                viewModel = localFilesViewModel,
                session = session,
                directoryPicker = directoryPickerViewModel,
                audioController = audioController,
                onPauseAudio = audioController::pauseForVideo,
                onResumeAudio = audioController::resumeAfterVideo,
                onRequestLocalPermission = ::openLocalDirectory,
                onBack = { navController.popBackStack() },
            )
        }
        composable("folderSync") {
            FolderSyncListScreen(
                viewModel = folderSyncListViewModel,
                session = session,
                onBack = { navController.popBackStack() },
                onOpenTask = { taskId ->
                    navController.navigate("folderSync/$taskId")
                },
                onNewTask = {
                    navController.navigate("folderSync/${UUID.randomUUID()}")
                },
            )
        }
        composable(
            route = "folderSync/{taskId}",
            arguments = listOf(navArgument("taskId") { type = androidx.navigation.NavType.StringType }),
        ) { entry ->
            val taskId = entry.arguments?.getString("taskId") ?: return@composable
            val model: FolderSyncViewModel = viewModel(
                key = "folderSync-$taskId",
                factory = FolderSyncViewModel.factory(application, taskId),
            )
            FolderSyncScreen(
                viewModel = model,
                remoteFolderPicker = directoryPickerViewModel,
                session = session,
                onBack = { navController.popBackStack() },
                onOpenConflicts = { navController.navigate("folderConflicts/$taskId") },
            )
        }
        composable(
            route = "folderConflicts/{taskId}",
            arguments = listOf(navArgument("taskId") { type = androidx.navigation.NavType.StringType }),
        ) { entry ->
            val taskId = entry.arguments?.getString("taskId") ?: return@composable
            val model: FolderSyncViewModel = viewModel(
                key = "folderSync-$taskId",
                factory = FolderSyncViewModel.factory(application, taskId),
            )
            FolderConflictsScreen(
                viewModel = model,
                onBack = { navController.popBackStack() },
            )
        }
        composable("photoSync") {
            PhotoSyncScreen(
                viewModel = photoSyncViewModel,
                folderPicker = directoryPickerViewModel,
                session = session,
                onBack = { navController.popBackStack() },
            )
        }
        composable("transfers") {
            TransfersScreen(
                viewModel = transferViewModel,
                onBack = { navController.popBackStack() },
            )
        }
        composable("editServer/{id}") { entry ->
            val id = entry.arguments?.getString("id")
            if (id != null) {
                ServerEditScreen(
                    session = session,
                    profileId = id,
                    onSave = { name, addresses ->
                        viewModel.updateProfile(id, name, addresses)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() },
                )
            }
        }
        composable("addServer") {
            AddServerScreen(
                viewModel = viewModel,
                onBack = {
                    viewModel.resetLogin()
                    navController.popBackStack()
                },
                onDone = {
                    viewModel.resetLogin()
                    tab = MainTab.Browse
                    navController.popBackStack()
                },
            )
        }
        composable("reauth/{id}") { entry ->
            val id = entry.arguments?.getString("id")
            val profile = session.profiles.firstOrNull { it.id == id }
            if (profile != null) {
                AddServerScreen(
                    viewModel = viewModel,
                    existing = profile,
                    onBack = {
                        viewModel.resetLogin()
                        navController.popBackStack()
                    },
                    onDone = {
                        viewModel.resetLogin()
                        tab = MainTab.Browse
                        navController.popBackStack()
                    },
                )
            }
        }
    }
}

@Composable
private fun MainTabBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(58.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEach { item ->
                val active = selected == item
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = active,
                            role = Role.Tab,
                            onClick = { onSelect(item) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 28.dp)
                            .background(
                                color = if (active) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    androidx.compose.ui.graphics.Color.Transparent
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = if (active) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

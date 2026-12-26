package filehub.android.ui

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.compose.AsyncImage
import filehub.android.BuildConfig
import filehub.android.R
import filehub.android.data.SessionState
import kotlin.math.roundToInt

@Composable
fun MyScreen(
    state: SessionState,
    imageLoader: ImageLoader?,
    onLogout: () -> Unit,
    onRefresh: () -> Unit,
    onTransfers: () -> Unit,
    onPhotoSync: () -> Unit,
    onFolderSync: () -> Unit,
    onShares: () -> Unit,
    usage: UsageUiState,
    serverVersion: filehub.android.data.api.VersionDto?,
    clientUpdate: ClientUpdateUiState,
    onLoadUsage: () -> Unit,
    onLoadServerVersion: () -> Unit,
    onLoadClientUpdate: () -> Unit,
    theme: String,
    onThemeChange: (String) -> Unit,
    language: String,
    onLanguageChange: (String) -> Unit,
    showHidden: Boolean = false,
    onShowHiddenChange: (Boolean) -> Unit = {},
    localDirectoryEnabled: Boolean = false,
    onLocalDirectoryChange: (Boolean) -> Unit = {},
    appLockEnabled: Boolean? = null,
    onAppLockChange: (Boolean) -> Unit = {},
    onOpenDrawer: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    showQuota: Boolean = true,
    showVersion: Boolean = true,
) {
    val profile = state.active
    val context = LocalContext.current
    val avatarUrl = profile?.let(::profileAvatarUrl)

    LaunchedEffect(profile?.id) {
        if (profile != null) {
            onLoadUsage()
            onLoadServerVersion()
            onLoadClientUpdate()
        }
    }

    if (profile == null) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.my_version_format, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        if (state.loading) R.string.server_loading else R.string.browse_no_server_body,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            onBack?.let { back ->
                IconButton(
                    onClick = back,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                    )
                }
            } ?: onOpenDrawer?.let { open ->
                IconButton(
                    onClick = open,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                ) {
                    Icon(
                        Icons.Filled.Menu,
                        contentDescription = stringResource(R.string.nav_menu),
                    )
                }
            }
        }
        return
    }

    var showServerDetails by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                } else {
                    onOpenDrawer?.let { open ->
                        IconButton(onClick = open) {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = stringResource(R.string.nav_menu),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.my_account),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                )
                IconButton(onClick = onRefresh) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.common_refresh),
                    )
                }
                onClose?.let { close ->
                    IconButton(onClick = close) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.common_close),
                        )
                    }
                }
            }

            AccountSummaryCard(
                profile = profile,
                avatarUrl = avatarUrl,
                imageLoader = imageLoader,
                usage = usage,
                showQuota = showQuota,
                onOpenDetails = { showServerDetails = true },
            )

            if (state.needsLogin) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.servers_needs_login),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            SectionLabel(stringResource(R.string.my_quick_actions))
            QuickActions(
                onTransfers = onTransfers,
                onPhotoSync = onPhotoSync,
                onFolderSync = onFolderSync,
                onShares = onShares,
            )

            SectionLabel(stringResource(R.string.my_settings))
            SettingsCard(
                theme = theme,
                onThemeChange = onThemeChange,
                language = language,
                onLanguageChange = onLanguageChange,
                showHidden = showHidden,
                onShowHiddenChange = onShowHiddenChange,
                localDirectoryEnabled = localDirectoryEnabled,
                onLocalDirectoryChange = onLocalDirectoryChange,
                appLockEnabled = appLockEnabled,
                onAppLockChange = onAppLockChange,
                serverVersion = serverVersion,
                clientUpdate = clientUpdate,
                showVersion = showVersion,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Button(
                    onClick = onLogout,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.my_logout))
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (showServerDetails) {
        ServerDetailsDialog(
            profile = profile,
            onDismiss = { showServerDetails = false },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
    )
}

@Composable
private fun AccountSummaryCard(
    profile: filehub.android.core.model.ServerProfile,
    avatarUrl: String?,
    imageLoader: ImageLoader?,
    usage: UsageUiState,
    showQuota: Boolean,
    onOpenDetails: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = profile.username.take(1).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    if (avatarUrl != null && imageLoader != null) {
                        AsyncImage(
                            model = avatarImageRequest(context, profile, avatarUrl),
                            imageLoader = imageLoader,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape),
                        )
                    }
                }
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.username,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showQuota) {
                    Spacer(Modifier.size(8.dp))
                    QuotaRing(usage)
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onOpenDetails)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = profile.baseUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = tokenValidityText(profile.tokenExpiresAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ServerDetailsDialog(
    profile: filehub.android.core.model.ServerProfile,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.my_server)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoRow(stringResource(R.string.my_server), profile.baseUrl)
                InfoRow(
                    stringResource(R.string.my_token_expiry),
                    tokenValidityText(profile.tokenExpiresAt),
                )
                Text(
                    text = stringResource(R.string.my_token_expiry_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.my_security_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.file_close))
            }
        },
    )
}

private data class QuickActionItem(
    val title: String,
    val description: String,
    val iconRes: Int,
    val onClick: () -> Unit,
)

@Composable
private fun QuickActions(
    onTransfers: () -> Unit,
    onPhotoSync: () -> Unit,
    onFolderSync: () -> Unit,
    onShares: () -> Unit,
) {
    val items = listOf(
        QuickActionItem(
            title = stringResource(R.string.my_transfers),
            description = stringResource(R.string.my_action_transfers_desc),
            iconRes = R.drawable.ic_transfer,
            onClick = onTransfers,
        ),
        QuickActionItem(
            title = stringResource(R.string.photo_sync_screen),
            description = stringResource(R.string.my_action_photo_sync_desc),
            iconRes = R.drawable.ic_file_image,
            onClick = onPhotoSync,
        ),
        QuickActionItem(
            title = stringResource(R.string.folder_sync_screen),
            description = stringResource(R.string.my_action_folder_sync_desc),
            iconRes = R.drawable.ic_file_folder,
            onClick = onFolderSync,
        ),
        QuickActionItem(
            title = stringResource(R.string.shares_title),
            description = stringResource(R.string.my_action_shares_desc),
            iconRes = R.drawable.ic_globe,
            onClick = onShares,
        ),
    )
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= 520.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items.forEach { item ->
                    QuickActionCard(item, Modifier.weight(1f))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { item ->
                            QuickActionCard(item, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    item: QuickActionItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 78.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = item.onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(item.iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    theme: String,
    onThemeChange: (String) -> Unit,
    language: String,
    onLanguageChange: (String) -> Unit,
    showHidden: Boolean,
    onShowHiddenChange: (Boolean) -> Unit,
    localDirectoryEnabled: Boolean,
    onLocalDirectoryChange: (Boolean) -> Unit,
    appLockEnabled: Boolean?,
    onAppLockChange: (Boolean) -> Unit,
    serverVersion: filehub.android.data.api.VersionDto?,
    clientUpdate: ClientUpdateUiState,
    showVersion: Boolean,
) {
    var languageMenu by remember { mutableStateOf(false) }
    var themeMenu by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column {
            SettingsDropdownRow(
                label = stringResource(R.string.language),
                value = languageLabel(language),
                expanded = languageMenu,
                onExpandedChange = { languageMenu = it },
                items = listOf("system", "zh", "en").map { value ->
                    languageLabel(value) to {
                        onLanguageChange(value)
                        languageMenu = false
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsDropdownRow(
                label = stringResource(R.string.theme),
                value = themeLabel(theme),
                expanded = themeMenu,
                onExpandedChange = { themeMenu = it },
                items = listOf("system", "light", "dark").map { value ->
                    themeLabel(value) to {
                        onThemeChange(value)
                        themeMenu = false
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchSettingRow(
                label = stringResource(R.string.show_hidden_files),
                checked = showHidden,
                onCheckedChange = onShowHiddenChange,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchSettingRow(
                label = stringResource(R.string.local_storage_enable),
                checked = localDirectoryEnabled,
                onCheckedChange = onLocalDirectoryChange,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AppLockSettingRow(
                enabled = appLockEnabled,
                onEnabledChange = onAppLockChange,
            )
            if (showVersion) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                VersionSettingsRow(
                    serverVersion = serverVersion,
                    clientUpdate = clientUpdate,
                )
            }
        }
    }
}

@Composable
private fun SettingsDropdownRow(
    label: String,
    value: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<Pair<String, () -> Unit>>,
) {
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(role = Role.Button) { onExpandedChange(true) }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(4.dp))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            items.forEach { (labelText, onClick) ->
                DropdownMenuItem(
                    text = { Text(labelText) },
                    onClick = onClick,
                )
            }
        }
    }
}

@Composable
private fun SwitchSettingRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    supporting: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            if (supporting != null) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        AppSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun AppLockSettingRow(
    enabled: Boolean?,
    onEnabledChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findAppLockActivity() }
    val available = remember(context) { canUseAppLock(context) }
    val enableTitle = stringResource(R.string.app_lock_enable_title)
    val disableTitle = stringResource(R.string.app_lock_disable_title)
    val promptSubtitle = stringResource(R.string.app_lock_prompt_subtitle)
    val failed = stringResource(R.string.app_lock_failed)
    SwitchSettingRow(
        label = stringResource(R.string.app_lock),
        checked = enabled == true,
        onCheckedChange = { checked ->
            val host = activity
            if (host == null) {
                Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
                return@SwitchSettingRow
            }
            promptAppLock(
                activity = host,
                title = if (checked) enableTitle else disableTitle,
                subtitle = promptSubtitle,
                onSuccess = { onEnabledChange(checked) },
                onFailure = {
                    Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
                },
            )
        },
        enabled = available && enabled != null,
        supporting = if (available) null else stringResource(R.string.app_lock_unavailable),
    )
}

@Composable
private fun VersionSettingsRow(
    serverVersion: filehub.android.data.api.VersionDto?,
    clientUpdate: ClientUpdateUiState,
) {
    val context = LocalContext.current
    val release = clientUpdate.release
    val releaseVersion = release?.version
    val serverLatest = serverVersion?.latest
    val clientNewer = release != null &&
        filehub.android.data.ClientUpdateChecker.isNewer(release.version, BuildConfig.VERSION_NAME)
    val serverNewer = serverVersion?.let {
        it.checkEnabled && it.updateAvailable && !it.latest.isNullOrBlank()
    } == true
    var showDetails by remember { mutableStateOf(false) }
    var updateIsClient by remember { mutableStateOf<Boolean?>(null) }

    fun open(url: String) {
        runCatching {
            context.startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    url.toUri(),
                ),
            )
        }
    }

    val updateChip = when {
        clientNewer -> stringResource(R.string.version_new, releaseVersion.orEmpty())
        serverNewer -> stringResource(R.string.version_new, serverLatest.orEmpty())
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button) { showDetails = true }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.version_title),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (updateChip != null) {
            Text(
                text = updateChip,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = BuildConfig.VERSION_NAME,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(4.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }

    if (showDetails) {
        val currentUpdate = updateIsClient
        if (currentUpdate != null) {
            val current = BuildConfig.VERSION_NAME
            val latest = if (currentUpdate) release?.version.orEmpty() else serverVersion?.latest.orEmpty()
            AlertDialog(
                onDismissRequest = { updateIsClient = null },
                title = {
                    Text(
                        stringResource(
                            if (currentUpdate) {
                                R.string.client_update_title
                            } else {
                                R.string.server_update_title
                            },
                        ),
                    )
                },
                text = { Text(stringResource(R.string.client_update_body, current, latest)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (currentUpdate) {
                                release?.url?.let(::open)
                            } else {
                                open("https://github.com/Llesue/filehub/releases/latest")
                            }
                            updateIsClient = null
                            showDetails = false
                        },
                    ) {
                        Text(
                            stringResource(
                                if (currentUpdate) {
                                    R.string.open_download_page
                                } else {
                                    R.string.open_release_page
                                },
                            ),
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updateIsClient = null }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { showDetails = false },
                title = { Text(stringResource(R.string.version_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        VersionRow(
                            label = stringResource(R.string.client_version),
                            value = BuildConfig.VERSION_NAME,
                            chip = if (clientNewer) {
                                stringResource(R.string.version_new, releaseVersion.orEmpty())
                            } else {
                                null
                            },
                            onChipClick = {
                                updateIsClient = true
                            },
                        )
                        VersionRow(
                            label = stringResource(R.string.server_version),
                            value = serverVersion?.version ?: "—",
                            chip = if (serverNewer) {
                                stringResource(
                                    R.string.version_new,
                                    serverLatest.orEmpty(),
                                )
                            } else {
                                null
                            },
                            onChipClick = {
                                updateIsClient = false
                            },
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showDetails = false }) {
                        Text(stringResource(R.string.file_close))
                    }
                },
            )
        }
    }
}

@Composable
private fun QuotaRing(usage: UsageUiState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val data = usage.usage
    val used = data?.usedBytes
    val quota = data?.quotaBytes
    val fraction = if (used != null && quota != null && quota > 0) {
        (used.toFloat() / quota).coerceIn(0f, 1f)
    } else {
        null
    }
    val color = if (fraction != null && fraction >= 0.9f) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val track = MaterialTheme.colorScheme.outlineVariant
    val percent = if (fraction != null) {
        "${(fraction * 100).roundToInt()}%"
    } else if (data == null) {
        "…"
    } else {
        "∞"
    }
    val detail = if (used != null) {
        val usedText = Formatter.formatShortFileSize(context, used)
        val quotaText = if (quota != null && quota > 0) {
            Formatter.formatShortFileSize(context, quota)
        } else {
            stringResource(R.string.usage_unlimited)
        }
        "$usedText / $quotaText"
    } else {
        null
    }
    val description = if (fraction != null && detail != null) {
        stringResource(R.string.usage_ring_description, (fraction * 100).roundToInt(), detail)
    } else {
        stringResource(R.string.usage_title)
    }
    Column(
        modifier = Modifier.semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(38.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 3.dp.toPx()
                drawCircle(color = track, style = Stroke(width = stroke))
                if (fraction != null) {
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = fraction * 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = percent,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun VersionRow(
    label: String,
    value: String,
    chip: String? = null,
    onChipClick: (() -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
        if (chip != null) {
            Spacer(Modifier.size(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clickable { onChipClick?.invoke() },
            ) {
                Text(
                    text = chip,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun languageLabel(value: String): String = when (value) {
    "zh" -> stringResource(R.string.language_zh)
    "en" -> stringResource(R.string.language_en)
    else -> stringResource(R.string.language_system)
}

@Composable
private fun themeLabel(value: String): String = when (value) {
    "light" -> stringResource(R.string.theme_light)
    "dark" -> stringResource(R.string.theme_dark)
    else -> stringResource(R.string.theme_system)
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (value.isNotBlank()) {
            Text(text = value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

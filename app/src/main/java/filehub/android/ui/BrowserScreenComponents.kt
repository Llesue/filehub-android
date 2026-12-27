package filehub.android.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import filehub.android.R
import filehub.android.core.model.BrowserViewMode
import filehub.android.core.model.FileKind
import filehub.android.core.model.FileSort
import filehub.android.core.model.SortOrder

internal const val MIN_REFRESH_VISIBLE_MS = 450L

/**
 * Shared browser visuals used by both remote and local directories. Layout,
 * theme colors, thumbnails, list/grid containers and header chrome live here
 * so a fix applies to every root and every shell at once.
 */

@Composable
internal fun BrowserPageSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        content()
    }
}

@Composable
internal fun BrowserThumb(
    kind: FileKind,
    modifier: Modifier = Modifier,
    iconSize: Dp = 28.dp,
    corner: Dp = 10.dp,
    badgeSize: Dp = 22.dp,
    showPlayBadge: Boolean = false,
    imageModel: Any? = null,
    imageLoader: ImageLoader? = null,
    bitmap: Bitmap? = null,
    selected: Boolean = false,
    showCheckbox: Boolean = false,
    onCheckboxToggle: (() -> Unit)? = null,
) {
    var thumbFailed by remember(imageModel) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(fileIconRes(kind)),
            contentDescription = null,
            tint = fileIconColor(kind),
            modifier = Modifier.size(iconSize),
        )
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (imageModel != null && !thumbFailed) {
            if (imageLoader != null) {
                AsyncImage(
                    model = imageModel,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { thumbFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AsyncImage(
                    model = imageModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { thumbFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (kind == FileKind.Video && showPlayBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .size(badgeSize)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(badgeSize * 0.55f),
                )
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            )
        }
        if (showCheckbox) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                    )
                    .border(
                        1.dp,
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        RoundedCornerShape(3.dp),
                    )
                    .clickable(enabled = onCheckboxToggle != null) {
                        onCheckboxToggle?.invoke()
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.surface),
                    )
                }
            }
        } else if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
internal fun BrowserItemRow(
    name: String,
    details: String,
    kind: FileKind,
    selected: Boolean,
    selectionMode: Boolean,
    onEntry: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    card: Boolean = false,
    imageModel: Any? = null,
    imageLoader: ImageLoader? = null,
    bitmap: Bitmap? = null,
    accessLabel: String? = null,
    dimmed: Boolean = false,
    selectOnClick: Boolean = true,
    onLongPress: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    contextMenuExpanded: Boolean = false,
    onDismissContextMenu: () -> Unit = {},
    contextMenu: (@Composable () -> Unit)? = null,
) {
    val row: @Composable () -> Unit = {
        BrowserFileRow(
            name = name,
            details = details,
            selected = selected,
            selectionMode = selectionMode,
            selectOnClick = selectOnClick,
            dimmed = dimmed,
            accessLabel = accessLabel,
            minHeight = if (card) 76.dp else 60.dp,
            horizontalPadding = 16.dp,
            verticalPadding = if (card) 8.dp else 6.dp,
            onEntry = onEntry,
            onToggle = onToggle,
            onLongPress = onLongPress,
            trailing = if (onMore != null) {
                {
                    IconButton(
                        onClick = onMore,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.file_more),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                null
            },
            leading = {
                BrowserThumb(
                    kind = kind,
                    imageModel = imageModel,
                    imageLoader = imageLoader,
                    bitmap = bitmap,
                    selected = selected,
                    showCheckbox = card,
                    onCheckboxToggle = if (card) onToggle else null,
                    iconSize = if (card) 32.dp else 28.dp,
                    modifier = Modifier.size(if (card) 56.dp else 48.dp),
                )
            },
        )
    }
    Box(modifier = modifier.fillMaxWidth()) {
        if (card) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                ),
            ) {
                row()
            }
        } else {
            row()
        }
        if (contextMenu != null) {
            DropdownMenu(
                expanded = contextMenuExpanded,
                onDismissRequest = onDismissContextMenu,
                modifier = Modifier.width(228.dp),
            ) {
                contextMenu()
            }
        }
    }
}

@Composable
internal fun BrowserItemGridCard(
    name: String,
    meta: String,
    kind: FileKind,
    selected: Boolean,
    onEntry: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    accessLabel: String? = null,
    contentDescription: String? = null,
    imageModel: Any? = null,
    imageLoader: ImageLoader? = null,
    bitmap: Bitmap? = null,
    dimmed: Boolean = false,
) {
    BrowserFileGridCard(
        name = name,
        meta = meta,
        selected = selected,
        accessLabel = accessLabel,
        contentDescription = contentDescription,
        dimmed = dimmed,
        onEntry = onEntry,
        onToggle = onToggle,
        modifier = modifier,
        leading = {
            BrowserThumb(
                kind = kind,
                imageModel = imageModel,
                imageLoader = imageLoader,
                bitmap = bitmap,
                selected = selected,
                iconSize = 48.dp,
                corner = 8.dp,
                badgeSize = 28.dp,
                showPlayBadge = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f),
            )
        },
    )
}

@Composable
internal fun BrowserList(
    state: LazyListState,
    compact: Boolean,
    card: Boolean,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = if (card) 8.dp else 0.dp,
            end = if (card) 8.dp else 0.dp,
            top = 4.dp,
            bottom = if (compact) 96.dp else 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
internal fun BrowserGrid(
    state: LazyGridState,
    compact: Boolean,
    columnMode: Boolean,
    modifier: Modifier = Modifier,
    content: LazyGridScope.() -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = browserGridColumns(maxWidth.value, columnMode)
        LazyVerticalGrid(
            state = state,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 8.dp,
                end = 8.dp,
                top = 4.dp,
                bottom = if (compact) 96.dp else 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
internal fun BrowserCompactHeader(
    selectionMode: Boolean,
    selectedCount: Int,
    onCloseSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onBack: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    titleTrailing: (@Composable () -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    titleMenu: (@Composable () -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    view: BrowserViewMode,
    onToggleView: () -> Unit,
    sort: FileSort,
    order: SortOrder,
    sortRemote: Boolean,
    onSort: (FileSort) -> Unit,
    onRefresh: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            BrowserSelectionHeader(
                count = selectedCount,
                onClose = onCloseSelection,
                onSelectAll = onSelectAll,
            )
        } else {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.common_back),
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (onTitleClick != null) {
                                Modifier.clickable(onClick = onTitleClick)
                            } else {
                                Modifier
                            },
                        )
                        .padding(end = if (titleTrailing != null) 4.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    leadingIcon?.invoke()
                    if (leadingIcon != null) Spacer(Modifier.size(6.dp))
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (titleTrailing != null) {
                                Spacer(Modifier.size(4.dp))
                                titleTrailing()
                            }
                        }
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                titleMenu?.invoke()
            }
            onSearch?.let { search ->
                IconButton(onClick = search) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = stringResource(R.string.search_title),
                    )
                }
            }
            IconButton(onClick = onToggleView) {
                Icon(
                    painter = painterResource(
                        if (view == BrowserViewMode.List) {
                            R.drawable.ic_view_grid
                        } else {
                            R.drawable.ic_view_list
                        },
                    ),
                    contentDescription = stringResource(
                        if (view == BrowserViewMode.List) {
                            R.string.file_view_grid
                        } else {
                            R.string.file_view_list
                        },
                    ),
                )
            }
            SortChip(
                sort = sort,
                order = order,
                remote = sortRemote,
                onSort = onSort,
            )
            onRefresh?.let { refresh ->
                IconButton(onClick = refresh) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.common_refresh),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BrowserSearchResultCard(
    name: String,
    subtitle: String,
    meta: String?,
    kind: FileKind,
    selected: Boolean,
    selectionMode: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageModel: Any? = null,
    imageLoader: ImageLoader? = null,
    bitmap: Bitmap? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = { if (selectionMode || selected) onToggle() else onClick() },
                onLongClick = onToggle,
            ),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrowserThumb(
                kind = kind,
                imageModel = imageModel,
                imageLoader = imageLoader,
                bitmap = bitmap,
                modifier = Modifier.size(44.dp),
                corner = 10.dp,
                iconSize = 24.dp,
            )
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                FileNameText(
                    name = name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!meta.isNullOrBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BrowserContextAction(
    text: String,
    color: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = text, color = color) },
        onClick = onClick,
        modifier = Modifier.height(38.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 14.dp,
            vertical = 0.dp,
        ),
    )
}

@Composable
internal fun BrowserEmptyState(
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_file_folder),
            contentDescription = null,
            tint = fileIconColor(FileKind.Folder),
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.file_empty_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.file_empty_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onAction != null) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onAction) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.file_empty_action))
            }
        }
    }
}

@Composable
internal fun BrowserSkeleton(view: BrowserViewMode, modifier: Modifier = Modifier) {
    if (view == BrowserViewMode.Grid) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(List(10) { it }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(10.dp),
                        ),
                )
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(7) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(10.dp),
                            ),
                    )
                    Spacer(Modifier.size(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(12.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(4.dp),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.3f)
                                .height(10.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(4.dp),
                                ),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserPullRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        content()
    }
}

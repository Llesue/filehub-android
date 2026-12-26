package filehub.android.ui
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.text.format.Formatter
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.view.View
import android.view.ViewConfiguration
import android.view.MotionEvent
import kotlin.math.abs
import android.text.method.ScrollingMovementMethod
import android.widget.TextView
import android.widget.Toast
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import io.noties.markwon.Markwon
import filehub.android.ui.theme.FileHubDangerDark
import filehub.android.ui.theme.FileHubLightboxCenter
import filehub.android.ui.theme.FileHubLightboxEdge
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import filehub.android.R
import filehub.android.core.model.FileEntry
import filehub.android.core.model.FileKind
import filehub.android.core.model.ImageCrop
import filehub.android.core.model.MarkdownLinkTarget
import filehub.android.core.model.resolveMarkdownLink
import filehub.android.core.model.toggleMarkdownTaskItem
import filehub.android.data.api.DeleteItemDto
import filehub.android.data.api.ImageInfoDto
import filehub.android.data.api.DeletePreviewDto
import filehub.android.data.api.TextFileDto

@Composable
fun TextInputDialog(
    title: String,
    initialValue: String = "",
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(stringResource(R.string.dialog_name_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = clearFocusOnDone {
                    val trimmed = value.trim()
                    if (trimmed.isNotBlank()) onConfirm(trimmed)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = value.isNotBlank(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
fun DeleteConfirmDialog(
    preview: DeletePreviewDto,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit,
) {
    var code by remember(preview.token) { mutableStateOf("") }
    val context = LocalContext.current
    val totalBytes = preview.items.sumOf { it.size }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    if (preview.requiresCode) {
        LaunchedEffect(preview.token) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = {
            Column {
                Text(
                    text = stringResource(R.string.delete_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(
                        R.string.delete_body,
                        preview.items.size,
                        Formatter.formatShortFileSize(context, totalBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(preview.items, key = { it.relative }) { item ->
                        DeleteItemRow(item = item)
                    }
                }
                if (preview.requiresCode) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.delete_code_prompt),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { value ->
                            code = value.filter(Char::isDigit).take(4)
                        },
                        placeholder = {
                            Text(
                                text = preview.confirmCode,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 4.sp,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = clearFocusOnDone(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(if (preview.requiresCode) code else null) },
                enabled = !loading && (!preview.requiresCode || code.length == 4),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(R.string.delete_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !loading) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun DeleteItemRow(item: DeleteItemDto) {
    val name = item.relative.substringAfterLast('/')
    Text(
        text = name,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

@Composable
fun ShareCreateDialog(
    entryName: String,
    collection: Boolean = false,
    remote: Boolean = false,
    readOnlyLocked: Boolean = false,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onCreate: (password: String?, expiresAt: Long?, readOnly: Boolean) -> Unit,
) {
    var readOnly by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var expiryDays by remember { mutableStateOf<Int?>(7) }
    var expiryMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.share_create)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FileNameText(entryName, style = MaterialTheme.typography.bodyMedium)
                if (remote) {
                    Text(
                        text = stringResource(R.string.share_remote_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!collection) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.share_read_only),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        AppSwitch(
                            checked = readOnly,
                            onCheckedChange = { readOnly = it },
                            enabled = !readOnlyLocked,
                        )
                    }
                    if (readOnlyLocked) {
                        Text(
                            text = stringResource(R.string.share_remote_read_only_locked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.share_password_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = clearFocusOnDone(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Box {
                    TextButton(onClick = { expiryMenu = true }) {
                        Text(
                            stringResource(R.string.share_expiry) + ": " + expiryLabel(expiryDays),
                        )
                    }
                    DropdownMenu(expanded = expiryMenu, onDismissRequest = { expiryMenu = false }) {
                        listOf(1, 7, 30, null).forEach { days ->
                            DropdownMenuItem(
                                text = { Text(expiryLabel(days)) },
                                onClick = {
                                    expiryDays = days
                                    expiryMenu = false
                                },
                            )
                        }
                    }
                }
                if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val expiresAt = expiryDays?.let {
                        System.currentTimeMillis() / 1000 + it * 86_400L
                    }
                    onCreate(password.takeIf { it.isNotBlank() }, expiresAt, readOnly)
                },
                enabled = !loading,
            ) {
                Text(stringResource(R.string.share_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun expiryLabel(days: Int?): String = when (days) {
    1 -> stringResource(R.string.share_expiry_1d)
    7 -> stringResource(R.string.share_expiry_7d)
    30 -> stringResource(R.string.share_expiry_30d)
    else -> stringResource(R.string.share_expiry_never)
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PreviewDialog(
    entry: FileEntry,
    imageEntries: List<FileEntry>,
    videoEntries: List<FileEntry> = emptyList(),
    session: Long,
    imageLoader: ImageLoader?,
    imageUrlFor: (FileEntry) -> String?,
    thumbnailUrlFor: (FileEntry) -> String?,
    downloadUrlFor: (FileEntry) -> String?,
    imageInfo: ImageInfoDto? = null,
    cropUrlFor: ((FileEntry, ImageCrop) -> String?)? = null,
    text: TextFileDto?,
    pdfFile: File?,
    loading: Boolean,
    mediaReady: Int,
    error: String?,
    previewAsText: Boolean,
    pdfFullWidth: Boolean = false,
    tabletMode: Boolean = false,
    encoding: String?,
    markdownImages: MarkdownImageContext? = null,
    playerFactory: () -> ExoPlayer?,
    onPageChanged: (FileEntry) -> Unit,
    onLongPress: () -> Unit,
    onEdit: (() -> Unit)?,
    onReloadEncoding: (String?) -> Unit,
    onRetryText: () -> Unit,
    onDownload: () -> Unit,
    onShare: (() -> Unit)?,
    onDetails: () -> Unit,
    canRotate: Boolean = false,
    onRotateLeft: () -> Unit = {},
    onRotateRight: () -> Unit = {},
    canDelete: Boolean = false,
    onDelete: () -> Unit = {},
    onVideoEnded: () -> Unit,
    onClose: () -> Unit,
    onOpenLink: ((MarkdownLinkTarget) -> Unit)? = null,
) {
    val isMedia = entry.kind == FileKind.Image ||
        entry.kind == FileKind.Video ||
        entry.kind == FileKind.Audio ||
        entry.kind == FileKind.Pdf
    val overlayBar = entry.kind == FileKind.Image ||
        entry.kind == FileKind.Video ||
        entry.kind == FileKind.Audio
    val lightboxBackdrop = usesLightboxBackdrop(tabletMode, Build.VERSION.SDK_INT)
    val background = if (isMedia) Color.Black else MaterialTheme.colorScheme.background
    val contentColor = if (isMedia) Color.White else MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val activity = remember(context) { context.findActivity() }
    val originalOrientation = remember(activity) { activity?.requestedOrientation }
    var controlsVisible by remember(entry.name, entry.modified) {
        mutableStateOf(entry.kind != FileKind.Video)
    }
    var imageFullscreen by remember(entry.name, entry.modified) {
        mutableStateOf(entry.kind == FileKind.Image)
    }
    var zoomed by remember { mutableStateOf(false) }
    var showOriginal by remember(session) { mutableStateOf(false) }
    var originalError by remember(session) { mutableStateOf(false) }
    var pdfHeaderVisible by remember(entry.name, entry.modified) { mutableStateOf(true) }

    val pages = if (entry.kind == FileKind.Image) {
        imageEntries.ifEmpty { listOf(entry) }
    } else {
        listOf(entry)
    }
    val initialPage = pages.indexOfFirst {
        it.name == entry.name && it.modified == entry.modified
    }.coerceAtLeast(0)
    val pagerState = key(session) {
        rememberPagerState(initialPage = initialPage, pageCount = { pages.size })
    }
    val currentEntry = pages.getOrElse(pagerState.currentPage) { entry }
    val showOriginalControl = !isAnimatedPreview(currentEntry) &&
        !supportsHighResCrop(currentEntry, imageInfo)

    LaunchedEffect(showOriginalControl) {
        if (!showOriginalControl) showOriginal = false
    }

    LaunchedEffect(pages.size) {
        if (pagerState.currentPage > pages.lastIndex) {
            pagerState.scrollToPage(pages.lastIndex.coerceAtLeast(0))
        }
    }

    LaunchedEffect(currentEntry.name, currentEntry.modified) {
        showOriginal = false
        originalError = false
    }

    LaunchedEffect(originalError) {
        if (originalError) {
            delay(2500)
            originalError = false
        }
    }

    LaunchedEffect(pages) {
        val index = pages.indexOfFirst {
            it.name == entry.name && it.modified == entry.modified
        }
        if (index >= 0 && pagerState.currentPage != index) {
            pagerState.scrollToPage(index)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        zoomed = false
        val page = pages.getOrNull(pagerState.currentPage)
        if (entry.kind == FileKind.Image && page != null && page != entry) {
            onPageChanged(page)
        }
    }

    DisposableEffect(activity) {
        onDispose {
            if (activity != null && originalOrientation != null) {
                activity.requestedOrientation = originalOrientation
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val dialogView = LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        val insetsController = (dialogWindow ?: activity?.window)?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).also { controller ->
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        val hideStatusBar = when (entry.kind) {
            FileKind.Image -> imageFullscreen
            FileKind.Video -> !controlsVisible
            FileKind.Pdf -> pdfFullWidth || !pdfHeaderVisible
            else -> false
        }
        LaunchedEffect(entry.kind, hideStatusBar, insetsController) {
            if (insetsController != null && (
                    entry.kind == FileKind.Image ||
                        entry.kind == FileKind.Video ||
                        entry.kind == FileKind.Pdf
                    )
            ) {
                if (hideStatusBar) {
                    insetsController.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    insetsController.show(WindowInsetsCompat.Type.statusBars())
                }
            }
        }
        DisposableEffect(insetsController) {
            onDispose {
                insetsController?.show(WindowInsetsCompat.Type.statusBars())
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background),
        ) {
            if (overlayBar) {
                PreviewBody(
                    entry = entry,
                    pages = pages,
                    videoEntries = videoEntries,
                    pagerState = pagerState,
                    imageLoader = imageLoader,
                    imageUrlFor = imageUrlFor,
                    thumbnailUrlFor = thumbnailUrlFor,
                    downloadUrlFor = downloadUrlFor,
                    imageInfo = imageInfo,
                    cropUrlFor = cropUrlFor,
                    text = text,
                    pdfFile = pdfFile,
                    loading = loading,
                    mediaReady = mediaReady,
                    error = error,
                    contentColor = contentColor,
                    playerFactory = playerFactory,
                    original = showOriginal && entry.kind == FileKind.Image,
                    showOriginalControl = showOriginalControl,
                    onOriginalError = { originalError = true },
                    pagerEnabled = !zoomed,
                    onZoomChanged = { zoomed = it },
                    onLongPress = onLongPress,
                    onImageTap = { imageFullscreen = !imageFullscreen },
                    onImageDoubleTapZoomIn = { imageFullscreen = true },
                    onControlsVisibilityChanged = { controlsVisible = it },
                    onVideoChanged = onPageChanged,
                    onVideoEnded = onVideoEnded,
                    useLightboxBackdrop = lightboxBackdrop,
                    modifier = Modifier.fillMaxSize(),
                )
                val showBar = when (entry.kind) {
                    FileKind.Image -> !imageFullscreen
                    FileKind.Video -> controlsVisible
                    else -> true
                }
                AnimatedVisibility(
                    visible = showBar,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(160)),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    PreviewTopBar(
                        entry = currentEntry,
                        contentColor = contentColor,
                        showMenu = entry.kind == FileKind.Image,
                        showDelete = canDelete &&
                            (entry.kind == FileKind.Image || entry.kind == FileKind.Video),
                        showOrientation = entry.kind == FileKind.Video && activity != null,
                        showEdit = onEdit != null && (
                            entry.kind == FileKind.Text ||
                                entry.kind == FileKind.Code ||
                                entry.kind == FileKind.Config ||
                                entry.isMarkdown
                            ),
                        canRotate = canRotate,
                        onEdit = onEdit ?: {},
                        onDetails = onLongPress,
                        onDownload = onDownload,
                        onRotateLeft = onRotateLeft,
                        onRotateRight = onRotateRight,
                        onDelete = onDelete,
                        onToggleOrientation = {
                            activity?.requestedOrientation = if (landscape) {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                        },
                        onClose = onClose,
                        scrim = true,
                    )
                }
                if (entry.kind == FileKind.Image && showOriginalControl) {
                    AnimatedVisibility(
                        visible = !imageFullscreen,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(160)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(16.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    if (!showOriginal && entry.size > ORIGINAL_MAX_BYTES) {
                                        originalError = true
                                    } else {
                                        showOriginal = !showOriginal
                                    }
                                },
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.62f),
                            contentColor = Color.White,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(
                                        if (showOriginal) {
                                            R.string.preview_show_preview
                                        } else {
                                            R.string.preview_show_original
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                    if (originalError) {
                        Text(
                            text = stringResource(R.string.preview_original_failed),
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 24.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            } else {
                val textMode = previewAsText ||
                    entry.kind == FileKind.Text ||
                    entry.kind == FileKind.Code ||
                    entry.kind == FileKind.Config ||
                    entry.isMarkdown
                if (textMode) {
                    TextPreviewScaffold(
                        entry = entry,
                        text = text,
                        loading = loading,
                        error = error,
                        encoding = encoding,
                        markdownImages = markdownImages,
                        onReloadEncoding = onReloadEncoding,
                        onRetry = onRetryText,
                        onEdit = onEdit,
                        onDownload = onDownload,
                        onShare = onShare,
                        onDetails = onDetails,
                        onClose = onClose,
                        onOpenLink = onOpenLink,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                    ) {
                        PreviewBody(
                            entry = entry,
                            pages = pages,
                            videoEntries = videoEntries,
                            pagerState = pagerState,
                            imageLoader = imageLoader,
                            imageUrlFor = imageUrlFor,
                            thumbnailUrlFor = thumbnailUrlFor,
                            downloadUrlFor = downloadUrlFor,
                            imageInfo = imageInfo,
                            cropUrlFor = cropUrlFor,
                            text = text,
                            pdfFile = pdfFile,
                            loading = loading,
                            mediaReady = mediaReady,
                            error = error,
                            contentColor = contentColor,
                            playerFactory = playerFactory,
                            original = false,
                            showOriginalControl = showOriginalControl,
                            onOriginalError = {},
                            pagerEnabled = false,
                            onZoomChanged = {},
                            onLongPress = onLongPress,
                            onImageTap = {},
                            onImageDoubleTapZoomIn = {},
                            onControlsVisibilityChanged = {},
                            onVideoChanged = {},
                            onVideoEnded = onVideoEnded,
                            pdfFullWidth = pdfFullWidth,
                            onPdfScrollDirection = { direction ->
                                pdfHeaderVisible = direction < 0
                            },
                            useLightboxBackdrop = lightboxBackdrop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        AnimatedVisibility(
                            visible = entry.kind != FileKind.Pdf || pdfHeaderVisible,
                            enter = slideInVertically(tween(180)) { -it } + fadeIn(tween(140)),
                            exit = slideOutVertically(tween(180)) { -it } + fadeOut(tween(120)),
                            modifier = Modifier.align(Alignment.TopCenter),
                        ) {
                            PreviewTopBar(
                                entry = entry,
                                contentColor = contentColor,
                                showMenu = false,
                                showDelete = false,
                                showOrientation = false,
                                showEdit = false,
                                onEdit = {},
                                onDetails = onLongPress,
                                onDelete = {},
                                onToggleOrientation = {},
                                onClose = onClose,
                                scrim = entry.kind == FileKind.Pdf,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewTopBar(
    entry: FileEntry,
    contentColor: Color,
    showMenu: Boolean,
    showDelete: Boolean,
    showOrientation: Boolean,
    showEdit: Boolean,
    canRotate: Boolean = false,
    onEdit: () -> Unit,
    onDetails: () -> Unit,
    onDownload: () -> Unit = {},
    onRotateLeft: () -> Unit = {},
    onRotateRight: () -> Unit = {},
    onDelete: () -> Unit,
    onToggleOrientation: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    scrim: Boolean,
) {
    val barModifier = modifier
        .fillMaxWidth()
        .then(
            if (scrim) {
                Modifier.background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                    ),
                )
            } else {
                Modifier.background(MaterialTheme.colorScheme.background)
            },
        )
        .statusBarsPadding()
        .padding(horizontal = 4.dp, vertical = 2.dp)
    Row(
        modifier = barModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.preview_close),
                tint = contentColor,
            )
        }
        FileNameText(
            name = entry.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
        )
        if (showOrientation) {
            IconButton(onClick = onToggleOrientation) {
                Icon(
                    painter = painterResource(R.drawable.ic_screen_rotation),
                    contentDescription = stringResource(R.string.preview_rotate),
                    tint = contentColor,
                )
            }
        }
        if (showMenu) {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.file_more),
                        tint = contentColor,
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    CompactDropdownMenuItem(
                        text = { Text(stringResource(R.string.preview_details)) },
                        onClick = {
                            menuOpen = false
                            onDetails()
                        },
                    )
                    CompactDropdownMenuItem(
                        text = { Text(stringResource(R.string.preview_download)) },
                        onClick = {
                            menuOpen = false
                            onDownload()
                        },
                    )
                    if (canRotate) {
                        CompactDropdownMenuItem(
                            text = { Text(stringResource(R.string.image_rotate_left)) },
                            onClick = {
                                menuOpen = false
                                onRotateLeft()
                            },
                        )
                        CompactDropdownMenuItem(
                            text = { Text(stringResource(R.string.image_rotate_right)) },
                            onClick = {
                                menuOpen = false
                                onRotateRight()
                            },
                        )
                    }
                    if (showDelete) {
                        HorizontalDivider()
                        CompactDropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.action_delete),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
        if (showEdit) {
            IconButton(onClick = onEdit) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = stringResource(R.string.editor_edit),
                    tint = contentColor,
                )
            }
        }
        if (showDelete && !showMenu) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.selection_delete),
                    tint = FileHubDangerDark,
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PreviewBody(
    entry: FileEntry,
    pages: List<FileEntry>,
    videoEntries: List<FileEntry>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    imageLoader: ImageLoader?,
    imageUrlFor: (FileEntry) -> String?,
    thumbnailUrlFor: (FileEntry) -> String?,
    downloadUrlFor: (FileEntry) -> String?,
    imageInfo: ImageInfoDto? = null,
    cropUrlFor: ((FileEntry, ImageCrop) -> String?)? = null,
    text: TextFileDto?,
    pdfFile: File?,
    loading: Boolean,
    mediaReady: Int,
    error: String?,
    contentColor: Color,
    playerFactory: () -> ExoPlayer?,
    original: Boolean,
    showOriginalControl: Boolean,
    onOriginalError: () -> Unit,
    pagerEnabled: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onLongPress: () -> Unit,
    onImageTap: () -> Unit,
    onImageDoubleTapZoomIn: () -> Unit,
    onControlsVisibilityChanged: (Boolean) -> Unit,
    onVideoChanged: (FileEntry) -> Unit,
    onVideoEnded: () -> Unit,
    pdfFullWidth: Boolean = false,
    onPdfScrollDirection: ((Int) -> Unit)? = null,
    useLightboxBackdrop: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        when {
            loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = contentColor)
            }
            error != null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = error, color = contentColor)
            }
            entry.kind == FileKind.Image && imageLoader != null -> {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = pagerEnabled,
                    beyondViewportPageCount = 1,
                    key = { index ->
                        val page = pages.getOrNull(index)
                        if (page == null) {
                            "missing:$index"
                        } else {
                            "${page.name}:${page.modified}:${page.size}"
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex ->
                    val page = pages.getOrNull(pageIndex)
                    if (page != null) {
                        val fullUrl = if (original) {
                            downloadUrlFor(page)
                        } else {
                            imageUrlFor(page) ?: downloadUrlFor(page)
                        }
                        val pageInfo = if (
                            page.name == entry.name && page.modified == entry.modified
                        ) {
                            imageInfo
                        } else {
                            null
                        }
                        val sourceSize = cropSourceSize(pageInfo)
                        val cropAvailable = !original && supportsHighResCrop(page, pageInfo)
                        ZoomableImage(
                            url = fullUrl.orEmpty(),
                            thumbnailUrl = if (original) null else thumbnailUrlFor(page),
                            imageLoader = imageLoader,
                            resetSignal = pagerState.currentPage,
                            fullSize = original,
                            sourceSize = sourceSize,
                            cropAvailable = cropAvailable,
                            cropUrlFor = if (original) {
                                null
                            } else {
                                { crop -> cropUrlFor?.invoke(page, crop) }
                            },
                            onScaleChanged = onZoomChanged,
                            onLongPress = onLongPress,
                            onTap = onImageTap,
                            onDoubleTapZoomIn = onImageDoubleTapZoomIn,
                            onError = if (original) onOriginalError else null,
                            useLightboxBackdrop = useLightboxBackdrop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            text != null -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (text.lossy) {
                        Text(
                            text = stringResource(R.string.text_lossy_hint),
                            color = Color(0xFF3B2F00),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFFFE082))
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    val bodyModifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                    if (entry.isMarkdown) {
                        MarkdownPreview(
                            markdown = text.content,
                            textColor = contentColor,
                            linkColor = MaterialTheme.colorScheme.primary,
                            modifier = bodyModifier,
                        )
                    } else if (entry.kind == FileKind.Code) {
                        CodePreview(
                            content = text.content,
                            contentColor = contentColor,
                            modifier = bodyModifier,
                        )
                    } else {
                        val truncated = text.content.length > CODE_PREVIEW_MAX_CHARS
                        val shown = if (truncated) {
                            text.content.take(CODE_PREVIEW_MAX_CHARS)
                        } else {
                            text.content
                        }
                        Column(modifier = bodyModifier) {
                            if (truncated) {
                                Text(
                                    text = stringResource(R.string.text_preview_truncated),
                                    color = contentColor,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            SelectionContainer {
                                Text(
                                    text = shown,
                                    color = contentColor,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState())
                                        .padding(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            entry.kind == FileKind.Pdf && pdfFile != null -> {
                key(pdfFile, entry.name, entry.modified) {
                    PdfPreview(
                        file = pdfFile,
                        fullWidth = pdfFullWidth,
                        onScrollDirection = onPdfScrollDirection,
                    )
                }
            }
            (entry.kind == FileKind.Video || entry.kind == FileKind.Audio) && downloadUrlFor(entry) != null -> {
                if (entry.kind == FileKind.Video && videoEntries.isNotEmpty()) {
                    VideoPlaylistPreview(
                        entry = entry,
                        videos = videoEntries,
                        mediaReady = mediaReady,
                        playerFactory = playerFactory,
                        downloadUrlFor = downloadUrlFor,
                        contentColor = contentColor,
                        onControlsVisibilityChanged = onControlsVisibilityChanged,
                        onVideoChanged = onVideoChanged,
                    )
                } else {
                    val url = downloadUrlFor(entry).orEmpty()
                    val player = remember(url, mediaReady) { playerFactory() }
                    DisposableEffect(player) {
                        val listener = object : Player.Listener {
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                if (playbackState == Player.STATE_ENDED) onVideoEnded()
                            }
                        }
                        player?.addListener(listener)
                        onDispose {
                            player?.removeListener(listener)
                            player?.release()
                        }
                    }
                    LaunchedEffect(player, url) {
                        if (player != null) {
                            player.setMediaItem(MediaItem.fromUri(url))
                            player.prepare()
                            player.playWhenReady = true
                        }
                    }
                    if (player != null) {
                        AndroidView(
                            factory = { context ->
                                PlayerView(context).apply {
                                    useController = true
                                    controllerAutoShow = false
                                    controllerShowTimeoutMs = 3500
                                    setControllerVisibilityListener(
                                        object : PlayerView.ControllerVisibilityListener {
                                            override fun onVisibilityChanged(visibility: Int) {
                                                onControlsVisibilityChanged(visibility == View.VISIBLE)
                                            }
                                        },
                                    )
                                    this.player = player
                                    hideController()
                                }
                            },
                            update = { it.player = player },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.preview_unsupported),
                                color = contentColor,
                            )
                        }
                    }
                }
            }
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.preview_unsupported),
                    color = contentColor,
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPlaylistPreview(
    entry: FileEntry,
    videos: List<FileEntry>,
    mediaReady: Int,
    playerFactory: () -> ExoPlayer?,
    downloadUrlFor: (FileEntry) -> String?,
    contentColor: Color,
    onControlsVisibilityChanged: (Boolean) -> Unit,
    onVideoChanged: (FileEntry) -> Unit,
) {
    val videoKeys = remember(videos) { videos.map { it.name to it.modified } }
    val items = remember(videoKeys, mediaReady) {
        videos.mapNotNull { video ->
            val url = downloadUrlFor(video) ?: return@mapNotNull null
            MediaItem.Builder()
                .setMediaId(video.name)
                .setUri(url)
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle(video.name).build(),
                )
                .build()
        }
    }
    val initialIndex = videos.indexOfFirst {
        it.name == entry.name && it.modified == entry.modified
    }.coerceAtLeast(0)
    val player = remember(items, mediaReady) { playerFactory() }
    val currentOnVideoChanged by rememberUpdatedState(onVideoChanged)
    val currentOnControls by rememberUpdatedState(onControlsVisibilityChanged)
    var playerView by remember { mutableStateOf<SwipePlayerView?>(null) }
    var pendingDirection by remember { mutableIntStateOf(0) }
    var playerFailed by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }

    val finishBuffering: () -> Unit = {
        buffering = false
        playerFailed = false
        val view = playerView
        if (pendingDirection != 0) {
            view?.slideIn(fromTop = pendingDirection > 0)
            pendingDirection = 0
        }
    }

    DisposableEffect(player) {
        onDispose { player?.release() }
    }
    DisposableEffect(player, videos) {
        val exo = player ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val index = exo.currentMediaItemIndex
                playerFailed = false
                buffering = true
                videos.getOrNull(index)?.let(currentOnVideoChanged)
                if (exo.playbackState == Player.STATE_READY) finishBuffering()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) finishBuffering()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) finishBuffering()
            }

            override fun onRenderedFirstFrame() {
                finishBuffering()
            }

            override fun onPlayerError(error: PlaybackException) {
                pendingDirection = 0
                buffering = false
                playerFailed = true
                playerView?.resetTransition()
            }
        }
        exo.addListener(listener)
        onDispose { exo.removeListener(listener) }
    }
    LaunchedEffect(player, items) {
        if (player != null && items.isNotEmpty()) {
            playerFailed = false
            buffering = true
            player.preloadConfiguration = ExoPlayer.PreloadConfiguration(5_000_000L)
            player.setMediaItems(items, initialIndex.coerceIn(0, items.lastIndex), 0)
            player.prepare()
            player.playWhenReady = true
        }
    }

    val exo = player
    if (exo == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = stringResource(R.string.preview_unsupported), color = contentColor)
        }
        return
    }

    LaunchedEffect(buffering) {
        if (!buffering) return@LaunchedEffect
        delay(15_000)
        if (buffering) {
            if (exo.isPlaying) {
                finishBuffering()
            } else {
                pendingDirection = 0
                buffering = false
                playerFailed = true
                playerView?.resetTransition()
            }
        }
    }

    val animateSwitch: (Boolean) -> Unit = { up ->
        val hasTarget = if (up) exo.hasNextMediaItem() else exo.hasPreviousMediaItem()
        if (hasTarget && pendingDirection == 0) {
            pendingDirection = if (up) -1 else 1
            buffering = true
            val wasFailed = playerFailed
            playerFailed = false
            val action = {
                if (wasFailed) {
                    val current = videos.indexOfFirst {
                        it.name == entry.name && it.modified == entry.modified
                    }.takeIf { it >= 0 } ?: exo.currentMediaItemIndex.coerceAtLeast(0)
                    val target = (current + if (up) 1 else -1)
                        .coerceIn(0, items.lastIndex)
                    exo.setMediaItems(items, target, 0)
                    exo.prepare()
                } else {
                    if (up) exo.seekToNextMediaItem() else exo.seekToPreviousMediaItem()
                }
                exo.playWhenReady = true
            }
            val view = playerView
            if (view != null) {
                view.slideOut(up = up, onEnd = action)
            } else {
                action()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { context ->
                SwipePlayerView(context).apply {
                    useController = true
                    controllerAutoShow = false
                    controllerShowTimeoutMs = 3500
                    setKeepContentOnPlayerReset(true)
                    setShowPreviousButton(true)
                    setShowNextButton(true)
                    setControllerVisibilityListener(
                        object : PlayerView.ControllerVisibilityListener {
                            override fun onVisibilityChanged(visibility: Int) {
                                currentOnControls(visibility == View.VISIBLE)
                            }
                        },
                    )
                    onSwipeUp = { animateSwitch(true) }
                    onSwipeDown = { animateSwitch(false) }
                    playerView = this
                    this.player = exo
                    hideController()
                }
            },
            update = { view ->
                playerView = view
                view.player = exo
                view.onSwipeUp = { animateSwitch(true) }
                view.onSwipeDown = { animateSwitch(false) }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (buffering) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = contentColor)
            }
        }
        if (playerFailed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.video_playback_failed),
                    color = contentColor,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private class SwipePlayerView(context: Context) : PlayerView(context) {
    var onSwipeUp: (() -> Unit)? = null
    var onSwipeDown: (() -> Unit)? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val threshold = 72f * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var swiping = false

    fun slideOut(up: Boolean, onEnd: () -> Unit) {
        animate().cancel()
        val distance = (if (up) -1f else 1f) * travelDistance()
        animate()
            .translationY(distance)
            .alpha(0.2f)
            .setDuration(140L)
            .withEndAction(onEnd)
            .start()
    }

    fun slideIn(fromTop: Boolean) {
        animate().cancel()
        translationY = (if (fromTop) -1f else 1f) * travelDistance()
        alpha = 0.2f
        animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(180L)
            .start()
    }

    fun resetTransition() {
        animate().cancel()
        translationY = 0f
        alpha = 1f
    }

    private fun travelDistance(): Float =
        if (height > 0) height.toFloat() else resources.displayMetrics.heightPixels.toFloat()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiping = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (!swiping && abs(dy) > slop && abs(dy) > abs(dx) * 1.2f) {
                    swiping = true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (swiping) {
                    val dy = event.y - downY
                    when {
                        dy <= -threshold -> onSwipeUp?.invoke()
                        dy >= threshold -> onSwipeDown?.invoke()
                    }
                    swiping = false
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> swiping = false
        }
        return super.onTouchEvent(event)
    }
}

@Composable
internal fun MarkdownPreview(
    markdown: String,
    textColor: Color,
    linkColor: Color,
    modifier: Modifier = Modifier,
    images: MarkdownImageContext? = null,
    localMarkdown: LocalMarkdownContext? = null,
    onMarkdownChange: ((String) -> Unit)? = null,
    onOpenLink: ((MarkdownLinkTarget) -> Unit)? = null,
    onOpenLocalLink: ((String) -> Unit)? = null,
    outlineController: MarkdownOutlineController? = null,
    onActiveHeadingChange: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val surfaceVariant = scheme.surfaceVariant
    val outline = scheme.outline
    val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val maxImageWidth = with(density) {
        (screenWidth.dp - 32.dp).roundToPx().coerceAtLeast(1)
    }
    val truncated = markdown.length > MARKDOWN_PREVIEW_MAX_CHARS
    val renderedMarkdown = remember(markdown) {
        if (markdown.length > MARKDOWN_PREVIEW_MAX_CHARS) {
            markdown.take(MARKDOWN_PREVIEW_MAX_CHARS)
        } else {
            markdown
        }
    }
    val codeTypeface = remember(context) {
        androidx.core.content.res.ResourcesCompat.getFont(context, R.font.jetbrains_mono)
            ?: android.graphics.Typeface.MONOSPACE
    }
    val currentOnOpenLink = androidx.compose.runtime.rememberUpdatedState(onOpenLink)
    val currentOnOpenLocalLink = androidx.compose.runtime.rememberUpdatedState(onOpenLocalLink)
    val currentOnActiveHeading = androidx.compose.runtime.rememberUpdatedState(onActiveHeadingChange)
    val defaultLinkResolver = remember { io.noties.markwon.LinkResolverDef() }
    val markdownStyle = MarkdownStyle(
        primaryColor = scheme.primary.toArgb(),
        onPrimaryColor = scheme.onPrimary.toArgb(),
        onSurfaceVariantColor = scheme.onSurfaceVariant.toArgb(),
        errorColor = scheme.error.toArgb(),
        highlightColor = scheme.primaryContainer.copy(alpha = 0.7f).toArgb(),
        insertColor = linkColor.toArgb(),
        taskBoxSizePx = with(density) { 20.dp.toPx() },
        taskLeadingMarginPx = with(density) { 36.dp.toPx() },
        taskStrokePx = with(density) { 2.dp.toPx() },
        taskRadiusPx = with(density) { 4.dp.toPx() },
    )
    val tableStyle = MarkdownTableStyle(
        textColor = textColor.toArgb(),
        headerBackgroundColor = surfaceVariant.copy(alpha = 0.55f).toArgb(),
        oddRowBackgroundColor = android.graphics.Color.TRANSPARENT,
        evenRowBackgroundColor = android.graphics.Color.TRANSPARENT,
        borderColor = outline.copy(alpha = 0.6f).toArgb(),
        borderWidthPx = with(density) { 1.dp.roundToPx() }.coerceAtLeast(1),
        cellPaddingPx = with(density) { 8.dp.toPx() },
        minColumnWidthPx = with(density) { 96.dp.toPx() },
        maxColumnWidthPx = with(density) { 220.dp.toPx() },
        scrollbarColor = scheme.onSurfaceVariant.copy(alpha = 0.55f).toArgb(),
        scrollbarTrackColor = outline.copy(alpha = 0.25f).toArgb(),
        scrollbarHeightPx = with(density) { 3.dp.toPx() },
    )
    val markwon = remember(
        context,
        textColor,
        linkColor,
        surfaceVariant,
        outline,
        scheme.primary,
        scheme.onPrimary,
        scheme.onSurfaceVariant,
        scheme.primaryContainer,
        scheme.error,
        codeTypeface,
        images,
        localMarkdown,
        maxImageWidth,
        markdownStyle,
        tableStyle,
    ) {
        val codeBackground = surfaceVariant.copy(alpha = 0.55f).toArgb()
        val border = outline.copy(alpha = 0.6f).toArgb()
        val bodyText = textColor.toArgb()
        Markwon.builder(context)
            .usePlugin(object : io.noties.markwon.AbstractMarkwonPlugin() {
                override fun configureTheme(builder: io.noties.markwon.core.MarkwonTheme.Builder) {
                    builder
                        .linkColor(linkColor.toArgb())
                        .isLinkUnderlined(false)
                        .blockMargin(with(density) { 12.dp.roundToPx() })
                        .blockQuoteWidth(with(density) { 3.dp.roundToPx() })
                        .blockQuoteColor(linkColor.copy(alpha = 0.45f).toArgb())
                        .codeTextColor(bodyText)
                        .codeBackgroundColor(codeBackground)
                        .codeBlockTextColor(bodyText)
                        .codeBlockBackgroundColor(codeBackground)
                        .codeBlockMargin(with(density) { 10.dp.roundToPx() })
                        .codeTextSize(with(density) { 13.sp.toPx().toInt() })
                        .codeBlockTextSize(with(density) { 13.sp.toPx().toInt() })
                        .codeTypeface(codeTypeface)
                        .codeBlockTypeface(codeTypeface)
                        .headingTextSizeMultipliers(
                            floatArrayOf(1.6f, 1.4f, 1.25f, 1.15f, 1.05f, 1f),
                        )
                        .headingBreakHeight(0)
                        .headingBreakColor(android.graphics.Color.TRANSPARENT)
                        .thematicBreakColor(border)
                }

                override fun configureConfiguration(builder: io.noties.markwon.MarkwonConfiguration.Builder) {
                    builder.linkResolver { view, link ->
                        val localTarget = localMarkdown?.resolveLink?.invoke(link)
                        if (localTarget != null) {
                            currentOnOpenLocalLink.value?.invoke(localTarget)
                        } else {
                            val target = images?.let {
                                resolveMarkdownLink(link, it.rootId, it.markdownPath)
                            }
                            if (target != null) {
                                currentOnOpenLink.value?.invoke(target)
                            } else if (!link.startsWith("#")) {
                                defaultLinkResolver.resolve(view, link)
                            }
                        }
                    }
                }
            })
            .usePlugin(MarkdownTablePlugin(tableStyle, maxImageWidth))
            .usePlugin(MarkdownEnhancementsPlugin(markdownStyle))
            .usePlugin(io.noties.markwon.linkify.LinkifyPlugin.create())
            .apply {
                if (images != null) {
                    usePlugin(markdownImagesPlugin(images))
                    usePlugin(MarkdownImagePlugin(images, maxImageWidth))
                }
                if (localMarkdown != null) {
                    usePlugin(localMarkdownImagesPlugin(localMarkdown))
                    usePlugin(LocalMarkdownImagePlugin(localMarkdown, maxImageWidth))
                }
            }
            .build()
    }
    val padding = with(density) { 16.dp.roundToPx() }
    Column(modifier = modifier) {
        if (truncated) {
            Text(
                text = stringResource(R.string.markdown_preview_truncated),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        AndroidView(
            factory = { ctx ->
                val textView = MarkdownTextView(ctx).apply {
                    setTextColor(textColor.toArgb())
                    setLinkTextColor(linkColor.toArgb())
                    textSize = 15f
                    setLetterSpacing(0f)
                    // 1.533x line spacing also multiplies image line heights, which
                    // leaves hundreds of pixels of blank space above tall images.
                    // Add a small fixed leading instead so text stays readable and
                    // images keep their exact measured height.
                    setLineSpacing(6f * ctx.resources.displayMetrics.density, 1f)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setPadding(padding, padding, padding, padding)
                    movementMethod = android.text.method.LinkMovementMethod.getInstance()
                    // Selectable text inside a ScrollView swallows vertical drags
                    // on some OEM builds, which traps long Markdown documents.
                    setTextIsSelectable(false)
                }
                android.widget.ScrollView(ctx).apply {
                    isFillViewport = true
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    addView(
                        textView,
                        android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        ),
                    )
                }
            },
            update = { scroll ->
                val view = scroll.getChildAt(0) as MarkdownTextView
                view.onTaskToggle = onMarkdownChange?.let { change ->
                    { span ->
                        toggleMarkdownTaskItem(markdown, span.index)?.let(change)
                    }
                }
                view.onCodeCopy = { code ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                        as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("markdown-code", code))
                    Toast.makeText(context, R.string.markdown_code_copied, Toast.LENGTH_SHORT).show()
                }
                val renderKey = markwon to renderedMarkdown
                if (scroll.tag != renderKey) {
                    scroll.tag = renderKey
                    val previousScrollY = scroll.scrollY
                    view.setTextColor(textColor.toArgb())
                    view.setLinkTextColor(linkColor.toArgb())
                    markwon.setMarkdown(view, renderedMarkdown)
                    view.refreshTableWidths()
                    if (previousScrollY > 0) {
                        scroll.post { scroll.scrollTo(0, previousScrollY) }
                    }
                }
                outlineController?.let { controller ->
                    controller.onActiveHeading = { index ->
                        currentOnActiveHeading.value?.invoke(index)
                    }
                    controller.attach(scroll, view, renderedHeadingStarts(view))
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

internal const val MARKDOWN_PREVIEW_MAX_CHARS = 300_000

@Composable
internal fun PdfPreview(
    file: File,
    fullWidth: Boolean = false,
    onScrollDirection: ((Int) -> Unit)? = null,
) {
    val renderer by produceState<PdfRenderer?>(initialValue = null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
            }.getOrNull()
        }
    }
    val current = renderer
    DisposableEffect(current) {
        onDispose { current?.close() }
    }
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = stringResource(R.string.preview_unsupported), color = Color.White)
        }
        return
    }

    val pages = current.pageCount
    val pagerState = rememberPagerState(pageCount = { pages })
    val scaleState = remember { mutableFloatStateOf(1f) }
    val offsetState = remember { mutableStateOf(Offset.Zero) }
    val containerState = remember { mutableStateOf(IntSize.Zero) }
    val pageAspectState = remember { mutableStateOf<Float?>(null) }
    val minScale by remember(fullWidth) {
        androidx.compose.runtime.derivedStateOf {
            if (!fullWidth) {
                1f
            } else {
                val aspect = pageAspectState.value
                val container = containerState.value
                if (aspect == null || aspect <= 0f ||
                    container.width <= 0 || container.height <= 0
                ) {
                    1f
                } else {
                    val pageHeightAtWidth = container.width / aspect
                    (container.height * 0.98f / pageHeightAtWidth)
                        .coerceIn(PDF_MIN_SCALE, 1f)
                }
            }
        }
    }
    val minScaleState = androidx.compose.runtime.rememberUpdatedState(minScale)
    LaunchedEffect(minScale) {
        if (scaleState.floatValue < minScale) {
            scaleState.floatValue = minScale
        }
    }
    val scope = rememberCoroutineScope()
    val renderScale by remember {
        androidx.compose.runtime.derivedStateOf {
            when {
                scaleState.floatValue > 3.2f -> 2f
                scaleState.floatValue > 1.8f -> 1.5f
                else -> 1f
            }
        }
    }
    var lastPage by remember { mutableIntStateOf(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) {
        if (!fullWidth) {
            if (pagerState.currentPage > lastPage) {
                onScrollDirection?.invoke(1)
            } else if (pagerState.currentPage < lastPage) {
                onScrollDirection?.invoke(-1)
            }
        }
        lastPage = pagerState.currentPage
        scaleState.floatValue = 1f
        offsetState.value = Offset.Zero
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF303030)),
    ) {
        val showRail = maxWidth >= 420.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (showRail) {
                PdfPageRail(
                    pageCount = pages,
                    currentPage = pagerState.currentPage,
                    onPage = { page ->
                        scope.launch { pagerState.animateScrollToPage(page) }
                    },
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { containerState.value = it }
                    .pointerInput(current) {
                        awaitEachGesture {
                            awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressed = event.changes.count { it.pressed }
                                val size = containerState.value
                                if (pressed >= 2) {
                                    // Stop the pager from claiming the gesture before
                                    // the first non-identity zoom/pan arrives.
                                    event.changes.forEach { it.consume() }
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (zoom != 1f || pan != Offset.Zero) {
                                        val oldScale = scaleState.floatValue
                                        val newScale = (oldScale * zoom)
                                            .coerceIn(minScaleState.value, PDF_MAX_SCALE)
                                        val ratio = newScale / oldScale
                                        val center = Offset(size.width / 2f, size.height / 2f)
                                        val centroid = event.calculateCentroid(useCurrent = true)
                                        val next = (offsetState.value + pan) * ratio +
                                            (centroid - center) * (1f - ratio)
                                        scaleState.floatValue = newScale
                                        offsetState.value = clampPdfOffset(next, newScale, size)
                                    }
                                } else if (scaleState.floatValue > 1.01f && pressed == 1) {
                                    val pan = event.calculatePan()
                                    if (pan != Offset.Zero) {
                                        offsetState.value = clampPdfOffset(
                                            offsetState.value + pan,
                                            scaleState.floatValue,
                                            size,
                                        )
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
            ) {
                if (fullWidth) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = scaleState.floatValue <= 1.01f,
                        modifier = Modifier.fillMaxSize(),
                    ) { index ->
                        PdfPageView(
                            renderer = current,
                            index = index,
                            renderScale = renderScale,
                            fullWidth = true,
                            scrollEnabled = scaleState.floatValue in 0.99f..1.01f,
                            active = pagerState.currentPage == index,
                            onScrollDirection = onScrollDirection,
                            onPageMetrics = { width, height ->
                                pageAspectState.value = width.toFloat() / height
                            },
                            zoomScale = scaleState.floatValue,
                            zoomOffset = offsetState.value,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    val pagerModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scaleState.floatValue
                            scaleY = scaleState.floatValue
                            translationX = offsetState.value.x
                            translationY = offsetState.value.y
                        }
                    VerticalPager(
                        state = pagerState,
                        userScrollEnabled = scaleState.floatValue <= 1.01f,
                        modifier = pagerModifier,
                    ) { index ->
                        PdfPageView(
                            renderer = current,
                            index = index,
                            renderScale = renderScale,
                            fullWidth = false,
                            scrollEnabled = false,
                            active = pagerState.currentPage == index,
                            onScrollDirection = null,
                            onPageMetrics = { width, height ->
                                pageAspectState.value = width.toFloat() / height
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (scaleState.floatValue !in 0.99f..1.01f) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                scaleState.floatValue = 1f
                                offsetState.value = Offset.Zero
                            },
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.66f),
                        contentColor = Color.White,
                    ) {
                        Text(
                            text = stringResource(R.string.preview_zoom_reset),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun clampPdfOffset(value: Offset, scale: Float, size: IntSize): Offset {
    if (scale <= 1f) return Offset.Zero
    val maxX = size.width * (scale - 1f) / 2f
    val maxY = size.height * (scale - 1f) / 2f
    return Offset(
        value.x.coerceIn(-maxX, maxX),
        value.y.coerceIn(-maxY, maxY),
    )
}

@Composable
private fun PdfPageRail(
    pageCount: Int,
    currentPage: Int,
    onPage: (Int) -> Unit,
) {
    val railState = rememberLazyListState()
    LaunchedEffect(currentPage) {
        if (pageCount > 0) {
            railState.animateScrollToItem(currentPage.coerceIn(0, pageCount - 1))
        }
    }
    LazyColumn(
        state = railState,
        modifier = Modifier
            .width(64.dp)
            .heightIn(max = (8 * 36 + 72).dp)
            .fillMaxHeight()
            .background(Color(0xFF232323)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = 64.dp,
            bottom = 8.dp,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(pageCount) { index ->
            val selected = index == currentPage
            Box(
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .size(width = 44.dp, height = 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (selected) Color.White.copy(alpha = 0.94f) else Color.Transparent,
                    )
                    .clickable { onPage(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = (index + 1).toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Color(0xFF202020) else Color.White.copy(alpha = 0.72f),
                )
            }
        }
    }
}

private data class PdfPageBitmap(
    val bitmap: Bitmap?,
    val width: Int,
    val height: Int,
    val failed: Boolean = false,
)

@Composable
private fun PdfPageView(
    renderer: PdfRenderer,
    index: Int,
    renderScale: Float,
    fullWidth: Boolean,
    scrollEnabled: Boolean,
    active: Boolean,
    onScrollDirection: ((Int) -> Unit)?,
    onPageMetrics: ((width: Int, height: Int) -> Unit)? = null,
    zoomScale: Float = 1f,
    zoomOffset: Offset = Offset.Zero,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val scrollCallback = onScrollDirection
    val threshold = with(LocalDensity.current) { 20.dp.toPx() }
    LaunchedEffect(active, scrollState, fullWidth, threshold) {
        if (!active || !fullWidth) return@LaunchedEffect
        var last = scrollState.value
        var accumulatedDown = 0f
        var accumulatedUp = 0f
        snapshotFlow {
            scrollState.value to scrollState.isScrollInProgress
        }.collect { (value, scrolling) ->
            if (value == 0) {
                scrollCallback?.invoke(-1)
                accumulatedDown = 0f
                accumulatedUp = 0f
            } else if (scrolling) {
                val delta = value - last
                if (delta > 0) {
                    accumulatedDown += delta
                    accumulatedUp = 0f
                } else if (delta < 0) {
                    accumulatedUp += -delta
                    accumulatedDown = 0f
                }
                if (accumulatedDown >= threshold) {
                    scrollCallback?.invoke(1)
                    accumulatedDown = 0f
                }
                if (accumulatedUp >= threshold) {
                    scrollCallback?.invoke(-1)
                    accumulatedUp = 0f
                }
            }
            last = value
        }
    }
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val availableWidthPx = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(1)
        val pageState by produceState<PdfPageBitmap?>(
            initialValue = null,
            renderer,
            index,
            availableWidthPx,
            renderScale,
        ) {
            value = withContext(Dispatchers.IO) {
                synchronized(renderer) {
                    runCatching {
                        val page = renderer.openPage(index)
                        try {
                            val pageWidth = page.width.coerceAtLeast(1)
                            val pageHeight = page.height.coerceAtLeast(1)
                            var scale = (availableWidthPx.toFloat() / pageWidth) * renderScale
                            val maxDimension = 4096f
                            if (pageWidth * scale > maxDimension || pageHeight * scale > maxDimension) {
                                scale = minOf(
                                    maxDimension / pageWidth,
                                    maxDimension / pageHeight,
                                )
                            }
                            var width = (pageWidth * scale).toInt().coerceAtLeast(1)
                            var height = (pageHeight * scale).toInt().coerceAtLeast(1)
                            val maxPixels = 8_000_000f
                            val pixels = width.toFloat() * height
                            if (pixels > maxPixels) {
                                val shrink = sqrt(maxPixels / pixels)
                                width = (width * shrink).toInt().coerceAtLeast(1)
                                height = (height * shrink).toInt().coerceAtLeast(1)
                            }
                            val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            result.eraseColor(android.graphics.Color.WHITE)
                            page.render(result, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            PdfPageBitmap(result, pageWidth, pageHeight)
                        } finally {
                            page.close()
                        }
                    }.getOrElse {
                        PdfPageBitmap(null, 1, 1, failed = true)
                    }
                }
            }
        }
        val page = pageState
        if (page != null) {
            LaunchedEffect(page.bitmap, active) {
                if (active && page.bitmap != null) {
                    onPageMetrics?.invoke(page.width, page.height)
                }
            }
        }
        when {
            page == null -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Color.White)
            }
            page.failed || page.bitmap == null -> Text(
                text = stringResource(R.string.preview_unsupported),
                color = Color.White,
                modifier = Modifier.padding(16.dp),
            )
            else -> {
                DisposableEffect(page.bitmap) {
                    onDispose { page.bitmap.recycle() }
                }
                if (fullWidth) {
                    if (zoomScale == 1f) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState, enabled = scrollEnabled),
                        ) {
                            Image(
                                bitmap = page.bitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(page.width.toFloat() / page.height),
                            )
                        }
                    } else {
                        val image = page.bitmap.asImageBitmap()
                        val pageAspect = page.width.toFloat() / page.height
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val baseWidth = size.width
                            val baseHeight = baseWidth / pageAspect
                            val dstWidth = baseWidth * zoomScale
                            val dstHeight = baseHeight * zoomScale
                            val left = (size.width - dstWidth) / 2f + zoomOffset.x
                            val top = (size.height - dstHeight) / 2f + zoomOffset.y
                            drawImage(
                                image = image,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(image.width, image.height),
                                dstOffset = IntOffset(
                                    left.roundToInt(),
                                    top.roundToInt(),
                                ),
                                dstSize = IntSize(
                                    dstWidth.roundToInt().coerceAtLeast(1),
                                    dstHeight.roundToInt().coerceAtLeast(1),
                                ),
                            )
                        }
                    }
                } else {
                    Image(
                        bitmap = page.bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                    )
                }
            }
        }
    }
}

internal const val CODE_PREVIEW_MAX_CHARS = 256 * 1024

@Composable
private fun CodePreview(
    content: String,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val truncated = content.length > CODE_PREVIEW_MAX_CHARS
    val shown = if (truncated) content.take(CODE_PREVIEW_MAX_CHARS) else content
    val lines = remember(shown) { shown.split('\n') }
    val digits = remember(lines) { lines.size.toString().length }
    val codeStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )
    val gutterWidth = (digits * 8 + 16).dp
    LazyColumn(modifier = modifier.fillMaxSize()) {
        if (truncated) {
            item(key = "truncated") {
                Text(
                    text = stringResource(R.string.code_preview_truncated),
                    color = contentColor,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        itemsIndexed(lines) { index, line ->
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = (index + 1).toString(),
                    style = codeStyle,
                    color = contentColor.copy(alpha = 0.55f),
                    textAlign = TextAlign.End,
                    softWrap = false,
                    modifier = Modifier
                        .width(gutterWidth)
                        .padding(end = 8.dp),
                )
                SelectionContainer {
                    Text(
                        text = line.ifEmpty { " " },
                        style = codeStyle,
                        color = contentColor,
                        softWrap = true,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp),
                    )
                }
            }
        }
    }
}

private const val ORIGINAL_MAX_BYTES = 64L * 1024 * 1024
private const val PDF_MIN_SCALE = 0.1f
private const val PDF_MAX_SCALE = 4f

@Composable
private fun ZoomableImage(
    url: String,
    thumbnailUrl: String?,
    imageLoader: ImageLoader,
    resetSignal: Any?,
    fullSize: Boolean,
    sourceSize: IntSize? = null,
    cropAvailable: Boolean = false,
    cropUrlFor: ((ImageCrop) -> String?)? = null,
    onScaleChanged: (Boolean) -> Unit,
    onLongPress: () -> Unit,
    onTap: () -> Unit,
    onDoubleTapZoomIn: () -> Unit,
    onError: (() -> Unit)?,
    modifier: Modifier = Modifier,
    useLightboxBackdrop: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var zoomJob by remember { mutableStateOf<Job?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(url) { mutableStateOf(IntSize.Zero) }
    var loaded by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    var cropUrl by remember(url) { mutableStateOf<String?>(null) }
    var cropBaseOffset by remember(url) { mutableStateOf(Offset.Zero) }
    var cropBaseScale by remember(url) { mutableFloatStateOf(1f) }
    val currentCropUrlFor by rememberUpdatedState(cropUrlFor)
    val imageAlpha by animateFloatAsState(
        targetValue = if (loaded) 1f else 0f,
        animationSpec = tween(200),
        label = "preview-image-alpha",
    )
    val request = remember(url, fullSize) {
        ImageRequest.Builder(context)
            .data(url)
            .apply { if (!fullSize) size(2048) }
            .build()
    }
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    LaunchedEffect(resetSignal, url) {
        zoomJob?.cancel()
        scale = 1f
        offset = Offset.Zero
        cropUrl = null
        cropBaseOffset = Offset.Zero
        cropBaseScale = 1f
        onScaleChanged(false)
    }

    LaunchedEffect(scale, offset, containerSize, sourceSize, url, fullSize) {
        val sameScale = cropUrl != null && kotlin.math.abs(scale - cropBaseScale) < 0.001f
        if (!sameScale) {
            cropUrl = null
        }
        if (fullSize || sourceSize == null || scale < 1.5f || currentCropUrlFor == null) {
            cropUrl = null
            return@LaunchedEffect
        }
        // Keep the previous crop visible while panning at the same zoom; the
        // overlay translates with the gesture and is replaced after it settles.
        val requestedOffset = offset
        val requestedScale = scale
        delay(220)
        val crop = visibleCrop(sourceSize, containerSize, requestedScale, requestedOffset)
            ?: return@LaunchedEffect
        val next = currentCropUrlFor?.invoke(crop) ?: return@LaunchedEffect
        if (next != cropUrl) {
            // Preload before swapping so the old sharp crop stays on screen
            // while the new viewport crop is decoded.
            val request = ImageRequest.Builder(context)
                .data(next)
                .size(containerSize.width, containerSize.height)
                .build()
            if (imageLoader.execute(request) is SuccessResult) {
                cropBaseOffset = requestedOffset
                cropBaseScale = requestedScale
                cropUrl = next
            }
        }
    }

    fun animateZoom(
        targetScale: Float,
        targetOffset: Offset,
        onFinished: (() -> Unit)? = null,
    ) {
        val startScale = scale
        val startOffset = offset
        zoomJob = scope.launch {
            animate(0f, 1f, animationSpec = tween(220)) { fraction, _ ->
                scale = startScale + (targetScale - startScale) * fraction
                offset = startOffset + (targetOffset - startOffset) * fraction
            }
            onFinished?.invoke()
        }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .then(
                    if (useLightboxBackdrop) {
                        Modifier.drawBehind {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        FileHubLightboxCenter,
                                        FileHubLightboxEdge,
                                    ),
                                    center = center,
                                    radius = size.maxDimension * 0.75f,
                                ),
                            )
                        }
                    } else {
                        Modifier.background(Color.Black)
                    },
                ),
        ) {
            if (!useLightboxBackdrop && thumbnailUrl != null) {
                AsyncImage(
                    model = thumbnailUrl,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (blurSupported) {
                                Modifier.blur(
                                    radius = 30.dp,
                                    edgeTreatment = BlurredEdgeTreatment.Unbounded,
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (blurSupported) 0.28f else 0.55f)),
                )
            }
        }

        if (!loaded && !failed && (useLightboxBackdrop || thumbnailUrl == null)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
        }
        if (failed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = stringResource(R.string.preview_unsupported), color = Color.White)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = { tap ->
                            zoomJob?.cancel()
                            if (scale > 1.01f) {
                                onScaleChanged(false)
                                animateZoom(1f, Offset.Zero)
                            } else {
                                val target = if (cropAvailable) {
                                    trueSizeZoom(sourceSize, containerSize)
                                        ?: targetZoom(scale, imageSize, containerSize)
                                } else {
                                    targetZoom(scale, imageSize, containerSize)
                                }
                                val center = Offset(
                                    containerSize.width / 2f,
                                    containerSize.height / 2f,
                                )
                                val targetOffset = clampOffset(
                                    offset = tap - center - (tap - center - offset) * (target / scale),
                                    scale = target,
                                    imageSize = imageSize,
                                    containerSize = containerSize,
                                )
                                onScaleChanged(true)
                                onDoubleTapZoomIn()
                                animateZoom(target, targetOffset)
                            }
                        },
                        onLongPress = { onLongPress() },
                    )
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            val center = Offset(
                                containerSize.width / 2f,
                                containerSize.height / 2f,
                            )
                            if (pressed >= 2) {
                                zoomJob?.cancel()
                                val oldScale = scale
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val newScale = (oldScale * zoom).coerceIn(1f, MAX_ZOOM)
                                if (centroid != Offset.Unspecified && oldScale > 0f) {
                                    offset += (centroid - center - offset) * (1f - newScale / oldScale)
                                }
                                offset += pan
                                scale = newScale
                                offset = clampOffset(offset, scale, imageSize, containerSize)
                                event.changes.forEach { it.consume() }
                                onScaleChanged(scale > 1.01f)
                            } else if (scale > 1f && pressed == 1) {
                                zoomJob?.cancel()
                                val pan = event.calculatePan()
                                if (pan != Offset.Zero) {
                                    offset = clampOffset(offset + pan, scale, imageSize, containerSize)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        if (scale <= 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val clamped = clampOffset(offset, scale, imageSize, containerSize)
                            if (clamped != offset) {
                                animateZoom(scale, clamped)
                            }
                        }
                        onScaleChanged(scale > 1.01f)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = request,
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alpha = imageAlpha,
                onSuccess = { state ->
                    val image = state.result.image
                    imageSize = IntSize(image.width, image.height)
                    loaded = true
                    failed = false
                },
                onError = {
                    failed = true
                    loaded = false
                    onError?.invoke()
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
            cropUrl?.let { crop ->
                val translation = if (kotlin.math.abs(scale - cropBaseScale) < 0.001f) {
                    offset - cropBaseOffset
                } else {
                    Offset.Zero
                }
                AsyncImage(
                    model = crop,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    onError = { cropUrl = null },
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .graphicsLayer(
                            translationX = translation.x,
                            translationY = translation.y,
                        ),
                )
            }
        }
    }
}

private fun cropSourceSize(info: ImageInfoDto?): IntSize? {
    val width = info?.displayWidth ?: info?.width
    val height = info?.displayHeight ?: info?.height
    return if (width != null && height != null && width > 0 && height > 0) {
        IntSize(width, height)
    } else {
        null
    }
}

private fun isAnimatedPreview(entry: FileEntry): Boolean =
    entry.name.substringAfterLast('.', "").lowercase() in setOf("gif", "webp")

private fun supportsHighResCrop(entry: FileEntry, info: ImageInfoDto?): Boolean {
    if (!entry.readable || info?.previewable != true) return false
    if (entry.name.substringAfterLast('.', "").lowercase() in setOf("avif", "gif", "webp")) {
        return false
    }
    return cropSourceSize(info) != null
}

private fun visibleCrop(
    source: IntSize,
    container: IntSize,
    scale: Float,
    offset: Offset,
): ImageCrop? {
    if (source.width <= 0 || source.height <= 0 ||
        container.width <= 0 || container.height <= 0 ||
        scale < 1.5f
    ) {
        return null
    }
    val fit = min(
        container.width.toFloat() / source.width,
        container.height.toFloat() / source.height,
    )
    if (fit <= 0f) return null
    val zoom = fit * scale
    val displayedWidth = source.width * zoom
    val displayedHeight = source.height * zoom
    if (displayedWidth < container.width || displayedHeight < container.height) {
        return null
    }
    val left = (container.width - displayedWidth) / 2f + offset.x
    val top = (container.height - displayedHeight) / 2f + offset.y
    val x = ((-left) / zoom).roundToInt().coerceIn(0, source.width - 1)
    val y = ((-top) / zoom).roundToInt().coerceIn(0, source.height - 1)
    val width = ceil(container.width / zoom).toInt().coerceIn(1, source.width - x)
    val height = ceil(container.height / zoom).toInt().coerceIn(1, source.height - y)
    val outputScale = min(
        container.width.toDouble() / width,
        container.height.toDouble() / height,
    ).coerceIn(0.05, 4.0)
    return ImageCrop(x, y, width, height, outputScale)
}

private const val MAX_ZOOM = 20f

private fun trueSizeZoom(sourceSize: IntSize?, containerSize: IntSize): Float? {
    if (sourceSize == null || sourceSize.width <= 0 || sourceSize.height <= 0 ||
        containerSize.width <= 0 || containerSize.height <= 0
    ) {
        return null
    }
    val fit = min(
        containerSize.width.toFloat() / sourceSize.width,
        containerSize.height.toFloat() / sourceSize.height,
    )
    if (fit <= 0f) return null
    return (1f / fit).coerceIn(1f, MAX_ZOOM)
}

private fun targetZoom(scale: Float, imageSize: IntSize, containerSize: IntSize): Float {
    if (imageSize.width <= 0 || imageSize.height <= 0 ||
        containerSize.width <= 0 || containerSize.height <= 0
    ) {
        return 2f
    }
    val fit = minOf(
        containerSize.width.toFloat() / imageSize.width,
        containerSize.height.toFloat() / imageSize.height,
    )
    if (fit <= 0f) return 2f
    return (1.5f / fit).coerceIn(1.5f, MAX_ZOOM)
}

private fun clampOffset(
    offset: Offset,
    scale: Float,
    imageSize: IntSize,
    containerSize: IntSize,
): Offset {
    if (scale <= 1f || imageSize.width <= 0 || imageSize.height <= 0 ||
        containerSize.width <= 0 || containerSize.height <= 0
    ) {
        return Offset.Zero
    }
    val fit = minOf(
        containerSize.width.toFloat() / imageSize.width,
        containerSize.height.toFloat() / imageSize.height,
    )
    val contentWidth = imageSize.width * fit * scale
    val contentHeight = imageSize.height * fit * scale
    val maxX = ((contentWidth - containerSize.width) / 2f).coerceAtLeast(0f)
    val maxY = ((contentHeight - containerSize.height) / 2f).coerceAtLeast(0f)
    return Offset(
        offset.x.coerceIn(-maxX, maxX),
        offset.y.coerceIn(-maxY, maxY),
    )
}

@Composable
fun TargetPathDialog(
    title: String,
    roots: List<filehub.android.core.model.FileRoot>,
    initialRootId: Long?,
    initialPath: String,
    onDismiss: () -> Unit,
    onConfirm: (rootId: Long, path: String) -> Unit,
) {
    var rootId by remember(initialRootId) { mutableStateOf(initialRootId ?: roots.firstOrNull()?.id) }
    var path by remember(initialPath) { mutableStateOf(initialPath) }
    var menu by remember { mutableStateOf(false) }
    val root = roots.firstOrNull { it.id == rootId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box {
                    TextButton(onClick = { menu = true }) {
                        Text(
                            stringResource(R.string.target_root) + ": " + (root?.alias ?: "—"),
                        )
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        roots.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.alias) },
                                onClick = {
                                    rootId = item.id
                                    menu = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text(stringResource(R.string.target_path)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = clearFocusOnDone(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    rootId?.let { onConfirm(it, path.trim('/')) }
                },
                enabled = rootId != null,
            ) {
                Text(stringResource(R.string.dialog_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
fun ImagePropertiesSection(
    properties: filehub.android.core.model.FileProperties?,
    loading: Boolean,
    error: String?,
    fallbackFormat: String? = null,
    onRetry: (() -> Unit)?,
) {
    when {
        loading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.preview_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        error != null -> Column {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.common_retry))
                }
            }
        }
        properties?.image != null -> {
            val image = properties.image
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (image.width != null && image.height != null) {
                    DetailLine(
                        label = stringResource(R.string.image_dimensions),
                        value = "${image.width} × ${image.height}",
                    )
                }
                (image.format ?: fallbackFormat)?.takeIf { it.isNotBlank() }?.let { format ->
                    DetailLine(label = stringResource(R.string.image_format), value = format)
                }
                image.colorSpace?.takeIf { it.isNotBlank() }?.let { colorSpace ->
                    DetailLine(
                        label = stringResource(R.string.image_color_space),
                        value = colorSpace,
                    )
                }
                image.pages?.takeIf { it > 1 }?.let { pages ->
                    DetailLine(
                        label = stringResource(R.string.image_pages),
                        value = pages.toString(),
                    )
                }
                image.hasAlpha?.let { hasAlpha ->
                    DetailLine(
                        label = stringResource(R.string.image_alpha),
                        value = stringResource(if (hasAlpha) R.string.image_yes else R.string.image_no),
                    )
                }
                image.bitDepth?.let { bitDepth ->
                    DetailLine(
                        label = stringResource(R.string.image_bit_depth),
                        value = "$bitDepth-bit",
                    )
                }
                if (image.rawPreview) {
                    DetailLine(
                        label = stringResource(R.string.image_raw_preview),
                        value = stringResource(R.string.image_yes),
                    )
                }
                image.serverPreview?.takeIf { it.isNotBlank() }?.let { preview ->
                    DetailLine(
                        label = stringResource(R.string.image_server_preview),
                        value = preview,
                    )
                }
                if (image.panorama) {
                    DetailLine(
                        label = stringResource(R.string.image_panorama),
                        value = stringResource(R.string.image_yes),
                    )
                }
                if (image.animated) {
                    DetailLine(
                        label = stringResource(R.string.image_animated),
                        value = stringResource(R.string.image_yes),
                    )
                }
                Text(
                    text = stringResource(R.string.image_exif),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (image.exif.isEmpty()) {
                    Text(
                        text = stringResource(R.string.image_no_exif),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        image.exif.forEach { (key, value) ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = exifLabel(key),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = exifValue(key, value),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1.4f),
                                )
                            }
                        }
                    }
                }
            }
        }
        properties != null -> {
            fallbackFormat?.takeIf { it.isNotBlank() }?.let { format ->
                DetailLine(label = stringResource(R.string.image_format), value = format)
            }
            Text(
                text = stringResource(R.string.image_no_exif),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun exifLabel(key: String): String = when (key.lowercase()) {
    "make" -> stringResource(R.string.exif_make)
    "model" -> stringResource(R.string.exif_model)
    "lens" -> stringResource(R.string.exif_lens)
    "taken_at" -> stringResource(R.string.exif_taken_at)
    "exposure" -> stringResource(R.string.exif_exposure)
    "f_number" -> stringResource(R.string.exif_aperture)
    "iso" -> "ISO"
    "focal_length" -> stringResource(R.string.exif_focal_length)
    "orientation" -> stringResource(R.string.exif_orientation)
    else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
private fun exifValue(key: String, value: String): String {
    if (key.lowercase() != "orientation") return value
    return when (value.trim()) {
        "1" -> stringResource(R.string.exif_orientation_normal)
        "2" -> stringResource(R.string.exif_orientation_flip_h)
        "3" -> stringResource(R.string.exif_orientation_180)
        "4" -> stringResource(R.string.exif_orientation_flip_v)
        "5" -> stringResource(R.string.exif_orientation_90_flip)
        "6" -> stringResource(R.string.exif_orientation_90)
        "7" -> stringResource(R.string.exif_orientation_270_flip)
        "8" -> stringResource(R.string.exif_orientation_270)
        else -> value
    }
}

@Composable
fun TransferConfirmDialog(
    move: Boolean,
    destination: String,
    count: Int,
    allowPreserveMtime: Boolean,
    initialPreserveMtime: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (preserveMtime: Boolean) -> Unit,
) {
    var preserveMtime by remember(initialPreserveMtime) { mutableStateOf(initialPreserveMtime) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (move) R.string.move_to else R.string.copy_to))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = destination,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.transfer_selected_items,
                            count,
                            count,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (allowPreserveMtime) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { preserveMtime = !preserveMtime },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.preserve_mtime),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(R.string.preserve_mtime_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.size(12.dp))
                        Switch(
                            checked = preserveMtime,
                            onCheckedChange = { preserveMtime = it },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(preserveMtime) }) {
                Text(stringResource(if (move) R.string.action_move else R.string.action_copy))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
fun ImageDetailsDialog(
    entry: FileEntry,
    properties: filehub.android.core.model.FileProperties?,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.file_details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        entry.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        Formatter.formatShortFileSize(context, entry.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ImagePropertiesSection(
                    properties = properties,
                    loading = loading,
                    error = error,
                    fallbackFormat = entry.mimeType,
                    onRetry = null,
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

@Composable
fun CompactDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 12.dp,
            vertical = 4.dp,
        ),
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

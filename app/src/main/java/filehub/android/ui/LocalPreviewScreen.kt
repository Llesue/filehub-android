package filehub.android.ui

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.MoreVert
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.statusBarsPadding
import android.content.ContextWrapper
import android.content.Context
import android.app.Activity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.AlertDialog
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import filehub.android.R
import filehub.android.core.model.FileKind
import filehub.android.core.model.detectKind
import filehub.android.core.model.extractMarkdownOutline
import filehub.android.data.local.LocalEntry
import java.io.File
import java.util.Locale

private enum class LocalPreviewKind {
    Image,
    Video,
    Audio,
    Pdf,
    Text,
    Markdown,
}

private fun localPreviewKind(entry: LocalEntry, forceText: Boolean = false): LocalPreviewKind? {
    if (entry.isDir) return null
    val kind = detectKind(entry.name, entry.mimeType, false)
    val lower = entry.name.lowercase(Locale.ROOT)
    if (forceText) {
        return if (lower.endsWith(".md") || lower.endsWith(".markdown")) {
            LocalPreviewKind.Markdown
        } else {
            LocalPreviewKind.Text
        }
    }
    return when {
        kind == FileKind.Image -> LocalPreviewKind.Image
        kind == FileKind.Video -> LocalPreviewKind.Video
        kind == FileKind.Audio -> LocalPreviewKind.Audio
        kind == FileKind.Pdf -> LocalPreviewKind.Pdf
        lower.endsWith(".md") || lower.endsWith(".markdown") -> LocalPreviewKind.Markdown
        kind == FileKind.Text || kind == FileKind.Code || kind == FileKind.Config ->
            LocalPreviewKind.Text
        else -> null
    }
}

internal fun isLocalPreviewable(entry: LocalEntry): Boolean = localPreviewKind(entry) != null

internal fun isLocalTextPreview(entry: LocalEntry, forceText: Boolean = false): Boolean {
    val kind = localPreviewKind(entry, forceText) ?: return false
    return kind == LocalPreviewKind.Text || kind == LocalPreviewKind.Markdown
}

internal fun localPreviewSiblings(
    entries: List<LocalEntry>,
    selected: LocalEntry,
    forceText: Boolean = false,
): List<LocalEntry> {
    if (forceText) return listOf(selected)
    val kind = localPreviewKind(selected) ?: return listOf(selected)
    return when (kind) {
        LocalPreviewKind.Image, LocalPreviewKind.Video, LocalPreviewKind.Audio ->
            entries.filter { localPreviewKind(it) == kind }.ifEmpty { listOf(selected) }
        else -> listOf(selected)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalPreviewOverlay(
    viewModel: LocalFilesViewModel,
    entries: List<LocalEntry>,
    initialEntry: LocalEntry,
    forceText: Boolean = false,
    onOpenWith: (LocalEntry) -> Unit,
    onOpenLocalLink: (String) -> Unit = {},
    onClose: () -> Unit,
    onPauseAudio: () -> Unit = {},
    onResumeAudio: () -> Unit = {},
    embeddedInline: Boolean = false,
) {
    val list = remember(entries, initialEntry.key) {
        entries.ifEmpty { listOf(initialEntry) }
    }
    val configuration = LocalConfiguration.current
    val widePdf = configuration.screenWidthDp > configuration.screenHeightDp ||
        configuration.smallestScreenWidthDp >= 600
    var index by remember(entries, initialEntry.key) {
        mutableIntStateOf(list.indexOfFirst { it.key == initialEntry.key }.coerceAtLeast(0))
    }
    val current = list.getOrNull(index.coerceIn(0, list.lastIndex)) ?: initialEntry
    val kind = localPreviewKind(current, forceText)
    val context = LocalContext.current
    val copiedText = stringResource(R.string.preview_copied)
    val vmState by viewModel.state.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(initialPage = index, pageCount = { list.size })
    val view = LocalView.current
    val editorMode = remember(context) { EditorThemePreference.read(context) }
    val palette = rememberEditorPalette(editorMode)
    val darkMedia = kind != LocalPreviewKind.Text && kind != LocalPreviewKind.Markdown
    val lightStatus = !darkMedia && palette.background.luminance() > 0.5f
    DisposableEffect(view, lightStatus) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = lightStatus
        onDispose {
            if (previous != null) controller?.isAppearanceLightStatusBars = previous
        }
    }
    var editing by remember(current.key) { mutableStateOf(false) }
    var saving by remember(current.key) { mutableStateOf(false) }
    var discardDialog by remember { mutableStateOf(false) }
    var text by remember(current.key) { mutableStateOf<String?>(null) }
    var draft by remember(current.key) { mutableStateOf("") }
    var textEncoding by remember(current.key) { mutableStateOf<String?>(null) }
    var textBom by remember(current.key) { mutableStateOf(false) }
    var encodingChoice by remember(current.key) { mutableStateOf<String?>(null) }
    var encodingDialog by remember { mutableStateOf(false) }
    var wrap by remember(current.key) { mutableStateOf(true) }
    var reloadToken by remember(current.key) { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var imageVersion by remember(current.key) { mutableIntStateOf(0) }
    var previewDetails by remember { mutableStateOf<LocalEntry?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var textLoading by remember(current.key) { mutableStateOf(kind == LocalPreviewKind.Text || kind == LocalPreviewKind.Markdown) }
    var textError by remember(current.key) { mutableStateOf<String?>(null) }
    var pdfFile by remember(current.key) { mutableStateOf<File?>(null) }
    var pdfLoading by remember(current.key) { mutableStateOf(kind == LocalPreviewKind.Pdf) }
    var imageZoomed by remember(current.key) { mutableStateOf(false) }
    LaunchedEffect(index, current.key) { imageZoomed = false }
    DisposableEffect(kind) {
        if (kind == LocalPreviewKind.Video) onPauseAudio()
        onDispose {
            if (kind == LocalPreviewKind.Video) onResumeAudio()
        }
    }
    val localMarkdown = remember(current.key, current.modified) {
        if (kind == LocalPreviewKind.Markdown) viewModel.localMarkdownContext(current) else null
    }
    val outline = remember(text, kind) {
        if (kind == LocalPreviewKind.Markdown) {
            extractMarkdownOutline(text.orEmpty().take(MARKDOWN_PREVIEW_MAX_CHARS))
        } else {
            emptyList()
        }
    }
    val outlineState = remember { MarkdownOutlineState() }
    val outlineController = remember { MarkdownOutlineController() }
    var outlineSheet by remember { mutableStateOf(false) }

    fun requestClose() {
        when {
            editing && draft != text.orEmpty() -> discardDialog = true
            editing -> {
                draft = text.orEmpty()
                editing = false
            }
            else -> onClose()
        }
    }
    BackHandler { requestClose() }

    LaunchedEffect(index) {
        if (pagerState.currentPage != index) pagerState.scrollToPage(index)
    }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != index) index = pagerState.currentPage
    }

    LaunchedEffect(current.key, kind, encodingChoice, reloadToken) {
        when (kind) {
            LocalPreviewKind.Text, LocalPreviewKind.Markdown -> {
                textLoading = true
                textError = null
                viewModel.readText(current, encodingChoice)
                    .onSuccess { document ->
                        text = document.text
                        draft = document.text
                        textEncoding = document.encoding
                        textBom = document.bom
                    }
                    .onFailure {
                        text = null
                        textError = it.localErrorMessage(context)
                    }
                textLoading = false
            }
            LocalPreviewKind.Pdf -> {
                pdfLoading = true
                pdfFile = viewModel.previewFile(current)
                pdfLoading = false
            }
            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (darkMedia) Color.Black else palette.background)
            .then(if (embeddedInline) Modifier else Modifier.statusBarsPadding())
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconTint = if (darkMedia) Color.White else MaterialTheme.colorScheme.onSurface
            IconButton(onClick = ::requestClose) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.preview_close),
                    tint = iconTint,
                )
            }
            FileNameText(
                name = current.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = iconTint,
                modifier = Modifier.weight(1f),
            )
            if (list.size > 1) {
                IconButton(
                    onClick = { index = (index - 1).coerceAtLeast(0) },
                    enabled = index > 0,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.local_files_previous),
                        tint = iconTint,
                    )
                }
                Text(
                    text = "${index + 1}/${list.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = iconTint,
                )
                IconButton(
                    onClick = { index = (index + 1).coerceAtMost(list.lastIndex) },
                    enabled = index < list.lastIndex,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.local_files_next),
                        tint = iconTint,
                    )
                }
            }
            if (!editing) {
                IconButton(onClick = { onOpenWith(current) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_file_app),
                        contentDescription = stringResource(R.string.local_files_open_with),
                        tint = iconTint,
                    )
                }
            }
            if ((kind == LocalPreviewKind.Text || kind == LocalPreviewKind.Markdown) &&
                text != null && current.writable
            ) {
                if (editing) {
                    TextButton(
                        enabled = !saving && !vmState.busy,
                        onClick = {
                            saving = true
                            coroutineScope.launch {
                                val result = viewModel.saveText(
                                    entry = current,
                                    content = draft,
                                    encoding = encodingChoice ?: textEncoding,
                                    bom = textBom,
                                )
                                if (result.isSuccess) {
                                    text = draft
                                    editing = false
                                }
                                saving = false
                            }
                        },
                    ) {
                        Text(
                            text = stringResource(
                                if (saving) R.string.editor_saving else R.string.editor_save,
                            ),
                            color = iconTint,
                        )
                    }
                } else {
                    TextButton(onClick = { draft = text.orEmpty(); editing = true }) {
                        Text(
                            text = stringResource(R.string.editor_edit),
                            color = iconTint,
                        )
                    }
                }
            }
            if (kind == LocalPreviewKind.Markdown && outline.size >= 2) {
                IconButton(onClick = { outlineSheet = true }) {
                    Icon(
                        Icons.AutoMirrored.Filled.List,
                        contentDescription = stringResource(R.string.editor_outline),
                        tint = iconTint,
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.file_more),
                        tint = iconTint,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (kind == LocalPreviewKind.Image && current.writable && !editing) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.image_rotate_left)) },
                            onClick = {
                                menuOpen = false
                                coroutineScope.launch {
                                    if (viewModel.rotateImage(current, clockwise = false).isSuccess) {
                                        imageVersion += 1
                                    }
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.image_rotate_right)) },
                            onClick = {
                                menuOpen = false
                                coroutineScope.launch {
                                    if (viewModel.rotateImage(current, clockwise = true).isSuccess) {
                                        imageVersion += 1
                                    }
                                }
                            },
                        )
                    }
                    if (kind == LocalPreviewKind.Text || kind == LocalPreviewKind.Markdown) {
                        if (text != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.preview_copy_all)) },
                                onClick = {
                                    menuOpen = false
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                        as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText(current.name, text.orEmpty()),
                                    )
                                    Toast.makeText(
                                        context,
                                        copiedText,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.editor_encoding)) },
                            enabled = !editing || draft == text.orEmpty(),
                            onClick = {
                                menuOpen = false
                                encodingDialog = true
                            },
                        )
                        if (kind == LocalPreviewKind.Text) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (wrap) R.string.preview_no_wrap else R.string.preview_wrap,
                                        ),
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    wrap = !wrap
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.preview_reload)) },
                            enabled = !editing || draft == text.orEmpty(),
                            onClick = {
                                menuOpen = false
                                reloadToken += 1
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.preview_details)) },
                        onClick = {
                            menuOpen = false
                            previewDetails = current
                        },
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (kind) {
                LocalPreviewKind.Image -> {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = !imageZoomed,
                        modifier = Modifier.fillMaxSize().background(Color.Black),
                    ) { page ->
                        val entry = list[page]
                        val uri = viewModel.openWithUri(entry) ?: runCatching {
                            entry.uri.toUri()
                        }.getOrNull()
                        val displayUri = remember(uri, imageVersion) {
                            uri?.buildUpon()?.appendQueryParameter("v", imageVersion.toString())?.build()
                        }
                        ZoomableLocalImage(
                            uri = displayUri,
                            onZoomChanged = { imageZoomed = it },
                        )
                    }
                }
                LocalPreviewKind.Video, LocalPreviewKind.Audio -> {
                    LocalMediaPlayer(entry = current)
                }
                LocalPreviewKind.Pdf -> {
                    when {
                        pdfLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White)
                        }
                        pdfFile != null -> {
                            val file = pdfFile
                            if (file != null) {
                                Box(
                                    modifier = Modifier.fillMaxSize().background(Color.Black),
                                ) {
                                    PdfPreview(file = file, fullWidth = widePdf)
                                }
                            }
                        }
                        else -> Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.preview_unsupported),
                                color = Color.White,
                            )
                            Spacer(Modifier.size(8.dp))
                            TextButton(onClick = { onOpenWith(current) }) {
                                Text(
                                    text = stringResource(R.string.local_files_open_with),
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
                LocalPreviewKind.Text, LocalPreviewKind.Markdown -> {
                    val content = text
                    when {
                        textLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        content == null -> Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = textError ?: stringResource(R.string.preview_unsupported),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(8.dp))
                            TextButton(onClick = { onOpenWith(current) }) {
                                Text(stringResource(R.string.local_files_open_with))
                            }
                        }
                        editing -> OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                        )
                        kind == LocalPreviewKind.Markdown -> MarkdownPreview(
                            markdown = content,
                            textColor = palette.text,
                            linkColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxSize().background(palette.background),
                            localMarkdown = localMarkdown,
                            onOpenLocalLink = { path -> onOpenLocalLink(path) },
                            outlineController = outlineController,
                            onActiveHeadingChange = { index ->
                                if (outlineState.activeIndex != index) outlineState.activeIndex = index
                            },
                        )
                        detectKind(current.name, current.mimeType, false) == FileKind.Code ||
                            detectKind(current.name, current.mimeType, false) == FileKind.Config -> {
                            CodePreviewBlock(
                                content = content,
                                language = syntaxLanguageFor(current.name),
                                palette = palette,
                                wrap = wrap,
                                modifier = Modifier.fillMaxSize(),
                                customSyntax = customSyntaxFor(current.name),
                            )
                        }
                        else -> {
                            PlainPreviewBlock(
                                content = content,
                                palette = palette,
                                wrap = wrap,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.preview_unsupported),
                        color = if (darkMedia) Color.White else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    if (outlineSheet && outline.size >= 2) {
        ModalBottomSheet(onDismissRequest = { outlineSheet = false }) {
            MarkdownOutlinePane(
                outline = outline,
                state = outlineState,
                onJump = { index ->
                    outlineSheet = false
                    outlineController.jumpTo(index)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
            )
        }
    }
    if (discardDialog) {
        AlertDialog(
            onDismissRequest = { discardDialog = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        discardDialog = false
                        draft = text.orEmpty()
                        editing = false
                    },
                ) {
                    Text(
                        text = stringResource(R.string.editor_discard),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { discardDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    if (encodingDialog) {
        EncodingPickerDialog(
            selected = encodingChoice,
            onSelect = { chosen ->
                encodingChoice = chosen
                encodingDialog = false
            },
            onDismiss = { encodingDialog = false },
        )
    }
    previewDetails?.let { entry ->
        LocalDetailsDialog(
            viewModel = viewModel,
            entry = entry,
            path = viewModel.pathForEntry(entry),
            onDismiss = { previewDetails = null },
        )
    }
    if (vmState.error != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text(stringResource(R.string.operation_error)) },
            text = { Text(vmState.error.orEmpty()) },
            confirmButton = {
                TextButton(onClick = viewModel::clearError) {
                    Text(stringResource(R.string.file_close))
                }
            },
        )
    }
}

@Composable
private fun ZoomableLocalImage(
    uri: Uri?,
    onZoomChanged: (Boolean) -> Unit = {},
) {
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale > 1f) offset + pan else Offset.Zero
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1.01f && pressed == 1) {
                            val pan = event.calculatePan()
                            if (pan != Offset.Zero) {
                                offset += pan
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale <= 1.01f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                    onZoomChanged(scale > 1.01f)
                }
            }
            .pointerInput(uri) {
                detectTapGestures(onDoubleTap = {
                    scale = if (scale > 1f) 1f else 2.5f
                    offset = Offset.Zero
                    onZoomChanged(scale > 1.01f)
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        if (uri != null) {
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
        }
    }
}

@Composable
private fun LocalMediaPlayer(entry: LocalEntry) {
    val context = LocalContext.current
    val player = remember(entry.key) { ExoPlayer.Builder(context).build() }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LaunchedEffect(entry.key) {
        player.setMediaItem(MediaItem.fromUri(entry.uri.toUri()))
        player.prepare()
        player.playWhenReady = true
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        update = { view -> view.player = player },
        modifier = Modifier.fillMaxSize().background(Color.Black),
    )
}


private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

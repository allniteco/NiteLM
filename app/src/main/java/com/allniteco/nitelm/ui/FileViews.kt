package com.allniteco.nitelm.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.allniteco.nitelm.core.FileType
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.madeType
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allniteco.nitelm.core.Document
import com.allniteco.nitelm.core.Library
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.PAGE_BREAK
import com.allniteco.nitelm.core.SentFile
import com.allniteco.nitelm.core.UiState
import com.allniteco.nitelm.distribution.DownloadPhase
import com.allniteco.nitelm.distribution.ModelCatalog
import com.allniteco.nitelm.distribution.ModelDownload
import com.allniteco.nitelm.core.SavedPrompt
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/*
 * Files in a chat, as in the reference (ChatGPT's Android app, 2026-12-27): a card in the message box until it is sent,
 * then the message itself, and a page to look at the file when it is tapped.
 */

/** "PDF" for "CV.pdf"; null when the name does not end in a kind. */
private fun kindOf(name: String) = name.substringAfterLast('.', "").uppercase().takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }

/** What kind of file it is, in the colour people know that kind by. */
@Composable
private fun FileKind(name: String) {
    val kind = kindOf(name)
    val dark = LocalDarkAppearance.current
    val tint = when (kind) {
        "PDF" -> if (dark) Color(0xFFFF6B62) else Color(0xFFC62828)
        "DOC", "DOCX" -> if (dark) Color(0xFF7FB2FF) else Color(0xFF1A5FB4)
        "XLS", "XLSX", "CSV" -> if (dark) Color(0xFF6FCF97) else Color(0xFF1E7145)
        "PPT", "PPTX" -> if (dark) Color(0xFFFFA26B) else Color(0xFFB7472A)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(NiteIcons.Description, null, Modifier.size(22.dp), tint = tint)
        if (kind != null) Text(kind, Modifier.padding(start = 4.dp), color = tint, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

/** The files that wait in the message box, and the one being read. */
@Composable
internal fun WaitingFiles(files: List<Document>, reading: String?, picture: (String) -> File?, open: (SentFile) -> Unit, remove: (Document) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val card = Modifier.width(124.dp).heightIn(min = 120.dp)
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 6.dp, top = 6.dp, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        files.forEach { file ->
            Box {
                if (file.picture) Thumbnail(picture(file.id), file.name, Modifier.size(124.dp).clip(shape).border(colors.chromeBorder(), shape)
                    .clickable(onClickLabel = "Open the picture") { open(SentFile(file.id, file.name)) })
                else Column(card.clip(shape).border(colors.chromeBorder(), shape)
                    .clickable(onClickLabel = "Open the file") { open(SentFile(file.id, file.name)) }.padding(12.dp)) {
                    FileKind(file.name)
                    Spacer(Modifier.height(8.dp))
                    // Reference: the ending is left off, as the kind is said above.
                    Text(if (kindOf(file.name) == null) file.name else file.name.substringBeforeLast('.'), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                IconButton({ remove(file) }, Modifier.align(Alignment.TopEnd).size(NiteChrome.actionTarget)) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(colors.background), contentAlignment = Alignment.Center) {
                        Icon(NiteIcons.Close, "Remove ${file.name}", Modifier.size(16.dp), tint = colors.onSurface)
                    }
                }
            }
        }
        if (reading != null) Column(card.clip(shape).border(colors.chromeBorder(), shape).padding(12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; contentDescription = "Reading $reading" }) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            Spacer(Modifier.height(8.dp))
            Text(reading, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
        }
    }
}

/** Ideas for a file that waits on the home screen, above the message box. */
@Composable
internal fun FileStarters(starters: List<SavedPrompt>, pick: (String) -> Unit) = Column(Modifier.padding(bottom = 12.dp)) {
    val icons = listOf(NiteIcons.Checklist, NiteIcons.History, NiteIcons.Layers)
    starters.forEachIndexed { index, starter ->
        Row(Modifier.fillMaxWidth().clip(NiteChrome.capsule).clickable { pick(starter.text) }.heightIn(min = NiteChrome.actionTarget).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icons[index], null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(starter.name, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** [file] small, cut to fill its place. */
@Composable
private fun Thumbnail(file: File?, name: String, modifier: Modifier) {
    val small by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { file?.let { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 2 }) } }
    }
    Box(modifier.background(selectedChrome()).semantics { contentDescription = "Picture $name" }) {
        small?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** A picture as part of the person's message. Reference: the picture itself, without a card around it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SentPicture(file: SentFile, picture: File?, open: () -> Unit, menu: () -> Unit) = Thumbnail(picture, file.name,
    Modifier.size(200.dp).clip(RoundedCornerShape(20.dp))
        .combinedClickable(onClickLabel = "Open the picture", onClick = open, onLongClickLabel = "Message actions", onLongClick = menu))

/** Why the picture that waits cannot be read yet, and the way to change that. Nothing when it can. */
@Composable
internal fun PictureHelp(state: UiState, vm: NiteViewModel, goToModels: () -> Unit) {
    val model = state.models.firstOrNull { it.sha256 == (state.model?.sha256 ?: state.rememberedModel) }
    if (model == null || model.sha256 in state.seeing) return
    val part = ModelCatalog.eyes[model.sha256]
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(20.dp)).background(selectedChrome()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (part == null) {
            Text("${model.name} can't see pictures. Qwen3.5 0.8B, 2B and 4B can.", style = MaterialTheme.typography.bodyMedium)
            TextButton(goToModels) { Text("Open Model Store") }
            return@Column
        }
        val download by remember(part.sha256) { vm.download(part) }.collectAsStateWithLifecycle(ModelDownload())
        val size = "${(part.bytes / 1e6).roundToInt()} MB"
        val busy = download.phase == DownloadPhase.Downloading || download.phase == DownloadPhase.Queued || download.phase == DownloadPhase.Verifying
        Text(when (download.phase) {
            DownloadPhase.Downloading -> "Downloading picture reading: ${(download.bytes / 1e6).roundToInt()} of $size"
            DownloadPhase.Queued -> "Picture reading is waiting for the network."
            DownloadPhase.Verifying -> "Checking the download"
            DownloadPhase.Failed -> download.message ?: "The download failed."
            else -> "To read pictures, ${model.name} needs one more file: $size from Hugging Face. After that it works offline, and your pictures stay on this phone."
        }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
        if (busy) LinearProgressIndicator({ (download.bytes.toFloat() / part.bytes).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
        if (busy) TextButton({ vm.pauseDownload(part) }) { Text("Pause") }
        else TextButton({ vm.startDownload(part) }) { Text(if (download.bytes > 0) "Resume" else "Download $size") }
    }
}

/** A file as part of the person's message. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SentFileCard(file: SentFile, surface: Color, open: () -> Unit, menu: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(NiteChrome.capsule).background(surface)
            .combinedClickable(onClickLabel = "Open the file", onClick = open, onLongClickLabel = "Message actions", onLongClick = menu)
            .semantics(mergeDescendants = true) { contentDescription = "You sent ${file.name}" }
            .heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileKind(file.name)
        Text(file.name, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(NiteIcons.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A file NiteLM made, or is [writing], under the answer it is in. Reference (ChatGPT and Claude): the file stands for the answer, and opens on a tap. */
@Composable
internal fun MadeFileCard(message: Message, writing: Boolean, open: () -> Unit, notice: (String) -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val made = message.made ?: return
    val type = madeType(made)
    val name = remember(message.text, writing) { if (writing && message.text.isBlank()) "" else madeName(message.text, made) }
    val save = saveMade(message, notice)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(selectedChrome())) {
        Row(
            Modifier.fillMaxWidth().then(if (writing) Modifier else Modifier.clickable(onClickLabel = "Open the file", onClick = open))
                .semantics(mergeDescendants = true) { }.heightIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FileKind("x.${type.name}")
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(name.substringBeforeLast('.').ifEmpty { type.label }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val count = message.text.split(Regex("\\s+")).count { it.any(Char::isLetterOrDigit) }
                Text(if (writing) "Writing · $count ${if (count == 1) "word" else "words"}" else type.label + if (message.incomplete) " · not finished" else "",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (writing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(NiteIcons.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        }
        if (!writing) Row(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
            @Composable fun action(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) = TextButton(onClick, Modifier.heightIn(min = NiteChrome.actionTarget)) {
                Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(label)
            }
            action("Save", NiteIcons.Download, save)
            action("Share", NiteIcons.Share) { context.hand(message, Intent.ACTION_SEND, notice) }
        }
    }
}

/** Saves the file where the person chooses. */
@Composable
private fun saveMade(message: Message, notice: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val type = madeType(message.made.orEmpty())
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type.mime)) { uri ->
        if (uri != null) scope.launch { context.save(uri, notice) { makeFile(message.text, type) } }
    }
    return { launcher.launch(madeName(message.text, message.made.orEmpty())) }
}

/** Writes what [bytes] makes to the place the person chose. */
internal suspend fun Context.save(uri: Uri, notice: (String) -> Unit, bytes: () -> ByteArray) = try {
    withContext(Dispatchers.IO) { bytes().let { made -> (contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(made) } } }
    notice("Saved")
} catch (_: IOException) { notice("Could not save the file. Choose another place and try again.") } catch (_: SecurityException) { notice("Could not save the file there.") }

/** Gives the made file to another app, which may read this one file only. */
private fun Context.hand(message: Message, action: String, notice: (String) -> Unit) {
    val made = message.made ?: return
    try {
        val folder = File(cacheDir, "made")
        // Kept a day, as the other app may still be reading it.
        folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000 }?.forEach { it.deleteRecursively() }
        val file = File(File(folder, message.id).apply { mkdirs() }, madeName(message.text, made))
        file.writeBytes(makeFile(message.text, madeType(made)))
        val uri = FileProvider.getUriForFile(this, "$packageName.camera", file)
        val intent = Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (action == Intent.ACTION_SEND) startActivity(Intent.createChooser(intent.setType(madeType(made).mime).putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = ClipData.newRawUri(null, uri) }, null))
        else startActivity(intent.setDataAndType(uri, madeType(made).mime))
    } catch (_: ActivityNotFoundException) { notice("No app on this phone opens this kind of file") } catch (_: IOException) { notice("The file could not be made. Free some space and try again.") }
}

/** The pages of an open PDF; Android's reader opens one page at a time. */
private class PdfPages(file: File) {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try { PdfRenderer(descriptor) } catch (e: Exception) { descriptor.close(); throw e }
    private val one = Mutex()
    private var closed = false
    val count = renderer.pageCount

    suspend fun page(index: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        one.withLock {
            if (closed) null else renderer.openPage(index).use { page ->
                val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, width * 4)
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    /** Waits for a page being drawn, so nothing is closed under it. */
    suspend fun close() = withContext(NonCancellable + Dispatchers.IO) { one.withLock { closed = true; renderer.close(); descriptor.close() } }
}

private sealed interface Shown {
    data object Opening : Shown
    data object Gone : Shown
    class Pages(val pdf: PdfPages) : Shown
    class Photo(val image: Bitmap) : Shown
    class Words(val parts: List<Pair<Int?, String>>) : Shown
}

/** The file itself: a PDF's own pages, or the text NiteLM reads in any other file. */
@Composable
internal fun FileViewer(file: SentFile, library: Library, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var shown by remember(file.id) { mutableStateOf<Shown>(Shown.Opening) }
    LaunchedEffect(file.id) {
        if (file.picture) {
            shown = withContext(Dispatchers.IO) { library.picture(file.id)?.let { BitmapFactory.decodeFile(it.path) } }?.let(Shown::Photo) ?: Shown.Gone
            return@LaunchedEffect
        }
        val pdf = withContext(Dispatchers.IO) {
            // A PDF this phone cannot draw still has its text.
            library.pdf(file.id)?.let { try { PdfPages(it) } catch (_: IOException) { null } catch (_: SecurityException) { null } }
        }
        if (pdf == null) {
            shown = library.text(file.id)?.let { text ->
                val pages = text.split(PAGE_BREAK)
                Shown.Words(pages.flatMapIndexed { i, page ->
                    page.lines().flatMap { it.chunked(4000).ifEmpty { listOf("") } }.chunked(40).mapIndexed { n, part ->
                        (if (n == 0 && pages.size > 1) i + 1 else null) to part.joinToString("\n")
                    }
                })
            } ?: Shown.Gone
        } else try { shown = Shown.Pages(pdf); awaitCancellation() } finally { pdf.close() }
    }
    Viewer(file.name, shown, close) { done ->
        DropdownMenuItem({ Text("Remove from this phone", color = colors.error) }, { done(); library.remove(file.id); close() },
            leadingIcon = { Icon(NiteIcons.DeleteOutline, null, tint = colors.error) })
    }
}

/** A file NiteLM made, as it will look: pages for documents, slides and tables, the words of any other. */
@Composable
internal fun MadeFileViewer(message: Message, notice: (String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val made = message.made ?: return
    var shown by remember(message) { mutableStateOf<Shown>(Shown.Opening) }
    LaunchedEffect(message) {
        val type = madeType(made)
        val pages = when (type) {
            FileType.pptx -> ::slidePages
            FileType.pdf, FileType.docx, FileType.xlsx, FileType.csv, FileType.md -> ::pdfDocument
            else -> null
        }
        val pdf = if (pages == null) null else withContext(Dispatchers.IO) {
            val copy = File.createTempFile("look", ".pdf", context.cacheDir)
            try { copy.writeBytes(pages(message.text)); PdfPages(copy) } catch (_: IOException) { null } finally { copy.delete() } // open already, so it can be read on
        }
        if (pdf == null) shown = Shown.Words(withContext(Dispatchers.Default) { if (pages == null) makeFile(message.text, type).decodeToString() else message.text }.lines().chunked(40).map { null to it.joinToString("\n") })
        else try { shown = Shown.Pages(pdf); awaitCancellation() } finally { pdf.close() }
    }
    val save = saveMade(message, notice)
    Viewer(madeName(message.text, made), shown, close) { done ->
        DropdownMenuItem({ Text("Save") }, { done(); save() }, leadingIcon = { Icon(NiteIcons.Download, null) })
        DropdownMenuItem({ Text("Share") }, { done(); context.hand(message, Intent.ACTION_SEND, notice) }, leadingIcon = { Icon(NiteIcons.Share, null) })
        DropdownMenuItem({ Text("Open in another app") }, { done(); context.hand(message, Intent.ACTION_VIEW, notice) }, leadingIcon = { Icon(NiteIcons.FileOpen, null) })
    }
}

@Composable
private fun Viewer(name: String, shown: Shown, close: () -> Unit, menuItems: @Composable (done: () -> Unit) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().background(colors.background).pointerInput(Unit) { detectTapGestures { } }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Row(Modifier.fillMaxWidth().heightIn(min = NiteChrome.headerHeight).padding(horizontal = NiteChrome.headerGutter), verticalAlignment = Alignment.CenterVertically) {
            ChromeAction(NiteIcons.ArrowBack, "Close the file", close)
            Text(name, Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                var menu by remember { mutableStateOf(false) }
                ChromeAction(NiteIcons.MoreVert, "File options", { menu = true }, shown != Shown.Gone)
                DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(20.dp), containerColor = colors.surfaceContainer, tonalElevation = 0.dp,
                    shadowElevation = 2.dp, border = colors.chromeBorder()) {
                    menuItems { menu = false }
                }
            }
        }
        when (val now = shown) {
            Shown.Opening -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            Shown.Gone -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("This file is no longer on this phone.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
            is Shown.Pages -> Pages(now.pdf)
            is Shown.Photo -> {
                var zoom by remember { mutableFloatStateOf(1f) }
                var move by remember { mutableStateOf(Offset.Zero) }
                val pinch = rememberTransformableState { change, pan, _ -> zoom = (zoom * change).coerceIn(1f, 5f); move = if (zoom == 1f) Offset.Zero else move + pan }
                Image(now.image.asImageBitmap(), name, Modifier.fillMaxSize().clipToBounds()
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom = if (zoom > 1.2f) 1f else 2.5f; move = Offset.Zero }) }
                    .transformable(pinch).graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = move.x; translationY = move.y })
            }
            is Shown.Words -> SelectionContainer {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 40.dp)) {
                    items(now.parts) { (page, text) ->
                        if (page != null) Text("Page $page", Modifier.padding(top = 20.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        Text(text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** Pages as wide as the screen; pinch or double-tap to come closer. */
@Composable
private fun Pages(pdf: PdfPages) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val room = maxWidth
    val pixels = with(LocalDensity.current) { room.roundToPx() } - with(LocalDensity.current) { 32.dp.roundToPx() }
    var zoom by remember { mutableFloatStateOf(1f) }
    val pinch = rememberTransformableState { change, _, _ -> zoom = (zoom * change).coerceIn(1f, 4f) }
    // Drawn finer once, not at every step of a pinch.
    val width = if (zoom > 1.2f) pixels * 2 else pixels
    LazyColumn(
        Modifier.fillMaxSize().transformable(pinch, canPan = { false })
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom = if (zoom > 1.2f) 1f else 2.2f }) }
            .horizontalScroll(rememberScrollState()).width(room * zoom),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(pdf.count) { index ->
            var page by remember { mutableStateOf<Bitmap?>(null) }
            var failed by remember { mutableStateOf(false) }
            LaunchedEffect(width) {
                try { pdf.page(index, width)?.let { page = it } } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
            }
            val image = page
            if (image != null) Image(image.asImageBitmap(), "Page ${index + 1} of ${pdf.count}", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            else Box(Modifier.fillMaxWidth().aspectRatio(.7f).background(selectedChrome()), contentAlignment = Alignment.Center) {
                if (failed) Text("Page ${index + 1} can't be shown", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

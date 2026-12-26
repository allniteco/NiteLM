package com.allniteco.nitelm.ui

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allniteco.nitelm.core.Destination
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.UiState
import com.allniteco.nitelm.distribution.Brand
import com.allniteco.nitelm.distribution.DownloadPhase
import com.allniteco.nitelm.distribution.Fit
import com.allniteco.nitelm.distribution.FoundRepository
import com.allniteco.nitelm.distribution.HuggingFaceSearch
import com.allniteco.nitelm.distribution.HuggingFaceTransfer
import com.allniteco.nitelm.distribution.ModelArtifact
import com.allniteco.nitelm.distribution.ModelCatalog
import com.allniteco.nitelm.distribution.ModelDownload
import com.allniteco.nitelm.distribution.ModelPage
import com.allniteco.nitelm.distribution.bestFor
import com.allniteco.nitelm.distribution.fit
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.launch

/** The store's search and place in the list, kept while a model is looked at. */
@Stable
internal class StoreSearch {
    var query by mutableStateOf("")
    var brand by mutableStateOf<Brand?>(null)
    var online by mutableStateOf<List<FoundRepository>?>(null)
    var next by mutableStateOf<String?>(null)
    /** The model being looked at, with all its versions. */
    var page by mutableStateOf<ModelPage?>(null)
    val list = LazyListState()
}

private val brandMarks = mutableMapOf<Brand, ImageVector>()
private fun Brand.icon() = brandMarks.getOrPut(this) {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(mark).toNodes(), PathFillType.EvenOdd, fill = SolidColor(Color.Black)).build()
}

/** A maker's mark in the text's own colour; the first letter when the maker is not known. */
@Composable
internal fun BrandMark(brand: Brand?, name: String, size: Dp = 44.dp) {
    Box(Modifier.size(size).clip(ContinuousRoundedShape(size * .28f)).background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
        if (brand != null) Icon(brand.icon(), null, Modifier.size(size * .54f), tint = MaterialTheme.colorScheme.onSurface)
        else Text(name.first { it.isLetterOrDigit() }.uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** "1.7B · Q4_K_M · 1.11 GB", without what is not known. */
private fun facts(vararg parts: String) = parts.filter { it.isNotEmpty() }.joinToString(" · ")
internal fun sizeOf(bytes: Long) = if (bytes < 1_000_000_000) "${(bytes + 500_000) / 1_000_000} MB" else String.format(Locale.ROOT, "%.1f GB", bytes / 1e9)
private fun countOf(n: Long) = when {
    n >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", n / 1e6)
    n >= 1_000 -> "${n / 1000}K"
    else -> "$n"
}

/** How it gets on with this phone: a filled dot, a ring or a dash, always with the words. */
@Composable
private fun FitLine(fit: Fit?, after: String) {
    val color = if (fit == Fit.Good) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (fit != null) Text(when (fit) { Fit.Good -> "●"; Fit.Tight -> "○"; Fit.TooLarge -> "–" }, style = MaterialTheme.typography.labelSmall, color = color,
            modifier = Modifier.clearAndSetSemantics { })
        Text(facts(fit?.label.orEmpty(), after), style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
internal fun ModelRow(
    name: String, line: String, brand: Brand?, fit: Fit?, after: String = "", badge: String? = null,
    installed: Boolean = false, onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BrandMark(brand, name)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (badge != null) Text(badge, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (fit != null || after.isNotEmpty()) FitLine(fit, after)
        }
        if (installed) Icon(NiteIcons.CheckCircle, "Installed", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
        else if (onClick != null) Icon(NiteIcons.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The three models AllNite Co. has checked, by what they are good for. */
private val tierNames = listOf("Lightweight", "Balanced", "Powerful")

internal val ModelArtifact.line get() = facts(parameters, quant, sizeOf(bytes))
private val ModelArtifact.tested get() = if (enabled) "Checked by AllNite Co." else "Not tested yet"

private fun LazyListScope.rows(title: String, models: List<ModelArtifact>, ram: Long, s: UiState, open: (ModelArtifact) -> Unit) {
    if (models.isEmpty()) return
    item("title-$title") { Section(title) }
    item("rows-$title") {
        Panel(tiles = true) {
            models.forEachIndexed { i, model ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ModelRow(model.name, model.line, model.brand, fit(model.bytes, ram), model.tested,
                    installed = s.models.any { it.sha256 == model.sha256 }) { open(model) }
            }
        }
    }
}

@Composable
internal fun ModelsScreen(s: UiState, vm: NiteViewModel, store: StoreSearch, details: (ModelArtifact) -> Unit, go: (Destination) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ram = remember { device(context).ram }
    val query = store.query
    val online = store.online
    val typed = query.trim()
    val link = remember(query) { HuggingFaceSearch.repositoryIn(query) }
    var busy by remember { mutableStateOf<String?>(null) }
    fun ask(what: String, work: suspend () -> Unit) {
        if (busy != null) return
        busy = what
        scope.launch {
            try { work() } catch (e: IOException) { vm.notice(e.message ?: "Hugging Face could not be reached") } finally { busy = null }
        }
    }
    fun show(model: ModelArtifact) { store.page = null; details(model) }
    fun openRepository(id: String) = ask(id) { HuggingFaceSearch.page(id).let { store.page = it; details(it.files.bestFor(ram)!!) } }
    fun search(words: String) = ask("search") { HuggingFaceSearch.search(words).let { store.online = it.models; store.next = it.next } }
    fun edit(text: String) { store.query = text; store.online = null; store.next = null }
    fun submit() { if (link != null) openRepository(link) else if (typed.isNotEmpty()) search(typed) }

    val models = remember(query, store.brand) { ModelCatalog.filter(query).filter { store.brand == null || it.brand == store.brand } }
    val tiers = remember { ModelCatalog.artifacts.filter { it.enabled } }
    val best = remember(ram) { tiers.lastOrNull { fit(it.bytes, ram) == Fit.Good } ?: ModelCatalog.reference }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("model-store-list"), store.list,
        contentPadding = PaddingValues(top = LocalPageTopPadding.current, bottom = LocalPageBottomPadding.current + 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Heading("AI Model Store", "Download a model once, then chat without the internet") }
        item {
            OutlinedTextField(
                query, ::edit, Modifier.fillMaxWidth(), shape = ContinuousRoundedShape(20.dp),
                leadingIcon = { Icon(NiteIcons.Search, null) },
                trailingIcon = if (query.isEmpty()) null else { { ActionIcon(NiteIcons.Close, "Clear model search", { edit("") }) } },
                singleLine = true, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                placeholder = { Text("Search, or paste a Hugging Face link", maxLines = 1, overflow = TextOverflow.Ellipsis) }, colors = niteFieldColors())
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(store.brand == null, { store.brand = null; store.online = null }, { Text("All") }) }
                items(ModelCatalog.brands, key = { it.name }) { b ->
                    FilterChip(store.brand == b, { store.brand = b.takeIf { store.brand != b }; store.online = null }, { Text(b.title) },
                        leadingIcon = { Icon(b.icon(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface) })
                }
            }
        }
        if (typed.isEmpty() && store.brand == null) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ go(Destination.Installed) }, Modifier.weight(1f)) { Text("Installed") }
                    OutlinedButton({ go(Destination.Downloads) }, Modifier.weight(1f)) { Text("Downloads") }
                }
            }
            item { Section("For this phone") }
            item("best") { ModelDownloadPanel(best, s, vm, go, "Recommended · ${tierNames[tiers.indexOf(best)]}") }
            item("tiers") {
                Panel(tiles = true) {
                    (tiers - best).forEachIndexed { i, model ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        ModelRow(model.name, model.about, model.brand, fit(model.bytes, ram), sizeOf(model.bytes), tierNames[tiers.indexOf(model)],
                            s.models.any { it.sha256 == model.sha256 }) { show(model) }
                    }
                }
            }
        }
        if (link != null) item("link") {
            Panel(tiles = true) { RowItem("Open $link", if (busy == link) "Reading its versions…" else "Show every version on Hugging Face", NiteIcons.Search) { openRepository(link) } }
        }
        val known = ModelCatalog.brands.map { b -> b.title to models.filter { it.brand == b } } + ("Other makers" to models.filter { it.brand == null })
        for ((title, group) in known) rows(title, group, ram, s, ::show)
        if (models.isEmpty() && online == null && link == null) item { Note("None of the listed models match.") }

        item("online-title") { Section("On Hugging Face") }
        if (online == null) item("online") {
            val words = typed.ifEmpty { store.brand?.search.orEmpty() }
            val name = typed.ifEmpty { store.brand?.title.orEmpty() }
            Panel(tiles = true) {
                RowItem(if (busy == "search") "Searching…" else if (name.isEmpty()) "Browse popular models" else "Search for “$name”",
                    if (words.isEmpty()) "Thousands more, newest makers included. Contacts huggingface.co." else "Sends only these words to huggingface.co", NiteIcons.Search) { search(words) }
            }
        } else if (online.isEmpty()) item("online-none") { Note("Nothing there that NiteLM can run.") }
        else {
            items(online, key = { it.id }) { found ->
                Panel(tiles = true) {
                    ModelRow(found.name, facts(found.size, if (found.context > 0) "${countOf(found.context.toLong())} context" else "", "${countOf(found.downloads)} downloads"),
                        found.brand, null, if (busy == found.id) "Reading its versions…" else "Shared by ${found.id.substringBefore('/')}") { openRepository(found.id) }
                }
            }
            store.next?.let { next ->
                item("more") {
                    TextButton({ ask("search") { HuggingFaceSearch.more(next).let { page -> store.online = (online + page.models).distinctBy { it.id }; store.next = page.next } } }) {
                        Text(if (busy == "search") "Loading…" else "Show more")
                    }
                }
            }
        }
        item { Panel(tiles = true) { RowItem("Import model", "Use a GGUF file you already have", NiteIcons.FileOpen) { go(Destination.Import) } } }
    }
}

@Composable
internal fun ModelDownloadPanel(model: ModelArtifact, state: UiState, vm: NiteViewModel, go: (Destination) -> Unit, badge: String? = null) {
    val context = LocalContext.current
    val download by remember(model.sha256) { vm.download(model) }.collectAsStateWithLifecycle(ModelDownload())
    val info = remember(download.phase) { device(context) }
    val remaining = if (download.phase == DownloadPhase.Completed) model.bytes else (model.bytes - download.bytes).coerceAtLeast(0)
    val arm64 = Build.SUPPORTED_ABIS.contains("arm64-v8a")
    val hasSpace = HuggingFaceTransfer.checkSpace(info.freeDisk, remaining)
    val installed = state.models.firstOrNull { it.sha256 == model.sha256 }
    val phase = if (download.phase == DownloadPhase.Completed && installed == null) DownloadPhase.Idle else download.phase
    val fit = fit(model.bytes, info.ram)
    var consent by rememberSaveable { mutableStateOf(false) }
    Panel {
        Column(Modifier.offset(x = (-14).dp)) { ModelRow(model.name, model.line, model.brand, fit, model.tested, badge) }
        if (!arm64) Note("Requires a 64-bit ARM device") else if (installed == null && !hasSpace) Note("Needs ${sizeOf(remaining)} of free storage. This phone has ${sizeOf(info.freeDisk)}.")
        if (installed != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.model?.sha256 == model.sha256) TextButton({ go(Destination.Chat) }) { Text("In use. Open chat") }
            else Button({ vm.activate(installed) }, enabled = !state.modelBusy && !state.generating) { Text(if (state.modelBusy) "Loading…" else "Use this model") }
            TextButton({ go(Destination.Installed) }) { Text("Manage") }
        } else {
            val status = when (phase) {
                DownloadPhase.Idle -> null
                DownloadPhase.Queued -> "Queued · waiting for network or retry"
                DownloadPhase.Downloading -> "Downloading"
                DownloadPhase.Verifying -> "Verifying model"
                DownloadPhase.Paused -> "Paused"
                DownloadPhase.Completed -> "Installed"
                DownloadPhase.Failed -> download.message ?: "Download failed"
                DownloadPhase.Discarding -> "Discarding partial download"
            }
            if (status != null) Note(status)
            if (phase != DownloadPhase.Idle && (download.bytes > 0 || phase == DownloadPhase.Downloading)) {
                LinearProgressIndicator({ (download.bytes.toDouble() / model.bytes).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                if (download.phase == DownloadPhase.Downloading && download.bytesPerSecond > 0) {
                    val rate = String.format(Locale.ROOT, "%.1f MB/s", download.bytesPerSecond / 1e6)
                    val eta = (remaining + download.bytesPerSecond - 1) / download.bytesPerSecond
                    Note("${sizeOf(download.bytes)} of ${sizeOf(model.bytes)} · $rate · ${eta / 60}m ${eta % 60}s left")
                } else Note("${sizeOf(download.bytes)} of ${sizeOf(model.bytes)}")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (phase) {
                    DownloadPhase.Queued, DownloadPhase.Downloading, DownloadPhase.Verifying -> {
                        TextButton({ vm.pauseDownload(model) }) { Text("Pause") }
                        TextButton({ vm.cancelDownload(model) }) { Text("Cancel download") }
                    }
                    DownloadPhase.Idle, DownloadPhase.Paused, DownloadPhase.Failed -> {
                        // Agreed to once: carrying on with the same file needs no second question.
                        Button({ if (phase == DownloadPhase.Idle) consent = true else vm.startDownload(model) }, enabled = state.ready && arm64 && hasSpace) {
                            Text(if (phase == DownloadPhase.Paused || phase == DownloadPhase.Failed && download.bytes > 0) "Resume" else if (phase == DownloadPhase.Failed) "Retry" else "Download")
                        }
                        if (phase != DownloadPhase.Idle && download.bytes > 0) TextButton({ vm.cancelDownload(model) }) { Text("Discard partial") }
                    }
                    DownloadPhase.Completed, DownloadPhase.Discarding -> Unit
                }
            }
        }
    }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Download ${model.label}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${sizeOf(model.bytes)} from Hugging Face. It can use mobile data and continues in the background. Chat then runs on this phone, offline.")
                if (fit == Fit.TooLarge) Text("This is larger than this phone's memory can comfortably hold. It may not start.")
                if (!model.enabled) Text("AllNite Co. has not tested this model. It may be slow, answer poorly or fail to start.")
                Text("License: ${model.license}. By using the model you follow its maker's terms.")
            }
        },
        confirmButton = { TextButton({ consent = false; vm.startDownload(model) }) { Text("Download model") } },
        dismissButton = { TextButton({ consent = false }) { Text("Cancel") } },
    )
}

/** One model: the version that suits this phone, every other version, and where it comes from. */
@Composable
internal fun ModelDetails(artifact: ModelArtifact, store: StoreSearch, s: UiState, vm: NiteViewModel, choose: (ModelArtifact) -> Unit, go: (Destination) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ram = remember { device(context).ram }
    val page = store.page?.takeIf { it.id == artifact.repository }
    var busy by remember { mutableStateOf(false) }
    Page {
        Heading(artifact.name, artifact.about)
        ModelDownloadPanel(artifact, s, vm, go)
        Section("Versions")
        if (page == null) Panel(tiles = true) {
            RowItem(if (busy) "Reading its versions…" else "See every version", "Smaller is lighter, larger is more precise. Contacts huggingface.co.", NiteIcons.Layers) {
                if (!busy) { busy = true; scope.launch { try { store.page = HuggingFaceSearch.page(artifact.repository) } catch (e: IOException) { vm.notice(e.message ?: "Hugging Face could not be reached") } finally { busy = false } } }
            }
        } else {
            val best = remember(page) { page.files.bestFor(ram) }
            Panel(tiles = true) {
                page.files.forEachIndexed { i, file ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 18.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    val here = file.sha256 == artifact.sha256
                    Row(
                        Modifier.fillMaxWidth().selectable(here, role = Role.RadioButton) {
                            choose(file.copy(name = artifact.name, publisher = artifact.publisher, license = artifact.license.takeIf { it != "See the model page" } ?: file.license))
                        }.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(file.quant, style = MaterialTheme.typography.bodyLarge, fontWeight = if (here) FontWeight.SemiBold else FontWeight.Normal)
                            FitLine(fit(file.bytes, ram), if (file == best) "Best for this phone" else "")
                        }
                        Text(sizeOf(file.bytes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RadioButton(here, null)
                    }
                }
            }
        }
        Section("About this model")
        Panel(tiles = true) {
            RowItem("Made by", artifact.brand?.title ?: artifact.publisher)
            if (page != null) {
                HorizontalDivider()
                RowItem("Shared by", "${page.id.substringBefore('/')} · ${countOf(page.downloads)} downloads")
                if (page.context > 0) { HorizontalDivider(); RowItem("Remembers up to", "${countOf(page.context.toLong())} tokens. NiteLM uses less, to suit your phone.") }
            }
            HorizontalDivider()
            RowItem("License", artifact.license)
            HorizontalDivider()
            RowItem("Checked by AllNite Co.", if (artifact.enabled) "Yes, on a phone" else "Not yet. It may be slow or fail to start.")
            HorizontalDivider()
            RowItem("Direct link", artifact.url.substringAfter("https://").replace(artifact.revision, artifact.revision.take(7)), NiteIcons.Share, onClick = {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, artifact.url), "Share link"))
            })
        }
        TextButton({ go(Destination.Models) }) { Text("Back to Model Store") }
    }
}

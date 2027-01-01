package com.allniteco.nitelm.core

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.net.Uri
import java.io.IOException
import com.allniteco.nitelm.distribution.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

data class UiState(val ready: Boolean = false, val conversations: List<Conversation> = emptyList(), val preferences: Preferences = Preferences(), val activeId: String? = null, val generating: Boolean = false, val notice: String? = null, val storageError: Boolean = false,
    val models: List<LocalModel> = emptyList(), val model: LocalModel? = null,
    val selection: ModelSelection? = null, val copiedBytes: Long = 0,
    val runtime: RuntimeState = RuntimeState.NoModel, val modelBusy: Boolean = false,
    val metrics: InferenceMetrics? = null, val loadMs: Long? = null,
    val streamingId: String? = null, val saveFailed: Boolean = false,
    /** The model last activated by the person; it is loaded again by itself whenever none is loaded. */
    val rememberedModel: String? = null, val thinking: Boolean = true,
    /** NiteLM's colour, by name (see `Tint`); null until one is chosen. */
    val tint: String? = null,
    /** Questions are looked up on the web before they are answered. Off until the person turns it on. */
    val web: Boolean = false,
    /** The installed models, by SHA-256, whose picture part is installed too. */
    val seeing: Set<String> = emptySet(),
    /** The next new chat is a temporary one. */
    val temporary: Boolean = false,
    /** The skill of the next new chat. */
    val nextSkill: String? = null,
    val toolsOff: Set<Tool> = emptySet(),
    /** The next question is looked up with a deep search. */
    val deep: Boolean = false) {
    /** The skill in use on screen. */
    val skill get() = active.let { if (it == null) nextSkill else it.skill }
    val active get() = conversations.firstOrNull { it.id == activeId }
    /** A message can be sent now: the remembered model is loaded first if it is not already. */
    val canSend get() = ready && !storageError && !generating &&
        ((model != null && !modelBusy) || (model == null && models.any { it.sha256 == rememberedModel } &&
            (!modelBusy || runtime == RuntimeState.Loading)))
}
class NiteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LocalStore(app)
    private val engine = NativeEngine(app)
    private val models = ModelRepository(app)
    private val downloads = ModelDownloads(app)
    private val power = app.getSystemService(PowerManager::class.java)
    private var cancelRequested = false
    private var importJob: Job? = null
    private var idleJob: Job? = null
    private var aheadJob: Job? = null
    private var foreground = false
    private var pendingRestriction: RuntimeState? = null
    private val mainExecutor = java.util.concurrent.Executor { command -> android.os.Handler(android.os.Looper.getMainLooper()).post(command) }
    private val thermalListener = if (Build.VERSION.SDK_INT >= 29) PowerManager.OnThermalStatusChangedListener { status ->
        if (status >= PowerManager.THERMAL_STATUS_SEVERE) restrict(RuntimeState.ThermalRestricted)
    } else null
    private val memoryListener = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        override fun onLowMemory() = restrict(RuntimeState.ResourceLimited)
        override fun onTrimMemory(level: Int) {
            if (level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW..ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
                restrict(RuntimeState.ResourceLimited)
        }
    }
    private val mutable = MutableStateFlow(UiState())
    private val preview = MutableStateFlow("")
    val streamingPreview = preview.asStateFlow()
    val state = mutable.asStateFlow()
    private val writes = Channel<Snapshot>(Channel.CONFLATED)
    // Kept apart from the conversation file: a tiny settings file that survives restarts and app updates.
    private val runtimePrefs = app.getSharedPreferences("nitelm-runtime", android.content.Context.MODE_PRIVATE)
    val library = Library(app, viewModelScope, ::notice)
    /** Text shared from another app, waiting to be put in the message field. */
    private val incoming = MutableStateFlow<String?>(null)
    val shared = incoming.asStateFlow()
    /** What a shortcut or the widget opened the app for, until the screen has done it. */
    internal val quick = MutableStateFlow<com.allniteco.nitelm.Quick?>(null)
    /** Models the person found on Hugging Face and started downloading. */
    private val foundModels = MutableStateFlow(runtimePrefs.getStringSet(FOUND, emptySet()).orEmpty().mapNotNull(ModelArtifact::fromJson))
    internal val found = foundModels.asStateFlow()
    /** Each answer's stages and reasoning, kept for this session by message id. */
    val traces = androidx.compose.runtime.mutableStateMapOf<String, Trace>()
    /** A message sent while the remembered model was still loading; it runs as soon as the model is ready. */
    private var pendingGeneration: Pair<Conversation, String>? = null
    /** The spoken style for [pendingGeneration] when it came from NiteLM Live. */
    private var pendingVoice: String? = null
    /** Talk is open: the next question is a spoken one, and the chat is read ahead for that. */
    private var talking = false
    init {
        mutable.update { it.copy(rememberedModel = runtimePrefs.getString(LAST_MODEL, null),
            thinking = runtimePrefs.getBoolean(THINKING, true),
            tint = runtimePrefs.getString(TINT, null), web = runtimePrefs.getBoolean(WEB, false),
            toolsOff = runtimePrefs.getStringSet(TOOLS_OFF, emptySet()).orEmpty().mapNotNullTo(mutableSetOf()) { name -> Tool.entries.firstOrNull { t -> t.name == name } }) }
        app.registerComponentCallbacks(memoryListener)
        if (Build.VERSION.SDK_INT >= 29 && thermalListener != null)
            power.addThermalStatusListener(mainExecutor, thermalListener)

        viewModelScope.launch {
            val installedModels = async(Dispatchers.IO) {
                models.clearInterruptedImport()
                LegacyRecovery.clearInterruptedExport(app)
                models.installed().let { it to it.seeing() }
            }
            val saved = withContext(Dispatchers.IO) {
                try { store.read() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            }
            library.load()
            val chats = saved?.conversations.orEmpty().let { all -> if (saved?.keepsFiles != false) all else all.map { it.withEarlierFiles(library.state.value.documents) } }
            val (installed, seeing) = installedModels.await()
            mutable.update { state ->
                val runtime = if (installed.isEmpty()) RuntimeState.NoModel else RuntimeState.Available
                if (saved != null) state.copy(ready = true, conversations = chats,
                    preferences = saved.preferences, activeId = saved.activeId?.takeIf { id -> saved.conversations.any { it.id == id } },
                    models = installed, seeing = seeing, runtime = runtime)
                else state.copy(ready = true, storageError = true, models = installed, seeing = seeing, runtime = runtime,
                    notice = "Saved data could not be read. Writes are disabled to protect it.")
            }
            // The file of a temporary chat that was open when the app was closed.
            if (saved != null) library.forget { id -> saved.conversations.none { it.id == id } }
            ensureModel()
        }
        viewModelScope.launch {
            // Keeps the process in the foreground while an answer or a model load is under way, so leaving the app
            // never cuts it off.
            mutable.map { it.generating || (it.modelBusy && it.runtime == RuntimeState.Loading) }
                .distinctUntilChanged().collect { GenerationService.keep(app, it) }
        }
        viewModelScope.launch {
            downloads.finished().collect { refreshInstalled() }
        }
        viewModelScope.launch(Dispatchers.IO) {
            for (snapshot in writes) {
                try {
                    store.write(snapshot)
                    mutable.update { it.copy(saveFailed = false) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    mutable.update { it.copy(saveFailed = true) }
                }
            }
        }
    }
    private fun List<LocalModel>.seeing() = filter { models.eyes(it) != null }.mapTo(mutableSetOf()) { it.sha256 }
    private suspend fun refreshInstalled() {
        val (installed, seeing) = withContext(Dispatchers.IO) { models.installed().let { it to it.seeing() } }
        mutable.update { state ->
            val updated = state.copy(models = installed, seeing = seeing)
            if (state.modelBusy || state.generating) updated else updated.copy(runtime = restingState(updated))
        }
    }
    fun retrySave() = save()

    fun retryRead() {
        if (!mutable.value.storageError) return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try { store.read() } catch (_: Exception) { null }
            }
            if (saved == null) {
                notice("Saved data is still unreadable. The original file was preserved.")
            } else {
                mutable.update { state ->
                    if (!state.storageError) state else state.copy(conversations = saved.conversations, preferences = saved.preferences,
                        activeId = saved.activeId?.takeIf { id -> saved.conversations.any { it.id == id } },
                        storageError = false, saveFailed = false)
                }
            }
        }
    }
    private fun save() {
        val s = mutable.value
        if (s.ready && !s.storageError) writes.trySend(Snapshot(s.conversations, s.preferences, s.activeId).toKeep())
    }
    fun preferences(transform: (Preferences)->Preferences) {
        val before = mutable.value.preferences
        mutable.update { it.copy(preferences = transform(it.preferences)) }
        save()
        // Another mode or context length starts the model's memory anew.
        if (mutable.value.preferences.let { it.mode != before.mode || it.context != before.context }) readAhead()
    }
    fun notice(text: String?) { mutable.update { it.copy(notice=text) } }
    fun open(id: String?) {
        val s = mutable.value
        if (s.generating && s.activeId != id) { notice("Stop the current generation before changing conversations."); return }
        if (s.activeId != id) reader.stop()
        // Leaving a temporary chat is the end of it, and of the files added to it.
        val ended = s.conversations.filter { it.temporary && it.id != id }.mapTo(mutableSetOf()) { it.id }
        mutable.update { it.copy(activeId = id, temporary = false, nextSkill = null, deep = false, conversations = if (ended.isEmpty()) it.conversations else it.conversations.filterNot { c -> c.id in ended }) }
        save()
        if (ended.isNotEmpty()) library.forget { it in ended }
        readAhead()
    }

    /** Makes the empty chat on screen, and so what is written in it, temporary or not. */
    fun setTemporary(on: Boolean) = mutable.update { s ->
        s.copy(temporary = on, conversations = s.conversations.map { if (it.id == s.activeId && it.messages.isEmpty()) it.copy(temporary = on) else it })
    }
    /** Answers the chat on screen with skill [id] from now on; null for none. */
    fun setSkill(id: String?) {
        val chat = mutable.value.active
        if (chat == null) mutable.update { it.copy(nextSkill = id) } else modify(chat.id) { it.copy(skill = id) }
        // What the model had read began with the other instructions.
        readAhead()
    }

    /** Deletes the person's own [skill] with its files. Chats that used it carry on without. */
    fun deleteSkill(skill: Skill) = library.change { d -> d.copy(skills = d.skills.filter { it.id != skill.id }, documents = d.documents.filter { it.project != skill.files }) }

    fun modify(id: String, transform: (Conversation)->Conversation) { mutable.update { s -> s.copy(conversations=s.conversations.map { if(it.id==id) transform(it) else it }) }; save() }
    fun delete(id: String) { if(mutable.value.generating && mutable.value.activeId==id) return; mutable.update { it.copy(conversations=it.conversations.filterNot { c->c.id==id }, activeId=it.activeId.takeUnless { a->a==id }) }; save(); library.forget { it == id } }
    fun branch(id: String, throughMessage: String? = null) {
        if (mutable.value.generating) return
        val original = mutable.value.conversations.firstOrNull { it.id == id } ?: return
        val branch = original.branch()
        val result = if (throughMessage == null) branch else {
            val index = original.messages.indexOfFirst { it.id == throughMessage }
            if (index < 0) return
            branch.copy(messages = branch.messages.take(index + 1))
        }
        library.share(id, result.id)
        mutable.update { it.copy(conversations = it.conversations + result, activeId = result.id) }
        save()
    }

    fun duplicate(id: String) {
        if (mutable.value.generating) return
        val original = mutable.value.conversations.firstOrNull { it.id == id } ?: return
        val copy = original.branch().copy(title = "${original.title} (copy)", parentId = null)
        library.share(id, copy.id)
        mutable.update { it.copy(conversations = it.conversations + copy, activeId = copy.id) }
        save()
    }
    fun clear() { if(mutable.value.generating) return; mutable.update { it.copy(conversations=emptyList(),activeId=null) }; save(); library.forget { true } }
    fun select(uri: Uri) {
        modelOperation(RuntimeState.Validating) {
            val selected = withContext(Dispatchers.IO) { models.selection(uri) }
            mutable.update { it.copy(selection = selected, runtime = restingState(it)) }
        }
    }

    fun importModel() {
        val selected = mutable.value.selection?.takeIf { it.preflightError == null } ?: return
        modelOperation(RuntimeState.Importing) {
            importJob = currentCoroutineContext().job
            var lastUpdate = 0L
            val model = withContext(Dispatchers.IO) {
                models.import(selected, { copied ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUpdate >= 100) {
                        lastUpdate = now
                        mutable.update { it.copy(copiedBytes = copied) }
                    }
                }) { file ->
                    mutable.update { it.copy(runtime = RuntimeState.Validating) }
                    unloadCurrent()
                    if (!engine.load(file, false, mutable.value.preferences.context))
                        throw CancellationException("Model import cancelled")
                }
            }
            mutable.update { it.copy(models = it.models + model, selection = null, runtime = RuntimeState.Available) }
        }
    }

    internal fun download(artifact: ModelArtifact) = downloads.observe(artifact)
    internal fun startDownload(artifact: ModelArtifact) {
        if (ModelCatalog.artifacts.none { it.sha256 == artifact.sha256 }) keepFound { found -> found.filter { it.sha256 != artifact.sha256 } + artifact }
        downloads.start(artifact)
    }
    internal fun pauseDownload(artifact: ModelArtifact) = downloads.pause(artifact)
    internal fun cancelDownload(artifact: ModelArtifact) {
        downloads.discard(artifact)
        keepFound { found -> found.filter { it.sha256 != artifact.sha256 } }
    }
    private fun keepFound(change: (List<ModelArtifact>) -> List<ModelArtifact>) {
        foundModels.update(change)
        runtimePrefs.edit().putStringSet(FOUND, foundModels.value.mapTo(mutableSetOf()) { it.toJson() }).apply()
    }

    /** Adds a file to the open conversation, starting one if none is open. */
    fun attach(uri: Uri) { openChat()?.let { library.add(uri, it, null) } }
    fun attachFromWeb(request: String) { openChat()?.let { library.addFromWeb(request, it) } }

    /** The open chat's id; a new chat when none is open. */
    private fun openChat(): String? {
        val s = mutable.value
        if (!s.ready) return null
        val chat = s.active ?: Conversation(temporary = s.temporary, skill = s.nextSkill).also { new ->
            mutable.update { it.copy(nextSkill = null, conversations = it.conversations + new, activeId = new.id) }
            save()
        }
        return chat.id
    }

    /** Text or a file sent here from another app opens a new conversation; nothing is sent until the person does. */
    fun receive(text: String?, file: Uri?) {
        viewModelScope.launch {
            state.first { it.ready }
            if (!mutable.value.generating) open(null)
            if (file != null) attach(file)
            incoming.value = text?.take(60_000)?.takeIf { it.isNotBlank() }
        }
    }
    fun sharedTaken() { incoming.value = null }

    fun activate(model: LocalModel) = modelOperation(RuntimeState.Loading) {
        val start = SystemClock.elapsedRealtime()
        importJob = currentCoroutineContext().job
        val source = withContext(Dispatchers.IO) { models.verifiedFile(model) }
        unloadCurrent()
        val loaded = engine.load(source, true, mutable.value.preferences.context)
        if (!loaded || cancelRequested) {
            engine.unload()
            mutable.update { it.copy(runtime = RuntimeState.Cancelled) }
        } else {
            withContext(Dispatchers.IO) { runtimePrefs.edit().putString(LAST_MODEL, model.sha256).commit() }
            mutable.update { it.copy(model = model, runtime = RuntimeState.Ready, loadMs = SystemClock.elapsedRealtime() - start,
                rememberedModel = model.sha256) }
        }
    }

    /** Loads the model the person last activated whenever none is loaded, so it never has to be activated twice. */
    fun ensureModel() {
        val s = mutable.value
        if (!s.ready || s.model != null || s.modelBusy || s.generating) return
        s.models.firstOrNull { it.sha256 == s.rememberedModel }?.let(::activate)
    }

    fun setThinking(on: Boolean) {
        runtimePrefs.edit().putBoolean(THINKING, on).apply()
        mutable.update { it.copy(thinking = on) }
    }

    /** Reads answers aloud with the phone's own voices. */
    internal val reader = ReadAloud(app, viewModelScope, ::notice)

    fun backup(uri: Uri) = moveData("The backup could not be written. Choose another place and try again.") {
        val s = mutable.value
        writeBackup(getApplication(), uri, Snapshot(s.conversations, s.preferences).toKeep(), library)
        "Backup saved. It is not encrypted, so keep it somewhere private."
    }

    fun restore(uri: Uri) = moveData("This file is not a NiteLM backup, or it is damaged. Nothing was changed.") {
        val saved = readBackup(getApplication(), uri, library)
        var added = 0
        mutable.update { s ->
            val (all, count) = s.conversations.withRestored(saved.conversations)
            added = count
            s.copy(conversations = all, preferences = s.preferences.copy(
                localName = s.preferences.localName.ifBlank { saved.preferences.localName },
                customInstructions = s.preferences.customInstructions.ifBlank { saved.preferences.customInstructions }))
        }
        save()
        "Restored. " + when (added) { 0 -> "Every chat in the backup was already here."; 1 -> "1 chat was added."; else -> "$added chats were added." }
    }

    private fun moveData(failure: String, work: suspend () -> String) {
        if (!mutable.value.ready || mutable.value.storageError) return notice("Saved data is unavailable right now.")
        viewModelScope.launch {
            notice(try { withContext(Dispatchers.IO) { work() } } catch (e: CancellationException) { throw e } catch (_: Exception) { failure })
        }
    }

    /** Whether the person has read what a web search sends, and to whom. */
    val webExplained get() = runtimePrefs.contains(WEB)

    /** Turns web search over; false when the person has not yet read what it sends. Asks the state itself: a screen's copy may be old. */
    fun toggleWeb(): Boolean {
        val on = state.value.web
        if (!on && !webExplained) return false
        setWeb(!on)
        return true
    }

    fun setWeb(on: Boolean) {
        runtimePrefs.edit().putBoolean(WEB, on).apply()
        mutable.update { it.copy(web = on) }
    }

    /** Whether the person has read what a deep search sends, and to whom. */
    val deepExplained get() = runtimePrefs.getBoolean(DEEP, false)

    /** A deep search for the next question, or not after all. Only once it has been explained. */
    fun setDeep(on: Boolean) {
        if (on) runtimePrefs.edit().putBoolean(DEEP, true).apply()
        mutable.update { it.copy(deep = on) }
    }

    /** The latest question asked with a deep search, by its message id: asking again searches the same way. */
    private var deepFor: String? = null

    fun setTool(tool: Tool, on: Boolean) {
        val off = mutable.updateAndGet { it.copy(toolsOff = if (on) it.toolsOff - tool else it.toolsOff + tool) }.toolsOff
        runtimePrefs.edit().putStringSet(TOOLS_OFF, off.mapTo(mutableSetOf()) { it.name }).apply()
    }

    /** NiteLM's colour, by name; kept with the runtime settings, outside the saved preferences. */
    fun setTint(name: String) {
        runtimePrefs.edit().putString(TINT, name).apply()
        mutable.update { it.copy(tint = name) }
    }

    fun unload() = modelOperation(RuntimeState.Unloading) {
        unloadCurrent()
        mutable.update { it.copy(runtime = restingState(it)) }
    }

    fun remove(model: LocalModel) = modelOperation(RuntimeState.Unloading) {
        if (mutable.value.model == model) unloadCurrent()
        withContext(Dispatchers.IO) {
            models.remove(model)
            if (runtimePrefs.getString(LAST_MODEL, null) == model.sha256) runtimePrefs.edit().remove(LAST_MODEL).commit()
        }
        mutable.update {
            val updated = it.copy(models = it.models - model, rememberedModel = it.rememberedModel.takeUnless { m -> m == model.sha256 })
            updated.copy(runtime = restingState(updated))
        }
    }

    private suspend fun unloadCurrent() {
        engine.unload()
        mutable.update { it.copy(model = null) }
    }

    private fun restingState(s: UiState) = when {
        s.model != null -> RuntimeState.Ready
        s.models.isNotEmpty() -> RuntimeState.Available
        else -> RuntimeState.NoModel
    }

    private fun modelOperation(phase: RuntimeState, operation: suspend () -> Unit) {
        val s = mutable.value
        if (!s.ready || s.generating || s.modelBusy) return
        idleJob?.cancel()
        engine.arm()
        cancelRequested = false
        mutable.update { it.copy(modelBusy = true, runtime = phase, copiedBytes = 0) }
        viewModelScope.launch {
            try {
                operation()
            } catch (_: CancellationException) {
                if (phase == RuntimeState.Importing) {
                    val installed = withContext(NonCancellable + Dispatchers.IO) { models.installed() }
                    mutable.update { it.copy(models = installed, runtime = RuntimeState.Cancelled) }
                } else mutable.update { it.copy(runtime = RuntimeState.Cancelled) }
            } catch (e: InferenceRestricted) {
                mutable.update { it.copy(runtime = e.state) }
                notice(e.state.label)
            } catch (e: IOException) {
                mutable.update { it.copy(runtime = RuntimeState.Error) }
                notice(e.message ?: "Model operation failed")
            } catch (_: Exception) {
                mutable.update { it.copy(runtime = RuntimeState.Error) }
                notice("Could not access or validate the selected model")
            } catch (_: LinkageError) {
                mutable.update { it.copy(runtime = RuntimeState.Error) }
                notice("The native runtime could not load on this device")
            } finally {
                importJob = null
                mutable.update { it.copy(modelBusy = false) }
                settleResources()
                if (phase == RuntimeState.Loading) pendingGeneration?.let { (conversation, prompt) ->
                    pendingGeneration = null
                    val voice = pendingVoice.also { pendingVoice = null }
                    if (mutable.value.model != null) runGeneration(conversation, prompt, voice = voice, think = thinks(voice != null))
                    else notice("The model could not be loaded. Your message is saved; send it again once a model is active.")
                }
            }
        }
    }

    fun cancelModelOperation() {
        val s = mutable.value
        if (!s.modelBusy || s.runtime !in setOf(RuntimeState.Importing, RuntimeState.Validating, RuntimeState.Loading)) return
        cancelRequested = true
        mutable.update { it.copy(runtime = RuntimeState.Cancelling) }
        engine.cancel()
        importJob?.cancel()
    }

    fun onForegrounded() {
        foreground = true
        ensureModel()
        readAhead()
    }

    /** The open chat is read before its next question comes, so the answer to that starts sooner. */
    private fun readAhead() {
        aheadJob?.cancel()
        aheadJob = viewModelScope.launch {
            // Chats and settings that are only passed through are not read.
            delay(300)
            val s = mutable.value
            if (s.model == null || s.generating || s.modelBusy) return@launch
            val c = s.active ?: Conversation(skill = s.nextSkill)
            try {
                engine.readAhead(GenerationRequest("", s.preferences.mode, c.messages, s.preferences, thinking = thinks(talking),
                    alwaysThinks = s.model.reasoning == Reasoning.Always,
                    style = library.state.value.style(c, if (talking) liveStyle(false) else null),
                    files = !talking && library.state.value.documentsFor(c).isNotEmpty(), eyes = if (talking) null else models.eyes(s.model)))
            } catch (_: IOException) {
                // Only a head start: the question itself says what is wrong, if it still is.
            }
        }
    }

    fun onBackgrounded() {
        foreground = false
        val s = mutable.value
        // An answer or a model load carries on in the background (GenerationService keeps the process up), so
        // leaving for recents and coming back never cuts it off. Only an idle context is released.
        if (s.generating || s.modelBusy) return
        aheadJob?.cancel()
        viewModelScope.launch { engine.releaseContext() }
    }

    private fun restrict(reason: RuntimeState) {
        val s = mutable.value
        if (s.generating || s.modelBusy) {
            pendingRestriction = reason
            if (s.generating) stop() else cancelModelOperation()
            notice(reason.label)
        } else if (s.model != null) {
            pendingRestriction = reason
            settleResources()
            notice(reason.label)
        }
    }

    /** [spoken]: after a spoken turn nothing is read ahead, as the voice still needs the processor. */
    private fun settleResources(spoken: Boolean = false) {
        val restriction = pendingRestriction
        pendingRestriction = null
        if (restriction != null) {
            if (mutable.value.model != null) modelOperation(RuntimeState.Unloading) {
                unloadCurrent()
                mutable.update { it.copy(runtime = restriction) }
            } else mutable.update { it.copy(runtime = restriction) }
            return
        }
        idleJob?.cancel()
        if (mutable.value.model == null) return
        idleJob = viewModelScope.launch {
            delay(300_000L)
            idleJob = null
            unload()
        }
        if (!foreground) viewModelScope.launch { engine.releaseContext() } else if (!spoken) readAhead()
    }

    /**
     * A spoken turn from NiteLM Live: answered briefly, without reasoning, in the current conversation. [replacesLast]:
     * the turn continues the last one (the person had only paused), so it takes that turn's place and its unheard answer.
     */
    fun sendLive(text: String, bangla: Boolean, replacesLast: Boolean = false): Boolean {
        val s = mutable.value
        val before = s.active ?: return send(text, liveStyle(bangla))
        // Not the fragment it continues (its send failed and stored nothing): a separate turn, never a lost one.
        val merged = before.takeIf { replacesLast && !s.generating }?.continueTurn(text) ?: return send(text, liveStyle(bangla))
        fun put(c: Conversation) = mutable.update { it.copy(conversations = it.conversations.map { old -> if (old.id == c.id) c else old }) }
        val queued = pendingGeneration
        if (queued != null) {
            if (queued.first.id != before.id || !allowsGeneration(merged, merged.messages.last().asked, s.preferences)) return false
            // The fragment is still waiting for the model to load: it waits as the whole turn instead.
            put(merged)
            pendingGeneration = merged to merged.messages.last().asked
            save()
            return true
        }
        put(merged.copy(messages = merged.messages.dropLast(1)))
        if (send(text, liveStyle(bangla))) return true
        put(before) // the whole turn could not be sent: the fragment stays as it was
        return false
    }

    /** Sends [raw] with the files that wait in the chat; with [edits], in place of that earlier message of the person's. */
    fun send(raw: String, voice: String? = null, edits: String? = null): Boolean {
        val text = raw.trim()
        val s = mutable.value
        // Spoken turns leave the files waiting: speech never stops to read them.
        val files = when {
            voice != null -> emptyList()
            edits != null -> s.active?.messages?.firstOrNull { it.id == edits }?.files.orEmpty()
            else -> library.state.value.waitingFor(s.active).map { SentFile(it.id, it.name) }
        }
        if ((text.isEmpty() && files.isEmpty()) || !s.canSend || pendingGeneration != null) return false
        if (text.length > 64_000) {
            notice("Shorten the message before sending")
            return false
        }
        val before = s.active ?: Conversation(temporary = s.temporary, skill = s.nextSkill)
        val c = (if (edits == null) before else before.beforeEdit(edits) ?: return false).appendUser(text, files)
        val prompt = c.messages.last().asked
        if (!allowsGeneration(c, prompt, s.preferences)) return false
        if (c.id != before.id) library.share(before.id, c.id)
        memoryIn(prompt)?.let {
            if (c.temporary) notice("Temporary chats add nothing to memory") else { library.remember(it); notice("Added to memory") }
        }
        if (s.deep && voice == null) {
            if (files.any { it.picture }) notice("Deep search does not work with a picture, so this answer comes without it")
            deepFor = c.messages.last().id
        }
        mutable.update { it.copy(nextSkill = null, deep = it.deep && voice != null, conversations = it.conversations.filterNot { old -> old.id == c.id } + c, activeId = c.id) }
        save()
        if (s.model == null) {
            pendingGeneration = c to prompt
            pendingVoice = voice
            ensureModel()
        } else runGeneration(c, prompt, voice = voice, think = thinks(voice != null))
        return true
    }

    /** Whether the next answer starts with reasoning: some models never do, some always do, and speech never waits for it. */
    private fun thinks(spoken: Boolean) = mutable.value.let { s ->
        when (s.model?.reasoning ?: Reasoning.Optional) {
            Reasoning.None -> false
            Reasoning.Always -> true
            Reasoning.Optional -> !spoken && s.thinking && s.preferences.mode != Mode.Lite
        }
    }

    fun regenerate() {
        val s = mutable.value
        val c = s.active ?: return
        if (s.generating || s.modelBusy || s.model == null || s.storageError) return
        val last = c.messages.indexOfLast { it.user }
        if (last < 0) return
        val request = c.copy(messages = c.messages.take(last + 1))
        runGeneration(request, request.messages.last().asked, replace = true)
    }

    fun continueResponse() {
        val s = mutable.value
        val conversation = s.active ?: return
        if (s.generating || s.modelBusy || s.model == null || s.storageError) return
        val last = conversation.messages.lastOrNull() ?: return
        if (last.user || last.demo || !last.incomplete) return
        val prompt = conversation.messages.lastOrNull { it.user }?.asked ?: return
        runGeneration(conversation, prompt, continuing = true)
    }

    private fun allowsGeneration(c: Conversation, prompt: String, p: Preferences): Boolean {
        val context = inferenceHistory(c.messages, p.useChatContext, p.context).map { it.text }
        if (!ContentSafety.allowsRequest(prompt, "${p.localName} ${p.customInstructions} ${library.personal(c)}", context)) {
            notice(ContentSafety.refusal)
            return false
        }
        return true
    }

    private fun runGeneration(c: Conversation, prompt: String, replace: Boolean = false, continuing: Boolean = false,
        round: Int = 0, think: Boolean = !continuing && thinks(spoken = false),
        messageId: String? = null, voice: String? = null) {
        // Spoken answers never wait for the web, and an answer being carried on keeps what was found for it.
        val withPicture = c.messages.last { it.user }.files.any { it.picture }
        // A question sent with a picture is about the picture.
        val deep = voice == null && !withPicture && c.messages.last { it.user }.id == deepFor
        // A file to make: the model is told how to write it, and NiteLM builds it from the answer. Speech makes none.
        val asking = c.messages.indexOfLast { it.user }
        val before = c.messages.take(asking).lastOrNull { !it.user && !it.demo }
        val request = if (voice != null || continuing) null else fileRequest(prompt, before)
        // "Save that as a PDF": the answer itself goes in, word for word.
        val copied = request?.takeIf { it.again && c.messages[asking].files.isEmpty() }?.let {
            if (before != null) before.text.takeIf(it.type::suits)
            else if (library.state.value.documentsFor(c).isEmpty()) "What should be in it? Say what it is about, for example “${it.type.label} about healthy breakfasts”." else null
        }
        val made = if (continuing) c.messages.last().made else request?.made.takeUnless { copied != null && before == null }
        val toLookUp = if (voice != null || continuing || round > 0 || withPicture || copied != null || !(mutable.value.web || deep)) null
            else linkIn(prompt) ?: webQuestion(prompt, c.messages.dropLast(1).filter { it.user && it.text.isNotBlank() }.map { it.text },
                withFiles = library.state.value.documents.any { c.id in it.chats }, outright = deep)
        val always = mutable.value.model?.reasoning == Reasoning.Always
        // Small models talk themselves out of what they just read: with a 0.8B model 7 of 12 answers from the web were
        // right after reasoning and 12 of 12 without it.
        val think = think && copied == null && (toLookUp == null || always)
        val p = mutable.value.preferences.let { base ->
            // More to read, and room to say it in one go: going on in a second round would read every page again.
            if (deep) base.copy(mode = Mode.Adaptive, context = maxOf(base.context, DEEP_CONTEXT), outputTokens = maxOf(base.outputTokens, 1024))
            else if (voice == null) base
            else base.copy(outputTokens = minOf(base.outputTokens, LIVE_OUTPUT_TOKENS))
        }.tunedFor(mutable.value.model?.architecture ?: "qwen35",
            files = voice == null && !think && (withPicture || toLookUp != null || foundFor(messageId ?: c.messages.last().id) != null ||
                library.state.value.documentsFor(c).isNotEmpty()), thinking = think)
        if ((replace || continuing) && !allowsGeneration(c, prompt, p)) {
            if (round > 0) {
                mutable.update { it.copy(generating = false, runtime = RuntimeState.Completed, streamingId = null) }
                preview.value = ""
                messageId?.let { traces[it] }?.finish(RuntimeState.Completed)
                settleResources()
            }
            return
        }
        idleJob?.cancel()
        engine.arm()
        cancelRequested = false
        val existing = c.messages.lastOrNull()?.takeIf { continuing && !it.user }
        val response = StringBuilder(existing?.text.orEmpty())
        val initialLength = response.length
        val prefix = response.toString()
        val message = existing ?: if (messageId != null) Message(messageId, false, "", made = made) else Message(user = false, text = "", made = made)
        val trace = traces[message.id]?.takeIf { round > 0 } ?: Trace(message.id).also { traces[message.id] = it }
        trace.round++
        trace.made = made
        mutable.update { it.copy(generating = true, runtime = RuntimeState.Preparing, metrics = null, streamingId = message.id) }
        preview.value = prefix
        viewModelScope.launch {
            var result = RuntimeState.Completed
            var completed = false
            var hitLimit = false
            var withheld = false
            var sources = existing?.sources.orEmpty()
            var shown = ""
            var lastPartial = SystemClock.elapsedRealtime()
            val review = ResponseReview(prefix)
            val split = ThoughtSplitter(think)
            val model = mutable.value.model?.name
            fun persist(text: String, incomplete: Boolean) {
                if (text.length <= initialLength || text.isBlank()) return
                modify(c.id) { current ->
                    val messages = when {
                        replace -> c.messages
                        current.messages.lastOrNull()?.id == message.id -> current.messages.dropLast(1)
                        else -> current.messages
                    }
                    current.copy(messages = messages + message.copy(text = text, incomplete = incomplete, sources = sources),
                        updatedAt = System.currentTimeMillis())
                }
            }
            try {
                if (toLookUp != null) lastFound = message.id to lookUp(toLookUp, prompt, trace, p.takeIf { deep }, always)
                val web = foundFor(message.id)
                var webPages = emptyList<Pair<WebPage, String>>()
                var lastReveal = 0L
                val off = mutable.value.toolsOff
                // A question about two things: each side's facts by themselves. When one side has no pages, or the model must reason, as any other.
                val sides = if (deep && !think && !continuing && web != null) sidesIn(web.question) else null
                val read = sides?.let { s -> listOf(web!!.about(s.a, s.b, s.about, SIDE_ROOM), web.about(s.b, s.a, s.about, SIDE_ROOM)) }?.takeIf { both -> both.all { it.isNotEmpty() } }
                if (read != null) { webPages = read.flatten(); sources = webPages.map { it.first.source }.distinct().take(5) }
                val guide = made?.let { madeType(it).instructions(prompt, fileRequest(prompt, before)?.edit == true) }
                (if (copied != null) flowOf(GenerationEvent.Phase(RuntimeState.Generating), GenerationEvent.Delta(copied), GenerationEvent.Completed)
                else if (read != null) compare(web!!.question, sides!!, read, p) else engine.generate(GenerationRequest(prompt, p.mode, c.messages, p, continuing, think, model, style = library.state.value.style(c, voice),
                    alwaysThinks = always, preface = { room ->
                        // Spoken answers skip files: reading passages first would hold up the reply.
                        val found = library.ground(c, prompt, room - tokens(guide.orEmpty()), files = voice == null, web = web, quick = p.mode == Mode.Lite, off = off).also { sources = it.sources; webPages = it.web; trace.file = it.passages.isNotEmpty() }.preface()
                        listOfNotNull(found, guide).joinToString("\n\n").ifEmpty { null }
                    }, off = off, files = voice == null && (withPicture || library.state.value.documentsFor(c).isNotEmpty()),
                    eyes = if (voice != null) null else mutable.value.model?.let(models::eyes), picture = library::picture)))
                    .transform<GenerationEvent, Any> { event ->
                        if (event !is GenerationEvent.Delta) { emit(event); return@transform }
                        val answer = split.feed(event.text)
                        if (answer.isNotEmpty()) review.append(answer)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastReveal >= 90) {
                            lastReveal = now
                            // Only text that has passed review is ever shown, word by word as it arrives.
                            val thought = reviewedSoFar("", split.thought) ?: throw ContentWithheld()
                            val text = reviewedSoFar(prefix, review.text) ?: throw ContentWithheld()
                            emit(Shown(thought, asNiteLM(text, model), !split.inThought))
                        }
                    }.flowOn(Dispatchers.Default).collect { event ->
                    when (event) {
                        is Shown -> {
                            if (think) trace.thought = event.thought.trim()
                            if (event.answering && trace.steps.lastOrNull()?.stage == Stage.Thinking) trace.stage(Stage.Writing)
                            if (event.answer.length > shown.length || !event.answer.startsWith(shown)) {
                                shown = event.answer
                                trace.written = shown.length
                                preview.value = prefix + shown
                                val now = SystemClock.elapsedRealtime()
                                // Saved as it goes, so even a killed process keeps the answer so far (with Continue).
                                if (!replace && now - lastPartial >= 2_500) {
                                    lastPartial = now
                                    persist(prefix + shown, incomplete = true)
                                }
                            }
                        }
                        is GenerationEvent.Phase -> {
                            if (!cancelRequested) mutable.update { it.copy(runtime = event.state) }
                            when (event.state) {
                                RuntimeState.Preparing -> trace.stage(Stage.Preparing)
                                RuntimeState.Evaluating -> trace.stage(Stage.Reading)
                                RuntimeState.Generating -> trace.stage(if (think) Stage.Thinking else Stage.Writing)
                                else -> Unit
                            }
                        }
                        is GenerationEvent.Metrics -> {
                            mutable.update { it.copy(metrics = event.value) }
                            trace.rounds += event.value
                        }
                        GenerationEvent.OutputLimit -> hitLimit = true
                        GenerationEvent.Completed -> completed = true
                        else -> Unit
                    }
                }
                val tail = split.finish()
                if (tail.isNotEmpty()) review.append(tail)
                if (think && !split.closed && !split.opened && completed && !hitLimit && review.isEmpty) {
                    // No reasoning block at all: the model answered directly, so what looked like thought is the answer.
                    review.append(split.thought.toString().trim())
                    split.thought.clear()
                }
                val thought = split.thought.toString().trim()
                // A no-think retry after the budget ran out keeps the reasoning of the round before it.
                if (think) trace.thought = if (ContentSafety.allows(thought)) thought else ""
                if (completed && !cancelRequested) {
                    val approved = withContext(Dispatchers.Default) { review.finish() }
                    if (!cancelRequested) response.append(asNiteLM(approved, model))
                    // Pages that say nothing of what the answer says are not its sources.
                    if (webPages.isNotEmpty()) {
                        val unused = webPages.map { it.first.source } - drawnOn(response.toString(), webPages).map { it.source }.toSet()
                        sources = sources - unused.toSet()
                    }
                }
                if (always && think && !split.closed && hitLimit)
                    notice("The model ran out of room while thinking. Raise the context and output limits in Inference configuration.")
                else if (response.length == initialLength && !cancelRequested && !(think && !split.closed)) {
                    notice("The model returned no additional text. Try rephrasing or regenerating.")
                }
            } catch (e: DeepSearchFailed) {
                // Never the model's memory instead: the person asked for the web and would take it for that.
                completed = !replace
                if (replace) notice("${e.message} The earlier answer is kept.")
                else response.append("${e.message} Deep search could not run, so there is no answer yet. Regenerate this answer to try again, or ask without deep search.")
            } catch (_: ContentWithheld) {
                completed = false
                withheld = true
                engine.cancel()
                trace.thought = ""
                notice(ContentSafety.refusal)
                // Take back anything already saved from this answer.
                if (!replace) modify(c.id) { current ->
                    current.copy(messages = current.messages.mapNotNull { m ->
                        if (m.id != message.id) m else existing
                    })
                }
            } catch (e: CancellationException) {
                result = RuntimeState.Cancelled
                throw e
            } catch (e: InferenceRestricted) {
                result = e.state
                pendingRestriction = e.state
                notice(e.state.label)
            } catch (e: Exception) {
                result = RuntimeState.Error
                notice(e.message ?: "Generation failed")
            } finally {
                if (cancelRequested) result = RuntimeState.Cancelled
                if (result == RuntimeState.Cancelled) completed = false
                // A stopped or interrupted answer keeps what was already shown, and can be continued.
                if (!completed && !withheld && response.length == initialLength) response.append(shown)
                if (!withheld && !(replace && !completed)) persist(response.toString(), incomplete = !completed || hitLimit)
                val next = mutable.value.conversations.firstOrNull { it.id == c.id }
                val ok = result == RuntimeState.Completed && completed && !cancelRequested && !withheld
                when {
                    // The model used its whole budget thinking: answer now, without reasoning.
                    ok && think && !always && !split.closed && response.length == initialLength && round < MAX_AUTO_ROUNDS && voice == null ->
                        runGeneration(c, prompt, replace, continuing = false, round = round + 1, think = false, messageId = message.id)
                    // A reply that fills its output limit carries on by itself until the model ends it, as one answer.
                    // shortcut: stops after MAX_AUTO_ROUNDS so a looping model can't run forever; the Continue action remains.
                    ok && hitLimit && round < MAX_AUTO_ROUNDS && voice == null && !inCircles(response.toString()) && next?.messages?.lastOrNull()?.incomplete == true ->
                        runGeneration(next, prompt, continuing = true, round = round + 1)
                    else -> {
                        mutable.update { it.copy(generating = false, runtime = result, streamingId = null) }
                        preview.value = ""
                        trace.finish(result)
                        settleResources(spoken = voice != null)
                    }
                }
            }
        }
    }

    /** What the web said for the latest answer that looked something up, by that answer's id: its later rounds use it too. */
    private var lastFound: Pair<String, WebAnswer?>? = null
    private fun foundFor(messageId: String) = lastFound?.takeIf { it.first == messageId }?.second

    /** Searches for [question], or opens it when it is a link. Null, with a word on why, when the web gave nothing. */
    private suspend fun lookUp(question: String, prompt: String, trace: Trace, deep: Preferences?, always: Boolean): WebAnswer? {
        trace.stage(Stage.Searching)
        val isLink = linkIn(question) == question
        val searches = if (deep == null || isLink) null else sidesIn(question)?.let { sides -> listOf(question) + sides.both.map { "$it ${sides.about}".trim() } }
            ?: searchesIn(if (always) "" else otherSearches(question, deep), question)
        if (cancelRequested) return null
        // On its own, so that Stop and the time limit never wait for a slow connection to give up.
        val work = viewModelScope.async(Dispatchers.IO) {
            try { if (isLink) openLink(question, prompt) else if (searches != null) searchDeep(searches, viewModelScope) else searchWeb(question) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { e }
        }
        val limit = SystemClock.elapsedRealtime() + if (searches != null) DEEP_MS else LOOK_UP_MS
        while (!work.isCompleted && !cancelRequested && SystemClock.elapsedRealtime() < limit) delay(30)
        val result = if (work.isCompleted) work.await() else null.also { work.cancel() }
        if (result is WebAnswer) { trace.pages = result.pages.size; trace.opened = result.opened; return result }
        trace.pages = 0
        if (cancelRequested) return null
        val why = when (result) {
            is java.net.UnknownHostException, is java.net.ConnectException -> "No internet connection."
            null, is java.net.SocketTimeoutException -> "The web took too long."
            else -> if (isLink) "That page could not be read." else "The web search found nothing."
        }
        if (deep != null) throw DeepSearchFailed(why)
        notice("$why This answer comes from the model alone.")
        return null
    }

    /**
     * Compares the two [sides] of [question] from what was [read] about each: the facts of one, those of the other, then a
     * conclusion, which is left out when it disagrees with them. One answer to whoever collects it.
     */
    private fun compare(question: String, sides: Sides, read: List<List<Pair<WebPage, String>>>, p: Preferences) = flow {
        suspend fun ask(text: String, limit: Int, preface: (suspend (Int) -> String?)? = null, line: suspend (String) -> Unit): String {
            val said = StringBuilder()
            var from = 0
            engine.generate(GenerationRequest(text, p.mode, listOf(Message(user = true, text = text)), p.copy(outputTokens = limit, temperature = 0f, localName = "", customInstructions = ""), preface = preface)).collect { event ->
                when (event) {
                    is GenerationEvent.Delta -> {
                        said.append(event.text)
                        // Whole lines only: a number is not known until its last digit.
                        while (said.indexOf("\n", from) >= 0) { val end = said.indexOf("\n", from); line(said.substring(from, end)); from = end + 1 }
                    }
                    is GenerationEvent.Phase, is GenerationEvent.Metrics -> emit(event)
                    GenerationEvent.Completed -> { if (from < said.length) line(said.substring(from)); from = said.length }
                    // The line it was cut in is not a whole fact.
                    GenerationEvent.OutputLimit -> from = said.length
                    else -> Unit
                }
            }
            return said.toString()
        }
        val facts = sides.both.mapIndexed { i, side ->
            var pages = ""
            val kept = linkedMapOf<Set<String>, String>()
            emit(GenerationEvent.Delta("${if (i > 0) "\n" else ""}**$side**\n\n"))
            // A phone short of memory has less room: then the best of the pages.
            ask(askForFacts(side, sides.about), 200, preface = { room ->
                var left = room * 3 / 2
                pages = read[i].takeWhile { (page, text) -> left -= tokens(text) + tokens(page.label) + 4; left >= 0 }.joinToString("\n") { (page, text) -> "[${page.label}]\n$text" }
                "Parts of web pages:\n$pages"
            }) { line ->
                val fact = factIn(line, pages, sides.both[1 - i])
                if (fact != null && kept.size < 6 && kept.putIfAbsent(terms(fact).toSet(), fact) == null) emit(GenerationEvent.Delta("- $fact\n"))
            }
            if (cancelRequested) return@flow
            if (kept.isEmpty()) emit(GenerationEvent.Delta("The pages found give nothing clear.\n"))
            ownFacts(kept.values.joinToString("\n") { "- $it" }, side)
        }
        if (facts.none { it.isEmpty() }) {
            val conclusion = ask(askForConclusion(question, sides, facts[0], facts[1]), 90) {}
            if (cancelRequested) return@flow
            checkedConclusion(conclusion, sides, facts[0], facts[1])?.let { emit(GenerationEvent.Delta("\n$it")) }
        }
        emit(GenerationEvent.Completed)
    }

    /** What the model would also search for. Only [question] is shown to it, so nothing else from the chat can end up in a search. */
    private suspend fun otherSearches(question: String, p: Preferences): String {
        val ask = askForSearches(question)
        val said = StringBuilder()
        engine.generate(GenerationRequest(ask, Mode.Lite, listOf(Message(user = true, text = ask)), p.copy(outputTokens = 64, localName = "", customInstructions = "")))
            .collect { if (it is GenerationEvent.Delta) said.append(it.text) }
        return said.toString()
    }

    /** Talk opened or closed. [open] again once an answer has been said: its voice no longer needs the processor. */
    fun talk(open: Boolean) {
        if (!open) stopLive()
        talking = open
        readAhead()
    }

    /** NiteLM Live ended: its answer stops, and a turn still waiting for the model to load is no longer answered. */
    fun stopLive() {
        if (pendingVoice != null) { pendingGeneration = null; pendingVoice = null }
        stop()
    }

    fun stop() {
        if (!mutable.value.generating || cancelRequested) return
        cancelRequested = true
        mutable.update { it.copy(runtime = RuntimeState.Cancelling) }
        engine.cancel()
    }

    override fun onCleared() {
        getApplication<Application>().unregisterComponentCallbacks(memoryListener)
        if (Build.VERSION.SDK_INT >= 29 && thermalListener != null) power.removeThermalStatusListener(thermalListener)
        engine.cancel()
        reader.close()
        CoroutineScope(Dispatchers.IO).launch { engine.shutdown() }
    }
}

private const val MAX_AUTO_ROUNDS = 12
/** A spoken answer is a few sentences; a longer one is cut here rather than carried on by itself. */
private const val LIVE_OUTPUT_TOKENS = 160
private class DeepSearchFailed(why: String) : Exception(why)
private const val LOOK_UP_MS = 15_000L
/** What is read about each side of a comparison, in tokens. */
private const val SIDE_ROOM = 1_100
private const val DEEP_MS = 30_000L
private const val DEEP_CONTEXT = 4096
private const val DEEP = "deepSearch"
private const val LAST_MODEL = "lastModel"
private const val THINKING = "thinking"
private const val TINT = "tint"
private const val WEB = "webSearch"
private const val TOOLS_OFF = "toolsOff"
private const val FOUND = "foundModels"

/** Reviewed text that may be shown while the answer is still being written. */
private class Shown(val thought: String, val answer: String, val answering: Boolean)

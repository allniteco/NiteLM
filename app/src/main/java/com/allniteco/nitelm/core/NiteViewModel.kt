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
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

data class UiState(val ready: Boolean = false, val conversations: List<Conversation> = emptyList(), val preferences: Preferences = Preferences(), val activeId: String? = null, val generating: Boolean = false, val notice: String? = null, val storageError: Boolean = false,
    val models: List<LocalModel> = emptyList(), val model: LocalModel? = null,
    val selection: ModelSelection? = null, val copiedBytes: Long = 0,
    val runtime: RuntimeState = RuntimeState.NoModel, val modelBusy: Boolean = false,
    val metrics: InferenceMetrics? = null, val loadMs: Long? = null) {
    val active get() = conversations.firstOrNull { it.id == activeId }
}
class NiteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LocalStore(app)
    private val engine = NativeEngine(app)
    private val models = ModelRepository(app)
    private val power = app.getSystemService(PowerManager::class.java)
    private var cancelRequested = false
    private var importJob: Job? = null
    private var idleJob: Job? = null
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
    init {
        app.registerComponentCallbacks(memoryListener)
        if (Build.VERSION.SDK_INT >= 29 && thermalListener != null)
            power.addThermalStatusListener(mainExecutor, thermalListener)

        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) { models.installed() }
            mutable.update { it.copy(models = installed, runtime = if (installed.isEmpty()) RuntimeState.NoModel else RuntimeState.Available) }
            try { val saved = withContext(Dispatchers.IO) { store.read() }; mutable.update { it.copy(ready = true, conversations = saved.conversations, preferences = saved.preferences) } }
            catch(e: Exception) { mutable.update { it.copy(ready=true,storageError=true,notice="Saved data could not be read. Writes are disabled to protect it.") } }
        }
        viewModelScope.launch(Dispatchers.IO) { for(s in writes) try { store.write(s) } catch(e: Exception) { mutable.update { it.copy(notice="Local save failed. Check storage.") } } }
    }
    private fun save() { val s = mutable.value; if(s.ready && !s.storageError) writes.trySend(Snapshot(s.conversations,s.preferences)) }
    fun preferences(transform: (Preferences)->Preferences) { mutable.update { it.copy(preferences = transform(it.preferences)) }; save() }
    fun notice(text: String?) { mutable.update { it.copy(notice=text) } }
    fun open(id: String?) { if(mutable.value.generating && mutable.value.activeId!=id) { notice("Stop the current generation before changing conversations."); return }; mutable.update { if(it.activeId==id) it else it.copy(activeId=id) } }
    fun modify(id: String, transform: (Conversation)->Conversation) { mutable.update { s -> s.copy(conversations=s.conversations.map { if(it.id==id) transform(it) else it }) }; save() }
    fun delete(id: String) { if(mutable.value.generating && mutable.value.activeId==id) return; mutable.update { it.copy(conversations=it.conversations.filterNot { c->c.id==id }, activeId=it.activeId.takeUnless { a->a==id }) }; save() }
    fun branch(id: String) { if(mutable.value.generating) return; val c=mutable.value.conversations.firstOrNull { it.id==id }?.branch() ?: return; mutable.update { it.copy(conversations=it.conversations+c, activeId=c.id) }; save() }
    fun duplicate(id: String) { if(mutable.value.generating) return; val c=mutable.value.conversations.firstOrNull { it.id==id }?.branch()?.copy(parentId=null) ?: return; mutable.update { it.copy(conversations=it.conversations+c,activeId=c.id) }; save() }
    fun clear() { if(mutable.value.generating) return; mutable.update { it.copy(conversations=emptyList(),activeId=null) }; save() }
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
            unloadCurrent()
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
                    if (!engine.load(file, false, mutable.value.preferences.context))
                        throw CancellationException("Model import cancelled")
                }
            }
            mutable.update { it.copy(models = it.models + model, selection = null, runtime = RuntimeState.Available) }
        }
    }

    fun activate(model: LocalModel) = modelOperation(RuntimeState.Loading) {
        unloadCurrent()
        val start = SystemClock.elapsedRealtime()
        val loaded = engine.load(models.file(model), true, mutable.value.preferences.context)
        if (!loaded || cancelRequested) {
            engine.unload()
            mutable.update { it.copy(runtime = RuntimeState.Cancelled) }
        } else {
            mutable.update { it.copy(model = model, runtime = RuntimeState.Ready, loadMs = SystemClock.elapsedRealtime() - start) }
        }
    }

    fun unload() = modelOperation(RuntimeState.Unloading) {
        unloadCurrent()
        mutable.update { it.copy(runtime = restingState(it)) }
    }

    fun remove(model: LocalModel) = modelOperation(RuntimeState.Unloading) {
        if (mutable.value.model == model) unloadCurrent()
        withContext(Dispatchers.IO) { models.remove(model) }
        mutable.update {
            val updated = it.copy(models = it.models - model)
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
        if (s.generating || s.modelBusy) return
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

    private fun settleResources() {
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
        if (mutable.value.model != null) idleJob = viewModelScope.launch {
            delay(5 * 60 * 1000L)
            idleJob = null
            unload()
        }
    }

    fun send(raw: String): Boolean {
        val prompt = raw.trim()
        val s = mutable.value
        if (prompt.isEmpty() || !s.ready || s.generating || s.modelBusy || s.storageError || s.model == null) return false
        if (prompt.length > 64_000) {
            notice("Shorten the message before sending")
            return false
        }
        val c = (s.active ?: Conversation()).appendUser(prompt)
        mutable.update { it.copy(conversations = it.conversations.filterNot { old -> old.id == c.id } + c, activeId = c.id) }
        save()
        runGeneration(c, prompt)
        return true
    }

    fun regenerate() {
        val s = mutable.value
        val c = s.active ?: return
        if (s.generating || s.modelBusy || s.model == null || s.storageError) return
        val last = c.messages.indexOfLast { it.user }
        if (last < 0) return
        val request = c.copy(messages = c.messages.take(last + 1))
        runGeneration(request, request.messages.last().text, replace = true)
    }

    private fun runGeneration(c: Conversation, prompt: String, replace: Boolean = false) {
        idleJob?.cancel()
        engine.arm()
        cancelRequested = false
        val p = mutable.value.preferences
        mutable.update { it.copy(generating = true, runtime = RuntimeState.Preparing, metrics = null) }
        preview.value = ""
        viewModelScope.launch {
            val response = StringBuilder()
            var lastPreviewMs = -33L
            var result = RuntimeState.Completed
            try {
                engine.generate(GenerationRequest(prompt, p.mode, c.messages, p)).collect { event ->
                    when (event) {
                        is GenerationEvent.Delta -> {
                            response.append(event.text)
                            val now = SystemClock.uptimeMillis()
                            if (now - lastPreviewMs >= 33L) {
                                preview.value = response.toString()
                                lastPreviewMs = now
                            }
                        }
                        is GenerationEvent.Phase -> if (!cancelRequested) mutable.update { it.copy(runtime = event.state) }
                        is GenerationEvent.Metrics -> mutable.update { it.copy(metrics = event.value) }
                        else -> Unit
                    }
                }
            } catch (e: CancellationException) {
                result = RuntimeState.Cancelled
                throw e
            } catch (e: InferenceRestricted) {
                result = e.state
                notice(e.state.label)
            } catch (e: Exception) {
                result = RuntimeState.Error
                notice(e.message ?: "Generation failed")
            } finally {
                if (cancelRequested) result = RuntimeState.Cancelled
                val partial = response.toString()
                if (partial.isNotBlank()) modify(c.id) {
                    it.copy(messages = (if (replace) c.messages else it.messages) + Message(user = false, text = partial),
                        updatedAt = System.currentTimeMillis())
                }
                mutable.update { it.copy(generating = false, runtime = result) }
                preview.value = ""
                settleResources()
            }
        }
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
        CoroutineScope(Dispatchers.IO).launch { engine.shutdown() }
        super.onCleared()
    }
}

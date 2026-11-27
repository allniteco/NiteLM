package com.allniteco.nitelm.core

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.allniteco.nitelm.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

data class UiState(val ready: Boolean = false, val conversations: List<Conversation> = emptyList(), val preferences: Preferences = Preferences(), val activeId: String? = null, val generating: Boolean = false, val streaming: String = "", val notice: String? = null, val storageError: Boolean = false) {
    val active get() = conversations.firstOrNull { it.id == activeId }
}
class NiteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LocalStore(app)
    private val engine: IntelligenceEngine = if(BuildConfig.DEBUG) PreviewEngine() else UnavailableEngine()
    val demo = engine.isDemo
    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    private val writes = Channel<Snapshot>(Channel.CONFLATED)
    private var job: Job? = null
    init {
        viewModelScope.launch {
            try { val saved = withContext(Dispatchers.IO) { store.read() }; mutable.update { it.copy(ready = true, conversations = saved.conversations, preferences = saved.preferences) } }
            catch(e: Exception) { mutable.update { it.copy(ready=true,storageError=true,notice="Saved data could not be read. Writes are disabled to protect it.") } }
        }
        viewModelScope.launch(Dispatchers.IO) { for(s in writes) try { store.write(s) } catch(e: Exception) { mutable.update { it.copy(notice="Local save failed. Check storage.") } } }
    }
    private fun save() { val s = mutable.value; if(s.ready && !s.storageError) writes.trySend(Snapshot(s.conversations,s.preferences)) }
    fun preferences(transform: (Preferences)->Preferences) { mutable.update { it.copy(preferences = transform(it.preferences)) }; save() }
    fun notice(text: String?) { mutable.update { it.copy(notice=text) } }
    fun open(id: String?) { if(mutable.value.generating && mutable.value.activeId!=id) { notice("Stop the current generation before changing conversations."); return }; mutable.update { if(it.activeId==id) it else it.copy(activeId=id,streaming="") } }
    fun modify(id: String, transform: (Conversation)->Conversation) { mutable.update { s -> s.copy(conversations=s.conversations.map { if(it.id==id) transform(it) else it }) }; save() }
    fun delete(id: String) { if(mutable.value.generating && mutable.value.activeId==id) return; mutable.update { it.copy(conversations=it.conversations.filterNot { c->c.id==id }, activeId=it.activeId.takeUnless { a->a==id }) }; save() }
    fun branch(id: String) { if(mutable.value.generating) return; val c=mutable.value.conversations.firstOrNull { it.id==id }?.branch() ?: return; mutable.update { it.copy(conversations=it.conversations+c, activeId=c.id) }; save() }
    fun duplicate(id: String) { if(mutable.value.generating) return; val c=mutable.value.conversations.firstOrNull { it.id==id }?.branch()?.copy(parentId=null) ?: return; mutable.update { it.copy(conversations=it.conversations+c,activeId=c.id) }; save() }
    fun clear() { if(mutable.value.generating) return; mutable.update { it.copy(conversations=emptyList(),activeId=null) }; save() }
    fun send(raw: String) {
        val prompt=raw.trim(); val s=mutable.value
        if(prompt.isEmpty() || !s.ready || s.generating || s.storageError) return
        if(!demo) { notice("AI engine not installed. Model integration is Phase 2."); return }
        val c=(s.active ?: Conversation()).appendUser(prompt)
        mutable.update { it.copy(conversations=it.conversations.filterNot { old->old.id==c.id }+c, activeId=c.id, generating=true, streaming="") }; save()
        runGeneration(c,prompt)
    }
    fun regenerate() { val s=mutable.value; val c=s.active ?: return; if(s.generating || !demo || s.storageError) return; val last=c.messages.indexOfLast { it.user }; if(last<0) return; val updated=c.copy(messages=c.messages.take(last+1)); modify(c.id){updated}; mutable.update{it.copy(generating=true,streaming="")}; runGeneration(updated,updated.messages.last().text) }
    private fun runGeneration(c: Conversation,prompt:String) {
        job=viewModelScope.launch {
            try { engine.generate(GenerationRequest(prompt,mutable.value.preferences.mode,c.messages)).collect { event ->
                when(event) { is GenerationEvent.Delta -> mutable.update { it.copy(streaming=it.streaming+event.text) }; else -> Unit }
            } } catch(e: CancellationException) { throw e } catch(e: Exception) { notice("Generation unavailable.") }
            finally { val partial=mutable.value.streaming; if(partial.isNotBlank()) modify(c.id){it.copy(messages=it.messages+Message(user=false,text=partial,demo=demo),updatedAt=System.currentTimeMillis())}; mutable.update{it.copy(generating=false,streaming="")} }
        }
    }
    fun stop() { job?.cancel() }
}

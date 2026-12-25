package com.allniteco.nitelm

import com.allniteco.nitelm.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.take
import org.junit.Assert.*
import org.junit.Test

class DomainTest {
    @Test fun uniqueCatalogIds() { assertEquals(CandidateCatalog.models.size,CandidateCatalog.models.map{it.id}.distinct().size) }
    @Test fun searchAndFilter() { assertEquals(4,CandidateCatalog.filter("qwen","Chat").size);assertTrue(CandidateCatalog.filter("qwen","Audio").isEmpty()) }
    @Test fun branchPreservesHistory() { val c=Conversation().appendUser("Hello");val b=c.branch();assertNotEquals(c.id,b.id);assertEquals(c.id,b.parentId);assertEquals(c.messages,b.messages) }
    @Test fun continuedTurnReplacesOnlyItsFragment() {
        val earlier = Conversation().appendUser("What is the capital of France?").let { it.copy(messages = it.messages + Message(user = false, text = "Paris.")) }
        val sent = earlier.appendUser("He hoped there would be stew")
        val partial = sent.copy(messages = sent.messages + Message(user = false, text = "Stew is", incomplete = true))
        val merged = partial.continueTurn("He hoped there would be stew for dinner")!!
        assertEquals(listOf("What is the capital of France?", "Paris.", "He hoped there would be stew for dinner"), merged.messages.map { it.text })
        assertEquals(1, merged.messages.count { it.text.startsWith("He hoped") }) // no duplicate of the fragment
        // The fragment was never stored (its send failed): an earlier turn is never replaced.
        assertNull(earlier.continueTurn("He hoped there would be stew for dinner"))
        assertNull(Conversation().continueTurn("anything"))
        // A noise that stopped the answer re-asks the same turn: replaced by itself, still one message.
        assertEquals(3, partial.continueTurn("He hoped there would be stew")!!.messages.size)
    }
    @Test fun firstMessageSetsTitle() { assertEquals("Hello",Conversation().appendUser("Hello").title) }
    @Test fun streamingIsExplicitlyDemo()=runBlocking { val events=PreviewEngine().generate(GenerationRequest("x",Mode.Lite,emptyList())).toList();assertEquals(GenerationEvent.Started,events.first());assertEquals(GenerationEvent.Completed,events.last());assertTrue(events.filterIsInstance<GenerationEvent.Delta>().joinToString(""){it.text}.contains("not AI inference")) }
    @Test fun streamCanTerminateEarly()=runBlocking { assertEquals(2,PreviewEngine().generate(GenerationRequest("x",Mode.Lite,emptyList())).take(2).toList().size) }
    @Test fun unavailableEngineDoesNotFakeOutput()=runBlocking { assertTrue(runCatching{UnavailableEngine().generate(GenerationRequest("x",Mode.Lite,emptyList())).toList()}.isFailure) }
}

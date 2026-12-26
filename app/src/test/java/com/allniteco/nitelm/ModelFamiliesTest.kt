package com.allniteco.nitelm

import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.Reasoning
import com.allniteco.nitelm.core.reasoningOf
import com.allniteco.nitelm.core.tunedFor
import com.allniteco.nitelm.distribution.HuggingFaceTransfer
import com.allniteco.nitelm.distribution.ModelArtifact
import com.allniteco.nitelm.distribution.ModelCatalog
import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class ModelFamiliesTest {
    @Test fun everyModelIsAPinnedVerifiableHuggingFaceFile() {
        val all = ModelCatalog.artifacts
        assertTrue(all.size >= 30)
        assertEquals(all.size, all.map { it.sha256 }.distinct().size)
        assertEquals(all.size, all.map { it.filename }.distinct().size)
        assertEquals(all.size, all.map { it.name }.distinct().size)
        all.forEach {
            assertTrue(it.name, ModelArtifact.valid(it))
            assertTrue(it.name, HuggingFaceTransfer.trustedDownloadUri(URI(it.url)))
            assertTrue(it.name, it.about.isNotEmpty() && it.license.isNotEmpty())
        }
        listOf("Qwen", "Meta", "Google", "Microsoft", "Mistral AI", "DeepSeek", "Hugging Face", "IBM", "Liquid AI")
            .forEach { maker -> assertTrue(maker, all.any { it.publisher == maker }) }
    }

    /** "Checked" is a promise: only the models AllNite Co. has run on a phone may carry it. */
    @Test fun onlyTheModelsWeRanAreCalledChecked() =
        assertEquals(listOf("Qwen3.5-0.8B", "Qwen3.5-2B", "Qwen3.5-4B"), ModelCatalog.artifacts.filter { it.enabled }.map { it.name })

    @Test fun searchNeedsEveryWord() {
        assertTrue(ModelCatalog.filter("gemma 1b").single().name == "Gemma 3 1B")
        assertTrue(ModelCatalog.filter("no such model").isEmpty())
        assertEquals(ModelCatalog.artifacts, ModelCatalog.filter("  "))
    }

    @Test fun anAddressBuiltFromOutsideValuesCannotLeaveTheRepository() {
        val good = ModelCatalog.reference
        assertFalse(ModelArtifact.valid(good.copy(filename = "../other/file.gguf")))
        assertFalse(ModelArtifact.valid(good.copy(filename = "model.gguf?download=1")))
        assertFalse(ModelArtifact.valid(good.copy(repository = "someone/../../else")))
        assertFalse(ModelArtifact.valid(good.copy(revision = "main")))
        assertFalse(ModelArtifact.valid(good.copy(sha256 = "")))
        assertFalse(ModelArtifact.valid(good.copy(bytes = Long.MAX_VALUE)))
    }

    @Test fun onlyReasoningModelsThink() {
        assertEquals(Reasoning.Optional, reasoningOf("Qwen3 4B", "{% if enable_thinking %}<think></think>{% endif %}"))
        assertEquals(Reasoning.Always, reasoningOf("DeepSeek R1 8B", "{{ content.split('</think>') }}"))
        // LFM2.5 only strips old reasoning; Gemma's switch uses tags NiteLM does not read.
        assertEquals(Reasoning.None, reasoningOf("LFM2.5 1.2B", "{{ content.split('</think>') }}"))
        assertEquals(Reasoning.None, reasoningOf("Gemma 4 E2B", "{% if enable_thinking %}<|channel>{% endif %}"))
        assertEquals(Reasoning.None, reasoningOf("Imported model", null))
    }

    @Test fun untouchedSamplingSuitsTheModelAndChosenSamplingIsKept() {
        val untouched = Preferences()
        // The makers' values (1 and 2) make the small models reach for new, wrong words; only reasoning needs them.
        // At .3 and 0 the facts were right as well, but one long answer in three went round in circles.
        val qwen = untouched.tunedFor("qwen35")
        assertEquals(.3f to 1f, qwen.temperature to qwen.presencePenalty)
        assertEquals(untouched, untouched.tunedFor("qwen35", thinking = true))
        assertEquals(0f, untouched.tunedFor("llama").presencePenalty)
        assertTrue(untouched.tunedFor("llama").temperature < 1f)
        val chosen = untouched.copy(temperature = 1.3f)
        assertEquals(chosen, chosen.tunedFor("llama"))
        assertEquals(chosen, chosen.tunedFor("qwen35"))
        // Answers from a file must repeat its words, so nothing may discourage that.
        val careful = untouched.tunedFor("qwen35", files = true)
        assertEquals(0f, careful.presencePenalty)
        assertEquals(.3f, careful.temperature)
        assertEquals("already calmer", .2f, untouched.tunedFor("granite", files = true).temperature)
        assertEquals(chosen, chosen.tunedFor("qwen35", files = true))
    }
}

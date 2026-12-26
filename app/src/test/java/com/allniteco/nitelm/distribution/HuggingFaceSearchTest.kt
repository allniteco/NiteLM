package com.allniteco.nitelm.distribution

import org.junit.Assert.*
import org.junit.Test

class HuggingFaceSearchTest {
    private val gib = 1L shl 30
    private fun files(vararg sizes: Pair<String, Long>) =
        sizes.map { (quant, bytes) -> ModelCatalog.reference.copy(filename = "m-$quant.gguf", bytes = bytes) }

    @Test fun anAddressOrIdOpensThatModel() {
        for (text in listOf("unsloth/Qwen3.5-2B-GGUF", " https://huggingface.co/unsloth/Qwen3.5-2B-GGUF ", "huggingface.co/unsloth/Qwen3.5-2B-GGUF/tree/main",
            "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/blob/main/x-Q4_K_M.gguf", "https://hf.co/unsloth/Qwen3.5-2B-GGUF?library=gguf"))
            assertEquals(text, "unsloth/Qwen3.5-2B-GGUF", HuggingFaceSearch.repositoryIn(text))
        for (text in listOf("qwen 2b", "https://example.com/a/b", "a/../b", "https://huggingface.co/", "24/7 helper"))
            assertNull(text, HuggingFaceSearch.repositoryIn(text))
    }

    @Test fun onlyHuggingFaceItselfSaysWhereTheListGoesOn() {
        assertEquals("models?cursor=abc&limit=50", HuggingFaceSearch.nextIn("""<https://huggingface.co/api/models?cursor=abc&limit=50>; rel="next""""))
        assertNull(HuggingFaceSearch.nextIn("""<https://evil.example/api/models?cursor=abc>; rel="next""""))
        assertNull(HuggingFaceSearch.nextIn(null))
    }

    @Test fun compatibilityFollowsTheMemory() {
        assertEquals(Fit.Good, fit(532_000_000, 4 * gib))
        assertEquals(Fit.Good, fit(2_740_000_000, 8 * gib - gib / 2))
        assertEquals(Fit.Tight, fit(2_740_000_000, 6 * gib - gib / 2))
        assertEquals(Fit.TooLarge, fit(2_740_000_000, 4 * gib - gib / 3))
        assertEquals(Fit.TooLarge, fit(9_000_000_000, 12 * gib - gib / 2))
    }

    @Test fun theBestVersionSuitsThePhone() {
        val files = files("Q2_K" to 1_500_000_000, "Q4_K_M" to 2_500_000_000, "Q8_0" to 4_300_000_000)
        assertEquals("Q4_K_M", files.bestFor(8 * gib - gib / 2)!!.quant)
        assertEquals("Q2_K", files.bestFor(6 * gib - gib / 2)!!.quant)
        // Too small a phone for any: the smallest is still what opens.
        assertEquals("Q2_K", files.bestFor(2 * gib)!!.quant)
        // A tiny model costs so little that its best quality is worth having.
        val tiny = files("Q4_K_M" to 250_000_000, "Q8_0" to 290_000_000, "F16" to 540_000_000)
        assertEquals("Q8_0", tiny.bestFor(8 * gib)!!.quant)
    }

    @Test fun makersAreRecognised() {
        assertEquals(Brand.DeepSeek, Brand.of("DeepSeek-R1-Distill-Qwen-1.5B-GGUF"))
        assertEquals(Brand.Gemma, Brand.of("gemma-3-1b-it"))
        assertEquals(Brand.Meta, Brand.of("Llama-3.2-1B-Instruct"))
        assertEquals(Brand.Meta, Brand.of("Llama 3.2 1B", "Meta"))
        assertEquals(Brand.Microsoft, Brand.of("Phi-4-mini-instruct"))
        assertNull(Brand.of("TinyLlama 1.1B", "TinyLlama"))
        assertNull(Brand.of("dolphin-x1"))
        ModelCatalog.artifacts.filter { it.publisher !in listOf("TinyLlama", "Ornith AI") }.forEach { assertEquals(it.name, it.publisher, it.brand?.title) }
    }

    @Test fun parameterCountsReadLikeTheirNames() {
        assertEquals(listOf("362M", "1.7B", "14.8B", "270M", "1B", "500K", ""), listOf(361_821_120, 1_720_574_976, 14_768_307_200, 270_000_000, 999_900_000, 500_000, 0).map(::parameterLabel))
    }
}

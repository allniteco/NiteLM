package com.allniteco.nitelm.distribution

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

/** Reading Hugging Face's answers, on a device because that is where org.json is real. */
class HuggingFaceAnswersTest {
    private fun file(name: String, size: Long, sha: Char = 'a') =
        """{"rfilename":"$name","size":$size,"lfs":{"sha256":"${sha.toString().repeat(64)}"}}"""
    private fun page(vararg files: String, gated: String = "false", architecture: String = "qwen3") = HuggingFaceSearch.page("maker/Qwen3-1.7B-GGUF",
        """{"sha":"${"b".repeat(40)}","gated":$gated,"downloads":1234,"cardData":{"license":"apache-2.0"},
        "gguf":{"total":1720574976,"architecture":"$architecture","context_length":40960},"siblings":[${files.joinToString()}]}""")

    @Test fun everyVersionOfAModelIsOfferedSmallestFirst() {
        val page = page(file("README.md", 10), file("Qwen3-1.7B-Q8_0.gguf", 1_800_000_000, 'c'), file("Qwen3-1.7B-Q4_K_M.gguf", 1_100_000_000, 'd'),
            file("UD/Qwen3-1.7B-UD-IQ2_XXS.gguf", 500_000_000, 'e'))
        assertEquals(listOf("UD-IQ2_XXS", "Q4_K_M", "Q8_0"), page.files.map { it.quant })
        assertEquals("1.7B", page.files[0].parameters)
        assertEquals(40960, page.context)
        assertEquals("https://huggingface.co/maker/Qwen3-1.7B-GGUF/resolve/${"b".repeat(40)}/UD/Qwen3-1.7B-UD-IQ2_XXS.gguf", page.files[0].url)
        assertTrue(page.files.all(ModelArtifact::valid))
    }

    @Test fun partsThatAreNotAModelAreLeftOut() {
        val page = page(file("mmproj-F16.gguf", 900_000_000), file("Qwen3-1.7B-Q4_K_M-00001-of-00002.gguf", 900_000_000),
            file("imatrix_unsloth.gguf", 5_000_000), file("Qwen3-1.7B-Q4_K_M.gguf", 1_100_000_000))
        assertEquals(listOf("Q4_K_M"), page.files.map { it.quant })
    }

    @Test fun whatCannotRunSaysWhy() {
        fun reason(make: () -> Unit) = assertThrows(IOException::class.java) { make() }.message!!
        assertTrue("account" in reason { page(file("a-Q4_0.gguf", 1), gated = "\"manual\"") })
        assertTrue("can't run" in reason { page(file("a-Q4_0.gguf", 1), architecture = "wan") })
        assertTrue("no file" in reason { page(file("README.md", 1)) })
    }

    @Test fun aListKeepsWhatPhonesCanChatWith() {
        fun row(id: String, arch: String, total: Long) = """{"id":"$id","downloads":5,"gguf":{"architecture":"$arch","total":$total,"context_length":8192}}"""
        val found = HuggingFaceSearch.repositories("[" + listOf(row("a/Good-1B-GGUF", "llama", 1_000_000_000), row("a/Video-GGUF", "wan", 1_000_000_000),
            row("a/Huge-70B-GGUF", "llama", 70_000_000_000), row("a/Good-1B-Uncensored-GGUF", "llama", 1_000_000_000),
            row("a/Qwen3-Embedding-GGUF", "qwen3", 600_000_000), """{"id":"a/Unknown-GGUF","downloads":1}""", row("../bad", "llama", 1)).joinToString() + "]")
        assertEquals(listOf("a/Good-1B-GGUF", "a/Unknown-GGUF"), found.map { it.id })
        assertEquals("1B", found[0].size)
        assertEquals("", found[1].size)
        assertEquals(listOf("Qwen3-4B", "phi_2"), listOf("x/Qwen_Qwen3-4B-GGUF", "x/phi_2-gguf").map { FoundRepository(it, 1).name })
    }
}

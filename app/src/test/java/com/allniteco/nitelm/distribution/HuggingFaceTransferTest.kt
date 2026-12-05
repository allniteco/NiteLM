package com.allniteco.nitelm.distribution

import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HuggingFaceTransferTest {
    @get:Rule val files = TemporaryFolder()
    private val artifact = ModelCatalog.reference.copy(
        bytes = 6,
        sha256 = "bef57ec7f53a6d40beb640a780a639c83bc29ac8a9816f1fc6c5c6dcd93c4721",
    )

    @Test fun interruptedTransferResumesWithMatchingValidator() {
        val part = File(files.root, "model.part")
        val interrupted = response(200, "abc", "Content-Length" to "6")
        assertThrows(RetryDownload::class.java) {
            HuggingFaceTransfer { interrupted }.download(artifact, part, {}, {})
        }
        assertEquals("abc", part.readText())
        val resume = response(206, "def", "Content-Length" to "3", "Content-Range" to "bytes 3-5/6")
        HuggingFaceTransfer { resume }.download(artifact, part, {}, {})
        assertEquals("bytes=3-", resume.getRequestProperty("Range"))
        assertEquals("\"test\"", resume.getRequestProperty("If-Range"))
        HuggingFaceTransfer.verify(part, artifact.bytes, artifact.sha256)
        assertEquals("abcdef", part.readText())
    }

    @Test fun rateLimitPreservesPartialAndRespectsRetryAfter() {
        val part = File(files.root, "model.part").apply { writeText("abc") }
        File(files.root, "model.part.etag").writeText("\"test\"")
        val now = System.currentTimeMillis()
        val limited = response(429, "", "Retry-After" to "90")
        val error = assertThrows(RetryDownload::class.java) {
            HuggingFaceTransfer { limited }.download(artifact, part, {}, {})
        }
        assertTrue(error.retryAt >= now + 90_000)
        assertEquals(949_276_800_000L, HuggingFaceTransfer.retryAt("Mon, 31 Jan 2000 00:00:00 GMT", 0))
        assertEquals("abc", part.readText())
    }

    @Test fun invalidRangeAndCorruptBytesAreRejected() {
        val part = File(files.root, "model.part").apply { writeText("abc") }
        File(files.root, "model.part.etag").writeText("\"test\"")
        val badRange = response(206, "def", "Content-Range" to "bytes 2-4/6")
        assertThrows(DownloadRejected::class.java) {
            HuggingFaceTransfer { badRange }.download(artifact, part, {}, {})
        }
        assertEquals("abc", part.readText())
        part.writeText("abcdef")
        HuggingFaceTransfer.verify(part, artifact.bytes, artifact.sha256)
        part.writeText("abcdeg")
        assertThrows(DownloadRejected::class.java) {
            HuggingFaceTransfer.verify(part, artifact.bytes, artifact.sha256)
        }
    }

    @Test fun cancelPreservesPartialAndDiscardRemovesIt() {
        val part = File(files.root, "model.part")
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            HuggingFaceTransfer { response(200, "abcdef", "Content-Length" to "6") }
                .download(artifact, part, {}, { throw java.util.concurrent.CancellationException() })
        }
        assertEquals(6L, part.length())
        HuggingFaceTransfer.discard(part)
        assertFalse(part.exists())
        assertFalse(File(files.root, "model.part.etag").exists())
    }

    @Test fun storageReserveAndRedirectBoundary() {
        assertFalse(HuggingFaceTransfer.checkSpace(STORAGE_RESERVE, 1))
        assertTrue(HuggingFaceTransfer.checkSpace(STORAGE_RESERVE + 1, 1))
        assertTrue(HuggingFaceTransfer.trustedDownloadUri(URI("https://us.aws.cdn.hf.co/model")))
        val redirect = response(302, "", "Location" to "https://us.aws.cdn.hf.co.evil.test/file")
        var opens = 0
        assertThrows(DownloadRejected::class.java) {
            HuggingFaceTransfer { opens++; redirect }
                .download(artifact, File(files.root, "model.part"), {}, {})
        }
        assertEquals(1, opens)
        assertFalse(HuggingFaceTransfer.trustedDownloadUri(URI("http://huggingface.co/file")))
        assertFalse(HuggingFaceTransfer.trustedDownloadUri(URI("https://name@huggingface.co/file")))
    }

    @Test fun refusesInsufficientStorageBeforeOpeningNetwork() {
        val part = File(files.root, "model.part")
        val download = HuggingFaceTransfer(freeSpace = { STORAGE_RESERVE + 5 }) {
            error("Insufficient space should prevent opening a connection")
        }
        assertThrows(DownloadRejected::class.java) { download.download(artifact, part, {}, {}) }
        assertFalse(part.exists())
    }

    private fun response(code: Int, body: String, vararg headers: Pair<String, String>): HttpURLConnection {
        val fields = mapOf("ETag" to "\"test\"", *headers)
        return object : HttpURLConnection(URI(artifact.url).toURL()) {
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode() = code
            override fun getHeaderField(name: String) = fields[name]
            override fun getContentLengthLong() = fields["Content-Length"]?.toLong() ?: -1
            override fun getInputStream() = ByteArrayInputStream(body.toByteArray())
        }
    }
}

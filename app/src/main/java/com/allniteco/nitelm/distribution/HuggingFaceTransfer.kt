package com.allniteco.nitelm.distribution

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal class DownloadRejected(message: String) : IOException(message)
internal class RetryDownload(val retryAt: Long = 0) : IOException()

internal class HuggingFaceTransfer(
    private val freeSpace: (File) -> Long = { it.usableSpace },
    private val open: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection },
) {
    fun download(
        artifact: ModelArtifact,
        part: File,
        check: () -> Unit,
        progress: (Long) -> Unit,
    ) {
        val validator = File(part.parentFile, "${part.name}.etag")
        var offset = part.length()
        var tag = validator.takeIf { it.length() in 2..512 }?.readText()?.takeIf(::strongTag)
        if (offset > artifact.bytes || (offset in 1 until artifact.bytes && tag == null)) {
            discard(part)
            offset = 0
            tag = null
        }
        if (offset == artifact.bytes) return
        requireSpace(part, artifact.bytes - offset)
        val response = connect(URI(artifact.url), offset, tag, check)
        try {
            val status = response.responseCode
            val responseTag = response.getHeaderField("ETag")?.takeIf(::strongTag)
            when (status) {
                429, 503 -> throw RetryDownload(retryAt(response.getHeaderField("Retry-After"), System.currentTimeMillis()))
                408, in 500..599 -> throw RetryDownload()
                200 -> {
                    if (response.getHeaderField("Content-Range") != null) throw DownloadRejected("Unexpected download range")
                    if (offset > 0) {
                        requireSpace(part, artifact.bytes - offset)
                        discard(part)
                        offset = 0
                    }
                }
                206 -> {
                    if (offset > 0 && responseTag != tag) {
                        discard(part)
                        throw RetryDownload()
                    }
                    if (response.getHeaderField("Content-Range") != "bytes $offset-${artifact.bytes - 1}/${artifact.bytes}")
                        throw DownloadRejected("Unexpected download range")
                }
                416 -> {
                    discard(part)
                    throw RetryDownload()
                }
                else -> throw DownloadRejected("Hugging Face returned HTTP $status")
            }
            val expected = artifact.bytes - offset
            if (response.contentLengthLong >= 0 && response.contentLengthLong != expected)
                throw DownloadRejected("Unexpected download length")
            if (response.contentEncoding?.equals("identity", ignoreCase = true) == false)
                throw DownloadRejected("Unexpected download encoding")
            if (responseTag != null) validator.writeText(responseTag) else validator.delete()
            RandomAccessFile(part, "rw").use { output ->
                output.setLength(offset)
                output.seek(offset)
                var count = offset
                response.inputStream.use { input ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        check()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > artifact.bytes - count) throw DownloadRejected("Download exceeded the expected size")
                        requireSpace(part, read.toLong())
                        output.write(buffer, 0, read)
                        count += read
                        progress(count)
                    }
                }
                if (count != artifact.bytes) throw RetryDownload()
                output.fd.sync()
            }
        } finally {
            response.disconnect()
        }
    }

    private fun connect(start: URI, offset: Long, tag: String?, check: () -> Unit): HttpURLConnection {
        var target = start
        repeat(6) {
            check()
            if (!trustedDownloadUri(target)) throw DownloadRejected("Untrusted download redirect")
            val connection = open(target).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                useCaches = false
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Cache-Control", "no-cache")
                if (offset > 0) {
                    setRequestProperty("Range", "bytes=$offset-")
                    setRequestProperty("If-Range", tag)
                }
            }
            try {
                if (connection.responseCode !in listOf(301, 302, 303, 307, 308)) return connection
                val location = connection.getHeaderField("Location") ?: throw DownloadRejected("Missing redirect location")
                target = try {
                    target.resolve(location)
                } catch (_: IllegalArgumentException) {
                    throw DownloadRejected("Invalid download redirect")
                }
            } catch (error: Exception) {
                connection.disconnect()
                throw error
            }
            connection.disconnect()
        }
        throw DownloadRejected("Too many download redirects")
    }

    private fun requireSpace(part: File, additional: Long) {
        if (!checkSpace(freeSpace(requireNotNull(part.parentFile)), additional))
            throw DownloadRejected("Free more storage before continuing")
    }

    companion object {
        fun discard(part: File) {
            if (part.exists() && !part.delete()) throw DownloadRejected("Could not discard the partial download")
            File(part.parentFile, "${part.name}.etag").delete()
        }

        fun checkSpace(free: Long, additional: Long) = free >= STORAGE_RESERVE && additional <= free - STORAGE_RESERVE

        fun verify(file: File, size: Long, expectedHash: String, check: () -> Unit = {}) {
            if (file.length() != size) throw DownloadRejected("Model size verification failed")
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    check()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != expectedHash) throw DownloadRejected("Model SHA-256 verification failed")
        }

        internal fun trustedDownloadUri(uri: URI): Boolean {
            val host = uri.host?.lowercase() ?: return false
            return uri.scheme == "https" && uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
                (host == "huggingface.co" || host == "cdn-lfs.huggingface.co" ||
                    host.endsWith(".cdn.hf.co") || host.endsWith(".xethub.hf.co"))
        }

        internal fun retryAt(value: String?, now: Long): Long {
            val delay = value?.trim()?.toLongOrNull()
            if (delay != null && delay >= 0) {
                return if (delay > (Long.MAX_VALUE - now) / 1000) Long.MAX_VALUE else now + delay * 1000
            }
            return runCatching {
                ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            }.getOrNull()?.coerceAtLeast(now) ?: 0
        }

        private fun strongTag(value: String) = value.length in 2..512 && value.first() == '"' &&
            value.last() == '"' && value.drop(1).dropLast(1).all { it.code in 33..126 && it != '"' }
    }
}

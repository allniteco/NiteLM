package com.allniteco.nitelm.distribution

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Development transport. Only the fixed loopback server is reachable; redirects are forbidden. */
class DistributionClient(private val directory: File, private val publicKey: String, private val keyId: String) {
    private val catalogFile get() = File(directory, "verified.catalog")
    private val base = "http://127.0.0.1:8765"
    val configured get() = publicKey.isNotBlank()
    private fun ensureDirectory() { if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create distribution storage") }
    private fun connection(path: String): HttpURLConnection = (URI(base + path).toURL().openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection).apply {
        instanceFollowRedirects = false; connectTimeout = 8_000; readTimeout = 8_000
        setRequestProperty("Accept-Encoding", "identity")
    }
    private fun fetch(path: String, limit: Int): ByteArray {
        val c = connection(path)
        try {
            if (c.responseCode != 200) throw IOException("Catalog HTTP ${c.responseCode}")
            if (c.contentLengthLong > limit) throw IOException("Response too large")
            return c.inputStream.use { input ->
                val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) { val n = input.read(buffer); if (n < 0) break; if (out.size() + n > limit) throw IOException("Response too large"); out.write(buffer, 0, n) }; out.toByteArray()
            }
        } finally { c.disconnect() }
    }
    fun cached(): VerifiedCatalog? {
        if (!catalogFile.exists()) return null
        require(configured) { "Development trust key is not configured" }
        require(catalogFile.length() in 65L..(SignedCatalog.MAX_BYTES + 64L)) { "Invalid cached catalog" }
        val data = catalogFile.readBytes()
        return SignedCatalog.verify(data.copyOfRange(64, data.size), data.copyOfRange(0, 64), publicKey, keyId)
    }
    fun refresh(): VerifiedCatalog {
        require(configured) { "Development trust key is not configured" }
        ensureDirectory()
        val previous = cached() // fail closed if a previously trusted cache is unreadable
        val payload = fetch("/registry.json", SignedCatalog.MAX_BYTES)
        val signature = fetch("/registry.sig", 64)
        val catalog = SignedCatalog.verify(payload, signature, publicKey, keyId, previous)
        require(catalog.entries.all { URI(it.url).host == "models.example.test" && URI(it.url).port == -1 }) { "Development catalog host rejected" }
        val temp = File(directory, "catalog.tmp")
        try {
            java.io.FileOutputStream(temp).use { it.write(signature); it.write(payload); it.fd.sync() }
            Files.move(temp.toPath(), catalogFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
        return catalog
    }
    private fun part(entry: CatalogEntry) = File(directory, "${entry.sha256}.part")
    private fun validator(entry: CatalogEntry) = File(directory, "${entry.sha256}.etag")
    fun partialBytes(entry: CatalogEntry): Long = part(entry).length()
    fun discard(entry: CatalogEntry) { part(entry).delete(); validator(entry).delete() }
    /** Single foreground transfer, resumable on explicit retry; returns verified bytes, not an installed model. */
    fun download(entry: CatalogEntry, check: () -> Unit, progress: (Long) -> Unit): File {
        ensureDirectory()
        val current = cached()?.entries?.firstOrNull { it == entry }
        require(current != null && !entry.revoked && entry.status == "approved") { "Artifact is not approved" }
        require(entry.architecture == "qwen35" && entry.runtime == "llama.cpp") { "Unsupported runtime or architecture" }
        require(URI(entry.url).host == "models.example.test" && URI(entry.url).port == -1)
        val part = part(entry); val tagFile = validator(entry)
        var offset = part.length()
        val tag = if (tagFile.isFile && tagFile.length() in 2..512) tagFile.readText().takeIf { strongTag(it) } else null
        if (offset > entry.size || (offset > 0 && offset < entry.size && tag == null)) { discard(entry); offset = 0 }
        require(directory.usableSpace - 64L * 1024 * 1024 >= entry.size - offset) { "Insufficient storage" }
        if (offset != entry.size) {
            check()
            val c = connection("/artifacts/${entry.sha256}.gguf")
            try {
                if (offset > 0) { c.setRequestProperty("Range", "bytes=$offset-"); c.setRequestProperty("If-Range", tag!!) }
                val status = c.responseCode
                val responseTag = c.getHeaderField("ETag")?.takeIf { strongTag(it) }
                if (status == 200) {
                    require(c.contentLengthLong == entry.size && c.getHeaderField("Content-Range") == null) { "Unexpected full response length" }
                    if (offset > 0) { discard(entry); offset = 0 }
                    if (responseTag != null) tagFile.writeText(responseTag) else tagFile.delete()
                } else if (status == 206 && offset > 0) {
                    require(responseTag == tag && c.getHeaderField("Content-Range") == "bytes $offset-${entry.size-1}/${entry.size}" && c.contentLengthLong == entry.size-offset) { "Invalid resume response; discard partial transfer and retry" }
                } else throw IOException("Unexpected artifact HTTP $status")
                require(c.contentEncoding == null || c.contentEncoding.equals("identity", true)) { "Unexpected content encoding" }
                RandomAccessFile(part, "rw").use { output ->
                    output.setLength(offset); output.seek(offset); var written = offset
                    c.inputStream.use { input ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            check(); val count = input.read(buffer); if (count < 0) break
                            if (count > entry.size - written) throw IOException("Artifact exceeds signed size")
                            output.write(buffer, 0, count); written += count; progress(written)
                        }
                    }
                    output.fd.sync(); require(written == entry.size) { "Incomplete download; resume available" }
                }
            } finally { c.disconnect() }
        }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            part.inputStream().buffered().use { input ->
                require(input.readNBytesCompat(4).contentEquals(byteArrayOf(71,71,85,70))) { "Invalid GGUF header" }
            }
            part.inputStream().buffered().use { input -> val buffer = ByteArray(256 * 1024); while(true) { check(); val n = input.read(buffer); if (n < 0) break; digest.update(buffer,0,n) } }
            require(part.length() == entry.size && digest.digest().joinToString("") { "%02x".format(it) } == entry.sha256) { "Artifact checksum mismatch" }
        } catch (e: IllegalArgumentException) { discard(entry); throw e }
        return part
    }
    private fun strongTag(value: String) = value.length in 2..512 && value.first() == '"' && value.last() == '"' && value.drop(1).dropLast(1).all { it.code in 33..126 && it != '"' }
    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray = ByteArray(n).also { java.io.DataInputStream(this).readFully(it) }
}

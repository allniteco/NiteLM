package com.allniteco.nitelm.distribution

import java.io.IOException
import java.net.URI
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Exact-byte verification of the existing Python schema-1 registry. No trust-on-first-use. */
data class CatalogEntry(val id: String, val name: String, val publisher: String, val quantizer: String,
    val parameters: Long, val size: Long, val sha256: String, val architecture: String, val quantization: String,
    val license: String, val runtime: String, val minimumRuntime: String, val url: String, val status: String,
    val revoked: Boolean, val capabilities: List<String>, val hardware: List<String>, val limitations: List<String>)
data class VerifiedCatalog(val sequence: Long, val entries: List<CatalogEntry>, val digest: String)

object SignedCatalog {
    const val MAX_BYTES = 1024 * 1024
    private val hash = Regex("[0-9a-f]{64}")
    private val keyPattern = Regex("[a-zA-Z0-9_-]{1,64}")
    private val texts = setOf("family", "name", "publisher", "quantizer", "architecture", "format", "quantization", "license", "license_url", "repository", "revision", "runtime", "minimum_runtime", "download_url", "channel", "version", "approval_reference", "status")
    private val lists = setOf("capabilities", "validated_hardware", "limitations")
    private val fields = texts + lists + setOf("id", "sha256", "size", "parameters", "active_parameters", "recommended_context", "revoked")
    fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    fun verify(bytes: ByteArray, signature: ByteArray, publicDerBase64: String, keyId: String,
               previous: VerifiedCatalog? = null): VerifiedCatalog {
        require(bytes.size in 1..MAX_BYTES && signature.size == 64) { "Invalid catalog or signature length" }
        require(keyPattern.matches(keyId)) { "Invalid trust key ID" }
        val key = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicDerBase64)))
        val verifier = Signature.getInstance("Ed25519")
        verifier.initVerify(key); verifier.update(bytes)
        require(verifier.verify(signature)) { "Catalog signature rejected" }
        val root = StrictJson(bytes.decodeToString(throwOnInvalidSequence = true)).read().obj()
        require(root.keys == setOf("schema", "sequence", "key_id", "models")) { "Invalid registry fields" }
        require(root["schema"] == 1L && root["key_id"] == keyId) { "Unsupported schema or trust key" }
        val sequence = root["sequence"].positive()
        val digest = digest(bytes)
        require(previous == null || sequence > previous.sequence || (sequence == previous.sequence && digest == previous.digest)) { "Catalog rollback or conflicting sequence" }
        val entries = root["models"].arr().also { require(it.size <= 512) }.map { value ->
            val m = value.obj(); require(m.keys == fields) { "Invalid artifact fields" }
            fun text(k: String): String = (m[k] as? String ?: error("Invalid $k")).also { require(it.length in 1..512) }
            fun list(k: String) = m[k].arr().also { require(it.size <= 64) }.map { (it as? String ?: error("Invalid $k")).also { s -> require(s.length in 1..512) } }
            texts.forEach { text(it) }; lists.forEach { list(it) }
            val sha = text("sha256"); require(hash.matches(sha) && text("id") == "sha256:$sha")
            val parameters = m["parameters"].positive(); val size = m["size"].positive()
            m["recommended_context"].positive()
            m["active_parameters"]?.let { require(it.positive() <= parameters) }
            require(text("format") == "GGUF" && Regex("[0-9a-f]{40}").matches(text("revision")))
            val revoked = m["revoked"] as? Boolean ?: error("Invalid revocation")
            val status = text("status"); require(status in setOf("staged", "approved", "revoked") && revoked == (status == "revoked"))
            https(text("license_url")); val url = https(text("download_url")); require(url.rawPath == "/artifacts/$sha.gguf")
            val hardware = list("validated_hardware"); require(hardware.isNotEmpty())
            CatalogEntry(text("id"), text("name"), text("publisher"), text("quantizer"), parameters, size, sha,
                text("architecture"), text("quantization"), text("license"), text("runtime"), text("minimum_runtime"),
                url.toASCIIString(), status, revoked, list("capabilities"), hardware, list("limitations"))
        }
        require(entries.map { it.id }.distinct().size == entries.size) { "Duplicate artifact" }
        // Revocations are permanent for an immutable artifact; the next manifest must retain tombstones.
        previous?.entries?.filter { it.revoked }?.forEach { old -> require(entries.any { it.id == old.id && it.revoked }) { "Revocation tombstone missing" } }
        return VerifiedCatalog(sequence, entries, digest)
    }
    fun https(value: String): URI = URI(value).also {
        require(it.scheme == "https" && it.host != null && it.rawUserInfo == null && it.rawQuery == null && it.rawFragment == null) { "Expected credential-free HTTPS URL" }
    }
    private fun Any?.positive(): Long = (this as? Long ?: error("Expected integer")).also { require(it > 0) }
    @Suppress("UNCHECKED_CAST") private fun Any?.obj() = this as? Map<String, Any?> ?: error("Expected object")
    private fun Any?.arr() = this as? List<*> ?: error("Expected array")
}

/** Small bounded schema JSON reader. Rejects duplicate keys, noninteger numbers and trailing data. */
internal class StrictJson(private val s: String) {
    private var i = 0
    private fun bad(): Nothing = throw IOException("Invalid catalog JSON at offset $i")
    private fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }
    private fun take(c: Char): Boolean { ws(); return if (i < s.length && s[i] == c) { i++; true } else false }
    private fun need(c: Char) { if (!take(c)) bad() }
    fun read(): Any? { val x = value(0); ws(); if (i != s.length) bad(); return x }
    private fun value(depth: Int): Any? {
        if (depth > 12) bad(); ws(); if (i >= s.length) bad()
        return when (s[i]) {
            '{' -> { i++; val m = linkedMapOf<String, Any?>(); if (!take('}')) { do { ws(); val k = string(); if (m.containsKey(k) || m.size >= 64) bad(); need(':'); m[k] = value(depth+1) } while (take(',')); need('}') }; m }
            '[' -> { i++; val a = mutableListOf<Any?>(); if (!take(']')) { do { if (a.size >= 512) bad(); a += value(depth+1) } while (take(',')); need(']') }; a }
            '"' -> string()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            in '0'..'9', '-' -> { val start = i; if (s[i] == '-') i++; if (i >= s.length) bad(); if (s[i] == '0') i++ else { if (s[i] !in '1'..'9') bad(); while (i < s.length && s[i] in '0'..'9') i++ }; s.substring(start, i).toLongOrNull() ?: bad() }
            else -> bad()
        }
    }
    private fun literal(word: String, result: Any?): Any? { if (!s.startsWith(word, i)) bad(); i += word.length; return result }
    private fun string(): String {
        if (i >= s.length || s[i++] != '"') bad(); val b = StringBuilder()
        while (i < s.length) {
            val c = s[i++]
            if (c == '"') { val result = b.toString(); var p = 0; while(p < result.length) { val ch = result[p++]; if (Character.isHighSurrogate(ch)) { if (p >= result.length || !Character.isLowSurrogate(result[p++])) bad() } else if (Character.isLowSurrogate(ch)) bad() }; return result }
            if (c < ' ') bad()
            if (c != '\\') b.append(c) else {
                if (i >= s.length) bad()
                b.append(when (val e = s[i++]) { '"', '\\', '/' -> e; 'b' -> '\b'; 'f' -> '\u000c'; 'n' -> '\n'; 'r' -> '\r'; 't' -> '\t'; 'u' -> { if (i+4 > s.length) bad(); val hex = s.substring(i,i+4); if (hex.any { it !in "0123456789abcdefABCDEF" }) bad(); val n = hex.toIntOrNull(16) ?: bad(); i += 4; n.toChar() }; else -> bad() })
            }
            if (b.length > 4096) bad()
        }; bad()
    }
}

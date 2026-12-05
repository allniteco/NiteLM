package com.allniteco.nitelm.core

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object LegacyRecovery {
    private const val STAGE = "legacy-recovery.zip.part"
    private const val MAX_ITEM = 16 * 1024 * 1024
    private const val MAX_TOTAL = 2L * 1024 * 1024 * 1024
    private val groups = listOf("documents", "document_originals", "document_masters",
        "document_versions", "restored_documents")
    private val vaultFields = listOf("encryptedPagePaths", "encryptedOriginalPaths", "encryptedColorMasterPaths")
    private val documentFiles = listOf("imagePath", "originalImagePath", "colorMasterPath")
    private val documentLists = listOf("pageImagePaths", "pageOriginalPaths", "pageColorMasterPaths")

    fun hasData(context: Context): Boolean =
        context.getSharedPreferences("nitescan_document_store", Context.MODE_PRIVATE).contains("documents") ||
            context.getSharedPreferences("nitescan_private_vault", Context.MODE_PRIVATE).contains("encrypted_index_v1")

    fun clearInterruptedExport(context: Context) {
        File(context.cacheDir, STAGE).delete()
    }

    suspend fun export(context: Context, target: Uri, includeVault: Boolean) = withContext(Dispatchers.IO) {
        val stage = File(context.cacheDir, STAGE)
        val documents = context.getSharedPreferences("nitescan_document_store", Context.MODE_PRIVATE)
            .getString("documents", "[]") ?: "[]"
        val collaboration = context.getSharedPreferences("nitescan_collaboration_store", Context.MODE_PRIVATE)
            .getString("records", "[]") ?: "[]"
        val encodedVault = if (includeVault) {
            context.getSharedPreferences("nitescan_private_vault", Context.MODE_PRIVATE)
                .getString("encrypted_index_v1", null)
        } else null
        val key = if (encodedVault != null) {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            store.getKey("nitescan_private_vault_aes_v1", null) as? SecretKey
                ?: throw IOException("The original vault key is unavailable")
        } else null
        check(stage.createNewFile()) { "Another recovery export is already active" }
        try {
            writeArchive(context.filesDir, stage, documents, collaboration, encodedVault, key)
            context.contentResolver.openOutputStream(target, "wt")?.use { output ->
                stage.inputStream().use { source ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            } ?: throw IOException("The export destination could not be opened")
        } finally {
            stage.delete()
        }
    }

    internal suspend fun writeArchive(
        root: File, stage: File, documents: String, collaboration: String, encodedVault: String?, key: SecretKey?,
    ) {
        require(documents.length <= MAX_ITEM && collaboration.length <= MAX_ITEM)
        val documentIndex = JSONArray(documents)
        val collaborationIndex = JSONArray(collaboration)
        val canonicalRoot = root.canonicalFile
        val prefix = canonicalRoot.path + File.separator
        val vaultRoot = File(canonicalRoot, "private_vault").absolutePath + File.separator
        fun relativeDocument(path: String): String {
            val file = File(path).absoluteFile
            require(file.path.startsWith(prefix) && file.canonicalFile == file && file.isFile) {
                "A document references missing or unsafe media"
            }
            val relative = file.path.removePrefix(prefix)
            require(relative.substringBefore('/') in groups)
            return "legacy/$relative"
        }
        for (index in 0 until documentIndex.length()) {
            val record = documentIndex.getJSONObject(index)
            for (field in documentFiles) {
                record.optString(field).takeIf { it.isNotBlank() }?.let { record.put(field, relativeDocument(it)) }
            }
            for (field in documentLists) {
                val values = record.optJSONArray(field) ?: continue
                for (page in 0 until values.length()) values.put(page, relativeDocument(values.getString(page)))
            }
        }
        val manifest = JSONObject().put("format", "nitescan-recovery-v1")
            .put("documents", documentIndex).put("collaboration", collaborationIndex)
        val budget = minOf(MAX_TOTAL, stage.parentFile!!.usableSpace - 64L * 1024 * 1024)
        var bytes = 0L
        var entries = 0
        ZipOutputStream(stage.outputStream().buffered()).use { zip ->
            fun entry(name: String, amount: Long) {
                bytes += amount
                require(++entries <= 10_000 && bytes <= budget) { "Recovery archive exceeds its size or storage limit" }
                zip.putNextEntry(ZipEntry(name))
            }
            suspend fun addMedia(file: File) {
                currentCoroutineContext().ensureActive()
                require(file.canonicalFile == file.absoluteFile && file.path.startsWith(prefix)) { "Unsafe recovery path" }
                if (file.isDirectory) {
                    file.listFiles()?.forEach { addMedia(it) } ?: throw IOException("Unreadable recovery folder")
                } else {
                    require(file.isFile)
                    val size = file.length()
                    entry("legacy/" + file.path.removePrefix(prefix), size)
                    file.inputStream().use { source ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = source.read(buffer)
                            if (count < 0) break
                            copied += count
                            require(copied <= size) { "Legacy media changed during export" }
                            zip.write(buffer, 0, count)
                        }
                        require(copied == size) { "Legacy media changed during export" }
                    }
                    zip.closeEntry()
                }
            }
            for (group in groups) File(canonicalRoot, group).takeIf { it.exists() }?.let { addMedia(it) }
            if (encodedVault != null) {
                requireNotNull(key)
                require(encodedVault.length <= MAX_ITEM * 2)
                val index = JSONArray(decrypt(Base64.decode(encodedVault, Base64.NO_WRAP), key).decodeToString())
                for (doc in 0 until index.length()) {
                    val record = index.getJSONObject(doc)
                    for (field in vaultFields) {
                        val paths = record.optJSONArray(field) ?: continue
                        val exported = JSONArray()
                        for (page in 0 until paths.length()) {
                            currentCoroutineContext().ensureActive()
                            val source = File(paths.getString(page)).absoluteFile
                            require(source.path.startsWith(vaultRoot) && source.canonicalFile == source && source.isFile)
                            require(source.length() in 1..MAX_ITEM.toLong()) { "A vault page exceeds the recovery limit" }
                            val clear = decrypt(source.readBytes(), key)
                            val extension = when {
                                clear.size >= 3 && clear[0] == 0xff.toByte() && clear[1] == 0xd8.toByte() -> "jpg"
                                clear.size >= 4 && clear.copyOfRange(0, 4).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47)) -> "png"
                                clear.size >= 5 && clear.copyOfRange(0, 5).decodeToString() == "%PDF-" -> "pdf"
                                else -> "bin"
                            }
                            val name = "vault/${doc + 1}/$field/${page + 1}.$extension"
                            try {
                                entry(name, clear.size.toLong())
                                zip.write(clear)
                                zip.closeEntry()
                            } finally {
                                clear.fill(0)
                            }
                            exported.put(name)
                        }
                        record.remove(field)
                        record.put(field.removePrefix("encrypted").replaceFirstChar { it.lowercaseChar() }, exported)
                    }
                }
                manifest.put("vault", index)
            }
            val index = manifest.toString().encodeToByteArray()
            require(index.size <= MAX_ITEM) { "Recovery index is too large" }
            entry("recovery-index.json", index.size.toLong())
            zip.write(index)
            zip.closeEntry()
        }
    }

    private fun decrypt(envelope: ByteArray, key: SecretKey): ByteArray {
        require(envelope.size in 33..MAX_ITEM) { "Invalid encrypted vault item" }
        val ivBytes = ByteBuffer.wrap(envelope).int
        require(ivBytes in 12..16 && envelope.size > 4 + ivBytes + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, envelope, 4, ivBytes))
        return cipher.doFinal(envelope, 4 + ivBytes, envelope.size - 4 - ivBytes)
    }
}

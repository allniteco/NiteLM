package com.allniteco.nitelm.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.DataInput
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

data class ModelSelection(val uri: Uri, val name: String, val size: Long?,
    val architecture: String? = null, val modelName: String? = null, val preflightError: String? = null)
data class LocalModel(val sha256: String, val name: String, val architecture: String, val size: Long) {
    val referenceArtifact get() = sha256 == ModelRepository.REFERENCE_SHA
    val label get() = ModelRepository.knownLabel(sha256) ?: "$architecture · user import"
}

class ModelRepository(private val context: Context) {
    private val directory = File(context.filesDir, "models")
    private val partial get() = File(directory, "import.part")

    fun selection(uri: Uri): ModelSelection {
        val selected = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) null else ModelSelection(
                    uri,
                    cursor.getString(0)?.take(150) ?: "Selected GGUF",
                    if (cursor.isNull(1)) null else cursor.getLong(1).takeIf { it >= 0 }
                )
            } ?: ModelSelection(uri, "Selected GGUF", null)

        return try {
            val source = context.contentResolver.openInputStream(uri) ?: throw IOException("Could not open the selected file")
            val metadata = DataInputStream(source.buffered()).use { input ->
                GgufHeader(input) { length ->
                    var remaining = length
                    while (remaining > 0) {
                        val skipped = input.skip(remaining)
                        remaining -= if (skipped > 0) skipped else {
                            input.readByte()
                            1
                        }
                    }
                }.read()
            }
            val architecture = metadata["general.architecture"]
            selected.copy(architecture = architecture, modelName = metadata["general.name"]?.take(100),
                preflightError = if (architecture != ARCHITECTURE) "This GGUF architecture is unsupported" else null)
        } catch (e: IOException) {
            selected.copy(preflightError = "The GGUF header could not be read")
        } catch (e: IllegalArgumentException) {
            selected.copy(preflightError = "The GGUF metadata is invalid")
        }
    }
    fun installed(): List<LocalModel> {
        partial.delete()
        return directory.listFiles().orEmpty().mapNotNull { file ->
            val hash = file.nameWithoutExtension
            if (file.extension != "gguf" || !SHA256.matches(hash)) null
            else runCatching { inspect(file, hash) }.getOrNull()
        }.sortedBy { it.name }
    }

    fun file(model: LocalModel): File {
        require(SHA256.matches(model.sha256))
        return File(directory, "${model.sha256}.gguf")
    }

    suspend fun import(selection: ModelSelection, progress: (Long) -> Unit, validate: suspend (File) -> Unit): LocalModel {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not open private model storage")
        val budget = directory.usableSpace - 64L * 1024 * 1024
        if (budget <= 0 || (selection.size ?: 0) > budget) throw IOException("Insufficient storage to import this model")
        val digest = MessageDigest.getInstance("SHA-256")
        var copied: Long
        try {
            val input = context.contentResolver.openInputStream(selection.uri) ?: throw IOException("Could not open the selected file")
            input.use { source ->
                FileOutputStream(partial).use { target ->
                    val magic = ByteArray(4).also { DataInputStream(source).readFully(it) }
                    if (!magic.contentEquals(byteArrayOf(71, 71, 85, 70))) throw IOException("The file does not have a GGUF header")
                    target.write(magic)
                    digest.update(magic)
                    copied = 4L
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > budget) throw IOException("Insufficient storage to finish the import")
                        target.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        progress(copied)
                    }
                    target.fd.sync()
                }
            }
            if (selection.size != null && copied != selection.size) throw IOException("The selected file was incomplete or changed during import")
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val expected = knownArtifacts[selection.name]?.first
            if (expected != null && hash != expected) throw IOException("Checksum mismatch for the named model artifact")
            val model = inspect(partial, hash)
            if (file(model).exists()) throw IOException("This model is already installed")
            validate(partial)
            currentCoroutineContext().ensureActive()
            if (!partial.renameTo(file(model))) throw IOException("Could not finish the model import")
            return model
        } finally {
            partial.delete()
        }
    }

    fun remove(model: LocalModel) {
        if (!file(model).delete()) throw IOException("Could not remove the model")
    }

    private fun inspect(file: File, hash: String): LocalModel = RandomAccessFile(file, "r").use { data ->
        val header = GgufHeader(data) { bytes ->
            if (bytes > data.length() - data.filePointer) throw IOException("Truncated GGUF metadata")
            data.seek(data.filePointer + bytes)
        }
        val metadata = header.read()
        val architecture = metadata["general.architecture"]
        if (architecture != ARCHITECTURE) throw IOException("Unsupported GGUF architecture: ${architecture ?: "unknown"}")
        val name = knownArtifacts.entries.firstOrNull { it.value.first == hash }?.key?.removeSuffix("-Q4_K_M.gguf")
            ?: metadata["general.name"]?.take(100) ?: "Imported model"
        LocalModel(hash, name, architecture, file.length())
    }

    companion object {
        private val SHA256 = Regex("[0-9a-f]{64}")
        private const val ARCHITECTURE = "qwen35"
        const val REFERENCE_NAME = "Qwen3.5-0.8B-Q4_K_M.gguf"
        const val REFERENCE_SHA = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517"
        private val knownArtifacts = mapOf(
            REFERENCE_NAME to (REFERENCE_SHA to "Qwen · 0.8B · Q4_K_M"),
            "Qwen3.5-2B-Q4_K_M.gguf" to
                ("aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223" to "Qwen · 2B · Q4_K_M"),
            "Qwen3.5-4B-Q4_K_M.gguf" to
                ("00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4" to "Qwen · 4B · Q4_K_M"),
            "Qwen3.5-9B-Q4_K_M.gguf" to
                ("03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8" to "Qwen · 9B · Q4_K_M"),
        )

        internal fun knownLabel(sha256: String): String? =
            knownArtifacts.values.firstOrNull { it.first == sha256 }?.second
    }
}

private class GgufHeader(private val file: DataInput, private val skipBytes: (Long) -> Unit) {
    private var skippedBytes = 0L
    private fun u32(): Int = Integer.reverseBytes(file.readInt())
    private fun u64(): Long = java.lang.Long.reverseBytes(file.readLong()).also {
        if (it < 0) throw IOException("Invalid GGUF field length")
    }
    private fun skip(bytes: Long) {
        if (bytes > 64L * 1024 * 1024 - skippedBytes) throw IOException("GGUF metadata is too large")
        skippedBytes += bytes
        skipBytes(bytes)
    }
    private fun string(limit: Int): String {
        val length = u64()
        if (length > limit) throw IOException("GGUF metadata field is too large")
        return ByteArray(length.toInt()).also { file.readFully(it) }.decodeToString(throwOnInvalidSequence = true)
    }
    private fun width(type: Int): Int = when (type) {
        0, 1, 7 -> 1
        2, 3 -> 2
        4, 5, 6 -> 4
        10, 11, 12 -> 8
        else -> throw IOException("Unsupported GGUF metadata type")
    }
    private fun skipValue(type: Int) {
        when (type) {
            8 -> skip(u64())
            9 -> {
                val element = u32()
                val count = u64()
                if (count > 2_000_000) throw IOException("GGUF metadata array is too large")
                if (element == 8) repeat(count.toInt()) { skip(u64()) }
                else skip(count * width(element))
            }
            else -> skip(width(type).toLong())
        }
    }

    fun read(): Map<String, String> {
        if (file.readInt() != 0x47475546 || u32() != 3) throw IOException("Expected a GGUF version 3 model")
        val tensors = u64()
        val count = u64()
        if (tensors !in 1..100_000 || count !in 1..4096) throw IOException("Invalid GGUF header counts")
        val metadata = mutableMapOf<String, String>()
        repeat(count.toInt()) {
            val key = string(1024)
            val type = u32()
            if (key in setOf("general.architecture", "general.name") && type == 8) metadata[key] = string(4096)
            else skipValue(type)
            if (metadata.size == 2) return metadata
        }
        return metadata
    }
}

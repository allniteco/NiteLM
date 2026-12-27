package com.allniteco.nitelm.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.allniteco.nitelm.distribution.DownloadRejected
import com.allniteco.nitelm.distribution.HuggingFaceTransfer
import com.allniteco.nitelm.distribution.ModelArtifact
import com.allniteco.nitelm.distribution.MAX_MODEL_BYTES
import com.allniteco.nitelm.distribution.ModelCatalog
import com.allniteco.nitelm.distribution.REFERENCE_SHA256
import com.allniteco.nitelm.distribution.STORAGE_RESERVE
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.DataInput
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

data class ModelSelection(val uri: Uri, val name: String, val size: Long?,
    val architecture: String? = null, val modelName: String? = null, val preflightError: String? = null)
/** Whether a model can write its reasoning before the answer: never, when asked to, or every time. */
enum class Reasoning { None, Optional, Always }

private val reasonsAlways = Regex("""(?i)\b(r1|reasoning|thinking|qwq)\b""")

/** Read from the chat template: a switch means the model reasons on request; the reasoning models without one always do. */
internal fun reasoningOf(name: String, template: String?): Reasoning = when {
    template == null -> Reasoning.None
    "enable_thinking" in template && "<think>" in template -> Reasoning.Optional
    "think>" in template && reasonsAlways.containsMatchIn(name) -> Reasoning.Always
    else -> Reasoning.None
}

data class LocalModel(val sha256: String, val name: String, val architecture: String, val size: Long,
    val reasoning: Reasoning = Reasoning.Optional, val parameters: String = "", val quant: String = "") {
    val referenceArtifact get() = sha256 == ModelRepository.REFERENCE_SHA
    val label get() = ModelRepository.knownLabel(sha256) ?: listOf(parameters, quant).filter { it.isNotEmpty() }.ifEmpty { listOf(architecture) }.joinToString(" · ")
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
            if ((selected.size ?: 0) > MAX_IMPORT_BYTES) throw IOException("GGUF exceeds the import limit")
            val source = context.contentResolver.openInputStream(uri) ?: throw IOException("Could not open the selected file")
            val metadata = readGguf(source)
            val architecture = metadata["general.architecture"]
            selected.copy(architecture = architecture, modelName = metadata["general.name"]?.take(100),
                preflightError = if (!chats(metadata)) "This file is not a chat model NiteLM can run" else null)
        } catch (e: IOException) {
            selected.copy(preflightError = "The GGUF header could not be read")
        } catch (e: IllegalArgumentException) {
            selected.copy(preflightError = "The GGUF metadata is invalid")
        }
    }
    fun clearInterruptedImport() { partial.delete() }

    fun installed(): List<LocalModel> {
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

    /** The installed part that lets [model] see pictures. It was checked when it was put there. */
    internal fun eyes(model: LocalModel): File? = ModelCatalog.eyes[model.sha256]?.let { part -> target(part).takeIf { it.length() == part.bytes } }

    private fun isEyes(artifact: ModelArtifact) = ModelCatalog.eyes.values.any { it.sha256 == artifact.sha256 }
    /** Under another ending, so the picture part of a model is never listed as a model. */
    private fun target(artifact: ModelArtifact) = File(directory, artifact.sha256 + if (isEyes(artifact)) ".mmproj" else ".gguf")

    suspend fun import(selection: ModelSelection, progress: (Long) -> Unit, authorize: (String) -> Unit = {}, validate: suspend (File) -> Unit): LocalModel {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not open private model storage")
        val budget = minOf(directory.usableSpace - STORAGE_RESERVE, MAX_IMPORT_BYTES)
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
                        if (count == 0) throw IOException("The file provider returned no data")
                        if (copied > budget) throw IOException("The GGUF exceeds the import or storage limit")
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
            authorize(hash)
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

    internal fun hasVerifiedArtifact(artifact: ModelArtifact, check: () -> Unit): Boolean {
        val target = target(artifact)
        if (!target.isFile) return false
        return try {
            HuggingFaceTransfer.verify(target, artifact.bytes, artifact.sha256, check)
            if (!isEyes(artifact)) inspect(target, artifact.sha256)
            true
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    internal fun installVerified(source: File, artifact: ModelArtifact, check: () -> Unit) {
        if (!directory.isDirectory && !directory.mkdirs()) throw DownloadRejected("Could not create model storage")
        HuggingFaceTransfer.verify(source, artifact.bytes, artifact.sha256, check)
        // The picture part is no chat model: its fingerprint, fixed in the catalogue, is its whole check.
        try {
            if (!isEyes(artifact)) inspect(source, artifact.sha256)
        } catch (_: IOException) {
            throw DownloadRejected("Unsupported or damaged GGUF model")
        } catch (_: IllegalArgumentException) {
            throw DownloadRejected("Unsupported or damaged GGUF model")
        }
        check()
        Files.move(source.toPath(), target(artifact).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    suspend fun verifiedFile(model: LocalModel): File {
        val source = file(model)
        // Hashing a whole model takes seconds; a file this process already verified, unchanged in size and time
        // since, is the same file, so switching back to it loads at once.
        val stamp = Triple(source.absolutePath, source.length(), source.lastModified())
        if (verified[model.sha256] == stamp) return source
        val job = currentCoroutineContext()
        HuggingFaceTransfer.verify(source, model.size, model.sha256) { job.ensureActive() }
        verified[model.sha256] = stamp
        return source
    }

    private val verified = java.util.concurrent.ConcurrentHashMap<String, Triple<String, Long, Long>>()

    fun remove(model: LocalModel) {
        verified.remove(model.sha256)
        if (!file(model).delete()) throw IOException("Could not remove the model")
        ModelCatalog.eyes[model.sha256]?.let { target(it).delete() }
    }

    // Buffered: the vocabulary holds ~250k strings, and unbuffered reads kept startup on the splash for ~12 s.
    private fun readGguf(source: java.io.InputStream): Map<String, String> =
        DataInputStream(source.buffered(64 * 1024)).use { input ->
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

    private fun inspect(file: File, hash: String): LocalModel {
        val metadata = readGguf(file.inputStream())
        val architecture = metadata["general.architecture"]
        if (architecture == null || !chats(metadata)) throw IOException("Unsupported GGUF architecture: ${architecture ?: "unknown"}")
        val name = ModelCatalog.artifacts.firstOrNull { it.sha256 == hash }?.name
            ?: metadata["general.name"]?.take(100) ?: "Imported model"
        return LocalModel(hash, name, architecture, file.length(), reasoningOf(name, metadata[TEMPLATE]),
            metadata["general.size_label"]?.take(12).orEmpty(), quantNamed(metadata["general.file_type"]))
    }

    companion object {
        private val SHA256 = Regex("[0-9a-f]{64}")
        private const val MAX_IMPORT_BYTES = MAX_MODEL_BYTES
        /** Chat models the bundled llama.cpp runs as text. Others would load slowly and then fail, or need parts NiteLM lacks. */
        internal val architectures = setOf("qwen35", "qwen3", "qwen2", "llama", "gemma", "gemma2", "gemma3", "gemma3n", "gemma4",
            "phi3", "mistral3", "smollm3", "granite", "granitehybrid", "lfm2", "lfm3", "olmo2", "exaone4", "ernie4_5",
            "hunyuan-dense", "falcon-h1", "minicpm", "internlm2", "nemotron", "stablelm", "glm4", "cohere2", "seed_oss", "apertus")

        internal fun chats(metadata: Map<String, String>) =
            metadata["general.architecture"] in architectures
        const val REFERENCE_NAME = "Qwen3.5-0.8B-Q4_K_M.gguf"
        const val REFERENCE_SHA = REFERENCE_SHA256
        private val knownArtifacts = ModelCatalog.artifacts.associate {
            it.filename to (it.sha256 to "${it.publisher} · ${it.parameters} · ${it.quant}")
        }

        internal fun knownLabel(sha256: String): String? =
            knownArtifacts.values.firstOrNull { it.first == sha256 }?.second
    }
}

/** llama.cpp's own numbering of the ways to compress a model (llama_ftype); the gaps are kinds it no longer reads. */
private val quantNames = "F32 F16 Q4_0 Q4_1 - - - Q8_0 Q5_0 Q5_1 Q2_K Q3_K_S Q3_K_M Q3_K_L Q4_K_S Q4_K_M Q5_K_S Q5_K_M Q6_K IQ2_XXS IQ2_XS Q2_K_S IQ3_XS IQ3_XXS IQ1_S IQ4_NL IQ3_S IQ3_M IQ2_S IQ2_M IQ4_XS IQ1_M BF16".split(' ')
internal fun quantNamed(fileType: String?) = fileType?.toIntOrNull()?.let(quantNames::getOrNull)?.takeIf { it != "-" }.orEmpty()

internal const val TEMPLATE = "tokenizer.chat_template"

internal class GgufHeader(private val file: DataInput, private val skipBytes: (Long) -> Unit) {
    private var remaining = 64L * 1024 * 1024
    private fun consume(bytes: Long) {
        if (bytes > remaining) throw IOException("GGUF metadata is too large")
        remaining -= bytes
    }
    private fun u32(): Int {
        consume(4)
        return Integer.reverseBytes(file.readInt())
    }
    private fun u64(): Long {
        consume(8)
        return java.lang.Long.reverseBytes(file.readLong()).also {
        if (it < 0) throw IOException("Invalid GGUF field length")
        }
    }
    private fun skip(bytes: Long) {
        consume(bytes)
        skipBytes(bytes)
    }
    private fun string(limit: Int): String {
        val length = u64()
        if (length > limit) throw IOException("GGUF metadata field is too large")
        consume(length)
        return try {
            ByteArray(length.toInt()).also { file.readFully(it) }.decodeToString(throwOnInvalidSequence = true)
        } catch (e: java.nio.charset.CharacterCodingException) {
            throw IOException("Invalid GGUF metadata encoding", e)
        }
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
        val keys = mutableSetOf<String>()
        repeat(count.toInt()) {
            val key = string(1024)
            if (!keys.add(key)) throw IOException("Duplicate GGUF metadata key")
            val type = u32()
            if (key in setOf("general.architecture", "general.name", "general.size_label") && type == 8) metadata[key] = string(4096)
            else if (key == "general.file_type" && type == 4) metadata[key] = u32().toString()
            else if (key == TEMPLATE && type == 8) metadata[key] = string(256 * 1024)
            else skipValue(type)
        }
        return metadata
    }
}

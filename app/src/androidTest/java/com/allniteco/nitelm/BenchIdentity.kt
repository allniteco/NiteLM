package com.allniteco.nitelm

import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.security.MessageDigest
import org.json.JSONObject

/**
 * What a benchmark actually ran: every model file it opened (path and SHA-256) and the sherpa-onnx native library
 * mapped into this process (so a stock and a patched build can never be confused). Hashing reads each file once.
 */
internal class BenchIdentity {
    private val files = JSONObject()

    /** Records [path] (a file the benchmark loads) and returns it. */
    fun use(path: String): String = path.also { if (!files.has(it)) files.put(it, sha256(File(it))) }

    fun toJson(): JSONObject {
        val maps = File("/proc/self/maps").readLines().map { it.substringAfterLast(' ') }.distinct()
        val native = JSONObject()
        // Extracted libraries map by their own path; uncompressed ones map straight from the app's base.apk.
        maps.filter { it.endsWith("libsherpa-onnx-jni.so") || it.endsWith("libonnxruntime.so") }.forEach { native.put(it, sha256(File(it))) }
        maps.filter { it.endsWith("/base.apk") && "nitelm.uicheck-" in it }.forEach { apk ->
            ZipFile(apk).use { zip ->
                for (name in listOf("lib/arm64-v8a/libsherpa-onnx-jni.so", "lib/arm64-v8a/libonnxruntime.so"))
                    zip.getEntry(name)?.let { native.put("$apk!/$name", sha256(zip.getInputStream(it))) }
            }
        }
        return JSONObject().put("files", files).put("native", native)
    }

    private fun sha256(file: File): String = sha256(file.inputStream())

    private fun sha256(stream: InputStream): String = stream.use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 20)
        while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/** The model files LiveVoice loads for a language (it picks them itself): every model and token file in its folders. */
internal fun recordVoiceFiles(identity: BenchIdentity, filesDir: File, bangla: Boolean) {
    val lang = if (bangla) "bn" else "en"
    listOf("vad", "asr-$lang-stream", "asr-$lang-final", "asr-$lang", "tts-$lang").map { File(filesDir, "voice/$it") }.filter { it.isDirectory }
        .flatMap { it.listFiles().orEmpty().toList() }.filter { it.extension in setOf("onnx", "txt", "json", "wav") }
        .forEach { identity.use(it.path) }
}

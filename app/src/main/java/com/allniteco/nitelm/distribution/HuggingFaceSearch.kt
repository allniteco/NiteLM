package com.allniteco.nitelm.distribution

import com.allniteco.nitelm.core.ModelRepository
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class FoundRepository(val id: String, val downloads: Long)

/** Looks up models on Hugging Face, only when the person asks. Only the words they typed are sent. */
internal object HuggingFaceSearch {
    suspend fun search(query: String): List<FoundRepository> =
        repositories(get("models?filter=gguf&sort=downloads&direction=-1&limit=30&search=" + URLEncoder.encode(query.trim().take(80), "UTF-8")))

    suspend fun artifact(repository: String): ModelArtifact {
        if (!id.matches(repository)) throw IOException("That model has an unexpected name")
        return artifact(repository, get("models/$repository?blobs=true"))
    }

    private val id = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,95}/[A-Za-z0-9][A-Za-z0-9._-]{0,95}")
    private val size = Regex("""(?i)(?<![A-Za-z0-9.])(\d+(?:\.\d+)?[BM])(?![A-Za-z0-9])""")

    internal fun repositories(json: String): List<FoundRepository> = try {
        JSONArray(json).let { all -> (0 until all.length()).map(all::getJSONObject) }
            .map { FoundRepository(it.getString("id"), it.optLong("downloads")) }.filter { id.matches(it.id) }
    } catch (_: JSONException) { throw IOException("Hugging Face sent an unexpected answer") }

    /** The repository's Q4_K_M file, pinned to its exact version and checksum, or the reason it can't run here. */
    internal fun artifact(repository: String, json: String): ModelArtifact {
        try {
            val root = JSONObject(json)
            if (root.opt("gated").let { it != null && it != false && it != JSONObject.NULL }) throw IOException("This model needs a Hugging Face account")
            val architecture = root.optJSONObject("gguf")?.optString("architecture")
            if (architecture !in ModelRepository.architectures) throw IOException("NiteLM can't run this kind of model yet")
            val files = root.getJSONArray("siblings")
            val file = (0 until files.length()).map(files::getJSONObject)
                .firstOrNull { it.getString("rfilename").endsWith("Q4_K_M.gguf", ignoreCase = true) && '/' !in it.getString("rfilename") }
                ?: throw IOException("This model has no Q4_K_M file")
            val bytes = file.getLong("size")
            if (bytes > MAX_MODEL_BYTES) throw IOException("This model is too large for a phone")
            val name = repository.substringAfter('/').removeSuffix("-GGUF").removeSuffix("-gguf").take(60)
            return ModelArtifact(size.find(name)?.value.orEmpty(), root.getString("sha"), bytes,
                file.getJSONObject("lfs").getString("sha256"), recommendedRam(bytes), repository = repository,
                filename = file.getString("rfilename"), name = name, publisher = repository.substringBefore('/'),
                license = root.optJSONObject("cardData")?.optString("license")?.take(60)?.ifEmpty { null } ?: "See the model page",
                about = "From Hugging Face. Not checked by AllNite Co.",
            ).takeIf(ModelArtifact::valid) ?: throw IOException("This model can't be verified after downloading")
        } catch (_: JSONException) { throw IOException("Hugging Face sent an unexpected answer") }
    }

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        val connection = URI("https://huggingface.co/api/$path").toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "NiteLM")
            when (val status = connection.responseCode) {
                200 -> if (connection.url.host != "huggingface.co") throw IOException("Hugging Face sent an unexpected answer")
                429 -> throw IOException("Hugging Face is busy. Try again in a few minutes.")
                else -> throw IOException("Hugging Face returned HTTP $status")
            }
            connection.inputStream.bufferedReader().use { reader ->
                val out = StringBuilder()
                val buffer = CharArray(16 * 1024)
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    out.append(buffer, 0, n)
                    if (out.length > 4_000_000) throw IOException("Hugging Face sent an unexpected answer")
                }
                out.toString()
            }
        } catch (_: java.net.UnknownHostException) { throw IOException("Connect to the internet to search Hugging Face")
        } catch (_: java.net.SocketTimeoutException) { throw IOException("Hugging Face took too long to answer")
        } finally { connection.disconnect() }
    }
}

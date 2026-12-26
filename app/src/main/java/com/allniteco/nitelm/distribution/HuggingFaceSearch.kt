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

/** A repository in a list. [parameters] and [context] are 0 when Hugging Face does not know them. */
internal data class FoundRepository(val id: String, val downloads: Long, val parameters: Long = 0, val context: Int = 0) {
    val size get() = parameterLabel(parameters)
    /** Without the ending every one has, or the maker some uploaders put in front ("Qwen_Qwen3-4B"). */
    val name get() = id.substringAfter('/').replace(Regex("(?i)^[a-z-]+_(?=[a-z])|[-_.]gguf$"), "")
    val brand get() = Brand.of(name)
}

internal class FoundPage(val models: List<FoundRepository>, val next: String?)

/** One model on Hugging Face with every version of it that NiteLM can run, smallest first. */
internal class ModelPage(val id: String, val context: Int, val downloads: Long, val files: List<ModelArtifact>)

/** Looks up models on Hugging Face, only when the person asks. Only the words they typed are sent. */
internal object HuggingFaceSearch {
    /** The most downloaded models that match [query]; everything when it is empty. */
    suspend fun search(query: String): FoundPage = list("models?filter=gguf&sort=downloads&direction=-1&limit=60&expand%5B%5D=gguf&expand%5B%5D=downloads" +
        query.trim().take(80).let { if (it.isEmpty()) "" else "&search=" + URLEncoder.encode(it, "UTF-8") })
    suspend fun more(next: String): FoundPage = list(next)

    private suspend fun list(path: String): FoundPage = get(path).let { (json, next) -> FoundPage(repositories(json), next) }

    suspend fun page(repository: String): ModelPage {
        if (!id.matches(repository)) throw IOException("That model has an unexpected name")
        return page(repository, get("models/$repository?blobs=true").first)
    }

    private val id = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,95}/[A-Za-z0-9][A-Za-z0-9._-]{0,95}")
    private val size = Regex("""(?i)(?<![A-Za-z0-9.])(\d+(?:\.\d+)?[BM])(?![A-Za-z0-9])""")
    /** Parts of a model, and whole models split over several files. */
    private val notAModel = Regex("""(?i)mmproj|imatrix|-\d{5}-of-\d{5}|(^|/)(mtp|draft|vocab)""")
    /** Not made for chatting, or made to answer anything: not something to suggest to everyone. */
    private val notOffered = Regex("(?i)embed|rerank|[-_]tts|whisper|uncensored|abliterat|heretic|nsfw|erotic")

    /** "maker/model", from the name itself or from its page's address. */
    internal fun repositoryIn(text: String): String? {
        val words = text.trim()
        val address = Regex("(?i)^(?:https?://)?(?:www\\.)?(?:huggingface\\.co|hf\\.co)/").find(words)
        if (address == null && "://" in words) return null
        val path = (if (address == null) words else words.substring(address.range.last + 1).substringBefore('?').substringBefore('#').split('/').take(2).joinToString("/"))
        return path.takeIf { id.matches(it) && (address != null || it.any(Char::isLetter)) && ".." !in it }
    }

    internal fun nextIn(link: String?): String? = link?.let { Regex("""<https://huggingface\.co/api/(models\?[^>\s]{1,2000})>;\s*rel="next"""").find(it)?.groupValues?.get(1) }

    /** Only what a phone could chat with: a kind of model NiteLM runs, and small enough in some version. */
    internal fun repositories(json: String): List<FoundRepository> = try {
        JSONArray(json).let { all -> (0 until all.length()).map(all::getJSONObject) }.mapNotNull {
            val gguf = it.optJSONObject("gguf")
            val architecture = gguf?.optString("architecture").orEmpty()
            val found = FoundRepository(it.getString("id"), it.optLong("downloads"), gguf?.optLong("total") ?: 0, gguf?.optInt("context_length") ?: 0)
            found.takeIf { id.matches(found.id) && (architecture.isEmpty() || architecture in ModelRepository.architectures) &&
                found.parameters * .3 <= MAX_MODEL_BYTES && !notOffered.containsMatchIn(found.id) }
        }
    } catch (_: JSONException) { throw IOException("Hugging Face sent an unexpected answer") }

    /** Every version in the repository, each pinned to its exact revision and checksum, or the reason none can run here. */
    internal fun page(repository: String, json: String): ModelPage {
        try {
            val root = JSONObject(json)
            if (root.opt("gated").let { it != null && it != false && it != JSONObject.NULL }) throw IOException("This model needs a Hugging Face account")
            val gguf = root.optJSONObject("gguf")
            if (gguf?.optString("architecture") !in ModelRepository.architectures) throw IOException("NiteLM can't run this kind of model yet")
            val name = repository.substringAfter('/').replace(Regex("(?i)[-_.]gguf$"), "").take(60)
            val license = root.optJSONObject("cardData")?.optString("license")?.take(60)?.ifEmpty { null } ?: "See the model page"
            val siblings = root.getJSONArray("siblings")
            val files = (0 until siblings.length()).map(siblings::getJSONObject)
                .filter { it.getString("rfilename").let { path -> path.endsWith(".gguf", true) && !notAModel.containsMatchIn(path) } }
                .mapNotNull { file ->
                    val bytes = file.optLong("size")
                    ModelArtifact(size.find(name)?.value ?: parameterLabel(gguf!!.optLong("total")), root.getString("sha"), bytes,
                        file.optJSONObject("lfs")?.optString("sha256").orEmpty(), recommendedRam(bytes), repository = repository,
                        filename = file.getString("rfilename"), name = name, publisher = repository.substringBefore('/'), license = license,
                        about = "From Hugging Face. Not tested by AllNite Co.").takeIf(ModelArtifact::valid)
                }.sortedBy { it.bytes }
            if (files.isEmpty()) throw IOException("This model has no file that fits a phone")
            return ModelPage(repository, gguf!!.optInt("context_length"), root.optLong("downloads"), files)
        } catch (_: JSONException) { throw IOException("Hugging Face sent an unexpected answer") }
    }

    /** The answer, and where a list goes on. */
    private suspend fun get(path: String): Pair<String, String?> = withContext(Dispatchers.IO) {
        val connection = URI("https://huggingface.co/api/$path").toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "NiteLM")
            when (val status = connection.responseCode) {
                200 -> if (connection.url.host != "huggingface.co") throw IOException("Hugging Face sent an unexpected answer")
                404 -> throw IOException("There is no such model on Hugging Face")
                401, 403 -> throw IOException("This model is private or does not exist")
                429 -> throw IOException("Hugging Face is busy. Try again in a few minutes.")
                else -> throw IOException("Hugging Face returned HTTP $status")
            }
            val next = nextIn(connection.getHeaderField("Link"))
            connection.inputStream.bufferedReader().use { reader ->
                val out = StringBuilder()
                val buffer = CharArray(16 * 1024)
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    out.append(buffer, 0, n)
                    if (out.length > 8_000_000) throw IOException("Hugging Face sent an unexpected answer")
                }
                out.toString() to next
            }
        } catch (_: java.net.UnknownHostException) { throw IOException("Connect to the internet to search Hugging Face")
        } catch (_: java.net.SocketTimeoutException) { throw IOException("Hugging Face took too long to answer")
        } finally { connection.disconnect() }
    }
}

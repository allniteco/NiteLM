package com.allniteco.nitelm.core

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Snapshot(val conversations: List<Conversation> = emptyList(), val preferences: Preferences = Preferences(), val activeId: String? = null,
    /** False for chats saved before messages kept the files sent with them. */
    val keepsFiles: Boolean = true)
class LocalStore(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "nitelm-state-v1.json"))
    fun read(): Snapshot {
        val bytes = try {
            file.readFully()
        } catch (e: java.io.FileNotFoundException) {
            if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) throw e
            return Snapshot(preferences = Preferences(theme = ThemeChoice.System))
        }
        return decode(bytes)
    }

    internal fun decode(bytes: ByteArray): Snapshot {
        val root = JSONObject(bytes.decodeToString())
        val pref = root.optJSONObject("preferences") ?: JSONObject()
        val contextLimit = pref.optInt("context", 2048).coerceIn(512, 8192)
        fun numeric(key: String, default: Double): Float =
            pref.optDouble(key, default).toFloat().takeIf { it.isFinite() } ?: default.toFloat()
        val p = Preferences(
            theme = when (pref.optString("theme")) {
                "Dark", "Black" -> ThemeChoice.Dark
                "Light" -> ThemeChoice.Light
                "System" -> ThemeChoice.System
                else -> deviceTheme()
            },
            mode = enumValues<Mode>().firstOrNull { it.name == pref.optString("mode") } ?: Mode.Adaptive,
            reducedMotion = pref.optBoolean("reducedMotion"), textScale = numeric("textScale", 1.0).coerceIn(0.85f, 1.4f),
            context = contextLimit, temperature = numeric("temperature", 1.0).coerceIn(0f, 2f),
            topP = numeric("topP", 1.0).coerceIn(0.1f, 1f), threads = pref.optInt("threads",defaultInferenceThreads()).coerceIn(1,4), outputTokens = pref.optInt("outputTokens",512).coerceIn(32,minOf(2048,contextLimit-1)), topK = pref.optInt("topK",20).coerceIn(1,100), seed = pref.optInt("seed",-1), presencePenalty = numeric("presencePenalty", 2.0).coerceIn(0f, 2f), localName = pref.optString("localName").take(48), customInstructions = pref.optString("customInstructions").take(600), useChatContext = pref.optBoolean("useChatContext", true))
        val cs = root.optJSONArray("conversations") ?: JSONArray()
        return Snapshot((0 until cs.length()).map { i ->
            val c = cs.getJSONObject(i); val ms = c.getJSONArray("messages")
            Conversation(c.getString("id"), c.getString("title"), (0 until ms.length()).map { j ->
                val m = ms.getJSONObject(j); Message(m.getString("id"),m.getBoolean("user"),m.getString("text"),m.optBoolean("demo"),m.optBoolean("incomplete"),
                    m.optJSONArray("sources")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty(),
                    m.optJSONArray("files")?.let { a -> (0 until a.length()).map(a::getJSONObject).map { SentFile(it.getString("id"), it.getString("name")) } }.orEmpty(), m.optString("made").ifEmpty { null })
            },c.optBoolean("pinned"),c.optBoolean("bookmarked"),c.optString("project","Personal"),c.optString("parentId").takeIf { it.isNotEmpty() }, c.optLong("updatedAt"), skill = c.optString("skill").ifEmpty { null })
        },p,root.optString("activeId").takeIf { it.isNotEmpty() }, root.optBoolean("keepsFiles"))
    }
    private fun deviceTheme(): ThemeChoice =
        if (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        ) ThemeChoice.Dark else ThemeChoice.Light

    fun write(snapshot: Snapshot) {
        val bytes = encode(snapshot)
        val out = file.startWrite()
        try { out.write(bytes); file.finishWrite(out) } catch(e: Exception) { file.failWrite(out); throw e }
    }

    internal fun encode(snapshot: Snapshot): ByteArray {
        val p = snapshot.preferences
        val root = JSONObject().put("preferences",JSONObject().put("theme",p.theme.name).put("mode",p.mode.name).put("reducedMotion",p.reducedMotion).put("textScale",p.textScale.toDouble()).put("context",p.context).put("temperature",p.temperature.toDouble()).put("topP",p.topP.toDouble()).put("threads",p.threads).put("outputTokens",p.outputTokens).put("topK",p.topK).put("seed",p.seed).put("presencePenalty",p.presencePenalty.toDouble()).put("localName",p.localName).put("customInstructions",p.customInstructions).put("useChatContext",p.useChatContext))
        root.put("activeId", snapshot.activeId.orEmpty()).put("keepsFiles", snapshot.keepsFiles)
        root.put("conversations",JSONArray().apply { snapshot.conversations.forEach { c -> put(JSONObject().put("id",c.id).put("title",c.title).put("pinned",c.pinned).put("bookmarked",c.bookmarked).put("project",c.project).put("parentId",c.parentId ?: "").put("updatedAt",c.updatedAt).put("skill",c.skill.orEmpty()).put("messages",JSONArray().apply { c.messages.forEach { m -> put(JSONObject().put("id",m.id).put("user",m.user).put("text",m.text).put("demo",m.demo).put("incomplete",m.incomplete).apply {
            if (m.sources.isNotEmpty()) put("sources", JSONArray(m.sources))
            if (m.made != null) put("made", m.made)
            if (m.files.isNotEmpty()) put("files", JSONArray(m.files.map { JSONObject().put("id", it.id).put("name", it.name) }))
        }) } })) } })
        return root.toString().encodeToByteArray()
    }
}

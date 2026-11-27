package com.allniteco.nitelm.core

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Snapshot(val conversations: List<Conversation> = emptyList(), val preferences: Preferences = Preferences())
class LocalStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "nitelm-state-v1.json"))
    fun read(): Snapshot {
        if (!file.baseFile.exists()) return Snapshot()
        val root = JSONObject(file.readFully().decodeToString())
        val pref = root.optJSONObject("preferences") ?: JSONObject()
        val p = Preferences(
            theme = enumValues<ThemeChoice>().firstOrNull { it.name == pref.optString("theme") } ?: ThemeChoice.System,
            mode = enumValues<Mode>().firstOrNull { it.name == pref.optString("mode") } ?: Mode.Adaptive,
            reducedMotion = pref.optBoolean("reducedMotion"), textScale = pref.optDouble("textScale",1.0).toFloat().coerceIn(0.85f,1.4f),
            context = pref.optInt("context",2048).coerceIn(512,8192), temperature = pref.optDouble("temperature",0.7).toFloat().coerceIn(0f,2f),
            topP = pref.optDouble("topP",0.9).toFloat().coerceIn(0.1f,1f), threads = pref.optInt("threads",2).coerceIn(1,8), outputTokens = pref.optInt("outputTokens",512).coerceIn(128,2048))
        val cs = root.optJSONArray("conversations") ?: JSONArray()
        return Snapshot((0 until cs.length()).map { i ->
            val c = cs.getJSONObject(i); val ms = c.getJSONArray("messages")
            Conversation(c.getString("id"), c.getString("title"), (0 until ms.length()).map { j ->
                val m = ms.getJSONObject(j); Message(m.getString("id"),m.getBoolean("user"),m.getString("text"),m.optBoolean("demo"))
            },c.optBoolean("pinned"),c.optBoolean("bookmarked"),c.optString("project","Personal"),c.optString("parentId").takeIf { it.isNotEmpty() }, c.optLong("updatedAt"))
        },p)
    }
    fun write(snapshot: Snapshot) {
        val p = snapshot.preferences
        val root = JSONObject().put("preferences",JSONObject().put("theme",p.theme.name).put("mode",p.mode.name).put("reducedMotion",p.reducedMotion).put("textScale",p.textScale.toDouble()).put("context",p.context).put("temperature",p.temperature.toDouble()).put("topP",p.topP.toDouble()).put("threads",p.threads).put("outputTokens",p.outputTokens))
        root.put("conversations",JSONArray().apply { snapshot.conversations.forEach { c -> put(JSONObject().put("id",c.id).put("title",c.title).put("pinned",c.pinned).put("bookmarked",c.bookmarked).put("project",c.project).put("parentId",c.parentId ?: "").put("updatedAt",c.updatedAt).put("messages",JSONArray().apply { c.messages.forEach { m -> put(JSONObject().put("id",m.id).put("user",m.user).put("text",m.text).put("demo",m.demo)) } })) } })
        val out = file.startWrite()
        try { out.write(root.toString().encodeToByteArray()); file.finishWrite(out) } catch(e: Exception) { file.failWrite(out); throw e }
    }
}

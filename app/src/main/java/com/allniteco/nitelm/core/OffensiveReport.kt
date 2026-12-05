package com.allniteco.nitelm.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal const val REPORT_EXCERPT_LIMIT = 1_000

internal suspend fun deliverOffensiveReport(
    endpoint: String,
    id: String,
    excerpt: String,
    connect: (String) -> HttpsURLConnection = { URL(it).openConnection() as HttpsURLConnection },
) = withContext(Dispatchers.IO) {
    require(excerpt.length <= REPORT_EXCERPT_LIMIT)
    val body = JSONObject().put("id", id).put("category", "offensive_ai_output")
        .put("excerpt", excerpt).toString().encodeToByteArray()
    val connection = connect(endpoint)
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.useCaches = false
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Idempotency-Key", id)
        connection.setFixedLengthStreamingMode(body.size)
        connection.outputStream.use { it.write(body) }
        if (connection.responseCode !in 200..299 || connection.getHeaderField("Report-Receipt") != id) {
            throw IOException("No matching report receipt")
        }
    } finally {
        connection.disconnect()
    }
}

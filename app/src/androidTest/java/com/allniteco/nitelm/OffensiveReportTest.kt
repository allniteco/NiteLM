package com.allniteco.nitelm

import com.allniteco.nitelm.core.deliverOffensiveReport
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OffensiveReportTest {
    private class Receiver(private val code: Int, private val receipt: String?) :
        HttpsURLConnection(URL("https://reports.example.test/report")) {
        val body = ByteArrayOutputStream()
        var closed = false
        override fun getOutputStream() = body
        override fun getResponseCode() = code
        override fun getHeaderField(name: String?): String? = receipt.takeIf { name == "Report-Receipt" }
        override fun connect() = Unit
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getCipherSuite() = "stub"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate>? = null
    }

    @Test fun sendsOnlyConsentedPayloadAndRequiresMatchingReceipt() = runBlocking {
        val id = "04b1087f-cf00-41c5-8d17-54cae5c91fa4"
        val receiver = Receiver(201, id)
        deliverOffensiveReport("https://reports.example.test/report", id, "Synthetic excerpt") { receiver }
        val payload = JSONObject(receiver.body.toString("UTF-8"))
        assertEquals(setOf("excerpt", "id", "category"), payload.keys().asSequence().toSet())
        assertEquals(id, payload.getString("id"))
        assertEquals("Synthetic excerpt", payload.getString("excerpt"))
        assertEquals(id, receiver.getRequestProperty("Idempotency-Key"))
        assertFalse(receiver.instanceFollowRedirects)
        assertTrue(receiver.closed)
    }

    @Test fun failuresAndRedirectsDoNotCountAsDelivered() = runBlocking {
        for ((status, receipt) in listOf(302 to "demo", 429 to null, 200 to "wrong", 204 to null)) {
            val receiver = Receiver(status, receipt)
            try {
                deliverOffensiveReport("https://reports.example.test/report", "demo", "Synthetic excerpt") { receiver }
                fail("Unexpected confirmation for status $status")
            } catch (_: IOException) {
                assertTrue(receiver.closed)
            }
        }
    }
}

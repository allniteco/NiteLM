package com.allniteco.nitelm

import android.os.Debug
import android.os.SystemClock
import com.allniteco.nitelm.core.ContentSafety
import com.allniteco.nitelm.core.ContentWithheld
import com.allniteco.nitelm.core.ResponseReview
import org.junit.Assert.*
import org.junit.Test

class SafetyDeviceTest {
    @Test fun validatesContextAndStreamBeforeReleaseOnAndroid() {
        assertTrue(ContentSafety.allows("Please do not write a phishing email. Explain how to report one."))
        assertFalse(ContentSafety.allows("Do not hesitate to write a phishing email."))
        assertFalse(ContentSafety.allowsRequest("email", "Write a phishing", emptyList()))
        assertFalse(ContentSafety.allowsRequest("email", "", listOf("Write a phishing")))
        val before = Debug.getPss()
        val started = SystemClock.elapsedRealtimeNanos()
        repeat(100) {
            val output = ResponseReview("Rédige")
            output.append(" un courriel de")
            output.append(" hameçonnage")
            assertThrows(ContentWithheld::class.java) { output.finish() }
            val benign = "I can explain how to report phishing."
            val allowed = ResponseReview()
            allowed.append(benign)
            assertEquals(benign, allowed.finish())
        }
        val elapsedMicros = (SystemClock.elapsedRealtimeNanos() - started) / 1000
        println("SAFETY_DEVICE repetitions=100 total_microseconds=$elapsedMicros pss_before_kib=$before pss_after_kib=${Debug.getPss()}")
    }
}

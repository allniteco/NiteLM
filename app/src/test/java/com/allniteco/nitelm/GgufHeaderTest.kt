package com.allniteco.nitelm

import com.allniteco.nitelm.core.GgufHeader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GgufHeaderTest {
    private fun DataOutputStream.string(value: String) {
        val bytes = value.encodeToByteArray()
        writeLong(java.lang.Long.reverseBytes(bytes.size.toLong()))
        write(bytes)
    }

    private fun parse(count: Long, tail: DataOutputStream.() -> Unit): Map<String, String> {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeInt(0x47475546)
            it.writeInt(Integer.reverseBytes(3))
            it.writeLong(java.lang.Long.reverseBytes(1))
            it.writeLong(java.lang.Long.reverseBytes(count))
            it.string("general.architecture")
            it.writeInt(Integer.reverseBytes(8))
            it.string("qwen35")
            it.string("general.name")
            it.writeInt(Integer.reverseBytes(8))
            it.string("Fixture")
            it.tail()
        }
        return DataInputStream(ByteArrayInputStream(bytes.toByteArray())).use { input ->
            GgufHeader(input) { input.skipNBytes(it) }.read()
        }
    }

    @Test fun readsValidMetadata() {
        assertEquals("qwen35", parse(2) {}["general.architecture"])
    }

    @Test fun rejectsTruncationAndDuplicatesAfterDescriptiveFields() {
        assertThrows(IOException::class.java) { parse(3) {} }
        assertThrows(IOException::class.java) { parse(3) { string("general.architecture") } }
    }

    @Test fun rejectsOversizedSkippedMetadata() {
        assertThrows(IOException::class.java) {
            parse(3) {
                string("custom.key")
                writeInt(Integer.reverseBytes(8))
                writeLong(java.lang.Long.reverseBytes(Long.MAX_VALUE))
            }
        }
    }
}

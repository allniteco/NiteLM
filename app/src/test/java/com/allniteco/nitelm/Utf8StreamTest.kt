package com.allniteco.nitelm.core

import org.junit.Assert.assertEquals
import org.junit.Test

class Utf8StreamTest {
    @Test fun decodesBengaliAndEmojiAcrossEveryByteBoundary() {
        val text = "বাংলা 🌓 ASCII"
        val bytes = text.encodeToByteArray()
        for (i in bytes.indices) {
            val stream = Utf8Stream()
            val prefix = stream.append(bytes.copyOfRange(0, i))
            val suffix = stream.append(bytes.copyOfRange(i, bytes.size), end = true)
            assertEquals(text, prefix + suffix)
        }
    }

    @Test fun doesNotEmitIncompleteCharacterBeforeCancellation() {
        val stream = Utf8Stream()
        assertEquals("hi", stream.append(byteArrayOf(104, 105, 0xf0.toByte(), 0x9f.toByte())))
        assertEquals("", stream.append(byteArrayOf()))
    }
}

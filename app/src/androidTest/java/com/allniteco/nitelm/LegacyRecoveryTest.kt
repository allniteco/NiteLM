package com.allniteco.nitelm

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.net.Uri
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.LegacyRecovery
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import java.util.zip.ZipFile
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LegacyRecoveryTest {
    @Test fun exportsThroughContentResolverAndPreservesPrivateIndexes() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName in setOf("com.allniteco.nitelm.phase081", "com.allniteco.nitelm.releaseqa"))
        val prefs = context.getSharedPreferences("nitescan_document_store", 0)
        val mediaDirectory = File(context.filesDir, "documents")
        check(!prefs.contains("documents") && !mediaDirectory.exists())
        val output = File(context.cacheDir, "recovery-destination-${UUID.randomUUID()}.zip")
        assertTrue(mediaDirectory.mkdir())
        val document = File(mediaDirectory, "fixture.jpg")
        try {
            document.writeText("discardable document")
            val index = JSONArray().put(JSONObject().put("imagePath", document.canonicalPath)).toString()
            assertTrue(prefs.edit().putString("documents", index).commit())
            assertTrue(LegacyRecovery.hasData(context))
            LegacyRecovery.export(context, Uri.fromFile(output), includeVault = false)
            ZipFile(output).use { zip ->
                assertNotNull(zip.getEntry("legacy/documents/fixture.jpg"))
                assertNotNull(zip.getEntry("recovery-index.json"))
            }
            assertEquals(index, prefs.getString("documents", null))
            assertEquals("discardable document", document.readText())
            assertFalse(File(context.cacheDir, "legacy-recovery.zip.part").exists())
        } finally {
            prefs.edit().remove("documents").commit()
            document.delete()
            mediaDirectory.delete()
            output.delete()
        }
    }

    @Test fun exportsDocumentsAndAuthenticatedVaultWithoutChangingSource() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName in setOf("com.allniteco.nitelm.phase081", "com.allniteco.nitelm.releaseqa"))
        val scratch = File(context.cacheDir, "recovery-test-${UUID.randomUUID()}").apply { mkdir() }
        val root = File(scratch, "files").apply { mkdir() }.canonicalFile
        val alias = "recovery-test-${UUID.randomUUID()}"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            val key = generator.generateKey()
            val document = File(root, "documents/scan.jpg").apply { parentFile!!.mkdirs(); writeText("document fixture") }
            val vault = File(root, "private_vault/doc/processed/page_1.nsv").apply { parentFile!!.mkdirs() }
            val clear = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0x11)
            val encrypted = envelope(clear, key)
            vault.writeBytes(encrypted)
            val index = JSONArray().put(JSONObject().put("id", "fixture")
                .put("encryptedPagePaths", JSONArray().put(vault.path)))
            val encoded = Base64.encodeToString(envelope(index.toString().encodeToByteArray(), key), Base64.NO_WRAP)
            val archive = File(scratch, "recovery.zip")
            val documents = JSONArray().put(JSONObject().put("imagePath", document.path)).toString()
            LegacyRecovery.writeArchive(root, archive, documents, "[]", encoded, key)
            ZipFile(archive).use { zip ->
                assertEquals("document fixture", zip.getInputStream(zip.getEntry("legacy/documents/scan.jpg")).reader().use { it.readText() })
                assertArrayEquals(clear, zip.getInputStream(zip.getEntry("vault/1/encryptedPagePaths/1.jpg")).use { it.readBytes() })
                val manifest = JSONObject(zip.getInputStream(zip.getEntry("recovery-index.json")).reader().use { it.readText() })
                assertEquals("vault/1/encryptedPagePaths/1.jpg", manifest.getJSONArray("vault")
                    .getJSONObject(0).getJSONArray("pagePaths").getString(0))
                assertEquals("legacy/documents/scan.jpg", manifest.getJSONArray("documents").getJSONObject(0).getString("imagePath"))
            }
            assertArrayEquals(encrypted, vault.readBytes())
            assertEquals("document fixture", document.readText())
            vault.writeBytes(encrypted.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() })
            try {
                LegacyRecovery.writeArchive(root, File(scratch, "rejected.zip"), "[]", "[]", encoded, key)
                fail("Tampered vault bytes were accepted")
            } catch (_: javax.crypto.AEADBadTagException) {
                ZipFile(File(scratch, "rejected.zip")).use { zip ->
                    assertNull(zip.getEntry("vault/1/encryptedPagePaths/1.jpg"))
                }
            }
        } finally {
            store.deleteEntry(alias)
            scratch.deleteRecursively()
        }
    }

    private fun envelope(plain: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain)
        return ByteBuffer.allocate(4 + iv.size + ciphertext.size).putInt(iv.size).put(iv).put(ciphertext).array()
    }
}

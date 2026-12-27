package com.allniteco.nitelm.core

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/*
 * A backup is one zip the person keeps where they like: the chats, the memories, the text of added files and the pictures, in the same
 * form as in the app's own storage. Models are not in it; they are downloaded again.
 */

private const val CHATS = "nitelm-state-v1.json"
private const val LIBRARY = "nitelm-library-v1.json"
private const val FILES = "library/"
private const val MAX_ENTRY = 256L * 1024 * 1024
private const val MAX_TOTAL = 1024L * 1024 * 1024
/** Files are kept under random ids; nothing else is taken from a zip, so no name in it can lead elsewhere. */
private val fileId = Regex("""[0-9A-Za-z-]{1,64}(\.jpg)?""")

internal fun writeBackup(context: Context, uri: Uri, chats: Snapshot, library: Library) {
    val (list, files) = library.backup()
    // "wt": an older, longer file in the same place is cut to length.
    val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("The chosen place is unavailable")
    ZipOutputStream(out.buffered()).use { zip ->
        fun put(name: String, write: () -> Unit) { zip.putNextEntry(ZipEntry(name)); write(); zip.closeEntry() }
        put(CHATS) { zip.write(LocalStore(context).encode(chats)) }
        put(LIBRARY) { zip.write(list) }
        files.forEach { (id, file) -> put(FILES + id) { file.inputStream().use { it.copyTo(zip) } } }
    }
}

/** Reads and checks all of [uri] first, then adds its memories and files to [library]. Its chats are returned. */
internal fun readBackup(context: Context, uri: Uri, library: Library): Snapshot {
    val room = File(context.cacheDir, "restore").apply { deleteRecursively(); if (!mkdirs()) throw IOException("No room to restore") }
    try {
        val found = mutableMapOf<String, File>()
        var total = 0L
        ZipInputStream((context.contentResolver.openInputStream(uri) ?: throw IOException("The file is unavailable")).buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name != CHATS && name != LIBRARY && !(name.startsWith(FILES) && fileId.matches(name.removePrefix(FILES)))) continue
                val file = File(room, name.removePrefix(FILES))
                total += zip.copyAtMost(file, minOf(MAX_ENTRY, MAX_TOTAL - total))
                found[name] = file
            }
        }
        val chats = LocalStore(context).decode((found[CHATS] ?: throw IOException("Not a NiteLM backup")).readBytes())
        found[LIBRARY]?.let { list ->
            library.restore(library.decode(list.readBytes()), found.filterKeys { it.startsWith(FILES) }.mapKeys { it.key.removePrefix(FILES) })
        }
        return chats
    } finally { room.deleteRecursively() }
}

private fun InputStream.copyAtMost(file: File, limit: Long): Long = file.outputStream().use { out ->
    val buffer = ByteArray(64 * 1024)
    var size = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        size += n
        if (size > limit) throw IOException("The backup is too large")
        out.write(buffer, 0, n)
    }
    size
}

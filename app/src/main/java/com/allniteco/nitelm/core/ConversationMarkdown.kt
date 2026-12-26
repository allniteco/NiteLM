package com.allniteco.nitelm.core

import android.content.ContentResolver
import android.net.Uri
import java.io.IOException

internal fun Conversation.appendMarkdownTo(destination: Appendable) {
    messages.forEach { message ->
        val speaker = when {
            message.user -> "You"
            message.demo -> "NiteLM (scripted preview)"
            else -> "NiteLM"
        }
        destination.append("## ").append(speaker).append('\n')
        message.files.forEach { destination.append("[File: ").append(it.name).append("]\n") }
        if (message.text.isNotBlank()) destination.append(message.text).append('\n')
        message.sources.filter { webLink(it) != null }.takeIf { it.isNotEmpty() }?.let { destination.append("\nSources: ").append(it.joinToString(", ")).append('\n') }
        if (message.incomplete) destination.append("\n_Incomplete response_\n")
        destination.append('\n')
    }
}

internal fun Conversation.exportMarkdown(resolver: ContentResolver, uri: Uri) {
    val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open destination")
    stream.bufferedWriter().use(::appendMarkdownTo)
}

package com.allniteco.nitelm.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException
import kotlin.math.max

/*
 * Pictures a person shows NiteLM. A copy is kept in private storage: upright, no larger than a model can use, and without
 * what a camera writes beside the picture (place, time, phone).
 */

/** Longest side kept. The models see at most about a million pixels; this leaves some for looking closer in the app. */
private const val LONGEST = 1600
/** Tokens a model may make of each of [count] pictures. More than 512 read small print hardly better and took a phone over twice as long (docs/LIVE_LEDGER.md). */
internal fun pictureTokens(count: Int) = if (count == 0) 0 else minOf(512, 1024 / count)
/** Pictures read together; more would each be too small to read. */
internal const val MOST_PICTURES = 4

internal fun isImage(context: Context, uri: Uri) = context.contentResolver.getType(uri).orEmpty().startsWith("image/")

/** Reads any picture this phone can open and keeps it at [target]. */
internal fun savePicture(context: Context, uri: Uri, target: File) {
    val picture = try { open(context, uri) } catch (_: IOException) { null } catch (_: SecurityException) { null } catch (_: OutOfMemoryError) { null }
        ?: throw IOException("This picture could not be opened")
    try {
        // Clear parts turn black in a JPEG: white is what they stand on elsewhere.
        val solid = if (!picture.hasAlpha()) picture else Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(picture, 0f, 0f, null) }
        }
        // Synced: the camera's own copy is deleted next, and a phone that loses power would be left with an empty file.
        if (!target.outputStream().use { out -> solid.compress(Bitmap.CompressFormat.JPEG, 92, out).also { out.fd.sync() } }) throw IOException("This picture could not be saved")
    } catch (e: IOException) { target.delete(); throw e }
}

private fun open(context: Context, uri: Uri): Bitmap? {
    val files = context.contentResolver
    // Turns the picture upright by itself.
    if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(files, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = max(info.size.width, info.size.height)
        if (longest > LONGEST) decoder.setTargetSize((info.size.width.toLong() * LONGEST / longest).toInt().coerceAtLeast(1),
            (info.size.height.toLong() * LONGEST / longest).toInt().coerceAtLeast(1))
    }
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    files.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
    val longest = max(size.outWidth, size.outHeight)
    if (longest <= 0) return null
    val rough = files.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit((longest / LONGEST).coerceAtLeast(1)) })
    } ?: return null
    val turned = when (files.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    val scale = (LONGEST.toFloat() / max(rough.width, rough.height)).coerceAtMost(1f)
    return Bitmap.createBitmap(rough, 0, 0, rough.width, rough.height, Matrix().apply { postScale(scale, scale); postRotate(turned) }, true)
}

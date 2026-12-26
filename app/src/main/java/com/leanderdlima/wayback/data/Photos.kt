package com.leanderdlima.wayback.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Pictures of the pillar and of the car park's ticket. Taken by the phone's own camera app, so WAYBACK needs no camera permission, and kept
 * in the app's private folder, so it never shows up in the gallery or a cloud album.
 */
class Photos(private val c: Context) {
    private val dir get() = File(c.filesDir, "photos").apply { mkdirs() }
    private val draft get() = File(dir, "draft.jpg")

    /** Where the camera app should put the picture. */
    fun draftUri(): Uri = FileProvider.getUriForFile(c, c.packageName + ".files", draft.apply { delete() })

    /** Keeps the new picture, smaller, upright, and without the location data cameras write into it. */
    fun keep(id: Long): String? = runCatching {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(draft.path, size)
        if (size.outWidth <= 0) return null
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= 1600) sample *= 2
        val raw = BitmapFactory.decodeFile(draft.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = when (ExifInterface(draft.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
        val k = minOf(1f, 1600f / maxOf(raw.width, raw.height))
        val up = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(k, k); postRotate(turn) }, true)
        val name = "$id-${System.currentTimeMillis()}.jpg"
        File(dir, name).outputStream().use { up.compress(Bitmap.CompressFormat.JPEG, 84, it) }
        draft.delete()
        name
    }.getOrNull()

    /** The code in the new picture. Read before [keep], from the picture as the camera made it: a small code needs every pixel. */
    fun code(): PassCode.Found? = runCatching {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(draft.path, size)
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= 2000) sample *= 2
        BitmapFactory.decodeFile(draft.path, BitmapFactory.Options().apply { inSampleSize = sample })?.let(PassCode::read)
    }.getOrNull()

    fun load(name: String, longest: Int): Bitmap? = runCatching {
        val f = File(dir, name)
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, size)
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= longest) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    fun file(name: String): File? = File(dir, name).takeIf { it.isFile }

    /** Takes in a picture from an export, under a new name, so it can never replace one of yours. Null if it is no picture. */
    fun adopt(f: File): String? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, size)
        if (size.outWidth <= 0) return null
        return "in-${java.util.UUID.randomUUID()}.jpg".also { f.copyTo(File(dir, it)) }
    }

    fun clear() { runCatching { dir.deleteRecursively() } }

    /** Deletes pictures whose record is gone. */
    fun sweep(keep: Set<String>) { runCatching { dir.listFiles()?.forEach { if (it.name !in keep && it.name != "draft.jpg") it.delete() } } }
}

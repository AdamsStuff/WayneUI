package app.waynephone.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * The photo behind home, picked in Setup. WayneUI keeps its own copy, cut to the screen's shape, so
 * it stays when the original is deleted. Anything wrong with it just means the theme's plain background.
 */
object HomePhoto {
    /** What home shows now; null for none. Only changed on the main thread. */
    var image by mutableStateOf<ImageBitmap?>(null)
        private set

    private fun file(c: Context) = File(c.filesDir, "home_photo.jpg")

    /** Reads the saved photo, for when WayneUI starts. */
    suspend fun load(c: Context) {
        image = withContext(Dispatchers.IO) { runCatching { read(file(c)) }.getOrNull() }
    }

    /** Copies the photo at [uri] and shows it. False, and nothing changed, if it can't be read. */
    suspend fun set(c: Context, uri: Uri): Boolean {
        val new = withContext(Dispatchers.IO) {
            runCatching {
                val screen = c.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
                val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
                    val fit = fitPhoto(info.size.width, info.size.height, screen.width(), screen.height())
                    d.setTargetSize(fit.width, fit.height)
                    d.crop = Rect(fit.left, fit.top, fit.left + fit.cropWidth, fit.top + fit.cropHeight)
                    d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val bytes = java.io.ByteArrayOutputStream().also { check(photo.compress(Bitmap.CompressFormat.JPEG, 90, it)) }.toByteArray()
                write(c, bytes)
                read(file(c))
            }.getOrNull()
        } ?: return false
        image = new
        return true
    }

    fun remove(c: Context) {
        file(c).delete()
        image = null
    }

    /** For [app.waynephone.Backup]: the saved photo's file, or null for none. */
    internal fun bytes(c: Context): ByteArray? = runCatching { file(c).takeIf { it.exists() }?.readBytes() }.getOrNull()

    /** For [app.waynephone.Backup]: whether [bytes] is a picture. */
    internal fun isPhoto(bytes: ByteArray): Boolean =
        runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) }.isSuccess

    /** For [app.waynephone.Backup]: saves [bytes] (null for none); [load] then shows it. */
    internal fun replace(c: Context, bytes: ByteArray?) {
        if (bytes == null) file(c).delete() else write(c, bytes)
    }

    private fun read(f: File): ImageBitmap? =
        if (f.exists()) ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)).asImageBitmap() else null

    /** Through a second file, so being stopped halfway never leaves half a photo. */
    private fun write(c: Context, bytes: ByteArray) {
        val part = File(c.filesDir, "home_photo.part")
        part.writeBytes(bytes)
        check(part.renameTo(file(c)))
    }
}

/** The size to read a photo at, and the middle part of that to keep. */
internal data class PhotoFit(val width: Int, val height: Int, val left: Int, val top: Int, val cropWidth: Int, val cropHeight: Int)

/** Shrinks a photo until it just covers the screen (a small one stays as it is), keeping the middle in the screen's shape. */
internal fun fitPhoto(width: Int, height: Int, screenWidth: Int, screenHeight: Int): PhotoFit {
    val scale = maxOf(screenWidth.toDouble() / width, screenHeight.toDouble() / height).coerceAtMost(1.0)
    val w = (width * scale).roundToInt().coerceAtLeast(1)
    val h = (height * scale).roundToInt().coerceAtLeast(1)
    val cw = minOf(w, (h.toDouble() * screenWidth / screenHeight).roundToInt()).coerceAtLeast(1)
    val ch = minOf(h, (w.toDouble() * screenHeight / screenWidth).roundToInt()).coerceAtLeast(1)
    return PhotoFit(w, h, (w - cw) / 2, (h - ch) / 2, cw, ch)
}
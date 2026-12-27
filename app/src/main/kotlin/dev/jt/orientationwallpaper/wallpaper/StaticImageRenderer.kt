package dev.jt.orientationwallpaper.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.os.Handler
import android.util.Log
import dev.jt.orientationwallpaper.CropMath
import dev.jt.orientationwallpaper.PixelSize
import dev.jt.orientationwallpaper.WallpaperSlot
import dev.jt.orientationwallpaper.WallpaperStore
import java.io.File
import java.util.concurrent.ExecutorService

/**
 * Center-crops one still image so it fills the surface. Call [onContentChanged]
 * on the main thread; decoding happens on [executor] and the redraw is posted back.
 */
class StaticImageRenderer(
    override val slot: WallpaperSlot,
    private val store: WallpaperStore,
    private val decoder: WallpaperBitmapDecoder,
    private val targetSize: () -> PixelSize,
    private val visiblePart: (target: PixelSize) -> PixelSize,
    private val executor: ExecutorService,
    private val mainHandler: Handler,
    private val requestRedraw: () -> Unit,
) : OrientationRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var bitmap: Bitmap? = null

    override var colors: ImageColors? = null
        private set

    override var version = 0
        private set

    /** Key of the newest request, whether it is still decoding or already shown. */
    private var requestedKey: String? = null

    /** Written on the main thread; the executor reads it to skip outdated requests. */
    @Volatile
    private var requestGeneration = 0

    override fun onContentChanged() {
        val file = store.imageFile(slot)
        val target = targetSize()
        val keep = visiblePart(target)
        val key = cacheKey(file, target, keep, store.revision())
        if (key == requestedKey) return
        requestedKey = key
        val generation = requestGeneration + 1
        requestGeneration = generation
        executor.execute {
            if (generation != requestGeneration) return@execute
            val decoded = decodeOrNull(file, target, keep)
            val decodedColors = decoded?.let { colorsOrNull(it, target) }
            mainHandler.post {
                if (generation != requestGeneration) {
                    decoded?.recycle()
                    return@post
                }
                val previous = bitmap
                bitmap = decoded
                colors = decodedColors
                version += 1
                if (previous != null && previous !== decoded) previous.recycle()
                requestRedraw()
            }
        }
    }

    override fun draw(canvas: Canvas, surfaceWidth: Int, surfaceHeight: Int) {
        canvas.drawColor(EMPTY_WALLPAPER_COLOR)
        val current = bitmap
        if (current == null || current.isRecycled || surfaceWidth <= 0 || surfaceHeight <= 0) return
        canvas.drawCenterCropped(current, surfaceWidth, surfaceHeight, paint)
    }

    override fun release() {
        requestGeneration += 1
        requestedKey = null
        bitmap?.recycle()
        bitmap = null
        colors = null
        version += 1
    }

    private fun decodeOrNull(file: File?, target: PixelSize, keep: PixelSize): Bitmap? {
        if (file == null || !file.isFile) return null
        return try {
            decoder.decode(file, target, keep)
        } catch (error: Exception) {
            Log.e(TAG, "Failed to decode ${file.name} for $slot", error)
            null
        }
    }

    private fun colorsOrNull(bitmap: Bitmap, target: PixelSize): ImageColors? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
        return try {
            ImageColors.of(bitmap, target)
        } catch (error: Exception) {
            Log.w(TAG, "No colors for $slot", error)
            null
        }
    }

    private fun cacheKey(file: File?, target: PixelSize, keep: PixelSize, revision: Long): String {
        if (file == null) return "empty:$revision:${target.width}x${target.height}"
        return listOf(
            file.absolutePath,
            file.length(),
            file.lastModified(),
            revision,
            target.width,
            target.height,
            keep.width,
            keep.height,
        ).joinToString(":")
    }

    private companion object {
        const val TAG = "StaticImageRenderer"
    }
}

/** Shown where there is no image. */
const val EMPTY_WALLPAPER_COLOR = 0xFF101412.toInt()

/** Fills [width] x [height] with [bitmap], cutting off the overflow evenly. */
fun Canvas.drawCenterCropped(bitmap: Bitmap, width: Int, height: Int, paint: Paint) {
    val crop = CropMath.centerCrop(bitmap.width, bitmap.height, width, height)
    val matrix = Matrix().apply {
        postScale(crop.scale, crop.scale)
        postTranslate(crop.dx, crop.dy)
    }
    drawBitmap(bitmap, matrix, paint)
}

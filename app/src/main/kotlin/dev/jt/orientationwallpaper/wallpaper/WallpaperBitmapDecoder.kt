package dev.jt.orientationwallpaper.wallpaper

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.os.Build
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import dev.jt.orientationwallpaper.DecodePlan
import dev.jt.orientationwallpaper.DecodeTargets
import dev.jt.orientationwallpaper.ExifOrientations
import dev.jt.orientationwallpaper.PixelSize
import dev.jt.orientationwallpaper.SampleSize
import java.io.File
import java.io.IOException

/**
 * Decodes a stored wallpaper down to about the screen size.
 *
 * API 28 and newer use [ImageDecoder], which applies EXIF orientation itself.
 * Older releases (and any file ImageDecoder refuses) go through [BitmapFactory]
 * plus [ExifInterface]. Both follow a [DecodePlan], so the returned bitmap is
 * bounded whatever the shape of the source.
 */
class WallpaperBitmapDecoder {
    /** [keep] is the part around the center that matters; see [DecodePlan.cover]. */
    fun decode(file: File, target: PixelSize, keep: PixelSize = DecodeTargets.EVERYTHING): Bitmap {
        try {
            return decodeInternal(file, target, keep)
        } catch (oom: OutOfMemoryError) {
            throw IOException("Not enough memory to decode ${file.name}", oom)
        }
    }

    private fun decodeInternal(file: File, target: PixelSize, keep: PixelSize): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return decodeResilient { extraSample ->
                    decodeWithImageDecoder(file, target, keep, extraSample)
                }
            } catch (error: IOException) {
                Log.w(TAG, "ImageDecoder failed for ${file.name}; trying BitmapFactory", error)
            }
        }
        return decodeResilient { extraSample ->
            decodeWithBitmapFactory(file, target, keep, extraSample)
        }
    }

    private fun decodeResilient(block: (extraSample: Int) -> Bitmap): Bitmap {
        var extraSample = 1
        var last: OutOfMemoryError? = null
        repeat(6) {
            try {
                return block(extraSample)
            } catch (oom: OutOfMemoryError) {
                last = oom
                extraSample *= 2
            }
        }
        throw last ?: IOException("Could not decode image")
    }

    @SuppressLint("NewApi")
    private fun decodeWithImageDecoder(
        file: File,
        target: PixelSize,
        keep: PixelSize,
        extraSample: Int,
    ): Bitmap {
        val source = ImageDecoder.createSource(file)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val plan = planFor(info.size.width, info.size.height, target, keep, extraSample)
            decoder.setTargetSize(plan.scaledWidth, plan.scaledHeight)
            decoder.crop = Rect(
                plan.cropLeft,
                plan.cropTop,
                plan.cropLeft + plan.cropWidth,
                plan.cropTop + plan.cropHeight,
            )
        }
    }

    private fun decodeWithBitmapFactory(
        file: File,
        target: PixelSize,
        keep: PixelSize,
        extraSample: Int,
    ): Bitmap {
        val orientation = readExifOrientation(file)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Could not read ${file.name}")
        }
        val swapsAxes = ExifOrientations.swapsAxes(orientation)
        val plan = planFor(
            srcWidth = if (swapsAxes) bounds.outHeight else bounds.outWidth,
            srcHeight = if (swapsAxes) bounds.outWidth else bounds.outHeight,
            target = target,
            keep = keep,
            extraSample = extraSample,
        )
        val sample = SampleSize.forOriented(
            srcWidth = bounds.outWidth,
            srcHeight = bounds.outHeight,
            reqWidth = plan.scaledWidth,
            reqHeight = plan.scaledHeight,
            swapsAxes = swapsAxes,
        )
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options)
            ?: throw IOException("Could not decode ${file.name}")
        return applyPlan(applyExif(decoded, orientation), plan)
    }

    /** [extraSample] shrinks the result further after an out-of-memory failure. */
    private fun planFor(
        srcWidth: Int,
        srcHeight: Int,
        target: PixelSize,
        keep: PixelSize,
        extraSample: Int,
    ): DecodePlan {
        return DecodePlan.cover(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            target = PixelSize(target.width / extraSample, target.height / extraSample),
            keep = PixelSize(keep.width / extraSample, keep.height / extraSample),
        )
    }

    /** Finishes the scale that power-of-two sampling left over, and crops. */
    private fun applyPlan(bitmap: Bitmap, plan: DecodePlan): Bitmap {
        if (bitmap.width == plan.cropWidth && bitmap.height == plan.cropHeight) return bitmap
        val sampledX = bitmap.width / plan.scaledWidth.toFloat()
        val sampledY = bitmap.height / plan.scaledHeight.toFloat()
        val left = (plan.cropLeft * sampledX).toInt().coerceIn(0, bitmap.width - 1)
        val top = (plan.cropTop * sampledY).toInt().coerceIn(0, bitmap.height - 1)
        val width = (plan.cropWidth * sampledX).toInt().coerceIn(1, bitmap.width - left)
        val height = (plan.cropHeight * sampledY).toInt().coerceIn(1, bitmap.height - top)
        val matrix = Matrix().apply {
            setScale(plan.cropWidth / width.toFloat(), plan.cropHeight / height.toFloat())
        }
        val fitted = Bitmap.createBitmap(bitmap, left, top, width, height, matrix, true)
        if (fitted != bitmap) bitmap.recycle()
        return fitted
    }

    private fun readExifOrientation(file: File): Int {
        return try {
            ExifInterface(file).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } catch (error: IOException) {
            Log.w(TAG, "No EXIF orientation for ${file.name}", error)
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExif(bitmap: Bitmap, orientation: Int): Bitmap {
        val transform = ExifOrientations.transformFor(orientation)
        if (transform.isIdentity) return bitmap
        val matrix = Matrix()
        if (transform.rotationDegreesClockwise != 0) {
            matrix.postRotate(transform.rotationDegreesClockwise.toFloat())
        }
        if (transform.flipHorizontalAfterRotation) {
            matrix.postScale(-1f, 1f)
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }

    private companion object {
        const val TAG = "WallpaperDecoder"
    }
}

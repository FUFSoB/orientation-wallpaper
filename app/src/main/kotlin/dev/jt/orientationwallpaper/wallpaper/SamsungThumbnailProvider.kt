package dev.jt.orientationwallpaper.wallpaper

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import androidx.core.graphics.createBitmap
import dev.jt.orientationwallpaper.WallpaperStore
import dev.jt.orientationwallpaper.data.DisplaySizes
import dev.jt.orientationwallpaper.data.WallpaperLocations
import dev.jt.orientationwallpaper.wallpaperSlot
import java.io.File

/**
 * Gives One UI a still picture of the wallpaper, for example for the desktops at
 * the top of Recents. One UI cannot capture a live wallpaper itself: it calls the
 * provider with the authority `<package>.provider.sepwallpaper`, and shows a blank
 * card if there is none. This protocol is not documented; it was read from the
 * system server of One UI 9. Other systems never call it.
 *
 * The system keeps the picture until a wallpaper is set again, and also picks
 * the color of the text on the wallpaper from it. So the dim is included even in
 * light mode: otherwise dark text could end up on the dimmed wallpaper.
 */
class SamsungThumbnailProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_GET_THUMBNAIL) return null
        return try {
            val rotation = extras?.getInt(KEY_ROTATION, Surface.ROTATION_0) ?: Surface.ROTATION_0
            thumbnail(rotation)?.let { picture ->
                Bundle().apply { putParcelable(KEY_FILE_DESCRIPTOR, asFileDescriptor(picture)) }
            }
        } catch (error: Exception) {
            Log.e(TAG, "no thumbnail", error)
            null
        }
    }

    /** The launcher stretches the picture to its card, so it must have the shape of the screen. */
    private fun thumbnail(rotation: Int): Bitmap? {
        val context = checkNotNull(context)
        val size = DisplaySizes.atRotation(context, rotation) ?: return null
        val store = WallpaperStore(WallpaperLocations.directory(context))
        val slot = wallpaperSlot(size.width, size.height, size.width, size.height)
        val file = store.imageFile(slot) ?: return null
        val image = WallpaperBitmapDecoder().decode(file, target = size, keep = size)
        val picture = createBitmap(size.width, size.height)
        Canvas(picture).apply {
            drawColor(EMPTY_WALLPAPER_COLOR)
            drawCenterCropped(image, size.width, size.height, Paint(Paint.FILTER_BITMAP_FLAG))
            drawDim(store.settings().dimAlpha(nightMode = true))
        }
        image.recycle()
        return picture
    }

    /** The file is deleted right away; its content lives until the receiver closes it. */
    private fun asFileDescriptor(picture: Bitmap): ParcelFileDescriptor {
        val directory = checkNotNull(context).createDeviceProtectedStorageContext().cacheDir
        val file = File.createTempFile("thumbnail", null, directory)
        try {
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            file.delete()
            picture.recycle()
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ) = 0

    private companion object {
        const val TAG = "SamsungThumbnail"
        const val METHOD_GET_THUMBNAIL = "get_thumbnail"
        const val KEY_ROTATION = "rotation"
        const val KEY_FILE_DESCRIPTOR = "thumbnail_file_descriptor"
        const val JPEG_QUALITY = 90
    }
}

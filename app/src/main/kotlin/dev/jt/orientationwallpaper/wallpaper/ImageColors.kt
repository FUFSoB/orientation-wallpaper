package dev.jt.orientationwallpaper.wallpaper

import android.app.WallpaperColors
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import dev.jt.orientationwallpaper.PixelSize
import dev.jt.orientationwallpaper.TextColor
import dev.jt.orientationwallpaper.TextContrast

/** Colors of one image as it appears on screen. */
@RequiresApi(Build.VERSION_CODES.O_MR1)
class ImageColors private constructor(
    private val plain: WallpaperColors,
    /** A thumbnail of the visible part, small enough to analyze again when the dim changes. */
    private val sample: Bitmap,
) {
    /**
     * What to report while this image is shown. The hints decide whether text on
     * the wallpaper is dark or white, so they describe the visible pixels. The
     * colors seed the system theme, so they come from [themeSource] and ignore
     * the dim: the theme then stays put across rotation and dark mode.
     */
    fun toReport(dimAlpha: Int, textColor: TextColor, themeSource: ImageColors): WallpaperColors {
        val visible = if (dimAlpha == 0) sample else sample.dimmed(dimAlpha)
        val shown = if (dimAlpha == 0) plain else WallpaperColors.fromBitmap(visible)
        // Hints cannot be set before API 31, which is also the first to theme from the wallpaper.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return shown
        val darkText = when (textColor) {
            TextColor.AUTOMATIC -> TextContrast.prefersDarkText(visible.pixels())
            TextColor.WHITE -> false
            TextColor.DARK -> true
        }
        val hints = (shown.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_THEME) or
            (if (darkText) WallpaperColors.HINT_SUPPORTS_DARK_TEXT else 0)
        val theme = themeSource.plain
        return WallpaperColors(theme.primaryColor, theme.secondaryColor, theme.tertiaryColor, hints)
    }

    private fun Bitmap.dimmed(alpha: Int): Bitmap {
        val copy = createBitmap(width, height)
        Canvas(copy).apply {
            drawBitmap(this@dimmed, 0f, 0f, null)
            drawDim(alpha)
        }
        return copy
    }

    private fun Bitmap.pixels(): IntArray {
        return IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    }

    companion object {
        /** The platform analyzes about this many pixels per side, so more is wasted. */
        private const val SAMPLE_EDGE = 112

        /** Slow enough to belong on a background thread. [screen] sets the visible crop. */
        fun of(bitmap: Bitmap, screen: PixelSize): ImageColors {
            val scale = SAMPLE_EDGE / maxOf(screen.width, screen.height, 1).toFloat()
            val width = (screen.width * scale).toInt().coerceAtLeast(1)
            val height = (screen.height * scale).toInt().coerceAtLeast(1)
            val sample = createBitmap(width, height)
            Canvas(sample).drawCenterCropped(bitmap, width, height, Paint(Paint.FILTER_BITMAP_FLAG))
            return ImageColors(WallpaperColors.fromBitmap(sample), sample)
        }
    }
}

fun Canvas.drawDim(alpha: Int) = drawColor(Color.argb(alpha, 0, 0, 0))

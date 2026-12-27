package dev.jt.orientationwallpaper

import kotlin.math.roundToInt

enum class DimMode { OFF, DARK_MODE, ALWAYS }

/** Color of the text the system draws over the wallpaper. */
enum class TextColor { AUTOMATIC, WHITE, DARK }

data class WallpaperSettings(
    val dimMode: DimMode = DimMode.DARK_MODE,
    /** Opacity of the black layer that dims the wallpaper. */
    val dimPercent: Int = DEFAULT_DIM_PERCENT,
    val textColor: TextColor = TextColor.AUTOMATIC,
    /** Image whose colors the system theme follows. */
    val themeSource: WallpaperSlot = WallpaperSlot.PORTRAIT,
) {
    /** Opacity of the dim right now, 0..255. */
    fun dimAlpha(nightMode: Boolean): Int {
        val dims = when (dimMode) {
            DimMode.OFF -> false
            DimMode.DARK_MODE -> nightMode
            DimMode.ALWAYS -> true
        }
        return if (dims) (dimPercent.coerceIn(DIM_PERCENT_RANGE) * 255 / 100f).roundToInt() else 0
    }

    companion object {
        /**
         * On a pure white photo this leaves white text a contrast of 3:1, the
         * WCAG minimum for large text and icons.
         */
        const val DEFAULT_DIM_PERCENT = 45

        val DIM_PERCENT_RANGE = 10..80
    }
}

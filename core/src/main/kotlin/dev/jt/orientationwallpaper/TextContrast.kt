package dev.jt.orientationwallpaper

import kotlin.math.pow

/**
 * Chooses dark or white text for the system to draw over an image.
 *
 * Android's own estimate asks for dark text only on nearly white images, which
 * leaves white text at about 1.5:1 on light gray or pastel ones.
 */
object TextContrast {
    /** WCAG minimum for large text and icons. */
    private const val MIN_CONTRAST = 3.0

    /** Luminance of #212121, a typical "dark text" color. */
    private const val DARK_TEXT_LUMINANCE = 0.0152

    /** White text is unreadable on anything brighter than this. */
    private const val MAX_FOR_WHITE_TEXT = 1.05 / MIN_CONTRAST - 0.05

    /** Dark text is unreadable on anything darker than this. */
    private const val MIN_FOR_DARK_TEXT = (DARK_TEXT_LUMINANCE + 0.05) * MIN_CONTRAST - 0.05

    /** White text usually gets a shadow and copes with mixed images; dark text does not. */
    private const val MAX_DARK_SHARE = 0.1

    /** [pixels] are opaque ARGB colors, as from `Bitmap.getPixels`. */
    fun prefersDarkText(pixels: IntArray): Boolean {
        if (pixels.isEmpty()) return false
        var tooBrightForWhite = 0
        var tooDarkForDark = 0
        for (pixel in pixels) {
            val luminance = luminance(pixel)
            if (luminance > MAX_FOR_WHITE_TEXT) tooBrightForWhite++
            if (luminance < MIN_FOR_DARK_TEXT) tooDarkForDark++
        }
        return tooBrightForWhite * 2 > pixels.size && tooDarkForDark <= pixels.size * MAX_DARK_SHARE
    }

    private fun luminance(color: Int): Double {
        return 0.2126 * LINEAR[color shr 16 and 0xFF] +
            0.7152 * LINEAR[color shr 8 and 0xFF] +
            0.0722 * LINEAR[color and 0xFF]
    }

    private val LINEAR = DoubleArray(256) { value ->
        val channel = value / 255.0
        if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
    }
}

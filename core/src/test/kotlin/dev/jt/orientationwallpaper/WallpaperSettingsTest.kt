package dev.jt.orientationwallpaper

import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperSettingsTest {
    @Test
    fun dimFollowsTheMode() {
        val expected = mapOf(
            DimMode.OFF to (0 to 0),
            DimMode.DARK_MODE to (0 to 128),
            DimMode.ALWAYS to (128 to 128),
        )
        for ((mode, alphas) in expected) {
            val settings = WallpaperSettings(dimMode = mode, dimPercent = 50)
            assertEquals(alphas, settings.dimAlpha(nightMode = false) to settings.dimAlpha(nightMode = true))
        }
    }

    @Test
    fun anOutOfRangeStrengthIsLimited() {
        assertEquals(204, WallpaperSettings(DimMode.ALWAYS, dimPercent = 500).dimAlpha(nightMode = false))
        assertEquals(26, WallpaperSettings(DimMode.ALWAYS, dimPercent = -5).dimAlpha(nightMode = false))
    }

    @Test
    fun whiteTextIsReadableOnAWhitePhotoAtTheDefaultStrength() {
        val channel = 1 - WallpaperSettings().dimAlpha(nightMode = true) / 255.0
        val luminance = ((channel + 0.055) / 1.055).pow(2.4)
        val contrast = 1.05 / (luminance + 0.05)
        assertTrue("contrast was $contrast", contrast >= 3.0)
    }
}

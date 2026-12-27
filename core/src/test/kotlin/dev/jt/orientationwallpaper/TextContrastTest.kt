package dev.jt.orientationwallpaper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextContrastTest {
    @Test
    fun brightImagesGetDarkText() {
        for (color in listOf(0xFFFFFF, 0xFFCDD7, 0xD2D2D2, 0xB4DCFF, 0xFFE040)) {
            assertTrue(Integer.toHexString(color), TextContrast.prefersDarkText(IntArray(100) { color }))
        }
    }

    @Test
    fun darkAndMidtoneImagesGetWhiteText() {
        for (color in listOf(0x000000, 0x0A4619, 0x3060C0, 0x808080)) {
            assertFalse(Integer.toHexString(color), TextContrast.prefersDarkText(IntArray(100) { color }))
        }
        assertFalse(TextContrast.prefersDarkText(IntArray(0)))
    }

    @Test
    fun theDefaultDimAlwaysLeadsToWhiteText() {
        val gray = 255 - WallpaperSettings().dimAlpha(nightMode = true)
        val dimmedWhite = gray shl 16 or (gray shl 8) or gray
        assertFalse(TextContrast.prefersDarkText(IntArray(100) { dimmedWhite }))
    }

    @Test
    fun aBrightImageWithLargeDarkPartsKeepsWhiteText() {
        assertTrue(TextContrast.prefersDarkText(brightWithDark(10)))
        assertFalse(TextContrast.prefersDarkText(brightWithDark(30)))
    }

    private fun brightWithDark(percent: Int) = IntArray(100) { if (it < percent) 0x101010 else 0xF0F0F0 }
}

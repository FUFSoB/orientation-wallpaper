package dev.jt.orientationwallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecodePlanTest {
    @Test
    fun scalesAPhotoToJustCoverTheTarget() {
        assertEquals(
            DecodePlan(3200, 2400, 0, 0, 3200, 2400),
            DecodePlan.cover(4000, 3000, PixelSize(1080, 2400)),
        )
        assertEquals(
            DecodePlan(2400, 1800, 0, 0, 2400, 1800),
            DecodePlan.cover(4000, 3000, PixelSize(2400, 1080)),
        )
    }

    @Test
    fun neverUpscales() {
        assertEquals(
            DecodePlan(800, 600, 0, 0, 800, 600),
            DecodePlan.cover(800, 600, PixelSize(2400, 1080)),
        )
    }

    @Test
    fun keepsOnlyTheRequestedPart() {
        val screen = PixelSize(1080, 2400)
        assertEquals(
            DecodePlan(3200, 2400, 1060, 0, 1080, 2400),
            DecodePlan.cover(4000, 3000, screen, keep = screen),
        )
        // Too small to cover the screen: drawing enlarges it, so more than the overflow stays.
        assertEquals(
            DecodePlan(800, 600, 0, 0, 800, 600),
            DecodePlan.cover(800, 600, screen, keep = screen),
        )
    }

    @Test
    fun trimmingDoesNotChangeWhatIsDrawn() {
        val screens = listOf(PixelSize(1080, 2400), PixelSize(2800, 1752))
        val sources = listOf(4000 to 3000, 3000 to 4000, 800 to 600, 1000 to 5000, 5000 to 1000, 2800 to 1752)
        for (screen in screens) {
            for ((width, height) in sources) {
                val plan = DecodePlan.cover(width, height, screen, keep = screen)
                val whole = CropMath.centerCrop(plan.scaledWidth, plan.scaledHeight, screen.width, screen.height)
                val trimmed = CropMath.centerCrop(plan.cropWidth, plan.cropHeight, screen.width, screen.height)
                val case = "$width x $height on $screen"
                assertEquals(case, whole.scale, trimmed.scale, 0.001f)
                assertEquals(case, whole.dx, trimmed.dx - plan.cropLeft * trimmed.scale, 2f)
                assertEquals(case, whole.dy, trimmed.dy - plan.cropTop * trimmed.scale, 2f)
            }
        }
    }

    @Test
    fun trimsALongScreenshotAroundItsCenter() {
        assertEquals(
            DecodePlan(1080, 30000, 0, 12952, 1080, 4096),
            DecodePlan.cover(1080, 30000, PixelSize(1080, 2400)),
        )
    }

    @Test
    fun trimsAPanoramaAroundItsCenter() {
        assertEquals(
            DecodePlan(16000, 1900, 5952, 0, 4096, 1900),
            DecodePlan.cover(16000, 1900, PixelSize(1080, 2400)),
        )
    }

    @Test
    fun extremeSourcesStayDrawable() {
        // Older Android versions refuse to draw a bitmap above 100 MiB.
        val limit = 100L * 1024 * 1024
        val sources = listOf(1080 to 40000, 40000 to 1080, 1 to 65535, 65535 to 1, 65535 to 65535, 8160 to 6120)
        val targets = listOf(PixelSize(720, 960), PixelSize(960, 720), PixelSize(1080, 2400), PixelSize(4096, 4096))
        for ((width, height) in sources) {
            for (target in targets) {
                val plan = DecodePlan.cover(width, height, target)
                assertTrue("$width x $height -> $plan", plan.cropWidth.toLong() * plan.cropHeight * 4 <= limit)
                assertTrue(plan.cropWidth >= 1 && plan.cropHeight >= 1)
                assertTrue(plan.cropLeft >= 0 && plan.cropLeft + plan.cropWidth <= plan.scaledWidth)
                assertTrue(plan.cropTop >= 0 && plan.cropTop + plan.cropHeight <= plan.scaledHeight)
            }
        }
    }
}

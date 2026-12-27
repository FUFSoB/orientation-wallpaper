package dev.jt.orientationwallpaper

import kotlin.math.roundToInt

/**
 * How to turn a source image into a bitmap of bounded size.
 *
 * The source is scaled to [scaledWidth] x [scaledHeight], then the crop
 * rectangle (in scaled pixels) is kept. All sizes are after EXIF rotation.
 */
data class DecodePlan(
    val scaledWidth: Int,
    val scaledHeight: Int,
    val cropLeft: Int,
    val cropTop: Int,
    val cropWidth: Int,
    val cropHeight: Int,
) {
    companion object {
        /**
         * Scales the source down until it just covers [target], never up, then
         * trims it to [keep] around the center. Drawing at the size of [target]
         * is center-cropped as well, so keeping only [target] loses nothing.
         *
         * Scaling alone is not enough: a 1080x30000 screenshot already has the
         * width of a phone, so it would be decoded whole, and Android throws when
         * asked to draw a bitmap that large. So [DecodeTargets.MAX_EDGE] always applies.
         */
        fun cover(
            srcWidth: Int,
            srcHeight: Int,
            target: PixelSize,
            keep: PixelSize = DecodeTargets.EVERYTHING,
        ): DecodePlan {
            require(srcWidth > 0 && srcHeight > 0) { "source must not be empty, was ${srcWidth}x$srcHeight" }
            val scale = maxOf(
                target.width / srcWidth.toDouble(),
                target.height / srcHeight.toDouble(),
            ).coerceAtMost(1.0)
            val width = (srcWidth * scale).roundToInt().coerceAtLeast(1)
            val height = (srcHeight * scale).roundToInt().coerceAtLeast(1)
            val cropWidth = minOf(width, keep.width, DecodeTargets.MAX_EDGE).coerceAtLeast(1)
            val cropHeight = minOf(height, keep.height, DecodeTargets.MAX_EDGE).coerceAtLeast(1)
            return DecodePlan(
                scaledWidth = width,
                scaledHeight = height,
                cropLeft = (width - cropWidth) / 2,
                cropTop = (height - cropHeight) / 2,
                cropWidth = cropWidth,
                cropHeight = cropHeight,
            )
        }
    }
}

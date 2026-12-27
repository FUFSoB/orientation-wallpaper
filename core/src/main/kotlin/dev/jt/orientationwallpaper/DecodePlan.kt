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
         * trims each side to [maxEdge] around the center.
         *
         * Scaling alone is not enough: a 1080x30000 screenshot already has the
         * width of a phone, so it would be decoded whole, and Android throws when
         * asked to draw a bitmap that large. Drawing is center-cropped, so the
         * trimmed ends are never on screen.
         */
        fun cover(
            srcWidth: Int,
            srcHeight: Int,
            target: PixelSize,
            maxEdge: Int = DecodeTargets.MAX_EDGE,
        ): DecodePlan {
            require(srcWidth > 0 && srcHeight > 0) { "source must not be empty, was ${srcWidth}x$srcHeight" }
            require(maxEdge > 0) { "maxEdge must be positive, was $maxEdge" }
            val scale = maxOf(
                target.width / srcWidth.toDouble(),
                target.height / srcHeight.toDouble(),
            ).coerceAtMost(1.0)
            val width = (srcWidth * scale).roundToInt().coerceAtLeast(1)
            val height = (srcHeight * scale).roundToInt().coerceAtLeast(1)
            val cropWidth = minOf(width, maxEdge)
            val cropHeight = minOf(height, maxEdge)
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

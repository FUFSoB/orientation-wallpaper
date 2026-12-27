package dev.jt.orientationwallpaper.data

import android.app.WallpaperColors
import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.edit

/**
 * The colors last reported to the system. After a reboot Android asks for them
 * before the images are decoded, and answering "unknown" would briefly reset the
 * system theme. Device-protected, like the images, to be readable before unlock.
 */
@RequiresApi(Build.VERSION_CODES.S)
class ReportedColors(context: Context) {
    private val preferences = context.createDeviceProtectedStorageContext()
        .getSharedPreferences("reported_colors", Context.MODE_PRIVATE)

    fun load(): WallpaperColors? {
        val primary = color(PRIMARY) ?: return null
        return WallpaperColors(primary, color(SECONDARY), color(TERTIARY), preferences.getInt(HINTS, 0))
    }

    fun save(colors: WallpaperColors) = preferences.edit {
        clear()
        putInt(PRIMARY, colors.primaryColor.toArgb())
        colors.secondaryColor?.let { putInt(SECONDARY, it.toArgb()) }
        colors.tertiaryColor?.let { putInt(TERTIARY, it.toArgb()) }
        putInt(HINTS, colors.colorHints)
    }

    private fun color(key: String): Color? {
        return if (preferences.contains(key)) Color.valueOf(preferences.getInt(key, 0)) else null
    }

    private companion object {
        const val PRIMARY = "primary"
        const val SECONDARY = "secondary"
        const val TERTIARY = "tertiary"
        const val HINTS = "hints"
    }
}

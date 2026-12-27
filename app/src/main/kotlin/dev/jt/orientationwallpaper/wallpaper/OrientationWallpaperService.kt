package dev.jt.orientationwallpaper.wallpaper

import android.app.WallpaperColors
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder
import androidx.annotation.RequiresApi
import dev.jt.orientationwallpaper.DecodeTargets
import dev.jt.orientationwallpaper.PixelSize
import dev.jt.orientationwallpaper.WallpaperSettings
import dev.jt.orientationwallpaper.WallpaperSlot
import dev.jt.orientationwallpaper.WallpaperStore
import dev.jt.orientationwallpaper.data.DisplaySizes
import dev.jt.orientationwallpaper.data.ReportedColors
import dev.jt.orientationwallpaper.data.WallpaperLocations
import dev.jt.orientationwallpaper.displaySizeChanged
import dev.jt.orientationwallpaper.shouldListenForDisplayChanges
import dev.jt.orientationwallpaper.wallpaperSlot
import java.io.File
import java.util.concurrent.Executors

/**
 * Live wallpaper that draws the portrait or landscape image for the current
 * display, not the surface. Launchers can hand the engine a surface wider than
 * the screen and can keep that surface the same size across rotation, so each
 * engine also listens for display changes while it is visible. Launcher page
 * offsets are ignored so the crop stays put instead of panning. Each engine
 * owns its renderers, so the picker preview and the real wallpaper do not
 * share bitmaps.
 */
class OrientationWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = OrientationEngine()

    private inner class OrientationEngine : Engine() {
        private val directory = WallpaperLocations.directory(applicationContext)
        private val store = WallpaperStore(directory)
        private val decoder = WallpaperBitmapDecoder()
        private val mainHandler = Handler(Looper.getMainLooper())
        private val executor = Executors.newSingleThreadExecutor()
        private val observer = watchDirectory(directory) {
            mainHandler.post { onImagesChanged() }
        }
        private var displayWidth = 0
        private var displayHeight = 0
        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var surfaceReady = false
        private var visible = false
        private var destroyed = false
        private var listeningForDisplay = false

        /** What the surface shows. It keeps its content while hidden, so an unchanged frame can stay. */
        private var drawnFrame: Frame? = null
        private var reportedColors: WallpaperColors? = null
        private var reportedFrom: List<Any>? = null
        private val displayManager = applicationContext.getSystemService(DisplayManager::class.java)
        private val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = onDisplayMetricsChanged()

            override fun onDisplayRemoved(displayId: Int) = onDisplayMetricsChanged()

            override fun onDisplayChanged(displayId: Int) = onDisplayMetricsChanged()
        }

        /**
         * The display context can learn about a rotation after [displayListener]
         * fires, so its own configuration change triggers a second look. Dark
         * mode is only announced here.
         */
        private val configurationListener = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                onDisplayMetricsChanged()
                redrawIfStyleChanged()
            }

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        }
        private var configurationSource: Context? = null

        private val renderers: Map<WallpaperSlot, OrientationRenderer> = WallpaperSlot.entries.associateWith { slot ->
            StaticImageRenderer(
                slot = slot,
                store = store,
                decoder = decoder,
                targetSize = { targetFor(slot) },
                visiblePart = { visiblePart(it) },
                executor = executor,
                mainHandler = mainHandler,
                requestRedraw = { requestRedraw() },
            )
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            directory.mkdirs()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isPreview) {
                reportedColors = ReportedColors(applicationContext).load()
            }
            refreshDisplay()
            observer.startWatching()
        }

        override fun onDestroy() {
            destroyed = true
            visible = false
            updateDisplayListener()
            observer.stopWatching()
            renderers.values.forEach { it.release() }
            executor.shutdownNow()
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceReady = true
            surfaceWidth = width
            surfaceHeight = height
            drawnFrame = null
            refreshDisplay()
            renderers.values.forEach { it.onContentChanged() }
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            surfaceReady = false
            drawnFrame = null
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            updateDisplayListener()
            if (visible) {
                refreshDisplay()
                renderers.values.forEach { it.onContentChanged() }
                drawFrame()
            }
        }

        private fun onDisplayMetricsChanged() {
            if (destroyed) return
            val previousWidth = displayWidth
            val previousHeight = displayHeight
            refreshDisplay()
            if (!displaySizeChanged(previousWidth, previousHeight, displayWidth, displayHeight)) return
            renderers.values.forEach { it.onContentChanged() }
            requestRedraw()
        }

        private fun updateDisplayListener() {
            val shouldListen = shouldListenForDisplayChanges(visible, destroyed)
            if (shouldListen == listeningForDisplay) return
            val manager = displayManager ?: return
            if (shouldListen) {
                manager.registerDisplayListener(displayListener, mainHandler)
                configurationSource = ownDisplayContext().also {
                    it.registerComponentCallbacks(configurationListener)
                }
                listeningForDisplay = true
            } else {
                manager.unregisterDisplayListener(displayListener)
                configurationSource?.unregisterComponentCallbacks(configurationListener)
                configurationSource = null
                listeningForDisplay = false
            }
        }

        private fun onImagesChanged() {
            if (destroyed) return
            if (visible || isPreview) {
                renderers.values.forEach { it.onContentChanged() }
                redrawIfStyleChanged()
            }
        }

        private fun redrawIfStyleChanged() {
            if (currentStyle() != drawnFrame?.style) requestRedraw()
        }

        private fun currentStyle(): Style {
            val uiMode = ownDisplayContext().resources.configuration.uiMode
            val night = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val settings = store.settings()
            return Style(settings, settings.dimAlpha(nightMode = night))
        }

        private fun requestRedraw() {
            if (!destroyed && surfaceReady && (visible || isPreview)) drawFrame()
        }

        private fun targetFor(slot: WallpaperSlot) = DecodeTargets.forSlot(
            slot = slot,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            surfaceWidth = surfaceWidth,
            surfaceHeight = surfaceHeight,
            preview = isPreview,
        )

        /** A preview can be resized at any time, so it keeps the whole image. */
        private fun visiblePart(target: PixelSize): PixelSize {
            if (isPreview) return DecodeTargets.EVERYTHING
            return DecodeTargets.visiblePart(target, displayWidth, displayHeight, surfaceWidth, surfaceHeight)
        }

        private fun refreshDisplay() {
            val size = DisplaySizes.pixels(ownDisplayContext())
            displayWidth = size.width
            displayHeight = size.height
        }

        /** The display this engine draws on, which need not be the default one. */
        private fun ownDisplayContext(): Context {
            val own = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) displayContext else null
            return own ?: applicationContext
        }

        /** The system asks through this, both on its own and after [notifyColorsChanged]. */
        @RequiresApi(Build.VERSION_CODES.O_MR1)
        override fun onComputeColors(): WallpaperColors? = reportedColors

        @RequiresApi(Build.VERSION_CODES.O_MR1)
        private fun reportColors(slot: WallpaperSlot, style: Style) {
            val shown = renderers.getValue(slot).colors ?: return
            val themeSource = renderers.getValue(style.settings.themeSource).colors ?: shown
            val from = listOf(shown, themeSource, style)
            if (from == reportedFrom) return
            reportedFrom = from
            val colors = shown.toReport(style.dimAlpha, style.settings.textColor, themeSource)
            if (colors == reportedColors) return
            reportedColors = colors
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isPreview) {
                ReportedColors(applicationContext).save(colors)
            }
            notifyColorsChanged()
        }

        /** Draws unless the surface already shows the same thing. */
        private fun drawFrame() {
            if (!surfaceReady || destroyed) return
            refreshDisplay()
            val slot = wallpaperSlot(displayWidth, displayHeight, surfaceWidth, surfaceHeight)
            val style = currentStyle()
            val frame = Frame(slot, renderers.getValue(slot).version, style)
            if (frame != drawnFrame) drawnFrame = if (draw(slot, style.dimAlpha)) frame else null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) reportColors(slot, style)
        }

        private fun draw(slot: WallpaperSlot, dimAlpha: Int): Boolean {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            var posted = false
            try {
                canvas = holder.lockCanvas() ?: return false
                renderers.getValue(slot).draw(canvas, canvas.width, canvas.height)
                if (dimAlpha > 0) canvas.drawDim(dimAlpha)
                posted = true
            } catch (error: Exception) {
                Log.e(TAG, "draw failed", error)
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (error: Exception) {
                        Log.w(TAG, "unlock failed", error)
                        posted = false
                    }
                }
            }
            return posted
        }
    }

    private data class Frame(val slot: WallpaperSlot, val version: Int, val style: Style)

    /** Everything besides the image that decides what a frame looks like. */
    private data class Style(val settings: WallpaperSettings, val dimAlpha: Int)

    private companion object {
        const val TAG = "OrientWallpaper"
    }
}

@Suppress("DEPRECATION")
private fun watchDirectory(directory: File, onChange: () -> Unit): FileObserver {
    val mask = FileObserver.CLOSE_WRITE or
        FileObserver.MOVED_TO or
        FileObserver.MOVED_FROM or
        FileObserver.DELETE or
        FileObserver.CREATE
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        object : FileObserver(directory, mask) {
            override fun onEvent(event: Int, path: String?) {
                onChange()
            }
        }
    } else {
        object : FileObserver(directory.absolutePath, mask) {
            override fun onEvent(event: Int, path: String?) {
                onChange()
            }
        }
    }
}

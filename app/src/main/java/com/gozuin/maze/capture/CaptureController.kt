package com.gozuin.maze.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.WindowManager
import com.gozuin.maze.util.AutomationLog

class CaptureController(
    private val context: Context,
    private val projection: MediaProjection,
    private val frameStore: FrameStore
) {
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var thread: HandlerThread? = null
    private var lastFrameAt = 0L
    private var width = 0
    private var height = 0
    private var density = 1

    fun start() {
        val metrics = context.getSystemService(WindowManager::class.java).currentWindowMetrics
        val bounds = metrics.bounds
        width = bounds.width()
        height = bounds.height()
        density = context.resources.displayMetrics.densityDpi

        val handlerThread = HandlerThread("maze-capture").also { it.start() }
        thread = handlerThread
        val handler = Handler(handlerThread.looper)
        val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        reader = imageReader
        imageReader.setOnImageAvailableListener({ source ->
            val image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastFrameAt < MIN_FRAME_INTERVAL_MS) return@setOnImageAvailableListener
                lastFrameAt = now
                frameStore.update(imageToBitmap(image))
            } catch (error: Throwable) {
                AutomationLog.add("截图转换失败: ${error.message}")
            } finally {
                image.close()
            }
        }, handler)

        display = projection.createVirtualDisplay(
            "maze-capture",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            handler
        )
        AutomationLog.add("截屏启动: ${width}x$height @ ${1000 / MIN_FRAME_INTERVAL_MS}fps 上限")
    }

    fun stop() {
        runCatching { display?.release() }
        display = null
        runCatching { reader?.close() }
        reader = null
        thread?.quitSafely()
        thread = null
        frameStore.clear()
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride
        val bitmap = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(plane.buffer)
        if (paddedWidth == image.width) return bitmap
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
        bitmap.recycle()
        return cropped
    }

    private companion object {
        const val MIN_FRAME_INTERVAL_MS = 50L
    }
}


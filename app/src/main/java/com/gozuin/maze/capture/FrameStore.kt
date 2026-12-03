package com.gozuin.maze.capture

import android.graphics.Bitmap
import com.gozuin.maze.vision.NormalizedRegion

class FrameStore {
    private val lock = Any()
    private var latest: Bitmap? = null

    fun update(bitmap: Bitmap) {
        synchronized(lock) {
            val old = latest
            latest = bitmap
            if (old !== bitmap && old?.isRecycled == false) {
                old.recycle()
            }
        }
    }

    fun <T> useLatest(block: (Bitmap) -> T): T? = synchronized(lock) {
        val bitmap = latest
        if (bitmap == null || bitmap.isRecycled) null else block(bitmap)
    }

    fun copyLatest(): Bitmap? = synchronized(lock) {
        val bitmap = latest
        if (bitmap == null || bitmap.isRecycled) null
        else bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun copyLatestRegion(region: NormalizedRegion): Bitmap? = synchronized(lock) {
        val bitmap = latest
        if (bitmap == null || bitmap.isRecycled) return null
        val rect = region.toRect(bitmap.width, bitmap.height)
        val right = (rect.x + rect.width).coerceAtMost(bitmap.width)
        val bottom = (rect.y + rect.height).coerceAtMost(bitmap.height)
        if (right <= rect.x || bottom <= rect.y) return null
        Bitmap.createBitmap(bitmap, rect.x, rect.y, right - rect.x, bottom - rect.y)
    }

    fun clear() {
        synchronized(lock) {
            latest?.recycle()
            latest = null
        }
    }
}


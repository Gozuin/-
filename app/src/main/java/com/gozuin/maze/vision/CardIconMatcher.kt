package com.gozuin.maze.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.gozuin.maze.domain.CardMatch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class CardIconMatcher(
    private val screen: Bitmap,
    private val repository: TemplateRepository
) {
    fun match(catalog: List<Pair<Int, String>>): List<CardMatch> {
        val scale = screen.width / 2400f
        val iconSize = (170 * scale).toInt().coerceAtLeast(24)
        val slotCenters = listOf(0.295f, 0.508f, 0.745f)
        val iconCenterY = (screen.height * 0.336f).toInt()
        val clickY = (screen.height * 0.508f).toInt()
        val result = mutableListOf<CardMatch>()

        for ((slot, ratioX) in slotCenters.withIndex()) {
            val centerX = (screen.width * ratioX).toInt()
            val left = (centerX - iconSize / 2).coerceIn(0, screen.width - iconSize)
            val top = (iconCenterY - iconSize / 2).coerceIn(0, screen.height - iconSize)
            val crop = Bitmap.createBitmap(screen, left, top, iconSize, iconSize)
            val cropThumb = colorThumbnail(crop)
            crop.recycle()

            var bestName: String? = null
            var bestPriority = 99
            var bestScore = -1.0
            for ((priority, name) in catalog) {
                val templateThumb = templateIconThumbnail(name) ?: continue
                val score = iconScore(cropThumb, templateThumb)
                if (score > bestScore) {
                    bestScore = score
                    bestName = name
                    bestPriority = priority
                }
            }
            if (bestName != null && bestScore >= 0.58) {
                result += CardMatch(
                    name = bestName.substringAfterLast('/'),
                    priority = bestPriority,
                    slot = slot,
                    clickX = centerX,
                    clickY = clickY
                )
            }
        }
        return result
    }

    private fun templateIconThumbnail(name: String): IntArray? {
        return templateCache[name] ?: runCatching {
            val bitmap = repository.bitmap(name) ?: return null
            val left = (bitmap.width * 0.31f).toInt()
            val top = (bitmap.height * 0.20f).toInt()
            val width = (bitmap.width * 0.34f).toInt()
            val height = (bitmap.height * 0.64f).toInt()
            val crop = Bitmap.createBitmap(
                bitmap,
                left.coerceIn(0, bitmap.width - 1),
                top.coerceIn(0, bitmap.height - 1),
                width.coerceAtLeast(1).coerceAtMost(bitmap.width - left),
                height.coerceAtLeast(1).coerceAtMost(bitmap.height - top)
            )
            val thumb = colorThumbnail(crop)
            crop.recycle()
            thumb.also { templateCache[name] = it }
        }.getOrNull()
    }

    private fun colorThumbnail(bitmap: Bitmap): IntArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, THUMB_SIZE, THUMB_SIZE, true)
        val pixels = IntArray(THUMB_SIZE * THUMB_SIZE)
        scaled.getPixels(pixels, 0, THUMB_SIZE, 0, 0, THUMB_SIZE, THUMB_SIZE)
        if (scaled !== bitmap) scaled.recycle()
        return pixels
    }

    private fun iconScore(a: IntArray, b: IntArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        val grayA = IntArray(a.size) { luminance(a[it]) }
        val grayB = IntArray(b.size) { luminance(b[it]) }
        val structural = (ThumbnailSimilarity.score(grayA, grayB) + 1.0) / 2.0
        var colorDiff = 0.0
        for (i in a.indices) {
            colorDiff += abs(Color.red(a[i]) - Color.red(b[i]))
            colorDiff += abs(Color.green(a[i]) - Color.green(b[i]))
            colorDiff += abs(Color.blue(a[i]) - Color.blue(b[i]))
        }
        colorDiff /= a.size * 3.0 * 255.0
        val colorScore = 1.0 - colorDiff
        return structural * 0.72 + colorScore * 0.28
    }

    private fun luminance(color: Int): Int =
        (Color.red(color) * 77 + Color.green(color) * 150 + Color.blue(color) * 29) shr 8

    private companion object {
        const val THUMB_SIZE = 64
        val templateCache = ConcurrentHashMap<String, IntArray>()
    }
}


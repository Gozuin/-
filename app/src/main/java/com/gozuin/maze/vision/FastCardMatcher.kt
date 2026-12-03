package com.gozuin.maze.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.gozuin.maze.domain.CardMatch
import java.util.concurrent.ConcurrentHashMap

class FastCardMatcher(
    private val screen: Bitmap,
    private val repository: TemplateRepository
) {
    fun match(catalog: List<Pair<Int, String>>): List<CardMatch> {
        val scale = screen.width / 2400f
        val cardWidth = (490 * scale).toInt().coerceAtLeast(32)
        val cardHeight = (267 * scale).toInt().coerceAtLeast(32)
        val centers = listOf(0.248f, 0.474f, 0.698f)
        val result = mutableListOf<CardMatch>()

        for ((slot, centerRatioX) in centers.withIndex()) {
            val centerX = (screen.width * centerRatioX).toInt()
            val matchCenterY = (screen.height * 0.280f).toInt()
            val clickCenterY = (screen.height * 0.508f).toInt()
            val left = (centerX - cardWidth / 2).coerceIn(0, screen.width - cardWidth)
            val top = (matchCenterY - cardHeight / 2).coerceIn(0, screen.height - cardHeight)
            val crop = Bitmap.createBitmap(screen, left, top, cardWidth, cardHeight)
            val cropThumb = thumbnail(crop)
            crop.recycle()

            var bestName: String? = null
            var bestPriority = 99
            var bestScore = -1.0
            for ((priority, name) in catalog) {
                val templateThumb = templateThumbnail(name) ?: continue
                val score = ThumbnailSimilarity.score(cropThumb, templateThumb)
                if (score > bestScore) {
                    bestScore = score
                    bestName = name
                    bestPriority = priority
                }
            }
            if (bestName != null && bestScore >= 0.72) {
                result += CardMatch(
                    name = bestName.substringAfterLast('/'),
                    priority = bestPriority,
                    slot = slot,
                    clickX = centerX,
                    clickY = clickCenterY
                )
            }
        }
        return result
    }

    private fun thumbnail(bitmap: Bitmap): IntArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, THUMB_WIDTH, THUMB_HEIGHT, true)
        val pixels = IntArray(THUMB_WIDTH * THUMB_HEIGHT)
        scaled.getPixels(pixels, 0, THUMB_WIDTH, 0, 0, THUMB_WIDTH, THUMB_HEIGHT)
        if (scaled !== bitmap) scaled.recycle()
        return IntArray(pixels.size) { index ->
            val color = pixels[index]
            (Color.red(color) * 77 + Color.green(color) * 150 + Color.blue(color) * 29) shr 8
        }
    }

    private fun templateThumbnail(name: String): IntArray? {
        return templateCache[name] ?: runCatching {
            thumbnail(repository.bitmap(name) ?: return null).also {
                templateCache[name] = it
            }
        }.getOrNull()
    }

    private companion object {
        const val THUMB_WIDTH = 64
        const val THUMB_HEIGHT = 32
        val templateCache = ConcurrentHashMap<String, IntArray>()
    }
}


package com.gozuin.maze.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.gozuin.maze.domain.LevelCandidate
import com.gozuin.maze.domain.LevelType
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import kotlin.math.max

data class NormalizedRegion(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
) {
    fun toRect(screenWidth: Int, screenHeight: Int): Rect = Rect(
        (screenWidth * x).toInt().coerceIn(0, screenWidth - 1),
        (screenHeight * y).toInt().coerceIn(0, screenHeight - 1),
        (screenWidth * width).toInt().coerceAtLeast(1),
        (screenHeight * height).toInt().coerceAtLeast(1)
    )
}

data class MatchResult(
    val name: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val score: Double
) {
    val centerX: Int get() = x + width / 2
    val centerY: Int get() = y + height / 2
}

data class LevelObservation(
    val candidate: LevelCandidate,
    val match: MatchResult
)

class TemplateMatcher(
    private val screen: Bitmap,
    private val repository: TemplateRepository,
    scanScale: Float = 1f,
    baseWidth: Float = BASE_WIDTH
) {
    private val workScale = scanScale.coerceIn(0.25f, 1f)
    private val workBitmap: Bitmap = if (workScale < 0.99f) {
        Bitmap.createScaledBitmap(
            screen,
            (screen.width * workScale).toInt().coerceAtLeast(1),
            (screen.height * workScale).toInt().coerceAtLeast(1),
            true
        )
    } else {
        screen
    }
    private val ownsWorkBitmap = workBitmap !== screen
    private val screenRgba: Mat = Mat().also { Utils.bitmapToMat(workBitmap, it) }
    private val screenGray: Mat = Mat().also {
        Imgproc.cvtColor(screenRgba, it, Imgproc.COLOR_RGBA2GRAY)
    }
    private val baseScale = workBitmap.width / baseWidth

    fun find(
        name: String,
        threshold: Double = 0.90,
        region: NormalizedRegion? = null,
        scaleMultipliers: List<Float> = listOf(1f)
    ): MatchResult? {
        val searchRect = region?.toRect(workBitmap.width, workBitmap.height)
            ?: Rect(0, 0, workBitmap.width, workBitmap.height)
        val source = screenGray.submat(searchRect)
        var best: MatchResult? = null

        try {
            for (multiplier in scaleMultipliers) {
                val template = scaledTemplate(name, multiplier) ?: continue
                if (template.cols() > source.cols() || template.rows() > source.rows()) continue
                val result = Mat()
                try {
                    Imgproc.matchTemplate(source, template, result, Imgproc.TM_CCOEFF_NORMED)
                    val location = Core.minMaxLoc(result)
                    if (location.maxVal >= threshold) {
                        val match = MatchResult(
                            name = name,
                            x = ((searchRect.x + location.maxLoc.x) / workScale).toInt(),
                            y = ((searchRect.y + location.maxLoc.y) / workScale).toInt(),
                            width = (template.cols() / workScale).toInt(),
                            height = (template.rows() / workScale).toInt(),
                            score = location.maxVal
                        )
                        if (best == null || match.score > best.score) best = match
                    }
                } finally {
                    result.release()
                }
            }
        } finally {
            source.release()
        }
        return best
    }

    fun findAll(
        name: String,
        threshold: Double = 0.90,
        maxResults: Int = 20,
        region: NormalizedRegion? = null
    ): List<MatchResult> {
        val searchRect = region?.toRect(workBitmap.width, workBitmap.height)
            ?: Rect(0, 0, workBitmap.width, workBitmap.height)
        val source = screenGray.submat(searchRect)
        val template = scaledTemplate(name, 1f) ?: return emptyList()
        if (template.cols() > source.cols() || template.rows() > source.rows()) return emptyList()

        val result = Mat()
        val mask = Mat()
        return try {
            Imgproc.matchTemplate(source, template, result, Imgproc.TM_CCOEFF_NORMED)
            Imgproc.threshold(result, mask, threshold, 255.0, Imgproc.THRESH_BINARY)
            val points = Mat()
            try {
                Core.findNonZero(mask, points)
                val candidates = buildList {
                    for (i in 0 until points.rows()) {
                        val point = points.get(i, 0) ?: continue
                        val x = point[0].toInt()
                        val y = point[1].toInt()
                        val score = result.get(y, x)?.firstOrNull() ?: continue
                        add(
                            MatchResult(
                                name,
                                ((searchRect.x + x) / workScale).toInt(),
                                ((searchRect.y + y) / workScale).toInt(),
                                (template.cols() / workScale).toInt(),
                                (template.rows() / workScale).toInt(),
                                score
                            )
                        )
                    }
                }.sortedByDescending { it.score }
                val selected = mutableListOf<MatchResult>()
                for (candidate in candidates) {
                    if (selected.size >= maxResults) break
                    val overlaps = selected.any {
                        kotlin.math.abs(it.centerX - candidate.centerX) < template.cols() * 0.65 &&
                            kotlin.math.abs(it.centerY - candidate.centerY) < template.rows() * 0.65
                    }
                    if (!overlaps) selected += candidate
                }
                selected
            } finally {
                points.release()
            }
        } finally {
            result.release()
            mask.release()
            source.release()
        }
    }

    fun saturationRegion(match: MatchResult): Double {
        val left = max(0, match.x)
        val top = max(0, match.y)
        val right = (match.x + match.width).coerceAtMost(screen.width)
        val bottom = (match.y + match.height).coerceAtMost(screen.height)
        var total = 0.0
        var count = 0
        var y = top
        while (y < bottom - 1) {
            var x = left
            while (x < right - 1) {
                val color = screen.getPixel(x, y)
                val hsv = FloatArray(3)
                Color.colorToHSV(color, hsv)
                total += hsv[1] * 255.0
                count++
                x += 4
            }
            y += 4
        }
        return if (count == 0) 0.0 else total / count
    }

    fun detectLevels(): List<LevelObservation> {
        val result = mutableListOf<LevelObservation>()
        val middleColumn = NormalizedRegion(0.28f, 0.08f, 0.24f, 0.84f)
        val names = listOf(
            "RISKY_BATTLE" to LevelType.RISKY_BATTLE,
            "BOSS_BATTLE" to LevelType.BOSS_BATTLE,
            "BATTLE" to LevelType.BATTLE,
            "SHOP" to LevelType.SHOP,
            "REST" to LevelType.REST,
            "HELP" to LevelType.HELP,
            "EVENT" to LevelType.EVENT
        )
        for ((template, type) in names) {
            for (hit in findAll("levels/$template", 0.82, 6, middleColumn)) {
                result += LevelObservation(
                    candidate = LevelCandidate(
                        name = template,
                        type = type,
                        column = 1,
                        available = true
                    ),
                    match = hit
                )
            }
        }
        return result
    }

    fun release() {
        screenGray.release()
        screenRgba.release()
        if (ownsWorkBitmap) workBitmap.recycle()
    }

    private fun scaledTemplate(name: String, multiplier: Float): Mat? {
        return runCatching {
            val bitmap = repository.bitmap(name) ?: return null
            val scale = baseScale * multiplier
            repository.scaledMat(
                name,
                (bitmap.width * scale).toInt().coerceAtLeast(2),
                (bitmap.height * scale).toInt().coerceAtLeast(2)
            )
        }.getOrNull()
    }

    companion object {
        const val BASE_WIDTH = 2400f
    }
}


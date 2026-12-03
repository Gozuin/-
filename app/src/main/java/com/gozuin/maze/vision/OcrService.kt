package com.gozuin.maze.vision

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.gozuin.maze.util.AutomationLog
import java.util.concurrent.TimeUnit

data class TextHit(
    val text: String,
    val centerX: Int,
    val centerY: Int
)

class OcrService {
    private val recognizer = TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build()
    )

    fun recognize(bitmap: Bitmap): List<TextHit> {
        return runCatching {
            val result = Tasks.await(
                recognizer.process(InputImage.fromBitmap(bitmap, 0)),
                6,
                TimeUnit.SECONDS
            )
            result.textBlocks.flatMap { block ->
                block.lines.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    TextHit(
                        text = line.text.replace("\\s+".toRegex(), ""),
                        centerX = box.centerX(),
                        centerY = box.centerY()
                    )
                }
            }
        }.onFailure {
            AutomationLog.add("OCR 失败: ${it.message}")
        }.getOrDefault(emptyList())
    }

    fun recognizeRegion(bitmap: Bitmap, region: NormalizedRegion): List<TextHit> {
        val rect = region.toRect(bitmap.width, bitmap.height)
        val right = (rect.x + rect.width).coerceAtMost(bitmap.width)
        val bottom = (rect.y + rect.height).coerceAtMost(bitmap.height)
        if (right <= rect.x || bottom <= rect.y) return emptyList()
        val crop = Bitmap.createBitmap(bitmap, rect.x, rect.y, right - rect.x, bottom - rect.y)
        return try {
            recognize(crop).map {
                it.copy(centerX = it.centerX + rect.x, centerY = it.centerY + rect.y)
            }
        } finally {
            crop.recycle()
        }
    }

    fun find(
        bitmap: Bitmap,
        target: String,
        region: NormalizedRegion? = null
    ): TextHit? {
        val rect = region?.toRect(bitmap.width, bitmap.height)
        return recognize(bitmap).firstOrNull { hit ->
            hit.text.contains(target) &&
                (rect == null || rect.contains(org.opencv.core.Point(hit.centerX.toDouble(), hit.centerY.toDouble())))
        }
    }

    fun findAny(
        bitmap: Bitmap,
        targets: List<String>,
        region: NormalizedRegion? = null
    ): TextHit? {
        val rect = region?.toRect(bitmap.width, bitmap.height)
        return recognize(bitmap).firstOrNull { hit ->
            targets.any { hit.text.contains(it) } &&
                (rect == null || rect.contains(org.opencv.core.Point(hit.centerX.toDouble(), hit.centerY.toDouble())))
        }
    }
}


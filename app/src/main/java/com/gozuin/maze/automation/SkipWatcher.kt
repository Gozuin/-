package com.gozuin.maze.automation

import com.gozuin.maze.capture.FrameStore
import com.gozuin.maze.util.AutomationLog
import com.gozuin.maze.vision.NormalizedRegion
import com.gozuin.maze.vision.TemplateMatcher
import com.gozuin.maze.vision.TemplateRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext

class SkipWatcher(
    private val frameStore: FrameStore,
    private val repository: TemplateRepository,
    private val battleSignal: BattleSignal,
    private val isPaused: () -> Boolean
) {
    private var lastClickAt = 0L

    suspend fun run() {
        while (coroutineContext.isActive) {
            if (!isPaused()) {
                val region = NormalizedRegion(0.55f, 0.0f, 0.45f, 0.32f)
                val bitmap = frameStore.copyLatestRegion(region)
                val clicked = if (bitmap != null) {
                    val matcher = TemplateMatcher(
                        bitmap,
                        repository,
                        baseWidth = bitmap.width.toFloat()
                    )
                    try {
                        val skipText = matcher.find(
                            name = "buttons/btn_skip_text",
                            threshold = 0.72,
                            region = null,
                            scaleMultipliers = listOf(0.9f, 1.0f, 1.1f)
                        )
                        val skip = skipText ?: matcher.find(
                            name = "buttons/btn_skip",
                            threshold = 0.66,
                            region = null,
                            scaleMultipliers = listOf(0.9f, 1.0f, 1.1f)
                        )
                        if (skip != null) {
                            val now = System.currentTimeMillis()
                            if (now - lastClickAt >= 1_000) {
                                lastClickAt = now
                                battleSignal.markSkipClicked()
                                AutomationLog.add("SKIP 命中 score=${"%.3f".format(skip.score)}")
                                val left = (bitmap.width / region.width - bitmap.width).toInt().coerceAtLeast(0)
                                val top = 0
                                ActionExecutor.clickRaw(
                                    left + skip.centerX,
                                    top + skip.centerY,
                                    "SKIP"
                                )
                                true
                            } else {
                                false
                            }
                        } else {
                            false
                        }
                    } finally {
                        matcher.release()
                        bitmap.recycle()
                    }
                } else {
                    false
                }
                if (clicked) delay(350)
            }
            delay(80)
        }
    }
}


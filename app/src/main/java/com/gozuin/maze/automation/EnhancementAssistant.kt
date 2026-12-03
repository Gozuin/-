package com.gozuin.maze.automation

import android.content.Context
import android.graphics.Bitmap
import com.gozuin.maze.capture.FrameStore
import com.gozuin.maze.data.AppSettings
import com.gozuin.maze.data.EnhanceTarget
import com.gozuin.maze.util.AutomationLog
import com.gozuin.maze.vision.NormalizedRegion
import com.gozuin.maze.vision.OcrService
import com.gozuin.maze.vision.TemplateMatcher
import com.gozuin.maze.vision.TemplateRepository
import kotlinx.coroutines.delay
import kotlin.math.abs

class EnhancementAssistant(
    private val context: Context,
    private val frameStore: FrameStore,
    private val ocrService: OcrService,
    private val repository: TemplateRepository
) {
    fun detect(matcher: TemplateMatcher): Boolean {
        return matcher.find("enhance/rate_max", 0.86) != null ||
            matcher.find("enhance/rate_x10", 0.86) != null ||
            matcher.find("enhance/rate_x1", 0.86) != null ||
            matcher.find("enhance/btn_max_enhance", 0.86) != null
    }

    suspend fun run(): Boolean {
        AutomationLog.add("进入强化流程，目标: ${AppSettings.selectedTargets(context).joinToString { it.label }}")
        for (target in AppSettings.selectedTargets(context)) {
            val switchBitmap = frameStore.copyLatest() ?: continue
            try {
                switchTab(switchBitmap, target.group)
            } finally {
                switchBitmap.recycle()
            }
            delay(800)
            if (target.sub != null) {
                val subBitmap = frameStore.copyLatest() ?: continue
                try {
                    switchSubTab(subBitmap, target.sub)
                } finally {
                    subBitmap.recycle()
                }
                delay(700)
            }
            pumpRate()
            enhanceOne(target)
            delay(250)
        }
        return finishAndConfirm()
    }

    private fun switchTab(bitmap: Bitmap, group: String) {
        val hit = ocrService.find(
            bitmap,
            group,
            NormalizedRegion(0.0f, 0.12f, 0.24f, 0.78f)
        ) ?: return
        ActionExecutor.clickRaw(hit.centerX, hit.centerY, "强化分类 $group")
    }

    private fun switchSubTab(bitmap: Bitmap, sub: String) {
        val hit = ocrService.find(
            bitmap,
            sub,
            NormalizedRegion(0.16f, 0.07f, 0.82f, 0.24f)
        ) ?: return
        ActionExecutor.clickRaw(hit.centerX, hit.centerY, "强化子分类 $sub")
    }

    private suspend fun pumpRate() {
        var guard = 0
        while (guard++ < 5) {
            val bitmap = frameStore.copyLatest() ?: return
            val matcher = TemplateMatcher(bitmap, repository)
            try {
                if (matcher.find("enhance/rate_max", 0.86) != null) return
                val x10 = matcher.find("enhance/rate_x10", 0.86)
                val x1 = matcher.find("enhance/rate_x1", 0.86)
                val current = x10 ?: x1 ?: return
                ActionExecutor.clickRaw(
                    current.x + current.width + (bitmap.width / 60),
                    current.centerY,
                    "购买倍率升档"
                )
            } finally {
                matcher.release()
                bitmap.recycle()
            }
            delay(650)
        }
    }

    private suspend fun enhanceOne(target: EnhanceTarget) {
        val bitmap = frameStore.copyLatest() ?: return
        val matcher = TemplateMatcher(bitmap, repository)
        try {
            val area = NormalizedRegion(0.16f, 0.15f, 0.84f, 0.62f)
            val textHits = ocrService.recognizeRegion(bitmap, area)
            val specificKeyword = target.keywords.lastOrNull()
            val nameHit = textHits.firstOrNull { hit ->
                specificKeyword != null && hit.text.contains(specificKeyword)
            } ?: textHits.firstOrNull { hit ->
                target.keywords.all { hit.text.contains(it) }
            }
            if (nameHit == null) {
                AutomationLog.add("强化目标文字未找到，使用最大强化按钮兜底: ${target.label}")
            }
            val buttons = findMaxEnhanceButtons(bitmap, matcher)
            if (buttons.isEmpty()) {
                AutomationLog.add("屏幕上没有可点击的最大强化按钮")
                return
            }
            val scale = bitmap.width / 2400f
            val best = if (nameHit != null) {
                buttons.mapNotNull { button ->
                    val dx = button.first - nameHit.centerX
                    val dy = abs(button.second - nameHit.centerY)
                    if (dx <= 0 || dy > 170 * scale) null
                    else button to (dy * 2 + abs(dx - 300 * scale) * 0.2)
                }.minByOrNull { it.second }?.first
            } else {
                buttons.minByOrNull { it.second }
            }
            if (best == null) {
                AutomationLog.add("未找到最大强化按钮: ${target.label}")
                return
            }
            ActionExecutor.clickRaw(best.first, best.second, "最大强化 ${target.label}")
            AutomationLog.add("执行强化: ${target.label}")
            delay(800)
        } finally {
            matcher.release()
            bitmap.recycle()
        }
    }

    private fun findMaxEnhanceButtons(bitmap: Bitmap, matcher: TemplateMatcher): List<Pair<Int, Int>> {
        val buttons = mutableListOf<Pair<Int, Int>>()
        matcher.findAll("enhance/btn_max_enhance", 0.72, 30).forEach {
            buttons += it.centerX to it.centerY
        }
        ocrService.recognizeRegion(
            bitmap,
            NormalizedRegion(0.55f, 0.12f, 0.45f, 0.76f)
        ).filter { it.text.contains("最大强化") }.forEach {
            val exists = buttons.any { current ->
                abs(current.first - it.centerX) < 70 && abs(current.second - it.centerY) < 35
            }
            if (!exists) buttons += it.centerX to it.centerY
        }
        return buttons
    }

    private suspend fun finishAndConfirm(): Boolean {
        val bitmap = frameStore.copyLatest() ?: return false
        val finish = ocrService.find(
            bitmap,
            "完成",
            NormalizedRegion(0.55f, 0.76f, 0.45f, 0.24f)
        )
        if (finish != null) {
            ActionExecutor.clickRaw(finish.centerX, finish.centerY, "完成")
            delay(1_100)
        } else {
            AutomationLog.add("强化未找到「完成」，尝试确认弹窗")
        }
        bitmap.recycle()

        val refreshed = frameStore.copyLatest()
        if (refreshed != null) {
            val matcher = TemplateMatcher(refreshed, repository)
            try {
                val ok = matcher.find("enhance/btn_ok_confirm", 0.84)
                if (ok != null) {
                    ActionExecutor.clickMatch(ok)
                    delay(900)
                }
                return finish != null || ok != null
            } finally {
                matcher.release()
                refreshed.recycle()
            }
        }
        return finish != null
    }
}


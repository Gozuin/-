package com.gozuin.maze.automation

import android.content.Context
import android.graphics.Bitmap
import com.gozuin.maze.domain.MainlineAction
import com.gozuin.maze.domain.MainlineFlow
import com.gozuin.maze.domain.MainlineObservation
import com.gozuin.maze.util.AutomationLog
import com.gozuin.maze.vision.MatchResult
import com.gozuin.maze.vision.NormalizedRegion
import com.gozuin.maze.vision.OcrService
import com.gozuin.maze.vision.TemplateMatcher
import com.gozuin.maze.vision.TemplateRepository
import kotlinx.coroutines.delay

class MainlineLoop(
    private val context: Context,
    private val repository: TemplateRepository,
    private val ocrService: OcrService,
    private val battleSignal: BattleSignal
) {
    private var lastActionKey = ""
    private var lastActionAt = 0L
    private var storySessionActive = false
    private var fastForwardAttempted = false
    private var nextPinkChoiceAt = 0L
    private var lastDebugAt = 0L

    suspend fun step(bitmap: Bitmap): Boolean {
        val matcher = TemplateMatcher(bitmap, repository, scanScale = 0.5f)
        return try {
            val bottomRight = NormalizedRegion(0.70f, 0.80f, 0.30f, 0.20f)
            val topRight = NormalizedRegion(0.66f, 0.0f, 0.34f, 0.18f)

            val storyButton = matcher.find("mainline/btn_story", 0.84, bottomRight)
            val startButton = matcher.find("mainline/btn_start", 0.84, bottomRight)
            val mainlineText = if (storyButton == null && startButton == null) {
                ocrService.findAny(
                    bitmap,
                    listOf("播放剧情", "开始关卡"),
                    bottomRight
                )
            } else {
                null
            }
            val redMainButton = if (
                storyButton == null && startButton == null && mainlineText == null
            ) {
                findRedButtonCenter(bitmap)
            } else {
                null
            }
            val onMainlineScreen =
                storyButton != null || startButton != null || mainlineText != null || redMainButton != null
            if (onMainlineScreen) {
                storySessionActive = false
                fastForwardAttempted = false
                nextPinkChoiceAt = 0L
            } else if (storySessionActive &&
                fastForwardAttempted &&
                System.currentTimeMillis() >= nextPinkChoiceAt
            ) {
                val directChoice = findPinkChoicePoints(bitmap).firstOrNull()
                if (directChoice != null &&
                    guard("story-choice-direct-${directChoice.second / 30}")
                ) {
                    ActionExecutor.clickRaw(directChoice.first, directChoice.second, "剧情粉色选项")
                    AutomationLog.add("点击剧情粉色选项 (${directChoice.first},${directChoice.second})")
                    nextPinkChoiceAt = System.currentTimeMillis() + 5_000
                    delay(700)
                    return true
                }
            }

            val nextButton = matcher.find("mainline/btn_next", 0.84, bottomRight)
            val sortieButton = matcher.find("mainline/btn_sortie", 0.84, bottomRight)
            val rewardOk = matcher.find(
                "mainline/btn_ok",
                0.82,
                NormalizedRegion(0.35f, 0.78f, 0.30f, 0.22f)
            )
            val flashClose = matcher.find("mainline/flash_close", 0.82, topRight)
            val storyExpand = matcher.find("mainline/story_expand", 0.80, topRight)
            val fastForward = matcher.find("mainline/story_ff_white", 0.80, topRight)
            val fastForwardActive = fastForward != null &&
                isFastForwardActive(bitmap, fastForward)
            if (storySessionActive && fastForwardActive) {
                fastForwardAttempted = true
            }
            val pinkChoices = findPinkChoicePoints(bitmap)

            val flashSale = flashClose != null && ocrService.findAny(
                bitmap,
                listOf("FLASH", "限时抢购"),
                NormalizedRegion(0.12f, 0.0f, 0.76f, 0.28f)
            ) != null
            val noPrimaryButton = storyButton == null && startButton == null &&
                nextButton == null && sortieButton == null && rewardOk == null
            val levelUp = noPrimaryButton && ocrService.findAny(
                bitmap,
                listOf("LEVEL UP", "LEVELUP"),
                NormalizedRegion(0.20f, 0.04f, 0.60f, 0.24f)
            ) != null

            val storyContinue = if (
                storyButton == null && startButton == null && nextButton == null &&
                sortieButton == null && rewardOk == null && flashClose == null &&
                storyExpand == null && fastForward == null
            ) {
                ocrService.find(
                    bitmap,
                    "点击屏幕继续",
                    NormalizedRegion(0.52f, 0.80f, 0.46f, 0.18f)
                ) != null
            } else {
                false
            }

            val observation = MainlineObservation(
                flashSale = flashSale,
                levelUp = levelUp,
                rewardOk = rewardOk != null,
                nextButton = nextButton != null,
                sortieButton = sortieButton != null,
                storyContinue = storyContinue,
                storyExpandButton = storySessionActive &&
                    !fastForwardAttempted && storyExpand != null,
                storyFastForward = storySessionActive &&
                    !fastForwardAttempted && fastForward != null && !fastForwardActive,
                storyChoice = false,
                playStoryButton = storyButton != null ||
                    mainlineText?.text?.contains("播放剧情") == true ||
                    redMainButton != null,
                startStageButton = startButton != null || mainlineText?.text?.contains("开始关卡") == true
            )
            val action = MainlineFlow.decide(observation)
            if (action == MainlineAction.NONE) {
                val now = System.currentTimeMillis()
                if (now - lastDebugAt > 5_000) {
                    lastDebugAt = now
                    AutomationLog.add(
                        "主线探测 story=${storyButton != null} start=${startButton != null} " +
                            "red=${redMainButton != null} next=${nextButton != null} " +
                            "sortie=${sortieButton != null} pink=${pinkChoices.size} " +
                            "session=$storySessionActive ff=$fastForwardAttempted"
                    )
                }
                return fastForwardActive
            }

            executeAction(action, bitmap, matcher)
            true
        } finally {
            matcher.release()
        }
    }

    private suspend fun executeAction(
        action: MainlineAction,
        bitmap: Bitmap,
        matcher: TemplateMatcher
    ) {
        val bottomRight = NormalizedRegion(0.70f, 0.80f, 0.30f, 0.20f)
        val topRight = NormalizedRegion(0.66f, 0.0f, 0.34f, 0.18f)
        when (action) {
            MainlineAction.CLOSE_FLASH_SALE -> {
                val close = matcher.find("mainline/flash_close", 0.82, topRight)
                if (close != null && guard("flash-close")) {
                    ActionExecutor.clickMatch(close)
                    AutomationLog.add("关闭限时礼包")
                    delay(700)
                }
            }
            MainlineAction.DISMISS_LEVEL_UP -> {
                if (guard("level-up-dismiss")) {
                    ActionExecutor.clickRaw(
                        (bitmap.width * 0.95f).toInt(),
                        (bitmap.height * 0.50f).toInt(),
                        "关闭升级弹窗"
                    )
                    delay(700)
                }
            }
            MainlineAction.CLICK_REWARD_OK -> {
                val ok = matcher.find(
                    "mainline/btn_ok",
                    0.82,
                    NormalizedRegion(0.35f, 0.78f, 0.30f, 0.22f)
                )
                if (ok != null && guard("reward-ok")) {
                    ActionExecutor.clickMatch(ok)
                    AutomationLog.add("领取剧情奖励")
                    storySessionActive = false
                    fastForwardAttempted = false
                    nextPinkChoiceAt = 0L
                    delay(800)
                }
            }
            MainlineAction.CLICK_NEXT -> {
                val next = matcher.find("mainline/btn_next", 0.84, bottomRight)
                if (next != null && guard("mainline-next")) {
                    battleSignal.clearSkipClick()
                    ActionExecutor.clickMatch(next)
                    AutomationLog.add("主线战斗：下一步")
                    delay(800)
                }
            }
            MainlineAction.CLICK_SORTIE -> {
                val sortie = matcher.find("mainline/btn_sortie", 0.84, bottomRight)
                if (sortie != null && guard("mainline-sortie")) {
                    ActionExecutor.clickMatch(sortie)
                    battleSignal.arm()
                    AutomationLog.add("主线战斗：出击")
                    delay(900)
                }
            }
            MainlineAction.CLICK_STORY_CONTINUE -> {
                val hit = ocrService.find(
                    bitmap,
                    "点击屏幕继续",
                    NormalizedRegion(0.52f, 0.80f, 0.46f, 0.18f)
                )
                if (hit != null && guard("cg-continue")) {
                    ActionExecutor.clickRaw(hit.centerX, hit.centerY, "CG 点击屏幕继续")
                    delay(900)
                }
            }
            MainlineAction.OPEN_STORY_TOOLBAR -> {
                val expand = matcher.find("mainline/story_expand", 0.80, topRight)
                if (expand != null && guard("story-expand")) {
                    ActionExecutor.clickMatch(expand)
                    AutomationLog.add("展开剧情工具栏")
                    delay(650)
                }
            }
            MainlineAction.CLICK_STORY_FAST_FORWARD -> {
                val ff = matcher.find("mainline/story_ff_white", 0.80, topRight)
                if (ff != null && guard("story-ff")) {
                    ActionExecutor.clickMatch(ff)
                    AutomationLog.add("开启剧情快进")
                    fastForwardAttempted = true
                    nextPinkChoiceAt = System.currentTimeMillis()
                    delay(900)
                }
            }
            MainlineAction.CLICK_STORY_CHOICE -> Unit
            MainlineAction.START_STAGE -> {
                val start = matcher.find("mainline/btn_start", 0.84, bottomRight)
                val text = if (start == null) {
                    ocrService.find(bitmap, "开始关卡", bottomRight)
                } else {
                    null
                }
                if ((start != null || text != null) && guard("mainline-start")) {
                    if (start != null) ActionExecutor.clickMatch(start)
                    else ActionExecutor.clickRaw(text!!.centerX, text.centerY, "开始关卡")
                    AutomationLog.add("主线战斗：开始关卡")
                    storySessionActive = false
                    fastForwardAttempted = false
                    nextPinkChoiceAt = 0L
                    delay(1_000)
                }
            }
            MainlineAction.PLAY_STORY -> {
                val story = matcher.find("mainline/btn_story", 0.84, bottomRight)
                val text = if (story == null) {
                    ocrService.find(bitmap, "播放剧情", bottomRight)
                } else {
                    null
                }
                val redCenter = if (story == null && text == null) {
                    findRedButtonCenter(bitmap)
                } else {
                    null
                }
                if ((story != null || text != null || redCenter != null) && guard("mainline-story")) {
                    if (story != null) ActionExecutor.clickMatch(story)
                    else if (text != null) ActionExecutor.clickRaw(text.centerX, text.centerY, "播放剧情")
                    else ActionExecutor.clickRaw(redCenter!!.first, redCenter.second, "主线红色主按钮")
                    AutomationLog.add("主线剧情：播放剧情")
                    storySessionActive = true
                    fastForwardAttempted = false
                    nextPinkChoiceAt = System.currentTimeMillis() + 1_000
                    delay(1_000)
                }
            }
            MainlineAction.NONE -> Unit
        }
    }

    private fun guard(key: String): Boolean {
        val now = System.currentTimeMillis()
        if (key == lastActionKey && now - lastActionAt < 1_000) return false
        lastActionKey = key
        lastActionAt = now
        return true
    }

    private fun isFastForwardActive(bitmap: Bitmap, match: MatchResult): Boolean {
        var red = 0
        var blue = 0
        val left = match.x.coerceAtLeast(0)
        val top = match.y.coerceAtLeast(0)
        val right = (match.x + match.width).coerceAtMost(bitmap.width)
        val bottom = (match.y + match.height).coerceAtMost(bitmap.height)
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val color = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(color)
                val g = android.graphics.Color.green(color)
                val b = android.graphics.Color.blue(color)
                if (r > 150 && r > g + 25 && r > b + 20) red++
                if (b > 150 && b > r + 25 && b > g + 5) blue++
                x += 2
            }
            y += 2
        }
        return red > blue
    }

    private fun findPinkChoicePoints(bitmap: Bitmap): List<Pair<Int, Int>> {
        val left = (bitmap.width * 0.90f).toInt()
        val top = (bitmap.height * 0.30f).toInt()
        val right = bitmap.width
        val bottom = (bitmap.height * 0.70f).toInt()
        val rowCounts = IntArray(bottom - top)
        val rowMaxX = IntArray(bottom - top)

        var y = top
        while (y < bottom) {
            var count = 0
            var maxX = 0
            var x = left
            while (x < right) {
                val color = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(color)
                val g = android.graphics.Color.green(color)
                val b = android.graphics.Color.blue(color)
                if (r > 180 && g < 165 && b in 60..205 && r > g + 45) {
                    count++
                    if (x > maxX) maxX = x
                }
                x += 4
            }
            rowCounts[y - top] = count
            rowMaxX[y - top] = maxX
            y++
        }

        val result = mutableListOf<Pair<Int, Int>>()
        var bandStart = -1
        for (index in rowCounts.indices) {
            val active = rowCounts[index] >= 5
            if (active && bandStart < 0) bandStart = index
            if ((!active || index == rowCounts.lastIndex) && bandStart >= 0) {
                val end = if (active) index else index - 1
                if (end - bandStart >= 8) {
                    val centerY = top + (bandStart + end) / 2
                    var maxX = 0
                    for (row in bandStart..end) maxX = maxOf(maxX, rowMaxX[row])
                    if (maxX > left + 20) {
                        val clickX = (bitmap.width * 0.82f).toInt()
                            .coerceIn(left + 10, maxX - 20)
                        result += clickX to centerY
                    }
                }
                bandStart = -1
            }
        }
        return result
    }

    private fun findRedButtonCenter(bitmap: Bitmap): Pair<Int, Int>? {
        val left = (bitmap.width * 0.70f).toInt()
        val top = (bitmap.height * 0.82f).toInt()
        val right = bitmap.width
        val bottom = bitmap.height
        var minX = bitmap.width
        var minY = bitmap.height
        var maxX = 0
        var maxY = 0
        var count = 0
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val color = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(color)
                val g = android.graphics.Color.green(color)
                val b = android.graphics.Color.blue(color)
                if (r > 190 && g < 135 && b < 205 && r > g + 55) {
                    count++
                    minX = minOf(minX, x)
                    minY = minOf(minY, y)
                    maxX = maxOf(maxX, x)
                    maxY = maxOf(maxY, y)
                }
                x += 3
            }
            y += 3
        }
        if (count < 80 || maxX - minX < 100 || maxY - minY < 20) return null
        return ((minX + maxX) / 2) to ((minY + maxY) / 2)
    }
}


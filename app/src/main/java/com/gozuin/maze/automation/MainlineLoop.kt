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

    suspend fun step(bitmap: Bitmap): Boolean {
        val matcher = TemplateMatcher(bitmap, repository, scanScale = 0.5f)
        return try {
            val bottomRight = NormalizedRegion(0.70f, 0.80f, 0.30f, 0.20f)
            val topRight = NormalizedRegion(0.66f, 0.0f, 0.34f, 0.18f)

            val storyButton = matcher.find("mainline/btn_story", 0.84, bottomRight)
            val startButton = matcher.find("mainline/btn_start", 0.84, bottomRight)
            val nextButton = matcher.find("mainline/btn_next", 0.84, bottomRight)
            val sortieButton = matcher.find("mainline/btn_sortie", 0.84, bottomRight)
            val rewardOk = matcher.find(
                "mainline/btn_ok",
                0.82,
                NormalizedRegion(0.35f, 0.78f, 0.30f, 0.22f)
            )
            val flashClose = matcher.find("mainline/flash_close", 0.82, topRight)
            val storyExpand = matcher.find("mainline/story_expand", 0.80, topRight)
            val fastForwardRed = matcher.find("mainline/story_ff_red", 0.80, topRight)
            val fastForwardWhite = if (fastForwardRed == null) {
                matcher.find("mainline/story_ff_white", 0.80, topRight)
            } else {
                null
            }
            val choiceEnds = matcher.findAll(
                "mainline/choice_end",
                0.70,
                3,
                NormalizedRegion(0.45f, 0.28f, 0.55f, 0.55f)
            )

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
                storyExpand == null && fastForwardRed == null && fastForwardWhite == null &&
                choiceEnds.isEmpty()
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
                storyExpandButton = storyExpand != null,
                storyFastForward = fastForwardWhite != null,
                storyChoice = choiceEnds.isNotEmpty(),
                startStageButton = startButton != null,
                playStoryButton = storyButton != null
            )
            val action = MainlineFlow.decide(observation)
            if (action == MainlineAction.NONE) {
                return fastForwardRed != null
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
                    delay(900)
                }
            }
            MainlineAction.CLICK_STORY_CHOICE -> {
                val choice = matcher.findAll(
                    "mainline/choice_end",
                    0.70,
                    1,
                    NormalizedRegion(0.45f, 0.28f, 0.55f, 0.55f)
                ).firstOrNull()
                if (choice != null && guard("story-choice-${choice.centerX / 40}-${choice.centerY / 40}")) {
                    ActionExecutor.clickMatch(choice)
                    AutomationLog.add("点击剧情选项")
                    delay(700)
                }
            }
            MainlineAction.START_STAGE -> {
                val start = matcher.find("mainline/btn_start", 0.84, bottomRight)
                if (start != null && guard("mainline-start")) {
                    ActionExecutor.clickMatch(start)
                    AutomationLog.add("主线战斗：开始关卡")
                    delay(1_000)
                }
            }
            MainlineAction.PLAY_STORY -> {
                val story = matcher.find("mainline/btn_story", 0.84, bottomRight)
                if (story != null && guard("mainline-story")) {
                    ActionExecutor.clickMatch(story)
                    AutomationLog.add("主线剧情：播放剧情")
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
}


package com.gozuin.maze.automation

import android.content.Context
import android.graphics.Bitmap
import com.gozuin.maze.capture.FrameStore
import com.gozuin.maze.data.AppSettings
import com.gozuin.maze.domain.CardMatch
import com.gozuin.maze.domain.CardPicker
import com.gozuin.maze.domain.LevelPicker
import com.gozuin.maze.util.AutomationLog
import com.gozuin.maze.vision.MatchResult
import com.gozuin.maze.vision.NormalizedRegion
import com.gozuin.maze.vision.OcrService
import com.gozuin.maze.vision.FastCardMatcher
import com.gozuin.maze.vision.CardIconMatcher
import com.gozuin.maze.vision.CardEmbeddingModel
import com.gozuin.maze.vision.TemplateMatcher
import com.gozuin.maze.vision.TemplateRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

class MainLoop(
    context: Context,
    private val frameStore: FrameStore,
    private val repository: TemplateRepository,
    private val battleSignal: BattleSignal,
    private val isPaused: () -> Boolean
) {
    private val appContext = context.applicationContext
    private val ocrService = OcrService()
    private val enhancement = EnhancementAssistant(appContext, frameStore, ocrService, repository)
    private val mainline = MainlineLoop(appContext, repository, ocrService, battleSignal)
    private val random = Random(System.currentTimeMillis())
    private var rollbackPending = true
    private var lastProgressAt = System.currentTimeMillis()
    private var lastActionAt = 0L
    private var lastActionKey = ""
    private var expectedCardAfterNext = false
    private var expectedRouteAfterCard = false
    private var routeCooldownUntil = 0L

    suspend fun run() {
        AutomationLog.add("主循环启动")
        while (coroutineContext.isActive) {
            if (isPaused()) {
                delay(250)
                continue
            }
            val bitmap = frameStore.copyLatest()
            if (bitmap == null) {
                delay(250)
                continue
            }
            val startedAt = System.currentTimeMillis()
            val acted = runCatching {
                if (AppSettings.module(appContext) == AppSettings.MODULE_MAINLINE) {
                    mainline.step(bitmap)
                } else {
                    step(bitmap)
                }
            }
                .onFailure { AutomationLog.add("本轮异常: ${it.message}") }
                .getOrDefault(false)
            val elapsed = System.currentTimeMillis() - startedAt
            if (elapsed > 1_500) {
                AutomationLog.add("本轮识别耗时 ${elapsed}ms")
            }
            bitmap.recycle()
            if (acted) {
                lastProgressAt = System.currentTimeMillis()
            } else if (System.currentTimeMillis() - lastProgressAt > 60_000) {
                AutomationLog.add("60 秒未识别到任何动作，继续等待")
                lastProgressAt = System.currentTimeMillis()
            }
            delay(if (acted) 350 else 500)
        }
    }

    private suspend fun step(bitmap: Bitmap): Boolean {
        val matcher = TemplateMatcher(bitmap, repository, scanScale = 0.5f)
        return try {
            if (battleSignal.hasRecentSkipClick()) {
                val nextAfterSkip = matcher.find(
                    "buttons/real_next",
                    0.84,
                    NormalizedRegion(0.20f, 0.45f, 0.80f, 0.55f)
                )
                if (nextAfterSkip != null) {
                    battleSignal.clearSkipClick()
                    guardedClick("next-after-skip", nextAfterSkip)
                    expectedCardAfterNext = true
                    delay(700)
                    return true
                }
            }

            val leave = findLeave(bitmap, matcher)
            if (leave != null) {
                battleSignal.disarm()
                battleSignal.clearSkipClick()
                ActionExecutor.clickRaw(leave.first, leave.second, "离开")
                delay(700)
                return true
            }

            if (expectedCardAfterNext) {
                val card = pickCard(bitmap, matcher)
                if (card != null) {
                    ActionExecutor.clickRaw(card.clickX, card.clickY, "card ${card.name}")
                    AutomationLog.add("选卡 P${card.priority} -> ${card.name}")
                    expectedCardAfterNext = false
                    expectedRouteAfterCard = true
                    delay(700)
                    return true
                }
            }

            if (expectedRouteAfterCard) {
                val routeButton = matcher.find("buttons/real_route", 0.86)
                if (routeButton != null) {
                    if (System.currentTimeMillis() >= routeCooldownUntil) {
                        handleRoute(routeButton, matcher)
                    }
                    expectedRouteAfterCard = false
                    return true
                }
            }

            if (enhancement.detect(matcher)) {
                enhancement.run()
                battleSignal.disarm()
                rollbackPending = true
                return true
            }

            val routeButton = matcher.find("buttons/real_route", 0.86)
            if (routeButton != null) {
                if (System.currentTimeMillis() >= routeCooldownUntil) {
                    handleRoute(routeButton, matcher)
                }
                return true
            }

            val event = matcher.findAll("events/event_box", 0.86, 4).ifEmpty {
                matcher.findAll("events/event_box2", 0.86, 4)
            }
            if (event.isNotEmpty()) {
                val hit = event[random.nextInt(event.size)]
                guardedClick("event-option", hit)
                delay(850)
                return true
            }

            val prepare = matcher.find("buttons/real_zhunbei", 0.86)
            if (prepare != null) {
                if (rollbackPending && AppSettings.mode(appContext) == AppSettings.MODE_LOOP) {
                    val arrow = matcher.find("buttons/real_arrow_left", 0.82)
                    if (arrow != null) {
                        guardedClick("difficulty-back", arrow)
                        AutomationLog.add("循环模式：点击左箭头退回上一级")
                        rollbackPending = false
                        delay(1_300)
                        return true
                    }
                    AutomationLog.add("未找到左箭头，直接开始探索")
                    rollbackPending = false
                }
                if (guardedClick("prepare", prepare)) {
                    battleSignal.arm()
                    delay(1_200)
                }
                return true
            }

            val explore = matcher.find("buttons/real_tansuo", 0.86)
            if (explore != null) {
                if (guardedClick("explore", explore)) {
                    battleSignal.arm()
                    delay(900)
                }
                return true
            }

            val skip = matcher.find(
                "buttons/btn_skip",
                0.84,
                NormalizedRegion(0.55f, 0.0f, 0.45f, 0.32f),
                listOf(0.9f, 1.0f, 1.1f)
            )
            if (skip != null) {
                battleSignal.markSkipClicked()
                guardedClick("skip-main", skip)
                delay(1_200)
                return true
            }

            val next = matcher.find(
                "buttons/real_next",
                0.86,
                NormalizedRegion(0.25f, 0.50f, 0.70f, 0.50f)
            )
            if (next != null) {
                battleSignal.disarm()
                battleSignal.clearSkipClick()
                guardedClick("next", next)
                expectedCardAfterNext = true
                delay(900)
                return true
            }

            val next2 = matcher.find(
                "buttons/real_next2",
                0.86,
                NormalizedRegion(0.20f, 0.45f, 0.80f, 0.55f)
            )
            if (next2 != null) {
                battleSignal.disarm()
                battleSignal.clearSkipClick()
                guardedClick("next2", next2)
                delay(900)
                return true
            }

            val next3 = matcher.find(
                "buttons/real_next3",
                0.86,
                NormalizedRegion(0.20f, 0.45f, 0.80f, 0.55f)
            )
            if (next3 != null) {
                battleSignal.disarm()
                battleSignal.clearSkipClick()
                guardedClick("next3", next3)
                delay(900)
                return true
            }

            val card = pickCard(bitmap, matcher)
            if (card != null) {
                ActionExecutor.clickRaw(card.clickX, card.clickY, "card ${card.name}")
                AutomationLog.add("选卡 P${card.priority} -> ${card.name}")
                expectedCardAfterNext = false
                expectedRouteAfterCard = true
                delay(850)
                return true
            }

            false
        } finally {
            matcher.release()
        }
    }

    private fun guardedClick(key: String, match: MatchResult): Boolean {
        val now = System.currentTimeMillis()
        if (key == lastActionKey && now - lastActionAt < 1_200) {
            return false
        }
        lastActionKey = key
        lastActionAt = now
        return ActionExecutor.clickMatch(match)
    }

    private suspend fun handleRoute(routeButton: MatchResult, matcher: TemplateMatcher) {
        val observations = matcher.detectLevels()
        val selected = LevelPicker.pick(observations.map { it.candidate }, random)
        val selectedObservation = observations.firstOrNull { it.candidate == selected }
        if (selectedObservation != null) {
            if (guardedClick("level:${selectedObservation.candidate.name}", selectedObservation.match)) {
                delay(350)
            }
        } else {
            AutomationLog.add("路线界面未找到可选节点，直接进入")
        }
        if (guardedClick("route-enter", routeButton)) {
            battleSignal.arm()
            routeCooldownUntil = System.currentTimeMillis() + 3_500
            delay(1_000)
        }
    }

    private fun findLeave(bitmap: Bitmap, matcher: TemplateMatcher): Pair<Int, Int>? {
        val region = NormalizedRegion(0.62f, 0.78f, 0.38f, 0.22f)
        val button = matcher.find("buttons/btn_leave", 0.82, region)
        if (button != null) return button.centerX to button.centerY
        val text = ocrService.find(bitmap, "离开", region)
        return text?.let { it.centerX to it.centerY }
    }

    private fun pickCard(bitmap: Bitmap, matcher: TemplateMatcher): CardMatch? {
        val relicTitle = matcher.find("ui/relic_title", 0.80)
        if (relicTitle != null) {
            val modelMatches = CardEmbeddingModel.get(appContext).match(bitmap, CARD_CATALOG)
            CardPicker.pick(modelMatches, random)?.let {
                AutomationLog.add("遗物模型命中 P${it.priority} -> ${it.name}")
                return it
            }
            val iconMatches = CardIconMatcher(bitmap, repository).match(CARD_CATALOG)
            CardPicker.pick(iconMatches, random)?.let {
                AutomationLog.add("遗物图标命中 P${it.priority} -> ${it.name}")
                return it
            }
            val titleHits = ocrService.recognizeRegion(
                bitmap,
                NormalizedRegion(0.0f, 0.15f, 1.0f, 0.18f)
            )
            for (tier in CARD_KEYWORDS) {
                for (word in tier.keywords) {
                    val hit = titleHits.firstOrNull { it.text.contains(word) } ?: continue
                    AutomationLog.add("遗物 OCR 命中: ${titleHits.joinToString { it.text }}")
                    return CardMatch(
                        name = word,
                        priority = tier.priority,
                        slot = ((hit.centerX.toFloat() / bitmap.width) * 3).toInt().coerceIn(0, 2),
                        clickX = hit.centerX,
                        clickY = (bitmap.height * 0.508f).toInt()
                    )
                }
            }
            AutomationLog.add("遗物 OCR 未命中优先级: ${titleHits.joinToString { it.text }}")
        }
        val matches = FastCardMatcher(bitmap, repository).match(CARD_CATALOG)
        return CardPicker.pick(matches, random)
    }

    private data class CardTier(val priority: Int, val templates: List<String>)
    private data class KeywordTier(val priority: Int, val keywords: List<String>)

    private companion object {
        val CARD_TIERS = listOf(
            CardTier(1, listOf("cards/P1_01_longgong", "cards/P1_23_longgongshoucang")),
            CardTier(
                2,
                listOf(
                    "cards/P2_02_shuangchong", "cards/P2_03_gongming", "cards/P2_04_chaozai",
                    "cards/P2_05_juedui", "cards/P2_06_kuaisu", "cards/P2_07_zengfu",
                    "cards/P2_08_xiangwei", "cards/P2_09_jingying"
                )
            ),
            CardTier(
                3,
                listOf(
                    "cards/P3_10_huoli", "cards/P3_11_fusu", "cards/P3_12_nengliang",
                    "cards/P3_13_xinxing", "cards/P3_14_xitong"
                )
            ),
            CardTier(
                4,
                listOf(
                    "cards/P4_15_sanwei", "cards/P4_16_zhuangjia", "cards/P4_17_fengshou",
                    "cards/P4_18_xiyali", "cards/P4_19_shengmingbao", "cards/P4_20_shengmingzhi",
                    "cards/P4_21_jingmian", "cards/P4_22_haer", "cards/RELIC_01_maichong",
                    "cards/RELIC_02_baolie", "cards/RELIC_03_lieyan",
                    "cards/RELIC_04_shanghaijianmian"
                )
            )
        )

        val CARD_CATALOG = CARD_TIERS.flatMap { tier ->
            tier.templates.map { tier.priority to it }
        }

        val CARD_KEYWORDS = listOf(
            KeywordTier(1, listOf("龙宫矿核心", "龙宫收藏", "龙宫密藏")),
            KeywordTier(
                2,
                listOf(
                    "双重连击", "共鸣", "超载突袭", "绝对领域",
                    "快速代码", "增幅齿轮", "相位转移", "精英增幅"
                )
            ),
            KeywordTier(3, listOf("活力核心", "复苏", "能量电池", "新星恢复", "系统修复")),
            KeywordTier(
                4,
                listOf(
                    "三位一体", "装甲齿轮", "丰收", "下压力", "生命爆发",
                    "生命之力", "镜面反射", "哈尔护盾", "脉冲", "爆裂",
                    "烈焰地狱", "伤害减免"
                )
            )
        )
    }
}


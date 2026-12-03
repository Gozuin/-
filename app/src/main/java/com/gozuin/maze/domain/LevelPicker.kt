package com.gozuin.maze.domain

import kotlin.random.Random

enum class LevelType(val priority: Int) {
    BOSS_BATTLE(0),
    RISKY_BATTLE(1),
    BATTLE(2),
    SHOP(3),
    REST(4),
    HELP(5),
    EVENT(6)
}

data class LevelCandidate(
    val name: String,
    val type: LevelType,
    val column: Int,
    val available: Boolean
)

object LevelPicker {
    fun pick(candidates: List<LevelCandidate>, random: Random): LevelCandidate? {
        val available = candidates.filter { it.available }
        if (available.isEmpty()) return null

        val middle = available.filter { it.column == 1 }
        val current = middle.ifEmpty { available }
        val bestPriority = current.minOf { it.type.priority }
        val best = current.filter { it.type.priority == bestPriority }
        return best[random.nextInt(best.size)]
    }
}


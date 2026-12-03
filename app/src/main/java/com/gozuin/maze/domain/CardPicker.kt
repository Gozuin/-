package com.gozuin.maze.domain

import kotlin.random.Random

data class CardMatch(
    val name: String,
    val priority: Int,
    val slot: Int,
    val clickX: Int,
    val clickY: Int
)

object CardPicker {
    fun pick(matches: List<CardMatch>, random: Random): CardMatch? {
        if (matches.isEmpty()) return null
        val bestPriority = matches.minOf { it.priority }
        val best = matches.filter { it.priority == bestPriority }
        return best[random.nextInt(best.size)]
    }
}


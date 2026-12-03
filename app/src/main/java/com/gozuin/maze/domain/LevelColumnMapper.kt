package com.gozuin.maze.domain

object LevelColumnMapper {
    fun columnFor(centerX: Int, screenWidth: Int): Int {
        val ratio = centerX.toFloat() / screenWidth.coerceAtLeast(1)
        return when {
            ratio < 0.30f -> 0
            ratio < 0.50f -> 1
            else -> 2
        }
    }
}


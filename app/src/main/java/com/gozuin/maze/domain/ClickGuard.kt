package com.gozuin.maze.domain

class ClickGuard(
    private val windowMs: Long = 4_000L,
    private val maxClicks: Int = 2
) {
    private var key: String? = null
    private var firstClickAt: Long = 0L
    private var count: Int = 0

    fun allow(nextKey: String, now: Long): Boolean {
        val expired = key != nextKey || now - firstClickAt >= windowMs
        if (expired) {
            key = nextKey
            firstClickAt = now
            count = 1
            return true
        }
        if (count >= maxClicks) return false
        count++
        return true
    }
}


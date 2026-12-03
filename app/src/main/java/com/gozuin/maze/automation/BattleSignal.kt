package com.gozuin.maze.automation

import java.util.concurrent.atomic.AtomicBoolean

class BattleSignal {
    private val armed = AtomicBoolean(false)
    private val skipClicked = AtomicBoolean(false)

    fun arm() {
        armed.set(true)
    }

    fun disarm() {
        armed.set(false)
    }

    fun isArmed(): Boolean = armed.get()

    fun markSkipClicked() {
        skipClicked.set(true)
        armed.set(false)
    }

    fun hasRecentSkipClick(): Boolean = skipClicked.get()

    fun clearSkipClick() {
        skipClicked.set(false)
    }
}


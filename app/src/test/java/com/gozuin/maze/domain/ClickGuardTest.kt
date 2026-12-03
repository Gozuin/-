package com.gozuin.maze.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickGuardTest {
    @Test
    fun blocksTheThirdClickInsideTheSameWindow() {
        val guard = ClickGuard(windowMs = 4_000, maxClicks = 2)

        assertTrue(guard.allow("skip", now = 1_000))
        assertTrue(guard.allow("skip", now = 1_100))
        assertFalse(guard.allow("skip", now = 1_200))
    }

    @Test
    fun allowsTheSameActionAfterTheWindowExpires() {
        val guard = ClickGuard(windowMs = 4_000, maxClicks = 2)

        assertTrue(guard.allow("skip", now = 1_000))
        assertTrue(guard.allow("skip", now = 1_100))
        assertFalse(guard.allow("skip", now = 1_200))
        assertTrue(guard.allow("skip", now = 5_500))
    }
}


package com.gozuin.maze.domain

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class LevelPickerTest {
    @Test
    fun choosesTheRightmostAvailableColumnAndIgnoresLockedNodes() {
        val candidates = listOf(
            LevelCandidate("old", LevelType.BATTLE, column = 0, available = true),
            LevelCandidate("current", LevelType.SHOP, column = 1, available = true),
            LevelCandidate("locked", LevelType.BOSS_BATTLE, column = 2, available = false)
        )

        val selected = LevelPicker.pick(candidates, Random(7))

        assertEquals("current", selected?.name)
    }

    @Test
    fun ignoresAnAvailableRightColumnWhenMiddleColumnHasCandidates() {
        val candidates = listOf(
            LevelCandidate("middle", LevelType.SHOP, column = 1, available = true),
            LevelCandidate("right", LevelType.BOSS_BATTLE, column = 2, available = true)
        )

        val selected = LevelPicker.pick(candidates, Random(7))

        assertEquals("middle", selected?.name)
    }

    @Test
    fun prefersBossOverEveryOtherAvailableType() {
        val candidates = listOf(
            LevelCandidate("risky", LevelType.RISKY_BATTLE, column = 1, available = true),
            LevelCandidate("boss", LevelType.BOSS_BATTLE, column = 1, available = true),
            LevelCandidate("battle", LevelType.BATTLE, column = 1, available = true)
        )

        val selected = LevelPicker.pick(candidates, Random(1))

        assertEquals("boss", selected?.name)
    }

    @Test
    fun prefersBattleOverEvent() {
        val candidates = listOf(
            LevelCandidate("event", LevelType.EVENT, column = 1, available = true),
            LevelCandidate("battle", LevelType.BATTLE, column = 1, available = true)
        )

        val selected = LevelPicker.pick(candidates, Random(1))

        assertEquals("battle", selected?.name)
    }
}


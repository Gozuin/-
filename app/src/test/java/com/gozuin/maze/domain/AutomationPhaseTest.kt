package com.gozuin.maze.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationPhaseTest {
    @Test
    fun armsSkipAfterPreparationBecauseBossCanEnterBattleDirectly() {
        val phase = TransitionPlanner.afterAction(AutomationAction.CLICK_PREPARE)

        assertEquals(AutomationPhase.BATTLE_ARMED, phase)
        assertTrue(TransitionPlanner.skipArmed(phase))
    }

    @Test
    fun armsSkipAfterExploreClick() {
        val phase = TransitionPlanner.afterAction(AutomationAction.CLICK_EXPLORE)

        assertEquals(AutomationPhase.BATTLE_WATCHING, phase)
        assertTrue(TransitionPlanner.skipArmed(phase))
    }

    @Test
    fun disarmsSkipAfterSkipClick() {
        val phase = TransitionPlanner.afterAction(AutomationAction.CLICK_SKIP)

        assertEquals(AutomationPhase.RESULT, phase)
        assertFalse(TransitionPlanner.skipArmed(phase))
    }
}


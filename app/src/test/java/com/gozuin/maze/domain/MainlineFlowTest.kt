package com.gozuin.maze.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MainlineFlowTest {
    @Test
    fun flashSaleCloseTakesPriorityOverUnderlyingNextButton() {
        val observation = MainlineObservation(
            flashSale = true,
            nextButton = true
        )

        assertEquals(MainlineAction.CLOSE_FLASH_SALE, MainlineFlow.decide(observation))
    }

    @Test
    fun storyChoiceTakesPriorityOverFastForward() {
        val observation = MainlineObservation(
            storyFastForward = true,
            storyChoice = true
        )

        assertEquals(MainlineAction.CLICK_STORY_CHOICE, MainlineFlow.decide(observation))
    }

    @Test
    fun storyAndBattleButtonsHaveDistinctActions() {
        assertEquals(
            MainlineAction.PLAY_STORY,
            MainlineFlow.decide(MainlineObservation(playStoryButton = true))
        )
        assertEquals(
            MainlineAction.START_STAGE,
            MainlineFlow.decide(MainlineObservation(startStageButton = true))
        )
    }
}


package com.gozuin.maze.domain

data class MainlineObservation(
    val flashSale: Boolean = false,
    val levelUp: Boolean = false,
    val rewardOk: Boolean = false,
    val nextButton: Boolean = false,
    val sortieButton: Boolean = false,
    val storyContinue: Boolean = false,
    val storyExpandButton: Boolean = false,
    val storyFastForward: Boolean = false,
    val storyChoice: Boolean = false,
    val startStageButton: Boolean = false,
    val playStoryButton: Boolean = false
)

enum class MainlineAction {
    CLOSE_FLASH_SALE,
    DISMISS_LEVEL_UP,
    CLICK_REWARD_OK,
    CLICK_NEXT,
    CLICK_SORTIE,
    CLICK_STORY_CONTINUE,
    OPEN_STORY_TOOLBAR,
    CLICK_STORY_FAST_FORWARD,
    CLICK_STORY_CHOICE,
    START_STAGE,
    PLAY_STORY,
    NONE
}

object MainlineFlow {
    fun decide(observation: MainlineObservation): MainlineAction = when {
        observation.flashSale -> MainlineAction.CLOSE_FLASH_SALE
        observation.levelUp -> MainlineAction.DISMISS_LEVEL_UP
        observation.rewardOk -> MainlineAction.CLICK_REWARD_OK
        observation.nextButton -> MainlineAction.CLICK_NEXT
        observation.sortieButton -> MainlineAction.CLICK_SORTIE
        observation.storyContinue -> MainlineAction.CLICK_STORY_CONTINUE
        observation.storyExpandButton -> MainlineAction.OPEN_STORY_TOOLBAR
        observation.storyChoice -> MainlineAction.CLICK_STORY_CHOICE
        observation.storyFastForward -> MainlineAction.CLICK_STORY_FAST_FORWARD
        observation.startStageButton -> MainlineAction.START_STAGE
        observation.playStoryButton -> MainlineAction.PLAY_STORY
        else -> MainlineAction.NONE
    }
}


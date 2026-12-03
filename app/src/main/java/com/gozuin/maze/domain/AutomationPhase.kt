package com.gozuin.maze.domain

enum class AutomationPhase {
    IDLE,
    PREPARING,
    IN_FORMATION,
    BATTLE_ARMED,
    BATTLE_WATCHING,
    RESULT,
    CARD_SELECT,
    ROUTE_SELECT,
    EVENT,
    ENHANCE,
    BOSS_CLEANUP,
    LOST
}

enum class AutomationAction {
    CLICK_PREPARE,
    CLICK_EXPLORE,
    CLICK_SKIP,
    CLICK_RESULT_NEXT,
    CLICK_CARD,
    CLICK_ROUTE_ENTER,
    CLICK_EVENT_OPTION,
    CLICK_EVENT_NEXT,
    CLICK_LEAVE,
    ENTER_ENHANCE,
    FINISH_ENHANCE,
    TIMEOUT
}

object TransitionPlanner {
    fun afterAction(action: AutomationAction): AutomationPhase = when (action) {
        AutomationAction.CLICK_PREPARE -> AutomationPhase.BATTLE_ARMED
        AutomationAction.CLICK_EXPLORE -> AutomationPhase.BATTLE_WATCHING
        AutomationAction.CLICK_SKIP -> AutomationPhase.RESULT
        AutomationAction.CLICK_RESULT_NEXT -> AutomationPhase.CARD_SELECT
        AutomationAction.CLICK_CARD -> AutomationPhase.ROUTE_SELECT
        AutomationAction.CLICK_ROUTE_ENTER -> AutomationPhase.BATTLE_WATCHING
        AutomationAction.CLICK_EVENT_OPTION -> AutomationPhase.EVENT
        AutomationAction.CLICK_EVENT_NEXT -> AutomationPhase.ROUTE_SELECT
        AutomationAction.CLICK_LEAVE -> AutomationPhase.PREPARING
        AutomationAction.ENTER_ENHANCE -> AutomationPhase.ENHANCE
        AutomationAction.FINISH_ENHANCE -> AutomationPhase.PREPARING
        AutomationAction.TIMEOUT -> AutomationPhase.LOST
    }

    fun skipArmed(phase: AutomationPhase): Boolean =
        phase == AutomationPhase.BATTLE_ARMED || phase == AutomationPhase.BATTLE_WATCHING
}


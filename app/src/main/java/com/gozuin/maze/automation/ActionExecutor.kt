package com.gozuin.maze.automation

import com.gozuin.maze.accessibility.ClickAccessibilityService
import com.gozuin.maze.util.AutomationLog
import com.gozuin.maze.vision.MatchResult

object ActionExecutor {
    fun clickMatch(match: MatchResult): Boolean {
        val service = ClickAccessibilityService.instance
        if (service == null) {
            AutomationLog.add("点击失败: 无障碍服务未连接")
            return false
        }
        return service.clickRaw(match.centerX.toFloat(), match.centerY.toFloat()).also {
            AutomationLog.add("点击 ${match.name} (${match.centerX},${match.centerY}) score=${"%.3f".format(match.score)}")
        }
    }

    fun clickRaw(x: Int, y: Int, label: String): Boolean {
        val service = ClickAccessibilityService.instance
        if (service == null) {
            AutomationLog.add("点击失败: 无障碍服务未连接")
            return false
        }
        return service.clickRaw(x.toFloat(), y.toFloat()).also {
            AutomationLog.add("点击 $label ($x,$y)")
        }
    }
}


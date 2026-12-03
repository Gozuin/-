package com.gozuin.maze.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.gozuin.maze.util.AutomationLog

class ClickAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
        AutomationLog.add("无障碍点击服务已连接")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString().orEmpty()
        if (packageName != "android" &&
            packageName != "com.android.systemui" &&
            !packageName.contains("permissioncontroller")
        ) {
            return
        }
        val root = rootInActiveWindow ?: return
        val gotIt = root.findAccessibilityNodeInfosByText("知道了").firstOrNull()
            ?: root.findAccessibilityNodeInfosByText("Got it").firstOrNull()
        if (gotIt != null) {
            clickNodeOrParent(gotIt)
            AutomationLog.add("已关闭系统屏幕共享提示")
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun clickNormalized(x: Float, y: Float): Boolean {
        val bounds = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        return clickRaw(bounds.width() * x, bounds.height() * y)
    }

    fun clickRaw(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 45))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun activePackageName(): String? =
        rootInActiveWindow?.packageName?.toString()

    private fun clickNodeOrParent(node: AccessibilityNodeInfo) {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return
            }
            current = current.parent
        }
    }

    companion object {
        @Volatile
        var instance: ClickAccessibilityService? = null
            private set
    }
}


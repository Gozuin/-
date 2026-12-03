package com.gozuin.maze

import android.app.Application
import com.gozuin.maze.util.AutomationLog
import org.opencv.android.OpenCVLoader

class MazeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val openCvReady = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
        AutomationLog.add("OpenCV 初始化: ${if (openCvReady) "成功" else "失败"}")
    }
}


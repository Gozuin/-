package com.gozuin.maze.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object AutomationLog {
    private const val MAX_LINES = 400
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.CHINA)
    private val mutableLines = MutableStateFlow<List<String>>(emptyList())
    val lines = mutableLines.asStateFlow()

    @Synchronized
    fun add(message: String) {
        val line = "[${formatter.format(Date())}] $message"
        android.util.Log.i("MazeAutomation", line)
        mutableLines.value = (mutableLines.value + line).takeLast(MAX_LINES)
    }

    @Synchronized
    fun clear() {
        mutableLines.value = emptyList()
    }
}


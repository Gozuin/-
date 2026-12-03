package com.gozuin.maze.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LevelColumnMapperTest {
    @Test
    fun mapsRealRouteCoordinatesToLeftMiddleAndRightColumns() {
        assertEquals(0, LevelColumnMapper.columnFor(centerX = 430, screenWidth = 2400))
        assertEquals(1, LevelColumnMapper.columnFor(centerX = 975, screenWidth = 2400))
        assertEquals(2, LevelColumnMapper.columnFor(centerX = 1420, screenWidth = 2400))
    }
}


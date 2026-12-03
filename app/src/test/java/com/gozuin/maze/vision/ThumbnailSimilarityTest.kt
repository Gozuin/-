package com.gozuin.maze.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailSimilarityTest {
    @Test
    fun identicalThumbnailsScoreOne() {
        val pixels = intArrayOf(10, 20, 30, 40, 50, 60)

        assertEquals(1.0, ThumbnailSimilarity.score(pixels, pixels), 0.0001)
    }

    @Test
    fun oppositePatternsScoreBelowZero() {
        val darkThenLight = intArrayOf(0, 0, 0, 255, 255, 255)
        val lightThenDark = intArrayOf(255, 255, 255, 0, 0, 0)

        assertEquals(-1.0, ThumbnailSimilarity.score(darkThenLight, lightThenDark), 0.0001)
    }
}


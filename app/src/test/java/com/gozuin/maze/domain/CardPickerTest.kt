package com.gozuin.maze.domain

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class CardPickerTest {
    @Test
    fun selectsHighestPriorityCard() {
        val matches = listOf(
            CardMatch("p3", priority = 3, slot = 0, clickX = 10, clickY = 10),
            CardMatch("p1", priority = 1, slot = 1, clickX = 20, clickY = 10),
            CardMatch("p2", priority = 2, slot = 2, clickX = 30, clickY = 10)
        )

        val selected = CardPicker.pick(matches, Random(1))

        assertEquals("p1", selected?.name)
    }

    @Test
    fun returnsNullWhenNoKnownCardMatches() {
        assertEquals(null, CardPicker.pick(emptyList(), Random(1)))
    }
}


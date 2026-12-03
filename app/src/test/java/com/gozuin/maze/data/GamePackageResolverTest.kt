package com.gozuin.maze.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePackageResolverTest {
    @Test
    fun prefersErolabsPackageWhenBothAreInstalled() {
        val installed = setOf(
            "com.erolabs.kms.muvluvgg",
            "jp.co.fanzagames.muvluv_ggx_app.mod"
        )

        assertEquals(
            "com.erolabs.kms.muvluvgg",
            GamePackageResolver.chooseKnownPackage(installed)
        )
    }

    @Test
    fun fallsBackToModPackageWhenErolabsPackageIsMissing() {
        val installed = setOf("jp.co.fanzagames.muvluv_ggx_app.mod")

        assertEquals(
            "jp.co.fanzagames.muvluv_ggx_app.mod",
            GamePackageResolver.chooseKnownPackage(installed)
        )
    }

    @Test
    fun recognizesUnknownPackageByGameApplicationLabel() {
        assertTrue(
            GamePackageResolver.matchesGameIdentity(
                packageName = "com.example.unknown",
                label = "少女庭园迷宫冒险"
            )
        )
        assertFalse(
            GamePackageResolver.matchesGameIdentity(
                packageName = "com.example.unrelated",
                label = "计算器"
            )
        )
    }
}


package com.gozuin.maze.data

import org.junit.Assert.assertEquals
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
}


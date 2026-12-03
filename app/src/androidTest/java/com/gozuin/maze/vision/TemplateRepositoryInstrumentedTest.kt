package com.gozuin.maze.vision

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemplateRepositoryInstrumentedTest {
    @Test
    fun scaledTemplateIsSingleChannelGrayForMatchTemplate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = TemplateRepository(context)

        val template = repository.scaledMat("buttons/btn_skip", 174, 53)

        assertEquals(1, template.channels())
    }

    @Test
    fun gameLaunchIntentIsVisibleToTheApp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        val intent = context.packageManager.getLaunchIntentForPackage(
            "com.erolabs.kms.muvluvgg"
        )

        assertNotNull(intent)
    }
}


package com.outersonic.app

import android.graphics.BitmapFactory
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconInstrumentedTest {

    @Test
    fun officialOuterSonicLogoResourceDecodesAsSquareBitmap() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = BitmapFactory.decodeResource(
            context.resources,
            R.drawable.outer_sonic_logo
        )

        assertNotNull("Outer Sonic logo resource must decode", bitmap)
        assertEquals("Brand logo must be square", bitmap.width, bitmap.height)
        assertTrue("Brand logo must have enough pixels for UI and launcher use", bitmap.width >= 128)
    }

    @Test
    fun applicationLauncherIconIsAdaptiveWithForegroundAndBackground() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = context.packageManager.getApplicationIcon(context.packageName)

        assertTrue(
            "Launcher icon must use the configured adaptive icon",
            icon is AdaptiveIconDrawable
        )
        val adaptiveIcon = icon as AdaptiveIconDrawable
        assertNotNull("Launcher foreground must be present", adaptiveIcon.foreground)
        assertNotNull("Launcher background must be present", adaptiveIcon.background)
    }
}

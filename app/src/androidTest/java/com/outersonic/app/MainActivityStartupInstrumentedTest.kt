package com.outersonic.app

import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real launcher Activity instead of a detached Compose preview.
 *
 * This catches failures in Activity creation and the initial Home composition,
 * including failures in best-effort device discovery invoked at app startup.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class MainActivityStartupInstrumentedTest {

    @Test
    fun launcherActivityStartsAndRemainsAliveAfterInitialComposition() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertFalse("MainActivity finished during startup", activity.isFinishing)
                assertFalse("MainActivity was destroyed during startup", activity.isDestroyed)
            }
        } finally {
            scenario.close()
        }
    }
}

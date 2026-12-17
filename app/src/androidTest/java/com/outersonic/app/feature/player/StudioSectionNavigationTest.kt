package com.outersonic.app.feature.player

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class StudioSectionNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allFiveWorkspacesCanBeSelectedAndExposeSelectionSemantics() {
        composeRule.setContent {
            var selected by remember { mutableStateOf(StudioSection.PLAYER) }

            MaterialTheme {
                Column {
                    StudioSectionNavigation(
                        selected = selected,
                        onSelected = { selected = it }
                    )
                }
            }
        }

        composeRule.onNodeWithText("PLAYER").assertIsSelected()

        listOf(
            StudioSection.SOUND,
            StudioSection.FREE,
            StudioSection.OS_ULTRA,
            StudioSection.TOOLS,
            StudioSection.PLAYER
        ).forEach { section ->
            composeRule.onNodeWithText(section.label).performClick()
            composeRule.onNodeWithText(section.label).assertIsSelected()
        }

        composeRule.onNodeWithText("SOUND").assertIsNotSelected()
        composeRule.onNodeWithText("FREE").assertIsNotSelected()
        composeRule.onNodeWithText("OS ULTRA").assertIsNotSelected()
    }
}

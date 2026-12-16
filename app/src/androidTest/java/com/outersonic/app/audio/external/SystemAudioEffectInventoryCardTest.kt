package com.outersonic.app.audio.external

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SystemAudioEffectInventoryCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun advertisedDescriptorIsNotPresentedAsActiveCrossAppProcessing() {
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.fromDescriptors(
                        listOf(descriptor(PlatformAudioEffectType.EQUALIZER))
                    ),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("INSERT EQUALIZER ADVERTISED").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Read-only check: a descriptor does not prove that Outer Sonic can attach to another app's audio session or process Spotify, YouTube, or other third-party playback. Cross-app DSP is not active."
        ).assertIsDisplayed()
    }

    @Test
    fun displaysReportedEffectNameTypeConnectionModeAndImplementor() {
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.fromDescriptors(
                        listOf(
                            PlatformAudioEffectDescriptor(
                                type = PlatformAudioEffectType.EQUALIZER,
                                typeUuid = "test-type-uuid",
                                implementationUuid = "test-implementation-uuid",
                                connectionMode = PlatformAudioEffectConnectionMode.INSERT,
                                name = "Reference Equalizer",
                                implementor = "Reference Audio"
                            )
                        )
                    ),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("Reference Equalizer").assertIsDisplayed()
        composeRule.onNodeWithText("Equalizer · Insert · Reference Audio").assertIsDisplayed()
    }

    @Test
    fun displaysAdditionalStandardAndroidEffectCategories() {
        val types = listOf(
            PlatformAudioEffectType.ACOUSTIC_ECHO_CANCELLER,
            PlatformAudioEffectType.AUTOMATIC_GAIN_CONTROL,
            PlatformAudioEffectType.ENVIRONMENTAL_REVERB,
            PlatformAudioEffectType.NOISE_SUPPRESSOR,
            PlatformAudioEffectType.PRESET_REVERB,
            PlatformAudioEffectType.HAPTIC_GENERATOR
        )
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.fromDescriptors(
                        types.mapIndexed { index, type ->
                            PlatformAudioEffectDescriptor(
                                type = type,
                                typeUuid = "type-$index",
                                implementationUuid = "implementation-$index",
                                connectionMode = PlatformAudioEffectConnectionMode.INSERT,
                                name = "Effect $index",
                                implementor = "Test vendor"
                            )
                        }
                    ),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        listOf(
            "Acoustic Echo Canceller · Insert · Test vendor",
            "Automatic Gain Control · Insert · Test vendor",
            "Environmental Reverb · Insert · Test vendor",
            "Noise Suppressor · Insert · Test vendor",
            "Preset Reverb · Insert · Test vendor",
            "Haptic Generator · Insert · Test vendor"
        ).forEach { label ->
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
    }

    @Test
    fun displaysKnownPreAndPostProcessingConnectionModes() {
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.fromDescriptors(
                        listOf(
                            descriptor(
                                PlatformAudioEffectType.EQUALIZER,
                                mode = PlatformAudioEffectConnectionMode.POST_PROCESSING
                            ),
                            descriptor(
                                PlatformAudioEffectType.BASS_BOOST,
                                mode = PlatformAudioEffectConnectionMode.PRE_PROCESSING
                            )
                        ),
                    ),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("Equalizer · Post Processing · Test vendor").assertIsDisplayed()
        composeRule.onNodeWithText("Bass Boost · Pre Processing · Test vendor").assertIsDisplayed()
    }

    @Test
    fun capsVisibleDescriptorsAndReportsTheRemainingCount() {
        val descriptors = (1..7).map { index ->
            PlatformAudioEffectDescriptor(
                type = PlatformAudioEffectType.EQUALIZER,
                typeUuid = "test-type-$index",
                implementationUuid = "test-implementation-$index",
                connectionMode = PlatformAudioEffectConnectionMode.INSERT,
                name = "Effect $index",
                implementor = "Test vendor"
            )
        }
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.fromDescriptors(descriptors),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("Effect 1").assertIsDisplayed()
        composeRule.onNodeWithText("Effect 6").assertIsDisplayed()
        assertEquals(
            "The seventh descriptor must be omitted from the visible list.",
            0,
            composeRule.onAllNodesWithText("Effect 7").fetchSemanticsNodes().size
        )
        composeRule.onNodeWithText("And 1 more effect descriptor(s).").assertIsDisplayed()
    }

    @Test
    fun showsNotCheckedStateBeforeTheFirstInventoryQuery() {
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = null,
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("NOT CHECKED").assertIsDisplayed()
    }

    @Test
    fun showsUnavailableStateWhenAndroidQueryCannotBeRead() {
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.unavailable("SecurityException"),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("UNAVAILABLE").assertIsDisplayed()
    }

    @Test
    fun showsEmptyStateWhenAndroidReportsNoEffectDescriptors() {
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.fromDescriptors(emptyList()),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("NO EFFECTS REPORTED").assertIsDisplayed()
    }

    @Test
    fun showsNoInsertEqualizerWhenOnlyOtherEffectsAreAdvertised() {
        composeRule.setContent {
            MaterialTheme {
                SystemAudioEffectInventoryCard(
                    inventory = SystemAudioEffectInventory.fromDescriptors(
                        listOf(descriptor(PlatformAudioEffectType.BASS_BOOST))
                    ),
                    isRefreshing = false,
                    onRefresh = {}
                )
            }
        }

        composeRule.onNodeWithText("NO INSERT EQUALIZER FOUND").assertIsDisplayed()
    }

    private fun descriptor(
        type: PlatformAudioEffectType,
        mode: PlatformAudioEffectConnectionMode = PlatformAudioEffectConnectionMode.INSERT
    ) = PlatformAudioEffectDescriptor(
        type = type,
        typeUuid = "test-type-uuid",
        implementationUuid = "test-implementation-uuid",
        connectionMode = mode,
        name = "Test effect",
        implementor = "Test vendor"
    )
}

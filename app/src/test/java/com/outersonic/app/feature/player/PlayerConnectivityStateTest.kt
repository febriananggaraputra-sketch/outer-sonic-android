package com.outersonic.app.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerConnectivityStateTest {

    @Test
    fun missingActiveNetworkIsOffline() {
        assertEquals(
            PlayerConnectivityState.OFFLINE,
            classifyPlayerConnectivity(
                hasActiveNetwork = false,
                hasInternetCapability = true,
                isValidated = true
            )
        )
    }

    @Test
    fun missingCapabilitiesWhileNetworkIsPresentIsChecking() {
        assertEquals(
            PlayerConnectivityState.CHECKING,
            classifyPlayerConnectivity(
                hasActiveNetwork = true,
                hasInternetCapability = null,
                isValidated = null
            )
        )
    }

    @Test
    fun internetCapabilityWithoutValidationIsLimited() {
        assertEquals(
            PlayerConnectivityState.LIMITED,
            classifyPlayerConnectivity(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                isValidated = false
            )
        )
    }

    @Test
    fun networkWithoutInternetCapabilityIsLimited() {
        assertEquals(
            PlayerConnectivityState.LIMITED,
            classifyPlayerConnectivity(
                hasActiveNetwork = true,
                hasInternetCapability = false,
                isValidated = false
            )
        )
    }

    @Test
    fun onlyValidatedInternetOnActiveNetworkIsOnline() {
        assertEquals(
            PlayerConnectivityState.ONLINE,
            classifyPlayerConnectivity(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                isValidated = true
            )
        )
    }

    @Test
    fun validatedCapabilityWithoutInternetCapabilityIsNotOnline() {
        assertEquals(
            PlayerConnectivityState.LIMITED,
            classifyPlayerConnectivity(
                hasActiveNetwork = true,
                hasInternetCapability = false,
                isValidated = true
            )
        )
    }

    @Test
    fun networkConnectionFailureUsesRecoverableMessage() {
        val message = describePlayerPlaybackError("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED")

        org.junit.Assert.assertTrue(message.contains("Check your internet connection and retry"))
        org.junit.Assert.assertTrue(message.contains("On-device files and local presets remain available"))
    }

    @Test
    fun networkConnectionFailureAndTimeoutAreRetryable() {
        assertEquals(true, isRetryablePlayerNetworkError("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"))
        assertEquals(true, isRetryablePlayerNetworkError("ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT"))
    }

    @Test
    fun unrelatedPlaybackErrorsAreNotRetryable() {
        assertEquals(false, isRetryablePlayerNetworkError("ERROR_CODE_IO_FILE_NOT_FOUND"))
        assertEquals(false, isRetryablePlayerNetworkError("ERROR_CODE_IO_BAD_HTTP_STATUS"))
    }

    @Test
    fun unrelatedPlaybackErrorsKeepTheirOriginalCode() {
        assertEquals(
            "ERROR_CODE_IO_FILE_NOT_FOUND",
            describePlayerPlaybackError("ERROR_CODE_IO_FILE_NOT_FOUND")
        )
    }
}

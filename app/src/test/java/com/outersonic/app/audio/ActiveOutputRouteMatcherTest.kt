package com.outersonic.app.audio

import com.outersonic.app.device.OutputDevice
import com.outersonic.app.device.OutputDeviceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActiveOutputRouteMatcherTest {
    @Test
    fun matchesSingleRoutedOutputToAvailableInventory() {
        val routed = output(90, "AirPods Pro", OutputDeviceKind.BLUETOOTH)
        val available = output(12, "AirPods Pro", OutputDeviceKind.BLUETOOTH)
        assertEquals(available, ActiveOutputRouteMatcher.uniqueAvailableMatch(listOf(routed), listOf(available)))
    }

    @Test
    fun ignoresAndroidDeviceIdWhenMatchingRoute() {
        val routed = output(101, "USB DAC", OutputDeviceKind.USB_AUDIO)
        val available = output(5, "USB DAC", OutputDeviceKind.USB_AUDIO)
        assertEquals(available, ActiveOutputRouteMatcher.uniqueAvailableMatch(listOf(routed), listOf(available)))
    }

    @Test
    fun doesNotGuessWhenRouteContainsMultipleDevices() {
        val routed = listOf(
            output(1, "USB DAC", OutputDeviceKind.USB_AUDIO),
            output(2, "Bluetooth Speaker", OutputDeviceKind.BLUETOOTH)
        )
        assertNull(ActiveOutputRouteMatcher.uniqueAvailableMatch(routed, routed))
    }

    @Test
    fun doesNotGuessWhenAvailableInventoryHasDuplicateMatch() {
        val routed = output(90, "AirPods Pro", OutputDeviceKind.BLUETOOTH)
        val first = output(12, "AirPods Pro", OutputDeviceKind.BLUETOOTH)
        val second = output(13, "AirPods Pro", OutputDeviceKind.BLUETOOTH)
        assertNull(ActiveOutputRouteMatcher.uniqueAvailableMatch(listOf(routed), listOf(first, second)))
    }

    @Test
    fun returnsNullWhenNoAvailableOutputMatches() {
        val routed = output(90, "AirPods Pro", OutputDeviceKind.BLUETOOTH)
        val other = output(12, "USB DAC", OutputDeviceKind.USB_AUDIO)
        assertNull(ActiveOutputRouteMatcher.uniqueAvailableMatch(listOf(routed), listOf(other)))
    }

    private fun output(id: Int, name: String, kind: OutputDeviceKind) = OutputDevice(
        id = id,
        name = name,
        kind = kind,
        androidType = id
    )
}

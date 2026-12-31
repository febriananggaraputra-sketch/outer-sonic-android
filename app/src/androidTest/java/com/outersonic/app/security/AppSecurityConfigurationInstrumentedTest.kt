package com.outersonic.app.security

import android.Manifest
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.MainActivity
import com.outersonic.app.audio.external.ExternalAudioEffectService
import com.outersonic.app.audio.external.OuterSonicMediaNotificationListenerService
import com.outersonic.app.player.OuterSonicPlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.v1.XmlPullParser

class AppSecurityConfigurationInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val packageManager = context.packageManager

    @Test
    fun appDeclaresScopedBackupAndNetworkPolicies() {
        val applicationInfo = packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA
        )

        assertTrue(
            "Backup remains enabled only with explicit allowlist resources",
            applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0
        )
        assertNotEquals("Legacy backup rules must be explicit", 0, applicationInfo.fullBackupContent)
        assertNotEquals("Network security config must be explicit", 0, applicationInfo.networkSecurityConfigRes)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertNotEquals("Android 12+ extraction rules must be explicit", 0, applicationInfo.dataExtractionRules)
        }

        val expected = setOf(
            "outer_sonic_playback_settings.xml",
            "outer_sonic_personal_presets.xml",
            "outer_sonic_device_audio_profiles.xml",
            "outer_sonic_first_run_guide.xml"
        )
        val legacyRules = readBackupEntries(com.outersonic.app.R.xml.backup_rules)
        assertEquals(expected, legacyRules.filter { it.kind == "include" }.map { it.path }.toSet())
        assertTrue(legacyRules.all { it.domain == "sharedpref" && it.kind == "include" })

        val extractionRules = readBackupEntries(com.outersonic.app.R.xml.data_extraction_rules)
        assertEquals(setOf("cloud-backup", "device-transfer"), extractionRules.map { it.section }.toSet())
        extractionRules.groupBy { it.section }.values.forEach { entries ->
            assertEquals(expected, entries.filter { it.kind == "include" }.map { it.path }.toSet())
            assertTrue(entries.all { it.domain == "sharedpref" && it.kind == "include" })
        }
    }

    @Test
    fun debugNetworkPolicyDeniesCleartextExceptLocalLoopback() {
        val parser = context.resources.getXml(com.outersonic.app.R.xml.network_security_config)
        var baseConfigDeniesCleartext = false
        val cleartextDomains = mutableListOf<String>()
        var currentDomainAllowsCleartext = false

        try {
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "base-config" -> {
                            baseConfigDeniesCleartext = !parser.getAttributeBooleanValue(
                                null,
                                "cleartextTrafficPermitted",
                                true
                            )
                        }
                        "domain-config" -> {
                            currentDomainAllowsCleartext = parser.getAttributeBooleanValue(
                                null,
                                "cleartextTrafficPermitted",
                                false
                            )
                        }
                        "domain" -> {
                            val domain = parser.nextText()
                            if (currentDomainAllowsCleartext) cleartextDomains += domain
                        }
                    }
                }
                parser.next()
            }
        } finally {
            parser.close()
        }

        assertTrue("Base policy must deny cleartext", baseConfigDeniesCleartext)
        assertEquals("Only emulator/local loopback may use cleartext in debug", listOf("127.0.0.1"), cleartextDomains)
    }

    @Test
    fun exportedComponentsAreLimitedToRequiredPlatformContracts() {
        val externalAudioService = packageManager.getServiceInfo(
            ComponentName(context, ExternalAudioEffectService::class.java),
            PackageManager.GET_META_DATA
        )
        assertFalse("External Audio control service must stay private", externalAudioService.exported)

        val playbackService = packageManager.getServiceInfo(
            ComponentName(context, OuterSonicPlaybackService::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue("MediaSessionService must remain discoverable by Android controllers", playbackService.exported)

        val mediaListener = packageManager.getServiceInfo(
            ComponentName(context, OuterSonicMediaNotificationListenerService::class.java),
            PackageManager.GET_META_DATA
        )
        assertEquals(
            Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE,
            mediaListener.permission
        )
        assertTrue(mediaListener.exported)

        val activity = packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue("Only the launcher activity is intentionally exported", activity.exported)
    }
}

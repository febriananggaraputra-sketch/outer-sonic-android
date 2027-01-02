package com.outersonic.app.security

import android.Manifest
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.security.NetworkSecurityPolicy
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.MainActivity
import com.outersonic.app.audio.external.ExternalAudioEffectService
import com.outersonic.app.audio.external.OuterSonicMediaNotificationListenerService
import com.outersonic.app.audio.external.debug.AudioEffectControlSessionProbeReceiver
import com.outersonic.app.audio.external.debug.AudioEffectForwardingTestSenderService
import com.outersonic.app.player.OuterSonicPlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.v1.XmlPullParser

class AppSecurityConfigurationInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val packageManager = context.packageManager

    private data class BackupEntry(
        val section: String?,
        val kind: String,
        val domain: String?,
        val path: String?
    )

    @Test
    fun appDeclaresScopedBackupAndNetworkPolicies() {
        val applicationInfo = packageManager.getApplicationInfo(context.packageName, 0)

        assertTrue(
            "Backup is enabled only with explicit allowlist resources",
            applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0
        )

        val expected = setOf(
            "outer_sonic_playback_settings.xml",
            "outer_sonic_personal_presets.xml",
            "outer_sonic_device_audio_profiles.xml",
            "outer_sonic_first_run_guide.xml"
        )
        val legacyRules = readBackupEntries(com.outersonic.app.R.xml.backup_rules)
        assertEquals(expected, legacyRules.filter { it.kind == "include" }.mapNotNull { it.path }.toSet())
        assertTrue(legacyRules.all { it.domain == "sharedpref" && it.kind == "include" })

        val extractionRules = readBackupEntries(com.outersonic.app.R.xml.data_extraction_rules)
        assertEquals(
            setOf("cloud-backup", "device-transfer"),
            extractionRules.mapNotNull { it.section }.toSet()
        )
        extractionRules.groupBy { it.section }.values.forEach { entries ->
            assertEquals(expected, entries.filter { it.kind == "include" }.mapNotNull { it.path }.toSet())
            assertTrue(entries.all { it.domain == "sharedpref" && it.kind == "include" })
        }

        // Force resource resolution here so missing or renamed policy files fail the test.
        context.resources.getXml(com.outersonic.app.R.xml.network_security_config).use { parser ->
            assertEquals(XmlPullParser.START_DOCUMENT, parser.eventType)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.resources.getXml(com.outersonic.app.R.xml.data_extraction_rules).use { parser ->
                assertEquals(XmlPullParser.START_DOCUMENT, parser.eventType)
            }
        }
    }

    @Test
    fun debugNetworkPolicyDeniesCleartextExceptLocalLoopback() {
        val parser = context.resources.getXml(com.outersonic.app.R.xml.network_security_config)
        val cleartextDomains = mutableListOf<String>()
        val domainConfigAllowances = mutableListOf<Boolean>()
        var baseConfigDeniesCleartext = false

        try {
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "base-config" -> {
                            baseConfigDeniesCleartext = !parser.getAttributeBooleanValue(
                                null,
                                "cleartextTrafficPermitted",
                                true
                            )
                        }
                        "domain-config" -> {
                            domainConfigAllowances += parser.getAttributeBooleanValue(
                                null,
                                "cleartextTrafficPermitted",
                                false
                            )
                        }
                        "domain" -> {
                            val domain = parser.nextText()
                            if (domainConfigAllowances.lastOrNull() == true) {
                                cleartextDomains += domain
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "domain-config" && domainConfigAllowances.isNotEmpty()) {
                            domainConfigAllowances.removeAt(domainConfigAllowances.lastIndex)
                        }
                    }
                }
                parser.next()
            }
        } finally {
            parser.close()
        }

        assertTrue("Base policy must deny cleartext", baseConfigDeniesCleartext)
        assertEquals(
            "Only emulator/local loopback may use cleartext in debug",
            listOf("127.0.0.1"),
            cleartextDomains
        )

        // Check Android's effective runtime policy, not only the XML text.
        val effectivePolicy = NetworkSecurityPolicy.getInstance()
        assertFalse(effectivePolicy.isCleartextTrafficPermitted())
        assertFalse(effectivePolicy.isCleartextTrafficPermitted("example.com"))
        assertTrue(effectivePolicy.isCleartextTrafficPermitted("127.0.0.1"))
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
        assertTrue("Launcher activity must be exported", activity.exported)
    }

    @Test
    fun debugOnlyDiagnosticsAreDisabledProtectedAndIsolated() {
        val probeReceiver = packageManager.getReceiverInfo(
            ComponentName(context, AudioEffectControlSessionProbeReceiver::class.java),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
        assertFalse("Diagnostic receiver must be disabled by default", probeReceiver.enabled)
        assertTrue("Diagnostic receiver must be protected from unprivileged senders", probeReceiver.exported)
        assertEquals(
            "android.permission.MODIFY_DEFAULT_AUDIO_EFFECTS",
            probeReceiver.permission
        )

        val isolatedSender = packageManager.getServiceInfo(
            ComponentName(context, AudioEffectForwardingTestSenderService::class.java),
            PackageManager.GET_META_DATA
        )
        assertFalse("Test sender service must not be exported", isolatedSender.exported)
        assertTrue(
            "Test sender must run in an isolated UID",
            isolatedSender.flags and ServiceInfo.FLAG_ISOLATED_PROCESS != 0
        )
    }

    @Test
    fun appDoesNotRequestUnnecessaryBroadOrAudioCapturePermissions() {
        val packageInfo = packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = packageInfo.requestedPermissions?.toSet().orEmpty()

        assertFalse(Manifest.permission.RECORD_AUDIO in requested)
        assertFalse(Manifest.permission.QUERY_ALL_PACKAGES in requested)
        assertFalse(Manifest.permission.MANAGE_EXTERNAL_STORAGE in requested)
    }

    @Test
    fun externalAudioSpecialUseManifestContractIsPresentOnAndroid14Plus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return

        val component = ComponentName(context, ExternalAudioEffectService::class.java)
        val packageInfo = packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requestedPermissions = packageInfo.requestedPermissions.orEmpty().toSet()

        assertTrue(
            "External Audio specialUse permission must be present in the merged APK manifest",
            Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE in requestedPermissions
        )

        val serviceInfo = packageManager.getServiceInfo(
            component,
            PackageManager.GET_META_DATA
        )
        assertFalse("External Audio service must remain private", serviceInfo.exported)
        assertEquals(
            "External Audio must declare only its reviewed specialUse FGS type",
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            serviceInfo.foregroundServiceType
        )

        val subtype = packageManager.getProperty(
            "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE",
            component
        ).getString()
        assertEquals(
            "Manifest subtype must describe the actual user-enabled external EQ controls",
            "Maintains the user's explicitly enabled Android external output equalizer and notification-shade controls; it does not capture or play third-party media.",
            subtype
        )
    }

    private fun readBackupEntries(resourceId: Int): List<BackupEntry> {
        val parser = context.resources.getXml(resourceId)
        val entries = mutableListOf<BackupEntry>()
        var activeSection: String? = null

        try {
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "cloud-backup", "device-transfer" -> activeSection = parser.name
                        "include", "exclude" -> entries += BackupEntry(
                            section = activeSection,
                            kind = parser.name,
                            domain = parser.getAttributeValue(null, "domain"),
                            path = parser.getAttributeValue(null, "path")
                        )
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "cloud-backup" || parser.name == "device-transfer") {
                            activeSection = null
                        }
                    }
                }
                eventType = parser.next()
            }
        } finally {
            parser.close()
        }

        return entries
    }
}

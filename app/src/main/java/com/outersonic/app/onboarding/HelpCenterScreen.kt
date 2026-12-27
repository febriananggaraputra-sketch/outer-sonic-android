package com.outersonic.app.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicGlassPanel
import com.outersonic.app.ui.theme.SonicSectionCaption

private data class HelpCenterArticle(
    val section: String,
    val title: String,
    val body: String,
    val keywords: String = ""
)

private val helpCenterArticles = listOf(
    HelpCenterArticle("GETTING STARTED", "First-launch setup",
        "The guided setup introduces the app, output selection, External Audio controls, Internal Player, EQ, presets, OS ULTRA, AI Pickup and media detection. Skip it at any time and replay it from More.",
        "tour onboarding guide welcome"),
    HelpCenterArticle("GETTING STARTED", "Device Center and output routes",
        "Device Center lists endpoints reported by Android. A connected or available endpoint does not prove it is the active route. Check the Internal Player route during playback and do not treat device naming as measured calibration.",
        "speaker bluetooth usb headphones route"),
    HelpCenterArticle("INTERNAL PLAYER", "The supported DSP path",
        "The full supported DSP chain runs inside Outer Sonic's Internal Player for supported PCM16 playback. Graphic EQ, Parametric EQ, tone controls and OS ULTRA are applied to this in-app signal. Unsupported formats and external app paths are not guaranteed.",
        "pcm16 audio playback media3 equalizer"),
    HelpCenterArticle("INTERNAL PLAYER", "Background playback",
        "Media3 can keep eligible Internal Player playback active when the app is minimized or the screen is locked. Android battery rules, output changes and device firmware can still affect playback.",
        "lock screen notification background"),
    HelpCenterArticle("EQ AND PRESETS", "Graphic EQ and Parametric EQ",
        "Use Graphic EQ for the built-in frequency bands and Parametric EQ for focused frequency, Q and gain adjustments. Make small changes, compare at matched loudness and reduce preamp or boosts when distortion appears.",
        "bands filters gain bass treble vocals preamp headroom"),
    HelpCenterArticle("EQ AND PRESETS", "Choosing presets",
        "Presets are starting points, not universal calibration. Select a collection that fits the content, then adjust for the actual output and recording. Manual boosts can reduce headroom and may increase listening fatigue.",
        "music movie film video karaoke podcast gaming custom"),
    HelpCenterArticle("OS ULTRA", "OS ULTRA v1 scope",
        "OS ULTRA v1 uses conservative stereo widening and a short side reflection in the Internal Player. It is not HRTF, Dolby Atmos or discrete multichannel surround. External output EQ maps tonal response to native EQ bands only; spatial widening and reflection stay in Internal Player.",
        "spatial surround stereo widening reflection dolby"),
    HelpCenterArticle("AI PICKUP", "Device-aware recommendations",
        "AI Pickup starts from Android's available-output inventory. While the Internal Player is playing, Outer Sonic can match a single reported AudioTrack route to exactly one inventory item and select it as the recommendation target. The profile itself is chosen from Android-reported output type and Bluetooth product name—not audio-signal analysis or acoustic measurement. Recommendations are conservative starting points and are never auto-applied; review before applying. They are not calibration for a specific model.",
        "headphone airpods speaker calibration measured profile"),
    HelpCenterArticle("MEDIA DETECTION AND PERMISSIONS", "Notification Access is optional",
        "When enabled, Notification Access reads public media-session app identity and playback state. Outer Sonic does not read notification text, track titles or artists. Media detection is metadata only and does not prove that a third-party audio signal is processed.",
        "spotify youtube media session listener privacy"),
    HelpCenterArticle("MEDIA DETECTION AND PERMISSIONS", "Internal Player does not need Notification Access",
        "Notification Access is only used for optional external media-session detection. Internal Player playback and its supported PCM16 DSP path do not depend on this access. You can use the Internal Player without enabling it.",
        "permission optional privacy media listener"),
    HelpCenterArticle("MEDIA DETECTION AND PERMISSIONS", "Android notification permission",
        "On Android 13 and later, POST_NOTIFICATIONS is not required to launch a foreground service. If the permission is denied, non-exempt notifications—including Outer Sonic's External Audio foreground-service notification and its available notification actions—are hidden from the notification drawer, while the running service remains visible in Task Manager. Media-session notifications used by Internal Player playback are exempt from this permission change. Notification surfaces and behavior vary by Android version.",
        "POST_NOTIFICATIONS android 13 service foreground"),
    HelpCenterArticle("TROUBLESHOOTING", "No sound from Internal Player",
        "Confirm that a track is selected and playing, check the device media volume and the route shown by the player, then try another supported PCM16 source. If needed, disable processing or reset EQ to a neutral starting point to isolate the source from the sound settings.",
        "silent audio no playback output route"),
    HelpCenterArticle("TROUBLESHOOTING", "Distortion, harshness or excessive bass",
        "Reduce positive EQ boosts and tone enhancement, lower the preamp, and compare with EQ bypassed at matched loudness. Try a more balanced preset and a comfortable listening level. If the source itself is clipped, EQ cannot restore the lost waveform.",
        "clipping fatigue harsh loud distorted bass"),
    HelpCenterArticle("TROUBLESHOOTING", "External EQ does not affect another app",
        "External EQ is experimental and device-dependent. Check its native status and Bypass state, but remember that a detected media session or acquired effect control is not proof of an audible processing path. Use Internal Player when you need the supported DSP route.",
        "spotify youtube global effect bypass not working"),
    HelpCenterArticle("GLOSSARY", "DSP",
        "Digital signal processing: operations such as equalization and stereo processing applied to digital audio samples.",
        "digital signal processing"),
    HelpCenterArticle("GLOSSARY", "PCM16",
        "Signed 16-bit pulse-code modulation audio samples. Outer Sonic's fully supported in-app DSP path currently targets supported PCM16 playback.",
        "pulse code modulation bit depth"),
    HelpCenterArticle("GLOSSARY", "Audio session",
        "An Android audio-session identifier associated with an audio playback path. Seeing an app or session does not prove that Outer Sonic controls or audibly processes that signal.",
        "session id media metadata"),
    HelpCenterArticle("GLOSSARY", "Headroom",
        "The margin between the current signal level and digital full scale. EQ boosts can consume headroom; reducing preamp can help prevent clipping.",
        "preamp clipping true peak gain"),
    HelpCenterArticle("GLOSSARY", "Bypass",
        "A control that temporarily skips an effect while leaving the surrounding playback or service state intact. Turn Off is different: it stops the External Audio service.",
        "resume disable switch off")
)

@Composable
fun HelpCenterScreen(
    onReplayGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable { mutableStateOf("") }
    val normalizedQuery = query.trim().lowercase()
    val filteredArticles = remember(normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            helpCenterArticles
        } else {
            helpCenterArticles.filter { article ->
                listOf(article.section, article.title, article.body, article.keywords)
                    .any { it.lowercase().contains(normalizedQuery) }
            }
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SonicGlassPanel {
            SonicSectionCaption("START HERE")
            Text(
                "Find a guide or search for a control, permission or audio term.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = onReplayGuide,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Replay guided setup", fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search Help Center") },
                placeholder = { Text("Search guides, settings and terms") }
            )
        }

        if (filteredArticles.isEmpty()) {
            SonicGlassPanel {
                Text(
                    "No matching guidance found. Try a broader search term.",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            filteredArticles.groupBy { it.section }.forEach { (section, articles) ->
                SonicSectionCaption(section)
                articles.forEach { article ->
                    SonicGlassPanel {
                        Text(
                            article.title,
                            color = SonicColors.textPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            article.body,
                            color = SonicColors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        Text(
            "Guidance describes the current implementation. Device-specific audio behavior still needs validation on the actual output and hardware.",
            modifier = Modifier.padding(bottom = 8.dp),
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

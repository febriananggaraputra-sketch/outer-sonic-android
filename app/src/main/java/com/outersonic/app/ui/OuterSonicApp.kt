package com.outersonic.app.ui

import androidx.media3.common.util.UnstableApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.outersonic.app.R
import com.outersonic.app.BuildConfig
import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.account.OwnerTeamPermission
import com.outersonic.app.account.OwnerTeamRole
import com.outersonic.app.audio.external.ExternalAudioAccess
import com.outersonic.app.audio.external.ExternalAudioCompatibilityStatusCard
import com.outersonic.app.audio.external.SystemAudioEffectInventory
import com.outersonic.app.audio.external.SystemAudioEffectInventoryCard
import com.outersonic.app.audio.external.SystemAudioEffectInventoryReader
import com.outersonic.app.device.AndroidOutputDeviceReader
import com.outersonic.app.device.OutputDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.outersonic.app.feature.player.InternalPlayerScreen
import com.outersonic.app.feature.player.StudioSection
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicAnimatedSpectrum
import com.outersonic.app.ui.theme.SonicFuturisticBackdrop
import com.outersonic.app.ui.theme.SonicGlassPanel
import com.outersonic.app.ui.theme.SonicSectionCaption
import com.outersonic.app.onboarding.FIRST_RUN_GUIDE_STEP_COUNT
import com.outersonic.app.onboarding.FirstRunGuideDialog
import com.outersonic.app.onboarding.FirstRunGuidePreferences
import com.outersonic.app.onboarding.HelpCenterScreen

private enum class AppTab {
    HOME,
    PLAYER,
    PRESETS,
    DEVICES,
    MORE
}

private enum class MorePage {
    MENU,
    ACCOUNT,
    OWNER,
    OWNER_TEAM,
    SETTINGS,
    CHANGELOG,
    HELP,
    ABOUT
}

@UnstableApi
@Composable
fun OuterSonicApp() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val firstRunGuidePreferences = remember(appContext) {
        FirstRunGuidePreferences(appContext)
    }
    var showFirstRunGuide by rememberSaveable {
        mutableStateOf(!firstRunGuidePreferences.isComplete())
    }
    var firstRunGuideStep by rememberSaveable { mutableStateOf(0) }
    fun completeFirstRunGuide() {
        firstRunGuidePreferences.setCompleted(true)
        showFirstRunGuide = false
        firstRunGuideStep = 0
    }
    val deviceReader = remember(context) { AndroidOutputDeviceReader(context) }
    val systemEffectInventoryReader = remember(context) {
        SystemAudioEffectInventoryReader()
    }
    val coroutineScope = rememberCoroutineScope()

    var outputs by remember(deviceReader) {
        mutableStateOf(deviceReader.readAvailableOutputs())
    }
    var systemEffectInventory by remember {
        mutableStateOf<SystemAudioEffectInventory?>(null)
    }
    var isRefreshingSystemEffectInventory by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(AppTab.HOME) }
    var selectedStudioSection by remember { mutableStateOf(StudioSection.PLAYER) }
    var selectedMorePage by remember { mutableStateOf(MorePage.MENU) }
    // Billing is not wired yet. Only a future verified Play Billing provider
    // may replace this FREE snapshot; no local QA switch grants entitlement.
    val membershipStatus = remember { PremiumMembershipStatus.FREE }

    fun refreshOutputs() {
        outputs = deviceReader.readAvailableOutputs()
    }

    fun refreshSystemEffectInventory() {
        if (isRefreshingSystemEffectInventory) return
        coroutineScope.launch {
            isRefreshingSystemEffectInventory = true
            try {
                systemEffectInventory = withContext(Dispatchers.IO) {
                    systemEffectInventoryReader.read()
                }
            } finally {
                isRefreshingSystemEffectInventory = false
            }
        }
    }

    DisposableEffect(deviceReader) {
        val observation = deviceReader.observeAvailableOutputs { latestOutputs ->
            outputs = latestOutputs
        }
        onDispose { observation.close() }
    }

    Box(Modifier.fillMaxSize()) {
        SonicFuturisticBackdrop()
        Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            OuterSonicBottomBar(
                selectedTab = selectedTab,
                onSelect = { tab ->
                    selectedTab = tab
                    if (tab == AppTab.DEVICES) {
                        refreshOutputs()
                        refreshSystemEffectInventory()
                    }
                    if (tab == AppTab.MORE) selectedMorePage = MorePage.MENU
                }
            )
        }
    ) { innerPadding ->
        when (selectedTab) {
            AppTab.HOME -> HomeScreen(
                membershipStatus = membershipStatus,
                isDevelopmentBuild = BuildConfig.DEBUG,
                onOpenStudio = { section ->
                    selectedStudioSection = section
                    selectedTab = AppTab.PLAYER
                },
                onOpenPresets = { selectedTab = AppTab.PRESETS },
                onOpenDevices = {
                    refreshOutputs()
                    refreshSystemEffectInventory()
                    selectedTab = AppTab.DEVICES
                },
                onOpenMediaSettings = {
                    runCatching {
                        context.startActivity(ExternalAudioAccess.notificationListenerSettingsIntent())
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            AppTab.PLAYER -> InternalPlayerScreen(
                outputs = outputs,
                onRefreshOutputs = ::refreshOutputs,
                selectedSection = selectedStudioSection,
                onSelectedSectionChange = { selectedStudioSection = it },
                membershipStatus = membershipStatus,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            AppTab.PRESETS -> InternalPlayerScreen(
                outputs = outputs,
                onRefreshOutputs = ::refreshOutputs,
                selectedSection = StudioSection.FREE,
                onSelectedSectionChange = {},
                membershipStatus = membershipStatus,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                showSectionNavigation = false
            )

            AppTab.DEVICES -> DeviceCenterScreen(
                outputs = outputs,
                onRefresh = ::refreshOutputs,
                systemEffectInventory = systemEffectInventory,
                isRefreshingSystemEffectInventory = isRefreshingSystemEffectInventory,
                onRefreshSystemEffectInventory = ::refreshSystemEffectInventory,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            AppTab.MORE -> MoreScreen(
                page = selectedMorePage,
                membershipStatus = membershipStatus,
                onNavigate = { selectedMorePage = it },
                onReplayGuide = {
                    firstRunGuideStep = 0
                    showFirstRunGuide = true
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
        }
        if (showFirstRunGuide) {
            FirstRunGuideDialog(
                stepIndex = firstRunGuideStep,
                onBack = { firstRunGuideStep = (firstRunGuideStep - 1).coerceAtLeast(0) },
                onNext = {
                    firstRunGuideStep = (firstRunGuideStep + 1).coerceAtMost(FIRST_RUN_GUIDE_STEP_COUNT - 1)
                },
                onSkip = ::completeFirstRunGuide,
                onFinish = ::completeFirstRunGuide
            )
        }
    }
}

@Composable
private fun HomeScreen(
    membershipStatus: PremiumMembershipStatus,
    isDevelopmentBuild: Boolean,
    onOpenStudio: (StudioSection) -> Unit,
    onOpenPresets: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenMediaSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        BrandHeader()
        ExternalAudioControlCard(
            membershipStatus = membershipStatus,
            isDevelopmentBuild = isDevelopmentBuild,
            compact = true
        )

        SectionHeading("QUICK ACCESS")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioQuickLinkCard(
                title = "Internal Player",
                subtitle = "Audio · Video · Stream",
                marker = "PLAY",
                modifier = Modifier.weight(1f),
                compact = true,
                onClick = { onOpenStudio(StudioSection.PLAYER) }
            )
            StudioQuickLinkCard(
                title = "Equalizer",
                subtitle = "Graphic EQ · PEQ",
                marker = "EQ",
                modifier = Modifier.weight(1f),
                compact = true,
                onClick = { onOpenStudio(StudioSection.SOUND) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioQuickLinkCard(
                title = "Free Presets",
                subtitle = "Ready sound profiles",
                marker = "FREE",
                modifier = Modifier.weight(1f),
                compact = true,
                onClick = onOpenPresets
            )
            StudioQuickLinkCard(
                title = "OS ULTRA",
                subtitle = "Flagship member sound space",
                marker = "OS",
                modifier = Modifier.weight(1f),
                compact = true,
                onClick = { onOpenStudio(StudioSection.OS_ULTRA) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioQuickLinkCard(
                title = "AI Pickup",
                subtitle = "Device profile",
                marker = "AI",
                modifier = Modifier.weight(1f),
                compact = true,
                onClick = { onOpenStudio(StudioSection.TOOLS) }
            )
            StudioQuickLinkCard(
                title = "Device Center",
                subtitle = "Audio outputs and status",
                marker = "DEV",
                modifier = Modifier.weight(1f),
                compact = true,
                onClick = onOpenDevices
            )
        }

        ExternalMediaSessionStatusCard(
            onOpenSettings = onOpenMediaSettings,
            compact = true
        )

        SonicGlassPanel(modifier = Modifier.fillMaxWidth()) {
            SonicSectionCaption("ABOUT OUTER SONIC")
            Text(
                "Balanced sound control, device-aware profiles, and stereo enhancement.",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "The full supported PCM16 DSP chain runs inside the Internal Player. External output EQ remains experimental and device-dependent; media-session detection does not prove that audio is processed.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
@Composable
private fun MoreScreen(
    page: MorePage,
    membershipStatus: PremiumMembershipStatus,
    onNavigate: (MorePage) -> Unit,
    onReplayGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pageTitle = when (page) {
        MorePage.MENU -> "MORE"
        MorePage.ACCOUNT -> "ACCOUNT & MEMBERSHIP"
        MorePage.OWNER -> "OWNER CONSOLE"
        MorePage.OWNER_TEAM -> "OWNER TEAM"
        MorePage.SETTINGS -> "APP SETTINGS"
        MorePage.CHANGELOG -> "CHANGE LOG"
        MorePage.HELP -> "HELP & SUPPORT"
        MorePage.ABOUT -> "ABOUT OUTER SONIC"
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BrandHeader()
        if (page != MorePage.MENU) {
            Text(
                "‹  MORE",
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onNavigate(MorePage.MENU) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                color = SonicColors.electricCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
        SectionHeading(pageTitle)

        when (page) {
            MorePage.MENU -> {
                MoreMenuItemCard(
                    title = "Account & Membership",
                    subtitle = when {
                        membershipStatus.hasOwnerAccess -> "Owner access active · OS ULTRA unlocked"
                        membershipStatus.hasPremiumAccess -> "Premium membership active · OS ULTRA unlocked"
                        membershipStatus.hasOwnerTeamAccess -> "Special Owner Team member"
                        else -> "Free account · membership status"
                    },
                    marker = "ID",
                    onClick = { onNavigate(MorePage.ACCOUNT) }
                )
                if (membershipStatus.hasOwnerAccess) {
                    MoreMenuItemCard(
                        title = "Owner Console",
                        subtitle = "Private owner tools · verified account only",
                        marker = "OWN",
                        onClick = { onNavigate(MorePage.OWNER) }
                    )
                }
                if (membershipStatus.canViewOwnerTeam) {
                    MoreMenuItemCard(
                        title = if (membershipStatus.canManageOwnerTeam) {
                            "Owner Team"
                        } else {
                            "My Owner Team"
                        },
                        subtitle = if (membershipStatus.canManageOwnerTeam) {
                            "Invite and manage special team members"
                        } else {
                            "Your assigned team permissions"
                        },
                        marker = "TEAM",
                        onClick = { onNavigate(MorePage.OWNER_TEAM) }
                    )
                }
                MoreMenuItemCard(
                    title = "App Settings",
                    subtitle = "Playback, audio behavior, appearance and device scope",
                    marker = "SET",
                    onClick = { onNavigate(MorePage.SETTINGS) }
                )
                MoreMenuItemCard(
                    title = "Change Log",
                    subtitle = "Latest development changes and version",
                    marker = "LOG",
                    onClick = { onNavigate(MorePage.CHANGELOG) }
                )
                MoreMenuItemCard(
                    title = "Replay Guided Setup",
                    subtitle = "Open the beginner-friendly app tour again",
                    marker = "GO",
                    onClick = onReplayGuide
                )
                MoreMenuItemCard(
                    title = "Help & Support",
                    subtitle = "Search guides, permissions, troubleshooting and glossary",
                    marker = "?",
                    onClick = { onNavigate(MorePage.HELP) }
                )
                MoreMenuItemCard(
                    title = "About Outer Sonic",
                    subtitle = "App identity, audio scope and project status",
                    marker = "OS",
                    onClick = { onNavigate(MorePage.ABOUT) }
                )
            }

            MorePage.ACCOUNT -> {
                SonicGlassPanel {
                    SonicSectionCaption("CURRENT MEMBERSHIP")
                    Text(
                        when {
                            membershipStatus.hasOwnerAccess -> "OWNER ACCESS ACTIVE"
                            membershipStatus.hasPremiumAccess -> "PREMIUM ACTIVE"
                            membershipStatus.hasOwnerTeamAccess -> "OWNER TEAM MEMBER"
                            else -> "FREE MEMBERSHIP"
                        },
                        color = when {
                            membershipStatus.hasOwnerAccess -> SonicColors.turquoise
                            membershipStatus.hasPremiumAccess -> SonicColors.turquoise
                            else -> SonicColors.electricCyan
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        when {
                            membershipStatus.hasOwnerAccess ->
                                "This account has the server-verified Outer Sonic Owner claim. OS ULTRA and currently implemented Premium capabilities are unlocked without a subscription."
                            membershipStatus.hasPremiumAccess ->
                                "Your active Premium purchase has been verified. Available OS ULTRA presets and spatial controls are unlocked."
                            membershipStatus.hasOwnerTeamAccess ->
                                "This account has a limited special team role. Only the permissions assigned by the primary Owner are available; team membership is not Owner or global Premium status."
                            else ->
                                "No verified Premium entitlement is connected to this build. Your current access is Free."
                        },
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                SonicGlassPanel {
                    SonicSectionCaption(
                        when {
                            membershipStatus.hasOwnerAccess -> "OWNER ACCESS"
                            membershipStatus.hasOwnerTeamAccess -> "OWNER TEAM ACCESS"
                            else -> "PREMIUM MEMBERSHIP"
                        }
                    )
                    Text(
                        when {
                            membershipStatus.hasOwnerAccess ->
                                "Owner access is a separate, private role reserved for the single primary account. It bypasses Premium billing and is granted only by a verified server-side owner claim."
                            membershipStatus.hasOwnerTeamAccess ->
                                "Owner Team access is limited to the specific capabilities assigned to this account by the primary Owner. It does not grant Owner status or global Premium benefits."
                            else ->
                                "Premium is an account membership, not a separate sound workspace. An active, verified subscription unlocks OS ULTRA and removes all in-app ads."
                        },
                        color = SonicColors.textPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        when {
                            membershipStatus.hasOwnerAccess ->
                                "Owner tools remain hidden from regular accounts. The owner allowlist is configured on the authentication server; this APK does not contain a local email-based unlock."
                            membershipStatus.hasOwnerTeamAccess ->
                                "The primary Owner alone can manage team invitations and permissions. This account cannot invite, remove or promote other members."
                            else ->
                                "Account sign-in, Google Play Billing, purchase verification/restore, and AdMob/UMP are not connected in this build. No purchase can be made or verified, and no live ads are served. The planned Free policy is one small banner on Home or Free Presets only while online and idle; no full-screen, pop-up, rewarded/video, or playback-screen ads. Verified Premium will be ad-free and unlock OS ULTRA."
                        },
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            MorePage.OWNER -> {
                if (membershipStatus.hasOwnerAccess) {
                    SonicGlassPanel {
                        SonicSectionCaption("PRIVATE OWNER ACCESS")
                        Text(
                            "OWNER VERIFIED",
                            color = SonicColors.turquoise,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "This private workspace is visible only when the signed-in account carries the trusted server-issued owner claim.",
                            color = SonicColors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    MoreInfoCard(
                        heading = "OS ULTRA",
                        title = "Owner access enabled",
                        body = "Owner access unlocks all currently implemented OS ULTRA capabilities without a Premium subscription. Features still marked Planned remain unavailable until their DSP implementation and validation are complete."
                    )
                    MoreInfoCard(
                        heading = "OWNER SECURITY",
                        title = "One primary owner account",
                        body = "The authentication server must grant the owner claim only to the designated primary account. Normal accounts and Premium subscribers do not receive this role. The owner email allowlist is not embedded in the Android app."
                    )
                    MoreInfoCard(
                        heading = "DEVELOPMENT STATUS",
                        title = "Private diagnostics and previews",
                        body = "Additional owner-only diagnostics and feature previews can be added here. No billing or purchase action is exposed in the Owner Console."
                    )
                    MoreMenuItemCard(
                        title = "Manage Owner Team",
                        subtitle = "Invite members and assign scoped permissions",
                        marker = "TEAM",
                        onClick = { onNavigate(MorePage.OWNER_TEAM) }
                    )
                }
            }

            MorePage.OWNER_TEAM -> {
                OwnerTeamPage(
                    membershipStatus = membershipStatus
                )
            }

            MorePage.SETTINGS -> {
                MoreInfoCard(
                    heading = "BACKGROUND PLAYBACK",
                    title = "Automatic while Internal Player is playing",
                    body = "MediaSessionService keeps eligible Internal Player playback running when Outer Sonic is minimized or the screen is locked. Android and device battery policies may still affect long-running playback."
                )
                MoreInfoCard(
                    heading = "AUDIO PROCESSING",
                    title = "Internal Player · supported PCM16",
                    body = "Graphic EQ, PEQ, tone controls and OS ULTRA v1 are applied inside Outer Sonic's Internal Player when the audio format is supported. This setting does not enable universal Spotify, YouTube or system-wide DSP."
                )
                MoreInfoCard(
                    heading = "OUTPUT ROUTING",
                    title = "Android-managed output",
                    body = "Speaker, Bluetooth and USB output availability depends on Android, the device firmware, audio format and active route. Device Center reports available outputs separately from the route actually used by playback."
                )
                MoreInfoCard(
                    heading = "APPEARANCE",
                    title = "Outer Sonic dark interface",
                    body = "The current interface uses the graphite, deep-blue and electric-cyan Outer Sonic visual identity. Additional appearance options are not yet available."
                )
            }

            MorePage.CHANGELOG -> {
                SonicGlassPanel {
                    SonicSectionCaption("CURRENT DEVELOPMENT BUILD")
                    Text(
                        BuildConfig.VERSION_NAME,
                        color = SonicColors.electricCyan,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Development build · not a production release",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                MoreInfoCard(
                    heading = "LATEST WORK",
                    title = "OS ULTRA and membership navigation",
                    body = "Move Premium from the Studio preset tabs into Account & Membership. OS ULTRA is now the flagship member workspace for spatial controls and available Premium recipes."
                )
                MoreInfoCard(
                    heading = "AUDIO STATE",
                    title = "Persistent presets and layered processing",
                    body = "The selected preset identity is saved independently from the screen. OS ULTRA settings are stored separately and are designed to work together with the selected EQ."
                )
                MoreInfoCard(
                    heading = "UI",
                    title = "Four main destinations",
                    body = "Home, Studio, Devices and More. The More menu contains Account, App Settings, Change Log, Help and About."
                )
            }

            MorePage.HELP -> {
                HelpCenterScreen(
                    onReplayGuide = onReplayGuide,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            MorePage.ABOUT -> {
                SonicGlassPanel {
                    SonicSectionCaption("OUTER SONIC")
                    Text(
                        "SIGNATURE AUDIO CONTROL",
                        color = SonicColors.textPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "An Android-first equalizer focused on controlled bass, clear vocals, balanced detail and transparent processing status.",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                MoreInfoCard(
                    heading = "PROJECT PRINCIPLE",
                    title = "No unsupported claims",
                    body = "No root, ADB or Shizuku is required. Device suggestions are not measured calibration. OS ULTRA v1 is not Dolby Atmos or HRTF. Premium access is not active until a real verified billing path is implemented."
                )
            }
        }
    }
}

@Composable
private fun OwnerTeamPage(
    membershipStatus: PremiumMembershipStatus
) {
    when {
        membershipStatus.canManageOwnerTeam -> OwnerTeamAdminPanel()
        membershipStatus.hasOwnerTeamAccess -> OwnerTeamMemberPanel(membershipStatus)
    }
}

@Composable
private fun OwnerTeamAdminPanel() {
    SonicGlassPanel {
        SonicSectionCaption("PRIMARY OWNER · TEAM ADMINISTRATION")
        Text(
            "You control the Owner Team",
            color = SonicColors.textPrimary,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Only the primary Owner account can invite, change permissions, suspend or remove special team members. Team members cannot promote themselves, invite others or change Owner access.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }

    SonicGlassPanel {
        SonicSectionCaption("INVITE A SPECIAL MEMBER")
        androidx.compose.material3.OutlinedTextField(
            value = "",
            onValueChange = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Member email address") },
            placeholder = { Text("Invitation service not connected") },
            singleLine = true
        )
        Text(
            "Choose a role template, then grant only the permissions that member needs. The Owner can narrow any template before sending an invitation.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        OwnerTeamRole.entries.forEach { role ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    role.title,
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    role.description,
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    "Template: " + if (role.defaultPermissions.isEmpty()) {
                        "No permissions selected"
                    } else {
                        role.defaultPermissions.joinToString(" · ") { it.title }
                    },
                    color = SonicColors.turquoise,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Text(
            "Available scoped permissions",
            color = SonicColors.electricCyan,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
        OwnerTeamPermission.entries.forEach { permission ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    permission.title,
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    permission.description,
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Button(
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("INVITE MEMBER · SERVER NOT CONNECTED")
        }
        Text(
            "Invitations and the member directory are not active in this build. The server-side account and Owner Team service must be connected before any invitation can be sent or permission can take effect. No local list grants access.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.labelSmall
        )
    }

    SonicGlassPanel {
        SonicSectionCaption("MEMBER DIRECTORY")
        Text(
            "Live team members will appear here after the secure Owner Team service is connected.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }

    SonicGlassPanel {
        SonicSectionCaption("OWNER-ONLY SECURITY")
        Text(
            "No team role includes permission to manage the team, change the primary Owner, grant Owner access, or manage billing. These actions remain exclusive to the primary Owner.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun OwnerTeamMemberPanel(
    membershipStatus: PremiumMembershipStatus
) {
    SonicGlassPanel {
        SonicSectionCaption("SPECIAL TEAM MEMBERSHIP")
        Text(
            membershipStatus.ownerTeamRole?.title ?: "Owner Team member",
            color = SonicColors.turquoise,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Your account has a server-verified Owner Team invitation. You can access only the permissions assigned by the primary Owner.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }
    SonicGlassPanel {
        SonicSectionCaption("YOUR ASSIGNED PERMISSIONS")
        if (membershipStatus.ownerTeamPermissions.isEmpty()) {
            Text(
                "No team permissions are currently assigned.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            OwnerTeamPermission.entries
                .filter { it in membershipStatus.ownerTeamPermissions }
                .forEach { permission ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            permission.title,
                            color = SonicColors.textPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            permission.description,
                            color = SonicColors.textSecondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
        }
    }
    SonicGlassPanel {
        SonicSectionCaption("ACCESS BOUNDARIES")
        Text(
            "Only the primary Owner can invite or remove team members and change their permissions. Team membership does not make you an Owner, does not grant global Premium status, and does not expose billing or Owner security controls.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun MoreMenuItemCard(
    title: String,
    subtitle: String,
    marker: String,
    onClick: () -> Unit
) {
    StudioQuickLinkCard(
        title = title,
        subtitle = subtitle,
        marker = marker,
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    )
}

@Composable
private fun MoreInfoCard(
    heading: String,
    title: String,
    body: String
) {
    SonicGlassPanel {
        SonicSectionCaption(heading)
        Text(
            title,
            color = SonicColors.textPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            body,
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun StudioQuickLinkCard(
    title: String,
    subtitle: String,
    marker: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .height(if (compact) 78.dp else 94.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = SonicColors.glassSurface.copy(alpha = 0.90f)
        ),
        border = BorderStroke(1.dp, SonicColors.glassBorder.copy(alpha = 0.66f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            SonicColors.electricCyan.copy(alpha = 0.10f),
                            SonicColors.surfaceElevated.copy(alpha = 0.86f),
                            SonicColors.deepBlue.copy(alpha = 0.12f)
                        )
                    )
                )
                .padding(
                    horizontal = if (compact) 8.dp else 10.dp,
                    vertical = if (compact) 7.dp else 9.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
        ) {
            Surface(
                modifier = Modifier.size(if (compact) 36.dp else 42.dp),
                shape = RoundedCornerShape(13.dp),
                color = SonicColors.electricCyan.copy(alpha = 0.13f),
                border = BorderStroke(1.dp, SonicColors.electricCyan.copy(alpha = 0.38f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        marker,
                        color = SonicColors.electricCyan,
                        fontSize = if (marker.length > 3) 8.sp else 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    title,
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = if (compact) 11.sp else 12.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Clip
                )
                Text(
                    subtitle,
                    color = SonicColors.textSecondary,
                    fontSize = if (compact) 8.sp else 9.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.outer_sonic_logo),
            contentDescription = "Outer Sonic logo",
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "OUTER SONIC",
                color = SonicColors.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.1.sp
            )
            Text(
                text = "SIGNATURE AUDIO CONTROL",
                color = SonicColors.turquoise,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp
            )
        }
        SonicAnimatedSpectrum(
            modifier = Modifier.size(width = 58.dp, height = 24.dp),
            barCount = 9,
            minHeight = 4,
            maxHeight = 21
        )
        Spacer(modifier = Modifier.weight(1f))
        Surface(
            color = SonicColors.glassSurface.copy(alpha = 0.92f),
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, SonicColors.glassBorder.copy(alpha = 0.62f))
        ) {
            Text(
                text = "DEV",
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                color = SonicColors.electricCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
    }
}

@Composable
private fun SectionHeading(title: String) {
    Text(
        text = title,
        color = SonicColors.turquoise,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.7.sp
    )
}

@Composable
private fun FeatureStatusCard(
    title: String,
    description: String,
    status: String
) {
    SonicGlassPanel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, modifier = Modifier.weight(1f), color = SonicColors.textPrimary,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(status, color = SonicColors.turquoise, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        }
        Text(description, color = SonicColors.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DeviceCenterScreen(
    outputs: List<OutputDevice>,
    onRefresh: () -> Unit,
    systemEffectInventory: SystemAudioEffectInventory?,
    isRefreshingSystemEffectInventory: Boolean,
    onRefreshSystemEffectInventory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        BrandHeader()
        SonicGlassPanel {
            SectionHeading("DEVICE CENTER")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Audio outputs",
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                ContextualHelpButton(
                    title = "Audio outputs",
                    message = "This is Android's inventory of available output endpoints. A listed speaker, Bluetooth device or USB DAC does not prove that media is using it. The active Internal Player route is read separately from the AudioTrack during playback. Device inventory and route detection do not prove that an external app is being processed or provide acoustic calibration.",
                    testTag = "contextual_help_device_outputs"
                )
            }
            Text(
                text = "This list updates automatically when Android reports an output device connected or disconnected. These endpoints do not confirm the active media route or Outer Sonic processing.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Button(
            onClick = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(15.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SonicColors.electricCyan,
                contentColor = SonicColors.background
            )
        ) {
            Text("Refresh device list", fontWeight = FontWeight.Bold)
        }

        if (outputs.isEmpty()) {
            SonicGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Android did not report any output endpoints at this scan. Try refreshing the list.",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            Text(
                text = "${outputs.size} OUTPUT ENDPOINTS",
                color = SonicColors.turquoise,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.3.sp
            )
            outputs.forEach { output ->
                OutputDeviceCard(output)
            }
        }

        ExternalAudioCompatibilityStatusCard(
            inventory = systemEffectInventory
        )

        SystemAudioEffectInventoryCard(
            inventory = systemEffectInventory,
            isRefreshing = isRefreshingSystemEffectInventory,
            onRefresh = onRefreshSystemEffectInventory
        )

        Text(
            text = "Bluetooth codec and physical route validation remain device-specific work. The system-effect inventory above is read-only and does not indicate that third-party audio is being processed.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun OutputDeviceCard(device: OutputDevice) {
    SonicGlassPanel(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(SonicColors.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(SonicColors.electricCyan)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = device.kind.title,
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = device.name,
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = device.kind.description,
                    color = SonicColors.textSecondary.copy(alpha = 0.8f),
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun OuterSonicBottomBar(
    selectedTab: AppTab,
    onSelect: (AppTab) -> Unit
) {
    Surface(
        color = SonicColors.glassSurface.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, SonicColors.glassBorder.copy(alpha = 0.72f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BottomBarItem(
                label = "HOME",
                selected = selectedTab == AppTab.HOME,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AppTab.HOME) }
            )
            BottomBarItem(
                label = "STUDIO",
                selected = selectedTab == AppTab.PLAYER,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AppTab.PLAYER) }
            )
            BottomBarItem(
                label = "PRESETS",
                selected = selectedTab == AppTab.PRESETS,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AppTab.PRESETS) }
            )
            BottomBarItem(
                label = "DEVICES",
                selected = selectedTab == AppTab.DEVICES,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AppTab.DEVICES) }
            )
            BottomBarItem(
                label = "MORE",
                selected = selectedTab == AppTab.MORE,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AppTab.MORE) },
                showMenuIcon = true
            )
        }
    }
}

@Composable
private fun BottomBarItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    showMenuIcon: Boolean = false
) {
    Surface(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                this.selected = selected
                role = Role.Tab
            },
        color = if (selected) SonicColors.electricCyan.copy(alpha = 0.13f) else SonicColors.surface
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (showMenuIcon) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    HamburgerGlyph(
                        color = if (selected) SonicColors.electricCyan else SonicColors.textSecondary
                    )
                    Text(
                        text = label,
                        color = if (selected) SonicColors.electricCyan else SonicColors.textSecondary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
            } else {
                Text(
                    text = label,
                    color = if (selected) SonicColors.electricCyan else SonicColors.textSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun HamburgerGlyph(color: Color) {
    Canvas(Modifier.size(width = 20.dp, height = 14.dp)) {
        val stroke = 2.dp.toPx()
        val inset = 1.dp.toPx()
        for (line in 0..2) {
            val y = size.height * (line + 0.5f) / 3f
            drawLine(
                color = color,
                start = androidx.compose.ui.geometry.Offset(inset, y),
                end = androidx.compose.ui.geometry.Offset(size.width - inset, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

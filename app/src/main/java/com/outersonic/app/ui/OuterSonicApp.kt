package com.outersonic.app.ui

import androidx.media3.common.util.UnstableApi
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.outersonic.app.R
import com.outersonic.app.audio.external.SystemAudioEffectInventory
import com.outersonic.app.audio.external.SystemAudioEffectInventoryCard
import com.outersonic.app.audio.external.SystemAudioEffectInventoryReader
import com.outersonic.app.device.AndroidOutputDeviceReader
import com.outersonic.app.device.OutputDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.outersonic.app.feature.player.InternalPlayerScreen
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicAnimatedSpectrum
import com.outersonic.app.ui.theme.SonicFuturisticBackdrop
import com.outersonic.app.ui.theme.SonicGlassPanel
import com.outersonic.app.ui.theme.SonicPulseIndicator
import com.outersonic.app.ui.theme.SonicSectionCaption

private enum class AppTab {
    HOME,
    PLAYER,
    DEVICES
}

@UnstableApi
@Composable
fun OuterSonicApp() {
    val context = LocalContext.current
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
                }
            )
        }
    ) { innerPadding ->
        when (selectedTab) {
            AppTab.HOME -> HomeScreen(
                availableOutputCount = outputs.size,
                onOpenPlayer = { selectedTab = AppTab.PLAYER },
                onOpenDevices = {
                    refreshOutputs()
                    refreshSystemEffectInventory()
                    selectedTab = AppTab.DEVICES
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            AppTab.PLAYER -> InternalPlayerScreen(
                outputs = outputs,
                onRefreshOutputs = ::refreshOutputs,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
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
        }
        }
    }
}

@Composable
private fun HomeScreen(
    availableOutputCount: Int,
    onOpenPlayer: () -> Unit,
    onOpenDevices: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        BrandHeader()

        SonicGlassPanel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SonicSectionCaption("ADVANCED AUDIO EXPERIENCE")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SonicPulseIndicator()
                    Text("INTERFACE ONLINE", color = SonicColors.turquoise, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                text = "Your sound. Your signature.",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = SonicColors.textPrimary
            )
            Text(
                text = "A precision audio studio built around your listening setup.",
                style = MaterialTheme.typography.bodyMedium,
                color = SonicColors.textSecondary
            )
            SonicAnimatedSpectrum(
                modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                barCount = 28,
                minHeight = 4,
                maxHeight = 26
            )
        }

        Button(
            onClick = onOpenPlayer,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SonicColors.electricCyan,
                contentColor = SonicColors.background
            )
        ) {
            Text("Open Sound Studio", fontWeight = FontWeight.Bold)
        }

        DeviceSummaryCard(
            availableOutputCount = availableOutputCount,
            onClick = onOpenDevices
        )

        SectionHeading("PLATFORM STATUS")
        FeatureStatusCard(
            title = "Internal Player",
            description = "Local audio/video playback and compatible direct HTTPS streams are available.",
            status = "PLAYER STAGE"
        )
        FeatureStatusCard(
            title = "Outer Sonic DSP",
            description = "10-band EQ, Bass Booster, Vocal Enhancement, and Treble Enhancement are available in the Internal Player for supported PCM audio.",
            status = "PLAYER DSP"
        )
        FeatureStatusCard(
            title = "AI Pickup",
            description = "On-device recommendations and saved sound profiles are available in the Internal Player.",
            status = "PLAYER TOOL"
        )

        FeatureStatusCard(
            title = "OS ULTRA",
            description = "Outer Sonic's stereo spatial enhancement. Current v1 is limited to supported stereo PCM16 playback in the Internal Player.",
            status = "SPATIAL V1"
        )

        Text(
            text = "DSP processing currently applies to supported PCM playback inside Outer Sonic. It does not yet enhance audio from other apps system-wide.",
            style = MaterialTheme.typography.labelSmall,
            color = SonicColors.textSecondary
        )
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
private fun DeviceSummaryCard(
    availableOutputCount: Int,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(
                            SonicColors.electricCyan.copy(alpha = 0.11f),
                            SonicColors.surfaceElevated,
                            SonicColors.turquoise.copy(alpha = 0.08f)
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "DEVICE CENTER",
                    color = SonicColors.electricCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = availableOutputCount.toString(),
                        color = SonicColors.textPrimary,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "outputs reported by Android",
                        modifier = Modifier.padding(bottom = 7.dp),
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = "View available audio outputs",
                    color = SonicColors.ice,
                    style = MaterialTheme.typography.labelLarge
                )
            }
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
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            SectionHeading("DEVICE CENTER")
            Text(
                text = "Audio outputs",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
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
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.76f)),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text(
                    text = "Android did not report any output endpoints at this scan. Try refreshing the list.",
                    modifier = Modifier.padding(18.dp),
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.76f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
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
                label = "DEVICES",
                selected = selectedTab == AppTab.DEVICES,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(AppTab.DEVICES) }
            )
        }
    }
}

@Composable
private fun BottomBarItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = if (selected) SonicColors.electricCyan.copy(alpha = 0.13f) else SonicColors.surface
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (selected) SonicColors.electricCyan else SonicColors.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
    }
}

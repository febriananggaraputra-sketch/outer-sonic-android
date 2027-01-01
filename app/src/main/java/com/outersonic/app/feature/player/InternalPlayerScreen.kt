package com.outersonic.app.feature.player

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.outersonic.app.BuildConfig
import com.outersonic.app.audio.ActiveOutputRouteMatcher
import com.outersonic.app.audio.DeviceAudioProfile
import com.outersonic.app.audio.DeviceAudioProfileKey
import com.outersonic.app.audio.DeviceAudioProfileRecommender
import com.outersonic.app.audio.DeviceAudioProfileStore
import com.outersonic.app.audio.external.ExternalAudioAccess
import com.outersonic.app.audio.external.ExternalAudioEffectService
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetAvailability
import com.outersonic.app.audio.PresetTier
import com.outersonic.app.audio.OuterSonicAudioEngine
import com.outersonic.app.audio.OsVirtualSurroundProcessor
import com.outersonic.app.audio.OsUltraOutputProfile
import com.outersonic.app.audio.ParametricEqBand
import com.outersonic.app.audio.ParametricEqDefaults
import com.outersonic.app.audio.ParametricFilterType
import com.outersonic.app.audio.PersonalAudioPreset
import com.outersonic.app.audio.PersonalPresetSettings
import com.outersonic.app.audio.PersonalPresetStore
import com.outersonic.app.audio.PlaybackEqualizerSettingsStore
import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.audio.PresetCategory
import com.outersonic.app.audio.TenBandEqualizerProcessor
import com.outersonic.app.device.OutputDevice
import com.outersonic.app.player.OuterSonicPlaybackService
import com.outersonic.app.ui.ContextualHelpButton
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicAnimatedSpectrum
import com.outersonic.app.ui.theme.SonicGlassPanel
import com.outersonic.app.ui.theme.SonicPulseIndicator
import com.outersonic.app.ui.theme.SonicSectionCaption
import java.util.concurrent.Executor
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

enum class StudioSection(val label: String) {
    PLAYER("PLAYER"),
    SOUND("SOUND"),
    FREE("FREE"),
    OS_ULTRA("OS ULTRA"),
    TOOLS("TOOLS")
}

@UnstableApi
@Composable
fun InternalPlayerScreen(
    outputs: List<OutputDevice>,
    onRefreshOutputs: () -> Unit,
    selectedSection: StudioSection = StudioSection.PLAYER,
    onSelectedSectionChange: (StudioSection) -> Unit = {},
    membershipStatus: PremiumMembershipStatus = PremiumMembershipStatus.FREE,
    modifier: Modifier = Modifier,
    showSectionNavigation: Boolean = true
) {
    val context = LocalContext.current
    val profileStore = remember(context) { DeviceAudioProfileStore(context) }
    val personalPresetStore = remember(context) { PersonalPresetStore(context) }
    val playbackSettingsStore = remember(context) { PlaybackEqualizerSettingsStore(context) }
    // Debug builds automatically open all currently implemented OS ULTRA features.
    // Release builds fall back to verified Owner / Owner Team / Premium entitlements.
    val isDevelopmentBuild = BuildConfig.DEBUG
    val canAccessOsUltra = PremiumAccessPolicy.canAccessWorkspace(
        membership = membershipStatus,
        isDevelopmentBuild = isDevelopmentBuild
    )
    val sessionToken = remember(context) {
        SessionToken(context, ComponentName(context, OuterSonicPlaybackService::class.java))
    }
    val controllerFuture = remember(sessionToken) {
        MediaController.Builder(context, sessionToken).buildAsync()
    }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val mainExecutor = remember(mainHandler) {
        Executor { command -> mainHandler.post(command) }
    }

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var connectionError by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentTitle by remember { mutableStateOf("Nothing playing") }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPreviewMs by remember { mutableFloatStateOf(0f) }
    var hasVideoTrack by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var playerConnectivityState by remember { mutableStateOf(PlayerConnectivityState.CHECKING) }
    var canRetryPlayback by remember { mutableStateOf(false) }
    var showStreamDialog by remember { mutableStateOf(false) }
    var streamUrl by remember { mutableStateOf("") }
    var streamValidationError by remember { mutableStateOf<String?>(null) }
    var equalizerProcessor by remember { mutableStateOf<TenBandEqualizerProcessor?>(null) }
    var virtualSurroundProcessor by remember { mutableStateOf<OsVirtualSurroundProcessor?>(null) }
    var equalizerEnabled by remember { mutableStateOf(true) }
    var surroundEnabled by remember { mutableStateOf(false) }
    var surroundIntensityPercent by remember {
        mutableFloatStateOf(OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT)
    }
    var surroundOutputProfile by remember {
        mutableStateOf(OsUltraOutputProfile.GENERAL_STEREO)
    }
    var surroundHasReceivedPcmAudio by remember { mutableStateOf(false) }
    var surroundHasAppliedEffect by remember { mutableStateOf(false) }
    var surroundSupportsStereoPcm by remember { mutableStateOf(false) }
    var equalizerGainsDb by remember { mutableStateOf(List(TenBandEqualizerProcessor.BAND_COUNT) { 0f }) }
    var parametricFilters by remember { mutableStateOf(ParametricEqDefaults.create()) }
    var bassDb by remember { mutableFloatStateOf(0f) }
    var trebleDb by remember { mutableFloatStateOf(0f) }
    var vocalDb by remember { mutableFloatStateOf(0f) }
    var preampDb by remember { mutableFloatStateOf(0f) }
    var autoHeadroomEnabled by remember { mutableStateOf(true) }
    var effectivePreampDb by remember { mutableFloatStateOf(0f) }
    var limiterGainReductionDb by remember { mutableFloatStateOf(0f) }
    var selectedPresetId by remember(playbackSettingsStore) {
        mutableStateOf(playbackSettingsStore.loadSelectedPresetId())
    }
    val workspaceScrollState = rememberScrollState()

    LaunchedEffect(selectedSection) {
        workspaceScrollState.scrollTo(0)
    }
    var selectedOutputKey by remember {
        mutableStateOf(outputs.firstOrNull()?.let(DeviceAudioProfileKey::forOutput))
    }
    var lastAppliedProfileName by remember { mutableStateOf<String?>(null) }
    var savedDeviceProfile by remember { mutableStateOf<DeviceAudioProfile?>(null) }
    var personalPresets by remember(personalPresetStore) {
        mutableStateOf(personalPresetStore.loadAll())
    }
    var showSavePersonalPresetDialog by remember { mutableStateOf(false) }
    var showRenamePersonalPresetDialog by remember { mutableStateOf(false) }
    var personalPresetNameDraft by remember { mutableStateOf("") }
    var personalPresetCategoryDraft by remember { mutableStateOf(PresetCategory.DAILY) }
    var personalPresetDialogError by remember { mutableStateOf<String?>(null) }
    var personalPresetMessage by remember { mutableStateOf<String?>(null) }
    var presetToRename by remember { mutableStateOf<PersonalAudioPreset?>(null) }
    var presetToDelete by remember { mutableStateOf<PersonalAudioPreset?>(null) }
    var dspHasProcessedAudio by remember { mutableStateOf(false) }
    var routedOutputs by remember {
        mutableStateOf(OuterSonicAudioEngine.routedOutputs)
    }
    var pendingPlaybackAfterNotificationPermission by remember {
        mutableStateOf<(() -> Unit)?>(null)
    }
    var notificationPermissionUnavailable by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionUnavailable =
            !granted || !ExternalAudioAccess.areAppNotificationsEnabled(context)
        val pendingAction = pendingPlaybackAfterNotificationPermission
        pendingPlaybackAfterNotificationPermission = null
        // Playback is never blocked by a notification decision. Android may still
        // run the media foreground service while hiding its notification.
        pendingAction?.invoke()
    }
    val notificationSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        notificationPermissionUnavailable =
            !ExternalAudioAccess.hasNotificationPermission(context) ||
                !ExternalAudioAccess.areAppNotificationsEnabled(context)
    }

    fun runAfterNotificationPermission(action: () -> Unit) {
        val hasPermission = ExternalAudioAccess.hasNotificationPermission(context)
        val notificationsEnabled = ExternalAudioAccess.areAppNotificationsEnabled(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
            pendingPlaybackAfterNotificationPermission = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            notificationPermissionUnavailable = !notificationsEnabled
            action()
        }
    }

    DisposableEffect(context, mainExecutor) {
        val connectivityMonitor = PlayerConnectivityMonitor(
            context = context,
            callbackExecutor = mainExecutor
        ) { state ->
            playerConnectivityState = state
        }
        connectivityMonitor.start()
        onDispose { connectivityMonitor.stop() }
    }

    val selectedOutput = outputs.firstOrNull {
        DeviceAudioProfileKey.forOutput(it) == selectedOutputKey
    } ?: outputs.firstOrNull()
    val deviceRecommendation = remember(selectedOutput) {
        selectedOutput?.let(DeviceAudioProfileRecommender::recommend)
    }

    LaunchedEffect(selectedOutput, profileStore) {
        savedDeviceProfile = selectedOutput?.let(profileStore::load)
        lastAppliedProfileName = null
    }

    LaunchedEffect(routedOutputs, outputs) {
        val matchingAvailableOutput =
            ActiveOutputRouteMatcher.uniqueAvailableMatch(routedOutputs, outputs)
                ?: return@LaunchedEffect
        // Select the matching AI Pickup target, but never auto-apply a
        // profile or change sound settings without a user action.
        selectedOutputKey = DeviceAudioProfileKey.forOutput(matchingAvailableOutput)
    }

    DisposableEffect(controllerFuture) {
        controllerFuture.addListener(
            {
                try {
                    controller = controllerFuture.get()
                    connectionError = null
                    equalizerProcessor = OuterSonicAudioEngine.processor
                    virtualSurroundProcessor = OuterSonicAudioEngine.virtualSurroundProcessor
                    virtualSurroundProcessor?.snapshot()?.let { settings ->
                        surroundEnabled = settings.enabled
                        surroundIntensityPercent = settings.intensityPercent
                        surroundOutputProfile = settings.outputProfile
                    }
                    equalizerProcessor?.snapshot()?.let { settings ->
                        equalizerEnabled = settings.enabled
                        equalizerGainsDb = settings.gainsDb
                        parametricFilters = settings.parametricFilters
                        bassDb = settings.bassDb
                        trebleDb = settings.trebleDb
                        vocalDb = settings.vocalDb
                        preampDb = settings.preampDb
                        autoHeadroomEnabled = settings.autoHeadroomEnabled
                    }
                } catch (exception: Exception) {
                    connectionError = exception.cause?.message ?: exception.message
                        ?: "Could not connect to the playback service."
                }
            },
            mainExecutor
        )

        onDispose {
            MediaController.releaseFuture(controllerFuture)
        }
    }

    DisposableEffect(controller) {
        val connectedController = controller
        if (connectedController == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    currentTitle = mediaItem?.mediaMetadata?.title?.toString()
                        ?.ifBlank { null } ?: "Unknown media"
                    playbackError = null
                    canRetryPlayback = false
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    val actualDuration = connectedController.duration
                    durationMs = if (actualDuration == C.TIME_UNSET) 0L else actualDuration.coerceAtLeast(0L)
                    if (playbackState == Player.STATE_ENDED) {
                        isPlaying = false
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    canRetryPlayback = isRetryablePlayerNetworkError(error.errorCodeName)
                    playbackError = describePlayerPlaybackError(error.errorCodeName)
                    isPlaying = false
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    hasVideoTrack = videoSize.width > 0 && videoSize.height > 0
                }
            }

            connectedController.addListener(listener)
            currentTitle = connectedController.mediaMetadata.title?.toString()
                ?.ifBlank { null } ?: connectedController.currentMediaItem
                ?.mediaMetadata?.title?.toString() ?: "Nothing playing"
            isPlaying = connectedController.isPlaying
            hasVideoTrack = connectedController.videoSize.width > 0

            onDispose {
                connectedController.removeListener(listener)
            }
        }
    }

    LaunchedEffect(controller, equalizerProcessor, virtualSurroundProcessor) {
        val connectedController = controller ?: return@LaunchedEffect
        while (true) {
            if (!isSeeking) {
                currentPositionMs = connectedController.currentPosition.coerceAtLeast(0L)
            }
            val actualDuration = connectedController.duration
            durationMs = if (actualDuration == C.TIME_UNSET) 0L else actualDuration.coerceAtLeast(0L)
            dspHasProcessedAudio = equalizerProcessor?.hasProcessedAudio == true
            equalizerProcessor?.let { processor ->
                effectivePreampDb = processor.effectivePreampDb
                limiterGainReductionDb = processor.limiterGainReductionDb
            }
            surroundHasReceivedPcmAudio = virtualSurroundProcessor?.hasReceivedPcmAudio == true
            surroundHasAppliedEffect = virtualSurroundProcessor?.hasAppliedEffect == true
            surroundSupportsStereoPcm = virtualSurroundProcessor?.supportsCurrentPcmFormat == true
            routedOutputs = OuterSonicAudioEngine.routedOutputs
            delay(500L)
        }
    }

    fun playUris(uris: List<Uri>) {
        val connectedController = controller ?: return
        val mediaItems = uris.map { uri -> createDocumentMediaItem(context, uri) }
        if (mediaItems.isNotEmpty()) {
            runAfterNotificationPermission {
                connectedController.setMediaItems(mediaItems)
                connectedController.prepare()
                connectedController.play()
                playbackError = null
                currentPositionMs = 0L
            }
        }
    }

    fun setSelectedPresetId(presetId: String?) {
        selectedPresetId = presetId
        playbackSettingsStore.saveSelectedPresetId(presetId)
    }

    fun clearSelectedPresetId() = setSelectedPresetId(null)

    fun applyBuiltInPreset(preset: EqualizerPreset) {
        if (!PremiumAccessPolicy.canApply(preset, membershipStatus, isDevelopmentBuild)) return
        if (preset.osUltraIntensityPercent != null && virtualSurroundProcessor == null) return

        // Persist and forward the selected recipe independently of Internal Player readiness.
        // External streaming EQ must still receive the selection when no internal processor exists.
        setSelectedPresetId(preset.id)
        ExternalAudioEffectService.selectPresetForExternalAudio(context, preset.id)

        val processor = equalizerProcessor ?: return
        processor.applyPreset(
            preset = preset,
            hasOsUltraAccess = canAccessOsUltra,
            spatialOutputProfile = virtualSurroundProcessor?.snapshot()?.outputProfile
                ?: OsUltraOutputProfile.GENERAL_STEREO
        )
        if (preset.osUltraIntensityPercent != null && virtualSurroundProcessor?.applyPresetScene(preset) == true) {
            virtualSurroundProcessor?.snapshot()?.let { settings ->
                surroundEnabled = settings.enabled
                surroundIntensityPercent = settings.intensityPercent
                surroundOutputProfile = settings.outputProfile
                surroundHasAppliedEffect = false
            }
        }
        processor.snapshot().let { settings ->
            equalizerEnabled = settings.enabled
            equalizerGainsDb = settings.gainsDb
            bassDb = settings.bassDb
            trebleDb = settings.trebleDb
            vocalDb = settings.vocalDb
            preampDb = settings.preampDb
            autoHeadroomEnabled = settings.autoHeadroomEnabled
            parametricFilters = settings.parametricFilters
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        playUris(uris)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        playUris(uris)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(workspaceScrollState)
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SoundStudioBrandHeader(
            sectionLabel = if (showSectionNavigation) selectedSection.label else "PRESETS"
        )

        if (showSectionNavigation) {
            StudioSectionNavigation(
                selected = selectedSection,
                onSelected = onSelectedSectionChange
            )
        }

        when (selectedSection) {
            StudioSection.PLAYER -> {
            if (hasVideoTrack && controller != null) {
                AndroidView(
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            useController = false
                            player = controller
                        }
                    },
                    update = { playerView ->
                        playerView.player = controller
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(205.dp)
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "NOW PLAYING",
                        color = SonicColors.electricCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = currentTitle,
                        color = SonicColors.textPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (controller == null) {
                        Text(
                            text = connectionError ?: "Connecting to playback service…",
                            color = SonicColors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        SyncedSlider(
                            value = if (isSeeking) seekPreviewMs else currentPositionMs.toFloat(),
                            onValueChange = { value ->
                                isSeeking = true
                                seekPreviewMs = value
                            },
                            onValueChangeFinished = {
                                controller?.seekTo(seekPreviewMs.toLong())
                                currentPositionMs = seekPreviewMs.toLong()
                                isSeeking = false
                            },
                            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                            enabled = durationMs > 0L
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatTime(currentPositionMs), color = SonicColors.textSecondary, fontSize = 11.sp)
                            Text(formatTime(durationMs), color = SonicColors.textSecondary, fontSize = 11.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            TextButton(
                                onClick = { controller?.seekToPreviousMediaItem() },
                                enabled = controller?.hasPreviousMediaItem() == true
                            ) { Text("PREV", color = SonicColors.textPrimary) }

                            Spacer(modifier = Modifier.width(8.dp))

                            Button(
                                onClick = {
                                    controller?.let { player ->
                                        if (player.isPlaying) {
                                            player.pause()
                                        } else {
                                            runAfterNotificationPermission { player.play() }
                                        }
                                    }
                                },
                                enabled = controller != null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SonicColors.electricCyan,
                                    contentColor = SonicColors.background
                                )
                            ) {
                                Text(if (isPlaying) "PAUSE" else "PLAY", fontWeight = FontWeight.Bold)
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            TextButton(
                                onClick = { controller?.seekToNextMediaItem() },
                                enabled = controller?.hasNextMediaItem() == true
                            ) { Text("NEXT", color = SonicColors.textPrimary) }
                        }
                    }
                }
            }


            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    enabled = controller != null,
                    modifier = Modifier.weight(1f).height(50.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SonicColors.electricCyan,
                        contentColor = SonicColors.background
                    ),
                    shape = RoundedCornerShape(15.dp)
                ) {
                    Text("Open audio", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { videoPicker.launch(arrayOf("video/*")) },
                    enabled = controller != null,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(15.dp)
                ) {
                    Text("Open video", color = SonicColors.electricCyan, fontWeight = FontWeight.Bold)
                }
            }

            PlayerConnectivityStatusCard(playerConnectivityState)

            OutlinedButton(
                onClick = {
                    streamValidationError = null
                    streamUrl = ""
                    showStreamDialog = true
                },
                enabled = controller != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(15.dp)
            ) {
                Text("Play direct HTTPS stream", color = SonicColors.electricCyan, fontWeight = FontWeight.Bold)
            }

            playbackError?.let { error ->
                PlaybackErrorCard(
                    message = error,
                    canRetry = canRetryPlayback,
                    retryEnabled = controller != null,
                    onRetry = {
                        controller?.let { player ->
                            playbackError = null
                            canRetryPlayback = false
                            // Media3 retains the current item after an I/O error.
                            // Re-prepare only on an explicit user action; never loop retries.
                            runAfterNotificationPermission {
                                player.prepare()
                                player.play()
                            }
                        }
                    }
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.76f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("PLAYBACK STATUS", color = SonicColors.turquoise, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        ContextualHelpButton(
                            title = "Internal Player status",
                            message = "This status describes the in-app Media3 playback and DSP state. It can report when the equalizer has received supported PCM audio, but it does not measure acoustic quality or prove that a particular speaker or headset is performing well. Third-party app audio is not routed through this supported Internal Player DSP path.",
                            testTag = "contextual_help_internal_playback"
                        )
                    }
                    Text(
                        text = "Media3 playback service with audio focus and background media controls.",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (notificationPermissionUnavailable) {
                        Text(
                            text = "Android notifications are disabled for Outer Sonic. Playback can continue, but the media notification and lock-screen controls may be hidden.",
                            color = SonicColors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = {
                                notificationSettingsLauncher.launch(
                                    ExternalAudioAccess.appNotificationSettingsIntent(context)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("OPEN NOTIFICATION SETTINGS")
                        }
                    }
                    Text(
                        text = when {
                            equalizerProcessor == null -> "DSP / EQ: connecting to the audio engine."
                            dspHasProcessedAudio && equalizerEnabled -> "DSP / EQ: the 10-band processor has received PCM audio."
                            dspHasProcessedAudio -> "DSP: PCM path detected; the 10-band EQ is bypassed."
                            isPlaying -> "DSP / EQ: waiting for supported PCM audio. Passthrough or unsupported formats may bypass EQ."
                            else -> "DSP / EQ engine is attached. Start a track to verify live PCM processing."
                        },
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Text(
                text = "Direct-stream support is for media URLs the player can access (progressive media, HLS, or DASH). It does not extract or bypass content from Spotify, YouTube, or other platform pages.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
            }

            StudioSection.SOUND -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.76f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "DSP SIGNAL STATUS",
                            color = SonicColors.turquoise,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = when {
                                equalizerProcessor == null -> "Connecting audio engine…"
                                dspHasProcessedAudio && equalizerEnabled -> "DSP active · supported PCM detected"
                                dspHasProcessedAudio -> "DSP connected · Equalizer bypassed"
                                isPlaying -> "Waiting for supported PCM16 audio"
                                else -> "Play a supported track to start DSP processing"
                            },
                            color = SonicColors.textPrimary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        equalizerProcessor?.applyPreset(EqualizerPreset.FLAT_REFERENCE)
                    setSelectedPresetId(EqualizerPreset.FLAT_REFERENCE.id)
                        equalizerProcessor?.snapshot()?.let { settings ->
                            equalizerEnabled = settings.enabled
                            equalizerGainsDb = settings.gainsDb
                            parametricFilters = settings.parametricFilters
                            bassDb = settings.bassDb
                            trebleDb = settings.trebleDb
                            vocalDb = settings.vocalDb
                            preampDb = settings.preampDb
                            autoHeadroomEnabled = settings.autoHeadroomEnabled
                        }
                    },
                    enabled = equalizerProcessor != null,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("RESET EQ TO FLAT", fontWeight = FontWeight.Bold)
                }
            EqualizerCard(
                processorAvailable = equalizerProcessor != null,
                enabled = equalizerEnabled,
                gainsDb = equalizerGainsDb,
                onEnabledChange = { enabled ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setEnabled(enabled)
                    equalizerEnabled = enabled
                },
                onGainChange = { index, gain ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setBandGainDb(index, gain)
                    equalizerGainsDb = equalizerProcessor?.snapshot()?.gainsDb ?: equalizerGainsDb
                }
            )

            ParametricEqCard(
                processorAvailable = equalizerProcessor != null,
                masterEnabled = equalizerEnabled,
                filters = parametricFilters,
                onFilterChange = { index, filter ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setParametricFilter(index, filter)
                    parametricFilters = equalizerProcessor?.snapshot()?.parametricFilters ?: parametricFilters
                }
            )

            PreampHeadroomCard(
                processorAvailable = equalizerProcessor != null,
                enabled = equalizerEnabled,
                manualPreampDb = preampDb,
                autoHeadroomEnabled = autoHeadroomEnabled,
                effectivePreampDb = effectivePreampDb,
                limiterGainReductionDb = limiterGainReductionDb,
                onManualPreampChange = { value ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setPreampDb(value)
                    preampDb = equalizerProcessor?.snapshot()?.preampDb ?: preampDb
                },
                onAutoHeadroomChange = { enabled ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setAutoHeadroomEnabled(enabled)
                    autoHeadroomEnabled = equalizerProcessor?.snapshot()?.autoHeadroomEnabled ?: autoHeadroomEnabled
                }
            )

            ToneEnhancerCard(
                processorAvailable = equalizerProcessor != null,
                enabled = equalizerEnabled,
                bassDb = bassDb,
                trebleDb = trebleDb,
                vocalDb = vocalDb,
                onBassChange = { value ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setBassDb(value)
                    bassDb = equalizerProcessor?.snapshot()?.bassDb ?: bassDb
                },
                onTrebleChange = { value ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setTrebleDb(value)
                    trebleDb = equalizerProcessor?.snapshot()?.trebleDb ?: trebleDb
                },
                onVocalChange = { value ->
                    clearSelectedPresetId()
                    equalizerProcessor?.setVocalDb(value)
                    vocalDb = equalizerProcessor?.snapshot()?.vocalDb ?: vocalDb
                }
            )


            }

            StudioSection.FREE -> {
                PresetLibraryCard(
                    tier = PresetTier.FREE,
                    processorAvailable = equalizerProcessor != null,
                    selectedPresetId = selectedPresetId,
                    membershipStatus = membershipStatus,
                    isDevelopmentBuild = isDevelopmentBuild,
                    onPresetSelected = ::applyBuiltInPreset
                )
                PersonalPresetLibraryCard(
                    presets = personalPresets,
                    processorAvailable = equalizerProcessor != null,
                    message = personalPresetMessage,
                    onSaveCurrent = {
                        personalPresetNameDraft = "My Sound"
                        personalPresetCategoryDraft = PresetCategory.DAILY
                        personalPresetDialogError = null
                        showSavePersonalPresetDialog = true
                    },
                    onApply = { preset ->
                        clearSelectedPresetId()
                        equalizerProcessor?.applySettingsSnapshot(preset.settings.toProcessorSettings())
                        equalizerProcessor?.snapshot()?.let { settings ->
                            equalizerEnabled = settings.enabled
                            equalizerGainsDb = settings.gainsDb
                            parametricFilters = settings.parametricFilters
                            bassDb = settings.bassDb
                            trebleDb = settings.trebleDb
                            vocalDb = settings.vocalDb
                            preampDb = settings.preampDb
                            autoHeadroomEnabled = settings.autoHeadroomEnabled
                        }
                        personalPresetMessage = "Applied: ${preset.name}"
                    },
                    onFavorite = { preset ->
                        personalPresets = personalPresetStore.setFavorite(preset.id, !preset.isFavorite)
                        personalPresetMessage = if (preset.isFavorite) "Removed from favorites." else "Added to favorites."
                    },
                    onCategoryChange = { preset, category ->
                        personalPresets = personalPresetStore.updateCategory(preset.id, category)
                        personalPresetMessage = "Category updated."
                    },
                    onRename = { preset ->
                        presetToRename = preset
                        personalPresetNameDraft = preset.name
                        personalPresetDialogError = null
                        showRenamePersonalPresetDialog = true
                    },
                    onDuplicate = { preset ->
                        runCatching { personalPresetStore.duplicate(preset.id) }
                            .onSuccess {
                                personalPresets = personalPresetStore.loadAll()
                                personalPresetMessage = "Preset duplicated."
                            }
                            .onFailure {
                                personalPresetMessage = it.message ?: "Could not duplicate preset."
                            }
                    },
                    onDelete = { preset -> presetToDelete = preset }
                )
            }

            StudioSection.OS_ULTRA -> {
                if (isDevelopmentBuild) {
                    OsUltraDevelopmentNotice()
                }
                if (canAccessOsUltra) {
                    OsUltraCard(
                        processorAvailable = virtualSurroundProcessor != null,
                        isPlaying = isPlaying,
                        enabled = surroundEnabled,
                        intensityPercent = surroundIntensityPercent,
                        outputProfile = surroundOutputProfile,
                        hasReceivedPcmAudio = surroundHasReceivedPcmAudio,
                        hasAppliedEffect = surroundHasAppliedEffect,
                        supportsStereoPcm = surroundSupportsStereoPcm,
                        onEnabledChange = { enabled ->
                            // The spatial stage is independent. Enabling it must
                            // never clear or bypass the selected EQ preset.
                            virtualSurroundProcessor?.setEnabled(enabled)
                            surroundEnabled = enabled
                            surroundHasAppliedEffect = false
                        },
                        onIntensityChange = { value ->
                            virtualSurroundProcessor?.setIntensityPercent(value)
                            surroundIntensityPercent = virtualSurroundProcessor?.snapshot()?.intensityPercent
                                ?: surroundIntensityPercent
                            surroundHasAppliedEffect = false
                        },
                        onOutputProfileChange = { profile ->
                            virtualSurroundProcessor?.setOutputProfile(profile)
                            surroundOutputProfile = virtualSurroundProcessor?.snapshot()?.outputProfile
                                ?: surroundOutputProfile
                            surroundHasAppliedEffect = false
                        }
                    )
                } else {
                    PremiumMembershipGateCard(isOwnerTeamMember = membershipStatus.hasOwnerTeamAccess)
                }

                Text(
                    text = "External streaming compatibility: the selected OS ULTRA tonal profile is reduced to the device's native EQ bands. Spatial widening/reflection is processed only by Outer Sonic's Internal Player.",
                    color = SonicColors.textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
                PresetLibraryCard(
                    tier = PresetTier.PREMIUM,
                    processorAvailable = equalizerProcessor != null,
                    osUltraProcessorAvailable = virtualSurroundProcessor != null,
                    selectedPresetId = selectedPresetId,
                    membershipStatus = membershipStatus,
                    isDevelopmentBuild = isDevelopmentBuild,
                    onPresetSelected = ::applyBuiltInPreset
                )
            }

            StudioSection.TOOLS -> {
            ActiveOutputRouteCard(
                isPlaying = isPlaying,
                routedOutputs = routedOutputs
            )

            AiPickupCard(
                outputs = outputs,
                selectedOutput = selectedOutput,
                recommendation = deviceRecommendation,
                savedProfile = savedDeviceProfile,
                processorAvailable = equalizerProcessor != null,
                lastAppliedProfileName = lastAppliedProfileName,
                onSelectOutput = { output ->
                    selectedOutputKey = DeviceAudioProfileKey.forOutput(output)
                    lastAppliedProfileName = null
                },
                onRefreshOutputs = onRefreshOutputs,
                onApplyProfile = {
                    val output = selectedOutput
                    val profile = deviceRecommendation
                    val processor = equalizerProcessor
                    if (output != null && profile != null && processor != null) {
                        clearSelectedPresetId()
                        processor.applyDeviceProfile(profile)
                        virtualSurroundProcessor?.applyDeviceProfile(profile)
                        profileStore.save(output, profile)
                        savedDeviceProfile = profile
                        processor.snapshot().let { settings ->
                            equalizerEnabled = settings.enabled
                            equalizerGainsDb = settings.gainsDb
                            bassDb = settings.bassDb
                            trebleDb = settings.trebleDb
                            vocalDb = settings.vocalDb
                            preampDb = settings.preampDb
                            autoHeadroomEnabled = settings.autoHeadroomEnabled
                            parametricFilters = settings.parametricFilters
                        }
                        virtualSurroundProcessor?.snapshot()?.let { settings ->
                            surroundEnabled = settings.enabled
                            surroundIntensityPercent = settings.intensityPercent
                            surroundOutputProfile = settings.outputProfile
                        }
                        surroundHasAppliedEffect = false
                        lastAppliedProfileName = profile.name
                    }
                },
                onApplySavedProfile = {
                    val profile = savedDeviceProfile
                    val processor = equalizerProcessor
                    if (profile != null && processor != null) {
                        clearSelectedPresetId()
                        processor.applyDeviceProfile(profile)
                        virtualSurroundProcessor?.applyDeviceProfile(profile)
                        processor.snapshot().let { settings ->
                            equalizerEnabled = settings.enabled
                            equalizerGainsDb = settings.gainsDb
                            bassDb = settings.bassDb
                            trebleDb = settings.trebleDb
                            vocalDb = settings.vocalDb
                            preampDb = settings.preampDb
                            autoHeadroomEnabled = settings.autoHeadroomEnabled
                            parametricFilters = settings.parametricFilters
                        }
                        virtualSurroundProcessor?.snapshot()?.let { settings ->
                            surroundEnabled = settings.enabled
                            surroundIntensityPercent = settings.intensityPercent
                            surroundOutputProfile = settings.outputProfile
                        }
                        surroundHasAppliedEffect = false
                        lastAppliedProfileName = profile.name
                    }
                },
                onSaveCurrentProfile = {
                    val output = selectedOutput
                    val processor = equalizerProcessor
                    if (output != null && processor != null) {
                        val settings = processor.snapshot()
                        val spatialSettings = virtualSurroundProcessor?.snapshot()
                        val customProfile = DeviceAudioProfile(
                            id = "custom-" + DeviceAudioProfileKey.forOutput(output),
                            name = "My Profile — " + output.name,
                            description = "Your saved equalizer and tone-enhancer settings for this output.",
                            reason = "Saved locally on this device. Android output name: " + output.name,
                            equalizerGainsDb = settings.gainsDb,
                            bassDb = settings.bassDb,
                            trebleDb = settings.trebleDb,
                            vocalDb = settings.vocalDb,
                            preampDb = settings.preampDb,
                            autoHeadroomEnabled = settings.autoHeadroomEnabled,
                            parametricFilters = settings.parametricFilters,
                            enabled = settings.enabled,
                            surroundEnabled = spatialSettings?.enabled ?: false,
                            surroundIntensityPercent = spatialSettings?.intensityPercent ?: 40f,
                            surroundOutputProfile = spatialSettings?.outputProfile
                                ?: OsUltraOutputProfile.GENERAL_STEREO
                        )
                        profileStore.save(output, customProfile)
                        savedDeviceProfile = customProfile
                        lastAppliedProfileName = customProfile.name
                    }
                }
            )

            }
        }

    }


    if (showSavePersonalPresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePersonalPresetDialog = false },
            title = { Text("Save personal preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = personalPresetNameDraft,
                        onValueChange = {
                            personalPresetNameDraft = it
                            personalPresetDialogError = null
                        },
                        label = { Text("Preset name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PersonalPresetCategoryPicker(
                        selected = personalPresetCategoryDraft,
                        onSelected = {
                            personalPresetCategoryDraft = it
                            personalPresetDialogError = null
                        }
                    )
                    personalPresetDialogError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "Saved only on this device. Includes graphic EQ, tone, preamp, headroom and parametric filters.",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val processor = equalizerProcessor
                        if (processor == null) {
                            personalPresetDialogError = "Audio processor is not ready."
                        } else {
                            runCatching {
                                personalPresetStore.create(
                                    name = personalPresetNameDraft,
                                    category = personalPresetCategoryDraft,
                                    settings = PersonalPresetSettings.from(processor.snapshot())
                                )
                            }.onSuccess {
                                personalPresets = personalPresetStore.loadAll()
                                personalPresetMessage = "Personal preset saved."
                                showSavePersonalPresetDialog = false
                            }.onFailure {
                                personalPresetDialogError = it.message ?: "Could not save preset."
                            }
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSavePersonalPresetDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenamePersonalPresetDialog) {
        AlertDialog(
            onDismissRequest = { showRenamePersonalPresetDialog = false },
            title = { Text("Rename personal preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = personalPresetNameDraft,
                        onValueChange = {
                            personalPresetNameDraft = it
                            personalPresetDialogError = null
                        },
                        label = { Text("Preset name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    personalPresetDialogError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = presetToRename
                        if (target == null) {
                            showRenamePersonalPresetDialog = false
                        } else {
                            runCatching {
                                personalPresetStore.rename(target.id, personalPresetNameDraft)
                            }.onSuccess {
                                personalPresets = personalPresetStore.loadAll()
                                personalPresetMessage = "Preset renamed."
                                showRenamePersonalPresetDialog = false
                                presetToRename = null
                            }.onFailure {
                                personalPresetDialogError = it.message ?: "Could not rename preset."
                            }
                        }
                    }
                ) { Text("Save name") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRenamePersonalPresetDialog = false
                    presetToRename = null
                }) { Text("Cancel") }
            }
        )
    }

    presetToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { presetToDelete = null },
            title = { Text("Delete personal preset?") },
            text = { Text("Delete \"${target.name}\" from this device? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        personalPresets = personalPresetStore.delete(target.id)
                        personalPresetMessage = "Preset deleted."
                        presetToDelete = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { presetToDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (showStreamDialog) {
        AlertDialog(
            onDismissRequest = { showStreamDialog = false },
            title = { Text("Direct HTTPS stream") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = streamUrl,
                        onValueChange = {
                            streamUrl = it
                            streamValidationError = null
                        },
                        label = { Text("Media URL") },
                        placeholder = { Text("https://example.com/audio.m3u8") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    streamValidationError?.let { error ->
                        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "Online only: enter a direct HTTPS media URL, not a webpage. The stream needs internet and is not downloaded or cached. For offline playback, use Open audio/video and select media stored on this device.",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val uri = runCatching { Uri.parse(streamUrl.trim()) }.getOrNull()
                        if (uri == null || uri.scheme != "https" || uri.host.isNullOrBlank()) {
                            streamValidationError = "Enter a valid HTTPS media URL."
                        } else {
                            val title = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: uri.host.orEmpty()
                            val item = MediaItem.Builder()
                                .setUri(uri)
                                .setMediaMetadata(
                                    MediaMetadata.Builder().setTitle(title).build()
                                )
                                .build()
                            runAfterNotificationPermission {
                                controller?.setMediaItem(item)
                                controller?.prepare()
                                controller?.play()
                                showStreamDialog = false
                            }
                        }
                    }
                ) {
                    Text("PLAY")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStreamDialog = false }) {
                    Text("CANCEL")
                }
            }
        )
    }
}



@Composable
private fun ActiveOutputRouteCard(
    isPlaying: Boolean,
    routedOutputs: List<OutputDevice>?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.76f))
    ) {
        Column(
            modifier = Modifier.padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "ADAPTIVE INTEGRATION",
                    color = SonicColors.turquoise,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                ContextualHelpButton(
                    title = "Active output route",
                    message = "The route shown here comes from the AudioTrack used by Media3 while the Internal Player is playing. Before playback, or while Android has not reported a route, the route remains unknown rather than guessed from connected devices. Matching this route to the output inventory selects an AI Pickup target only; it never applies a profile automatically.",
                    testTag = "contextual_help_active_route"
                )
            }
            Text(
                "Internal Player output route",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            when {
                !isPlaying -> {
                    Text(
                        "Start playback to read the route reported by the player's AudioTrack.",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                routedOutputs.isNullOrEmpty() -> {
                    Text(
                        "AudioTrack has not reported a routed output yet. The route remains unknown rather than inferred from connected devices.",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                else -> {
                    routedOutputs.forEach { output ->
                        Text(
                            "${output.name} · ${output.kind.title}",
                            color = SonicColors.ice,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        "Read from the AudioTrack used by Media3. The matching AI Pickup device is selected automatically when available; sound profiles are not applied automatically.",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun AiPickupCard(
    outputs: List<OutputDevice>,
    selectedOutput: OutputDevice?,
    recommendation: DeviceAudioProfile?,
    savedProfile: DeviceAudioProfile?,
    processorAvailable: Boolean,
    lastAppliedProfileName: String?,
    onSelectOutput: (OutputDevice) -> Unit,
    onRefreshOutputs: () -> Unit,
    onApplyProfile: () -> Unit,
    onApplySavedProfile: () -> Unit,
    onSaveCurrentProfile: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "AI PICKUP",
                    color = SonicColors.electricCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                ContextualHelpButton(
                    title = "AI Pickup",
                    message = "AI Pickup selects a conservative starting profile from Android-reported output type and, for Bluetooth, the reported product name. It does not analyse the audio signal or measure headphone or speaker frequency response. A matching active AudioTrack route can select the recommendation target, but the profile is only applied after you press Apply. Treat generic TWS and speaker suggestions as starting points, not model-specific calibration.",
                    testTag = "contextual_help_ai_pickup"
                )
            }
            Text(
                "Device-aware sound recommendation",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Choose an output reported by Android. Outer Sonic creates a conservative local profile from its output category and reported product name.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )

            Box {
                OutlinedButton(
                    onClick = { menuExpanded = true },
                    enabled = outputs.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Text(
                        selectedOutput?.let { "${it.name} · ${it.kind.title}" }
                            ?: "No audio output detected",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    outputs.forEach { output ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(output.name)
                                    Text(
                                        output.kind.title,
                                        color = SonicColors.textSecondary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            },
                            onClick = {
                                onSelectOutput(output)
                                menuExpanded = false
                            }
                        )
                    }
                }
            }

            if (recommendation == null) {
                Text(
                    "Connect or refresh an audio output in Device Center to create a profile recommendation.",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = onRefreshOutputs,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Text("REFRESH OUTPUTS")
                }
            } else {
                Text(
                    recommendation.name,
                    color = SonicColors.ice,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    recommendation.description,
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    recommendation.reason,
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
                Button(
                    onClick = onApplyProfile,
                    enabled = processorAvailable,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SonicColors.electricCyan,
                        contentColor = SonicColors.background
                    )
                ) {
                    Text("APPLY RECOMMENDED PROFILE", fontWeight = FontWeight.Bold)
                }

                savedProfile?.let { saved ->
                    Text(
                        "Saved for this output: " + saved.name,
                        color = SonicColors.turquoise,
                        style = MaterialTheme.typography.labelSmall
                    )
                    OutlinedButton(
                        onClick = onApplySavedProfile,
                        enabled = processorAvailable,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Text("APPLY SAVED PROFILE")
                    }
                } ?: Text(
                    "No saved profile for this output yet.",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )

                OutlinedButton(
                    onClick = onSaveCurrentProfile,
                    enabled = processorAvailable && selectedOutput != null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Text("SAVE CURRENT SOUND SETTINGS")
                }

                lastAppliedProfileName?.let { applied ->
                    Text(
                        "Applied to Internal Player: $applied",
                        color = SonicColors.turquoise,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            if (outputs.isNotEmpty()) {
                Text(
                    "Profiles are stored locally by output type and reported product name. Android device IDs can change. Available outputs are not proof of the active route; Bluetooth names may be generic and profiles are not acoustic measurements.",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun PremiumMembershipGateCard(isOwnerTeamMember: Boolean) {
    SonicGlassPanel {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SonicPulseIndicator(active = false)
            SonicSectionCaption("OS ULTRA · MEMBER ACCESS")
        }
        Text(
            "Unlock Outer Sonic's flagship sound space",
            color = SonicColors.textPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            if (isOwnerTeamMember) {
                "Your team account does not currently have the OS ULTRA permission. Ask the primary Owner to grant ACCESS OS ULTRA. Team membership alone does not unlock this workspace."
            } else {
                "OS ULTRA brings together Outer Sonic's advanced member presets and spatial tools. Access requires an active, verified Premium membership or an explicit OS ULTRA permission granted by the primary Owner to a special team member. Open MORE → ACCOUNT to see your current status."
            },
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun OsUltraDevelopmentNotice() {
    SonicGlassPanel {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SonicPulseIndicator(active = true)
            SonicSectionCaption("DEVELOPMENT ACCESS · AUTOMATICALLY OPEN")
        }
        Text(
            "OS ULTRA is temporarily open in this development build so the Owner and engineering team can test every currently implemented feature without Premium Billing or team invitations.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            "This automatic access is available only in Debug/development builds. Release/final builds enforce the account rules: primary Owner, explicitly authorized Owner Team members, or verified Premium subscribers. Planned features remain unavailable until implemented.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun OsUltraCard(
    processorAvailable: Boolean,
    isPlaying: Boolean,
    enabled: Boolean,
    intensityPercent: Float,
    outputProfile: OsUltraOutputProfile,
    hasReceivedPcmAudio: Boolean,
    hasAppliedEffect: Boolean,
    supportsStereoPcm: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onOutputProfileChange: (OsUltraOutputProfile) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            "OS ULTRA",
                            color = SonicColors.electricCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp
                        )
                        ContextualHelpButton(
                            title = "OS ULTRA v1",
                            message = "OS ULTRA v1 uses conservative stereo widening and a short side reflection on supported stereo PCM16 frames inside the Internal Player. It is not HRTF, binaural rendering, Dolby Atmos or discrete multichannel surround. Mono, multichannel and compressed passthrough paths are not processed by this v1 effect. External Audio can map tonal EQ only; spatial widening and reflection stay inside Internal Player.",
                            testTag = "contextual_help_os_ultra"
                        )
                    }
                    Text(
                        "Immersive stereo stage · v1",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                androidx.compose.material3.Switch(
                    checked = enabled,
                    onCheckedChange = onEnabledChange,
                    enabled = processorAvailable
                )
            }

            Text(
                "A wider stereo presentation using mid/side shaping and a subtle 5 ms delayed-side reflection. " +
                    "This current v1 is not Dolby processing, HRTF/binaural rendering, or a discrete 5.1-channel decoder.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("SPACE INTENSITY", color = SonicColors.textPrimary, style = MaterialTheme.typography.labelMedium)
                Text(
                    "${intensityPercent.roundToInt()}%",
                    color = SonicColors.electricCyan,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            SyncedSlider(
                value = intensityPercent.coerceIn(0f, 100f),
                onValueChange = onIntensityChange,
                valueRange = 0f..100f,
                steps = 9,
                enabled = processorAvailable
            )

            Text(
                "OUTPUT TUNING PROFILE · CANDIDATE",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.labelMedium
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                OsUltraOutputProfile.values().forEach { profile ->
                    OutlinedButton(
                        onClick = { onOutputProfileChange(profile) },
                        enabled = processorAvailable,
                        border = BorderStroke(
                            1.dp,
                            if (profile == outputProfile) SonicColors.electricCyan else SonicColors.border
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (profile == outputProfile) {
                                SonicColors.electricCyan.copy(alpha = 0.12f)
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (profile == outputProfile) {
                                SonicColors.electricCyan
                            } else {
                                SonicColors.textSecondary
                            }
                        )
                    ) {
                        Text(profile.label, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
            Text(
                outputProfile.description + " Values are provisional; physical route testing is still required.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )

            Text(
                when {
                    !processorAvailable -> "Connecting to the audio engine…"
                    !isPlaying -> "Start Internal Player playback to verify the stereo PCM processing path."
                    !supportsStereoPcm -> "Waiting for stereo PCM16. Mono, multichannel, and compressed passthrough paths are bypassed."
                    !hasReceivedPcmAudio -> "Stereo PCM16 is configured; waiting for audio frames."
                    enabled && intensityPercent > 0f && hasAppliedEffect ->
                        "Active: OS ULTRA is processing to stereo PCM16 frames."
                    enabled && intensityPercent > 0f ->
                        "OS ULTRA is enabled; waiting for supported PCM audio frames."
                    else -> "Stereo PCM16 has reached the processor; OS ULTRA is currently bypassed."
                },
                color = if (enabled && intensityPercent > 0f && hasAppliedEffect && supportsStereoPcm) {
                    SonicColors.turquoise
                } else {
                    SonicColors.textSecondary
                },
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun SoundStudioBrandHeader(sectionLabel: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SonicAnimatedSpectrum(Modifier.size(width = 66.dp, height = 28.dp), barCount = 10, minHeight = 5, maxHeight = 24)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("OUTER SONIC", color = SonicColors.textPrimary, fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            Text("SOUND STUDIO", color = SonicColors.turquoise, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        }
        Spacer(Modifier.weight(1f))
        Text(sectionLabel, color = SonicColors.electricCyan, fontSize = 9.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
    }
}

@Composable
internal fun StudioSectionNavigation(
    selected: StudioSection,
    onSelected: (StudioSection) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        StudioSection.entries.forEach { section ->
            val isSelected = section == selected
            Button(
                onClick = { onSelected(section) },
                modifier = Modifier.width(78.dp).height(44.dp).semantics {
                    contentDescription = section.label
                    this.selected = isSelected
                    role = Role.Tab
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isSelected) SonicColors.electricCyan.copy(alpha = 0.72f)
                    else SonicColors.glassBorder.copy(alpha = 0.42f)
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 4.dp,
                    vertical = 0.dp
                ),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSelected) {
                        SonicColors.electricCyan.copy(alpha = 0.17f)
                    } else {
                        SonicColors.glassSurface.copy(alpha = 0.58f)
                    },
                    contentColor = if (isSelected) {
                        SonicColors.electricCyan
                    } else {
                        SonicColors.textSecondary
                    }
                )
            ) {
                Text(
                    section.label,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PresetLibraryCard(
    tier: PresetTier,
    processorAvailable: Boolean,
    osUltraProcessorAvailable: Boolean = false,
    selectedPresetId: String?,
    membershipStatus: PremiumMembershipStatus,
    isDevelopmentBuild: Boolean,
    onPresetSelected: (EqualizerPreset) -> Unit
) {
    val canApplyPreset: (EqualizerPreset) -> Boolean = { preset ->
        PremiumAccessPolicy.canApply(preset, membershipStatus, isDevelopmentBuild) &&
            (preset.osUltraIntensityPercent == null || osUltraProcessorAvailable)
    }
    val selectedPreset = EqualizerPreset.entries.firstOrNull {
        it.tier == tier && it.id == selectedPresetId && canApplyPreset(it)
    }
    val presets = EqualizerPreset.entries.filter { it.tier == tier }
    val isPremium = tier == PresetTier.PREMIUM

    SonicGlassPanel {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                SonicSectionCaption(if (isPremium) "OS ULTRA · MEMBER COLLECTION" else "FREE SOUND COLLECTION")
                Text(if (isPremium) "Outer Sonic flagship sound recipes" else "Ready-to-use sound profiles",
                    color = SonicColors.textPrimary, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text("${presets.size} ${if (isPremium) "OS ULTRA recipes" else "ready presets"}",
                    color = SonicColors.turquoise, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            SonicAnimatedSpectrum(Modifier.size(width = 72.dp, height = 28.dp), barCount = 10, minHeight = 4, maxHeight = 24)
        }
        PresetSection(
            title = when {
                !isPremium -> "AVAILABLE · EVERYDAY LISTENING"
                isDevelopmentBuild -> "DEVELOPMENT BUILD · OPEN FOR QA"
                membershipStatus.hasOwnerTeamPermission(com.outersonic.app.account.OwnerTeamPermission.ACCESS_OS_ULTRA) && !membershipStatus.hasPremiumAccess -> "OWNER TEAM ACCESS · SELECT TO APPLY"
                membershipStatus.hasPremiumAccess -> "MEMBERSHIP ACTIVE · SELECT TO APPLY"
                else -> "LOCKED · VERIFIED MEMBERSHIP REQUIRED"
            },
            presets = presets,
            processorAvailable = processorAvailable,
            osUltraProcessorAvailable = osUltraProcessorAvailable,
            selectedPreset = selectedPreset,
            canApplyPreset = canApplyPreset,
            onPresetSelected = onPresetSelected
        )
        Text(
            if (isPremium) {
                if (isDevelopmentBuild) {
                    "Development build: currently implemented OS ULTRA controls and available Premium candidate presets are open automatically for engineering and listening QA. This bypass is compiled out of Release builds. Recipes still marked Planned remain unavailable."
                } else if (membershipStatus.hasOwnerTeamPermission(com.outersonic.app.account.OwnerTeamPermission.ACCESS_OS_ULTRA) && !membershipStatus.hasPremiumAccess) {
                    "Your Owner granted OS ULTRA workspace access. Only the permissions assigned to your team account are available. Planned recipes remain unavailable."
                } else if (membershipStatus.hasPremiumAccess) {
                    "Verified Premium membership is active. Available OS ULTRA recipes apply immediately when selected. Planned recipes remain unavailable until their required DSP modules are implemented and validated."
                } else {
                    "OS ULTRA recipes require an active, verified Premium membership or an explicitly granted Owner Team permission. Account sign-in, Play Billing and purchase restoration are not available in this build."
                }
            } else {
                "Free presets apply to supported PCM playback in Outer Sonic's Internal Player. Third-party apps are not claimed as processed."
            },
            color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall
        )
        Text("Original candidate EQ recipes; not measured headphone correction or acoustic calibration.",
            color = SonicColors.textSecondary.copy(alpha = 0.82f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PresetSection(
    title: String,
    presets: List<EqualizerPreset>,
    processorAvailable: Boolean,
    osUltraProcessorAvailable: Boolean,
    selectedPreset: EqualizerPreset?,
    canApplyPreset: (EqualizerPreset) -> Boolean,
    onPresetSelected: (EqualizerPreset) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = SonicColors.electricCyan, fontSize = 10.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 1.0.sp)
        presets.chunked(2).forEach { presetRow ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                presetRow.forEach { preset ->
                    PresetTile(
                        modifier = Modifier.weight(1f),
                        preset = preset,
                        selected = selectedPreset == preset,
                        processorAvailable = processorAvailable,
                        osUltraProcessorAvailable = osUltraProcessorAvailable,
                        isApplicable = canApplyPreset(preset),
                        onClick = { onPresetSelected(preset) }
                    )
                }
                if (presetRow.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PresetTile(
    modifier: Modifier,
    preset: EqualizerPreset,
    selected: Boolean,
    processorAvailable: Boolean,
    osUltraProcessorAvailable: Boolean,
    isApplicable: Boolean,
    onClick: () -> Unit
) {
    val canApply = processorAvailable && isApplicable
    val stateLabel = when {
        selected -> "SELECTED"
        preset.availability == PresetAvailability.PLANNED -> "PLANNED"
        preset.availability == PresetAvailability.PERSONAL_ONLY -> "PERSONAL"
        preset.osUltraIntensityPercent != null && !osUltraProcessorAvailable -> "OS ULTRA DSP UNAVAILABLE"
        canApply && preset.tier == PresetTier.PREMIUM -> "OS ULTRA · MEMBER"
        preset.tier == PresetTier.PREMIUM -> "OS ULTRA · LOCKED"
        else -> "FREE"
    }
    Card(
        modifier = modifier.clickable(enabled = canApply, onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(
            1.dp,
            if (selected) SonicColors.electricCyan else SonicColors.border
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) SonicColors.electricCyan.copy(alpha = 0.10f)
            else SonicColors.glassSurface.copy(alpha = 0.72f)
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    preset.label,
                    modifier = Modifier.weight(1f),
                    color = if (selected) SonicColors.electricCyan else SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                stateLabel,
                color = if (canApply) SonicColors.turquoise else SonicColors.textSecondary,
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                "${preset.category.label} · ${preset.description}" +
                    (preset.osUltraIntensityPercent?.let {
                        " · Internal Player OS ULTRA v1 starts at ${it.toInt()}%"
                    } ?: ""),
                color = SonicColors.textSecondary,
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (preset.availability != PresetAvailability.AVAILABLE) {
                Text(
                    preset.availability.label,
                    color = SonicColors.textSecondary,
                    fontSize = 9.sp
                )
            }
            PresetSpectrumPreview(preset.gainsDb, selected)
        }
    }
}


@UnstableApi
@Composable
private fun PersonalPresetLibraryCard(
    presets: List<PersonalAudioPreset>,
    processorAvailable: Boolean,
    message: String?,
    onSaveCurrent: () -> Unit,
    onApply: (PersonalAudioPreset) -> Unit,
    onFavorite: (PersonalAudioPreset) -> Unit,
    onCategoryChange: (PersonalAudioPreset, PresetCategory) -> Unit,
    onRename: (PersonalAudioPreset) -> Unit,
    onDuplicate: (PersonalAudioPreset) -> Unit,
    onDelete: (PersonalAudioPreset) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("PERSONAL PRESETS", color = SonicColors.electricCyan, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                Text("Your saved sound signatures", color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${presets.size}/${PersonalPresetStore.MAX_PRESETS} saved locally",
                    color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = onSaveCurrent,
                enabled = processorAvailable && presets.size < PersonalPresetStore.MAX_PRESETS,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("SAVE CURRENT SOUND") }
            message?.let {
                Text(it, color = SonicColors.turquoise, style = MaterialTheme.typography.labelSmall)
            }
            if (presets.isEmpty()) {
                Text(
                    "No personal presets yet. Shape your sound above, then save it here.",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                presets.forEach { preset ->
                    PersonalPresetTile(
                        preset = preset,
                        processorAvailable = processorAvailable,
                        onApply = { onApply(preset) },
                        onFavorite = { onFavorite(preset) },
                        onCategoryChange = { onCategoryChange(preset, it) },
                        onRename = { onRename(preset) },
                        onDuplicate = { onDuplicate(preset) },
                        onDelete = { onDelete(preset) }
                    )
                }
            }
            Text(
                "Personal presets stay on this device. Cloud sync and import/export are not enabled.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@UnstableApi
@Composable
private fun PersonalPresetTile(
    preset: PersonalAudioPreset,
    processorAvailable: Boolean,
    onApply: () -> Unit,
    onFavorite: () -> Unit,
    onCategoryChange: (PresetCategory) -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var categoryMenuExpanded by remember(preset.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SonicColors.glassSurface.copy(alpha = 0.76f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(preset.name, color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${preset.category.label} · ${preset.settings.gainsDb.size}-band recipe",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            if (preset.isFavorite) {
                Text("FAVORITE", color = SonicColors.turquoise, fontSize = 8.sp,
                    fontWeight = FontWeight.ExtraBold)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = onApply,
                enabled = processorAvailable,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            ) { Text("APPLY") }
            TextButton(onClick = onFavorite, modifier = Modifier.weight(1f)) {
                Text(if (preset.isFavorite) "UNFAVORITE" else "FAVORITE")
            }
            Box(modifier = Modifier.weight(1f)) {
                TextButton(onClick = { categoryMenuExpanded = true }) { Text("CATEGORY") }
                DropdownMenu(
                    expanded = categoryMenuExpanded,
                    onDismissRequest = { categoryMenuExpanded = false }
                ) {
                    PresetCategory.entries.filter { it != PresetCategory.PERSONAL }.forEach { category ->
                        DropdownMenuItem(
                            text = { Text(category.label) },
                            onClick = {
                                categoryMenuExpanded = false
                                onCategoryChange(category)
                            }
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = onRename, modifier = Modifier.weight(1f)) { Text("RENAME") }
            TextButton(onClick = onDuplicate, modifier = Modifier.weight(1f)) { Text("DUPLICATE") }
            TextButton(onClick = onDelete, modifier = Modifier.weight(1f)) { Text("DELETE") }
        }
    }
}

@Composable
private fun PersonalPresetCategoryPicker(
    selected: PresetCategory,
    onSelected: (PresetCategory) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("CATEGORY: ${selected.label}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PresetCategory.entries.filter { it != PresetCategory.PERSONAL }.forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.label) },
                    onClick = {
                        expanded = false
                        onSelected(category)
                    }
                )
            }
        }
    }
}

@Composable
private fun PresetSpectrumPreview(gainsDb: List<Float>, selected: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().height(22.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        gainsDb.forEach { gain ->
            Box(
                modifier = Modifier.weight(1f)
                    .height((6f + abs(gain).coerceAtMost(7f) * 1.4f).dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) SonicColors.electricCyan else SonicColors.turquoise.copy(alpha = 0.65f))
            )
        }
    }
}

private val EQ_BAND_LABELS = listOf(
    "31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz",
    "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"
)

@UnstableApi
@Composable
private fun EqualizerCard(
    processorAvailable: Boolean,
    enabled: Boolean,
    gainsDb: List<Float>,
    onEnabledChange: (Boolean) -> Unit,
    onGainChange: (Int, Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            "10-BAND EQUALIZER",
                            color = SonicColors.electricCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp
                        )
                        ContextualHelpButton(
                            title = "10-band equalizer",
                            message = "The ten sliders adjust frequency bands from 31 Hz to 16 kHz. Positive gain boosts increase signal level and can use up digital headroom; start with small changes and compare at matched loudness. This equalizer processes supported PCM playback in the Internal Player, not all Android apps system-wide.",
                            testTag = "contextual_help_graphic_eq"
                        )
                    }
                    Text(
                        if (processorAvailable) "PCM audio processor" else "Connecting audio engine…",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                androidx.compose.material3.Switch(
                    checked = enabled,
                    onCheckedChange = onEnabledChange,
                    enabled = processorAvailable
                )
            }

            Text(
                "31 Hz — 16 kHz",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                EQ_BAND_LABELS.forEachIndexed { index, label ->
                    VerticalEqFader(
                        label = label,
                        gainDb = gainsDb.getOrElse(index) { 0f },
                        enabled = processorAvailable && enabled,
                        onGainChange = { onGainChange(index, it) }
                    )
                }
            }
            Text(
                "Adjustments are applied to supported PCM playback in the Internal Player. Other apps and system-wide audio are not modified.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}



@UnstableApi
@Composable
private fun VerticalEqFader(
    label: String,
    gainDb: Float,
    enabled: Boolean,
    onGainChange: (Float) -> Unit
) {
    val minimum = TenBandEqualizerProcessor.MIN_GAIN_DB
    val maximum = TenBandEqualizerProcessor.MAX_GAIN_DB
    val currentGain by rememberUpdatedState(gainDb)
    val latestOnGainChange by rememberUpdatedState(onGainChange)

    Column(
        modifier = Modifier.width(46.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
                .semantics {
                    contentDescription = "$label equalizer gain"
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        gainDb,
                        minimum..maximum,
                        47
                    )
                    setProgress { requested ->
                        if (enabled) {
                            latestOnGainChange(requested.coerceIn(minimum, maximum))
                        }
                        enabled
                    }
                }
                .pointerInput(enabled, minimum, maximum) {
                    if (enabled) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val inset = 9.dp.toPx()
                            val trackHeight = (size.height - inset * 2f).coerceAtLeast(1f)

                            fun updateFromY(y: Float) {
                                val normalized = (1f - (y - inset) / trackHeight)
                                    .coerceIn(0f, 1f)
                                latestOnGainChange(
                                    (minimum + normalized * (maximum - minimum))
                                        .coerceIn(minimum, maximum)
                                )
                            }

                            updateFromY(down.position.y)
                            var pressed = true
                            while (pressed) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { change ->
                                    if (change.pressed) {
                                        updateFromY(change.position.y)
                                        change.consume()
                                    }
                                }
                                pressed = event.changes.any { it.pressed }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val inset = 9.dp.toPx()
                val trackTop = inset
                val trackBottom = size.height - inset
                val trackHeight = (trackBottom - trackTop).coerceAtLeast(1f)
                val centerX = size.width / 2f
                val zeroY = trackBottom -
                    ((0f - minimum) / (maximum - minimum)) * trackHeight
                val normalized = ((currentGain - minimum) / (maximum - minimum))
                    .coerceIn(0f, 1f)
                val thumbY = trackBottom - normalized * trackHeight

                drawLine(
                    color = SonicColors.glassBorder.copy(alpha = 0.82f),
                    start = Offset(centerX, trackTop),
                    end = Offset(centerX, trackBottom),
                    strokeWidth = 4.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                drawLine(
                    color = SonicColors.turquoise.copy(alpha = 0.70f),
                    start = Offset(centerX - 13.dp.toPx(), zeroY),
                    end = Offset(centerX + 13.dp.toPx(), zeroY),
                    strokeWidth = 1.dp.toPx()
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SonicColors.electricCyan.copy(alpha = if (enabled) 0.32f else 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(centerX, thumbY),
                        radius = 20.dp.toPx()
                    ),
                    radius = 20.dp.toPx(),
                    center = Offset(centerX, thumbY)
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = if (enabled) {
                            listOf(SonicColors.ice, SonicColors.electricCyan)
                        } else {
                            listOf(SonicColors.textSecondary, SonicColors.glassBorder)
                        }
                    ),
                    topLeft = Offset(centerX - 12.dp.toPx(), thumbY - 8.dp.toPx()),
                    size = Size(24.dp.toPx(), 16.dp.toPx()),
                    cornerRadius = CornerRadius(7.dp.toPx())
                )
            }
        }

        Text(
            label.removeSuffix(" Hz"),
            color = SonicColors.textPrimary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            String.format(java.util.Locale.US, "%+.1f", gainDb),
            color = if (enabled) SonicColors.electricCyan else SonicColors.textSecondary,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@UnstableApi
@Composable
private fun ParametricEqCard(
    processorAvailable: Boolean,
    masterEnabled: Boolean,
    filters: List<ParametricEqBand>,
    onFilterChange: (Int, ParametricEqBand) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("PARAMETRIC EQ", color = SonicColors.electricCyan, fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    ContextualHelpButton(
                        title = "Parametric EQ",
                        message = "Each of the five biquad bands can be enabled and tuned by filter type, frequency, Q or shelf slope, and gain. A peaking filter's Q controls its bandwidth; shelving filters use shelf slope. Larger positive boosts can reduce headroom. These filters apply only to supported PCM16 playback in the Internal Player.",
                        testTag = "contextual_help_parametric_eq"
                    )
                }
                Text("Five precision biquad bands", color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Peak filters use Q; shelf filters use shelf slope (S). All five bands feed automatic headroom. This development build exposes the controls; Premium billing is not yet active.",
                    color = SonicColors.textSecondary, style = MaterialTheme.typography.bodySmall
                )
            }
            filters.forEachIndexed { index, filter ->
                ParametricEqBandEditor(
                    index = index, filter = filter,
                    enabled = processorAvailable && masterEnabled,
                    onChange = { onFilterChange(index, it) }
                )
            }
            Text(
                if (!processorAvailable) "Connecting to the Internal Player audio processor…"
                else "Applied to supported PCM16 playback in the Internal Player only. Unsupported formats remain on the normal playback path.",
                color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@UnstableApi
@Composable
private fun ParametricEqBandEditor(
    index: Int,
    filter: ParametricEqBand,
    enabled: Boolean,
    onChange: (ParametricEqBand) -> Unit
) {
    var typeMenuExpanded by remember(index) { mutableStateOf(false) }
    val safe = filter.sanitized()
    val frequencyLog = log10(safe.frequencyHz)
    val frequencyLogRange = log10(ParametricEqBand.MIN_FREQUENCY_HZ)..
        log10(ParametricEqBand.MAX_FREQUENCY_HZ)
    val qRange = if (safe.type == ParametricFilterType.PEAK) {
        ParametricEqBand.MIN_Q..ParametricEqBand.MAX_PEAK_Q
    } else {
        ParametricEqBand.MIN_SHELF_SLOPE..ParametricEqBand.MAX_SHELF_SLOPE
    }

    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(SonicColors.glassSurface.copy(alpha = 0.76f)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("BAND ${index + 1}", color = SonicColors.textPrimary,
                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                Text(
                    if (safe.type == ParametricFilterType.PEAK) "Peaking bell filter" else "Shelving filter",
                    color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall
                )
            }
            androidx.compose.material3.Switch(
                checked = safe.enabled,
                onCheckedChange = { onChange(safe.copy(enabled = it)) },
                enabled = enabled
            )
        }
        OutlinedButton(
            onClick = { typeMenuExpanded = true }, enabled = enabled,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
        ) {
            Text("FILTER TYPE: ${safe.type.label}", color = SonicColors.electricCyan)
        }
        DropdownMenu(expanded = typeMenuExpanded, onDismissRequest = { typeMenuExpanded = false }) {
            ParametricFilterType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.label) },
                    onClick = {
                        typeMenuExpanded = false
                        val defaultQ = if (type == ParametricFilterType.PEAK) {
                            ParametricEqBand.DEFAULT_Q
                        } else ParametricEqBand.MAX_SHELF_SLOPE
                        onChange(safe.copy(type = type, q = defaultQ))
                    }
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("FREQUENCY", color = SonicColors.textPrimary, style = MaterialTheme.typography.labelMedium)
            Text("${safe.frequencyHz.roundToInt()} Hz", color = SonicColors.electricCyan,
                style = MaterialTheme.typography.labelSmall)
        }
        SyncedSlider(
            value = frequencyLog.coerceIn(frequencyLogRange.start, frequencyLogRange.endInclusive),
            onValueChange = { value -> onChange(safe.copy(frequencyHz = 10f.pow(value)).sanitized()) },
            valueRange = frequencyLogRange, steps = 79, enabled = enabled && safe.enabled
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (safe.type == ParametricFilterType.PEAK) "Q" else "SHELF SLOPE",
                color = SonicColors.textPrimary, style = MaterialTheme.typography.labelMedium)
            Text(String.format(java.util.Locale.US, "%.2f", safe.q),
                color = SonicColors.electricCyan, style = MaterialTheme.typography.labelSmall)
        }
        SyncedSlider(
            value = safe.q.coerceIn(qRange.start, qRange.endInclusive),
            onValueChange = { onChange(safe.copy(q = it).sanitized()) },
            valueRange = qRange, steps = if (safe.type == ParametricFilterType.PEAK) 96 else 13,
            enabled = enabled && safe.enabled
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("GAIN", color = SonicColors.textPrimary, style = MaterialTheme.typography.labelMedium)
            Text(String.format(java.util.Locale.US, "%+.1f dB", safe.gainDb),
                color = SonicColors.electricCyan, style = MaterialTheme.typography.labelSmall)
        }
        SyncedSlider(
            value = safe.gainDb,
            onValueChange = { onChange(safe.copy(gainDb = it).sanitized()) },
            valueRange = ParametricEqBand.MIN_GAIN_DB..ParametricEqBand.MAX_GAIN_DB,
            steps = 47, enabled = enabled && safe.enabled
        )
    }
}

@UnstableApi
@Composable
private fun PreampHeadroomCard(
    processorAvailable: Boolean,
    enabled: Boolean,
    manualPreampDb: Float,
    autoHeadroomEnabled: Boolean,
    effectivePreampDb: Float,
    limiterGainReductionDb: Float,
    onManualPreampChange: (Float) -> Unit,
    onAutoHeadroomChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("GAIN STAGING", color = SonicColors.electricCyan, fontSize = 10.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        ContextualHelpButton(
                            title = "Gain staging and headroom",
                            message = "Auto Headroom estimates the combined EQ and tone-filter response and reduces preamp gain to make room for boosts. Manual Preamp provides additional level adjustment. The limiter shown here is a sample-peak limiter with a smoothed release, not an oversampled true-peak limiter or a guarantee against every inter-sample peak. Keep levels conservative and listen for distortion.",
                            testTag = "contextual_help_gain_staging"
                        )
                    }
                    Text("Preamp & automatic headroom", color = SonicColors.textPrimary,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                androidx.compose.material3.Switch(
                    checked = autoHeadroomEnabled,
                    onCheckedChange = onAutoHeadroomChange,
                    enabled = processorAvailable && enabled
                )
            }
            Text("AUTO HEADROOM", color = SonicColors.turquoise, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
            Text(
                "When enabled, Outer Sonic scans the combined EQ and tone-filter response and automatically reduces preamp gain to make room for boosts.",
                color = SonicColors.textSecondary, style = MaterialTheme.typography.bodySmall
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("MANUAL PREAMP", color = SonicColors.textPrimary, style = MaterialTheme.typography.labelMedium)
                Text(String.format(java.util.Locale.US, "%+.1f dB", manualPreampDb),
                    color = SonicColors.electricCyan, style = MaterialTheme.typography.labelSmall)
            }
            SyncedSlider(
                value = manualPreampDb.coerceIn(TenBandEqualizerProcessor.MIN_PREAMP_DB, TenBandEqualizerProcessor.MAX_PREAMP_DB),
                onValueChange = onManualPreampChange,
                valueRange = TenBandEqualizerProcessor.MIN_PREAMP_DB..TenBandEqualizerProcessor.MAX_PREAMP_DB,
                steps = 35,
                enabled = processorAvailable && enabled
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("EFFECTIVE PREAMP", color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall)
                Text(String.format(java.util.Locale.US, "%+.1f dB", effectivePreampDb),
                    color = SonicColors.ice, style = MaterialTheme.typography.labelSmall)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("SAMPLE-PEAK LIMITER", color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall)
                Text(
                    if (limiterGainReductionDb < -0.05f) {
                        String.format(java.util.Locale.US, "%+.1f dB GR", limiterGainReductionDb)
                    } else {
                        "READY"
                    },
                    color = SonicColors.turquoise, style = MaterialTheme.typography.labelSmall
                )
            }
            Text(
                "Linked-channel, instant-attack sample-peak limiting with a smoothed release. This stage is not an oversampled true-peak limiter.",
                color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@UnstableApi
@Composable
private fun ToneEnhancerCard(
    processorAvailable: Boolean,
    enabled: Boolean,
    bassDb: Float,
    trebleDb: Float,
    vocalDb: Float,
    onBassChange: (Float) -> Unit,
    onTrebleChange: (Float) -> Unit,
    onVocalChange: (Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.glassSurface.copy(alpha = 0.84f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "TONE ENHANCERS",
                    color = SonicColors.electricCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp
                )
                ContextualHelpButton(
                    title = "Tone enhancers",
                    message = "Bass Booster is a low-shelf filter around 100 Hz, Vocal Enhancement focuses around 2.5 kHz, and Treble Enhancement is a high-shelf filter around 8 kHz. Each control is a separate gain stage. Strong boosts can sound harsh or consume headroom, so make small adjustments. The master DSP switch bypasses these stages.",
                    testTag = "contextual_help_tone_enhancers"
                )
            }
            Text(
                "Dedicated tone controls in addition to the 10-band equalizer.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            ToneControl(
                label = "Bass Booster",
                detail = "Low shelf · 100 Hz",
                value = bassDb,
                enabled = processorAvailable && enabled,
                onValueChange = onBassChange
            )
            ToneControl(
                label = "Vocal Enhancement",
                detail = "Presence focus · 2.5 kHz",
                value = vocalDb,
                enabled = processorAvailable && enabled,
                onValueChange = onVocalChange
            )
            ToneControl(
                label = "Treble Enhancement",
                detail = "High shelf · 8 kHz",
                value = trebleDb,
                enabled = processorAvailable && enabled,
                onValueChange = onTrebleChange
            )
            Text(
                "Each control is a separate filter stage, adjustable from -9 to +9 dB. The master DSP switch bypasses all stages.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@UnstableApi
@Composable
private fun ToneControl(
    label: String,
    detail: String,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(label, color = SonicColors.textPrimary, style = MaterialTheme.typography.labelLarge)
                Text(detail, color = SonicColors.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
            Text(
                String.format(java.util.Locale.US, "%+.1f dB", value),
                color = SonicColors.electricCyan,
                style = MaterialTheme.typography.labelSmall
            )
        }
        SyncedSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB..TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB,
            steps = 35,
            enabled = enabled
        )
    }
}


@Composable
private fun SyncedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val boundedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val sliderState = remember(valueRange, steps) {
        SliderState(
            value = boundedValue,
            steps = steps,
            trackRange = valueRange
        )
    }
    val isDragging = sliderState.isDragging

    SideEffect {
        if (!isDragging) {
            // Keep preset/profile values exact; discrete snapping is for user input,
            // not for values synchronized from the audio engine or saved settings.
            val shouldAutoSnap = sliderState.shouldAutoSnap
            sliderState.shouldAutoSnap = false
            sliderState.value = boundedValue
            sliderState.shouldAutoSnap = shouldAutoSnap
        }
    }

    Slider(
        state = sliderState,
        onValueChange = { newValue ->
            sliderState.value = newValue
            onValueChange(newValue.coerceIn(valueRange.start, valueRange.endInclusive))
        },
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled
    )
}

private fun createDocumentMediaItem(context: Context, uri: Uri): MediaItem {
    runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }

    val displayName = queryDisplayName(context, uri)
    return MediaItem.Builder()
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(displayName)
                .build()
        )
        .build()
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
    val name = runCatching {
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }
    }.getOrNull()

    return name?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "Selected media"
}

private fun formatTime(positionMs: Long): String {
    val totalSeconds = (positionMs / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L

    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}


@Composable
internal fun PlaybackErrorCard(
    message: String,
    canRetry: Boolean,
    retryEnabled: Boolean,
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SonicColors.glassSurface.copy(alpha = 0.76f)
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Playback error: $message",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            if (canRetry) {
                OutlinedButton(
                    onClick = onRetry,
                    enabled = retryEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Retry playback", color = SonicColors.electricCyan)
                }
            }
        }
    }
}

@Composable
internal fun PlayerConnectivityStatusCard(status: PlayerConnectivityState) {
    val statusColor = when (status) {
        PlayerConnectivityState.ONLINE -> SonicColors.electricCyan
        PlayerConnectivityState.LIMITED -> MaterialTheme.colorScheme.error
        PlayerConnectivityState.CHECKING,
        PlayerConnectivityState.OFFLINE,
        PlayerConnectivityState.UNAVAILABLE -> SonicColors.textSecondary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SonicColors.glassSurface.copy(alpha = 0.76f)
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NETWORK STATUS",
                    color = SonicColors.turquoise,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = status.label,
                    color = statusColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = status.description,
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

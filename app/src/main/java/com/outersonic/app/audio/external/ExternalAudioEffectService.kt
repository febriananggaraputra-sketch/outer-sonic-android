package com.outersonic.app.audio.external

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import androidx.media3.common.util.UnstableApi
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.outersonic.app.R
import com.outersonic.app.audio.EqualizerPreset

/** User-started service for native app-session EQ and the legacy output-mix fallback. */
class ExternalAudioEffectService : Service() {
    private data class AppAudioSessionKey(val packageName: String, val audioSessionId: Int)
    private data class NotificationContent(
        val detail: String,
        val canToggleGlobalEq: Boolean,
        val isGlobalEqBypassed: Boolean
    )

    private val preferences by lazy {
        getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val appSessionEqualizers = mutableMapOf<AppAudioSessionKey, LegacyGlobalEqualizerController>()
    private val appSessionStatuses = mutableMapOf<AppAudioSessionKey, AppAudioSessionEqualizerSnapshot>()
    private val audioEffectControlSessionRegistry = AudioEffectControlSessionRegistry()
    private val pendingAppSessionOpens = PendingAudioEffectSessionOpens<AppAudioSessionKey>()
    private var statusObservation: AutoCloseable? = null
    private var foregroundStarted = false
    private var lastNotificationContent: NotificationContent? = null
    private var globalEqualizer: LegacyGlobalEqualizerController? = null
    private var audioEffectSessionReceiverRegistered = false
    private var lastGlobalPresetId = DEFAULT_GLOBAL_PRESET_ID

    private val audioEffectSessionReceiver = object : BroadcastReceiver() {
        @UnstableApi
        override fun onReceive(context: Context, intent: Intent) {
            val senderIdentity = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                AudioEffectControlSessionSenderIdentity(
                    apiLevel = Build.VERSION.SDK_INT,
                    packageName = sentFromPackage,
                    uid = sentFromUid.takeIf { it >= 0 }
                )
            } else {
                null
            }
            val packageName = runCatching {
                intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
            }.getOrNull()
            val audioSessionId = runCatching {
                if (intent.hasExtra(AudioEffect.EXTRA_AUDIO_SESSION)) {
                    intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
                } else {
                    null
                }
            }.getOrNull()
            val validatedEvent = (
                AudioEffectControlSessionEventValidator.validate(
                    AudioEffectControlSessionBroadcast(
                        action = intent.action,
                        packageName = packageName,
                        sessionId = audioSessionId,
                        senderIdentity = senderIdentity
                    )
                ) as? AudioEffectControlSessionValidationResult.Accepted
            )?.event ?: return

            ExternalAudioStatusHub.setLastAudioEffectSessionEvent(
                origin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
                action = when (validatedEvent.action) {
                    AudioEffectControlSessionAction.OPEN ->
                        ExternalAudioSessionEventAction.OPEN
                    AudioEffectControlSessionAction.CLOSE ->
                        ExternalAudioSessionEventAction.CLOSE
                },
                senderIdentityStatus =
                    ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
            )

            val registryResult = audioEffectControlSessionRegistry.apply(validatedEvent)
            val sessionKey = AppAudioSessionKey(
                validatedEvent.packageName,
                validatedEvent.sessionId
            )

            when (validatedEvent.action) {
                AudioEffectControlSessionAction.OPEN -> {
                    // A session ID may have only one authenticated package/UID owner while
                    // active. Reject another sender attempting to claim the same ID.
                    if (registryResult == AudioEffectControlSessionRegistryResult.SESSION_ID_COLLISION) {
                        return
                    }
                    if (registryResult != AudioEffectControlSessionRegistryResult.OPENED &&
                        registryResult != AudioEffectControlSessionRegistryResult.DUPLICATE_OPEN
                    ) {
                        return
                    }

                    // A newly opened session supersedes earlier IDs from the same app,
                    // matching the one-controller-per-package policy used by this service.
                    if (registryResult == AudioEffectControlSessionRegistryResult.OPENED) {
                        audioEffectControlSessionRegistry
                            .revokeOtherSessionsForPackage(
                                validatedEvent.packageName,
                                validatedEvent.sessionId
                            )
                            .forEach { previous ->
                                pendingAppSessionOpens.cancel(
                                    AppAudioSessionKey(previous.packageName, previous.sessionId)
                                )
                                closeAppAudioSessionEqualizer(
                                    previous.packageName,
                                    previous.sessionId
                                )
                            }
                    }

                    val sessionGeneration = audioEffectControlSessionRegistry.generationFor(
                        validatedEvent.sessionId,
                        validatedEvent.packageName,
                        validatedEvent.senderUid
                    ) ?: return

                    // Duplicate OPENs are idempotent while debounce work is pending or a
                    // controller is active. The request token prevents an older callback
                    // from consuming a newer OPEN after the same session ID is reused.
                    if (pendingAppSessionOpens.isPending(sessionKey) ||
                        (registryResult == AudioEffectControlSessionRegistryResult.DUPLICATE_OPEN &&
                            sessionKey in appSessionEqualizers)
                    ) {
                        return
                    }

                    val requestToken = pendingAppSessionOpens.begin(sessionKey)
                    val ownerPackage = validatedEvent.packageName
                    val ownerUid = validatedEvent.senderUid
                    val audioSessionId = validatedEvent.sessionId
                    mainHandler.postDelayed(
                        {
                            val requestStillCurrent =
                                pendingAppSessionOpens.consumeIfCurrent(sessionKey, requestToken)
                            val ownerStillMatches = audioEffectControlSessionRegistry.isOwnedBy(
                                audioSessionId,
                                ownerPackage,
                                ownerUid,
                                sessionGeneration
                            )
                            if (requestStillCurrent && ownerStillMatches) {
                                openAppAudioSessionEqualizer(
                                    ownerPackage,
                                    audioSessionId,
                                    ownerUid,
                                    sessionGeneration,
                                    attempt = 0
                                )
                            }
                        },
                        SESSION_OPEN_DEBOUNCE_MS
                    )
                }
                AudioEffectControlSessionAction.CLOSE -> {
                    // CLOSE is accepted only from the exact package/UID that opened this ID.
                    if (registryResult != AudioEffectControlSessionRegistryResult.CLOSED) {
                        return
                    }
                    pendingAppSessionOpens.cancel(sessionKey)
                    closeAppAudioSessionEqualizer(
                        validatedEvent.packageName,
                        validatedEvent.sessionId
                    )
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        registerAudioEffectSessionReceiver()
        statusObservation = ExternalAudioStatusHub.observe { latest ->
            if (foregroundStarted && latest.serviceRunning) updateNotification()
            if (appSessionEqualizers.isNotEmpty() &&
                (!latest.notificationListenerAccess || !latest.mediaListenerConnected)
            ) {
                closeAllAppAudioSessionEqualizers()
            }
        }
    }

    @UnstableApi
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            preferences.edit()
                .putBoolean(KEY_ENABLED, false)
                .putBoolean(KEY_GLOBAL_EQ_REQUESTED, false)
                .apply()
            closeAllAppAudioSessionEqualizers()
            closeGlobalEqualizer()
            ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
            ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_BYPASS -> {
                if (appSessionEqualizers.isNotEmpty()) {
                    appSessionEqualizers.values.toList().forEach { it.bypass() }
                    publishAppAudioSessionStatuses()
                    val bypassed = appSessionEqualizers.values.all {
                        it.snapshot.state == LegacyGlobalEqualizerState.BYPASSED
                    }
                    preferences.edit().putBoolean(KEY_BYPASSED, bypassed).apply()
                    ExternalAudioStatusHub.setServiceState(running = true, bypassed = bypassed)
                } else {
                    val controller = globalEqualizer
                    if (canBypassGlobalOutputEqualizer(
                            ExternalAudioStatusHub.current,
                            controllerAvailable = controller != null
                        ) && controller != null
                    ) {
                        val result = controller.bypass()
                        ExternalAudioStatusHub.setGlobalOutputEqualizer(result)
                        val bypassed = result.state == LegacyGlobalEqualizerState.BYPASSED
                        preferences.edit().putBoolean(KEY_BYPASSED, bypassed).apply()
                        ExternalAudioStatusHub.setServiceState(running = true, bypassed = bypassed)
                    }
                }
                // A stale command is ignored; it cannot change service state or preferences.
            }
            ACTION_RESUME -> {
                val hasAppSessionController = appSessionEqualizers.isNotEmpty()
                val controller = globalEqualizer
                val shouldResume = shouldResumeGlobalOutputEqualizer(
                    status = ExternalAudioStatusHub.current,
                    controllerAvailable = controller != null || hasAppSessionController,
                    globalOutputRequested = preferences.getBoolean(KEY_GLOBAL_EQ_REQUESTED, false)
                )
                if (shouldResume) {
                    lastGlobalPresetId = validExternalPresetId(preferences.getString(KEY_GLOBAL_PRESET_ID, lastGlobalPresetId)) ?: lastGlobalPresetId
                    val selectedPreset = findExternalCompatiblePreset(lastGlobalPresetId)
                    if (hasAppSessionController) {
                        appSessionEqualizers.values.filter { it.snapshot.state == LegacyGlobalEqualizerState.BYPASSED }.forEach { effectController ->
                            if (selectedPreset != null) effectController.applyPreset(selectedPreset) else effectController.resume()
                        }
                        publishAppAudioSessionStatuses()
                    } else if (controller != null) {
                        val resumed = selectedPreset?.let(controller::applyPreset) ?: controller.resume()
                        ExternalAudioStatusHub.setGlobalOutputEqualizer(resumed)
                    } else {
                        startGlobalEqualizer(lastGlobalPresetId)
                    }
                    preferences.edit().putBoolean(KEY_BYPASSED, false).apply()
                    ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
                }
                // A stale command cannot start a new EQ experiment or alter status.
            }
            ACTION_START_GLOBAL_EQ -> {
                closeAllAppAudioSessionEqualizers()
                lastGlobalPresetId = validExternalPresetId(intent?.getStringExtra(EXTRA_PRESET_ID))
                    ?: DEFAULT_GLOBAL_PRESET_ID
                preferences.edit()
                    .putBoolean(KEY_ENABLED, true)
                    .putBoolean(KEY_GLOBAL_EQ_REQUESTED, true)
                    .putString(KEY_GLOBAL_PRESET_ID, lastGlobalPresetId)
                    .putBoolean(KEY_BYPASSED, false)
                    .apply()
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
                ExternalAudioStatusHub.setGlobalOutputEqualizer(
                    LegacyGlobalEqualizerSnapshot(
                        state = LegacyGlobalEqualizerState.NOT_ATTEMPTED,
                        message = "Opening the legacy Android global output EQ. A player-session EQ will replace it when a supported app broadcasts its session ID."
                    )
                )
            }
            ACTION_APPLY_GLOBAL_PRESET -> {
                lastGlobalPresetId = validExternalPresetId(intent?.getStringExtra(EXTRA_PRESET_ID))
                    ?: lastGlobalPresetId
                preferences.edit().putString(KEY_GLOBAL_PRESET_ID, lastGlobalPresetId).apply()
            }
            ACTION_START -> {
                preferences.edit()
                    .putBoolean(KEY_ENABLED, true)
                    .putBoolean(KEY_GLOBAL_EQ_REQUESTED, false)
                    .putBoolean(KEY_BYPASSED, false)
                    .apply()
                // An explicit status-only start must not resurrect a previous EQ request.
                closeAllAppAudioSessionEqualizers()
                closeGlobalEqualizer()
                ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
            }
            ACTION_REFRESH, null -> {
                val bypassed = preferences.getBoolean(KEY_BYPASSED, false)
                preferences.edit().putBoolean(KEY_ENABLED, true).apply()
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = bypassed)
                if (intent == null &&
                    preferences.getBoolean(KEY_GLOBAL_EQ_REQUESTED, false)
                ) {
                    lastGlobalPresetId = validExternalPresetId(
                        preferences.getString(KEY_GLOBAL_PRESET_ID, DEFAULT_GLOBAL_PRESET_ID)
                    ) ?: DEFAULT_GLOBAL_PRESET_ID
                    if (bypassed) {
                        ExternalAudioStatusHub.setGlobalOutputEqualizer(
                            LegacyGlobalEqualizerSnapshot(
                                state = LegacyGlobalEqualizerState.BYPASSED,
                                presetLabel = lastGlobalPresetId,
                                message = "Service restored in bypassed state; EQ remains inactive until Resume is requested."
                            )
                        )
                    }
                }
            }
        }

        // Post the foreground notification before any native effect operation.
        startAsForeground()

        when (action) {
            ACTION_START_GLOBAL_EQ -> startGlobalEqualizer(lastGlobalPresetId)
            ACTION_APPLY_GLOBAL_PRESET -> applyGlobalPreset(lastGlobalPresetId)
            null -> {
                val globalEqRequested = preferences.getBoolean(KEY_GLOBAL_EQ_REQUESTED, false)
                val bypassed = preferences.getBoolean(KEY_BYPASSED, false)
                if (ExternalAudioServiceRestorePolicy.shouldRestoreGlobalEqualizer(
                        globalEqRequested = globalEqRequested,
                        bypassed = bypassed
                    )
                ) {
                    startGlobalEqualizer(lastGlobalPresetId)
                }
            }
        }
        updateNotification(force = action == ACTION_REFRESH)
        return START_STICKY
    }

    override fun onDestroy() {
        foregroundStarted = false
        lastNotificationContent = null
        statusObservation?.close()
        statusObservation = null
        mainHandler.removeCallbacksAndMessages(null)
        unregisterAudioEffectSessionReceiver()
        closeAllAppAudioSessionEqualizers()
        closeGlobalEqualizer()
        ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
        ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerAudioEffectSessionReceiver() {
        if (audioEffectSessionReceiverRegistered) return

        // The receiver only accepts announcements authenticated with the OS-provided
        // sender package and UID, which are available from API 34. Avoid registering
        // an exported receiver on older versions where every event would fail closed.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return

        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        registerReceiver(audioEffectSessionReceiver, filter, Context.RECEIVER_EXPORTED)
        audioEffectSessionReceiverRegistered = true
    }

    private fun unregisterAudioEffectSessionReceiver() {
        if (!audioEffectSessionReceiverRegistered) return
        runCatching { unregisterReceiver(audioEffectSessionReceiver) }
        audioEffectSessionReceiverRegistered = false
    }

    @UnstableApi
    private fun openAppAudioSessionEqualizer(
        packageName: String,
        audioSessionId: Int,
        senderUid: Int,
        sessionGeneration: Long,
        attempt: Int
    ) {
        if (!audioEffectControlSessionRegistry.isOwnedBy(
                audioSessionId,
                packageName,
                senderUid,
                sessionGeneration
            )
        ) return

        if (!shouldAutoAttachPlayerSessionEffect(
                globalOutputRequested = preferences.getBoolean(KEY_GLOBAL_EQ_REQUESTED, false),
                bypassed = preferences.getBoolean(KEY_BYPASSED, false)
            )
        ) return

        val currentStatus = ExternalAudioStatusHub.current
        if (!shouldAttachAppAudioSessionEffect(
                packageName = packageName,
                audioSessionId = audioSessionId,
                activeMediaSessions = currentStatus.externalMediaSessions,
                ownPackageName = this.packageName
            )
        ) {
            if (packageName.isNotBlank() && packageName != this.packageName &&
                audioSessionId > 0 && attempt < MAX_SESSION_OPEN_RETRIES
            ) {
                mainHandler.postDelayed(
                    {
                        // The same generation must still own this ID when a retry fires.
                        openAppAudioSessionEqualizer(
                            packageName = packageName,
                            audioSessionId = audioSessionId,
                            senderUid = senderUid,
                            sessionGeneration = sessionGeneration,
                            attempt = attempt + 1
                        )
                    },
                    SESSION_OPEN_RETRY_DELAY_MS
                )
            }
            return
        }

        val sourcePackage = packageName
        val mediaSource = currentStatus.externalMediaSessions.firstOrNull {
            it.packageName == sourcePackage && it.isActive
        } ?: return
        val key = AppAudioSessionKey(sourcePackage, audioSessionId)

        appSessionEqualizers.keys
            .filter { it.packageName == sourcePackage && it != key }
            .toList()
            .forEach { closeAppAudioSessionEqualizer(it.packageName, it.audioSessionId) }
        appSessionStatuses.keys
            .filter { it.packageName == sourcePackage && it != key }
            .toList()
            .forEach { appSessionStatuses.remove(it) }

        appSessionEqualizers.remove(key)?.close()
        appSessionStatuses.remove(key)
        val preset = findExternalCompatiblePreset(lastGlobalPresetId) ?: return

        when (val result = LegacyGlobalEqualizerController.open(audioSessionId = audioSessionId) { snapshot ->
            if (audioEffectControlSessionRegistry.isOwnedBy(
                    audioSessionId,
                    sourcePackage,
                    senderUid,
                    sessionGeneration
                )
            ) {
                appSessionStatuses[key] = snapshot.toAppSessionSnapshot(
                    packageName = sourcePackage,
                    appLabel = mediaSource.appLabel,
                    audioSessionId = audioSessionId
                )
                publishAppAudioSessionStatuses()
            }
        }) {
            is LegacyGlobalEqualizerOpenResult.Ready -> {
                if (!audioEffectControlSessionRegistry.isOwnedBy(
                        audioSessionId,
                        sourcePackage,
                        senderUid,
                        sessionGeneration
                    )
                ) {
                    result.controller.close()
                    return
                }
                val applied = result.controller.applyPreset(preset)
                if (applied.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED) {
                    appSessionEqualizers[key] = result.controller
                    appSessionStatuses[key] = applied.toAppSessionSnapshot(
                        packageName = sourcePackage,
                        appLabel = mediaSource.appLabel,
                        audioSessionId = audioSessionId
                    )
                    publishAppAudioSessionStatuses()

                    // Prefer the precise player session to avoid applying the same EQ twice.
                    closeGlobalEqualizer()
                    ExternalAudioStatusHub.setGlobalOutputEqualizer(
                        LegacyGlobalEqualizerSnapshot(
                            state = LegacyGlobalEqualizerState.CLOSED,
                            presetLabel = preset.label,
                            message = "Legacy session-0 EQ released; using the app-specific audio session instead."
                        )
                    )
                    preferences.edit().putBoolean(KEY_BYPASSED, false).apply()
                    ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
                } else {
                    // A refused or mismatched player session must not displace the global
                    // fallback or become the controller used by Bypass/Resume.
                    result.controller.close()
                    appSessionStatuses[key] = applied.toAppSessionSnapshot(
                        packageName = sourcePackage,
                        appLabel = mediaSource.appLabel,
                        audioSessionId = audioSessionId
                    )
                    publishAppAudioSessionStatuses()
                }
            }
            is LegacyGlobalEqualizerOpenResult.Unavailable -> {
                if (audioEffectControlSessionRegistry.isOwnedBy(
                        audioSessionId,
                        sourcePackage,
                        senderUid,
                        sessionGeneration
                    )
                ) {
                    appSessionStatuses[key] = result.snapshot.toAppSessionSnapshot(
                        packageName = sourcePackage,
                        appLabel = mediaSource.appLabel,
                        audioSessionId = audioSessionId
                    )
                    publishAppAudioSessionStatuses()
                }
            }
        }
    }

    private fun closeAppAudioSessionEqualizer(packageName: String?, audioSessionId: Int) {
        val sourcePackage = packageName?.takeIf { it.isNotBlank() } ?: return
        if (audioSessionId <= 0) return
        val key = AppAudioSessionKey(sourcePackage, audioSessionId)
        appSessionEqualizers.remove(key)?.close()
        appSessionStatuses.remove(key)
        publishAppAudioSessionStatuses()
        preserveBypassedStateIfNeeded()
    }

    private fun closeAllAppAudioSessionEqualizers() {
        pendingAppSessionOpens.clear()
        audioEffectControlSessionRegistry.clear()
        appSessionEqualizers.values.toList().forEach { it.close() }
        appSessionEqualizers.clear()
        appSessionStatuses.clear()
        ExternalAudioStatusHub.setAppAudioSessionEqualizers(emptyList())
        preserveBypassedStateIfNeeded()
    }

    private fun preserveBypassedStateIfNeeded() {
        val bypassed = preferences.getBoolean(KEY_BYPASSED, false)
        val globalOutputRequested = preferences.getBoolean(KEY_GLOBAL_EQ_REQUESTED, false)
        if (!bypassed || !globalOutputRequested) return

        ExternalAudioStatusHub.setGlobalOutputEqualizer(
            LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.BYPASSED,
                presetLabel = lastGlobalPresetId,
                message = "Player audio session ended. Your Bypass choice remains active until you select Resume."
            )
        )
        ExternalAudioStatusHub.setServiceState(running = true, bypassed = true)
    }

    private fun publishAppAudioSessionStatuses() {
        ExternalAudioStatusHub.setAppAudioSessionEqualizers(appSessionStatuses.values.toList())
    }

    private fun LegacyGlobalEqualizerSnapshot.toAppSessionSnapshot(
        packageName: String,
        appLabel: String,
        audioSessionId: Int
    ) = AppAudioSessionEqualizerSnapshot(
        packageName = packageName,
        appLabel = appLabel,
        audioSessionId = audioSessionId,
        state = state,
        presetLabel = presetLabel,
        bandCount = bandCount,
        message = message
    )

    @UnstableApi
    private fun startGlobalEqualizer(presetId: String) {
        closeGlobalEqualizer()
        val preset = findExternalCompatiblePreset(presetId)
        if (preset == null) {
            ExternalAudioStatusHub.setGlobalOutputEqualizer(
                LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.ERROR,
                    message = "Requested external preset is not an available built-in recipe."
                )
            )
            return
        }
        when (val result = LegacyGlobalEqualizerController.open { snapshot ->
            ExternalAudioStatusHub.setGlobalOutputEqualizer(snapshot)
        }) {
            is LegacyGlobalEqualizerOpenResult.Ready -> {
                globalEqualizer = result.controller
                ExternalAudioStatusHub.setGlobalOutputEqualizer(result.controller.applyPreset(preset))
            }
            is LegacyGlobalEqualizerOpenResult.Unavailable -> {
                ExternalAudioStatusHub.setGlobalOutputEqualizer(result.snapshot)
            }
        }
    }

    @UnstableApi
    private fun applyGlobalPreset(presetId: String) {
        val preset = findExternalCompatiblePreset(presetId) ?: return
        if (preferences.getBoolean(KEY_BYPASSED, false)) {
            if (appSessionEqualizers.isNotEmpty()) {
                appSessionStatuses.entries.toList().forEach { (key, current) ->
                    if (current.state == LegacyGlobalEqualizerState.BYPASSED) {
                        appSessionStatuses[key] = current.copy(presetLabel = preset.label, message = "${preset.label} selected. The external EQ remains bypassed until Resume.")
                    }
                }
                publishAppAudioSessionStatuses()
            } else {
                val current = ExternalAudioStatusHub.current.globalOutputEqualizer
                ExternalAudioStatusHub.setGlobalOutputEqualizer(
                    queueExternalPresetWhileBypassed(current, preset.label)
                )
            }
            return
        }
        if (appSessionEqualizers.isNotEmpty()) {
            appSessionEqualizers.values.toList().forEach { it.applyPreset(preset) }
            publishAppAudioSessionStatuses()
            return
        }
        val controller = globalEqualizer
        if (controller == null) {
            ExternalAudioStatusHub.setGlobalOutputEqualizer(ExternalAudioStatusHub.current.globalOutputEqualizer.copy(
                state = LegacyGlobalEqualizerState.ERROR,
                presetLabel = preset.label,
                message = "${preset.label} selected, but Global EQ is not active. Start External Audio to apply it."
            ))
            return
        }
        ExternalAudioStatusHub.setGlobalOutputEqualizer(controller.applyPreset(preset))
    }

    private fun closeGlobalEqualizer() {
        globalEqualizer?.close()
        globalEqualizer = null
    }

    private fun findExternalCompatiblePreset(presetId: String): EqualizerPreset? =
        EqualizerPreset.entries.firstOrNull { it.id == presetId && ExternalGlobalEqualizerPresetMapper.isMappable(it) }

    private fun validExternalPresetId(presetId: String?): String? =
        presetId?.takeIf { findExternalCompatiblePreset(it) != null }

    @Synchronized
    private fun startAsForeground() {
        // Repeated startService commands (including preset changes) must not repost
        // the foreground notification through startForeground() again.
        if (foregroundStarted) return

        val content = currentNotificationContent()
        val notification = buildNotification(content)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
        lastNotificationContent = content
    }

    @Synchronized
    private fun updateNotification(force: Boolean = false) {
        val content = currentNotificationContent()
        // Preset changes can update controller metadata without changing anything
        // visible in the ongoing notification. Avoid redundant notify() calls,
        // except after an explicit refresh when notification access is re-enabled.
        if (!force && foregroundStarted && content == lastNotificationContent) return

        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(content))
        lastNotificationContent = content
    }

    private fun currentNotificationContent(): NotificationContent {
        val status = ExternalAudioStatusHub.current
        val sessionBypassed = status.appAudioSessionEqualizers.any {
            it.state == LegacyGlobalEqualizerState.BYPASSED
        }
        val isGlobalEqBypassed = if (status.appAudioSessionEqualizers.isNotEmpty()) {
            sessionBypassed
        } else {
            status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.BYPASSED
        }
        return NotificationContent(
            detail = externalAudioServiceStatusLabel(status),
            canToggleGlobalEq = canToggleGlobalOutputEqualizer(status),
            isGlobalEqBypassed = isGlobalEqBypassed
        )
    }

    private fun buildNotification(content: NotificationContent): Notification {
        val detail = content.detail
        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            ?.let { launchIntent ->
                PendingIntent.getActivity(this, REQUEST_OPEN_APP, launchIntent, pendingIntentFlags())
            }
        val toggleAction = if (content.canToggleGlobalEq) {
            if (content.isGlobalEqBypassed) {
                Notification.Action.Builder(
                    android.R.drawable.ic_media_play,
                    getString(R.string.external_audio_resume),
                    servicePendingIntent(ACTION_RESUME, REQUEST_TOGGLE)
                ).build()
            } else {
                Notification.Action.Builder(
                    android.R.drawable.ic_media_pause,
                    getString(R.string.external_audio_bypass),
                    servicePendingIntent(ACTION_BYPASS, REQUEST_TOGGLE)
                ).build()
            }
        } else {
            null
        }
        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.external_audio_turn_off),
            servicePendingIntent(ACTION_STOP, REQUEST_STOP)
        ).build()

        val notification = Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_outer_sonic_notification)
            .setContentTitle(getString(R.string.external_audio_notification_title))
            .setContentText(detail)
            .setStyle(Notification.BigTextStyle().bigText(detail))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(contentIntent)
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)

        if (toggleAction != null) notification.addAction(toggleAction)
        notification.addAction(stopAction)
        return notification.build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val command = Intent(this, ExternalAudioEffectService::class.java)
            .setAction(action)
            .setPackage(packageName)
        return PendingIntent.getService(this, requestCode, command, pendingIntentFlags())
    }

    private fun pendingIntentFlags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

    companion object {
        const val ACTION_START = "com.outersonic.app.action.EXTERNAL_AUDIO_START"
        const val ACTION_START_GLOBAL_EQ = "com.outersonic.app.action.EXTERNAL_AUDIO_START_GLOBAL_EQ"
        const val ACTION_APPLY_GLOBAL_PRESET = "com.outersonic.app.action.EXTERNAL_AUDIO_APPLY_GLOBAL_PRESET"
        const val ACTION_BYPASS = "com.outersonic.app.action.EXTERNAL_AUDIO_BYPASS"
        const val ACTION_RESUME = "com.outersonic.app.action.EXTERNAL_AUDIO_RESUME"
        const val ACTION_STOP = "com.outersonic.app.action.EXTERNAL_AUDIO_STOP"
        const val ACTION_REFRESH = "com.outersonic.app.action.EXTERNAL_AUDIO_REFRESH"
        const val EXTRA_PRESET_ID = "com.outersonic.app.extra.EXTERNAL_PRESET_ID"

        // A new ID is required because Android does not let an app change the sound
        // behavior of an existing notification channel after it has been created.
        const val NOTIFICATION_CHANNEL_ID = "outer_sonic_external_audio_silent_v2"
        const val NOTIFICATION_ID = 5301
        private const val PREFERENCES_NAME = "external_audio_service"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_BYPASSED = "bypassed"
        private const val KEY_GLOBAL_EQ_REQUESTED = "global_eq_requested"
        private const val KEY_GLOBAL_PRESET_ID = "global_preset_id"
        private const val DEFAULT_GLOBAL_PRESET_ID = "balanced-daily"
        private const val REQUEST_OPEN_APP = 5302
        private const val REQUEST_TOGGLE = 5303
        private const val REQUEST_STOP = 5304
        private const val SESSION_OPEN_DEBOUNCE_MS = 350L
        private const val SESSION_OPEN_RETRY_DELAY_MS = 250L
        private const val MAX_SESSION_OPEN_RETRIES = 3

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.external_audio_notification_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.external_audio_notification_channel_description)
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
                manager.createNotificationChannel(channel)
            }
        }

        fun start(context: Context) {
            ensureNotificationChannel(context)
            val intent = Intent(context, ExternalAudioEffectService::class.java).setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun startGlobalOutputEqualizer(context: Context, presetId: String) {
            ensureNotificationChannel(context)
            val intent = Intent(context, ExternalAudioEffectService::class.java)
                .setAction(ACTION_START_GLOBAL_EQ)
                .putExtra(EXTRA_PRESET_ID, presetId)
            context.startForegroundService(intent)
        }

        fun getPreferredPresetId(context: Context): String {
            val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            val stored = preferences.getString(KEY_GLOBAL_PRESET_ID, DEFAULT_GLOBAL_PRESET_ID)
            return EqualizerPreset.entries.firstOrNull { it.id == stored && ExternalGlobalEqualizerPresetMapper.isMappable(it) }?.id
                ?: DEFAULT_GLOBAL_PRESET_ID
        }

        /** Remembers a built-in preset and applies it immediately when External Audio is active. */
        fun selectPresetForExternalAudio(context: Context, presetId: String) {
            val preset = EqualizerPreset.entries.firstOrNull { it.id == presetId && ExternalGlobalEqualizerPresetMapper.isMappable(it) } ?: return
            context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_GLOBAL_PRESET_ID, preset.id).apply()
            if (canToggleGlobalOutputEqualizer(ExternalAudioStatusHub.current)) {
                applyGlobalPreset(context, preset.id)
            }
        }

        fun applyGlobalPreset(context: Context, presetId: String) {
            val intent = Intent(context, ExternalAudioEffectService::class.java)
                .setAction(ACTION_APPLY_GLOBAL_PRESET)
                .putExtra(EXTRA_PRESET_ID, presetId)
            context.startService(intent)
        }

        fun sendAction(context: Context, action: String) {
            context.startService(Intent(context, ExternalAudioEffectService::class.java).setAction(action))
        }
    }
}

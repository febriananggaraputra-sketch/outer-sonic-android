package com.outersonic.app.feature.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.util.concurrent.Executor

internal enum class PlayerConnectivityState(
    val label: String,
    val description: String
) {
    CHECKING(
        label = "CHECKING",
        description = "Checking the current network. Local files and presets are not affected."
    ),
    ONLINE(
        label = "ONLINE",
        description = "Android has verified internet access. Compatible online streams may work; server and media URL availability are checked during playback."
    ),
    LIMITED(
        label = "LIMITED",
        description = "A network is present, but Android has not verified internet access. Online playback may fail."
    ),
    OFFLINE(
        label = "OFFLINE",
        description = "On-device files and local presets remain available. Online streams and some cloud-backed files require internet."
    ),
    UNAVAILABLE(
        label = "UNAVAILABLE",
        description = "Android network status could not be read. Local files and presets remain available; online playback may require internet."
    )
}

internal fun classifyPlayerConnectivity(
    hasActiveNetwork: Boolean,
    hasInternetCapability: Boolean?,
    isValidated: Boolean?
): PlayerConnectivityState = when {
    !hasActiveNetwork -> PlayerConnectivityState.OFFLINE
    hasInternetCapability == null || isValidated == null -> PlayerConnectivityState.CHECKING
    hasInternetCapability && isValidated -> PlayerConnectivityState.ONLINE
    else -> PlayerConnectivityState.LIMITED
}

internal fun isRetryablePlayerNetworkError(errorCodeName: String): Boolean =
    errorCodeName.contains("NETWORK_CONNECTION_FAILED") ||
        errorCodeName.contains("NETWORK_CONNECTION_TIMEOUT")

internal fun describePlayerPlaybackError(errorCodeName: String): String {
    return if (isRetryablePlayerNetworkError(errorCodeName)) {
        "The online stream could not connect. Check your internet connection and retry. " +
            "On-device files and local presets remain available."
    } else {
        errorCodeName
    }
}

/**
 * Observes the Android default network only while the Internal Player screen is composed.
 * This is a UI status aid; it does not control playback or prove that a remote media URL works.
 */
internal class PlayerConnectivityMonitor(
    context: Context,
    private val callbackExecutor: Executor,
    private val onStatusChanged: (PlayerConnectivityState) -> Unit
) {
    private val connectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    @Volatile
    private var active = true
    private var callbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            publish(statusFor(network))
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            publish(
                classifyPlayerConnectivity(
                    hasActiveNetwork = true,
                    hasInternetCapability = networkCapabilities.hasCapability(
                        NetworkCapabilities.NET_CAPABILITY_INTERNET
                    ),
                    isValidated = networkCapabilities.hasCapability(
                        NetworkCapabilities.NET_CAPABILITY_VALIDATED
                    )
                )
            )
        }

        override fun onLost(network: Network) {
            publishCurrentStatus()
        }
    }

    fun start() {
        val manager = connectivityManager
        if (manager == null) {
            publish(PlayerConnectivityState.UNAVAILABLE)
            return
        }

        publishCurrentStatus()
        try {
            manager.registerDefaultNetworkCallback(networkCallback)
            callbackRegistered = true
            // Read again after registration so a network change around startup is not missed.
            publishCurrentStatus()
        } catch (_: SecurityException) {
            publish(PlayerConnectivityState.UNAVAILABLE)
        } catch (_: RuntimeException) {
            publish(PlayerConnectivityState.UNAVAILABLE)
        }
    }

    fun stop() {
        active = false
        val manager = connectivityManager
        if (manager != null && callbackRegistered) {
            try {
                manager.unregisterNetworkCallback(networkCallback)
            } catch (_: IllegalArgumentException) {
                // The callback may already have been unregistered by the platform.
            }
            callbackRegistered = false
        }
    }

    private fun publishCurrentStatus() {
        val manager = connectivityManager
        if (manager == null) {
            publish(PlayerConnectivityState.UNAVAILABLE)
            return
        }

        try {
            val activeNetwork = manager.activeNetwork
            publish(
                if (activeNetwork == null) {
                    PlayerConnectivityState.OFFLINE
                } else {
                    statusFor(activeNetwork)
                }
            )
        } catch (_: SecurityException) {
            publish(PlayerConnectivityState.UNAVAILABLE)
        }
    }

    private fun statusFor(network: Network): PlayerConnectivityState {
        val capabilities = try {
            connectivityManager?.getNetworkCapabilities(network)
        } catch (_: SecurityException) {
            null
        }

        if (capabilities == null) {
            return PlayerConnectivityState.CHECKING
        }

        return classifyPlayerConnectivity(
            hasActiveNetwork = true,
            hasInternetCapability = capabilities.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_INTERNET
            ),
            isValidated = capabilities.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_VALIDATED
            )
        )
    }

    private fun publish(status: PlayerConnectivityState) {
        callbackExecutor.execute {
            if (active) {
                onStatusChanged(status)
            }
        }
    }
}

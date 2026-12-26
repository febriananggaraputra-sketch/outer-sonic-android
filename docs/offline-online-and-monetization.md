# Offline, Online and Monetization Contract

**Status:** foundation and policy work, 26 December 2026. This document distinguishes current behavior from planned integrations.

## Offline-first core

The app must not require sign-in, an account server, or internet access to launch and use its local audio features.

Available local workflows:
- Play supported audio/video files stored on the Android device using the system document picker.
- Run the supported Internal Player PCM16 EQ chain and OS ULTRA v1 for supported stereo PCM16 audio.
- Use built-in Free presets and local AI Pickup v1 recommendations.
- Save and restore Personal Presets, EQ settings, and per-output profiles stored on-device.

A generated local file-URI WAV fixture is used by InternalPlayerDspPlaybackInstrumentedTest to verify Media3 PCM reaches the EQ and OS ULTRA processors. This is a digital local-file integration test; it does not toggle Airplane Mode and does not prove physical acoustic output.

**Important source distinction:** a document picker can also return a cloud-backed content URI. That provider may still need internet. For reliable offline playback, users must first save/download the media to device storage. Outer Sonic does not currently copy or cache cloud-provider content automatically.

## Online playback

The Internal Player supports compatible direct HTTPS media URLs through Media3. HLS and DASH modules are present for supported streams. A direct media URL is required; a webpage URL is not a playable media source.

- Remote URLs require a working internet connection.
- Remote media is streamed, not downloaded or cached for offline replay.
- A dropped connection may stop the remote item and report a player error; it must not disable local presets, local DSP settings, or local-file playback.
- External Audio is a separate experimental Android effect path and remains dependent on OEM, Android version, source app, and route. Online/offline availability does not make it universal third-party audio processing.

## Internal Player connectivity status

The Internal Player observes Android's current default network only while its screen is composed. The app declares `ACCESS_NETWORK_STATE` (a normal permission; no runtime prompt is required) and uses `ConnectivityManager.registerDefaultNetworkCallback` rather than deprecated network-info APIs.

- **ONLINE** is reported only when the active default network has both `NET_CAPABILITY_INTERNET` and `NET_CAPABILITY_VALIDATED`.
- **LIMITED** means a network is present but Android has not verified working internet access.
- **OFFLINE** means Android reports no active default network.
- **CHECKING** and **UNAVAILABLE** are kept distinct from OFFLINE when capabilities are not yet available or the status cannot be read.
- ONLINE does not guarantee that a particular host, URL, media format, or remote server is reachable. Media3 playback remains responsible for validating a selected stream.
- The status monitor does not gate local files, presets, DSP, or playback-service lifecycle. Cloud-backed document URIs may still depend on their provider's network.
- A network-connection playback error offers an explicit **Retry playback** action that re-prepares the current Media3 item only after the user taps it; there is no automatic retry loop. Other error types do not show the network retry action. Local media and presets remain available.

The callback is unregistered when the Internal Player composable leaves composition. It does not keep a background network observer running and does not change audio routing.

## Latest CI verification — 26 December 2026

CI run #553 validated the integrated Stage 7 branch at commit `23f633f24b88c340ef32fd9908ae3a0db455855d`:
- Audio Engine JVM: 166 passed.
- App JVM: 135 passed.
- API 35 emulator: 60 passed.
- Total: **361 passed, 0 failed, 0 errors, 0 skipped**.
- Android checks, lint, Debug APK, unsigned Release APK, and Audio Engine benchmark APK assembly completed successfully.

The benchmark APK was assembled but not executed. The emulator results do not replace physical-device network-loss, Airplane Mode, audio-route, acoustic, latency, thermal, or battery validation.

## Free-tier advertisement contract

A Free account may receive **at most one small banner slot on the currently visible Home or Free Preset surface**. The ad policy is deliberately conservative:

- No request unless the device has validated internet access, UMP permits ad requests, and the AdMob app ID plus banner unit ID are configured.
- No requests while audio playback is active.
- No requests or placeholders while offline or when an ad fails to load.
- No ads on Internal Player, EQ controls, Device Center, Account/Membership, Help Center, OS ULTRA, or foreground notifications.
- No interstitial, app-open, rewarded, rewarded-interstitial, full-screen, autoplay-video, or audio ads.
- Premium, primary Owner, and Owner Team accounts are fully ad-free and must not issue ad requests.

FreeTierAdPolicy enforces the eligibility conditions as a pure Kotlin policy with JVM tests. It is not an ad SDK integration. **No live ads are served by the current build** because AdMob/UMP dependencies, project app/unit IDs, and consent messages have not been configured.

When ad serving is integrated, use Google's current GMA Next-Gen path rather than the legacy SDK. The official Android setup currently documents GMA Next-Gen ads-mobile-sdk:1.7.0; initialization must run on a background thread. UMP consent information must be refreshed on each app launch, required forms handled, and ConsentInformation.canRequestAds() checked before each request. The app ID must be configured for UMP. See:
- https://developers.google.com/admob/android/next-gen/quick-start
- https://developers.google.com/admob/android/next-gen/banner
- https://developers.google.com/admob/android/next-gen/privacy

Use Google's test app/unit IDs only in Debug QA. Production IDs must come from the project's own approved AdMob account and must be supplied through protected build configuration, never invented or committed as fake production identifiers. Keep banner auto-refresh disabled or conservatively configured in AdMob; only one slot may be visible at a time.

## Premium subscription contract

Premium includes:
1. No advertisements and no ad requests on any screen.
2. Access to the OS ULTRA workspace and currently implemented/validated Premium recipes.
3. Future Premium sound features only after their DSP implementation and validation are complete.

Release access continues to be controlled by verified membership/entitlement, not a user-editable local flag. Debug-only OS ULTRA access remains an engineering QA exception and must not leak into Release.

The current app still supplies PremiumMembershipStatus.FREE. Sign-in, Google Play Billing, backend purchase verification, subscription restore, and account entitlements are not implemented. No user can currently purchase or activate Premium in this build.

The production purchase flow requires:
- Monthly and yearly subscription products configured in Google Play Console; display localized price and offer details returned by Play rather than hardcoding prices.
- Purchase-token verification on a trusted backend using the Google Play Developer API before granting Premium.
- Subscription lifecycle updates, cancellation/refund/revocation handling, acknowledgement, and purchase restore.
- A signed, time-bounded entitlement cached locally for offline Premium use, then revalidated when connectivity returns. A local Boolean alone must never unlock OS ULTRA or ad-free status.

Google Play's official integration/security guidance recommends sending purchase tokens to a secure backend and validating subscription state with the Developer API (including purchases.subscriptionsv2.get) before granting access:
- https://developer.android.com/google/play/billing/integrate
- https://developer.android.com/google/play/billing/security
- https://developer.android.com/google/play/billing/lifecycle/subscriptions

## Verification matrix

| Scenario | Expected behavior |
|---|---|
| Device offline, local media file | Playback and supported DSP work; no ad request |
| Device offline, direct HTTPS stream | Remote stream unavailable; local features remain available |
| Cloud-backed document URI offline | May be unavailable unless the provider has a local copy |
| Free, online, consent/config ready, audio idle | At most one banner on Home or Free Presets |
| Free, audio playback active | No ad request |
| Free, consent missing or IDs missing | No ad request or empty ad placeholder |
| Verified Premium | No ads anywhere; implemented OS ULTRA access |
| Verified Owner / Owner Team | No ads |
| Invalid/pending/expired purchase | No Premium entitlement; show Free state after authoritative verification |

## Remaining acceptance tests

- Physical device: Airplane Mode launch, local-file playback, presets, EQ, and saved settings.
- Physical device: toggle network off during a remote stream; verify recoverable error and continued local operation.
- Ad policy JVM tests: placement, format, offline, consent, configuration, active playback, Premium, Owner, and Owner Team.
- Ad SDK tests: test IDs only in Debug; UMP consent and privacy-options flow verified before production serving.
- Billing tests: pending, purchased, acknowledged, grace period, account hold, cancellation, refund, revocation, restore, offline entitlement expiry, and backend verification.
- Physical listening and acoustic measurements remain separate release gates.

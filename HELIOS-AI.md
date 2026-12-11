# Helios AI — experimental Gemini Live mode

This branch is a side-by-side Android app (`pl.mateusz.helios.ai`), not an update to the original Helios. Original Home Assistant mode remains available. Do not select the new app as the default HOME or disable MediaShell for the first trial.

- Open Helios AI. Enter a Google AI Studio API key from a project without billing. Model ID is editable; the default is `gemini-3.1-flash-live-preview`. Google's free tier is subject to account-specific quotas.
- Use the existing Okay Nabu wake word or long-press HELIOS and choose the conversation item. Gemini only receives audio after activation. In Gemini mode diagnostics are not sent to HA. The key is stored in private app preferences (not hardware-encrypted; rooted devices are not a secure secret store).
- No microphone is held by this client during response playback. Capture reuses the Lenovo-specific adaptive sample decimator and VOICE_RECOGNITION source. PCM playback waits for the actual playback head before restarting capture.
- Follow-up listening is bounded; silence closes the session. This is intentionally half-duplex; voice barge-in is not supported.
- To switch back, long-press HELIOS, choose Gemini Live · API, then Home Assistant. The upstream updater is disabled in this fork's menu. System tools integration with the new app ID is unverified.
- Local logs: `assist-events.jsonl` in app-private storage (no API keys or transcriptions from the Gemini client).
- Build with `./gradlew :app:testDebugUnitTest :app:assembleDebug` (JDK 17, Android SDK 35, build-tools 36.0.0). Physical clock test and Gemini account access are still required.

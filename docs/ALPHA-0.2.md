# Friday Alpha 0.2 — 2026-12-12

Version 0.2-alpha, code49, package pl.mateusz.helios.ai. Separate alpha-0.2 branch derived from 0.1 documentation checkpoint 926e3c503a2a0e9513ee5130842b54b503ca9e0b. Preserves working PCM, decimator, Hey Friday model/cutoff and timed bridge. No root or firmware changes.

## Verified baseline
Alpha0.1 successful speech, volume read/write, native alarm creation, at least one actual Hey Friday detection. Confirmed Android recording policy: stock Google foreground → MediaShell silenced:false, Friday silenced:true. A new MediaShell lifecycle crash at 02:30:35.600 coincided with native tool. Timed bridge stays experimental. Do not equate hotword toggle with release of the microphone.

## Changes
- HotwordControl.java: native MediaShell IAssistantService transaction5 getter, transaction6 one boolean int (0/1) setter, verified against original stock DEX. No callback. Bind/read prior flag, explicit user operation, save original flag in local prefs before first mutation, set if changed, read back after350ms. Invalid read rejected. UI buttons Leggi, Disattiva (confirmation), Riattiva, Ripristina. No automatic write on service start/stop, no continuous retries, no Google permission modifications. The native flag may outlive Friday or be reset by stock lifecycle; restore before uninstall. Result confirms flag only, not microphone routing. If Binder blocks, worker is off main thread but transaction itself has no hard timeout.
- AlphaActivity: Avvia and Parla ora save/start without invoking HOME. Orologio Google explicitly starts vendor AssistantLauncherActivity with launch_quartz_action. Failure reported; no generic HOME fallback. Does not select a default launcher.
- GeminiProtocol: generationConfig.speechConfig.voiceConfig.prebuiltVoiceConfig.voiceName; Kore default, choices Kore/Gacrux/Sulafat/Aoede/Leda. Persist on Avvia/Parla ora, next session only. Voice request sent every session, actual rendering subject to provider; not a cloned movie voice. Mild professional personality prompt. Source https://ai.google.dev/gemini-api/docs/live-api/capabilities (Change voice and language). Reports of intermittent voice drift exist; not guaranteed by client.
- WakeWordListener: API29+ active recording config isClientSilenced, transition log and service status; unchanged source6, model, frame geometry; stays listening when framework mutes to allow recovery. API27/28 unknown state. Gemini capture aborts after policy silence sustained ~1.2s instead of waiting full VAD timeout; log session.
- AlphaVoiceService: distinguish manual/wake activation, serialize service workers on restart, avoid queued manual activation while session active, include allowlisted tool name/result status/elapsed and PCM diagnostics. No API key, audio, transcript, tool args or native IDs logged by new code.
- No VOICE_COMMUNICATION experiment yet; isolate hotword flag first. No additional tools or callback changes. Android mic arbitration docs https://developer.android.com/media/platform/sharing-audio-input and AudioRecordingConfiguration.isClientSilenced API29.

## Test order (one build)
1. Finish any alarm from stock UI. Stop old Friday. Install 0.2; same package debug signing may differ, uninstall only pl.mateusz.helios.ai if signature mismatch; key/prefs lost in that case. No vendor uninstall.
2. Open Friday Alpha, enter key, default model, Hey Friday, Kore. Timed checkbox off. Avvia. Activity should stay, no selector.
3. Scroll to Ok Google controls. Leggi, report native state. Disattiva, confirm. Report exact readback. Orologio Google. With idle wake active, check adb shell dumpsys audio | findstr /i "silenced:". Verify whether Friday silenced:false and whether MediaShell remains capturing. Say Hey Friday; compare 3–5 trials and return to idle. Capture adb logcat -d -s HeliosAlpha.
4. Ask a simple question; Kore selected with Italian speech, listen for consistency across multiple separate sessions. Check volume get/set modestly and restore; no timed operations yet. 
5. Riattiva or Ripristina and verify native state, then test Ok Google and stock clock. Restore initial flag before uninstall. If OFF fails to release mic, do not disable MediaShell; collect output and consider source7/assistant role after evidence.
6. Only after stability, opt-in timed controlled test with stock clock foreground and crash buffer. No important alarms.
Build/test status to be recorded once verified. Physical results pending. Previous 0.1 documentation retained.

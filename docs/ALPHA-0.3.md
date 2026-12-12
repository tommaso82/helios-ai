# Friday Alpha 0.3 — Audio Lab

Version 0.3-alpha/code50, branch alpha-0.3 from 749d5e5f68b5463352f7b05b54e41a01dbf175e3. Prior Alpha0.2 remains unchanged. Build succeeded and physical testing performed; see checkpoint linked below. Purpose: experimentally resolve Android recording policy without modifying stock firmware.

## Evidence and design
0.1/0.2: stock Google clock foreground can silence Friday while its service lives; confirmed dumpsys. Vendor hotword setter OFF transiently works but state reverts ON. Google microphone unmuted announcement reported; source of restoration unproved. Upstream Helios only runs wake while its own Activity is resumed; it initially used source7 successfully, later source7 sample rate became jittery around 90k/s while source6 was steadier 96k/s. See upstream artifacts/wakeword-microphone-20260915.md. No claim that source7 will resolve this firmware's policy. Android privacy-sensitive source7 is the experimental candidate.

## Changes
Independent wake_source/live_source prefs and spinner selections, presets 6/6,7/7,7/6,6/7. Public sources only: 6 VOICE_RECOGNITION (unchanged default), 7 VOICE_COMMUNICATION, 1 MIC, 9 UNPROCESSED (hardware support uncertain), 0 DEFAULT. No automatic fallback; exact requested and AudioRecord reported source logged. DEFAULT/UNPROCESSED can be mapped internally by vendor; reported source not proof of actual HAL path. No new permissions or changes to audio mode, gain, AEC, sampling rate, adaptive decimator, model, voice settings, timed bridge or native hotword control. Source6 remains default to preserve known foreground function. Each Gemini session snapshots its source; each wake listener snapshots its source. Ferma before changing settings to avoid mixing experiments. Preset buttons select values; Avvia or Parla ora saves. Hotword controls retained for manual restoration, not part of initial test. No repeated automatic native setting changes. No privileged capture.
Logs: wake capture_started requested_source/actual/session/routing, capture_policy source + silenced, periodic RMS/peak/decimation; Gemini microphone_started/released with source/session, policy silence. Existing local PCM processing, no recording saved. Unit test options mapping and fallback for invalid prefs, existing tests retained.

## Test sequence
1. Ensure no alarm ringing. In 0.2 restore Ok Google ON (Leggi). Stop and uninstall only Friday if signing differs. Install 0.3, enter API key, Kore, Hey Friday, leave timed experimental off.
2. Select preset 7/7, Avvia, use Orologio Google, wait idle. Run adb shell dumpsys audio | findstr /i "silenced:". Say Hey Friday, ask time or simple question, verify speech and follow-up. End conversation and repeat. If wake works but Gemini capture fails, compare mixed presets 7/6 and 6/7 as appropriate. For each new setting: open Friday, Ferma, select, Avvia, return stock clock. Compare baseline 6/6; use 1/1,9/9,0/0 only if needed. No blind forced fallback.
3. Collect adb logcat -d -s HeliosAlpha | findstr /i "capture_started capture_policy rms Attivato microphone_started microphone_released". Check whether policy is false in both phases, measured raw rate, factor, output intelligibility. Source7 may monopolize mic and prevent original Ok Google; confirm stock audio/clock remain usable. Physical mute must remain respected.
4. Stop Friday after tests to release mic and verify original Ok Google. Restore original hotword flag if previously changed. Alarm/timer tests deferred until wake/capture reliable. No reliance on experimental alarms.
Build result and physical results must be recorded separately.

## Final checkpoint
Build 48917344496 success; APK artifact 16590968897. See [SESSION-2026-12-12.md](SESSION-2026-12-12.md) for controlled evidence, full observed rate/RMS table, unknowns, next experiments. No source changes after code commit aabcff07f0469113b5c0b17a4328989baf4b1f47.

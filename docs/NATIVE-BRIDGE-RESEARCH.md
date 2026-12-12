# Lenovo Smart Clock 2 (Helios) — native bridge research and MVP plan

**Current handover:** see [0.5.2 physical checkpoint](ALPHA-0.5.2-TIMED.md), [consolidated independent research](INTEGRATION-NATIVE-FINDINGS-2026-12-12.md) and [original dossier](RESEARCH-FRIDAY-HELIOS-DOSSIER-2026-12-12.md). Historical plan below is preserved; current architecture uses structured timed requests, not a Google voice/text relay. Direct native timer creation still unresolved; text.QUERY is a candidate fallback only. No production certification.


Snapshot: 2026-12-12. Target: LenovoCD-24502F, MT8167, Android 10/API 29, ARMv7, 1 GB RAM, 800×480, stock density 240. Preserve stock firmware, Google clock faces, alarm/timer engine, original Assistant and physical mute. No root required for the demonstrated Binder operations. ADB setup is separate from application requirements.

## Sources and reproducibility

- [Gemini Live experimental implementation](https://github.com/tommaso82/helios-ai/tree/204103b69bc40115494e44b0e29b31f6f0df8dc9) and [successful APK build](https://github.com/tommaso82/helios-ai/actions/runs/48888364376). User confirmed voice conversation works on the physical clock.
- [Probe v0.2 source](https://github.com/tommaso82/helios-ai/tree/5db0b0169381d3e8ae84ff730b1138b10d2a47f9), [build](https://github.com/tommaso82/helios-ai/actions/runs/48898382836).
- [Probe v0.3.1 source](https://github.com/tommaso82/helios-ai/tree/9df0b4535bbb9114ce33906c840d1000b3204c50), [build](https://github.com/tommaso82/helios-ai/actions/runs/48908015188). Build tests use synthetic wire fixtures; physical results below are separate.
- Evidence: operator's ADB reports and crash logs on 2026-12-12. Protocol details are a record of the current probe implementation and earlier reverse-engineering findings, not a fresh independent decompilation of vendor binaries. No proprietary APKs, keys, private network addresses or raw personal event IDs published.

## Hardware audio and Gemini

Upstream Helios is Java, min API 27, uses local microWakeWord (Okay Nabu), Home Assistant pipeline and Lenovo-specific adaptive sample decimation. MediaShell can hold the microphone; the HAL may supply an unexpected 48 kHz stereo stream instead of requested 16 kHz mono. Preserve VOICE_RECOGNITION source and AdaptiveDecimator. Earlier JARVIS v6 spoke but exhibited possible self-feedback; v8 enrollment failed. Another Gemini client did not establish a usable session; do not adopt either as foundation.

Fork's GeminiLiveClient implements VoiceSession, using direct secure WebSocket to Google Live, user-provided key, editable model ID (tested default gemini-3.1-flash-live-preview; future availability and free quota not guaranteed). PCM input 16 kHz, output 24 kHz. Release microphone during playback, drain hardware playback head, then resume after short guard. Bounded silence/follow-up/session limits. No barge-in. Original HA mode retained. Separate app ID pl.mateusz.helios.ai. No default launcher replacement. Wake detector currently activity-bound; permanent background operation not proven. Key private preferences, not hardware encrypted. Logs must not contain credentials/audio/transcripts.

## Native surfaces

Observed installed components: com.google.android.apps.mediashell (version 1.56.285116), com.google.assistant.launcher and com.google.assistant.core (11.51.6.416171605), com.google.assistant.oemapp (version 10). Launcher shares MediaShell UID; launcher UI can crash inside MediaShell process. Original launcher class com.google.assistant.surfaces.clock.launcher.AssistantLauncherActivity, action launch_quartz_action. Do not rely on explicit launcher restart in production. Android SET_ALARM/SET_TIMER did not resolve on tested image. Private gRPC and local HTTP endpoints were identified earlier, but not validated as usable APIs; do not bypass authentication. Avoid OTA, charging-base writes, firmware changes.

All six bindings succeeded from ordinary app UID, Android 10:

| Service | Interface descriptor | Observed permissions / evidence |
|---|---|---|
| com.google.assistant.core.AssistantCoreService | com.google.assistant.libs.IAssistantUiClient | exported, no permission |
| com.google.assistant.AssistantService (MediaShell) | com.google.assistant.IAssistantService | exported, no permission |
| com.google.android.apps.cast.manager.CastManagerService (MediaShell) | com.google.android.apps.cast.ICastManager | exported, CAST_MANAGER permission |
| com.google.android.apps.cast.manager.RemoteControlManagerService (MediaShell) | com.google.android.apps.cast.IRemoteControlManager | exported, REMOTE_CONTROL_MANAGER permission |
| com.google.assistant.oemapp.ScoriaAssistantOemService | com.google.assistant.IAssistantOemService | exported, no permission, action com.google.assistant.START_OEM_SERVICE |
| com.google.assistant.oemapp.ScoriaAssistantOemAccessoryService | com.google.assistant.IAssistantOemAccessoryService | exported, no permission, action com.google.assistant.START_OEM_ACCESSORY_SERVICE |

Binding does not establish access to every method. Always validate descriptor before transact. No undocumented transaction guessing in normal use.

## Binder wire reference (probe implementation)

Core calls use interface token, synchronous transact and readException. Transaction 5 writes a protobuf byte array (display request). Request field 1 wraps ID field 1 (varint long); field 23 wraps timed operation. Existing tested encodings:

| Operation | Nested operation field | Payload |
|---|---:|---|
| List events | 1 | empty message |
| Delete event | 2 | alarm field 1 or timer field 2, nested field 1 containing exactly one full event received from list |
| Stop ringing | 3 | field 1 enum 1; effect not conclusively validated due UI crash |
| Snooze alarm | 4 | field 1 ID bytes; untested |
| Create one-time alarm | 5 | alarm field 2 time (hour 1, minute 2); field 3 date (year 1, month 2, day 3) |
| Enable/disable alarm | 6 | field 1 ID bytes, field 2 boolean (true enable) |
| Pause/resume timer | 7 | field 1 ID bytes, field 2 boolean (true pause, false resume) |

IDs must be retained as opaque bytes, never recreated from diagnostic hash. Local timezone and next occurrence, explicit confirmation for ambiguous/destructive actions, no bulk deletion, no blind retries. Create timer and recurring alarm wire schemas not established.

Core getters: tx23 media volume integer, tx17 alarm volume integer, tx14 brightness-related integer (likely mode, semantic meaning unverified), tx15 brightness-related double. Setters tx22 media and tx16 alarm, three integer parcel values (target, flags 0/1 media; 1/0 alarm). Actual volume 0–100; observed media 78→73→78; alarm 46→40 on target 41, restored 45 instead of 46. Quantization suspected, not proved. Do not blindly retry to compensate. Android AudioManager readings agree with native readbacks. Brightness setters unverified. MediaShell AssistantService tx5 hotword enabled returned 1. OEM tx14 max output 80, tx11 mic sensitivity -29 (units unverified); accessory tx6 LED state 0, no base attached. Android mic mute read false. Brightness example Android 3, Core integer 1, double 8.873565094161137; not a calibrated mapping.

## Callback and response parser

Earlier analysis indicated Core has a single UI callback and MediaShell multi-client dispatcher; do not replace Core UI callback. Probe NativeEvents registers via MediaShell tx1, descriptor com.google.assistant.IAssistantCallback. Callback tx9 byte array, tx10 returns integer 1. Current implementation acknowledges other codes 1–11; this is **experimental and not safe to promote as-is**. Verify exact signatures, return values, dispatch semantics, unregister/lifetime and death handling from matching vendor implementation before production. A capture window alone does not unregister callback; force-stop probe ends its binder. Retain no unrelated speech/frame data.

Observed correlated DisplayEvent result: top field 4; result field 1 wraps request ID; field 2 scalar 1 repeatedly seen on successful operations; formal enum not established. Do not gate on zero or treat 1 as universal success. Result field 7 → field 1 → pair fields 1 alarm list and 2 timer list. Each list has repeated field 1 event; field 7 metadata observed in alarm list even when empty (11-byte submessage; not an alarm). Event field 1 opaque ID; alarm field 2 time, field 3 date, field 5 state. Timer field 2 state. Timer name/duration/deadline fields not verified. Top-level field 20 handling in current probe is tentative; asynchronous callbacks produced IllegalArgumentException. Do not use unsolicited updates as authoritative until schema fixed. Absent list differs from empty list. A list snapshot must be fresh, complete, correlated and validated before mutations. Report partial decode as unknown; unknown event format must not be interpreted as no events.

## Physical device results

| Capability | Evidence / status |
|---|---|
| Gemini Live voice | User confirmed first APK worked; continuous coexistence not proven |
| Local wake | Existing Okay Nabu mechanism available; background and alternative models not validated |
| Create one-time alarm | Native list contained requested 01:58 on 12 Dec 2026 after command |
| List alarms and timers | Both received via matched request; one alarm and one Google-created timer decoded |
| Disable alarm | Same event state 1→4 |
| Enable alarm | Implemented, no conclusive report of transition |
| Delete alarm | Implemented, no isolated proof |
| Snooze | Implemented, untested |
| Stop ringing | Correlated response and later empty alarm list, but original UI crashed; not validated |
| Pause timer | Same ID state 1→2 |
| Resume timer | Same ID state 2→1 |
| Delete timer | One timer→zero, alarm unaffected |
| Create timer | No verified encoding |
| Timer duration/remaining | Not decoded |
| Media/alarm volume | Reversible decrease shown; alarm one-point restore drift |
| Read brightness/mic mute/hotword | Values observed, brightness mode/scale semantics incomplete |
| Media transport | Android key 126 (play), 86 (stop) dispatched; no playback result observed. Pause/next/previous code present, not native Cast validation |
| Radio/Spotify/YouTube | Not implemented/verified |
| Night mode / brightness write | Not implemented/verified |

## Stability incident — release blocker

2026-12-12: MediaShell main-thread crashes at 01:45:00 and 01:58:58, ClockFaceHandler → ViewManager.F/G → null GlanceableContainerHolder.getChildCount. At 01:58:32 AssistantLauncherActivity startup failed: AlarmRingerManager → ViewManager.A/B/l → null bwa.d. Process IDs changed, automatic recovery observed. Earlier 01:45 crash precedes the later 01:58 alarm; do not assume one specific alarm caused all crashes. No direct callback stack in exceptions. Probe errors during asynchronous parsing are a separate symptom, possible related cause not established.

Isolation: stock density 240; after force-stop Probe, Google-created alarm rang/stopped normally with no new crash reported. Probe in foreground with fresh process and no Leggi eventi (no callback registration) also allowed native alarm UI to take over, ring and stop normally. Callback registered with Google UI foreground not tested; operator requested stopping alarm test series. Callback or interaction/lifecycle issue remains unresolved. Do not claim callback proven causal, or background alone a cure. Do not certify unattended alarm reliability. Stop/force-stop experimental bridge if instability appears. No clear-data, disabling or patching vendor apps. Test logs with timestamps rather than clear old crash history.

## MVP: Gemini as external conversational engine, device functions local

Interpret external as Google's cloud Live API called from the Android app (as already tested), not an additional VPS/proxy. A separate server can be considered later. Start from gemini-live, port only independently tested bridge primitives from native-bridge-probe. One APK, no HA requirement, no root, no replacement of stock HOME. Keep both research branches available.

1. Extract a lifecycle-managed NativeBridge independent of Activity, serialize commands, descriptor validation, timeouts, correlated results, handle binder death. Repair callback contract and unregister/teardown before enabling permanent native operations. Prefer a scoped, verified callback; do not guess an unregister transaction. Keep a safe conversation-only fallback. Native volume controls can work without callback.
2. Add Gemini Live function declarations in setup and handle toolCall/functionCalls in the actual WebSocket receive loop, including while awaiting first audio or during playback. Send toolResponse/functionResponses with matching ID and name; support multiple calls, cancellation, bounded execution, avoid deadlocks and audio echo. Validate allowlisted args, local confirmation for delete/ambiguity, no arbitrary Binder or shell access. Do not use a second LLM or depend on HA. [Official Live WebSocket guide](https://ai.google.dev/gemini-api/docs/live-api/get-started-websocket).
3. Start with read device status and volume read/set (with native readback), create/list/disable one-time alarm, list/pause/resume/delete timer once callback stability gate is satisfied. Tool responses distinguish verified, rejected, timeout/unknown; state-changing success requires fresh native readback, not a Binder acknowledgement. Do not expose unvalidated stop/snooze/enable/delete alarm as reliable operations. No create_timer declaration until verified; timers can still be created with original Google.
4. Move wake listener and Gemini session to Android 10-compatible microphone foreground service with visible notification, explicit user activation, start/stop controls, physical mute handling, bounded local resources and recovery. Stock clock remains foreground. Reuse tested half-duplex pipeline. Check coexistence with Google mic, alarm audio priority, wake-word false triggers and app lifecycle; stop local playback/listening when native alarm rings if a verified signal exists. Background microphone/access behavior on this ROM is not yet demonstrated.
5. Provide minimal settings Activity: API key, model, start/stop assistant, wake selection later, connection/diagnostics. Retain existing wake model for first smoke build or offer manual activation. Key never sent to repository; no extra server required. Stable debug/release signing strategy so builds can update without losing settings (current ephemeral CI signing requires uninstall). Document install/rollback; default launcher unchanged.
6. Unit tests for tool validation, timeout/cancellation, correlation, list parsing including metadata/unknown fields, no duplicate execution. One grouped hardware acceptance pass: conversational audio + volume readback + confirmed native operations + background/idle/wake + no new MediaShell crashes. Release gate: stock Google alarms and clock remain reliable with assistant active. Operator deferred further alarm tests now, not a waiver of this eventual gate.

## Deferred items, not prerequisites for a restricted base

Native timer creation, duration/remaining decoding, recurring alarms, enable/delete/snooze/stop alarm verification, Cast transport and metadata, media launch (radio/Spotify/YouTube), brightness writes/mode semantics, night mode, selectable validated microWakeWord models, autostart, barge-in. No charging base testing without hardware. For a useful fully voice-controlled timer, creation is a separate high-priority feature, not yet available. For production, prioritize callback stability above feature breadth.

No application source changed by this documentation; no new APK required.

## Checkpoint successivo
[Inventario APK verificato](VENDOR-APK-INVENTORY.md) e [risultati fisici Alpha 0.3](SESSION-2026-12-12.md). Le transazioni hotword 5/6 sono state effettivamente provate in 0.2, OFF temporaneo poi ON; non risolta acquisizione. Il nuovo approccio source7 ha mostrato entrambe le sessioni non silenziate, wake non affidabile. Non confondere con prova della stabilità timed.

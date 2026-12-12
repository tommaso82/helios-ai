# Friday / Helios AI — passaggio di consegne autonomo

Data: 2026-12-12. Baseline: utente ha installato Alpha 0.1; nessun esito della nuova app ancora fornito.

## 1. Obiettivo
Lenovo Smart Clock 2, firmware stock, quadranti e motori sveglia/timer/volume originali. Una sola app Friday usa microWakeWord locale e Gemini Live API diretta. Il vecchio Ok Google può convivere; in futuro valutare disattivazione della sola hotword, mai spegnere MediaShell. Nessun HA o VPS. Touch, speaker e microfono originali. Nessun bootloader unlock, flash o reset. RAM 1 GB: limitare dipendenze, acquisizioni audio e modelli. Nessuna base ricarica presente: niente test dock/LED. Hey Friday è scelta esplicita dell'utente; fallback Nabu. Utente preferisce prima discutere, poi implementare su GitHub, senza sorgenti completi in chat; accorpare build e dare nomi esatti dei pulsanti.

## 2. Storia Git e snapshot
Repository tommaso82/helios-ai (pubblico), fork SychPL/helios.
- main: 7033db6064cc19e5e7fb981413865a5f443e8f0a, upstream intatto.
- gemini-live: 204103b69bc40115494e44b0e29b31f6f0df8dc9, primo prototipo Gemini verificato.
- f05175739fdca43383060df6e68a626105b1c129: cache SDK/Gradle.
- 276b3133c6a344205d7f1be7a348648e9bfc5cc2: doc MVP.
- native-bridge-probe: 315d35e8e0a3256f89ab38e9acc7f0d61477720d (0.1), 5db0b0169381d3e8ae84ff730b1138b10d2a47f9 (0.2), 41abdcfd739ef11e6c2a3f7e75ff9e472df60d73 (0.3), 9df0b4535bbb9114ce33906c840d1000b3204c50 (0.3.1), 2cafcc15c9315548eab841b1b5516d9f1349aa11 (ricerca documentata).
- alpha-0.1: 0bae5a15c7d3151a08e8102c56e0387d6f62093b, prima app integrata. Sviluppare su questo ramo o derivato. Probe è albero autonomo, non fare merge integrale. I branch precedenti sono punti di recupero. [skip ci] per doc-only.

## 3. Cronologia e decisioni
1. Accesso browser/mini launcher, SmartClock2Tool, ADB. Vedi Hardware Access. Bootloader bloccato, nessun flash.
2. JARVIS-Voice-Assistant (tajim879/JARVIS-Voice-Assistant, com.jarvis.assistant): v8 enrollment fallito (audio troppo breve); v6 conversazione riuscita ma sospetto autoascolto. Analisi precedente v6: VOICE_COMMUNICATION, AEC/NS/AGC best effort; mancata riapplicazione effetti in recovery; coda software vuota non implica hardware playback terminato; possibile ripartenza mic troppo presto. Nesso non provato. Scartato.
3. mdmaher-arc/gemini-live-client v1.0.1, com.geminilive.client: ascolto breve poi chiusura; modelli hardcoded obsoleti nella versione esaminata. Scartato.
4. Helios v0.21.0 upstream: Java API27+, costruito per Lenovo, microWakeWord locale e HA. Riuso audio Lenovo e JNI ARMv7, non backend HA.
5. Primo Gemini Live app pl.mateusz.helios.ai: chiave AI Studio personale, modello editabile, WebSocket diretto, half duplex. Utente confermò conversazione funzionante. Nabu non gradito. Non verificata convivenza permanente o wake in background. App rimossa per test puliti.
6. Analisi APK vendor (non pubblicati): MediaShell, Assistant Launcher, Assistant Core e OEM. Accesso Binder ordinario riuscito; v0.2 sveglia e volumi, v0.3 callback, v0.3.1 correzione parser (status==0 errato), lettura e mutazioni timer/sveglia. Vedere copia locale Research per dettaglio transazioni e schema. I risultati storici non sono una nuova decompilazione indipendente.
7. Crash UI Google, isolamento parziale. Utente ha chiesto di interrompere ripetizioni dei test sveglia e procedere. Non assumere risoluzione.
8. Hey Friday recuperato da sorgente community con manifest, modello e licenza. Integrato Alpha su gemini-live. APK compilato e installazione confermata.

## 4. Evidenze fisiche precedenti
- Tutti i sei servizi Binder connessi da normale UID.
- Media volume 78→richiesta 73→73→78. Alarm volume 46→richiesta 41→40→45: scostamento di un punto; quantizzazione ipotizzata, non provata.
- Core brightness int 0/1 e double 8.87,19.84,0; Android raw 3,11,1. Significato scala/modo non stabilito. Hotword stock tx5=1.
- Creazione sveglia 01:58 del 12/12/2026, confermata lista nativa. Disabilita: stato 1→4. Riabilitazione, snooze, elimina non confermati conclusivamente. Stop: callback e lista poi vuota, ma crash durante prova.
- Timer creato da Google: stesso ID, pausa stato1→2, ripresa2→1, elimina count1→0. Creazione timer non verificata, durata residua non decodificata.
- LIST correlata: result field2=1; response shape 1/2:7,2/0,7/2:143 con eventi; ALARMS 1/2:66,7/2:11; TIMERS 1/2:53 in esecuzione, 1/2:50 in pausa; lista timer vuota shape vuota, lista sveglie vuota ha metadata 7/2:11. Campo 2 enum non provato; non equiparare ack a successo. Opaque native IDs, hash solo riferimento.
- Media keys Android 126 PLAY e 86 STOP dispatchati, effetto non confermato; non è controllo Cast nativo.
- OEM max output80, mic sensitivity -29 (unità non note), base LED0. Nessuna scrittura dock.
- Gemini prima APK funzionante per voce; Alpha e Hey Friday ancora da testare.

## 5. Incidenti e mitigazione
12 dicembre: MediaShell main thread 01:45:00 e 01:58:58, ClockFaceHandler→ViewManager.F/G→null GlanceableContainerHolder.getChildCount. 01:58:32 AssistantLauncherActivity, AlarmRingerManager→ViewManager.A/B/l→null bwa.d. Processi ripartiti automaticamente. Launcher condivide processo/UID MediaShell. Nessun frame stack attribuisce direttamente il crash al nostro callback.
Densità 240 stock. Probe force-stop: allarme Google suona e si ferma normalmente. Probe fresco in primo piano senza Leggi eventi (senza registrare callback): allarme Google prende primo piano e funziona. Test callback attivo + UI Google in primo piano non eseguito. Correlazione con callback plausibile, causa non dimostrata. Errori IllegalArgumentException su eventi asincroni separati.
Alpha: callback a richiesta in processo privato :timed (stesso UID), terminato su unbind/destroy; no callback permanente. Non è unregister verificato né cura garantita. Opzione sperimentale default off e avviso. Non usare Friday come unica sveglia importante. Volumi non richiedono callback.

## 6. Mappa codice attuale
Java sotto app/src/main/java/pl/mateusz/helios/:
- AlphaActivity: impostazioni key/model/wake/timed; Avvia, Parla ora, Ferma, Orologio Google, Aggiorna stato; permesso mic.
- AlphaPrefs: SharedPreferences friday_alpha.
- AlphaVoiceService: servizio foreground con notifica, partial wake lock, singolo worker, wake/manuale, cancel. START_NOT_STICKY, no boot autostart.
- WakeWordListener, AdaptiveDecimator: VOICE_RECOGNITION source6, mic 16k mono richiesto, JNI microWakeWord frame160, correzione sample flood (~6x quando altro client 48k stereo). Conservare la pipeline.
- GeminiLiveClient, GeminiProtocol, VoiceSession: WebSocket, VAD, capture/release, PCM24k, audio focus, tool calls.
- DeviceTools: dichiarazioni strumenti, validazione, readback volumi, routing timed.
- NativeBinding: bind+descriptor, Parcel, readException, unbind.
- TimedBridgeClient/TimedBridgeService: Messenger tra processi, callback temporaneo, snapshot prima/dopo, terminate.
- TimedProtocol: codec Protobuf minimo, ID opachi, operazioni verificate.
- Manifest: launcher AlphaActivity, MainActivity privata, nessun HOME; servizi privati; RECORD_AUDIO/INTERNET/FOREGROUND_SERVICE/WAKE_LOCK.
- app/build.gradle: pl.mateusz.helios.ai, versionCode48, versionName 0.1-alpha, min27 target29 compile35, build-tools36.0.0, Java8.
- AlphaToolsTest, GeminiProtocolTest: unit tests schema opt-in, range e framing.
- .github/workflows/build-helios-ai.yml: Alpha build JDK17, cache, test, assemble, verifica firma/ABI/asset.
Vecchie classi HA rimangono nel sorgente ma non nel percorso Alpha. Non avviare HeliosService HA. L'azione Orologio Google è intent HOME, non avvio esplicito launcher: se default è mini launcher, può tornare lì.

## 7. Audio / API / wake
Wake → rilascio mic → Gemini Live → AudioRecord mono16k con AdaptiveDecimator → PCM input → audioStreamEnd → tools e/o PCM output24k → attesa playback head → guard250ms → follow-up o wake. No barge-in. Sessione max8min/20 turni; cattura max30s, no speech12s primo turno/7s follow-up; silenzio1.6s. Queue128, messaggio max1MB. Audio focus loss cancella sessione. Android mic mute controllato, mapping switch fisico non verificato. Wake lock continuo da misurare. Background mic/Google convivenza non provati nell'Alpha.
Endpoint wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent, TLS, key in query (mai loggare URI). Default gemini-3.1-flash-live-preview già provato prima Alpha, editabile; disponibilità/quota possono cambiare. Key privata ma non crittografata, root può leggerla. No secondo LLM. Frasi in italiano.
Hey Friday: repository joshuaboniface/Custom_V2_MicroWakeWords @ ac1787caa0867065f857611849416c907344ab50, models/hey_friday/hey_friday.tflite, blob1c01f83975143709967b75c6be5dc504feeaee3c, manifest04867852c06e81f9d372a5ca685a642a6a6ed268. Autore NathanCu@community.home-assistant.io, upstream JohnnyPrimus/Custom_V2_MicroWakeWords. v2, en, cutoff0.66/window10/step10, arena25544, min ESPHome2024.7.0. Incluso base64 asset, decode in memoria; manifest/licenza Apache2/attribuzione. Nessun benchmark su Lenovo o accento italiano. Nabu fallback upstream cutoff0.85/window5/step10. Un solo modello per volta. Hey Jarvis/Mycroft/Alexa ufficiali v2 candidati non inclusi. Solo lettura hotword Google tx5; setter non verificato.

## 8. Function calling implementato
Setup tools/functionDeclarations; ricezione toolCall/functionCalls; risposta toolResponse/functionResponses con id,name,response. Tool call passa da cattura a risposta. Cache ID max64/sessione, max8 per batch. Evita doppia esecuzione stesso ID, non garantisce replay con ID diverso.
Default get_device_status (ora locale, volumi, mute, raw brightness), set_volume(stream media/alarm, percent integer0..100). Restituisce actual/exact. Opt-in list_events, create_alarm(hour0..23,minute0..59,date ISO opzionale; prossima occorrenza locale), disable_alarm(ref), pause_timer(ref), resume_timer(ref), delete_timer(ref). Lista fresca prima/dopo, match ID nativo. Rifiuta creazione duplicata allo stesso orario/data, passato o oltre un anno. No create_timer, stop/snooze/enable/delete alarm.
Risposte verified/rejected/unknown; non dichiarare target esatto se exact=false; niente retry automatico esito incerto. Nessuna shell arbitraria. Conferme dipendono anche dal prompt del modello, non da UI obbligatoria. Ref hash diagnostico con collision check, da sostituire con handle per sessione.
Rischi da correggere: Binder synchronous transact può bloccarsi nonostante timeout attesa/bind; toolCallCancellation non trattato esplicitamente; mutazione già inviata non annullabile; stop/restart rapido può sovrapporre worker prima di completa terminazione; mapping mute fisico e focus/volume da provare; callback ack codici1..11 sperimentale, contratto non confermato; process death non prova rimozione; parser asincrono ignorato, errore schema non deve diventare lista vuota; durata timer non decodificata. Mai registrare callback singolo AssistantCoreService al posto del launcher.

## 9. Build e stato
Gemini run48888364376, artifact16574798754; run48887800505 e48888211426 fallirono SDK (tools obsoleto e sdkmanager PATH); fix setup-android@v3 con packages platform-tools platforms;android-35 build-tools;36.0.0. Cache branch non-main scrivibile e --build-cache. Probe run48896418826 v0.1,48898382836 v0.2,48907268303 v0.3,48908015188 v0.3.1.
Alpha run48911994016: test/build, apksigner/aapt, ARMv7 libmicrowakeword.so, asset Friday e upload riusciti. Artifact16589320142, unit tests16588044308. APK friday-alpha-0.1.apk. Firma debug CI non persistente; possibile uninstall per signature mismatch (perde preferenze); no uninstall app stock. Artifact scade, ricostruire da commit.
Utente: "ok installato". Nessun esito di primo avvio ancora. Seguire Validation Plan. Non scambiare successo build per compatibilità reale.

## 10. Roadmap
A. Smoke test senza timed, Gemini manuale, Hey Friday, fallback, volume/status, HOME originale, stop.
B. Wake/background affidabilità, audio echo, mic contention, focus, mute, risorse e lifecycle. Non cambiare pipeline senza dati.
C. Bridge sperimentale integrato: lista, timer creato da Google e operazioni, poi sveglia di prova. Contratto callback e stabilità stock sono release gate, non ripetere decine di test senza motivo.
D. Creazione timer, durata/residuo, gestione completa sveglie, brightness/mode/night mode. Ricostruire schema da binari giusti.
E. CastManager/RemoteControlManager: stato/brano/artista, controllo nativo, radio/Spotify/YouTube (possibilità/auth/licenze da verificare).
F. Wake alternative, hotword Google selettivo e restore, autostart, sensibilità, firma stabile.
Questi documenti conservano conoscenze disponibili e fonti sorgenti. Non contengono tutti i log grezzi né gli APK proprietari. Per verifiche ulteriori recuperare APK originali/versioni/SHA256.

## 11. Checkpoint successivo alla prima installazione

## First integrated hardware test — 2026-12-12
Operator reports successful Gemini conversation, reading current volume, changing volume, and creating a native alarm with Friday. The original Google alarm screen subsequently appeared; disabling the alarm was not completed. No logs or crash-buffer check supplied yet, so no claim of crash-free operation, exact volume readback, or permanent background stability. Hey Friday wake activation completely failed according to operator. Manual conversation path worked; exact activation path not explicitly stated. The HOME selector repeatedly appeared after Avvia and Orologio Google (screenshot: Launcher and Assistant Core choices). Both actions currently invoke generic ACTION_MAIN/CATEGORY_HOME via AlphaActivity.home(). Fix proposal: Avvia starts service without launching generic HOME; Orologio Google explicitly targets stock launcher via previously tested launch_quartz_action, with safe failure handling; do not change default HOME. For wake diagnosis collect adb logcat -d -s HeliosAlpha before stopping app, then compare Okay Nabu fallback under the same conditions (Ferma, select Nabu, Avvia); inspect wake RMS/frame/rate/decim, native model init and background mic contention. Do not silently substitute wake word. Collect crash buffer to check whether the native alarm screen was normal or accompanied by a new crash. Group fixes after evidence; no code or APK changed in this checkpoint.

Priorità prossima: diagnosi wake Friday vs Nabu, correggere HOME, poi test raggruppato Alpha. Non ricompilare prima della diagnosi se evitabile. Il presente checkpoint prevale sulle precedenti frasi di stato che indicano Alpha non ancora provata.

## Alpha 0.1 — first hardware log analysis (2026-12-12 02:25–02:33)
Wake capture source6, client16k mono/device48k stereo, ~1500 frames/15s, measured rate ~15821–16179, decim1 calibrated. Concurrent source1 client48k stereo. RMS9 peak463 initially, later RMS3 peak10–12, then repeated exact zeros from 02:31:38 to 02:33:23 after session ready at 02:31:23. This is strong evidence of silent capture (routing/arbitration suspected, not proved); not evidence of an incompatible wake model. Log "Attivato" does not distinguish manual vs detector activation. Need controlled speech while sampling, foreground vs background comparison and Nabu control. Android mic mute / active recording client silencing inspection useful. Do not tune cutoff before confirming meaningful PCM. Source1 session changed 945→1201 after MediaShell crash. No 6x flood in these samples. 
Gemini successful sessions 02:29:10 and 02:30:54, six native_tool events. Execution intervals 79,313,334,332,900,1968ms (from Esecuzione comando to native_tool log, excludes model generation). These logs omit tool name/status, so exact tool results rely on operator report. First attempt no speech, second timeout 45s after capture ended, later successful. PCM release/drain/follow-up cycles observed. 
Additional MediaShell crashes: 02:05:08 PID9227 IllegalStateException Can not perform this action after onSaveInstanceState at bwa.b/bwz.onAnimationEnd; 02:30:35.600 PID9974 same exception at ViewManager.y/B, cfd.l/bus.e. Second crash occurs during native tool interval 02:30:35.069–35.969. Temporal correlation, not causality. Earlier 02:05 crash predates Alpha conversation log; precise app state unknown. Temporary callback process containment does not guarantee vendor stability. Release gate remains. Record exact tool name + status (no args/IDs/private content) in future diagnostics, preserve exception stack separately. 
Next: controlled audio comparison without rebuild; inspect dumpsys audio recording configuration and activity foreground, compare speech with Alpha Activity visible vs Google UI background, Nabu fallback only after capture confirmed. Keep Google enabled, no system APK changes. Fix generic HOME intent and improve wake/session diagnostics together in next build.

## Foreground wake isolation — 2026-12-12 02:35
After request to open Alpha Activity without pressing Avvia/Ferma/Parla ora and speak, supplied log shows same wake recording session 1305 recovering from repeated RMS=0 peak=0 through 02:34:53 to RMS2 peak10 at 02:35:08, RMS6 peak84 at 02:35:23, RMS20 peak947 at 02:35:38, followed by Attivato at 02:35:40.983. Concurrent source1 session1201 unchanged, source6 session1305 unchanged, decim1, measured rate near16k. Strong evidence signal availability can change without reopening AudioRecord; foreground priority/routing suspected, not yet proved. If operator confirms no manual activation, this is first positive Hey Friday detector test. Log alone does not distinguish activation source. At 02:37:58 new wake session1473 RMS7 peak106. Next isolate background again while speaking and inspect Android recording silencing state; no threshold/model changes before audio diagnosis. No source changes or rebuild.

## Operator confirmation — wake detector
Operator confirms Hey Friday activated from spoken wake word without pressing any button, initially working and subsequently failing. Therefore the community v2 model loads and performs at least one successful detection on the physical Lenovo. Reliability is not established. Prior RMS-zero evidence points to intermittent capture availability; Android arbitration/routing is suspected, not proven. Preserve Friday model and official author parameters until audio path is diagnosed. Next inspect dumpsys audio recording activity/silencing and compare foreground/background under controlled speech. Do not disable MediaShell. No application changes.

## AudioService dump — 2026-12-12 02:41:24
Snapshot did not capture idle wake recording: only Google MediaShell UID10048 MIC session1201, 48k stereo, silenced:false; ECHO_REFERENCE riid1303 active without config. Last Friday VOICE_RECOGNITION session1545 stopped 02:40:42.614; Friday retained GAIN_TRANSIENT_MAY_DUCK from 02:40:10.827, with no abandon yet in dump. Hence cannot infer Friday client silenced flag from this snapshot. Google MediaPlayer1599 started 02:40:49, restarts ~12s (02:41:02/14); possible looping alarm, not proved. Media30/alarm44. Native Core music writes at 02:29:48=50, 02:29:56=70, 02:30:05=50 independently corroborate integrated volume control. Next: stop any ringing alarm via stock UI, wait for Friday wake-ready (not Live session), take filtered dumpsys audio silenced lines while stock clock foreground and spoken wake failing; optionally compare Activity foreground. Android10 concurrent input rules can silence a client without stopping its capture (https://developer.android.com/media/platform/sharing-audio-input); not yet established here. No rebuild or system changes.

## Confirmed microphone arbitration — 2026-12-12
Operator returned to stock Google clock via HOME; Friday stopped responding. Simultaneous `adb shell dumpsys audio | findstr /i "silenced:"` shows MediaShell UID10048 session1201 source MIC 48k stereo, patch192, silenced:false; Friday UID10071 session1569 source VOICE_RECOGNITION client16k mono device48k stereo, same patch192, silenced:true. This confirms Android explicitly silences Friday in this state, rather than a model/decimator failure. Hey Friday has already detected spoken wake word physically. Next priority: investigate verified reversible selective native hotword control, preserving MediaShell, stock clock, alarms/timers. Previously observed hotword getter transaction5 is not sufficient evidence for setter ID/signature or actual microphone release. Do not guess transactions, disable MediaShell, revoke its microphone permission, or modify vendor firmware. Validate native hotword toggle/readback, input capture release or silenced:false, stock clock and alarm/timer functions, then restoration; no code/build changes in this checkpoint. Alternative if native toggle does not release microphone: evaluate supported Android assistant role/input arbitration mechanisms and constraints. Add recording silencing diagnostics in next Alpha.

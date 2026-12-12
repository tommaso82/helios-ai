# Checkpoint fisico Alpha 0.4.3 — 12 dicembre 2026

Baseline c18cc37b784fcf314cfdae50b74729efb568d177, versionCode54, stesso package pl.mateusz.helios.ai. CI run 48994241733, artifact 16625386841 (friday-alpha-0.4.3-arm32); file estratto usato dall'utente friday-alpha-0.4.3.apk. Non assumere firma debug stabile tra runner. Installazione -r fallita INSTALL_FAILED_UPDATE_INCOMPATIBLE; utente ha disinstallato e reinstallato, perdendo preferenze/chiave. Laboratorio pl.mateusz.helios.wakelab rimosso; vecchio com.jarvis.assistant già assente. Conservare clockadbprobe, l.l, Key Mapper, Simple Keyboard; non rimuovere software stock. Baseline 0.4.2 e laboratori restano nei rami originali.

## Configurazione e misure

Nabu, soglia 0.85 (effettiva 0.84705883), wake native 48000 stereo PCM16, source7, mix, 3840 byte/20 ms, buffer9600 frame, route device15. AEC auto available true, NS/AGC unavailable; stream_effects variabile. Gemini source7 16000 mono, AdaptiveDecimator factor1, misure 15960–16059 campioni/s. Gemini model gemini-3.1-flash-live-preview voce Aoede. Cue abilitato ma indisponibile. Utente conferma silenzio dopo la risposta. Non misurato success rate Nabu reale, non provati Jarvis/Friday in questa sessione.

Log HeliosAlpha PID6486, ora locale:
| Ora | Evento |
|---|---|
| 17:06:53.119 | wake capture session2385 |
| 17:06:55.297 | ready epoch2 |
| 17:06:57.325–58.064 | reset in-place ripetuti epoch3–7 |
| 17:06:58.739 | realtime_error IllegalStateException repeated_discontinuity |
| 17:06:59.116 | stopped read_frames264960 dropped_blocks41 dropped_samples78720 discontinuities8 overflows2 stale_blocks4 |
| 17:07:01.352 | nuovo recorder session2409 |
| 17:07:03.749 | ready epoch2 |
| 17:07:14.356 | hit .8713725 age35ms wait13ms timestamp estimated |
| 17:07:14.419 | stop read617280 drop1 disc2 overflow0 stale0 |
| 17:07:15.358 | gemini_connected |
| 17:07:15.412 | listen_cue unavailable |
| 17:07:15.463 | mic start session2417 |
| 17:07:28.631 | capture_end server_response speech=true samples209920 followup=false |
| 17:07:30.931 | playback_completed 53775 frames |
| 17:07:31.322 | follow-up mic |
| 17:07:36.292 | server_response speech=true samples78400 |
| 17:07:42.016 | playback_completed 134175 frames |
| 17:07:42.676 | follow-up mic |
| 17:07:45.159 | local_silence speech=true samples39040 |
| 17:07:45.163 | audio_end |
| 17:08:30.183 | Gemini timeout response |
| 17:08:32.858 | wake_ready epoch2 |
| 17:08:51.911 | hit .8698039 age30ms wait7ms |
| 17:08:51.952 | stop read1016640 drop3 disc2 overflow0 stale0 |
| 17:08:52.316 | Gemini connected |
| 17:08:52.376 | mic start session2489 |
| 17:08:54.494 | server_response speech=true samples32960 |
| 17:08:58.793 | playback_completed 102241 frames |
| 17:08:59.135 | follow-up mic |
| 17:09:01.696 | server_response speech=true samples40320 |
| 17:09:06.430 | playback_completed 111361 frames |
| 17:09:06.771 | follow-up mic |
| 17:09:14.512 | local_silence speech=true samples122880 |
| 17:09:14.516 | audio_end |
| 17:09:59.538 | Gemini timeout response |
| 17:10:00.134 | wake capture session2553 |
| 17:10:02.191 | ready epoch2 |

Timeout effettivi 45.020 e 45.022s dopo audio_end. Ritorno ready circa 2.67 e 2.65s dopo timeout. Hit→Gemini mic 1.107s e 0.465s. Playback PCM realmente completato: non è un crash né blocco AudioTrack. Durante Live il detector wake non è in esecuzione per architettura. Non attribuire automaticamente ogni speech=true a RMS: server ACTIVITY_START scrive lo stesso flag, nessun log separato. Possibili rumori, coda eco, falso VAD, eventi residui, o protocollo turn non correttamente sincronizzato. Le risposte follow-up osservate non dimostrano che l'utente abbia parlato.

## Timestamp e policy

Prima sessione frame -292419360, -292406880, -292394400 con incremento12480 ogni circa260ms = circa48k/s; stamp_ns 19000137244062, 19000397238780, 19000657240652; delta now-stamp pochi ms. Sessione2553 frame -294754080, -294741600, -294729120. Clock rifiuta negative_frame prima di ancorare; usa readEnd - duration come stima, non timestamp hardware. Possibili offset/contatore wrap/vendor bug, non risolto. Non convertire semplicemente a unsigned senza definire origine e validare correlazione frame locale/tempo. Stock source1 session9 inizialmente silenced=true, poi false; Friday source7 false. Non promettere coesistenza universale. Prima sessione 8 disc/2 overflow/4 stale; successive due hit senza overflow/stale. Causa iniziale non provata: non abbassare guard indiscriminatamente.

## Audit sorgente esatto 0.4.3

app/src/main/java/pl/mateusz/helios/GeminiLiveClient.java: run() 76–115 crea socket per conversazione, setup, loop max20 turni/8min, capture→play→250ms. capture 121–209 apre e rilascia AudioRecord ad ogni turno. Local RMS floor12, soglia max(30,floor*2.5), 3 finestre consecutive, aggiorna lastVoice; voiceActivity ACTIVITY_START imposta stesso speech. Nessun ACTIVITY_END esplicito, waitingForInput ignorato. No speech deadline 7s follow-up/12s primo, silence 1600ms, capture cap30s. response() 116–120 considera toolCall, modelTurn, turnComplete o generationComplete sufficienti; distinguere metadata da vera risposta e turn boundaries. Se pending server_response, invia endAudio anche dopo inizio risposta e ritorna senza flush dei residui; verificare se questo crea confusione tra turni. Altrimenti local_silence invia residuo e audioStreamEnd, attende 45s. audioStreamEnd non è un activityEnd manuale. play() 255–305 attende turnComplete e drain; phase variabile non sempre aggiornata coerentemente. GeminiProtocol.java 16–32 setup non configura VAD esplicitamente; default automatico. AudioStreamEnd true. Nessuna evidenza che l'API garantisca eventi voiceActivity per questo modello/configurazione: verificarli con test e documentazione prima di usarli come unica autorità.

Cue 210–228: AudioTrack MODE_STATIC controlla STATE_INITIALIZED prima di write; stato iniziale può essere STATE_NO_STATIC_DATA, short-circuit rende impossibile il caricamento. Correggere ordine o usare ToneGenerator originale. Non assumere beep riuscito prima di prova fisica. AlphaVoiceService.java 84–116 chiama client.run bloccante poi sleep400 e nuovo wake; onEvent include whitelist non include dettagli test_error. RealtimeWakeCapture.java 291–298 più di 5 reset in 10s -> repeated_discontinuity; validazione frequenza minima2s dopo apertura, coda max100ms, age250ms solo se anchored. WakeCaptureClock.java 13 rifiuta frame negativo.

## Confronto Helios originale

main 7033db6064cc19e5e7fb981413865a5f443e8f0a, AssistClient.java: Events.accept gestisce stt-vad-start/end, stt-end, intent-end, tts-end, run-end; continue_conversation e conversation_id. runVoice 99–119 ToneGenerator STREAM_MUSIC volume70, stessa socket HA con run separati; followUp 6000ms o 15000 se server continueConversation. runOnce 124–177 source6 mono16k con AdaptiveDecimator, ToneGenerator TONE_PROP_BEEP120ms e sleep150, cattura fino a eventi server, cap30s; follow-up senza vadStarted chiude senza aspettare risposta; solo RMS diagnostico. Risposta timeout45s ma non in caso di silenzio. MediaPlayer TTS 30s limite. Friday ha più robusta acquisizione wake e reset, ma conversazione meno strutturata. Non trasferire source6 alla 0.5 senza prova: source7 è la base coesistenza. Protocollo HA != Gemini.

## Decisione

Utente sceglie direttamente ramo 0.5 con acquisizione persistente, non una release 0.4.4 separata. Includere correzioni conversazione e cue nella nuova architettura. Nessuna modifica codice in questo checkpoint. Vedi SPEC-ALPHA-0.5.0-PERSISTENT-AUDIO.md.

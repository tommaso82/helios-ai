# Friday Alpha 0.5.0 — specifica infrastruttura audio persistente

**Stato: proposta progettuale autorizzata il 12 dicembre 2026; non implementata, non compilata, non collaudata.** Base immutabile c18cc37b784fcf314cfdae50b74729efb568d177 (alpha-0.4.3, versionCode54). Ramo alpha-0.5.0. Obiettivo: un solo producer audio persistente, modello wake residente, macchina a stati conversazionale esplicita, pre-roll limitato, compatibilità con Google stock. Ispirazione: [audit Google IPC](AUDIT-GOOGLE-AUDIO-IPC-2026-12-12.md), [checkpoint 0.4.3](CHECKPOINT-ALPHA-0.4.3-2026-12-12.md). Le decisioni di implementazione sotto sono proposte da verificare, non proprietà misurate né valori estratti da Google.

## 1. Vincoli e obiettivi

- LenovoCD-24502F, MT8167, Android 10 API29, ARMv7 32-bit, circa 1GB RAM; Java 8, no AndroidX; NDK/toolchain e TFLM già fissati dal repository. Preservare package pl.mateusz.helios.ai, preferenze, chiave, strumenti nativi, quadrante stock, sveglie/timer, mute hardware e Ok Google. Nessun root necessario in produzione, nessun accesso alle conversazioni Google, nessun hook nei processi stock, nessuna modifica firmware/SELinux/permessi. Nessun binario Google redistribuito.
- Tenere selezione di un solo modello: Okay Nabu .85/window5, Hey Friday .66/window10, Hey Jarvis .97/window5; niente Alexa. Non cambiare modelli/soglie per compensare bug conversazionali. Jarvis non ancora validato fisicamente; reset in-place solo dove equivalenza provata. Friday variabile in laboratorio; Nabu controllo.
- Obiettivo funzionale: hotword durante idle, acquisizione del comando senza perdere attacco, risposta, follow-up solo quando si parla, riarmo rapido senza nuova apertura fisica in condizioni sane. In caso di mute o perdita policy, interrompere acquisizione/invio, azzerare buffer e invalidare epoch. Priorità privacy e coesistenza rispetto a persistenza.
- Non promettere parità con Google né full duplex/barge-in nella prima iterazione. Unico recorder non significa PCM inviato continuamente a Internet. Nessuna registrazione su disco o contenuto nei log di default. API key mai in log, repository o dump. Non riprodurre/ripetere comandi dopo errori; mantenere deduplicazione tool call e verifica risultati. Preservare fallback 0.4.3 (opzione legacy o APK/ramo separato) e diagnosi senza rete.
- Nessuna modifica in questo commit documentale. VersionCode proposta 55 o maggiore previa verifica; nome alpha-0.5.0; firma di sviluppo persistente da decidere, chiavi mai in Git. Non avviare build release con soli documenti.

## 2. Architettura e responsabilità

Percorso di riferimento: AudioRecord unico -> reader PCM -> coda limitata -> elaborazione locale -> frame canonici 16k mono -> ring buffer RAM + distributore -> wake consumer / Gemini consumer. Playback PCM24k -> AudioTrack; eventuale copia dei frame realmente inviati al renderer -> riferimento reverse AEC. Controller centrale gestisce sessionId, epoch, mute, policy e transizioni; non implementare ownership concorrente del recorder in GeminiLiveClient.

Componenti proposti (nomi concettuali, non classi esistenti):
| Componente | Responsabilità |
|---|---|
| CaptureOwner | Unica apertura/chiusura AudioRecord, route, policy, mute, lifecycle, rate watchdog |
| AudioProcessor | Mix o selezione canali, FIR, conversione, eventuale DSP opzionale |
| FrameBus/Ring | Sequenze monotone, epoch, timestamp quality, memoria limitata, letture indipendenti non bloccanti |
| WakeConsumer | TFLM residente, score gate e reset, soppressione candidati in stato conversazione |
| ConversationController | Stato esplicito, timer indipendenti, ownership sessione, cancellazione |
| LiveTransport | Solo WebSocket/protocollo, eventi tipizzati e invio PCM consentito; non apre recorder |
| Playback | AudioTrack, drain, cue, focus, eventuale reference PCM locale |
| Diagnostics | Metriche aggregate, nessun testo trascritto/audio/credenziali |

Producer unico, thread Audio priority, nessuna rete/inferenza/allocazione ripetitiva sul reader; copia su pool preallocato se indispensabile. Consumer non deve rallentare produttore; non accumulare backlog illimitato. Coda wake esistente 5 blocchi/100ms, limite age250ms quando ancorato; preservare invarianti, distinguere PCM history esplicitamente autorizzato dal backlog stale. Per rete separare buffer pre-roll e backlog live, limite proposto 1–2s da misurare; oltre limite annullare turno senza replay, non inviare audio vecchio come corrente. Nessun lock globale durante IO. Clock monotono, frameIndex per epoch, timestamp quality estimated/hardware, sequence discontinuity. Politica fail-closed in caso di route/policy sconosciuta da definire con test; non accettare hit in mute o epoch invalido.

## 3. Formato e validazione

Base misurata: source7 VOICE_COMMUNICATION, route built-in type15, 48000 stereo PCM16, 20ms = 960 frame = 1920 campioni = 3840 byte, buffer9600 frame (200ms capacità non latenza). MIX L/R, FIR Blackman257 tap cutoff7500 Hz fattore3 -> 320 campioni mono16k/20ms, 640 byte, delay128/48000 ~2.67ms. Dividere in frame wake 160 campioni/10ms. Validazione rate ±5% su almeno2s all'apertura; non ripetere a ogni turno se stream stabile, invalidare e rivalidare dopo reale restart/route/policy gap. Conservare guard flood >1.5x, watchdog, metriche. AudioRecord source7 e AUTO AEC come riferimento, non source1/6/9 per default. AEC Android disponibile, NS/AGC non disponibili nella prova; evitare doppia cancellazione AEC/AGC. Non usare MODE_IN_COMMUNICATION globale o forzare route senza prova.

Timestamp negativo hardware osservato: usare qualità estimated finché non calibrato. Ipotesi offset/wrap da verificare confrontando differenze tra anchor, first local frame, monotonic readEnd e durata. Eventuale normalizzazione deve stimare origine e verificare invarianti (monotonicità, drift, range plausibile, reset per recorder); nessuna semplice reinterpretazione unsigned, nessun timestamp inventato. Non è prerequisito della fase 1.

## 4. Ring buffer e privacy

Proposta 0.5 iniziale: ring RAM solo PCM 16k mono per 1–2s (32–64kB), separato da queue reader; decidere durata con test comando immediato. Sequenza, epoch e watermark hit. Non inviare PCM pre-hotword di default: mantenere campioni da accettazione wake in poi durante setup Gemini; eventuale recupero prima del trigger è feature opt-in separata, non approvata. Pre-roll qui indica audio post-trigger catturato prima che socket sia pronto. Se utente parla insieme alla wake word, limitazione esplicita; non inferire confine frase da score. Al cue e durante playback annotare intervalli e non inoltrare PCM contaminato; prima implementazione half duplex logico (capture continua, rete e wake gate chiusi durante playback), con ring invalidato per quei campioni. Hardware mute, policy loss, route change, stop, cancel: chiusura/invalidation immediata secondo API, flush/reset buffer, niente dati da epoch precedente. Non lasciare dati accessibili oltre il limite di retention; azzerare pool quando necessario. PCM capture persistente solo mentre servizio è abilitato e hardware/policy consentono.

## 5. Macchina a stati conversazionale

Stati concettuali: STOPPED/MUTED, CAPTURE_STARTING, HOTWORD_READY, CONNECTING, WAIT_SPEECH, USER_SPEAKING, WAIT_RESPONSE, PLAYBACK, FOLLOW_UP_WAIT, RECOVERING. Tutte le transizioni su controller seriale; eventi asincroni tag sessionId/epoch/turnId; ignorare eventi vecchi. Timeout monotoni distinti; nessun timer unico per conversazione intera.

| Stato/evento | Azione e transizione |
|---|---|
| HOTWORD_READY + hit fresco | Chiudere gate wake, aprire sessione Live, marcare watermark ring, CONNECTING |
| setupComplete | Cue funzionante e non contaminante; flush solo audio consentito, WAIT_SPEECH |
| WAIT_SPEECH + evidenza affidabile parlato | USER_SPEAKING |
| WAIT_SPEECH + deadline senza parlato | NO_SPEECH, chiusura pulita, HOTWORD_READY senza aspettare risposta |
| USER_SPEAKING + endpoint valido | WAIT_RESPONSE (una sola conclusione per turno) |
| risposta valida prima endpoint | Stop inoltro coerente con protocollo, PLAYBACK/tool handling |
| WAIT_RESPONSE + timeout | NO_RESPONSE/errore, chiudere, mai replay |
| PLAYBACK + turnComplete e drain | FOLLOW_UP_WAIT, solo nuovo audio, cue opzionale |
| FOLLOW_UP_WAIT + nessun parlato entro finestra | NO_SPEECH normale, chiudere e riarmare |
| FOLLOW_UP_WAIT + parlato | nuovo turno stesso socket se protocollo lo consente |
| qualsiasi + mute/policy/stop | cancel, flush, reset, eventuale rilascio, MUTED/RECOVERING |
| gap o overflow | invalidazione epoch, scarto PCM stale, reset FIR/DSP/neurale, gestione recovery limitata |

Distinguere server VAD start/end, local VAD evidence, RMS activity, inputTranscription, modelTurn, toolCall, generationComplete, turnComplete, waitingForInput, interrupted, goAway. Non considerare generationComplete o turnComplete da solo come prima risposta utile né attribuirlo a turno sbagliato. Non registrare payload o trascrizioni, solo tipo evento, tempi, boolean. Sorgente ufficiale da verificare alla implementazione: https://ai.google.dev/api/live e https://ai.google.dev/gemini-api/docs/live-guide . Disponibilità e semantica di voiceActivity / waitingForInput dipendono da modello/configurazione: testare esattamente gemini-3.1-flash-live-preview. Non inventare campi o affidarsi a eventi non garantiti.

Scelta iniziale proposta: VAD automatico server come endpoint principale, niente RMS che imposti speech=true da solo. Se server non espone start affidabile, usare VAD locale classificatore (non semplice volume) per deadline di silenzio, oppure modalità manuale con automaticActivityDetection disabled, activityStart/activityEnd solo dopo prova protocollo. Non mescolare manuale e automatico arbitrariamente. audioStreamEnd significa fine flusso, non forza una risposta per silenzio; non inviarlo automaticamente dopo ogni primo chunk risposta. Verificare su traccia eventi reali. Se nessuna evidenza affidabile, chiudere follow-up senza attesa lunga; fallback single-turn configurabile durante test. Non accorciare alla cieca deadline per richieste reali: proposta 10–15s primo output con log/metriche, deadline generazione/drain/tool separati, limite sessione 8min/20 turni da preservare salvo motivazione. Finestre iniziali proposte 6s follow-up (Helios), 12s primo comando, max30s acquisizione; tutte da validare fisicamente, non costanti Google. Valutare early close senza risposta dopo waitingForInput solo se semantica confermata.

Cue: recuperare ToneGenerator (Helios 120ms, pause150ms) oppure correggere AudioTrack static write prima check initialized. ToneGenerator preferito come prima prova per semplicità; verificare realmente udibile, drain/tail, focus e mute. Non bloccare cattura fisica per cue: escludere intervallo dal bus destinato a rete/wake, non cancellare comando post-hit già valido senza una politica esplicita. Stato UI passa a listening quando realmente pronto; non lasciare "Sto rispondendo" dopo drain.

## 6. Wake engine residente e recovery

Preservare reset TFLM in-place provato Friday/Nabu; Jarvis recreate fino a parity. Pin TFLM 2747abd5c82a95fb1624106a946fc671c31f16e8; reset interpreter resource 4048 byte / sei risorse INT8 -128; CALL_ONCE non rieseguito. Lab 14 cicli/modello 5572 inferenze comparate zero divergenze, 60 real reset comparisons; tempo reset Friday106us vs create1659us, Nabu62us vs1592us; non equivale a riduzione latenza wake 15x. Campo recettivo Friday1.99s strutturale, non warm-up empirico. Rapid gate full window, no artificiale 100 low-score inferences, cooldown sperimentale 600ms PCM e tre raw sotto cutoff dopo hit (non costante Google). Modello residente non implica stato neurale conservato attraverso playback/gap. Prima fase: gate chiuso durante Live, reset deterministico al riarmo e history post-playback valida; valutare se feed continuo durante conversazione possa dare vantaggio senza auto-trigger, solo esperimento separato. Non accettare candidati stale o epoch invalido. Reset reason specifico: startup, mute, policy, queue overflow, stale, playback boundary, intentional gate. Distinguere reset intenzionale da repeated_discontinuity. Più di 5 in10s guard attuale: misurare cause e non eliminare watchdog; backoff limitato su errore reale, non loop infinito di riavvii.

## 7. WebRTC — integrazione incrementale

Non integrare l'intero WebRTC in una sola patch. Open source https://webrtc.googlesource.com/src/ ; scegliere revisione compatibile ARMv7 Android, verificare licenze BSD/third-party/patent, pin commit e toolchain, provenance, riproducibilità, footprint, NEON support effettivo. Non assumere equivalenza con la versione interna Google.

Fase DSP0: FIR/mix e Android AEC AUTO già noti, VAD server e metriche. DSP1: VAD WebRTC standalone su PCM16k mono 10/20/30ms, modalità/soglie e hangover da testare; VAD non è ASR, false positive possibili. DSP2: NS opzionale, A/B con wake score e latenza; niente AGC aggressivo pre-wake. DSP3: AEC3 solo con riferimento playback nostro, 10ms frames, resampling 24k→formato APM, alignment e delay misurati; non usare contemporaneamente AEC Android senza test. Non pretendere cancellazione audio di Google/altri app senza reference autorizzato. Test playback stock, music, eco, rumore, livelli. Full duplex e barge-in solo dopo validazione AEC/CPU e decisione esplicita. Misurare CPU/RSS/p95/p99, thermal, battery/power e buffer drops; budget iniziale proposto processing <10ms per frame10ms (target p95 <5ms), no steady-state queue growth. Valori sono criteri preliminari, non benchmark esistenti.

## 8. Piano di implementazione e accettazione

M0 (questo checkpoint): branch e documenti soltanto.
M1: estrarre ownership recorder da RealtimeWakeCapture in provider persistente; ring/frame contracts e test deterministici di epoch/mute/backpressure, consumer wake esistente. Feature flag/fallback; prova fisica idle 30min, 20 wake, Google stock/quadrante, mute/route. Nessun DSP nuovo.
M2: LiveTransport usa bus, controller stati, cue corretto, post-hit ring; non riapre recorder; test silenzio, risposta e follow-up, eventi tardivi, tool call dedup e socket error. Valutare latenza hit→mic/first PCM e drain→ready, zero timeout45s in silenzio. Proposta obiettivo riarmo p95 <1s dopo decisione fine sessione (non include finestra follow-up), da misurare, non garantito. Se modello necessita history, riportare durata e non nasconderla.
M3: VAD locale WebRTC opzionale se richiesto dalle evidenze server; A/B baseline. M4: NS/AEC reference e full duplex solo se M1/M2 stabili e risorse adeguate. Non bloccare prima APK funzionale sull'intero reverse engineering.
Test host: frame count/FIR, ring wrap, epoch monotonic, stale/drop, race cancel/mute, fake clock state machine, fake socket setup/late event/empty turn/generationComplete/no speech/timeout/goAway/toolCall, audioStreamEnd non duplicato, no PCM idle/prehit, cue/playback gate. ARM: reset equivalenza e build ABI, smoke test su target reale. Fisico: Nabu controllo poi Jarvis/Friday 10–20 chiamate ciascuno, silenzio dopo risposta almeno20 prove, domanda immediata, follow-up reale, rumore, playback Google, mute hardware durante tutti gli stati, perdita rete e ripristino, riavvio servizio e Google stock. Annotare denominatori, falsi wake/ora, p50/p95 tempi, rate, queue metrics, session ID recorder stabile attraverso turni, errori e CPU. Non usare lab 20/20 come tasso real-world. Nessuna modifica stock per ottenere un pass.

## 9. Diagnostica e release

Log HeliosAlpha: capture_started/stopped reason, sessionId/epoch, format/rate/policy/mute, hardware timestamp quality, queue age/overflow/disc reason, hit score, state transition cause, vad_local/server start/end distinti, audio bytes per turno e first/last frameIndex (no PCM), setup/cue/drain, response first event type, timeout type, follow_up_quiet, rearm latency. Non includere contenuti, credenziali, indirizzi privati. Misurare con adb logcat -v time -s HeliosAlpha; utente conserva log grezzi localmente. Installazione adb install -r solo firma compatibile; se incompatibile spiegare perdita dati prima disinstallazione. Non sostituire automaticamente ramo alpha-0.4.3 o main. Aggiornare START-HERE e checkpoint dopo ogni milestone, commit hash, CI artifact, test fisico, next step. Non chiamare 0.5 "rilasciata" finché build/install/test non confermati.

Questioni aperte: disponibilità VAD events del modello; gestione esatta audioStreamEnd e waitingForInput; comportamento capture persistente in coesistenza Google, beep e coda eco; reset history necessario a wake; timestamp offset; scelta VAD/APM e costo ARM; firma stabile. Nessuna necessità di accedere ai socket Google per risolverle.

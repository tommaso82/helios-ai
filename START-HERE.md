# Friday Alpha 0.5.2 — stato corrente, 13 dicembre 2026

## Alpha 0.5.5 — funzioni native temporali e luminosità

Candidata 0.5.5-alpha, versionCode 60, base [fee0d95](https://github.com/tommaso82/helios-ai/commit/fee0d95ba2cd75aeed68dfc1d2039df8fb12a356). Quattro tool base e sedici tool temporali opt-in (`timed`), 20 complessivi, 18 mutativi. Audio persistente, wake, follow-up 0.5.4, buffer/queue, manifest, dipendenze e processi invariati; nessuna query D5.

- D23: edit singola/ricorrente, data/giorni/orario opzionali, conversioni con conservazione campi esterni e sconosciuti del time; se una singola modificata senza data finirebbe nel passato, prossima occorrenza futura. Validazione data/DST e duplicati, verifica calendario e stato. Skip ricorrente attiva T9, snooze T4, stop T3. Per gli ultimi tre il riscontro è limitato a richiesta correlata e snapshot, non prova del salto o dello squillo.
- D4: CREATE_TIMER, ADD_TIME_TO_TIMER e RESET_TIMER tipizzati come nel [dossier §1–2](docs/Friday-Contratti-diretti-2026-12-13.md). Un solo invio, ACK correlato facoltativo entro 1800 ms, attesa 250 ms senza ACK e nuovo D23; callback malformata/overflow = unknown, nessun retry cieco. CREATE confronta nuovi timer e durata, ADD confronto delta, RESET durata/scadenza; per ADD è richiesta una variazione positiva (tolleranza 3000 ms non deve accettare snapshot invariato), per RESET cambio scadenza o transizione da pausa. Verifiche conservative, non prova indipendente di autorizzazione o persistenza/ringing. Timer brevissimi possono scadere prima dello snapshot: unknown, non ripetere. Campo .4 esposto come paused_remaining_ms solo stato 2: forte evidenza statica, ancora da confermare fisicamente.
- Luminosità: set_brightness (0–100 → 0–255, manuale), set_auto_brightness (booleano), solo se WRITE_SETTINGS già concesso; verifica rilettura Android, non misura luminanza. Stato include modalità Android, can_write_settings e C14 opzionale. Nessun nuovo permesso.
- Test JVM estesi: tool esatti/argomenti, conversioni calendario, T9, wire D4 e timer in pausa, classificazione 20 nomi. CI esegue testDebugUnitTest e assembleDebug ARMv7 e verifica v60. Collaudo sul dispositivo necessario, prima con timer/sveglie non essenziali, una mutazione alla volta, controllo UI, tempo effettivo e stabilità del canale. Non usare il bridge sperimentale come unica sveglia.

## Alpha 0.5.4 — microfix follow-up dopo il collaudo della 0.5.3

Versione 0.5.4-alpha, versionCode 59. Base applicativa [1076cb5](https://github.com/tommaso82/helios-ai/commit/1076cb54dd380000b6bbbba5f0f9928235d68ef8), [CI 0.5.3 riuscita](https://github.com/tommaso82/helios-ai/actions/runs/49115050347). Collaudo fisico della 0.5.3 riferito dal proprietario: 13 sessioni, nessun eco TTS passato, guardia di 350 ms troppo lunga per un ringraziamento immediato. Nessun log integrale o nuova prova fisica della 0.5.4 acquisiti.

- `turn_policy` ora incluso nell'allowlist logcat, con il solo booleano aggiuntivo `input_speech`. Il setup Live richiede anche inputAudioTranscription; i messaggi sono ridotti a presenza di parlato riconosciuto, mai conservato il testo di input. I delta puri di input/output non occupano la coda da 128 messaggi; buffer output 256 char invariato e azzerato a fine turno. Il segnale assente chiude con `no_input_speech` solo nei follow-up; iniziale esente. Non è un riconoscimento del destinatario e non annulla audio/tool già eseguiti. Se Gemini non consegna il segnale prima della decisione, prevale la chiusura prudente.
- Prompt: niente domande di cortesia finali. Filtro locale esatto delle 17 formule nell'ultima frase; le domande vere mantengono EXPECT_REPLY. Chiusure brevi: solo match esatto delle 19 formule, massimo 40 caratteri non-spazio, buffer non troncato. Non classificare come chiusura «Ciao! Dimmi pure.» o «Prego, dimmi pure.».
- Cap EXPECT_REPLY consecutivi: 2 in Essenziale/Naturale, 3 in Continuativa; `expect_reply_cap`, azzerato su CONTINUE. Rate limiter, cap CONTINUE, profili VAD e finestre precedenti invariati. Guardia post-playback solo se riapre: 250 ms.
- Test JVM estesi per priorità, cap/reset, rate limiter, riconoscimento input, rimozione payload, formule di cortesia, chiusure e setup. CI esegue testDebugUnitTest e assembleDebug ARMv7, verifica APK v59. Nessuna modifica al bridge timed, audio persistente, SpeechTurnGate, dipendenze o modelli. Validazione fisica della 0.5.4 ancora da fare.

## Alpha 0.5.3 — candidata per collaudo, solo follow-up

Versione applicativa 0.5.3-alpha, versionCode 58. La 0.5.2 (57) rimane il riferimento installato fino a un nuovo test fisico. Nessuna modifica alle funzionalità native, al bridge timed, ai modelli wake, alla sorgente PCM persistente o alle dipendenze. Non usare il bridge sperimentale per sveglie essenziali.

- Preferenza `conversation_mode`: Essenziale, Naturale (default), Continuativa; salvata con Avvia/Parla ora, letta alla prossima sessione.
- `TurnPolicy` JVM: COMPLETE su turno vuoto/errore, trascrizione assente, chiusura breve o comando mutativo/stato verificato; domanda finale prevale sui tool verificati e produce EXPECT_REPLY. Elenco/fallimento senza domanda e risposta discorsiva seguono la modalità scelta. Trascrizione di output parallela all'audio, solo coda circolare di 256 caratteri in RAM, azzerata al confine del turno; delta puri esclusi dalla coda di 128 messaggi; nessun testo nei log. La punteggiatura è una euristica, non un riconoscimento semantico del destinatario.
- Essenziale: nessuna prosecuzione spontanea, risposta attesa 5 s; Naturale: 2,5 s spontanei / 5 s attesi, massimo 2 spontanei consecutivi; Continuativa: 4 s / 6 s, massimo 6 spontanei. Un chiarimento ammesso resetta il contatore. Limite per sessione: 6 riaperture/60 s (Essenziale/Naturale) oppure 12/120 s (Continuativa), inclusi i chiarimenti. Restano i limiti generali di 20 turni e 8 min.
- Persistente: iniziale 12 s, VAD 2, 8/12 frame da 10 ms, lead 200 ms, quiet 900 ms, max cattura 30 s; EXPECT_REPLY stesso profilo con finestra propria; CONTINUE VAD 3, 14/25, lead 300 ms, quiet 700 ms, max 12 s. Grazia di 300 ms solo con onset in corso al timeout; guardia 350 ms dopo il drain solo se riapre. Cue solo iniziale se abilitato. Il percorso legacy mantiene il suo VAD/endpoint precedente ma usa politica, finestre, cap di cattura e cue della decisione.
- Telemetria `turn_policy`: stato, motivo, modalità, finestra, presenza trascrizione, domanda, chiusura, turno vuoto; niente testo/PCM. Nessun nuovo gate RMS. Il prompt invita a domande esplicite e a ignorare parlato estraneo: il VAD non distingue comunque TV e destinatario.
- CI esegue testDebugUnitTest e assembleDebug con ABI armeabi-v7a e verifica versionCode 58. Esito da leggere sulla run di questo commit; nessun collaudo hardware eseguito. Prove sul Lenovo: comando verificato (chiusura immediata), domanda mancante (risposta breve), informazione (follow-up naturale), saluto, silenzio/TV, fine finestra, limite consecutivo, le tre modalità. Controllare soltanto log aggregati e tempi di riarmo; nessuna modifica a sorgenti/effetti audio durante il confronto.

## Aggiornamento del 13 dicembre — secondo dossier incrementale ricevuto

[Dossier integrale del collega: contratti locali e limiti di accesso](docs/Friday-Contratti-diretti-2026-12-13.md). Originale conservato senza modifiche, Git blob `9ce3683f8f0ab510afc50eed6c9bfa59d37e5b8b`, SHA-256 `a16815f4c081aad8f18a377a49c570a733623f071d5be9af04a7909f9bb313c6`. Le evidenze statiche e le ipotesi sono attribuite al dossier; non sono una nuova verifica indipendente dei binari o sul clock.

- **D4 e timer (§1–2):** risolto il default nominale di D4.1 come `assistant.api.ClientOp`, con parser e relocazioni di Args, ProtobufMapEntry e Protobuf; ulteriori passaggi di registrazione RPC LA. Restano identità effettiva del client LC, consegna al delegate e ritorno Android. ADD usa `timer_add_time_to_timer_args` / `assistant.api.client_op.TimerAddTimeToTimerArgs`, ID .1 e delta positivo .2 in secondi; RESET usa `timer_reset_timer_args` / `assistant.api.client_op.TimerResetTimerArgs`, ID .1. In marcia ADD aggiorna durata e scadenza, in pausa il residuo; verificare fisicamente anche RESET dopo ADD. Il producer E4.7.1.2.1 / E20 copia il oneof temporale senza conversione osservata: .4 candidato forte al residuo in ms in pausa, .5 scadenza in marcia. CREATE resta non implementato e non collaudato. Cronometro: flag `Productivity__enable_on_device_stopwatch`, START/PAUSE/RESET richiedono ID preesistente; popolamento e lettura ancora aperti.
- **Binder e UI (§3):** separare lista callback MediaShell, singolo callback UI Core C19/C13 e replay sincrono locale di AlarmRingerManager. Due null compatibili con gli stack storici (holder assente o ultimo figlio assente); causalità col client Friday non dimostrata. Evitare ruolo UI sostitutivo. Matrice di prova in sola lettura prima delle mutazioni.
- **Display (§4):** ricostruiti 12 enum quadranti, preferenze private e percorso di persistenza, stati LIGHT/DARK/LOW_LIGHT e isteresi 10/15, 70/80 (unità da verificare). C20 notifica Core dopo il cambio UI, non è un setter dimostrato. E16 SHOW_IMAGES e SHOW_RENDERED_CARD: nuovi schemi, incluso estensione 119417111 e percorso WebView. Nessun ingresso esterno lecito confermato per il rendering stock.
- **Cast (§5):** K21 launchApp usa appId e silentLaunch, non URL. R10 riceve MediaControlCommand con ID sessione stringa, payload e valore; 10 operazioni ricostruite, nessuna LOAD. Seek relativo candidato ms in ingresso, secondi interi in uscita. Accessibilità da UID Friday, receiver e caricamento da inattivo ancora aperti.
- **Follow-up (§6):** E1 distingue origine, stato e risoluzione. Identificati ScheduleReopenMicrophone, rifiuti per ASR attivo/listening disabilitato/hold-to-talk e limitatore a finestra temporale con cronologia circolare (N/T attivi ignoti). Hotmatch usa fingerprint e riferimenti video; non è dimostrato riconoscimento del destinatario. Profilo WebRTC incorporato LC con noise_suppression_level=3 e AEC3, possibile override /etc/webrtc_audio.json; non assumere applicabilità alla sorgente Friday. Le raccomandazioni del collega (inclusa finestra sperimentale di 2 s) sono proposte, non specifiche approvate per la 0.5.3. Il piano conversazionale del proprietario resta in discussione: COMPLETE/CONTINUE/EXPECT_REPLY, finestre 0/2,5/5 s e dettagli ancora aperti. Nessuna modifica audio o applicativa.
- **Convalida (§7):** prima stabilità del canale eventi, poi lettura D23 e pausa di timer di prova, ADD, RESET, CREATE singolo con controlli prima/dopo; stop su eccezioni, riavvii o esiti ambigui. Nessun retry cieco, nessuna sveglia essenziale. D4 dipende dai componenti stock ma non richiede query in linguaggio naturale; D5 text.QUERY resta escluso senza accordo.

Build installata invariata (0.5.2, versionCode 57); nessuna nuova esecuzione dei test offline o prova fisica. Il censimento a 106 voci rimane la baseline storica, non si aumentano le classificazioni di prova fisica. Seguire il nuovo dossier per gli offset e i contratti aggiuntivi.

## Censimento delle funzioni e dei messaggi nativi

La build installata resta **0.5.2, versionCode 57**. Questo aggiornamento documenta l’analisi statica. Nessuna nuova prova sul clock. La creazione diretta dei timer da Friday resta da verificare. Gli otto test offline coprono la struttura dei messaggi sintetici.

1. [Censimento delle 106 voci](docs/Friday-Censimento.md) · [CSV](docs/Friday-Censimento.csv). Distingue prove fisiche storiche, riscontri nei binari e funzioni già integrate.
2. [DisplayRequest e DisplayEvent](docs/Friday-Display.md) · [CSV tecnico](docs/Friday-Display.csv). Identificati i 24 rami rimasti aperti. Il parser nativo riconosce 28 richieste e 23 eventi, inclusi D28 ed E24 assenti dagli schemi Java esaminati.
3. [Consolidamento della ricerca](docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md). Le sezioni 14 e 15 riassumono i test offline e le conseguenze per il parser di Friday.

**Attenzione alle sveglie.** E20 contiene una sola lista. Per la lettura completa verificare entrambe le liste in E4.7.1. In E13.3 i campi delle durate di squillo e snooze hanno ordine inverso rispetto alla richiesta di modifica D23.11.

## Checkpoint storico del 12 dicembre — dossier indipendente ricevuto e consolidato
**Leggere prima [consolidamento e decisioni operative](docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md), poi [dossier originale integrale](docs/RESEARCH-FRIDAY-HELIOS-DOSSIER-2026-12-12.md).** La 0.5.2 resta installata e invariata; il testo del checkpoint sotto relativo all'attesa del dossier è storico. Preferenza esplicita del proprietario: comandi strutturati diretti come per le sveglie, non Google Assistant come secondo interprete. Per CreateTimer il collega ha ricostruito la RPC e il ClientOp ma non l'ingresso ordinario diretto; text.QUERY è solo fallback candidato, non da implementare senza accordo. Nuovi risultati: op10 anteprima suoneria, field7 impostazioni globali, field20 update asincrono, enum suonerie, OEM tap/LED, Cast enum/mask. Tutti gli offset sono nel dossier; nessuna prova hardware nuova oltre il test timer riferito. Audio/follow-up invariato. Ripartire da direct-first CreateTimer, mantenendo le altre funzioni native e collaudo raggruppato.


**Build success, installazione e primo test timer positivo riferito dall'utente.** APK versionCode57, commit applicativo 7c375bd30732d2d79226eaaf3ef4ac8057136eba, [run 49012860128](https://github.com/tommaso82/helios-ai/actions/runs/49012860128), [APK ZIP](https://github.com/tommaso82/helios-ai/actions/runs/49012860128/artifacts/16633462004). Leggere [implementazione M1, CI, checkpoint fisico e limiti](docs/ALPHA-0.5.2-TIMED.md). Test proposto: timer creato da Ok Google, lettura residuo e pausa via Friday, esito complessivo positivo; log dettagliati non disponibili. Creazione timer da Friday ancora assente. Nuove operazioni sveglie non ancora collaudate. Bridge sperimentale, non affidargli sveglie essenziali. Follow-up spurio rinviato, nessuna correzione audio in questa build. Secondo agente incaricato dell'audit nativo approfondito, risultati ancora da integrare.

**Ordine di lettura corrente:** ALPHA-0.5.2-TIMED, AUDIT-DEVICE-CAPABILITIES-2026-12-12, AUDIT-TIMED-NATIVE-2026-12-12, CHECKPOINT-ALPHA-0.5.1-2026-12-12, ALPHA-0.5.0. I checkpoint e le istruzioni sottostanti sono storici e non descrivono lo stato attuale; i dettagli di ricerca restano validi secondo il grado di evidenza indicato.

## Checkpoint audit esteso funzioni dispositivo (12 dicembre 2026)
[Audit capacità native, Cast, luminosità, callback e piano collaudo](docs/AUDIT-DEVICE-CAPABILITIES-2026-12-12.md). Stato reale 0.5.1 verificato nei sorgenti, nuova mappa Binder, impostazioni sveglia, cleanup callback su morte Binder. Timer create ancora non dimostrato. Nessun codice app modificato. Leggere prima di implementare nuove funzioni.

## Checkpoint integrazione timed (12 dicembre 2026)
[Audit DEX sveglie/timer e promemoria follow-up](docs/AUDIT-TIMED-NATIVE-2026-12-12.md) — nuovo schema statico ricorrenze/edit/skip e timer duration/deadline, contratto callback verificato; nessun codice modificato. Leggere prima di toccare il bridge. Follow-up audio spurio segnalato, rinviato.

# Friday Alpha 0.5.1 — checkpoint corrente

La 0.5.0 ha superato CI e ha risultati fisici positivi con Friday e gemini-3.1-flash-live-preview, con problemi residui documentati. Microfix 0.5.1: bip parametrico, default85%, CI e verifica fisica da completare. Leggere prima [checkpoint 0.5.0/0.5.1 e prossima integrazione sveglia](docs/CHECKPOINT-ALPHA-0.5.1-2026-12-12.md), poi [architettura 0.5.0](docs/ALPHA-0.5.0.md). Le sezioni seguenti sono storiche. Branch alpha-0.5.0, main e alpha-0.4.3 invariati.

---

# Friday Alpha 0.5.0 — checkpoint implementazione

**Stato corrente:** prima implementazione candidata M1/M2 + WebRTC VAD anticipato. Leggere [ALPHA-0.5.0.md](docs/ALPHA-0.5.0.md) per architettura effettiva, limiti, configurazione, build e collaudo. Non confondere con la precedente proposta M0 sotto. Verificare HEAD e risultato della run GitHub Actions; nessuna prova fisica della 0.5 ancora. Il codice stock Google non è stato modificato. Se il build non passa, correggere sul solo ramo alpha-0.5.0; se passa, installare/collaudare Nabu con persistent ON prima di altri DSP. [Provenienza VAD](docs/WEBRTC-VAD-PROVENANCE.md).

---

# Friday Alpha 0.5.0 — START HERE (12 dicembre 2026)

**Stato corrente: M0, ramo progettuale/documentale.** L'utente ha scelto di saltare la release separata 0.4.4 e passare a una infrastruttura audio persistente ispirata a Google. Nessuna 0.5 implementata o compilata. La base applicativa rimane la 0.4.3 c18cc37b784fcf314cfdae50b74729efb568d177; alpha-0.4.3 e main non vanno modificati per questa migrazione.

## Leggere in quest'ordine

1. [Specifica 0.5: architettura, macchina a stati, DSP, test e milestone](docs/SPEC-ALPHA-0.5.0-PERSISTENT-AUDIO.md).
2. [Checkpoint fisico 0.4.3: log, bug, confronto Helios](docs/CHECKPOINT-ALPHA-0.4.3-2026-12-12.md).
3. [Audit Google: provider audio, WebRTC, gRPC, root e limiti](docs/AUDIT-GOOGLE-AUDIO-IPC-2026-12-12.md).
4. [0.4.3](docs/ALPHA-0.4.3.md), [checkpoint 0.4.2](docs/CHECKPOINT-ALPHA-0.4.2-2026-12-12.md), [reset](docs/AUDIT-RESET-WAKE-FRIDAY-2026-12-12.md), [macchina Google](docs/AUDIT-GOOGLE-HOTWORD-STATE-2026-12-12.md), [handover](docs/HANDOVER-AUDIO-2026-12-12.md), [Google audio](docs/SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md), [MT8167](docs/SPEC-VENDOR-AUDIO-MT8167-FRIDAY-2026-12-12.md).
5. Laboratori nei rispettivi rami: lab/wake-unified (docs/LAB-WAKE-UNIFIED.md, checkpoint 9bfa4814aae380c8222fca13213740ba6b427202); lab/wake-reset-equivalence (docs/LAB-WAKE-RESET-EQUIVALENCE.md, b4a752d68f67c63343be1704da5cece5595e76ea). Non mergiare automaticamente i lab.

## Riprendere da qualsiasi postazione

Aprire repository tommaso82/helios-ai, ramo alpha-0.5.0, verificare HEAD reale e leggere questi documenti. Non dedurre lo stato da un vecchio START-HERE riportato in chat. Per ora il dispositivo ha la 0.4.3 installata con reinstallazione pulita per firma incompatibile; l'ultima prova Nabu ha due hit, conversazioni funzionanti ma timeout45s in silenzio, cue guasto e una raffica iniziale di discontinuità. Non occorre altro reverse engineering o root per M1. Non apportare modifiche al codice senza mandato esplicito; prima discutere il design. Quando autorizzato, implementare M1 con scope limitato, poi M2. Preservare rollback e configurazione stock. Nessuna promessa di equivalenza Google.

Materiali proprietari non versionati: mediashell.apk e due librerie, dump package; hash e procedura di recupero nell'audit. Dati di sessione, log grezzi, token, chiavi non vanno in Git. I documenti contengono le osservazioni necessarie per ripartire senza gli allegati.

**Primo task tecnico (quando autorizzato):** estrarre un unico CaptureOwner persistente dalla pipeline native 48k stereo source7, conservando invarianti e gate, progettare test host/ARM e prova fisica prima di collegare Gemini. Non portare simultaneamente tutto WebRTC. Gestire la conversazione e il beep in M2; valutare VAD/DSP in M3/M4.

---

## Archivio storico (non stato corrente)

# Friday Alpha 0.4.2 — checkpoint aggiornato, 12 dicembre 2026

**Supplemento corrente (reset e memoria neurale):** [audit e piano di validazione 0.4.3](docs/AUDIT-RESET-WAKE-FRIDAY-2026-12-12.md). Reset TFLM in-place candidato, campo recettivo Hey Friday 1,99 s; prova numerica ARM e warm-up empirico ancora da effettuare. Nessuna 0.4.3 implementata.

**Punto di ripartenza corrente:** [prove fisiche e prossimi passi](docs/CHECKPOINT-ALPHA-0.4.2-2026-12-12.md) · [nuovo audit macchina a stati hotword Google](docs/AUDIT-GOOGLE-HOTWORD-STATE-2026-12-12.md).

Build 0.4.2 installata e provata. Native 48k stereo / source 7 / mix: otto hit distinti, coesistenza Ok Google confermata dall'utente. Riarmo e timeout Live ancora da migliorare. Reverse engineering in corso, nessuna 0.4.3 implementata. Le sezioni sotto sono checkpoint storici preservati, non stato corrente.

---

# Friday Alpha 0.4.2 — Native Audio Lab

[Implementazione, limiti e prove sul dispositivo](docs/ALPHA-0.4.2.md). Native 48k stereo PCM16, Realtime Mono e Legacy; Gemini e bridge invariati. Vedi le specifiche originali sotto. Validazione fisica ancora necessaria; non usare il piano storico 0.4 come procedura corrente.

# Checkpoint audio completo — 12 dicembre 2026

[Handover operativo: risultati e prossimi passi](docs/HANDOVER-AUDIO-2026-12-12.md) · [Ricerca vendor MT8167 integrale](docs/SPEC-VENDOR-AUDIO-MT8167-FRIDAY-2026-12-12.md) · [Ricerca Google integrale](docs/SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md).

Le specifiche dei due analisti sono archiviate; le prove fisiche residue e la revisione 0.4.2 non sono ancora eseguite. Le istruzioni storiche 0.4 riportate sotto non costituiscono il piano corrente.

# Ripartenza — ricerca audio completa (12 dicembre 2026)

[Checkpoint operativo e decisioni per la prossima revisione](docs/CHECKPOINT-AUDIO-RESEARCH-2026-12-12.md). [Specifica vendor MT8167/ALSA/HAL](docs/SPEC-VENDOR-AUDIO-MT8167-FRIDAY-2026-12-12.md) — ricerca integrale del secondo collega, completa la specifica Google. Alpha 0.4.1 resta il riferimento; nessuna 0.4.2 implementata.

# Audit indipendente del percorso audio Google

[Specifica del percorso audio Google e della pipeline Friday](docs/SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md). Analisi dei quattro APK originali, parametri di acquisizione verificati, strategie multicanale, ciclo di vita, API pubbliche e piano di verifica su Lenovo Smart Clock 2.

[Ultimo checkpoint diurno e mandato per il secondo analista](docs/WAKE-NATIVE-GOOGLE-AUDIT-2026-12-12.md) — difetto coda dimostrato, nessuna 0.4.2 implementata.

# Friday Alpha 0.4.1 — Wake Lab

[Checkpoint e istruzioni correnti](docs/ALPHA-0.4.1.md). [Checkpoint 0.3](docs/SESSION-2026-12-12.md), [inventario APK](docs/VENDOR-APK-INVENTORY.md), [handover](docs/PROJECT-HANDOVER.md), [bridge](docs/NATIVE-BRIDGE-RESEARCH.md).

# Friday Alpha 0.4 · prova della parola di attivazione

Dalla 0.3 è stata aggiunta una prova locale con lo stesso modello, sorgente e percorso di cattura dell'assistente. Il motore ARMv7 è ricompilato dai sorgenti microWakeWord di Home Assistant Android al commit bdf91410ee54bf3a2baf698af5c071c5cbac4ea2, con un accesso in sola lettura alla media usata per la rilevazione. Le soglie normali sono 0,66 per Hey Friday e 0,85 per Okay Nabu. Internamente il motore quantizza la soglia su 255 livelli e applica il proprio periodo di riarmo.

1. Premi **Ferma** se l'assistente è attivo. Seleziona **Hey Friday** e sorgente wake **7**. La prova funziona senza chiave Gemini.
2. Avvia `adb logcat -v time -s HeliosAlpha`. Premi **Prova wake locale** e poi **Orologio Google**. Il test concede 10 secondi per passare al quadrante, poi misura 5 secondi di silenzio.
3. Per ogni riga `trial begin call1` fino a `call5`, pronuncia la frase una volta all'inizio della finestra di cinque secondi. Il rilevatore registra anche le attivazioni durante il silenzio. Nessun audio viene salvato o inviato e nessuna conversazione viene avviata.
4. Dopo circa 40 secondi la prova libera il microfono. In Friday premi **Aggiorna stato**. Per l'analisi bastano le righe `trial end` e `trial result`. Ogni finestra riporta il massimo della media mobile del modello prima del reset, il livello RMS massimo su 100 ms, il picco PCM, i frame silenziati e le attivazioni effettive. `n/d` indica assenza di inferenze. Le righe `trial level` consentono un esame più dettagliato.
5. **Avvia** riattiva l'assistente normale. Se la firma debug del runner differisce da quella installata, Android rifiuta l'aggiornamento. Rimuovere Friday cancella le sue preferenze e la chiave inserita.

[Checkpoint fisico della 0.3](docs/SESSION-2026-12-12.md). La validazione sul clock della 0.4 resta da eseguire.


## Alpha 0.4.3
See [ALPHA-0.4.3.md](docs/ALPHA-0.4.3.md). Lab results: branch lab/wake-unified, docs/LAB-WAKE-UNIFIED.md. Previous alpha-0.4.2 remains reference.

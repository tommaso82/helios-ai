# Friday — audit nativo sveglie e timer, 12 dicembre 2026

**Supplemento successivo:** [consolidamento](INTEGRATION-NATIVE-FINDINGS-2026-12-12.md), [dossier originale](RESEARCH-FRIDAY-HELIOS-DOSSIER-2026-12-12.md), §2–3. Op10 ora identificato come PreviewAlarmSoundRequest (payload field8 ancora ignoto); op11 impostazioni, readback Lbhd.7=Lbhe; enum suonerie e campo 20 asincrono ricostruiti, campo4 timer ancora ambiguo. CreateTimer RPC e ClientOp documentati, ingresso diretto non dimostrato; text.QUERY fallback soltanto. Le incertezze storiche sotto sono aggiornate da questi risultati, non da nuovi test fisici.


## Ripartenza e perimetro
Base codice a04243630477a957c10b97239c2c725aa0ba3048, ramo alpha-0.5.0 (microfix 0.5.1). Audit statico offline, nessuna modifica applicativa, nessun test di mutazione sul dispositivo, nessun nuovo APK. Non cambiare wake, audio persistente, modello Live, bip parametrico, firmware o servizi Google. Obiettivo: preservare motore, quadrante, interfaccia e suonerie originali. Fonti storiche: NATIVE-BRIDGE-RESEARCH.md, SESSION-2026-12-12.md, VENDOR-APK-INVENTORY.md. La stabilità callback/MediaShell resta un requisito bloccante. Non usare il bridge sperimentale per sveglie essenziali.

## Promemoria audio separato (segnalazione utente nuova)
Durante prove 0.5.x, anche senza parlare, rumori ambientali provocano nuovi turni e risposte ripetute. Non assumere che il nuovo VAD abbia eliminato il falso follow-up; nessun log sincronizzato della nuova segnalazione in questo checkpoint. Ipotesi: VAD rileva attività acustica non semanticamente parlato, eco/coda del beep o rumori; possibile contributo del gating o del modello. Distinguere con misure. In successiva revisione: confronto silenzio/rumore/parlato reale; considerare conferma onset e durata del parlato, noise floor, guard post-TTS/cue, limite follow-up e chiusura su trascrizione vuota/non interpretabile se disponibile; preservare comandi brevi e privacy. Non aumentare indiscriminatamente soglie o disattivare follow-up senza accordo. Rinviato esplicitamente dall'utente, priorità integrazione timed.

## Materiale e metodo verificati
Riaperti assistant-launcher.apk (SHA256 1e5b52f356ef7c078619dc369cccf704060aca484754cef454fa921598ed8c21) e assistant-core.apk (3986ae875d59c2f30a419524d6084f15b09bd050e6b7a980ebcbf48565a92e7c), coincidenti con inventario. Ispezionati classes.dex: tabelle string/type/method/field, class_data, code_item, istruzioni DEX e RawMessageInfo delle classi Protobuf Lite; offset sotto sono offset del code_item in classes.dex estratto, non offset APK né indirizzi runtime. Parser offline ad hoc, non decompilazione completa; nomi obfuscati valgono solo per questi hash. Riaperto MediaShell DEX per callback; strings dei due ELF confermano nomi RPC, non accesso. Nessun APK, ID evento, PCM, credenziale o dump personale pubblicato.

## Protocollo display: evidenza statica Launcher
Lbrx; schema envelope field 1 header / field 23 Lbru; (oneof); Lbru; RawMessageInfo contiene precisamente 11 campi. Builder e invio via Lbmv;.e([B). Core Lyq;.k([B), code_item 0x148a08, decodifica/trasmette DisplayRequest. Esistente Core tx5 già fisicamente usato. Non ipotizzare un nuovo campo 12 per CreateTimer.
| Op | Payload / classe | Evidenza code_item Launcher |
|---|---|---|
| 1 list | Lbrm; | Lbvd;.l 0x13da24 |
| 2 delete | Lbrp; field1 alarm list Lbhd;, field2 timer list; riusare evento originale integrale | Lbvd;.j 0x13d6e4, Lccm;.onClick 0x15825c |
| 3 stop ringing | Lbrs; field1 enum | schema verificato; effetto fisico non conclusivo in vecchio probe |
| 4 snooze | Lbrr; field1 ID string | Lbus;.k 0x138608 |
| 5 create | Lbrj; field2 Lbiv; (ora/min/sec/nanos), oneof field3 Lbis; data (year/month/day), oppure field4 Lbiu; ricorrenza | Lbuu;.o 0x13a43c: case3 singola e case4 ricorrente |
| 6 toggle alarm | Lbrl; field1 ID, field2 bool | Lbvd;.k 0x13d89c |
| 7 pause/resume | Lbrn; field1 ID, field2 bool | Lbvd;.m 0x13db54 |
| 8 edit | Lbrk; field1 ID string, field2 Lbhc; nuovo oggetto alarm | Lbuu;.y 0x13a738; non delete+create |
| 9 skip next fire | Lbrq; field1 ID string | Lbvd;.n 0x13dcdc |
| 10 | Lbro; vuoto | semantica da verificare |
| 11 | Lbrt; field1 Lbhe; | semantica impostazioni da verificare |
Lbiu; field1 repeated packed int32, giorni: Lbuu;.z 0x13959c confronta (ISO DayOfWeek.getValue()+offset)%7 con lista, quindi domenica=0, lunedi=1 ... sabato=6. Lcyq;.o(I) 0x1b8d04 aggiunge valore. Lbhc; alarm: ID field1 string, time field2, oneof date field3/recurrence field4, state field5, field6 int64, field7 string, field8 Lbgz;, field9 message, field12 string. Non inventare semantica dei campi restanti. Modifica nativa deve preservare attributi non richiesti, ID, ricorrenze e impostazioni; convalidare staticamente costruzione oggetto e testare su sveglia sacrificabile. Attuali duplicati basati su data non coprono ricorrenze.

## Timer: decodifica concreta, non ancora prova runtime
Lbhm; RawMessageInfo code_item 0x110000: field1 string ID, field2 enum state, field3 int64, field4/5 oneof int64, field6 string, field10 string.
- field3 -> Lbhm.f: Lff;.i 0x20ea68, istruzioni 0xe–0x13, Duration.ofMillis, genera etichetta durata se nome vuoto. Forte evidenza durata originale in ms.
- field6 -> Lbhm.g: stessa funzione lo usa come nome.
- field5: TickerContainer.i 0x1918f0, 0x68–0x89, Instant.ofEpochMilli e Duration.between; scadenza Unix ms, residuo in esecuzione max(0, deadline-now). Non confondere con secondi.
- field4: valore temporale alternativo. NON concludere ancora che sia residuo in pausa. Lbws;.j 0x1436d4 (upsert_timer_args) converte entrambi i messaggi secondi/nanos in ms, field7 Lbiz; -> field4 e field5 Lbix; -> field5. Lccm;.C 0x1580b8 legge entrambe le alternative prima di sottrarre currentTimeMillis; semantica del field4 richiede confronto runtime, non assumere durata. Lbha; schema upsert, Lbko; wrapper: field2 repeated Lbha; (eventi in arrivo, non comando di creazione).
- field10: stringa aggiuntiva, semantica da determinare, non esporre per ora.
- Stato fisicamente osservato in vecchio probe: running 1, paused 2; enum completo non certificato.
- CreateTimer/GetTimers/AddTimeToTimer/ResetTimer e altre RPC esistono nei binari libassistant.so e libcast_shell_android.so, insieme a original_duration/remaining_duration/fire_time. Non dimostrato che tali RPC siano invocabili dall'UID app, né che CreateTimer passi da Lbru;. Nessun sendCreateTimerRequest trovato nei metodi/log del Launcher analizzati. Non accedere a socket privati o indovinare opcode.
- Per chiudere il decode: cattura snapshot correlato minimizzato di un timer stock creato da 120s, due letture distanziate 5s, pausa e due letture, ripresa e lettura; registrare solo numeri field2/3/4/5 e presenza wire, non ID/testo. Confrontare con UI stock, esito readback; test scadenza e più timer. Prova fisica solo dopo accordo e verifica callback.

## Callback: contratto Binder verificato nel DEX MediaShell
IAssistantCallback$Stub$Proxy: tx1 onHotwordStateChanged(bool), tx2 setFrame(AnimationHint,int[]), tx3 setBrightness(double), tx4 updateOrientation(), tx5 onSpeechRecognition(String,bool), tx6 onResponseStarted(), tx7 onResponseFinished(), tx8 onConversationFinished(), tx9 onAssistantDisplayEvent(byte[]), tx10 getApiVersion()->int, tx11 onDeviceActionExecuted(String). Proxy 0x43ed54–0x43f2e8; Stub.onTransact 0x43f378. Tutti one-way eccetto tx10 sincrono. Core Lul;.onTransact 0x13e7ec: case10 writeNoException e 1; case9 legge byte[] e posta runnable al Handler. Quindi versione1 coerente, non loggare callback speech o altri payload; trattare tx9 bounded e correlato, mantenere callback minimale, non sostituire callback Core UI. Processo :timed già separato, kill a unbind; verifica reale cleanup e assenza crash necessaria. Non attribuire causalità dei precedenti crash alla sola registrazione. Evitare nuova registrazione Core tx1/altro o root.
Current TimedBridgeService Callback parse inline e accetta genericamente 1–11, nessuna verifica schema/return per non-target oltre tx10. Miglioramento candidato: gestione esplicita contratto, accodamento bounded per tx9, decoding solo worker, nessun contenuto estraneo conservato, timeout/correlazione, teardown dimostrato, test malformed/overflow/death. Nessuna modifica eseguita.

## Ordine proposto del prossimo lavoro (da concordare)
1. Stabilizzare read-only native list e callback senza mutazioni: stock alarms continuano a suonare e UI intatta durante/ dopo probe; verificare logcat crash, binder death e processo; stop se crash. No stock clear-data/restart automatico.
2. Decodificare liste tipizzate, ricorrenza e timer durata/scadenza/residuo, eventi assenti vs liste vuote, validare schema/enum, ID opachi e selezione univoca. Niente trascrizioni raw.
3. Sveglia sacrificabile: create/list/disable/enable/delete, edit/recurring/skip, ringing/snooze in test controllato e readback, nessuna retry cieca. Non certificare stop/snooze sulla sola correlazione.
4. Creazione timer: cercare percorso di comando stock verificabile non privilegiato; analizzare lato native libassistant/MediaShell (statico) e distinguere ClientOp update da comando. Fino a schema e accesso verificati mantenere creazione stock Google. Nessun fake timer Android parallelo.
5. Esporre a Gemini solo funzioni validate, aggiornare dichiarazioni e risposte strutturate; preservare modalità sperimentale disattivata di default; test coesistenza. Revisione audio follow-up separata.

# Friday — audit esteso delle capacità stock Helios (12 dicembre 2026)

**Supplemento successivo:** [consolidamento](INTEGRATION-NATIVE-FINDINGS-2026-12-12.md) e [dossier integrale](RESEARCH-FRIDAY-HELIOS-DOSSIER-2026-12-12.md). Completati staticamente enum e mask Cast, ulteriori catene JNI, OEM hard tap, LED dock, quadrante filtrato, readback impostazioni allarme e op10; semantica seek in secondi ancora candidata. Nessun setter quadrante/notte o ingresso diretto CreateTimer provato. La parte storica sull'assenza dell'OEM si riferisce alla nostra precedente passata, non all'analisi del collega.


## Scopo e stato
Estensione dell'audit statico [timed](AUDIT-TIMED-NATIVE-2026-12-12.md), su HEAD 1730cec4a9dd6ce38ff65c5b2f31132d12b9944b (Alpha 0.5.1). Non riscrivere il motore nativo; estendere le operazioni verificabili con il minor numero di test hardware. Questo è un checkpoint di ricerca, non una release: nessun comando sul clock, nessun codice app modificato, nessun nuovo APK. Le osservazioni statiche non sono attestazioni runtime. Conservare firmware, servizi Google, quadrante, suonerie, mute e sveglie. Non usare il bridge sperimentale per sveglie essenziali prima del collaudo di stabilità. Audio e falso follow-up rimandati (vedi audit timed).

## Fonti e metodo
Ricalcolati SHA256 degli allegati locali:
- assistant-core.apk 3986ae875d59c2f30a419524d6084f15b09bd050e6b7a980ebcbf48565a92e7c
- assistant-launcher.apk 1e5b52f356ef7c078619dc369cccf704060aca484754cef454fa921598ed8c21
- mediashell.apk 8ce279e52b7506baf204351b0b33b18724bf6849958d6442ff6f3b977fc07a40
- libassistant.so 3ea4247230041adacb8500367a3987af9059cfca2d78763b19d2d77b2b0a7f18
- libcast_shell_android.so 83ca4fb1300259ca4f121f3a5fd814a843aa9ad9936fbcd69c2faa5a8d3292a7

Analisi effettiva: classes.dex dei tre APK con parser DEX offline (string/type/method/field, class_data, code_item, packed-switch, invocazioni e registri, RawMessageInfo); stringhe ELF per inventario RPC, non una decompilazione completa dei due ELF. OEM APK non presente nella sessione; per quello valgono solo risultati storici. Offset qui indicati = code_item nel DEX estratto, salvo indicazione esplicita di offset istruzione (in code units). Nomi obfuscati validi per hash sopra. Non archiviare APK/librerie o log personali. Riaperti dal ramo corrente DeviceTools.java, TimedBridgeService.java, TimedBridgeClient.java, TimedProtocol.java, NativeBinding.java, AndroidManifest.xml, in app/src/main/java/pl/mateusz/helios/ (manifest in app/src/main). 

## 1. Correzione inventario reale di Friday
DeviceTools.declarations ed execute espongono solo get_device_status, set_volume, e (se timed abilitato) list_events, create_alarm, disable_alarm, pause_timer, resume_timer, delete_timer. TimedBridgeService.Operations implementa esattamente questo sottoinsieme; enable_alarm, delete_alarm, stop/snooze, recurring/edit/skip NON sono funzioni vocali della 0.5.1. TimedProtocol contiene encoder toggle generico, delete generico, stop, snooze, ma presenza encoder != integrazione. Le evidenze fisiche storiche (probe e utente) non certificano la release. Preservare create/list/disable e timer pause/resume/delete, aggiungendo funzioni specifiche senza alterare ciò che funziona.
Flusso: DeviceTools -> TimedBridgeClient (Messenger, 3s bind + 20s attesa risposta, unbind +400ms) -> servizio non esportato :timed (un'operazione) -> bind Core e MediaShell, registra callback MediaShell tx1, lista prima della mutazione, Core tx5, attende risultato correlato 3.5s, nuova lista e verifica reale. Timer/sveglie usano ID bytes nativi; ref esterno attualmente hash a 32 bit con controllo collisioni per lista. Non è un ID stabile garantito; preferire token opaco associato a snapshot e scadenza, mai accettare ID arbitrari da LLM.
Rischi osservati nel sorgente: parse sul thread Binder, eccezioni parse ignorate, limite 16 messaggi ma overflow solo se callback pertinente riconosciuto; timestamp request ID basato su wall clock, riavvio processo può ripetere ID; chiamata Binder sincrona non ha timeout rigido, deadline 3.5s inizia dopo transact. Unbind/kill non prova che callback morte sia già elaborata prima di prossima operazione. Nessuna validazione completa dello schema/stati/oneof, metadata o wire inattesi; non interpretare parse incompleto come elenco vuoto. TimedProtocol conserva raw completo per delete ma parser scarta fixed32/64 nella vista; per edit preservare raw sconosciuto. Timeout -> unknown, non retry cieca. DST gap/overlap: ZonedDateTime può normalizzare orario; verificare orario richiesto vs effettivo. Non allargare accesso generico Binder/shell al modello.

## 2. Callback: scoperta positiva e limite
MediaShell classes.dex:
- AssistantCallbackDispatcher.<init> 0x43e4e8 crea CopyOnWriteArrayList.
- registerCallback 0x43e660: List.add(callback), asBinder, linkToDeath con AssistantCallbackDispatcher$11, flags0. Fallimento linkToDeath -> List.remove. Non c'è deduplicazione in questo metodo.
- AssistantCallbackDispatcher$11.binderDied 0x43e184 rimuove precisamente il callback registrato dalla lista.
- notifyCallbacks 0x43e510 itera lista e invoca consumer, gestisce eccezione e prosegue; onAssistantDisplayEvent 0x43e564 usa questo dispatcher. Non è sostituzione del callback Core.
- IAssistantService$Stub$Proxy registerCallback tx1 0x440ae0; non risulta unregister nel contratto di questa versione. getApiVersion del dispatcher stesso lancia UnsupportedOperationException; ciò non cambia il contratto tx10 del client, già verificato.
Quindi la terminazione di :timed è una strategia fondata nel codice vendor per rimuovere il callback. NON dimostra che non esistano race, callback pendenti, o che l'UI non possa crashare. Una sola registrazione per processo, worker bounded, ignora payload speech/frame, controlla contratto e death; testare cleanup ripetuto e nessun crash prima di mutazioni più ampie. Non registrare callback UI Core.

## 3. Sveglie: altre impostazioni realmente presenti
Confermata operazione 11 dell'envelope timed (Lbrx field23 -> Lbru op11 Lbrt field1 Lbhe). Lbhe RawMessageInfo 0x10f5ec: field1 Lbhf, field2 Lbgz. Lbhf RawMessageInfo 0x10f718: due int64 field1/2.
| Operazione | Percorso e prova |
|---|---|
| Snooze duration globale | Lchn.onStop 0x16e9bc: DurationSettingView minuti -> TimeUnit.MINUTES.toMillis, Lbhf.b (field1), Lbhe field1, Lbrt field1; log sendAlarmSettingsSnoozeDurationUpdateRequest |
| Ringing duration globale | Lcgq.onStop 0x16a500: minuti -> millis, Lbhf.c (field2), stesso envelope; log sendAlarmSettingsRingingDurationUpdateRequest |
| Suoneria predefinita | Lcgw.onDestroyView 0x16bd3c: Lbhe field2 Lbgz, selezione checkbox e valori enum stock; log sendAlarmSettingsDefaultRingtoneUpdateRequest |
| Suoneria specifica | stesso Lcgw, ramo con alarm non-null, modifica copia Lbgz e invoca Lbuu.y (op8 edit) con ID/tempo/ricorrenza dell'evento |
Non inventare lista enum suonerie, intervalli o limiti; estrarre da UI e schema prima di esporre. Configurazioni globali alterano sveglie future: richiedere richiesta esplicita, backup valori/readback e ripristino in collaudo. Op10 Lbro resta ignoto, nessuna deduzione da assenza di riferimenti diretti. Le precedenti op1-9 e schema timer sono nell'audit timed.

## 4. Timer e cronometro — ciò che è e non è dimostrato
152 stringhe uniche con prefisso /assistant.api. in libassistant.so, filtrate con strings -a e sort -u. 23 RPC AlarmTimerService: AddTimeToTimer, ConfigAlarmTimer, CreateAlarm, CreateRecurringAlarm, CreateTimer, DisableAlarm, EditAlarm, EnableAlarm, GetAlarms, GetTimers, PauseStopwatch, PauseTimer, PreviewAlarmSound, RemoveAlarm, RemoveTimer, ResetStopwatch, ResetTimer, ResumeTimer, SkipAlarmNextFire, SnoozeAlarm, StartStopwatch, StopRinging, UpdateAlarmSettings. Questi stessi nomi sono presenti anche in libcast_shell_android.so. La presenza di Pause/Reset/StartStopwatch è una scoperta di capacità interna aggiuntiva, non prova che il cronometro sia accessibile o abbia UI su Helios. 
La ricerca DEX conferma l'operazione 11 come impostazioni allarme e NON creazione timer. Nessun percorso CreateTimer dimostrato nel display protocol Lbru 1-11. Non inviare un opcode inventato. RPC gRPC interna non è un'API pubblica: nessun accesso da UID ordinario dimostrato; socket privati e auth non vanno aggirati. Analisi ELF di dispatch, request types e associazione DisplayService.OnDisplayRequest -> AlarmTimerService è ancora da effettuare. Fino a percorso verificato, timer creati tramite stock Google, Friday ne gestisce quelli esistenti. Se non c'è percorso ordinario si valuterà con l'utente un timer locale dichiaratamente separato, non un falso timer nativo. Il field4 del timer rimane ambiguo: non calcolare residuo da un'ipotesi. 
Priorità: completare decode timer da un unico snapshot running/paused e convalidare scadenza; solo dopo trovare/completare creazione, reset, estensione. Non fingere successo.

## 5. Core: mappa del contratto IAssistantUiClient
Core DEX Lalw.a(I,Parcel,Parcel)Z code_item 0x77b34, packed switch a code unit 0x000d, first key2, 22 entries. Tutte le voci qui ricavate dal dispatch, non chiamate fisicamente in questa sessione.
| tx | argomenti / esito | comportamento statico e decisione |
|---|---|---|
| 2 | binder callback + string list -> void | registrazione UI, non usare |
| 3,4 | non gestite | non usare |
| 5 | byte[] -> void | Lyq.k DisplayRequest; bridge attuale |
| 6,7 | void | solo writeNoException, nessuna azione visibile |
| 8 | bool | stato/timestamp interno; semantica da completare |
| 9 | void | SilentRebootService.b, evitare |
| 10 | long | letto e ack, nessuna azione visibile |
| 11 | binder callback | post handler UI; evitare |
| 12 | int | letto e ack |
| 13 | binder, byte[], Bundle | parse Lama e percorso ClientOp/gestione UI; non usare come scorciatoia generica |
| 14 | -> int | Lzn.c brightness mode |
| 15 | -> double | Lzn.b brightness percent |
| 16,22 | int,bool,bool -> void | alarm/media volume setter, già usati |
| 17,23 | -> int | alarm/media volume getter |
| 18 | int | letto e ack |
| 19 | binder callback | registrazione UI, non usare |
| 20 | bool | SilentRebootService setIsInDarkMode, stato per policy riavvio, NON toggle display |
| 21 | bool | SilentRebootService.a, non usare |
Nessun setter brightness diretto provato in questo dispatch. 13 ha payload e callback legato all'UI e non è una API generica sicura per app esterna.

## 6. Luminosità: scala stock ricostruita senza test hardware
Core Lzn = BrightnessManager (log e codice). Lzn.a 0x14a148 legge Settings.System.screen_brightness, Lej.b 0x10c73c clamp 1..255; calcolo p=100*sqrt(raw/255.0). Riletti i confronti e i branch: 0<p<1 viene portato a 1; 95<p<100 viene portato a 95; p=100 resta 100. Con raw già clampato 1..255 il ramo inferiore non scatta. Lzn.b 0x14a210 legge screen_brightness_mode con default1. Lzn.n 0x14a648 updateBrightnessPercentage: se condizione Labs.b, minimo50%; se mode1 passa a 0; Lej.c 0x10c764 converte percentuale in valore Android (<=1 -> 1, >95 ->255; altrimenti clamp int(255*(p/100)^2), verificare eventuale limite esatto dei confronti). Lzn.m 0x14a5d4 aggiorna screen_brightness_mode e Settings.System.putInt. Lzn.n scrive screen_brightness via Settings.System.putInt. Quindi non serve impersonare UI, API Android Settings autorizzata è preferibile. Il manifest Friday dichiara già WRITE_SETTINGS per Helios upstream, concessione runtime da verificare con Settings.System.canWrite; non dedurre autorizzazione dalla dichiarazione. Nessuna richiesta root. Esempio raw2 ->8.856%, raw3 ->10.847%; letture precedenti Core8.873565 e Android3 non esattamente coincidenti, possibile cache/asincronia o clamp; non forzare equivalenza, verificare formula con fixture. 
Nota tecnica: Lzn.a code units 0x21..0x3c e Lej.c code units 0x0..0x2a: 100% resta 100% in lettura; in scrittura ogni p>95 produce raw255, mentre p=95 usa la formula quadratica. Testare questa discontinuità esplicitamente. Non usare valori 0 per spegnere display. Variare luminosità non equivale a modalità notturna; non disabilitare auto brightness a insaputa utente. Proporre set_brightness (0-100 di UI con semantica esplicita e min fisico), get/set_brightness_mode (manuale/auto), readback raw e mode; usare scala verificata e ripristino. La modalità reale notte/quadrante resta da investigare.

## 7. Cast: API concretamente ricostruita
MediaShell ICastManager$Stub$Proxy; transazioni sincrone, argomenti scritti Parcel, booleano letto int, presenza Parcelable int. Contratto distinto da avvio Activity Android. Binding storico riuscito nel probe, manifest Friday 0.5.1 non dichiara CAST_MANAGER; prima di chiamare controllare il permesso normal dichiarato dal vendor e aggiungere uses-permission se necessario. Accesso a tutti i metodi non provato. NativeCastManager e ICastManagerImpl delegano davvero a JNI per launchApp/getStatus/playback (non solo nomi).
| tx | metodo | code_item Proxy |
|---|---|---|
| 1 | acquireControlLock(IBinder)->bool | 0x300900 |
| 2 | releaseControlLock(IBinder) | 0x3014c8 |
| 3 | setMultizoneAudioOutputDelay(long) | 0x30103c |
| 4 | setDeviceName(String)->bool | 0x300f84 |
| 5 | suspendCast(int) | 0x3016cc |
| 6 | getCastStatus()->CastStatus | 0x3010f4 |
| 7 | getMediaStatus()->MediaStatus | 0x3011b8 |
| 8 | unsuspendCast() | 0x30182c |
| 9 | pause()->bool | 0x300cac |
| 10 | resume()->bool | 0x300e14 |
| 11 | stopCurrentApp() | 0x301628 |
| 12 | nextTrack()->bool | 0x300bf8 |
| 13 | prevTrack()->bool | 0x300d60 |
| 14 | seek(double)->bool | 0x300ec8 |
| 15 | getMediaSessionId()->int | 0x30127c |
| 16 | getCastVersion()->String | 0x30132c |
| 17 | registerCastManagerCallback(callback) | 0x301410 |
| 18 | unregisterCastManagerCallback(callback) | 0x301774 |
| 19 | setRebootDelegate(callback) | 0x301570 |
| 20 | checkClientVersion(int)->bool | 0x3009b8 |
| 21 | launchApp(String)->bool | 0x300b3c |
| 22 | enableCaptionMode(bool)->bool | 0x300a74 |
ICastManagerImpl.launchApp 0x30d540 -> NativeCastManager.launchApp 0x30ddf0 -> NativeCastManagerJni.launchApp 0x30db24. Non significa qualunque package Android o URL. ID app receiver Cast da allowlist, nessuna installazione o login implicito. ICastManagerImpl getters 0x30d640/0x30d660, pause/resume/seek 0x30d580/0x30d5c0/0x30d5e0, stop 0x30d88c. Priorità read-only tx6/7/15/16, poi pause/resume/next/prev/seek con stato/command mask e readback, caption solo se text tracks, lancio app conosciuta e stop solo se non idle UI. No lock globale, reboot delegate, suspend, device name, multizone delay in prima release. Non registrare callback Cast se polling sufficiente; diversamente c'è unregister esplicito, non riusare quello Assistant.

CastStatus.writeToParcel 0x4488b0 e ctor(Bundle) 0x44872c: Bundle con CAST_STATE(int), APP_ID, DISPLAY_NAME, ICON_URL, DEVICE_NAME (string), IDLE_SCREEN, TOUCH_ENABLED, SETUP_ONCE, OOBE_COMPLETED, LOCAL_PLAYBACK, USAGE_REPORT_ENABLED, MANAGED_MODE (bool), TUTORIAL_APP_ID(string), DUO_GROUP_CALLING_ENABLED, MEET_ENABLED, ZOOM_ENABLED (bool). Esporre solo app/state necessari; niente dati personali/account. Queste feature flag non provano che chiamate/video funzionino.
MediaStatus.writeToParcel 0x44a3a8: Bundle PLAYER_STATE, IDLE_REASON, EXTENDED_PLAYER_STATE, SUPPORTED_MEDIA_COMMANDS (int), IS_CAPTIONS_ENABLED, HAS_TEXT_TRACKS (bool), CURRENT_TIME(double), MEDIA_INFO(parcelable). MediaInformation.writeToParcel 0x449268: STREAM_TYPE(int), CONTENT_TYPE(string), DURATION(double, -1 se null), METADATA(parcelable). Non assumere unità seek/current time senza verifica. Nested vendor Parcelable richiede schema/reader controllato, non deserializzazione cieca con classloader Google assente; completare enum e bitmask offline. 
RemoteControlManager esiste: tx1 launchRemoteControlApp(String,String,String)->bool, 2 getRemoteControlSessionInfo(String)->Parcelable, 3 stopRemoteMediaApp(String), 4 register callback, 5 unregister, 6 connectRemoteControlSession(5 string,int), 7 sendMessage(3 string,bool), 8 subscribeToMediaDevices(bool), 9 subscribeToActiveMediaSessions(bool), 10 sendMediaControlCommand(byte[]). Proxy code_item da 0x3042fc a 0x304a54. Riguarda sessioni remote; non usare per controllare dispositivi senza richiesta, non inviare payload arbitrari, niente sessioni/auth non autorizzate. Non è prerequisito per player locale.

## 8. AssistantService: mappa e decisione
MediaShell Proxy tx1 registerCallback (0x440ae0), tx2 startConversation (0x440e70), tx3 stopConversation (0x440f10), tx4 touchTap (0x440fb0), tx5 getHotwordEnabled bool (0x4408a0), tx6 setHotwordEnabled bool (0x440dc0), tx7 displayRequest byte[] (0x440a38), tx8 checkClientVersion int->bool (0x4407e4), tx9 registerOnReadyCallback (0x440b98), tx10 getAssistantVoiceType String (0x440954), tx11 setCameraState(bool) (0x440d0c), tx12 sendDisplayRequest(DisplayRequestWrapper) (0x440c50). Niente sendTextQuery nell'interfaccia, niente timer-create specifico, niente unregister. Non avviare conversazione Google come soluzione timer, non cambiare hotword/camera automaticamente, non toccare callback ready o inviare wrapper non verificati. Le RPC interne ConversationService.SendTextQuery e DisplayService.OnDisplayRequest sono un'altra superficie, non autorizzazione all'accesso.

## 9. Applicazioni Android / estensioni oltre Google
Android Intent per Activity esportate con risoluzione PackageManager (lista app avviabili), allowlist locale, richiesta utente esplicita, niente arbitrario package/component o URI dal modello, niente installazione automatica. Android10 background activity start e ROM possono bloccare lancio dal servizio: testare senza cambiare launcher; fallback ad azione utente/notifica se necessario. Non presumere che Netflix/Spotify/browser siano installati o compatibili. Ritornare quadrante tramite percorso stock già provato solo se esplicitamente richiesto; non sostituire HOME. Cast receiver launch è distinto, dipende da supporto effettivo e servizi.
Controllo media Android via AudioManager media keys è già possibile storicamente ma dispatch != playback. Prima scegliere dominio locale/Cast, evitare comandi doppi. Per radio/stream, alternativa futura player locale dedicato, allowlist URL, gestione audio focus; non chiamarlo Cast nativo.
Dock/OEM: solo evidenze storiche getter LED/max output/sensitivity; OEM APK assente, accessorio non presente. Nessuna scrittura dock, mic mute, OTA, reboot/reset, power control, auth. Quadranti e modalità notturna: nessuna API di cambio comprovata. Riprendere analisi di launcher ClockFaceManager/settings separatamente.

## 10. Piano di implementazione e collaudo condensato
Priorità proposta senza modifiche in questa passata:
A. Rafforzare TimedBridgeService/TimedProtocol con parsing worker, gestione callback, snapshot/schema, token ref e selezione non ambigua. Fixture host per malformed/overflow/death/duplicate/unknown state, date e ricorrenze. Mantenere feature flag timed.
B. Estendere enable/delete alarm tramite encoder esistente (verifica stato/assenza ID), recurring/edit/skip con schema verificato; snooze/stop solo con ringing id/state verificati. Impostazioni globali dopo readback sicuro. Completare timer field4 e enum tramite test minimo. Proseguire ricerca CreateTimer offline, non bloccare A/B sulla mancanza di creazione timer.
C. Luminosità Android (permesso e readback); Cast read-only/enum/parcel; poi controlli media con allowlist e verifica; Android app launch. Non mescolare callback Cast e timed.
D. Un solo collaudo hardware raggruppato a step: baseline stock alarm e crash log; 3-5 read-only list con processo :timed morto e assenza crash; se stabile, sveglia sacrificabile creata abbastanza in futuro, list/disable/enable/edit/recurring/skip/delete con readback, poi una sveglia di prova che suona/snooze/stop e verifica quadrante. Timer stock 120s running, due letture 5s, pausa due letture, resume, fine/eliminazione con stato e tempi (no ID raw); create/reset/add-time solo se percorso verificato. Luminosità snapshot e due valori, auto e ripristino, Cast snapshot, media pause/resume/seek con media compatibile e app allowlisted, app Android e ritorno al quadrante. Testare wake/Google coesistenza e follow-up separatamente. Stop immediato per crash, lista incoerente, perdita stato o mancato ringing; non ripetere mutazioni sconosciute. No wipe stock. 
Esito di ogni comando: verified solo con readback (oppure azione realmente osservata), rejected per argomenti/permessi/capability, unknown per timeout/ack senza prova; Gemini non promette successo. Tutti i risultati da riportare nel checkpoint con build SHA, configurazione, timestamp e log sanitizzati. Obiettivo collaudo unico, ma non garanzia di evitare ogni ulteriore prova: i risultati statici non risolvono permessi runtime, timer-create, callback/UI e disponibilità app.

## 11. Limiti della passata
Non inventario esaustivo di ogni simbolo o classe; non è stata completata la catena ELF CreateTimer, né la decodifica di tutti gli enum/bitmask Cast, né op10, quadrante, OEM, night mode. Nessuna build, test su clock, modifica sorgenti, servizio o configurazione. Il promemoria audio resta aperto. Non rimuovere i documenti storici; questo supplemento prevale per stato attuale del codice.

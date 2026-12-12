# Friday sul Lenovo Smart Clock 2
## Dossier di interoperabilità nativa · 12 dicembre 2026

**Decisione per Friday Alpha 0.5.x.** Per provare la creazione di un timer stock esiste un percorso motivato dal codice del Launcher: una richiesta testuale al backend Assistant tramite il servizio Core già usato da Friday. Il trasporto, il formato dei messaggi e il passaggio a JNI sono dimostrati. La creazione effettiva, la comparsa sul quadrante, la suoneria e la disponibilità offline restano da collaudare. Tenere `create_timer` fuori dalle funzioni dichiarate come operative fino a quel riscontro.

Target dichiarato dal proprietario: LenovoCD-24502F, Helios, firmware `1.2.2_627_LenovoCD-24502F_ROW_2201050321`, Android 10/API 29, ARMv7. Analisi sui file forniti, repository in sola lettura. Nessuna sessione ADB, installazione, modifica del dispositivo o pubblicazione di binari.

**Come leggere le prove.** A = prova fisica già documentata dal progetto, B = comportamento dimostrato nell’implementazione statica, C = ipotesi o collegamento incompleto, D = solo nome/riferimento. Il grado riguarda la singola affermazione. L = assistant-launcher.apk, C = assistant-core.apk, M = mediashell.apk, O = assistant-oemapp.apk, LA = libassistant.so, LC = libcast_shell_android.so. La colonna dei file e gli hash in appendice identificano le versioni per tutte le tabelle. Gli offset Java identificano il **code_item nel DEX estratto** (classes.dex salvo indicazione). Gli offset preceduti da + nel bytecode sono **byte dall'inizio delle istruzioni**, escluso l'header di 16 byte. Gli indirizzi ELF sono **VA di link**, in modalità Thumb con bit 0 rimosso per le istruzioni.

## 1. Risultati che cambiano le decisioni

| Risultato | Prova | Conseguenza |
|---|---|---|
| Il campo esterno 5 di DisplayRequest porta un input testuale, distinto dal campo esterno 23 usato dalle operazioni timed | B, L `Lbvd.c` 0x13cbf8, `Lbmv.e` 0x11eb74 | Si può costruire una prova circoscritta al timer senza aggiungere un opcode timed. Il servizio Google riceve il testo. |
| Il campo 10 **interno** di timed è **PreviewAlarmSoundRequest** | B, LA parser 0xabc2a4 → 0xabc6c6 → 0xabbe04, RTTI 0xc4f178 | È un’anteprima di suoneria. Il binario nativo riconosce anche un campo che il Launcher non descrive. |
| La lista sveglie può contenere le impostazioni globali nel campo 7 | B, L `Lbhd` 0x10f468 → `Lbhe` 0x10f5ec | Friday può aggiungere il readback al decoder della lista già esistente, anche quando il numero di sveglie è zero. La presenza dei singoli valori va controllata. |
| La RPC CreateTimer ha handler tipizzato, parser, serializzatore e risposta identificati | B, LA vtable 0xc08284, 0xc2f6b4, 0xc2f700 | È possibile distinguere il contratto RPC dal contratto dell’app Android. Nessuna invocazione RPC diretta dall’UID Friday è provata. |
| L'evento asincrono di primo livello 20 ha un tipo proprio | B, LA 0xab6668 → 0x511cc8 → 0xab3260 → vtable 0xc4de14 | Non trattarlo come risposta completa a una lettura. |
| Il limite volume OEM è una costante e il sensore di tap è dichiarato supportato | B, O 0x115d30 e 0x115c88 | Il valore 80 è una proprietà della build, indipendente dal volume corrente. Il tap ha listener dedicati; comportamento fisico da provare. |
| Cast espone enum e bitmask leggibili direttamente dal DEX, con una catena JNI identificata fino all’ELF | B, M 0x449fb4, LC 0x1d7a23a | Il primo client può leggere lo stato e abilitare solo i comandi applicabili alla sessione. |

## 2. Creazione di un timer nativo

### Percorso utilizzabile per un collaudo da app ordinaria

1. **Origine stock.** L `Lbuw.sendTextQuery(String):boolean` a 0x13ab74 posta `Lac` sullo Handler con selettore 20, poi restituisce true incondizionatamente. `Lac.run` 0xa36e8 raggiunge il ramo +0x6fc e chiama `Lbvd.d(String,true)` a +0x70a. L'eccezione del backend viene gestita nel runnable. Il booleano indica solo il ritorno immediato del metodo.
2. **Costruzione.** `Lbvd.d(String,boolean)` 0x13cd90 crea `Lbjw` con il testo, lo serializza, lo incapsula in `Lbim` con il tipo letterale `assistant.api.client_input.TextInputParam`, inserisce la voce `text_input_params` e assegna il nome `text.QUERY`. `Lcyq.n` 0x1b8ca8 inserisce la voce nella mappa.
3. **Trasporto.** `Lbvd.c(Lbhz,boolean)` 0x13cbf8 genera l’ID con AtomicLong, costruisce il caso 5 di `Lbrx`, serializza e chiama `Lbmv.e(byte[])` a +0x180. `Lbmv.e` 0x11eb74 scrive byte[] nel Parcel e usa tx5 di IAssistantUiClient. Il 5 dell’envelope e il 5 della transazione appartengono a due protocolli differenti. Il bind di Core e la trasmissione di richieste timed con tx5 sono A storiche; il comando testuale inviato da Friday è C.
4. **Inoltro.** C `Lalw.a` 0x77b34 → `Lyq.k(byte[])` 0x148a08. Il caso speciale di cache confronta il tipo con 9. Il tipo 5 segue la serializzazione ordinaria. In presenza del collegamento a MediaShell, +0x1d6/+0x1da inviano il wrapper con tx12 sincrona. Il ramo non pronto può sollevare RemoteException. M `IAssistantServiceImpl.sendDisplayRequest` 0x441460 → `DisplayRequestWrapper.getBytes()` → `JniAssistantService.displayRequest` 0x441dfc → `JniAssistantServiceJni.displayRequest` 0x441c48 → GEN_JNI, **classes2.dex** 0x2856bc → `J/N.MELDhJaG` → LC `Java_J_N_MELDhJaG` 0x1f24b00 → 0x1d93b40.
5. **Esito applicativo.** Questi passaggi dimostrano l’inoltro al backend Google. Il collegamento tra una frase in italiano, la sua interpretazione e l’effettiva creazione sul firmware dell’utente resta C. Le condizioni da registrare sono lingua stock, stato pronto del backend, disponibilità della rete e sessione Assistant già configurata. Una rete disponibile durante il test non dimostra l’obbligatorietà del cloud. L’assenza di rete durante un solo fallimento non identifica da sola la dipendenza che è fallita.

### Formato riproducibile di text.QUERY

Notazione: `M(n,x)` è un campo length-delimited (wire 2) che contiene i byte di x, `V(n,x)` un varint (wire 0), `S(n,x)` una stringa UTF-8 length-delimited. Il simbolo + concatena campi dello stesso messaggio. I valori sono quelli del ramo stock `sendTextQuery`, non un formato universale per comandi Assistant.

```text
TextInputParam = S(1, frase)
Parametro      = S(1, "assistant.api.client_input.TextInputParam") + M(2, TextInputParam)
VoceMappa      = S(1, "text_input_params") + M(2, Parametro)
Input          = S(1, "text.QUERY") + M(2, VoceMappa)
Bif            = M(5, Input)
Bii            = M(3, Bif)
Bqe            = M(1, Bii) + V(3, 1)
DisplayRequest = M(1, V(1, requestId)) + M(5, Bqe)
```

Riscontri indipendenti del costruttore nei RawMessageInfo: L `Lbrx` 0x12caf0, `Lbqe` 0x129448, `Lbii` 0x112264, `Lbif` 0x111f9c, `Lbhz` 0x110d84, default della mappa `Lbhy` 0x110d54, `Lbim` 0x112880, `Lbjw` 0x117ccc. Il campo 1 di Lbrx è dichiarato bytes: il Launcher vi colloca la serializzazione dell’ID, costruita da `Lcyv.c(long)` 0x1b9bfc. Il campo 3 di Bqe è un enum: il ramo true assegna il valore wire 1. Nessuna necessità di accedere alla WebView stock. La prima prova può usare una frase deterministica come «Imposta un timer di due minuti», con un solo invio. La risposta verificabile è un nuovo timer stock in esecuzione con durata coerente, seguito dalla scadenza osservata. Possibili effetti sono una risposta vocale Google, una scheda in primo piano e la suoneria originale.

### Dove arriva la RPC CreateTimer

Nel costruttore del servizio LA 0x589330 ci sono 23 registrazioni. La sequenza 0x589636–0x58965a prepara l’handler con 0x589b3c, risolve il percorso RPC a VA 0x1bba54, memorizza nome e handler nello stesso record e chiama la routine comune (target Thumb 0x4ffdf8). La vtable handler 0xc08284 rimanda alla RTTI 0xc0829c con i tipi CreateTimerRequest/CreateTimerResponse. La funzione associata alla lambda del costruttore, 0x58aa60, carica lo slot virtuale +0x38 dell’oggetto servizio e lo invoca a 0x58aa78. La vtable base 0xc07cb4 porta per quello slot al fallback 0x587dfc, che costruisce uno stato con codice 12 (UNIMPLEMENTED). Il costruttore chiamante a 0x55e620 installa successivamente un’altra vtable; il fallback base non è l’esito di una prova reale. Il driver 0x56d158 alloca la request e passa per 0x56d1c0 → 0x906d7c. Il percorso `ProcessRpc` a 0x56d1c8 contiene la continuazione 0x56d32c e costruisce la risposta tramite 0x56d326 → 0x906f8c. Non è stata identificata con certezza la scrittura persistente dell’evento né quale istanza gestisca una richiesta fisica.

Firma C++ ricavata dalla RTTI: ritorno grpc::Status, oggetto AlarmTimerService::Service, grpc::ServerContext*, const CreateTimerRequest*, CreateTimerResponse*. Il percorso client compare anche in LA 0x8c274a e 0x8d03de, e in LC 0x1cc1798 e 0x1ccd27a. DisplayService.OnDisplayRequest ha registrazione distinta in LA 0x7091a2. Non è emerso un arco che trasformi direttamente il timed field 23 in CreateTimer.

| Messaggio RPC | Wire dimostrato in LA | Significato che si può attribuire |
|---|---|---|
| CreateTimerRequest | vtable 0xc2f6b4, parser 0x906dda, writer 0x906eb2. Tag 0x0a → membro +0x10, 0x10 → +0x18, 0x1a → +0x14 | Campi 1 e 3 length-delimited con storage stringa, campo 2 intero a 32 bit. Il writer estende il segno con 0x4e15fa. Costruttore con scalare zero e due valori stringa iniziali condivisi. Il nome logico dei campi, l’unità del 2 e la validazione applicativa restano aperti. |
| CreateTimerResponse | vtable 0xc2f700, parser 0x5889cc, writer 0x588a5e. Tag 0x0a | Campo 1 length-delimited. Potrebbe contenere un identificatore, significato C. |
| PauseTimer, ResumeTimer, ResetTimer, RemoveTimer | richieste con lo stesso parser 0x5889cc, risposte con 0x505e50 | Un campo 1 length-delimited nella request, risposta senza campi noti. |
| AddTimeToTimer | request vtable 0xc2f8c8 → 0x5c995a; tag 0x0a e 0x10, secondo valore scritto in una word a 0x5c99d4. Risposta 0x505e50 | Identificatore e delta sono interpretazioni plausibili. Unità, limiti e possibilità di sottrarre tempo non dimostrati. |
| GetTimers | request 0xc2f61c → 0x505e50; response 0xc2f668 → 0x906c22, tag 0x0a | Usare la lettura timed già validata da Friday. |
| Start/Pause/ResetStopwatch | vtable request 0xc2fc0c / 0xc2fca4 / 0xc2fd3c → 0x5889cc; risposta start 0x5889cc e altre due 0x505e50 | Il cronometro ha messaggi e servizio propri. Un ingresso ordinario e una UI sul clock restano aperti. |

**ClientOp.** LA 0x5c696a carica la chiave `timer_params`, 0x5c697a passa alla lettura dell’argomento, 0x5c698c–0x5c6998 confronta con `timer.CREATE_TIMER`. Nel ramo corrispondente lo slot 0xc6101c seleziona 0x5c6d78, identificato da `timer_module.cc` e `HandleSetTimer`. La funzione scorre elementi, chiama 0x5c7034, usa un valore a 64 bit con costante 1000 e delega tramite slot +0x2c a 0x5c6ee2. Questo è un gestore interno di azione (B). Il calcolo non identifica l’unità del campo 2 della RPC, che appartiene a un altro messaggio. Nel Launcher `Lbws.j` 0x1436d4 consuma invece `upsert_timer_args`, decodifica `Lbko` ed aggiorna la lista UI. Confondere l’aggiornamento ricevuto con un comando in uscita produrrebbe solo un’apparenza di integrazione. Nessun intent SET_TIMER risolto nella precedente prova documentata.

## 3. Protocollo timed e criteri di verifica

Richiesta: `M(1,V(1,id)) + M(23,M(op,payload))`. In L, il oneof di `Lbru` dichiara precisamente undici alternative. L’appendice riporta i tipi e gli offset dei messaggi. A nelle righe seguenti si riferisce al probe storico.

| Op | Payload | Comportamento e criterio di esito |
|---|---|---|
| 1 | vuoto | A. Elenco. Richiedere entrambe le liste associate all’ID della richiesta. |
| 2 | campo 1 lista sveglie oppure 2 lista timer, ciascuna con campo 1 uguale all’evento originale completo | A timer, candidato 0.5.2 per sveglie. Controllare che sparisca solo l’ID scelto. |
| 3 | campo 1 enum | Stop della suoneria, encoder storico con valore 1. Servono silenzio effettivo, uscita dalla schermata e stato coerente. L’ack e un elenco poi vuoto furono osservati anche durante un crash. |
| 4 | campo 1 ID stringa | Snooze. L `Lbus.k` 0x138608. Verificare che cessi il suono e avvenga un nuovo squillo dopo la durata impostata. |
| 5 | campo 2 orario, oneof 3 data / 4 ricorrenza | A singola, B costruzione ricorrente. Nuovo ID univoco attivo, ora e calendario richiesti. |
| 6 | campo 1 ID, 2 bool abilitato | A disabilitazione, riabilitazione candidata. Stesso ID, stato 1↔4. |
| 7 | campo 1 ID, 2 bool pausa | A pausa/ripresa. Stesso ID, stato 1↔2 e andamento temporale coerente. |
| 8 | campo 1 ID, 2 evento sveglia aggiornato | B. Modificare la sola ora conservando attributi, calendario, suoneria e campi ignoti. Verificare stesso ID e nuova ora. |
| 9 | campo 1 ID | B. SkipAlarmNextFireTimeRequest. Su una ricorrente controllare il salto della sola prossima occorrenza e la permanenza della successiva. |
| 10 | L `Lbro` vuoto, LA riconosce anche il campo 8 wire 2 | B identità PreviewAlarmSoundRequest; effetto fisico aperto. Il tag 0x52 a 0xabc3d2 seleziona la factory 0xabc6c6 → 0xabbe04 → GOT 0xc66cd0 → vtable 0xc4f178. GetTypeName 0xabbdf4 restituisce il nome. Il parser 0xabbcee confronta 0x42 a 0xabbd1e. Tipo applicativo del campo 8 non risolto con certezza. Anteprima udibile e nessuna modifica alle impostazioni sarebbero le osservazioni pertinenti. |
| 11 | campo 1 Lbhe | B. Aggiornamento impostazioni. Confrontare la stessa proprietà prima e dopo, poi verificare il ripristino. |

**Risposta alla lista.** Nel callback display, campo 4 → risultato. Campo 1 del risultato contiene l’header con ID nel proprio campo 1. Campo 7 del risultato → campo 1 → coppia con lista sveglie al campo 1 e timer al campo 2. Ogni lista contiene eventi ripetuti al campo 1. Una lista presente e vuota è uno stato valido. Un ramo assente rende lo snapshot incompleto. Il valore 1 al campo 2 del risultato è stato osservato in operazioni riuscite, senza equivalenza generale con successo.

**Impostazioni.** Nella lista sveglie `Lbhd`, campo 7 = `Lbhe`. In `Lbhe`, 1 = `Lbhf`, 2 = `Lbgz`. In `Lbhf`, int64 1 = snooze in ms e int64 2 = durata ringing in ms. Le schermate stock convertono i minuti in millisecondi in `Lchn.onStop` 0x16e9bc e `Lcgq.onStop` 0x16a500. In 0.5.2 `TimedProtocol.events` ignora i campi della lista diversi da 1. Per leggere le impostazioni, decodificare il 7 prima di estrarre gli eventi, preservando la presenza di ogni proprietà. Un valore omesso resta sconosciuto. Le impostazioni del timer non risultano dimostrate da questa struttura.

**Suonerie.** `Lcgw.<clinit>` 0x16b87c popola la lista UI dai campi a,c,d,e,f,g,h di `Lbgx`. `Lbgx.<clinit>` 0x10e9cc associa gli ID 0 DEFAULT, 2 MODERN_TIMES, 3 BEAUTIFUL_MIND, 4 LITTLE_SUNSHINE, 5 TOUCH_OF_ZEN, 6 ABOUT_TIME, 7 RANDOM. MELLOW = 1 esiste nell’enum ma manca in queste sette voci iniziali. Altri nomi nell’enum includono KYOTO, CUCKOO, JUST_BIRDS e ACOUSTIC_JAM: appartenenza all’enum non prova disponibilità fisica. `Lcgw.onDestroyView` 0x16bd3c associa la scelta ordinaria al tipo 8 di Lbgz e all’ID enum del campo 5; nel ramo speciale assegna il tipo 6 e costruisce Lbgu. Lbgz campo 2 identifica il tipo. Per singola sveglia il percorso passa da op8, per il default da op11. Verifica tramite la UI e la lettura dello stesso ramo. RANDOM può produrre suoni diversi.

**Timer.** `Lbhm` 0x110000: 1 ID, 2 stato, 3 durata originaria in ms, oneof 4/5 int64, 6 etichetta, 10 stringa supplementare. `Lff.i` 0x20ea68 usa Duration.ofMillis per l’etichetta; TickerContainer.i 0x1918f0 interpreta 5 come scadenza Unix ms. Per running con 5 presente, residuo = max(0, scadenza − ora Unix ms). Nel flusso di upsert, `Lbws.j` trasforma il campo 7 di Lbha (Lbiz) nel 4 di Lbhm e il 5 (Lbix) nel 5, convertendo secondi e nanos in ms. `Lccm.C` 0x1580b8 sottrae currentTimeMillis su **entrambi** i rami; questo non dimostra la semantica dell’emittente. Nei confronti tra aggiornamenti `Lbws.j` legge Lbhm.h e può copiarlo sull’evento aggiornato. L’uso non rivela il significato utente del campo 10. Gli stati fisicamente documentati sono 1 running e 2 paused. Per sveglie si sono osservati 1 attiva e 4 disabilitata. Per altri valori mantenere il numero e mostrare «stato sconosciuto».

**Sveglia.** Lbhc campo 6 ha anche un consumatore temporale: `Lbus.q` 0x138918 passa il long a Instant.ofEpochMilli; `Lbuu.b` 0x139a28 converte secondi da Lbix in ms. È un istante su questa catena. Il suo significato per qualsiasi stato o ricorrenza non è stato dimostrato. Ora/min/sec/nanos sono Lbiv 1–4, anno/mese/giorno Lbis 1–3 e i giorni Lbiu.1 sono packed int32, domenica=0 ... sabato=6. Preservare i campi dell’evento che Friday non modifica.

**Asincroni.** LA AssistantEvent parser 0xab63fc: tag 0x22 per il campo 4; tag 0xa2 per il campo 20, factory 0x511cc8, oggetto 0xab3260, vtable 0xc4de14 di TimedEventsUpdateEvent. Nel relativo parser 0xab3002 i campi 1 e 2 selezionano alternative, con helper 0x511cee/0x511d14 che scrivono lo stesso discriminante. L’implementazione non può assumere la presenza simultanea delle due liste in un evento 20. Usarlo al più per segnalare che serve una nuova lettura correlata.

## 4. Interfacce Binder e JNI

| Servizio Android | Contratto e accesso | Uso supportato dalle prove |
|---|---|---|
| Core AssistantCoreService | IAssistantUiClient, esportato; bind ordinario A | tx5 display; 14/15 luminosità; 16/17 sveglia e 22/23 media. I getter e i setter del volume sono indipendenti dal callback timed. |
| MediaShell AssistantService | IAssistantService, esportato; bind ordinario A | La risposta display arriva dal callback tx9. Il Proxy contiene registerCallback, displayRequest e sendDisplayRequest. Il Launcher non richiede un metodo Binder chiamato sendTextQuery. |
| CastManagerService | ICastManager; permesso com.google.android.apps.cast.manager.CAST_MANAGER, normale | Bind A. Lettura e comandi di sessione vanno validati separatamente. |
| RemoteControlManagerService | IRemoteControlManager; REMOTE_CONTROL_MANAGER, normale | Sessioni remote, sottoscrizioni e comandi del relativo protocollo; esulano dal controllo locale del timer o del player. |
| ScoriaAssistantOemService | IAssistantOemService, azione com.google.assistant.START_OEM_SERVICE, esportato | Binder restituito da onBind 0x11643c. Getter e listener OEM identificati. |
| ScoriaAssistantOemAccessoryService | IAssistantOemAccessoryService, azione com.google.assistant.START_OEM_ACCESSORY_SERVICE, esportato | onBind 0x113b78 restituisce il Binder locale. tx2 connessione, tx3/4 LED, tx5 luminosità, tx6 stato LED, tx7 listener caricatore. |

Sui manifest forniti, Core e i due servizi Scoria citati non dichiarano permessi di componente. Un bind riuscito qualifica il trasporto, mentre le condizioni interne e l’hardware restano specifici per metodo. Il processo Launcher indicato nel manifest è com.google.android.apps.mediashell. L’UID di sistema dell’OEM appartiene al servizio. Gli offset JNI per Assistant e Cast descrivono il percorso del vendor. Per Friday il punto di integrazione è Android.

## 5. Funzioni Lenovo, quadrante e hardware

| Funzione | Evidenza e condizioni | Uso o limite |
|---|---|---|
| Limite audio OEM | O ScoriaAssistantOemService$3.getMaxOutputVolume()I, 0x115d30, restituisce costante 80. A storico 80. | Getter informativo. Non usare 80 come volume corrente né come fattore di conversione delle percentuali Core. |
| Sensibilità e multizona | O getMicSensitivity()I 0x115d48 usa SystemProperties.getInt con default −29. getMultizoneAudioOutputDelay()I 0x115d98 ha default 10. | Il primo valore storico coincide con il fallback. Unità e calibrazione non dimostrate. |
| Tap fisico | O isHardTapSupported()Z 0x115c88 restituisce true; listener registrabile/rimovibile a 0x115f04/0x116024. | B lato software. Un gesto osservato con callback confermerebbe il supporto fisico nelle condizioni del test. |
| Dock e illuminazione | O isLedOn()Z 0x1129f4 controlla ChargeBaseManager.getState()==0 prima di leggere getStatus()[3]. Altrimenti restituisce false. | LED spento e dock non disponibile possono entrambi dare false. Tenere separati stato di connessione e stato LED. Il precedente A=0 fu ottenuto senza base. |
| Luminosità del dock | O setLedBrightness(int) 0x112bc8 passa l’argomento convertito a byte a setLedBri se state==0; salva SHARE_LED_LEVEL per 1…10, scrive SHARE_LED_STATE anche lungo il percorso senza invio fisico. | I limiti osservati riguardano il salvataggio del livello. Una preferenza aggiornata non conferma luce emessa. Effetto persistente; usare solo con dock e richiesta esplicita, osservando il livello reale. |
| Quadrante | L ClockFaceManager.a(Lvc) 0x188e04 chiede a Lchr.a la lista supportata, verifica la selezione e passa il primo elemento a Lchu.h se necessario. Ldei elenca anche DIGITAL, WEATHER, ANALOG, FLIP, MONO e due modalità foto. | La lista filtrata a runtime decide quali sono selezionabili. Il manager è interno. Percorso semplice disponibile: selezione dal picker stock. |
| Schermate ringing | L AlarmRingerManager.a/b 0x195364/0x195380 si registra/rimuove in Lbus. TimerRingerManager.a/b 0x195688/0x1956a4 fa lo stesso in Lbws. | Sono listener del ciclo di vita della UI stock. Lasciare la presentazione della suoneria al sistema originale. |
| Luminosità schermo e notte | Nell’audit Core, Lzn legge screen_brightness e mode. La scala percentuale usa 100×√(raw/255) e lo stock tratta in modo speciale la fascia oltre 95. O isLastBootDark 0x115c9c legge uno stato di avvio. | Per lettura usare i getter già osservati. Per una modifica generale usare Settings.System, solo se canWrite è vero, memorizzando modo e valore iniziali. La luminosità del dock, quella del pannello e il tema notturno sono indipendenti. Nessun toggle pubblico del tema provato. |
| App, notifiche e schede | Launcher dichiara AssistantLauncherActivity con MAIN e launch_quartz_action. M dichiara CastSettingsActivity e CastUiService; quest’ultimo ha permesso CAST_MANAGER. | Per un'app Android risolvere la normale Activity con PackageManager. Il risultato dipende da installazione e restrizioni di avvio in background. Per contenuto Friday, una sua Activity o notifica ha un contratto Android; inserimento di schede arbitrarie nel quadrante stock non dimostrato. |
| Bluetooth, sensori e OTA | Il manifest O riceve ACL e stato A2DP in DeviceOTAReceiver; esistono callback tap e device accessorio. | Un receiver che osserva connessioni non dimostra un comando pairing. Per i sensori, leggere SensorManager sul device durante il collaudo se serve un elenco fisico. Nessuna indicazione di sensori ulteriori, compatibilità video o dock montato dedotta da librerie generiche. |

## 6. Stabilità e verifica delle mutazioni

M AssistantCallbackDispatcher usa CopyOnWriteArrayList (costruttore 0x43e4e8). registerCallback 0x43e660 aggiunge l’oggetto, chiama asBinder e linkToDeath con flags 0; in caso di fallimento rimuove l’oggetto. Il DeathRecipient 0x43e184 rimuove il callback memorizzato. notifyCallbacks 0x43e510 itera i consumer; onAssistantDisplayEvent 0x43e564 usa lo stesso dispatcher. Manca deduplicazione in registerCallback. Un’iterazione che ha già acquisito la lista può sopravvivere a una rimozione. Il contratto Assistant esaminato non espone unregister. Il callback UI di Core è una superficie diversa.

Nel Proxy callback M i codici 1–9 e 11 sono oneway. Il 10, getApiVersion(), è sincrono e restituisce int; il callback Core stock risponde 1. Gli altri metodi coprono hotword, frame, luminosità, orientamento, riconoscimento, inizio/fine risposta, fine conversazione, displayEvent(byte[]) e azione dispositivo. L’app può ignorare i contenuti estranei dopo aver rispettato il contratto. Nessun motivo di memorizzare testo o frame.

Verificato sul sorgente del ramo: :timed crea un HandlerThread, usa una registrazione per istanza operativa e termina il proprio processo all’unbind/destroy. Il callback mette i byte display in una coda da 16, massimo 262144 byte per elemento. Il worker correla il campo 4 per ID. Overflow o dati malformati invalidano la lettura. Il limite di 3,5 s decorre **dopo** il ritorno dalla chiamata Core sincrona. L’ID cresce tra le richieste della stessa Operations, non attraverso ogni riavvio del processo. Il kill è una ragione concreta per attendersi il cleanup, ma il ritorno da unbind non certifica che il server abbia già eseguito binderDied.

**Conseguenza pratica.** Durante una singola operazione usare la medesima registrazione per lista iniziale, mutazione e lista finale. Un timeout con mutazione già spedita produce esito sconosciuto. L’eventuale lettura successiva serve a riconciliare lo stato; una seconda creazione potrebbe duplicare l’evento. I getter volume e Cast hanno ritorni sincroni. Per le sveglie e i timer non è stato identificato un getter sincrono stock equivalente alla lista correlata dall’UID Friday. Per il primo collaudo, l’osservazione della UI e dello squillo offre una verifica indipendente dal callback.

Le prove storiche riportano crash della UI nel processo MediaShell, incluso un percorso ClockFaceHandler/ViewManager e un errore in avvio con AlarmRingerManager. Nei gruppi di controllo senza callback fu osservato uno squillo normale. Manca una prova accoppiata che attribuisca il crash al callback. La terminazione di :timed protegge il ciclo di vita del client; la disponibilità del quadrante e delle sveglie va misurata sul device.

## 7. Multimedia e Cast

M ICastManagerImpl → NativeCastManager → NativeCastManagerJni → GEN_JNI → LC. Le tre catene identificate sono:

| Metodo | DEX e JNI | Effetto osservabile necessario |
|---|---|---|
| getMediaStatus() | Proxy 0x3011b8 → impl 0x30d660/servizio getter da risolvere per nome in appendice → JNI e GEN_JNI classes2.dex 0x284634 → Java_J_N_MYzJ_00024j_1V 0x1d7a104 → 0x1d7c06c | Stato, posizione e sessione coerenti con il contenuto in riproduzione. |
| seek(double) | Proxy 0x300ec8 → impl 0x30d5e0 → JNI 0x30dbb0 → classes2.dex 0x283888 → Java_J_N_M6fkWoq4 0x1d7a23a → 0x1d7bef0 → 0x1d7d12c, riferimento a CastManagerMessenger::Seek | Sessione seekable, bit 2 e spostamento osservato. Il booleano da solo non prova la nuova posizione. |
| launchApp(String) | Proxy 0x300b3c → impl 0x30d540 → 0x30ddf0 → 0x30db24 → classes2.dex 0x2837fc → Java_J_N_MPe4ifgG 0x1d7a17e → 0x1d7be28 | Il ramo nativo restituisce false per i codici interni 2 o 5. Per il successo confrontare APP_ID e stato effettivo. Il parametro è un receiver Cast, non un package Android né un URL radio. |

**CastStatus** (M 0x44872c, writer 0x4488b0) porta un Bundle: CAST_STATE int; APP_ID, DISPLAY_NAME, ICON_URL, DEVICE_NAME, TUTORIAL_APP_ID string; IDLE_SCREEN, TOUCH_ENABLED, SETUP_ONCE, OOBE_COMPLETED, LOCAL_PLAYBACK, USAGE_REPORT_ENABLED, MANAGED_MODE e flag Duo/Meet/Zoom booleani. I flag descrivono configurazione, senza certificare l’hardware.

**MediaStatus** (writer 0x44a3a8) scrive PLAYER_STATE, IDLE_REASON, EXTENDED_PLAYER_STATE, SUPPORTED_MEDIA_COMMANDS int, IS_CAPTIONS_ENABLED e HAS_TEXT_TRACKS bool, CURRENT_TIME double e MEDIA_INFO Parcelable. PlayerState 0x449fb4 assegna IDLE=0, PLAYING=1, BUFFERING=2, PAUSED=3, UNKNOWN=4. IdleReason 0x449cf4 assegna CANCELLED=0, INTERRUPTED=1, FINISHED=2, ERROR=3, NO_STATUS=4. Sono gli ID interni di questo Parcelable. Il campo maschera di MediaStatus dichiara pausa 1, seek 2, volume stream 4, mute 8, queue next 64, queue prev 128, shuffle 256, skip ad 512. La distinta classe CastMediaMetadata contiene anche skip forward 16 e backward 32. Verificare i bit singolarmente e conservare quelli sconosciuti.

**MediaInformation** (0x449268) include STREAM_TYPE int, CONTENT_TYPE string, DURATION double (−1 quando nulla), METADATA Parcelable. **MediaMetadata** (0x4499e8) include TYPE, TITLE, SUBTITLE, RELEASE_DATE, ALBUM_NAME, ALBUM_ARTIST, ARTIST, COMPOSER, TRACK_NUM, DISC_NUM, IMAGES. I writer annidati serializzano Bundle. Per l’implementazione, validare presenza del Parcelable, chiavi, tipi e lettura dei nested col classloader effettivo sulla ROM. Se il nested non può essere costruito, il relativo stato è sconosciuto. Evitare di distribuire le classi proprietarie.

Il protocollo media pubblico Google definisce durata, posizione e seek in secondi. Il JNI del firmware riceve il double; il valore 1.000.000 incontrato nel wrapper è condiviso col percorso di attesa launchApp e non dimostra una conversione della posizione. L’unità al bordo Binder è quindi candidata secondi (C); un confronto di due letture distanti 5 s e un seek corto durante una traccia nota la distinguono dai ms. Un receiver ID supportato realmente richiede un lancio osservato sul modello, possibilmente dopo una sessione stock già funzionante. Nessun ID, servizio radio o account musicale è certificato dagli APK analizzati. [Protocollo media Cast](https://developers.google.com/cast/docs/media/messages)

## 8. Matrice per l’implementazione

| Funzione Friday | Stato | Percorso più corto | Criterio di completamento |
|---|---|---|---|
| Lettura lista, volume, sveglia singola, disabilita; pausa/riprendi/elimina timer | A storica | Bridge esistente | Ripetibilità con build attuale, lista correlata e UI intatta |
| Abilita, elimina, modifica ora, crea ricorrente | Codice nella 0.5.2; collaudo aperto | Encoder esistenti, nessun altro servizio | Stesso ID per edit/toggle, calendario preservato, nuovo ID per create |
| Creazione timer | B percorso testo, C risultato | Un solo text.QUERY sul Core esistente | Nuovo ID, durata, quadrante e squillo |
| Residuo running, lettura impostazioni allarme, enum suonerie | B | Decodifica del payload già in memoria | Confronto con UI e presenza wire |
| Skip, snooze, stop, anteprima, scrittura impostazioni | B contratto, esito fisico aperto | Usare la specifica operazione solo con un evento di prova | Verifiche distinte in §3 |
| Aggiunta/sottrazione tempo, reset, cronometro | B contratti interni, ingresso ordinario aperto | Nessun comando Friday validato | Accesso ordinario e stato osservabile richiesti |
| Cast stato e controlli media | B contratti, bind A | Getter sincroni prima dei controlli, sessione e mask | Lettura ripetuta dello stato e della posizione |
| Tap e base | B implementazione, A solo per letture storiche indicate | Getter OEM, listener tap con rimozione esplicita | Tap osservato o dock collegato, stato fisico coerente |
| Quadrante, notte, schede | B componenti stock, C integrazione esterna | UI stock per il quadrante, UI Friday per i suoi contenuti | Un contratto esterno specifico prima di automatizzare |

## 9. Questioni ancora aperte

1. Nessuna prova fisica di text.QUERY emesso da Friday, della comprensione italiana, del funzionamento senza rete o del completamento di CreateTimer sul firmware. Il payload è implementabile come esperimento isolato.
2. Il campo 4 del timer rimane un valore temporale alternativo. Mancano un produttore con nome semantico verificato e le letture in pausa. Anche il campo 10 e gli stati vendor non osservati restano parzialmente interpretati.
3. Il parser della request e il tipo della risposta RPC sono riproducibili. L’associazione dei due campi stringa a ID/nome, l’unità del valore numerico, gli effetti del delta negativo e i valori predefiniti applicativi richiedono altre prove. Il livello autorizzato dell’app resta il servizio Android.
4. Configurazioni globali dei timer, selezione programmabile del quadrante, supporto radio, receiver IDs, unità temporali del Parcelable Cast e stato effettivo del dock non sono stati certificati. La stessa cautela vale per l’affidabilità del ringing con il bridge attivo.

## 10. Un solo collaudo hardware raggruppato, da autorizzare

| Ordine | Azione e osservazione minima | Cosa decide |
|---|---|---|
| 1 | Annotare build e stato della UI. Squillo di controllo stock, quindi 3 letture Friday senza mutazioni con UI stock in primo piano. Annotare timestamp, presenza del processo :timed dopo unbind ed eventuali crash. | Se la UI cade, interrompere le mutazioni. Preserva l’evidenza per il confronto e le sveglie dell’utente. |
| 2 | Una lista iniziale. Con Assistant pronto, inviare **una volta** la frase deterministica da 120 s. Osservare stock UI, eventuale risposta Google e ritorno al quadrante. Nuova lista completa, confronto degli ID e del campo 3. | Se il nuovo timer è unico e coerente, si può attribuire al percorso nelle condizioni annotate. Se l’esito è incerto, fare sola lettura. |
| 3 | Sullo stesso timer, due letture running distanti ~5 s, pausa, due letture ad almeno 5 s, ripresa, scadenza e suoneria. Se il passo 2 non crea un timer, crearne uno dalla UI stock come controllo e mantenere distinti i due esiti. | Salvare soltanto stato, presenza e valori dei campi 3/4/5, orario di misura e residuo UI. Verificare se il 4 è costante vicino al residuo, vicino all’epoch o segue altra scala. |
| 4 | Sveglia sacrificabile, sequenza crea/disabilita/abilita/edit/elimina; ricorrente con due occorrenze osservabili. Snooze/stop quando suona. Registrare separatamente il risultato immediato e la successiva occorrenza. | Una breve sessione non basta a certificare la ricorrenza futura se il secondo squillo resta fuori dalla finestra. |
| 5 | Leggere Lbhd.7, cambiare **dalla UI** una sola impostazione, rileggere, ripristinare, rileggere. Se il campo manca, annotare «assente». | Stabilisce se il readback permette in seguito una scrittura Friday verificabile. |
| 6 | Con contenuto Cast noto, due letture e controllo della mask, pausa/ripresa e seek breve se consentito. Per dock e tap annotare presenza e un solo evento fisico. Per il confronto offline, usare un’eventuale sessione già offline autorizzata. | Verifica unità e hard­ware senza cambiare la configurazione di rete del dispositivo nell’analisi. |

Per ogni fase registrare esito **verificato**, **rifiutato** o **sconosciuto**, con timestamp e build. Nessun ID personale o trascrizione nei risultati. Il collaudo è un piano; nessuna delle prove di questa sezione è stata eseguita qui.

## 11. Appendice tecnica e fonti

Metodo: lettura ZIP e manifest Android binari, hash SHA-256 per streaming, confronto con le entry ARMv7 di MediaShell. Per i DEX: Androguard 4.1.3, disassemblaggio dei code_item, decompilazione DAD dei costruttori di input testuale e dei metodi OEM selezionati, decodifica degli array RawMessageInfo, ricerca di riferimenti validata sulle istruzioni. Per gli ELF: pyelftools 0.33, Capstone 5.0.9 in modalità Thumb, tabelle di sezione, PIC PC-relative, RTTI, vtable, .dynsym ed esame di chiamanti/parser/writer. Una corrispondenza testuale isolata riceve al massimo grado D. Non tutte le librerie contenute negli APK sono state disassemblate; la ricerca nativa approfondita riguarda i due ELF indicati dall’utente.

Le cinque fonti GitHub sono state lette separatamente sul ramo alpha-0.5.0. Gli audit rappresentano passate differenti. Per le funzioni già implementate e la coda del callback prevale il sorgente 0.5.2 letto in questa analisi. Blob Git del sorgente: TimedProtocol.java `561dc04d05b8cf935f8cab1981b7d3fd141dece7`, TimedBridgeService.java `c39ed145252fde87c06d814432c735cb89c3a9d0`, TimedBridgeClient.java `6903e9ce45c11ec57b086589d306ba381accfdc8`, DeviceTools.java `e85bdc7dad9a7acee7980b0beba68d972132d4fb`. Non sono SHA-256 degli APK.

- Prove fisiche storiche e incidenti UI, blob `daa0289f1aa17f0c42fe2dbf3226c8e24c259d3a`. [Native bridge research](https://github.com/tommaso82/helios-ai/blob/alpha-0.5.0/docs/NATIVE-BRIDGE-RESEARCH.md)
- Ricostruzione timed precedente, blob `8d41f95ebb0078f225a8c7600df3205193dd9257`. [Audit timed](https://github.com/tommaso82/helios-ai/blob/alpha-0.5.0/docs/AUDIT-TIMED-NATIVE-2026-12-12.md)
- Inventario capacità e callback, blob `b24d5b77a349fe9bcca5c2c83b572a5cc5f88f27`. [Audit capacità](https://github.com/tommaso82/helios-ai/blob/alpha-0.5.0/docs/AUDIT-DEVICE-CAPABILITIES-2026-12-12.md)
- Versioni e identità dei package, blob `89039b7eee752ebc2aa682d0feae214c32fb9996`. [Inventario APK](https://github.com/tommaso82/helios-ai/blob/alpha-0.5.0/docs/VENDOR-APK-INVENTORY.md)
- Funzionalità candidate e limiti di release, blob `f27bb17aacb675aabc1835e5122e6be6a46b7ee0`. [Alpha 0.5.2 timed](https://github.com/tommaso82/helios-ai/blob/alpha-0.5.0/docs/ALPHA-0.5.2-TIMED.md)


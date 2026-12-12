# Piano di test e ripresa — Friday Alpha 0.1

Stato: piano storico 0.1; oggi usare il [checkpoint 0.3](SESSION-2026-12-12.md). Nessuna nuova build necessaria prima dei test. Non ripetere le prove native Probe già documentate senza un motivo. Usare densità stock240.

## 1. Installazione e rollback (per futuro)
Download artifact run48911994016, ZIP con friday-alpha-0.1.apk. ADB collegato.
```cmd
adb uninstall pl.mateusz.helios.probe
adb install friday-alpha-0.1.apk
adb shell am start -n pl.mateusz.helios.ai/pl.mateusz.helios.AlphaActivity
adb shell dumpsys package pl.mateusz.helios.ai | findstr /i "versionName versionCode"
```
Se firma incompatibile, disinstallare SOLO pl.mateusz.helios.ai e reinstallare (perdita prefs). Non serve rimuovere altri package. Per rollback premere Ferma, oppure adb shell am force-stop pl.mateusz.helios.ai, eventualmente uninstall di questo solo package. Stock HOME invariato.

## 2. Smoke test
Apri Friday Alpha → chiave Gemini → lascia modello default → Hey Friday → lascia checkbox Sveglie e timer sperimentali deselezionata → Avvia → concedi microfono. Dovrebbe tornare a HOME originale. Pronuncia Hey Friday, poi Ciao Friday, mi senti? Chiedi A quanto è impostato il volume? Segnala se si attiva, risponde, resta in ascolto e torna a wake. Non ripetere all'infinito se non funziona.
Diagnostica:
```cmd
adb logcat -d -s HeliosAlpha
adb logcat -b crash -d
adb shell ps -A | findstr /i "helios mediashell"
```
Se wake fallisce: apri Alpha, Parla ora (bypass wake). Se voce manuale funziona, confronta Nabu fallback: Ferma → seleziona Okay Nabu → Avvia. Guarda log wake RMS/frame/rate/decim e stato errori JNI. Non attribuire il problema a Gemini se non ha iniziato sessione. Se manuale non va, analizza API model/quota, connessione, mic permission/focus e audio; non loggare key/URI.
Se volume letto: chiedi un valore moderato (es. 30%), ascolta actual e verifica UI originale; ripristina valore iniziale. Alarm volume può arrotondare; non usare sweep o volume max. Verifica che il tool produca risposta e non solo promessa del modello.
## 3. Stabilità
Dopo smoke, verifica 3-5 conversazioni con quadrante stock, intervalli idle, chiusura automatica, assenza autoascolto, Ok Google separato, Ferma, nuovo Avvia. Test mute fisico in ambiente controllato; non dichiarare switch rispettato solo da isMicrophoneMute. Raccogli RSS/CPU se necessario con dumpsys meminfo e top; wake lock/potenza da verificare. Reboot: START_NOT_STICKY no autostart previsto; accesso ADB da ripristinare se serve.
## 4. Timed opt-in (solo se smoke OK e utente vuole proseguire)
Ferma → spunta Sveglie e timer sperimentali → Avvia → conferma avviso Abilita. Chiedi lista sveglie e timer. Se lista vuota attesa, verifica stock. Crea timer di prova con Ok Google (Friday non può crearlo). Hey Friday, quali timer ho? Pausa il timer di prova, riprendilo, cancella il timer di prova. Conferma readback stato1→2→1→assente e nessun crash. Non modificare timer reali. Creazione/disabilita sveglia di prova solo successivamente, non necessaria al primo smoke. Non usare una sveglia importante. Controlla crash buffer con timestamps precedenti (01:45/01:58 sono storici). Controlla che processo :timed non persista dopo unbind; se crash, Ferma e force-stop, lascia opt-in off. Il bridge temporaneo non è ancora una cura dimostrata.
## 5. Probe storico
Package pl.mateusz.helios.probe, v0.3.1. Diagnostica resetta report. Leggi eventi apre callback, Gestisci timer → selezione → Pausa/Riprendi/Elimina → Esegui → Leggi eventi. Gestisci sveglie → selezione → Disabilita/Abilita/Elimina/Snooze → Esegui. Stop suoneria separato; test non conclusivi. Report: adb shell run-as pl.mateusz.helios.probe cat files/probe.txt. Non tenere Probe attivo mentre testi Alpha. In caso di problemi adb shell am force-stop pl.mateusz.helios.probe. I vecchi APK sono negli artifact run storici o ricompilabili.
## 6. Prossima decisione
Prima raccogliere risultati Alpha. Se voice/wake ok, sistemare anomalie audio e callback; se non va, isolare con manuale e fallback, correggere una causa per volta. Non fare nuova APK a caso. Documentare esito preciso, timestamp, commit, versione, modalità, log sanitizzato, pass/fail. Release gate per timed: affidabilità stock con Friday attivo, callback contratto verificato. Funzioni mancanti vedi roadmap. Nessuna promessa di funzionalità non testate.

## Diagnostica corrente Audio Lab
Prima di cambiare preset Ferma; dopo Avvia aprire Orologio Google esplicitamente. Non premere Parla ora durante prova wake. Segnalare finestre di parlato. Raccogliere:
```cmd
adb shell pidof pl.mateusz.helios.ai
adb shell dumpsys audio | findstr /i "silenced:"
adb logcat -d -s HeliosAlpha | findstr /i "capture_started capture_policy rms Attivato microphone_started microphone_released"
adb logcat -b crash -d
```
Source7 entrambi false osservato, AEC presente e RMS in calo ma parlato non sincronizzato. 0.4 solo proposta. Ferma Friday prima di affidarsi alla sveglia originale. Ripristinare Ok Google ON se necessario.

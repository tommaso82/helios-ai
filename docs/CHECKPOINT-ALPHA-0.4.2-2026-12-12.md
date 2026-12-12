# Friday Alpha 0.4.2 — checkpoint fisico e ripartenza

12 dicembre 2026. Build verificata: b15087b5ed038d6ec48d338169258856574e3275, [run 48977049234](https://github.com/tommaso82/helios-ai/actions/runs/48977049234), APK versionCode 53, artifact 16618107180. Questo documento registra le prove riferite dall'utente, non nuove misure indipendenti. Nessuna modifica al codice o al firmware in questo commit.

## Configurazione e risultati fisici

- Installazione adb riuscita (prima uninstall DELETE_FAILED_INTERNAL_ERROR, primo install file non presente); non presumere un uninstall riuscito o preferenze necessariamente azzerate. Configurazione effettiva dai log: Native 48 kHz stereo PCM16, mix L/R, Hey Friday, cutoff 0.66 effettivo 0.65882355, sorgente wake 1 poi 7, effetti AUTO; Gemini source 7, gemini-3.1-flash-live-preview, Aoede.
- MIC 1, sessione 881: Android silenzia Friday alle 14:07:20.531; acquisizione continua a cadenza nominale ma nessuna inferenza; ritorno silenced=false 14:08:22.154, ready 14:08:25.299. Non interpretare dropped_samples in questo intervallo come overflow. Sessione 921 non silenziata: score 0.9345 alle 14:08:47 durante riarmo.
- Source 7: frequenza effettiva stabile intorno a 48000 frame/s, nessun flood rilevato né overflow nei log forniti; blocchi 3840 byte, nice -16, circa 100 frame modello/s e 33 inferenze/s. Sessione 1025 stabile oltre un minuto (14:11:39.836–14:12:44.667), quattro blocchi scartati in avvio, nessun incremento successivo nei monitor riportati, zero stale/overflow; p95 attesa tipicamente 0–3 ms in quella sessione. In altre sessioni spike p95 fino a 61 ms, max osservato 79 ms. Non è latenza hardware end-to-end: timestamp_updates=0, età PCM stimata. Correlazione L/R durante parlato circa 0.9–0.955, nessun clipping segnalato. Worker CPU in genere 110–155 ms per finestra di circa un secondo, non CPU totale.
- Coesistenza: alle 14:11:39 e successive sessioni 1073, 1137, 1153, 1217, 1265, entrambe le sessioni Google 9 (MIC) e Friday (7) risultano silenced=false; client AEC presente per Friday, stream_effects=[] negli snapshot. L'utente conferma esplicitamente che anche Ok Google risponde. Non certifica tutte le condizioni o configurazioni HAL.
- Otto hit automatici distinti, senza duplicati dei log. Un'attivazione manuale separata alle 14:08:30.930, una riproduzione.
 
| Ora hit | Score | Playback completati osservati |
|---|---:|---|
| 14:09:12.830 | 0.73137254 | 0, timeout |
| 14:10:32.552 | 0.6839216 | 3, poi timeout |
| 14:12:44.667 | 0.74 | 2 |
| 14:13:25.855 | 0.68470585 | 3 |
| 14:14:05.328 | 0.69960785 | 0, timeout |
| 14:15:18.569 | 0.67490196 | 3 |
| 14:16:06.506 | 0.687451 | 2 |
| 14:16:40.155 | 0.70117646 | almeno 4, log troncato |
 
Numero totale dei richiami pronunciati ignoto, score non probabilità calibrata. 6/8 sessioni con almeno una riproduzione, non tasso di successo wake. Non verificata udibilità di ogni playback.

## Difetti identificati e priorità

1. Riarmo: 100 inferenze sotto soglia istantanea (circa 3 s a stride 3, più eventuali punteggi sopra soglia). Punteggi fino a 0.9929 alle 14:14:57.969, con rearm_at_max=7; score 0.9875 alle 14:10:21 dopo discontinuità. In sessione 953 stale_blocks sale da 0 a 1 alle 14:10:15 e a 2 alle 14:10:20, con ritorno rearm_remaining rispettivamente a 92 e 96, epoch 2→3→4. Non tutti i mancati hit sono riarmi: 0.6153 alle 14:15:03 con rearm=0. Non abbassare la soglia indiscriminatamente. Misurare separatamente warm-up neurale, cooldown dopo hit, recupero da breve gap e ritorno Live.
2. Live: dopo hit, microfono aperto circa 0.4–0.5 s dopo; nessun segnale acustico di disponibilità attuale. Due timeout dopo release di 39040 campioni: 14:09:15.870→14:10:00.914 (45.044 s), 14:14:08.292→14:14:53.338 (45.046 s); anche sessione precedente 14:10:54.199→14:11:39.298 (45.099 s). Coerenti con timeout client, causa della mancata risposta non provata; possibile comando iniziato troppo presto o audio non utile. Il log test_error non espone il dettaglio: aggiungere diagnostica sicura senza chiavi/token, distinguere timeout da errore protocollo e assenza parlato. Mantenere separato il lavoro sul wake.
3. Prossimo reverse engineering: leggere [audit supplementare Google](AUDIT-GOOGLE-HOTWORD-STATE-2026-12-12.md), seguire chiamanti di 0x6c67d8, risolvere slot virtuale 0x14 e distinguere reset di buffer/feature/stato modello. Identificare contratto e clock del veto secondario 600000; non è cooldown generale dimostrato. Esaminare C++ microWakeWord e testare il minimo warm-up necessario, separando reset neurale da cooldown. Nessuna scelta di tempi finali già approvata. Valutare persistenza motore e acquisizione unica solo dopo verifica degli invarianti mute/epoch, playback half duplex e sicurezza del riarmo.
4. Preservare il profilo 48k stereo/source7/mix/AUTO e cutoff .66 come riferimento fisico; non modificare firmware stock né alterare la sessione Google. Provare controlli L/R, source1/6 o AEC solo isolando una variabile e con test confrontabili. Nessuna build 0.4.3 ancora prodotta.

## Materiale per ripartire

Specifiche originali: [Google APK](SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md), [vendor MT8167](SPEC-VENDOR-AUDIO-MT8167-FRIDAY-2026-12-12.md), [handover precedente](HANDOVER-AUDIO-2026-12-12.md), [implementazione 0.4.2](ALPHA-0.4.2.md). I binari originali e vendor-audio.zip sono allegati di lavoro privati, non inseriti nel repository. SHA libassistant.so e riferimenti ELF nell'audit. Le istruzioni dei documenti precedenti sono storico, questo checkpoint prevale sullo stato operativo.

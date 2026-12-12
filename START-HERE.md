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

# Friday / Helios AI — ripartire da qui

Aggiornato 12 dicembre 2026. Friday Alpha 0.1 compilata, APK pubblicato; il proprietario conferma installazione. Primo test fisico Alpha: conversazione, lettura/modifica volume e creazione sveglia riuscite secondo operatore. Hey Friday non si attiva; selettore HOME ricorrente; disabilitazione sveglia non conclusiva. Log ancora da acquisire. Vedi ultimo checkpoint in ALPHA-0.1 e PROJECT-HANDOVER.

## Ordine di lettura senza la chat originale
1. [Passaggio di consegne](docs/PROJECT-HANDOVER.md): obiettivo, decisioni, cronologia, branch, audio, sorgenti, rischi, roadmap.
2. [Accesso e inventario Lenovo](docs/HARDWARE-ACCESS.md): dispositivo, accesso ADB, recovery, APK originali.
3. [Ricerca Native Bridge](docs/NATIVE-BRIDGE-RESEARCH.md): servizi, transazioni, wire format, test fisici, crash. Le sezioni MVP di questa ricerca sono storiche.
4. [Alpha 0.1](docs/ALPHA-0.1.md): implementazione effettiva.
5. [Piano di test](docs/VALIDATION-PLAN.md): pulsanti, comandi, esiti attesi, diagnosi, prossimi passi.

## Risorse
- [Sorgenti Alpha immutabili](https://github.com/tommaso82/helios-ai/tree/0bae5a15c7d3151a08e8102c56e0387d6f62093b)
- [Build Alpha](https://github.com/tommaso82/helios-ai/actions/runs/48911994016)
- [APK (ZIP Actions)](https://github.com/tommaso82/helios-ai/actions/runs/48911994016/artifacts/16589320142)
- [Ricerca nativa](https://github.com/tommaso82/helios-ai/tree/native-bridge-probe)
- [Primo Gemini Live funzionante](https://github.com/tommaso82/helios-ai/tree/gemini-live)
- [Upstream](https://github.com/SychPL/helios)

## Regole
Firmware e HOME originali intatti. Gemini Live cloud è il modello interrogato da Friday; il bridge locale esegue azioni, non inoltra frasi al vecchio Assistant. Niente root richiesto per l'app, server aggiuntivi o HA. Preservare accesso ADB e mini launcher. Niente chiavi API, IP privati, token agent, APK proprietari o dump sensibili nel Git pubblico. Preferire poche build, test cumulativi con istruzioni precise. Non scrivere codice completo in chat salvo richiesta. Prima di dichiarare una funzione funzionante distinguere implementata, compilata, unit test, Binder accettato, readback e prova fisica. Aggiornare questi documenti ad ogni progresso.

## Operator confirmation — wake detector
Operator confirms Hey Friday activated from spoken wake word without pressing any button, initially working and subsequently failing. Therefore the community v2 model loads and performs at least one successful detection on the physical Lenovo. Reliability is not established. Prior RMS-zero evidence points to intermittent capture availability; Android arbitration/routing is suspected, not proven. Preserve Friday model and official author parameters until audio path is diagnosed. Next inspect dumpsys audio recording activity/silencing and compare foreground/background under controlled speech. Do not disable MediaShell. No application changes.

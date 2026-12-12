# Sottosistema audio vendor MT8167 e pipeline Friday — 2026-12-12

Questo documento continua [SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md](SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md), che analizza gli APK Google. Qui la catena viene seguita più in basso, nel firmware vendor:

`microfoni → kernel ALSA → HAL MediaTek (audio.primary.mt8167.so) → HIDL 5.0 → AudioFlinger → AudioRecord → riconoscitore`

Il lavoro precedente resta valido. Questo documento lo integra senza sostituirlo.

## 0. Legenda delle evidenze

| Sigla | Significato |
| :--- | :--- |
| **S** | Evidenza statica verificata: disassemblato, simboli ELF o XML letti direttamente |
| **R** | Evidenza runtime: dump `dumpsys` dal dispositivo o misure già documentate nel repository |
| **C** | Configurazione presente ma non necessariamente attiva |
| **I** | Ipotesi, coerente con le evidenze ma non dimostrata |
| **P** | Proposta implementativa |

## 1. Materiale analizzato

L'archivio `vendor-audio.zip` proviene dalla ROM originale `1.2.2_627_LenovoCD-24502F_ROW_2201050321`. Contiene 24 ELF32 ARMv7, 106 XML ben formati, 3 dump TXT e 1 file `.conf`. Nessun file è risultato corrotto. I binari e i dump **non** sono pubblicati in questo repository: qui sono riportati solo hash, simboli, indirizzi e valori di configurazione.

Strumenti usati, tutti portabili: `pyelftools 0.33`, `capstone 5.0.9`, `c++filt` (w64devkit) e `ripgrep`. È stato usato anche un piccolo disassemblatore ARM/Thumb che risolve gli stub `.plt` (indirizzamento PIC). La scansione dei riferimenti decodifica **tutti** i `BL`/`BLX` in modalità ARM e Thumb dentro `.text`, compresi quelli verso gli stub PLT.

> **Limite metodologico.** Le chiamate indirette (vtable, puntatori a funzione) non sono coperte dalla scansione. Per ogni affermazione "zero chiamanti" questo limite è indicato esplicitamente.

### 1.1 SHA-256

| File | Byte | SHA-256 |
| :--- | ---: | :--- |
| `audio.primary.mt8167.so` | 1 852 276 | `abdd27fb40edcbfcd26f503f3f7f0af3c35275a1b7a059f467dfafe5bb76ca55` |
| `libspeech_enh_lib.so` | 610 052 | `12a12fa638904f89fdc7f886416131ca4bcce41dbf5af600b002b5cfaf12e3d8` |
| `libwebrtc_audio_preprocessing.so` | 804 668 | `4df27cc471b24fede4edc9d7d9bf32d9461fa225546064f89b23daa001b9fd97` |
| `libaudiopreprocessing.so` | 24 664 | `4c90fb501683a9f5b1b144a4f8ece38976bd81852f0c4c3d23b224787153ef08` |
| `libaudiofmtconv.so` | 28 368 | `b0adfca8f00a71ffb27c0d4734d2e23c292ab033da74a3a57322356c656b03fd` |
| `libaudiocomponentengine_vendor.so` | 50 120 | `6044b55c3ada4c40b3d23c58cec03c83cfcd6b5a92871828ae1d9fd4577486f3` |
| `libaudiocustparam_vendor.so` | 49 120 | `c626eaf294afee50675786756da26bd53876ae9cf92c258edcc3ccfa11c62f80` |
| `libaudio_param_parser-vnd.so` | 166 980 | `9fb22ed95102b87e32741a7143afb02640292695d9f45bda2a94f6641ab5ba71` |
| `android.hardware.audio@5.0-impl-mediatek.so` | 184 140 | `1d834c01e77e874686cc97122c709b609216e1f44ae8a6f23df0e5331538ea93` |
| `android.hardware.audio.effect@5.0-impl.so` | 219 092 | `0cb7bcf05df73b932784d040f64cbc8db56eaaf628032f0f8e2b4c0cc93e29bd` |
| `audio_policy_configuration.xml` | 9 533 | `59296ce9e91936f4298e3e3e19d06263f8a6d796b6ccc4fcbf34955b1ba558ad` |
| `audio_effects.xml` | 5 965 | `7f39b29e3483084269a0116a619c1850bd733cfcbd7ad682eff0a3473a53a731` |
| `audio_device.xml` | 9 266 | `6c84b2964894bbc5f1c1667c86b80cc8a212efd53e25553b20305d67a1b2a3c2` |
| `mixer_paths.xml` | 3 613 | `c63719e35e5fc22265e2543f4ac3ff1d04b2a23435f88423f911b4fe7f9f6455` |
| `audio_param/AudioParamOptions.xml` | — | `b140ab40e6695b76ba9189451f0de32bacc9cb49cf60bf01c740c310d184de61` |
| `audio_param/MicInfo_AudioParam.xml` | — | `aaf8bfffac2dacaa47bd3b1a98319dfb2f39b4c2bcdde5a85144073c5091fb0c` |
| `audio_param/RecordDMNR_AudioParam.xml` | — | `0b1e029a1870128fe91dd308e53f66d1a4da8d9f671043e3fe76c692aebb114e` |
| `audio_param/RecordFIR_AudioParam.xml` | — | `10361423f15e911af628e04ad08a458595a78a49c86243d882e9996cf6781362` |
| `audio_param/RecordVol_AudioParam.xml` | — | `1f5f941c82c80146633546e75bffde5180085bc2a912edb9218faf6ea4c68830` |
| `audio_param/Record_AudioParam.xml` | — | `a3d7d4cf5cf763804fdd8ea849161588727688d549c29f159b5a80e4cfbb7640` |
| `audio_param/VOW_AudioParam.xml` | — | `3977640413847a19b3863aafa20dee7bc560c3fd0b66ec5c1f62fab6e751ae4d` |
| `audio_param/VoIPv2DMNR_AudioParam.xml` | — | `b9c5058b1ddc09d30a0d369dda09b4faccc2694119b1ce1ede5cb46f6a6e6aa3` |
| `audio_param/SpeechEchoRef_AudioParam.xml` | — | `3b94e94c26002f4ff435bdd6594ba0023f14ac615325aab071949c67b75cc864` |
| dump `audio-flinger-idle.txt` | 51 619 | `2ee083501314b9fbd39c8cdc40821cb68d46caf989dc2f3bf0a4128b5d0f5793` |
| dump `audio-policy-idle.txt` | 40 953 | `2503694ef461852a5c520d08e8fc4f6a210f0bba1198a2ec52b252c43aadb270` |
| dump `audio-idle.txt` | 27 645 | `666fe00635d7ae68a2a10e01f613744804687ae6f476d2c656d0323927ae447f` |

`audio.primary.mt8167.so` non è privo della tabella `.dynsym`: espone 3 267 simboli C++. Questo rende affidabili i nomi delle funzioni citati qui sotto. Tutti gli indirizzi sono VA del file ELF; il bit Thumb è rimosso.

## 2. Sintesi in dieci righe

1. **S** — Il HAL apre sempre ALSA a **48 000 Hz, 2 canali, S16_LE, periodo di 960 frame (20 ms)**, in `AudioALSACaptureDataProviderNormal::open()`.
2. **S** — Nel percorso microfono normale, `AudioALSACaptureDataClient::copyCaptureDataToClient` (`0x103190`) **copia soltanto** il ring buffer. SRC, remix dei canali, BesRecord/SPE e il preprocessing nativo sono compilati ma **mai chiamati** (zero call site diretti).
3. **S+R** — Ne segue che il HAL consegna sempre **PCM grezzo 48 kHz stereo**, qualunque formato abbia dichiarato ad AudioFlinger.
4. **S+R → I forte** — Lo **sample flood 6×** (96 000 campioni/s) si spiega esattamente così: 3× di frequenza (48k/16k) per 2× di canali. Accade quando AudioFlinger apre lo stream HAL direttamente a 16 kHz mono.
5. **R** — Google registra a **48 kHz stereo PCM16**, sorgente DEFAULT→MIC, senza effetti Android. In parallelo apre un secondo ingresso **ECHO_REFERENCE 48 kHz mono** dal bus `Loopback`.
6. **S** — `audio_effects.xml` dichiara soltanto l'**AEC**, e solo per `voice_communication`. NS e AGC esistono nella libreria ma non sono dichiarati.
7. **S** — Aggiungere l'AEC fa eseguire al HAL `standby()` e la riapertura dello stream condiviso. L'AEC software nel HAL **non riceve mai il riferimento d'eco**: `push_echo_reference` ha come unico chiamante una funzione che a sua volta non viene mai chiamata.
8. **S+C** — VOW MediaTek è presente nel codice ma **non è collegato** al percorso di cattura. Le opzioni del firmware lo lasciano disattivato.
9. **P** — Friday deve chiedere **48 000 Hz, CHANNEL_IN_STEREO, PCM_16BIT**, senza effetti. La decimazione 3:1 va fatta in app con un FIR fisso.
10. **P** — Le misure sul dispositivo ancora necessarie sono poche e mirate: vedi §9.

## 3. Catena ricostruita

```mermaid
flowchart TD
    MIC["DMIC x2 (AIF TX Mux = Digital MIC)"] --> ALSA["ALSA PCM capture 48k/2ch/S16, period 960"]
    ALSA --> PN["AudioALSACaptureDataProviderNormal"]
    PN --> DC["AudioALSACaptureDataClient (copia grezza, nessun SRC/remix/SPE)"]
    DC --> SI["AudioALSAStreamIn::read + ApplyVolume (solo mute)"]
    SI --> HIDL["android.hardware.audio@5.0 StreamIn"]
    HIDL --> AF["AudioFlinger RecordThread (resampler/downmix AF)"]
    AF --> AR["AudioRecord app"]
    LB["Bus Loopback (DL echo)"] --> PL["AudioALSACaptureDataProviderLoopback"]
    PL --> DCL["AudioALSACaptureDataClientLoopback (BesRecord/remix attivi)"]
    DCL --> AF2["AudioIn_3E ECHO_REFERENCE 48k/1ch"]
```

## 4. Livello ALSA e HAL

### 4.1 Formato di cattura fisso — **S**

`AudioALSACaptureDataProviderNormal::open()` (`0x113a58`–`0x114140`):

- canali da `persist.sys.audio.record.channels`, default `"2"` (`0x113c30`);
- frequenza da `persist.sys.audio.record.rate`, default `"48000"` (`0x113c3c`);
- latenza 20 ms (`0x113c94`) → `period_size = 960` frame;
- `PCM_FORMAT_S16_LE` (`0x113dec`);
- lettura da 3 840 byte per periodo → **192 000 B/s = 96 000 int16/s**.

> [!NOTE]
> Le due proprietà `persist.sys.audio.record.*` sono **C**: oggi non sappiamo se sul dispositivo hanno un valore. Se fossero vuote vale il default 48000/2. Va verificato con `getprop` (§9).

### 4.2 Il client di cattura non elabora — **S**

Il costruttore `AudioALSACaptureDataClient::AudioALSACaptureDataClient` (`0x100714`) prepara tutto il necessario per l'elaborazione:

- `SPELayer`;
- `ConfigBesRecordParams()`;
- `SPELayer::Start()`;
- `newMtkAudioSrc()` (`0x100e78`);
- `CheckChannelRemixOp()` (`0x100ea8`).

Però `copyCaptureDataToClient(RingBuf)` (`0x103190`–`0x103388`) esegue soltanto:

1. `RingBuf_copyFromRingBuf(&mProcessedDataBuf, &linearBuf, min(free, count))` (`0x103294`);
2. `alock_signal` / `alock_unlock`.

I numeri di riga presenti nelle asserzioni (`0x172` = 370, `0x29c` = 668 di `AudioALSACaptureDataClient.cpp`) indicano che il blocco originale di elaborazione è stato escluso dalla compilazione.

Risultato della scansione completa dei riferimenti (`BL`/`BLX` ARM e Thumb, PLT incluse):

| Funzione | Call site diretti |
| :--- | :--- |
| `AudioALSACaptureDataClient::BesRecordPreprocess` `0x105404` (e PLT) | **0** |
| `AudioALSACaptureDataClient::NativePreprocess` `0x105c74` | **0** |
| `AudioALSACaptureDataClient::ApplyChannelRemixWithRingBuf` `0x103f10` | **0** |
| `AudioALSACaptureDataClient::ApplyChannelRemix` (PLT `0x1b4b00`) | 1, solo da `ApplyChannelRemixWithRingBuf` (che è morta) |
| `AudioPreProcess::NativePreprocess` `0xe0da0` (e PLT `0x1b4b50`) | **0** |
| `AudioPreProcess::push_echo_reference` (PLT `0x1b3ae0`) | 1, solo `0xe0efc` dentro `AudioPreProcess::NativePreprocess` (che è morta) |
| `AudioPreProcess::WriteEchoRefData` (PLT `0x1b4ba0`) | 2: `0x1061a0` (`DataClient::copyEchoRefCaptureDataToClient`), `0x10d360` (`DataClientLoopback::…`) |
| `AudioALSACaptureDataClientLoopback::BesRecordPreprocess` (PLT `0x1b4c20`) | 2: `0x109c90`, `0x109fd4` (`Loopback::copyCaptureDataToClient`) |
| `AudioALSACaptureDataClientLoopback::ApplyChannelRemixWithRingBuf` (PLT `0x1b4c30`) | 1: `0x109e14` |

**I (limite):** questi metodi potrebbero in teoria essere raggiunti tramite vtable. Nel percorso normale, però, l'unico punto in cui verrebbero invocati è proprio `copyCaptureDataToClient`, che non li chiama.

`AudioALSAStreamIn::read()` → `AudioALSACaptureDataClient::read()` (`0x1033ec`–`0x1038a4`) copia linearmente da `mProcessedDataBuf` e chiama `ApplyVolume()` (`0x1039a8`). Questa funzione agisce **solo** sul mute: rampa oppure azzeramento quando il microfono è silenziato, guadagno unitario negli altri casi.

**I (motivo probabile):** `AudioParamOptions.xml` dichiara `MTK_DUAL_MIC_SUPPORT=no` e `MTK_AUDIO_NUMBER_OF_MIC=1`. Con questa configurazione `CheckChannelRemixOp` (`0x102d40`) sceglierebbe `op=1`, che copia il canale L sopra R. Disattivando l'intero blocco, l'OEM consegna a MediaShell i due DMIC grezzi, senza BesRecord.

### 4.3 Validazione del formato richiesto — **S**

`AudioALSAStreamIn::checkOpenStreamSampleRate()` (`0x15e4b8`–`0x15e6c8`) e `checkOpenStreamChannels()` (`0x15e430`) **accettano 16 000 Hz mono** in `AUDIO_MODE_NORMAL`, quando non è richiesto `AUDIO_INPUT_FLAG_FAST`. Il HAL quindi non rifiuta il formato e non chiede ad AudioFlinger di usarne un altro, anche se poi non converte i dati (§4.2).

### 4.4 HIDL 5.0

**I:** `android.hardware.audio@5.0-impl-mediatek.so` viene considerato un wrapper sottile sopra `audio_hw_device`/`audio_stream_in`, come nell'implementazione AOSP. Non è stato disassemblato in profondità. Nessun elemento finora suggerisce un resampling a questo livello.

## 5. Risposte alle dieci domande

### D1 — Profili e processori per sorgente

| Sorgente | Effetti AudioFlinger (`audio_effects.xml`) | Handler HAL | Guadagno (`RecordVol`, modo NORMAL) |
| :--- | :--- | :--- | :--- |
| DEFAULT (0) | nessuno (**S**) | Normal | `GAIN_MIC_NORMAL` → "Sound recording,Handset" `ul_gain=34` (**S**) |
| MIC (1) | nessuno (**S**) | Normal | come DEFAULT (**S**) |
| VOICE_RECOGNITION (6) | nessuno (**S**) | Normal | `GAIN_MIC_VOICE_RECOGNITION` → "VR,Handset" `ul_gain=20` (**S**) |
| VOICE_COMMUNICATION (7) | **AEC** `libaudiopreprocessing.so` (**S**) | Normal → **AEC handler** dopo `addAudioEffect` (**S**) | `GAIN_MIC_NORMAL`, `ul_gain=34` (**S**) |
| UNPROCESSED (9) | nessuno (**S**) | Normal | "Unprocessed" `ul_gain=2` (**S**) |

In tutte le righe con handler Normal il dato consegnato è la copia grezza descritta in §4.2. L'**AEC handler** apre anche `AudioALSACaptureDataProviderEchoRef` (`createCaptureHandler`, `0x16e270` → `0x16e38c`).

L'unica differenza reale fra le sorgenti 0, 1, 6 e 9 è il **guadagno**. Il suo effetto sui DMIC non è stato verificato (vedi D3).

### D2 — Gestione dei due canali

- **S** — ALSA cattura 2 canali e il percorso normale non applica alcun remix. Il canale R **non** viene sovrascritto con L, perché il remix non viene eseguito.
- **S** — `mixer_paths.xml` imposta all'avvio `AIF TX Mux = Digital MIC` (riga 8). Il path `builtin-mic`, applicato da `AudioALSAHardwareResourceManager::OpenBuiltInMicPath()` (`0x15cc24`) tramite `libaudioroute`, imposta `Left/Right PGA Mux = CH0`, cioè i mux analogici.
- **S** — `audio_device.xml` ha un solo utilizzatore, `AudioALSAVoiceWakeUpController` (`0x1666e0`). Non entra nella cattura normale.
- **S** — `getMicInfo()` (`0x0c3ab0`) legge `persist.vendor.rm.debug.phonemic` (default 0) e il profilo `amic_proj` di `MicInfo_AudioParam.xml`: template generico MediaTek per smartphone (`SPH1642HT5H_REV_B`, "bottom"/"back", −41 dBFS). `getActiveMicrophones()` (`0x160c30`) dichiara `CHANNEL_MAPPING_DIRECT` per tutti i canali. Quindi `AudioRecord.getActiveMicrophones()` **non** descrive la geometria reale della Lenovo.
- **R** — Google usa la maschera `0x0c` (stereo).
- **I** — Che L e R siano due DMIC fisici distinti, e non lo stesso segnale duplicato, va misurato: correlazione e differenza di livello (§9).

### D3 — Guadagni, filtri, NR e AEC

**Guadagni**
- **S** — La catena è `AudioMTKGainController` (`AudioVolumeFactory::CreateAudioVolumeController`, `0x13b6bc`) → `ApplyMicGain()` (`0x0ab5e4`–`0x0ab880`).
- **S** — `Volume_AudioParam.xml` definisce `mic_idx_range_max=45`, `ul_pga_gain_map` (0/6/12/18/24 dB a gradini), `ul_pga_gain_string = -6dB…+24dB`, `ul_hw_pga_max_idx=6` e i controlli `ul_pga_l_mixer_name="Audio_PGA1_Setting"` e `ul_pga_r_mixer_name="Audio_PGA2_Setting"`. Le stringhe `Audio_PGA1_Setting` sono presenti nel binario HAL.
- **C/I** — Il verso esatto della mappatura `ul_gain → indice PGA` non è stato chiuso senza ambiguità. Inoltre, con `AIF TX Mux = Digital MIC` (**S**), il PGA analogico potrebbe non agire affatto sui DMIC (**I**).
- **C** — `swagc_gain_map_dmic` suggerisce un AGC software previsto per i DMIC. Quel guadagno però verrebbe applicato da SPE/BesRecord, che è morto nel percorso normale (§4.2). Ne risulta che **sui DMIC la sorgente potrebbe non cambiare nulla**. Va misurato.

**Filtri e algoritmi**
- **C** — `RecordFIR`, `RecordDMNR`, `Record_AudioParam` e `VoIPv2DMNR` alimentano BesRecord/SPE (`libspeech_enh_lib.so`). Questo codice non viene eseguito nel percorso microfono normale. Inoltre `MTK_VOIP_ENHANCEMENT_SUPPORT=no` e `*_DMNR=no` in `AudioParamOptions.xml`.
- **S** — WebRTC AOSP in `libaudiopreprocessing.so` contiene i descrittori AGC (`0xc38`), AEC (`0xce4`) e NS (`0xd90`), tutti con `flags=0x203` (`PRE_PROC | DEVICE_IND`). In `audio_effects.xml` è registrato **solo l'AEC**. Di conseguenza `NoiseSuppressor.isAvailable()` e `AutomaticGainControl.isAvailable()` restituiscono `false`, mentre `AcousticEchoCanceler.isAvailable()` restituisce `true` (**I** sul valore runtime, **S** sulla configurazione).

### D4 — Cosa è automatico e cosa richiede privilegi

| Funzione | Come si attiva | Accesso |
| :--- | :--- | :--- |
| Cattura 48k/2ch grezza | sempre | pubblico (`RECORD_AUDIO`) |
| AEC WebRTC AudioFlinger | automatico con sorgente 7 | pubblico |
| AEC handler HAL + EchoRef provider | conseguenza dell'AEC (`addAudioEffect`) | pubblico, ma con effetti collaterali (D7) |
| `ECHO_REFERENCE` (1997) dal bus Loopback | esplicito | **privilegiato** (`CAPTURE_AUDIO_OUTPUT`) |
| BesRecord/DMNR/FIR MediaTek | — | non raggiungibile nel percorso normale |
| VOW | — | non collegato (D8) |
| Proprietà `persist.*` | `setprop` | shell/root, fuori ambito (firmware intatto) |

### D5 — 48 kHz stereo evita le anomalie?

**S + I forte:** sì. Con `48000/2/PCM16` il formato dichiarato dallo stream HAL coincide 1:1 con quello effettivamente consegnato dal provider. Questo vale sia quando Friday apre per primo l'ingresso `primary input`, sia quando si aggancia al `RecordThread` già aperto da Google (`AudioIn_2E`, **R**).

**R:** `audio_policy_configuration.xml` dichiara per `primary input` `maxOpenCount=1` (`audio-policy-idle.txt:175`).

### D6 — Spiegazione concreta dello sample flood

Caso con Google già attivo:
- **R** — Se `AudioIn_2E` (48000/2) è già aperto, la traccia 16k/1 di Friday si aggancia allo stesso thread (`audio-flinger-idle.txt:452-491`). AudioFlinger ricampiona e fa il downmix: Friday riceve 16 000 campioni/s (fattore 1 osservato).

Caso con Friday da solo:
- **S** — Se nessuno stream 48000/2 è aperto, AudioFlinger apre il HAL a 16000/1, formato che il HAL accetta (§4.3). AudioFlinger si aspetta 32 000 B/s.
- **S** — Il provider però produce 192 000 B/s e il client li copia così come sono (§4.2).

Conclusione:
- **I forte** — In questo secondo caso AudioFlinger interpreta come 16 kHz mono un flusso che è in realtà 48 kHz stereo interleaved. Il rapporto è esattamente 192 000 / 32 000 = **6**, e coincide con i 96 000 campioni/s misurati (`artifacts/wakeword-microphone-20260915.md`, `docs/SESSION-2026-12-12.md`).
- **I** — Corollario: in quello stato il segnale non è soltanto accelerato. È **corrotto**, perché L e R vengono letti come campioni successivi. Questo spiega perché la decimazione adattiva non può recuperare un audio pulito.
- La conferma runtime richiesta è in §9, punto 3.

### D7 — Echo Reference

- **R** — Google apre `AudioIn_3E`: `AUDIO_DEVICE_IN_BUS` "Loopback", 48000 Hz mono PCM16, `Source=1997` (`ECHO_REFERENCE`), 0 effect chain. La sua storia di potenza (`audio-flinger-idle.txt:517-556`) ricalca quella di `AudioOut_D` (righe 139-178).
- **S** — `createCaptureHandler` (`0x16e47c`–`0x16e4a4`) instrada `0x80100000` verso `AudioALSACaptureHandlerLoopback` → `DataProviderLoopback` + `DataClientLoopback`. Questo client, a differenza di quello normale, **esegue davvero** BesRecord e il remix (§4.2).
- **I** — Google esegue in userspace (`libassistant`) la cancellazione dell'eco e il veto dell'hotword durante la riproduzione, usando questo riferimento. Non usa l'AEC di Android.
- **S** — Nel percorso AEC del HAL (sorgente 7): `copyEchoRefCaptureDataToClient` scrive l'eco in `AudioPreProcess` (`WriteEchoRefData`, `0x1061a0`). Però `push_echo_reference` (che chiama `process_reverse`) è raggiungibile solo da `AudioPreProcess::NativePreprocess`, che ha **zero chiamanti**. Il riferimento viene accumulato e mai consumato da quel percorso.
- **I** — Resta da stabilire se AudioFlinger fornisca un reverse stream all'effetto AEC per altre vie. La configurazione AOSP 10 di riferimento non lo fa. Se è così, l'AEC sulla sorgente 7 lavora **senza riferimento**, quindi in modo inefficace o dannoso.
- **S** — `AudioALSAStreamIn::addAudioEffect()` (`0x160dc4`; ramo `0x160f14`–`0x160f74`) riconosce l'AEC, registra `"AECOn, need reopen the capture handle"`, chiama `standby()` e riapre lo stream come AEC handler. Poiché `primary input` è condiviso, l'interruzione colpisce anche la cattura di Google.
- **I** — Questa interruzione è collegabile ai `disc=65` e alla latenza negativa di `AudioIn_2E` nel dump.

### D8 — VOW MediaTek

- **S** — `AudioALSACaptureHandlerVOW` non viene creato da `AudioALSAStreamManager::createCaptureHandler` (`0x16de5c`). Il suo unico chiamante è `AudioALSAVoiceWakeUpController::setVoiceWakeUpDebugDumpEnable` (`0x167994`).
- **S** — Il codice apre `/dev/vow`, legge il controllo mixer `Audio_VOW_State` (`0x168a8c`) e la proprietà `persist.vendor.vow.vw_need_on` (`0x16b3f8`).
- **C** — `AudioParamOptions.xml` ha `MTK_VOICE_UNLOCK_SUPPORT=""`, `MTK_VOICE_UI_SUPPORT=""` e `SPH_PARAM_SV=no`. `VOW_AudioParam.xml` e `audio_device.xml` sono template generici.
- **R** — `dumpsys soundtrigger` è vuoto, `CastAssistantShlib::GetVoiceTriggerDevice()==0`, MediaShell usa la cattura software permanente (audit precedente).
- **Conclusione (S+C+R):** VOW è codice generico MediaTek, non integrato. Anche se `/dev/vow` esistesse, l'accesso richiederebbe privilegi di sistema, e l'architettura Android pubblica (SoundTrigger HAL) non lo espone. **Non è una strada percorribile per Friday con il firmware intatto.**

### D9 — Configurazione pubblica consigliata

Vedi §6.

### D10 — Misure residue

Vedi §9.

## 6. Specifica della nuova pipeline Friday — **P**

### 6.1 Acquisizione

| Parametro | Valore | Motivo |
| :--- | :--- | :--- |
| `sampleRateInHz` | **48000** | coincide con il provider HAL; rende impossibile il flood (D5/D6) |
| `channelConfig` | **CHANNEL_IN_STEREO** | coincide con la maschera `0x0c` usata da Google; conserva i due DMIC |
| `audioFormat` | **ENCODING_PCM_16BIT** | coincide con S16_LE ALSA e con Google (non float) |
| Lettura | **960 frame = 3 840 B** per `read()` bloccante | un periodo HAL da 20 ms |
| `bufferSizeInBytes` | ≥ **9 600 frame** (200 ms, 38 400 B) | uguale al `FrmCnt` della traccia Google |
| Effetti | **nessuno** | NS/AGC non disponibili; AEC dannoso (D7) |
| `AUDIO_INPUT_FLAG_FAST` | non richiesto | evita i rami alternativi di validazione |

### 6.2 Sorgente

- **Candidato principale: `MIC` (1).** È l'equivalente effettivo della sorgente DEFAULT di Google (`AudioIn_2E`). Non attiva l'AEC e quindi non fa eseguire `standby()` al HAL.
- **Candidato da confrontare in A/B: `VOICE_RECOGNITION` (6).** Stesso percorso HAL, ma tabella di guadagno "VR".
- **Da abbandonare per il wake permanente: `VOICE_COMMUNICATION` (7).** Inserisce l'AEC senza riferimento, interrompe lo stream condiviso con Google e produce latenze anomale.
- **Rischio aperto (I):** la concorrenza di Android 10 con la cattura permanente di MediaShell. Le osservazioni precedenti indicavano che la sorgente 7 sopravviveva meglio alla concorrenza. Prima di cambiare sorgente bisogna verificare che `MIC` o `VOICE_RECOGNITION` non vengano silenziate quando l'app è in background. Se lo fossero, servirà una soluzione di ciclo di vita (foreground service), non un'altra sorgente audio.

### 6.3 Elaborazione in app

1. **Controllo del ritmo, al posto della decimazione adattiva.** Bisogna confrontare i frame ricevuti con il clock monotono. Se lo scarto supera ±2 % su 5 s, lo stream non è nel formato atteso: va chiuso e riaperto, e l'evento va registrato. **Non** si deve tentare di correggerlo decimando.
2. **Canale.** Va scelto all'avvio, dopo la misura in §9:
   - media `(L+R)/2` se i due canali sono distinti e coerenti;
   - il canale migliore se uno dei due è più debole o rumoroso.
3. **Decimazione 48k → 16k fissa, fattore 3.** FIR passa-basso polifase con banda passante fino a ~7 kHz e attenuazione ≥ 60 dB sopra 8 kHz, applicato a blocchi da 960 frame (→ 320 campioni a 16 kHz).
4. **Coda bounded.** Al massimo ~1 s di arretrato. In caso di overflow si scartano i blocchi più vecchi, con un contatore. Questo chiude il difetto dei 6,3 s già dimostrato.
5. **Ingresso microWakeWord.** Frame a 16 kHz mono int16 nel formato atteso dal modello, senza AGC aggiuntivo finché non sarà misurato il livello effettivo (§9).

### 6.4 Eco durante la riproduzione

`ECHO_REFERENCE` è privilegiato e quindi non disponibile. Friday conosce però il proprio audio di uscita (Gemini Live). Proposta:

- durante la sua riproduzione Friday sospende il wake oppure alza la soglia (ducking della rilevazione);
- in una fase successiva, valutare un AEC userspace che usi come riferimento il PCM che Friday stessa riproduce.

Dato che `AudioIn_3E` di Google mostra la stessa storia di potenza di `AudioOut_D`, l'audio Friday attraversa lo stesso DL (**R**): un riferimento software allineato è quindi fattibile (**I**).

## 7. Cosa non è stato verificato

- Il verso della mappatura PGA e il suo effetto sui DMIC (D3).
- Il disassemblato completo del wrapper HIDL (§4.4).
- Le chiamate indirette (vtable) verso le funzioni "morte".
- Il reverse stream fornito da AudioFlinger all'effetto AEC.
- `libaudiofmtconv.so`: dall'ELF survey `audio.primary.mt8167.so` non la collega in `DT_NEEDED`. Il suo eventuale caricamento dinamico non è stato analizzato.
- `libspeech_enh_lib.so`: esporta gli algoritmi BesRecord/SPE. Nel percorso normale questi algoritmi non vengono eseguiti, per cui un'analisi interna non è necessaria per Friday.

## 8. Riproducibilità

Ambiente:

```text
venv portabile: pyelftools 0.33, capstone 5.0.9
c++filt: w64devkit
```

Metodo:

1. Caricare `.dynsym` e demangle.
2. Risolvere gli stub `.plt` tramite `.rel.plt`, compresi gli immediati ARM ruotati.
3. Decodificare tutti i `BL`/`BLX` Thumb (passo di 2 byte) e ARM (passo di 4 byte) in `.text`.
4. Confrontare il target con l'indirizzo del simbolo e con il suo stub PLT.

Indirizzi chiave in `audio.primary.mt8167.so`:

```text
AudioALSACaptureDataProviderNormal::open           0x113a58
AudioALSACaptureDataClient::AudioALSACaptureDataClient 0x100714
AudioALSACaptureDataClient::copyCaptureDataToClient 0x103190
AudioALSACaptureDataClient::read                   0x1033ec
AudioALSACaptureDataClient::ApplyVolume            0x1039a8
AudioALSACaptureDataClient::CheckChannelRemixOp    0x102d40
AudioALSACaptureDataClient::copyEchoRefCaptureDataToClient 0x105fac
AudioPreProcess::NativePreprocess                  0x0e0da0
AudioPreProcess::push_echo_reference               0x0e10d0
AudioALSAStreamIn::checkOpenStreamChannels         0x15e430
AudioALSAStreamIn::checkOpenStreamSampleRate       0x15e4b8
AudioALSAStreamIn::addAudioEffect                  0x160dc4
AudioALSAStreamManager::createCaptureHandler       0x16de5c
AudioALSAHardwareResourceManager::OpenBuiltInMicPath 0x15cc24
AudioMTKGainController::ApplyMicGain               0x0ab5e4
AudioALSAVoiceWakeUpController (ctor area)         0x1666cc
```

## 9. Misure sul dispositivo strettamente necessarie

Tutte le misure sono in sola lettura e non toccano il firmware.

1. **Proprietà:** `getprop persist.sys.audio.record.rate`, `getprop persist.sys.audio.record.channels`, `getprop persist.vendor.vow.vw_need_on`, `getprop persist.vendor.rm.debug.phonemic`.
2. **ALSA:** `cat /proc/asound/pcm` e `cat /proc/asound/cards`. Se `tinymix` è disponibile: `tinymix` completo, per confermare `AIF TX Mux`, i controlli `Audio_PGA1/2_Setting` e l'eventuale guadagno DMIC.
3. **Prova del flood (conferma D6):**
   - fermare temporaneamente la cattura di Google, oppure verificare che `AudioIn_2E` sia assente;
   - aprire in Friday 16000/1;
   - acquisire `dumpsys media.audio_flinger`: frequenza e canali del thread di input, frame count HAL;
   - contare i campioni/s;
   - ripetere con 48000/2.
4. **Canali:** registrare 10 s a 48000/2 con una voce a 1 m e calcolare RMS L/R, correlazione L↔R e ritardo di picco. Serve a stabilire se i DMIC sono due e distinti (D2).
5. **Sorgente e guadagno:** stessa frase registrata con le sorgenti 1, 6 e 9 a 48000/2. Se l'RMS è identico, il PGA non agisce sui DMIC (D3).
6. **Concorrenza:** sorgente 1 (e 6) a 48000/2 con Friday in background e MediaShell attivo. Verificare via `dumpsys audio` / `media.audio_policy` che la traccia non venga silenziata, e confrontare con la sorgente 7.
7. **VOW:** `ls -l /dev/vow` (presenza e permessi). Solo per chiudere la documentazione.

## 10. Rapporto con i documenti precedenti

- [SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md](SPEC-NATIVE-AUDIO-FRIDAY-2026-12-12.md): questo documento chiude la domanda aperta sul formato di Google. È **PCM16** (`AUDIO_FORMAT_PCM_16_BIT` in `audio-flinger-idle.txt`), non float.
- [WAKE-NATIVE-GOOGLE-AUDIT-2026-12-12.md](WAKE-NATIVE-GOOGLE-AUDIT-2026-12-12.md): il difetto della coda (100 896 campioni) resta separato e va corretto come indicato in §6.3, punto 4.
- Nessun binario, APK o dump è stato aggiunto al repository.

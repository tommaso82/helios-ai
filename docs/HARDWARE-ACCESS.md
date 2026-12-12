# Accesso e inventario Lenovo

Modello LenovoCD-24502F / Helios, MT8167 ARM32 armeabi-v7a, RAM1GB storage8GB, Android10/API29 kernel4.14.141+, 800×480, stock density240. Firmware osservato 1.2.2_627_LenovoCD-24502F_ROW_2201050321. Bootloader locked verified green. No dock disponibile. Preservare firmware e app stock.

## Accesso esistente
- Ultra Small Launcher package l.l (https://blakadder.com/assets/files/ultra-small-launcher.apk), Key Mapper io.github.sds100.keymapper doppio Volume Down, Simple Keyboard rkr.simplekeyboard.inputmethod. Non rimuovere.
- SmartClock2Tool v2.21.0 pl.mateusz.clockadbprobe, https://github.com/SychPL/smartclock2tool. Root temporaneo ottenuto; procedura automatica ADB/SSH inizialmente fallita. Diagnosi precedente: contesto kernel permissivo non equivale a visibilità Binder; runcon shell consentiva accesso ai servizi Android. Dopo reboot tool pronto, root off, token rinnovato. ADB funzionante. Per recupero root/ADB consultare tool upstream e note private del proprietario, non replicare exploit se accesso già attivo. I passaggi iniziali browser non sono stati conservati integralmente. Agent locale porta8555, token per sessione: mai pubblicare.
- ADB TCP5555, ro.adb.secure=0 osservato, non autenticato: rete fidata, nessun port forwarding. IP reale resta privato. Accesso ADB separato dai requisiti app.
- HeliosOTA è stock com.tonly.helios.ota (UID1000), non confondere con Friday. MeshProv ruolo preciso non verificato.

## Comandi Windows
Directory usata D:\Download\scrcpy-win64-v5.0.1\scrcpy-win64-v5.0.1. Sostituire IP_LENOVO con IP locale reale.
```cmd
adb connect IP_LENOVO:5555
adb devices
scrcpy
adb shell wm density
adb shell pm list packages -3
```
Densità120 usata temporaneamente; adb shell wm density reset ripristina stock240. Non cambiare durante test.
Mini launcher: adb shell monkey -p l.l -c android.intent.category.LAUNCHER 1
APK backup: adb shell pm path PACKAGE; adb pull PATH restituito.
Nessun clear-data/uninstall vendor.

## APK vendor osservati
| Package | Path | Versione |
|---|---|---|
| com.google.android.apps.mediashell | /product/priv-app/com.google.android.apps.mediashell/com.google.android.apps.mediashell.apk | 1.56.285116 |
| com.google.assistant.launcher | /product/app/com.google.assistant.launcher/com.google.assistant.launcher.apk | 11.51.6.416171605 |
| com.google.assistant.core | /product/priv-app/com.google.assistant.core/com.google.assistant.core.apk | 11.51.6.416171605 |
| com.google.assistant.oemapp | /product/priv-app/com.google.oem/com.google.oem.apk | 10 |
| com.google.assistant.display.android.updater | pm path | stock |
| com.tonly.helios.ota | pm path | stock |

Recuperare per analisi con adb pull e adb shell dumpsys package PACKAGE. Registrare SHA256. APK, dump completi, token e dati personali fuori dal Git pubblico. Analisi precedente riportava libassistant.so, libcast_shell_android.so, assistant.api.AlarmTimerService/MediaService/ClientAudioService, socket libassist_grpc.socket, assistant_to_cast_browser.socket, assistant_to_cast_utility.socket; local HTTP8008 rispondeva403, HTTPS8443 401: non aggirare auth. Non assumere che queste interfacce siano API pubbliche. Dettagli provati nei documenti Research. dumpsys soundtrigger vuoto, voiceinteraction mEnableService false, nessun soundtrigger HAL file osservato; non prova assenza DSP assoluta.
AudioFlinger: Google mic continuo 48k stereo, richieste app mono16k; AdaptiveDecimator Helios affronta sample flood. Google force-stop riparte automaticamente. Non disabilitare.

## Inventario verificato 12 dicembre
Vedi [VENDOR-APK-INVENTORY.md](VENDOR-APK-INVENTORY.md): APK riaperti, SHA-256, dimensioni, DEX, librerie, package dump. Il package updater compare nei dump come aggiornato, ma il suo APK non è uno dei quattro analizzati. Nessun binario proprietario pubblicato.

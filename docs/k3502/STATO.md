# Toque sul K3502: stato del lavoro

Dicembre 2026. Lavoro fatto su un Carbone K3502 vero, partendo da Toque (`Wuki60/MrCuisineVibeConnect`,
commit `1300e19`). Protocollo in [PROTOCOLLO.md](PROTOCOLLO.md), funzioni dell'app originale in
[FUNZIONALITA.md](FUNZIONALITA.md).

## Il robot

| Voce | Valore |
|---|---|
| Schermo | 7", 1024x600, Android 7.1 (SDK 25), SoC RK3128, 1 GB di RAM |
| Base | 1700 W, bilancia, velocita' 0-10, 37-120 °C nell'app (il manuale dice fino a 180) |
| Seriale | `/dev/ttyS1`, 9600 baud, leggibile e scrivibile da ogni app (`crw-rw-rw-`) |
| App originale | `com.kitchenidea.k31` ("Kitchen Idea"), launcher del robot, legata al cloud Tuya |
| Accesso | adb di rete sulla porta 5555, con root, senza password; nessuna porta USB raggiungibile |
| Root | `su` AOSP (`root:shell` 4750): funziona da adb, **non dalle app** |
| Audio | altoparlante via Android (SoundPool, MediaPlayer da un'app); nessun cicalino comandabile |
| Luci | nessun LED comandabile: il comando "luce del logo" della base non produce niente |

## Differenze rispetto ai robot di Toque

| Tema | Robot Lidl (Connect, Smart) | K3502 | Come e' stato risolto |
|---|---|---|---|
| Protocollo | una trama completa a ogni giro | comandi separati: parametri `08`, avvio `01 01 01`, reset `01 01 00`, battito `0E` | codec con stato: manda parametri e avvio solo quando cambiano, battito ogni secondo in marcia |
| Trame ricevute | lunghezza fissa | lunghezza variabile (stato, peso) | parser proprio |
| Peso | in ogni trama | solo con la bilancia aperta (`06 01 01`) | la bilancia si apre entrando nella sua pagina e si chiude uscendo, poi `01 01 00` come l'app originale |
| Frequenza dello stato | 5-10 al secondo | 1 al secondo | tempi di freschezza e di perdita del collegamento per robot |
| Temperatura | livelli di una tabella (37, 45, 50...) | gradi esatti | `Capabilities.exactCelsius`: 37-120 °C al grado, anche nelle ricette; le regole di sicurezza usano il livello appena sotto |
| Intensita' del calore | non esiste | 0-10, valore proposto in base alla temperatura | cursore "Intensita'" sotto le tre schede della cottura manuale |
| Velocita' | misurata (Connect) | non misurata | come il Smart: ritardo d'arresto fisso |
| Velocita' alte | 15 minuti | manuale: 8-10 al massimo 2 minuti | limite per robot |
| Errori | codici del Connect | byte d'errore = numero E del manuale (E01 coperchio...) | messaggio con codice e spiegazione |
| Turbo, senso inverso | si' | non esistono | nascosti |
| Accessori | lama, frusta | anche lama per impastare (max 3) e per soffriggere (max 2) | aggiunti con i loro limiti |
| Root | serve per la seriale e per fermare l'app originale | le app non hanno root | seriale aperta senza root; app originale disattivata da adb |
| adb | Toque lo spegne all'avvio | unico accesso al robot | non viene mai spento sul K3502 |

## Cosa e' stato aggiunto a Toque

Commit sul branch principale di questo repository, dal piu' vecchio:

| Commit | Cosa |
|---|---|
| `d0e6cb2` | supporto K3502: codec, parser, scheda robot, intensita', accessori, traduzione italiana |
| `5ae65a2` | fonte di ricette Tandoor, CA installate dall'utente (proposto a Toque: PR #178) |
| `281d234` | limite di 2 minuti per le velocita' 8-10, messaggi dei codici E |
| `6d70a9a` | ponte seriale senza root, adb di rete lasciato acceso |
| `11ebbb2` | controllo "Macchina reale" senza root quando la porta si apre senza |
| `5d55a12` | il ciclo macchina in arresto non apre piu' la seriale (proposto a Toque: PR #177) |
| `46fc15d` | bilancia aperta con la sua pagina, peso vecchio nascosto, file dei comandi nella cartella di Toque |
| `521d370` | temperature al grado |
| `69cbefd` | reset della base dopo la bilancia |
| `70e0f86`, `ec6c469` | schermata Wi-Fi, stato di adb letto senza root |
| `c8921ef` | server dell'ora nelle impostazioni, sincronizzazione dell'ora senza root |

La traduzione italiana e' proposta a Toque a parte (PR #176).

## Come e' stato provato

Per fasi, ognuna solo dopo la precedente:

1. **Studio** dell'app originale (decompilata) e registrazione delle trame dal suo log.
2. **Codec e test** sul PC, con le registrazioni vere (`core/src/test/resources/k3502`).
3. **Toque in sola lettura** sul robot: stato, coperchio, temperatura, firmware della base corretti, 0 trame
   non valide su circa 1000.
4. **Comandi a boccale vuoto**, uno alla volta: bilancia (1561 g su una bottiglia di 1561 g), velocita' a
   tempo, calore e stop, coperchio aperto in rotazione (la base si ferma, Toque mostra E01), limite delle
   velocita' alte. Poi le stesse prove ripetute dopo le correzioni.
5. **Toque schermata principale**, app originale disattivata, provato con piu' riavvii.

A boccale vuoto la temperatura supera l'obiettivo (43 °C impostati, 59 °C letti): lo fa anche l'app
originale, e' la regolazione della base.

## Installare

Serve un PC o un altro dispositivo sulla stessa rete del robot. Senza i comandi abilitati Toque resta in
sola lettura.

```
adb connect <ip-del-robot>:5555
adb install -r app-debug.apk
adb shell pm grant app.toque android.permission.ACCESS_COARSE_LOCATION
adb shell pm grant app.toque android.permission.WRITE_SECURE_SETTINGS
adb shell appops set app.toque SYSTEM_ALERT_WINDOW allow
# comandi alla base abilitati (senza questo file Toque legge soltanto)
adb shell "mkdir -p /sdcard/Android/data/app.toque/files && touch /sdcard/Android/data/app.toque/files/toque-k3502-comandi"
# Toque come schermata principale, app originale disattivata (reversibile)
adb shell pm disable-user com.kitchenidea.k31
adb shell su 0 cmd package set-home-activity app.toque/.ui.MainActivity
```

Se l'`adb` recente non si collega, [`tools/k3502/miniadb.py`](../../tools/k3502/miniadb.py) e
`minipush.py` fanno lo stesso con Python. adb del robot accetta **un solo client alla volta**: non aprire
due collegamenti insieme.

## Tornare all'app originale

```
adb shell pm enable com.kitchenidea.k31
adb shell su 0 cmd package set-home-activity com.kitchenidea.k31/com.kitchenidea.apk.ui.GuidActivity
adb shell am force-stop app.toque
adb shell pm disable-user app.toque
adb shell am start -n com.kitchenidea.k31/com.kitchenidea.apk.ui.GuidActivity
```

## Regole di sicurezza seguite

- Mai mandare alla base `FD` (aggiornamento firmware) ne' `06 01 02` (taratura della bilancia): i byte dei
  comandi sono fissi nel codice e coperti da test.
- Prime prove sempre a boccale vuoto, con una persona davanti al robot e la mano sull'interruttore.
- La base si ferma da sola se non riceve il battito per circa 10 secondi: un'app bloccata non lascia la
  lama accesa.

## Cosa manca

- I 18 programmi della base dell'app originale (stufare, risotto, zuppa...).
- Un importatore per le ricette dell'app originale (contenuto del fornitore: da leggere dal proprio robot,
  non redistribuibile).
- Durate oltre 99 minuti.
- Prove sui K3501 (Necchi, Extralink).
- Una schermata di cottura con un pulsante Stop molto piu' grande (in progettazione).

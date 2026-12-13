# Carbone K3502 - funzionalita' dell'interfaccia originale

Inventario di cio' che l'app di serie (`com.kitchenidea.k31` 0.3.39) offre, ricavato dalle schermate del robot
(11 dicembre 2026) e dal codice dell'APK. Serve come elenco dei requisiti per un'interfaccia sostitutiva e come
guida per le prossime registrazioni del protocollo. Il formato delle trame e' in [PROTOCOLLO.md](PROTOCOLLO.md).

Legenda dello stato del protocollo:
- **noto**: trama vista in una registrazione e decodificata;
- **nel codice**: la classe del comando esiste nell'app, ma la trama non e' ancora stata registrata;
- **ignoto**: non si sa ancora come l'app lo realizza.

## 1. Schermate e funzioni

| Area | Cosa offre | Comandi alla base | Stato |
|---|---|---|---|
| Modalita' manuale | tempo, velocita', temperatura, potenza (0-10), avvio, pausa, stop | `08` parametri, `01` avvio/pausa/stop | **noto** |
| Bilancia (schermata a parte) | peso in grammi, pulsante "Tarare", freccia indietro | `06 01 01` all'ingresso e a ogni "Tarare", `06 01 00` all'uscita; peso nella trama `09` | **noto** |
| Modalita' manuale | turbo | nessun pulsante; la velocita' arriva a 10 sullo schermo (byte `0B`) | assente nell'interfaccia |
| Funzioni di base (18 programmi) | vedi sezione 2 | trama `08` + avvio `01`, tempo contato dall'app | **noto** per "Mantenere in caldo" |
| Ricette in cloud | 1726 sullo schermo, 981 nel database del robot, solo inglese e spagnolo | passaggi = trame `08` con i valori della ricetta, tempo contato dall'app | **noto**: vedi sezione 6 |
| Le tue creazioni | ricette scritte a mano: titolo, ingredienti, porzioni, passaggi con parametri | come le ricette | **noto**: stesso database, tipo 3 |
| Cronologia | elenco delle cotture, datate 1970-01 perche' il robot non ha l'ora | nessuno | solo interfaccia |
| Preferiti | ricette segnate | nessuno | solo interfaccia |

## 1b. Impostazioni

| Voce | Cosa fa, probabilmente | Riguarda la base? |
|---|---|---|
| Lingua | lingua dell'interfaccia | no |
| Connessione wifi | scelta della rete Wi-Fi | no |
| Collega APP smart | abbinamento all'app Tuya per telefono (QR `m.smart321.com`) | no; inutile sulla rete isolata |
| Selezionato | voce dal nome tradotto male, contenuto non visto | da aprire |
| Tempo di sospensione | dopo quanto si spegne lo schermo | si': l'app manda `01 01 03` (sleep) e poi `01 01 04` (wake) |
| Luminosita' | luminosita' dello schermo | no |
| Unita' di temperatura | gradi C o F | no: la trama porta sempre i gradi C (40 C = `0x28`) |
| Informazioni sul dispositivo | versioni di app e firmware | i dati della base arrivano gia' nello stato (prodotto, versioni, tensione) |
| Ripristino configurazione iniziale | ritorno alle impostazioni di fabbrica | forse `CmdReset`; da non provare: cancellerebbe anche la configurazione Wi-Fi |

Per un'interfaccia sostitutiva servono davvero solo Wi-Fi (o nemmeno, se resta offline), luminosita' e
sospensione dello schermo, e la pagina informazioni.

## 2. Funzioni di base

Pulizia, stufare, frullato, mantenere in caldo, recupero freschezza, riscaldare, zuppa veloce, bollire,
tagliare, yogurt, soffriggere, risotto, mescolare, porridge, impastare, porridge di riso, cottura a vapore, zuppa.

Verificato su "Mantenere in caldo" (velocita' 0, 80 C, potenza 2, un'ora): la base non ha programmi propri.
L'app manda una sola trama `08` con i parametri del passaggio e l'avvio, poi conta il tempo da sola.
Un programma e' quindi una lista di passaggi (tempo, velocita', temperatura, potenza) gestita dall'app;
quelli con piu' passaggi mandano presumibilmente una nuova `08` a ogni passaggio (non ancora visto).

## 3. Comandi presenti nell'app

Classi in `com.kitchen.device.cmd`. La colonna "trama" distingue cio' che e' stato visto nella registrazione da cio' che e' ricavato dal codice. Tabella completa dei codici in [PROTOCOLLO.md](PROTOCOLLO.md).

| Classe | Funzione probabile | Trama |
|---|---|---|
| `CmdAllArgs` | tutti i parametri insieme | `08 06 00 00 00 VV TT PP` |
| `CmdStart` | avvio / ripresa | `01 01 01` |
| `CmdPause` | pausa | `01 01 02` |
| `CmdCookEnd` | fine cottura / stop | `01 01 00` (reset) |
| `CmdCancelCookEnd` | annulla fine cottura | - |
| `CmdSpeed`, `CmdTemp`, `CmdTime`, `CmdPower` | singolo parametro | dal codice: `03`, `04`, `02`, `05` |
| `CmdWeight`, `CmdWeightPeel`, `CmdWeightQuit` | bilancia: entra, tara, esci | dal codice: `06 01 01`, `06 01 01`, `06 01 00` |
| `CmdReserve` | partenza programmata | non presente nell'interfaccia: mai inviata |
| `CmdCalibration` | taratura (stati `DEMARCATE_1..3`) | dal codice: `06 01 02`, **non mandarla** |
| `CmdCancelError`, `CmdReset` | annulla errore, reset | dal codice: reset = `01 01 00` |
| `CmdSleep`, `CmdWake` | sospensione e risveglio della base | dal codice: `01 01 03`, `01 01 04` |
| `CmdUpdate` | aggiornamento firmware della base, `FD 04` | **mai mandarla** |
| (`McuDataHandler.pingPong`) | battito cardiaco, circa ogni secondo durante la cottura | `0E 01 01` |

## 4. Limiti di sicurezza applicati dall'app

Dal codice di `McuProtocol` (decodificato a mano dal bytecode, valori da confermare con le registrazioni).
Sono limiti dell'app, non della base: un'interfaccia sostitutiva deve riprodurli.

Temperatura massima in base alla velocita' (`changePowerReturnTemperatureBySpeed`, valore del byte VV):

| Velocita' (byte) | Temperatura massima |
|---|---|
| 0-1 | 180 C |
| 2-5 | 100 C |
| 6-11 | 60 C |

Potenza proposta in base alla temperatura (`changeTemperatureReturnPower`):

| Temperatura | Potenza |
|---|---|
| 37-39 C | 2 |
| 40-49 C | 4 |
| 50-59 C | 5 |
| 60-69 C | 6 |
| 70-79 C | 7 |
| 80-89 C | 8 |
| 90-180 C | 10 |

Nella registrazione la potenza era 2 a 40 C perche' impostata a mano: l'app propone un valore, l'utente lo cambia.

Altre regole note:
- lo stop a tempo scaduto lo manda l'app, la base non si ferma da sola;
- il byte velocita' va da 0 a 11 (0 ferma, 1 "L" lenta); con 1 sul display valeva 2, da chiarire;
- tempo massimo per velocita' (`changeSpeedReturnTime`): 12 ore fino alla 1, 60 minuti da 2 a 5, 5 minuti da 6 a 11;
- errore E11: boccale oltre 90 C con velocita' oltre 5; l'avvio viene rifiutato anche con tutti i parametri a zero.

## 5. Prossime registrazioni utili al protocollo

Con l'interfaccia originale, registrando `logcat -v time -s LogX:V`; boccale vuoto, oppure mezzo litro d'acqua
quando si scalda. L'adb recente del portatile non si collega all'adbd del robot (Android 7 scarta l'handshake
senza checksum): serve un client che calcoli il checksum ([miniadb.py](miniadb.py)), oppure un adb vecchio.

Fatte l'11/12/2026 (seconda registrazione), risultati in [PROTOCOLLO.md](PROTOCOLLO.md):

- velocita' fino a 10 sullo schermo, regola schermo = byte - 1;
- bilancia, formato del peso confermato con una bottiglia da 1564 g;
- "Mantenere in caldo": programma gestito dall'app;
- sopra 90 C la velocita' resta tra 0 e 4 (limite dell'interfaccia);
- coperchio aperto o boccale tolto: la base si ferma da sola (stato `05`, errori `01` e `02`);
- sospensione dello schermo: sleep `01 01 03` e wake `01 01 04`;
- partenza programmata: non presente;
- programma a piu' passaggi: una nuova `08` per passaggio, senza fermare ne' riavviare la base; reset a fine programma.
- avvio: nessuna sequenza di apertura, la base manda lo stato da sola; l'app non scrive nulla finche' l'utente non comanda.
- standby (11/12/2026): quando lo schermo si spegne Android va in sospensione profonda (processore e orologio fermi, Wi-Fi scollegata dall'access point); al risveglio l'app manda `01 01 04` e la Wi-Fi si ricollega in ~2 s. Niente Wake on LAN ne' risveglio via adb: la sospensione resta a "mai".
- battito cardiaco: senza battito la base si ferma da sola dopo 9-10 s con E19 (prova separata, `prova-battito.sh`).

Tutte le prove previste sono fatte.

## 6. Ricette (database dell'app)

Letto dal robot l'11 dicembre 2026, in sola lettura. Il database e le foto sono contenuto del fornitore:
**non sono in questo repository**, qui c'e' solo la descrizione della struttura.

- **Dove:** database Room `/data/data/com.kitchenidea.k31/databases/recipe.db`. In fabbrica l'app lo importa
  da `/sdcard/TlycImage/recipe.db`.
- **Foto:** `/sdcard/TlycImage`, 950 file, 235 MB (947 immagini e tre indici JSON). Le copertine ci sono tutte
  (939 su 939): il campo `imageUrl` punta a `images.tuyacn.com`, ma il nome del file e' lo stesso in locale.
- **Lingue:** solo inglese (728) e spagnolo (733), piu' una creazione dell'utente.

| Tabella | Righe | Contenuto |
|---|---|---|
| `RecipeEntity` | 981 | id, tipo (0 ricetta Tuya 959, 4 funzione di base 21, 3 creazione dell'utente 1), preferita, nome, categorie |
| `RecipeLangEntity` | 1462 | per lingua: nome, `recipeSimple` (riassunto JSON), `recipeDetail` (ricetta completa JSON) |
| `CategoryEntity` | 16 | 8 categorie in inglese e spagnolo |
| `CookedEntity`, `OpEntity` | 0 | cronologia e operazioni da mandare al cloud, vuote |

`recipeDetail` contiene `ingredientList` (testo libero, es. "500 ml water") e `stepList`. Ogni passaggio:

| Campo | Significato |
|---|---|
| `type` | 0 istruzione da leggere, 1 cottura (rari 2, 3, 5: non studiati) |
| `speed` | byte velocita' della trama `08` (velocita' sullo schermo + 1) |
| `temperature` | gradi C |
| `power` | potenza 0-10 |
| `time` | secondi |
| `desc` | testo del passaggio |
| `limitCondition` | limiti mostrati all'utente (velocita' 0-11, 0-180 C, potenza 0-10, tempo fino a 12 ore) |

Esempio, "Cauliflower with White Sauce": tritare a velocita' byte 9 per 30 s, poi bollire a 100 C potenza 10
per 900 s. Le funzioni di base (tipo 4) hanno il nome vuoto nel database: l'app lo prende altrove.

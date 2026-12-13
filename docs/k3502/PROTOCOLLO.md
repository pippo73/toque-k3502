# Robot da cucina Carbone K3502: protocollo tra app e base motore

Ricostruito l'11/12/2026 dall'app originale `com.kitchenidea.k31` (decompilata) e da una registrazione
del log mentre si usava il robot: `registrazione-programma-manuale.log` (modalita' manuale) e
`registrazione-prove-gruppo2.log` (velocita', bilancia, programma, limiti, coperchio, sospensione).
Token e chiavi Tuya redatti. Le trame registrate (solo i byte della seriale) sono in
[`core/src/test/resources/k3502`](../../core/src/test/resources/k3502), estratte con
[`tools/k3502/extract_frames.py`](../../tools/k3502/extract_frames.py); i log completi non sono pubblicati.

## Collegamento

- Porta seriale `/dev/ttyS1`, 9600 baud, 8N1. La apre solo l'app originale.
- L'app scrive nel log di sistema (tag `LogX`) ogni trama inviata (`onDataSent`) e ricevuta
  (`onDataReceived`), e la trama di stato gia' tradotta (`handleMcuData mcuData={...}`).

## Formato della trama

`A5 5A <cmd> <len> <dati: len byte> <checksum>`

Il checksum e' la somma di tutti i byte precedenti (intestazione compresa), modulo 256.

## Comandi dall'app alla base

Tabella completa ricavata dal codice (`IMcuControl.IFeatures` e `ILength`, costruttori in `McuUtil`).
"Visto" = la trama compare nella registrazione.

| Cmd | Len | Dati | Significato | Visto |
|---|---|---|---|---|
| `01` | 1 | `00` | reset: stop e fine programma (l'app lo usa come stop) | si' |
| `01` | 1 | `01` | avvio o ripresa | si' |
| `01` | 1 | `02` | pausa | si' |
| `01` | 1 | `03` | sospensione della base (sleep), all'uscita dalla sospensione dello schermo | si' |
| `01` | 1 | `04` | risveglio della base (wake), subito dopo lo sleep | si' |
| `02` | 3 | `hh mm ss` | solo tempo | no |
| `03` | 1 | `VV` | solo velocita' | no |
| `03` | 2 | `DD VV` | senso di rotazione e velocita' (`directionControl`) | no |
| `04` | 1 | `TT` | solo temperatura | no |
| `05` | 1 | `PP` | solo potenza | no |
| `06` | 1 | `00` / `01` / `02` | bilancia: esci / entra o tara / **taratura, non mandarla** | si' (`00`, `01`) |
| `08` | 6 | `hh mm ss VV TT PP` | tutti i parametri insieme; l'interfaccia manda sempre tempo `00 00 00` | si' |
| `0A` | 1 | `01` / `10` | apri / chiudi copertura antipolvere (non presente su questo modello?) | no |
| `0B` | 1 | `01` / `00` | apri / chiudi il blocco del coperchio | no |
| `0C` | 1 | `00` / `01` / `02` | luce del logo accesa / spenta / lampeggiante; **provato `02` il 12/12/2026: nessun effetto visibile e trama di stato invariata, il K3502 non ha una luce del logo** | no |
| `0D` | 1 | `0-7` | angolo del logo | no |
| `0E` | 1 | `01` | **battito cardiaco**: l'app lo manda a ogni trama di stato in cui la base e' nello stato 1 o 6. Se manca per circa 9-10 s la base si ferma con errore 19 (E19) | si' |
| `10` | 1 | `01` / `02` | modalita' sicura attiva / disattiva | no |
| `FD` | 4 | dimensione | **avvia l'aggiornamento del firmware della base: non mandarla mai** | no |

Velocita': il byte va da 0 a 11 (`ISpeed` = 0..11). **Velocita' sullo schermo = byte - 1**: lo schermo
mostra 1 con `02`, 3 con `04`, 10 con `0B` (verificato nella seconda registrazione, l'app logga entrambi).
La velocita' 0 sullo schermo ("Mantenere in caldo") arriva come byte `00`. Il byte `01` ("L" nel codice)
l'interfaccia manuale non lo usa.

Ogni comando parte **tre volte di seguito** nello stesso millisecondo (tre chiamate a `sendCmdToMcu`);
il battito invece una volta sola. In piu' l'app ripete parametri e avvio finche' lo stato della base
non corrisponde (`checkRunArgs`). Il battito arriva circa una volta al secondo per tutta la cottura,
nessuno in pausa.

## Stato dalla base all'app (una trama al secondo)

`A5 5A 07 11` + 17 byte + checksum:

| Byte | Campo | Esempio |
|---|---|---|
| 0 | stato: 0 fermo, 1 in funzione, 2 pausa, **5 fermata di sicurezza** (coperchio o boccale), 6 visto all'avvio (l'app lo tratta come "in funzione") | `01` |
| 1-3 | tempo trascorso h m s (la base conta in avanti) | `00 00 15` |
| 4 | velocita' impostata | `02` |
| 5 | temperatura impostata | `28` (40 °C) |
| 6 | potenza impostata | `02` |
| 7 | temperatura reale del boccale (crolla se il boccale viene tolto: sensore staccato) | `2F` (47 °C) |
| 8-9 | numero di prodotto | `0D AE` (3502) |
| 10 | versione fornitore | `0C` |
| 11 | versione | `03` |
| 12 | versione software | `28` |
| 13 | tensione | `78` (120) |
| 14 | boccale presente (0 anche con coperchio aperto) | `01` |
| 15 | boccale agganciato | `01` |

Byte 14 e 15 cambiano sempre insieme (verificato da Toque il 12/12/2026): con il coperchio aperto o con il boccale tolto valgono entrambi `00`. La base ha un solo interruttore di sicurezza e non distingue i due casi.
| 16 | errore: `01` coperchio aperto, `02` boccale tolto, `13` (19, E19) battito mancante; l'app ne aggiunge di suoi (vedi sotto) | `00` |

Il decodificatore (`decodeCommandByK30`) conferma la tabella byte per byte. Lo usa per le trame con
piu' di 10 byte di dati; quelle piu' corte sono il peso.

## Peso dalla base all'app

`A5 5A 09 04` + 4 byte + checksum (`decodeWeightByK25`, usata anche per il K30):

| Byte | Campo |
|---|---|
| 0 | boccale presente |
| 1 | segno: `00` positivo, `01` negativo |
| 2-3 | grammi |

- Verificato: una bottiglia da 1,5 l d'acqua da' `01 00 06 1C` = 1564 g; dopo la tara `01 00 00 00`;
  con il boccale tolto `00 01 03 E7` = -999, valore "fuori scala".
- Subito dopo la tara il peso oscilla di qualche decina di grammi anche sotto zero.
- Con la bilancia aperta la base manda il peso al posto dello stato, circa 10 volte al secondo.
- Dal codice: `ff ff 01`..`ff ff 03` sono i passi della taratura e `ff ff ff` / `ff ff fe` il suo esito.

## Errori generati dall'app

- **E11**: temperatura reale del boccale sopra 90 C con velocita' sopra 5 (`isHighTempAndSpeed`). L'app
  rifiuta anche l'avvio in questa condizione.
- L'app rifiuta l'avvio se velocita', temperatura e potenza sono tutte a zero.
- Controllo sulla tensione (tra 120 e 190 circa) e sulla temperatura oltre 90 C nel decodificatore:
  le condizioni esatte non sono chiare dal codice compilato.
- Interfaccia: con temperatura sopra 90 C la velocita' resta tra 0 e 4 sullo schermo (byte al massimo `05`)
  e compare "Quando la temperatura e' superiore a 90 gradi, la velocita' deve essere compresa tra 0 e 4".
  Verificato: a 100 C il + della velocita' rimanda sempre `05`. La base invece accetta quello che riceve.

## Limiti per velocita' (`McuProtocol`, dal codice)

| Velocita' (byte) | Temperatura massima | Tempo massimo |
|---|---|---|
| 0-1 | 180 C | 12 ore |
| 2-5 | 100 C | 60 minuti |
| 6-11 | 60 C | 5 minuti |

Nel comportamento reale conta soprattutto la regola dei 90 C qui sopra; la tabella non e' stata
verificata oltre. La potenza proposta in base alla temperatura e' in [FUNZIONALITA.md](FUNZIONALITA.md).

## Cose che contano per un'interfaccia alternativa

- **Il tempo lo gestisce l'app.** La base conta il tempo trascorso ma non ferma da sola il programma:
  alla fine e' l'app a mandare lo stop. Un'interfaccia che si blocca a meta' lascia la base accesa.
- Con boccale vuoto, 40 °C e potenza 2 la temperatura del boccale e' salita da 31 a 48 °C in un minuto.
- **Il battito cardiaco e' un controllo di presenza (verificato 11/12/2026).** Durante la cottura l'app manda
  `0E 01 01` circa una volta al secondo. Congelando l'app (SIGSTOP, nessuna trama inviata) la base ha
  continuato per circa 9-10 s, poi si e' fermata da sola: stato `05`, errore `13` (19), contatore del
  tempo fermo. Al risveglio l'app ha mandato la pausa e mostrato "E19 device_unknown_error". Prova in
  `prova-battito.sh`, seriale in `prova-battito-seriale.hex`, log in `prova-battito.log`.
  Conseguenze: un'interfaccia bloccata non lascia la base accesa piu' di ~10 s; un'interfaccia nuova
  deve mandare il battito ogni secondo, o la base si ferma con E19.
- **Quando l'app riparte** (per esempio dopo un `am force-stop`: e' il launcher, Android la riavvia in
  pochi millisecondi) manda subito `08` con tutti i parametri a zero, e la lama si ferma. La base pero'
  resta nello stato 1 a velocita' 0 finche' qualcuno non manda il reset.
- **Coperchio e boccale li protegge la base.** Aprendo il coperchio o togliendo il boccale la base passa
  da sola allo stato `05` con errore `01` o `02`, nella stessa trama in cui lo segnala; l'app poi manda
  pausa e, a coperchio richiuso, reset. Verificato il 11/12/2026.
- I limiti di temperatura e tempo per velocita' e l'errore E11 li applica l'app: un'interfaccia nuova
  deve rifarli.
- I programmi ("Mantenere in caldo") non stanno nella base: l'app manda una trama `08` (velocita' 0,
  80 C, potenza 2) e l'avvio, e conta da sola il tempo del programma (un'ora).
- **Avvio del robot (verificato 11/12/2026, spegnimento dall'interruttore).** Non c'e' nessuna sequenza
  di apertura: l'app apre `/dev/ttyS1` circa 25 s dopo l'accensione e la base manda da sola la trama di
  stato una volta al secondo, partendo dallo stato `00` con tutti i parametri a zero. Nei primi secondi
  l'app non manda nessuna trama: sei tentativi partono prima che la porta sia aperta e falliscono
  (`sendResult=false`), poi niente fino al primo comando dell'utente. Log in `registrazione-avvio.log`.
- **Configurazione dell'app** (`assets`, letta all'avvio): `mcuModel` k30, `maxTemp` 120, `noL` true
  (la velocita' "L" e' nascosta: spiega perche' sullo schermo velocita' = byte - 1), `ttys` `/dev/ttyTL`
  (il file non esiste: l'app usa comunque `/dev/ttyS1`), `apiType` tuya. Il limite reale di
  temperatura dell'interfaccia e' quindi 120 C, non i 180 C della tabella nel codice.
- **Programmi a piu' passaggi (verificato 11/12/2026, "Le tue creazioni", 3 passaggi da 30 s).** L'app
  manda `08` e l'avvio una sola volta all'inizio. A ogni cambio di passaggio manda solo una nuova `08`
  con i parametri del passaggio, senza fermare la base e senza un nuovo avvio: la base resta nello stato
  1 e azzera il suo contatore del tempo. Il battito continua senza interruzioni. A fine programma l'app
  manda il reset `01 01 00`. Il passaggio da uno all'altro e' automatico, senza conferme. Trame:
  `08 .. 03 00 00` (vel. 2), `08 .. 05 00 00` (vel. 4), `08 .. 02 28 02` (vel. 1, 40 C, potenza 2),
  poi `01 01 00`. Log in `registrazione-programma-passaggi.log`.
- Non verificati: turbo (nessun pulsante), rotazione inversa, partenza programmata (non presente
  nell'interfaccia).

Funzionalita' dell'interfaccia originale, limiti di sicurezza dell'app e piano delle prossime registrazioni: [FUNZIONALITA.md](FUNZIONALITA.md).

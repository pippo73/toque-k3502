# Toque K3502

A twin of **[Toque](https://github.com/Wuki60/MrCuisineVibeConnect)** for the OEM kitchen robot sold as
**K3502 / K3501**. All the credit for the app goes to Toque's author and contributors: its interface,
recipes, safety rules, phone companion and machine loop are theirs. This repository only adds what this
robot needs, and keeps it apart so that Toque stays focused on the robots it was made for.

*Versione italiana: [più sotto](#italiano).*

## The robot

A Chinese OEM cooking robot with a 7-inch touch screen running Android 7.1, a 1700 W base with a built-in
scale, and a stock app (`com.kitchenidea.k31`, "Kitchen Idea") tied to the Tuya cloud. It is sold under
several names. Those we found:

| Name | Market | Notes |
|---|---|---|
| Carbone K3502 | Italy | the robot this work was done on |
| Necchi Chef Genio K3501 | Italy | its user manual matches the K3502 (accessories, speeds, error codes) |
| Extralink Smart Life Cooking Robot ECR-K3501 (EX.35863) | Poland, EU (Amazon IT/ES, Estonia, Finland, Denmark) | "TermoMikser", Tuya app control |

Only the K3502 has been tested. The K3501 models very likely share the same base and protocol, but nobody
has checked yet: if you own one, an issue with what you see is welcome.

## What works

Tested on a real K3502, step by step, with an empty bowl first:

- manual cooking: time, speed 0-10, temperature to the degree from 37 to 120 °C, heat intensity 0-10,
  the accessories of the manual (whisk, kneading blade, sauté blade) with their speed limits;
- scale with tare, opened automatically on its page;
- the base's own safety: lid open (E01) and the other E-codes shown with an explanation; speeds 8-10
  limited to 2 minutes as the manual asks;
- Toque as the robot's home screen, the stock app disabled: **no more Tuya cloud**;
- recipes from Toque's sources, Mealie and **Tandoor**;
- Wi-Fi settings, time server and network ADB status from inside Toque (the robot has no other way back
  to its settings).

Not yet: the 18 built-in programs of the stock app, its 981 recipes (vendor content, not redistributed),
long programs over 99 minutes.

## Before you start: this robot is wide open

Out of the box the K3502 runs **ADB over the network on port 5555, with root and no password**, and the
stock app talks to the Tuya cloud. Anyone on the same network can take full control of it. Keep it on a
trusted or isolated network. This is also how Toque gets installed: there is no USB port to use.

## Documentation (Italian)

- [docs/k3502/STATO.md](docs/k3502/STATO.md): what was done, the differences from Toque, how to install
  and how to go back to the stock app.
- [docs/k3502/PROTOCOLLO.md](docs/k3502/PROTOCOLLO.md): the serial protocol between the screen and the base
  (`/dev/ttyS1`, 9600 baud), reverse-engineered from the stock app and real captures.
- [docs/k3502/FUNZIONALITA.md](docs/k3502/FUNZIONALITA.md): the stock app's screens and functions.
- [tools/k3502](tools/k3502): `miniadb.py` and `minipush.py` (a minimal ADB client, for when recent
  `adb` versions fail with this robot) and `extract_frames.py`.

Toque's own documentation is unchanged: [README.toque.md](README.toque.md).

## Relationship with Toque

Changes that are useful to every robot go back to Toque as pull requests:

- [#176](https://github.com/Wuki60/MrCuisineVibeConnect/pull/176) Italian translation
- [#177](https://github.com/Wuki60/MrCuisineVibeConnect/pull/177) machine loop: no serial link opened during shutdown
- [#178](https://github.com/Wuki60/MrCuisineVibeConnect/pull/178) Tandoor Recipes as a recipe source

The rest (K3502 codec and profile, rootless serial, Wi-Fi and time settings, per-degree temperatures)
lives here, ready to be proposed if Toque wants to support this robot.

## License

MIT, like Toque ([LICENSE](LICENSE)). No vendor recipes, images or app code are included.

---

## Italiano

**Toque K3502** è un gemello di [Toque](https://github.com/Wuki60/MrCuisineVibeConnect) per il robot da
cucina OEM venduto come **K3502 / K3501** (Carbone K3502, Necchi Chef Genio K3501, Extralink ECR-K3501).
Il merito dell'app è dell'autore di Toque e dei suoi contributori: qui c'è solo quello che serve a questo
robot.

Su un K3502 vero funzionano cottura manuale (temperature al grado, intensità, accessori), bilancia,
messaggi di errore della base, Toque come schermata principale senza più il cloud Tuya, ricette da Mealie e
Tandoor, Wi-Fi e ora dalle impostazioni.

Attenzione: di fabbrica il robot ha **adb di rete aperto, con root e senza password**. Va tenuto su una rete
fidata.

Tutta la documentazione tecnica è in italiano, in [docs/k3502](docs/k3502): si parte da
[STATO.md](docs/k3502/STATO.md).

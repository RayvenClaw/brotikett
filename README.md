# Brotikett

A free Android app for Brother P-touch (TZe tape) and QL (DK paper) label printers. No account, no ads, no tracking.
GPL-3.0-only.

| | | | |
|---|---|---|---|
| ![Labels](docs/home.png) | ![Editor](docs/editor.png) | ![Print](docs/print.png) | ![Printer](docs/printer.png) |

**How to use it** is in the [wiki](https://github.com/RayvenClaw/brotikett/wiki): connecting a printer, making labels, printing, backups, and what to do if something does not work.

**Tried on one real printer: the PT-P750W over Wi-Fi.** For the other models, what is sent has been checked against Brother's
command references and, byte for byte for some QL models, against [brother_ql](https://github.com/pklaus/brother_ql). See
*Printers* below.

Not made or endorsed by Brother Industries. Brother and P-touch are their trademarks.

## What it does

- Labels with text (six typefaces, several lines), QR codes, Data Matrix and eight kinds of barcode, pictures, symbols,
  frames and lines. Tap to choose, drag to move, pull the corner to size. Undo and redo.
- A preview in the dots the printer will print, in the colour of your tape.
- Places that fill themselves: `{date}`, `{time}`, `{date+14}`, `{date:dd.MM.yy}`, a counter `{n}`, and any column of a CSV
  file, one label for each line.
- Copies, half cut, chain printing, mirrored, fine resolution, black and red on QL-800 models.
- Labels are kept, searched and marked as favourites; backup into one zip file; share a label as a picture; a text or a
  picture shared from another app becomes a label.
- Printers over Bluetooth, USB cable and network (Wi-Fi or Ethernet). Bluetooth LE is tried where offered, see below.
- Android 10 or newer. Light and dark.

## Printers

Where what the app knows about a model comes from is shown in the app too. Only the PT-P750W is confirmed on hardware.

| From Brother's command reference | From a free driver | Only reports of users |
| --- | --- | --- |
| PT-E550W, P710BT, P750W, P900, P900W, P950NW, P910BT; QL-500, 550, 560, 570, 580N, 650TD, 700, 710W, 720NW, 800, 810W, 820NWB, 1050, 1060N, 1100, 1110NWB, 1115NWB | PT-D410, D450, D460BT, D600, D610BT, E310BT, E500, E560BT, H500, P700, 2430PC, 2730 | PT-P300BT, P320BT; QL-600 |

**Not supported:** TD, RJ, TJ, PJ, MW, VC-500W and TP printers; PT-9500PC, 9700PC, 9800PCN and 3600; PT-D800W, E800 and E850;
newer models such as PT-E510, E720BT, E920BT, P715eBT, N25BT and the QL-2000 and 4000 ranges.

**Bluetooth:** pair the printer in the phone's settings and use classic Bluetooth. The LE connection is built on the service
numbers alone and may well not work; how Brother's app frames its data over LE is not known.

If something does not print: *Printer → Share the record* gives what was sent and answered.

## Installing

Android 10 or newer. Get `brotikett-v….apk` from the [releases](https://github.com/RayvenClaw/brotikett/releases/latest), copy it to the phone and open it.

## Developing

Nothing but docker is needed; the first run builds the toolchain image and downloads the dependencies.

```sh
sh scripts/check.sh                                       # lint and all tests
sh scripts/new-signing-key.sh ~/brotikett-key             # once; keep a copy of it
KEY=~/brotikett-key sh scripts/build-apk.sh 1.2.0         # the signed APK
```

`sh scripts/run.sh ./gradlew :app:testDebugUnitTest -Pscreenshots=/src/build/shots` makes a picture of every page.

### Releasing

`git tag v1.2.3 && git push origin v1.2.3` is all. [`apk.yaml`](.github/workflows/apk.yaml) runs the checks, builds and signs `brotikett-v1.2.3.apk`, and attaches it to the release of the tag. The version comes from the tag.

It needs these secrets of the repository (*Settings, Secrets and variables, Actions*):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | `base64 -w0 ~/brotikett-key/brotikett.p12` |
| `ANDROID_KEYSTORE_PASSWORD` | `cat ~/brotikett-key/password` |

Without them, or with another key than that of the earlier releases, it stops before it builds. *Actions, apk, Run workflow* builds an APK without a release and without the key.

The pages of the wiki are in [`wiki/`](wiki), and [`wiki.yaml`](.github/workflows/wiki.yaml) publishes them when `main` changes.

## Responsible AI disclosure

Much of this repository was written with the help of AI coding tools. I properly tested it, to the best of my ability, with a Brother PT-P750W label printer. If
something looks wrong, please say so in an [issue](https://github.com/RayvenClaw/brotikett/issues).

## Licence

Copyright © 2026 RayvenClaw

Brotikett is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as
published by the Free Software Foundation, **version 3 only** (`GPL-3.0-only`), see [LICENSE](LICENSE). It comes without any
warranty.

What it is made with keeps its own licence: [docs/licences.md](docs/licences.md). The texts are in [licences/](licences) and
in the app under *Settings, About*. How the printers are spoken to: [docs/protocol.md](docs/protocol.md).

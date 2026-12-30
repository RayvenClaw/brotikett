| Folder | What is in it |
|---|---|
| `core/` | Plain Kotlin, no Android: printer models, tapes, the raster encoder, the status, the label model, fills, CSV |
| `app/…/data/` | Saved labels and settings, backups |
| `app/…/render/` | A label turned into dots; symbols |
| `app/…/link/` | Bluetooth, BLE, USB, network, SNMP, and the print conversation |
| `app/…/ui/` | The pages; `Theme.kt` and `Parts.kt` are the look, `Moves.kt` and `Fingers.kt` how it moves, as in [noteket](https://github.com/RayvenClaw/noteket) |

How the printers are spoken to, and where that knowledge comes from: [`docs/protocol.md`](https://github.com/RayvenClaw/brotikett/blob/main/docs/protocol.md).

## What must stay true

* A saved label is also the backup format: a new field needs a default, and defaults never change.
* A new printer model says honestly in `print/Model.kt` where its data comes from.
* A new dependency, icon, font or copied file has its licence checked and listed in [`docs/licences.md`](https://github.com/RayvenClaw/brotikett/blob/main/docs/licences.md) and in the app.
* No code, font or picture of Brother's in the repository.

# Brotikett

Android app for Brother P-touch and QL label printers, GPL-3.0-only (ptouch-print, which informed the model table, is v3 only).
A new dependency, icon, font or copied file needs its licence checked and listed in docs/licences.md and the app. Kotlin, Compose (foundation only, no Material).

- `core/` plain Kotlin: printer models, tapes, raster encoder, status, label model. No Android.
- `app/` `data/` storage, `render/` label to dots, `link/` connections and the print conversation, `ui/` screens.
- The look follows noteket (`ui/Theme.kt`, `Parts.kt`, `Moves.kt`, `Fingers.kt`, `Icons.kt` come from there).
- Everything runs in Docker: `sh scripts/check.sh` before a commit.
- Saved label JSON is also the backup format: new fields need defaults, defaults never change.
- Verified on hardware: PT-P750W over Wi-Fi only. A new model needs its `Source` set honestly in `print/Model.kt`.
- No Brother code, fonts or pictures in the repository; their names only to say what the app works with.
- In `ui/`, `Label` is both the data class and a text component: where the class is imported, write words with `Text`.
- How the app is used is described in `wiki/`, published by `.github/workflows/wiki.yaml`: keep it true when a page or a model changes.
- A release is a `v*` tag (`.github/workflows/apk.yaml`).

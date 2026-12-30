Nothing but docker is needed. The first run builds the toolchain image and downloads the dependencies.

```sh
git clone https://github.com/RayvenClaw/brotikett.git
cd brotikett
sh scripts/check.sh
```

| Command | What it does |
|---|---|
| `sh scripts/check.sh` | Lint and all tests. It must pass before a commit |
| `sh scripts/run.sh ./gradlew :app:testDebugUnitTest -Pscreenshots=/src/build/shots` | Pictures of every page |
| `sh scripts/run.sh ./gradlew …` | Anything else of Gradle in the toolchain image |
| `sh scripts/new-signing-key.sh ~/brotikett-key` | Makes a signing key, once. Keep a copy of it |
| `KEY=~/brotikett-key sh scripts/build-apk.sh 1.2.0` | The signed APK |

A build signed with your own key cannot be installed over a release, because Android wants the same key. Write a backup, and remove the release first.

## Tests

`core/src/test` checks the encoder, the labels and the fills; some QL jobs are compared with what [brother_ql](https://github.com/pklaus/brother_ql) writes for the same picture. `app/src/test` runs without a phone, with Robolectric: the library, the print conversation with made-up printers, drawing, and the pages.

No test needs a printer. That also means that a test passing says nothing about a printer nobody has tried.

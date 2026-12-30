# Licences

Brotikett is `GPL-3.0-only`. "Only", not "or later": [ptouch-print](https://git.familie-radermacher.ch/linux/ptouch-print.git),
whose knowledge about several models went into this app, is published under version 3 alone.

Checked in December 2026 for version 1.1.0. This is a developer's check, not legal advice.

## In the app

| What | Licence | Text |
| --- | --- | --- |
| Jetpack Compose, other AndroidX libraries (also their native `libandroidx.graphics.path.so`) | Apache-2.0 | `licences/apache-2.0.txt` |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization, JetBrains annotations | Apache-2.0 | `licences/apache-2.0.txt`, `licences/kotlin.txt` |
| Inside Kotlin: ThreeTenBp | BSD-3-Clause | `licences/threetenbp.txt` |
| Inside Kotlin: parts of Boost | BSL-1.0 | `licences/boost.txt` |
| ZXing core | Apache-2.0 | `licences/apache-2.0.txt`, `licences/zxing-notice.txt` |
| Guava `listenablefuture`, JSpecify | Apache-2.0 | `licences/apache-2.0.txt` |
| Some icons, from Lucide (and Feather through it) | ISC, MIT | `licences/lucide.txt` |

All of these may be combined with GPL version 3.

- **Fonts:** none are shipped. The app uses the typefaces of the phone.
- **Pictures:** none are shipped. The launcher icon and the symbols are drawn for this app.
- **UI code** shared with [noteket](https://github.com/RayvenClaw/noteket) is by the same author.

## In the source, not in the app

- Gradle wrapper (`gradlew`, `gradle-wrapper.jar`): Apache-2.0.
- Test fixtures in `core/src/test/resources`: output of [brother_ql](https://github.com/pklaus/brother_ql) (GPL-3.0) for a
  pattern made by `scripts/brother-ql-fixtures.py`.

## Only for building and testing

Not part of the app and not in this repository; they are downloaded by the build.

- JUnit 4 is under the Eclipse Public License 1.0, which is not compatible with the GPL. It only runs the tests and is never
  distributed with the app. Do not put a build of the tests together with JUnit up for download.
- Robolectric (MIT), Roborazzi and AndroidX Test (Apache-2.0).
- Gradle, the Android Gradle plugin and the Kotlin compiler (Apache-2.0), and the Android SDK under Google's own terms.

## Brother

- No code, pictures, fonts or texts from Brother or from Brother iPrint&Label are used.
- Commands and tape and paper sizes follow Brother's published command references and the free drivers above.
- The Bluetooth LE service numbers were read out of Brother's app, so that the printers can be spoken to.
- "Brother", "P-touch" and "TZe" are Brother's trademarks, used only to say what the app works with.

## Passing the app on

Whoever gets the APK must also be able to get the source of that very version (GPL section 6), for example from a public
repository with a tag for each release, or a source archive next to the APK.

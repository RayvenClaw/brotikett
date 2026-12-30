All versions are on the [releases page](https://github.com/RayvenClaw/brotikett/releases). The [newest one](https://github.com/RayvenClaw/brotikett/releases/latest) is usually the right one.

You need Android 10 or newer.

1. Download `brotikett-v….apk` from the newest release, on the phone or on a computer from which you copy it over.
2. Open the file on the phone. Android asks once whether the app you opened it with may install apps.
3. Open Brotikett.

## Updating

Install the newer APK over the old one. Your labels stay. Android accepts an update only if it is signed with the same key as the app that is there, and all releases are.

## Checking a download

Next to each file is one that ends in `.sha256`. With both in the same folder:

```sh
sha256sum -c brotikett-v1.2.0.apk.sha256
```

An APK can also be checked for who signed it. `apksigner verify --print-certs` must show this SHA-256 digest:

```
64d0611c8385f457ac1386d6d631444c35dfbb9d6110e686f4ba864aabb8dcc2
```

Next: [Connecting a printer](Connecting-a-printer)

#!/bin/sh
# Looks at a finished APK, because that is what counts: signed, and with no permission that nobody asked for.
# Runs in the toolchain image:  sh scripts/run.sh sh scripts/verify-apk.sh FILE.apk
set -eu
apk=${1:?usage: verify-apk.sh FILE.apk}
apksigner verify --min-sdk-version 29 "$apk"
permissions=$(aapt2 dump permissions "$apk" | sed -n "s/^uses-permission: name='\([^']*\)'.*/\1/p")
printf '%s\n' "$permissions" | sed 's/^/  /'
unwanted=$(printf '%s\n' "$permissions" | grep -vE '^android\.permission\.(BLUETOOTH|BLUETOOTH_ADMIN|BLUETOOTH_CONNECT|BLUETOOTH_SCAN|ACCESS_FINE_LOCATION|ACCESS_COARSE_LOCATION|INTERNET|ACCESS_LOCAL_NETWORK)$|^at\.linuxio\.brotikett\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION$' || true)
[ -z "$unwanted" ] || { printf 'this APK asks for more than it should:\n%s\n' "$unwanted" >&2; exit 1; }

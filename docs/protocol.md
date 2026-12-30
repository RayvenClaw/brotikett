# Where the knowledge of the printers comes from

The app was written to work with printers their owners already have. No code, picture, font or other asset of Brother's app
or documents is part of it.

| Source | Used for |
| --- | --- |
| Brother's Raster Command References (PT-E550W/P750W/P710BT, PT-P900, QL series, QL-800, QL-1100) | Commands, status bytes, pins and margins of every tape and label. Not copied into this repository; Brother offers them for download. |
| [ptouch-print](https://dominic.familie-radermacher.ch/projekte/ptouch-print/) (GPL-3.0-only) | P-touch models without a public reference, and the order of commands the newer ones want |
| [brother_ql](https://github.com/pklaus/brother_ql) (GPL-3.0-or-later) | QL label sizes; its output is what the tests compare against |
| Brother iPrint&Label 5.4.1 for Android, decompiled | The Bluetooth LE service and characteristic numbers, nothing else |

The APK that was looked at was the base part of a split app without its native libraries, so how that app turns pictures into
printer data could not be read from it, and was not needed.

## In short

A job is: zeros to wake the printer, `ESC @`, then per page `ESC i a 1` (raster mode), `ESC i z` (tape or label and number of
lines), `ESC i M` / `ESC i A` / `ESC i K` (cutting), `ESC i d` (margin), `M 2` (PackBits), one `G` (P-touch) or `g` (QL) line
per column of dots, and `0x0C` between pages or `0x1A` after the last. `ESC i S` asks for the 32 byte status.

A raster line holds one bit per pin of the print head; the label's top row is the first pin after the margin of that tape.
The code is in `core/src/main/kotlin/at/linuxio/brotikett/print/`.

## In a network

Port 9100 takes print data and answers nothing. So the whole job goes over one connection, which is then closed, and the
status is read with SNMP version 1 (community `public`) at `1.3.6.1.4.1.2435.3.3.9.1.6.1.0`: the same 32 bytes as above,
with byte 19 being 1 while it prints. The PT-P750W reports a communication error for a moment every few seconds; an error
counts only if it is still there on asking again. This behaviour of the PT-P750W was taken from the notes of
[ptlabel](https://github.com/shaag7967/ptlabel) (MIT); no code of it is used.

## Test fixtures

`core/src/test/resources/*.bin.gz` are written by brother_ql (`scripts/brother-ql-fixtures.py`).

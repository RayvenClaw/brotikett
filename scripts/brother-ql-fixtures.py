#!/usr/bin/env python3
"""Writes what the free driver brother_ql (GPL-3.0, https://github.com/pklaus/brother_ql) sends for a test picture, so
that CompareTest can hold it against what Brotikett sends. Run it again only if the picture or the list changes:

    docker run --rm -v "$PWD:/src" -w /src python:3.10-slim sh -c \
        'apt-get -qq update && apt-get -qq install -y git >/dev/null \
         && pip -q install "git+https://github.com/pklaus/brother_ql" "Pillow<10" && python3 scripts/brother-ql-fixtures.py'
"""
import gzip

from PIL import Image
from brother_ql.conversion import convert
from brother_ql.raster import BrotherQLRaster

# model, brother_ql's label, our medium, dots across, dots along
CASES = [
    ("QL-820NWB", "62", "dk-62", 696, 200),
    ("QL-820NWB", "62x29", "dk-62x29", 696, 271),
    ("QL-700", "29x90", "dk-29x90", 306, 991),
    ("QL-570", "12", "dk-12", 106, 160),
    ("QL-810W", "d24", "dk-d24", 236, 236),
    ("QL-800", "17x54", "dk-17x54", 165, 566),
    ("QL-1100", "102", "dk-102", 1164, 320),
    ("QL-1100", "62", "dk-62", 696, 320),
    ("QL-1060N", "102x152", "dk-102x152", 1164, 1660),
]


def on(x, y):
    return (x * 31 + y * 17) % 23 == 0 or (y < 3 and x < 9)


for model, label, media, across, along in CASES:
    # brother_ql takes the label upright: its first row is our first column along the tape
    image = Image.new("L", (across, along), 255)
    for x in range(along):
        for y in range(across):
            if on(x, y):
                image.putpixel((across - 1 - y, x), 0)
    raster = BrotherQLRaster(model)
    raster.exception_on_warning = False
    data = convert(raster, [image], label, rotate=0, cut=True, compress=False)
    with gzip.GzipFile(f"core/src/test/resources/{model}_{media}.bin.gz", "wb", mtime=0) as out:
        out.write(data)
    print(model, media, len(data))

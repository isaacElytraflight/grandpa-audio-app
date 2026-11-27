#!/usr/bin/env python3
"""Repack eBible.org's public-domain ASV "readaloud" text into app/src/main/assets/asv_text.zip.

Source: https://ebible.org/Scriptures/eng-asv_readaloud.zip (ASV 1901, Public Domain).
Output entries are named "<bookIndex>_<chapter>.txt" (bookIndex 0 = Genesis), used only
by the optional text-to-speech fallback. Validates 66 books and chapter counts.
"""
import io, os, re, sys, urllib.request, zipfile
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build_index import BOOKS

SRC = "https://ebible.org/Scriptures/eng-asv_readaloud.zip"
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "asv_text.zip")

data = urllib.request.urlopen(urllib.request.Request(SRC, headers={"User-Agent": "curl/8"})).read()
zin = zipfile.ZipFile(io.BytesIO(data))
pat = re.compile(r"^eng-asv_(\d{3})_([0-9A-Z]{3})_(\d+)_read\.txt$")
entries = {}
for n in zin.namelist():
    m = pat.match(n)
    if m and m.group(2) != "000":
        entries.setdefault((int(m.group(1)), m.group(2)), {})[int(m.group(3))] = n
books = sorted(entries)
if len(books) != 66: sys.exit(f"expected 66 books, got {len(books)}")
with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as zout:
    for i, key in enumerate(books):
        chs = entries[key]
        name, count = BOOKS[i]
        if sorted(chs) != list(range(1, count + 1)):
            sys.exit(f"{key} chapter mismatch vs {name} ({count})")
        for c, src in chs.items():
            zout.writestr(f"{i}_{c}.txt", zin.read(src))
print("wrote", os.path.normpath(OUT), os.path.getsize(OUT), "bytes")

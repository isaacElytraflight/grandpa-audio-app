#!/usr/bin/env python3
"""Pack the prepared chapter text into app/src/main/assets/egw_text.zip (phone-voice fallback) and write works.json
(the book/chapter list that tools/build_index.py turns into library.json).  Run after prep_*.py."""
import json, os, sys, zipfile
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from prep_common import ROOT

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "..", "app", "src", "main", "assets")
# app order: the Spirit of Prophecy series and Early Writings first, then the big books
SOURCES = [
 ("spirit_of_prophecy_1", "Internet Archive item SpiritOfProphecyVolume1 (Review and Herald, 1870; Public Domain Mark)"),
 ("spirit_of_prophecy_2", "Internet Archive item SpiritOfProphecyVolumeII (1877; Public Domain Mark)"),
 ("spirit_of_prophecy_3", "Internet Archive item SpiritOfProphecyVolumeIII (1878; Public Domain Mark)"),
 ("spirit_of_prophecy_4", "Internet Archive item SpiritOfProphecyVolumeIV (1884; Public Domain Mark)"),
 ("early_writings", "Internet Archive item earlywritingsofm00whit (1893 printing of the 1882 book)"),
 ("patriarchs_and_prophets", "Project Gutenberg #79498 (1890 edition)"),
 ("prophets_and_kings", "Christian Classics Ethereal Library, white/prophets (1917 edition, Public Domain)"),
 ("desire_of_ages_kokoro", "Christian Classics Ethereal Library, white/desire (1898 edition, Public Domain)"),
 ("acts_of_the_apostles", "Christian Classics Ethereal Library, white/acts (1911 edition, Public Domain)"),
 ("great_controversy_kokoro", "Project Gutenberg #25833 (1911 edition)"),
 ("steps_to_christ_kokoro", "Christian Classics Ethereal Library, white/steps (1892 edition, Public Domain)"),
]
works = []
with zipfile.ZipFile(os.path.join(ASSETS, "egw_text.zip"), "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for wid, source in SOURCES:
        meta = json.load(open(os.path.join(ROOT, "work", wid, "chapters.json")))
        chapters = []
        for c in meta["chapters"]:
            text = open(os.path.join(ROOT, "work", wid, f"{c['i']:03d}.txt"), encoding="utf8").read().strip() + "\n"
            z.writestr(f"{wid}/{c['i']}.txt", text.encode("utf8"))
            chapters.append({"number": c["number"], "title": c["title"], "words": c["words"]})
            assert c["i"] == len(chapters) - 1, (wid, c)
        works.append({"id": wid, "title": meta["title"], "year": meta["year"], "source": source, "chapters": chapters})
json.dump(works, open(os.path.join(HERE, "works.json"), "w"), indent=1, ensure_ascii=False)
print(len(works), "works,", sum(len(w["chapters"]) for w in works), "chapters ->", os.path.join(ASSETS, "egw_text.zip"),
      os.path.getsize(os.path.join(ASSETS, "egw_text.zip")) // 1024, "KB")

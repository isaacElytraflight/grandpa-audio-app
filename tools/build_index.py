#!/usr/bin/env python3
"""Build app/src/main/assets/library.json from real Internet Archive metadata.

Usage:  python3 tools/build_index.py [--fetch]
  --fetch  re-download https://archive.org/metadata/<id> into tools/meta/ first.

The ASV item stores 129 multi-chapter MP3s. Each file's IA "title" field reads like
"001 - Genesis 1-14", "044 - Ezra" (whole book) or "082 - Obadiah 1". We parse those
titles, then validate against the canonical Protestant chapter counts so every chapter
of all 66 books maps to exactly one file. The script fails loudly on any gap/overlap.
"""
import json, os, re, sys, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
META = os.path.join(HERE, "meta")
OUT = os.path.join(HERE, "..", "app", "src", "main", "assets", "library.json")

ASV_ID = "bible_asv_complete_2112_librivox"
EGW = [
    ("steps_to_christ", "Steps to Christ", "steps_to_christ_1001_librivox"),
    ("desire_of_ages", "The Desire of Ages", "desireofages_1812_librivox"),
    ("great_controversy", "The Great Controversy", "greatcontroversy_1510_librivox"),
    ("christs_object_lessons", "Christ's Object Lessons", "christsobjectlessons_1803_librivox"),
    ("education", "Education", "education_1502_librivox"),
]

BOOKS = [("Genesis",50),("Exodus",40),("Leviticus",27),("Numbers",36),("Deuteronomy",34),
("Joshua",24),("Judges",21),("Ruth",4),("1 Samuel",31),("2 Samuel",24),("1 Kings",22),
("2 Kings",25),("1 Chronicles",29),("2 Chronicles",36),("Ezra",10),("Nehemiah",13),
("Esther",10),("Job",42),("Psalms",150),("Proverbs",31),("Ecclesiastes",12),
("Song of Solomon",8),("Isaiah",66),("Jeremiah",52),("Lamentations",5),("Ezekiel",48),
("Daniel",12),("Hosea",14),("Joel",3),("Amos",9),("Obadiah",1),("Jonah",4),("Micah",7),
("Nahum",3),("Habakkuk",3),("Zephaniah",3),("Haggai",2),("Zechariah",14),("Malachi",4),
("Matthew",28),("Mark",16),("Luke",24),("John",21),("Acts",28),("Romans",16),
("1 Corinthians",16),("2 Corinthians",13),("Galatians",6),("Ephesians",6),("Philippians",4),
("Colossians",4),("1 Thessalonians",5),("2 Thessalonians",3),("1 Timothy",6),("2 Timothy",4),
("Titus",3),("Philemon",1),("Hebrews",13),("James",5),("1 Peter",5),("2 Peter",3),
("1 John",5),("2 John",1),("3 John",1),("Jude",1),("Revelation",22)]
COUNTS = dict(BOOKS)

def load(ident, fetch):
    path = os.path.join(META, ident + ".json")
    if fetch or not os.path.exists(path):
        os.makedirs(META, exist_ok=True)
        with urllib.request.urlopen(f"https://archive.org/metadata/{ident}") as r:
            open(path, "wb").write(r.read())
    return json.load(open(path))

def secs(length):
    if length is None: return 0
    s = str(length)
    if ":" in s:
        parts = [float(p) for p in s.split(":")]
        t = 0
        for p in parts: t = t * 60 + p
        return int(round(t))
    return int(round(float(s)))

def mp3s(meta):
    fs = [f for f in meta["files"] if f["name"].endswith("_64kb.mp3")]
    return sorted(fs, key=lambda f: f["name"])

def clean_title(t):
    t = re.sub(r"^\s*\d+\s*-\s*", "", t or "").strip()
    return t.replace("''", "\"")

def build_asv(meta):
    files = mp3s(meta)
    assert len(files) == 129, len(files)
    tracks = []
    pat = re.compile(r"^(\d{3})\s*-\s*(.+?)(?:\s+(\d+)(?:-(\d+))?)?$")
    for idx, f in enumerate(files):
        m = pat.match(f["title"].strip())
        if not m: sys.exit(f"Unparsed ASV title: {f['title']!r}")
        num, book, a, b = m.groups()
        if book not in COUNTS: sys.exit(f"Unknown book {book!r} in {f['title']!r}")
        if a is None:   # whole book, e.g. "044 - Ezra"
            start, end = 1, COUNTS[book]
        else:
            start = int(a); end = int(b) if b else start
        assert int(num) == idx + 1, f["name"]
        tracks.append({"file": f["name"], "book": book, "start": start, "end": end,
                       "seconds": secs(f.get("length")), "size": int(f.get("size", 0))})
    # validate full coverage, in order
    order = [b for b, _ in BOOKS]
    pos = 0
    for book, n in BOOKS:
        expect = 1
        while pos < len(tracks) and tracks[pos]["book"] == book:
            t = tracks[pos]
            if t["start"] != expect: sys.exit(f"Gap/overlap in {book}: {t}")
            expect = t["end"] + 1; pos += 1
        if expect != n + 1: sys.exit(f"{book} covers 1..{expect-1}, expected {n}")
    assert pos == len(tracks)
    books = [{"name": b, "chapters": n} for b, n in BOOKS]
    return {"id": "asv", "title": "Bible (ASV)", "iaId": ASV_ID,
            "credit": "Holy Bible, American Standard Version (1901). Read by Ron Altman for LibriVox. Public domain.",
            "books": books, "tracks": tracks}

def build_egw(key, title, ident, meta):
    files = mp3s(meta)
    chapters = []
    for f in files:
        n = re.match(r"^\s*(\d+)", f.get("title") or "")
        chapters.append({"file": f["name"], "number": int(n.group(1)) if n else len(chapters),
                         "title": clean_title(f.get("title") or f["name"]),
                         "seconds": secs(f.get("length")), "size": int(f.get("size", 0))})
    readers = meta["metadata"].get("creator")
    return {"id": key, "title": title, "iaId": ident,
            "credit": f"{title} by Ellen G. White. LibriVox public-domain recording.",
            "license": meta["metadata"].get("licenseurl", "LibriVox public domain"),
            "chapters": chapters}

def main():
    fetch = "--fetch" in sys.argv
    lib = {"generatedFrom": "https://archive.org/metadata/<id> (Internet Archive)",
           "baseUrl": "https://archive.org/download/",
           "bible": build_asv(load(ASV_ID, fetch)),
           "egw": [build_egw(k, t, i, load(i, fetch)) for k, t, i in EGW]}
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    json.dump(lib, open(OUT, "w"), indent=1, ensure_ascii=False)
    print("ASV tracks:", len(lib["bible"]["tracks"]))
    for b in lib["egw"]: print(b["title"], len(b["chapters"]), "chapters")
    print("wrote", os.path.normpath(OUT))

if __name__ == "__main__":
    main()

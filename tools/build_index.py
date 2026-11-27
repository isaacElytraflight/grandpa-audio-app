#!/usr/bin/env python3
"""Build app/src/main/assets/library.json from real Internet Archive metadata.

Usage:  python3 tools/build_index.py [--fetch]
  --fetch  re-download https://archive.org/metadata/<id> into tools/meta/ first.

The Bible is one item per chapter (66 books, 1,189 chapters), read by Kokoro TTS
(see tools/tts/). The old LibriVox ASV item is read only to map saved v1.0.0 positions.
Ellen White: public-domain books (egw/works.json) read chapter by chapter by Kokoro and hosted on GitHub
pre-releases, plus LibriVox recordings (Internet Archive metadata, one MP3 per chapter). LibriVox books that
now have a Kokoro edition are flagged "older" and listed under "Older recordings".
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

REPO_DL = "https://github.com/isaacElytraflight/grandpa-audio-app/releases/download"

def build_bible(old_asv_meta):
    """Bible = one item per ASV chapter (1,189), read by Kokoro TTS and hosted on GitHub.

    The old LibriVox multi-chapter recording is no longer used. We keep only a small
    table mapping its 129 file indexes to their first chapter, so a listener's saved
    place from app v1.0.0 can be carried over.
    """
    files = mp3s(old_asv_meta)
    pat = re.compile(r"^(\d{3})\s*-\s*(.+?)(?:\s+(\d+)(?:-(\d+))?)?$")
    names = [b for b, _ in BOOKS]
    legacy = []
    for f in files:
        m = pat.match(f["title"].strip())
        if not m or m.group(2) not in COUNTS: sys.exit(f"Unparsed ASV title: {f['title']!r}")
        legacy.append([names.index(m.group(2)), int(m.group(3) or 1)])
    assert len(legacy) == 129
    return {"id": "bible", "title": "Bible (ASV)",
            "credit": "American Standard Version (1901), public domain. Read by the Kokoro open-source voice.",
            "otBaseUrl": f"{REPO_DL}/bible-audio-ot-v1/",
            "ntBaseUrl": f"{REPO_DL}/bible-audio-nt-v1/",
            "books": [{"name": b, "chapters": n} for b, n in BOOKS],
            "legacyAsvStarts": legacy}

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

OLDER = {"steps_to_christ", "desire_of_ages", "great_controversy"}   # replaced by Kokoro editions
WORDS_PER_SECOND = 2.45   # Kokoro af_heart at speed 0.9 (measured); used until the real MP3 length is known

def build_egw_tts():
    """Kokoro-read public-domain books. Chapter files are <id>-NNN.mp3 in the pre-release egw-<id>-v1."""
    works = json.load(open(os.path.join(HERE, "egw", "works.json")))
    outdir = os.environ.get("EGW_OUT") or os.path.join(os.environ.get("EGW_DIR") or os.path.join(HERE, "egw", "data"), "out")
    res = []
    for w in works:
        chapters = []
        for i, c in enumerate(w["chapters"]):
            j = os.path.join(outdir, f"{w['id']}-{i:03d}.json")
            secs_ = int(round(json.load(open(j))["seconds"])) if os.path.exists(j) else int(round(c["words"] / WORDS_PER_SECOND))
            chapters.append({"number": c["number"], "title": c["title"], "seconds": secs_})
        res.append({"id": w["id"], "title": w["title"], "year": w["year"],
                    "credit": f"{w['title']} ({w['year']}) by Ellen G. White. Public domain. Read by the Kokoro open-source voice. Text: {w['source']}.",
                    "baseUrl": f"{REPO_DL}/egw-{w['id']}-v1/", "chapters": chapters})
    return res

def main():
    fetch = "--fetch" in sys.argv
    lib = {"generatedFrom": "https://archive.org/metadata/<id> (Internet Archive)",
           "baseUrl": "https://archive.org/download/",
           "bible": build_bible(load(ASV_ID, fetch)),
           "egwTts": build_egw_tts(),
           "egw": [dict(build_egw(k, t, i, load(i, fetch)), **({"older": True} if k in OLDER else {})) for k, t, i in EGW]}
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    json.dump(lib, open(OUT, "w"), indent=1, ensure_ascii=False)
    print("Bible chapters:", sum(b["chapters"] for b in lib["bible"]["books"]))
    for b in lib["egwTts"] + lib["egw"]: print(b["title"], len(b["chapters"]), "chapters", "(older)" if b.get("older") else "")
    print("wrote", os.path.normpath(OUT))

if __name__ == "__main__":
    main()

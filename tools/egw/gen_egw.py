#!/usr/bin/env python3
"""Generate one MP3 per chapter of the public-domain Ellen G. White works with Kokoro-82M (same voice/settings as the Bible).
Usage: gen_egw.py THREADS   (run several copies; chapters are claimed with O_EXCL claim files)
Input:  work/<id>/NNN.txt (+ chapters.json) from tools/prep_*.py.  Output: out/<id>-NNN.mp3 + .json"""
import json, os, re, subprocess, sys, time
import numpy as np, onnxruntime as ort
from kokoro_onnx import Kokoro

TTS = os.environ.get("KOKORO_DIR", "/workspace/tts"); HERE = os.environ.get("EGW_DIR") or os.path.join(os.path.dirname(os.path.abspath(__file__)), "data")
OUT = os.path.join(HERE, "out"); os.makedirs(OUT, exist_ok=True)
VOICE, SPEED, SR = "af_heart", 0.9, 24000
ORDER = ["early_writings", "spirit_of_prophecy_1", "spirit_of_prophecy_2", "spirit_of_prophecy_3", "spirit_of_prophecy_4",
         "steps_to_christ_kokoro", "patriarchs_and_prophets", "prophets_and_kings", "desire_of_ages_kokoro",
         "acts_of_the_apostles", "great_controversy_kokoro"]

ORD = {"1": "First", "2": "Second", "3": "Third"}
ABBR = {"Gen": "Genesis", "Ex": "Exodus", "Exod": "Exodus", "Lev": "Leviticus", "Num": "Numbers", "Deut": "Deuteronomy",
        "Josh": "Joshua", "Judg": "Judges", "Sam": "Samuel", "Chron": "Chronicles", "Neh": "Nehemiah", "Esth": "Esther",
        "Ps": "Psalm", "Psa": "Psalm", "Prov": "Proverbs", "Eccl": "Ecclesiastes", "Isa": "Isaiah", "Jer": "Jeremiah",
        "Lam": "Lamentations", "Eze": "Ezekiel", "Ezek": "Ezekiel", "Dan": "Daniel", "Hos": "Hosea", "Obad": "Obadiah",
        "Mic": "Micah", "Hab": "Habakkuk", "Zeph": "Zephaniah", "Hag": "Haggai", "Zech": "Zechariah", "Mal": "Malachi",
        "Matt": "Matthew", "Rom": "Romans", "Cor": "Corinthians", "Gal": "Galatians", "Eph": "Ephesians",
        "Phil": "Philippians", "Col": "Colossians", "Thess": "Thessalonians", "Tim": "Timothy", "Heb": "Hebrews",
        "Jas": "James", "Pet": "Peter", "Rev": "Revelation", "Acts": "Acts"}
BOOKS = "Samuel|Kings|Chronicles|Corinthians|Thessalonians|Timothy|Peter|John"

def speakable(s):
    s = s.replace("\u2019", "'").replace("\u2018", "'").replace("\u201c", '"').replace("\u201d", '"')
    s = re.sub(r"\s*\u2014\s*", ", ", s).replace("\u2013", " to ").replace("&", " and ")
    s = s.replace("\u2026", "...")
    s = re.sub(r"[\^*\[\]\u00b0\u2022\\\u00ae\u00a3\u00ab\u25a0\u00bb\u2122\u201e|#+}{~\u00a9\u00a5\u2666=<>\u00a7]", " ", s)   # OCR specks and brackets
    s = re.sub(r"\bVol\.\s*(?=[IVX\d])", "Volume ", s)
    s = re.sub(r"\b(%s)\.?\s*(?=\d)" % "|".join(ABBR), lambda m: ABBR[m.group(1)] + " ", s)
    s = re.sub(r"\b([123]) (%s)\b" % BOOKS, lambda m: f"{ORD[m.group(1)]} {m.group(2)}", s)
    s = re.sub(r"(\d+)\s*:\s*(\d+)\s*[-\u2014]\s*(\d+)\s*:\s*(\d+)", r"\1, verse \2, to chapter \3, verse \4", s)
    s = re.sub(r"(\d+)\s*:\s*(\d+)\s*[-\u2014]\s*(\d+)", r"\1, verses \2 to \3", s)
    s = re.sub(r"(\d+)\s*:\s*(\d+), (\d+)\b", r"\1, verses \2 and \3", s)
    s = re.sub(r"(\d+)\s*:\s*(\d+)", r"\1, verse \2", s)
    s = re.sub(r"(\d+)-(\d+)", r"\1 to \2", s)
    return re.sub(r"\s+", " ", s).strip()

def chunks(par, lo=140, hi=360):
    sents = re.split(r'(?<=[.!?])(?:["\')]*)\s+(?=["\'(]*[A-Z0-9])', par)
    out, cur = [], ""
    for t in sents:
        if cur and len(cur) + 1 + len(t) > hi: out.append(cur); cur = t
        else: cur = (cur + " " + t).strip()
        if len(cur) >= lo: out.append(cur); cur = ""
    if cur: out.append(cur)
    return out

def silence(sec): return np.zeros(int(SR * sec), dtype=np.float32)

def main():
    threads = int(sys.argv[1])
    so = ort.SessionOptions(); so.intra_op_num_threads = threads; so.inter_op_num_threads = 1
    sess = ort.InferenceSession(os.path.join(TTS, "kokoro-v1.0.onnx"), so, providers=["CPUExecutionProvider"])
    k = Kokoro.from_session(sess, os.path.join(TTS, "voices-v1.0.bin"))
    anomalies = []
    def say(text, depth=0):
        a, sr = k.create(text, voice=VOICE, speed=SPEED, lang="en-us", trim=False); assert sr == SR
        a = a.astype(np.float32); ratio = len(a) / SR / max(1, len(text))
        if (ratio < 0.035 or ratio > 0.14) and len(text) > 40 and depth < 2:   # clipped / looping / garbled chunk: re-speak in halves
            anomalies.append((text[:60], round(ratio, 3)))
            parts = re.split(r"(?<=[,;:])\s+", text)
            if len(parts) > 1:
                mid = len(parts) // 2
                return np.concatenate([say(" ".join(parts[:mid]), depth + 1), say(" ".join(parts[mid:]), depth + 1)])
            w = text.split(); mid = len(w) // 2
            return np.concatenate([say(" ".join(w[:mid]), depth + 1), say(" ".join(w[mid:]), depth + 1)])
        return a
    for wid in ORDER:
        meta = json.load(open(os.path.join(HERE, "work", wid, "chapters.json")))
        for c in meta["chapters"]:
            i = c["i"]; name = f"{wid}-{i:03d}"; mp3 = os.path.join(OUT, name + ".mp3")
            if os.path.exists(mp3): continue
            try: fd = os.open(os.path.join(OUT, name + ".claim"), os.O_CREAT | os.O_EXCL | os.O_WRONLY); os.close(fd)
            except FileExistsError: continue
            t0 = time.time(); anomalies.clear()
            head = f"{speakable(meta['title'])}, by Ellen G. White. " if i == 0 else ""
            head += f"Chapter {c['number']}. {speakable(c['title'])}."
            parts = [silence(0.2), say(head), silence(0.9)]
            for par in open(os.path.join(HERE, "work", wid, f"{i:03d}.txt"), encoding="utf8").read().split("\n"):
                par = par.strip()
                if not par: continue
                cs = chunks(speakable(par))
                for j, ch in enumerate(cs):
                    parts += [say(ch), silence(0.18 if j < len(cs) - 1 else 0.6)]
            audio = np.concatenate(parts)
            pcm = (np.clip(audio, -1, 1) * 32767).astype("<i2").tobytes(); tmp = mp3 + ".part"
            subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                            "-c:a", "libmp3lame", "-b:a", "48k", "-f", "mp3",
                            "-metadata", f"title={c['number']}. {c['title']}", "-metadata", "artist=Ellen G. White (Kokoro af_heart)",
                            "-metadata", f"album={meta['title']}", "-metadata", f"track={c['number']}", tmp], input=pcm, check=True)
            json.dump({"id": wid, "i": i, "number": c["number"], "title": c["title"], "seconds": round(len(audio) / SR, 2),
                       "size": os.path.getsize(tmp), "anomalies": list(anomalies)}, open(os.path.join(OUT, name + ".json"), "w"))
            os.replace(tmp, mp3)
            print(f"{time.strftime('%H:%M:%S')} {name} {len(audio)/SR:.0f}s audio in {time.time()-t0:.0f}s anomalies={len(anomalies)}", flush=True)
    print("EGW DONE", flush=True)
main()

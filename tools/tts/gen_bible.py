#!/usr/bin/env python3
"""Generate one MP3 per ASV chapter with Kokoro-82M (Apache-2.0) via kokoro-onnx.
Usage: gen_bible.py WORKER_INDEX WORKER_COUNT THREADS
Output: out/asv-BB-CCC.mp3 (BB = 1-based book, CCC = chapter) + out/asv-BB-CCC.json (seconds)
"""
import json, os, subprocess, sys, time, zipfile
import numpy as np, onnxruntime as ort
from kokoro_onnx import Kokoro

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.environ.get("TTS_OUT", os.path.join(HERE, "out")); os.makedirs(OUT, exist_ok=True)
VOICE, SPEED, SR = "af_heart", 0.9, 24000
wi, wn, threads = int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3])

sys.path.insert(0, os.path.join(HERE, ".."))
from build_index import BOOKS
z = zipfile.ZipFile(os.path.join(HERE, "..", "..", "app", "src", "main", "assets", "asv_text.zip"))

# priority: Psalms, Proverbs, New Testament, then the rest of the Old Testament
order = [18, 19] + list(range(39, 66)) + [i for i in range(39) if i not in (18, 19)]
jobs = [(b, c) for b in order for c in range(1, BOOKS[b][1] + 1)]
jobs = jobs[wi::wn]
if len(sys.argv) > 4:  # e.g. "42,3" = John 3 only
    ob, oc = map(int, sys.argv[4].split(",")); jobs = [(ob, oc)]

so = ort.SessionOptions(); so.intra_op_num_threads = threads; so.inter_op_num_threads = 1
sess = ort.InferenceSession(os.environ.get("KOKORO_MODEL", os.path.join(HERE, "kokoro-v1.0.onnx")), so, providers=["CPUExecutionProvider"])
k = Kokoro.from_session(sess, os.environ.get("KOKORO_VOICES", os.path.join(HERE, "voices-v1.0.bin")))

def clean(s):
    return s.replace("\ufeff", "").replace("\u2019", "'").replace("\u2014", ", ").strip()

for b, c in jobs:
    name = f"asv-{b+1:02d}-{c:03d}"
    mp3 = os.path.join(OUT, name + ".mp3")
    if os.path.exists(mp3):
        continue
    lines = [clean(l) for l in z.read(f"{b}_{c}.txt").decode("utf-8").splitlines()]
    lines = [l for l in lines if l]
    t0 = time.time(); parts = [np.zeros(int(SR * 0.2), dtype=np.float32)]
    for i, l in enumerate(lines):
        a, sr = k.create(l, voice=VOICE, speed=SPEED, lang="en-us", trim=False)  # trim=True clips final words
        assert sr == SR
        parts.append(a.astype(np.float32))
        parts.append(np.zeros(int(SR * (0.45 if i < 2 else 0.12)), dtype=np.float32))
    audio = np.concatenate(parts)
    pcm = (np.clip(audio, -1, 1) * 32767).astype("<i2").tobytes()
    tmp = mp3 + ".part"
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                    "-c:a", "libmp3lame", "-b:a", "48k", "-f", "mp3",
                    "-metadata", f"title={BOOKS[b][0]} {c}", "-metadata", "artist=ASV (Kokoro af_heart)", tmp],
                   input=pcm, check=True)
    secs = len(audio) / SR
    json.dump({"seconds": round(secs, 2), "size": os.path.getsize(tmp)}, open(os.path.join(OUT, name + ".json"), "w"))
    os.replace(tmp, mp3)
    print(f"{time.strftime('%H:%M:%S')} {name} {secs:.0f}s audio in {time.time()-t0:.0f}s", flush=True)
print("WORKER DONE", wi, flush=True)

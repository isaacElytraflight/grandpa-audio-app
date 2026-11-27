# Bible audio generation (Kokoro TTS)

The app's Bible audio is one MP3 per ASV chapter (1,189 files), made with the open-source
[Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) text-to-speech model (Apache-2.0, voice
`af_heart`) through [kokoro-onnx](https://github.com/thewh1teagle/kokoro-onnx) (MIT). The text is the
public-domain ASV from eBible.org (bundled in `app/src/main/assets/asv_text.zip`).

The files are hosted as assets on two **pre-releases** of this repo (pre-releases, so Obtainium ignores them):

- `bible-audio-ot-v1`: Genesis–Malachi (`asv-01-001.mp3` … `asv-39-004.mp3`)
- `bible-audio-nt-v1`: Matthew–Revelation (`asv-40-001.mp3` … `asv-66-022.mp3`)

They're split into two pre-releases to stay under GitHub's limit on assets per release.

Settings: speed 0.9, `trim=False` (kokoro-onnx's default `trim=True` clipped the last word or two
of some verses), short pauses between verses, 24 kHz mono, 48 kbps MP3 (~1.3 MB per chapter, ~1.5 GB total).

## Regenerate

```bash
uv venv -p 3.12 .venv && . .venv/bin/activate && uv pip install kokoro-onnx soundfile
curl -LO https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/kokoro-v1.0.onnx
curl -LO https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/voices-v1.0.bin
# two workers x 4 CPU threads (about 11x real time on an 8-core CPU: ~6-7 hours for the whole Bible)
for w in 0 1; do nohup python gen_bible.py $w 2 4 > gen_$w.log 2>&1 & done
./upload_chapters.sh   # needs `gh` logged in with write access to the repo
python gen_bible.py 0 1 8 42,3   # just John 3
```

Order: Psalms, Proverbs, the New Testament, then the rest of the Old Testament. Until a chapter's
file is uploaded (GitHub answers 404), the app reads that chapter with the tablet's own voice instead.

# Ellen White books: text prep, Kokoro audio, upload

Public-domain works only (US publications from 1870–1917). The 1947 *Story of Redemption* compilation and the
Estate's download PDFs are not used.

```
fetch_sources.sh      download the source texts (CCEL, Project Gutenberg mirror, archive.org OCR) into data/src
prep_ccel.py          CCEL books: Desire of Ages, Acts, Prophets and Kings, Steps to Christ
prep_gut.py           Gutenberg books: Patriarchs and Prophets, Great Controversy (1911)
prep_ocr.py           archive.org OCR: Spirit of Prophecy 1-4, Early Writings (TOC-driven chapter split,
                      running-head / footnote / hyphenation cleanup, publisher ads cut)
build_text_zip.py     packs chapters into app/src/main/assets/egw_text.zip and writes works.json
gen_egw.py            Kokoro-82M chapter MP3s (af_heart, 0.9x, 48 kbps) -> data/out/<id>-NNN.mp3
upload_egw.sh         uploads them to the pre-releases egw-<id>-v1 (needs gh)
```

```bash
export EGW_DIR=$PWD/tools/egw/data            # default
tools/egw/fetch_sources.sh
python3 tools/egw/prep_ccel.py && python3 tools/egw/prep_gut.py && python3 tools/egw/prep_ocr.py
python3 tools/egw/build_text_zip.py && python3 tools/build_index.py
# generation (needs kokoro-onnx, onnxruntime, numpy, ffmpeg; model files in $KOKORO_DIR: kokoro-v1.0.onnx, voices-v1.0.bin)
python3 tools/egw/gen_egw.py 4 &              # run several copies; chapters are claimed with .claim files
tools/egw/upload_egw.sh
```

Generation checks each spoken chunk's length against its text and re-speaks it in halves when it looks clipped or
looped (counted in each chapter's `.json`). Bible references are spoken out ("Matt. 24:30" becomes "Matthew 24, verse 30").
The audio pre-releases are not "latest", so Obtainium never sees them.

# Grandpa Audio

A simple, large-button Android app for listening to the **American Standard Version (ASV) Bible**
and **Ellen G. White**'s books (eleven public-domain titles read chapter by chapter, plus two LibriVox recordings), made for a listener with limited vision.

**Current release:** [v1.2.0](https://github.com/isaacElytraflight/grandpa-audio-app/releases/tag/v1.2.0)
on [github.com/isaacElytraflight/grandpa-audio-app](https://github.com/isaacElytraflight/grandpa-audio-app).
For the family tablet, install it with [Obtainium](OBTAINIUM.md) so later versions update themselves.
Release signing is documented in [SIGNING.md](SIGNING.md).


- One home screen ("Now Playing") with four kinds of huge buttons: **PLAY / PAUSE**, **Previous**,
  **Next**, **Back 30 sec**, and **Choose**.
- **Choose** opens big-button grids: *Library → Bible → book → chapter number*, or
  *Library → Ellen White books → book → chapter*.
- Every tap target is at least **120 dp** tall (Play/Pause is 170 dp); text is **32–52 sp**;
  yellow and white on black. TalkBack labels on every control; important changes are announced.
- Remembers where you stopped in every book and goes back there when the app opens
  (paused, so one press of Play continues).
- Keeps playing with the screen off (Media3 `MediaSessionService` foreground service),
  shows lock-screen / notification controls, and works with headset and Bluetooth buttons.
  Pauses automatically when headphones are unplugged.
- **Bible: exactly one chapter per item.** Pick a book, then a chapter number, and it plays that chapter.
  Next / Previous go chapter by chapter, straight on into the next book.
  Chapters are read by the natural-sounding open-source **Kokoro** voice (pre-made MP3s, see
  [tools/tts/README.md](tools/tts/README.md)). If a chapter's file isn't online yet, or the tablet is offline
  and the chapter isn't downloaded, the app reads it with the **tablet's own text-to-speech voice**
  (from the bundled public-domain text), so every chapter always plays.
- **Ellen White: also one chapter per item**, read by the same Kokoro voice, same fallbacks as the Bible
  (offline copy → Kokoro MP3 online → the tablet's own voice from bundled text). Books: *The Spirit of
  Prophecy* vols. 1–4, *Early Writings*, *Patriarchs and Prophets*, *Prophets and Kings*, *The Desire of Ages*,
  *The Acts of the Apostles*, *The Great Controversy* and *Steps to Christ*. *Christ's Object Lessons* and
  *Education* are still the LibriVox recordings, and the earlier LibriVox recordings of *Steps to Christ*,
  *Desire of Ages* and *Great Controversy* sit under **Older recordings**.
- Streams over the internet, or plays a saved copy: **Download** buttons per Bible book, whole Bible,
  per Ellen White book, and **Download everything**. Files go to app-specific storage; no storage permission.
- No accounts, no analytics, no ads. Permissions: `INTERNET`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` (keeps Wi‑Fi awake while streaming with the screen off),
  plus `ACCESS_NETWORK_STATE`, which the Media3 player library adds itself. No runtime permission prompts.

## Sources and public-domain notes

| What | Source | Status |
|---|---|---|
| ASV Bible audio, 1,189 chapter MP3s | Generated with Kokoro-82M (Apache-2.0, voice `af_heart`) from the ASV text; hosted on this repo's `bible-audio-ot-v1` / `bible-audio-nt-v1` pre-releases | ASV (1901) text is public domain; Kokoro's license puts no restriction on the audio it produces |
| *The Spirit of Prophecy* vols. 1–4 (1870, 1877, 1878, 1884), 137 ch. | Internet Archive scans (`SpiritOfProphecyVolume1`, `…II`, `…III`, `…IV`), OCR text | Public Domain Mark; published 1870–1884 |
| *Early Writings* (1882, 41 ch.) | Internet Archive `earlywritingsofm00whit` (1893 printing), OCR text | Published 1882/1893, public domain in the US |
| *Patriarchs and Prophets* (1890, 73 ch.) | [Project Gutenberg #79498](https://www.gutenberg.org/ebooks/79498) | Public domain |
| *The Great Controversy* (1911, 42 ch.) | [Project Gutenberg #25833](https://www.gutenberg.org/ebooks/25833) | Public domain |
| *Prophets and Kings* (1917, 60 ch.), *The Desire of Ages* (1898, 87 ch.), *The Acts of the Apostles* (1911, 58 ch.), *Steps to Christ* (1892, 13 ch.) | [Christian Classics Ethereal Library](https://ccel.org/ccel/white) | CCEL "Rights: Public Domain" |
| Kokoro audio of those books (511 chapter MP3s) | Generated with Kokoro-82M (`af_heart`, speed 0.9) from the texts above; hosted on the `egw-<book>-v1` pre-releases | Source texts are US publications from before 1927 |
| Christ's Object Lessons (32 parts), Education (35 ch.) | [`christsobjectlessons_1803_librivox`](https://archive.org/details/christsobjectlessons_1803_librivox), [`education_1502_librivox`](https://archive.org/details/education_1502_librivox) | Public domain (LibriVox) |
| Older LibriVox recordings of Steps to Christ, Desire of Ages, Great Controversy | [`steps_to_christ_1001_librivox`](https://archive.org/details/steps_to_christ_1001_librivox), [`desireofages_1812_librivox`](https://archive.org/details/desireofages_1812_librivox), [`greatcontroversy_1510_librivox`](https://archive.org/details/greatcontroversy_1510_librivox) | Public domain (LibriVox); kept under "Older recordings" |
| ASV text (Kokoro input and on-tablet voice fallback) | [eBible.org eng-asv](https://ebible.org/eng-asv/) (`eng-asv_readaloud.zip`) | Public domain ("Copy freely") |

LibriVox chapters stream as the **64 kbps** MP3 variants from `https://archive.org/download/<item>/<file>`.
No audio is bundled in the APK (it's ~11 MB, mostly the ASV and Ellen White text for the fallback voice).

Version 1.0.0 used the LibriVox ASV recording (129 files, several chapters each). 1.1.0 removes it: it
deletes any downloaded copy of it from the tablet, and moves a saved place in it to the first chapter of
that old file.

### *The Story of Redemption*

The 1947 compilation *The Story of Redemption* is still under copyright (the Ellen G. White Estate publishes it with a
personal-use-only license), so it is **not** used. Its source books are all 19th-century public domain, and this
app includes them as separate works instead: *The Spirit of Prophecy* vols. 1–4 (1870–1884) and *Early Writings*
(1882), plus *Patriarchs and Prophets*, *Prophets and Kings*, *The Desire of Ages*, *The Acts of the Apostles*,
*The Great Controversy* and *Steps to Christ*. The texts come only from the sources in the table above (never
from the 1947 compilation or the Estate's downloads). Modern publishers' prefaces, appendices and ads are left out.
Volume 4 of *The Spirit of Prophecy* is the 1884 edition of the *Great Controversy* story, so it overlaps the 1911 book.

Text quality: the CCEL and Gutenberg books are proofread transcriptions. The Spirit of Prophecy volumes and
*Early Writings* come from scanned-book OCR, cleaned up by script (running heads, page numbers, hyphenation and
footnote lines removed), so they may contain a few misread words.

### Index

`tools/build_index.py` writes `app/src/main/assets/library.json`: the 66 books and their chapter counts
(1,189 chapters), the two Bible audio base URLs, the Kokoro Ellen White books (`tools/egw/works.json`) and the
LibriVox chapter lists from Internet Archive metadata (saved in `tools/meta/`). `tools/build_asv_text.py` repacks the eBible.org text into
`app/src/main/assets/asv_text.zip`. To regenerate: `python3 tools/build_index.py --fetch && python3 tools/build_asv_text.py`. The Ellen White text and
index are rebuilt with the steps in [tools/egw/README.md](tools/egw/README.md).

## Build

Requirements: Android Studio (Koala or newer) **or** JDK 17 + Android SDK (platform 35, build-tools).

**Android Studio:** *File → Open…* and pick this folder. Let Gradle sync, then *Build → Build APK(s)*
or press Run with a tablet connected.

**Command line:**

```bash
# point Gradle at your SDK once (Android Studio writes this file for you)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew assembleDebug          # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # index + navigation unit tests
./gradlew assembleRelease        # signed APK (needs keystore.properties or env vars; see SIGNING.md)
```

## Install on an Android tablet

**Recommended – Obtainium (automatic updates):** follow [OBTAINIUM.md](OBTAINIUM.md).
Uninstall any older debug/test copy first; it cannot be updated by the signed release.

**Option A – USB cable (adb):**
1. On the tablet: *Settings → About tablet*, tap **Build number** 7 times to enable Developer options.
2. *Settings → System → Developer options* → turn on **USB debugging**.
3. Plug the tablet into the computer and tap **Allow** on the tablet.
4. Run `adb install -r grandpa-audio-v1.2.0.apk` (from the GitHub release). `adb` is in the Android SDK `platform-tools`.

**Option B – copy the APK:**
1. Copy `grandpa-audio-v1.2.0.apk` (from the GitHub release) to the tablet (USB file transfer, Google Drive, or email it to yourself).
2. Open it with the tablet's *Files* app. When asked, allow **Install unknown apps** for that app.
3. Tap **Install**.

**First-time setup tips:** open the app on Wi‑Fi, press **Choose → Download everything** (about 5.5 GB;
the Bible is ~1.5 GB, the Ellen White books ~4 GB) or download just the books he listens to. Consider *Settings → Accessibility* to set a
larger display size, and turn off battery optimization for the app if playback stops on its own.

## Project layout

```
app/src/main/java/app/grandpaaudio/
  MainActivity.kt     screens (Now Playing + big-button grids), downloads UI
  PlaybackService.kt  Media3 ExoPlayer + MediaSessionService; saves position; headset resume
  Library.kt          index model, chapter lookup, labels, text chunking (pure Kotlin, unit-tested)
  ChapterSource.kt    Bible and Ellen White chapter source: offline file → Kokoro MP3 online → tablet's own voice
  Wav.kt              joins the tablet voice's WAV pieces (unit-tested)
  Data.kt             asset loading, offline storage + DownloadManager, saved positions, MediaItems
  GridAdapter.kt      big-button grid
app/src/main/assets/  library.json (index), asv_text.zip (ASV text for TTS), egw_text.zip (Ellen White text for TTS)
app/src/test/         LibraryTest.kt
tools/                build_index.py, build_asv_text.py, meta/ (saved archive.org metadata)
tools/tts/            Kokoro generation + upload scripts for the Bible audio
tools/egw/            text prep, Kokoro generation and upload scripts for the Ellen White books
```

## Known limits

- Ellen White audio is being generated in batches. Until a chapter's MP3 is online (and if the tablet is offline
  and the chapter isn't downloaded), the tablet's own voice reads it. A download of a chapter that isn't online yet
  fails quietly and can be repeated later.
- When the tablet's own voice reads a chapter, it first prepares the whole chapter (a few seconds,
  longer for very long chapters such as Psalm 119), so "Loading…" shows briefly.
- If the internet drops in the middle of a streamed chapter, that chapter stops with an error; pressing
  Play again resumes when the connection is back (or download the book for offline).
- Downloads use Android's DownloadManager; progress shows in the notification shade. There is no
  "delete downloads" button yet (use *Settings → Apps → Grandpa Audio → Storage → Clear storage*,
  which also resets saved positions).

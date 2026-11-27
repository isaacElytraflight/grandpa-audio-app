# Grandpa Audio

A simple, large-button Android app for listening to the **American Standard Version (ASV) Bible**
and five books by **Ellen G. White**, made for a listener with limited vision.

**Current release:** [v1.0.0](https://github.com/isaacElytraflight/grandpa-audio-app/releases/tag/v1.0.0)
on [github.com/isaacElytraflight/grandpa-audio-app](https://github.com/isaacElytraflight/grandpa-audio-app).
For the family tablet, install it with [Obtainium](OBTAINIUM.md) so later versions update themselves.
Release signing is documented in [SIGNING.md](SIGNING.md).


- One home screen ("Now Playing") with four kinds of huge buttons: **PLAY / PAUSE**, **Previous**,
  **Next**, **Back 30 sec**, and **Choose**.
- **Choose** opens big-button grids: *Library → Bible → book → chapter number*, or
  *Library → Ellen White book → chapter*.
- Every tap target is at least **120 dp** tall (Play/Pause is 170 dp); text is **32–52 sp**;
  yellow and white on black. TalkBack labels on every control; important changes are announced.
- Remembers where you stopped in every book and goes back there when the app opens
  (paused, so one press of Play continues).
- Keeps playing with the screen off (Media3 `MediaSessionService` foreground service),
  shows lock-screen / notification controls, and works with headset and Bluetooth buttons.
  Pauses automatically when headphones are unplugged.
- Streams over the internet, or plays a saved copy: **Download** buttons per Bible book, whole Bible,
  per Ellen White book, and **Download everything**. Files go to app-specific storage; no storage permission.
- Optional **"Bible – read by phone voice"**: the phone's built-in text-to-speech reads the
  public-domain ASV text (bundled, works offline).
- No accounts, no analytics, no ads. Permissions: `INTERNET`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` (keeps Wi‑Fi awake while streaming with the screen off),
  plus `ACCESS_NETWORK_STATE`, which the Media3 player library adds itself. No runtime permission prompts.

## Sources and public-domain notes

| What | Source | Status |
|---|---|---|
| ASV Bible audio, read by Ron Altman (129 MP3s, ~104 h) | LibriVox, Internet Archive item [`bible_asv_complete_2112_librivox`](https://archive.org/details/bible_asv_complete_2112_librivox) | LibriVox recordings are dedicated to the public domain; the ASV (1901) text is public domain |
| Steps to Christ (13 ch.) | [`steps_to_christ_1001_librivox`](https://archive.org/details/steps_to_christ_1001_librivox) | Public domain (LibriVox) |
| The Desire of Ages (87 ch.) | [`desireofages_1812_librivox`](https://archive.org/details/desireofages_1812_librivox) | Public Domain Mark 1.0 |
| The Great Controversy (45 parts) | [`greatcontroversy_1510_librivox`](https://archive.org/details/greatcontroversy_1510_librivox) | Public domain (LibriVox) |
| Christ's Object Lessons (32 parts) | [`christsobjectlessons_1803_librivox`](https://archive.org/details/christsobjectlessons_1803_librivox) | Public domain (LibriVox) |
| Education (35 ch.) | [`education_1502_librivox`](https://archive.org/details/education_1502_librivox) | Public Domain Mark 1.0 |
| ASV text for text-to-speech | [eBible.org eng-asv](https://ebible.org/eng-asv/) (`eng-asv_readaloud.zip`) | Public domain ("Copy freely") |

The app streams the **64 kbps** MP3 variants from `https://archive.org/download/<item>/<file>`.
No audio is bundled in the APK (the APK is ~9 MB, mostly the ASV text for text-to-speech).

### How the ASV index was built (the 129 files are multi-chapter)

The ASV recording is 129 files, each covering several chapters (file 1 = Genesis 1–14).
`tools/build_index.py` reads the real Internet Archive metadata
(`https://archive.org/metadata/bible_asv_complete_2112_librivox`, saved in `tools/meta/`) and parses each
file's title, e.g. `001 - Genesis 1-14`, `044 - Ezra` (whole book), `082 - Obadiah 1`.
It then checks the result against the standard 66-book / 1,189-chapter list and **fails** if any chapter
is missing, duplicated, or out of order. The same script reads the chapter lists of the Ellen White
items. Output: `app/src/main/assets/library.json` (with file sizes and durations).
`tools/build_asv_text.py` repacks the eBible.org text into `app/src/main/assets/asv_text.zip`.

To regenerate: `python3 tools/build_index.py --fetch && python3 tools/build_asv_text.py`.

When a Bible chapter is chosen, the app plays the file that contains it and says/shows, for example,
"You picked chapter 3. This recording starts at chapter 1 and goes to chapter 14."
(It does not seek inside the file to the exact chapter, since the files have no chapter markers.)
Next / Previous move between files; the whole Bible is one continuous playlist, so it keeps going
into the next book on its own.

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
4. Run `adb install -r app/build/outputs/apk/debug/app-debug.apk`
   (or `adb install -r grandpa-audio.apk`). `adb` is in the Android SDK `platform-tools`.

**Option B – copy the APK:**
1. Copy `grandpa-audio.apk` to the tablet (USB file transfer, Google Drive, or email it to yourself).
2. Open it with the tablet's *Files* app. When asked, allow **Install unknown apps** for that app.
3. Tap **Install**.

**First-time setup tips:** open the app on Wi‑Fi, press **Choose → Download everything** (about 4.7 GB;
the Bible is ~2.8 GB, the five Ellen White books ~2 GB) or download just the books he listens to. Consider *Settings → Accessibility* to set a
larger display size, and turn off battery optimization for the app if playback stops on its own.

## Project layout

```
app/src/main/java/app/grandpaaudio/
  MainActivity.kt     screens (Now Playing + big-button grids), downloads UI, TTS mode
  PlaybackService.kt  Media3 ExoPlayer + MediaSessionService; saves position; headset resume
  Library.kt          index model, chapter→file lookup, labels, next/previous (pure Kotlin, unit-tested)
  Data.kt             asset loading, offline storage + DownloadManager, saved positions, MediaItems
  TtsReader.kt        text-to-speech fallback
  GridAdapter.kt      big-button grid
app/src/main/assets/  library.json (index), asv_text.zip (ASV text for TTS)
app/src/test/         LibraryTest.kt
tools/                build_index.py, build_asv_text.py, meta/ (saved archive.org metadata)
```

## Known limits

- Debug build only (signed with the debug key). For the Play Store you'd need a release signing key.
- Picking a Bible chapter starts at the beginning of the multi-chapter file that contains it.
- The text-to-speech mode runs in the app screen, not the background service; it works best with the
  app open and doesn't use headset buttons.
- Downloads use Android's DownloadManager; progress shows in the notification shade. There is no
  "delete downloads" button yet (use *Settings → Apps → Grandpa Audio → Storage → Clear storage*,
  which also resets saved positions).

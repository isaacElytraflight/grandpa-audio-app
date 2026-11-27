# Installing Grandpa Audio with Obtainium (for automatic updates)

[Obtainium](https://github.com/ImranR98/Obtainium) is a free, open-source app that watches a GitHub Releases page and installs updates. This is the recommended way to keep Grandpa Audio current on the family tablet without plugging it in each time.

Repo to add: **https://github.com/isaacElytraflight/grandpa-audio-app**

Setting names below are taken from the official Obtainium wiki ([How Apps are Tracked](https://wiki.obtainium.imranr.dev/app_tracking/), [UI Overview](https://wiki.obtainium.imranr.dev/ui_overview/)) and the [Obtainium README](https://github.com/ImranR98/Obtainium/blob/main/README.md), as of 26 Nov 2026. Anything not confirmed there is marked **unverified**.

## 0. Uninstall the old test (debug) build first

The first APK that was sideloaded was signed with Android's temporary debug key. Android will **not** update it with this release, because the signatures are different.

On the tablet: **Settings → Apps → Grandpa Audio → Uninstall**. This also removes any audio already downloaded and the saved listening places. After Obtainium installs the signed 1.0.0 build, later updates keep those.

If Grandpa Audio is not on the tablet yet, skip this step.

## 1. Install Obtainium

1. On the tablet, open https://github.com/ImranR98/Obtainium/releases in a browser and download the latest APK (the official README points here).
2. Open the downloaded file. When Android asks, allow that app (usually *Files* or *Chrome*) to **install unknown apps**, then install Obtainium.
3. Optional but recommended: check Obtainium's signing certificate against the SHA-256 published in its README:

   `B3:53:60:1F:6A:1D:5F:D6:60:3A:E2:F5:0B:E8:0C:F3:01:36:7B:86:B6:AB:8B:1F:66:24:3D:A9:6C:D5:73:62`

   (Obtainium also has an F-Droid / IzzyOnDroid build with the same certificate, thanks to reproducible builds.)

4. The first time Obtainium installs another app, Android will ask you to allow Obtainium itself to install unknown apps. Allow it.

## 2. Add Grandpa Audio

1. Open Obtainium. On the Apps page, tap the **add** button (the official wiki: "Add App and Settings are opened from it using the add button and the gear icon in the top bar").
2. In the source URL field, paste:

   `https://github.com/isaacElytraflight/grandpa-audio-app`

   Obtainium should detect **GitHub** as the source (the wiki says any GitHub URL that contains the repo is accepted and will be trimmed to the repo URL).
3. Leave the defaults unless you need them. There is only one APK on each release, which is what silent background installs require.
4. Add the app, then install Grandpa Audio from that Obtainium entry. **The first install has to be done by Obtainium** — the official wiki says a silent update is only allowed if "the currently installed version of the app must have been installed by Obtainium."

## 3. Turn on background checks and silent installs

In Obtainium, open **Settings** (gear icon) → **Updates** (a sub-page on the Settings page, per the official UI overview):

- Set a background update-checking interval. The official wiki describes this as controlling "the frequency of these update tasks" / "The update interval controls when Obtainium checks for new releases." The exact on-screen label of the interval control may read like "Background update checking interval" — treat that wording as **unverified** if your Obtainium version differs; the Updates page is the right place.
- Turn **on** **"Enable background silent installs"**. This name is from the official wiki. Background checks and silent installs are controlled separately; both need to be on for unattended updates.
- Optional, also from the official wiki: turn on **"Check on start"** so Obtainium also checks whenever it is opened.

On the Grandpa Audio entry, do **not** enable **"Exempt from background updates"** (official wiki wording; some versions add "(if enabled)"). That switch would stop silent updates for this app only.

## 4. Android 12 and newer: silent updates

With the default System installer, the official wiki says a background update installs silently only when **all** of these are true:

- The tablet is on **Android 12 or higher**
- The app targets a recent Android API level (Grandpa Audio targets API 35)
- The install already on the tablet was done by Obtainium
- **"Enable background silent installs"** is on, and the app is not exempted
- Obtainium can narrow the release to a **single APK** (this project attaches one file, `grandpa-audio-vX.Y.Z.apk`)

On older Android, Obtainium can still check and notify, but someone may need to tap **Install**. The official wiki also notes that background installs are best-effort: success may only be confirmed the next time Obtainium is opened.

## 5. Battery optimization (reliability tip)

The official wiki: background checking uses Android's WorkManager and "may be delayed by some OEMs' battery optimisation policies; **disabling battery optimization for Obtainium** can improve reliability."

The exact Settings path varies by tablet and is **unverified** here. A common route is **Settings → Apps → Obtainium → Battery → Unrestricted** (or "Not optimized"). If updates are late, start there.

## After this one-time setup

You should not need the tablet again for ordinary updates. A new GitHub release with a higher `versionCode`, signed with the same key, is enough. See [SIGNING.md](SIGNING.md) for how to ship one.

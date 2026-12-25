<div align="center">

# Swipe Clean

**Clean your gallery by swiping, like Tinder.**<br>
Swipe right: keep · Swipe left: add to the delete list · Up: favorite · Down: details

[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white)](#install)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)](#build-it-yourself)
[![No internet permission](https://img.shields.io/badge/internet%20permission-none-success)](#privacy)
[![No ads or tracking](https://img.shields.io/badge/ads%20%2F%20tracking-none-success)](#privacy)

[**Download (APK)**](../../releases/latest) · [Install](#install) · [How deletion works](#how-deletion-works) · [FAQ](#faq-and-troubleshooting) · [Türkçe](README.md)

</div>

---

> The app interface is available in **Turkish and English** (Settings → Language; "System" follows your phone's language).

## What is it?

Go through thousands of photos and videos quickly by swiping instead of opening each one.
What you keep stays put, what you swipe left collects in a **Delete list**, and you make the final call.
Nothing is deleted without your confirmation. The app works fully offline.

## Features

**Swipe to clean**
- Right: keep · Left: delete list · Up: favorite (can be switched to "look later" in settings) · Down: details
- Instant undo, double-tap and pinch zoom
- Videos play automatically (can be turned off), GIFs play
- **Live / Motion Photos:** Google "Motion Photos", the short videos that Samsung / Honor / Huawei / Xiaomi and similar brands embed in the JPEG, and iPhone "photo + short .MOV" pairs get a **LIVE** badge. A card plays once, muted, when it opens (can be turned off), and you replay it any time by tapping the badge. Paired iPhone files count as one photo and are deleted together (can be turned off in settings)
- **A file that cannot be opened never leaves a black screen:** the preview is tried in several ways. If the phone still cannot open it, the reason is shown, an **Open in another app** button appears, and you can still decide on the file

**Organize and sort**
- Sort by largest to smallest, newest to oldest, oldest to newest, album, file type
- Month-by-month grouping; ready-made categories: camera, screenshots, downloads, WhatsApp, favorites

**Smart tab**
- Duplicate photos and videos, similar photos, possibly blurry ones, black/blank images
- Large photos and videos, long videos, files older than 2 years, low-resolution ones
- Note: similarity and blur detection are estimates; every decision is yours. Video comparison uses sampling and is not 100% exact.

**Space gained and statistics**
- Space gained after deleting: *expected* (file sizes) and *measured* (the real increase of free space on the phone) are shown separately
- Cleaning history and statistics
- Daily goal: set a goal such as "500 files a day"; the app estimates the finish day and shows your streak, completed and missed days

**Phone cleaner**
- Junk scan: thumbnail caches, temporary and log files, unfinished downloads, old APKs. You choose from the list before anything is deleted
- App caches: the **cache size of every app** (not their data) and a "clean one by one" guide
- Clear Swipe Clean's own cache

**Appearance and language**
- Dark, light or a **fully custom theme:** adjust every color one by one (color code or sliders), solid or gradient colors (8 directions, 2 or 3 colors), ready-made themes. Color choices that would make text unreadable are flagged before you apply them
- **Turkish and English** interface (Settings → Language; "System" follows your phone's language)

**Also**
- Move to trash (recoverable for 30 days) or delete permanently
- Fully offline

> For what version 1.2.0 does **not** have yet, see the [Roadmap](#roadmap).

## Install

Requirements: Android 11 or later. (Tested device: Honor 90, Android 15.)

1. Download **SwipeClean.apk** from the [Releases page](../../releases/latest).
2. Tap the downloaded file and choose **Install**. If the phone asks you to allow installing from this source, allow it for your browser (Chrome etc.).
3. Open the app and grant gallery access. Choose **"Allow all"**. (If you choose "Selected photos", the app only sees those.)

**Updating:** install the new APK the same way; it installs over the old one and your decisions and statistics stay.
Releases signed with the same key (the certificate fingerprint is in the release notes) install over each other. If an older test build was signed with a different key, you need to uninstall it once on that first switch.

### Permissions and why

| Permission | What for | Required? |
|---|---|---|
| Photos and videos | Read your gallery and (with your approval) clean it | Yes |
| All files access | "Phone cleaner": scan for junk temporary files | No, skip it if you like |
| Usage access | Read the cache size of each app | No, skip it if you like |
| See installed apps | Show app names and icons in the cache list | No (only for that list) |

None of them gives internet access; the app has **no internet permission** (check `AndroidManifest.xml` yourself).

## Warnings you may see while installing

Swipe Clean is not on the Play Store, so Android may show extra warnings. These are normal for any app from outside the Play Store. We do **not** try to hide or switch off the warnings, and we do not suggest turning Play Protect off.

| What you see | What it means | What to do |
|---|---|---|
| "Play Protect hasn't seen this app before, send it for scanning" | The app is new and came from outside the Play Store | **Send for scanning** (or "Install anyway") |
| "Install unknown apps" permission | Needed to install a file downloaded in your browser | Allow it for your browser |
| Your phone maker's security scan (e.g. Honor Phone Manager) says "new/unknown app" | Maker scanners warn about anything they don't recognize | Let the scan finish, then "Install anyway" if nothing is found |
| "Restricted setting" (Usage access switch is greyed out) | Android 15 protects this permission for apps installed outside the Play Store | Steps below |

**If "Restricted setting" appears (Android 15):**
1. In the app go to *Phone cleaner → App caches → Grant usage access* and try to switch it on (it will be blocked).
2. Open *Settings → Apps → Swipe Clean*, tap the **⋮** menu at the top right and choose **"Allow restricted settings"**.
3. Go back and switch *Usage access* on again.

This does not mean the app is harmful; Android simply adds this protection for apps that come from outside the Play Store. The app requests **none** of the "restricted" powers such as Accessibility, notification listening or drawing over other apps.

**Why you can trust it:** the whole source code is in this repository; there is no internet permission; there are no ads or trackers; every release is signed with the same key (the fingerprint is in the release notes).

**About developer verification:** Google is introducing "developer verification" to Android (in some countries in 2026, worldwide in 2027). Developers of apps distributed outside the Play Store will need to register; a "limited distribution" account that does not require identity verification is planned for students and hobbyists. For up-to-date information see the official page: <https://developer.android.com/developer-verification>

## How deletion works

1. Files you swipe left are **not deleted immediately**; they go to the "Delete list".
2. Select what you want in the list and tap **Delete…**, then choose one of two options:
   - **Move to trash:** recoverable for 30 days. Space is freed when the trash is emptied.
   - **Delete permanently:** cannot be undone, space is freed immediately.
3. Android asks for confirmation with its own dialog. If you decline, nothing happens.
4. **The result is verified.** Before saying "deleted", the app checks that the file has really left the gallery. If it cannot be sure (for example because Android restricted access), it **keeps the file in the list** and tells you why.

## Privacy

- Your photos and videos **never leave** the phone: the app has no internet permission.
- No ads, analytics or tracking. The only external library is Glide (image previews, open source).
- Your decisions (keep/delete/favorite), statistics and analysis results live only in the app's data on the phone. They disappear when you uninstall or use "Reset everything" in settings. They are not included in backups either.

## FAQ and troubleshooting

**Deleted files are still in the gallery.**
Read the result screen: the app now verifies that files are really gone and tells you why if they are not. If it says "I could not be sure", your gallery access is probably limited: *Settings → Apps → Swipe Clean → Permissions → Photos and videos → Allow all*.

**I moved files to trash but no space was freed.**
That is normal. Trashed files still take up space; it is freed when you delete them from the trash or after 30 days.

**Only a few photos are visible.**
Gallery access was granted as "selected photos". Set it to *Allow all* as above.

**The app cache list is empty or Usage access will not turn on.**
See the [restricted setting steps](#warnings-you-may-see-while-installing).

**A video shows a black screen or says it "could not be played".**
Swipe Clean uses your phone's own video and image decoders; a format the phone cannot open (for example some HEVC/AV1 or 10-bit HDR videos on an older phone) cannot be opened by the app either. In that case, instead of a black screen you get the reason and an error code, plus an **Open in another app** button. You can still swipe to keep or delete the file.

**A Live Photo does not play, or there is no "LIVE" badge.**
The badge appears only when the file really contains an embedded video (or when there is an iPhone photo + short video pair). If the camera saved an ordinary photo, or the video part was trimmed away, there is no badge. In settings you can change "Play Live Photos automatically" and "Count paired files as one photo".

**My custom theme will not apply, or the colors look too faint.**
If text color is too close to the background the app warns you and offers "Make the text colors automatic"; when readability is seriously broken, "Apply" stays disabled. You can always go back with *Return to the standard theme* on the theme screen.

**Why can't it clear every app's cache with one tap?**
Since Android 11 no app can clear another app's cache on its own. The shortest options Swipe Clean offers are opening your phone maker's own cleaner (if there is one) or the "clean one by one" guide. The amount cleaned is measured, not estimated.

**"App not installed / conflict" when installing a new version.**
The old version was installed with a different signature. Uninstall it once, then install the new one. Later versions install over each other.

## Roadmap

Not available yet, planned (no order or dates promised):
- "Together": review the gallery in the same room with friends (voice, end-to-end encrypted)
- Storage analysis (large files, folder map), app and battery center
- File manager, encrypted vault, video compression, report export

Use the **Issues** tab for ideas and bug reports.

## Build it yourself

Requirements: JDK 17, Android SDK 35.

```bash
./gradlew assembleDebug      # APK: app/build/outputs/apk/debug/app-debug.apk
```

For automatic builds on GitHub see [docs/YAYINLAMA.md](docs/YAYINLAMA.md) (Turkish).

## Project structure

```
.
├── .github/workflows/build.yml     unpacks the zip, builds the APK, publishes it to Releases
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── kotlin/com/swipeclean/app/   app code (single package)
│       └── res/                         icon and theme
├── docs/                           guides
├── gradle/wrapper/                 Gradle wrapper
├── CHANGELOG.md · LICENSE · README.md · README.en.md
└── build.gradle.kts · settings.gradle.kts · gradle.properties · gradlew
```

The code is plain Kotlin that builds screens programmatically: no XML layouts, no Compose, no AndroidX code of its own; the only dependency is Glide.

## License

[MIT](LICENSE)

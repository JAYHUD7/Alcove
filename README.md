# Alcove

A game frontend and Home launcher for Android handhelds. It puts emulated games, native ports
and Android games in one place, with five layouts, HD artwork and console-style motion.
It is built from a lightweight Kotlin core with no third-party libraries, plus a web UI in
`/sdcard/Alcove/` that you can edit without rebuilding.

## Install

1. Download `Alcove-<version>.apk` from the [Releases](../../releases) page, on the device or on a PC.
   (To get updates automatically, add this repository to [Obtainium](https://github.com/ImranR98/Obtainium).)
2. Open it and allow your browser or file manager to install apps when Android asks.
3. Start Alcove and allow **All files access**. It needs it to find your games; nothing leaves the device.
4. That's it: Alcove finds your game folders, links each system to an emulator you have installed and
   fetches artwork. New games and folders are picked up every time it starts.
5. Optional: Settings › System › *Use Alcove as the home screen*.

Requires Android 11 or newer. Made on an AYN Odin 3, and works on other handhelds and phones of any screen shape.

## Build

```bat
gradlew assembleRelease        :: signed release APK (needs ../alcove-signing/, see below)
```

Release builds are signed with the key in `../alcove-signing/` (outside the project, never committed).
**Keep a backup of that folder**: without it, installed copies can't be updated. Without the folder,
release builds still build, unsigned.

For development:

```bat
build_and_install.bat          :: build the debug APK, install it on the device, launch it
build_and_install.bat home     :: same, and make Alcove the default Home app
build_and_install.bat ui       :: no build: push the stock UI files (overwrites your edits)
```

The script needs the Android SDK (platform 36) and a JDK. It finds Android Studio's bundled `jbr`
automatically. If several devices are connected, set `ADB_SERIAL`.

## Using it

| Button | Action |
|---|---|
| D-pad / stick | Move |
| A | Play (apps open instantly) |
| B | Back |
| X, or hold on touch | Options: favorite, details, open emulator, play with…, port of…, cover, rename, hide, uninstall (apps) |
| Y | Surprise me on Home (a reel of your games stops on one to play); Search everywhere else |
| L1 / R1 | Home · Systems · Achievements (when signed in) · Apps · Search |
| L2 / R2 | On Home: All · Continue · Favorites · New. In lists you open: jump a letter in A–Z lists (a big letter shows where you are), a page in play-order lists |
| Start | Settings |
| Select | Profile: play time, activity, completed games |
| R3 | Game details |

**Layouts:** five, in Settings › Look & feel (also interface size, background, sounds, vibration, launch animation):

| Layout | |
|---|---|
| Spotlight | The selected game fills the screen, with a row of games below |
| Covers (default) | One box at a time, big and centred, on a reflective floor |
| Library | A sidebar of systems and a grid |
| Calm | A quiet row of boxes on a soft wash of the selected game's colour |
| Index | Titles set large like a book's index, the box beside them |

**Finding games:** Alcove recognises games by their contents, not just their folder names: a `.iso`,
`.chd`, `.cue`, `.rvz`, `.cso`, `.pbp` or `.zip` is identified as GameCube, Wii, PS1, PS2, PSP, Saturn, Sega CD,
Dreamcast and so on from its header. Folders you remove in Settings › Library stay removed.

**Low power mode** (Auto / On / Off): simpler effects and 60 Hz. Auto turns it on for entry-level graphics
chips, under 4 GB of memory, or while Battery Saver is on.

**Launching:** the selected cover opens into the game's art, its logo settles, and the screen
fades to black. Android's own app-opening animation and icon splash are switched off, so the game
appears straight out of the black. Coming back goes straight to home, with no animation.

**Sorting:** Settings › Library › Sort games, or Options › Sort games: Automatic (Home by last played, systems
A–Z), A–Z, Most played or Newest.

**Multi-disc games** (`… (Disc 1)`, `… (Disc 2)` without an `.m3u`) are one game. It starts the disc you played last;
Options › Choose disc picks another. Play time counts all discs.

**Backups:** favourites, play time, hidden games, renames and emulator choices (which live in the app's private
database) are copied to `/sdcard/Alcove/data/backup.json` a moment after they change, and come back by themselves
after a reinstall or Clear data (Settings › System › Backup). **Save backups** zip your emulator saves (RetroArch,
PPSSPP, DuckStation, Dolphin, DraStic, melonDS, 3DS, Vita3K, Flycast, ScummVM folders on shared storage, plus save
files next to your games and Alcove's settings) into `/sdcard/Alcove/Backups/Saves <date>.zip`, weekly and on demand,
keeping the newest five. Restore puts back only missing saves, or everything (your current saves are zipped first).
Saves inside `Android/data` can't be read by any app since Android 11, so emulators that keep them there (ARMSX2,
recent Dolphin builds and others) aren't covered; use their own export.

**Session summary:** coming back from a game played for 5 minutes or more shows how long you played (Settings ›
System; on by default).

**Scrolling:** hold a direction and it speeds up the longer you hold (d-pad and stick alike).

**Touch:** everything works by touch too. Swipe through rows, grids and menus (whatever is under your
finger follows it, and a flick keeps going); tap a game to select it and tap again to play; hold for
Options; tap any button or hint at the bottom of the screen. Settings and Details get a close button
once you touch the screen.

**Sounds:** three styles, picked in Settings › Sounds (on/off, then Soft · Tactile · Retro; Soft is the default); choosing one plays a short preview.
`tools/make_sounds.py` renders them into `assets/ui/sounds/<style>/*.wav`.
Your own: make a folder in `/sdcard/Alcove/sounds/` (e.g. `sounds/mine/`) with files named after the sound they
replace (`move`, `select`, `back`, `tab`, `open`, `toggle`, `heavy`, `error`, `launch`, `return`; wav/mp3/ogg/m4a/flac).
It appears in Settings › Sound style; any sound you leave out uses Soft. `sounds/README.txt` on the device explains it too.

**RetroAchievements:** sign in with your username and Web API key (Settings › Achievements; the key is picked up
from the clipboard when you copy it on the website). Each game is matched to its achievement set: cartridge systems
by the official RetroAchievements hash of the file, disc systems by title. An Achievements tab then shows your
profile, progress for every game and your recent unlocks. Details has each game's full list. Coming back from a
game with new unlocks shows a trophy card. Achievements themselves unlock in the emulator, so sign in there too.

**Profile** (Select): total play time, games played and completed, a 26-week activity grid, time per system,
most played games and recent badges. It works without an account. Mark any game as completed from its Options.

**Updates:** Settings › System › Updates checks this repo's latest GitHub release (`api.github.com`, no account).
Update downloads it (progress bar), checks the SHA-256 digest GitHub lists and that it's signed with the same key as
the installed Alcove, then shows Ready. Done installs it with a PackageInstaller session (no prompts: Alcove is its own
installer of record after the first time, which uses Android 14+ pre-approval) and `UpdatedReceiver` reopens Alcove
the moment it's in; as the home app it may start itself from the background. Left alone, it installs ~20 s into your
next game instead, behind the game. Automatic checks can be switched off in Settings › System.

**Games without box art** get a case of their own: the system's colour band and logo, the year and the title.

## Where things come from

| What | Source | Needs |
|---|---|---|
| Box art, logos, screenshots | libretro-thumbnails (exact edition match) | nothing |
| HD fan art, HD boxes, logos | TheGamesDB, via a bundled 2.5 MB index (`assets/artindex.bin`) | nothing |
| Game info | libretro-database | nothing |
| Port identity and art | Recompa's public catalog (`recompa.app/index.json`, cached, refreshed every 12 h) | nothing |
| Extra art for PC/Android games | SteamGridDB | optional API key |
| Achievements, profile, badges | RetroAchievements Web API (`api-docs.retroachievements.org`) | free account + Web API key |
| Console logos | Wikimedia Commons, rendered from `tools/logos/*.svg` by `tools/render_logos.py` into `assets/ui/logos/` | nothing |

Rebuild the TheGamesDB index with `python tools/build_art_index.py <database-latest.json>`.

**Ports:**
- Each port is recognised by its package name through Recompa's catalog.
- If you own the game's disc image, the port links to it: the image is hidden and the port uses
  your disc's cover.
- Name and initial matching, plus Options › Port of…, cover anything the catalog doesn't know.
- Community decompilation builds (for example pokeemerald) are recognised as their real game.

## Setup helpers (Settings)

- **Drivers:** detects the GPU, recommends a Turnip or Qualcomm build from AdrenoToolsDrivers,
  downloads it to Download › Alcove and shows where to install it in each emulator.
- **BIOS:** checks the systems in your library. It never downloads BIOS files. Standalone emulators
  that keep a private copy (ARMSX2, DuckStation…) are never flagged as missing.

## Power and performance

- **Idle:** 0 % CPU on the home screen. The display drops to 60 Hz after 4 s without input and
  returns to 120 Hz on any button or touch.
- **Background:** the WebView and its timers pause while a game runs or the screen is off.
  There are no wake locks.
- **Memory:** images are resized natively to the size they're shown (`/_img/<px>/<path>`, WebP
  cache), and only the covers near the screen are built.

## Code map

```
app/src/main/kotlin/app/alcove/
  MainActivity.kt    WebView host, file server (https://odin.local/), input, refresh rate, pause/resume
  OdinBridge.kt      window.OdinBridge: everything the UI can call
  Library.kt         systems, Smart Scan, ROM scanning, the item feed
  AppRepository.kt   installed apps, port/app classification, app launching
  GameLauncher.kt    emulator profiles → intents; seamless hand-off (fromBlack)
  Scraper.kt         libretro, TheGamesDB (ArtIndex), Recompa, SteamGridDB, ScreenScraper
  RecompaCatalog.kt  port identification (slim cache)
  ImageResizer.kt    on-demand resized images
  GameDb.kt          SQLite: games, info, media, play stats, overrides
  RetroAchievements.kt  sign-in, ROM hashing and matching, progress, per-game achievements (cached)
  Updater.kt         in-app updates from GitHub Releases (check, download, verify, pre-approve, install)
  UpdatedReceiver.kt reopens Alcove right after an update you finished with Done
app/src/main/assets/ui/   index.html, style.css, app.js, platforms.json, emulators.json, fonts/, logos/
tools/build_art_index.py  builds the TheGamesDB index
```

## Credits

Artwork from libretro-thumbnails, TheGamesDB, SteamGridDB and IGDB; game information from libretro-database
and ScreenScraper; ports identified with Recompa's catalog; console logos from Wikimedia Commons;
achievements and badges from RetroAchievements; the Inter typeface by Rasmus Andersson (SIL Open Font License 1.1, `assets/ui/fonts/OFL.txt`).

Game, console and company names and logos belong to their owners. Alcove isn't affiliated with or
endorsed by any of them, and it doesn't include or download games or BIOS files.

## License

Alcove is released under the MIT License (see `LICENSE`). The bundled Inter typeface keeps its own
SIL Open Font License 1.1.

## Known limits

- Some ports (Ratchet & Clank, NFSMW, Strikers) only start through their own launcher screen.
  A frontend can't skip it.
- ScreenScraper works with your own account; its developer ID isn't included yet.
- A Saturn, Sega CD, 3DO or Neo Geo CD game stored as `.chd`, an arcade `.zip` or a `.7z` is only found in a
  folder named after its system (their contents can't tell them apart reliably).
- Emulator profiles other than ARMSX2 and RetroArch follow each emulator's documented launch
  format, but haven't been tested on a device.

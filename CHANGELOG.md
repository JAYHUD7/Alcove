# Changelog

## 1.4.1

- **Smooth everywhere, at 60 Hz as well as 120 Hz.** Scrolling every screen (all five Home layouts, Systems, Apps,
  Achievements, Settings and the lists) now glides at an even pace when you hold a direction, instead of surging
  on each step. Index turns as one drum.
- Backgrounds are blurred once and saved, rather than blurred by the GPU on every frame, so changing game no longer
  costs frames.
- Covers and Spotlight load their pictures before they slide into view, and game logos load at screen size instead
  of their full original size.
- Covers shows smaller covers while you scroll fast and sharpens them when you stop.

## 1.4.0

- **Surprise me:** press Y on Home (or the button next to Play and Options, or Search › Surprise me) and a reel of
  your games spins and slows to a stop on one, favouring games you haven't played lately. A plays it, Y spins again.
- **Home filters in every layout:** All · Continue · Favorites · New under the tabs, switched with L2 / R2 or a tap.
  New lists games added in the last month that you haven't played yet.
- **Sort games:** Automatic, A–Z, Most played or Newest (Settings › Library, or Options on any game). Letter jumps
  follow A–Z.
- **Multi-disc games are one game,** starting the disc you played last. Options › Choose disc picks another.
- **Backup:** favourites, play time, hidden games, renames and emulator choices are saved to
  `Alcove/data/backup.json` and come back by themselves after a reinstall. Settings › System › Backup.
- **Save backups:** your emulator saves, zipped into `Alcove/Backups` every week or on demand (newest five kept),
  with a safe restore. Saves inside Android › data can't be reached by any app and aren't included.
- **Session summary:** a note of how long you played when you come back (5 minutes or more; can be turned off).
- Coming back from a game goes straight to home, with no closing animation.

## 1.3.2

- **Updates fixed:** Done now reliably reloads into the new version. Two bugs could leave the screen black: the
  background download and Update could write the same file at once, and Alcove lacked Android's permission to update
  itself without a prompt (`UPDATE_PACKAGES_WITHOUT_USER_ACTION`).
- If Android still wants to ask, Alcove shows the question when you pressed Done, and never during a game (it tells
  you afterwards instead). The update screen never stays black: it fades back in and says what happened.
- The Updates screen always asks GitHub fresh.

## 1.3.1

- **Signing back in to RetroAchievements is pre-filled.** Alcove remembers your username (not your key) in the
  Alcove folder, so even after a reinstall the sign-in opens with your name filled in, and the key fills itself in
  from the clipboard. Signing out forgets it. Updates never sign you out.

## 1.3.0

- **Updates that just happen.** Settings › System › Updates › Update plays Alcove's own update scene: the download
  with a progress bar, a check that it's genuine, then **Ready**. Press Done and Alcove reloads into the new version
  in a moment, with no Android screens, and welcomes you back. Leave it instead and it installs quietly during your
  next game.
- The very first in-app update asks Android once to let Alcove update itself. After that, there's nothing to
  approve.
- Play sessions survive Alcove being restarted while you play.

## 1.2.1

- **Updating no longer asks which home app to use.** Updates now install through Android's own installer screen,
  which stays in front while Alcove is replaced, then brings you straight back. (Coming from 1.2.0, the prompt may
  show one last time, because 1.2.0 does that update.)

## 1.2.0

- **Updates inside Alcove:** Alcove checks this project's GitHub releases a few times a day (no account needed) and
  tells you once when there's a new version. Settings › System › Updates shows what's new and installs it: the
  download is checked against GitHub's fingerprint and must be signed with the same key as your Alcove, then
  Android asks you to confirm. Automatic checks can be switched off.

## 1.1.0

- **RetroAchievements, built in:** sign in with your username and Web API key (Settings › Achievements). Every game is
  matched to its achievement set, using the official file hash for cartridge systems and the title for disc systems.
  Details shows your progress and an Achievements screen with every badge. Coming back from a game with new unlocks
  brings up a trophy card.
- **Achievements tab:** once you're signed in, an Achievements tab appears between Systems and Apps. It shows your
  RetroAchievements profile, a card with progress for every game that has achievements, and your recent unlocks.
  X opens the account options.
- **Profile** (Select, or the picture top right): total play time, games played, games completed, achievements, a
  26-week activity grid, play time by system, your most played games and your recent badges. It works without an
  account too.
- **Mark as completed** in a game's Options. Beaten or mastered sets on RetroAchievements count automatically.
- **Reinstalling is smoother:** a fresh install always runs setup (your settings live in the Alcove folder, so setup
  used to be skipped), and artwork already in the Alcove folder is linked again instead of being lost. Settings ›
  System › Run setup again starts it over whenever you like.

## 1.0.0

The first release.

- **One place for everything:** emulated games, native ports and Android games, with HD box art, logos and
  fan art fetched automatically.
- **Five layouts:** Spotlight, Covers, Library, Calm and Index.
- **Finds and links games by itself:** game folders are discovered on every start, files are recognised by
  their contents (`.iso`, `.chd`, `.cue`, `.rvz`, `.cso`, `.pbp`, `.zip` …), and each system opens in an
  emulator you have installed.
- **Native ports:** recognised through Recompa's catalog, linked to your own disc images.
- **Console feel:** controller-first navigation, accelerating scroll, letter jumps, a launch animation
  into the game and back, sounds (Soft, Tactile, Retro or your own) and vibration. Full touch support too.
- **Light on battery:** 0 % CPU when idle, 60 Hz when nothing moves, smooth at 60 and 120 Hz, and a low
  power mode for weaker devices.
- **Any screen:** 16:9, 20:9, 16:10, 3:2, 4:3, square.
- **Setup helpers:** GPU driver recommendations and a BIOS check (never downloads BIOS files).
- **A guided first run:** one switch for file access, then Alcove finds your games and shows what it found
  system by system, tidies the library, matches every system to an emulator you have, and lets you pick a
  layout. Box art downloads while you go, so home looks complete the moment it opens.
- **A clean library:** duplicate copies of a game are hidden (the one you've played, or the best named, stays), and
  a native port takes the place of the emulated game it replaces. Both can be switched off in Settings.
- **Your emulators, your choice:** a standalone emulator is preferred over RetroArch when you have one. Per game
  or for a whole system, a menu lists only the emulators installed on your device, plus "Ask every time" and a
  way to get another. 44 emulators are known, including My Boy!, ePSXe, Citra, MAME4droid and Kenji-NX.
- **Comfortable to watch:** no flashing anywhere, and the screen holds one refresh rate through animations.

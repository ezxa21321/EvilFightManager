<p align="center">
  <img src="docs/banner.png" alt="Less Manager" width="100%">
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 21">
  <img src="https://img.shields.io/badge/Material-3-6750A4?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material 3">
  <img src="https://img.shields.io/badge/status-early-orange?style=for-the-badge" alt="Early version">
</p>

<p align="center">
  A dual-pane file manager for Android, styled with Material 3.
</p>

---

## About

**Less Manager** shows two folders side by side, so moving files around takes a couple of taps. It opens archives like ordinary folders and has its own text editor, viewers, music player and APK installer, so most files never need another app. Version **1.1**, Android 10 or newer.

## Screenshots

<p align="center">
  <img src="docs/main.jpg" alt="Main screen with two panes" width="240">
  <img src="docs/editor.jpg" alt="Text editor" width="240">
  <img src="docs/encoding.jpg" alt="Encoding sheet" width="240">
</p>

<p align="center">
  <img src="docs/player-mini.jpg" alt="Music player, collapsed" width="360">
  <img src="docs/player.jpg" alt="Music player, expanded" width="360">
</p>

## Features

| Area | What you get |
|---|---|
| **Files** | Two panes with their own history, search, copy, move, rename, delete |
| **Navigation** | "Go to" sheet with breadcrumbs, editable path, storage usage, bookmarks and recent folders |
| **Access** | Root directory, optional root mode and shell access through Shizuku |
| **Archives** | Browse ZIP, RAR, 7z, TAR, APK, JAR and Minecraft Bedrock packs; extract and compress |
| **Editor** | Tabs, line numbers, syntax colors, undo and redo, formatting, paged view for huge text files |
| **Find and replace** | Match counter, match case, whole words, regular expressions |
| **Safety net** | Warning banner for code mistakes, unsaved drafts, diff view, notice when a file changes on disk |
| **Encodings** | Read and save in UTF-8, UTF-16, UTF-32, Cyrillic encodings and windows-1252 |
| **Scripts** | Run shell scripts with arguments, also as root |
| **Android tools** | APK installer, signing, app info editing, app extraction, XML, DEX and ARSC tools |
| **Music** | Island player at the top: folder playlist, seek bar, embedded cover art, notification controls |
| **Media** | Swipeable image viewer with crop, video, SVG and fonts |
| **Look** | Material 3, light and dark themes, Monet colors, font size, animations and falling snow |

## Good to know

- Files opened from inside an archive are copies; changes are not written back.
- DEX editing is limited to same-length ASCII strings.

> [!WARNING]
> Root mode can change system files and there is no recycle bin. A wrong change may stop the device from booting. Back up your data first.

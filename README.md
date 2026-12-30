<p align="center">
  <img src="docs/banner.svg" alt="Less Manager" width="100%">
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

**Less Manager** shows two folders side by side, so moving files around takes a couple of taps. It opens archives like ordinary folders and has its own editors, viewers, music player and APK installer, so most files never need another app. Version **1.1**, Android 10 or newer.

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
| **Files** | Two panes, history, editable path, search, copy, move, rename, delete, pinned files |
| **Access** | Root directory, optional root mode and shell access through Shizuku |
| **Archives** | Browse ZIP, RAR, 7z, TAR, APK, JAR and Minecraft Bedrock packs; extract and compress |
| **Editor** | Syntax colors, undo and redo, warning markers, paged view for huge text files |
| **Android tools** | APK installer, signing, app info editing, app extraction, XML, DEX and ARSC tools |
| **Media** | Music player with lyrics, swipeable image viewer with crop, video, SVG, fonts |
| **Look** | Light and dark themes, Monet colors, font size, animations and falling snow |

## Good to know

- Files opened from inside an archive are copies; changes are not written back.
- DEX editing is limited to same-length ASCII strings.

> [!WARNING]
> Root mode can change system files and there is no recycle bin. A wrong change may stop the device from booting. Back up your data first.

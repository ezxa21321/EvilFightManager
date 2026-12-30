# Less Manager

<p align="center">
  <img src="docs/banner.png" alt="Less Manager banner" width="100%">
</p>

<p align="center">
  <strong>A dual-pane file manager for Android with built-in tools for archives, code, apps and media.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/version-1.3-blue" alt="Version 1.3">
  <img src="https://img.shields.io/badge/Android-10%2B-green" alt="Android 10 and newer">
  <img src="https://img.shields.io/badge/platform-Android-brightgreen" alt="Android">
</p>

Less Manager is designed to make everyday file operations quicker. Browse two folders side by side, move files between them, work with archives as if they were folders, and use built-in tools without constantly switching between apps.

## Screenshots

The screenshots below show different parts of the app. Each image is labelled with the feature it demonstrates.

### File manager

<p align="center">
  <img src="docs/main.jpg" alt="Less Manager main screen showing the dual-pane file manager" width="280">
</p>

The main workspace. Browse two locations side by side, switch the active pane, and perform common file operations such as copy, move, rename and delete.

### Text editor

<p align="center">
  <img src="docs/editor.jpg" alt="Built-in text and code editor" width="280">
</p>

The built-in editor for text and source files, with syntax highlighting, tabs, line numbers and editing controls.

### Text encodings

<p align="center">
  <img src="docs/encoding.jpg" alt="Text encoding selection interface" width="280">
</p>

Choose the character encoding used to read or save a text file. This helps when working with files created on different systems or in legacy encodings.

### Custom fonts

<p align="center">
  <img src="docs/fonts.jpg" alt="Font preview and font settings" width="280">
</p>

Preview font files and apply a custom font to supported parts of the app, including the editor and terminal.

### Music player

<p align="center">
  <img src="docs/player-mini.jpg" alt="Compact music player interface" width="360">
  <br>
  <em>Compact player</em>
</p>

<p align="center">
  <img src="docs/player.jpg" alt="Expanded music player interface" width="360">
  <br>
  <em>Expanded player</em>
</p>

The compact player keeps playback controls accessible while browsing. Expand it for the full player interface.

## Features

### File management
- Dual-pane file browsing.
- Independent navigation history for each pane.
- Copy, move, rename and delete files and folders.
- Search files and browse hidden items.
- Bookmarks and recently visited folders.
- File details and permission information.

### Archives
- Browse supported archives as folders.
- Extract files and folders.
- Create ZIP archives.
- Support for ZIP, RAR, 7z, TAR and compressed TAR variants, plus common Android and document package formats.
- Password-protected archive support where supported by the archive format.

### Built-in editor
- Tabs, line numbers and syntax highlighting.
- Undo and redo.
- Find and replace, including regular expressions.
- Multiple text encodings.
- Paged viewing for large text files.
- Warnings for unsaved changes and detected file changes.

### Android and developer tools
- APK installation and package information.
- APK signing and app extraction.
- Tools for working with XML, DEX and ARSC files.
- Shell script execution with arguments and environment variables.
- Optional Root and Shizuku access for supported operations.
- CHMOD permission changes in Root mode.

### Media and fonts
- Built-in music player with background playback.
- Image viewer with swipe navigation and crop support.
- Video and SVG viewing.
- Font preview and custom font settings for the editor and terminal.

### Personalization
- Material Design 3 interface.
- Light and dark themes.
- Dynamic Monet colors where available.
- Adjustable interface font size.
- Accent and appearance settings.
- Animated startup screen.

## What's new in 1.3

- Added an animated startup screen.
- Hid the bottom navigation dock while the startup animation is displayed.
- Added file encryption and decryption using password-protected `.age` files.
- Added password-protected archive handling.
- Added custom font support for the editor and terminal.
- Added font preview.
- Added appearance customization and a fully black theme.

## Requirements

- Android 10 (API 29) or newer.
- Some advanced file operations require Root access or Shizuku.
- Access to shared storage must be granted when requested.

## Building

1. Clone the repository:
   ```bash
   git clone https://github.com/ezxa21321/mt-manager.git
   cd mt-manager
   ```
2. Open the project in Android Studio, or build it with the Gradle wrapper:
   ```bash
   ./gradlew assembleDebug
   ```
3. The debug APK is generated under `app/build/outputs/apk/debug/`.

## Notes and limitations

- Files opened from inside an archive are extracted copies. Editing a copy does not modify the original archive.
- Some operations on protected system directories require Root access.
- Root mode can modify system files. Incorrect changes may make the device unstable or prevent it from booting. Back up important data before using it.
- Passwords entered for protected archives are kept in memory for the current app session.

## Project

- Repository: [ezxa21321/mt-manager](https://github.com/ezxa21321/mt-manager)
- Current version: **1.3**

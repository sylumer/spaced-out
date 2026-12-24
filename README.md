# Spaced Out

An infinite canvas for the Supernote Manta.

An early version (pre-1.0): expect rough edges and changes. Keep copies of canvases you care about.

Website and user guide: https://spacedout.thoughtasylum.com

## What it does

- Write anywhere on an endless canvas.
- Pan with one finger, pinch to zoom, use the zoom buttons, or tap Fit.
- Three pen slots, each choosing from fineliner, ballpoint, fountain, marker or highlighter, in four greys and sizes in millimetres.
- Straight lines: draw one roughly and hold the pen still for a second. It can snap level or upright.
- Partial and whole-stroke eraser.
- Lasso to move, resize, rotate, duplicate, copy, cut, delete and paste.
- Shapes: basic shapes, arrows and flowchart symbols, placed by dragging with the pen.
- Images (PNG, JPEG, WebP), converted to greyscale.
- Stickers from Supernote sticker packs (`.snstk`).
- Undo and redo.
- Toolbar on any edge, collapsible, in portrait and landscape.
- Files-style library in your Document folder, with folders, rename, duplicate, move and delete.
- Export to PNG, PDF (vector) and SVG.
- Every stroke is saved as you write.

## Designed for the Manta

Spaced Out follows the look of Supernote's own apps. On Supernote devices it uses the system's icons and its built-in handwriting engine for live ink, and falls back to its own rendering elsewhere.

It is only tested on the Manta. Other Supernote models are untested.

It has no internet permission and collects nothing.

## Install

Full instructions, including how to set up adb: https://spacedout.thoughtasylum.com/install/

1. On the Manta, enable **Settings → Security & Privacy → Sideloading**, then connect it to your computer by USB.
2. Download [`Spaced-Out.apk`](https://github.com/sylumer/spaced-out/releases/latest/download/Spaced-Out.apk), or build it (see [Building](#building)).
3. Install it with [Android Sideloader](https://github.com/ryan-andrew/android_sideloader), a free app that needs no setup or commands. Or use [adb](https://developer.android.com/tools/releases/platform-tools):

   ```sh
   adb install -r Spaced-Out.apk
   ```

4. On first launch, tap **Allow file access**. This stores canvases in your Document folder. Without it, canvases live inside the app and are lost when you uninstall it.

**Updating:** install the new APK over the top, the same way. Canvases and settings are kept. Never uninstall first. The app has no internet permission, so it can't tell you about new versions: watch this repository's releases on GitHub. The version you have is shown in the toolbar's Settings.

## Files

Canvases are `.spaced` files, which are SQLite databases. The format is described in [docs/FORMAT.md](docs/FORMAT.md).

Exports are written to `EXPORT/SpacedOut`.

## Building

Requirements:

- JDK 21
- Android SDK 35
- NDK 27.0.12077973
- CMake 3.22.1

Clone with submodules, then build the debug APK:

```sh
git clone --recursive https://github.com/sylumer/spaced-out.git
cd spaced-out
./gradlew :app:assembleDebug
```

Run the unit tests:

```sh
./gradlew :app:testDebugUnitTest
```

Release builds are signed when a properties file containing `storeFile`, `storePassword`, `keyAlias` and `keyPassword` is found at `../keystores/spaced-out-release.properties`, or at the path in the `SPACEDOUT_SIGNING` environment variable.

`scripts/release.sh` tests, builds and checks a signed release, and writes the APK, its checksum, the user guide and the release notes to `dist/`. It needs `pandoc` and `typst` for the guide. It publishes nothing.

## Credits

- [fasteink](https://github.com/mpdairy/fasteink) by mpdairy (MIT), used for direct e-ink updates.
- MonoPaint and AnimInk, for showing what's possible on e-ink.

## Disclaimer

Spaced Out is an independent project. It is not affiliated with or endorsed by Ratta/Supernote. Supernote is a trademark of its owner.

The app talks to undocumented system services on the device, which firmware updates may change.

## Licence

Spaced Out is free software, licensed under the [GNU Affero General Public License v3.0](LICENSE), with additional project lineage and attribution requirements ([LINEAGE-AND-ATTRIBUTION.md](LINEAGE-AND-ATTRIBUTION.md)). Derivative distributions must preserve the project's provenance and identify their upstream origins. See [NOTICE](NOTICE), [LINEAGE.md](LINEAGE.md) and [CONTRIBUTING.md](CONTRIBUTING.md).

Bundled components keep their own licences: see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

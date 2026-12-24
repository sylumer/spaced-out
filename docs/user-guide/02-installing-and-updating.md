# Installing and updating

You can install Spaced Out from a computer or on the Manta itself. The result is the same.

## Get ready

1. On the Manta, open **Settings**, then **Security & Privacy**, and turn on **Sideloading**.
2. Download `Spaced-Out.apk` from [spacedout.thoughtasylum.com](https://spacedout.thoughtasylum.com).
3. If you're using a computer, connect the Manta to it by USB. Use a cable that carries data, because some only charge. If the Manta asks whether to trust the computer, allow it.

## Install it from a computer

[Android Sideloader](https://github.com/ryan-andrew/android_sideloader) is a free app for Mac, Windows and Linux. It's made by someone else, and needs no commands.

1. Download Android Sideloader and open it. Your computer will warn you that it doesn't recognise the app. Its [first-time setup steps](https://github.com/ryan-andrew/android_sideloader#first-time-setup) show how to allow it.
2. Choose your Manta from the list. It may be called "Supernote Nomad".
3. Drag `Spaced-Out.apk` onto the window, then click **Install APK**.

If you already use Google's adb tool, you can type this instead:

```
adb install -r Spaced-Out.apk
```

The website has [steps for setting up adb](https://spacedout.thoughtasylum.com/install/) on each kind of computer.

## Install it on the Manta

1. Put `Spaced-Out.apk` in one of the Manta's folders, such as Document.
2. Open **Files** on the Manta and tap it.
3. Follow the prompts. If the Manta asks whether Files may install apps, allow it.

## Allow file access

The first time you open Spaced Out, tap **Allow file access** at the top of the list. Turn the setting on, then go back to Spaced Out.

This lets it keep canvases in your Document folder, where you can copy them. It also needs access to find your pictures and stickers, and to save exports in the EXPORT folder.

> **Don't skip this.** Without access, canvases are kept inside the app, and are deleted if you uninstall it. If you allow access later, Spaced Out moves them to Document for you.

## Updating

Install the new version over the old one, in the same way as before. Your canvases and settings stay as they are. **Don't uninstall the old version first.**

Spaced Out never connects to the internet, so it can't tell you about new versions. To hear about them, go to [the project on GitHub](https://github.com/sylumer/spaced-out) and choose **Watch**, **Custom**, then **Releases**. You'll need a free GitHub account.

To see which version you have, open a canvas and tap Settings in the toolbar.

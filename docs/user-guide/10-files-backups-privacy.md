# Files, backups and privacy

## Where things are

| | |
|--|-------|
| **Canvases** | In `Document`, and any folders you make there. Their names end in `.spaced`. |
| **Exports** | In `EXPORT/SpacedOut`. |
| **Sticker packs** | Wherever you put them in `EXPORT`. |

You can only open `.spaced` files from Spaced Out.

## Backing up

Each canvas is a single file that holds everything, including its pictures and stickers. To back one up, copy the file somewhere else.

1. Go back to the library, so that the canvas is closed.
2. Copy the `.spaced` files from the Manta's Document folder to your computer, in the way you usually copy files.

If you have adb, this copies the whole Document folder into the folder you're in:

```
adb pull /sdcard/Document
```

To restore a canvas, copy its file back into Document. It appears in the library next time you open it.

> **Using a sync service?** Check that your `.spaced` files really do arrive before you rely on it. Some services copy only the kinds of file they know.

An export isn't a backup. You can't open a PNG, PDF or SVG in Spaced Out and carry on drawing.

## If you uninstall Spaced Out

Canvases in Document stay on the Manta, and are there if you install it again. Your settings are deleted, and so are any canvases kept inside the app because you didn't [allow file access](#allow-file-access).

## Privacy

- Spaced Out has no permission to use the internet. It can't send anything anywhere.
- It collects nothing about you or how you use it. There are no accounts and no adverts.
- It asks for access to all files because Android requires that for any app that saves in the Document folder in this way. It reads your folders only to list canvases, pictures and sticker packs.
- Canvases aren't encrypted. Anyone who can copy the files can read them.

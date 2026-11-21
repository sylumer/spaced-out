# Spaced Out canvas file format (`.spaced`)

This describes the `.spaced` file format for anyone writing a reader or converter.

## Overview

- A canvas is one **SQLite 3** database file, with the extension `.spaced`.
- `PRAGMA user_version` holds the **format version**. The current version is **2**.
- The file uses SQLite's default rollback journal, not WAL mode, so a canvas is a single
  file with no `-wal` or `-shm` companions. Readers should open it normally; there is no
  special handling needed.

## Tables

### `meta`

| column  | type             | notes                          |
|---------|------------------|--------------------------------|
| `key`   | TEXT PRIMARY KEY | app-defined string key         |
| `value` | TEXT NOT NULL    | app-defined string value       |

Keys are chosen by the app. Readers should ignore keys they do not recognise.

### `items`

| column  | type              | notes                                              |
|---------|-------------------|----------------------------------------------------|
| `id`    | INTEGER PRIMARY KEY | unique item id; also the drawing order           |
| `kind`  | INTEGER NOT NULL  | item type; `0` = stroke, `1` = image              |
| `pen`   | INTEGER NOT NULL  | pen id (see below); meaningful for strokes         |
| `width` | REAL NOT NULL     | nominal width, in world units                      |
| `gray`  | INTEGER NOT NULL  | ink grey level, 0 to 255                           |
| `points`| BLOB NOT NULL     | point data (see below)                             |
| `data`  | BLOB              | image items: PNG bytes; NULL for strokes (version 2) |

- **`kind`**: `0` is a stroke, `1` is an image (version 2). Readers **must skip rows with an unknown kind**. Newer
  versions of the app may add other kinds within the same format version.
- **`pen`** ids:

  | id | pen         |
  |----|-------------|
  | 0  | fineliner   |
  | 1  | ballpoint   |
  | 2  | fountain    |
  | 3  | marker      |
  | 4  | highlighter |

- **`gray`**: 0 is black and 255 is white. The app uses four Supernote ink levels:
  `0x00` (black), `0x9D` (dark grey), `0xC9` (light grey), `0xFE` (white).
- **`width`**: the nominal width of the pen, in world units.
- **Drawing order**: items are drawn in ascending `id`.

#### Images (`kind` 1)

`data` is an encoded greyscale PNG. `points` holds exactly 4 points, the image's corners in
the order top-left, top-right, bottom-right, bottom-left (pressure 0), so an image can be
moved, scaled and rotated. `pen`, `width` and `gray` are not meaningful. Images draw beneath
all strokes, in ascending `id` order.

#### `points` encoding

`points` is a BLOB of **little-endian float32 triples**, 12 bytes per point:

| offset | field      | unit                                              |
|--------|------------|---------------------------------------------------|
| 0      | `x`        | world units                                       |
| 4      | `y`        | world units                                       |
| 8      | `pressure` | 0 to 1                                            |

Each point is 3 floats in that order, and the next point follows immediately. The
BLOB length is therefore always a multiple of 12.

**World units**: 1 world unit equals 1 screen pixel at 100% zoom on a 300 ppi Manta.

### `thumb`

| column | type                              | notes                    |
|--------|-----------------------------------|--------------------------|
| `id`   | INTEGER PRIMARY KEY CHECK (id = 0) | always `0`, at most one row |
| `png`  | BLOB NOT NULL                     | PNG image bytes          |

The thumbnail is a PNG preview of the canvas. It may be absent (no row) on a new file.

## Compatibility

- Version 1 files lack the `data` column. The app upgrades them on open with
  `ALTER TABLE items ADD COLUMN data BLOB` and sets `user_version` to 2. Version 1 readers
  should still work on version 2 files that contain no images, but will skip image rows.

- Readers should check `PRAGMA user_version`. A version they do not know about may
  use a different layout.
- **Files with a higher `user_version` than your reader supports must not be modified.**
  Open them read-only, or refuse to open them. Writing to such a file can corrupt data
  that the newer app depends on.
- Unknown `kind` values and unknown `meta` keys must be ignored, not treated as errors.

## Example: count points per stroke (Python)

Uses only the standard library. Opens the file read-only.

```python
import sqlite3
import struct
import sys

path = sys.argv[1]
con = sqlite3.connect(f"file:{path}?mode=ro", uri=True)

version = con.execute("PRAGMA user_version").fetchone()[0]
print(f"format version {version}")

for item_id, kind, blob in con.execute(
        "SELECT id, kind, points FROM items ORDER BY id"):
    if kind != 0:
        continue  # skip unknown kinds
    count = len(blob) // 12
    # Equivalent explicit decode of the first point's x, y, pressure:
    if count:
        x, y, p = struct.unpack_from("<fff", blob, 0)
    print(f"stroke {item_id}: {count} points")

con.close()
```

Run it with:

```
python3 read_spaced.py path/to/canvas.spaced
```

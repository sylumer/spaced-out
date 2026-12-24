#!/bin/bash
# Build the user guide as a PDF in dist/. Needs pandoc and typst (brew install pandoc typst), and a Mac for the fonts.
set -euo pipefail
cd "$(dirname "$0")/user-guide"
OUT=$(cd ../.. && pwd)/dist; mkdir -p "$OUT"
VERSION=$(sed -n "s/.*versionName '\(.*\)'.*/\1/p" ../../app/build.gradle)
PDF="$OUT/Spaced-Out-Guide.pdf"
for f in figures/*.png; do
  n=$(basename "$f" .png); typst compile --ppi 300 --input "fig=$n" figures/labels.typ "images/$n.png" &
done; wait
pandoc [0-9]*.md -f markdown -t typst --template guide.typ -V title="Spaced Out user guide" -V version="$VERSION" -o .guide.build.typ
trap 'rm -f .guide.build.typ' EXIT
typst compile .guide.build.typ "$PDF"
echo "$PDF"

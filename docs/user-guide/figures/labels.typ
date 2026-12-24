// Adds labels to a screenshot, joined on like the app's own panels. Built by ../../build-guide.sh.
// Sizes are Manta pixels: 1920 across the screen, 1654 across the text of the guide.
#let px = 1in / 300
#let figs = (
  pens-panel: (870, 1070, (
    (267, [Pen], [Five kinds]),
    (467, [Size], [Four to tap, in millimetres]),
    (630, [Fine size], [Minus and plus change it by 0.1 mm]),
    (840, [Shade], [White, two greys or black]),
    (977, [Restore Defaults], [Resets this pen only]),
  )),
  pen-preferences-panel: (950, 528, (
    (185, [Straighten lines], [Hold still to straighten]),
    (420, [Snap], [Makes nearly level and upright lines exact]),
  )),
  straight-lines: (1080, 1040, (
    (45, [Draw], [Roughly straight will do]),
    (285, [Hold], [It turns straight]),
    (740, [Nearly level], [Within 3 degrees]),
    (970, [Snapped], [Exactly level]),
  )),
  toolbar: (128, 1850, (
    (60, [Files], [Go back to your list of canvases]),
    (205, [Pen 1], [Three pens. The number is the size in millimetres]),
    (327, [Pen 2], [Tap to use it, and tap again to change it]),
    (449, [Pen 3], [This one starts as a highlighter]),
    (593, [Eraser], [Tap again to choose how it erases]),
    (715, [Lasso], [Circle things to move or change them]),
    (859, [Undo], [Hatched when there's nothing to undo]),
    (981, [Redo], [Puts back what you undid]),
    (1125, [Sticker], [Add one from a Supernote sticker pack]),
    (1247, [Image], [Add a picture]),
    (1369, [Shapes], [Tap again to choose a shape]),
    (1513, [Fit], [Zoom to show the whole canvas]),
    (1635, [Export], [Save as PNG, PDF or SVG]),
    (1779, [Settings], [Toolbar position, Fit, version and licences]),
  )),
  bottom-bar: (1654, 130, ()),
  zoom: (1654, 1075, ()),
  collapsed: (1654, 1075, ()),
  library: (1654, 1139, ()),
  selection-bar: (1654, 625, ()),
  selection: (1120, 980, (
    (70, [Buttons], [Duplicate, copy, cut and delete]),
    (229, [Resize or turn], [Corners resize, and the circle turns]),
    (590, [Move], [Drag from inside]),
  )),
  shapes-panel: (950, 1160, (
    (229, [Kind], [Basic, arrows or flowchart]),
    (420, [Shape], [Tap one, then draw it]),
  )),
  picker-panel: (950, 801, (
    (205, [Pictures], [Tap one to add it]),
    (715, [Back and pages], [The arrow goes up a folder]),
  )),
  export-panel: (870, 646, (
    (260, [Format], [PNG, PDF or SVG]),
    (435, [Area], [How much to save]),
    (563, [Export], [Saves the file]),
  )),
  settings-panel: (870, 1270, (
    (273, [Toolbar position], [Any edge]),
    (440, [Fit], [Beside the toolbar, or the whole screen]),
    (677, [Version], [Quote this if you report a problem]),
    (1173, [Licences], [The full texts]),
  )),
  eraser-panel: (870, 960, (
    (225, [How it erases], [Part of a line, or all of it]),
    (640, [Size], [2, 5, 10 or 20 mm across]),
  )),
  eraser-modes: (1040, 780, (
    (130, [Before], [As it was written]),
    (390, [Partial], [Erases what you touch]),
    (650, [Whole stroke], [Erases every line you touch]),
  )),
)
#let name = sys.inputs.fig
#let (x, h, labels) = figs.at(name)
#set page(width: 1654 * px, height: h * px, margin: 0pt, fill: white)
#set text(font: "Helvetica Neue", size: 9.5pt, lang: "en", region: "GB")
#set par(leading: 0.5em)
#place(image(name + ".png", height: h * px))
#for (y, title, note) in labels {
  let dot(dx) = place(dx: (dx - 8) * px, dy: (y - 8) * px, circle(radius: 8 * px, fill: black))
  dot(x)
  dot(x + 80)
  place(dx: x * px, dy: y * px, line(length: 80 * px, stroke: 4 * px))
  place(dx: (x + 110) * px, dy: (y - 18) * px, box(width: (1654 - x - 110) * px)[*#title* \ #note])
}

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

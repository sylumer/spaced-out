// Page design for the PDF guide, used by ../build-guide.sh. The page is exactly the Manta's screen: 1920 by 2560 at 300 ppi.
#let px = 1in / 300
#set document(title: [$title$], author: "Stephen Millard")
#set page(
  width: 1920 * px, height: 2560 * px,
  margin: (x: 133 * px, top: 130 * px, bottom: 190 * px),
  footer-descent: 40%,
  footer: context {
    set text(font: "Helvetica Neue", size: 8pt)
    line(length: 100%, stroke: 0.6pt)
    v(-4pt)
    let past = query(selector(heading.where(level: 1)).before(here()))
    let next = query(heading.where(level: 1)).filter(h => h.location().page() == here().page())
    [Spaced Out $version$]
    h(1fr)
    if next.len() > 0 { next.first().body } else if past.len() > 0 { past.last().body }
    h(1fr)
    counter(page).display()
  },
)
#set text(font: "Charter", size: 11.5pt, lang: "en", region: "GB", hyphenate: false)
#set par(leading: 0.68em, spacing: 1.05em)
#set list(indent: 2pt, body-indent: 7pt, spacing: 0.85em, marker: [•])
#set enum(indent: 2pt, body-indent: 7pt, spacing: 0.85em)
#show raw: set text(font: "Menlo", size: 1.1em)
#show raw.where(block: true): it => block(width: 100%, stroke: 0.8pt, radius: 4pt, inset: 8pt, above: 10pt, below: 12pt, it)

#show heading.where(level: 1): it => {
  pagebreak(weak: true)
  counter(heading).step()
  block(below: 16pt, grid(
    columns: (auto, 1fr), column-gutter: 13pt, align: horizon,
    box(width: 40pt, height: 40pt, stroke: 2pt, radius: 5pt, align(center + horizon,
      text(font: "Helvetica Neue", size: 21pt, weight: "bold", context counter(heading).display("1")))),
    text(size: 25pt, weight: "bold", it.body),
  ))
}
#show heading.where(level: 2): it => block(above: 20pt, below: 9pt, sticky: true, text(size: 16pt, weight: "bold", it.body))
#show heading.where(level: 3): it => block(above: 15pt, below: 7pt, sticky: true, text(font: "Helvetica Neue", size: 11pt, weight: "bold", it.body))

// Pictures are 300 ppi, so a 1654 px one fills the text and matches the screen pixel for pixel.
#set image(width: 100%)
#show figure: it => block(above: 14pt, below: 14pt, breakable: false, width: 100%, it.body)

// Tables: dotted rules between rows, like the app's lists.
#set table(stroke: (x, y) => if y > 0 { (top: (paint: black, thickness: 0.8pt, dash: "dotted")) }, inset: (x, y) => (left: 0pt, right: if x == 0 { 12pt } else { 0pt }, y: 8pt), align: left + horizon)
#show table: set par(leading: 0.55em)
#show table: set text(size: 10.5pt)
#show table: set align(left)

// Block quotes are tips.
#set quote(block: true)
#show quote.where(block: true): it => block(width: 100%, stroke: 1.5pt, radius: 5pt, inset: 11pt, above: 15pt, below: 15pt, breakable: false, it.body)

// Cover, then contents.
#page(margin: 0pt, footer: none)[
  #place(bottom + center, dy: -40 * px, image("images/cover.png", width: 1540 * px))
  #place(top, block(width: 100%, fill: white, inset: (x: 133 * px, top: 150 * px, bottom: 60 * px), {
    set par(spacing: 12pt)
    text(size: 44pt, weight: "bold")[Spaced Out]
    parbreak()
    text(size: 17pt)[User guide]
    parbreak()
    text(font: "Helvetica Neue", size: 9.5pt)[Version $version$ for the Supernote Manta]
    parbreak()
    line(length: 100%, stroke: 2pt)
  }))
]
#block(below: 16pt, text(size: 25pt, weight: "bold")[Contents])
#show outline.entry.where(level: 1): set block(above: 1.25em)
#show outline.entry.where(level: 1): set text(weight: "bold")
#show outline.entry.where(level: 1): it => {
  let n = query(heading.where(level: 1)).position(h => h.location() == it.element.location()) + 1
  link(it.element.location(), it.indented(box(width: 14pt)[#n], it.inner()))
}
#set outline.entry(fill: box(width: 1fr, repeat(text(weight: "regular")[.], gap: 3pt)))
#outline(title: none, depth: 2, indent: 21pt)
#show link: underline.with(offset: 2.5pt, stroke: 0.6pt)

#let horizontalrule = line(length: 100%, stroke: 0.8pt)

$body$

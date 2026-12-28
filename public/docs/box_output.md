# Box Output: print, display and channels

Want to check a value while your code runs? Use `print` or `println` and the result appears beside
your code in the editor. For something larger—a table, a picture, or any HTML—use `display` or
`markdown` to put it in a panel under the box.

You can have several panels, each with a name, and open, close or remove them with the mouse or
from code. Let's start with printing.

If your panel has disappeared after reopening a document, jump to [When a panel is gone](#when-a-panel-is-gone).
For drawing and inspecting values inside those panels, see [Visualizers & Controls](visualizers.md).

## Printing beside the code

Try printing a value and a few results from a loop. Each line that prints gets its own block
under it, and a line that prints more than once, like the loop, collects everything it printed in
that one block. Close a block with its ×; it comes back the next time the code prints. Running the
whole box again clears the last run's blocks first, so after you edit the code each block still
sits under the line that printed it. [Fun Features](funFeatures.md#print-print-here) shows the
one-line case, where a short result sits beside its line instead.

```diffstatic_runner {data-lang=kotlin screenshot="assets/box_output/print_inline.png" capture="editor" outputs="inline" wait="3" padding="10" timeout="180" embed=true name="box-output-print-inline" w="560" h="200" alt="A box's four lines of code in Field's editor. Under the first println line a black block holds petals: 7; under the for loop a second block holds 0, 1 and 4, one per line."}
val petals = 7
println("petals: $petals")
for (i in 0 until 3) println(i * i)
petals * 2
```

Printed text belongs to the editor and never appears on the canvas. To show something that stays visible under the box,
display it.

If a box starts work in the background, `println` and `display` still send output to that box
after the run that started it has finished. That includes `go { }`, `withContext(Dispatchers.Default)`,
`runInterruptible(Dispatchers.Default)`, a plain `Thread` or an executor.

## Displaying into a panel

`display("name", content)` puts `content` in a panel titled `name` under the box. That name is the
panel's *channel*. `markdown("name", text)` does the same with Markdown, which is usually the
easier way to write a caption or a table.

This box writes into two channels:

```diffstatic_runner {data-lang=kotlin screenshot="assets/box_output/two_channels.png" capture="box" wait="3" padding="16" timeout="180" embed=true open-outputs="false" name="box-output-two-channels" w="560" h="80" alt="A Field box with two output panels under it. The first, titled 'summary', is open and shows a short Markdown table of three readings: tempo 122, voices 4, key D minor. The second, titled 'raw', is open below it and shows the same readings as one line of plain text."}
markdown(
    "summary",
    """
    | reading | value |
    |---|---|
    | tempo | 122 |
    | voices | 4 |
    | key | D minor |
""",
)

display("raw", "<pre>tempo=122 voices=4 key=Dm</pre>")
displayOpen("raw")
```

A panel made by `display` starts closed, showing only its title. Click the title to open it, or
call `displayOpen`, as the last line does here.
`markdown` opens its panel for you, unless you pass `open = false`.

A few rules cover the rest:

- **Same channel, same panel.** Displaying into a channel that already has a panel replaces what
  is in it. The panel keeps its place, whether it is open, and its size. A `loop { }` that
  displays every frame updates one panel; it does not stack up new ones.
- **Panels are listed in the order their channels first appeared.** Replacing a panel's content
  does not move it.
- **`display(content)` with no channel name** uses the channel `output`.
- **Running the box again does not remove panels.** A channel the new code no longer writes to keeps
  its last content until you remove it (below).

## What `display` accepts

A `String` is treated as HTML and inserted into the panel as it is, `<script>` tags included, so
`display` is also the way to put a small interactive page in a box. Anything else is turned into
HTML with `.h` first, which gives a readable view of numbers, lists, maps and most of Field's own
types. `display("info", someMap)` and `display("info", someMap.h)` show the same thing.

To show plain text that might contain `<` or `&`, wrap it in Markdown or escape it; a bare string
is HTML. [Visualizers & Controls](visualizers.md) lists what Field can draw into a panel: `.h`,
`.h2` explorers, Markdown cards, plots, images, sliders and other controls.

## Opening, closing and removing panels

From code, four functions act on a box's panels by channel name:

| call | what it does |
|---|---|
| `displayOpen("name")` | opens the panel. If the channel has no panel yet, it makes an empty one and opens it. |
| `displayClose("name")` | closes the panel to its title bar. Its content and size are kept. |
| `displayClear("name")` | removes the panel and its content. The next `display` into that channel makes a new, closed panel at the end of the list. |
| `displayClearAll()` | removes every panel the box has except two: `nested`, which holds the box's [nested boxes](funFeatures.md#nesting), and `ai-chat`, so code an AI runs does not wipe the conversation that ran it. `displayClearAll(except = ["controls", "notes"])` also keeps the panels it names, with their content, size and open state. `displayClear("ai-chat")` removes the chat by name. |

The box below makes three panels, opens two of them, and then removes the third. Only `notes`
and `chart` are left:

```diffstatic_runner {data-lang=kotlin screenshot="assets/box_output/open_and_clear.png" capture="box" wait="3" padding="16" timeout="180" embed=true open-outputs="false" name="box-output-open-and-clear" w="560" h="80" alt="A Field box with two open output panels. 'notes' holds one line of text, 'three passes, no retries'. 'chart' shows a row of five blue bars of increasing height drawn as inline SVG. There is no third panel."}
display("notes", "<p>three passes, no retries</p>")
display(
    "chart",
    (1..5).joinToString("", "<svg width='220' height='90'>", "</svg>") {
        "<rect x='${it * 40 - 30}' y='${90 - it * 16}' width='28' height='${it * 16}' fill='#4a90d9'/>"
    },
)
display("scratch", "temporary")

displayOpen("notes")
displayOpen("chart")
displayClear("scratch")
```

`displayClearAll()` at the top of a box's code is a common way to start each run with no leftover
panels; name any that should survive it in `except`.

With the mouse, on a panel's title bar:

| gesture | what it does |
|---|---|
| click | opens or closes the panel |
| ++shift++-click | opens this panel and closes all the others |
| ++alt++-press | opens the marking menu for this panel |
| ++alt+shift++-click | removes every other panel |

Hold ++alt++ (Option on Mac) and drag up from the title to **Fullscreen**. On a split canvas,
drag a little farther up to **Fill split** to keep the other panes visible. The panel follows
the divider as you move it. Press ++esc++ or click × to return the live output to its box.

Choose **Delete** from the same menu to remove the panel. Like `displayClear`, this leaves the
channel available. The panel comes back the next time the code displays into that channel.

## One-line channels

Start a channel name with `*` and it appears as a single line under the box. Its name sits on the
left, without the `*`, and its content on the right. It stays visible, which makes it handy for a
counter or status you want to see at a glance.

```diffstatic_runner {data-lang=kotlin screenshot="assets/box_output/inline_channels.png" capture="box" wait="3" padding="40" timeout="180" embed=true name="box-output-inline-channels" w="420" h="80" alt="A Field box with two one-line outputs under it and no panels. The first line reads 'status' followed by 'converged' in green; the second reads 'done' followed by a horizontal progress bar about two thirds full."}
display("*status", "<span style='color:#7fd77f'>converged</span>")
progressBar("done", 0.66)
```

`progressBar("done", value)` is built on this: it displays into `*done`, and
`progressBarClear("done")` removes it again. `displayClear("*status")` removes a one-line
channel, and ++alt++-click on it does too.

## How big a panel is

An open panel sizes itself to its content as the content loads, up to 80% of the window's height,
and scrolls past that. Drag its bottom-right corner to resize it; from then on it keeps the size you
gave it, whatever is displayed into it. Content that sets its own pixel width (an `<svg
width="…">`, an `<iframe style="width:640px">`) gets a panel that wide. Content with no width of
its own (`width:100%`) gets the width of the box.

[Output Panel Sizing](output_panel_sizing.md) explains the measurement in detail and what to do
when a panel comes out the wrong size.

## When a panel is gone

Panels are not saved with the document. They are made by running code, so a document you open
shows no panels until its boxes run. While a box is running, Field remembers its latest panels, so
reloading the page or opening the document in a second browser window shows them again without
running anything. That memory keeps the most recent 128 panels per box.

A few channel names belong to Field: `nested` holds a box's nested child boxes (the display
functions never remove it; its corner button switches it to [a list](funFeatures.md#the-list-view)), `ai-chat` is the box's AI chat, `layers` is the layers palette, and
`editor:<property>` is an embedded editor for one property. Pick other names for your own output.

## Portable figures

Try dragging **Depth** all the way to the left. Now add a level at a time. Where does
the first arc appear? Pick **Helix** and drag on the drawing to turn it.

<iframe title="Curve construction" src="../assets/figures/curve-construction.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:580px;display:block;border:0"></iframe>

[Open the drawing on its own](assets/figures/curve-construction.html). Save that page as HTML
to keep a working copy. **Save SVG** inside the drawing gives you the lines at the current
setting, in groups you can edit separately.

[Open the construction sheet](offline.html?file=assets/agent_transcripts/curve_construction/metadata.edn)
to try the two boxes below. Run **Construction** first, then **Presentation** in Electron.

In a box called `Construction`, use [`curveConstructionFigure`](reference/graphics.md#curveconstructionfigure-kt--curveconstructionfigure)
to make a [`PortableFigure`](reference/visualization.md#portablefigure-kt-portablefigure)
and [`showFigure`](reference/visualization.md#portablefigure-kt--showfigure) to display it.

```diffstatic {data-lang=kotlin}
:::static
import afield.geometry.path.curveConstructionFigure
import afield.ui.output.showFigure

val drawing = curveConstructionFigure()
showFigure(drawing)
```

The box has a panel called `figure`. In a second box, use
[`AudienceBuilder`](reference/visualization.md#audiencebuilder-kt-audiencebuilder)'s
[`figureBeside`](reference/visualization.md#presentationfigures-kt--figurebeside) to put it beside the text of an
[explainer slide](presentation_studio.md#live-figures-beside-prose) in Field's Electron app.

```diffstatic {data-lang=kotlin}
:::static
presentation(title = "How many curves?") {
    step("The first cut") {
        audience {
            figureBeside("Construction", "figure") {
                +"## Where would you cut?".md
                +"Move **Depth** back to zero, then add one level at a time. Watch the turns where the white lines give way to orange arcs.".md
            }
        }
    }
}.present()
```

For a standalone file, use `drawing.writeHtml(java.io.File("construction.html"))` in
the first box. Give it a new name, or pass `overwrite = true` to replace a previous export.
The file contains the whole figure. Each reader gets their own set of controls, starting at
the initial settings. You can embed it in another page with an ordinary iframe.

### Make your own figure

Here Kotlin computes a list of numbers once. The browser lets you pick one by moving a
slider. Try doubling the amplitude and running the box again.

```diffstatic {data-lang=kotlin}
:::static
import afield.ui.output.portableFigure
import afield.ui.output.showFigure
import kotlinx.serialization.json.*

val amplitude = 40.0
val radiansPerSample = 0.1
val readings = buildJsonArray {
    for (i in 0..100) add(amplitude * sin(i * radiansPerSample))
}
val viewer = """
    <!doctype html><meta charset="utf-8">
    <style>
      body { background:black; color:white; font:18px Iosevka,monospace }
      input { width:90%; accent-color:white }
    </style>
    <label>Sample <input type="range" min="0" value="50"></label>
    <output></output>
    <script type="application/json" id="samples">FIELD_DATA</script>
    <script>
      const values = JSON.parse(document.querySelector('#samples').textContent)
      const slider = document.querySelector('input')
      slider.max = values.length - 1
      slider.oninput = () => {
        document.querySelector('output').value = values[slider.value].toFixed(2)
      }
      slider.oninput()
    </script>
""".trimIndent()
val meter = portableFigure("Read a sample", viewer, readings)
showFigure(meter, width = 480, height = 120)
```

The viewer is a complete HTML document with one `FIELD_DATA` marker in a JSON script.
[`portableFigure`](reference/visualization.md#portablefigure-kt--portablefigure) fills it with your data. For a drawing with no separate data, use
`PortableFigure(title, html)`. Keep the styles, scripts and data inside the document for
offline use. The panel runs in a sandboxed iframe with scripts and downloads enabled.

Think about what a reader will want to do after you shut Field down. The curve example stores
the fits at every depth, so readers can turn the drawing and change depth without Field. Fitting
a different stroke needs Kotlin again. A slider that calls a box belongs in a
[live figure](presentation_studio.md#live-figures-beside-prose).

## Publishing a document

Run the boxes whose outputs you want to share, then choose **Publish document for the web (.zip)**
from the command palette. The publication panel reports how many output channels were captured
and lists any capture warnings. Download the archive, unzip it, and serve the folder with any
static web host. Open its `index.html` to browse the boxes, notes, code and captured outputs.
The published document works without Field or an internet connection once served locally.

| Output | Published form |
| --- | --- |
| FLine and SVG drawings | Vector markup at the captured view |
| HTML and `.h` values | Rendered contents, styles and images |
| Plotly, including charts inside local iframes | Frozen trace data with browser zoom and hover |
| `.h2`, tree and column inspectors | Current view and materialized rows |
| Three.js | Frozen geometry with orbit, zoom, parts visibility, X-ray and local GLB download |

Plots that depend on external image or map data are captured as still images and listed with a
capture warning.

Published Three.js views use the same renderer as Field. Drag to rotate, scroll to zoom, expand
**Parts** to hide or restore geometry, or enable **X-ray** and adjust its opacity. A published view
shows the toolbar controls its box asked for with `controls(...)`; press **E** in it for the rest.
Camera linking,
review notes and editing controls are hidden because they need Field. A view with custom viewer
tools or an animated shot falls back to a still image with its controls removed.

Controls that call back into Field are disabled. Inspector rows that have not been loaded are
outside the snapshot. A channel that cannot be captured is listed with its reason in the
publication panel and in the published document. Cross-origin frames and live audio/video need
their own exported media.

## Where to go next

- [Visualizers & Controls](visualizers.md): what to display, from `.h` to sliders.
- [Output Panel Sizing](output_panel_sizing.md): how a panel decides its width and height.
- [Connecting an output iframe to its box](output_requests.md): an iframe in a panel that sends
  requests back to its box's Kotlin.
- [Graphics in an Output Area](four_in_output_areas.md): Vulkan rendering inside a panel.
- [A Terminal in a Box](terminal.md): your shell, or any program, running in a panel you can type
  into.
- [A Web Page in a Box](web.md): a web page in a panel, with back, forward and an address bar.
- [Where Field's Output Goes](logging.md): output that is not a box's own, from the server and its
  logs.

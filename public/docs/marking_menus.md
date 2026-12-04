# Custom marking menus

Give a box a radial menu whose items run Kotlin. Run the code below, then
++shift+alt++-click the box and move towards a label. Release to choose it. Text frames also open
this menu with ++alt++-click; regular boxes keep their existing ++alt++-click run menu.
Inside a [three.js view](three_output.md#show-a-part-or-a-group), ++alt++-press opens that viewer's
own menu instead, with fixed entries for naming and framing what is under the pointer.

```diffstatic {data-lang=kotlin}
markingMenu {
    item("N", "Rename") { name = "Revised draft" }
    submenu("E", "Status") {
        item("N", "Ready") { name = "Ready" }
        item("S", "Needs work") { name = "Needs work" }
        submenu("E", "More") {
            item("S", "Archive") { name = "Archived" }
        }
    }
}
```

The box is the implicit receiver, so these callbacks update its own `name`. They can call your
functions, set properties, update an output, or start an action on the box. Choosing a command
closes the menu before its callback runs. Field calls it on the runloop in the box's own session, so
property and FileManager lookups use that document. Keep callbacks short and start longer work
asynchronously.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1060x720" clip="650,135,310,340" screenshot="assets/text_frames/marking-menu.png" transcript="../../dev_docs/agents/transcripts/docs_capture/text_frames.yaml" document="docs-marking-menus" fresh-document=true hide-toasts=true padding="0" wait="0" timeout="180" embed=true hidden=true name="custom-marking-submenu" alt="A custom Status marking submenu on a regular Field box. Ready is above, Needs work below, More opens another level, and Back is in the centre."}
ui.eval(
    "window.setAutoDisplayEditor(false);for(const b of [...window.selectedList])window.deselectBox(b);window.moveCanvasCamera(0,0,1);return true;",
)
ui.eval(
    "const b=[...document.querySelectorAll('.box')].find(b=>b.name==='Draft');b.dataset.docsMenu='true';return true;",
)
ui.hoverSelector("[data-docs-menu='true']")
ui.down("Shift")
ui.down("Alt")
ui.mouseDown()
ui.waitForSelector(".markingButton:has-text('Status')", 15000.0)
ui.hoverSelector(".markingButton:has-text('Status')")
ui.waitForSelector(".markingButton:has-text('Ready')", 15000.0)
ui.mouseUp()
ui.up("Alt")
ui.up("Shift")
```

## Directions and submenus

Directions are `N`, `NE`, `E`, `SE`, `S`, `SW`, `W`, and `NW`. Append `2` for the outer ring, for
example `N2`. An item and a submenu both take a direction and a label. Each submenu has its own
compass, and can contain further submenus.

Hover briefly over a submenu label, or release on it, to open the next level. Then choose an
item there. Click the centre circle or press ++escape++ to go back one level. At the outermost
level, ++escape++ or releasing on the centre closes the menu.

Rerunning `markingMenu { ... }` replaces that box's menu and its callbacks. An empty
`markingMenu {}` clears it. Menu callbacks are runtime state, so rerun the installing code after
reopening the document. This can be part of the box's normal startup code.

The older map API still works alongside the builder:

```diffstatic {data-lang=kotlin}
customMarking["NW" to "Inspect"] = { name = "Inspected" }
```

Clear those entries separately with `customMarking.clear()`. Built-in text-frame commands and the
**Hide / Reveal** submenu appear alongside custom entries. Prefer unoccupied directions such as
north or the diagonal positions when adding to a text frame, whose right and down directions open
settings and create a connected frame. Labels at the same direction are spaced apart automatically.

The [workspace API reference](reference/workspace.md#custommarking-kt) lists the builder, entry and
direction types. [Text frames](text_frames.md) describes the built-in writing and branch-visibility
commands.

## Controls and visualizers inside a menu

Put a live gain slider in the menu by building it as a box output first. Then use `output` in
the menu builder to open that channel. This example puts a slider, a text field and a meter
under **Controls**.

```diffstatic {data-lang=kotlin}
var gain = 0.4
controlGroup("controls") {
    slider("Gain", initialValue = gain) { gain = it }
    stringInput("Label", "Draft") { name = it }
    meter("Live gain", source = { gain })
}
displayClose("controls")
markingMenu {
    output("NW", "Controls", "controls", width = 360, height = 180)
    submenu("NE", "Tools") {
        item("N", "Reset") { gain = 0.4 }
    }
}
```

The same `output(direction, label, channel, width, height)` call works inside a submenu. Width and
height are in screen pixels and are clamped to the window. Choosing the entry opens a panel; its
**Back** button or ++escape++ returns to the radial menu. **Close** dismisses the menu.

The panel shows the same live output you see under the box. Its controls and callbacks keep
working, the canvas keeps its state, and incoming updates still reach it. Closing the menu puts the output back under the box
at its previous size and open or closed state.
This also works with SVG, canvas visualizers and iframe views made with `display`; an iframe needs
a browser that supports moving it without reloading. Run the box before opening its output entry.
Nested box canvases and inline-value channels remain on the canvas. Text fields and slider gestures
inside the panel operate their controls without triggering canvas shortcuts.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1060x720" clip-selector=".markingWidgetPanel" screenshot="assets/text_frames/marking-controls.png" transcript="../../dev_docs/agents/transcripts/docs_capture/text_frames.yaml" document="docs-marking-controls" fresh-document=true hide-toasts=true padding="0" wait="0" timeout="180" embed=true hidden=true name="custom-marking-controls" alt="A live marking-menu panel with a gain slider, an editable label and a meter reflecting the current gain."}
ui.eval(
    "window.setAutoDisplayEditor(false);for(const b of [...window.selectedList])window.deselectBox(b);window.moveCanvasCamera(0,0,1);const b=[...document.querySelectorAll('.box')].find(b=>b.name==='Draft');b.dataset.docsMenu='true';return true;",
)
ui.hoverSelector("[data-docs-menu='true']")
ui.down("Shift")
ui.down("Alt")
ui.mouseDown()
ui.waitForSelector(".markingButton:has-text('Controls')", 15000.0)
ui.hoverSelector(".markingButton:has-text('Controls')")
ui.waitForSelector(".markingWidgetPanel", 15000.0)
ui.mouseUp()
ui.up("Alt")
ui.up("Shift")
ui.pause(300)
```

# Agent transcript gallery

<div data-field-transcript-gallery="entries" hidden></div>

These are documents built from a blank canvas by agents working in Field. Open one to see the
result, try it in Field, or take it apart and make it your own.

Each document begins as an **operation transcript**: a YAML macro that makes the boxes, writes
the code and connects them. You and your agents can copy and adapt these transcripts when
[automating Field](automating_field.md).

These are the same scenes offered as **Starting points** on the [welcome screen](history_overview.md):
each transcript that is a self-contained scene is materialized into an openable document, so you can
search for it there and open an editable copy in your workspace. A few are not, and each says why in
its own entry: some are integration probes rather than scenes, two are the halves of the
graphics-topology rule (a renderer with nothing to draw, and a draw box with no renderer), and
`mega_texture_wall` needs both an external renderer and a directory of images you supply. A scene
that needs a gesture, a headset or a service is still offered: you click once, or point it at a
device you own.

Each entry describes the scene you can open, its pieces of code and their output. You can find the YAML that builds it in `dev_docs/agents/transcripts/`.

**Open →** shows a document beside its entry. Open another to replace it, or use the viewer's
arrow to open a separate tab. Documents with captured outputs show their results immediately;
**Open in Field·4** imports an editable copy into Field.

Most entries have a figure captured from the scene’s own code or the guide section it links to.
For scenes that need a headset, camera, external service or a window that we cannot capture
here, the entry describes how to run them yourself.

## Running one

Any transcript can be replayed into a running Field with the agent backdoor or the `field_run_transcript`
MCP tool; see [Automating Field](automating_field.md) for the full mechanism. In short:

```diffstatic {data-lang=bash}
uv run --project . --group backdoor python tools/field_backdoor.py --json \
  --command 'macro write hello_display --file dev_docs/agents/transcripts/hello_display.yaml' \
  --command 'macro run hello_display'
```

The source corpus lives in the repository at `dev_docs/agents/transcripts/`, with a companion
`README.md` covering the op vocabulary, capture commands, and the graphics-topology rule.

## How CI checks them

<!-- transcript-index: totals -->
One harness, `DemoTranscriptExecSmokeTest`, checks every transcript on every build, at one of three
depths. Most are **replayed end to end**: the real macro runner builds the graph and the real
compile-and-evaluate pipeline runs every box the transcript asks it to, and the test fails if a
single box emits one error-kind output line. (Almost always that is every box in the file. A
transcript may create a box it does not execute, one that wants a device the build does not have or
that is meant to fail so a diagnostic can be shown, and only the ops it writes down are replayed.)
Others want something the lightweight build does not own (a GLFW window and Vulkan renderer, an external
audio service, a native library, or a camera), so those are **built and compiled**: the graph is assembled through the
real apply path and each box's Kotlin goes through the real K2 compiler, with only the terminal
evaluation skipped, the line that would open the window or reach the device. A handful are
Kotlin **compiled to JavaScript** for a browser or visionOS head, through the real head profile that
the box's `// {{ marker }}` selects.

None of the three proves a picture is *right*; that is what the docs captures and the gallery
FIELD_TESTs are for. What all three prove is that the code in these files still compiles and runs
against today's stdlib. A separate check makes sure the copy the welcome screen opens is the one
the yaml produces today.

The saved documents under `dev_docs/agents/demos/` each have a transcript here too, so their box
Kotlin is compiled on every build.

??? aside "Agents: the starting-point guard"
    `checkAgentTranscripts` materializes every transcript into a document and compares it
    byte-for-byte against the committed starting points.

??? aside "Why the demos are registered here"
    Box code goes through the K2 REPL against a different import set from `jvmMain`, so no Gradle
    compile task sees it; a demo box can stop compiling with every gate green until a transcript
    replays it. `AgentDemoRegistrationTest` holds the two-way registration and
    `checkAgentTranscriptIndex` holds this page to the corpus; `dev_docs/GUARD_CORPORA.md` has the
    method.

## Pure-compute scenes

<!-- transcript-index: verified-by = execute -->

These build and run headless: no window, no GPU. Open one to get the code in front of you, then run
its box to see the output (a plot, an inline value thumbnail, a printed line).

### pat_song_transcription

**Song to pattern.** Render a five-part song written with `patSongPart` to a single mix.
`patTranscribeSong` listens to it for tempo, drums, bass, chords and key, and prints stacked
`pat` code that you can play and edit. The third box transcribes window by window, so the code
changes as the song does.
Walkthrough: [From a mix back to pat](audio_render_analysis.md#from-a-mix-back-to-pat).

[Open →](offline.html?file=assets/agent_transcripts/pat_song_transcription/metadata.edn)

### adaptive_distribution_feedback

Compare quantile errors with fixed controls and with feedback after an input shift.
Change the disturbance with a slider and inspect the controls that produced each
observation. See [Field Probes](field_probes.md#close-the-loop-on-a-distribution).

[Open →](offline.html?file=assets/agent_transcripts/adaptive_distribution_feedback/metadata.edn)

### busy_beaver

**The busy beaver champions as space-time diagrams.** See BB(2), BB(3) and BB(4) side by side,
then the whole run of the five-state champion: 47,176,870 steps, reached in milliseconds by a
run-length macro simulation. Change the transition table and watch the diagram redraw.
See [Busy Beavers](busy_beaver.md).

![The five-state busy beaver champion's whole run as two tall pictures, a widening pale triangle of 1s over time in steps and in macro moves](assets/busy_beaver/bb5.png)

[Open →](offline.html?file=assets/agent_transcripts/busy_beaver/metadata.edn)

### enigma_machine

**The Enigma I built up from its parts.** One key press traced through plugboard, rotors and
reflector, with a slider that types a message letter by letter; one rotor sliding by a contact;
the double step from ADU; and a crib slid along a ciphertext with its clashes struck out and the
start position found. See [The Enigma machine](enigma.md).

[Open →](offline.html?file=assets/agent_transcripts/enigma_machine/metadata.edn)

### intel_8087_logarithm

**How the Intel 8087 takes a logarithm.** Briggs's pseudo-division on a 64-bit fixed-point
mantissa: a convergence staircase with a slider, the table of ln(1 + 2^-k), the error with and
without the rational correction, and the same shift-and-add loop rotating a vector for sine and
cosine. See [The 8087 takes a logarithm](manchester_baby.md#the-8087-takes-a-logarithm).

[Open →](offline.html?file=assets/agent_transcripts/intel_8087_logarithm/metadata.edn)

### manchester_baby

**The Manchester Baby in a box.** A countdown and the 1948 highest-factor search assembled from a
string, run on a Field-native SSEM core, listed word by word, drawn as the 32×32 CRT store, and
asked which instruction last wrote a store line; then the CRT animated while it runs, and an
8080 Altair printing hello world to its terminal. See [The Manchester Baby](manchester_baby.md).

[Open →](offline.html?file=assets/agent_transcripts/manchester_baby/metadata.edn)

### pinwheel_calculator

A pinwheel calculator you can crank: a crank-angle slider scrubs 9999 + 1 so the carry ripples
from column to column, and a second box multiplies 79 by 123 with carriage shifts.
See [The Pinwheel Calculator](pinwheel_calculator.md).

![The pinwheel calculator drawn mid-turn: steel disks with pins, brass gears, seven-segment accumulator digits and an orange carry wedge raised](assets/pinwheel_calculator/scrub.png)

[Open →](offline.html?file=assets/agent_transcripts/pinwheel_calculator/metadata.edn)

### mobius_string_art

**Bend a family of strings on the pin-pair Möbius strip.** Sliders move a generatrix's multiplier,
offset, wave and span while its chords and its curve on the strip redraw together; a second box
fits six families to a heart and sets them beside the greedy string at the same budget. See
[FLine examples](fline_examples.md#the-chords-as-points-on-a-mobius-strip).

[Open →](offline.html?file=assets/agent_transcripts/mobius_string_art/metadata.edn)

### shader_study_region_checks

Compare RectSL or StackSL revisions from Kotlin and check that pixels outside an
allowed rectangle stay fixed. Each study includes a candidate that passes and one
that changes protected pixels. See the [RectSL](rectsl_conversation.md#check-a-local-edit-from-kotlin)
and [StackSL](stacksl_conversation.md#check-a-local-edit-from-kotlin) guides.

![RectSL comparison at three times, with a recoloured sun outside the allowed region](assets/shader_study_region_checks/rectsl.png)

[Open →](offline.html?file=assets/agent_transcripts/shader_study_region_checks/metadata.edn)

### fieldml_reactive_bridge

Drive a FieldML rule with a Kotlin slider, then draw the rule's output in a Kotlin
box that updates when the result changes. See [Reactive properties](reactive_properties.md#run-a-rule-in-fieldml).

[Open →](offline.html?file=assets/agent_transcripts/fieldml_reactive_bridge/metadata.edn)

### polytope_pick_lineage

Aim at a beveled dodecahedron and highlight a whole face. The pick names the original polygon
and traces it to a vertex, edge or pentagon of the seed. See
[Point at a face and find its source](chain_polytope_render.md#point-at-a-face-and-find-its-source).

![A beveled dodecahedron with one polygon highlighted under a crosshair and a readout tracing that face to the starting dodecahedron](assets/chain_polytope_render/pick_lineage.png)

[Open →](offline.html?file=assets/agent_transcripts/polytope_pick_lineage/metadata.edn)

### nile_gezira_kernels

**Rasterisation as editable stream kernels.** Nile-style kernels run the Gezira rasteriser over a
curved shape and draw each stream over the pixel grid: the pieces a curve is cut into, the edge
samples, the coverage spans. Further boxes put the result beside Skia, add a rotation kernel in
front of the pipeline, stroke a wave with StrokeBezierPath, paint a gradient and blends onto a canvas
with the texture and compositing kernels, and set a line of text. See [Rasterising with stream kernels](afield_four_graphics.md#stream-kernels).

```diffstatic {data-lang=text}
macro write nile_gezira_kernels --file dev_docs/agents/transcripts/nile_gezira_kernels.yaml
macro run nile_gezira_kernels
```

[Open →](offline.html?file=assets/agent_transcripts/nile_gezira_kernels/metadata.edn)

### vector_scenes

**Depth-ordered 3D vector scenes.** Build a lighthouse with `vectorScene { }` from cylinders,
cones, boxes and hemispheres. See it from four angles, turn it with a camera slider, and try
flat shading, soft shading and plotter outlines. A table compares how many pixels the centroid
sort and pairwise order get wrong. Then `mesh(...)` and `polyline(...)` draw a geodesic spiral
toolpath on a relief and rings on a torus, timing the ordering at three mesh sizes.
See [Depth-ordered 3D vector scenes](fline_examples.md#depth-ordered-3d-vector-scenes-vectorscene).

```diffstatic {data-lang=text}
macro write vector_scenes --file dev_docs/agents/transcripts/vector_scenes.yaml
macro run vector_scenes
```

[Open →](offline.html?file=assets/agent_transcripts/vector_scenes/metadata.edn)

### fline_fill_rule

**One fill rule, every renderer.** A pentagram and two nested squares, wound the same way, filled
under the non-zero and the even-odd rule by setting the FLine's own `fillRule`, and drawn by Field's
line renderer, by Gezira, and as the triangles `FLine.tessellate` gives the Vulkan fill; `contains2D`
answers at the contested points. See
[Overlaps and fill rules](afield_four_graphics.md#overlaps-and-fill-rules).

```diffstatic {data-lang=text}
macro write fline_fill_rule --file dev_docs/agents/transcripts/fline_fill_rule.yaml
macro run fline_fill_rule
```

[Open →](offline.html?file=assets/agent_transcripts/fline_fill_rule/metadata.edn)

### paint_fill_rule

**Paint areas follow the fill rule.** Two overlapping squares are worked with `PaintCanvas.work` under
the non-zero and the even-odd rule, set as the FLine's own `fillRule`; a second box glazes them
opaque and counts the pixels that differ from Gezira's coverage. See
[Overlapping regions and the fill rule](paint_canvas.md#overlapping-regions-and-the-fill-rule).

![Two blue paintings of two overlapping squares: under non-zero the overlap is painted solid, under even-odd it is left white](assets/paint_canvas/fill_rule.png)

```diffstatic {data-lang=text}
macro write paint_fill_rule --file dev_docs/agents/transcripts/paint_fill_rule.yaml
macro run paint_fill_rule
```

[Open →](offline.html?file=assets/agent_transcripts/paint_fill_rule/metadata.edn)

### nile_gezira_svg

**SVG into Gezira, and the tiger.** `GeziraSvg` reads SVG path data, shapes, nested transforms and
inherited paint into FLines, and `GeziraFLine` draws FLines with the Gezira kernels. One box reads a small hand-written SVG and draws it; the next
draws the Ghostscript tiger through the Gezira kernels beside Skia's own SVG renderer and their
difference times ten, with counts and stage timings; the third draws the tiger's FLines with Field's
own renderer, and the last draws a few plain FLines through `GeziraFLine`.
See [The SVG tiger](afield_four_graphics.md#the-svg-tiger).

```diffstatic {data-lang=text}
macro write nile_gezira_svg --file dev_docs/agents/transcripts/nile_gezira_svg.yaml
macro run nile_gezira_svg
```

[Open →](offline.html?file=assets/agent_transcripts/nile_gezira_svg/metadata.edn)

### knight_tour_workshop

**Knight tours, many ways of drawing a move.** Five connected CPU-only FLine boxes:
straight tours from three search strategies, rolling arcs through consecutive triples, a 62-stage
growth sheet, arcs scaled about B with optional perpendicular push, short-join glued arcs, and
layered quadratic stroke experiments. (The source overview and four derived views make five boxes.)
Run **knight tours** first: it publishes the searches and sampled arcs once and refreshes the views.
The last box accepts collection literals or scalar parameters, zipped with hold-last repetition;
trims, pulls, rotation, offset and slide are deliberately unclamped. Its default three layers
produce 3,402 quadratic strokes across eighteen tiles, with runtime geometry assertions.
The glued view reports join lengths; its nearest-neighbour/2-opt route is not a global optimum.

![Eighteen dark tiles with gold, trimmed quadratic knight moves layered into little fans](assets/knight_tour_workshop/layers.png)

[Open →](offline.html?file=assets/agent_transcripts/knight_tour_workshop/metadata.edn) ·
[Walkthrough and parameters](knight_tour_workshop.md) ·
[Saved chat](assets/knight_tour_workshop/chat.txt)

### engraved_atlas

**A heightmap engraved as an atlas plate.** Seven CPU-only FLine boxes: Corsica from the public
Terrain Tiles drawn with a heavy coast, contours, hachures down the slopes and ripple lines on the
sea; the same plate over limned, full-wash and heightened colour; a close-up of the hachures written out
row by row between the contours; a made-up island from ridged noise; sliders for hatch spacing,
relief and light direction; a slider from the bare engraving to full colour; and a pen-plotter SVG. The Corsica boxes download two tiles once and
read them from `~/.afield/cache/terrarium/` afterwards.

![Engraved Corsica in brown ink on cream paper, hachures dense on the south-east slopes and broken ripple lines around the coast](assets/engraved_atlas/plate.png)

[Open ↗](offline.html?file=assets/agent_transcripts/engraved_atlas/metadata.edn) ·
[Walkthrough and parameters](engraved_atlas.md)

### marbling

**Marbled paper as FLines.** Eleven CPU-only boxes: a combed shawl; a drop, a tine, a comb and a swirl
each acting on the same eight circles; one sheet step by step; stone, bouquet and suminagashi; a bath you
drop ink into, comb and swirl by dragging; a word used as ink; Vermeer's *Girl with a Pearl Earring*
combed; one sheet at three magnifications; and the outlines as strokes for a pen plotter.

![A combed and swirled marbled sheet in magenta, orange, ochre, cream and dark green](assets/marbling/shawl.png)

[Open ↗](offline.html?file=assets/agent_transcripts/marbling/metadata.edn) ·
[Walkthrough](marbling.md)

### danced_marbling

**A dancer combs the ink.** Six CPU-only boxes: a finished sheet of marbled paper made by a recorded dancer's
hands and feet; keys and sliders for another dance, other inks or a wider stick; the dancer moving over the sheet as it forms;
four more sheets side by side; the junctions of a motion tree holding the stick; and the sheet laid on the floor under a
pirouette, with a slider to walk round it.

![Marbled paper: cream and teal rings in a row under looping sweeps of red and gold ink](assets/chain_danced_marbling/sheet.png)

[Open ↗](offline.html?file=assets/agent_transcripts/danced_marbling/metadata.edn) ·
[Walkthrough](chain_danced_marbling.md)

### paper_dancer

**A dancer in two sheets.** Four CPU-only boxes. `two sheets` prints six moments of a recorded turn on one page and slides a striped sheet over
it, so that the dancer turns for as long as the sheet moves: drag the sheet, change the dance or the figure, and save both sheets to print.
`one turn` shows how a stretch of the dance was found that ends where it began, `two inks` why the figure is printed in the colour of the bars,
and `four dances` the same search in four recordings.

![Four rows of six dark dancers on yellow, orange, green and cream paper](assets/chain_paper_dancer/dances.png)

[Open ↗](offline.html?file=assets/agent_transcripts/paper_dancer/metadata.edn) ·
[Walkthrough](chain_paper_dancer.md)

### dancing_letters

**Letters that dance.** Four CPU-only boxes. In `a word that dances`, type a word: each letter is a sheet of card with pins through it, and the pins follow the
hands, feet, head and hips of a recorded dancer. Drag a pin and the letter stretches after your hand. `a letter of card` shows the triangles and
`joints and pins` which joint holds which corner. `a font that dances` writes `dancing-card.ttf`, in which every letter you type is one pose further on.

![Seven dark stick figures dancing, each over a letter H that moves its corners the same way](assets/chain_dancing_letters/pins.png)

[Open ↗](offline.html?file=assets/agent_transcripts/dancing_letters/metadata.edn) ·
[Walkthrough](chain_dancing_letters.md)

### plane_maps

**Lines and pictures through maps of the plane.** Six CPU-only boxes: a line and a circle bent by a function; one grid
through seven one-line formulas; wallpaper pouring out of a spiral, with a slider for the number of arms; a marbled
sheet on a wooden table that tilts; Vermeer's *Girl with a Pearl Earring* inside herself for ever; and a marbled word
for a pen plotter, hiding the lines it covers.

![One square grid and what seven formulas do to it](assets/plane_maps/formulas.png)

[Open ↗](offline.html?file=assets/agent_transcripts/plane_maps/metadata.edn) ·
Walkthroughs: [bending a line](fline_examples.md#bending-a-line-through), [a sheet on a table](marbling.md#a-sheet-on-a-table),
[pictures](imaging_examples.md#pictures-through-any-map)

### implicit_cloth_solvers

**One implicit cloth step, two solvers.** `drape` runs two falling sheets live, one solved by
Vertex Block Descent and one by Newton-CG, with the iterations per step on a slider. `race` plots
residual and energy gap against wall-clock time. See
[Implicit cloth](physics.md#implicit-cloth-one-step-as-a-minimisation).

![Two log-log charts against wall-clock seconds for one implicit cloth step: VBD's residual falls by less than a decade in 20 milliseconds, Newton-CG's reaches 1e-9 by 7 milliseconds](assets/physics/implicit_cloth_race.png)

[Open →](offline.html?file=assets/agent_transcripts/implicit_cloth_solvers/metadata.edn)

### implicit_cloth_drape

**An implicit-Euler `Cloth` you can pick up.** A 20 × 20 sheet, stepped by implicit Euler through
`cloth.useImplicit(ball, floor)`, drops onto a sphere and a floor whose contact and friction are
terms of the minimised energy. Drag the drawing to pick up the nearest node. See
[Implicit cloth](physics.md#implicit-cloth-one-step-as-a-minimisation).

[Open →](offline.html?file=assets/agent_transcripts/implicit_cloth_drape/metadata.edn)

### physical_piano

A physically modelled grand piano, ported from [coopiano](https://github.com/peterc/coopiano).
Start with `a4` for a rendered note and its spectrum, `string` for the shape of a vibrating string,
or `piece` for a short phrase. The other boxes explore pedals, moving stiffness, close microphones,
prepared strings and playing sound through the piano. `live`, `close live` and `prepared live` put
controls on an instrument you can play. In `string sheet`, tune a string in a spreadsheet.
Give it length, mass per length and tension with their physical units. Leave tension free and
assert that the string sounds A3. The sheet solves for the tension (528 N) and the box plays
the note. See `Piano` in [Synthesis](reference/synthesis.md) and the
[piano tour](sound.md#a-physically-modelled-piano).

[Open →](offline.html?file=assets/agent_transcripts/physical_piano/metadata.edn)

### bowed_strings

A violin's four strings under a bow you can hold. Launch `hold the bow` for sliders on its speed, force
and place, with the string drawn beside them in slow motion, or `draw a stroke` for a pad where your
pointer or pen is the bow. `phrase` plays a tune. `under the bow` shows the string stick and slip, and
`where it plays` maps the forces and places that give a note rather than a scratch. `sympathy`,
`harmonics` and `hot rosin` ring the strings you don't bow, rest a light finger on one, and let the
rosin melt. In `your own body`, change the outline and hear it as the instrument.
See [A Bowed String You Can Play](bowed_strings.md).

![Coloured dots over bow force and position: a wide blue region where the string gives its note, orange above it where it scratches, violet at the lower left where it thins, and two white lines close to the borders](assets/bowed_strings/wedge.png)

[Open →](offline.html?file=assets/agent_transcripts/bowed_strings/metadata.edn)

### muse_sequencer

Weights, then lock what you liked: a two-hand sequencer that draws scale degrees, chords and note
lengths from weights on sliders, over a piano roll that redraws as you move them. Raise
`lock length` to freeze the last events into a loop, then move `start`, `end`, `direction` and
`improvise`; re-run `muse` to hear it on the physical piano. `lock`, `ornaments` and `edit` show a
loop locked, improvised with mordents, turns and trills, and changed by hand; `live` plays on the
audio engine. See [Weights, then lock what you liked](pattern_language.md#weights-then-lock-what-you-liked).

[Open →](offline.html?file=assets/agent_transcripts/muse_sequencer/metadata.edn)

### shaded_relief

**Shaded relief of Corsica, lit like Rayshader.** The relief sections of
[engraved maps](engraved_atlas.md#light-and-shadow) as five boxes: "light passes" shows slope
light, cast shadows, ambient occlusion and their product; "shaded relief" the colour relief with
the engraving printed over it; "before and after" the coast around Calvi from the old and new
maps; "geography" towns, a railway and Monte Cinto drawn in longitude and latitude and projected
onto the map; and "sun slider" moves the sun. Downloads the zoom 11 and 12 terrain tiles (about 110) on first run.

![Four grey views of north-west Corsica: slope light, cast shadows, ambient occlusion and their product](assets/engraved_atlas/relief_layers.png)

[Open ↗](offline.html?file=assets/agent_transcripts/shaded_relief/metadata.edn) ·
[Walkthrough](engraved_atlas.md#light-and-shadow)

### uncrossed_leapers

**Knight paths that never cross.** The starting point for [uncrossed paths](knight_tour_workshop.md#uncrossed-paths):
the longest uncrossed knight paths and closed paths, checked against OEIS A003192 and A157416; the
best found on 8×8 and 9×9; five leapers on a rectangle, a cylinder and a torus, as a gallery and as a
sweep over board sizes; the longest 7×7 paths drawn by the knight-tour workshop's line and arc views;
a pen-plotter SVG sheet; and a box that checks a path you draw on the drawing layer. Pure CPU.

![Fifteen 7×7 boards, five leapers by three surfaces, each crossed by its longest uncrossed path in gold](assets/uncrossed_leapers/gallery.png)

[Open →](offline.html?file=assets/agent_transcripts/uncrossed_leapers/metadata.edn)

### staged_project

**A level built in stages.** The starting place of [Start a staged project](staged_projects.md): a
level of rooms and doors that changes only through `level.inspect` and `level.edit`, a blockout, the
paths to every loot point and the loot placement as builds, a gate that holds placement until every
loot point is in reach, the placement rule as a [qualified source](qualified_sources.md), and a
corpus of seeded variants built by the same stages. Open it and press **Build** on each stage.

[Open →](offline.html?file=assets/agent_transcripts/staged_project/metadata.edn)

### learned_pen

**A pen that keeps writing.** The starting point of [A learned pen](learned_pen.md): the Distill
handwriting LSTM, run in Kotlin, continues a stroke you give it; twelve different futures from one
stroke; a drawing panel the pen writes on from, with sliders for its temperature and noise while it
goes; one memory cell held high and low, changing the hand; a live magnifier on the pen tip with
its next-step ellipses; and a slider that colours the line by any of its 500 cells. Pure CPU and
nothing to install. Launch the third box and draw.

![Twelve copies of the same small yellow stroke in a grid, each followed by a different short run of pale blue handwriting](assets/learned_pen/futures.png)

[Open →](offline.html?file=assets/agent_transcripts/learned_pen/metadata.edn)

### a_pen_that_sees

**A pen that sees the ink around it.** The starting point of [A pen that sees](a_pen_that_sees.md):
a pen that senses nearby lines, after Henri Michaux's mescaline drawings, hatching beside a line
pass after pass where its blind twin wanders; cracks that stop where they meet a line; a field of
trembling columns grown from one stroke; the measures that separate seeing from blind; and two
drawing panels, one the pen hatches beside and one it fills with cracks. Pure CPU.

![A field of fine pale lines on black: dense columns of trembling vertical strokes laid side by side, each a run of passes echoing one another](assets/a_pen_that_sees/field.png)

- Loading the pen model: [`PenModel`](reference/machine-learning.md#pen-kt-penmodel) —
  [`bundled`](reference/machine-learning.md#pen-kt--penmodel-companion--bundled).

[Open →](offline.html?file=assets/agent_transcripts/a_pen_that_sees/metadata.edn)

### implicit_surface_points

**Evenly spaced points on any implicit surface.** The starting point of [Points on a
surface](mesh_examples.md#points-on-a-surface). Watch the points settle, first at uniform
spacing over a torus and then at a spacing that varies with its curvature. A drilled SolidSL
part adds a histogram of the spacing and the point count over time. Edit the shape or the
spacing and run the box again to watch the points settle into new positions. Pure CPU.

[Open →](offline.html?file=assets/agent_transcripts/implicit_surface_points/metadata.edn)

### points_on_any_surface

**Even triangles and even dots.** The starting point of [Even triangles with
`remesh`](mesh_examples.md#even-triangles-with-remesh): a marched blob and a Boolean before and after, with
every edge drawn; the error of a geodesic distance on a marched sphere and on the same sphere
remeshed; a body with thin limbs, its triangles and dots smaller where it bends; and two letters
[filled with dots](stipple_transport.md#dots-inside-a-drawn-shape), their holes left empty. Pure CPU.

![Four panels with every edge drawn: a marched blob and a drilled Boolean part, each beside the same shape in even triangles](assets/mesh_examples/remesh_even.png)

[Open →](offline.html?file=assets/agent_transcripts/points_on_any_surface/metadata.edn)

### optimal_transport_exact

**The best pairing, beside a fast one.** Turn a stippled sphere into a flower. The first box
compares `matchPointsExact` and `matchPoints` over six frames. The plot shows how the
solver’s bound on the relative cost error shrinks. Launch the second box and watch how
the two pairings move the dots back and forth. See [Optimal transport](optimal_transport.md). Pure CPU.

![Two rows of six frames of coloured dots turning a stippled sphere into a five-petalled flower, evenly spaced in the exact top row and clumped in the middle frames of the bottom row, above a line falling steadily as the gap closes](assets/optimal_transport/exact_morph.png)

[Open →](offline.html?file=assets/agent_transcripts/optimal_transport_exact/metadata.edn)

### manifold_diffusion

**Denoising score matching without leaving the manifold.** Forward tangent-OU and geodesic paths on
a sphere and flat torus, then learned reverse samples against exact target laws. The sphere box
compares an ambient Euclidean flow, including its radial residual; the torus box plots the exact
angular marginal against generated samples. See
[Splitting Diffusion on Manifolds](manifold_diffusion.md).

![Grey target and cyan generated samples on a sphere and a torus, with forward split trajectories between violet initial points and cyan terminal points](assets/manifold_diffusion/forward.png)

[Open →](offline.html?file=assets/agent_transcripts/manifold_diffusion/metadata.edn)

### walk_on_spheres_coupled

**Random walks that merge.** Neighbouring walks that meet carry on as one, so you can run
more walks with the same number of steps. Watch a cluster merge and compare the error and
cost of coupled and independent walks. In the last box, see heat diffuse into a square as
hot and cold spots travel around its walls. See
[Many points at once](walk_on_spheres.md#many-points-at-once-coupled-walks). Pure CPU.

[Open →](offline.html?file=assets/agent_transcripts/walk_on_spheres_coupled/metadata.edn)

### one_point_relaxation

**One relaxation for stipples and surface points.** Try `stipple` on a shaded sphere, then
`stippleAdaptive`, which lets the picture choose its own point count. A lighter print gets
fewer dots. Then settle points on a torus, put the same number on a rounded SolidSL cube, pair
them with `matchPointsExact` and morph back and forth. See [Morphing between two
surfaces](optimal_transport.md#morphing-between-two-surfaces). Pure CPU.

[Open →](offline.html?file=assets/agent_transcripts/one_point_relaxation/metadata.edn)

### eigendrum

**Draw a shape, hear it as a drum.** The starting point of [Eigendrum](eigendrum.md): the sixteen
lowest modes of a square drum, each playable alone; a polar-equation drum and its mesh; the
Gordon–Webb–Wolpert pair, two shapes with one spectrum; strikes on and off a nodal line; and a drum
from your last stroke on the drawing layer. Pure CPU.

![Two different seven-piece polygons outlined in yellow, each coloured orange and blue by its third mode](assets/eigendrum/kac.png)

[Open →](offline.html?file=assets/agent_transcripts/eigendrum/metadata.edn)

### harmonic_drum

**Design the drum that plays what you want.** The starting point of the second half of
[Eigendrum](eigendrum.md#ramans-harmonic-drum): a drum loaded like a tabla, whose nine lowest modes
fall into Raman's five harmonic tones; the sand figures of two modes at one pitch; a sweep of loading
radius and mass that finds the tabla; uniform shapes that cannot reach the octave; a layered syahi
fitted to 1:2:3:4:5; your drawn stroke bent into a drum that plays a major triad; and a live voice
morphing from the bare drum to the harmonic one. Pure CPU.

![Nine discs in five columns, each coloured orange and blue by one mode of a loaded drum, with white nodal lines](assets/eigendrum/raman.png)

[Open →](offline.html?file=assets/agent_transcripts/harmonic_drum/metadata.edn)

### drum_morph

**Bend a drum while it rings.** The playable part of [Eigendrum](eigendrum.md#bend-it-while-it-rings):
drag on a pad to change a drum's shape, click the head to strike it, and watch the modes slide past
each other in pitch. The next three follow a mode through a crossing and check it against full
solves, take a mode slowly and quickly past a near miss, and morph between your last two drawings. In the
last one a [rhythm](eigendrum.md#a-rhythm-on-a-changing-drum) written in words strikes the drum while a
second pattern bends it. Pure CPU.

![Lines of pitch against shape, an orange one and a blue one crossing among grey ones, above two rows of drums coloured by the crossing modes](assets/eigendrum/crossing.png)

[Open →](offline.html?file=assets/agent_transcripts/drum_morph/metadata.edn)

### penrose_spectra

**Strike a Penrose tiling.** The starting point of [The tiling as a graph](debruijn_tilings.md#the-tiling-as-a-graph):
counts of the tiling's zero-energy states against 81 − 50τ, beside a square lattice and a
jittered tiling; the confined states drawn on the tiles; the density of states and its gap; a sweep
over symmetry, disorder and offset sum; three strikes drawn as energy against pitch; two sliders that recount as you
drag; and a live `ModalDrum` voice (launch it). Pure CPU.

![Two grey Penrose tilings, one with orange discs on its three-edged vertices, one with a single ring of orange and blue discs](assets/penrose_spectra/states.png)

[Open →](offline.html?file=assets/agent_transcripts/penrose_spectra/metadata.edn)

### teaching_a_pen

**Pens with other hands.** The starting point of [Teaching a pen](teaching_a_pen.md): Hershey plotter
lettering and five drawing generators as corpora, the six pens Field ships trained on them each
drawing alone, one stroke continued in seven hands, a probe that finds which cells of a two-handed
pen know which hand it is in (and sixteen of them held, forcing one hand), a grid of scribbles you
click to keep as a corpus, and the handwriting pen fine-tuned on its own curliest work. Pure CPU.

![Six rows of pale line drawings, the corpora the pens learn from: Hershey lettering in three fonts; three harmonograph figures of decaying loops; three branching plants; three panels of Truchet tiles whose quarter-circle arcs join into winding curves; three tangles of flocking trails; and two lines alternating words of small loops with words of sharp zigzags](assets/teaching_a_pen/corpora.png)

- Generating the training drawings: [`PenDrawings`](reference/machine-learning.md#corpora-kt-pendrawings) —
  [`boids`](reference/machine-learning.md#corpora-kt--pendrawings--boids),
  [`harmonograph`](reference/machine-learning.md#corpora-kt--pendrawings--harmonograph),
  [`hershey`](reference/machine-learning.md#corpora-kt--pendrawings--hershey),
  [`plant`](reference/machine-learning.md#corpora-kt--pendrawings--plant),
  [`truchet`](reference/machine-learning.md#corpora-kt--pendrawings--truchet),
  [`twoHands`](reference/machine-learning.md#corpora-kt--pendrawings--twohands).
- Loading the pen model: [`PenModel`](reference/machine-learning.md#pen-kt-penmodel) —
  [`bundled`](reference/machine-learning.md#pen-kt--penmodel-companion--bundled).

[Open →](offline.html?file=assets/agent_transcripts/teaching_a_pen/metadata.edn)

### stipple_sheet

**A trained warp you can drag.** The live version of [Stipple transport](stipple_transport.md): one
box loads the small model the page trained and deforms 400 particles and a coordinate lattice with
it. Three sliders move transport time, movie time and the number of integration steps separately,
so you can push the sheet past the times it was trained on and watch where it stops holding.

![Field output with the loaded model: transport-time, movie-time and integration-step sliders above a transported particle sheet and its grid](assets/stipple_transport/field-sheet.png)

[Open →](offline.html?file=assets/agent_transcripts/stipple_sheet/metadata.edn)

### particle_video_reader

Inspect recorded trajectories as continuous polylines, with time, history length, identity color
and sampling-density controls. This portable example reads the same complete-trajectory subset
as the [Video particles](particle_video.md) walkthrough; it runs without a neural environment.

[Open →](offline.html?file=assets/agent_transcripts/particle_video_reader/metadata.edn)

### hello_display

Minimal blank-canvas macro that creates one runnable output box.

![One box named main on an otherwise empty canvas, its output a pale card reading "hello from OperationTranscript"](assets/macro-hello-display.png)

[Open →](offline.html?file=assets/agent_transcripts/hello_display/metadata.edn)

### ai4_iframe_hello

A single box embeds a page served by Field and exposes its iframe to AI4. Run the box, open its
AI Chat panel, and ask it to write “hello” in the textbox. [Live iframe tools](ai4_live_iframe.md)
explains the opt-in and the tools.

![A Field box with a dark webpage in its page output: a heading A textbox for AI4, an empty Message textbox, and a line saying Nothing typed yet](assets/ai4_live_iframe/hello.png)

[Open →](offline.html?file=assets/agent_transcripts/ai4_iframe_hello/metadata.edn)

### ai4_chat_pictures_travel

**A chat whose pictures travel with its document.** Run box 1 to give a box called Painter chat a
six-picture AI4 chat without a model, and let the document save. The chat's own file then links each picture as
`ai4_blobs/<name>.png`, which any Markdown viewer draws. Run box 2 to read that file back, see the pictures, and run
`pruneAiPictures` as a dry run: it would remove the two stray blobs box 1 left, and nothing the chat names. See
[the pictures in an AI4 chat](document_on_disk.md#the-pictures-in-an-ai4-chat).

[Open →](offline.html?file=assets/agent_transcripts/ai4_chat_pictures_travel/metadata.edn)

### ai4_marker_notes

One box keeps a sparkline at the end of a line of its code and moves a glyph along a step string. A
second box prints the lines AI4 reads about them when a turn starts: the sparkline's samples as
numbers, the histogram's bins, range, fullest bin and skew, and which step carries the glyph.
[What the model hears without asking](ai4_tools.md#what-the-model-hears-without-asking) explains them;
[Sparklines](visualizers.md#sparklines) shows the marker itself.

![The editor with a line chart of a wobbling sine after one line of code, ending in its latest value, and bars between 0 and 1 after another](assets/visualizers-sparklines.png)

[Open →](offline.html?file=assets/agent_transcripts/ai4_marker_notes/metadata.edn)

### ai4_cold_reader

One box gives AI4 two tools for reading this site as a newcomer: `cold_read_page` shows a page as it
stood at a git revision, and `report_stall` records each place the reader gets stuck. Run the box,
then ask its AI Chat panel to cold-read a page. [Scoring AI4 as a reader of these
docs](ai4_experiments.md#scoring-ai4-as-a-reader-of-these-docs) compares its stalls with an earlier
review.

[Open →](offline.html?file=assets/agent_transcripts/ai4_cold_reader/metadata.edn)

### spreadsheet_tour

A bill kept as a spreadsheet in one box, priced by `tax` and `discount` variables in a second. Run
**Rates** first, then **Bill**. Change a rate and run **Rates** again: the open sheet recomputes on the
next frame without running **Bill**. [Spreadsheets in a Box](spreadsheets.md) covers formulas, units
and the editing keys.

[Open →](offline.html?file=assets/agent_transcripts/spreadsheet_tour/metadata.edn)

### spreadsheet_constraints

Two sheets that solve for their cells. In **Temperature**, Celsius and Fahrenheit are both variables
and one assertion relates them: type a number into either and the other follows. In **Rectangle**,
width and height are held to an area of 40 and a width of at most 6. Run each box, then type into a
variable cell. [Solving for cells](spreadsheets.md#solving-for-cells) explains `free`, `eq`, `le`
and `ge`. For a variable with units, see `string sheet` in [physical_piano](#physical_piano).

[Open →](offline.html?file=assets/agent_transcripts/spreadsheet_constraints/metadata.edn)

### rail_cube

**Rail Cube train-track layouts.** The 47-point trefoil layout with a slider that builds it block by
block, scored and checked for a knot, and a launched search that finds every layout of a medium set
of blocks while you watch.
See [Rail Cube Layouts](rail_cube.md).

![A 9 by 7 by 6 box of translucent coloured cubes with a pale rail winding through them in a trefoil knot](assets/rail_cube/trefoil.png)

[Open →](offline.html?file=assets/agent_transcripts/rail_cube/metadata.edn)

### marf_field_clocks

Three boxes make the [MARF field-clock](marf.md) distinction visible. The first prints four
`STAGES` refusals beside the same spellings read silently under `CYCLES`; `"1 <0 3>"` there becomes
`1 1 1 1 1 1 1 1`. The second draws four readers over twelve cycles, including a reader whose
address and duration advance on different grids. The last computes a ledger of ten spellings
against all three clocks. `STEPS` recovers sub-cycle addresses, but it cannot choose between
simultaneous layers: the stack `"<0 3>, 1"` is refused rather than silently losing a layer.
All three boxes execute headless without an audio device; the separate `marf_demo` below includes
a live audio instrument and is compiled instead.

![the same two fields under both readings: a stepped address collapses under CYCLES, and a saw freezes under STEPS](assets/marf/marf-field-clocks.svg)

[Open →](offline.html?file=assets/agent_transcripts/marf_field_clocks/metadata.edn)

### profiling_timeline

Three real coroutine workloads: steady arithmetic, periodic CPU bursts,
and vector allocation. The fourth box records three seconds with JVM stacks and opens the timeline;
**Hot code** explores sampled classes, methods, and box lines within the same time brush.
Replay waits for launch startup, verifies the measured lanes and allocation, then stops the workers
so you can brush and explore a quiet, latched capture. Change the vector box's `reuse` flag to
compare construction with in-place `set` on Field's vectors. See [Profiling](profiling_timeline.md).

![A real three-second Field capture, brushed and zoomed, with separate lanes for steady arithmetic, periodic bursts, and vector allocation. The selected vector lane reports CPU time and allocated bytes](assets/profiling_timeline/brush.png)

[Open →](offline.html?file=assets/agent_transcripts/profiling_timeline/metadata.edn)

### smpte_timecode

**SMPTE timecode**, in four boxes, all pure CPU: drop-frame arithmetic (`00:00:59;29` + 1 frame is
`00:01:00;02`), four seconds of LTC rendered, made quiet, offset, noisy and played on a 0.9x to 1.1x
ramp, then decoded with a plot of decoded frame and measured speed against playback time, a MIDI Time
Code locate and two seconds of quarter frames driving a `TimecodeClock`, and a clock following LTC fed
in audio-sized blocks. See [SMPTE Timecode](smpte_timecode.md).

[Open →](offline.html?file=assets/agent_transcripts/smpte_timecode/metadata.edn)

### matrix_profile

**Motifs, discords and contrast**, in four boxes that use `afield.math.matrixprofile` (no GPU
needed). A random walk with a wiggle hidden three times, found by `matrixProfile(...).motifs()`; a
pulse train with one malformed beat, found by `discords()`; four noisy channels with a gesture in
two of them, which `multiMatrixProfile` finds along with the channels that carry it; and two sets
of examples where only one has a step, found by `contrastProfile(...).platos()`. Each box makes its
own signal from a fixed seed, so replace that with your own data.
See [Motifs, Discords and Contrast](matrix_profile.md).

- Finding motifs and discords: [`MatrixProfile`](reference/math.md#matrixprofile-kt-matrixprofile) —
  [`discords`](reference/math.md#matrixprofile-kt--matrixprofile--discords),
  [`motifs`](reference/math.md#matrixprofile-kt--matrixprofile--motifs).
- Computing the multivariate profile and motifs:
  [`MultiMatrixProfile`](reference/math.md#multidimensional-kt-multimatrixprofile) —
  [`motifs`](reference/math.md#multidimensional-kt--multimatrixprofile--motifs),
  [`profile`](reference/math.md#multidimensional-kt--multimatrixprofile--profile).

[Open →](offline.html?file=assets/agent_transcripts/matrix_profile/metadata.edn)

### ai4_chat_archive

**Reading a saved AI4 chat**, in four boxes: a lens viewer with the chat-log tools registered, the
chat's outline, one branch read through, and the statistics of a storyline lens. They read the
example chat that ships under `public/docs/assets/ai4_chat_archive`, so run Field from a checkout.
See [Reading Saved AI4 Chats](ai4_chat_archive.md).

![The start of the harbour chat outline: a header counting turns, replies, tool calls and images, then turn 1, the dusk painting: the request, each reply as its first line, and each run of tool calls as one round line with its addresses, count and time](assets/ai4_chat_archive/outline.png)

[Open →](offline.html?file=assets/agent_transcripts/ai4_chat_archive/metadata.edn)

### ai4_repo_tools

**The repo tools Field's agent edits a checkout with**, in one box. It makes a three-file toy checkout
in a temporary directory, then searches it, patches a misspelling, and reads the line back, all through
the same tools AI4 calls when a docs revision or a landing question runs on the `field` registration ([LLMs and Keys](llms.md)). The
rest of its output shows which files the job refuses to touch, including a path outside the
readable list, `..`, a symbolic link out of the root, `.git`, a read-only page, and a generated file. No model and no API key.

[Open →](offline.html?file=assets/agent_transcripts/ai4_repo_tools/metadata.edn)

### simulation_clock

The same instrument pointed at *simulation* time rather than wall-clock time, in two
boxes. The first runs two named coroutines — `Orbit`, stepping a phase on `stepSeconds`, and
`Pulse`, blinking on a 120/350 ms `delay` — inside a `withSimulationClock` driven by the box's own
`frames { }` loop, under an explicit `frameProfile("Playground", targetFps = 60.0,
allocationKiB = 128.0)` with two named scopes, `Simulation` and `Vectors`. The second records three
seconds with stacks and opens the timeline on its **Frames** tab, so the budget, the named scopes
and the child lanes all arrive in one capture. Nothing here is a service: the ordinary
**launch**/**stop** controls own the coroutines. On stop the box's own `finally` counts the children
that unwound, and the replay checks that count is exactly 2 alongside the lanes it expects (`Orbit` as a coroutine, `Vectors` as
a scope) and more than ten recorded frames. Replay records and then stops; launch the first box to
watch it play. It carries the same `reuse` flag as `profiling_timeline`, over 2048 vectors: flip it
and compare bytes per frame. See [Simulation time](profiling_timeline.md#simulation-time).

![Field's existing profiling panel displaying complete simulation frame intervals, allocation per frame, budget misses, and selectable slow intervals from a real capture](assets/simulation_clock/frames.png)

[Open →](offline.html?file=assets/agent_transcripts/simulation_clock/metadata.edn)

### drawing_notation

Six boxes on the drawing layer (`alt/option-d`) and the `notation` API. `draw` circles itself and draws an
arrow to `listen` that follows both boxes when you drag them; `read` prints every mark and what it
sits on; `listen` prints each stroke you draw. The other three read the drawing by cutting it:
`projection 1`, after Feldman, reads rectangles in a three-row grid as onsets, durations and
registers; `fontana mix`, after Cage, measures where a straight line you draw crosses six curves;
`crescendo` reads a hand-made hairpin's width at each beat as a dynamic. The replay runs all six
headless, since the drawing is data on the server and needs no window. See
[Drawing and Notation](drawing_and_notation.md).

[Open →](offline.html?file=assets/agent_transcripts/drawing_notation/metadata.edn)

### drawing_ropes

A drawing whose arrows are ropes. A slack arrow between two posts catches the shapes that fall into it, a heavy
mark pulls a light one up over a peg, and a lamp swings on a stroke of the pen. Run `drawing`, press ++alt+d++ to
see the marks, then run `fall`; `pull` plots how hard two of the ropes are pulling.
[Arrows as ropes](drawing_and_notation.md#arrows-as-ropes) explains it.

<video controls muted loop playsinline preload="metadata" src="assets/drawing_and_notation/ropes.mp4" width="2800" height="1400" style="max-width:100%;height:auto;aspect-ratio:2800/1400" aria-label="A hand-drawn scene falls under gravity: a crate, a ball, a diamond and the word 'catch!' drop into a slack arrow strung between two posts, which sags to hold them; a heavy red block sinks to the floor and draws a small purple one up to a round peg; and an orange lamp swings on a pen stroke below a beam."></video>

[Open →](offline.html?file=assets/agent_transcripts/drawing_ropes/metadata.edn)

### offline_viewer_demo

Three boxes show a small flock, an SVG chart, and the drawing layer around them. Each box has notes;
run `sketch` in Field to replace its frame, arrow, heading and underline. The saved drawing also
appears in the offline viewer before any box runs. CPU only. See [Drawing and Notation](drawing_and_notation.md).

[Open →](offline.html?file=assets/agent_transcripts/offline_viewer_demo/metadata.edn)

### notation_elements

The `notation` API end to end, in five boxes. `elements` draws one of every kind of mark from code
(shapes, lines, strokes, text, an arrow between boxes, a frame, a group) in each fill and stroke
style; `score` turns a frame into a score and reads the notes in it; `audit` calls every read, write
and cut and prints one line per call; `listen` reacts to strokes, arrows and text drawn by hand; and
`hand` sends a stroke, an arrow and a text from the page the way the drawing layer does. Run them in
that order, then press `alt/option-d` to see the drawing. See
[Drawing and Notation](drawing_and_notation.md).

[Open →](offline.html?file=assets/agent_transcripts/notation_elements/metadata.edn)

### slideshow_guide

A four-step guide over two small boxes. Run `tour` and follow the links in its note: the first step
selects the guide, the second selects `numbers` and draws a line to it while counting your visits,
the third opens `squares` with line 3 highlighted and a dashed line drawn to it, and the last has a
link whose callback updates a count the note shows. The whole tour, captured from a Field window
for [Interactive Guides](interactive_guides.md#a-guide-to-open):

<video controls muted loop playsinline preload="metadata" src="assets/interactive_guides/slideshow_guide.mp4" width="1500" height="620" style="max-width:100%;height:auto;aspect-ratio:1500/620" aria-label="The slideshow_guide document in a Field window: tour, numbers and squares on the left, the editor on the right. Tour's note types itself in and Start is clicked; numbers is selected and a green line runs from the note to it, with one visit counted; squares opens in the editor with line 3 marked and a dashed line to it; the last note's star link is clicked twice and the count reads 2; Finish closes the note."></video>

[Open →](offline.html?file=assets/agent_transcripts/slideshow_guide/metadata.edn)

### drawn_score

A drawn score, heard, as five boxes. `score` draws a frame named "score" with a piano roll of
rectangles, a glissando and a held note; `read` reads it with `notation.space` as eight beats of MIDI
pitch and prints its events; `play` decides in a dozen editable lines what each event means as notes,
builds a pattern with `patTimed` and renders two cycles offline into an audio player; `pentatonic`
reads the same drawing snapped to a scale; `listen back` finds the onsets and pitches in both renders
and plots what was heard against what was drawn. Draw your own notes in the frame and run the boxes
after `score` again. The replay runs all five headless: the drawing is data on the server and the
audio an offline buffer. See [A Drawn Score, Heard](chain_drawn_score.md).

- Interpreting and checking a drawn score:
  [`DrawnScoreDocs`](reference/patterns.md#drawnscoredocs-kt-drawnscoredocs) —
  [`interpret`](reference/patterns.md#drawnscoredocs-kt--drawnscoredocs--interpret),
  [`listen`](reference/patterns.md#drawnscoredocs-kt--drawnscoredocs--listen),
  [`pentatonic`](reference/patterns.md#drawnscoredocs-kt--drawnscoredocs--pentatonic).

[Open →](offline.html?file=assets/agent_transcripts/drawn_score/metadata.edn)

### stroke_playheads

Playheads along drawn strokes, after anima, as four boxes. `strokes` draws three crossing strokes
named wave, rise and arc; `meet` reads them back as tracks with `StrokePlayheads`, runs 32 beats and
circles every place two playheads met at a crossing; `play` shows a piano roll per track and renders
the notes into an audio player; `listen back` renders each track alone, finds its onsets and pitches,
and plots the wave's heard transposition against the meetings. Redraw a stroke with ++alt+d++, keep
its name, and run the boxes after `strokes` again. See
[Playheads along strokes](chain_drawn_score.md#playheads-along-strokes).

![Three crossing strokes, a blue wave, an orange rise and a green arc, with orange circles where two playheads met, beside a list of eight meetings by beat](assets/chain_drawn_score/playheads.png)

[Open →](offline.html?file=assets/agent_transcripts/stroke_playheads/metadata.edn)

### stroke_playheads_live

The live mode of [playheads along strokes](chain_drawn_score.md#playing-live-and-redrawing-as-it-plays),
as three boxes. `strokes` draws the three crossing strokes; `live` asks the wave's track for a
`liveVoice`, which loops on the audio thread and sounds the stroke's height as pitch, with a
"redrawn" checkbox that restrokes the wave as it plays; `measured` renders the same voice block by
block with a restroke at four seconds and plots the pitch heard against the pitch drawn.

[Open →](offline.html?file=assets/agent_transcripts/stroke_playheads_live/metadata.edn)

### chain_tracked_body

In [A Tracked Body, Measured and Heard](chain_tracked_body.md), two boxes turn a pose recording
from *Ballet Mécanique* into a drawing and a sound. `measured` fills WiVRn's eight body slots and
uses `BodyGeometry` to trace the right wrist's distance from the body, drawing over film stills;
`heard` plays that distance as a `patTimed` pattern. Both run headless, without a headset.

[Open →](offline.html?file=assets/agent_transcripts/chain_tracked_body/metadata.edn)

### drawn_morph

A drawn morph, heard, as five boxes. `shapes` draws a circle named "from" and a heart named "to" on
the drawing layer; `paired` reads both strokes back, gives each 240 points evenly spaced by arc
length with `resampleByLength`, pairs them with `matchPoints` and draws the pairs, matched and by
list index; `morph` draws five steps of each pairing; `spread` plots how big the cloud is through
the morph; `play` turns the morph, out and back, into 32 notes whose pitch is that size and renders
both pairings into audio players. Draw two strokes of your own and follow the comment in `shapes`.
The replay runs all five headless. See [A Drawn Morph, Heard](chain_drawn_morph.md).

[Open →](offline.html?file=assets/agent_transcripts/drawn_morph/metadata.edn)

### drawn_paint

Drawn strokes become paint, as six boxes. `strokes` draws three pen strokes on the drawing layer,
each with a pen pressure at every point, and plots the pressure along each; `paint` paints them with
a round brush whose `swell` follows the pen, follows the pen's pressure squared, and stays even;
`crossings` crosses wet yellow and red bands with blue, crosses them again dried, and smears them
with a clean hog brush and a badger blender; `drying` crosses one band after 0 to 100 simulated
hours; `meadow` paints a meadow at evening from 560 strokes on a red-ground oil canvas; `pencil`
draws the first three strokes in a 6B pencil. Every box reads the strokes in one region of the
drawing, so strokes you draw there with a tablet pen are painted too. All but `strokes` need the
optional paint library (`./gradlew buildPaintNative`); without it they say where they looked and
stop. See [Drawn Strokes Become Paint](chain_drawn_paint.md).

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="dp_meadow" screenshot="assets/chain_drawn_paint/starting_point.png" transcript="dev_docs/agents/transcripts/drawn_paint.yaml" padding="0" wait="0" timeout="300" requires="paint" embed=true hidden=true name="agent-transcripts-drawn-paint" alt="The meadow box of the drawn_paint starting point and, below it, its output panel showing the finished oil painting of a meadow at evening, sky and clouds over a field of grass and red poppies."}
// The transcript built the six boxes and ran them; this captures `meadow` and its output panel.
ui.pause(1500)
```

[Open →](offline.html?file=assets/agent_transcripts/drawn_paint/metadata.edn)

### studies_rings

A study in three boxes. `rings` holds three numbers in a property, a ring count, the brightness of
the dark bands and a warmth, and its code makes a [`SourceFramesStudy`](reference/workspace.md#sourceframesstudy-kt-sourceframesstudy) of that property with a CPU
painter and passes it to `registerStudyTools`, so the document's AI4 chat gets the ten Rings tools.
`change it` finds the study with `fromContextWithNameOrNull`, checks the property in as the first
revision if there is none, and flips warmth with SetNumbers on each run, showing the new revision over
its parent and their difference. `try things` sweeps the ring count across five values and tries two
candidates, 15 rings and lighter dark bands, without publishing either. All three run headless. See
[Studies](studies.md).

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/studies_rings.png" capture="box" open-outputs="true" embed=true hidden=true timeout="300" padding="12" name="gallery-studies-rings" alt="The change it box's output: the rings study's new revision, blue rings, above its parent, the same rings in warm orange, and their difference image" macro-file="../../dev_docs/agents/transcripts/studies_rings.yaml" capture-box="rings_change"}
// The transcript builds the three boxes and runs them; this is change it's output.
```

- Editing, inspecting and comparing source variants:
  [`SourceFramesStudy`](reference/workspace.md#sourceframesstudy-kt-sourceframesstudy) —
  [`edit`](reference/workspace.md#sourceframesstudy-kt--sourceframesstudy--edit),
  [`inspect`](reference/workspace.md#sourceframesstudy-kt--sourceframesstudy--inspect),
  [`setNumbers`](reference/workspace.md#sourceframesstudy-kt--sourceframesstudy--setnumbers),
  [`sweep`](reference/workspace.md#sourceframesstudy-kt--sourceframesstudy--sweep),
  [`tryVariants`](reference/workspace.md#sourceframesstudy-kt--sourceframesstudy--tryvariants).

[Open →](offline.html?file=assets/agent_transcripts/studies_rings/metadata.edn)

### lua_demo

**Lua inside Field, over LuaJIT.** A Kotlin root whose `mainLanguage` makes eleven boxes under it
Lua, and a Kotlin box that reads their line notes. **hello** prints `hello from LuaJIT 2.1…` and
`x is 42`; **this box** counts its own runs in `box.counter`; **drawing** makes twenty-six FLines from
Lua; **wave** (launch) redraws a sine wave in `update(dt)` every frame; **spawned** (launch) prints
four ticks half a second apart from a coroutine; **an error** is marked on line 3; **runaway**, a
`while true do end`, is stopped after one second on line 4; **jit** times the same loop interpreted
and compiled (about 5× apart); **controls** redraws a circle from a Lua slider; **sequencer** picks
eight notes from a scale in Lua, measures them with `field.render` and loops them through Field's
pattern voice with `play`. Needs `brew install luajit`. CI replays the graph and runs the Kotlin root,
which needs no LuaJIT; the Lua boxes are a guest language, and `LuaStateTest`/`LuaBoxTest` run Lua
against a real `lua_State`. See [Lua in a Box](lua.md).

[Open →](offline.html?file=assets/agent_transcripts/lua_demo/metadata.edn)

### norns_demo

**A norns host in a Lua box.** A Kotlin root whose `mainLanguage` makes six boxes under it Lua, each
using `require "norns"`. **orbits** (launch) is a norns script written in the box: five planets on a
128×64 screen in the `norns` panel, a PolyPerc note each time one comes round, K1–K3 and E1–E3 as keys
in `controls`; **orbits, rendered** runs the same script offline for eight seconds with an encoder
turn and a key press, into a player and a .wav; **fetch the scripts** clones SPIKE the Percussionist's
noiz virus and om-i-god's anima from GitHub into `~/.afield/norns/code/`; **noiz virus** (launch) runs
it live; **noiz virus, rendered** and **anima, rendered** run them offline, write screens and a .wav,
and print what of the norns API they reached that Field stubs. Needs `brew install luajit`. CI replays
the graph and runs the Kotlin root only; `NornsHostTest` runs the host against a real `lua_State`. See
[Lua in a Box](lua.md#a-norns-host).

![A Lua box's output with two panels. The norns panel is a black 128 by 64 screen shown four times larger: five grey orbits round a white dot, a planet on each orbit, two of them bright, and beside them the words orbits and bpm 140. The sound panel below is a six-second player whose waveform is a run of short plucked notes.](assets/lua/norns.png)

[Open →](offline.html?file=assets/agent_transcripts/norns_demo/metadata.edn)

### hello_display_capture

The same single display box, paired with the backdoor capture commands
(`wait-output` / `output` / `screenshot-box`) that collect its output events and a cropped
screenshot. Capture is a transport concern, so it lives in backdoor commands, not in the macro.

[Open →](offline.html?file=assets/agent_transcripts/hello_display_capture/metadata.edn)

### two_box_context

Creates a parent/child pair and verifies the child inherits graph context from
its parent.

[Open →](offline.html?file=assets/agent_transcripts/two_box_context/metadata.edn)

### cloth_simdverlet_start

The starting place for cloth: a [`SimdVerlet`](reference/simulation.md#simdverlet-kt-simdverlet), a 20 x 10 cloth put into
it with `sim.addCloth(...)`, an explicit `loop { }` that runs the physics, and
`sim.debugLines()` (a segment per distance constraint, a dot per particle, the pins in red, a
whisker per velocity) through `showPlane`, so the whole scene is CPU physics and Skia SVG with no
Window and no Renderer. Its comments record what the numbers do: the constraint solve
is force-based, so `stiffness * iterations` is the spring constant that decides everything, and on
this sheet 60 x 16 settles at 11 % peak strain while 150 x 16 diverges to NaN. A frame loop cannot
run to completion, so CI launches it, advances 90 runloop frames, and stops it.
[Particles, Cloth & Constraints](physics.md) explains the physics and derives that ladder.

![Four panels of the same cloth at stiffness-times-iterations products of 6, 64, 320 and 960, on one shared window so the rungs are comparable: at product 6 the sheet has stretched into a tall narrow web, at 64 it is a recognisable but slack cloth, and at 320 and 960 it is a sheet with shallow festoons between the pins. Each caption gives the product and the worst strain reached over four hundred frames](assets/physics/tuning_ladder.png)

- Constructing cloth, strands and collision constraints:
  [`SimdVerlet`](reference/simulation.md#simdverlet-kt-simdverlet) —
  [`addCloth`](reference/simulation.md#cloth-kt--addcloth).

[Open →](offline.html?file=assets/agent_transcripts/cloth_simdverlet_start/metadata.edn)

### slinky_escalator

**A slinky walking down stairs.** A [`SlinkyOnStairs`](reference/simulation.md#slinky-kt-slinkyonstairs)
in one `loop { }` box: forty rainbow coils that a hand starts over the top step, then walk end
over end down the flight on their own, shown at a fifth of their speed. Sliders set the tread
depth, the step rise, the spring constant, an escalator's speed and the slow motion; a button
starts it again. Set the escalator near 0.09 s per step and the slinky walks down it about as
fast as it rises.
[A slinky walking down stairs](physics.md#a-slinky-walking-down-stairs) explains the model.

[Open →](offline.html?file=assets/agent_transcripts/slinky_escalator/metadata.edn)

### cosserat_rod_contact

**Elastic rods with contact and cables.** Three [`CosseratRod`](physics.md#cosseratrod) boxes. In the
first a rubber rod, free at both ends, falls onto a ball and the ground and settles over it,
held by friction; sliders set its Young's modulus, the friction and the drop height, and a button drops it
again. In the second a rod clamped upright curls left and right as a cable down each side is
shortened in turn, with a slider for how far the cables pull. In the third a rod and an implicit
cloth fall onto one shared list of colliders, a capsule rail, a box crate and the floor.

[Open →](offline.html?file=assets/agent_transcripts/cosserat_rod_contact/metadata.edn)

### rigid_bodies_2d

**Drawn shapes that fall, stack and get stirred.** Two boxes on
[`Dyn4jScene`](physics.md#rigid-bodies-in-the-plane), each a `loop { }`. In the first, stars, hooks,
planks and balls drop into a tray and heap up, the hooks catching on their neighbours. In the second
the letters of a word fall into a bowl and a turning paddle stirs them; sliders set how fast it
turns and how strong gravity is. Change `word` and run it again to stir something else.

<video controls muted loop playsinline preload="metadata" src="assets/physics/rigid_pile.mp4" width="1534" height="1038" style="max-width:100%;height:auto;aspect-ratio:1534/1038" aria-label="Brightly coloured stars, C-shaped hooks, planks and balls rain into a grey tray with leaning walls, tumble and roll, and settle into a heap with hooks hanging over their neighbours."></video>

[Open →](offline.html?file=assets/agent_transcripts/rigid_bodies_2d/metadata.edn)

### simdverlet_world

The world the cloth above hangs in: colliders, tearing and wind, plus a rope
that can be knotted into a sheet. Four boxes: one each for draping over something, coming apart and
flying, and a fourth where all of it runs in one simulation. A collider is a **post-solve position
projection** rather than a force, and it has to be: because the solve is force-based,
a penalty collider runs once against springs acting at `stiffness * iterations`, so it either fails
to hold or explodes. Box 4 is the one to touch: at the shipped `tearThreshold = 0.6f` the sheet
holds and touches nothing, at `0.25f` a rip opens where the rope pulls and the pieces land on the
sphere and the floor, and both ends of that sentence are asserted by
`SimdVerletTearingTest.theWholeWorldLayerInOneSceneBehavesAsTheDemoSaysItWill`. Like the cloth, it
`launch`es rather than executes.

- Constructing cloth, strands and collision constraints:
  [`SimdVerlet`](reference/simulation.md#simdverlet-kt-simdverlet) —
  [`addCloth`](reference/simulation.md#cloth-kt--addcloth),
  [`addColliders`](reference/simulation.md#simdverletcolliders-kt--addcolliders),
  [`addStrand`](reference/simulation.md#strand-kt--addstrand).

[Open →](offline.html?file=assets/agent_transcripts/simdverlet_world/metadata.edn)

### fabric_and_rigid_bodies

**Ropes and cloth that catch things, hold things up and tear.** Three boxes on
[`SimdVerletDyn4jBridge`](physics.md#ropes-and-cloth-that-push-back), each a `loop { }`. Crates and
balls fall into a rope hammock, which sags to fit them. A plank hangs from two ropes while heavier and
heavier crates are set down on it until a rope breaks. The caption shows what the knots carry and
the true weight. A sheet held at both sides bounces a light ball, then a heavy one goes through it;
a slider sets its weight.

<video controls muted loop playsinline preload="metadata" src="assets/physics/rope_hammock.mp4" width="1534" height="1236" style="max-width:100%;height:auto;aspect-ratio:1534/1236" aria-label="An orange rope hung slack between two points. Coloured outlined crates and balls fall into it one after another, the rope kinking and swaying at each landing, until nine of them lie heaped in a hammock pulled down to fit them."></video>

[Open →](offline.html?file=assets/agent_transcripts/fabric_and_rigid_bodies/metadata.edn)

### evolving_water_bugs

A genetic algorithm that evolves little 2D creatures of points, springs and motorised joints, with
every point a foot that steps on its own cycle. The library evolves the body, the foot timing and
the joint curves together; the box says what world they live in. In `water_bug` that is a water
surface seen from above: a foot that touches down grips the surface film where it landed, and one
that is up drags through the water. That rule is a dozen lines of `ContactModel` in the box, next
to the fitness that rewards distance and charges for stretching and effort. `ground_crawler` swaps
in a floor and gravity and scores only horizontal distance, and nothing else changes. Evolution runs
on its own thread and both loops draw the current champion; CI launches them, advances 90 frames,
and stops them.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/evolving_water_bugs.png" capture="box" open-outputs="true" run-box="water_bug" execution="launch" wait="20" embed=true hidden=true timeout="300" padding="12" name="gallery-evolving-water-bugs" alt="The water bug box's output after twenty seconds of evolution, headed with its generation and best score: one bar per foot showing when it grips the surface, and below them the current champion, a chain of blue points with two orange gripping feet" macro-file="../../dev_docs/agents/transcripts/evolving_water_bugs.yaml" capture-box="water_bug"}
// The transcript runs both loops for 90 frames and stops them; this relaunches water_bug and captures its champion.
```

[Open →](offline.html?file=assets/agent_transcripts/evolving_water_bugs/metadata.edn)

### inertial_movement

Motion that survives being interrupted, as three boxes that get longer in
that order. `inertial_hello` is five declarations: a `goal` that jumps between two values, an
`inertialTo` chasing it, and `showSignals` on the last 240 readings — the smallest thing that
wiggles. `inertial_vs_restarting` adds one line, a `startAt` on every frame: restarting a blend throws away the speed it had, which is what any one-shot ease does
each time you re-aim it, so against a target that never holds still the restarted arm never gets
going at all. `movement_playground` is the interactive one — drag an XY pad and a character chases it
through `MovementState`, with every parameter on a live slider, against a grey ghost of the same
model with the smoothing half-lives at zero, so the gap between the two is what the smoothing is
adding and `lag compensation` is what takes it back. No `AtomicReference` anywhere: the Framer runs
one coroutine at a time, so a plain `var` per control is enough. All three are `loop { }`s, so CI
launches them, advances 90 frames, and stops them.

[Open →](offline.html?file=assets/agent_transcripts/inertial_movement/metadata.edn)

### flow_islands

Three boxes, and a flow-matching generator graded by a Datalog program. `fi_cloud` trains
`flowMatch` on two interlocking half-moons and samples 200 new points; `fi_islands` hands both
clouds to `Datalog` as facts, counts the target points near each sample, calls a sample with none a
stray, and labels the connected pieces with and without the strays; `fi_draw` draws the samples
coloured by piece, strays in red. See [the walkthrough](chain_flow_islands.md).

- Sampling and integrating the learned flow:
  [`FlowMatchField`](reference/machine-learning.md#flowmatching-kt-flowmatchfield) —
  [`sample`](reference/machine-learning.md#flowmatching-kt--flowmatchfield--sample).

[Open →](offline.html?file=assets/agent_transcripts/flow_islands/metadata.edn)

### stencil_bridges

Three boxes, and a word becomes a stencil. `sb_cut` lays out "BRIDGE", subtracts the glyph
outlines from a rounded plate with Manifold and splits the rest into pieces; `sb_judge` hands the
pieces and the glyph extents to `Datalog`, which calls the largest piece the plate and lists the
letters that lose a piece; `sb_bridge` cuts a bar through just those letters and counts the pieces
again. See [the walkthrough](chain_stencil_bridges.md).

[Open →](offline.html?file=assets/agent_transcripts/stencil_bridges/metadata.edn)

### point_matching

One-to-one matching between point clouds, a million points a side, with `matchPoints` and the
`BspOt2D` matcher behind it, in three boxes that get bigger in that order. `match_hello` pairs 600
points in a disc with 600 on a ring around it and draws every pair twice: matched, which comes out
as a sunburst, and paired by list index, which is a tangle of chords through the middle.
`square_to_heart` is a launched loop that flows 4000 points from a square into a heart and back,
the matched version beside the index-order one. Each point keeps the colour of where it started, so
on the left the colours stay in their sectors and on the right they turn to grey mush half way.
`million_pixels` makes every pixel of a 1024 x 1024 square a source point, scatters a million
targets through three discs, and paints each pixel with where its target sits in its disc: hue for
the angle, lightness for the distance from the centre. The result is three colour wheels, each
stretched over the part of the square that drains into it. The boundaries between them are the BSP
splits; where the eight merged trees disagree, the edge goes grainy. The matcher splits along
Gaussian-guided directions as the reference implementation does, and on these shapes it lands a few
percent above the exact optimum (`BspOtTest` measures it against the Hungarian answer). CI executes
the two still boxes, launches the morph for 90 frames, and stops it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/point_matching/million_pixels.png" capture="box" open-outputs="true" wait-output=true wait-output-kind="all" wait-output-contains="rms travel" embed=true hidden=true timeout="300" padding="12" name="point-matching-million" alt="A square filled edge to edge with three large distorted colour wheels: one covering the upper left and centre, a smaller one at the upper right, and one across the bottom. Each wheel's hues run all the way round a dark centre and pale towards its rim. Where two wheels meet the boundary is a straight or gently curved seam, ragged and speckled in places" macro-file="../../dev_docs/agents/transcripts/point_matching.yaml" capture-box="million_pixels"}
// The transcript builds and runs all three boxes; this is million_pixels' output.
```

[Open →](offline.html?file=assets/agent_transcripts/point_matching/metadata.edn)

### shared_kotlin_garden

A declaration box defines `Flower`; Garden settings publishes one through `prop<Flower>` and its
child reads the fields. See [Connecting boxes](tour_connecting_boxes.md#share-a-type-between-boxes).

[Open →](offline.html?file=assets/agent_transcripts/shared_kotlin_garden/metadata.edn)

### curve_construction

Where would you cut this stroke in two? [Try the drawing](assets/figures/curve-construction.html).
Turn on **Source**. Take **Depth** to zero, then add one level at a time. The grey stroke
stays put. At depth 2 you have four pieces. At depth 3 you have eight. The orange
radii point to the centres of the arcs. Turn up **Overstep** to see where each
piece would have gone if it had carried on past the join.

![The audience slide at depth 3, with the eight fitted pieces, arc centres and pink blend zones](assets/figures/curve-slide.png)

Run **Construction** in Field, then **Refinement**. Move the refinement slider from
`0` to `1`. The white line moves from four pieces to eight, sweeping out the blue
patches. In [Garden](#lobe_garden) we'll take one of those patches and draw inside it.

For the slide, run **Presentation** in Electron after **Construction**.
[How the figure gets onto the slide](box_output.md#portable-figures).

[Open →](offline.html?file=assets/agent_transcripts/curve_construction/metadata.edn)

### lobe_garden

Start with [the construction drawing](#curve_construction) and switch between depths 2 and 3.
You’ve drawn the same stroke twice, once with four pieces and once with eight.
Where the two drawings part company and meet again they enclose a patch, a *lobe*.
What could you draw in the space you gain by getting a curve slightly wrong?

Run **Garden** in Field. Pick a patch on **Quill** and look at the enlargement on the
right. Click inside the blue graph below it. The white crossbar moves along the patch
and the height of the graph tells you how long that bar is. Follow a down arrow to
see what happens to this part of the stroke at the next refinement.

**Grow** uses that moving bar as a coordinate system. In `lobe.point(t, v)`, `t`
chooses the bar and `v` takes you along it, from one edge at `-1`, through the spine
at `0`, to the other edge at `1`. The same little drawing can now fit a long sliver
on **Quill** or turn a corner on **Scroll**.

Try changing `width` from `0.41` to `0.15` in **Leaf** and run just that box.
The leaves get narrower while their roots and tips stay put. Now replace
`sin(PI * u)` with `sin(3 * PI * u)`. How many times do the sides of each leaf cross?
[Walk through the sheet](fline_examples.md#a-lobe-of-its-own).

[Open →](offline.html?file=assets/agent_transcripts/lobe_garden/metadata.edn)

### dataframe_typed_columns

Kotlin DataFrame's compiler plugin, which types a DataFrame by the
columns it actually contains: `people.age` with no `df["age"]`, no cast and no generated accessors in
the project. Box 2 is the one that cannot pass by accident: `filter { age >= 18 }` drops Alice and
`add("decade") { age / 10 }` prints `[3, 4]` for a column that exists only because the plugin
interpreted the call at compile time. Box 4 is the one that makes it live-codeable, and it runs
twice. The plugin's inferred type is built from *local* classes at body-resolve, so it cannot appear
in a snippet property's type and a frame left in a box would come back as `DataFrame<Any>`, fatal
for a loop whose whole point is to load once and then poke at the result. `typed("People")` reads the
frame's runtime columns and writes `@DataSchema interface People { … }` into the box's preamble, and a
schema declared in an earlier snippet *is* one the plugin generates accessors for. So the second
execution prints `ages: [15, 30, 45]` off a frame it never reloaded.

[Open →](offline.html?file=assets/agent_transcripts/dataframe_typed_columns/metadata.edn)

### linalg_thumbnails_demo

Each box evaluates one `afield.math.linalg` value; on execute its
output shows the terse text head plus a small inline SVG thumbnail the `ValueVisualizer` draws: an
auto-scaled arrow for vectors (isometric for `vec3`), a diverging heatmap grid for matrices.

![A map of mat3, mat4 and quaternion values, each with its terse text head and a diverging heatmap grid beside it](assets/visualizers-linalg-map.png)

[Open →](offline.html?file=assets/agent_transcripts/linalg_thumbnails_demo/metadata.edn)

### control_surface_laws

Three controls beyond the plain slider: a slider **law**
(logarithmic, taper, bipolar), a **momentary button**, and a read-only **meter** fed by a `source`
lambda at 30 Hz. Four sliders cover the same 20 Hz–20 kHz range (1 kHz sits at 56.6% of a
logarithmic track and 4.90% of a linear one), and a button sits beside a checkbox so you can feel
the difference between a gesture and a state.

[Open →](offline.html?file=assets/agent_transcripts/control_surface_laws/metadata.edn)

### fn_differentiable_fit_demo

A self-contained demo of the differentiable fitter
(`afield.math.functions.fitBest` / `fitGradient`), the gradient-descent counterpart to the genetic
`evolve()`. The target is a product of two oscillators with a seed chosen to be wrong; a single
`fitGradient` stalls in a frequency local-minimum, so the demo uses `fitBest` (jittered restarts) to
land in the global basin. On execute it plots the target and the fitted curve and returns an RMSE
before→after summary with a loss-trajectory sparkline.

[Open →](offline.html?file=assets/agent_transcripts/fn_differentiable_fit_demo/metadata.edn)

### pat_fn_graph_fit

A rhythm as a graph you can fit. `patFn(...)` turns a pattern of kernel atoms
(`g:(value,sigma)`, `adsr:(…)`) into a `Functions.Fn`, and that `Fn` carries a real graph node whose
leaves are the numbers written in the pattern text, so `fitGradient` tunes a *rhythm*. Box 1 prints
the node: its op, its role-tagged knobs (`atom0.sigma`, `atom1.attack`, `cps`) and their values. Box 2
fits a two-bump target from a seed with the right structure and the wrong numbers, plots the two on
top of each other, and prints the fitted gesture back out as pattern text you can paste anywhere. Box
3 shows a difficult starting point: the same fit stalls when the high/low heights are reversed and
their values also differ from the target.

![Two plots, target and fitted, lying on top of each other, above the fitted pattern text and the RMSE before and after](assets/pattern_language/fn-fit.png)

[Open →](offline.html?file=assets/agent_transcripts/pat_fn_graph_fit/metadata.edn)

### pattern_language_composition

[The pattern language](pattern_language.md) as eight independent
boxes, six of which render their own audio offline. *Continuous signals* prints the exact rational
midpoint of `PatArc(3/7, 5/7)`, because a pattern is a function of a time *interval* and the
arithmetic is rational rather than floating point. *Whose rhythm survives* is the one to read
slowly: `|+|`, `|+` and `+|` over `"0 1"` and `"10 20 30"` produce 4, 2 and 3 events, so the bar is
which side's structure the result keeps. *A parameter, not a staircase* attaches `sine().rangex(300,
6000)` as a cutoff and prints the note count at `bd*4`, `bd*8` and `bd*16` to show it unchanged,
then runs the control arm, `appBoth` over a segmented curve, which fragments the rhythm. *Hear the
difference* measures its own render: it detects the hat onsets and prints
the level coefficient of variation of the flat half beside the modulated half. *Voice leading*
prints total movement as written against voice-led, and then both pitch-class sets: the harmony
does not change and the movement does.
*Groove* prints swung off-beats as exact rationals, a third of a subdivision late; *mini-notation
markers* checks three shorthand/bracket pairs (`bd sd . hh hh hh` against `[bd sd] [hh hh hh]`, and
the `_` and `!` forms) arc-for-arc and value-for-value and prints the boolean; and *playground* is
the box to edit. `showPatRoll` is SVG into `display()` and `showPatAudio` renders through a
deterministic CPU voice into an inline player, so there is no audio device and no window anywhere in
this file.

![Piano roll showing the three structure-choice combinators producing four, two and three events](assets/pattern_language/structure-choice.png)

- Measurements of rendered sound: [`PatSoundDocs`](reference/patterns.md#patsounddocs-kt-patsounddocs) —
  [`onsetPeaks`](reference/patterns.md#patsounddocs-kt--patsounddocs--onsetpeaks),
  [`variation`](reference/patterns.md#patsounddocs-kt--patsounddocs--variation).

[Open →](offline.html?file=assets/agent_transcripts/pattern_language_composition/metadata.edn)

### sentence_diagrams

[Sentence diagrams](sentence_diagrams.md): four complete retained-parse examples covering a
shared constituent/dependency diagram, a canopy, decorated dependency arcs and Reed–Kellogg
sentence furniture. The diagrams use real cached Stanza responses and Field's FLine-to-SVG
renderer, including glyph outlines. No parser service, model download or GPU is needed.

[Open →](offline.html?file=assets/agent_transcripts/sentence_diagrams/metadata.edn)

### dependency_length

[Dependency length in real texts](sentence_diagrams.md#dependency-length-in-real-texts): the Gettysburg Address, the first chapters
of Pride and Prejudice and Moby-Dick, Shakespeare's first ten sonnets and Genesis 1, measured the way
Futrell, Mahowald and Gibson measured 37 languages. One sentence is drawn beside random reorderings of
its tree, the speech as small multiples with each sentence's ratio to chance, and every sentence's
total against its length. The parses are retained, so no parser is needed.

[Open →](offline.html?file=assets/agent_transcripts/dependency_length/metadata.edn)

### kolakoski_euclid

**Kolakoski counts, Euclid places.** A Euclidean rhythm spreads a density you chose in advance as
evenly as it can; the Kolakoski word is the only sequence over `{1,2}` that is its own run-length
encoding. Crossing them gives a rhythm that is locally maximally even and globally self-describing:
the word says how many hits a group of slots gets, `bjorklund` says where inside the group they sit.
Box 1 is the flat version in two lines — eight groups of three slots, twelve onsets — rolled against
`euclid(12,24)` and `kolakoski(24)` at the *same* density, so what separates the three lanes is
distribution and nothing else, and played at two of those distributions so it is a sound as well as
a figure. Box 2 runs the same rule recursively: each pulse takes the next term as its child count,
`bjorklund` places the children on the parent's own grid, and each child runs until the next one, so
a level always tiles the bar and a count of 1 is a pulse that holds. The level sizes are then the
word's own partial sums — 1, 1, 2, 3, 4, 7 — and the last four levels play one voice each, coarse
loud and fine quiet, because every coarse onset is also a fine one and at equal gain the hierarchy
collapses into a pile. Box 3 pins a player to the *canvas* rather than to an output, through the
`customization` property, which is saved with the document.

Three details of the scene. The bar is 24 slots, so at
the docs-usual `cps = 2` it plays 24 hits a second and fuses into a growl; it runs at 0.35. The
audio is `showDirtAudio`, which mixes the real Dirt-Samples offline, where `showPatAudio` renders
`sd` and `hh` as filtered white noise; with no sample library on the machine every token falls back
to that synth voice and the scene still runs. And every output has its own channel and every channel
is opened, because an unopened channel is collapsed to zero height and a second write to one channel
replaces the first.

![Piano roll of the hybrid above euclid(12,24) and kolakoski(24) at the same density: the hybrid bunches its onsets into pairs where the Euclidean lane alternates evenly](assets/pattern_language/kolakoski-euclid.png)

[Open →](offline.html?file=assets/agent_transcripts/kolakoski_euclid/metadata.edn)

### datalog_rhythm_rules

[Rules that decide when notes play](datalog.md#rules-that-decide-when-notes-play): Datalog
`event(Instrument, Note, Velocity, T)` rules over a sixteen-step bar, after
[Dogalog](https://github.com/danja/dogalog). Box 1 writes a Euclidean kick, brings in a snare and
hats with `within`, and picks a lead from `scale(48, minor_pent, ...)`. It prints each bar's grid
and plays four bars with `showPatAudio`. Box 2 asks `why` the kick at step 20
played (the proof ends in the fact `euc(20, 4, 16, 0)`) and shows that the snare at step 4 did not.

![Four bars of a step grid: kick on every fourth step, a lead on five steps, the snare from bar 1 and hats from bar 2](assets/datalog/rhythm.png)

[Open →](offline.html?file=assets/agent_transcripts/datalog_rhythm_rules/metadata.edn)

### ai4_datalog_session

[A session AI4 keeps](datalog.md#a-session-ai4-keeps): **the Datalog session behind AI4's
`DatalogSessionRequest`, run from a box.** Three boxes, `loader`, `mesh` and `draw`, form a chain.
The fourth asserts a `down` relation once and asks two questions using it. Then it retracts
the recursive rule and asks again. Compare the answers and the row counts of the retained
relations.

[Open →](offline.html?file=assets/agent_transcripts/ai4_datalog_session/metadata.edn)

### frames_lifecycle

**A frame loop, from start to cleanup.** The companion to
[Frames and the Animation Loop](animation_time_model.md), in four boxes. Box 1 is an `animate { }`
with no end condition: a disc travels a Lissajous figure until you press stop. Box 2 is the same
loop with `if (elapsed >= 6.0) end()` and an `.end { }` that repaints the last frame in red, so you
see it move and then see it stop. Box 3 shows that re-running a box replaces its loop rather than
adding a second one: run it twice and the counter restarts in a new colour. It also prints its own
frame rate, which is a different number on every machine. Box 4 is yours to drive: stop it inside
its eight seconds, let it run out, or re-run it, and compare which cleanup lines appear. `.end { }`
runs when the loop is cancelled, not when it finishes. Its cleanup lines collect in a separate channel that keeps the last
twelve across launches, so an earlier run's lines are still there to compare. Boxes 5 and 6 show a
message handler using frames: 5 glides a disc to each point it is sent, over many frames, and only
then replies; 6 sends it four corners with `sendAndAwait`, one after another, and prints how many
frames each glide took.

Every box redraws on a clock, 30 times a second at most, rather than on every frame, because the
loop runs thousands of frames a second and drawing each one floods the output.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/frames_lifecycle_stops.png" capture="box" open-outputs="true" wait="8.0" embed=true hidden=true timeout="120" padding="12" name="gallery-frames-lifecycle" alt="Box 2 after its six seconds: the disc stopped on its track and the progress bar full, all redrawn in red by the .end block" macro-file="../../dev_docs/agents/transcripts/frames_lifecycle.yaml" capture-box="frames_lifecycle_stops"}
// The transcript builds all four boxes and launches three; this is box 2 after it has stopped itself.
```

[Open →](offline.html?file=assets/agent_transcripts/frames_lifecycle/metadata.edn)

### three_inspector_wall

**The three.js output as an instrument.** One box draws a wall detail, four skins and five conduit
runs, with the three controls `threeInspect` adds to the viewer's toolbar: a ruler that measures the
closest approach between two things you click, a section plane, and an explode slider. It is the
complete example from [Drawing with FLines](fline_examples.md), the same code that page captures.

![The three-inspector demo document, opened](assets/three_inspector_demo/opened.png)

[Open →](offline.html?file=assets/agent_transcripts/three_inspector_wall/metadata.edn)

### three_handles

**Points you drag in a three.js scene.** [Drag handles](three_output.md#drag-handles) as two boxes.
Box 1 is a cubic curve whose four control points are free handles; the curve, its control polygon and
the length label follow every drag. Box 2 is a slab whose height is a handle held to a vertical line
(`axis`), and a post that slides only across the slab's top (`normal`). Each drag calls the box's
`draw()` again. The same handles can be pinched in the visionOS viewer.

[Open →](offline.html?file=assets/agent_transcripts/three_handles/metadata.edn)

### gaussian_skin

**A drawing bent by handles you drag.** [Many handles, Gaussian kernels](spatial_rules.md#many-handles-gaussian-kernels)
as two boxes. Box 1 binds a grid and a ring to five handles with a `GaussianSkin` in a `three`
scene. Drag a handle to pull the nearby drawing along with it. Points between handles blend
their moves according to the Gaussian weights. Box 2 compares Gaussian and inverse distance
weights on one drawing, with the handles held still.

[Open →](offline.html?file=assets/agent_transcripts/gaussian_skin/metadata.edn)

### paper_surfaces

**Paper strips that unfold to cutting patterns.** [Paper Surfaces](paper_surfaces.md) as three boxes.
Box 1 rolls a lampshade, a slice of a cone, out into an arc of a ring. Box 2 stretches a strip
between two cubic rails under `lift`, `twist` and `sway` sliders, colours its panels by how sharply
the paper creases, and redraws its flat pattern on every drag. Box 3 shows the lampshade's SVG
cutting file.

[Open →](offline.html?file=assets/agent_transcripts/paper_surfaces/metadata.edn)

### buffer_paint

**Paint into a running simulation's memory.** [Painting into a live buffer](visualizers.md#painting-into-a-live-buffer)
as two boxes. Box 1 runs a Gray-Scott reaction-diffusion on two arrays in a `frames { }` loop and,
while it runs, edits its own state through a `BufferCanvas`: a brush stroke, a cloned patch, a
blurred square, a motion-blurred band and a filled column, each kept as a snapshot as the reaction
grows it into pattern. Box 2 views a half-second delay line one sample to one pixel, pastes a pluck
and motion-blurs another inside the ring, prints the RMS of both before and after, and puts
*before* and *after* players under it. After citrons'
["Paint in the memory of other programs"](https://citrons.xyz/journal/2026-04-13).

![six square greyscale frames of a Gray-Scott simulation, each captioned with the step and the edit just made. A thin painted V-shaped stroke and a small seed ring; the stroke grown into a band and a cloned ring at the lower left; the centre square blurred into a soft-edged block; the lower band smeared sideways by a motion blur; a black column filled through the labyrinth; and the final state, labyrinth everywhere except where the fill was](assets/visualizers-buffer-paint.png)

[Open →](offline.html?file=assets/agent_transcripts/buffer_paint/metadata.edn)

### squircles

**Five squircles under one slider.** [Squircles](fline_examples.md#squircles-squirclefrom-and-squirclerectfrom)
as two boxes. Box 1 draws the superellipse, its one-cubic fit, Chromium's two cubics, Figma's corner
smoothing and clothoid corners side by side, each over its curvature plotted against arc length.
Drag the Gauge slider and all five change together: the superellipse's curvature stays smooth,
Figma's jumps where its cubics meet the arc, the clothoid's rises in straight ramps. Box 2 is
`squircleRectFrom` with Figma and clothoid corners drawn over circular ones.

[Open →](offline.html?file=assets/agent_transcripts/squircles/metadata.edn)

### speech

**A box that talks.** [Speech](spectral_examples.md#speech-a-box-that-talks) as five boxes. Box 1
speaks a sentence into an audio player. Box 2 plots its level with a mark at every word. Box 3 turns
the words into a pattern, a kick on each stressed word and a hat on the rest, and mixes it with the
voice. Box 4 sings the sentence on a pitch a sine moves, played live. Box 5 plots the LPC envelope
of each word's stressed vowel.

[Open →](offline.html?file=assets/agent_transcripts/speech/metadata.edn)

### heard_words

**Type set by a voice.** [A recording's words](spectral_examples.md#a-recordings-words) as four boxes.
Box 1 plots a line of "Jabberwocky" as it was read, with a mark at every word. Box 2 sets that line in
type for six readers, wide where a word was slow, large where it was loud and high where the pitch rose.
Box 3 plays the whole poem while its letters fly to where the voice puts them; drag through the player to
scrub them. Box 4 has a piano play the pitch of each word along with the voice.

![One line of Jabberwocky set six times, in white and orange by turns: letters swell on jaws and claws, sink and tilt as the pitch falls, and the last two readers spread the line far wider than the first two](assets/spectral_examples/hear_six_readers.png)

[Open →](offline.html?file=assets/agent_transcripts/heard_words/metadata.edn)

### drawing_on

[Drawing on iPad](drawing_on.md): an editable plan and a native Pencil/voice capture head. Run the
head box to preview and publish the plan; connect Drawing On to target `ipad`. Each completed
Pencil stroke receives a Field crosshair at its last measured point. The guide box explains
recording offline, uploading later, and reviewing a save file on a Mac. The desktop preview works
without an iPad. For fitted lines, arcs and junctions, follow the
[live cleanup walkthrough](drawing_on.md#clean-up-a-live-sketch).

[Open →](offline.html?file=assets/agent_transcripts/drawing_on/metadata.edn)

### fline_hit_records

**What a click on a figure returns.** A wall of panels drawn through `Box.inspect`. Click a panel and
the output names it, says whether you hit its face, an edge or a corner, and where on it, in the
wall's own coordinates. Click the amber ridge line and you get its position along its length. Every
hit is also printed, so the box's text output becomes a log of what you clicked. From the hit-record
section of [Drawing with FLines](fline_examples.md).

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/fline_hit_records.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="120" padding="12" name="gallery-fline-hit-records" alt="A card reading Click a part of the figure, above a wall of fifteen panels in three rows and five columns, drawn at a slant in teal to violet, with an amber ridge line along its top edge" macro-file="../../dev_docs/agents/transcripts/fline_hit_records.yaml" capture-box="fline-hit-records-wall"}
// The transcript builds and runs the box; this is its output before anything is clicked.
```

[Open →](offline.html?file=assets/agent_transcripts/fline_hit_records/metadata.edn)

### fline_measure

**Measuring, trimming and crossing a line.** Four boxes: evenly spaced locations along a curve with
their normals and the circles that match its bend; `trim` and `splitAt` by distance; where a looping
curve crosses a ring and itself, with bounds that hug the curve; and the non-zero and even-odd fill
rules side by side on a ring. From the measuring sections of [Drawing with FLines](fline_examples.md).

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/fline_measure.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="120" padding="12" name="gallery-fline-measure" alt="Two rings drawn in white, the left one filled with orange dots across its hole, the right one with dots only between its two circles" macro-file="../../dev_docs/agents/transcripts/fline_measure.yaml" capture-box="fline-measure-fill"}
// The transcript builds and runs all four boxes; this is the fill-rule box.
```

[Open →](offline.html?file=assets/agent_transcripts/fline_measure/metadata.edn)

### planar_queries

**Distances, crossings and orientation for plain points.** Two boxes: a grid of dots shaded by
`pointSegmentDistance2D` to eight segments, with each pair marked as a proper crossing
(`segmentsCrossProperly2D`) or a touch (`segmentsTouch2D`); and four polygons coloured by the sign of
`signedArea2D`, each inside its `pointBounds2D` rectangle. The point-list counterparts of
[Crossings, bounds and orientation](fline_examples.md#crossings-bounds-and-orientation).

[Open →](offline.html?file=assets/agent_transcripts/planar_queries/metadata.edn)

### clothoid_spline

**Curvature-continuous splines.** Three boxes: `clothoidSplineFrom` and `cubicSplineFrom` through the
same eight points, with curvature combs and curvature plotted against distance; seven points on a
circle giving the circle back; and a closed round shape with its comb. From [Drawing with
FLines](fline_examples.md#curvature-continuous-splines-clothoidsplinefrom). Box 7 keeps splines in a
[spreadsheet](spreadsheets.md#values-that-carry-units-vectors-and-drawings): points in cells, a clothoid and a
cubic through them drawn in the grid, and a spline through box 1's knots, read from that box by name.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/clothoid_spline.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="120" padding="12" name="gallery-clothoid-spline" alt="A rounded closed shape in blue through six white points, with grey curvature teeth along its inside" macro-file="../../dev_docs/agents/transcripts/clothoid_spline.yaml" capture-box="clothoid-spline-shape"}
// The transcript builds and runs all three boxes; this is the closed-shape box.
```

[Open →](offline.html?file=assets/agent_transcripts/clothoid_spline/metadata.edn)

### variable_width_strokes

**Variable-width strokes, outlined as a swept circle.** Seven boxes: a quick hand-written "o" drawn as
pills, trapezoid pills and a swept spline; one cubic against `byVariableRibboning`; a stroke whose
radius grows faster than it moves; a pressure stroke read back from the drawing layer; a
thousand-sample tablet stroke thinned to sixty knots; a "z" with and without its corners; and a box
that outlines each stroke you draw. From
[Drawing with FLines](fline_examples.md#variable-width-strokes-the-swept-circle-envelope).

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/variable_width_strokes.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="120" padding="12" name="gallery-variable-width-strokes" alt="A hand-written o drawn three ways in cream on black: knuckled pills, straight-sided trapezoid pills, and a smooth swept spline, with the pen samples as red dots" macro-file="../../dev_docs/agents/transcripts/variable_width_strokes.yaml" capture-box="swept-o"}
// The transcript builds and runs all seven boxes; this is the "o" box.
```

[Open →](offline.html?file=assets/agent_transcripts/variable_width_strokes/metadata.edn)

### fline_exact_booleans

**Exact booleans and cubic offsets, side by side with the old paths.** Two boxes, each with a dot on every node: the union and difference of a blob and a circle through `Area` and through `booleanExact`, and a star and an S-curve offset by `byOffsetting` and by `byOffsettingExact`. From [Drawing with FLines](fline_examples.md#exact-booleans-and-offsets).

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/fline_exact_booleans.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="120" padding="12" name="gallery-fline-exact-booleans" alt="Offsets of a star and an S-curve, with a dot on every node. On the left, in orange, the sampled byOffsetting: the star offset crosses itself in loops at every point, and the S-curve offset is a dense chain of dots. On the right, in blue, byOffsettingExact: clean outlines with rounded joins on a handful of nodes" macro-file="../../dev_docs/agents/transcripts/fline_exact_booleans.yaml" capture-box="fline-exact-offsets"}
// The transcript builds and runs both boxes; this is the offsets box.
```

[Open →](offline.html?file=assets/agent_transcripts/fline_exact_booleans/metadata.edn)

### faces_of_a_drawing

**Every region of a drawing, to colour, weave and follow.** Seven boxes on `arrangement()`, each on its own: a stained-glass landscape, circles coloured by depth and by area, a tangle in two colours, knots woven over and under with sliders for the gap and the width, a moving tangle whose panes keep their colours, a knot whose points you drag, and one line under four fill rules. From [The faces of a drawing](fline_examples.md#the-faces-of-a-drawing).

![A stained-glass landscape: a yellow sun with an orange halo, blue sky divided by its rays, and green hills, with dark leading between the panes](assets/fline_examples/faces_window.png)

[Open →](offline.html?file=assets/agent_transcripts/faces_of_a_drawing/metadata.edn)

### machine_knots

**Three bars and a crank tie knots.** Five CPU-only boxes: `machine_knots_tie` lays a trefoil behind its pen, and you can drag every pivot until the
knot comes undone; `machine_knots_turntable` turns the paper under the same machine, with sliders for how far; `machine_knots_steps` shows six
settings side by side, from six linked ropes to one; `machine_knots_glass` fills the gaps with glass that keeps its colours while you
drag; and `machine_knots_sheet` writes a knot's outlines as an SVG for a plotter or cutter. The page is
[A machine ties a knot](chain_machine_knots.md).

![Six woven rings of rope in two rows, from six linked trefoils in six colours to a single gold rope](assets/chain_machine_knots/steps.png)

[Open →](offline.html?file=assets/agent_transcripts/machine_knots/metadata.edn)

### sound_render_path

**One beat, three ways of sounding it.** The companion to the real-drums section of
[Sound: from a pattern to something you can hear](sound.md). Box 0 draws the beat as a piano roll. Box 1 plays it
through the synth stand-in and box 2 through the Dirt samples: play them back to back. Box 3 shows
the per-event fallback, where a sample name the library does not have is voiced by the synth and
mixed in with the rest. Box 4 reports where Field looked for the sample library and what it found.

![Piano roll of a kick-and-snare lane over an eight-hat lane, two cycles](assets/sound_render_path/the-beat-roll.png)

[Open →](offline.html?file=assets/agent_transcripts/sound_render_path/metadata.edn)

### pitch_transcription_roundtrip

The other direction: sound back to notation. Five pure-compute
boxes notate a pattern, render it offline, hear the audio back as pitched note events, and print a
`pat("…")` string that re-renders. Ground truth costs nothing here because Field authored the notation being scored
against, so the reference is the audio's *cause* rather than an annotation of it: the clean box
recovers 15 of 16 notes with a median pitch error of 0.3 cents. Two boxes are about failure. *A line
with no attacks in it* is a single Dough oscillator whose frequency steps with continuous phase, so
the RMS envelope is flat and the energy onset detector scores 0.13 against the pitch detector's 0.86,
a comparison `patRenderStereo` cannot host, because it re-attacks every event and its "legato" render
has one amplitude rise per note. *A chord* is refused and named POLYPHONIC rather than reported as its
loudest note, while a sawtooth's full harmonic stack is not refused, because timbre is not polyphony.
The box to edit is box 4: it declares the register the detector may resolve, which sets the analysis
window and therefore the shortest resolvable note, and changing that one line takes onset recall on
unchanged audio from 0.91 to 0.03. Pitch error is reported in cents throughout, because one corpus
case sits exactly 50 cents from equal temperament where the correct note name does not exist.

![Three panels of notated-against-recovered piano rolls: a stepped scale at 15 of 16 notes recovered, wide leaps at 16 of 16 with the pitch order intact, and a detuned run at 8 of 8 whose bars sit slightly off their outlines](assets/pat_transcription/pat-transcription-roundtrip.svg)

[Open →](offline.html?file=assets/agent_transcripts/pitch_transcription_roundtrip/metadata.edn)

### petri_sound

[Petri nets as a sequencer](petri_nets.md) as seven independent boxes, each
drawing its net with `showPetriNet` and playing it with `showDirtAudio`: a net's `emits()` is a
`PatPattern<String>`, so the audio path takes it with no adapter. The audio is
mixed *offline* from the real Tidal Dirt-Samples library when it is installed (`DirtRender.kt`
auto-discovers the SuperCollider quark, `FIELD_DIRT_SAMPLES` overrides) and from the synthetic
`patVoice` when it is not, and each box prints which one it used, so this file sounds like actual
drums on a machine that has the samples and still runs, silently degraded, on one that
does not. *The smallest loop* is one token going round two transitions and prints
`bd sd bd sd bd sd bd sd` at a period of `1/4`. *Five against three* shows what the model is for:
nothing in its source says fifteen, and `settle()` prints that it settles after 15 steps into 2
T-invariants (one per independent ring) with four cycles of audio so you can hear the rings drift
and re-align. *Song structure* and *tokens that are rhythms* are the medium timescale: the second
carries a whole `PatPattern` as a token's colour, so `unfold` prints four bars of `bd sd` followed by
four of `bd bd bd bd hh hh…`, an arrangement enforced by the net rather than by a scheduler, because
only one place is marked. *Dining philosophers* is silent, and is the contrast: the same
engine as a concurrency checker, printing `deadlocks=true` for the naive table, then
`deadlocks=false … never fires: grab.4, eat.4, done.4` for the asymmetric one: a starvation, not a
deadlock, which is why the third line adds a fair conflict policy and nothing is left over. And
*playground* is the box to edit: a read arc counting a fast `bd hh` ring, a weighted arc draining
three at once, and a snare that consequently walks backwards through the bar (`bd hh bd hh bd hh bd
sd hh` becoming `bd sd hh bd hh bd hh bd sd hh`), which is a 3-against-8 nobody wrote down. A
seventh box is the *live* path rather than the offline one (the real polyphonic Dirt player driven
by the transport) behind a `live` flag that defaults to false, because `audio { }` opens an output
device and this file is replayed end to end in CI; the flag rather than a comment is what keeps
those lines compiling.

![The five-against-three net drawn as two independent token rings, above its own summary card (8 places, 8 transitions, the marked place and the ready transition highlighted) and the analysis: settles after 15 steps, T-invariants 2 of sizes 5 and 3, the loop the engine ran is a genuine invariant](assets/petri_nets/polyrhythm.png)

[Open →](offline.html?file=assets/agent_transcripts/petri_sound/metadata.edn)

### petri_state_space

The other half of `afield.simulation.petri`: the same engine as an exact concurrency
checker, in five boxes. Where `petri_sound` asks what a net *plays*, this asks what it can *do*,
[the classical questions](petri_nets.md) over every interleaving rather than the one the conflict
policy picks. The first box makes the case: on the symmetric five-philosopher table `willDeadlock()`
prints `true` for that one trajectory, and `stateSpace()` exhausts all **82** reachable markings, all
**265** firings between them, and hands back the shortest sequence that wedges it: `grab.0, grab.1,
grab.2, grab.3, grab.4`, five firings, each of the markings along the way re-fired through the
engine's own enabling test by `verify()` before it is believed. It is drawn, too: BFS depth left to
right, one dot per marking, the counterexample in orange across the top into a red-ringed `stuck`.
*Asymmetric* is the fix and the fault that survives it: 70 markings, deadlock-free *proved* rather
than observed, and then `deadTransitions()` naming a starved philosopher on the same net where
`neverFires()` correctly names nobody, because starvation belongs to the conflict policy and deadness
belongs to the net. *Buffer* counts the four-slot producer/consumer buffer at exactly five reachable
markings, 4-bounded, live and reversible, and asks an `EF` query for the shortest route to a full one.
*A leak* is the inconclusive one: the exhaustive search reports `BUDGET` and returns `null` (unknown) from
every accessor that would otherwise have said "safe", while Karp–Miller puts an ω on the leaking place
and terminates in two nodes. And *what the algebra cannot see* prints two nets with byte-identical
incidence matrices, one of which enforces mutual exclusion with an inhibitor arc: no P-invariant
couples the two critical sections, and the search proves the exclusion over all three markings anyway.
Finally *the wall* measures the thing a green tick hides: the philosophers' state space grows like the
companion Pell numbers, about 2.41× per philosopher, so eleven is 16 238 markings in 230 ms and twelve
is past the budget, and a stubborn-set partial-order reduction turns that into `2n²−2n+2`, a **73×**
speed-up at eleven and an answer at twelve, while refusing every property the theorem does not cover.

![The dining table's whole state space drawn as BFS columns of grey dots joined by faint firings, with the five-firing counterexample traced in orange from a green start into a red-ringed stuck marking; beneath it the summary card reading 82 markings, 265 firings, depth 5, "can deadlock", "safe (1-bounded)", "not live", "not reversible"](assets/petri_nets/state_space.png)

[Open →](offline.html?file=assets/agent_transcripts/petri_state_space/metadata.edn)

### petri_tala_layout

One net, drawn twice, to compare Field's own layout with TALA — the engine
[d2](https://d2lang.com) uses for architecture diagrams, open-sourced in September 2026 and reached
through the optional `native/field-d2-layout` co-process. `PetriLayout.FORCE` relaxes a spring model
from 48 seeded starts and keeps whichever scores best on crossings and overlaps; `PetriLayout.TALA`
places the nodes at their real sizes instead, laying the net out once per direction bias and keeping
the fewest crossings. Which wins is per net rather than settled: on the dining table on
[the Petri page](petri_nets.md) FORCE crosses none and TALA three, while on the smaller table here it
is five against one, and TALA gets there in 2.1 s to FORCE's 4.5 s. The third box is the one to read
after running it — it prints which engine actually drew the second panel, because a machine without
the helper gets FORCE twice and should be told so rather than shown a relabelled drawing.

The figure is the same two-panel comparison on the *larger* dining table of
[the Petri page](petri_nets.md), which is where the direction reverses: FORCE's relaxed spring
drawing crosses nothing, and TALA's orthogonal routing crosses three.

![Two panels of the same net. Left, headed "FORCE, spring model — 0 arc crossings", is a relaxed organic layout of round places and green transition bars with curved arcs. Right, headed "TALA, d2 v0.9.0 — 3 arc crossings", is the same net on a rectilinear grid with every arc routed in right angles](assets/petri_nets/tala-vs-force.png)

[Open →](offline.html?file=assets/agent_transcripts/petri_tala_layout/metadata.edn)

### box_layout_demo

The only scene here that is a starting position rather than a result: nine
boxes wired into a pipeline and placed badly, so there is something for **Lay out
selection** and **Lay out whole document** to fix. Both palette commands read each box's frame for
its size and the box graph for its edges, ask the same `native/field-d2-layout` helper where things
should go, and animate the boxes into place through `OperationTranscript.recordMove`, so one undo
puts the document back. Two properties are worth watching for: the boxes keep the sizes you gave
them, where a diagram tool would resize a container around its contents, and the arrangement lands
back on the selection's own top-left corner instead of the document origin. Nothing runs when the
transcript replays — the nine boxes carry one-line comments and no execution — so the scene opens
the same way every time.

[Open →](offline.html?file=assets/agent_transcripts/box_layout_demo/metadata.edn)

### box_graph_demo

The examples from [Why Field?](why.md) and the property-inheritance section of
[Running code](running_code.md), in one document. Garden publishes `prop<Int>(petals) = 5`, Left
and Right shadow it with 7 and 9, Sibling reads Garden's 5, and Bloom, with both Left and Right as
parents, reads 9 because Right was connected first. Beside them, Studio holds plain variables that
Sketch finds with `fromContext` and `fromContextWithNameOrNull`. Disconnect Bloom from Right and
re-run it to see it read 7.

Below them, messages travel the other way. Bee asks itself a number and a question with
`sendAndAwait`; it handles neither, so each climbs to the nearest box above it that handles its type.
Comb, which answers `Int`s, doubles the number, and the question goes past Comb to Hive. Run Bee and
watch the arcs Field draws between the boxes ([Actors and message passing](funFeatures.md#actors-message-passing)).

[Open →](offline.html?file=assets/agent_transcripts/box_graph_demo/metadata.edn)

### actor_relay

**Boxes as actors.** Five relays pass a token round a ring. Each relay's `onMessage<Int>` holds the
token for a moment, reports the hop and sends the token to the next relay by name. The report is a
`Pair`, which no relay handles, so it climbs to their parent, Ring, which draws every hop as a
sequence chart, one lane per relay. After two laps Ring asks each relay how often it held the token
with `sendAndAwait` and checks the answers. Run **Ring** and watch the canvas: an orange arc for
each send, a purple branch where Ring answers for a relay, a green arc for each reply. See
[Actors and message passing](funFeatures.md#actors-message-passing).

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/actor_relay.png" capture="box" open-outputs="true" wait="4.0" embed=true hidden=true timeout="180" padding="12" name="gallery-actor-relay" alt="Ring's outputs after two laps: a sequence chart with five grey lanes, one per relay, and an orange line stepping from lane to lane down ten hops, dot by dot, then a census listing each of the five relays as having held the token 2 times" macro-file="../../dev_docs/agents/transcripts/actor_relay.yaml" capture-box="actor_relay_ring"}
// The transcript builds the ring and runs Ring; this is Ring after the token's two laps.
```

[Open →](offline.html?file=assets/agent_transcripts/actor_relay/metadata.edn)

### nested_workshop

**Boxes inside boxes, and two layers.** Workshop holds Bench and Bench holds two sketches, so the
canvas shows Workshop alone: open its nested area to find Bench, and Bench's to find the sketches.
Nesting connects a box to the box it is in, so `size` from Workshop and `sides` from Bench both reach
the sketches, which draw a polygon and a star from them, and a question a sketch sends itself climbs
past Bench to Workshop. Plan reads the nesting back with `nested` and `nestedIn`. Workshop is on the
`default` and `show` layers with a position on each: solo `show` in the layers panel and it moves. See
[Nesting](funFeatures.md#nesting) and [Layers](layers.md#a-different-layout-on-each-layer).

[Open →](offline.html?file=assets/agent_transcripts/nested_workshop/metadata.edn)

### mesh_geometry_examples

The [mesh and 3D geometry worked example](mesh_examples.md) as seven
independent boxes, one per stage of the family. *Primitives* builds a cube, an icosphere, a torus and a
cylinder and prints what each one is: welded, watertight, χ = 2. *Marching cubes* takes a sphere, a
drilled sphere and a gyroid out of scalar fields and shows the surface converging on the analytic
volume as the resolution doubles. *SDF modelling* writes a shape as an expression (primitives combined
with union, difference and a smooth minimum) then meshes it. *Subdivide, smooth, decimate* runs one
mesh through Loop subdivision, then Laplacian against Taubin (the printed volumes show how much less Taubin shrinks), then
QEM decimation to a triangle budget with the deviation that costs. *Curvature, rays, closest points,
inside* queries a torus through the BVH and prints correctly-signed Gaussian curvature. *Bridges* turns
`voronoi3d` cells into meshes, meshes into `FLine`s, and writes OBJ and STL. The last box needs no view
code at all: it evaluates a `TriMesh` and lets its own `ToHTML` draw it: a shaded render beside the
counts, χ, genus, area, volume and bounds. Every box is pure CPU and runs on its own.

![Six marched solids in a 2x3 grid — a sharp union, the same union filleted, that solid drilled, a twisted box, a closed shell and the shell cut open — each panel headed with the expression that made it, and each drawn as a shaded surface with a depth-tested wireframe over it](assets/mesh_examples/modelling.png)

[Open →](offline.html?file=assets/agent_transcripts/mesh_geometry_examples/metadata.edn)

### one_cotangent_laplacian

**One cotangent Laplacian, four uses.** The [mesh worked example](mesh_examples.md)'s shared
operator in three boxes. *The operator itself* builds `cotangentWeights`, `barycentricVertexAreas`
and `cotangentLaplacianMatrix` on a lumpy sphere and prints that the mass adds up to the surface
area and that `L` sends constants to zero, then smooths a noisy copy with cotangent Taubin. *Heat
geodesics and mean curvature* draws distance rings from the north pole and the signed mean
curvature, both from the same `L`. *A flat TriMesh through the Beltrami solver* turns `planeMesh`
into a `PlanarMesh` with `toPlanarMesh()` and maps the square harmonically onto the unit disc.
Every box is pure CPU and runs on its own.

[Open →](offline.html?file=assets/agent_transcripts/one_cotangent_laplacian/metadata.edn)

### geometry_from_disk

[Geometry from disk](geometry_from_disk.md) as three boxes, all of them
starting from a file rather than a generator. The first reads the committed 5.4 MB Khronos ToyCar
GLB through `meshFromAnyFile` and renders it with `showMesh`: **77,429 vertices, 108,936 triangles**
over three mesh/material buckets, each baked through its own node transform so the car arrives
sitting on its draped cloth rather than heaped at the origin, and extent **0.073 × 0.029 × 0.074**,
because the file is in metres and it is a 7 cm toy. It reports **χ = 1909, open, 2782 boundary
loops**, which is what an artist's shell always looks like once every UV seam is counted as the cut
it really is. The second writes one coloured sphere out as OBJ and as binary STL and reads both
back, printing the comparison: OBJ returns **642 verts, watertight, χ = 2** with its normals and
without its colours, STL returns **3840 unshared verts, χ = 1280, open** and welds back to 642
without its normals, while the volume stays **4.152741** down every route, which is the check that
the coordinates themselves survived. The third writes a four-corner coloured ASCII PLY and reads it
with `PlySupport.loadPly`, which needs no renderer at all, then bridges it to a `TriMesh` with the
colours intact and the loader's invented `(0, 0, 1)` normal correctly dropped. Change the path in
the first box to a mesh file of your own; boxes two and three clean up the temp files they write.

![The Khronos ToyCar GLB in Field's Three.js viewer: a 1950s saloon model sitting on a heavily draped cloth, correctly shaded with soft folds, above a caption reading 77429 verts, 108936 tris, extent 0.073 x 0.029 x 0.074, chi=1909, open](assets/geometry_from_disk/toycar.png)

[Open →](offline.html?file=assets/agent_transcripts/geometry_from_disk/metadata.edn)

### fonts_that_compute

Five fonts from [Making a font](typography_examples.md#making-a-font), one to a box, each with a text field
to type in. *Digits that draw themselves* sets `[02590431]` as a bar chart inside a sentence and `{13578}` as
a line. *Letters that take turns* cycles each word through three faces. In *An ornament you can type*, `~`
grows a vine. *A font that adds* answers a sum ending in `=`, with a table under it of the glyphs after every
step. *Letters that sort themselves* sets four anagrams as the same six letters.

![27+58=85, 999+1=1000 and 0+0=0 in a text field, above a table of glyphs with one row for each step of the addition](assets/typography_examples/font_adder.png)

[Open →](offline.html?file=assets/agent_transcripts/fonts_that_compute/metadata.edn)

### marbled_alphabet

Seven boxes from [An Alphabet in Marbled Ink](chain_marbled_alphabet.md), which combs letters in a marbling bath and
makes fonts of them. *A first sheet* is the smallest version, and *Six letters pulled apart* shows its pieces. *A night
sheet* is the font at the top of the page and saves it as `night-marble.ttf`. *Four other papers* has a field to type in
for each, and *Every word in another ink* changes colour at a space. *Back in the bath* sets a text and draws swirls and
drops through it. *Cut it out* turns a combed word into a solid. The boxes are independent, so start with any of them.

![Pale yellow letters swaying on one unbroken sheet of dark marbled paper](assets/chain_marbled_alphabet/night.png)

[Open →](offline.html?file=assets/agent_transcripts/marbled_alphabet/metadata.edn)

### typography_worked_example

[Typography as geometry](typography_examples.md) as eight boxes, none of
which uses an AWT rasteriser: AWT is touched
only to read a font's glyph outlines, and every picture after that is Field's own scanline filler or
Skia SVG. *A string becomes contours* prints, per glyph, the contour and hole counts, the advance, and
each ring's depth and *signed* area, which is where the winding convention becomes visible. *The
winding convention, and what happens without it* is the control arm: the same word rasterised with
`honourHoles = true`, with it switched off (the counters close up solid), and under `EVEN_ODD` over
the correct rings, then it prints the worst per-pixel difference between the last two, where 0.0
means the two fill rules agree exactly. *Advances, kerning, tracking, alignment* prints two identities:
the laid-out advance width against the sum of the glyph advances, and the
line widened by tracking against `(gaps × 0.16 em)`. Its kerning probe is written to survive a face
with no kern table at all, and prints which happened. *Text on a curve* lays a ring by arc length and
prints how many glyphs turned with the curve, plus that the original layout is untouched. *The
handles, animated* must be **launched**, not executed, and pre-computes its window from the wave's
extremes so the frame does not jitter. *Extrusion* checks a 2D hole count against a 3D Euler
characteristic and prints ink area × depth against the measured mesh volume. *SDF* and *point clouds*
close it out, the second running Delaunay and k-medoids over sampled letters.

![The word "open" three times: counters open, counters filled solid, and counters open again under the even-odd rule](assets/typography_examples/winding.png)

[Open →](offline.html?file=assets/agent_transcripts/typography_worked_example/metadata.edn)

### wfc_worked_example

The [Wave Function Collapse worked
example](wfc_examples.md) as eight independent boxes: adjacency authored by hand with `wfcRules { }`
and both phases pinned with `forceTile`; the simple-tiled model learned from an image, printing the
band histogram that shows its learned weights losing the water bands entirely; an eight-tile
edge-socket set whose traces always connect; the overlapping model with and without the classic
ground constraint; von Neumann vs Moore on a source built so the choice provably matters (473
diagonal breaks against 0); and the collapse itself sampled through `step()` into wave and
possibility-count frames; and both `FloatArray` paths, whose synthesised heightfield ends up as
iso-contour `FLine`s. The last box needs no view code at all: it evaluates a half-collapsed and a
contradicted solver and lets `WfcSolver`'s own `ToHTML` draw them: possibilities left, entropy, and
the tiles decided so far, with the contradicted cell marked in both heatmaps. Every box is pure CPU,
runs on its own, and prints the numbers the docs page quotes.

![A diagonal stripe source, a von Neumann result that is noise, and a Moore result that reproduces the stripes exactly](assets/wfc_examples/neighborhoods.png)

[Open →](offline.html?file=assets/agent_transcripts/wfc_worked_example/metadata.edn)

### spatial_geometry_examples

The [Voronoi, contours and clusters worked
example](spatial_geometry_examples.md) as five independent boxes, each drawing itself with
`showPlaneGrid` (which is `drawToSVG` → `display`, so no AWT and no GPU). *Delaunay* builds the
triangulation, its Voronoi dual and the convex hull, checks the triangle and edge counts against
Euler's `2n-2-h` and `3n-3-h`, and prints how far past the sites JTS's clip envelope for an unbounded
cell actually reaches. *Apollonius* runs the same five sites at equal weights (every bisector a
straight line), at mixed weights (every bisector a circular arc), and with one site heavy enough to
swallow two neighbours into **complete discs** (which makes its own cell a region with holes rather
than a polygon) then verifies every boundary sample really is a score tie. *Contours* recovers the
Voronoi diagram from a completely different algorithm by contouring the gap between the nearest and
second-nearest site, and shows why asking for iso `0.0` finds *nothing*: that field is non-negative,
it grazes zero on the cell boundaries, and marching squares locates sign changes. *Marching* puts the two
decisions inside marching squares on inputs whose exact answer you know: a level set running through
a whole column of grid samples, a circle passing exactly through grid corners, and the ambiguous
saddle cell, and draws the sampling grid so you can see what the marcher had to work with.
*Clustering* cuts a merge tree at two depths, shows the finer cut nested inside the coarser, and runs
k-medoids and k-medians on the same planted clusters. Every box is pure CPU and runs on its own; move
a site, change a weight, raise an iso level or ask for a different `k` and re-run it.

![Three panels of the same five sites: equal weights giving straight-line bisectors meeting at a Y junction, mixed weights bowing every one of those edges into a circular arc, and one site at weight 2.6 reducing its two lightest neighbours to complete circular discs](assets/spatial_geometry_examples/apollonius.png)

[Open →](offline.html?file=assets/agent_transcripts/spatial_geometry_examples/metadata.edn)

### alife_grains

Evolved grain sets, after Nathan Ho's [EvoGrain](https://nathanho.me/posts/evograin), on the
[ALife page](alife_examples.md): an L-system derivation read as a score of grains, where `G` plays a
grain, `+`/`-` step the pitch and every bracket is a new voice. Box 1 decodes one grammar into a
piano-roll and a player. Box 2 evolves the grammar toward a profile of trapezoid-scored statistics,
with sliders for three of the targets that re-run the search. Box 3 is interactive evolution: six
children with players, and a text field naming the parents of the next generation. The remaining
boxes shape grains, take a target from a recording and map a range of evolved sets.

- Population search and its random baseline:
  [`PopulationSearch`](reference/search.md#populationsearch-kt-populationsearch) —
  [`mapElites`](reference/search.md#populationsearch-kt--populationsearch--mapelites).

[Open →](offline.html?file=assets/agent_transcripts/alife_grains/metadata.edn)

### kmeans_emeans

The [k-means at scale](spatial_geometry_examples.md#k-means-at-scale) section as four boxes.
*Lloyd vs e-means* clusters 48 000 points in 60 blobs from the same random seeds with Lloyd's
algorithm at 25 epochs and e-means ([Meta FAIR](https://e-means.github.io), ported from Faiss) at 3,
and plots both runs' mean squared error per epoch. *Revival* rings 40 blobs with 12 strays, so
plain k-means++ seeds a centroid on a stray, and shows e-means moving it back into the data.
*Centroid trails on an epoch slider* scrubs through both algorithms' centroids epoch by epoch.
*k-means tree of centroid paths* runs
`vec2KMeansTree`, clustering 1 000 points into half as many centroids, then half again down to one,
and draws every centroid's path as a tree of curves. Change `k`, `epochs`, `stepScale` or the
seeding and re-run.

![Three panels: the 60-blob cloud clustered by Lloyd, the same cloud clustered by e-means, and a log-scale plot of mean squared error per epoch for both](assets/spatial_geometry_examples/kmeans_lloyd_vs_emeans.png)

[Open →](offline.html?file=assets/agent_transcripts/kmeans_emeans/metadata.edn)

### vmeans_clustering

The [v-Means](spatial_geometry_examples.md#explainable-clustering-v-means) part of the
clustering examples as four boxes, after Shan and Laramee's
[v-Means](https://arxiv.org/abs/2612.02951). *v-Means splits at three thresholds* draws each
node's sector reaches and orange boundary rays over 240 points at τ = 0.10, 0.25 and 0.50.
*v-Means on a threshold slider* does the same for one τ you drag. *v-Means step by step* shows the
root's sectors, its rays, each region's own sectors and the clusters. *v-Means pair atlas* builds
every distinct clustering with `vec2VMeansAtlas`, draws three pairs across the threshold axis, and
zooms in on a pair whose brief separation falls between steps of a 0.01 threshold grid. Change `sectors`, `maxDepth` or the
data and re-run.

![Three panels of five blobs of points with orange boundary rays from the centre, cut into 37, 9 and 6 clusters as the threshold rises](assets/spatial_geometry_examples/vmeans_splits.png)

[Open →](offline.html?file=assets/agent_transcripts/vmeans_clustering/metadata.edn)

### alife_evolution

The other half of [spatial artificial life](alife_examples.md): four boxes that
**search** those rule spaces rather than measuring a rule someone chose. The fitness functions are
`alife.kt`'s own 816 lines of morphology statistics, read as objectives instead of as reports. Box 1
asks for a Lenia soliton (alive, in one piece, travelling) and scores it straight off `leniaRun`'s
own DEATH/BOUNDED/SATURATION classification and wrapped centroid drift, so the phase comes off the
run and not off the prompt. Box 2 runs the *same engine* over a genome with nothing in common with the
first: 49 bits of birth and survival counts at radius 2, recombined by real uniform crossover,
selected by lexicase over two soups because a rule that holds together on one initial condition and
collapses on the other is exactly what a tournament's average hides. The radius is the lesson: at
radius 1 the space is 2¹⁷ and a few hundred independent draws land near the optimum on their own, so
evolution wins by 3 % and the search is not what found it. Box 3 illuminates the `(density,
activity)` behaviour space with MAP-Elites and prints coverage beside quality per occupied cell:
random sampling spreads over a descriptor space for free, so coverage on its own claims nothing. Box
4 is the one that pins the shared machinery: `FunctionEvolve.evolve` is a one-line call to
`PopulationSearch.evolve(mu = 1)`, and the FIELD_TEST `functions.evolve.worked-example` holds it to
`bestScore = -0.15676727177844857` over 961 evaluations, bit for bit, and box 4 prints that score
with `acceptedMutations=12  evaluations=961`.
The first *three* boxes each carry a control arm at the same budget under the same seed — a
`PopulationSearch.random` run in boxes 1 and 2, a random-sampled archive in box 3 — because a
generator good enough to stumble onto a decent rule occasionally looks exactly like a successful
search. Box 4 is the exception and has no control arm: at `mu = 1` it is a plain climb, and its
counterfactual is its own `initialLoss`, measured in the same run. None of the four opens a
`Window` or a `Renderer`. Change `LifeRuleGenome(radius = 2)` to
`LifeRuleGenome()` in box 2 and watch the margin collapse.

![A contact sheet of twenty small greyscale automaton boards in a six-column grid, each labelled with its two bin indices and score: the top-left cells are near-empty, the bottom-right cells are dense static, and the middle band holds boards with visible structure](assets/alife_examples/evolve-mapelites.png)

[Open →](offline.html?file=assets/agent_transcripts/alife_evolution/metadata.edn)

### particle_lenia

[Particle Lenia](particle_lenia.md) as seven boxes. Box 1 runs the article's default rule from 200
particles in a random square to step 3000, prints mean energy, spread, rotation and drift at four
moments, and draws the particles over the energy field, the potential `U` and the energy curve beside
a control with the kernel switched off. Box 2 animates the same run. Box 3 animates a rule that makes a spinning, drifting creature.
Box 4 measures nine creatures from the article demo's zoo and names what each does (gliding, rotating,
static). Box 5 maps 24 growth curves by what their creature does. Box 6 searches for a 40-particle
glider with `PopulationSearch` beside a random-sampling control and checks both winners on five
held-out seeds; it takes a few minutes. Box 7 animates the evolved glider. All seven are pure CPU.

- Initialising and evolving Particle Lenia:
  [`ParticleLenia`](reference/alife.md#alife-particle-lenia-kt-particlelenia) —
  [`currentEnergy`](reference/alife.md#alife-particle-lenia-kt--particlelenia--currentenergy),
  [`random`](reference/alife.md#alife-particle-lenia-kt--particlelenia-companion--random),
  [`stepTimes`](reference/alife.md#alife-particle-lenia-kt--particlelenia--steptimes).

[Open →](offline.html?file=assets/agent_transcripts/particle_lenia/metadata.edn)

### flow_lenia

Try [Flow Lenia](alife_examples.md#flow-lenia-matter-that-moves-instead-of-growing) in six boxes.
Box 0 runs three species for 200 steps and prints the worst relative change in total mass (about
`1e-12`). Boxes 1 to 3 make the page's clips: three species alongside a total-mass plot, rings
meeting a cell with sampled mixing and a plot of each species' mass, and the same pair blending
under mean mixing with the parameter field drawn. Box 4 follows a crescent at higher resolution;
box 5 compares mutation with a neutral control. All six run on the CPU.

- The preset Flow Lenia species: [`FlowLeniaPresets`](reference/alife.md#alife-flow-lenia-kt-flowleniapresets)
  — [`cell`](reference/alife.md#alife-flow-lenia-kt--flowleniapresets--cell),
  [`crescent`](reference/alife.md#alife-flow-lenia-kt--flowleniapresets--crescent),
  [`rings`](reference/alife.md#alife-flow-lenia-kt--flowleniapresets--rings),
  [`wanderers`](reference/alife.md#alife-flow-lenia-kt--flowleniapresets--wanderers).
- Advancing the mass-conserving simulation:
  [`FlowLeniaWorld`](reference/alife.md#alife-flow-lenia-kt-flowleniaworld) —
  [`step`](reference/alife.md#alife-flow-lenia-kt--flowleniaworld--step),
  [`totalMass`](reference/alife.md#alife-flow-lenia-kt--flowleniaworld--totalmass).

[Open →](offline.html?file=assets/agent_transcripts/flow_lenia/metadata.edn)

### alife_search_comparison

The "Does search beat random?" part of [spatial artificial life](alife_examples.md#does-search-beat-random)
as three boxes. Each runs `compareSearch` (random sampling, hill climbing, evolution, and evolution
with immigrants, all at the same evaluation budget over several seeds) on one genome: Life-like rules
scored for the edge of chaos, L-systems scored for fractal dimension, and Lenia rules scored as
solitons. Each prints the median and quartile table and draws every method's best-so-far curve. All
three run on the CPU in under 20 seconds.

[Open →](offline.html?file=assets/agent_transcripts/alife_search_comparison/metadata.edn)

### alife_worked_example

[Spatial artificial life](alife_examples.md) as twenty boxes: ten that
measure, and a band below them of ten that **move**. The measuring ten are independent and pure CPU:
Conway's Life checked against the glider's exact `(1, 1)` displacement and the R-pentomino's
textbook peak of 319 at generation 821; Wolfram's rule 90 checked cell-for-cell against Pascal's
triangle mod 2 computed from Kummer's theorem; a cyclic CA whose soup advance fraction matches the
closed form `1 - (13/14)^8` and then pins at 1.0; Gray–Scott's regimes told apart by isoperimetric
ratio, with two controls that produce nothing at all; Lenia's discrete limit shown bit-identical to the
integer Life stepper; boids and Physarum each against a twin run with one interaction switched off;
DLA's mass dimension against an Eden cluster and a uniform sprinkle; the Koch snowflake's exact
closure, length and area identities; and the bridges out to iso-contour `FLine`s, a colonization tree
and a watertight marched mesh. Every one of them prints the numbers the docs page quotes.

The moving ten are the same systems as time evolutions, through `Box.animateEvolution`: each one a
schedule (how many steps, over how many seconds, on what ramp) plus a way to draw the state, with the step
counter burned into every frame so each clip shows how far it got. They must be **launched**
rather than run: a `Frames` that is only built never runs. None of the twenty opens a `Window` or a
`Renderer`. Each band is also on a [layer](layers.md) of its own, `measure` or `moving`: solo one in the
layers panel (++alt+l++) to see that band alone.

![Two magma-coloured trail fields from the same 6000 agents: the sensing population has drawn a branching network of bright filaments and closed loops, the blind control is a featureless uniform disc](assets/alife_examples/physarum.png)

- Initialising the flock and measuring alignment: [`BoidFlock`](reference/alife.md#alife-agents-kt-boidflock)
  — [`order`](reference/alife.md#alife-agents-kt--boidflock--order),
  [`random`](reference/alife.md#alife-agents-kt--boidflock-companion--random).
- Seeding the catalogue lifeform: [`LeniaCreature`](reference/alife.md#alife-continuous-kt-leniacreature) —
  [`seed`](reference/alife.md#alife-continuous-kt--leniacreature--seed).
- The catalogue lifeform: [`LeniaPresets`](reference/alife.md#alife-continuous-kt-leniapresets) —
  [`orbium`](reference/alife.md#alife-continuous-kt--leniapresets--orbium).

[Open →](offline.html?file=assets/agent_transcripts/alife_worked_example/metadata.edn)

### alife_tree_growth

[Trees that compete for light](alife_examples.md#trees-that-compete-for-light) as three boxes. Box 1
grows one tree for 30 seasons with `TreeGrowth`: each bud reads the light left by everyone else's
shadow, light is summed toward the root, and the root's growth resource is split back up each fork by
the Borchert–Honda rule. It prints `isTree()`, the worst resource-conservation error over the 30
seasons and the crown size under four values of the apical control `λ`, and draws the seasons, the
bud light, the resource flow, the shadow grid and the four crowns. Box 2 is the same tree growing over
seven seconds; launch it. Box 3 puts `λ` on a slider and regrows the tree as you drag. All three are
pure CPU.

[Open →](offline.html?file=assets/agent_transcripts/alife_tree_growth/metadata.edn)

### braitenberg_where_next

Sections 5 to 9 of [Braitenberg vehicles with memory](braitenberg_vehicles.md) as five boxes. Box 1
tunes `Activation.BUMP` aggressors with `orbitBias` to circle the lamps at four distances and draws
each population's `OrbitRadii` histogram. Box 2 puts a `speedCost` into the learning reward at four
prices. Box 3 runs learning and homeostasis separately and together from one seed. Box 4 is launched:
it trains a population on still lamps, then sets the lamps drifting and plays it beside Braitenberg's
lovers. Box 5 searches the four wiring weights with `VehicleWiringGenome` on [`PopulationSearch`](reference/search.md#populationsearch-kt-populationsearch), with a
random-sampling control at the same budget. All five run on the CPU.

![Four populations of vehicles circling four lamps on rings of increasing size, each beside a histogram of distance to the nearest lamp](assets/braitenberg_vehicles/orbits.png)

- Population search and its random baseline:
  [`PopulationSearch`](reference/search.md#populationsearch-kt-populationsearch) —
  [`evolve`](reference/search.md#populationsearch-kt--populationsearch--evolve),
  [`random`](reference/search.md#populationsearch-kt--populationsearch--random).

[Open →](offline.html?file=assets/agent_transcripts/braitenberg_where_next/metadata.edn)

### braitenberg_weight_cube

The three weight-cube figures of section 4 of [Braitenberg vehicles with memory](braitenberg_vehicles.md#4-learning-the-wiring),
one box each. Box 1 trains one `WeightCubeLearner` on the light reward and draws its path through
(same, cross, drive) with `CubeView`. Box 2 starts twelve learners at random; the ones that start
with the motors pinned by `drive` stay where they are. Box 3 trains three learners for each of
`SEEK`, `FLEE`, `FREEZE` and `CHARGE`. Method after Aatish Bhatia and Arkarup Banerjee,
[Watch a Brain Learn](https://aatishb.com/myriad/how-brains-learn/). All three run on the CPU.

![One learner's path through a wireframe cube of wiring weights, blue at the start and orange at the end, settling near the lover corner](assets/braitenberg_vehicles/cube_path.png)

[Open →](offline.html?file=assets/agent_transcripts/braitenberg_weight_cube/metadata.edn)

### braitenberg_brain_search

Section 10 of [Braitenberg vehicles with memory](braitenberg_vehicles.md) as two boxes. Box 1 gives
each vehicle a small recurrent brain (`VehicleBrainGenome`) and compares random sampling, hill
climbing and two evolver settings on the orbit task at an equal budget over many seeds, then draws
each arm's best-so-far curve and the trails of its median seed. Box 2 repeats the comparison at 8 and
344 genes on moving lamps. Both run on the CPU.

![Best-so-far curves for three search methods beside the trails of each method's median-seed vehicles circling a lamp](assets/braitenberg_vehicles/brain_search.png)

[Open →](offline.html?file=assets/agent_transcripts/braitenberg_brain_search/metadata.edn)

### vehicle_dynamics

**A car to drive, on Pacejka tyres, and a route for it.** The figures of [Driving a car: tyre forces and planning a route](vehicle_dynamics.md)
as eleven boxes. The first four draw the Magic Formula with a slider for each of B, C, D and E, the
lateral force at four loads, the friction ellipse under combined slip, and the engine's torque and
power with a slider per point; box 7 draws the slip-ratio curve. Box 5 plots the slip angles
through a scripted run that grips, then drifts, with the rear slip angle held near 30° past an 8.2° peak by countersteer. Box 6 is the car
itself, seen from above with a friction ellipse per tyre, played by the script or driven with hold
buttons. Boxes 8 to 10 plan in flat output space with [`planFlat`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/path/planning/FlatPlanning.kt):
one steering at four durations beside its cost, a plan through three walls, and a replanning box with
r and ρ sliders. Box 11 is launched: the car follows a plan with
[`PathFollower`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/simulation/vehicles/PathFollower.kt)
and reports how far it strays. All eleven run on the CPU.

![Front slip angle, rear slip angle and drift angle over twelve seconds; the rear slip angle climbs through the peak at five seconds and stays near 30 degrees](assets/vehicle_dynamics/slip_trace.png)

[Open →](offline.html?file=assets/agent_transcripts/vehicle_dynamics/metadata.edn)

### statistics_examples

[Measuring dependence between two signals](statistics_examples.md)
as five independent boxes. *Summary* pins the three quantities `buildSummaryStats` makes easy to
misread: MAD recomputed from scratch to show it is the unscaled median absolute deviation, the
`sampleStdDev/populationStdDev` ratio against `sqrt(n/(n-1))` to show which of the two conventions the
card's `stddev` follows while its `skew` follows the other, and `cv` blowing up to 10¹⁴ once the mean is
re-centred to zero. *Histogram* re-derives the bin-width rule and predicts the bin count before asking:
28 bins where Freedman–Diaconis wins, and 10 where FD and Scott are both inflated by the distance
*between* two modes so the crudest rule, Sturges, decides. *Dependence* is the centrepiece: six shapes
at n=400 with all six coefficients on each, `xi` shown asymmetric (0.985 forwards, 0.246 backwards on a
parabola), `dCor` shown to be exactly 1 for *any* straight line but only 0.491 for a perfect parabola,
and then the permutation test the family does not provide: the growing-spread case's dCor of 0.193 beats
all 400 random re-pairings while its xi of 0.026 is beaten by 76 of them. *Rolling* runs both rolling
classes across a regime change against rolling `|pearson|` and against the measured null threshold, then
cross-checks the incremental sums against the O(w²) batch call, two different algorithms agreeing to
5×10⁻¹⁵. *Warp* fits an 8-knot quantile warp on one log-normal draw and measures a disjoint second one
(skew 11.7 → 0.007), compares it against the exact `Φ⁻¹(F̂(v))` built in the box, and prints both sharp
edges: `evaluate(-1.0)` returning −21.1 outside the fitted knots, and the 0.20 smoothing tracking
`10·0.8ᵏ`. Every box is pure CPU and self-checking; change a shape, a window size, a target distribution
or an n and re-run it.

![Six scatter panels — linear, monotone-curved, parabola, sine, growing-spread and independent — each captioned with six dependence coefficients](assets/statistics_examples/dependence_grid.png)

[Open →](offline.html?file=assets/agent_transcripts/statistics_examples/metadata.edn)

### spectral_examples

Ten [spectral examples](spectral_examples.md) in their own boxes. Start with a chirp and two tones:
*One spectrum* plots an FFT with its centroid and rolloff; *Spectrogram* follows those frequencies
over time. *Mel* shows two crossing chirps on a mel scale, and *Resonator bank* finds frequencies
with filters. *Streaming features* tracks centroid, flux and RMS as samples arrive. Two more boxes
compare filter chains and distribution-based event detectors. The last three use linear prediction
to plot a vowel's spectral envelope, continue a drawn stroke and make a talking synth. The synth
renders a clip offline; set `live = true` in that box to play it through an audio device.

![A spectrogram of a chirp: a rising diagonal ridge with two horizontal tone lines, the spectral centroid traced over it](assets/spectral_examples/spectrogram.png)

[Open →](offline.html?file=assets/agent_transcripts/spectral_examples/metadata.edn)

### waveform_morph_studies

Nine [waveform morphing studies](waveform_morph.md) with editable code and audio players.
Recover a known phase warp, resynthesize a flute phrase, compare four ways to blend a note
and align two phrases by dynamic time warping. The four-way box renders a continuous sweep by
default. Set `live = true` and launch it to steer a note from an XY pad.

[Open →](offline.html?file=assets/agent_transcripts/waveform_morph_studies/metadata.edn)

### imaging_cv_examples

[Imaging and computer vision](imaging_examples.md) as six independent
boxes, all pure CPU: `showImgGrid` is `Img.toPngBytes` → `PngEncoder` → `display`, so there is no AWT
rasteriser and no GPU. The images are large (2400×1800, 4.3 megapixels, 52 MB of float
RGB) because that is the size at which "is this fast enough to actually use?" has a meaningful
answer. *Basics* prints the Otsu threshold it computed rather than one guessed, and resamples down and
back up so you can see the detail is really gone. *Filters* corrupts a clean synthetic image with 4 %
salt-and-pepper noise and prints the mean absolute residual of gaussian, median and bilateral against
the clean original: the median is the right tool for impulse noise and the numbers say so, not the
picture. *Edges* runs Canny beside `cannyAuto`, whose thresholds come from that image's own gradients,
and ends with the closed outlines as `FLine`s. *Features* plants a square with known corners and a
decoy ring Hough must not fit, then prints how far the worst Harris corner landed from the true
corner. *Morphology* plants three discs of known radius and prints the distance-transform peak against
the largest planted radius. *Motion* warps a frame by a *known* affine transform, tracks it with
pyramidal Lucas–Kanade, fits a homography with RANSAC, and prints how far the recovered model
disagrees with the planted one over a 16-point probe grid, the real number for this whole family.

![Four panels: frame A, frame B rotated and translated, their absolute difference as an inferno interference pattern, and frame B warped back by the recovered homography — which reads as frame A again](assets/imaging_examples/motion.png)

[Open →](offline.html?file=assets/agent_transcripts/imaging_cv_examples/metadata.edn)

### imaging_cuttex

**A picture as 128 kernels, with and without cut lines.** The
[CutTex section](imaging_examples.md#sharp-pictures-from-a-few-hundred-kernels-cuttex) of the imaging page as two boxes. *Cut vs no
cut* fits the same 128 elliptical kernels to a hard-edged 64×64 card with and without learned cut
lines, renders both at four times the size, draws the cut kernels as `FLine`s and plots both loss
curves; it prints the edge-band PSNR, 20.4 dB without cuts and 33.4 dB with. *Watch it converge*
redraws one fit every 25 Adam steps, so you can see the cut lines settle onto the barcode's bars.

[Open →](offline.html?file=assets/agent_transcripts/imaging_cuttex/metadata.edn)

### imaging_vector_kernels

Three boxes that each time one imaging primitive against a *second,
independent definition of the same thing*, written out longhand in the box. *pyrDown* times the fused
decimation against blur-then-throw-away, and prints the max elementwise difference so you can see the
only disagreement is float summation order. *boxBlur* times the running-sum implementation against
`convolveSeparable(boxKernel1D)`, which shares no code with it, and then prints the two blocks
at radius 2 and at `comparisonRadius` (24), with how each cost grew and which was faster at radius 2
in that run. The answer depends on the machine: a running sum is serial by nature, while five taps of
separable convolution vectorize freely, so at small radii the kernel can win. *bilateral* has no cheap reference, so it probes 3 px either side of a disc boundary at
`y = 210`, about one `sigmaSpace`, chosen because probing 30 px out would show a preserved step and
prove nothing, then prints the noise left in a flat patch. The absolute milliseconds here are not the
published benchmark (that is `:tools:imaging-bench` against OpenCV); what these boxes show is the
ratio to the slower definition. See the *Is it fast enough?*
section of [Imaging and computer vision](imaging_examples.md) for the measured comparison.

[Open →](offline.html?file=assets/agent_transcripts/imaging_vector_kernels/metadata.edn)

### content_aware_resize

**Seam carving beside calligraphic cutting, on a real photo.** Three boxes. The first has a
target-width slider: each move narrows the bicycle photo by seam carving and by calligraphic
cutting and shows both, with the removed seams and cut axes drawn over the original. The second
steers a cut with a hand-placed `FLine` medial axis; edit a point and re-run to move the strip.
The third measures a slanted line after both methods and prints how far each result is from
straight. See the
[content-aware resizing](imaging_examples.md#content-aware-resizing-seam-carving-and-calligraphic-cutting)
section of [Imaging and computer vision](imaging_examples.md).

[Open →](offline.html?file=assets/agent_transcripts/content_aware_resize/metadata.edn)

### jxl_art

**Pictures from JPEG XL decision trees.** Five boxes. The first decodes nine pieces from the
JPEG XL art gallery from their published tree sources. The second keeps Jon Sneyers' *Rainbow
Cubicles* in a Kotlin string with four of its numbers on sliders, and decodes it again on every
move. The third makes eight random children of *Stairs mutating* by nudging two numbers each. The
fourth shows nine pieces that upsample, squeeze, use the delta palette or draw splines, and the
fifth eleven that use the loop filters, the XYB or CbYCr colour spaces, hidden channels or grain.
See [JPEG XL art](jxl_art.md).

![Nine pieces from the JPEG XL art gallery decoded from their tree sources, in a grid](assets/jxl_art/gallery.png)

[Open →](offline.html?file=assets/agent_transcripts/jxl_art/metadata.edn)

### explainer_dasher

**A talk about arithmetic coding, with Dasher to steer.** One box, `deck`, is a presentation about the number every sentence has. Type a
sentence in `dasher_interval` and watch the line from 0 to 1 close in on it; `dasher_price` counts the digits it needs. `dasher_whole_book` packs twenty
thousand letters into one number and unpacks them, and `dasher_any_number` reads the digits of pi as writing. `dasher_dasher` is Dasher, David
Ward and David MacKay's way of writing by steering: hold the button and point at the letter you want. `dasher_poster` sets what you wrote in type.
`dasher_tunes` and `dasher_pen` steer through notes and through the turns of a pen. `dasher_library` is the letter model they ask; it reads *Moby-Dick*, the
document's own code, or yours. `dasher_whisper` lets a language model on your own machine guess the words, if you have
Ollama; run it by hand. The sound in `dasher_tunes` is off until you tick it. No renderer needed. Run `deck` in Field's Electron app. The page is
[A sentence is one number](explainer_dasher.md).

![Dasher in the middle of a sentence: coloured boxes of letters stacked in the order of the alphabet, with the letters that may follow them inside](assets/explainer_dasher/own.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_dasher/metadata.edn)

### explainer_mending

**A talk about arithmetic on bytes, and pictures that mend themselves.** One box, `deck`, is a presentation. `mending_tables`, `mending_quilt` and
`mending_wheel` show the sums, the products and the powers of a world with only sixteen numbers, and then 256. `mending_times` multiplies a photograph by a number and divides it
back. `mending_checksum` notices a changed bit; `mending_curve`, `mending_letters` and `mending_lies` mend what is lost and then what is wrong. `mending_scratch` puts a scratch
across a tune, with players that start only when you press them. Scribble on the photograph in `mending_scribble`, or press Alt+D and use the pencil on the one under
`mending_drawn`; `mending_cliff` shows where it stops. `mending_qr` draws a QR code with a cat on it that a QR reader still reads. No renderer needed. Run `deck` in Field's Electron
app. The page is [Pictures that mend themselves](explainer_mending.md).

![Two copies of a photograph of a cat on a railing. The upper has 75 black tiles scattered over it and over a strip of coloured noise beside it. The lower is whole.](assets/explainer_mending/cliff.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_mending/metadata.edn)

### explainer_gif

**Where the bytes of a GIF go, as nine boxes.** Paper lanterns rise through a dusk sky, and each box
asks something different of the GIF Field makes from them: `gif_film` plays it beside the bits each pixel
cost, `gif_dictionary` steps through one lantern code by code, `gif_price` has a slider that trades colour
error for bits, and `gif_chart` measures the trade. `gif_strings`, `gif_written`, `gif_cost` and `gif_prices` are stills
of what the compressor sees, and `gif_marbling` is a second film to start from. No renderer needed. The
page is [Where the bytes of a GIF go](explainer_gif.md).

![Paper lanterns beside the same film as bits for each pixel](assets/explainer_gif/hero.gif)

[Open →](offline.html?file=assets/agent_transcripts/explainer_gif/metadata.edn)

### files_as_pictures

**Any file as a picture, as nine boxes.** Drag the edge of `files_snap` until a picture with no header lines up. Drag down the bytes of
`files_mystery`, and on past the bottom, to see what its records draw. Drag across the JPEG in `files_break` to damage it there. `files_looks` shows one file
eight ways, `files_formats`, `files_edits` and `files_filters` break a painting as a BMP, PNG, JPEG and GIF, `files_memory` watches a
simulation's array while it runs, and `files_sound` breaks a drum loop. No renderer needed. The page is [Files as pictures](files_as_pictures.md).

![One painting broken underneath each of a PNG's five filters](assets/files_as_pictures/filters.png)

[Open →](offline.html?file=assets/agent_transcripts/files_as_pictures/metadata.edn)

### explainer_machines

**A talk on machines that draw, with fourteen live figures.** One box, `deck`, is a presentation that goes from a crank and
a pen to exact straight lines, walking legs and a search for the machine that draws your curve. In `mach_four` a crank turns and a pen draws; drag any
pivot and the bars are cut to fit. `mach_family` shows 63 pens on one bar, `mach_watt` a nearly straight line, `mach_inversion` and
`mach_peaucellier` an exact one and why it works. `mach_leg` and `mach_walker` are Theo Jansen's leg alone and walking.
Draw a closed curve in `mach_finder` and a search looks for the machine that draws it. `mach_build`, `mach_legs`, `mach_boards` and `mach_sheet` make
machines of flat plates and pins, stacked so that nothing collides, and lay the pieces out to cut. No renderer needed. Run `deck` in Field's Electron app. The page is
[Machines that draw](explainer_machines.md).

![Eight pale shapes, from an ellipse to a star, each with the closest curve a small machine can draw over it in pink](assets/explainer_machines/gallery.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_machines/metadata.edn)

### explainer_mars

**A talk on where Mars will be, with eleven figures.** One box, `deck`, is a presentation that goes from Ptolemy's wheels to
Kepler's ellipse. Each answer is a machine beside the real sky, with fifteen years of its misses in a strip you can drag along. `mars_loops` shows five times
that Mars turned back. `mars_ptolemy`, `mars_copernicus` and `mars_kepler` are the machines; change a wheel and it is set again as well as it can be.
`mars_swap` puts Ptolemy's two wheels in the other order, and `mars_fifteen` lets go of the Earth. `mars_own` tries the two books' own numbers. `mars_triangles`
surveys the Earth's path from four of Tycho Brahe's nights, and `mars_orbit` does the same for Mars. `mars_moons` compares every machine with the width of the Moon,
and `mars_tonight` shows Mars where you are. No renderer needed. Run `deck` in Field's Electron app. The page is
[Where is Mars?](explainer_mars.md).

![The slide "Fifteen years": prose on the left, and on the right two circles round the Sun beside a strip of stars](assets/explainer_mars/slides/fifteen.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_mars/metadata.edn)

### explainer_moire

**A talk on moiré, with ten live figures.** One box, `deck`, is a presentation about what appears when one sheet of lines lies
on another. Drag and turn the top sheet in `moire_sheets`, and look at a band through the glass in `moire_lens`. `moire_push` moves the
bands 21 times as far as your hand, and `moire_vernier` is a calliper that reads tenths of a millimetre the same way. `moire_patterns` crosses rings, spirals
and rays, and `moire_hill` maps two hills you can drag. Draw a loop in `moire_giant` and a page of tiny copies shows it enormous. `moire_walk`
is a picture that walks when a striped sheet slides over it, and saves both sheets to print. `moire_camera` photographs a screen and
`moire_halftone` prints in four inks. No renderer needed. Run `deck` in Field's Electron app. The page is
[When patterns meet](explainer_moire.md).

![A small square with a yellow fish in it, beside a page of lenses showing large yellow fish](assets/explainer_moire/slides/giant.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_moire/metadata.edn)

### explainer_transformer

**A talk on what is inside a language model, with seven live figures.** One box, `deck`, is a presentation that takes four circuits apart.
Nothing in them was trained: a person can read every number. `hand_transformer` is a whole transformer and `hand_circuits` holds the four sets of
numbers. Type a made-up name twice in `hand_copy` and the second one costs almost nothing. `hand_look_back` finds the letter before and
`hand_compare` matches three at once. `hand_count` counts letters by sharing attention out evenly, and `hand_answers` turns the share into a number.
`hand_erase` rubs a number out by adding 2^124 and taking it away. `hand_add` adds on dials of 7, 11 and 13. `hand_checks` tries each circuit against
its exact answer. No renderer needed. Run `deck` in Field's Electron app. The page is
[A language model built by hand](explainer_transformer.md).

![A line of text with a made-up name in it twice: blue-green threads arch from the first to the second, and coloured bars hang from the letters](assets/explainer_transformer/slides/copy.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_transformer/metadata.edn)

### imaging_visualizers_demo

Ten boxes with no `showImg`, no `display()` and no `println` in any of
them. Every box's last expression is an imaging value, and what you see is the inline
`ValueVisualizer` deciding how to draw it, which makes this the demo for
[visualizers](visualizers.md) rather than for imaging. `Img` gets an aspect-correct thumbnail with a
channel strip and per-channel histogram behind a disclosure; a signed `sobel().dx` gets a diverging
map with zero pinned rather than at an arbitrary grey; an out-of-range magnitude image gets rescaled
with its *true* range printed instead of appearing as a flat white rectangle. The fourth box is the
non-finite case: one `NaN` block and one lone `+∞`, counted, excluded from the statistics that set
the range, and painted magenta, so neither poisons `min`/`max`, turns `normalized()` into an
all-NaN image, or leaves the thumbnail silently black. `List<Corner>` is a scatter sized by strength;
check its disclosure against the corners of the rectangle the box planted at `x 30..90, y 26..76`.
`List<HoughLine>` is drawn twice, once clipped into a canvas the visualizer had to *invent* (the
caption admits it) and once as accumulator peaks. `FlowField` draws failed tracks as grey crosses
rather than hiding them, and `ComponentLabelling` rotates hue by the golden ratio so adjacent label
ids get unrelated colours.

![An image with a NaN block and one infinity, both painted magenta, counted in the card and excluded from the statistics that set the range](assets/visualizers-img-non-finite.png)

[Open →](offline.html?file=assets/agent_transcripts/imaging_visualizers_demo/metadata.edn)

### stippling

Two boxes for `stippling.kt`, which places exactly N dots so that they follow an image's tone and
keep an even spacing from their neighbours. The first draws a shaded sphere as an `Img` and turns it
into 6000 dots with `sphere.stipple(6000, invert = true)`; `invert` puts the ink where the picture is
dark. The second shows how that works. It starts from what `stipple` starts from: a Hilbert curve
through the image, cut into 6000 stretches of equal darkness, with one dot dropped in each, so every
region already holds the right number of dots. Beside that it takes one Lloyd step a frame: every
pixel finds its nearest dot by a distance transform, and every dot moves to the weighted centroid of
the pixels it owns. The plot under the two pictures is how far the dots moved at each step.
Relaxation keeps each region's count and evens out the spacing, and it moves almost no dots from one
region to another, which is why the start has to get the counts right. An independent random start
leaves its clumps in the result as blotches in the mid tones. Both boxes draw with `stipplesToImg`
and `showImg`. `stipplesToFLine` gives you the same dots as geometry, for `lines(...)` or a plotter,
but 6000 dots come to 15 MB of SVG, which is too much for a box that redraws every frame.

```diffstatic_runner {data-lang=kotlin screenshot="assets/stippling/sphere.png" wait="1.0" wait-output=true wait-output-kind="display" capture="box" padding="16" embed=true hidden=true name="stippling-sphere" alt="A sphere lit from the upper left, drawn in 6000 black dots on white: sparse across the highlight, dense in the shadowed lower right, and thinning out across the cast shadow on the floor" macro-file="../../dev_docs/agents/transcripts/stippling.yaml" capture-box="stipple_hello"}
// The transcript builds both boxes and runs them; this capture is its stipple_hello box.
```

- Relaxing the stipple distribution: [`Stippler`](reference/graphics.md#stippling-kt-stippler) —
  [`step`](reference/graphics.md#stippling-kt--stippler--step).

[Open →](offline.html?file=assets/agent_transcripts/stippling/metadata.edn)

### viz_showheatmap

Four small boxes for the one-line helpers, and the shortest thing on this page.
A Gaussian bump in viridis; a diverging field with `normalize = false` and explicit `vmin`/`vmax`,
which is what anchors the white midpoint at zero rather than at the data's mean; a synthetic
spectrogram with `transpose`, `flipY` and `logScale`, which is the shape a spectrogram wants; and a
hand-built ARGB `IntArray` through `showImage`. `showHeatmap` and `showImage`
encode with `PngEncoder` and `display`, so there is no manual bilinear resampling, no flipY
bookkeeping and no AWT.

[Open →](offline.html?file=assets/agent_transcripts/viz_showheatmap/metadata.edn)

### audio_ai_codec

One box for the [EnCodec reconstruction
microscope](audio_ai_codec.md): two waveform players with a shared playhead, two log-frequency STFT
images, and a token map you can hover to read a codebook entry. The box builds a deterministic
fixture in-process (a 4-second chirp at 8 kHz, a "reconstruction" that is the source at 0.91 gain
plus two tones of codec texture, and 4 × 200 token frames) and the metrics in the header are literals
typed into `ReconstructionMetrics` rather than measured. The real path reaches an isolated GPU
service; this transcript exercises the real `CodecVisualization` renderer against the fixture, which
is why it runs in CI at all.

![A codec reconstruction card: two waveform players, two log-frequency spectrograms, and a hoverable token map](assets/audio_ai_codec/reconstruction_microscope.png)

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_codec/metadata.edn)

### arclength_spacing_demo

Two boxes on the difference between spacing a curve by its *parameter*
and spacing it by its *arc length*. A cubic can be perfectly straight and still be parameterised so
unevenly that `t = 0.5` is four fifths of the way along it, which is exactly the case an arc-length
table has to catch. *Dashes* dashes the same two curves twice (marching `t` in
equal steps down the left column, `byDashing` down the right) and captions each panel with the
shortest and longest dash it actually drew (18.8 .. 25.0 against a requested 22.0 for a mere S-curve;
far worse for the collinear one). *Ticks* puts 24 equal steps of parameter beside 24 equal steps of
arc length with the max/median gap on each (2.821 against 1.000 on the collinear cubic), and returns
the mechanism as numbers: a subdivision metric reading 0.000 on a curve that another scores at 161.
Both boxes compute both spacings live, so neither picture is stored. Move a control point towards the
middle of the chord and re-run to watch the two columns converge.

[Open →](offline.html?file=assets/agent_transcripts/arclength_spacing_demo/metadata.edn)

### kirigami_choi

**Kirigami that programs its own shape**, the two boxes that open [Kirigami: a Sheet That Opens Into a Shape](chain_kirigami_solid.md), after Gary P. T.
Choi, Levi H. Dudte and L. Mahadevan,
[Programming shape using kirigami tessellations](https://doi.org/10.1038/s41563-019-0452-y) (Nature
Materials, 2019). *Rotating squares* opens the classic cut sheet under a slider, placing every square
by walking its hinges and reporting the gap the walk leaves (about 1e-15). *Inverse design* solves the
paper's problem of which cut pattern of a square sheet opens into a circle: edge-pair, angle-sum,
square-outline, boundary and no-overlap constraints over Field's Levenberg-Marquardt, from
[Choi's inverse-kirigami-design](https://github.com/garyptchoi/inverse-kirigami-design) (Apache-2.0).
It glues the tiles back into the closed square cut pattern and solves 40 deployment frames with exact
hinges; launch it to watch the sheet open and close.

[Open →](offline.html?file=assets/agent_transcripts/kirigami_choi/metadata.edn)

### kirigami_solid_chain

**A kirigami sheet you could cut**, the two boxes of
[A Kirigami Sheet, Cut and Counted](chain_kirigami_solid.md). The rotating-squares sheet of
[kirigami_choi](#kirigami_choi) has hinges that are single points; here every tile is shrunk so the
cuts become slits and every hinge becomes a short bar across its slit, and Manifold extrudes the
region into a solid. *Cut plate* draws the closed pattern and reports 64 tiles, 112 hinges and a
genus of 49, the `hinges − tiles + 1` the tile graph predicts, in one watertight part. *Deployed*
rebuilds it at 0°, 15°, 30° and 45°: the genus does not move, the hull area approaches
`(cos θ + sin θ)²`, and the volume grows as the bridges stretch. Every picture is
`TriMesh.renderPng`, so there is no Window and no Renderer.

- Constructing the region and solid:
  [`KirigamiSolidChain`](reference/examples.md#kirigamisolidchain-kt-kirigamisolidchain).

[Open →](offline.html?file=assets/agent_transcripts/kirigami_solid_chain/metadata.edn)

### contrast_scale_demo

**Accessible ten-step ramps from one colour**, the companion to
[One colour, ten steps](colors_examples.md#one-colour-ten-steps-contrastscale). *contrastScale on white
and near-black* builds scales for four seeds on both grounds and labels every swatch with its WCAG
contrast; *pick a seed* rebuilds the scale from a colour picker, with a dark-background checkbox;
*ramps as area fills* colours stacked bands from two scales. Drag the picker toward yellow and watch
the dark end turn amber instead of olive.

![Four ten-step ramps on white and on near-black, each swatch labelled with its step and contrast](assets/colors_examples/contrast_scale_light_dark.png)

[Open →](offline.html?file=assets/agent_transcripts/contrast_scale_demo/metadata.edn)

### debruijn_tilings_demo

Quasiperiodic rhombus tilings from de Bruijn multigrids, the companion to
[Penrose and other quasiperiodic tilings](debruijn_tilings.md). *Penrose* colours a 5-fold tiling by
rhombus type and returns its thin and thick counts; *gallery* shows 8-, 7- and 12-fold tilings and a
disordered 6-fold one; *ribbon* highlights the tiles on one grid line; *plotter* draws plain outlines
and counts shared edges; *slider* moves one family of lines; *offset sweep* animates that move
(launch it); *relief* extrudes every tile through Manifold into one closed solid.

[Open →](offline.html?file=assets/agent_transcripts/debruijn_tilings_demo/metadata.edn)

### debruijn_tilings_3d_demo

The same multigrid with planes, the companion to
[Penrose tilings in three dimensions](debruijn_tilings.md#penrose-tilings-in-three-dimensions). *Triacontahedron* welds the twenty
Ammann rhombohedra of one plane per family through Manifold beside their convex hull; *patch* draws
the cells nearest the centre of a 3D Penrose tiling and prints the prolate/oblate ratio against
radius; *slices* cuts the tiling across 5-, 3- and 2-fold axes into FLine polygons; *offset sweep*
slides one family of planes and counts the cells that survive; *stars* cuts the five
`DeBruijnStar` direction sets along one plane; *slab* welds a slab of cells into a printable solid.

[Open →](offline.html?file=assets/agent_transcripts/debruijn_tilings_3d_demo/metadata.edn)

### lp_curves

Linear-programming algorithms as curve generators, the companion to
[Linear programs as curves](lp_curves.md). *Every route* draws one pentagon and one objective
direction seven ways: the central path, a fan of central paths, the primal-dual iterates, a PDHG
spiral, the ellipsoid method with its ellipses, the simplex walk and cutting planes, each captioned
with its own numbers. *A turning objective* is launched: the direction turns once every twelve
seconds while the hexagon's vertices breathe, and the central path, the PDHG spiral and the simplex
walk are recomputed twenty times a second. Change the weights or the PDHG step size and run it again.
*Drag the polygon* draws the [fan as a map](lp_curves.md#the-fan-as-a-map) in an editable viewer:
choose the pencil tool and drag a corner, and the grid is redrawn for the new polygon when the drag
ends.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/lp_curves_routes.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="300" padding="12" w="1220" h="640" name="gallery-lp-curves-routes" alt="Seven panels of the same pentagon, each captioned with its method and its numbers: the central path, a rainbow fan of central paths, the primal-dual steps, a PDHG spiral, the ellipsoid method's shrinking ellipses, the simplex walk along two edges, and the cutting planes, every route ending at the same right-hand vertex" macro-file="../../dev_docs/agents/transcripts/lp_curves.yaml" capture-box="lp_routes"}
// The transcript runs every route and the fan map and launches the turning objective; this is every route's output.
```

- Planar optimisation paths: [`LpPolygon`](reference/graphics.md#lp-trajectories-kt-lppolygon) —
  [`centralFan`](reference/graphics.md#lp-trajectories-kt--centralfan),
  [`centralPath`](reference/graphics.md#lp-trajectories-kt--centralpath),
  [`cuttingPlanes`](reference/graphics.md#lp-trajectories-kt--cuttingplanes),
  [`ellipsoid`](reference/graphics.md#lp-trajectories-kt--ellipsoid),
  [`pdhg`](reference/graphics.md#lp-trajectories-kt--pdhg),
  [`primalDual`](reference/graphics.md#lp-trajectories-kt--primaldual),
  [`simplexWalk`](reference/graphics.md#lp-trajectories-kt--simplexwalk).

[Open →](offline.html?file=assets/agent_transcripts/lp_curves/metadata.edn)

### lp_curves_3d

The same methods in three dimensions, the companion to
[Linear programs as curves, in three dimensions](lp_curves.md#in-three-dimensions). *Every route* takes the convex hull of a
seeded point cloud as an [`LpPolytope`](reference/graphics.md#lp-polytope-kt-lppolytope) and draws the central path, the primal-dual iterates, the
simplex walk along the hull's edges and a PDHG spiral to one vertex, in a `three { }` scene you can
orbit. *A fan of central paths* draws one path per direction over the sphere and turns it on a
turntable. Change the direction or the seed and run it again.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/lp_curves_3d_fan.png" capture="box" open-outputs="true" wait="6.0" embed=true hidden=true timeout="180" padding="12" name="gallery-lp-curves-3d-fan" alt="A translucent faceted solid with grey edges and a bundle of rainbow-coloured central paths leaving a common point inside it and fanning out to every corner" macro-file="../../dev_docs/agents/transcripts/lp_curves_3d.yaml" capture-box="lp3_fan"}
// The transcript builds and runs both boxes; this is the fan box, caught mid-turn.
```

- Polytope construction and optimisation paths:
  [`LpPolytope`](reference/graphics.md#lp-polytope-kt-lppolytope) —
  [`centralFan`](reference/graphics.md#lp-polytope-kt--centralfan),
  [`centralPath`](reference/graphics.md#lp-polytope-kt--centralpath),
  [`hull`](reference/graphics.md#lp-polytope-kt--lppolytope-companion--hull),
  [`pdhg`](reference/graphics.md#lp-polytope-kt--pdhg),
  [`primalDual`](reference/graphics.md#lp-polytope-kt--primaldual),
  [`simplexWalk`](reference/graphics.md#lp-polytope-kt--simplexwalk).

[Open →](offline.html?file=assets/agent_transcripts/lp_curves_3d/metadata.edn)

### madp_geometry

The madp geometry toolbox as a starting point. A model is a recipe of triangles: `geometry { }`
runs the block, which emits triangles through a transform stack with a current colour and a current
material (`mat`, `color`, `tri`, `quad`, `surface`, `revolve`, `tube`, `box`, `push`/`pop`). It
draws the result in a `three { }` view lit like a studio, with soft shadows and ambient occlusion on
a dark ground. The first box is the starter, a rippled terrain. The other ten are the toolbox's
presets: a crystal bloom of single triangles, a lathe-turned vessel with a metal rim, a tube along a
knot, a fungal tree of recursive tubes, phyllotaxis fronds, a Menger sponge and a city of boxes, a
lesson in triangle winding, and two animations, a breathing sheet and a torn signal, that
`animateGeometry { }` rebuilds thirty times a second. Launch those two to play them. Edit any recipe
and run it again; the view keeps your orbit.

The starter also calls `geometryAgent()`, which gives the document's AI4 chat the language and a
`geometry.look` tool. The tool returns a picture of any view here as it is on screen, so you can ask
the chat for a model and it can check its own work. The viewer's **Export GLB** saves a model, and
compresses it when gltfpack is installed.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/madp_geometry_terrain.png" capture="box" open-outputs="true" wait="4.0" embed=true hidden=true timeout="180" padding="12" name="gallery-madp-geometry-terrain" alt="A rippled blue-green terrain of flat-shaded triangles floating over a dark ground, casting a soft shadow onto it" macro-file="../../dev_docs/agents/transcripts/madp_geometry.yaml" capture-box="ripple_terrain"}
// The transcript builds and runs every box; this is the starter, ripple_terrain.
```

[Open →](offline.html?file=assets/agent_transcripts/madp_geometry/metadata.edn)

### close_node_demo

Two boxes about the `Close` node in the middle of an `FLine`, which is a shape
Field's own stdlib produces. *Reversing a closed contour* writes out a naive reversal walk inline,
beside the shipped one, on a square whose fourth side is the close and on a
two-contour glyph with a counter, and captions every panel with one number, the fraction of the
original length the reversal actually retraced, because a reversal that drops a segment is shorter
than what it reversed and that is the whole story. It also round-trips each reversal twice and prints
whether the node-class sequence came back identical. *The shipped primitive* shows where such a line
comes from: `arrow(a, b, startHead = true, endHead = true)` from the stdlib is ten nodes with two
`Close` nodes in it, at indices 5 and 9, so exactly one of them is interior and no cleverness was
needed to build it. It runs ten public operations over that arrow
under `runCatching` (reverse, subdivide, simplify, convex hull, filter, winding number, contains,
centroid, bounds, dash) and prints `ok` or `THREW` for each. Both boxes draw with
`showPlaneGrid`, so no AWT and no GPU.

[Open →](offline.html?file=assets/agent_transcripts/close_node_demo/metadata.edn)

### dynamic_graph_systems_examples

[Graphs that change while you
watch](dynamic_graph_systems_examples.md) as six independent boxes: point clouds that move while the
graph joining them is continually reinforced and forgotten. *Six systems* runs all six
`DynamicGraphSystem`s over one 220-point disc for the same 20 frames with the same reinforcement and
ceiling, and tells them apart by the one exact structural fact that separates them: the fraction of
edges that close a triangle, which is 0.0 % for flowline advection (a functional map, one arc per point)
and 100 % for both face-builders, the local tangent fan and alpha-event collapse. It also prints the peak
weight each system reached against the shared ceiling, which is how you find out that the alpha-event
system's area-scaled increment tops out at 0.3 % of it. *Decay* pins both forgetting laws against their
closed forms at 1, 4 and 120 steps (`e^-0.7 = 0.496585304` and `0.300000000`), halves a weight with
`ln 2 / λ`, and expires an edge by `ttl` while it is still at its ceiling: the two independent ways an
edge can die. *Hysteresis* walks two points apart from 0.05 to 0.13, past `rEnter` and inside `rExit`,
and shows the edge surviving where the `rExit == rEnter` control arm loses it; then 150 frames of a
wobbling 200-point disc measure what that buys: 553 edges created and 81 lost against 996 and 637, so
the memoryless arm creates 1.80× as many and loses 7.9× as many and its edge set never accumulates
enough weight to be a memory of anything. *Threshold* is the centrepiece: a static 240-point background
mesh with three rigid 22-point clusters crossing it, where a `minWeight` cut of 1.2 leaves **zero** edges
crossing a group boundary and components of exactly `[240, 22, 22, 22]`: the co-moving groups recovered
out of a graph that has only ever seen positions and a clock. The last two boxes must be **launched**,
not executed: *breathing* rewires a k-nearest-neighbour graph over a cloud that never moves, beside the
identical system with its clock pinned at zero (which holds exactly 590 edges for all 420 steps), and
*morphogenesis* grows a 64-point ring into a branching filament beside the same nine-stage pipeline with
tip growth removed. Every box is pure CPU; no `Window`, no `Renderer`.

![six graphs built over the same 220-point phyllotaxis disc: a bright mutual k-nearest-neighbour mesh, a sparse pinwheel of flowline arcs, a dense fully triangulated tangent fan, a sparse purple proximity mesh, purple routing chains, and a purple alpha-event graph made of small separate triangles](assets/dynamic_graph_systems_examples/six_systems.png)

[Open →](offline.html?file=assets/agent_transcripts/dynamic_graph_systems_examples/metadata.edn)

### spatial_rules_tour

Run **Start here · run the tour** to visit three [spatial rule studies](spatial_rules.md).
Two tips leave a fading filament you can click to see what made it. Three moving stations weave cubic stitches, link their knots,
and fit ellipses connected by a tapered minimum spanning tree. The final box moves 1,000 points in
a breathing torus whose threads appear and fade as their 3D neighbourhoods change.

<video controls muted loop playsinline preload="metadata" src="assets/spatial_rules/loom.mp4" style="max-width:100%;height:auto" aria-label="The live spatial loom, with curved cyan stitches, gold knot links and violet echoes fading as their input tips come and go. Pale fitted ellipses and tree ribbons link the clusters."></video>

[Open →](offline.html?file=assets/agent_transcripts/spatial_rules_tour/metadata.edn)

### spatial_rules_web

**The finished web from the [spatial rules tutorial](spatial_rules.md#build-a-web-one-rule-at-a-time).**
Thirty seeds drift across the drawing. Seeds that come close bond, each bond grows a row of
amber beads, and beads on different bonds spin a blue web between them. When a bond breaks, its
beads fall, trailing zig-zag curtains of web, and every triangle of bonds fills with a membrane.
Six rule groups make it, each reading what other rules publish. Press near a strand to light up
the beads, bond and seeds it came from.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/spatial_rules_web.png" capture="box" open-outputs="true" embed=true hidden=true timeout="300" padding="12" name="gallery-spatial-rules-web" alt="The web after six seconds: drifting seeds joined by bonds full of amber beads, blue lace filling the angles where bonds meet, translucent blue triangles, and beads falling from broken bonds; a Counts panel below." macro-file="../../dev_docs/agents/transcripts/spatial_rules_web.yaml" capture-box="srw_web"}
// The transcript builds the web, runs it for six seconds and stops it; this is what it drew last.
```

[Open →](offline.html?file=assets/agent_transcripts/spatial_rules_web/metadata.edn)

### autodiff_worked_example

Field's **automatic-differentiation layer** as five independent
boxes, one per layer of the stack. *Basics* differentiates one expression three ways that have to agree
(a reverse-mode tape sweep, a second-order forward-mode `Dual2` number, and a central-difference
oracle) and plots `f`, `f'` and `f''` from a **single** sweep, because the second derivative comes
free with the forward pass. It also prints the exact 2×2 Rosenbrock Hessian, which is a polarised
`Dual2` result rather than a finite difference of a gradient.

![f, f prime and f double-prime of exp(-x^2) sin(6x), plotted from one forward sweep](assets/autodiff/autodiff_basics.png)

*Optimizers* walks the same Rosenbrock valley three times on the same exact gradients, and what a
line search buys shows up immediately: L-BFGS plunges past 10⁻²⁴ in about 42 iterations and stops,
while SGD+momentum is still zig-zagging near 10⁻³ at iteration 300 and Adam has barely left 10⁰.

![log10 Rosenbrock loss per iteration for SGD, Adam and L-BFGS](assets/autodiff/autodiff_optimizers.png)

*Fn fit* is the Field-specific bridge, and the reason this is not a generic AD library. `Functions.Fn`
is a closure over `Double` and cannot be differentiated by overloading its arithmetic, but every `Fn`
the stdlib builds carries an inspectable graph, and that graph is re-interpreted in tracked arithmetic.
The box makes the *same* `fitGradient` call twice, once on the historic central-difference gradient and
once with `gradient = FnGradientMode.EXACT`: same optimiser, same step size, same landscape. Both
start at RMSE 0.3605; finite differences ends at 0.0142 after 6801 loss evaluations, the exact
gradient at 0.0096 after 801: better, for an eighth of the work. It then asks `exactFitRefusal` why a
`saw`-based seed is turned away, because the exact path re-checks its own interpreter against `Fn.eval`
before it will trust itself.

![the target signal, the exactly-fitted signal, and both RMSE trajectories](assets/autodiff/autodiff_fit.png)

*IK* solves inverse kinematics on a four-link `FLine` chain. Forward kinematics is a cumulative angle
sum, so it differentiates cleanly and 18 L-BFGS iterations put the tip dead centre in the target
reticle. The third panel is the smoothness knob, shown as the trade it is: the pose straightens
and it *costs* 0.006 units of reach.

![a four-link chain at rest, solved, and solved with a smoothness penalty](assets/autodiff/autodiff_ik.png)

*Pack* packs twelve discs by descending `relu(overlap)²` pairwise plus `relu(penetration)²` against the
walls, worst overlap 48.3 units → 0.35. This is where the library's even-split kink convention shows:
at the instant two discs touch, the hinge's derivative is half a one-sided rule's, so the
packing settles instead of chattering across the contact.

![twelve discs before and after a differentiable packing](assets/autodiff/autodiff_pack.png)

[Open →](offline.html?file=assets/agent_transcripts/autodiff_worked_example/metadata.edn)

### noiselang_distributions

Values that are **probability distributions**, from [Distributions](distributions.md). Eleven
pure-CPU boxes. A Dirac spike, a die and the triangle two dice make, drawn by the inline
`ᛟ.distribution` view as the samples arrive, with the mean of `5 + d6 + d6` settling on 12 (launch
it). The NoiseLang questions — `P(X + Y < 10)`, the 23-person birthday problem at about 0.507,
4·P(inside the unit circle) ≈ π — each printed with its standard error beside the exact value.
Samples settling under an exact and a kernel density, and a distribution of `FLine`s, 120 random
walks drawn from one graph. Then the newer half: two posteriors (`given`, `observed`) drawn over
their priors; a weighted scale as a pattern and a rhythm conditioned to five hits in sixteen, each
with a piano roll and a player; a sine whose pitch is drawn on the audio thread at every pulse of a
clock (`d.param`), with the heard pitches drawn live (launch it, sound on); and a Gaussian process
as correlated distributions, its curves drawn and the distribution of where its peak is. Last, a
posterior that learns as data arrives (`Posterior`): a performer's tempo followed from the onsets in
their sound, with an accompaniment on the predicted beats, and a point tracked through noise.

```diffstatic {data-lang=text}
macro write noiselang_distributions --file dev_docs/agents/transcripts/noiselang_distributions.yaml
macro run noiselang_distributions
```

[Open →](offline.html?file=assets/agent_transcripts/noiselang_distributions/metadata.edn)

### interaction_nets_lambda

A λ-term **compiled to an interaction net**, reduced by local rules, and read back — checked against an
ordinary capture-avoiding substitution evaluator that shares nothing with it. Three pure-CPU boxes, no
window and no setup. Interaction nets reduce locally: two agents meet at their principal ports, that
pair is replaced, nothing else in the graph is consulted. β-reduction becomes one such rule, and the
thing β normally hides — copying a term you are about to use twice — becomes explicit work done by
`DUP` agents the reduction can see and count. The first box normalises eight terms and compares each
answer to the oracle with `alphaEquivalent` rather than `==`, because a readback invents its own binder
names. The second draws `(λx. x x) (λy. y)` as five panels — the compiled net, then one per reaction,
of which there are four (`beta-linear`, `dup-lam`, `beta-linear`, `fan-fan`) — and the agent counts go
6, 4, 6, 4, 2 — *up* at `dup-lam`, because duplication is work done in the open rather than
by copying a subtree behind your back. The third runs all 25 named closed terms under four schedulers:
25 of 25 agree with the oracle and 25 of 25 give the same de Bruijn key whichever order fires, so the
scheduler is a free choice and the answer is not. The surprise is in the first table — on the
exponentiation row the net is left standing at ten agents for a term that needs eleven nodes to write
down, because it never stopped being shared and the unfolding happens in the *readback*, which treats a
fan as a bracket on the path through the term rather than as a node of it. The word *optimal* is
deliberately never used: there are no brackets and no croissants here, so the sharing is correct but
nothing bounds how many times a fan may be copied. `dev_docs/INTERACTION_NETS_LAMBDA.md` is the
write-up, and `tools/run_field_tests.py --id stdlib.lambda-terms.smoke` asserts the same three claims
headlessly.

- Parsing, reducing and checking lambda terms:
  [`LambdaTerms`](reference/visualization.md#lambdaterms-kt-lambdaterms) —
  [`alphaEquivalent`](reference/visualization.md#lambdaterms-kt--lambdaterms--alphaequivalent),
  [`compile`](reference/visualization.md#lambdaterms-kt--lambdaterms--compile),
  [`normalise`](reference/visualization.md#lambdaterms-kt--lambdaterms--normalise),
  [`parse`](reference/visualization.md#lambdaterms-kt--lambdaterms--parse),
  [`referenceNormalOrder`](reference/visualization.md#lambdaterms-kt--lambdaterms--referencenormalorder),
  [`substitute`](reference/visualization.md#lambdaterms-kt--lambdaterms--substitute).

[Open →](offline.html?file=assets/agent_transcripts/interaction_nets_lambda/metadata.edn)

### confluence_grid

The companion to the scene above shows twenty λ-term reductions at once: five terms in rows and
four schedulers in columns. A Three.js viewer displays the graphs in the box's output panel.
The schedules can visit different intermediate graphs and take different numbers of reactions.
For each row, the box compares its answers with an independent normal-order evaluator, checks
that every graph has landed, and compares positioned nodes and edges. In the recorded run, all
answers and landings agree; the positioned graphs match for `succ two` and `3^3` only. The
Weisfeiler-Leman and breadth-first layout is a heuristic, not a canonical labelling. The transcript
uses a `frames { }` loop and does not require a native renderer.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/confluence_grid.png" capture="box" open-outputs="true" wait="25" embed=true hidden=true timeout="300" padding="12" name="gallery-confluence-grid" alt="A Three.js view of twenty small interaction-net graphs in four columns of five, each at its final pose after reduction" macro-file="../../dev_docs/agents/transcripts/confluence_grid.yaml" capture-box="confluence_grid"}
// The transcript launches the grid; this captures it after the reductions finish.
```

[Open →](offline.html?file=assets/agent_transcripts/confluence_grid/metadata.edn)

### morpho_circuit_search

The three searches from [Searching for MorphoHDL Circuits](morpho_search.md), for circuits in
[somebody else's language](morpho_examples.md), where one unit of budget is one invocation of
morpho's own compiler on GraalJS. *Does selection beat sampling?* gives random search, hill climbing
and evolution the same generator, the same seed and the same budget on a one-bit full adder (whose
truth table is small enough that correctness is exhaustive rather than sampled) and marks
first-exactly-correct with a dropped tick, because a curve that reaches zero and one that reaches
0.004 look identical and that is the entire question. Two of the three find it; the control does not.
*A recursion, found* evolves an or-reduce, then re-compiles the same source text at 7, 9, 16, 32 and
48 bits; the widths are odd, because morpho's `SPLIT` gives equal halves only at even
widths and a family of powers of two never shows the search a cell whose halves differ, so it will
happily return a design that is silently wrong at 5. *The recursive adder is not found* is the
negative result: four drivers,
including one *given* the SPLITs, all flatten well short of correct, and then the box hand-writes the
ripple skeleton in the generator's own grammar and scores it through the same evaluator, so the target
is provably inside the search space. The cost plane shows the two reference designs and nothing the
search found.

![Four search drivers on a recursive eight-bit adder, every curve flattening short of zero, beside a cost plane holding only the two reference designs and nothing the search found](assets/morpho_examples/search-adder.png)

- Growing and evaluating the circuit: [`MorphoCircuit`](reference/languages.md#morphocircuit-kt-morphocircuit)
  — [`growFully`](reference/languages.md#morphocircuit-kt--morphocircuit--growfully).
- Evaluating circuit fitness: [`MorphoEvaluator`](reference/languages.md#morphospec-kt-morphoevaluator) —
  [`evaluate`](reference/languages.md#morphospec-kt--morphoevaluator--evaluate).
- The circuit-search problems and generators:
  [`MorphoProblems`](reference/languages.md#morphoproblems-kt-morphoproblems) —
  [`fullAdderCell`](reference/languages.md#morphoproblems-kt--morphoproblems--fulladdercell),
  [`guidedRecursiveAdder`](reference/languages.md#morphoproblems-kt--morphoproblems--guidedrecursiveadder),
  [`orReduce`](reference/languages.md#morphoproblems-kt--morphoproblems--orreduce),
  [`recursiveAdder`](reference/languages.md#morphoproblems-kt--morphoproblems--recursiveadder).
- Searching and testing circuits: [`MorphoSearch`](reference/languages.md#morphosearch-kt-morphosearch) —
  [`evolve`](reference/languages.md#morphosearch-kt--morphosearch--evolve),
  [`generalization`](reference/languages.md#morphosearch-kt--morphosearch--generalization),
  [`hillClimb`](reference/languages.md#morphosearch-kt--morphosearch--hillclimb),
  [`random`](reference/languages.md#morphosearch-kt--morphosearch--random).

[Open →](offline.html?file=assets/agent_transcripts/morpho_circuit_search/metadata.edn)

### keyframe_editor

The keyframe editor, `keyframes(...)`, as the four boxes of its page,
[The keyframe editor](keyframe_editor.md). `brightness` plays a hand-drawn curve with a `loop`, moving
the editor's playhead with `setTime` and sending `evaluateValueAt` to a meter, so you can edit the
curve while it plays. `shape` starts a curve with one key of each type through
`keys = listOf(Keyframe(...))`. `smoothed` draws a smoothed copy of its curve as an overlay and keeps
it up to date with `onChange`. `custom types` defines an overshoot, a wobble and a chaotic scribble
(the logistic map, pinned to both keys) as key types of its own with `interpolant(...)`, which then appear in the key menu. CI launches `brightness`, executes the
other three, advances 90 frames, and stops.

[Open →](offline.html?file=assets/agent_transcripts/keyframe_editor/metadata.edn)

### look_families

Saved looks measured from box code, from
[Look families from a box](keyframer_examples.md#look-families-from-a-box). `Saved glow looks` saves
eight glow looks that vary in radius, intensity and falloff and exports its keyframe scope.
`Look families`, beneath it, calls
[`savedLooks`](keyframer_examples.md#look-families-from-a-box), prints the two looks nearest to `soft`
and shows a table of three families with the distance at which each joins. CI executes both boxes.

[Open →](offline.html?file=assets/agent_transcripts/look_families/metadata.edn)

### gesture_to_keyframes

A performed gesture turned into keys you can edit, and back, from
[The keyframe editor](keyframe_editor.md#from-a-performed-gesture). One box holds a
[gesture pad](visualizers.md#recording-a-gesture) with a hand-wobbly figure eight in it, and the x and
y lanes that `bakeGesture` reduces the take to, within a tolerance of 0.02. Running the box bakes only
when the lanes are empty, so your edits survive a rerun. Drag a key in either lane and press
**replay lanes**: `setTake` sends the edited lanes back to the pad and its trail redraws. Shift-drag
on the pad to record a take of your own, then press **bake take**; **smooth take** takes the tremor
out of it and bakes it again. CI launches the box, advances 90 frames, and stops.

[Open →](offline.html?file=assets/agent_transcripts/gesture_to_keyframes/metadata.edn)

### gesture_paint_replay

A gesture recorded on a pad and painted with a brush. `pad to paint` holds a pen
[gesture pad](visualizers.md#recording-a-gesture), made with `gesture(pen = true)`. Each sample
keeps the pointer's pressure, tilt and twist as well as its position and time. The pad holds a
wave, pressed hardest in the middle. Running the box bakes the take into x, y and pressure lanes
and paints them with a [brush of moving hairs](paint_gestures.md):
`canvas.gesture(x, y, pressureLane = pressure)` turns the lanes into a timed gesture, and the
stroke moves as fast as the hand did. Edit a lane and press **paint lanes**. **paint take**
paints the take itself, tilt included. Shift-drag on the pad, with a tablet pen for pressure and
tilt, to record your own, then press **bake take**. `what the pad drops` paints one take four
ways: position and time only, as a mouse records it; with the pen's pressure; with pressure and
tilt; and the same path at an even speed. CI executes both boxes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/gesture_paint_replay.png" capture="box" open-outputs="true" wait="6.0" embed=true hidden=true timeout="180" padding="12" name="gallery-gesture-paint-replay" alt="The pad to paint box with every panel open: three keyframe lanes for x (a rising line), y (one wave) and pressure (a single hump, hardest in the middle); the pen pad with its bake take, paint lanes, paint take and replay lanes buttons; and a cream sheet with one brown brush stroke along the wave, dark and heavy where it starts and fading as the pressure lifts" macro-file="../../dev_docs/agents/transcripts/gesture_paint_replay.yaml" capture-box="gpr_pad"}
// The transcript builds and runs both boxes; this is the pad box.
```

[Open →](offline.html?file=assets/agent_transcripts/gesture_paint_replay/metadata.edn)

### keyframer_worked_example

`KeyframeScope`, the thing that stops a look you spent twenty minutes
arriving at from existing only as the contents of a running process. Four pure-CPU boxes: *targets*
registers two uniform `Structure`s, captures them into a `Key`, edits it, invokes it to write the
state back, and reads the live structures to prove it landed, including the fact that `capture()`
reads a structure's *bindings* first and then its *set values*, so a property written by value
snapshots too. *Persist* shows that every
`saveKey` also appends to a `.versions` history, which values survive a saved key and how unsupported values are reported, and how `missingKey` lets a scope that has grown a parameter still load
an older file. *Updatecode* turns a captured look back
into pasteable Kotlin whose literals keep their *types*.

The fourth box is why a camera is stored as a `CameraPose` rather than a position: a
dual-quaternion `sclerp` is a screw motion, so it holds the subject at a constant 8.2462 units and
dead centre of frame for the whole move, while lerping the two positions cuts the corner and swings
27.2% closer at the midpoint.

![Left, a plan view: a blue quarter-circle sclerp path with equal-length sight lines to the subject, and an orange straight chord cutting across it. Right, distance to the subject over the move: flat blue at 8.2462, orange dipping to 6.0](assets/keyframer_examples/camera_screw.png)

Walkthrough: [Capturing & replaying live state](keyframer_examples.md).

[Open →](offline.html?file=assets/agent_transcripts/keyframer_worked_example/metadata.edn)

### keyframer_code_blend_modes

**Four ways to blend code.** Try `STEP`, `STATIC`, `RUNTIME` and `MIX` halfway between two
looks. Compare the resulting StackSL programs and what the blended `sourceBlock`
expressions return. For functions, see each halfway curve drawn over the original two. A fourth box asks for a
blend between Kotlin keys from different boxes and prints why the blend has to step. See
[One mode, every kind of code](keyframer_examples.md#one-mode-every-kind-of-code). Pure CPU.

[Open →](offline.html?file=assets/agent_transcripts/keyframer_code_blend_modes/metadata.edn)

### keyframe_code_blend

What to do when the two keyframes are *programs*. Two looks for one
StackSL patch differ in a warp scale, an offset and a tint vector and in nothing else, so the two
token streams align and those three numbers can be interpolated; change one word instead — `fbm` for
`noise` — and the alignment reports a divergence and the blend goes back to stepping, because a
program built from the left structure with the right numbers is neither keyframe at either end. The
second box is the claim worth checking: one program, expanded once, drawn five times with only a
push constant changing, with both ends compared pixel for pixel against the programs they are
supposed to be. The third is where a runtime blend cannot reach — a modifier chain and a random range
both want literals in those positions, so a RUNTIME request comes back as STATIC, one compile per
`t`. The last two do the same thing to a pair of `sourceBlock { }` expressions, and they are where
the generated text stops being text: the blended expression is compiled through K2 and invoked at
five values of `t`, each result printed beside an expectation computed independently in Kotlin. They
are two boxes rather than one because a `SourceBackedBlock` hydrates by evaluating its source on its
own box's engine, and asking that engine to evaluate while it is already mid-evaluation re-runs the
body that is running — 327 nested runs and 355 seconds, measured. Hydrating into an idle box, which
is what the split does, runs it once.

Walkthrough: [Blending two programs](keyframer_examples.md#blending-two-programs-not-just-two-numbers).

![a table headed stacksl, RUNTIME to RUNTIME, 3 moving of 3 paired sites, with columns site, left, right and at t=0.5: number 3.0 to 8.0 at 5.5, number 0.15 to 0.45 at 0.3, vector (1.0,0.55,0.2) to (0.2,0.5,1.0) at (0.6,0.525,0.6), and a collapsed runtime program row](assets/keyframer_examples/code_blend_plan.png)

[Open →](offline.html?file=assets/agent_transcripts/keyframe_code_blend/metadata.edn)

### ordered_group_keyframes

One look describes a whole ordered collection: each lane is a constant or a source-backed
function of the member index. This five-member example saves and restores a cooling rule,
changes an inherited property, blends outputs with staggered progress, and saves a midpoint.
A second rule comes from a different box, retaining its own context through the saved blend.
An invalid value at the final member leaves the previous rules intact. The example uses CPU
values and the real Kotlin compiler, so it needs no renderer or headset.

Walkthrough: [Ordered groups](keyframer_examples.md#ordered-groups-one-rule-for-a-whole-look).

[Open →](offline.html?file=assets/agent_transcripts/ordered_group_keyframes/metadata.edn)

### fn_rewrite_kotlin_boxes

The same hazard as the pair above, in the rewrite language, with the
two spellings side by side. A `@{...}` right-hand
side in an `Fn` rewrite spec is Kotlin, and it is compiled in a live box's engine — but which box?
`rewriteKotlin` answers "the one calling me", so calling it from a box body asks that engine to
evaluate while the body is still running, and the body runs again. Left alone that was 172 nested
entries and a stack overflow, so a second hydration is refused. `rewriteFn` answers "the one you name",
and the box it names here comes from the topology — `parents.lastOrNull()` — so the snippets compile
in whatever box this one is connected beneath, and dragging a different parent in moves them. The
third box is the wrong way, kept runnable: its body still runs twice, which is what the refusal
costs and why the second box is the one to copy.

[Open →](offline.html?file=assets/agent_transcripts/fn_rewrite_kotlin_boxes/metadata.edn)

### pattern_rewrite_worked_example

Six runnable boxes that each hold one
[user-authored rewrite rule](pattern_rewrite.md) and one `println` that could not compile without it.
`neg(x) → -x` is the shape of the whole mechanism. `twice(x) → x * 2` is the precedence guard, and the
reason it is called with `twice(3 + 4)`: a non-atomic capture has to be parenthesised, so the answer
is 14 and not 11. `f(x) → f(wrap(x))` with `where { !isCallTo(x, "wrap") }` is the termination idiom:
wrap once and stop, rather than run into the fixpoint cap. Then a variadic hole, and `unquote`, which
computes the replacement *at compile time* from the matched identifier's text. The seventh box is the
one that is never executed: it holds a rule and nothing else, and a child box wired beneath it
compiles against that rule by inheritance, a control for ambient scope, which only means anything
because the parent stayed un-run.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/pattern_rewrite_unquote.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="180" padding="12" name="gallery-pattern-rewrite-unquote" alt="The Procedural unquote box output: rev(hello) = olleh, a string built at compile time from the identifier's text" macro-file="../../dev_docs/agents/transcripts/pattern_rewrite_worked_example.yaml" capture-box="rw_unquote"}
// The transcript builds and runs all seven boxes; this is the procedural-unquote box.
```

[Open →](offline.html?file=assets/agent_transcripts/pattern_rewrite_worked_example/metadata.edn)

### rewrite_strategies_demo

Nine boxes on *where and when* a rewrite rule fires, and the only
transcript in the corpus whose boxes `check` their own answers rather than printing them. The
arithmetic is chosen so a number identifies a strategy: helpers multiply by 10, 100 and 1000 or add
1, 2 and 100, so `once` landing on 12 and the baseline landing on 30 are two different rewrite
decisions and not two different sums. Box 1 is the control arm (no `strategy` block, so the default
global fixpoint rewrites both sites) and every other box's number is a difference from it. `once`
and `subset` both reach 12 by different mechanisms; `topdown` and `bottomup` are exact mirrors on the
same input, 102 against 202; `choice("toY", "toX")` inverts declaration order to show
the strategy picks, not the source; `repeat(topdown, 2)` leaves the innermost `f` alone; and the last
box's `from { f(f(x)) }` eats two levels per step. The actual bound: each assertion proves this
strategy fired differently from the baseline, not that the rewriter is sound in general.

[Open →](offline.html?file=assets/agent_transcripts/rewrite_strategies_demo/metadata.edn)

### polytope_conway_demo

One very compact box for the
[Conway polytope algebra](polytope_examples.md). It marks two opposite cube faces with different
height attributes, selects exactly those faces, applies `kis` only there with the height deployed per
face, and sends the resulting polygonal faces to the on-canvas `threeLines(...)` viewer. Orbit it,
hover a face, and click one: a provenance card reports the output face id, the transform role, the
deployed height, the source elements it descends from, and the 3D hit position. The inspection output
below the view exercises the registered polytope value printers.

![A near-spherical solid built from 360 small translucent triangles, layered so the far side shows through the near side. The colours run right around the spectrum — magenta, purple, blue, teal, green, yellow, orange — and gather into twelve rounded patches, one for each pentagon of the original dodecahedron, with blended in-between colours along the original edges where a triangle straddles two pentagons. A readout underneath reports 182 vertices, 540 edges, 360 faces, twelve seed pentagons, and that 240 faces sit over one pentagon while 120 straddle two](assets/polytope_examples/hero.png)

[Open →](offline.html?file=assets/agent_transcripts/polytope_conway_demo/metadata.edn)

### polytope_conway_gallery

The same algebra as four small boxes, one question each.
*Expressions* is a Conway-notation contact sheet you retype: change one list and the whole grid
rebuilds, captions and all, read off the topology rather than the pictures. *Abstract dual* takes the
cube's coordinates away and shows the dual's `realization` as `null` and its `toFaceFLines()` and
`triangulate()` refusing with their real exception messages, before a realization policy is applied
and the same object gains eight FLines. *Parameter field* writes a scalar onto each of a
dodecahedron's faces, deploys a selective **and** non-uniform `kis`, and paints the deployed value
onto the pickable output faces. *Realization* jitters a Conway output, relaxes it, and leaves the
solver's own before/after diagnostics (edge-length deviation, planarity error, convergence and stop
reason) as its final value. Every box is pure CPU.
Walkthrough: [Polytopes: topology first, coordinates later](polytope_examples.md).

![A shaded spiked dodecahedron. The pyramids on the left-hand faces are short and coloured cyan, those on the right are long and coloured orange, with a smooth gradient across the middle; its caption reports kis deployed over 12 faces with the height resolved per face](assets/polytope_examples/parameter_field.png)

[Open →](offline.html?file=assets/agent_transcripts/polytope_conway_gallery/metadata.edn)

### polytope_canonical_gallery

One box with one parameter: a Conway prefix string, `"gD"` as
shipped. It evaluates the expression, canonicalizes it, and draws the two forms side by side (both
gauge-normalized first, so the only difference on screen is shape and not scale or orientation) then
leaves the solver's own diagnostics as text: tangency-radius spread and planarity before and after,
the stop reason and iteration count, and the combinatorial face orbits. Click a face and it reports
its degree, which orbit it belongs to of how many, and its plane's distance from the centre. Change
the string to `"kkC"` to watch the same box report a clean failure: `canonicalize()` does not reach
that one, and the box prints the reason rather than a picture that looks fine.

That failure, from the walkthrough: `kkC` as built, the same solid after `canonicalize()`, and what a
different solver makes of it.

![Three shaded solids in a row above a table. The left, kkC as built, is a compact spiky ball of triangles. The middle, canonicalize(), is not a solid at all — it has collapsed to a thin diagonal sliver a few pixels wide, essentially a line. The right, relaxWithCeres(), is a clean stellated form with deep triangular spikes. The table gives tangency radius spread 3.386e-01, 1.930e+00 and 5.104e-08, and minimum dihedral angle 0.955, 0.003 and 0.340; canonicalize() reports converged = false with reason max iterations](assets/polytope_examples/kkc_canonical.png)

[Open →](offline.html?file=assets/agent_transcripts/polytope_canonical_gallery/metadata.edn)

### polytope_holes_and_chains

Three boxes for faces with holes, and for chaining composite
operators. *A face with a hole, end to end* builds a cube with a window cut in one face and prints the
consequences: Euler characteristic counting elements against counting cells (a disk with one hole is
`1 - 1`, so a sphere with a window is 1), the manifold check failing with exactly the count of
one-sided window edges, and eight triangles cut from the windowed face where a solid square needs
two. It then runs four operations a holed face refuses (`dual`, `bevel`, `toOff`, and fan
triangulation) under `runCatching` and prints each real exception message, with the literal fallback
`DID NOT THROW` in case one of them ever stops. *The same plate, with the ring and without it* is the
counterfactual, rendered by `threeGrid(...)` with back-face culling on, which makes the picture a
winding test as well as a hole test: a mis-wound rim triangle would be *missing*. *Every
composite chains now* runs eight composite operators off one ambo (join, needle, zip, ortho, expand,
snub, meta, bevel) prints what it asked for beside what actually ran, and closes with a composite
still refusing a single realization policy.

![A table listing the windowed face's rings, its two Euler characteristics, the failed manifold check with four one-sided window edges, and four refused calls each with its exception message](assets/polytope_examples/face_with_a_hole.png)

[Open →](offline.html?file=assets/agent_transcripts/polytope_holes_and_chains/metadata.edn)

### ceres_free_variables

Two boxes on unknowns that are not vertex positions. *A plane per face*
canonicalizes a Conway solid by solving for a unit normal and an offset per face, and solves the same
problem twice (once with the residual written in Kotlin and differentiated on `ceres::Jet` through
the expression VM, once with the hand-written C++ opcode) then prints the largest disagreement
between the two answers and, as a self-check, that every solved normal is still unit, which no
residual ever asked for: the sphere manifold's own doing. *Unknowns that are not points* fits a centre
and a radius to four fixed points from a terrible start, and checks itself against the
tetrahedron circumsphere computed by Cramer's rule in the same box. Both need the native Ceres
wrapper, which is **not** committed, so as checked out, both boxes take the no-wrapper branch: they
print that it is missing, show a card naming `./gradlew buildCeresRedistributable`, and draw the
*unsolved* seed rather than failing. One caveat while reading that branch: an ABI-too-old wrapper
is swallowed by the same `runCatching`, so at the box's output it is indistinguishable from an
absent one.

[Open →](offline.html?file=assets/agent_transcripts/ceres_free_variables/metadata.edn)

### manifold_solids

Two boxes on [robust mesh Booleans](manifold.md), an optional native
dependency that needs no wrapper: Manifold ships a C ABI, so the whole
binding is Panama/FFM against `libmanifoldc`. *A part, and whether it is manufacturable* builds a
60×40×8 plate with four bored bosses, a properly rounded slot (a square `offset` by 4.5 with round
joins, then extruded) and an 0.8mm chamfer done as a Minkowski closing with an octahedron, then
prints the numbers that decide whether it could be cut: **15513.561 mm³**, genus **5**, and a
**2.767mm** wall between the slot and the nearest bore, measured with `minGap` rather than eyeballed.
It then checks Manifold against Field's own mesh family, which shares no code with it: `signedVolume`
agrees to `1.28e-05` and both say genus 5. The same box checks the trap that follows from
that: the *shaded* mesh has 9773 vertices against the plain one's 8740, split at every crease so each
face can carry its own normal, and `isWatertight()` is therefore **false** on that one.
Same geometry, different index topology; ask for `toTriMesh()` when you are measuring and
`toTriMesh(normals = true)` when you are drawing. *A Kotlin lambda as a level set* is the upcall: a
gyroid-thickened torus written as a function, marched by Manifold's own thread pool in 77 ms into a
solid that is **guaranteed** closed rather than merely usually closed, then sliced into 13 layers (79
contours) with each layer `offset` inward by half a nozzle width, so the orange lines are the path a
printer would actually walk. Both boxes need `brew install manifold`; without it the first draws the
same shape through Field's own `marchingCubes` and names the difference.

![A gyroid-thickened torus drawn as a pale wireframed surface, its rim rippling in and out where the gyroid cuts it, captioned 14869 verts, 29738 tris, chi=0 genus 1, watertight, volume 17750.1245, and "29738 triangles, genus 1, guaranteed closed"](assets/manifold/levelset.png)

[Open →](offline.html?file=assets/agent_transcripts/manifold_solids/metadata.edn)

### support_free_printing

**Print without supports.** Two boxes from [Printing without supports](manifold.md#printing-without-supports).
*A gyroid sheet, trimmed to an overhang angle* slices a gyroid sheet into 0.5 mm layers and trims
each layer so it steps out no further past the layer below than an overhang angle allows, drawing
the sheet as designed beside the trimmed stack in 3D. Drag the slider to change the angle; the box
prints the measured worst overhang and how many layers exceed the limit (none). *One spiral
toolpath through a flaring vase* trims a twisted star vase the same way and threads every trimmed
layer into one continuous spiral. Both need Manifold (`brew install manifold`).

![Two blocks of stacked layer contours in 3D: the gyroid sheet as designed in pale blue, and the trimmed sheet in orange](assets/manifold/support_free_gyroid.png)

[Open →](offline.html?file=assets/agent_transcripts/support_free_printing/metadata.edn)

### solidcraft_intro

**One design, two evaluations.** The box from [SolidCraft: edit the design, then see the part](solidcraft.md)
opens a bundled feature-tree design, changes `width` from 40 to 50 mm, and draws the resulting
parts side by side. A fixed 20 mm circular cut is through the first extrusion and blind in the
second; the box also prints B-rep volumes and STEP/STL export sizes. This uses the optional
SolidCraft Rust bridge (`./gradlew buildSolidCraftNative`). Without it, the box gives that command
instead of failing.

![The SolidCraft starting point showing the 40 mm through-cut part beside the 50 mm blind-cut part almost front-on](assets/solidcraft/compare-near-front.png)

[Open →](offline.html?file=assets/agent_transcripts/solidcraft_intro/metadata.edn)

### springrep_intro

**Exact solids with nothing to install.** Two boxes from [Exact solids with springrep](springrep.md)
build B-rep parts with springrep, an MIT Rust kernel Field runs on GraalWasm. The first is
springrep's own bracket: it prints volume **18276.001643 mm³** and area **6452.128187 mm²** and
writes an 8-face STEP file to `~/Downloads/bracket.step`. The second cuts two bores and a slot from
a block, rounds the bores' top rims, and draws the tessellated part.

![A grey block with two round holes whose top rims are rounded and a slot across its middle](assets/springrep/block.png)

[Open →](offline.html?file=assets/agent_transcripts/springrep_intro/metadata.edn)

### chamfer_everything

**Chamfer one edge, then all of them.** The boxes from [Chamfer every edge](solidcraft.md#chamfer-every-edge)
read every edge of a part off its SolidCraft mesh with `mesh().edges()` and chamfer them. On a drilled
3 × 3 plate of bosses, one chamfer of all 138 edges fails where an outside and an inside edge meet,
and outside-then-inside as two chamfers builds. A ladder of eleven parts, from a block to a 4 × 4
plate with 204 edges, times one chamfer, two, and one fillet of every edge. This uses the optional
SolidCraft Rust bridge (`./gradlew buildSolidCraftNative`). Without it, each box gives that command
instead of failing.

![The chamfer ladder: a table of eleven parts with their edge counts and the times for one chamfer, two chamfers and one fillet of every edge, above a grid of the chamfered parts](assets/solidcraft/chamfer-ladder.png)

[Open →](offline.html?file=assets/agent_transcripts/chamfer_everything/metadata.edn)

### fillet_everything

**Fillet every edge, and check it.** The boxes from [Fillet every edge](solidcraft.md#fillet-every-edge)
round all twelve edges of a block at three radii and compare each volume with the closed form for a
rounded block, fillet the drilled plate of bosses that one chamfer cannot take, and then find how
round each of eleven parts can go by asking for a radius too large and reading SolidCraft's refusal.
At its largest radius the pyramid becomes a ball. This uses the optional SolidCraft Rust bridge
(`./gradlew buildSolidCraftNative`). Without it, each box gives that command instead of failing.

![The fillet ladder: a table of eleven parts with the time for a 1 mm fillet of every edge, the largest radius each takes and how long that took to find, above a grid of the parts at that radius, the pyramid rounded into a ball](assets/solidcraft/fillet-ladder.png)

[Open →](offline.html?file=assets/agent_transcripts/fillet_everything/metadata.edn)

### ai4_paint_studio

A studio where AI4 paints. The one box puts a canvas from the [paint simulator](paint_canvas.md) on
an easel and gives the chat agent twenty tools to paint on it: strokes, dabs, whole regions worked
the way a painter blocks in, glazes, pencil lines, hatching, stippling, drying time, a fresh canvas
or sheet of paper, a painting knife, a rag, spatter, watercolour and ink washes, drops and a tilted
board, brushes kept by name between requests, and *hang*, which keeps a
finished painting in the document's gallery. The canvas and the kept tools belong to the
conversation, so rewinding the chat to a request brings back the canvas, and every kept brush as
dirty as it was, from before it. Open the
box's AI panel and ask for a painting; [AI4 paints](ai4_painting.md) shows three made this way. A
second box, Scribbler, adds a `scribble` tool with `aiTool { }`; [Experimenting with
AI4](ai4_experiments.md) shows a painting made with it. It needs the paint library
(`./gradlew buildPaintNative`) and an AI provider.

![three paintings of one harbour made in the studio by AI4: at dusk, at night, and in a storm](assets/ai4_painting/three.jpg)

[Open →](offline.html?file=assets/agent_transcripts/ai4_paint_studio/metadata.edn)

### stacksl_evolve_studio

A StackSL search toward a picture that the AI chat steers. The one box holds the search and gives
the chat agent tools to run generations, look at the best programs, propose programs of its own,
ask the fast model for a round of edits, take a gradient step on a program's numbers, and change the
metric and population. The population belongs to the conversation: rewinding the chat to a request
puts the search back as it was before it, and the agent can breed the current population with one
from a branch it left. Opening the document shows only the target; the search starts when you ask
for it. Open the box's AI panel and ask, for instance, "evolve toward the target, and bring in the
watchmaker when it stalls". [Evolving a Shader](stacksl_evolve.md#steering-it-from-the-ai-chat)
describes it. It needs an AI provider.

![rows of targets and the best programs found for them: the plain search draws noise and stripes, the search with the watchmaker draws each target](assets/stacksl_evolve/watchmaker-original.png)

[Open →](offline.html?file=assets/agent_transcripts/stacksl_evolve_studio/metadata.edn)

### addressable_paint_strokes

**A painting whose strokes stay editable.** [Strokes kept as data](paint_canvas.md#strokes-kept-as-data)
as four boxes. *A creature, stroke by stroke* paints a small green creature as 24 addressed strokes
in groups and prints the list an agent reads. *Edited by address* recolours the leaves, bends the
smile into a frown and moves the pink smudge to the other cheek with one JSON batch, shows the
before and after, and prints how many pixels changed. *A pinned note, acted on* pins "more moss on
this side" and answers it through the strokes under it. *Swayed, one key per frame* paints four
frames from the same records with the leaves and legs moved. After
[Klad](https://github.com/klad-app/klad). Needs the optional paint library
(`./gradlew buildPaintNative`).

[Open →](offline.html?file=assets/agent_transcripts/addressable_paint_strokes/metadata.edn)

### paint_canvas

Three boxes that paint and draw [FLines with simulated paint and pencil](paint_canvas.md). *A
canvas, a brush, three strokes* loads a filbert twice and then drags it through a three-pass zigzag
without reloading, so you can see the brush run dry. *Strokes along a flow field* paints 260 short
strokes that follow a field of directions. It reloads the brush before each one with `wipe = 0.4`,
so some of the last colour stays in the bristles and neighbouring strokes blend. *Pencil, hatching
and chalk* sketches a vase in 2B, hatches its shadow side in 4B and rules a chalk line under it, on a
20 cm sheet so the pencil reads at screen size. All three need the optional paint library
(`./gradlew buildPaintNative`). Without it they say where they looked and stop.

![a few hundred curved brushstrokes sweeping in swirling currents, warm colours at the top shading to cool blues and violets at the bottom](assets/paint_canvas/flow.png)

[Open →](offline.html?file=assets/agent_transcripts/paint_canvas/metadata.edn)

### paint_blow_fingers

Two boxes that push wet paint [with air](paint_canvas.md#blowing-paint). *Blow a straw across wet
paint* blows along a curve through a thick blue film, clearing a track with tendrils and rims. *One
puff, three viscosity contrasts* blows at three points, from compact fingers to long branching ones,
and reports how far each spreads. Each box shows the canvas and reports the paint moved; the wet
paint is the same before and after. Both need the optional paint library
(`./gradlew buildPaintNative`).

[Open →](offline.html?file=assets/agent_transcripts/paint_blow_fingers/metadata.edn)

### paint_fold_press

Three boxes that move wet paint [without a brush](paint_canvas.md#folding-pressing-and-rubbing).
*Fold the canvas and open it* lays three thick strokes on the left half, folds the canvas down the
middle and opens it: a Rorschach print whose two halves carry opposite ridges where the film split.
*Press a plate and peel it off* lifts paint from a wet passage in a ridged disc. *Rub a thumb through
wet paint* drags three stripes sideways so their colours smear together. Each box shows the canvas
before and after and reports the paint moved. All three need the optional paint library
(`./gradlew buildPaintNative`).

[Open →](offline.html?file=assets/agent_transcripts/paint_fold_press/metadata.edn)

### photo_to_solid_chain

A photograph becomes a printable solid, as four pure-compute boxes — the loadable version of
[A Photograph, Closed and Mounted](chain_photo_to_solid.md). Four families that do not import one
another: Depth Anything V2 Small over ONNX predicts monocular depth from one committed still (a
Vision Pro passthrough frame of a living room, no depth camera and no network — the weights are
cached under `~/.afield/onnx`), the imaging family normalises and smooths it, `Img.toReliefMesh`
closes it into a watertight plaque, and Manifold does the Boolean. *Depth* prints the model's own raw
window, which moves with resolution and is therefore read off the run rather than remembered, and
shows why the solid comes out concave: the side walls and near floor are close, the far wall is not,
so the room arrives as a basin. *Plaque* closes the sheet into a solid
(`toHeightfieldMesh` returns a disc, `χ = 1` with one boundary loop, and `toSolid` refuses an open
sheet) and prints `watertight=true manifold=true chi=2`, `boundary loops=0`, and a volume that
Manifold and Field's own divergence-theorem sum agree on to the last digit despite sharing no code.
*Boolean* checks inclusion–exclusion, `vol(A ∪ B) + vol(A ∩ B) = vol(A) + vol(B)`, rather than
checking that the union got bigger, and shows the frame's genus going 1 → 0 as the plaque plugs its
window. *Levelset* marches the same depth field as an independent second construction of the same
solid — the two agree to about one marching cell. Every picture is `TriMesh.renderPng`
— a CPU rasteriser, AWT-free through `PngEncoder` — so there is no Window and no Renderer.

![Three renders of the same pale wireframed relief plaque on a dark background: from above, where the room reads as a shallow basin with a raised near edge and raised side walls; from three-quarters, where the flat base slab shows under the relief; and edge-on along the rim, where the slab and the vertical skirt joining it to the surface are clearest](assets/chain_photo_to_solid/plaque.png)

- Constructing the depth map and solid:
  [`PhotoToSolidChain`](reference/examples.md#phototosolidchain-kt-phototosolidchain) —
  [`depthMapOf`](reference/examples.md#phototosolidchain-kt--phototosolidchain--depthmapof),
  [`marchedPlaque`](reference/examples.md#phototosolidchain-kt--phototosolidchain--marchedplaque),
  [`mount`](reference/examples.md#phototosolidchain-kt--phototosolidchain--mount).

[Open →](offline.html?file=assets/agent_transcripts/photo_to_solid_chain/metadata.edn)

### solidsl_notation

Two boxes on [`afield.lang.solidsl`](solid_notation.md), the notation in which a
solid is a *value* rather than a `(Vec3) -> Float`. *A part, and what the notation knows before it
meshes* interrogates a bored plate with a blended boss before anything is built: **17 nodes**,
symbolic bounds, and exactly one subtree with no exact CSG form: the `SmoothUnion`, because "a
smooth blend's fillet surface lies on neither operand, so no union, intersection or difference of the
two can produce it". Then it builds the hybrid, and reports **1 subtree marched, the
rest exact**, the blend at `edgeLength 0.02163` and the plate and its four bores never sampled at
all: 29,632 triangles, watertight, volume **2.840885**, genus **4**, one for each bore. *The same
value, lowered to GLSL* needs neither Manifold nor a GPU: it emits `float sdSolid(vec3 p)` by walking
the tree, then shows what a notation buys that a closure cannot. Difference forty extra bores into
the scene, most of them nowhere near the part, and symbolic bounds alone cut **88 nodes to 28 and 654
GLSL statements to 294**: nothing sampled, nothing built. The last two lines want reading
together: set the blend radius to zero and the simplifier reports `path level set -> exact`,
because a blend of radius zero *is* a union, and a union has an exact form where a blend never will.
Ask the *unsimplified* tree and it still refuses (the rewrite is what removes the refusal), so the
box prints both; read apart, that pair of lines looks like a contradiction.

![Two panels of the same part: a rectangular plate with four corner holes and a domed boss blended into its centre. The left panel, the hybrid build, draws the plate as a handful of large flat triangles with long diagonals and the bores as clean swept strips, while only the central boss carries a fine mesh. The right panel, fully marched, is uniformly finely triangulated everywhere including the flat faces](assets/solid_notation/hybrid.png)

[Open →](offline.html?file=assets/agent_transcripts/solidsl_notation/metadata.edn)

### solidsl_faces

**A solid that can name its faces, and a lamp put together by them.** From [Every face has a
name](solid_notation.md#every-face-has-a-name) and [Parts that fit together](solid_notation.md#parts-that-fit-together).
*Click a face* is a drilled plate with a post. Click any face and the panel says which piece of the expression made it and
which numbers shape it, and a flower moves to where you clicked; drag the sliders and it stays on that face. *A lamp to pull
about* is five parts joined by eight mates such as `lower["-y"] touches turret["+y"]`. Drag the yellow handle on the shade
and the arms and the turret follow.

![A drilled plate with a post, each face its own colour, and a flower drawn round the post's wall](assets/solid_notation/faces_click.png)

[Open →](offline.html?file=assets/agent_transcripts/solidsl_faces/metadata.edn)

### solidsl_gallery

The three boxes from the end of [SolidSL](solid_notation.md#open-this). *One shape, two evaluations*
puts one part through both lowerings and shows the meshes side by side; *the same source as a GLSL
raymarcher* prints the emitted shader and what the simplifier drops; *refusals, and the hybrid build*
lists every refusal with its reason. Two more draw the fold fractals: the Koch snowflake, and a
slice through the Menger sponge and the Sierpinski tetrahedron. The last,
[*how far a ray may step*](solid_notation.md#how-far-a-ray-may-step), colours each pixel by the steps its ray took and
marks the rays that pass a surface when the steps are too long. The first and third fall back to the field lowering when
Manifold is not installed, and say so.

[Open →](offline.html?file=assets/agent_transcripts/solidsl_gallery/metadata.edn)

### mesh_repair_demo

The two boxes from [Geometry from disk](geometry_from_disk.md#open-this-to-see-it). One punches
holes in a sphere and shows the diagnosis card; the other repairs it, prints what was done, and cuts
the result. Both build their mesh in the box, so they need no files and no network.

[Open →](offline.html?file=assets/agent_transcripts/mesh_repair_demo/metadata.edn)

### geodesic_carving

**Carving toolpaths from distance along a surface.** The three boxes from
[Distance along the surface, and carving toolpaths](mesh_examples.md#distance-along-the-surface-and-carving-toolpaths):
heat-method geodesic distance against straight-line distance on a folded sheet, iso-geodesic rings
on a relief joined into one spiral toolpath, and roughing passes around a modelled part. Pure CPU;
every mesh is built in the box.

[Open →](offline.html?file=assets/agent_transcripts/geodesic_carving/metadata.edn)

### sorting_networks

The four examples from [Sorting networks](sorting_networks_examples.md), one box each: a bubble
network drawn beside an odd-even merge, how fast each removes disorder from random inputs, one
`SortingNetwork.anneal` run searching for a smaller network, and annealing across three starting
networks, three temperature schedules and three seeds. The two annealing boxes take about a minute each.

![two wire diagrams stacked in tinted panels, ten horizontal wires each, comparators drawn as coloured vertical bars with a dot at either end. The blue upper panel's comparators fill its whole width and form a long descending staircase of nested triangles. The orange lower panel's comparators are packed into a little over half the width, in tight columns of near-full-height bars, and the rest of its panel is empty](assets/sorting_networks_examples/topology_compare.png)

[Open →](offline.html?file=assets/agent_transcripts/sorting_networks/metadata.edn)

### rectsl_glsl_sdf

Two boxes that print. [RectSL](rectsl_cheatsheet.md) scenes lower to a single
`float scene(vec2, float)` GLSL function, and `emitSdf` is a string builder over the compiled
program, with no shaderc, no window and no renderer, so these are the cheapest possible check that the
emitter still compiles against the language. The first box lowers a two-track scene and prints the
whole emitted shader, with the counts that make the staging visible: rects unioned, curve functions
emitted, and any fidelity caveats. The second is the constant-folding demonstration: nine copies made
with `array` whose per-copy offsets are constant in time fold to literals rather than nine more
functions, because the stack VM ran once at compile time and `array`, `grid`, selections and the
`{{ }}` escapes are all spent before the GLSL exists. To see the same thing drawn and moving, replay
`rectsl_sdf_live` below.

[Open →](offline.html?file=assets/agent_transcripts/rectsl_glsl_sdf/metadata.edn)

### rectsl_inverse_animation

Two boxes on the *third* track backend. A RectSL track already knew how
to evaluate itself and how to spell itself as GLSL; `toFn` lowers it to an `Fn` instead, which makes it
differentiable, so a track can be solved rather than authored. The first box prints the symbolic IR with
its unknowns still in it, `ADD(MUL(linear[0.0=0.0 4.0=4.0], ?gain=1.0), ?bias=0.0)`, and is the
clearest look at what `free-param` actually puts in the tree. The second states three waypoints a rect
should pass through, fits the parameters against them on the exact gradient, and rasterises the answer as
three stacked bands: the target, a seed missing every waypoint by 7.72, and the solved arc threading all
three at 4.7e-15. Move a waypoint and re-run to watch it re-solve; move one somewhere
`amp·trig(rate·t + phase) + centre` cannot reach and the caption reports the miss instead.

![Three stacked bands. The top, "TARGET 3 WAYPOINTS", shows three empty white squares. The middle, "SEED worst miss 7.72", has one orange rect smeared across the centre, hitting none of them. The bottom, "FITTED worst miss 4.7e-15", is a mint arc of rect samples threading exactly through all three](assets/rectsl/inverse-animation-fit-box.png)

[Open →](offline.html?file=assets/agent_transcripts/rectsl_inverse_animation/metadata.edn)

### rectsl_heading_fit

The same backend, over headings. `->face-travel` builds a `HeadingTrack`,
which is `atan2` of a central finite difference, and covers 116 of the gallery corpus's 2754 tracks.
The first box makes the lowering checkable: one figure-of-eight trajectory
drawn three times, with the sampler's own rotation on top, the lowered `Fn`'s beneath it, and
`atan(dy/dx)` with the quadrant thrown away at the bottom. Bands one and two are the same picture (0
differing pixels, measured) and in band three half the darts point backwards. Each dart wears a
nose pip for a reason: a bare rect is symmetric under a half turn, so the one glyph that has to show
a half turn could not. The second box turns the arrow round and solves *through* the `atan2`, asking how
steep a climb makes the dart point at 45 degrees, descending the exact gradient from 0.15 to
1.0000000000000244 with the residual falling 0.637 to 4.7e-15. It also prints the θ-slot map: a
heading reads each position track twelve times, so one named parameter occupies 36 slots and the
fitter has to move all of them as one variable.

[Open →](offline.html?file=assets/agent_transcripts/rectsl_heading_fit/metadata.edn)

### sound_path_map

The two boxes behind [How to make sound in Field](sound_paths.md). *The map* prints every
declared way Field has of making, carrying out and bringing in sound straight from
`SoundPathMap.PATHS`, ending with how many meet the one `render` signature and which ones no page
mentions. *One buffer, three paths* plays a two-second `bd ~ sd ~, hh*8` from real Dirt-Samples
one-shots, then the same buffer through `ChamberlinLowpass` and through a Faust `fi.lowpass(1, 900)`,
and prints the centroids (2856, 652 and 783 Hz), the two filters' similarity (0.9899) and the
worst disagreement between a plain gain run through both paths, which is 0. It needs `./gradlew fetchDocsDirtSamples` once and says so if
you skip it.

[Open →](offline.html?file=assets/agent_transcripts/sound_path_map/metadata.edn)

### faust_voice

Five boxes around [Faust](faust.md), whose compiler Field ships as WebAssembly, so
nothing is installed to run any of them. *Faust voice* is the one to click: a `#faust` region returned as
the box's last expression, which keeps the box lit while it plays and takes the sound down when you stop
it. The three sliders that appear are not written anywhere in the box: they are the program's own
`hslider` declarations, and because they arrive as an ordinary Field control group they are also what a
tablet gets. *Block diagram* is Faust's own SVG of the signal flow, out of the embedded compiler rather
than `faust -svg`. *Waveform* renders the identical program offline and plots it, which is both a cache
hit and the reason a Faust figure can mean something in a build with no sound card. *The interface it declares*
prints what makes the first box's controls possible: ranges, steps, `[unit:Hz]`, `[scale:log]`, and the
byte `index` in WebAssembly memory that makes a slider a float store rather than a message, listed
alphabetically, because that is how Faust orders them and not how they were written. *An error, on the
line* is broken here: `#` is not a comment in Faust, so the `#faust` marker is stripped before
compiling and its lines are added back before the marker is placed; get that arithmetic wrong and every
diagnostic lands a row or two off, looking like a compiler bug. Only the middle three boxes are replayed
here; the voice wants an audio device and the last one is meant to fail.

![the box's controls channel: three sliders, CUTOFF (HZ) at 1200, FREQ (HZ) at 220.0 and GAIN at 0.200](assets/faust/lowpass_controls.png)

[Open →](offline.html?file=assets/agent_transcripts/faust_voice/metadata.edn)

### fm1_simulator

Four boxes around the [FM-1 simulator](fm1.md), compiled from the M-VAVE pocket synth's open
firmware and played by Field's audio engine. Launch *FM-1, playing* to hear a factory project and
use its front panel. *A pattern on track 2* plays a Field pattern over the project while a signal
turns the 303's filter. The other two run offline: *Offline, four projects* prints each project's
level as a row of bars, and *The screen* shows the FM-1's display. The two live boxes need an audio
device.

[Open →](offline.html?file=assets/agent_transcripts/fm1_simulator/metadata.edn)

### popup_prior_inspect

Asks Field what ranking prior the completion popup currently has for a
receiver type, by calling the object the completion server itself calls, `afield.runtime.completion.CommonMemberPrior`,
rather than describing it. Tabulates the type's `@CommonMembers` list in declared order with the score
each position earns. Change one string to ask about your own class, and replay it when a member you
expect near the top of `ctrl-space` is not there. It answers one of the two questions that place a row:
the other is which *section* it lands in, which lives behind an `internal` object and so belongs to
`FIELD_RANK_DUMP` instead. Both are explained on
[How completions are ranked](completion_ranking.md).

![A Field box output panel labelled main. A heading reads: @CommonMembers on afield.geometry.path.FLine — 8 members, first scores 40, less 2 per position. Below it a three-column table headed position, member, prior score, with eight rows: 1 moveTo 40, 2 lineTo 38, 3 cubicTo 36, 4 close 34, 5 here 32, 6 rot 30, 7 scale 28, 8 copy 26.](assets/popup-decides-prior-table.png)

[Open →](offline.html?file=assets/agent_transcripts/popup_prior_inspect/metadata.edn)

### faust_polyphony

Six boxes in which [Faust](faust.md) stops being a drone with knobs and becomes an
instrument that a [pattern](sound.md) plays: eight instances of one compiled program, allocated to
notes. *Faust instrument* is the one to click: `faustPoly(…, voices = 8)` played by
`inst.play(pat("[c4,ef4,g4] …"), automate = mapOf("cutoff" to pat("900 2600 1400 5200").nums()))`,
so the chords are one pattern and the filter is another and both are scheduled in frames. Only
`cutoff` appears as a slider; `freq`, `gate` and `gain` are absent because the notes write them, and
they are found by *label* because Faust lists controls alphabetically and index 0 in that program is
`cutoff`. *Offline, with a plot* is the same path with no audio device: 16 notes over 2.25s, 8
cutoff steps, 0 steals, peak 0.317. *Three notes at once* is the box to read twice, because counting
attacks cannot tell polyphony from a voice stealing itself, so it counts spectral peaks in 100–230
Hz, a band that can hold nothing but fundamentals, and gets **three** at four voices (130.0, 166.2,
196.5 Hz against a notated 130.81, 164.81, 196.00) against **one** at a single voice, which also
reports two steals. *Onsets, in samples* puts every notated event's frame beside the frame the audio
actually attacks on, but it leads with the measurement that has no threshold in it at all: the
render is exactly `0f` between notes, so the first non-zero sample of a note is an exact fact, and
it **is** the notated frame for 13 of 13 checkable notes, worst 0. The scheduler is sample-exact;
the detector's own numbers (14 of 14 found, median 1 frame, jitter ±6, worst 7, against up to 110 if
the writes were quantised to the 128-frame block that twelve of the fourteen onsets fall inside) are
printed underneath and labelled as the detector's. It checks `faustSilentGaps` first, because an
onset detector pointed at a continuous tone always finds something. *What it refuses* is a program
with no `gate`, and the message it gets instead of silence. *When it runs out of voices* is the one
knob here you can hear: four notes on two voices, rendered at `stealReleaseFrames = 1` and at
`1440`, printing **4.23×** and **0.11×** for the normalised waveform step across the steal, with
both WAVs playable and the line to edit marked. Five of the six are replayed here; the instrument
wants an audio device.

![the controls channel: a FILTER/BYPASS checkbox, a FILTER/CUTOFF (HZ) slider at 1800 drawn well past the middle because its scale is logarithmic, a FREQ (HZ) slider at 220.00 and a GATE button labelled HOLD](assets/faust/declared_controls.png)

[Open →](offline.html?file=assets/agent_transcripts/faust_polyphony/metadata.edn)

### agent_eval_corpus

**The eval corpus Field's own agent is measured on.** `AgentEvalCorpus` turns the boxes in this corpus
into tasks for the in-Field agent: a box the transcript ran whole, that prints or displays, and that
needs no renderer, audio, files or clock becomes a goal (its name, its parents, its own leading comment,
the text its output must include), a setup (its ancestors), a solution (its real code) and checks (the
output it gave twice in a row). Two boxes: *What was mined* prints how many tasks came from how many
transcripts and tabulates them by kind and split beside the reasons the other boxes were dropped; *One
task* prints a held-out task's goal and checks as the agent receives them. The method and the live
before/after are in `dev_docs/ai/IN_FIELD_AGENT_HARNESS.md` ("Mined corpus").

[Open →](offline.html?file=assets/agent_transcripts/agent_eval_corpus/metadata.edn)

### alife_script

**Giving one agent a program.** `afield.simulation.agents`' `alife_script.kt` adds a per-agent behaviour layer to ALife:
the nine `alife_*.kt` files already there advance a whole population with one `step(params)` call, and
this lets an *individual* agent sequence behaviours, wait on simulation time, hold named phases, run
bounded concurrent sub-behaviours, and compose steering drives from whichever of them are active right
now. Three pure-CPU boxes: one agent whose entire program is "orbit that point", then six sites and
twenty-four agents showing a division of labour that one global rule does not buy, then phases —
flock, scatter, flock, scatter. The clock is a fixed step and the world is seeded, so the same document
run twice is the same run, including across JVMs. `dev_docs/ALIFE.md` is the write-up.

[Open →](offline.html?file=assets/agent_transcripts/alife_script/metadata.edn)

### alife_walls

**A world with walls.** A `ScriptWorld` can hold obstacles: the collision that stops an agent
crossing one is **swept** rather than discrete, and `route()` plans a way round rather than pressing
into it. Three boxes: one barrier and three answers to hitting it (`SLIDE`, `BOUNCE` with
restitution, `STOP`, with the contact counts and end positions printed), routed seek against direct
seek on a maze, and following a wall while climbing a light. Swept collision is the part worth reading
for — a discrete test lets a fast agent step straight through a thin wall between two frames, and that
failure looks like an agent ignoring geometry rather than like a timestep problem.

[Open →](offline.html?file=assets/agent_transcripts/alife_walls/metadata.edn)

### chart_clip

**A figure that does not fit inside itself.** Four boxes: the corner plot as it looks now, the same
figure with `clip = false`, a long note wrapping and not wrapping, and the numbers behind both read
off the drawn geometry. Run box 2 and the plot becomes a stamp in one corner of an empty rectangle. The switch is a
single word and it is that destructive because a panel fits the geometry's *own* bounds: anything
outside the declared frame is not cropped, it shrinks everything else.

![Two charts of an area, a line and points over x 8 to 32 and y 0 to 20. With clip = false the marks run far past the axes and the whole figure shrinks to fit them, the plot a small rectangle in the middle. With clip = true every mark stops at the plot rectangle and the figure fills its frame](assets/chart_gallery/chart-clip-pair.png)

[Open →](offline.html?file=assets/agent_transcripts/chart_clip/metadata.edn)

### gp_instruments

**Tuning by Gaussian process**, in three boxes. A `GpOptimizer` finds the three dials of a curve
that match a hidden target in thirty tries, and charts the best misfit after each one. A
`GpPreference` shows two rosettes and two buttons, learns from each "A or B?" click, and proposes
the next pair. The third box answers the same questions for a judge whose ideal rosette is known,
and draws the model's favourite after every six answers, then the ideal past a dividing line, in its own colour, with a chart of what the model believes about hue. See
[Tuning by Gaussian process](gaussian_process_optimization.md).

[Open →](offline.html?file=assets/agent_transcripts/gp_instruments/metadata.edn)

### browse_embeds

**Looking inside values with `tree`, `column` and `logs`**, one box each. A map of mixed values in
`tree(...)` — a data class, an array, a 5000-item list that arrives 200 rows at a time, object keys and a
loop marked ↺ rather than opened forever — the same value in `column(...)`, a launched box whose list
grows while you watch, and `logs(...)` filtered to one channel. See
[Visualizers](visualizers.md).

[Open →](offline.html?file=assets/agent_transcripts/browse_embeds/metadata.edn)

### gp_drawing

**Drawing with Gaussian processes**, in three boxes to play with. A closed loop through six pins,
whose mean and draws all close without a seam; drag a pin's control and it redraws. Four 1-D
measurements with sliders for the length scale and for how noisy one of them is. A field over the
plane: its mean, two whole-field draws and its standard deviation. See
[Drawing with Gaussian processes](gaussian_processes.md).

![An orange closed loop through six white pins, with six blue closed draws that pinch in at every pin and bulge apart between them; the seam at the rightmost pin is as smooth as anywhere else](assets/gaussian_processes/loop.png)

[Open →](offline.html?file=assets/agent_transcripts/gp_drawing/metadata.edn)

### gp_uncertainty

**Uncertainty on a Gaussian process**, in three boxes with a slider each. Add measurements and watch
the function's band collapse where they land while the measurement band stays as wide as the noise.
Calibrate a split conformal interval around the GP and read its coverage on fresh test points as
you move alpha. Raise the penalty for a shortfall and the best reserve moves away from the one a
single fit would choose. See
[Drawing with Gaussian processes](gaussian_processes.md#two-kinds-of-uncertainty-calibration-and-decisions).

![Two panels of noisy dots along a wave with a gap in the middle; with more dots the blue function band collapses where they are and stays open in the gap, while the wider orange measurement band keeps its width](assets/gaussian_processes/aleatoric_epistemic.png)

[Open →](offline.html?file=assets/agent_transcripts/gp_uncertainty/metadata.edn)

### chart_primitive

**`Chart` — the FLine plot primitive**, in four boxes, one per thing the primitive is for: a chart in
one call, a DataFrame charting its own columns, marks that hover and click because they set `onClick`
and `hoverColor` rather than because anyone configured them, and `Chart.expect` — a claim drawn as a
band with the data that breaks it recoloured and counted, which is the plot counterpart of
`Table.expect`. Everything lowers to `List<FLine>` and goes out through `Box.lines`' own renderer, so
the axes, the tick labels and the legend are glyph outlines and SVG rather than a raster or a
third-party JS chart.

![A residual curve that converges but spikes twice above the expectation band; the bound is ruled at 1e-6, four points are red, and the footnote reads 4 points outside expectation](assets/chart_gallery/chart-expect-a-claim-you-can-watch-fail.png)

[Open →](offline.html?file=assets/agent_transcripts/chart_primitive/metadata.edn)

### completion_rank_at_scale

**Completion ranking at corpus scale**, over the checked-in recording of 578 carets — no GPU, no
window, no sidecar. Three boxes: the corpus itself with its payload distribution, the *real*
`KotlinSourceIndex.getCompletionCategoryForSymbol` called with the real recorded `declaredIn`, and
the whole decision re-scored through the shipped
weights. The third box shells out to `tools/rank_weight_lab.py`.
`dev_docs/completion_rank_at_scale.md` is the written-up version, with the sweep and the falsification
behind it.

[Open →](offline.html?file=assets/agent_transcripts/completion_rank_at_scale/metadata.edn)

### keyframe_key_discovery

**Whether the keyframe browser can show you your own keys.** Three boxes, no GPU and no window — a
`KeyframeScope` needs neither, and each box writes its key directory into a fresh temp dir so nothing
lands in the document. Six keys named `a b c d d2 d3`, the shapes a real session actually produced,
browsed twice in one box: the top panel uses the last pattern that session tried and finds two of the
six, and says so, with a button that widens it in one click. Then junk against damage — the two
are not the same and the browser has to tell them apart — and a saved slot that applies to nowhere.

![The keyframe collection browser in a box's keyframes output: a header naming the glow-looks folder and the note of the last save, counters for 4 keys, 4 versions, 3 slots and 0 selected, the four keys hot, mid, soft and wide as buttons, the Apply, Copy updateCode, Code blend, Clear and Reload buttons, and one row per slot, glow@falloff, glow@intensity and glow@radius, each a float held by 4 of 4 keys with a tick for every key's value along its range and the spread at the right](assets/keyframer_examples/browser.png)

[Open →](offline.html?file=assets/agent_transcripts/keyframe_key_discovery/metadata.edn)

### logging_layer

**Channels, sinks, and the three different rules that select on a channel.** Six boxes, one per thing
on the logging page, and every one reads the objects a running Field is using: `LogDispatcher`'s live sink list, `ConsoleMute`'s actual mute set, `LogStream`'s
actual subscription filter. The reason to run these rather than read them is box 3 —
`ConsoleMute.isMuted` compares the **whole** channel string, the pinned console splits on commas and
compares a tag, and `LogStream`'s filter takes any case-insensitive substring, so one word selects
three different sets of lines, and box 3 shows all three with a real subscriber.

![A Field box output panel labelled main, holding a two-column table titled 'a LogStream filter of (kotlin) against three channels', headed channel emitted and pushed to the subscriber. Three rows: info,kotlin is true; info,kotlinjs is false; info,graphics is false. A footnote records that one of the three lines matched.](assets/logging/filter-matches-tags.png)

[Open →](offline.html?file=assets/agent_transcripts/logging_layer/metadata.edn)

### midi_clip

**MIDI files, written and read back.** Four pure-CPU boxes, no device required to run them: two
mini-notation patterns rendered into a two-track `MidiClip` and written as a format-1 Standard MIDI
File, that file read back with no knowledge of what wrote it and turned into a `PatPattern` — the PPQ,
the tempo and the track split survive the round trip or the comparison says so — then the MIDI ports
this machine can actually see, and an audition. Boxes 1 and 2 pass a file through the temp directory,
so run 1 first; 3 and 4 are independent of both. Box 3 lists what the JVM reports and separates it
from what is plugged in: the JDK always contributes Gervill and the Real Time Sequencer, so a
non-empty list is not evidence of hardware, and on a machine with no ports the hardware row reads
*none*, which is the answer rather than an error. Box 4's audition does **not** go out through those
ports: it renders the clip offline through Gervill to a WAV and reports the peak amplitude, because a
WAV of pure silence is exactly as large as a loud one — and if the JVM cannot reach
`com.sun.media.sound.AudioSynthesizer.openStream` it renders nothing and tells you to use
`clip.playTo("Gervill")` instead. Run headless, it takes the offline route and reports a 2.00 s
render with a peak of 0.489.

[Open →](offline.html?file=assets/agent_transcripts/midi_clip/metadata.edn)

### pattern_condense

**The shortest way to write a rhythm down.** `patCondense` searches Field's own mini-notation for the
shortest string that plays the rhythm it is given, and accepts a candidate only by *playing* it: every
one goes back through `pat(...)` and its events are compared to the target's. That is why box 1 draws
pairs rather than printing strings — the lower lane of a pair **is** the string in its label, rendered,
so a search that is wrong shows up as two lanes that do not coincide. Box 2 condenses 300 random masks
and recomputes every figure the search named, from `bjorklund` and `kolakoskiMask` rather than off the
label: noise compresses about three times worse than a real figure, and that separation is the claim.
Box 3 closes the loop — a bar rendered to samples, transcribed, and condensed back into `60(3,8,3)`,
with nothing between the render and the transcription looking at the pattern. It recovers the grid
at 0.2501 s/step over 8 steps with a worst residual of 0.001 step, and box 2's two medians are 0.613
for noise against 0.194 for `kolakoskiMask(16)`, a 3.2x separation.

![Piano roll of four rhythms against their condensations: x(3,8), x(k16), bd hh*2 sd cp*2, and one unchanged](assets/pattern_language/condense.png)

[Open →](offline.html?file=assets/agent_transcripts/pattern_condense/metadata.edn)

### read_only_session

**Read-only mode, from the inside.** Two boxes, no GPU, no network, no setup — and a document whose
point is to be opened **twice**. A `saved{}` counter that counts up in an ordinary session and cannot
in a read-only one, and a box on what the flag is (`./field.sh --read-only`, `AFIELD_READ_ONLY=1`,
`-Dafield.readOnly=true`), what a box can ask about it, and which writes are refused rather than
silently dropped. Read-only is what lets a committed document be opened without Field writing a
backup, a screenshot, history metrics and an operation transcript back into the folder it came from —
which is why every demo under `dev_docs/agents/demos/` tells you to pass the flag.

[Open →](offline.html?file=assets/agent_transcripts/read_only_session/metadata.edn)

### history_box_story

**One box's code across every saved version.** A transcript, not a saved document: replay it into a
saving document (not `--scratch`) and it edits one box, `sketch`, three times, waiting for the autosave
after each edit, so the document's backups hold four real versions. Select `sketch`, run **Show Document
History**, and the sidebar's **This Box** list shows its four values newest first. Click a row to select
that version, or choose **Restore** to put that value back into `sketch` alone. See
[Document History](document_history.md#one-box-edit-by-edit).

![Field's history view with the sidebar's This Box list for the box sketch: four values over five versions, newest first, each with its version range, the first line it added and its added and removed line counts; the row for version #1 is selected and the editor lays that version's code over the current code](assets/document_history/history-box-story.png)

[Open →](offline.html?file=assets/agent_transcripts/history_box_story/metadata.edn)

### controls_surface

**A performer's control surface.** Two pure-CPU boxes built with
[`controlGroup`](reference/visualization.md#outputs-kt--controlgroup), using the
[`ControlGroupBuilder`](reference/visualization.md#outputs-kt-controlgroupbuilder). The first puts a
[log-law cutoff slider](reference/visualization.md#outputs-kt--controlgroupbuilder--slider), an
[XY pad](reference/visualization.md#outputs-kt--controlgroupbuilder--vec2control), a toggle, a name and a
colour beside a live figure drawn from whatever the box last received: click the pad, then use the arrow keys (shift for ten times the step),
Backspace or a double-click to reset, and shift-drag to ease it into place; click a slider and turn
the wheel. The second box's slider rebuilds its own group once dragged past 0.5, replacing the DOM
under the pointer, and the drag carries on. `dev_docs/CONTROLS_RENEWAL.md` is the write-up.

[Open →](offline.html?file=assets/agent_transcripts/controls_surface/metadata.edn)

### controls_presets_morph_midi

**Presets you can morph between, a recorded slider, and a MIDI knob.** Two pure-CPU boxes. The
first declares its controls as locals delegated to a `KeyframeScope` and adds `presetBar(keys)`:
two keys, `calm` and `storm`, are saved on its first run, so its buttons recall them and the
**preset morph** slider blends between them, moving the circle it draws. A **rec size** button
records the size slider into a keyframe curve. The second box binds a log-law cutoff slider and a
checkbox to MIDI controller numbers and feeds them stand-in knob values, printing the cutoff as the
knob goes from 0 to 127. These are the two examples from
[Presets and morphing](visualizers.md#presets-and-morphing) and [MIDI learn](visualizers.md#midi-learn).

![A control group with a size slider, an offset pad, a tint colour picker and a ring checkbox, then a preset name field with store and recall buttons, calm and storm buttons, a preset morph slider, a rec size button and a MIDI learn button, above a dark square holding a blue circle](assets/visualizers-preset-bar.png)

[Open ↗](offline.html?file=assets/agent_transcripts/controls_presets_morph_midi/metadata.edn)

### rerun_registry_flat

**A box that records a slider on every run, run ten times.** One pure-CPU box declares a size
slider, arms `recordControl` on it, and writes how many armed recordings it holds. The transcript
runs it ten times: the run number climbs to 10 and the count stays at 1, because arming the same
control again replaces the previous recording instead of adding another listener. See
[Presets and morphing](visualizers.md#presets-and-morphing).

[Open ↗](offline.html?file=assets/agent_transcripts/rerun_registry_flat/metadata.edn)

### certified_envelope

**A bound no feature can slip between.** Five pure-CPU boxes, no window and no setup. The signal is
an hour of a slow 40-second swing plus a glitch 10 ms wide at 1234.57 s, placed halfway between two
of the signal viewer's 0.02 s samples and built from `Functions` ops rather than a `fn { }` lambda.
The first box draws it the way the function workbench does, a min/max envelope per bin, and the
glitch is simply not there: its peak is 0.7994, the sampled maximum in its bin is 0.3038, and nothing
in the picture says so. The second box turns on the viewer's certified band, interval arithmetic
over `FnFormulas`, and the amber spike appears at 1234 s, bounded at 0.7995. The third finds the
global maximum by branch-and-bound, with its witness, and proves `f <= 0.8` while refuting
`f <= 0.7`. The fourth shows what refuses: a `fn { }` lambda is refused by name rather than bounded
by a guess, while one event rebuilt from formula ops holds exactly 1.0 over its plateau, proved
exactly rather than to a tolerance. The fifth takes the function workbench's own worked example,
rebuilt bit-for-bit from formula ops, and certifies its claims. Every plateau holds exactly
(1, 1, 1), but the recorded assumption "all channels stay in [0, 1]" is refuted by 4 ulps at
x = 284.999942779541, where the original lambda returns 1.0000000000000009 and the viewer's sampling
grid never looks. `dev_docs/FN_INTERVAL.md` is the write-up.

[Open →](offline.html?file=assets/agent_transcripts/certified_envelope/metadata.edn)

### slideshow_own_tour

**A guide over boxes that are already there.** Two ordinary boxes, `numbers` and `squares`, and a
third, `tour`, whose `slideShow` walks through them in three steps. Each step finds the box it
describes by name with `selectBoxByName`, so the guide works on any document that has boxes with
those names; the second step opens `squares` at line 3 and marks it, and the last offers Start
again and Finish. Run `numbers` and `squares` (they print `[1, 2, …, 10]` and
`[1, 4, 9, …, 100]`), then run `tour` and follow its links. This is the "tour of your own
document" example on [Interactive guides](interactive_guides.md), as a document you can open.

![The guide box on the left with a green running dot, and beside it the first note: the heading A three-step tour, the sentence saying the note belongs to the box on the left and to follow the link at the bottom, and a Next link.](assets/interactive_guides/three_step_tour.png)

[Open →](offline.html?file=assets/agent_transcripts/slideshow_own_tour/metadata.edn)

### solidsl_inverse

**A Solid you can differentiate — and therefore solve.** `afield.lang.solidsl` writes a 3D solid down as a
value and had two readings of it, a marchable distance field and Manifold's exact CSG; both are
*evaluations*, and neither changes what you can ask the notation for. This is the third reading. Three
boxes, no Manifold, no GPU, no window — marching cubes and the mesh rasteriser are both pure Kotlin.
The exact gradient checked against central differences on the spot, with `segments` **absent** from
the slot list because an integer facet count has no derivative; an inverse fit that recovers three
parameters seeded 42%, 45% and 112% wrong, the loss falling twenty orders of magnitude in fourteen
iterations, with the seed and fitted renders in the same box; then the seven refusals, which carry *reasons* rather than nulls, and the one failure mode
that matters — a swallowed child under a hard `Union` is dead, because a pointwise `min` gives the
whole derivative to whichever child is nearest, and it presents as a *converged* optimisation.

![Seed, fitted and target solids side by side: a rounded capsule converges to the target ball and rod](assets/solid_notation/inverse.png)

[Open →](offline.html?file=assets/agent_transcripts/solidsl_inverse/metadata.edn)

### solidsl_structure_search

**Recover the construction program.** `searchProgram` takes a sampled solid and
searches for a program of blocks, cylinders, extruded prisms and revolved profiles, joined and cut,
that matches it, after ICAD. A genetic search changes the structure and `fitParameters` tunes each
candidate's numbers. Three boxes, each running its own searches for 10 to 30 seconds: a plate with
two bosses recovered as a block and two cylinders, the fitness curves of an L-bracket and of the
plate climbing as the search adds the hole and the bosses, and the bracket's best program printed at every step, with its population after the
first and the last generation.

![A flat plate with two bosses beside the program the search recovered from 1200 samples of it](assets/solid_notation/structure_plate.png)

[Open →](offline.html?file=assets/agent_transcripts/solidsl_structure_search/metadata.edn)

### stacksl_fit_demo

The fitting demo from [StackSL examples](stacksl_examples.md): every literal in a StackSL program
made addressable, gradient descent on those numbers, and the fitted program printed back as source
you can paste into a shader.

[Open →](offline.html?file=assets/agent_transcripts/stacksl_fit_demo/metadata.edn)

### stacksl_partial_eval

**Specialize a StackSL program.** Box 1 specializes `power(x, 5)` and prints the four
multiplications that are left. Box 2 specializes a StackSL program, renders the residual
beside the interpreter, checks the two pictures are bit-identical, and prints the residual
GLSL. Edit `program` and rerun to see the residual change.
See [Specializing a program](stacksl_examples.md#specializing-a-program).

![Residual GLSL for power(x, 5): four lines each multiplying the previous temp by fragUV.x, then outColor = vec4(t4, 0.0, 0.0, 1.0)](assets/stacksl/partial-eval-power.png)

[Open →](offline.html?file=assets/agent_transcripts/stacksl_partial_eval/metadata.edn)

### sdf_global_consistency

**A pseudo-SDF repaired by its own circles.** [Repairing a field that is only a bound](mesh_examples.md#repairing-a-field-that-is-only-a-bound)
as two boxes. Box 1 samples a two-disc `min` union and draws every sample's circle before and after
`repaired()`, with the circles that fall short of the outline reddened. Box 2 draws offset curves of a box
with a disc cut from it, once from the pseudo-SDF and once from the repaired grid. Change `n` or the
shapes and rerun to see how the `consistency()` numbers move.

[Open →](offline.html?file=assets/agent_transcripts/sdf_global_consistency/metadata.edn)

### splat_tiles

**Gaussian splats blended tile by tile.** [Splats by tile, and what a tile costs](geometry_from_disk.md#splats-by-tile-and-what-a-tile-costs)
as three boxes. Box 1 bins a clustered cloud into 16×16 tiles, blends each tile front to back with
`SplatTiles`, and prints how far the result is from `SplatRaster`'s whole-image reference. Box 2 shows
how many splats each tile holds as a heat map. Box 3 times tiles handed out in raster order against
heaviest first with the heaviest tiles cut into chunks. Change the camera or the count and rerun.

[Open →](offline.html?file=assets/agent_transcripts/splat_tiles/metadata.edn)

### topo_splats

**The Lorenz butterfly as splats that morph from tube to sheet.** [Splats fitted to a point cloud's neighbourhoods](geometry_from_disk.md#splats-fitted-to-a-point-clouds-neighbourhoods)
as three boxes. Box 1 draws the butterfly as needle splats fitted to each sample's neighbourhood,
with a slider that widens them into discs until the loops fuse. Box 2 shows the crossings as
needles whose neighbours were chosen by space alone. Box 3 draws a t-SNE layout of
a Swiss roll as dots and as fitted discs.

![The Lorenz butterfly twice. First as glowing tubes on a dark background, coloured purple through blue and green to yellow by time: two lobes of nested loops crossing in the middle, every strand distinct. Then the same samples as wide discs, the loops of each lobe fused into a blurred sheet](assets/geometry_from_disk/topo_splats_butterfly.png)

[Open →](offline.html?file=assets/agent_transcripts/topo_splats/metadata.edn)

### sound_shapes

**A sound drawn as its shape.** [The Shape of a Sound](chain_sound_shapes.md) as two boxes. Box 1
delay-embeds a modelled tabla stroke with `TopoSplats.takens` and draws it as fitted needle
splats, with a slider for the lag and the clip in a variable you can point at any `.wav`. Box 2
draws the tabla stroke above a modelled piano note.

![The tabla stroke as an inward spiral of glowing tubes, purple outside to yellow inside, above the piano note as a tangled knot](assets/chain_sound_shapes/instruments.png)

[Open →](offline.html?file=assets/agent_transcripts/sound_shapes/metadata.edn)

### macro_recorder_stamp

**A macro used as a stamp.** The first box saves a macro the way the
[Macro Recorder](automating_field.md) writes one: a box with code, another box, and a connection
between them. The second replays it as a copy three times, each lower down the canvas, so every run
makes a new connected pair; the third replays it one operation at a time, as the panel's Step
button does. Open the Macro Recorder afterwards to find the macro listed with its own Run, Rename
and Delete.

[Open →](offline.html?file=assets/agent_transcripts/macro_recorder_stamp/metadata.edn)

### madp_ga

**Interactive evolution, after Karl Sims**, ported from the madp GA demo. Each tile is a short
reverse-Polish colour program (`x 9 * sin 0.18 + y 0.55 + 0.62 hsl`) run once per pixel, and you
are the fitness function: each box shows two parents and seven children in a 3×3 grid, and
clicking two tiles makes them the parents of the next generation. The lead box starts from the
demo's two starters, two more from its example programs, and the last changes the breeding rules
so that only numbers mutate. The language is `ColorRpn` and the grid is `evolveByEye`, which takes
any genome with a picture; design notes in `dev_docs/madp/ga.md`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/madp_ga_lead.png" capture="box" open-outputs="true" wait="2.0" embed=true hidden=true timeout="180" padding="12" name="gallery-madp-ga-lead" alt="The GA grid on a near-black ground: a toolbar with Reroll, Fresh Parents and Start over and the mut, len and res settings, then nine tiles in three rows, the two parents (rainbow vertical stripes and rainbow spokes) outlined in blue and seven mutated children below them, each with its program written under it" macro-file="../../dev_docs/agents/transcripts/madp_ga.yaml" capture-box="madp_ga_lead"}
// The transcript builds and runs every box; this is the lead box, starting from the demo's starters.
```

[Open →](offline.html?file=assets/agent_transcripts/madp_ga/metadata.edn)

### assimp_browsing

**A glTF file, as Assimp loads it, opened in `column(...)` and `tree(...)`**, in one box and with no
renderer: the scene's root node and its transform, meshes, materials and animations. See
[Browsing a glTF scene](visualizers.md#browsing-a-gltf-scene).

[Open ↗](offline.html?file=assets/agent_transcripts/assimp_browsing/metadata.edn)

### rhino_save_small

**A Rhino file saved without render meshes, shaded anyway.** One box compares the meshes Rhino
saved with Field’s default read, which tessellates each Brep face from its NURBS surface and
subdivides each SubD onto its limit surface. The other box measures each mesh’s area against
the exact shape. Needs the optional openNURBS wrapper. See
[Breps without meshes](rhino_files.md#breps-without-meshes).

[Open ↗](offline.html?file=assets/agent_transcripts/rhino_save_small/metadata.edn)

### rhino_round_trip

**A Rhino file written and read back, measured**: one box saves Breps, a trimmed plate, a SubD, a
coloured mesh, a curve, a hatch and a block placed twice, reads them back and tabulates each
object's triangles, area, volume and open edges against the exact shapes. Needs the optional
openNURBS wrapper. See [Writing a file and reading it back](rhino_files.md#writing-a-file-and-reading-it-back).

[Open ↗](offline.html?file=assets/agent_transcripts/rhino_round_trip/metadata.edn)

![A table of the ten objects read back, then the file in an orbiting viewer. The table gives each object's layer and triangle count; the sphere's area is 1254.1 of an exact 1256.6 square millimetres and its volume 4171.8 of 4188.8, the cylinder's 784.9 of 785.4 and 1565.3 of 1570.8, the box exactly 600 and 1000, the trimmed plate 321.5 of 321.5 with 260 open edges round its outline and hole; every solid has 0 open edges. Below it, a blue box, sphere and cylinder, an orange plate with a round hole, a green rounded SubD cube, a grey square outline, a grey hatched square with a square hole, two grey triangular fins and a small quad shaded from red to white.](assets/rhino_files/round_trip.png)

### spinny_algebras

**Spinny algebras.** Multiply the plane by w = 0.9 + 0.5ε and drag ε² from -1 to +1. At -1 the grid
turns (complex numbers), at 0 it shears (dual numbers), at +1 it squeezes along the diagonals
(split-complex numbers). A second slider does the same for j² in the quaternions. Four figure boxes
draw the grid, exp(tε) as a 30-term series, and exp in the quaternions against the bicomplex numbers.
[Linear Algebra](linear_algebra.md#spinny-algebras-complex-dual-and-quaternion-numbers) has the walkthrough.

[Open ↗](offline.html?file=assets/agent_transcripts/spinny_algebras/metadata.edn)

### rbf_sdf_corners

A rectangle's signed distance sampled on a 10 × 10 grid, rebuilt two ways: marching squares, which
bevels every corner, and `rbfSdfReconstruction2D`, which fits an RBF through the samples and the
points their tangent circles imply and keeps the corners square. The next boxes do the same in 3D for
a cube, two boxes and two turned cubes, shown as solids; then for two turned squares, whose concave
corners stay soft; the fourth plots the error of both methods against grid size; and the last plots
the edge error by distance from the nearest corner, with and without the tangent-line snap. Run the
boxes in order.
[Functions examples](functions_examples.md#rbfsdfreconstruction2d-sharp-corners-from-a-sampled-distance-field)
explains the implied tangent points and the measured errors.

[Open ↗](offline.html?file=assets/agent_transcripts/rbf_sdf_corners/metadata.edn)

## Service-backed composition scenes

<!-- transcript-index: verified-by = execute -->

These are complete, editable starting points whose first view works without model weights. Their
generation boxes remain explicit about the companion service or hardware they need.

### audio_ai_gesture_board

Draw timed prompt regions, salience events, and activity, density,
register and brightness curves over one shared musical timeline. The first box renders and explains
the typed sketch immediately. The second resolves a source recording by filename, requests eight
MusicGen-Style candidates, then presents both gesture-fit rankings and the full waveform/splice
audition board. The current worker treats prompt wording as compiled conditioning and the numeric
lanes as waveform-evaluated targets; the UI never disguises either as native timed control.
Walkthrough: [Gesture board: drawing toward a sound](audio_ai_gesture_board.md).

![The first box's typed sketch: an eighteen-second board whose effective prompt is assembled from three timed regions, a row of chips marking each term DIRECT, COMPILED or EVALUATIVE, and four curves — breath, event density, register drift and surface light — over one shared timeline with two salience events drawn as dashed orange verticals](assets/audio_ai_gesture_board/gesture_board.png)

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_gesture_board/metadata.edn)

### audio_ai_analysis

![Nancy’s source waveform above real beat, pYIN pitch and Basic Pitch note panels.](assets/audio_ai_analysis/synchronized_analysis.png)

Resolve a recording by filename, display its exact source window, submit
librosa beat and pYIN analysis plus Spotify Basic Pitch, follow all three jobs through replaceable
progress cards and the durable monitor, await their immutable results, then compare onset, tempo,
confidence, monophonic F0, voicing and polyphonic notes on synchronized timelines. Its first two
boxes show the guide and real cached previews without the analysis worker.
Walkthrough: [Beat and pitch analysis](audio_ai_analysis.md).

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_analysis/metadata.edn)

### audio_ai_speech_embeddings

Find or import `near_drowning.wav`, submit revision-pinned
emotion2vec and WavLM Base+ frame-embedding jobs, follow both through replaceable progress cards
and the durable monitor, then pool 500 ms of evidence at 25 Hz and play the recording through Smile
t-SNE axes 0×1 and 2×3 in each learned space. The first two boxes explain and exercise the
synchronized phase-portrait renderer without
downloading model weights; the complete local source-to-result path remains explicit in box 3.
Walkthrough: [Speech-reactive learned spaces](audio_ai_speech_embeddings.md).

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_speech_embeddings/metadata.edn)

### audio_ai_spectral_embeddings

Find or import `near_drowning.wav`, submit and monitor one
model-free librosa spectral job, retain its 25 Hz mel, log-mel, MFCC, and diagnostic trajectories,
then decode the binary artifact once and compare mel-Wasserstein, log-mel cosine, and MFCC Euclidean
t-SNE phase portraits. The first two boxes explain and exercise the synchronized renderer without a
service; box 3 owns the complete source-to-result path.
Walkthrough: [Short-time spectral spaces](audio_ai_spectral_embeddings.md).

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_spectral_embeddings/metadata.edn)

### audio_ai_muscriptor

Turn an imported or Field-rendered recording into instrument-labelled
notes with the model-neutral `analysis.transcribe_music` operation. The live box selects a
revision-pinned small, medium, or large MuScriptor backend, follows its durable job, synchronizes
the source waveform with an instrument-coloured piano roll, and downloads performance-timed plus
optional beat-quantized MIDI. The guide and synthetic score viewer execute without gated weights;
the complete authenticated model path remains an explicit action in box 3.
Walkthrough: [Multi-instrument transcription with MuScriptor](audio_ai_muscriptor.md).

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_muscriptor/metadata.edn)

### audio_ai_corpus_microscope

Resolve Nancy and Final Out at Candlestick Park, submit and monitor
multi-scale segmentation and grouped descriptor jobs, then use a six-second Nancy window to retrieve
related source windows. The resulting board aligns playheads and hover cursors in relative time,
shows each descriptor-group distance, and provides an automatic query-to-neighbour splice audition.
Walkthrough: [Corpus microscope: from recordings to related windows](audio_ai_corpus_microscope.md).

![Real Nancy query and two Candlestick neighbour windows with waveforms, distance bars and splice players](assets/audio_ai_corpus_microscope/neighbours.png)

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_corpus_microscope/metadata.edn)

### contour_trees_explorer

[Merge trees and contour trees](contour_trees.md). The first box shows a landscape of hills and
hollows with its contour tree's nodes, the regions its arcs stand for, and the tree drawn as a plot,
with a slider that prunes branches by persistence. The second divides the brightness of the leaf
print into contour-tree regions, lightly and strongly simplified. Plain Kotlin, no optional
libraries.

- Constructing the contour tree: [`ContourTrees`](reference/graphics.md#contourtrees-kt-contourtrees) —
  [`contourTree`](reference/graphics.md#contourtrees-kt--contourtrees--contourtree).
- Persistence simplification and segmentation:
  [`ScalarTree`](reference/graphics.md#contourtrees-kt-scalartree) —
  [`simplify`](reference/graphics.md#contourtrees-kt--scalartree--simplify).

[Open →](offline.html?file=assets/agent_transcripts/contour_trees_explorer/metadata.edn)

### vector_field_explorer

[Vector field topology](vector_field_topology.md). The first box builds a flow from swirls,
sources and sinks and draws its critical points and separatrices over streamlines, with a slider
that scales the swirl. The second draws the ridges and valleys of the leaf print's brightness as
the topology of its gradient, with a blur slider. Plain Kotlin, no optional libraries.

- Extracting critical points and streamlines:
  [`VectorFieldTopology`](reference/graphics.md#vectorfieldtopology-kt-vectorfieldtopology) —
  [`compute`](reference/graphics.md#vectorfieldtopology-kt--vectorfieldtopology-companion--compute),
  [`gradientOf`](reference/graphics.md#vectorfieldtopology-kt--vectorfieldtopology-companion--gradientof).

[Open →](offline.html?file=assets/agent_transcripts/vector_field_explorer/metadata.edn)

### mapper_explorer

[Mapper graphs of point clouds](mapper.md). The first box draws the Mapper graph of a ring with a
tail and a separate blob over its points, with sliders for the number of bins, their overlap and
the lens. The second scatters points along the letters A, H and O and counts the loops in each
graph. Plain Kotlin, no optional libraries.

[Open →](offline.html?file=assets/agent_transcripts/mapper_explorer/metadata.edn)

### flag_complex_explorer

[Flag complexes and graph reductions](flag_complexes.md). The first box reduces a wheel graph to a
point, one deletion per slider step, with the vertex or edge about to go and its link picked out.
The second draws the fourteen-vertex graph from arXiv:2611.37649 that has no holes yet cannot be
reduced, beside its one-edge extension that can. Plain Kotlin, no optional libraries.

![Two panels of fourteen dots around a circle joined by grey chords: left, the graph with no holes that cannot be reduced, zero deletions; right, the same graph with one extra edge, reducing to a point](assets/flag_complexes/g14.png)

[Open →](offline.html?file=assets/agent_transcripts/flag_complex_explorer/metadata.edn)

## External-service live-coding scenes

<!-- transcript-index: verified-by = compile -->

These boxes are all compiled through Field's real Kotlin/preamble path, but not evaluated by CI:
they use external services, optional native libraries, or audio and capture devices that the
lightweight build does not provision.

### unlimited_svg_strokes

**An image redrawn as FLines, element by element, as Baidu's Unlimited-SVG decodes it.** The first
box replays a real decode of the model card's logo, recorded on an M-series Mac, through
`SvgStream` at its recorded pace; the second cuts the same decode into a six-frame stroke-order
filmstrip; the third decodes the image live, which needs the model's own Python environment
(`python/fieldsvg/README.md`) and a few minutes.

[Open →](offline.html?file=assets/agent_transcripts/unlimited_svg_strokes/metadata.edn)

### evieve_filters

[Audio-rate filters from evieve](spectral_examples.md#audio-rate-filters-from-evieve): the Korg35
(MS-20) and Resonator filters, measured and played. Box 1 runs a 1 kHz Korg35 impulse response
through an FFT at three resonances and in highpass mode. Box 2 plays a 55 Hz saw through Korg35 with
its cutoff swept per sample. Box 3 plots a Resonator at three decays and plays three drifting
Resonators on white noise. Boxes 2 and 3 need the audio device.

[Open →](offline.html?file=assets/agent_transcripts/evieve_filters/metadata.edn)

### nonlinear_filters

[Saturation without aliasing, and filters that sing](spectral_examples.md#saturation-without-aliasing-and-filters-that-sing):
the nonlinear filters after evieve, played with sliders. Box 1 plays a 55 Hz saw through `ZdfLadder`
with cutoff, resonance (past 1 it sings on its own) and drive, each smoothed so dragging never
clicks. Box 2 plays a self-oscillating `ZdfSvf` band-pass as an oscillator, its pitch on a slider.
Box 3 drives a sine into `tanh` with and without ADAA and crossfades between them. Each box needs
the audio device; stop one before running the next.

![Two spectrograms side by side on a dark ground, time left to right, frequency upward. In each, an orange fundamental curves up from the bottom left and a fan of fainter cyan harmonics curves up above it. Many cyan lines reflect off the top edge and run back down, crossing the fan in a lattice. The lattice is bright in the left half and visibly dimmer in the right half, especially low in the frame](assets/tpt_filters/adaa_spectrogram.png)

[Open →](offline.html?file=assets/agent_transcripts/nonlinear_filters/metadata.edn)

### sineloom_partials

[SineLoom: 101 continuous partial spacings](spectral_examples.md#sineloom-101-continuous-partial-spacings):
geometric and arithmetic spacing as one continuously morphable source. Box 1 draws the shared law at
three shapes. Box 2 plays the bank with smoothed root, ratio, morph and roll-off sliders, and draws
frequencies and gains from its latest audio-published snapshot; it needs the audio device. Box 3
renders the deterministic morph offline and plots early and late measured spectra.

![Three partial-spacing curves meeting at the root and highest partial, with geometric spacing below the halfway curve and arithmetic spacing above it on the upper side](assets/sineloom/law.png)

[Open →](offline.html?file=assets/agent_transcripts/sineloom_partials/metadata.edn)

### datalog_rhythm_drawn

[Rules that listen to the drawing](datalog.md#rules-that-listen-to-the-drawing): Datalog rhythm
rules whose facts are marks in a drawn frame. Box 1 draws a frame named `drums` and seven marks in
three lanes. Box 2, launched, reads every mark as `hit(P, Voice, Mark)` and plays the rules through
`patSynth`; draw, move or erase a mark (Alt+D) and the next bar changes while it plays. Box 3 prints
the grid the drawing gives now and asks `why` the snare at step 4 played, which names the mark.

[Open →](offline.html?file=assets/agent_transcripts/datalog_rhythm_drawn/metadata.edn)

### rtp_midi_demo

**Network MIDI** in three boxes, run in order: the first opens an RTP-MIDI session called "Field"
and announces it over Bonjour, the second opens another session that joins it and lists the peer,
and the third plays four notes and a controller from that peer, which the first box's outputs show.
Nothing else needs to be on the network. See [Network MIDI](rtp_midi.md).

[Open →](offline.html?file=assets/agent_transcripts/rtp_midi_demo/metadata.edn)

### temporal_memory

**Continuing a gesture**, in seven boxes. A lab notebook with the measurements and wrong turns behind
the design; six takes of modern dance from the CMU motion capture database, remembered by the
Variable Markov Oracle and continued as a strip of poses, as hand and head heights labelled by take,
and as a dancing figure you launch and leave running; two oscillators with a slider to take over a
channel; a Timestral forecast drawn as a quantile fan; and the dance played five ways, two judged
by Timestral, with coverage, repetition and join roughness for each. Boxes 5 and 6 start the
Timestral worker, which needs `TimestralSession.install()` once.
See [Continuing a Gesture](temporal_memory.md).

- Building the temporal model and scanning thresholds:
  [`VariableMarkovOracle`](reference/math.md#variablemarkovoracle-kt-variablemarkovoracle) —
  [`build`](reference/math.md#variablemarkovoracle-kt--variablemarkovoracle-companion--build).

![x and y keep oscillating, and the memory position climbs in straight runs with jumps](assets/temporal_memory/improvise.png)

[Open →](offline.html?file=assets/agent_transcripts/temporal_memory/metadata.edn)

### ai_tool_demo

**Giving the AI a tool**, in two boxes. The first is the whole mechanism: a function, the schema a
model sees, and a call through `AgentToolExtensions.execute` with the JSON a model would send. The
second is a geometry tool that answers with measurements and a rendered picture of the mesh. Neither
needs an API key or a model. See [AI features](aiFeatures.md).

[Open →](offline.html?file=assets/agent_transcripts/ai_tool_demo/metadata.edn)

### chain_scene_to_light

A RectSL scene on a light rig, with no lighting hardware: the universes go out as sACN to this
machine and come back. Launch `1. Scene on the rig` to draw the scene, shrink it to one pixel per
fixture and send it on a 44 Hz clock; launch `2. Receiver` to draw the rig lit by what arrived; run
`3. Measure` for a round trip of nine frames and a thin line sampled two ways. Edit the scene in the
first box and launch it again to see the change reach the second. See
[A RectSL Scene on a Light Rig](chain_scene_to_light.md).

- Measuring the lighting round trip: [`SceneOnARig`](reference/lighting.md#sceneonarig-kt-sceneonarig) —
  [`aliasing`](reference/lighting.md#sceneonarig-kt--sceneonarig--aliasing),
  [`roundTrip`](reference/lighting.md#sceneonarig-kt--sceneonarig--roundtrip-2).

[Open →](offline.html?file=assets/agent_transcripts/chain_scene_to_light/metadata.edn)

### kratos_thermal_playground

Launch one box and drag the cuboid arm, conductivity, heat source
and skin temperature controls. A persistent optional Kratos worker solves embedded conduction on
one fixed background grid. The original and current temperature slices, grid identity, changed
classifications, revisions and timings remain visible. Stop releases the worker; launch restarts it.
Install the worker first with `uv sync --project optional/kratos --frozen` from the Field checkout.
Requires Manifold. Each slice uses its own colour range; numerical temperature differences are
reported alongside it. The controls also appear on `/controllers`.

[Open →](offline.html?file=assets/agent_transcripts/kratos_thermal_playground/metadata.edn)

### kratos_flow_playground

Incompressible flow past a sphere-and-rod obstacle, on the same fixed
background grid and the same optional worker as the thermal playground. Dragging the radius reshapes
the body immediately, because that part is Manifold alone; solving is a button, because one request
marches three Newton steps and costs seconds rather than milliseconds. The result comes back as a
velocity field, which the box integrates into streamlines and draws as tubes coloured by speed,
beside a mid-plane slice of the wake. At the default settings 729 nodes and 3072 tetrahedra carry a
Reynolds number of 12 and a speed range of 0.175 to 1.454 m/s: the maximum is the flow accelerating
around the obstacle, and potential flow around a sphere gives exactly 1.5, which is the quickest way
to see that the answer is a flow and not a plausible picture. Install the worker first with
`uv sync --project optional/kratos --frozen`, or build its container where Kratos has no wheels.
Requires Manifold.

![Solved streamlines passing around a sphere-and-rod obstacle, above a mid-plane velocity slice of its wake](assets/transcript_gallery/kratos-flow.png)

[Open →](offline.html?file=assets/agent_transcripts/kratos_flow_playground/metadata.edn)

### kratos_structural_playground

An L-bracket bending under load, and the argument for quadratic
elements made as a picture rather than a table. Unlike the other two this one is **body-fitted**:
Kratos has no immersed structural element, so TetGen tetrahedralizes the Manifold surface and the
mesh goes to the worker, which means a geometry edit costs a remesh and a new session where the
embedded playgrounds reclassify a grid they never rebuild. On launch it meshes the same bracket
twice, once with 4-node tetrahedra and once with 10-node, solves both under the same 3 kN tip load,
and draws the two deflected shapes beside the undeformed part, all coloured by von Mises stress. At
the default settings 1681 tetrahedra give 0.187 mm against 0.232 mm — the linear element reaches 81%
of the quadratic one's deflection, which is the constant-strain tetrahedron's locking seen directly,
and dragging the arm longer makes the gap worse. Install the worker first with
`uv sync --project optional/kratos --frozen`, or build its container where Kratos has no wheels;
TetGen needs `python3 tools/build_tetgen_native.py` once. Requires Manifold.

[Open →](offline.html?file=assets/agent_transcripts/kratos_structural_playground/metadata.edn)

### kratos_parameter_study

The same worker and the same background grid, asked a question one
solve cannot answer: which arm length and which conductivity put 294.15 K — one kelvin above the
skin — at a chosen point inside the part? The box declares a two-axis design space and a scalar
reduced from each solved field, then either tiles the space on a grid or searches it with an
evolutionary run reported against a random control at the same budget, and draws the landscape as a
heat map with the winner ringed beside the winning body and its temperature slice. Stationary
conduction makes the answer a closed form, `k* = q·φ(arm)/(T − Tb)`, so the dark valley in the
picture is checkable arithmetic rather than a shape to admire — and nothing in the sweep knows that.
A change of arm length is a reclassification, never a remesh: 225 solves and `builds` is still 1.
7×7 is 49 solves and about ninety seconds on the container worker. Install it first with
`uv sync --project optional/kratos --frozen`, or build the container image where Kratos has no
wheels. Requires Manifold.
![A dark heat map of miss-from-target over arm length and conductivity, with a valley curving from the bottom-left to the upper-right, the grid's best cell ringed in white and a search's best crossed in blue; below it, a log-scale best-so-far convergence plot](assets/kratos_studies/kratos-study-sheet.png)

[Open →](offline.html?file=assets/agent_transcripts/kratos_parameter_study/metadata.edn)

### audio_render_analysis

Start with music written in Field rather than an imported recording.
Four explicit live-coding boxes render Pat/Dirt, Dough and Faust or record Sonic Pi, write a finite
WAV, import it by content hash, submit the standard beat and pitch fan-out, stream each job's status,
and end in a source waveform plus synchronized analysis board. The guide and every complete service
path are compile-checked; running them remains an intentional user action.
Walkthrough: [Render Field music, then analyse it](audio_render_analysis.md).

[Open →](offline.html?file=assets/agent_transcripts/audio_render_analysis/metadata.edn)

### loris_partial_explorer

Analyze the committed public-domain film dialogue, follow native-worker status, inspect irregular
frequency/amplitude/phase/bandwidth trajectories, and audition source and resynthesis with a shared
cursor and full-band ERB/Hz/cents views. Further boxes select and transform partials, compare
independent fine-time and fine-frequency passes, and twist one chunk into a noisy spectral whirlpool
with playable resynthesis. Every complete box is compile-checked; running analysis requires the optional
`./gradlew buildLorisNative` build, not a GPU or audio-model server.
Walkthrough: [Loris partial tracks and resynthesis](loris.md).

![A three-second spectral whirlpool: partial tracks bend through 6–9 seconds, with amber noise bandwidth, above the resynthesized waveform and audio player](assets/loris/spectral-whirlpool.png)

[Open →](offline.html?file=assets/agent_transcripts/loris_partial_explorer/metadata.edn)

### audio_curve_explorer

A film voice analysed into a rolling curve of its recent spectra (mel bands, earth mover's distances,
MDS, alignment) and drawn as FLines in the Three.js viewer at whatever time Field's waveform player is
playing or scrubbing. Further boxes draw a stereo recording as one curve per channel, the voice with a
finer hop and a longer memory, a curve of running averages from one hop to twenty seconds, and a
12 × 12 sheet and 6 × 6 × 6 lattice of prototype spectra (self-organizing maps) of the sounds heard
so far. Every
box is compile-checked; the analysis runs the `fieldaudio_curve` Python package through `uv`.
Walkthrough: [Audio curves: a sound as a few slow controls](audio_curves.md).

![The voice's curve of running averages in the Three.js viewer: faint at its 20-second end, bright at the present](assets/audio_curves/ema-curve.png)

[Open →](offline.html?file=assets/agent_transcripts/audio_curve_explorer/metadata.edn)

### explainer_sine_pitch

**A four-slide explainer with a figure you can hear.** One box, `sine`, draws twenty milliseconds
of a sine wave, shows a frequency slider and a sound checkbox, and plays the tone. A second,
`deck`, is a presentation after Bartosz Ciechanowski's [Sound](https://ciechanow.ski/sound/), in
our own words: an opening slide, the figure beside prose with its slider, a cue that glides the
slider up an octave, and a slide where a cue turns the sound on. Run `deck` in Field's Electron app;
the talk starts `sine` when its slide comes up and stops it when the talk leaves. It is the
template for the explainer decks, described in
[Live figures beside prose](presentation_studio.md#live-figures-beside-prose).

[Open →](offline.html?file=assets/agent_transcripts/explainer_sine_pitch/metadata.edn)

### explainer_sound

**The Sound explainer as a Field presentation.** A `deck` box follows Bartosz Ciechanowski's
[Sound](https://ciechanow.ski/sound/) section by section, in our own words: air as a crowd of
molecules, a plate pushing slices of air down a tube, pops that repeat into notes, sums of shapes
and of sines, masses, springs and plucked strings, and pressure waves spreading through the open
and through rooms. Each figure is its own box, named for what it shows and laid out to the right of
`deck` in slide order, so the canvas reads as a table of contents. Run `deck` in Field's Electron
app; the talk starts each figure when its slide comes up and stops it when the talk moves on, and
nothing sounds until someone holds a key or ticks **sound**. Built on
[Live figures beside prose](presentation_studio.md#live-figures-beside-prose).

![The audience window at "How often it repeats": prose on the left, and on the right the live sine figure with its frequency slider at 220 Hz and an unticked sound checkbox.](assets/presentation_studio/figure-slide.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_sound/metadata.edn)

### explainer_cameras

**An explainer deck on cameras and lenses.** A `deck` box holds a presentation after Bartosz
Ciechanowski's [Cameras and Lenses](https://ciechanow.ski/cameras-and-lenses/), in our own words,
in the essay's order: a sensor counting light, a box with a hole, glass, light as a wave, lenses,
aperture and focus, the faults of real lenses, and thick lenses up to a six-element smartphone lens
traced from its patent. Each figure is its own box to the right of the deck; the sensor pictures are ray-traced on the CPU by `afield.simulation.optics`. Run `deck` in
Field's Electron app; the talk starts each figure when its slide comes up.

[Open →](offline.html?file=assets/agent_transcripts/explainer_cameras/metadata.edn)

### explainer_lights

**A talk on light and shadow, with figures lit on the CPU.** One box, `deck`, is a presentation
after Bartosz Ciechanowski's [Lights and Shadows](https://ciechanow.ski/lights-and-shadows/), in our
own words, section by section from power and the cosine factor to soft shadows, colour and bounced
light. Each figure is its own box, laid out in slide order beside it. The three-dimensional figures
compute the light at every vertex with `afield.graphics.lighting` (point, sphere and rectangle
lights, shadow rays, a coarse radiosity solve) and draw the result unlit in a three view. Run `deck`
in Field's Electron app; the talk starts each figure when its slide comes up.

[Open →](offline.html?file=assets/agent_transcripts/explainer_lights/metadata.edn)

### explainer_teichmuller

**A talk on Teichmüller maps, from scratch.** One box, `deck`, is a presentation that goes from
conformal maps through quasi-conformal maps and the Beltrami coefficient to Teichmüller maps and the
Teichmüller distance between shapes, after Gary P. T. Choi and L. Mahadevan's planar morphometrics.
Five figure boxes compute live with `afield.geometry.conformal`: small circles turning into ellipses,
one ellipse from a chosen μ, a harmonic map beside a Teichmüller map found by the quasi-conformal
iteration of Lui, Lam, Yau and Gu, and two leaf figures that compare outlines by distance. Run `deck`
in Field's Electron app.

[Open →](offline.html?file=assets/agent_transcripts/explainer_teichmuller/metadata.edn)

### explainer_mojo

**A talk on the Mojo language, in six small programs.** One box, `deck`, is a presentation that goes
from a loop to a struct, a plant grown from two rules, three hundred birds, a chemical reaction and
half a million points on Thomas' attractor. Each figure is its own box: the Mojo ones sit under a
root whose `mainLanguage` is `mojo`, and two Kotlin boxes, `reaction` and `attractor`, call into them
through shared buffers. `window` and `cloud` are an extra that draws the attractor's points with
Vulkan. Needs Mojo 1.3 (`./gradlew prepareMojo`). Run `deck` in Field's Electron app, or read
[Mojo in Six Boxes](explainer_mojo.md).

![The slide “Half a million points”: prose on the left, and on the right a glowing tangle of loops above a drag slider.](assets/explainer_mojo/slides/attractor.png)

[Open →](offline.html?file=assets/agent_transcripts/explainer_mojo/metadata.edn)

### audio_ai_underfit_mancini

Import a held-out excerpt, hash the completed Experiment in Terror
Underfit checkpoint, and submit a 30-second Stable Audio 3 candidate with modest guidance. The guide
explains the 165-chunk album training set and the source-conditioned controls; box 2 owns the live
worker request and presents the durable candidate board with source, seed, model revisions, and
checkpoint provenance. The optional authenticated GPU worker is compiled here and remains an explicit
interactive action.
Walkthrough: [Generating with a LoRA](audio_ai_underfit_mancini.md),
with the actual MJQ source excerpt, matched no-LoRA baseline and archived LoRA take.

![Actual MJQ source waveform and Underfit candidate boards for the matched no-LoRA baseline and original Mancini LoRA take](assets/audio_ai_underfit_mancini/comparison.png)

[Open →](offline.html?file=assets/agent_transcripts/audio_ai_underfit_mancini/metadata.edn)

### onnx_webcam_live

One webcam frame through two ONNX models in one box: Depth Anything V2 Small at
266x266 (~120ms on a CPU execution provider) and CLIP ViT-B/32's vision tower (~45ms), displayed as the
frame beside its colour-mapped depth map with a zero-shot ranking over four text prompts. The prompts are
encoded once into a `val`, because a fixed prompt does not change between frames; the depth map is
normalised against an exponential moving average of its own range, since Depth Anything emits *inverse
relative* depth in arbitrary units whose range moves with the content. Running it downloads ~600MB of
encoders on first use. Needs a camera, which the build does not have, so it is compiled and never
evaluated here.

[Open →](offline.html?file=assets/agent_transcripts/onnx_webcam_live/metadata.edn)

### python_cells

**Python cells, with a Kotlin box as their language root.** Five boxes: a root that stays Kotlin and
four children that run as Python because the root says so — print appearing inline beside the line that
made it, a namespace shared across the cells because they are one interpreter rather than four, the JVM
importable from Python, and `fig.show()` landing in the box. The root stays Kotlin because the toggle
swaps the execution of a root's **children**, never of the root; its `mainLanguage` property is what
makes the four boxes below Python. This one has a prerequisite the
other scenes do not — Field must have found an interpreter with JEP's native library in it *before it
started*; without one each cell reports "Python unavailable" and how to fix it. [Python in Field](python.md) has the recipe.

`DemoTranscriptExecSmokeTest` compiles the Kotlin root and **skips the four Python cells**, because
they are not Kotlin, so CI checks one box of five. Run against a real interpreter, the cells print
the numpy array inline, keep the namespace into the next cell (`a is still here: (3, 4) 66`), and
reach `java.lang.System` from Python. The last cell's `fig.show()` needs a browser attached to be worth watching: with
`--with-playwright` it opens this box's `browser` channel, and headless it emits no output at all.

[Open →](offline.html?file=assets/agent_transcripts/python_cells/metadata.edn)

### forth_step_sequencer

**Each step is a program.** The companion to the step-sequencer sections of
[ForthField examples](forth_examples.md#each-step-is-a-program), after Raphaël Forment's
[Cagire](https://cagire.raphaelforment.fr). A ForthField root and five children: a grid whose steps
alternate between notes with `< … >`, a bass line played through a synth word, a chime climbing a
chord with `iter index` over a bass note drawn by `wchoose`, a drum grid played from the Dirt-Samples,
and a grid to launch, which plays each step through the audio engine as it comes due. Each of the
others lists its notes and puts an audio player in its `audio` panel.

![A steps panel lists the six notes the twelve steps played, one per line with its step, cell and MIDI number: step 0 c4, step 2 g3, step 4 d#3, step 6 c4, step 8 g3, step 10 g3, all sine. Below it an audio panel shows the waveform over a player.](assets/forth_examples/steps_alternation.png)

[Open →](offline.html?file=assets/agent_transcripts/forth_step_sequencer/metadata.edn)

### python_box_parity

**Python boxes doing what Kotlin boxes do: errors on the right line, and live controls.** Three boxes:
a Kotlin language root and two Python cells under it. Run the first cell and the red error marker sits
on line 6, inside `mean`, where the division by zero happened. The second draws a slider and a checkbox
whose callbacks are Python functions; moving either runs the function, and its `display(...)` updates
the box. Same prerequisite as `python_cells`: Field must have found a Python with JEP before it started.

`DemoTranscriptExecSmokeTest` compiles the Kotlin root and skips the two Python cells, so CI checks one
box of three. [Python in Field](python.md) shows both cells' output.

[Open →](offline.html?file=assets/agent_transcripts/python_box_parity/metadata.edn)

### clojure_box_parity

**Clojure boxes doing what Kotlin and Python boxes do: errors on the right line, live controls, and
values from the parent.** Four boxes: a Kotlin language root and three Clojure boxes under it. Run
the first and the red error marker sits on line 6, inside `mean`, where the division by zero
happened, not on the call on line 8. The second draws a slider and a checkbox whose handlers are a
Clojure fn and an atom; ticking the box redraws its `main` panel, and running it again keeps the
tick. The third prints the root's `speed` property and its Kotlin `palette` variable, both read with
`(context ...)`. Run the root first. Nothing to install: Clojure ships inside Field.

`DemoTranscriptExecSmokeTest` compiles the Kotlin root and skips the three Clojure boxes, so CI checks
one box of four; `ClojureFieldCoreTest` and `ClojureHostTest` run what the Clojure boxes use.
[Clojure in a box](clojure.md) teaches the same calls.

[Open →](offline.html?file=assets/agent_transcripts/clojure_box_parity/metadata.edn)

### remotejs_box_parity

**RemoteJS boxes doing what Kotlin, Python and Clojure boxes do.** Six boxes: a Kotlin root that opens
the browser head on the canvas, and five Javascript boxes that run in it. `print` and `console.log`
appear beside their lines and the last value beside the last line; an error is marked on line 4,
inside `mean`, not on the call on line 7; `display`, a slider and a checkbox redraw a `main` panel
from callbacks in the head; a `setTimeout` prints after the run has finished; and Stop freezes a
`launch(...)` loop. Run the root first.

`DemoTranscriptExecSmokeTest` compiles the Kotlin root and skips the Javascript boxes, which need a
browser head; `RemoteJsBoxSurfaceTest` runs the JVM half. [Javascript in a browser tab](remotejs.md)
teaches the same calls.

![A Javascript box in Field's editor. Under line 1, an output block reads hello from the browser, then the head is 480 pixels wide. Under line 4, the box's last value: the array CIRCLE, SQUARE, TRIANGLE.](assets/remotejs/print.png)

[Open →](offline.html?file=assets/agent_transcripts/remotejs_box_parity/metadata.edn)

### fieldcv_webcam

**Your webcam through fieldcv, drawn by the GPU from shared memory.** Eight boxes: a render window; a
Python root with three cells under it, one that opens the camera mirrored and starts a pipeline of
tracks, pose, hands and a face mesh (with flow and background subtraction ready to switch in), one of
single lines to run one at a time — `use("hands")`, `inset_view = motion`, a lambda of your own — and
one that reports frames per second and what was found; and three Kotlin boxes under the window that
read the cells' results by name through `NumpyShared`: the frame as a texture, an inset of any image
the cells choose, and six channels of polylines, including strokes drawn by pinching thumb and index
finger. Without a camera, or before macOS has granted it, the webcam cell runs on a sample clip
instead. `public/docs/python_cv.md` is the page; the Python cells need the optional `cv` dependency
group, which CI does not install, so `DemoTranscriptExecSmokeTest` compiles the three Kotlin boxes
and skips the Python.

[Open →](offline.html?file=assets/agent_transcripts/fieldcv_webcam/metadata.edn)

### fieldcv_segment_tracking

**Click-to-track with EdgeTAM, outlines drawn by the GPU.** Five boxes under a render window and a
Python root: a cell that seeds `fieldcv.Segment` with a point on the dancer in the *Serpentine Dance*
sample and publishes each frame and every tracked object's outline through shared memory, a cell
that seeds a second object (the white block on the stage) while the pipeline runs, and two Kotlin
boxes that draw the frame as a texture and the outlines as GPU line geometry.
See [Computer vision with Python](python_cv.md). The Python cells need the optional `cv` and
`track` dependency groups. CI compiles the two Kotlin boxes and skips the Python cells
(`DemoTranscriptExecSmokeTest`).

[Open →](offline.html?file=assets/agent_transcripts/fieldcv_segment_tracking/metadata.edn)

### film_shot_classifier

**Naming the shots of real films.** Three boxes: a Python root, a cell that cuts two public-domain
excerpts that come with `fieldcv` (*Night of the Living Dead*, 1968, and *His Girl Friday*, 1940)
into shots and runs MediaPipe's pose detector on each, and a Kotlin box that names every shot's
largest figure with `nameFrame` and shows a contact sheet against hand labels, a strip of each film
coloured by shot size, and shot counts and average shot lengths. The page is
[Naming real frames](explainer_cameras.md#naming-real-frames); the Python cell needs the optional
`cv` dependency group.

[Open →](offline.html?file=assets/agent_transcripts/film_shot_classifier/metadata.edn)

### pure_data_demo

**Pure Data inside Field.** Eight boxes: a Kotlin root whose `mainLanguage` makes three Pd boxes
under it, and four Kotlin boxes that drive a patch from Kotlin. **drone**'s text is its patch: launch
it, then run the line `freq 330` on its own and the filtered sawtooth moves. **round trip** is
`[r in] → [+ 1] → [s out]`; running `in 41` prints `out: 42`, and the line note on `[s out]` then
reads `'out' = 42.0`, live from the playing patch. **typo** has `[osc 440]` on line 3, and launching it marks that line
"Pd couldn't create [osc 440] — did you mean [osc~ 440]?". The Kotlin boxes write a wavetable into
`[table wave]` (2051 points), send a `SawOsc` through a Pd `[lop~]` and read its level back from
`[s level]`, send numbers to the drone with `pdBox("drone").pdSend(...)`, and render a patch offline:
**offline** prints 440 upward zero crossings in one second at a peak of 0.2500. Needs libpd, built
once with `./gradlew buildLibpdNative`. The build does not own that, so CI compiles the four Kotlin
boxes and skips the three Pd ones, as it skips Python cells. [Pure Data](pure_data.md) has the walkthrough and captures.

![A Pure Data drone patch: frequency and cutoff receivers drive a filtered phasor into stereo output](assets/pure_data/drone-patch.png)

[Open →](offline.html?file=assets/agent_transcripts/pure_data_demo/metadata.edn)

### steamaudio_screen_study

Compare the same hi-hat with a clear path and behind a wooden screen. Move the screen through
the ray and see the simulated visibility and transmission change. The box renders stereo WAV
previews offline. See [Steam Audio scenes](steam_audio_scene.md).

[Open →](offline.html?file=assets/agent_transcripts/steamaudio_screen_study/metadata.edn)

### csound_demo

**Csound inside Field.** A Kotlin root whose `mainLanguage` makes three Csound boxes under it, and
five Kotlin boxes that talk to Csound. **pluck** is a `.csd` with a plucked string, a MIDI-played
`Key` instrument and a global reverb on a `chnmix` bus. Launched, alt/option-Enter on its score line
`i "Pluck" 0 1 69 -9` answers `sent …`, and alt/option-Enter inside `instr Pluck` answers `recompiled instr
Pluck`. **typo** has `oscilx` on line 4, which launching marks there. **talk to pluck** writes a k-
and an S-channel and sends score events built from Kotlin values; the orchestra's `outvalue`s come
back as `Csound said: from Kotlin` and the reverb's level. **keys** sends MIDI notes, which `Key`
prints as `Key 62`, `Key 65`, … **Field into fx** feeds a Field sawtooth into an a-rate channel and
plays the reverb tail back as a Field signal. **through Csound, measured** prints a gain of 0.2420
for a 1 kHz Field sine through `butterlp 500` (a Butterworth gives 0.2425), and **a table from
Kotlin** writes a 4096-point ftable and reads it back equal. Needs libcsound, built once with
`./gradlew buildCsoundNative`. The build does not own that, so CI compiles the Kotlin boxes and
skips the Csound ones. [Csound](csound.md) has the walkthrough.

[Open →](offline.html?file=assets/agent_transcripts/csound_demo/metadata.edn)

### postscript_demo

**PostScript in a box.** A Kotlin root whose `mainLanguage` makes five PostScript boxes under it.
**double** defines `/double {2 mul} def` and answers `ok · <1> 6`. **arrays and control flow** prints
the Fibonacci numbers twice (by `for` and by `repeat`) and `[33 22 11]`, and leaves `10` from a
`loop` that `exit`s. **tree** draws a recursive tree with `gsave` / `rotate` / `grestore`, and
**rosette** thirty-six curves turned ten degrees apart through the colour wheel, both in the box's
`postscript` panel. **error** marks line 3, `10 10 lineto`, with `nocurrentpoint`. Run each child box
on its own. [PostScript in a Box](postscript.md) has the walkthrough.

[Open →](offline.html?file=assets/agent_transcripts/postscript_demo/metadata.edn)

### logo_demo

**Logo in a box.** Two Kotlin roots whose `mainLanguage` makes the boxes under them Logo: launch one to
watch its turtle draw, or run it for the whole drawing at once. **words, lists and scope** prints `wugs`,
`6` and `10`. **flower**, **a tree, and what it is thinking** and **dragon** draw with recursion, the last two
with their calls and variables in a `program` panel, and **a spiral that never ends** goes on until it is stopped. **four turtles, each
after the next** meet in the middle; **a fox and three rabbits** chase and flee round a sheet that wraps.
**a tree on a slider** redraws as its two sliders move. Two Kotlin boxes join in: one takes the dragon's line as an `FLine`
and cuts it into strands, and one lends a turtle its color and speed. [Logo in a Box](logo.md) has the
walkthrough.

![The dragon curve drawn by the Kotlin box in overlapping strands, thin and dim red at one end, thick and yellow at the other](assets/logo/dragon-kotlin.png)

[Open →](offline.html?file=assets/agent_transcripts/logo_demo/metadata.edn)

### orca_hello

[ORCA](orca.md) in a box output, playing a melody and a bass line through a `PatSynthBank`. Run the
box, click the grid and type; every note ORCA plays is shown under it. The box also gives its AI
Chat tools that read and write the grid, so you can ask AI4 to change the tune.

![A Field box with two outputs. The orca output is ORCA's black grid: a comment reading ORCA IN FIELD, a clock C8 feeding a track operator T that holds the notes CDEGAGED, two MIDI operators lit in teal under a pair of delays, and ORCA's status lines along the bottom. Below it, the heard output reads the note, channel and MIDI number of the last note Kotlin received.](assets/orca/hello.png)

[Open →](offline.html?file=assets/agent_transcripts/orca_hello/metadata.edn)

### orca_jam

An ORCA with four voiced channels (a soft lead, a bass, a noise hi-hat, a bright square) and AI4 on
the board. Run the box, open its AI Chat and ask it to play: it writes into the grid while the music
runs, and rewinding the chat puts the board and the tempo back. [ORCA](orca.md#gpt-jams-orca) has a
recording of a jam.

[Open →](offline.html?file=assets/agent_transcripts/orca_jam/metadata.edn)

### orca_duet

Two ORCAs in one box and a Kotlin `frames { }` loop between them. `lead` plays a tune; the loop
copies the last eight notes it played into `echo`, which plays them back three frames to a note
against `lead`'s two, and every eighth echo moves one note of `lead`'s tune up the scale. A line
under the grids shows what Kotlin heard and changed. Launch the box, then type into either grid.
[ORCA](orca.md#two-orcas-and-kotlin-between-them) has the video and a recording.

[Open →](offline.html?file=assets/agent_transcripts/orca_duet/metadata.edn)

### ascii_shape

**Characters chosen by shape.** `ShapeAscii` summarises each cell of an image
by the light in six staggered circles and picks the character whose own six numbers are nearest,
after Alex Harri's essay [ASCII characters are not pixels](https://alexharri.com/blog/ascii-rendering).
The lead box draws a ring, a triangle and a disc as FLines and shows them by brightness and by
shape side by side; the others show the sampling circles over five characters, a lit sphere, the
two contrast steps, and a wireframe cube spinning live in a `charGrid`. Three more boxes run the
matcher over a lit torus knot on the GPU: scene, match and draw boxes with shaders you can edit.
A fourth checks the GPU's characters against the CPU's. The walkthrough is [Shape-aware ASCII](ascii_shape.md).

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/ascii_shape_shapes.png" capture="box" open-outputs="true" wait="3.0" embed=true hidden=true timeout="180" padding="12" name="gallery-ascii-shape-shapes" alt="a ring, a triangle and a disc drawn twice in white characters: by brightness on the left, by shape on the right, where the outlines run as underscores, slashes and quote marks" macro-file="../../dev_docs/agents/transcripts/ascii_shape.yaml" capture-box="ascii_shape_shapes"}
// The transcript builds and runs every box; this is the lead, brightness vs shape.
```

[Open →](offline.html?file=assets/agent_transcripts/ascii_shape/metadata.edn)

### holder_dither_gpu

**Hölder dither on the GPU.** One box beneath the renderer dithers a photograph in its fragment
shader, after Ergun Akleman's [Hölder Dither](https://arxiv.org/abs/2611.39169): pencils of
parallel lines combined by a power mean of exponent p, with sliders for p, the number of pencils,
their angle and spacing, and checkboxes for edge-following pencils and colour. The walkthrough,
with the CPU library and its plotter hatching, is [Hölder dither](holder_dither.md).

[Open →](offline.html?file=assets/agent_transcripts/holder_dither_gpu/metadata.edn)

### gpu_demo_fur

**Shell fur on a torus.** One box beneath the renderer draws a torus 64 times, each copy pushed out
along its normals, and its fragment shader keeps only the pixels inside a strand, so the stack of
shells reads as fur; fins along the silhouette fill in its outline. Sliders for the shell count,
fur length, strand density, gravity and fins. The
walkthrough is [Classic GPU tech demos](gpu_tech_demos.md#shell-fur).

![A torus covered in short light brown fur, its strands catching the light on the upper left](assets/gpu_tech_demos/fur.png)

[Open →](offline.html?file=assets/agent_transcripts/gpu_demo_fur/metadata.edn)

### gpu_demo_hatching

**Hatching by tone with a tonal art map.** A lit torus drawn in pen strokes: six nested stroke
tones, generated in the fragment shader and blended by the lighting, after Praun et al. 2001.
Sliders for stroke spacing and width, the light's direction and the tone curve. The walkthrough is
[Classic GPU tech demos](gpu_tech_demos.md#hatching-by-tone).

[Open →](offline.html?file=assets/agent_transcripts/gpu_demo_hatching/metadata.edn)

### gpu_demo_car_paint

**Layered car paint.** A torus in a red base coat, metallic flakes and a Fresnel clear coat, the
three stages side by side or one at a time. Sliders for the stage, flake size, sparkle and
clear-coat strength. The walkthrough is
[Classic GPU tech demos](gpu_tech_demos.md#layered-car-paint).

[Open →](offline.html?file=assets/agent_transcripts/gpu_demo_car_paint/metadata.edn)

### gpu_demo_shading_steps

**Six steps of shading.** Six coarse tori beneath the renderer, each one step further than the
last: points, flat facets, per-vertex (Gouraud) lighting, per-pixel (Phong) lighting, bump mapping
and an environment reflection, after ATI's Principles of Shading. Sliders for the step shown and
the bump height. The walkthrough is
[Classic GPU tech demos](gpu_tech_demos.md#principles-of-shading).

[Open →](offline.html?file=assets/agent_transcripts/gpu_demo_shading_steps/metadata.edn)

### madp_chargrid

**A picture as a grid of glyph indices.** A box's program writes numbers into a 40 × 25 grid with
`SET(x, y, g, color, style)`, a charset string turns each number into a character, and each cell can
carry a CSS colour and a rotation. `charGrid { }` runs the program once a tick and lets it read the
last tick with `PREV`, which is all Conway's Life needs; `charStream { }` runs one long program in
which every `SET` waits a tick, so 10 PRINT's maze types itself out. Every glyph can be a dough sound:
the Glass box's charset is eight bars, A minor from E2 to E4, and its arpeggios draw and play at
once. The lead box is the demo's plasma; the others are 10 PRINT, Life, matrix rain, Glass, spinners
(one `CSSVAR` spins the whole field) and a C64 typewriter. A port of the madp charGrid demo; the
design notes are in `dev_docs/madp/chargrid.md`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/madp_chargrid_plasma.png" capture="box" open-outputs="true" wait="4.0" embed=true hidden=true timeout="180" padding="12" name="gallery-madp-chargrid-plasma" alt="A 40 by 25 grid of block and box-drawing glyphs in rotating rainbow hues, a plasma of two sine waves, on a near-black panel" macro-file="../../dev_docs/agents/transcripts/madp_chargrid.yaml" capture-box="madp_chargrid_plasma"}
// The transcript builds and runs every box; this is the lead, the plasma.
```

[Open →](offline.html?file=assets/agent_transcripts/madp_chargrid/metadata.edn)

### madp_score

**The canvas as a score.** Run the first box and an orange playhead sweeps the canvas from left to
right every eleven seconds. Every box it crosses runs its `score { }` block each frame while the
playhead is over it, drawing into the dark panel under the first box and playing dough sounds:
McLaren's twitching scratches, a Fischinger orbit, two Glass phase boxes that run the same code at
different widths and drift apart, a box that jump-cuts itself to somewhere else in the score, and a
duck. `thisRMS` is how loud a box's own sounds are right now, measured from its voices, so the
shapes swell with the notes. Drag a box to move it in time, stretch it to make it last longer, and
run it again after an edit. A port of the madp score demo; the design notes are in
`dev_docs/madp/score.md`.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" hide-toasts=true viewport="1900x660" clip="20,20,1400,600" screenshot="assets/agent_transcripts_gallery/madp_score.png" macro-file="../../dev_docs/agents/transcripts/madp_score.yaml" padding="0" wait="0" timeout="300" embed=true hidden=true name="gallery-madp-score" alt="Field's canvas as a score: dark boxes spread left to right and an orange playhead line crossing the two Glass phase boxes, which are lit red and olive; under the first box, a dark panel shows what they draw, a row of thin orange bars above a row of blue ones"}
// The transcript builds the score and runs its first box. Wait until the playhead is about seven
// seconds in, where the two Glass phase boxes overlap, then take the picture.
var at = ""
for (i in 0 until 240) {
    ui.pause(250)
    at =
        ui.eval(
                """
                const f = document.querySelector("iframe[src*='score_view']")
                const s = f && f.contentDocument && f.contentDocument.getElementById("status")
                return s ? s.textContent : "no score view yet"
                """.trimIndent(),
            )
            .toString()
    val t = Regex("score · ([0-9.]+)s").find(at)?.groupValues?.get(1)?.toDouble()
    if (t != null && t in 6.9..7.5) break
}
check(Regex("score · ([0-9.]+)s").containsMatchIn(at)) { "the score never started: " + at }
```

[Open →](offline.html?file=assets/agent_transcripts/madp_score/metadata.edn)

### madp_line

**Strokes that come alive.** Run the first box, press Alt+D, choose the pencil and draw on the
empty canvas beside the boxes. Each stroke turns into a moving, sounding object: its shape sets up a
small synth choir, and the louder the choir plays, the wider the stroke's ribbon swings. Every
stroke keeps the code it was drawn with, so edit the box and run it again, and only the strokes you
draw next change. Run another box to give it the pen: a filled ribbon, comet dust with long trails,
curve maths that splits a stroke into four related curves, strokes that pull each other into a web,
and a stroke snapped onto a twelve-step sequencer whose cursor marks the note you hear. The block
in `eachStroke { }` runs once per stroke and its `draw { t -> }` sixty times a second. No pen to
hand? **draw for me** sends three strokes the way the drawing layer does. The lead box's notes walk
through the demo and how this version maps onto it. A port of the madp line demo; the design notes
are in `dev_docs/madp/line.md`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/madp_line.png" capture="window" open-outputs="false" clip="20,20,1260,840" wait="5.0" embed=true hidden=true timeout="180" name="gallery-madp-line" alt="The madp line boxes in a column on the left of the dark canvas, with draw for me beside the first; to their right three drawn strokes have come alive as softly waving cyan ribbons, a long arc, a loop and a low wave, strung with small green, yellow and orange beads" macro-file="../../dev_docs/agents/transcripts/madp_line.yaml"}
// The transcript builds every box, runs the prism choir to take the pen, then runs draw for me,
// whose three strokes arrive over the drawing layer's own message and come alive.
```

[Open →](offline.html?file=assets/agent_transcripts/madp_line/metadata.edn)

### madp_tetra

**Four pictures as a tetrahedron.** Run the first box and CLIP turns each of four photographs (a
cat, a dog, a tiger, a car) into a point in its 512-dimensional space. The six distances between
them become the six edges of a tetrahedron that turns slowly in the view below the pictures, with
each edge's length written on it and listed in the corner. Any four points of such a space sit
exactly in three dimensions, so the picture loses nothing: here the car's three edges are the three
longest. Drop your own pictures on the slots, or drag one up from the tray. The second box puts a
sentence in the fourth slot. Its point sits far from all three pictures, even the one it describes,
and the coloured diamonds rank each point's three edges, so you can still see which picture the
sentence is nearest. The third box swaps the car for a wolf. The fourth adds a fifth picture, and
the note under its picture gives the stress, how far the best 3D fit is from the real distances.
A port of the madp tetra demo; the design notes are in `dev_docs/madp/tetra.md`.

??? aside "Not the madp page's model"
    The madp page embeds with jina-clip-v2 on a Python server. Field runs OpenAI's CLIP ViT-B/32
    through ONNX in the JVM, so the distances differ from the page's. The geometry does not depend
    on the model: four unit vectors in any dimension embed exactly in 3D. The page's `tetra2` server
    also squared its distances twice before MDS, which this port does not repeat.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/madp_tetra.png" capture="box" open-outputs="true" wait="10.0" embed=true hidden=true timeout="240" padding="12" name="gallery-madp-tetra" alt="Four photographs (a cat, a dog, a tiger and a red car) in coloured slots above a dark view of a tetrahedron with coloured spheres at its corners, each edge labelled with its CLIP distance, and a table of the six distances in the corner" macro-file="../../dev_docs/agents/transcripts/madp_tetra.yaml" capture-box="tetra"}
// The transcript builds and runs every box; this is the starter, tetra.
```

[Open →](offline.html?file=assets/agent_transcripts/madp_tetra/metadata.edn)

### mqtt_demo

The demo for [MQTT](mqtt.md), on Field's own broker: one box plays three pretend sensors, one
listens to every temperature, one plots them, and one shows a retained message. Launch the sensors
first.

[Open →](offline.html?file=assets/agent_transcripts/mqtt_demo/metadata.edn)

### mqtt_datalog_routing

Switch three links on and off in a small installation network. One box publishes MQTT
snapshots and another uses Datalog to draw the current routes and explain how the console reaches
the screen. See [Watch a route change](mqtt.md#watch-a-route-change).

[Open →](offline.html?file=assets/agent_transcripts/mqtt_datalog_routing/metadata.edn)

### dmx_lighting_demo

The demo for [Driving Lights](dmx_lighting.md), with no lighting hardware: an Art-Net receiver that
draws the universes it gets, a 200-pixel strip on a curve sent to it, an ArtPoll, and an image on an
RGBW matrix sent as sACN and received back in the same box. Launch the receiver first.

![The demo document running: an Art-Net receiver drawing two universes, a 200-pixel strip on a curve, and an sACN RGBW matrix with the universe it received](assets/dmx_lighting/demo_document_running.png)

[Open →](offline.html?file=assets/agent_transcripts/dmx_lighting_demo/metadata.edn)

### oscquery_demo

The demo for [OSCQuery](oscquery.md): one box publishes parameters, others show them as controls,
connect back to them as a remote, mirror them, animate one, and discover services on the network.
Nothing else needs to be running.

[Open →](offline.html?file=assets/agent_transcripts/oscquery_demo/metadata.edn)

### sonicpi_pattern_demo

The three boxes from [Sonic Pi](sonic_pi.md#a-document-to-open). The first turns a pattern into a
Sonic Pi program and prints it, and needs nothing installed; the second plays it; the third drives
Sonic Pi from Field's clock.

[Open →](offline.html?file=assets/agent_transcripts/sonicpi_pattern_demo/metadata.edn)

### marf_demo

**One bank of stages, read four different ways — three drawn, one heard.** A MARF *bank* is a list
of stages (a ramp, a step, a hold, an oscillation, a curve) and it has no position of its own; a
*reader* supplies the position, as a pattern of slot addresses read on a clock. The first box draws
three readers of one bank as three lanes on one shared time scale, so reading down a column compares
the same instant. The second uses two readers as the `x` and `y` of a single FLine — the path stays
coherent without the coordinates being synchronised, because both read the same material on their
own clocks. The third shows that a stage's value need not be a number: one `Vector3f` reader drawn
as its three components, the stage boundaries falling in the same places in all three lanes because
there is one stage structure carrying three values.

The fourth box is why this scene is compiled rather than replayed. It sends three readers of the
same bank into `patSpatial` as azimuth, filter cutoff and distance — pat → Dough → Steam Audio HRTF,
in realtime — so running it opens an audio device, and a `patSynth` launch outlives the box that
started it. The other three boxes would run in CI, but they stay in one document with the fourth,
because the document shows that the bank does not know whether it is being drawn or heard.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/marf_demo_readers.png" capture="box" open-outputs="true" embed=true hidden=true timeout="300" padding="12" name="gallery-marf-demo-readers" alt="Three lanes on one time scale, read from one bank of five stages: blue reads one address per stage, a ramp then oscillations; orange holds each address three stages, so its ramp and hold stretch out; green reads a fractional address and blends between slots. A legend underneath names the three readers" macro-file="../../dev_docs/agents/transcripts/marf_demo.yaml" capture-box="marf_readers"}
// The transcript builds and runs all four boxes; this is the first box's three readers.
```

[Open →](offline.html?file=assets/agent_transcripts/marf_demo/metadata.edn)

### syphon_bridge

Three boxes that move frames over [Syphon](syphon.md), the way video applications on a Mac share
pictures. *Servers on this machine* lists every Syphon server announced. *Publish an animated
picture* draws twelve circles into a `BufferedImage` every frame and publishes it as "Field pattern",
which Resolume, TouchDesigner, MadMapper or OBS can pick up. *Receive a server's frames* connects to
"Field pattern" as a client and shows its latest frame, so the round trip is visible with nothing
else installed; change the name to receive another application. macOS only, and all three need the
optional library (`./gradlew buildSyphonNative`, which needs Xcode); without it they say how to build
it and stop.

[Open →](offline.html?file=assets/agent_transcripts/syphon_bridge/metadata.edn)

### particle_video

Follow a movie as recorded moving points. The [Video particles](particle_video.md) walkthrough
shows a hand-colored serpentine dance at native resolution with 24,000 target particles, with
source and Kotlin-rendered output side by side. The reader box scrubs a portable subset of complete
trajectories and exposes identity colors and trails without a Python process. The tracking box
runs an optional cached RAFT job; prepare its environment and select the device first.
CI compiles the boxes; new inference requires that separate environment.

![Recorded particles with time, color and trail controls](assets/particle_video/field-view.png)

[Open →](offline.html?file=assets/agent_transcripts/particle_video/metadata.edn)

### morse_smale_explorer

[Morse–Smale complexes](morse_smale.md), three ways. The first box draws the ridges of a
photograph under a persistence slider. The complex is built once and the slider only re-reads it,
so dragging is instant. The second, launched, moves six hills around a 200 × 150 grid and
recomputes the field and its complex on every frame, colouring each critical point by its id; a peak
keeps its colour while it stays on the same grid cell. The third prints one saddle's four
separatrices as a table. Needs the optional native library: `./gradlew buildMorseSmaleNative`.

- Constructing the Morse–Smale complex: [`MorseSmale`](reference/graphics.md#morsesmale-kt-morsesmale) —
  [`build`](reference/graphics.md#morsesmale-kt--morsesmale--build),
  [`compute`](reference/graphics.md#morsesmale-kt--morsesmale--compute).

[Open →](offline.html?file=assets/agent_transcripts/morse_smale_explorer/metadata.edn)

### principal_curves_explorer

[Principal curves](principal_curves.md), three ways. The first box fits three noisy strands as
curves under a bending slider and draws a band around each showing how widely its points are
scattered. The second fits the green pixels of the leaf print as a branching tree. The third,
launched, moves 2000 points along a travelling wave and refines one forest five iterations a frame
to follow them, never regrowing it. Needs the optional native library:
`./gradlew buildPrincipalCurvesNative`.

- Fitting a principal forest: [`PrincipalCurves`](reference/graphics.md#principalcurves-kt-principalcurves) —
  [`fit`](reference/graphics.md#principalcurves-kt--principalcurves--fit).
- Initialising and refining the forest:
  [`PrincipalForest`](reference/graphics.md#principalcurves-kt-principalforest) —
  [`refine`](reference/graphics.md#principalcurves-kt--principalforest--refine).

![blue points scattered around three strands on a dark ground: a thin wave across the top, a broad, gently sloping band through the middle, and a narrow arc at the lower right. An orange curve runs down the middle of each, inside a translucent brown band that is narrow along the wave and the arc and several times wider along the broad middle strand. The curves stop a little short of the last points at each end](assets/principal_curves/strands.png)

[Open →](offline.html?file=assets/agent_transcripts/principal_curves_explorer/metadata.edn)

### polyvector_explorer

[Line-drawing vectorization](polyvector.md) by polyvector fields. The first box draws a pencil
sketch with a T-junction, a crossing and a wave, builds its field once, and re-traces it whenever
the pruning slider moves, drawing the field's streamlines under the curves. The second vectorizes
the edges of a photograph on a worker thread, which takes about a minute. The third turns the
vectorized sketch into geometry and treats it as such: parallel outlines, normals and a wave. Needs the optional native
library and its OpenCV, Boost and Eigen packages: the welcome page's **Optional native libraries** panel
says how, or run `./gradlew buildPolyvectorNative`.

[Open →](offline.html?file=assets/agent_transcripts/polyvector_explorer/metadata.edn)

### tracking_explorer

[Tracking features through time and scale](topology_tracking.md). The first box, launched, moves six
hills in a computed field and follows their peaks frame by frame, each with its own colour and
trail, reporting how many peaks there are and how many tracks have existed. The second follows the
dark places in a photograph across increasing blur and draws each as a circle the size of the
largest blur it survives. Needs the optional Morse–Smale library: `./gradlew buildMorseSmaleNative`.

[Open →](offline.html?file=assets/agent_transcripts/tracking_explorer/metadata.edn)

### cerf_explorer

[Cerf diagrams](topology_tracking.md#cerf-diagrams-when-the-topology-changes): the value of every
critical point of a changing field plotted against time, with the moments a pair of critical points
is born or cancels marked on it. The first box, launched, runs Gray–Scott worms and grows the
diagram as it goes. The second records 4,800 steps of spots splitting from three seeds, over a
hundred births and thousands of swaps, and scrubs a time cursor across it with a slider while the
field beside it lights up the critical points. Needs the optional Morse–Smale library:
`./gradlew buildMorseSmaleNative`.

[Open →](offline.html?file=assets/agent_transcripts/cerf_explorer/metadata.edn)

### eagle_flow_explorer

**An eagle's flight, read in two frames of reference.** A 1930s film of a golden eagle landing on a
falconer's fist, turned into a flow by tracked particles. Taken as it is, the flow's streamlines,
separatrices and critical points describe the film weaving in the gate, and sweep across the sky
around the bird. A slider removes the camera's motion, leaving only the eagle, and another scrubs
the 306 frames; the second box renders the whole clip as a movie. From
[Vector field topology](vector_field_topology.md#flow-from-old-film). Needs FFmpeg.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/eagle_flow_raw.png" capture="box" open-outputs="true" wait="8.0" embed=true hidden=true timeout="240" padding="12" name="gallery-eagle-flow" alt="A darkened frame of old film in which an eagle, wings spread, lands on a falconer's fist, covered edge to edge in pale streamlines that sweep across the sky in long curves, wrap around the bird in a tight spiral and fan out over the field below, with orange and blue separatrices running from two white saddles" macro-file="../../dev_docs/agents/transcripts/eagle_flow_explorer.yaml" capture-box="eagle_flow_live"}
// The transcript builds and runs the first box; this is frame 270 with the camera's motion kept.
```

[Open →](offline.html?file=assets/agent_transcripts/eagle_flow_explorer/metadata.edn)

### runaway_box_interrupt

**Stopping a runaway box**, in two boxes: the first spins in a loop that never ends, and Field
throws out of it after about thirty seconds (or sooner, with Interrupt Running Box); the second then
runs normally to show Field is responsive again. CI compiles it but cannot evaluate a box whose
point is that it never finishes. See [Running code](running_code.md).

[Open →](offline.html?file=assets/agent_transcripts/runaway_box_interrupt/metadata.edn)

## FieldML scenes

<!-- transcript-index: verified-by = compile -->

The demos for [FieldML and the JVM](fieldml_host_bridge.md). Each is a FieldML root with FieldML
boxes under it; the four that draw also have a Kotlin box that opens the window and renderer.

### fieldml_macro_demo

The first demo for [FieldML and the JVM](fieldml_host_bridge.md): a `prop` set in one FieldML box
and inherited by another that draws a spiral from it, Field's `println` macro expanded and called,
and the Kotlin that `prop` generates, shown as text. Run the parameter box, then the drawing box.

[Open →](offline.html?file=assets/agent_transcripts/fieldml_macro_demo/metadata.edn)

### fieldml_host_bridge_demo

[FieldML and the JVM](fieldml_host_bridge.md) in five boxes: a FieldML function rasterised by
Kotlin, a FieldML lambda passed to `FLine.transform`, host members with real types, overloads and
varargs, and named arguments with Kotlin defaults.

![a 240 by 240 raster in the viridis colourmap: concentric rings around a bright yellow centre, the rings shading out through green to deep indigo and back to teal, each ring pinched into lobes above and below the centre](assets/fieldml_host_bridge/generated_field.png)

[Open →](offline.html?file=assets/agent_transcripts/fieldml_host_bridge_demo/metadata.edn)

### fieldml_lambda_demo

FieldML lambdas the JVM calls with no cast, from [FieldML and the JVM](fieldml_host_bridge.md):
six typed callback parameters, what the type checker knows inside a lambda, and where it still
knows nothing.

[Open →](offline.html?file=assets/agent_transcripts/fieldml_lambda_demo/metadata.edn)

### fieldml_afield_four_demo

A whole Field 4 scene described from FieldML, from [FieldML and the JVM](fieldml_host_bridge.md):
a triangle on a real Vulkan device. Run the `window and renderer` box first, then the FieldML box.

[Open →](offline.html?file=assets/agent_transcripts/fieldml_afield_four_demo/metadata.edn)

### fieldml_frames_demo

A FieldML triangle that spins, driven by `eachFrame`, from
[FieldML and the JVM](fieldml_host_bridge.md). Run the `window and renderer` box first.

[Open →](offline.html?file=assets/agent_transcripts/fieldml_frames_demo/metadata.edn)

### fieldml_frames_sequence_demo

A band raised one column at a time, held, and started again in the other colour, all from one
FieldML `frames` body that waits between steps, from
[FieldML and the JVM](fieldml_host_bridge.md#waiting-inside-a-frames-body). Run
`window and renderer (FieldML)`, then `a script across frames`.

![two captures of a native Vulkan window 0.6 s apart, side by side: on the left an orange band that has risen across the left third of the window, its lower edge a sine curve; on the right the same band reaching three quarters of the way across](assets/fieldml_frames_sequence_demo/sequence-pair.png)

[Open →](offline.html?file=assets/agent_transcripts/fieldml_frames_sequence_demo/metadata.edn)

### fieldml_macro_module_demo

A scene built by calling the `moduleHere` source macro from FieldML, with a live parameter beside
it, from [FieldML and the JVM](fieldml_host_bridge.md). Run the renderer box first.

[Open →](offline.html?file=assets/agent_transcripts/fieldml_macro_module_demo/metadata.edn)

### fieldml_mesh_demo

Sixteen triangles whose vertex data a FieldML box writes every frame, from
[FieldML and the JVM](fieldml_host_bridge.md). Run the `window and renderer` box first.

[Open →](offline.html?file=assets/agent_transcripts/fieldml_mesh_demo/metadata.edn)

### fieldml_suspend_demo

A ribbon rewritten every frame by a scene with no Kotlin box: a FieldML box opens the window and
starts `Renderer.run` with `hostLaunch`, from [FieldML and the JVM](fieldml_host_bridge.md). Run
`window and renderer (FieldML)` first.

[Open →](offline.html?file=assets/agent_transcripts/fieldml_suspend_demo/metadata.edn)

## visionOS device scenes

<!-- transcript-index: verified-by = kotlinjs, execute -->

These publish to Field4Vision's autonomous Live Metal renderer. Open **Live Metal** in the visionOS
app, then run the box; the program is retained and replayed if the native client connects later. A
visionOS device or simulator is required for the image. Four of the six are Kotlin compiled to
JavaScript for the head, and CI compiles them through the real head profile; `vision_metal_cube` and
`vision_geometry_desk_preview` are JVM Kotlin and CI runs them to completion. See
[Building geometry in the headset](vision_geometry.md) for the walkthrough these are drawn from.

Read the figures here for what they are: **Preview Vision Geometry** rendering the same builder on
the Mac, so the mesh is the real packed vertex array the headset would have received, and the shading
is a stand-in two-light lambert over your vertex colours. None of them is a photograph of the device,
and none of them says anything about your MSL.

### visionos_start

The smallest complete Live Metal program, and the place to start: a cube built in
the headset by `geometry { }`, a Metal shader in the box's `msl` property, and one uniform animated on
the compositor clock.

[Open →](offline.html?file=assets/agent_transcripts/visionos_start/metadata.edn)

### vision_geometry_shapes

A tour of the geometry builder's shape primitives: cube, sphere, plane
and tube side by side in one mesh, with a shader that reads the uv the shapes write as a checker.

![Cube, sphere, plane and swept tube in one mesh, previewed side by side on a desktop](assets/vision_geometry/vision-geometry-shapes.png)

[Open →](offline.html?file=assets/agent_transcripts/vision_geometry_shapes/metadata.edn)

### vision_geometry_heightfield

The builder at its raw level: a ripple height field assembled vertex
by vertex, with normals from finite differences of the same height function and per-vertex colour
carrying relief into the shader. The shape most procedural meshes take.

![The ripple height field: a central peak, a trough ring and a decaying wave, shaded by height](assets/vision_geometry/vision-geometry-heightfield.png)

[Open →](offline.html?file=assets/agent_transcripts/vision_geometry_heightfield/metadata.edn)

### vision_geometry_animated

Rebuilding the mesh every frame, which is what separates building
geometry in the headset from shipping it over the wire: a swept tube whose spine and radius both move.

![Four frames of a helix whose winding count and radius drift, rebuilt from scratch each frame](assets/vision_geometry/vision-geometry-animated-filmstrip.png)

[Open →](offline.html?file=assets/agent_transcripts/vision_geometry_animated/metadata.edn)

### vision_metal_cube

The non-Kotlin/JS route, for comparison: JVM Kotlin publishes the shader, the
script and an explicit request for the head's built-in cube in one `visionMetal(...)` call.

[Open →](offline.html?file=assets/agent_transcripts/vision_metal_cube/metadata.edn)

### vision_geometry_desk_preview

The one on this list that needs **no headset at all**: both boxes
build a Live Metal `geometry { … }` for real (compiled to JavaScript and executed) and draw the
resulting mesh into their own output. The second is the same mesh wound backwards, so you can see what
an inside-out mesh looks like and how the preview tells you.

![The lantern built correctly: an orange sphere resting on a blue ring with grey posts, its stats line reading "winding 100% agrees with normals"](assets/vision_geometry/vision-geometry-lantern.png)

![The same ring of quads wound backwards, drawn with culling disabled, its stats line reading "winding 0% agrees with normals" in amber](assets/vision_geometry/vision-geometry-lantern-inverted.png)

[Open →](offline.html?file=assets/agent_transcripts/vision_geometry_desk_preview/metadata.edn)

## Browser-head scenes

<!-- transcript-index: verified-by = kotlinjs -->

These are Kotlin compiled to JavaScript and shipped to a **browser head**: the WebXR/Three.js page
at `/extensions/remote_ar/index.html`, which supplies THREE, Tone.js and the Field globals. The
result appears in the head, not in Field, so nothing on this page can show it. CI compiles each box
body through the real head profile its `// {{ marker }}` names; an unknown marker is a hard error
rather than a silent fallback to the wrong head. See [Kotlin in the head](kotlin_in_the_head.md) for
the profiles and [RemoteJS and WebXR](ar_reference.md) for the bound names.

### remotear_start

The starter: a `// {{ remoteAR }}` box beneath a KotlinJS language root that
adds one cube 1.2 m up and 1.5 m out and spins it on the frame clock. Open the head page yourself
first; this transcript does not open one. `onStop` runs exactly once when you relaunch, which is
what makes editing the box and launching it again a clean hot-replace rather than two cubes.

[Open →](offline.html?file=assets/agent_transcripts/remotear_start/metadata.edn)

### remotear_scene_motion

The larger of the two RemoteAR scenes: a metallic torus knot under a
directional and an ambient light, an `FLine` ring built with the transform operators
(`+ Matrix4`, `+ Vector3`, `* scalar`) and published to `stage.orbit`, and a glTF loaded and handed
to the XR animation mixer. The asset is the one thing worth reading twice. A head is a browser, so
it can only fetch over http — a path on your disk is not a URL it can reach, and `mapDirectory`,
which reads as the fix, sends a message no route in the server consumes. So the model here is the
committed CC0 Khronos ToyCar, mounted at `/sample-assets`, and this scene needs nothing you do not
already have. It carries no animation clips, so `play()` is a no-op that says so in the log; point
it at a model with clips and the mixer moves.

[Open →](offline.html?file=assets/agent_transcripts/remotear_scene_motion/metadata.edn)

### tone_synth_sequence

Computer music in the head, and self-contained in a way the other two are
not: box 1 embeds the head page in the Field document itself as an iframe, so there is no separate
browser window to arrange, and the Tone.js it plays through is vendored rather than fetched. Box 3
is `// {{ tone }}` Kotlin — a `PolySynth` into a reverb, an arpeggio scheduled on the transport at
96 bpm. One thing to know before you open it: a browser starts its `AudioContext` suspended and
resumes it only after a real user gesture, so `Tone.start()` has to follow a click *inside* the
head, and the box is named to say so. There is nothing to hear in a headless build, so CI compiles
this one and stops there.

[Open →](offline.html?file=assets/agent_transcripts/tone_synth_sequence/metadata.edn)

## Graphics scenes

<!-- transcript-index: verified-by = compile -->

These are scenes that, when run, open a **native Vulkan window**, so the live image is a desktop
window, not an embedded frame. All but one build their own `Window` + `Renderer`; `mega_texture_wall`
takes its renderer from an `agent_graphics_context` parent, for the reason its own entry gives, and
so is the one here that is not offered as a starting point. The figures
here are captures of that window, taken by the docs capture pipeline from these transcript files
(`capture="native-window"`). Where an entry
carries none, there is no such capture: run the scene yourself and grab its window with a follow-on
`native-screenshot` backdoor command (with `--with-playwright`).

### shader_line_counts

**Which lines of a shader run, and how often.** A ring of stones in still water at sunset, drawn by a fragment shader that walks a
ray from every pixel. Open "the stones" on its fragment property and turn on live line heat: each line shows how many times a
frame reaches it, and one line that was meant to run is grey. Light the pixels that reach a line, from the editor or from the box
"which pixels, from code". "a sum you can check" counts a compute shader beside the same sum in Kotlin. Needs a GPU.

[Open ↗](offline.html?file=assets/agent_transcripts/shader_line_counts/metadata.edn) ·
Walkthrough: [which lines ran](field_probes.md#which-lines-ran)

### plane_maps_gpu

**One map for lines and for pixels, while it moves.** Vermeer's *Girl with a Pearl Earring* lies in a marbling bath. A fragment
shader combs and swirls the painting, and lines traced from it go through the same map and stay on its edges. Drag in the
window to pull a stick through the paint, and right-click to drop ink. Three more boxes put a hand-coloured film of 1896 inside itself for
ever: run "the film", "inside itself" and "the screens". Needs a GPU.

[Open ↗](offline.html?file=assets/agent_transcripts/plane_maps_gpu/metadata.edn) ·
Walkthrough: [the same map in a shader](imaging_examples.md#the-same-map-in-a-shader)

### lines_into_pictures

**A spiral that turns into a portrait.** One long spiral of light winds outwards in a window. Its lines bend until they have crowded together wherever
Vermeer's *Girl with a Pearl Earring* is bright, let go, and do it again for Abraham Lincoln. The shader draws only the spiral; the pictures are in the map.
Drag in the window to pull a stick through the lines, and right-click to take it back. Three more boxes draw portraits as FLines: run "on paper" for
one line of dark ink, "after another map" for a combed one with sliders, and "a page of words" for a page of writing. The window needs a GPU.

<video controls muted loop playsinline preload="metadata" src="assets/plane_maps/lines_into_pictures.mp4" width="720" height="848" style="max-width:100%;height:auto;aspect-ratio:720/848" aria-label="A spiral of fine cream lines on black bends and bunches until it is Vermeer's Girl with a Pearl Earring, relaxes into a plain spiral, and then becomes Abraham Lincoln"></video>

[Open ↗](offline.html?file=assets/agent_transcripts/lines_into_pictures/metadata.edn) ·
Walkthrough: [drawing with the map](optimal_transport.md#drawing-with-the-map) and
[the shader](imaging_examples.md#a-picture-as-a-map-in-a-shader)

### pins_in_a_picture

**A painting on a sheet of card, held by three pins.** Vermeer's *Girl with a Pearl Earring* leans from side to side because one pin in her turban moves, and the
rest of the sheet follows. Gold lines traced from the painting go with it. Drag a pin, click anywhere else on the painting to put in another, and
right-click one to take it out. Run "a film" to put a dancer of 1896 on the sheet instead. Needs a GPU.

[Open ↗](offline.html?file=assets/agent_transcripts/pins_in_a_picture/metadata.edn) ·
Walkthrough: [a sheet held by pins](imaging_examples.md#a-sheet-held-by-pins)

### keyframe_shader_mix

**A box's fragment shader as a code key, blended on the GPU.** Two keys hold orange stripes and a
blue disc for the same quad. Under `MIX` the key at t = 0.5 becomes one generated shader that runs
both `main` bodies and mixes their output by the `keyframeBlend` push constant, so the native window
shows both looks at half strength. A second box prints what `STATIC`, `RUNTIME` and `MIX` make of a
numbers-only pair, a structural pair and a pair whose interfaces differ, which `MIX` refuses.

Walkthrough: [A shader's GLSL as a code key](keyframer_examples.md#a-shaders-glsl-as-a-code-key).

[Open ↗](offline.html?file=assets/agent_transcripts/keyframe_shader_mix/metadata.edn)

### keyframe_rectsl_scene

**A RectSL scene as a code key.** Two keys hold three narrow red bars and seven wide blue bars. Under
`STATIC` the key at the `t` slider is the scene with its numbers and colours written in, so the
native window shows five purple bars half way between the two. A second box prints what `STATIC`,
`RUNTIME` and `MIX` make of a numbers-only pair and of a pair where one scene has an extra rect.

Walkthrough: [A RectSL scene as a code key](keyframer_examples.md#a-rectsl-scene-as-a-code-key).

[Open ↗](offline.html?file=assets/agent_transcripts/keyframe_rectsl_scene/metadata.edn)

### gpu_reaction_diffusion

**The GPU reaction–diffusion catalogue to play with.** [Many rules on the GPU](alife_examples.md#many-rules-on-the-gpu)
as five boxes. The renderer box opens the window. The rule box runs one rule from the catalogue
(Gray–Scott unless you change its first line) as many steps a frame as the GPU allows, with a slider
for every parameter, a button for every preset, and a brush under the left mouse button. The
measure box reads the state back and prints its `morphology()`. The search box tries a dozen random
parameter pairs, scores each from `morphology()` and leaves the rule on the best. The gallery box
tiles every rule into the window at once.

![Eight reaction-diffusion tiles from the GPU catalogue in one window: a Gray–Scott labyrinth and hex spots, Barkley spiral waves, spot lattices, blobs, and a colour-coded Ginzburg–Landau phase field with spiral cores](assets/alife_examples/gpu-rd-gallery.png)

[Open →](offline.html?file=assets/agent_transcripts/gpu_reaction_diffusion/metadata.edn)

### bonded_organisms

[Bonded-particle organisms](alife_examples.md#13-bonded-particle-organisms) after
[ALIEN](https://github.com/chrxh/alien) as four boxes: worms built from genome strings, their cells
joined by springs and their muscle bonds beating a travelling wave through a viscous medium, stepped
in a Vulkan compute shader. The renderer box opens the window. The world box grows the organisms on
the CPU with `BondedWorld`, uploads them and steps them on the GPU. The draw box beneath it draws
cells and bonds straight from the GPU buffers. The check box freezes the GPU world after 600 steps
and compares every cell with the CPU reference stepped 600 times. Edit a genome in the world box and
re-run it to change the creatures.

[Open →](offline.html?file=assets/agent_transcripts/bonded_organisms/metadata.edn)

### discrete_energy

[Discrete optimisation by energy descent](discrete_energy.md) with `DiscreteEnergy`, after Hoover,
Blayney and Whittington ([arXiv 2611.17309](https://arxiv.org/abs/2611.17309)). The renderer box
opens the window. The Sudoku box states the puzzle with `allDifferent` and draws its same-digit
cost image. The descent box runs mean-field descent of that energy in a Vulkan compute shader, one
step per frame, then finishes the board with Gibbs sweeps. The check box compares 40 GPU steps
with 40 CPU steps. The learned box fits the same energy to solved grids, and its image matches the
stated one. Three more boxes each state a problem in a few lines and animate it as it settles:
N-queens, colouring a nearest-neighbour graph, and a travelling-salesman tour.

![A 12 by 12 chequerboard with twelve gold queens, one in each row and column, none sharing a diagonal; above it the caption 0 attacks](assets/discrete_energy/queens.png)

[Open →](offline.html?file=assets/agent_transcripts/discrete_energy/metadata.edn)

### satellites

**SGP4 passes and the whole satellite catalogue on the GPU.** Four boxes: a week of passes over
Chicago for five satellites, charted on the CPU; a renderer; an Earth box drawing coastlines, a
graticule and the ISS's ground track, bright where Chicago sees it; and about 15,000 satellites
from the bundled CelesTrak snapshot, each moved by a Kepler solve in the vertex shader every frame.
Fly the camera with the keyboard in the window. See [Satellites and Orbits](satellites.md).

[Open →](offline.html?file=assets/agent_transcripts/satellites/metadata.edn)

### renderer_browsing

**The Vulkan renderer opened in `column(...)` and `tree(...)`**, in three boxes: a renderer and its
window, a triangle beneath it, and a box that browses the renderer. Open render → modules → the
triangle's module to see its pass, shaders, meshes and bindings, and cpu for span timings; the cards
refresh about once a second while the renderer runs. See
[Browsing the renderer](visualizers.md#browsing-the-renderer).

[Open →](offline.html?file=assets/agent_transcripts/renderer_browsing/metadata.edn)

### flow_grain

A bounded pool of scrolling fluid tiles, flow-oriented grain, smoothed-velocity particle
strokes and a color/motion RTT. Each shader is an editable box. Execute **Reset** to restart
contents at a frame boundary without replacing GPU resources; launch **Profile** for a
repeatable camera path in the existing CPU/allocation timeline. See
[Flow grain and motion](flow_grain.md) for the storage contracts and controls.

![World-space grain curls around obstacles; thin velocity strokes cross the flow and a rotating white marker writes motion coordinates.](assets/flow_grain/flow.png)

[Open →](offline.html?file=assets/agent_transcripts/flow_grain/metadata.edn)

### openxr_eye_intersection

A white wire cube at the closest-approach midpoint of the two real
per-eye gaze rays, with a 3 cm maximum gap and explicit LOCAL-to-world conversion. A translated,
30-degree-yaw world origin and a hold control make coordinate mistakes visible when you move your
head. The EXT combined ray is drawn separately because one ray cannot determine depth. macOS
renders the reference grid and cubes without simulating eye data; hardware validation needs an
eye-tracking headset whose OpenXR runtime reports each eye. See [the coordinate walkthrough](openxr_eye_intersection.md).

[Open →](offline.html?file=assets/agent_transcripts/openxr_eye_intersection/metadata.edn)

### splat_sequence_streaming

4D splat video: a sequence of PlayCanvas `.compressed.ply` files
played as fifteen simultaneous sources arranged in a ring around the viewer, all decoded into **one**
GPU buffer. On a 15-file frame of 309,555 splats, reading each file and re-packing it takes 59 ms
against a 41.7 ms budget at 24 fps, while `readRaw` +
`GaussianSplatRenderer.packInto` (straight from the quantized payload to the 16-float layout, written
absolutely into the mapped buffer) takes 22 ms, and 27 ms including a back-to-front CPU sort of the
whole frame. Three things in it are not the obvious choice. The ring is fifteen *rotations* and no
translation, because each capture is a depth map from a camera at the origin and so already sits
1–1.6 in front of its own origin. Per-source transforms are baked at decode for +8%, because the
per-file linear map folds into a congruence the covariance already computes, which is what rules out
a matrix palette here. And `SplatTransport.advance()` returns false on the six display frames in seven
where the resolved source frame did not move, so scrubbing a shot costs nothing until it crosses a
frame boundary. Needs your own frames: the box prints how to make them and stops if the directory is
absent, rather than shipping somebody's capture as a fixture.

[Open →](offline.html?file=assets/agent_transcripts/splat_sequence_streaming/metadata.edn)

### splat_shader

The madp splat-shader demo: a few lines of GLSL run once per Gaussian splat per frame and may
rewrite its centre, radii, colour and rotation (`pos`, `scales`, `rgba`, `quat`, with `index` and
`t` to read). Each box's compute tab is just those lines between `#include "splat/insert"` and
`#include "splat/end"`, and its code hands the module and a cloud to `SplatShader`. A passthrough on
the icosphere shell leads; six of the demo's inserts follow, one on each of its procedural clouds
(pulse rings, dissolve, gravity well, fern veins, lichen tangle, xray shell), and a last box runs
scanlines over the ToyCar model, read with `SplatSet.fromGltf` as one disc per vertex. Each launches
into the same window with the demo's turn, size and trail controls; the gravity well starts with
its trail on, each frame laid over a fading copy of the last. The insert runs in a compute pass
ahead of the depth sort, so a dissolve that throws splats outward is sorted where they went.
Moving splats in the vertex shader instead would draw many neighbouring pairs in the wrong order.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/splat_shader_passthrough.png" capture="native-window" native-wait-frames="90" trim-native=true wait="3.0" embed=true hidden=true timeout="300" name="gallery-splat-shader" alt="The icosphere shell in the native window: a sphere of about a thousand small glowing splats on black, coloured by longitude from cyan on the left through chartreuse at the front to red and orange on the right, with the far side's violet splats showing between the near ones" macro-file="../../dev_docs/agents/transcripts/splat_shader.yaml" capture-box="splat_renderer"}
// The transcript builds every box and launches the renderer and the passthrough.
```

- Generating the example splat clouds:
  [`ProceduralSplats`](reference/renderers.md#proceduralsplats-kt-proceduralsplats) —
  [`coralBranches`](reference/renderers.md#proceduralsplats-kt--proceduralsplats--coralbranches),
  [`fernPlume`](reference/renderers.md#proceduralsplats-kt--proceduralsplats--fernplume),
  [`icosphereShell`](reference/renderers.md#proceduralsplats-kt--proceduralsplats--icosphereshell),
  [`nautilusShell`](reference/renderers.md#proceduralsplats-kt--proceduralsplats--nautilusshell),
  [`phyllotaxisBloom`](reference/renderers.md#proceduralsplats-kt--proceduralsplats--phyllotaxisbloom),
  [`torusBraid`](reference/renderers.md#proceduralsplats-kt--proceduralsplats--torusbraid).

[Open →](offline.html?file=assets/agent_transcripts/splat_shader/metadata.edn)

### mega_texture_wall

A directory of images as one wall, behind a virtual texture the **GPU**
drives: the fragment shader takes `dFdx`/`dFdy` of the image's
own UVs, so it knows how many pixels across it is being drawn at, and `atomicMax`es the level it
wants into a feedback buffer. A frame later the CPU reads that buffer, and that read is the entire
input to its decoding, residency and eviction — it is never told where anything is, how large it
looks, or whether it is on screen at all. On 1640 film frames the ladder runs from 15×7 base pages
to a top page of 1920×798 — a whole source frame — and dollying in walks each image up it and
evicts it again on the way out. The ceiling that stops the last step thrashing is computed from two
measured numbers and nothing else: how many images want a level, and how many pages that level has.

A page arriving does not snap in. It fades over the page it replaces across ten frames, or over the
image's own mean colour when there was no previous page — which is the pop worth removing, since
every image in a cold start makes it. Only upgrades fade: a level lost to eviction has to snap,
because its pixels belong to another image by the time the page table stops naming them.
`config.crossfadeFrames = 0` turns it off.

Worth opening for the shape as much as the subject. The wall's geometry is arithmetic on
`gl_InstanceIndex` — six vertices, one instance per image, no vertex buffer at all — and both
shaders are box properties with `{{ mega.all }}` interpolated into them, so the sampling, the layout
and the LOD policy are all editable with `alt/option-r` rather than buried in Kotlin. Flip
`showResidentLevel` in the fragment shader to watch residency directly: red is the base level, green
is a full source frame, and flying at the wall turns it green ahead of you. The library is
`afield/graphics/texture/mega/`, reached from a box through `megaTextureHere { folder(…) }`.

Needs a graphics parent, so replay `graphics_renderer_launch` first, and point the `folder(…)` line
at images of your own — which together are why this one ships no starting point.

### gpu_probe_bench

A bench for asserting things about compute shaders. Four boxes: a renderer, because
Field 4 has no headless mode and a compute-only dispatch still needs a window for the device
to exist; the whole `GpuProbe` idiom on one screen; the pressure-projection chain a GPU fluid
actually runs — divergence, twelve Jacobi sweeps, project — graded cell by cell against a closed
form written in Kotlin; and a deliberate half-dispatch, so a reader can watch the sentinel fire and
read what it says. Every assertion prints the measured value beside the floor it is compared
against. [`GpuProbe`](reference/graphics.md#gpuprobe-kt-gpuprobe)
provides [`stage`](reference/graphics.md#gpuprobe-kt--gpuprobe--stage-2),
[`arm`](reference/graphics.md#gpuprobe-kt--gpuprobe--arm) and
[`verdict`](reference/graphics.md#gpuprobe-kt--gpuprobe--verdict). Change `sweepPairs` in the
chain box (two Jacobi sweeps per pair) and relaunch. Compare the maximum divergence left after
projection in the printed table.

Registered `COMPILE_ONLY` — box 1 opens a window — so what CI holds is that all four box bodies
still compile against Field's real K2 import set. The numbers are asserted separately, by the
`four.gpu-probe.pressure-chain` and `four.gpu-probe.self-check` FIELD_TESTs.

[Open →](offline.html?file=assets/agent_transcripts/gpu_probe_bench/metadata.edn)

### buffer_paint_gpu

**Paint into a GPU simulation's storage buffer by hand.** [Painting into a GPU buffer](visualizers.md#painting-into-a-gpu-buffer)
as two boxes: a renderer, and the reaction-diffusion engine running Gray-Scott, which draws into
the native window and takes edits into its own buffers through `rd.edit { }`. Turn on
the drawing layer (Alt+D) and draw over the *gpu buffer* frame: a freehand stroke paints, a
rectangle blurs what is under it, an ellipse erases, and an arrow from inside a rectangle copies it
to where the arrow ends. Each gesture becomes a `BufferCanvas` edit on the mapped buffer, and the
shader evolves the next frame from it.

[Open →](offline.html?file=assets/agent_transcripts/buffer_paint_gpu/metadata.edn)

### outline_field_gpu

**A drawn outline becomes a live field in a GPU simulation.** [A drawn outline as a field](visualizers.md#a-drawn-outline-as-a-field)
as four boxes: a renderer, a compute box running Gray-Scott that reads a wall buffer of signed
distances, a draw box showing state and outline in the native window, and a box that adds a star
outline from code. The outlines are closed `FLine`s; `signedDistance2D()` and `BufferCanvas.sample`
write their field into the storage buffer, and the pattern grows only inside them. A closed
freehand stroke over the *walls* frame (Alt+D) adds another outline while it runs; an ellipse clears
the drawn ones.

![a Gray-Scott pattern in the native window that fills only a circle, a rectangle and a five-pointed star drawn in orange; outside the outlines is dark, and the stripes inside follow each edge](assets/visualizers-outline-field-gpu.png)

[Open →](offline.html?file=assets/agent_transcripts/outline_field_gpu/metadata.edn)

### fline_coverage_gpu

**FLines filled into a GPU buffer with exact coverage.** [An outline filled into a buffer](visualizers.md#an-outline-filled-into-a-buffer)
as three boxes: a renderer, a box that fills and strokes `FLine`s into a storage buffer with
`BufferCanvas.fill` and `stroke` (non-zero in one channel, even-odd in the other), and a draw box
whose fragment shader shows both side by side in the native window. A closed freehand stroke over
the *mask* frame (Alt+D) is filled into the buffer while it runs; an ellipse clears the drawn ones.

[Open →](offline.html?file=assets/agent_transcripts/fline_coverage_gpu/metadata.edn)

### gezira_gpu_winding

**Gezira's winding rasteriser on the GPU.** [WindingSpans on the GPU](afield_four_graphics.md#gezira-gpu)
as two boxes: a renderer, and a box that rasterises a pentagram, two overlapping circles and a
square with a same-way hole under both fill rules with `GeziraGpu`, one compute invocation per pixel
row, then draws the GPU coverage, the CPU's `Gezira.rasterize` beside it and their difference
magnified 100,000 times, and prints the largest difference.

[Open →](offline.html?file=assets/agent_transcripts/gezira_gpu_winding/metadata.edn)

### gezira_gpu_tiger

**The Ghostscript tiger through Gezira on the GPU, live.** [The tiger on the GPU](afield_four_graphics.md#gezira-gpu-tiger)
as four boxes: a renderer, a box that hands the tiger's FLines once to
`GeziraGpuScene` and turns and zooms its transform every frame, a draw box that shows the image in the
native window, and a box that reads one frame back beside the CPU's `GeziraSvg.render` and their
difference.

![The SVG tiger drawn on the GPU beside the CPU Gezira render, with a near-blank tenfold difference panel and a readout of 304 paths, 13344 curves, largest per-channel difference 0.0185](assets/afield_four_graphics/gezira-gpu-tiger.png)

[Open →](offline.html?file=assets/agent_transcripts/gezira_gpu_tiger/metadata.edn)

### fline_gpu_layers

**A changing list of FLines on the GPU.** [A changing list of FLines](afield_four_graphics.md#fline-layers)
as boxes: a renderer; "FLine layers", which owns an `FLineLayers` and a `Camera` and uploads the list
once a frame, re-packing only lines whose content changed; "strokes", "fills" and "points", each a
`moduleHere` pipeline with its shaders in its own properties, drawing one layer in one draw; two
alternative stroke boxes, "stroke lines" (hardware lines) and "strokes, joined" (each run
antialiased as one shape), which replace "strokes" by name when launched; and a spatial rules world
whose drawing becomes the list every frame.

[Open →](offline.html?file=assets/agent_transcripts/fline_gpu_layers/metadata.edn)

### engraved_terrain_3d

**An engraved map draped over a 3D terrain.** The Corsica plate from
[engraved maps](engraved_atlas.md#the-same-terrain-in-3d) on the Vulkan renderer: a renderer;
"atlas layers", which owns an `FLineLayers` and the shared `Camera`; "terrain", a `Mesh` of the
heightmap coloured in the heightened style and lit from the north-west, with a slider from bare
paper to full colour; "draped plate", which lifts the engraving onto the surface; and "strokes",
which draws it. Needs a GPU.

![Corsica in 3D, green and ochre relief with dark hachures lying on the slopes and ripple lines on the sea](assets/engraved_atlas/terrain3d.png)

[Open ↗](offline.html?file=assets/agent_transcripts/engraved_terrain_3d/metadata.edn) ·
[Walkthrough](engraved_atlas.md#the-same-terrain-in-3d)

### shaded_relief_3d

**Corsica as a solid relief block.** [In three dimensions](engraved_atlas.md#in-three-dimensions)
on the Vulkan renderer: a renderer and "relief block", a mesh from `reliefBlock` whose top is
textured with the CPU shaded relief. Drag to orbit, with sliders for the sun and for turning the
block. Needs a GPU, and downloads the zoom 11 terrain tiles (98) on first run.

![Corsica as a solid block, shaded relief on top and striped earth walls](assets/engraved_atlas/relief_block.png)

[Open ↗](offline.html?file=assets/agent_transcripts/shaded_relief_3d/metadata.edn) ·
[Walkthrough](engraved_atlas.md#in-three-dimensions)

### gpu_state

A stateful GPU simulation: 40,000 particles whose positions and velocities live in a
ping-ponged pair of device-local buffers and are never uploaded after frame one. A renderer box, a
compute box whose force law is a live `stack.auto` StackSL slot you can retype while it runs, and a
draw box reading the same allocation. The companion page is [GPU State](gpu_state.md).

![40,000 GPU particles held on a noise field, warm where the field is fast and cool where it is slow, with density voids where it diverges](assets/gpu_state/particle-field.png)

[Open →](offline.html?file=assets/agent_transcripts/gpu_state/metadata.edn)

### closures_still_life

**A still life made of Kotlin lambdas, edited without a recompile.** Every petal, pear and orange is a
shape and a colour written as Kotlin closures; the shader calls them at each pixel and reads the numbers they captured
from a buffer. Two boxes hold the scenes, small boxes beneath them add the dahlia, its heart and leaves, the cloth, the fruit
and the candle, and "room" draws both and prints how often it has been compiled. Change the number of petals or the lean of a
pear and run that box. Needs a GPU. The companion page is [Closures on the GPU](closures_on_the_gpu.md).

![A framed picture of a pink dahlia above a table with a striped cloth, two pears, a bowl of oranges and a lit twisted candle](assets/closures_on_the_gpu/still-life.png)

[Open →](offline.html?file=assets/agent_transcripts/closures_still_life/metadata.edn)

### closures_brush_strokes

**A windy evening in seventeen thousand brush strokes, each one a pair of Kotlin closures.** "sky", "hills" and "wheat"
each add thousands of strokes to one list, and "canvas" paints them from the top down, looking only at the
few that lie near each pixel. Change `gust` in "wheat", move one of the `lights` in "sky", or change a palette, and run
that box: the strokes follow, with no recompile. "the shader, written out" shows the GLSL that Field makes of the closures.
Needs a GPU. The companion page is
[Closures on the GPU](closures_on_the_gpu.md#thousands-of-drawings).

![A painted evening: a deep blue sky swirling round an orange moon and stars, over dark hills and golden wheat with red poppies](assets/closures_on_the_gpu/brush-strokes.png)

[Open →](offline.html?file=assets/agent_transcripts/closures_brush_strokes/metadata.edn)

### keyframe_autosweep

An overnight explorer of a keyframe space. A renderer, a rig whose live state is ten keyframe lanes,
the sweep, and a box for the morning after. Each pass draws two or three keys from a directory,
blends them at random weights — sometimes past either end of the hull they span — applies the blend,
and hands a fresh directory to a `suspend` callback that renders a still and a short clip into it,
beside the blended key as ordinary key JSON and a manifest of what went in at what weight. Twelve
renders here, at about 8,300 an hour on an M-series laptop, so the box finishes while you watch; the
sweep it is a scale model of runs until the disk floor, the clock or the morning stops it. Two of its
ten lanes need handling of their own, because they are the two a blend cannot simply average: `palette`
is a name with no midpoint, so it is taken whole from one parent and the manifest records which, and
`grid.visible` is an `Int` driving CPU-authored geometry, which an extrapolated blend can push
outside its own range — where the target clamps it and the key keeps the number, so the archive still
records the point that was visited. The morning box needs no renderer at all: an archive describes
itself. The companion page is [Sweeping saved keyframes overnight](keyframe_autosweep.md).

[Open →](offline.html?file=assets/agent_transcripts/keyframe_autosweep/metadata.edn)

### threebox

A self-contained renderer + compute + draw particle system: a renderer box that owns
the `Window`/`Renderer` and pumps the loop, a compute box that simulates 100k particles into a
`buffer_reference` buffer it publishes as a prop, and a draw box that reads that buffer and renders.
The capture below is this transcript instrumented on [Field probes](field_probes.md).

![100k soft-quad particles drawn as a glowing galaxy in a native Vulkan window](assets/field_probes/particles-galaxy.png)

[Open →](offline.html?file=assets/agent_transcripts/threebox/metadata.edn)

### demo_document

The [demo document](demo_document.md): one canvas showing most of what Field does. A palette pushes
`petals` down to three connected boxes, one holding two nested boxes; a three.js gyroid and an editable
FLine flower sit in output panels; a renderer streams a turning spiral into a box's panel and runs a
compute shader a Field probe plots; a keyframe curve plays with its playhead running; a box draws inline
visualizers when its editor is open; a time slider waits to be scrubbed across four cues; and a notes box
draws on the drawing layer over all of it. Its film plays behind the home page, and the feel benchmark
times the replay.

<video controls muted loop playsinline preload="metadata" src="assets/demo_document/film.mp4" width="1280" height="720" style="max-width:100%;height:auto;aspect-ratio:1280/720" aria-label="The demo document filmed in Field's desktop app. It opens on the whole canvas, then glides to a palette box and drags one of its children, whose connection follows; orbits a white gyroid in a three.js panel; drags two points of a pink editable flower; holds on an orange and blue spiral streamed from Vulkan into a box's panel beside a probe's blue histogram; adds a key to a keyframe curve and drags it while the playhead runs; drags a red time slider across four cue boxes, whose coloured bars appear as it passes; draws a white loop on the drawing layer; and opens a box's editor, where a histogram, a history and a summary draw beside the code. It ends on the whole canvas again"></video>

[Open →](offline.html?file=assets/agent_transcripts/demo_document/metadata.edn)

### four_pass_chain

A **heterogeneous, multi-resolution** post-process chain in three boxes: a
renderer, a grid of lit spheres, and one `addPassChain(...)` call that reduces the scene to a half and
then a quarter, blurs the cheap small image with two aperture discs, and composites back at full
resolution. Six passes, each with *its own* resolution, where `Bundle.addShaderEffect` sizes every
pass target to its source. Run the third
box and it prints the plan first: every pass with its resolved size, which sampler reads which earlier
pass, which passes share a target, and the memory cost against one full-resolution target per pass.
Then edit the three `setPush` numbers under it and run again — the discs widen or narrow and the
composite crossfades with no pipeline rebuild and no target reallocated. Widening `aperture-far`
*lowers* the frame's high-frequency energy rather than raising it, because a wider disc spreads a
fixed amount of light and dims the whole image. `dev_docs/FOUR_PASS_CHAIN.md` is the
write-up, and `tools/run_field_tests.py --id four.pass-chain.smoke` is the same layer driven headlessly
with assertions on the pixels.

[Open →](offline.html?file=assets/agent_transcripts/four_pass_chain/metadata.edn)

### four_barrier_timeline

The aperture chain from `four_pass_chain`, with two more boxes under the renderer that show what a
frame asks the GPU to wait for. **capture** records three frames of pipeline barriers, and
**timeline** draws one of them: a column per barrier call, a square per barrier, and grey rules for
the work in between. Underneath is a strip with the calls a render graph would issue. Run capture,
then timeline. Set `BarrierRecorder.batchImageBarriers = false` and run both again to see the frame
before `RenderToTexture` batched its attachment transitions. **carry** turns on
`BarrierRecorder.carryPostRenderBarriers` (run it again to turn it off) and records again; run
timeline after it to see the calls fall from 83 to 44 with the picture unchanged. The numbers are in
[the barrier recorder notes](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/BARRIER_RECORDER.md).

[Open →](offline.html?file=assets/agent_transcripts/four_barrier_timeline/metadata.edn)

### four_simulation_chain

Two GPU **simulations** declared as pass chains: a Stam stable fluid you paint into by dragging in the
window, and a jump flood distance transform of a shape you move around, inset into a corner of the
frame. The companion to `four_pass_chain`, for state that carries between frames: a fluid's velocity
field this frame is a function of the velocity field *last* frame. A pass can declare itself
persistent, which gives it a ping-pong target
whose previous frame any pass can read, including a pass that runs *earlier* in the list: `fluid-advect`
is first and reads `fluid-velocity`, which is second to last. The fluid is twenty-seven passes — advect,
curl, force, divergence, a twenty-pass Jacobi pressure solve, projection, dye advection — and the Jacobi
sweep is a pass chain in the most literal sense, each iterate reading only the one before it and the
fixed divergence. Turn `vorticity` down to `0f` and back to watch the one term that separates a smear
from something that behaves like fluid; drop `iterations` to `4` and the dye starts piling up and
thinning out rather than going unstable, because a velocity field with residual divergence creates and
destroys mass. `dev_docs/FOUR_PASS_CHAIN.md` is the write-up, and
`tools/run_field_tests.py --id four.simulation-chain.smoke` is both chains driven headlessly — the jump
flood against exact ground truth, and the fluid against the one thing no plan can check: with the input
switched off, the picture has to keep changing.

![Cyan dye swirling through the GPU fluid, with blue and gold signed-distance bands inset at the upper right](assets/transcript_gallery/simulation-chain.png)

[Open →](offline.html?file=assets/agent_transcripts/four_simulation_chain/metadata.edn)

### four_summary_pyramid

A **summarised quadtree over a raster**, declared as one pass chain: three drifting, rotating blobs, a
2×2 reduction pyramid that carries mergeable statistics instead of colour, and an overlay that draws
what each cell of the tree knows as a centroid and an ellipse. The structure comes free — a 2×2
reduction has a parent for every four cells and one cell at the top, which *is* a complete quadtree,
with no nodes, no pointers and no build step that can disagree with the data. What differs from the
downsample pyramid in `four_pass_chain` is what a cell carries: weight, value mean, value variance and
occupancy on one plane, the spatial moments `Σwx, Σwy, Σwx², Σwy²` on another, and `Σwxy` with the two
extremes on a third. From the last two, `covariance = E[ppᵀ] − E[p]E[p]ᵀ`, so every cell has an
orientation and an anisotropy: an adaptive cell stops saying "occupied" and starts carrying a crude
geometric model of what is inside it. Every channel is a per-cell *mean* rather than a sum, which is
what keeps the whole tree inside the range a readback can show and costs nothing, because centroid,
covariance, mean and variance are all ratios in which the cell's area cancels. What the window shows
is an **adaptive cut**, not a level: the descent starts at depth 1, stops wherever a cell already
describes its contents well enough, and draws the cells it stopped at — so the empty quadrants stay
whole and the blobs' boundaries are resolved six levels down. Without a criterion a consumer reads one
level, and one level of a pyramid is a grid; with one, a descent turns out to be a pass chain in the
same literal sense a Jacobi sweep is, two passes per level at two different resolutions because the
decision lives at the tree's scale and the drawing at the picture's. Turn `threshold` and the whole
cut coarsens or refines on the next frame with nothing rebuilt.
`dev_docs/FOUR_PASS_CHAIN.md` is the write-up, and
`tools/run_field_tests.py --id four.quadtree-chain.smoke` compares it against **closed forms** — a
linear ramp has an exact mean, variance, centroid and spatial variance at every level, so the pyramid
is checked against arithmetic rather than against a previous render.

![A dark frame divided into quadtree cells of many sizes. The empty regions are left as large
squares, a quarter and an eighth of the frame across; three pale blobs lying on a diagonal are
wrapped in bands of progressively smaller cells, stepping down six levels at their edges. Inside
every occupied cell a cyan ellipse and a white centroid dot mark what that cell's statistics say
about its contents, and the ellipses in the elongated blobs lean the way the blob
does](assets/summary_quadtree/raster-cut.png)

[Open →](offline.html?file=assets/agent_transcripts/four_summary_pyramid/metadata.edn)

### four_morton_quadtree

The same three planes of statistics, produced from a **moving point set** by a completely different
pipeline: Morton codes, a sort, one level of nodes found by bracketing prefixes in the sorted array,
and then literally the same reduction ladder as `four_summary_pyramid` — one Kotlin function called
twice, so a consumer cannot tell which producer made a summary. Quantise a point into a `2^depth` grid
and interleave the bits of its cell coordinates and its code *is* its path down the tree, two bits per
level; sort the codes and every node's points are a contiguous range, so a node needs no pointers and
no contents, only `(first, count)`. Two things a fragment chain cannot do shape the rest. It cannot
scatter, so the sort is the gather form of the same answer — each element counts how many precede it,
then each slot picks up the element whose rank it holds, two passes and exact, quadratic where a radix
sort is linear. And it cannot scan or compact, so boundary detection is asked *per node* rather than
per element: a node knows its own prefix, because its prefix is the Morton code of its own
coordinates, and finds its range with two binary searches. Nothing here is persistent — the points
move and the codes, the sort, the ranges and every level are rebuilt from nothing each frame. It ends
in the same adaptive cut as its companion, under the one criterion an occupancy quadtree cannot
express: refine where the mass is *narrower than the cell holding it*, which needs the second
moments. The smoke test puts a point at every texel centre of a raster and finds the twelve summary
channels bit-identical between the two producers, and checks that the cells a cut chose tile the
frame exactly.

![The same kind of cut over a point set. Most of the frame is a handful of large empty cells; two
teal-tinted cells a quarter of the frame across each hold one cluster drawn with its ellipse — one
round, one leaning — and around a third, tighter cluster the cells step down through three more
levels into small squares. Every cell edge meets its neighbours exactly, because the cells a
descent stops at tile the frame](assets/summary_quadtree/point-cut.png)

[Open →](offline.html?file=assets/agent_transcripts/four_morton_quadtree/metadata.edn)

### implicit_trails

How do you get a particle to follow a line it hasn't reached yet? Launch **press**,
**coastlines**, **currents**, then **ink**. In **currents**, try turning **along** down to
zero, leaving just the pull towards the edge. The 8,192 trails are drawn with Vulkan.
[Painting along a contour](chain_implicit_painting.md) takes the field apart.

![Pale particle trails round three rectangular islands](assets/implicit_painting/trails.png)

[Open →](offline.html?file=assets/agent_transcripts/implicit_trails/metadata.edn)

### implicit_painting

Launch **press**, **coastlines**, **currents**, **deposits** and **wash**. Try **compare**
to see what happens when you mix the colours before or after the light passes through the
paint. Launch **printmaking** to take a [wet impression](chain_implicit_painting.md#take-a-print)
with a broad brush and a fine one. Requires Vulkan and [native paint](watercolor.md).

![Three views of one current, from separate marks to mixed pigment](assets/implicit_painting/compare.png)

[Open →](offline.html?file=assets/agent_transcripts/implicit_painting/metadata.edn)

### pigment_shaders

**Two simulations drawn in paint, on black or on paper**, by shaders that include
[Field's paint pigments](watercolor.md#paint-in-a-shader). Launch **press**, run **palette** and
**paper**, then launch **ink** and **ink sheet** for two paints carried by moving water, or **slime** and
**slime sheet** for three kinds of slime mould whose trails mix. While either is running, press **on black** or
**on paper** in **palette** to change what they paint on. The other buttons there change the
pigments, the colour picker makes one of your own, and the sliders change how strong the paint is and
how much of it gathers in the paper's hollows. The two watercolour palettes need the paper: they
[all but vanish on black](watercolor.md#on-black). Requires Vulkan and [native paint](watercolor.md).

![Winding, branching lines of turquoise, yellow and coral paint on black. They run beside one another in loops, and are green where turquoise and yellow cross](assets/watercolor/shader-slime.png)

[Open →](offline.html?file=assets/agent_transcripts/pigment_shaders/metadata.edn)

### aperture_playground

The same multi-resolution idea as `four_pass_chain`, taken apart into eight boxes you
can edit one at a time: a renderer, a full-resolution `RGBA16F` source of lines and point sprites, a
½ and a ¼ reduction, two circular-aperture filters (4/10 px, then 24 px), a screen composite, and a
last column of analytic point sprites. One shader pair and at most one resource per box, so editing
a shader and re-executing *that* box is the whole edit loop, and the two reduction helpers are
nested inside the source box with their shaders still visible rather than hidden behind it.

Two things in it are the reason to read the code. The source's four channels are four **light
bands**, at radii 0, 4, 10 and 24 px — which means alpha is carrying light rather than coverage, so
every intermediate filter has to run with `blend = false` or the band is composited away; that is
the mistake this file is shaped to make visible. And the last column computes the disc-and-aperture
overlap *analytically*, with no texture and no blur pass at all, so the filtered columns beside it
have something exact to be wrong against. The composite's `sharp / blur / guide` mix is one shared
`Vec4` the paint box also writes, so it is a number to edit rather than a pipeline to rebuild. The
renderer is on the ordinary launch/stop controls, and
[Aperture playground](aperture_playground.md) is the walkthrough.

![Four rows of lines and discs, progressively broader and dimmer from top to bottom, rendered through Field's editable aperture passes; an analytic sprite column is on the right](assets/aperture_playground/aperture.png)

[Open →](offline.html?file=assets/agent_transcripts/aperture_playground/metadata.edn)

### spin_glass

A 2D Edwards–Anderson spin glass, Vulkan-compute accelerated. A renderer box, a
"metropolis update" compute box (checkerboard / red-black Monte Carlo over Ising spins with
cosine simulated annealing, updating in-place buffers), a "measure" compute box (probes
`vec2(spin, energy)` per site so the stats card's x-mean is the magnetization and y-mean the energy
per spin), and a "lattice view" draw box whose fragment shader colours each cell. Demonstrates a
`renderer → update → measure → view` publish/read chain and a red-black update in two half-sweeps,
with `computeBarrier()` between them and `computeBarrier(graphics = true)` before the view reads the
spins. The lattice size must be positive and even; after changing it, rebuild update, measure and
view.

[Open →](offline.html?file=assets/agent_transcripts/spin_glass/metadata.edn)

### lattice_boltzmann_cylinder

A **lattice Boltzmann fluid** in a wind tunnel, with a cylinder in the way. Three boxes: a renderer
that opens its own window, a fluid box that builds a [`ShaderLatticeBoltzmannSystem`](reference/alife.md#alife-lbm-kt-shaderlatticeboltzmannsystem) and publishes it as
`lbm`, and a cylinder box beneath it whose fragment shader draws into the fluid's control texture: a
solid disc, walls top and bottom, and stripes at the left edge that release dye and hold the wind
steady. Within a minute or so the wake behind the cylinder starts shedding a von Kármán vortex
street, shown as vorticity. Assign `lbm.settings.previewMode` from another box to see the dye, the
speed or the velocity instead. The fluid box's `fragment` tab is the collision-and-streaming rule. The
same two boxes are lessons 10 and 10b of `canonical_graphics`;
[A fluid: lattice Boltzmann](afield_four_graphics.md#lattice-boltzmann) walks through them.

![Vorticity behind a white cylinder in a dark wind tunnel: the flow divides round it and the shear layers behind it have rolled up into a street of alternating orange and blue vortices](assets/afield_four_graphics/10-lattice-boltzmann.png)

- Installing and controlling the fluid simulation:
  [`ShaderLatticeBoltzmannSystem`](reference/alife.md#alife-lbm-kt-shaderlatticeboltzmannsystem) —
  [`addControls`](reference/alife.md#alife-lbm-kt--shaderlatticeboltzmannsystem--addcontrols),
  [`controlsParameters`](reference/alife.md#alife-lbm-kt--shaderlatticeboltzmannsystem--controlsparameters),
  [`installInto`](reference/alife.md#alife-lbm-kt--shaderlatticeboltzmannsystem--installinto).

[Open →](offline.html?file=assets/agent_transcripts/lattice_boltzmann_cylinder/metadata.edn)

### box_of_smoke

**Smoke in a closed box**, by the stable-fluids method with a real pressure solve. Three boxes: a
renderer that opens a portrait window, a smoke box that builds a [`ShaderSmokeSystem`](reference/alife.md#alife-smoke-kt-shadersmokesystem) and
publishes it as `smoke`, with sliders for the pressure sweeps, buoyancy, vorticity confinement and
the view, and a measure box beneath it (not launched by the transcript) that reads back one frame's
velocity before and after the projection and tabulates the divergence of both for a sweep of Jacobi
counts. Launch the measure box to see how far each count gets, cold and warm-started. The smoke
box's `fragment` tab is the velocity step.
[Smoke in a box: a pressure solve](afield_four_graphics.md#box-of-smoke) walks through it.

![Billowing grey smoke filling most of a dark box, fed by a bright jet near the floor](assets/afield_four_graphics/box-of-smoke.png)

- Building and measuring the smoke:
  [`ShaderSmokeSystem`](reference/alife.md#alife-smoke-kt-shadersmokesystem) —
  [`installInto`](reference/alife.md#alife-smoke-kt--shadersmokesystem--installinto),
  [`measureDivergence`](reference/alife.md#alife-smoke-kt--shadersmokesystem--measuredivergence).

[Open →](offline.html?file=assets/agent_transcripts/box_of_smoke/metadata.edn)

### smoke_flow_topology

**The skeleton of the smoke's flow.** The renderer and smoke box of `box_of_smoke`, and a topology
box beneath the smoke that lets the plume rise, reads its velocity back with `smoke.readFlow()` at
three moments and once before the pressure solve, and draws the critical points and separatrices of
each, blurred by three cells, over the density. It prints how many points each has with and
without the blur, and how long the readback took.
[Flow from a simulation](vector_field_topology.md#flow-from-a-simulation) walks through it.

![Four dark panels of rising smoke with orange and blue separatrices looping around the centres of its rolls](assets/vector_field_topology/smoke.png)

- Reading the flow back:
  [`readFlow`](reference/alife.md#alife-smoke-kt--shadersmokesystem--readflow),
  [`SmokeFlow`](reference/alife.md#alife-smoke-kt-smokeflow).

[Open →](offline.html?file=assets/agent_transcripts/smoke_flow_topology/metadata.edn)

### forest_fire

A **forest fire** on the GPU, in a square window. A renderer box, a forest box that builds a
[`ShaderForestFireSystem`](reference/alife.md#alife-fire-kt-shaderforestfiresystem) and publishes it as `fire`, and a fire-starter box beneath it whose fragment
shader keeps two points lit in the fire's ignition texture, one red and one green. Burnt trees
recover, so each point sends out a train of ragged rings, one per recovery time, and where the two
trains meet they interleave. Red recovers faster, so its rings come more often. The forest box's
`fragment` tab is the spreading rule. The same two boxes are lessons 11 and 11b of
`canonical_graphics`; [A forest fire](afield_four_graphics.md#forest-fire) walks through them.

![A square forest crowded with ragged concentric rings of red and green fire, the two trains interleaved where they have met](assets/afield_four_graphics/11-forest-fire.png)

- Installing and feeding the forest-fire simulation:
  [`ShaderForestFireSystem`](reference/alife.md#alife-fire-kt-shaderforestfiresystem) —
  [`addFireInput`](reference/alife.md#alife-fire-kt--shaderforestfiresystem--addfireinput),
  [`fireInputParameters`](reference/alife.md#alife-fire-kt--shaderforestfiresystem--fireinputparameters),
  [`installInto`](reference/alife.md#alife-fire-kt--shaderforestfiresystem--installinto).

[Open →](offline.html?file=assets/agent_transcripts/forest_fire/metadata.edn)

### gpu_physarum

**Physarum on the GPU**: a million agents on a `TrailField`, in a square window. A renderer box; a
slime box that builds a two-species [`ShaderPhysarumSystem`](reference/alife.md#alife-physarum-gpu-kt-shaderphysarumsystem) and publishes it as `physarum`, its
`vertex` tab holding the agent rule; a weather box that sets the trail's wind and half-life and the
agents' jitter while it runs; and a reset box that empties the trail and scatters the agents again.
Amber and cyan transport networks form within a few hundred frames, each species avoiding the
other's trail. [A million agents on the GPU](alife_examples.md#a-million-agents-on-the-gpu) walks
through the slime box.

![Two interleaved transport networks, one amber and one cyan, made of rounded filaments that avoid each other](assets/alife_examples/physarum-gpu.png)

- Installing the GPU slime-mould simulation:
  [`ShaderPhysarumSystem`](reference/alife.md#alife-physarum-gpu-kt-shaderphysarumsystem) —
  [`installInto`](reference/alife.md#alife-physarum-gpu-kt--shaderphysarumsystem--installinto).

[Open →](offline.html?file=assets/agent_transcripts/gpu_physarum/metadata.edn)

### gpu_stigmergy

**Several species on one stigmergy field**, on the GPU. A renderer box; a slime box that builds a
three-species [`ShaderPhysarumSystem`](reference/alife.md#alife-physarum-gpu-kt-shaderphysarumsystem) whose `attraction` matrix makes each species follow its own
trail and avoid the others', so they pack a `TrailField` into an amber, cyan and pink labyrinth; a
followers box whose 20,000 `TrailFollowers` climb amber and flee cyan, beading the amber roads in
white; a chase box that rewrites the deposit and attraction matrices live so the cyan species
lays the amber species' scent; and a reset box.
[Several species on one field](alife_examples.md#several-species-on-one-field) walks through the
slime and followers boxes.

![Amber, cyan and pink roads packed into a labyrinth whose colours never cross, the amber ones beaded with small white particles](assets/alife_examples/stigmergy-species.png)

- Installing the GPU slime-mould simulation:
  [`ShaderPhysarumSystem`](reference/alife.md#alife-physarum-gpu-kt-shaderphysarumsystem) —
  [`installInto`](reference/alife.md#alife-physarum-gpu-kt--shaderphysarumsystem--installinto).

[Open →](offline.html?file=assets/agent_transcripts/gpu_stigmergy/metadata.edn)

### gpu_physarum_networks

**Physarum as a transport-network designer**, on the GPU, after Tero et al. (*Science*, 2010). A
map box draws a frame named "network" on the drawing layer with twelve food sources as dots in it; a
slime box reads the dots through `notation.space` as `ShaderPhysarumSettings.food` and follows hand
edits with `notation.onChange`, so drawing or dragging a dot moves the food while 4000 agents
contract into a network between the dots; a measure box reads the trail back every 120 frames,
extracts the network with `TransportNetwork.extract` and prints its cost against the minimum
spanning tree, stretch and fault tolerance beside the MST and Delaunay controls, with a slider for
the trail's half-life; and a reset box.
[Drawing the food](alife_examples.md#drawing-the-food) walks through the map and slime boxes.

- Installing the GPU slime-mould simulation:
  [`ShaderPhysarumSystem`](reference/alife.md#alife-physarum-gpu-kt-shaderphysarumsystem) —
  [`installInto`](reference/alife.md#alife-physarum-gpu-kt--shaderphysarumsystem--installinto).

[Open →](offline.html?file=assets/agent_transcripts/gpu_physarum_networks/metadata.edn)

### fern_iterated_systems

**Fern**, the classroom demo of iterated systems, on the GPU. Each system is tens or hundreds of
thousands of particles, each stepped by one rule every frame and plotted after every step into a
picture that fades a little each frame, so their visits pile up into fine glowing dust. A renderer
box, then four systems beneath it: the **Barnsley fern** (four affine maps chosen at random, the
chaos game, launched when the scene opens), the **Lorenz attractor** (a continuous chaotic flow,
projected from 3D and coloured by height), a **flame-style IFS** (each map followed by a swirl,
handkerchief or spherical variation, shown as log density), and the **Sierpinski triangle** (the
smallest chaos game). Each system box's `compute` tab holds the rule as six GLSL functions,
`initParticle`, `step`, `project`, `shouldDraw`, `color` and `pointSize`; its code sets the
viewport, the background, the particle count and the fade, and shows sliders for fps, steps,
fade and exposure. Launch another system box to switch to it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/fern_iterated_systems_barnsley.png" capture="native-window" native-wait-frames="120" trim-native=true wait="30.0" embed=true hidden=true timeout="400" name="gallery-fern-iterated-systems" alt="The Barnsley fern in the native window: a tall green frond of fine glowing dust on black, its leaflets built of smaller leaflets, the lowest left one turning yellow-green" macro-file="../../dev_docs/agents/transcripts/fern_iterated_systems.yaml" capture-box="fern_renderer"}
// The transcript builds every box and launches the renderer and the Barnsley fern.
```

[Open →](offline.html?file=assets/agent_transcripts/fern_iterated_systems/metadata.edn)

### particles_sketchbook

**Particles**, the classroom particle sketchbook, on the GPU. The world starts empty: drag in the
renderer window and particles are painted in along the stroke, and four hooks decide what they
do. A renderer box, then seven sketches beneath it: **boids ribbon** (three schools flocking along
a noise flow, launched when the scene opens), **spring mesh** (neighbours knit into a web of
springs), **predator wake** (a hunter only `draw()` shows cuts through a flock), **bounce house**
(gravity, walls and ball collisions), **sine garden** (orbits, clumping and sinusoidal forcing),
**pendulum bloom** (particles tethered to where they were painted) and **vortex brush** (rings that
follow the pointer). Each sketch box's `compute` tab holds the demo's hooks as GLSL, `spawn`,
`eachPair`, `update` and `draw`, run once for every particle each frame over a neighbour grid, with
the demo's helpers by the same names (`flock`, `clump`, `spring`, `collide`, `link`, `springTo`,
`oscillate`, `bounce`, `wrap`, `ring`, ...); its code holds the demo's `init()` world settings and
shows a trail slider, pause and reset. Launch another sketch box to switch to it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/particles_sketchbook_boids.png" capture="native-window" native-wait-frames="90" trim-native=true wait="8.0" embed=true hidden=true timeout="300" name="gallery-particles-sketchbook" alt="Boids ribbon in the native window: a few hundred small glowing dots on near-black, gathered into loose schools in cyan, green, yellow and pink, with faint threads between close neighbours of the same school" macro-file="../../dev_docs/agents/transcripts/particles_sketchbook.yaml" capture-box="particles_renderer"}
// The transcript builds every box and launches the renderer and boids ribbon.
```

[Open →](offline.html?file=assets/agent_transcripts/particles_sketchbook/metadata.edn)

### madp_boids

**boids**, the classroom flocking sketchbook, on the GPU. A flock is written as a spec: kinds of
boid, each with a count, speed limits, a field of view, a look and a list of steering rules, and
every boid's acceleration is the sum of its rules' Reynolds steering forces. A renderer box, then
seven flocks: **murmuration** (the three classic rules, colour by heading, the pointer as a hawk,
launched when the scene opens), **hawks** (predators that chase, eat and rest), **fireflies** (two
swarms seeking moving points, glowing where trails cross), **ink** (a noise flow field on paper
that keeps every stroke), **bait ball** (a mill of sardines blown open by sharks), **two tribes**
(a mixed flock sorting itself by colour) and **conga** (one hand-written rule that makes chains).
Each flock box's code is the spec and its compute tab says how the boids look; the controls are
the page's fps, steps, trail and fade, with pause, reset, a metrics card and an inspector that
shows what one boid sees. Launch another flock box to switch to it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/madp_boids_murmuration.png" capture="native-window" native-wait-frames="90" trim-native=true wait="8.0" embed=true hidden=true timeout="300" name="gallery-madp-boids" alt="Murmuration in the native window: several hundred small arrows on near-black, gathered into drifting flocks, each flock one colour because colour follows heading, mostly violet, blue and pink with one green flock heading the other way, with short fading trails behind them" macro-file="../../dev_docs/agents/transcripts/madp_boids.yaml" capture-box="boids_renderer"}
// The transcript builds every box and launches the renderer and murmuration.
```

[Open →](offline.html?file=assets/agent_transcripts/madp_boids/metadata.edn)

### recstl_playground

A one-stop [RectSL](rectsl_examples.md) playground: a Window + Renderer, a
hackable `#rectsl` snippet, and transport controls (play / loop / speed / time-scrub) published in
the box's output area. Edit the `rectsl` string and re-run to change it live.

[Open →](offline.html?file=assets/agent_transcripts/recstl_playground/metadata.edn)

### rectsl_dataviz

A loadable demo of the RectSL data-visualization family: a viridis colour-bar
legend built with `array` + `colormap`, and a bar chart whose heights and colours are both bound to a
numeric list via `data` / `normalize` / `bars`, animated in with a staggered eased `->alpha`.

[Open →](offline.html?file=assets/agent_transcripts/rectsl_dataviz/metadata.edn)

### rectsl_plot_axes

A loadable demo of the RectSL plotting layer: a shared coordinate `->domain` +
`->frame` with `axes` (rules, nice-number ticks, numeric labels drawn as rect numerals, gridlines) and
three series overlaid in the one domain (an `area`, a `line`, and `points`) plus a `colorbar` and a
discrete swatch `legend`.

[Open →](offline.html?file=assets/agent_transcripts/rectsl_plot_axes/metadata.edn)

### rectsl_musicality

A RectSL scene on a musical clock, and nothing in it is written in seconds:
the wall declares `->tempo 120` and `->beats-per-cycle 4`, and the tracks are written in
mini-notation. The identity it demonstrates: a RectSL track is `sample(t)`
and a pattern is `events(arc)`, both pure functions of time, so a pattern *is* a track, and a pattern
event carries an onset and a real duration, so an event *is* a life window. `pat` is `array` indexed
by rhythm instead of by ordinal: it spends its subdivision on *when*, where `strip` spends it on
*where*. A kick on `"bd*4"` drops in on an ease-out and fades; hats are a Euclidean 5-in-16 ring;
`->every` keeps both versions of a track and chooses per sample. See the *Musicality* section of
[RectSL examples](rectsl_examples.md) for the same program as video, where the rhythm is legible.

![One frame of the scene: five mint dashes of the sixteen-slot hat ring, caught part-way through the turn a saw drives, a salmon square kick mid-fall, and the score strip as a blue rule along the bottom](assets/rectsl/rectsl-musicality-four-to-the-floor.png)

[Open →](offline.html?file=assets/agent_transcripts/rectsl_musicality/metadata.edn)

### rectsl_sdf_live

The drawn counterpart to `rectsl_glsl_sdf`: the same lowering, but the emitted
`scene()` goes into a generated fullscreen-triangle pipeline and is drawn per pixel, so the trade
becomes visible. Distance buys outlines and glows at any width, `smin` blending *between* rectangles,
boolean ops, per-pixel normals and sub-frame motion blur, in exchange for fill, material and z
order, because `min` is union and a union has no layers. The look is one of eight presets (`fill`,
`outline`, `glow`, `contours`, `relief`, `blend`, `carve`, `motion-blur`); this one ships on `relief`.
The box keeps one footgun, with a note on it: a top-level `val fragment` in a box is a
script *property*, so naming the shader source `fragment` self-assigns the receiver's empty
`fragment` and hands shaderc nothing, which reports itself as "Desktop shaders for Vulkan SPIR-V
require version 140 or higher": a message about nothing. Hence `fragmentSource`.

![A RectSL scene drawn as a distance field under the relief look: six rotating squares lit by per-pixel normals over a plain union](assets/rectsl/rectsl-sdf-relief.png)

[Open →](offline.html?file=assets/agent_transcripts/rectsl_sdf_live/metadata.edn)

### imgui_vr_panel

[Dear ImGui as an in-VR panel](imgui_vr_panel.md), in two editable boxes: one creates the renderer;
the other builds a side-by-side stereo target, the panel and a mouse-driven mock controller.
The ImGui frame goes into a 2048×2048 render-to-texture, onto a world-space quad 1.5 m out, rendered
once per eye, so the panel has real stereo depth rather than being pasted flat, and the packed
side-by-side image is blitted to the desktop window. **No headset required**: the mouse aims the ray
and clicking presses. On Windows and Linux the same image feeds real eye swapchains, which this
transcript does not exercise.

![The full packed side-by-side stereo frame: the ImGui panel rendered twice, one per eye, against black](assets/imgui_vr_panel/imgui-vr-panel.png)

- Building the stereo panel scene:
  [`ImGuiVrPanelDemo`](reference/examples.md#imguivrpaneldemo-kt-imguivrpaneldemo) —
  [`build`](reference/examples.md#imguivrpaneldemo-kt--imguivrpaneldemo--build).

[Open →](offline.html?file=assets/agent_transcripts/imgui_vr_panel/metadata.edn)

### external_browser_surface_macos_smoke

The receiver half of a web UI on a VR texture, exercised
against real macOS GPU objects: an IOSurface-backed render target becomes a Mach send right, is
looked up through the same port path an Electron producer must use, imported through
`VK_EXT_metal_objects`, and copied into a stable sampled image. The box reads that resident image
back as `32,128,223` and accepts only a `PRESENTED` release that arrived after the graphics fence.
CI compiles the graph on every OS; the tracked backdoor replay is the live macOS test. It is an
integration probe rather than a welcome-screen starting point, so no materialized document is
offered here.

### iosurface_ring_roundtrip_smoke

Both of Field's macOS IOSurface paths, on the IOSurfaces the
`field-encode` helper really allocates. The video streamer renders a known colour into its ring and
the helper encodes it; the box then reads each ring IOSurface on the CPU and expects `223,128,32`.
Ring slot 0 is then handed to the browser receiver as a Mach send right and read back from the
resident image as `32,128,223`, after a `PRESENTED` release. It runs on either Mac driver: MoltenVK
imports each IOSurface as the backing of a Vulkan image, and KosmicKrisp, which cannot, imports its
pages as a buffer and copies one frame per tick. CI compiles the graph; the backdoor replay is the
live test, and needs `native/field-encode` built. An integration probe, not a starting point.

### external_browser_surface_linux_smoke

The Linux receiver and transport proof: a real dma-buf
crosses processes with SCM_RIGHTS, keeps its DRM modifier and per-plane layout, imports into Vulkan,
and is copied into Field's stable resident texture before its lease is released. It also exercises
the opt-in CPU bitmap fallback used while Chromium's Linux shared-texture export can announce an
unfilled buffer. CI compiles the graph everywhere; the live replay belongs on a Linux Vulkan host.
Like the macOS half it is an integration probe rather than a starting point, so no materialized
document is offered.

### field_ui_browser_texture

The end-to-end version: a hidden Electron window opens this Field
document, emits Chromium's accelerated offscreen `paint` textures, and transfers their IOSurfaces
to Field as Mach rights. Field imports each image into Vulkan, copies it into a stable sampled
texture, draws that texture on a full-window mesh, and only then releases Electron's paint lease.
The result is Field's own live canvas and boxes recursively visible inside Field's native renderer;
the native window's input is routed back to Chromium, and launch proves a page-to-Field-to-JavaScript
promise round trip. The published `browserControl` property is the live navigation, input,
evaluation, and raw-CDP handle. The default path never uses a screenshot or CPU bitmap; Linux also
offers an explicit readback/upload fallback while the upstream empty-dma-buf issue remains. Run the
renderer box first, then the panel box.

![Field's live canvas, two running transcript boxes and their connection sampled from Chromium onto a Vulkan mesh](assets/browser_texture/field-ui-on-texture.png)

[Open →](offline.html?file=assets/agent_transcripts/field_ui_browser_texture/metadata.edn)

### youtube_mouse_keyboard_browser

The desktop interaction proof: a full YouTube watch page
rendered directly into a matching 1280×720 native Field window. This path does not synthesize a VR
controller. GLFW mouse motion, buttons and wheel are mapped across the aspect-identical texture into
Chromium CSS pixels; key up/down, modifiers and text input come from the same physical keyboard.
That makes the EU consent controls, search field and player usable exactly as ordinary browser UI,
while Electron continues to play page audio.

![A complete live YouTube watch page rendered into a native Field Vulkan window](assets/puppet_browser/youtube-desktop.png)

[Open →](offline.html?file=assets/agent_transcripts/youtube_mouse_keyboard_browser/metadata.edn)

### youtube_kaleidoscope

The proof that the browser texture is ordinary native graphics data,
not a rectangular desktop-share layer. The transcript accepts the EU consent page and starts the
real YouTube `HTMLVideoElement`, then feeds the fully composited 1280×720 tab to 224 independently
animated Vulkan triangles. Each shard rotates and drifts in the vertex stage; its fragment stage
chooses a different angular fold, mirrors the browser image, separates RGB samples, and draws a
barycentric glass edge. The live replay confirms the video clock is advancing and that Chromium
considers the hidden tab audible.

![A live YouTube page folded and colour-separated across 224 animated triangular Vulkan shards](assets/puppet_browser/youtube-kaleidoscope.png)

Walkthrough: [Chromium as a native Field surface](puppet_browser.md).

[Open →](offline.html?file=assets/agent_transcripts/youtube_kaleidoscope/metadata.edn)

### youtube_vr_browser

The usable layer built on that transport: a full YouTube watch page, not
an embed or screenshot, rendered at 1280×720 onto a 1.6 m × 0.9 m quad 1.7 m ahead. It is rendered
once per eye at real stereo depth. The controller ray supplies hover and trigger clicks for the EU
consent flow and player controls; thumbstick or trackpad scrolls, and the physical keyboard can type
into Chromium. Electron continues to play the page's audio. Without a headset the desktop window
shows the same side-by-side scene and its mouse supplies the controller ray.

![A full YouTube browser panel rendered for the left and right eyes in a side-by-side stereo Field window](assets/puppet_browser/youtube-stereo.png)

[Open →](offline.html?file=assets/agent_transcripts/youtube_vr_browser/metadata.edn)

### webrtc_shader_jam

The classroom shader jam from Field. One box publishes a fragment shader as a WebRTC stream
named `login/field-shader`, and another lists who is publishing and draws the stream it picks on a
quad in the renderer's window. After `WebRTCNetwork.join(url)` once, Field signs in to that
aaaframe class in its own window and remembers it; a browser ShaderTrinket then receives the Field
box like any classmate, and Field can show any student's Publish. Before joining, the receiving box
shows its neighbour's stream through Field's own relay. Needs the Field Electron app.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/webrtc_shader_jam.png" capture="native-window" capture-profile="macos-electron" native-wait-frames="90" trim-native=true wait="25.0" embed=true hidden=true timeout="400" name="gallery-webrtc-shader-jam" alt="Field's renderer window showing the stream the publishing box sends over Field's own relay: a three-lobed flower of blue-violet petals ringed by teal and green bands with dark outlines, filling a 16 by 9 frame on black" macro-file="../../dev_docs/agents/transcripts/webrtc_shader_jam.yaml" capture-box="webrtc_renderer"}
// The transcript builds and launches all three boxes; on Field's own relay the receiving box shows the publishing box's
// stream.
```

The same box receiving a browser ShaderTrinket's stream through aaaframe:

![Field's renderer window showing a stream from a browser ShaderTrinket: pink and yellow petals in a tall frame centred on black](assets/webrtc/field-receives-shadertrinket.png)

Walkthrough: [WebRTC Streams](webrtc.md).

[Open →](offline.html?file=assets/agent_transcripts/webrtc_shader_jam/metadata.edn)

### light_a_drawing

A dark house in a window, lit by [Radiance Sweeping](drawn_light.md) on the GPU as you play. **Drag the lamp** through
the rooms, or drag anywhere else to draw a wall or a strip of coloured glass; twenty moths fly to the light
and fourteen beetles run from it, each reading `light.at` where it stands. Sliders set the exposure,
softness and bounces. *Light the drawing layer* is a second scene to launch instead of the house: it
draws a tree under a moon with `notation`, and lights whatever you add with ++alt+d++.

<video controls autoplay loop muted playsinline style="width: min(100%, 660px);">
	<source src="assets/drawn_light/house.mp4" type="video/mp4">
</video>

[Open →](offline.html?file=assets/agent_transcripts/light_a_drawing/metadata.edn)

### drawn_currents

**Currents you can draw.** Twelve boxes. Nine need no renderer: a line that pulls a tray of ink along it, its
streamlines, a disc carried down a stream, a pond with an island, two pairs of eddies that slip through each other, Vermeer's *Girl with a
Pearl Earring* repainted along a flow fitted to her, the same girl **painted again and again from her own painting**, a sheet to draw on with ++alt+d++, and a tray with
two eddies to **pull about by hand**. The other three open a window of 65,536 grains of dust; **drag in it to draw a current**.

<video controls autoplay loop muted playsinline style="width: min(100%, 660px);">
	<source src="assets/drawn_currents/dust.mp4" type="video/mp4">
</video>

Walkthrough: [Draw a Current](drawn_currents.md).

[Open →](offline.html?file=assets/agent_transcripts/drawn_currents/metadata.edn)

### direct_lighting

A floor and three boxes lit by one animated rectangle, using Fabricate's raster G-buffer and a
compute ray query for each shadow sample. Switch the original renderer, unshadowed lighting and
opaque ray-query shadows without restarting. Controls expose sample budget, radiance, light phase,
effect weight and diagnostics; the native window has a keyboard camera. The independent GPU smoke
compares 8-sample ensembles against 256-sample references and checks transforms and shader rollback.
After the optional SDK build, the same [direct-lighting scene](direct_lighting.md) adds real RTXDI
initial, temporal and spatial resampling, multiple stable-ID lights, reference comparison and history controls.
The scene renders at 1280 × 720; surface-guided reconstruction is enabled, with a switch back to raw lighting.

![Direct lighting with sixteen area emitters](assets/direct_lighting/rtxdi-reconstructed.png)

[Open →](offline.html?file=assets/agent_transcripts/direct_lighting/metadata.edn)

### virtual_shadow_maps

The [fabricated renderer](fabricate_renderer.md) with `StandardRenderer.Config(virtualShadows = true)`:
an 8192² virtual shadow map in 128² pages over four clipmap levels, with only the pages the visible
pixels need allocated from a 32 × 32 physical pool and rendered. It needs the `agent_graphics_context`
renderer above it. One frame shows the fixed 1024² shadow map, the virtual one and `debugView`,
which tints each pixel by the level and physical page its shadow came from, side by side. Move the
camera close to the contact edge: the fixed map shows a staircase and the virtual map stays sharp.
Method after the GPU Zen 3 chapter on [virtual shadow maps](https://graphics-programming.org/blog/virtual-shadow-maps).

![The same contact shadow three ways: a fixed shadow map with a staircase edge, a virtual shadow map with a smooth edge, and the debug view tinting each page](assets/fabricate-virtual-shadows.png)

[Open →](offline.html?file=assets/agent_transcripts/virtual_shadow_maps/metadata.edn)

### crosslight_hull_shadows

The [fabricated renderer](fabricate_renderer.md#crosslight-hull-shadows) with
`StandardRenderer.Config(crosslightShadows = true)` over a 60 m field of pillars and rings. It needs
the `agent_graphics_context` renderer above it. Sliders swing the sun and change the hull's warp
knee, a checkbox switches to the plain shadow map in the same atlas, and the debug view tints each
pixel by the hull face its shadow came from or insets the packed atlas. Method after FirstFinal
Studio's [Crosslight Hull](https://firstfinal.studio/media/demos/crosslight-hull/index.html) explainer.

![A field of pillars at sunset, long shadows streaking across the floor](assets/fabricate-crosslight-sunset.png)

[Open →](offline.html?file=assets/agent_transcripts/crosslight_hull_shadows/metadata.edn)

### open_dlss_nr

Draw animated ink in an editable Field fragment shader, pass it through OpenDLSS-NR at
tone 0 / structure 10, then grade the result independently. Three labeled 768 × 768 panels
keep the source visible. The **record clip** child exports six seconds of consecutive GPU frames
from the live study. Source and grading work without the optional native dependency.
See [Neural image rendering](open_dlss_nr.md) for preparation, all scene code and the captured video.

![Field shader source, native NR and graded output](assets/opendlssnr/study.png)

[Open →](offline.html?file=assets/agent_transcripts/open_dlss_nr/metadata.edn)

### open_dlss_nr_cubes

Rasterize two rotating colored cubes on a checkerboard plane, with thin crossing bars, a moving
camera and light. Compare SOURCE, OpenDLSS-NR at tone 0 / structure 10, and independently graded
output in three labeled 768 × 768 panels. Both shaders are editable; **record clip** captures
six seconds at 30 fps from the live GPU targets. Source and grading work without the optional backend.
See [Neural image rendering](open_dlss_nr.md) for the complete scene code and video.

![Rasterized cubes, native NR and graded output](assets/opendlssnr/cubes.png)

[Open →](offline.html?file=assets/agent_transcripts/open_dlss_nr_cubes/metadata.edn)

### neural_reconstruction

Compare the unmodified source, native-resolution DLAA, and two DLSS Super Resolution modes at
1920 × 1080. Thin crossing geometry, textured surfaces and moving highlights expose edge behavior;
a second scene adds flat colors, procedural animation and particles. Edit the box's vertex/fragment
shaders and reload transactionally. The Starting Point works in source mode without the optional NGX
library. See [Neural Reconstruction](neural_reconstruction.md) for setup and measured comparisons.

[Open →](offline.html?file=assets/agent_transcripts/neural_reconstruction/metadata.edn)

### ray_reconstruction

Compare raw RTXDI, Field's spatial filter, spatial filtering plus DLAA, and Ray Reconstruction at
1920 × 1080. A moving light, camera cuts and instance edits expose the difference between denoising
and temporal reconstruction. Requires the optional NGX and RTXDI builds.
See [Ray Reconstruction](ray_reconstruction.md).

[Open →](offline.html?file=assets/agent_transcripts/ray_reconstruction/metadata.edn)

### optical_flow

Turn two images into a GPU motion field, inspect vectors and matching cost, and drive a feedback
image with the result. The known-translation setting verifies direction and pixel units; deformation
makes a more exploratory instrument. Uses the NVIDIA optical-flow engine where the device has one, and
Field's portable shader flow everywhere else, macOS included.
See [Optical Flow](optical_flow.md).

[Open →](offline.html?file=assets/agent_transcripts/optical_flow/metadata.edn)

### optical_flow_pingpong

Render one editable shader into `PingPongRenderToTexture`, compare the previous and latest frames,
then sample the resulting motion texture in a second `moduleHere()` box. Pause and reset make the
frame ordering visible. Runs on either optical-flow backend.
See [Optical Flow](optical_flow.md#keep-the-previous-frame-with-ping-pong).

![One editable shader, retained previous/current frames, and the motion texture sampled by another module](assets/optical_flow/pingpong.png)

[Open →](offline.html?file=assets/agent_transcripts/optical_flow_pingpong/metadata.edn)

### learned_shader

Render a user-trained RGB function using ordinary arithmetic or cooperative vectors. Compare it with
the original and an amplified error view, then reload frozen weights at a frame boundary. An
additional **editable learned material** box samples the fixed network output in its own GLSL;
stop the comparison box before launching it, then edit its fragment with **Reload Shader**.
Requires the optional Slang shader build. See [A Learned Shader Function](learned_shader.md).

[Open →](offline.html?file=assets/agent_transcripts/learned_shader/metadata.edn)

### learned_from_module

Capture the output of an editable `moduleHere()` shader, train a small network in a separate CPU
process, and compare the original with its learned replacement and error view. The model learns
screen coordinates and one parameter; all other scene state stays fixed.

[Open →](offline.html?file=assets/agent_transcripts/learned_from_module/metadata.edn)


### path_tracing_camera


A keyboard-controlled perspective camera with subpixel antialiasing
and thin-lens depth of field. The middle sphere stays sharp while the nearer and farther spheres
blur; focus follows the camera target unless a distance is supplied.

![A sharp gold sphere at the focus plane between a blurred near red sphere and distant blue sphere, over a checkerboard](assets/path_tracing/camera.png)

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_camera/metadata.edn)

### path_tracing_materials

Plastic, polished gold and rough metal under a sunset environment.
The [path tracer](path_tracing.md) accumulates into a render-to-texture target and uses a separate
pass to put it on screen.

![Plastic, polished gold and rough metal spheres lit by a Venice sunset environment, rendered by the compute path tracer](assets/path_tracing/materials.png)

- Installing the material-study scene:
  [`PathTraceDemo`](reference/renderers.md#pathtracegpusmoke-kt-pathtracedemo) —
  [`install`](reference/renderers.md#pathtracegpusmoke-kt--pathtracedemo--install).

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_materials/metadata.edn)

### hinged_photo_cube

The magic photo cube as eight hinged cells: a slider for each of its three fold stages and one for
the route, in a three.js view, the fold path traced in polished metals beneath a renderer box, and a
kaleidocycle of six tetrahedra turned by one slider.
See [Folding Hinged Cubes](hinged_cubes.md).

![Three photo cubes path traced in metals on a checkerboard: closed, half folded and folded shut](assets/hinged_cubes/path_traced.png)

[Open →](offline.html?file=assets/agent_transcripts/hinged_photo_cube/metadata.edn)

### oidn_raster_particles

**Open Image Denoise on a raster render.** A spiral of 3,000 particles drawn with stochastic
transparency into a float render target, then denoised through `OidnImageSource`: see
[Denoising any image](path_tracing.md#denoising-any-image).

![A spiral of particles drawn with stochastic transparency: grainy on the left, and smooth after Open Image Denoise on the right](assets/path_tracing/denoise/raster_particles.png)

[Open →](offline.html?file=assets/agent_transcripts/oidn_raster_particles/metadata.edn)

### path_tracing_glass

Clear, absorbing and frosted glass spheres, plus a thin blue pane, over
a checkerboard and striped background. Shows the difference between solid refraction and thin glass.

![Clear, green absorbing and frosted glass spheres beside a thin blue pane, over a checkerboard and striped background](assets/path_tracing/glass.png)

- Installing the glass-study scene:
  [`PathTraceGlassDemo`](reference/renderers.md#pathtraceglassdemo-kt-pathtraceglassdemo) —
  [`install`](reference/renderers.md#pathtraceglassdemo-kt--pathtraceglassdemo--install).

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_glass/metadata.edn)

### glass_that_throws_a_picture

**Clear glass that throws a painting on a wall.** `glass for a painting` shapes the pane and shows the light it
throws. Launch `move the wall` to carry the wall through the place where the face comes right; drag its slider to
stop the wall and hold it anywhere.
`follow the rays` draws the light in 3D, and `glass for a drawing` does the same for a line drawing.
`a real lamp` lights a room with one, in the path tracer, in its own window. See [Glass that throws a picture](glass_pictures.md).

![A pane of clear glass in a black card, with Vermeer's Girl with a Pearl Earring thrown in light on the wall beyond](assets/glass_pictures/lamp.png)

[Open →](offline.html?file=assets/agent_transcripts/glass_that_throws_a_picture/metadata.edn)

### path_tracing_gltf

Imports the textured Toy Car GLB with its hierarchy and PBR materials, fits
the camera to its bounds, and lights it with a hidden sunset environment.

![Textured Toy Car imported from GLB and path traced on a grey floor with hidden sunset environment lighting](assets/path_tracing/gltf.png)

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_gltf/metadata.edn)

### path_tracing_hidden_environment

Keeps the environment's illumination and reflections while
primary camera rays see a black background. The same output can carry transparent coverage for compositing.

![The sunset environment illuminates and reflects in three PBR spheres while camera-visible sky pixels are black](assets/path_tracing/hidden_environment.png)

- Installing the material-study scene:
  [`PathTraceDemo`](reference/renderers.md#pathtracegpusmoke-kt-pathtracedemo) —
  [`install`](reference/renderers.md#pathtracegpusmoke-kt--pathtracedemo--install).

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_hidden_environment/metadata.edn)

### path_tracing_material_shader_check

Exercises editable material shaders, includes and reflected
push constants. An intentional shader error preserves the last valid pipeline; a successful reload
resets accumulation and produces a PASS marker during live execution.

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_material_shader_check/metadata.edn)

The three below end at the same tracer and start somewhere else in Field, so each one carries two
subsystems the others do not; [Long Way Round](chains.md) is where they are
walked through.

### polytope_path_trace_lineage

Bevel of the dodecahedron, traced with its materials read out of
its lineage. Each of the 62 faces descends from exactly one element of the seed, so the rank of that
element picks gold, thin glass or plastic, and the three groups come out 12, 30 and 20: the
dodecahedron's own faces, edges and vertices. See
[the walkthrough](chain_polytope_render.md).

[Open →](offline.html?file=assets/agent_transcripts/polytope_path_trace_lineage/metadata.edn)

### relief_light_crosscheck

A Corsican mountain tile lit two ways: by `Relief`'s skyline marches, and by the GPU path tracer
running a visibility probe on the same terrain as a mesh, one traced pixel per map sample. The boxes
compare cast shadows with the traced sun and ambient occlusion with the traced sky. They show
difference maps and sweep the sun and occlusion settings. See
[the walkthrough](chain_relief_light.md).

[Open →](offline.html?file=assets/agent_transcripts/relief_light_crosscheck/metadata.edn)

### rhino_path_trace

**A Rhino `.3dm` file, path traced.** The Save Small sample's Breps and SubDs are tessellated on
load, then `PathTraceScene.rhino` appends them object by object, so each keeps its display colour as
a material. Needs the optional openNURBS wrapper. See [the walkthrough](chain_rhino_render.md).

![A path-traced Rhino file over a pale floor under an evening sky: a blue sphere, a blue capped cylinder and a blue plate with a round hole, two orange boxes, and two green SubD cubes, one rounded and one sharp-edged](assets/chain_rhino_render/trace.png)

[Open →](offline.html?file=assets/agent_transcripts/rhino_path_trace/metadata.edn)

### polytope_manifold_path_trace

The same polytope through the Boolean layer: welded into a
Manifold solid, eroded by a ball and subtracted from itself into a wall of constant thickness, cut
open by a plane, then traced. Genus, volume and watertightness are each measured twice, once by
Manifold and once by Field's own mesh code, and the shell's volume is checked against area times
thickness.

[Open →](offline.html?file=assets/agent_transcripts/polytope_manifold_path_trace/metadata.edn)

### polytope_layer_stack_path_trace

Canonical gC sliced at 48 layer midpoints, extruded with small gaps and coloured
by height. The real path tracer accumulates at least 900 samples before the
Linux/NVIDIA capture. See [the layer-stack walkthrough](chain_ceres_manifold_contours.md).

![Forty-eight extruded layers of canonical gC, coloured by height and path traced over a pale floor](assets/chain_ceres_manifold_contours/stack.png)

[Open →](offline.html?file=assets/agent_transcripts/polytope_layer_stack_path_trace/metadata.edn)

### photo_mount_path_trace

The relief and frame returned by `PhotoToSolidChain.mount()`, imported into the
real tracer and lit with the Venice environment. The retained Linux/NVIDIA figure
shows the mounted plaque after at least 900 samples. See
[the photo-to-solid walkthrough](chain_photo_to_solid.md).

![The mounted relief and its frame, lit and rendered with the GPU path tracer.](assets/chain_photo_to_solid/mounted_path_trace.png)

[Open →](offline.html?file=assets/agent_transcripts/photo_mount_path_trace/metadata.edn)

### physics_manifold_path_trace

A 14 × 14 SimdVerlet cloth drapes over a sphere collider, and each
of its 364 distance constraints becomes a rod: the convex hull of a ball at each end, which is a
capsule needing no orientation arithmetic. One batched union welds them, and the genus of the result
has to equal the sheet's 169 quads, which the box checks and says in words. See
[the walkthrough](chain_physics_render.md).

[Open →](offline.html?file=assets/agent_transcripts/physics_manifold_path_trace/metadata.edn)

### kirigami_popup

**A kirigami sheet stretched until it pops up**, the last section of
[A Kirigami Sheet, Cut and Counted](chain_kirigami_solid.md#stretched-until-it-pops-up). The cut
plate of [kirigami_solid_chain](#kirigami_solid_chain) becomes rigid tiles joined by ligaments that
fold and twist far more easily than they bend in the plane. *Tilt and stress against stretch* pulls
sheets 0.06, 0.08 and 0.12 thick to 4% and charts the mean tile tilt, flat until a threshold of
0.31%, 0.51% and 1.04%, and the stress, which softens at the same strains. *The popped sheet, path
traced* stretches the 0.06 sheet from flat to 6% under the path tracer; drag its `stretch (%)`
slider to buckle it to any strain.

- Stretching and measuring the sheet:
  [`KirigamiPopUp`](reference/examples.md#kirigamipopup-kt-kirigamipopup); the solver:
  [`HingedPlates`](reference/simulation.md#hingedplates-kt-hingedplates).

[Open →](offline.html?file=assets/agent_transcripts/kirigami_popup/metadata.edn)

### pattern_particles

Four boxes and the whole chain from a rhythm to a GPU push constant.
`patSynth` schedules `pat("bd*4, ~ 52 ~ 52, hh*16")` block by block in the audio render, a `BandSplit`
of four `Biquad` band-passes measures what comes out, the four numbers become four push-constant
floats, and 24,000 particles in four rings follow them, one band each. The audio box pulls the bank
itself rather than handing it to the engine, so the figure comes out the same on a machine with no
output device. See [the walkthrough](chain_pattern_particles.md).

[Open →](offline.html?file=assets/agent_transcripts/pattern_particles/metadata.edn)

### petri_sparks

Three boxes: a renderer, a `#petri` net of three token rings and a `charge` place that four kicks
fill and a clap empties, and a sparks box that asks a run of the net each frame what fired in the
last 1.6 seconds (`firingsOver`), where each token is (`markingAt`) and how full `charge` is
(`countAt`). Each firing becomes a burst of streaks in its transition's colour, computed entirely in
the vertex shader from the burst's origin and age. See [the walkthrough](chain_petri_sparks.md).

![Three concentric rings of faint dust on black, cyan inside, orange in the middle and gold outside, each with a bright comet where its token is. A fresh pale-gold burst of streaks is leaving the hat ring at the lower left, a larger orange burst from the kick ring is spreading at the lower right, and older cyan and green bursts are falling as fading rain near the top](assets/chain_petri_sparks/sparks.png)

[Open →](offline.html?file=assets/agent_transcripts/petri_sparks/metadata.edn)

### life3d_manifold_path_trace

`LIFE3D_BLOB` for eight generations, then the question a volume of
ones and zeros cannot answer for itself: how many separate things are left. Field's marching cubes
and Manifold's level set both march the same density field and disagree about the genus, and
`decompose()` explains why: it returns 48 independent solids whose volumes sum exactly
to the whole, and `1 - 48` is the negative genus. The box also marches the field at three spacings
each way, because the count is a property of the surface and not only of the automaton. See
[the walkthrough](chain_life3d_render.md).

[Open →](offline.html?file=assets/agent_transcripts/life3d_manifold_path_trace/metadata.edn)

### petri_state_space_sculpture

The dining philosophers' reachability graph as a path-traced sculpture. Each marking of the
symmetric five-seat table becomes a glass bead, placed by breadth-first depth and by which
philosophers hold forks; each firing becomes a `tubeMesh` coloured by what it does, and the
shortest route to the deadlock glows. The stubborn-set reduced graph stands beside it. See
[the walkthrough](chain_petri_sculpture.md).

[Open →](offline.html?file=assets/agent_transcripts/petri_state_space_sculpture/metadata.edn)

### rectsl_spacetime_path_trace

A RectSL animation read as a solid object. The scene's signed
distance over (x, y, time) is sampled slice by slice, one autodiff tape each, handed to both marchers
through `sampledField3D`, and traced: the swept bar becomes a twisted ribbon and the growing square a
wedge, coloured along the time axis. It also measures what each marcher does where the volume runs
into the sampling window, which `marchingCubes` leaves open with two boundary loops and `levelSetOf`
closes. See [the walkthrough](chain_rectsl_spacetime.md).

[Open →](offline.html?file=assets/agent_transcripts/rectsl_spacetime_path_trace/metadata.edn)

### skinned_volume_path_trace

The candy wrapper as a volume. A capped two-bone tube, generated by
`CappedTwistFixture`, is posed at a 180° twist twice from one file: by linear blend skinning and by
dual quaternions. Each pose becomes a Manifold solid and prints its genus and enclosed volume, then
comes back with creased normals for the path tracer, and the two lie side by side on a floor. The
linear-blend tube keeps two thirds of the rest volume and narrows to a point at the joint. The
dual-quaternion one keeps its full width. See [the walkthrough](chain_skinned_volume.md).

![Two twelve-sided tubes lying side by side on a pale floor with the Venice lagoon behind. The nearer cyan tube, posed by linear blend skinning at a half turn, narrows to a point at its middle like a twisted sweet wrapper; the tan tube behind it, posed by dual quaternion skinning, keeps its full width along its whole length](assets/chain_skinned_volume/twist.png)

[Open →](offline.html?file=assets/agent_transcripts/skinned_volume_path_trace/metadata.edn)

### frame_history_reprojection

**Temporal reprojection you can see going wrong.** Four boxes — a renderer, a lit scene of twenty-five
spheres with the camera slowly turning, a chain accumulating the frame into a reprojected history, and
a fourth cycling the four debug views every 150 frames. Reprojection answers *where was this pixel last
frame*, and it needs a debug view because a wrong answer still renders a plausible picture. Each mode
fails differently: **beauty** ghosts behind the spheres if the reprojection never arrives; **backward
motion** goes grey *while the camera turns* if it is stuck at the identity; **previous UV** is the only
one that shows a constant offset, because an offset inside a *difference* is invisible; and
**availability** is green with a thin red band on the edge the camera is turning away from — entirely
green means the flag is hard-wired on, entirely red means the CPU validity rule rejects everything.
That thin band is the signature of a working reprojection: beauty and availability disagree about
nothing when it is right, and beauty still looks fine when it is wrong. The layer is
`FabricatePassSpec.frameHistory` and `FabricatePassLibrary.temporalAccumulate`.

[Open →](offline.html?file=assets/agent_transcripts/frame_history_reprojection/metadata.edn)

### path_tracer_instrument

**The path tracer, with an instrument.** Six boxes: a renderer, the tracer with a log, the instrument
in one line, the convergence curve, an integrator swapped live, and the integrator put back. The
subject is one line, `display("output", tracer)`, which shows the running tracer through its
registered value printer rather than as a bare object. Boxes 4 and 5 swap the integrator
underneath the instrument and put it back, which is the part a printed line cannot do.

- Installing the material-study scene:
  [`PathTraceDemo`](reference/renderers.md#pathtracegpusmoke-kt-pathtracedemo) —
  [`install`](reference/renderers.md#pathtracegpusmoke-kt--pathtracedemo--install).

[Open →](offline.html?file=assets/agent_transcripts/path_tracer_instrument/metadata.edn)

### path_tracing_film

**A dark room lit by nothing but a film.** Five rabbits watch the hand-tinted *Annabelle Serpentine
Dance* of 1895, and the colour of the room follows her dress. Four boxes: a renderer, the room with its
screen, a projector that shows the film ten pictures a second, and a drawing of the pieces each picture
is cut into so that light samples go to its bright parts. The same pieces are outlined on the screen in the
room; set `tracer.leafOverlay = 0f` to hide them. [Light a scene with a film](path_tracing.md#light-a-scene-with-a-film)
explains each step.

![One live frame of the room: the dancer on the screen divided by fine lines, the rabbits and wall lit by her, with a light grain over the wall and floor](assets/path_tracing/film_live.png)

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_film/metadata.edn)

### path_tracing_emitters

**Two lamps in the dark, with emitter sampling flipped on and off.** Two boxes: a renderer, and a grey
floor, a red wall, a white sphere and two small lamps that are the only light in the scene — the
environment is black. Box 2 flips exactly one flag every 256 samples and prints which way it is set.
Off, the image is a blizzard of black and white speckle and the sphere is barely legible; on, the same
scene at the same sample count is clean, with a soft shadow under the sphere and a cool tint on its
right from the smaller lamp. Flipping the flag resets accumulation, so the two estimators are always
compared at the same budget rather than at whatever each had happened to accumulate.

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_emitters/metadata.edn)

### rough_solids

**A solid whose surface is random: smooth clay, rough stone, loose sand.** A SolidSL knob with
Gaussian-process noise on its surface, traced on the GPU, from
[A rough surface](solid_notation.md#a-rough-surface). *Clay, stone, sand* opens on a stone with large
lumps and a fine skin. Its sliders set the noise's amplitude, its two length scales and its coherence, which is
how much of it belongs to the lumps, and a checkbox averages over many surfaces that share them. *Four
length scales* and *four coherences* set single surfaces and averages side by side, and *the GPU against the
CPU* checks one against the other.

![A knob at four length scales, as one surface and as the average of 256](assets/solid_notation/rough_sweep.png)

[Open →](offline.html?file=assets/agent_transcripts/rough_solids/metadata.edn)

### path_tracing_medium

**Shafts of light through haze.** Two boxes: a renderer, and a slatted strip light over a hazed room
whose `mediumDensity` cycles through four values every 192 samples, so the same geometry is drawn
clear, thin and thick, over and over. A participating medium is the case where "light travels in
straight lines between surfaces" stops being true — the integrator has to sample a scattering event
*along* the ray, and the visible result is the beam itself rather than only what it lands on. Cycling
the density rather than picking one is what makes that legible: the geometry never moves, so everything
that changes between passes is the medium. `dev_docs/PARTICIPATING_MEDIA.md` is the write-up.

![A slatted ceiling light casts visible shafts through haze over a sphere](assets/path_tracing/medium_shafts.png)

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_medium/metadata.edn)

### path_tracing_subsurface

**One skin colour through four albedo remaps.** A renderer, a row of spheres path traced with
random-walk subsurface scattering, and a box of sliders. Every sphere asks for the same colour and
radius and differs only in how the colour becomes a single-scattering albedo; a diffuse ball of the
requested colour sits on the left. Drag `radius` to send the light further under the surface, and
`remap` to re-render the right-hand sphere through another fit. The page section is
[Subsurface scattering from a colour and a radius](path_tracing.md#subsurface-scattering-from-a-colour-and-a-radius).

[Open →](offline.html?file=assets/agent_transcripts/path_tracing_subsurface/metadata.edn)

### neural_clouds

A raymarched cloud lit by a small network instead of an ambient term, after Charles Grassi's
[neural volumetric clouds](https://charlesgrassi.dev/blog/neural-volumetric-clouds). *Train the
in-scatter network* labels 12,000 points with a CPU volumetric path tracer and fits a 10-16-16-3
network. *Compare against the path tracer* renders a camera the training never saw four ways:
reference, single scattering, fitted ambient and network, with an error row and a table. *Neural
cloud shader* runs the same raymarcher in a fragment shader with the weights as GLSL constants,
beside debug views of the predicted in-scatter, sun transmittance and sky visibility. See
[Neural multiple scattering in a raymarched cloud](path_tracing.md#neural-multiple-scattering-in-a-raymarched-cloud).

[Open →](offline.html?file=assets/agent_transcripts/neural_clouds/metadata.edn)

### neural_particles

**A cloud of noise assembling itself into a word, through a network trained a second earlier.** Three
boxes: a renderer, an offline training step, and three hundred thousand particles. The middle box
fits a flow-matching velocity field `v(x, t)` in about a second of pure Kotlin; `MlpWeights.glsl`
writes those five thousand numbers out as an unrolled GLSL forward pass, and a compute shader
evaluates one per particle per frame. The particle is a struct in a storage buffer rather than a
texel, because it carries where it started and how far through its journey it is — a flow is a
*map*, not a field of forces, and neither of those fits in four channels.

Three things in it are measured rather than chosen. A word needs one source blob per *closed
subpath*, phase-aligned with the contour it becomes: a single Gaussian cannot become five disjoint
outlines at any training budget (chamfer 13.1 against a floor of 0.8) while the mixture reaches 5.3.
Particles must *dwell* on the target rather than resetting the instant they arrive, or only one in a
hundred and fifty is ever on the glyph and the picture is a featureless haze that looks exactly like
an undertrained field. And the source jitter that seeds the particles is the opposite of the jitter
used in training — train on the exact correspondence, seed near it.
`tools/run_field_tests.py --id four.neural-particles.smoke` grades the GPU's trajectories against the
CPU integrator per particle.

![The word FIELD assembled from warm gold particles on black](assets/neural_particles/word.png)

- Sampling and integrating the learned flow:
  [`FlowMatchField`](reference/machine-learning.md#flowmatching-kt-flowmatchfield) —
  [`export`](reference/machine-learning.md#flowmatching-kt--flowmatchfield--export).

[Open →](offline.html?file=assets/agent_transcripts/neural_particles/metadata.edn)

### pusht_planner

**Push-T planned by sampling, with exact physics or a learned world model.** Box 1 launches a
cross-entropy-method planner that pushes a T onto a goal pose with the exact simulation, drawing
the fan of rollouts it scored at every decision; move the goal sliders and it replans. Box 3 does
the same imagining with the learned dynamics ensemble. Box 2 trains the first, latent world model,
and box 4 measures all three planners, with and without memory-graph subgoals. See
[Push-T: Planning with a Learned World Model](pusht_planning.md).

```diffstatic {data-lang=text}
macro write pusht_planner --file dev_docs/agents/transcripts/pusht_planner.yaml
macro run pusht_planner
```

![Box 1's planner at one decision: a blue pusher disc touching an orange T, a green goal outline up and to the right, and fans of faint blue pusher paths and orange imagined-T paths, every move sequence it tried](assets/pusht_planning/exact_fan.png)

[Open →](offline.html?file=assets/agent_transcripts/pusht_planner/metadata.edn)

### growing_nca

**A flower that grows from one cell and grows back when you cut it.** A growing neural cellular
automaton (Mordvintsev et al., Distill 2020): every cell holds 16 numbers and runs the same trained
48 → 128 → 16 network. One box grows, damages and regrows it on the CPU and shows seven snapshots;
one runs it live on the CPU (launch it); others turn the rule, vary it across the grid, sweep over
cuts and grow a fish. Beneath two renderers, GPU versions grow the flower and fish; erase cells
with the left mouse button. See [Growing Neural Cellular Automata](growing_nca.md).

```diffstatic {data-lang=text}
macro write growing_nca --file dev_docs/agents/transcripts/growing_nca.yaml
macro run growing_nca
```

- Growing, damaging and measuring the cellular automaton:
  [`GrowingNca`](reference/alife.md#growing-nca-kt-growingnca) —
  [`damage`](reference/alife.md#growing-nca-kt--growingnca--damage),
  [`loss`](reference/alife.md#growing-nca-kt--growingnca--loss),
  [`pretrained`](reference/alife.md#growing-nca-kt--growingnca-companion--pretrained),
  [`pretrainedTarget`](reference/alife.md#growing-nca-kt--growingnca-companion--pretrainedtarget),
  [`rotateTarget`](reference/alife.md#growing-nca-kt--growingnca-companion--rotatetarget),
  [`step`](reference/alife.md#growing-nca-kt--growingnca--step),
  [`targetFromFLines`](reference/alife.md#growing-nca-kt--growingnca-companion--targetfromflines).

[Open →](offline.html?file=assets/agent_transcripts/growing_nca/metadata.edn)

### exact_triangle_coverage

**Exact triangle coverage beside point sampling.** A CPU box renders eight triangles at 32 × 24
pixels both ways and counts conservative culling over 20,000 sub-pixel triangles; beneath a renderer, a
fullscreen box does the same on the GPU with `#include "coverage/triangle.glsl"`, fat-pixel size and window
sharpness on sliders. See [Exact triangle coverage](afield_four_graphics.md#exact-triangle-coverage).

```diffstatic {data-lang=text}
macro write exact_triangle_coverage --file dev_docs/agents/transcripts/exact_triangle_coverage.yaml
macro run exact_triangle_coverage
```

[Open →](offline.html?file=assets/agent_transcripts/exact_triangle_coverage/metadata.edn)

### nanite_cluster_lod

**Nanite-style cluster level of detail, cut on the GPU.** CPU boxes build a cluster DAG over a bumpy
torus with `ClusterLod`, show the crack two separately simplified halves open and the locked border
that closes it, the DAG with its cut, and triangles drawn against the error threshold. Beneath a
renderer, `ClusterLodView` uploads the DAG once and a box's vertex shader makes the view-dependent cut,
coloured by cluster at two thresholds; two child boxes inherit that vertex shader and override only the
fragment shader, shading by DAG level and outlining triangles. See
[Cluster level of detail](afield_four_graphics.md#cluster-lod).

![Four bumpy tori: two coloured by cluster at one and eight pixels, one shaded by level of detail, one with every triangle outlined](assets/afield_four_graphics/cluster-lod-render.png)

```diffstatic {data-lang=text}
macro write nanite_cluster_lod --file dev_docs/agents/transcripts/nanite_cluster_lod.yaml
macro run nanite_cluster_lod
```

[Open →](offline.html?file=assets/agent_transcripts/nanite_cluster_lod/metadata.edn)

### arc_survey

**Fit a moving stroke on the GPU.** A task shader chooses lines, circular arcs and quadratics.
Its mesh children draw the pieces. Use the [experimental KosmicKrisp driver on Apple silicon](afield_four_graphics.md#arc-survey-on-apple-silicon).
Launch box 1, run boxes 2 and 3 in order, then open **Fit** on box 3.

<video src="assets/afield_four_graphics/arc-survey.mp4" autoplay loop muted playsinline title="The changing joins of a 3D stroke fitted with lines, arcs and quadratics"></video>

```diffstatic {data-lang=text}
macro write arc_survey --file dev_docs/agents/transcripts/arc_survey.yaml
macro run arc_survey
```

[Open →](offline.html?file=assets/agent_transcripts/arc_survey/metadata.edn)

### nanite_cluster_lod_mesh

**The cluster cut in task and mesh shaders.** A million-triangle torus uploaded once with
`ClusterLodView`; a task shader makes the cut and a frustum test per cluster and launches mesh
workgroups only for the clusters it keeps, and the mesh shader emits their triangles, coloured by DAG
level with their edges drawn. Needs a GPU with mesh shaders. See
[With task and mesh shaders](afield_four_graphics.md#with-task-and-mesh-shaders).

<video src="assets/afield_four_graphics/cluster-lod-video.mp4" autoplay loop muted playsinline title="Three million-triangle tori coloured by level of detail as the camera closes in and pulls back"></video>

```diffstatic {data-lang=text}
macro write nanite_cluster_lod_mesh --file dev_docs/agents/transcripts/nanite_cluster_lod_mesh.yaml
macro run nanite_cluster_lod_mesh
```

[Open →](offline.html?file=assets/agent_transcripts/nanite_cluster_lod_mesh/metadata.edn)

### nanite_cluster_lod_field

**A billion triangles with the cluster cut.** 1,024 million-triangle rocks share one `ClusterLod` DAG.
A task shader discards rocks outside the view, chooses the level of detail for each rock and tests
each cluster against the view frustum. A mesh shader draws the remaining clusters, coloured by level. The camera flies low over the field, a box beneath
prints triangles and clusters drawn and the frame rate in the window, and a checkbox switches to brute
force. Needs a GPU with mesh shaders. See
[A billion triangles](afield_four_graphics.md#cluster-lod-billion).

![A field of lumpy rocks to the horizon, red and orange up close, yellow and green farther, cyan and blue far away, with counters in the corner reading a billion source triangles and several hundred frames a second](assets/afield_four_graphics/cluster-lod-field.png)

```diffstatic {data-lang=text}
macro write nanite_cluster_lod_field --file dev_docs/agents/transcripts/nanite_cluster_lod_field.yaml
macro run nanite_cluster_lod_field
```

[Open →](offline.html?file=assets/agent_transcripts/nanite_cluster_lod_field/metadata.edn)

### atmospheric_sky

**A sky made from sunlight and air, with the sun on a slider.** Beneath a renderer, one fullscreen box
includes `sky/atmosphere.glsl` and draws single scattering through Earth's atmosphere (Rayleigh, Mie,
ozone): blue at noon, orange at sunset, a violet twilight, and the planet with its blue rim from
space. Sun elevation and azimuth, altitude, camera pitch and exposure are sliders. See
[An atmospheric sky](afield_four_graphics.md#atmospheric-sky).

```diffstatic {data-lang=text}
macro write atmospheric_sky --file dev_docs/agents/transcripts/atmospheric_sky.yaml
macro run atmospheric_sky
```

[Open →](offline.html?file=assets/agent_transcripts/atmospheric_sky/metadata.edn)

### noiselang_gpu

**Distributions drawn inside a fragment shader.** One box defines a ring, the ring given
x + y > 0.5, and a Gaussian process through five readings; `distHere` and `gpHere` make them
`#include "dist/ring"`, `#include "dist/arc"` and `#include "gp/ridge"`. The shader box beneath it
draws three panels from them: 320 draws of the ring, the arc the condition keeps (a posterior drawn
per point on the GPU), and twenty whole curves of the process with its mean and band. See
[Distributions in a shader](distributions.md#distributions-in-a-shader).

![three panels: a blue ring of points, the orange arc of it above a diagonal line, and blue Gaussian-process curves through five orange readings](assets/distributions-gpu.png)

```diffstatic {data-lang=text}
macro write noiselang_gpu --file dev_docs/agents/transcripts/noiselang_gpu.yaml
macro run noiselang_gpu
```

[Open →](offline.html?file=assets/agent_transcripts/noiselang_gpu/metadata.edn)

### sky_environment

**The sky lights the scene.** Beneath a renderer, one box bakes the atmospheric sky into the
fabricate renderer's environment texture and keeps its key light on the sun, coloured by the air it
passes through. Two sliders move the sun; reflections, image-based light and backdrop follow. See
[A sky that lights the scene](fabricate_renderer.md#a-sky-that-lights-the-scene).

```diffstatic {data-lang=text}
macro write sky_environment --file dev_docs/agents/transcripts/sky_environment.yaml
macro run sky_environment
```

- Installing the material-study scene:
  [`PathTraceDemo`](reference/renderers.md#pathtracegpusmoke-kt-pathtracedemo) —
  [`install`](reference/renderers.md#pathtracegpusmoke-kt--pathtracedemo--install).

[Open →](offline.html?file=assets/agent_transcripts/sky_environment/metadata.edn)

### learned_boids

**Two flocks side by side: one running Reynolds boids, one running a network that learned it.** Four
boxes: a renderer, a training step, and a flock each. `ShaderBoids` takes a `learned` argument and
branches only where the force is computed, so the two are an A/B of the rule and of nothing else.

The neighbour search is what makes it possible. A flocking rule is a sum over *nearby* particles, and
finding those without looking at everybody needs a sort — hash each boid to a grid cell, sort the
pairs with `GpuRadixSort` so a cell's members land in one contiguous run, then walk the 3x3 block
around your own. The learned half is a Deep Sets interaction,
`a = phi(v, SUM psi, MEAN psi)`, about a thousand parameters fitted by reverse-mode autodiff, which
Smile cannot express because the gradient runs through a sum over a variable-length set.

The right flock looking like the left one is not evidence. Almost any attraction-and-repulsion rule
with a speed limit produces something an audience accepts. The numbers that mean something are in
the smokes —
`four.neighbour-grid.smoke` checks the search against brute force as *sets* (a query that misses a
tenth of its neighbours yields a force a few percent out and a flock that still flocks), and
`four.shader-boids.smoke` grades both rules against a CPU brute force per particle.

[Open →](offline.html?file=assets/agent_transcripts/learned_boids/metadata.edn)

### letter_interpolation

**A "C" becoming an "S" through shapes that are neither, by interpolating the weights of two
trained velocity fields.** Three boxes: a renderer, one that trains both letters from a shared
circular source, and one that sweeps `t` across forty seconds, writing a blended network into the
weight buffer once a frame.

The distinction that makes it interesting is between interpolating the *targets* and interpolating
the *network*. The first sends each point along a straight line from its place on the C to its
place on the S — a crossfade, no network required, no surprises. The second produces a field that
was never trained on anything, and where it sends a particle is a nonlinear function of `t`.
Measured, at `t = 0.5` the two disagree by 0.85 of the whole width of the morph.

What it actually does is seal the C into a closed ring and re-open it the other way, so the middle
is a rounder, *simpler* form than either letter rather than a blur of the two. Both letters must be
a single closed contour in the typeface — C, S, E, F, L, T, V, Z — because one circle cannot be
paired with two contours at once, and both must be trained from the same source and the same seed.
`WeightInterpolationTest` holds the numbers, including a check that the hand-written integrator
agrees with the library's.

![Three particle glyphs from the same trained letter pair, with network weights pinned at three interpolation values](assets/neural_particles/interpolation.png)

[Open →](offline.html?file=assets/agent_transcripts/letter_interpolation/metadata.edn)

### letter_interpolation_panels

**The same interpolation, pinned at three values and rendered side by side.** Three
`ShaderNeuralParticles` over one trained pair, each with its weights set once and its `viewCenter`
offset so the panels sit apart.

A capture of the sweeping scene lands on whatever `t` the clock happened to reach; pinning each
panel makes the picture on [Neural particle systems](neural_particles.md) show the same three values every
time. It is also the cheapest demonstration that the weight buffer is per-system — one trained pair drives any
number of panels with no extra training and no extra shaders.

[Open →](offline.html?file=assets/agent_transcripts/letter_interpolation_panels/metadata.edn)

### shader_boids_separation

**Two ShaderBoids flocks of 12,000 on one renderer, differing only in `separationRadiusFraction`.**
With the default weights and no driver, a fraction of 1 lets separation reach as far as alignment and
cohesion, and the flock spreads into one even disc; at 0.25 separation is short-range and the flock
packs into one dense clump. The pair is the figure on [Neural particle systems](neural_particles.md).

[Open →](offline.html?file=assets/agent_transcripts/shader_boids_separation/metadata.edn)

### skinned_characters

**A rigged mesh you can bend, and a crowd of sixty-four of them.** Skeletal animation for
Field 4: bones and per-vertex weights read out of a glTF, a joint-matrix palette evaluated at
a time, and linear blend skinning into a deformed surface.

Eight boxes. A window and renderer the four GPU boxes hang beneath; a box that prints what the
loader reads out of the rig (nodes, bones, clips, the worst weight-sum error over all 60
vertices, and 60 of 60 vertices bit-identical to the unskinned mesh at the bind pose) and draws four
poses side by side; two sliders driving a live re-skin, printing the tip's `x` so the pose is a
number and not only a picture; the path tracer on the *deformed* mesh, cross-checked against the CPU
bridge to 0.0000000; the same deformation on the GPU with no shader change; the candy wrapper, where
linear blending pinches the waist to **0.0%** of rest and dual quaternions hold it at **100.0%**;
the vertex-shader version, where 64 characters at their own phases are one mesh, one draw call
and one upload of 128 matrices per frame; and the candy wrapper again on the GPU, a linear-blend
and a dual-quaternion tube side by side in one draw call, chosen by one word per instance.

Replaying the transcript in CI compiles every box of the document. The numbers above are held more
sharply elsewhere: `GltfSkinningTest` asserts bind-pose
bit-identity rather than a tolerance, and the captured frames are under
`dev_docs/agents/evidence/skinning/` and `dev_docs/agents/evidence/gpu_skinning/`.

[Open →](offline.html?file=assets/agent_transcripts/skinned_characters/metadata.edn)

### reconstruction_plumbing

The explicit `moduleHere()` → three `RenderToTexture` attachments → DLAA/SR pipeline, with source bypass and history reset. Read [From modules to reconstruction](reconstruction_plumbing.md) alongside its editable Kotlin and shaders. Requires a Vulkan window; NGX is optional and unavailable machines display the source.

![An editable module producing the inputs to Super Resolution](assets/reconstruction_plumbing/sr.png)

[Open →](offline.html?file=assets/agent_transcripts/reconstruction_plumbing/metadata.edn)

### rr_plumbing

The same pass ordering extended to raw RTXDI and five RR guide attachments. The editable `moduleHere()` shader translates Field's motion and Lambertian surface data. Requires the optional RTXDI and NGX builds and an RR-capable Vulkan device. See the [capstone walkthrough](reconstruction_plumbing.md#extend-the-graph-to-ray-reconstruction).

[Open →](offline.html?file=assets/agent_transcripts/rr_plumbing/metadata.edn)


### streaming_diffusion

A renderer and an editable spinning-curves scene with ink, charcoal and barbed-wire controls.
The optional Linux/NVIDIA worker returns a sampled RTT through shared GPU memory; unsupported
platforms show an availability message. CI compiles the boxes without starting the worker.
The retained native capture and measured run are on [Streaming diffusion](streaming_diffusion.md).

![Spinning curves rendered in Field, with the current source on the left and returned charcoal on the right](assets/streaming_diffusion/charcoal-085-poster.png)

[Open →](offline.html?file=assets/agent_transcripts/streaming_diffusion/metadata.edn)


### syphon_gpu

[Syphon](syphon.md) from the Vulkan renderer, both ways. A renderer box opens a window; the second
box draws a colour gradient into a `RenderToTexture` and publishes every frame as "Field GPU" with
`followOnGpu`, which copies each frame on the GPU into an IOSurface for Syphon without reading it
back; the third connects to "Field GPU" as a client and draws its frames, as a texture, over the
whole window, sampling the IOSurface Syphon shares without copying it. macOS only; needs
`./gradlew buildSyphonNative`.

[Open →](offline.html?file=assets/agent_transcripts/syphon_gpu/metadata.edn)

### syphon_zero_copy_receive_smoke

The test behind `SyphonClient.texture()`. A separate process publishes a known pattern through
Syphon, first at 64×48 and then at 96×64. A shader samples the received texture into a
`RenderToTexture`, and the box reads it back. It expects exact pixels in the right order and the
right way up, one re-import when the size changes, and no frame copied through memory. MoltenVK
samples the IOSurface as an imported image; KosmicKrisp samples it as host memory under a linear
image. CI compiles the graph; the backdoor replay is the live test, and needs
`./gradlew buildSyphonNative`. An integration probe, not a starting point.

[Open →](offline.html?file=assets/agent_transcripts/syphon_zero_copy_receive_smoke/metadata.edn)

### stacksl_gallery

The gallery from [StackSL examples](stacksl_examples.md): one renderer box and a box per StackSL
shader. Launch the renderer, then launch any example; each one replaces the last in the window.

[Open →](offline.html?file=assets/agent_transcripts/stacksl_gallery/metadata.edn)

### shadertrinket

**ShaderTrinket in Field.** A ShaderToy Image pass, `void mainImage(out vec4 fragColor, in vec2
fragCoord)`, lives in each box's `fragment` property, under one `{{ shadertoy.image }}` line, and
draws into a canvas the renderer window shows. Launch the renderer, then the lead box (Flat Rings,
ShaderTrinket's default program); each preset box (Classic Plasma, Star Tunnel, Mandelbrot Glow,
SDF Sphere Trace) replaces the picture when you launch it, the way choosing a preset does. Edit a
`fragment` and press alt-R to recompile; an error is marked on its own line. The Camera Input Demo
binds the camera to `iChannel0` with `textures("iChannel0" to webcam())`. The last two boxes are
the classroom jam, as in [WebRTC streams](webrtc.md): Publish shares the canvas as
`@you/field-shader`, and Live Stream lists everyone publishing and samples the one you click as
`iChannel2`, from a browser ShaderTrinket or another Field. Both need the Field Electron app. A port
of the madp ShaderTrinket demo; the design notes are in `dev_docs/madp/shadertrinket.md`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/shadertrinket_flat_rings.png" capture="native-window" native-wait-frames="90" trim-native=true wait="6.0" embed=true hidden=true timeout="300" name="gallery-shadertrinket" alt="Flat Rings in the native window: eight thick rings in teal, amber and blue, each with a pale dot at its centre, drifting and overlapping over a faint dark checkerboard" macro-file="../../dev_docs/agents/transcripts/shadertrinket.yaml" capture-box="shadertrinket_renderer"}
// The transcript builds every box and launches the renderer and the lead box, Flat Rings.
```

[Open →](offline.html?file=assets/agent_transcripts/shadertrinket/metadata.edn)

### stacktrinket_feedback

StackTrinket, the classroom StackSL editor, in Field: StackSL programs that read their own previous
frame. A renderer box, then seven programs beneath it: the pulse ring, feedback fog, persistent
bloom, store channels, subroutine cse, four memory bands and long memory ecology. Each box keeps its
program in the `stackSL` tab and calls `stackFeedback()`, which draws it every frame with the last
frame bound as `state` and follows edits live. The box's lowering panel shows how deep its stack
ends and any error at its line and column, and its glsl panel the GLSL the program becomes.
Launching a box replaces the program in the window. The jam box joins the classroom shader jam, the
WebRTC network browser ShaderTrinkets use. It publishes its program as `@you/stacktrinket`, lists
who else is publishing, and hands the stream you pick to its program as a second picture, which
`0 sample1` reads at this pixel the way `prev` reads the last frame.

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/stacktrinket_feedback_pulse_ring.png" capture="native-window" native-wait-frames="90" trim-native=true wait="3.0" embed=true hidden=true timeout="300" name="gallery-stacktrinket-feedback" alt="The pulse ring in the native window: a soft white ring on black, centred, its radius half the window's width, fading smoothly to black on both sides" macro-file="../../dev_docs/agents/transcripts/stacktrinket_feedback.yaml" capture-box="stacktrinket_renderer"}
// The transcript builds every box and launches the renderer and the pulse ring.
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/agent_transcripts_gallery/stacktrinket_feedback_fog.png" capture="native-window" native-wait-frames="600" trim-native=true wait="8.0" embed=false hidden=true timeout="300" name="gallery-stacktrinket-feedback-fog" macro-file="../../dev_docs/agents/transcripts/stacktrinket_feedback.yaml" run-box="stacktrinket_feedback_fog" execution="launch" capture-box="stacktrinket_renderer"}
// After the transcript, launch the feedback fog box and let its trails build for a few seconds.
```

[Open →](offline.html?file=assets/agent_transcripts/stacktrinket_feedback/metadata.edn)

### particle_lenia_gpu

The GPU half of [Particle Lenia](particle_lenia.md#thousands-of-particles-on-the-gpu): a renderer box
and, beneath it, `ShaderParticleLenia` running 6400 particles in 64 clusters under the rotator rule,
20 steps per frame, in the native window. Clusters that drift into each other merge.

[Open →](offline.html?file=assets/agent_transcripts/particle_lenia_gpu/metadata.edn)

### cuda_particles

**A CUDA kernel moving 200,000 particles that a Field mesh draws**, from the same GPU buffer. Three
boxes: a renderer, a box that compiles two CUDA C kernels with NVRTC and runs one between every two
frames, and lesson 3b's particle drawing reading the buffer the kernel writes. Linux with an NVIDIA
GPU only; elsewhere the CUDA box stops with the reason. See
[CUDA Beside the Renderer](cuda.md#a-kernel-that-moves-particles).

![Two hundred thousand coloured dots, scattered as a disc and folded by a CUDA kernel's flow, drawn by a Field mesh from the same GPU buffer](assets/cuda/particles.png)

- The CUDA session: [`CudaVulkan`](reference/graphics.md#cudavulkan-kt-cudavulkan).

[Open →](offline.html?file=assets/agent_transcripts/cuda_particles/metadata.edn)

### wall_test_card

**A test card for a stereo LED wall**: four 3204x4096 outputs in a row, the two eyes over-under.
Two boxes: one opens a window covering the wall's whole X screen, past the window manager, with a
renderer on the GPU that drives it; the other draws the card with one fragment shader. Each output
shows its number and eye, a pixel grid, borders, a circle, grey ramps that tell an 8-bit path from
a 10-bit one, colour bars, a stereo cross, and a bar sweeping across all four outputs. Linux, X and
the residency rig's GPU (chosen by UUID); see
[Multi-GPU](multi_gpu.md#a-test-card-for-the-wall).

[Open →](offline.html?file=assets/agent_transcripts/wall_test_card/metadata.edn)

### stereo_particle_wall

**A million particles in stereo, one GPU per eye.** Card A simulates the particles, keeps each
one's trail in a ring, draws the left eye and shows both eyes on the wall; card B is sent the
particles, rebuilds the rings, draws the right eye and sends it back. Eleven boxes, every shader in
a property: the two renderers, a `GpuLink` each way, the eyes, physics, history, trails, points, the
composite and a report of each card's time and each direction's bandwidth. Linux with two NVIDIA
GPUs (chosen by UUID) under X; see
[Multi-GPU](multi_gpu.md#stereo-particles-one-card-per-eye).

- The link between the cards: [`GpuLink`](reference/graphics.md#gpulink-kt-gpulink).
- Particles on one GPU: [`stacksl_population_particles`](#stacksl_population_particles) (a
  million, coloured by rank) and [`cuda_particles`](#cuda_particles) (moved by a CUDA kernel).

[Open →](offline.html?file=assets/agent_transcripts/stereo_particle_wall/metadata.edn)

### stacksl_population_particles

**A million particles that colour themselves by how they rank.** Three boxes: a renderer that opens a
wide window and holds the loop to 60 frames a second, a compute box with a `fieldStatsHere` block and
two `stack.auto` slots that moves the particles through six drifting vortices, and a draw box
beneath it that draws them twice. On the left the `speed` slot, `input z rank palette saturate`,
spreads their speeds over the palette; on the right the `color` slot,
`0.08 white input .z>p90 select`, paints white every particle above the 90th percentile. The block's
`sketchHalfLife` is 20 seconds, so the percentiles move slowly and the white spreads as the vortices
crowd together. Re-run the compute box with another program in either slot, or a shorter
`sketchHalfLife`, and the picture recalibrates while it runs. [A million particles](stacksl_examples.md#a-million-particles)
walks through it.

<video controls muted loop playsinline preload="metadata" src="assets/stacksl/population-particles.mp4" style="max-width:100%;height:auto" aria-label="The same million particles drawn twice side by side, drifting with six vortices. On the left they are coloured by speed, from orange where they are slowest through blue to cream where they are fastest; on the right they are dim grey, and white wherever the left picture is cream. As the vortices crowd together the cream and the white spread from about a fifth of the square to nearly half, and draw back a little as they part"></video>

[Open →](offline.html?file=assets/agent_transcripts/stacksl_population_particles/metadata.edn)

### glsl_invocation_state_particles

**Half a million particles that remember their own speed, in plain GLSL.** Three boxes: a renderer,
a compute box with a `stateHere` block whose shader includes `fieldState` and keeps two values per
particle with `fieldStateGet(name)` and `fieldStateSet(name, v)`, and a draw box beneath it that
draws them twice. On the left each particle is coloured by its speed this frame; on the right by the
speed it has smoothed over the last second, with a white glow that fades for half a second after it
was last fast. Edit either line of state in the compute shader and re-run the box: the names keep
their registers, so the picture carries on from where it was.
[From plain GLSL](stacksl_examples.md#from-plain-glsl) walks through it.

[Open →](offline.html?file=assets/agent_transcripts/glsl_invocation_state_particles/metadata.edn)

### rectsl_invocation_state_trails

**A RectSL scene whose pixels remember.** Two boxes: a renderer, and a scene box that draws six
sweeping blades as a signed distance field with a `stateHere` block. The look's `memory`,
`input x 1 0.04 follow`, runs in every pixel every frame and keeps its value in the block, so each
blade leaves a trail that fades over about a second. Change `memoryProgram` to `input x 1 0.20 follow`
and rerun the scene box for a shorter trail.
[State from frame to frame](rectsl_cheatsheet.md#state-from-frame-to-frame) walks through it.

[Open →](offline.html?file=assets/agent_transcripts/rectsl_invocation_state_trails/metadata.edn)

## Graphics building blocks

<!-- transcript-index: verified-by = compile -->

Neither of these two is a scene, and neither is offered as a starting point: one is a renderer with
nothing to draw, the other is a child box that gets its renderer from a parent it does not contain.
They are in the corpus because they are the two halves of the graphics-topology rule, and an agent
composing a new scene needs both; see `dev_docs/agents/transcripts/README.md`.

### graphics_renderer_launch

The bare parent: open a `Window`, build a `Renderer`, pump the loop.
Nothing is drawn. Replay it when you want a renderer for boxes you are about to write, then wire
those boxes beneath it so they can reach it through graph context.

### renderer_relaunch

A renderer box and a triangle beneath it, then the renderer is stopped and launched again and the
triangle box is run once more. The triangle reappears in the new window: the child finds the new
`Renderer` through the graph, with no change to its code. See
[Stopping the renderer](afield_four_graphics.md#stopping-the-renderer).

[Open ↗](offline.html?file=assets/agent_transcripts/renderer_relaunch/metadata.edn)

### afield_four_traditional_triangle

The other half: a single draw box with no renderer of its own,
which calls `fromContext()` and expects an `agent_graphics_context` parent to have supplied one.
Replayed alone it has nothing to draw into, which is the rule it exists to demonstrate. The figure is
this same box *given* that parent, which is how the
[Field 4 graphics walkthrough](afield_four_graphics.md) opens: the docs runner supplies the
context, and one triangle arrives.

![A right triangle filling a native Vulkan window against black, filled with a smooth interpolated gradient from deep blue at its lower-left corner to green at its upper-right](assets/afield_four_graphics/00-traditional-triangle.png)

### walk_on_spheres_gpu

**A grid-free Laplace solve, refining every frame.** A renderer, a box whose fragment shader runs a
few random walks per pixel into a float ping-pong target, and a box that shows the running mean.
See [Walk on Spheres](walk_on_spheres.md#on-the-gpu).

[Open →](offline.html?file=assets/agent_transcripts/walk_on_spheres_gpu/metadata.edn)

### variable_width_strokes_gpu

Another draw box for the `agent_graphics_context` parent: a hand-written "o" and a "z" with its
corners kept, outlined with `sweptCircleStroke`, tessellated and filled as one `Mesh`. Replayed alone
it has no renderer; the figure in [variable-width strokes in a Vulkan scene](fline_examples.md#in-a-vulkan-scene)
is this box given that parent.

![A hand-written o, thick on its right side and with a thin tail at the lower left, beside a z whose top bar is heavier than its bottom one, both cream on black in a native Vulkan window; the inside of the o is empty and the corners of the z are sharp](assets/swept_circle_gpu.png)

### path_traced_reconstruction

Multi-bounce path tracing with raw, progressive and Ray Reconstruction views at 1080p.
Optional NGX; opaque surfaces and a pinhole camera. See [Path-Traced Reconstruction](path_traced_reconstruction.md).

![Multi-bounce path tracing reconstructed at 1920 by 1080](assets/path_traced_reconstruction/reconstructed.png)

[Open →](offline.html?file=assets/agent_transcripts/path_traced_reconstruction/metadata.edn)

### computed_ray_geometry

Edit a compute shader that generates triangle clusters, rebuilds their acceleration structures,
and ray traces the result. Requires enabled NV cluster acceleration structures and ray-tracing pipelines.
See [Compute your ray-traced geometry](computed_ray_geometry.md).

[Open →](offline.html?file=assets/agent_transcripts/computed_ray_geometry/metadata.edn)

### gpu_shader_learning

Train directly on an editable moduleHere render target, freeze the fit, and export portable learned weights.
Requires cooperative-vector training and the optional Slang shader build.
See [Learn from a shader on the GPU](gpu_shader_learning.md).

![Source shader, GPU-trained approximation and absolute RGB error multiplied by eight](assets/gpu_shader_learning/comparison.png)

[Open →](offline.html?file=assets/agent_transcripts/gpu_shader_learning/metadata.edn)

### motion_recording_probe

Scrub a one-metre coordinate probe, play its recorded poses and inspect the reset at two seconds.
This diagnostic two-joint clip uses the portable motion API; it does not run ARDY or CLoSD.
See [motion recordings](motion_recordings.md).

[Open →](offline.html?file=assets/agent_transcripts/motion_recording_probe/metadata.edn)

### motion_tree

Drag a target into a moving tree, then hide the branches and draw just the paths of its
junctions. Follow six CMU dances, isolate the hands, or try a somersault and a moving cloud.
Runs without a camera or a model installation. See [living motion trees](motion_recordings.md#living-motion-trees).

[Open →](offline.html?file=assets/agent_transcripts/motion_tree/metadata.edn)

### motion_tree_rigidity

Compare a dancer with two trees built from the same pose. Stop on a turn to see how damping and rigidity change the timing of the second generation. See [CMU · how rigid is a branch?](motion_recordings.md#compare-two-trees).

![The same turn in the original dance, a damped tree and a rigid tree](assets/motion_recordings/tree-rigidity.jpg)

[Open →](offline.html?file=assets/agent_transcripts/motion_tree_rigidity/metadata.edn)

### motion_tree_hands

Enlarge the span of each hand around its moving wrist. Draw the six junctions as blue beads and the branches as solid rods. Orbit the drawing to see where the hands cross. See [CMU · between two hands](motion_recordings.md#between-two-hands).

![Six blue junctions between the enlarged hands of the dancer](assets/motion_recordings/tree-hands.jpg)

[Open →](offline.html?file=assets/agent_transcripts/motion_tree_hands/metadata.edn)

### motion_tree_stairs

Scrub through a stair climb from Ballet Mécanique. Find a missing wrist, follow its predicted position and watch two generations of branches disappear and grow back. The pose data comes with Field. See [Ballet Mécanique · missing poses](motion_recordings.md#when-the-body-disappears).

![Detected points on the stair climb beside the first tree and its tree of junctions](assets/motion_recordings/tree-stairs.jpg)

[Open →](offline.html?file=assets/agent_transcripts/motion_tree_stairs/metadata.edn)

### motion_closd_recording

Replay a real CLoSD foot-tether/release performance, scrub its recorded time and orbit the executed
body beside the planner's reference. This starting point needs neither CLoSD nor Isaac Gym.
See [motion recordings](motion_recordings.md).

[Open →](offline.html?file=assets/agent_transcripts/motion_closd_recording/metadata.edn)

### motion_resistance_replay

Watch genuine stronger-tether CLoSD motion with reference/executed poses, force and stretch, and a
smoothed follow camera. This replay needs no models. See [Generative Mocap — ARDY and CLoSD](motion_recordings.md).

[Open →](offline.html?file=assets/agent_transcripts/motion_resistance_replay/metadata.edn)

### motion_tether_score

A short Kotlin movement score: walk, attach a named foot, continue walking, release. Requires
optional CLoSD setup. See [writing a score](motion_recordings.md#write-a-movement-score).

<video controls muted loop playsinline preload="metadata" src="assets/motion_recordings/movement-score.mp4" style="max-width:100%;height:auto" aria-label="Field replays the actual Kotlin movement score: walking, a stronger ankle tether, then release. The complete body, reference, anchor and force are visible."></video>

[Open →](offline.html?file=assets/agent_transcripts/motion_tether_score/metadata.edn)

### motion_closd_live

Give CLoSD an intention, attach a named rigid body to a point tether, apply a torso impulse and
release or reset it. Sessions record automatically in the document's files. Requires the optional
CLoSD environment and `FIELD_MOTION_HOME`; see [motion recordings](motion_recordings.md).

<video controls muted loop playsinline preload="metadata" src="assets/motion_recordings/closd-field-review.mp4" style="max-width:100%;height:auto" aria-label="Recorded human motion rendered by the Kotlin code shown here, inside Field."></video>

[Open →](offline.html?file=assets/agent_transcripts/motion_closd_live/metadata.edn)

### motion_ardy_path

Timed ARDY routes. Live Core27 motion, timed FLine routes and sparse model conditioning. Requires the optional ARDY environment and cached prompts or the CPU encoder service. No physical attachment is implied.

<video controls muted loop playsinline preload="metadata" src="assets/motion_recordings/ardy-route-comparison.mp4" style="max-width:100%;height:auto" aria-label="Recorded human motion rendered by the Kotlin code shown here, inside Field."></video>

[Open →](offline.html?file=assets/agent_transcripts/motion_ardy_path/metadata.edn)

### motion_ardy_intentions

Changing ARDY intentions. Live Core27 motion, timed FLine routes and sparse model conditioning. Requires the optional ARDY environment and cached prompts or the CPU encoder service. No physical attachment is implied.

<video controls muted loop playsinline preload="metadata" src="assets/motion_recordings/ardy-live-skipping.mp4" style="max-width:100%;height:auto" aria-label="ARDY skipping, replayed in Field from an uninterrupted excerpt of the interactive session, with moving limbs and a following camera."></video>

[Open →](offline.html?file=assets/agent_transcripts/motion_ardy_intentions/metadata.edn)

### motion_ardy_foot

ARDY kinematic foot restriction. Live Core27 motion, timed FLine routes and sparse model conditioning. Requires the optional ARDY environment and cached prompts or the CPU encoder service. No physical attachment is implied.

[Open →](offline.html?file=assets/agent_transcripts/motion_ardy_foot/metadata.edn)

### motion_recorded_results

Compare recorded ARDY movement, CLoSD tether trials and ARDY route failures in an editable Field 3D renderer. No model installation. Change `experiment` in the box to select a comparison.

<video controls muted loop playsinline preload="metadata" src="assets/motion_recordings/ardy-field-review.mp4" style="max-width:100%;height:auto" aria-label="Recorded human motion rendered by the Kotlin code shown here, inside Field."></video>

[Open →](offline.html?file=assets/agent_transcripts/motion_recorded_results/metadata.edn)

### motion_ardy_demo_replay

Play the interactive ARDY skipping take in Field, with editable Kotlin code and a following camera. No model installation.

[Open →](offline.html?file=assets/agent_transcripts/motion_ardy_demo_replay/metadata.edn)

### stereo_rtt_composite

[An editable stereo RTT composite](stereo_rtt_composite.md): three wireframe cubes, a floor and
resolution chart render once per eye, then pass through FXAA into both the desktop mirror and,
optionally, an OpenXR headset. The five-box graph starts in desktop preview mode; its guide gives
the launch order and the explicit headset switch. The FXAA shader clamps every tap to its own eye
and the output checkbox compares the same image with and without AA. Requires Vulkan; compiled
without opening a window in CI, with a real desktop capture on the walkthrough page.

![Desktop stereo preview: red, green and blue wireframe cubes above a floor grid, with a colour and resolution chart below, repeated once for each eye](assets/stereo_rtt_composite/desktop.png)

[Open →](offline.html?file=assets/agent_transcripts/stereo_rtt_composite/metadata.edn)

### text_one_vr

[A shallow-3D reading space](sentence_diagrams.md#from-geometry-to-a-shallow-3d-reading-space):
four editable sentence graphs with CPU SIMDVerlet physics, Slug text, per-eye thick FLine
strokes and SDF dots. Separate absolute-time scores reveal, erase and crossfade the material.
The default is a desktop stereo preview; an OpenXR mode includes Field's browser workspace.
The green-channel blur cascade and additive/weighted paint compositor process the diagram;
the browser stays sharp. Vulkan and the Slug helper are required.

[Open →](offline.html?file=assets/agent_transcripts/text_one_vr/metadata.edn)

### reading_pointing

Point at a reading diagram. The mouse over the desktop stereo mirror, or the right controller in a
headset, becomes a ray; the hovered text run, stroke or dot stays bright while the rest dims to 30%.
A pick reports the character under the ray, how far along a stroke it passed, and whatever the scene
attached there. Here the words of `1 + 3 + 5 + 7 = 4 × 4` carry nested annotations, so the `×`
answers "the square it makes" and the `+` answers only "the whole identity". The mirror ray is
unprojected through the eye actually shown, so it lands within a nanometre of the ink it is aimed at.
Vulkan and the Slug helper are required.

[Open →](offline.html?file=assets/agent_transcripts/reading_pointing/metadata.edn)

### reading_morph

Morph one line of text into another by key, as Manim's `TransformMatching` does, but with keys the
scene supplies rather than guessed from the strings. `textMorph` lays out both lines whole and cuts
each into keyed pieces. A piece whose key is on both sides glides from its characters in the first
line to its characters in the second, arcing up when it travels right and down when it travels left.
A piece with no partner fades where it stands. Here `a × (b + c)` distributes into `a × b + a × c`:
the brackets fade and a second `a ×` arrives. Then `c` and `a` change places and pass either side of
each other. Vulkan and the Slug helper are required.

[Open →](offline.html?file=assets/agent_transcripts/reading_morph/metadata.edn)

### video_one_vr

[A stereo movie in a room](stereo_video.md): play the bundled ten-bit demo, or choose a local
side-by-side movie, on a flat or curved screen you can move through the room. Scrub, change the
speed, add motion exposure to the movie and hold frames at 12 or 24 fps while the headset keeps
rendering. A desktop preview shows the same eye images, and you can bring Field's live browser
into the room. The player has no audio; it needs Vulkan.

![Field's native side-by-side eye preview: both eyes see a curved screen carrying cyan, orange and violet spheres above a floor grid.](assets/stereo_video/player.png)

[Open →](offline.html?file=assets/agent_transcripts/video_one_vr/metadata.edn)


### body_one

[Body and hand tracking](body_tracking.md): see WiVRn's available body joints, hands and controllers
in OpenXR, with orientation axes and an optional copy in front of you for easier inspection. Query
the body's bounds and closest points. Three editable boxes, a headset mirror and a Field browser pane.

[Open →](offline.html?file=assets/agent_transcripts/body_one/metadata.edn)


### field_vr_ide

[Field inside VR](field_vr_ide.md): the live canvas, editor and command palette in a world-locked
browser panel. Either controller can point, click and drag; one grip moves the panel and two
grips resize it. Analog stick scrolling supports both axes. Hand pointing is disabled to preserve mouse input.
An in-panel keyboard preserves editor focus and includes text, Commands and Run. Linux WiVRn
headset keyboard and mouse input works without desktop focus, and another browser can edit the
same document independently. The Quest 3 workflow has been tested in the headset.
Launch 1 then 2; the default is a front-on desktop companion plus a closeable headset scene preview.
The preview can show one eye or both eyes side by side. Requires Vulkan and Electron.

![Field's live canvas, executed Playground output and VR toolbar, sampled from Chromium into the Vulkan desktop companion](assets/field_vr_ide/companion.png)

[Open →](offline.html?file=assets/agent_transcripts/field_vr_ide/metadata.edn)

### rhino_save

**Geometry made in Field, saved for Rhino.** *Ribbons saved to a .3dm* grows a ring of twisted
ribbons, each an `FLine` spine and a `TriMesh` strip, puts them on two layers with
`Rhino3dm.save`, and reads the file straight back to draw what Rhino will open. *Read, change,
write* loads the reader's sample model, adds a frame and a label on a new layer, writes it back
with `Rhino3dm.save(model, file)` and prints the object and layer counts before and after. Both
need the openNURBS wrapper. See [Rhino files](rhino_files.md#writing-a-3dm-for-rhino).

[Open →](offline.html?file=assets/agent_transcripts/rhino_save/metadata.edn)

## Saved documents

<!-- transcript-index: bundled -->

These starting points are not built from a transcript. Each is a saved document that ships with
Field and is copied into your workspace as it is when you open it, because what it holds cannot be
replayed: a lesson sequence, or a conversation's revisions, variants and chat.

### canonical_graphics

The graphics lessons: cameras, compute shaders and particles, texturing, render-to-texture, blur
kernels, a GPU radix sort and more, one box per lesson, each running against a live renderer.
[Field 4 graphics](afield_four_graphics.md) walks through it, and
[the viewer](offline.html?file=assets/canonical_graphics/metadata.edn) shows every lesson with its
code and the picture its window drew.

### stacksl_conversation_ink

The ink-in-amber-water session from [Talking a shader into existence](stacksl_conversation.md):
four AI4 turns and two edits made in the shader card. Opening it draws the finished program; the
chat, every checked revision and the variants offered along the way are in the program box.

### stacksl_conversation_tiles

The zellige-tiles session from [Talking a shader into existence](stacksl_conversation.md), ending
with grout the person drew in by hand.

### stacksl_conversation_aurora

The aurora-over-hills session from [Talking a shader into existence](stacksl_conversation.md),
including the turn that traced the mound and the measured half-speed slowdown.

![The first edit at 0, 6 and 12 seconds above the flat grey it replaced: green-to-violet rays over a blue band and a black hill](assets/stacksl_conversation/aurora/images/9dc529444cb531f565d6.png)

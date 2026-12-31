# Examples that cross several parts of Field

What happens when you connect things that weren't designed together? A cellular automaton becomes
a rhythm. A cloth simulation becomes a welded solid whose holes you can count, and then a render.
A photograph becomes a plaque you could print. A drawing becomes a score, then a `.wav`, and the
sound is taken apart again and laid over the drawing.

Each page here follows an idea through several parts of Field. Pick one that interests you and
follow it as far as you like; the individual steps also lead to pages where you can learn more.

Each page also says what passes from one step to the next and what gets lost on the way.

Many of these documents are built by a short recorded script that starts from a blank canvas.
The [gallery](agent_transcripts.md) lists them all, and you can open any of them from the welcome
screen as an editable copy and start from there.

## Ending in light

These chains end in the GPU path tracer, and each starts somewhere a renderer would not expect.

<div class="grid cards" markdown>

-   ![A path-traced truncated icosidodecahedron: brushed-gold decagons, deep blue hexagons and transparent squares](assets/chain_polytope_render/lineage.png)

    **[A Polytope, Cut Open and Traced](chain_polytope_render.md).** Conway operators, rules
    that grow a new polyhedron from an old one by cutting corners or adding faces, build the
    shape and remember where every face came from. The render colours each face by its origin;
    the page also follows what happens to that record when the solid is cut and joined.

-   ![A lattice of pale gold rods draped over an unseen sphere and pooling on a floor](assets/chain_physics_render/drape.png)

    **[Particles, Welded and Traced](chain_physics_render.md).** A cloth simulation becomes
    hundreds of capsules, and the capsules are welded into one solid whose holes you can count
    exactly.

-   ![A path-traced Rhino file: a blue sphere, cylinder and holed plate, two orange boxes and two green SubD cubes on a pale floor](assets/chain_rhino_render/trace.png)

    **[A Rhino File, Path Traced](chain_rhino_render.md).** Open a `.3dm` saved without render meshes,
    tessellate its NURBS surfaces and trace each object in the colour Rhino shows it in.

-   ![Two tables of agreement between shaded relief and a path tracer: shadows for five suns, and ambient occlusion for four settings](assets/chain_relief_light/sweep.png)

    **[Shaded Relief, Checked by a Path Tracer](chain_relief_light.md).** The atlas's skyline
    shadows and ambient occlusion, measured sample by sample against rays cast through the same
    terrain as a mesh.

-   ![Dozens of small blue faceted lumps floating over a pale floor, one larger lump in gold](assets/chain_life3d_render/clusters.png)

    **[Three-Dimensional Life, Counted and Traced](chain_life3d_render.md).** The question you
    want to ask a 3D automaton is how many separate things are left. Here one call answers it.

-   ![A smooth sculpture: a twisted ribbon rising from a flat base, joined to a long wedge](assets/chain_rectsl_spacetime/solid.png)

    **[A RectSL Animation as a Solid](chain_rectsl_spacetime.md).** RectSL is Field's small
    language for 2D shapes. Read the time input of an
    animation's distance field as a third axis and the animation becomes a sculpture whose
    cross-sections are its frames.

-   ![A blue limb pinched by twisting, in front of an undeformed gold limb](assets/chain_skinned_volume/twist.png)

    **[A Twisted Limb, Weighed and Traced](chain_skinned_volume.md).** Linear blend skinning, the
    usual way a skeleton bends a mesh, squeezes a twisted joint into a candy wrapper. Turn the posed mesh into a solid to measure
    how much of the limb is lost.

-   ![Two cage-like sculptures of thin tubes over a dark floor, one tube in each glowing orange down to a red bead](assets/chain_petri_sculpture/sculpture.png)

    **[A Deadlock, Sculpted and Traced](chain_petri_sculpture.md).** Every marking the dining
    philosophers' Petri net (a model of tokens moving between places) can reach becomes a glass bead, every firing a tube, and the shortest
    route to the deadlock glows.

</div>

## Ending in sound

These chains end in something you can listen to, or start from it.

<div class="grid cards" markdown>

-   ![Rule 30's space-time diagram, a fan of white cells spreading from one cell at the top](assets/chain_ca_sound/hero.png)

    **[A Cellular Automaton You Can Hear](chain_ca_sound.md).** A row of an elementary
    cellular automaton, a line of on/off cells updated by a fixed rule, becomes a step mask. `patCondense` runs the pattern mini-notation (the short text syntax
    for rhythms that Field borrows from TidalCycles) backwards to spell it,
    and the length of the spelling gives you a way to compare the resulting rhythms.

-   ![Four concentric rings of particles in blue, orange, green and amber](assets/chain_pattern_particles/rings.png)

    **[A Pattern That Moves Particles](chain_pattern_particles.md).** The sound goes the other
    way here: a drum pattern is split into four bands, and those four numbers move 24,000
    particles in a compute shader.

-   ![Three rings of dust with bursts of coloured sparks leaving them](assets/chain_petri_sparks/sparks.png)

    **[A Petri Net That Throws Sparks](chain_petri_sparks.md).** One Petri net plays a drum part
    from the Dirt-Samples drum library, and every transition that fires throws a burst of GPU sparks in its own
    colour.

-   ![A drawn score: blue piano-roll rectangles, a red glissando, a green held note and an orange playhead](assets/chain_drawn_score/hero.png)

    **[A Drawn Score, Heard](chain_drawn_score.md).** Rectangles and pen strokes on the drawing
    layer, read as time across and pitch up, then played and analysed again so you can put
    what you hear next to what you drew.

-   ![Agent and reducible-pair counts over the eighty-six interaction-net reactions of three applied to two](assets/chain_lambda_sound/one_reduction.png)

    **[A λ-Term You Can Hear](chain_lambda_sound.md).** The order in which an interaction net
    fires its reactions becomes a rhythm, so changing the scheduler is something you can hear.

-   ![Two drawn strokes and the curves interpolated between them](assets/chain_drawn_morph/morph.png)

    **[A Drawn Morph, Heard](chain_drawn_morph.md).** Pair the points of two strokes and play
    the morph between them as pitch.

-   ![An evolved five-point water bug at the end of its trail, with coloured dots where each foot held the water](assets/chain_creature_footfalls/replayed.png)

    **[A Creature's Footfalls, Heard](chain_creature_footfalls.md).** Replay a twelve-point water bug from a
    saved evolution. See where its feet land and hear each one play a different drum sample at
    the creature's own tempo.

-   ![A function beside the pitch and onsets recovered from its recording](assets/chain_fn_sound_roundtrip/roundtrip.png)

    **[A Function, Played and Read Back](chain_fn_sound_roundtrip.md).** Play a function,
    detect its pitch and onsets in the recording, and draw both on one timeline next to the
    range interval arithmetic proves the function stays within.

</div>

## Ending in an object

These chains end in something you could print, mount, hang or light.

<div class="grid cards" markdown>

-   ![Forty-eight extruded layers of canonical gC, coloured by height](assets/chain_ceres_manifold_contours/stack.png)

    **[A Polytope, Canonicalised and Sliced](chain_ceres_manifold_contours.md).** Solve for the
    canonical form of a Conway polytope, where every edge is tangent to one sphere, with the Ceres
    optimiser, and slice it into the layers a 3D printer would print.

-   ![A relief plaque and its frame rendered with the path tracer](assets/chain_photo_to_solid/mounted_path_trace.png)

    **[A Photograph, Closed and Mounted](chain_photo_to_solid.md).** Run a depth model on one
    still photograph and close the result into a solid plaque. No depth camera is involved.

-   ![A RectSL scene, the LED rig it drives and the matching received light values](assets/chain_scene_to_light/chain.png)

    **[A RectSL Scene on a Light Rig](chain_scene_to_light.md).** Send a scene over sACN, the
    network protocol stage lighting uses,
    receive it back, and check that what came back matches the pixels the rig was sent.

-   ![An oil painting of a meadow at evening: a sky of horizontal strokes, low clouds, grass and red poppies](assets/chain_drawn_paint/meadow.png)

    **[Drawn Strokes Become Paint](chain_drawn_paint.md).** Pen strokes on the drawing layer,
    with their pressure, drag a simulated oil brush across a canvas of wet paint.

-   ![Ribbon strokes of yellow, blue and rose flow around three bars](assets/implicit_painting/wash.png)

    [Painting Along a Contour](chain_implicit_painting.md). Draw three rectangles in RectSL.
    Use their distance field to steer particles, mix pigments and pull a brush through wet ink.

-   ![The Ghostscript tiger three ways: smeared wet-into-wet oil, slabs of knifed paint, and a field of coloured dots](assets/chain_tiger_paint/gallery_oil.png)

    **[An SVG Tiger, Painted](chain_tiger_paint.md).** Read the tiger's few hundred SVG paths
    into FLines. Try them with a brush or a knife, in stipple or watercolour, or blow the wet
    paint with a straw.

-   ![Marbled paper: cream and teal rings in a row under looping sweeps of red and gold ink](assets/chain_danced_marbling/sheet.png)

    **[A Dancer Combs the Ink](chain_danced_marbling.md).** A recorded dancer's feet drip ink on a
    tray of water and the hands comb it. Ten seconds of dance become one sheet of marbled paper,
    and another dance makes another sheet.

-   ![Pale yellow letters swaying on dark marbled paper, the pattern unbroken from letter to letter](assets/chain_marbled_alphabet/night.png)

    **[An Alphabet in Marbled Ink](chain_marbled_alphabet.md).** Letters go into the marbling bath and come out as a font you can
    type with, in any program that shows colour. The paper grows as you type, with the pattern unbroken from letter to letter.

-   ![Six dark drawings of a dancer turning on one leg, on yellow paper, over a curve of the distance from the first pose](assets/chain_paper_dancer/turn.png)

    **[A Dancer in Two Sheets](chain_paper_dancer.md).** Find a turn in a recorded dance that ends where it began, give the
    dancer a body, and cut six drawings of it into one page. A striped sheet slid across the page makes it dance, on screen or in print.

-   ![Seven dark stick figures dancing, each over a letter H that moves its corners the same way](assets/chain_dancing_letters/pins.png)

    **[Letters That Dance](chain_dancing_letters.md).** Cut a letter out of card, pin its corners to a dancer's hands and feet, and
    it gets up. Type a word and all of it dances, in Field or in a font of its own.

-   ![Six woven rings of rope in two rows, from six linked trefoils in six colours to a single gold rope](assets/chain_machine_knots/steps.png)

    **[A Machine Ties a Knot](chain_machine_knots.md).** Three bars and a crank tie a trefoil. Turn the paper under
    them and they tie bigger knots, to fill with coloured glass or cut out.

-   ![A bridged rotating-squares sheet at four opening angles, each genus 49](assets/chain_kirigami_solid/deployed.png)

    **[A Kirigami Sheet, Cut and Counted](chain_kirigami_solid.md).** Give each hinge of a
    rotating-squares sheet a width, extrude it with Manifold, and check its genus against the
    tile graph at every opening angle.

-   ![Nested offset contours, red and blue, around a rounded shape with a soft waist](assets/chain_squircle_offsets/offsets.png)

    **[A Drawn Outline, Repaired and Offset](chain_squircle_offsets.md).** Join two squircles with a smooth minimum,
    then compare the cutter's insets before and after recovering distances from the joined outline.
    Without the repair, the deeper insets split in two at the waist.

</div>

## From a rule, outline or tracked movement

- [A Generator, Graded by Datalog](chain_flow_islands.md) measures the regions a generator makes.
- [A Word Cut as a Stencil](chain_stencil_bridges.md) adds bridges that hold the islands inside letters in place.
- [A Tracked Body, Measured and Heard](chain_tracked_body.md) turns body poses into measurements and sound.

## Studio tools from MADP

MADP is Media Arts and Design Practice at the University of Chicago. Its tools are single-page
browser sketchbooks for a studio class: code on the left, art on
the right, and a program short enough to read in one sitting. Each card below is one of those
tools rebuilt in Field. The program the student writes keeps its shape and its names, but it
lives in boxes, so it can run beside other boxes, take their output and hand on its own. Each is
a starting point you can open from the welcome screen as an editable copy: change a line and
run it again. The card links to its entry in the [gallery](agent_transcripts.md), which says what
every box in the document does.

<div class="grid cards" markdown>

-   ![A three-lobed flower of blue-violet petals ringed by teal and green bands, streamed into Field's renderer window](assets/agent_transcripts_gallery/webrtc_shader_jam.png)

    **[The Classroom Shader Jam](agent_transcripts.md#webrtc_shader_jam).** One box publishes
    its shader as a live stream, and another picks anyone's stream, from Field or from a browser
    ShaderTrinket, and draws it in the renderer window. Read a classmate's picture into your own
    shader and the room becomes one patch.

-   ![Eight thick rings in teal, amber and blue, each with a pale dot at its centre, overlapping on a dark ground](assets/agent_transcripts_gallery/shadertrinket_flat_rings.png)

    **[ShaderTrinket](agent_transcripts.md#shadertrinket).** A ShaderToy-style `mainImage`
    (a function that returns one pixel's colour) in a box,
    recompiled on ++alt+r++ with any error marked on its own line. Each preset is a box you launch,
    and the camera is one line away as `iChannel0`.

-   ![A rippled pale-cyan terrain of triangles floating over a dark studio ground, casting a soft shadow onto it](assets/agent_transcripts_gallery/madp_geometry_terrain.png)

    **[Geometry](agent_transcripts.md#madp_geometry).** A model is a recipe of triangles emitted
    through a transform stack with a current colour and material, drawn in a studio-lit view you
    can orbit and export as GLB. The presets run from a rippled terrain to a Menger sponge.

-   ![Field's canvas as a score: the score box and its output panel on the left, with a row of thin orange bars above a row of blue ones, the McLaren scratches and Fischinger orbits boxes in the middle, and on the right an orange playhead crossing the two lit Glass phase boxes](assets/agent_transcripts_gallery/madp_score.png)

    **[Score](agent_transcripts.md#madp_score).** The canvas is the score: a playhead sweeps the
    boxes, and each one draws and plays sound while the playhead is over it. Drag a box to move
    it in time, or stretch it to make it last longer.

-   ![A column of boxes on the left of the dark canvas, and to their right three drawn strokes as cyan lines strung with small coloured beads](assets/agent_transcripts_gallery/madp_line.png)

    **[Line](agent_transcripts.md#madp_line).** Draw on the canvas and each stroke turns into a
    moving, sounding object whose shape sets up a small synth choir. Every stroke keeps the code
    it was drawn with, so an edit changes only the strokes you draw next.

-   ![The Barnsley fern: a tall green frond of fine glowing dust on black, its leaflets built of smaller leaflets](assets/agent_transcripts_gallery/fern_iterated_systems_barnsley.png)

    **[Fern](agent_transcripts.md#fern_iterated_systems).** Hundreds of thousands of particles
    each follow one rule and leave a fading trace, so a fern, the Lorenz attractor and a flame
    build up out of glowing dust. The rule is six short GLSL functions.

-   ![A few hundred small glowing dots in loose schools of cyan, green, yellow and pink, with faint threads between close neighbours](assets/agent_transcripts_gallery/particles_sketchbook_boids.png)

    **[Particles](agent_transcripts.md#particles_sketchbook).** Paint particles into the window
    with the mouse, and four GLSL hooks decide what they do. Seven sketches, from flocking to
    springs to collisions, show how far a handful of force helpers go.

-   ![Several hundred small arrows on near-black in drifting flocks, each flock one colour because colour follows heading, mostly violet, blue and pink with one green flock heading the other way](assets/agent_transcripts_gallery/madp_boids_murmuration.png)

    **[Boids](agent_transcripts.md#madp_boids).** A flock is written as a spec: kinds of boid,
    each with a field of view and a list of steering rules such as separate, align, chase and
    flee. Seven flocks, from a murmuration to hawks and a bait ball, come from changing the list.

-   ![A sphere of about a thousand small glowing splats on black, coloured by longitude from cyan through chartreuse to red and orange](assets/agent_transcripts_gallery/splat_shader_passthrough.png)

    **[Splat Shader](agent_transcripts.md#splat_shader).** A few lines of GLSL run once per
    Gaussian splat each frame and may move, resize, recolour or turn it. (A Gaussian splat is a soft
    coloured blob; a few thousand of them make a 3D scene.) The edit runs before the
    depth sort, so splats thrown outward still draw in the right order.

-   ![The feedback fog program after it has run a few seconds: smeared clouds of white, cyan, deep blue, red and yellow, blurred into each other by many frames of reading the previous picture](assets/agent_transcripts_gallery/stacktrinket_feedback_fog.png)

    **[StackTrinket](agent_transcripts.md#stacktrinket_feedback).** Programs in a stack-based
    shader language that read their own previous frame, so a few words leave trails, fog and
    bloom. Each box shows how deep its stack ends and the GLSL its program becomes.

-   ![A 40 by 25 grid of block and box-drawing glyphs, tilted at many angles, in hues running from green through blue to magenta](assets/agent_transcripts_gallery/madp_chargrid_plasma.png)

    **[charGrid](agent_transcripts.md#madp_chargrid).** A picture as a 40 × 25 grid of glyph
    numbers, rewritten once a tick. Reading the last tick is all Conway's Life needs, and a glyph
    can also be a note, so an arpeggio draws and plays at once.
    [Shape-aware ASCII](ascii_shape.md#live-in-a-char-grid) takes whatever you draw into an `Img`
    and fills the character grid from it each tick.

-   ![A three-by-three grid of colour tiles: two rainbow parents, stripes and spokes, above seven mutated children, each with its program written under it](assets/agent_transcripts_gallery/madp_ga_lead.png)

    **[GA](agent_transcripts.md#madp_ga).** Interactive evolution after Karl Sims: each tile is a
    short colour program run once per pixel, and you are the fitness function. Click two tiles
    and they become the parents of the next generation.

-   ![Photographs of a cat, a dog, a tiger and a red car above a tetrahedron whose edges are labelled with the distances between them](assets/agent_transcripts_gallery/madp_tetra.png)

    **[Tetra](agent_transcripts.md#madp_tetra).** CLIP, an image-and-text model, turns four pictures into four points, and
    the six distances between them become the edges of a tetrahedron. Any four such points fit
    in three dimensions, so the shape keeps all six distances exactly. Drop in your own pictures.

</div>

## Explainers

The first three talks draw on Bartosz Ciechanowski's
[Sound](https://ciechanow.ski/sound/), [Cameras and Lenses](https://ciechanow.ski/cameras-and-lenses/)
and [Lights and Shadows](https://ciechanow.ski/lights-and-shadows/), with new prose and figures you
can run in Field. The fourth takes up Teichmüller maps and the comparison of shapes, following the
work of Gary P. T. Choi and his co-authors. The fifth is a first look at the Mojo language, in six
small programs. The sixth is about bars, pins and the curves they draw. Open a talk to explore its figures, or use the
[presentation engine](presentation_studio.md#live-figures-beside-prose) to give the talk yourself.
The slides can move a figure's controls, and the sound examples are ready to play. The GIF explainer
is a page to read and play with.

<div class="grid cards" markdown>

-   ![The slide "A pulsing sphere": prose on the left, and on the right a live pressure field of orange and blue rings spreading from a small sphere, with a frequency slider](assets/explainer_sound/slides/waves-sphere.png)

    **[Sound](explainer_sound.md).** From molecules in a box to notes, sums of sines, plucked
    strings and pressure waves in a room, with keys you can play and clips you can hear.

-   ![The slide "A box with a hole": prose on the left, and on the right a three-dimensional pinhole box looking at two spheres and the picture forming on its back wall](assets/explainer_cameras/slides/pinhole.png)

    **[Cameras and Lenses](explainer_cameras.md).** A sensor counting light, a box with a hole,
    then glass, lenses, aperture and focus, every picture ray-traced live.

-   ![The slide "Light keeps going": prose on the left, and on the right a white floor beside a red wall lit by a lamp](assets/explainer_lights/slides/bounces.png)

    **[Lights and Shadows](explainer_lights.md).** Power, the cosine factor, distance, solid
    angle and radiance, then soft shadows, coloured light and light that bounces.

-   ![The slide "Two leaves": prose on the left, and on the right an elliptic leaf and a heart-shaped leaf meshed in triangles of one even blue, with six orange landmarks on each](assets/explainer_teichmuller/slides/leaves.png)

    **[Teichmüller Maps](explainer_teichmuller.md).** Conformal and quasi-conformal maps, the
    Beltrami coefficient, the map that distorts least, and a distance between leaf shapes.

-   ![The slide "Half a million points": prose on the left, and on the right a glowing knot of looping ribbons on black, above a drag slider](assets/explainer_mojo/slides/attractor.png)

    **[Mojo in Six Boxes](explainer_mojo.md).** A loop, a type, a plant, a flock, a reaction and
    half a million points: six short Mojo programs, each asking more of the language than the last.

-   ![Two pictures side by side: paper lanterns against a dusk sky, and the same frame as bits for each pixel, black where the sky stands still and orange around each lantern](assets/explainer_gif/hero.gif)

    **[Where the Bytes of a GIF Go](explainer_gif.md).** What each pixel of a GIF costs, the strings
    a compressor finds in a picture, and a slider that puts a price on every bit.

-   ![Five versions of Girl with a Pearl Earring, one for each way a PNG can store a row: untouched but for short marks, then thin lines, vertical bars, diagonal smears and confetti](assets/files_as_pictures/filters.png)

    **[Files as Pictures](files_as_pictures.md).** Drag any file until its records line up, read what you
    pick, and break pictures and sound on purpose.

-   ![The slide "A leg": prose on the left, and on the right a leg of eleven bars above the dots its foot leaves](assets/explainer_machines/slides/leg.png)

    **[Machines That Draw](explainer_machines.md).** A crank, some bars and a pen: nearly straight lines and exact
    ones, legs that walk, a search for the machine that draws your curve, and machines cut from flat plates.

-   ![The slide "One enormous fish": prose on the left, and on the right a small square with a yellow fish in it, beside a page of lenses showing large yellow fish](assets/explainer_moire/slides/giant.png)

    **[When Patterns Meet](explainer_moire.md).** Two sheets of stripes and the bands between them: a calliper, a map of
    a hill, a giant fish made of tiny ones, and a printed picture that walks.

-   ![Dasher in the middle of a sentence: coloured boxes of letters stacked in the order of the alphabet, with the letters that may follow them inside](assets/explainer_dasher/own.png)

    **[A Sentence Is One Number](explainer_dasher.md).** Everything you could write has a place between 0 and 1. Find the
    number for a sentence, read pi as writing, then fly to what you want to say with Dasher, or steer a tune or a drawing.

-   ![Two copies of a photograph of a cat on a railing. The upper has 75 black tiles scattered over it and over a strip of coloured noise beside it. The lower is whole.](assets/explainer_mending/cliff.png)

    **[Pictures That Mend Themselves](explainer_mending.md).** Scribble on a photograph and it comes back exactly, until you cover too much.
    Arithmetic on bytes, a scratch across a tune, and a QR code with a cat on it.

-   ![The slide "The head that copies": prose on the left, and on the right a line of text with blue-green threads arching from the first ozravell to the second, and bars hanging from the letters](assets/explainer_transformer/slides/copy.png)

    **[A Language Model Built by Hand](explainer_transformer.md).** A transformer small enough to read, with every number
    written out: a head that copies, one that counts, a rounding error used as an eraser, and an adder with nothing to carry.

-   ![The slide "An ellipse": prose on the left, and on the right two ellipses round the Sun with pale slices, beside a patch of stars](assets/explainer_mars/slides/kepler.png)

    **[Where Is Mars?](explainer_mars.md).** Wheels on wheels, a moving Earth, four nights of Tycho Brahe's and an ellipse: each
    answer is a machine you can turn, with its misses measured against the width of the Moon.

</div>

# Files as pictures, and how to break them

A file is a long row of numbers from 0 to 255. Give each number a grey, or each three of them a colour, and wrap the
row at some width, and you have a picture. At the wrong width it is a slanted mess. At the right one:

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="files_snap" video="assets/files_as_pictures/snap.mp4" fps="20" transcript="../../dev_docs/agents/transcripts/files_as_pictures.yaml" hide-toasts=true padding="8" wait="0" timeout="600" embed=true hidden=true name="files-snap" alt="A panel of slanted blue, brown and cream stripes with a blue edge on its right. A hand drags the edge, the stripes turn steeper and wider, and at a width of 1224 they lock into Vermeer's Girl with a Pearl Earring. The drag goes a little too far, so that she shears, and comes back."}
fun numbers(js: String) = ui.eval(js).toString().trim('[', ']').split(",").map { it.trim().toDouble() }

ui.waitForSelector(".field-byte-view[aria-busy=false] .fbv-edge", 30000.0)
val (x, y) = numbers(
    "const v = [...document.querySelectorAll('.field-byte-view')].find(v => v.querySelector('.fbv-title').textContent.includes('no header')); const r = v.querySelector('.fbv-edge').getBoundingClientRect(); return [r.x + 3, r.y + r.height * 0.5];",
)
ui.moveMouse(x - 60, y + 90)
ui.pause(400)
// the film starts here
ui.pause(700)
ui.moveMouse(x, y, steps = 12)
ui.pause(300)
ui.mouseDown()
fun to(from: Int, until: Int, each: Int, by: Int = 1) {
    for (k in if (until > from) from..until step by else from downTo until step by) {
        ui.moveMouse(x + k, y)
        ui.pause(each)
    }
}
to(0, 80, 35, by = 4)
to(80, 92, 90)
ui.pause(900)
to(92, 104, 60, by = 2)
to(104, 92, 60, by = 2)
ui.mouseUp()
ui.pause(1600)
```

This page is for finding out what is in a file that nobody has explained, and then for damaging it on purpose. Both use
one panel, and nothing here ever writes to your file.

## Drag a file until it lines up

[`showBytes`](reference/visualization.md#byteviewer-kt--showbytes) puts any `ByteArray`, or a file by its path, on a panel. This is the box in the film. It makes the bytes of a
picture with no header to say how wide they are, and starts at a wrong guess:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/files_as_pictures.yaml" box="files_snap"}
```

Drag the blue edge to change how many bytes go in a row, or type a number. After a click on the picture, the left and right arrow keys move it by one. The
wheel scrolls, and with ++ctrl++ or ++cmd++ it zooms, until every byte shows its value in hexadecimal. **offset** leaves out bytes at
the start, which slides a picture sideways until its left edge is where it should be.

The strip down the right is the whole file, dark where the bytes are orderly and bright where they look random. Click it to go
there.

## Let it guess the width

If you leave `width` out, `showBytes` guesses. When records have a fixed length, a byte is usually like the one a whole record
later, so it compares every byte with the one a row below, at every width up to 8,192. The graph above the picture is the result: the
taller, the more alike the rows. The orange dots are the best guesses, and dragging along the graph sticks to them.

[`likelyWidths`](reference/imaging.md#byte-widths-kt--likelywidths) gives the same guesses to your code. Here it is on four files:

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/ranks.png" capture="box" open-outputs="true" wait-output=true wait="2" padding="12" timeout="240" embed=true name="files-ranks" alt="A table of four files. mystery.dat: likeliest width 22, repeated at 44, 66 and 88. A picture 408 pixels across as a BMP: 1224, repeated at 2448, 3672 and 4896, with 3 also likely. A stereo sound: 2, repeated at 4, 6 and 8, with 3444 and 6892 also likely. The picture as a JPEG: none."}
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

val files = mapOf(
    "mystery.dat" to java.io.File("public/docs/assets/files_as_pictures/mystery.dat").readBytes(),
    "a picture, 408 pixels across, as a BMP" to girl.toBmpBytes(),
    "a stereo sound" to java.io.File("public/docs/assets/audio_render_analysis/pat-dirt-study.wav").readBytes(),
    "the picture as a JPEG" to girl.toJpegBytes(),
)

val rows = files.map { (name, bytes) ->
    val guesses = likelyWidths(bytes)
    val best = guesses.firstOrNull() ?: return@map "| $name | none | | |"
    "| $name | **${best.width}** | ${best.multiples.take(3).joinToString()} | ${guesses.drop(1).take(3).joinToString { "${it.width}" }} |"
}
markdown("| the file | likeliest width | repeated at | also likely |\n|---|---|---|---|\n" + rows.joinToString("\n"))
```

A row twice as long lines up just as well, so every true width comes with its multiples, and the guess is the shortest width
that explains them. More than one guess can be true at once: 3 bytes make a pixel and 1,224 make a row. A sound has 2 bytes in
a number and 4 in a moment of stereo, and those look the same from here; 3,444 is one swing of its lowest drum. Compressed data has no width at all, which is itself worth
knowing. Tables of only a few dozen records, and records with nothing but random numbers in them, can fool it, and a very smooth picture may offer only the 3. Try the other dots, then drag.

## Read what you picked

Now for a file with a secret. `mystery.dat` has 48 bytes of header and then something 22 bytes long, over and over. Look down the columns of its
picture: some never change, some creep up, some flicker, and three of them change together every seven rows.

Drag across the picture to pick bytes. The box is given the range, and [`records`](reference/visualization.md#byteviewer-kt--byteview--records) reads every whole record in it:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/files_as_pictures.yaml" box="files_mystery"}
```

`f32(4)` is the float that starts 4 bytes into the record, `u16(20)` the unsigned 16-bit number 20 bytes in, and so on. Hold the drag
below the picture and it scrolls on through the file:

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="files_mystery" video="assets/files_as_pictures/mystery.mp4" fps="15" transcript="../../dev_docs/agents/transcripts/files_as_pictures.yaml" hide-toasts=true padding="8" wait="0" timeout="600" embed=true hidden=true name="files-mystery" alt="The bytes of mystery.dat as columns of grey, above a black panel. A drag goes down the bytes and holds below them, so that they scroll. In the panel below, broad flat strokes of paint land one after another, smaller and smaller, until they are a portrait of a woman in a blue turban."}
fun numbers(js: String) = ui.eval(js).toString().trim('[', ']').split(",").map { it.trim().toDouble() }

ui.waitForSelector(".field-byte-view[aria-busy=false] .fbv-picture", 30000.0)
val (x, y, tall) = numbers(
    "const v = [...document.querySelectorAll('.field-byte-view')].find(v => v.querySelector('.fbv-title').textContent.includes('mystery')); const r = v.querySelector('.fbv-picture').getBoundingClientRect(); return [r.x, r.y, r.height];",
)
ui.moveMouse(x + 90, y + 60)
ui.pause(500)
// the film starts here
ui.pause(500)
ui.moveMouse(x + 3, y + 3, steps = 10)
ui.mouseDown()
for (k in 1..30) {
    ui.moveMouse(x + 3 + k * 4, y + 3 + (tall - 10) * k / 30)
    ui.pause(40)
}
for (k in 1..20) {
    ui.moveMouse(x + 123, y + tall + k * 5)
    ui.pause(60)
}
fun done() = numbers(
    "const v = [...document.querySelectorAll('.field-byte-view')].find(v => v.querySelector('.fbv-title').textContent.includes('mystery')); return [Number(v.dataset.row)];",
)[0] > 25100
for (k in 1..150) if (!done()) ui.pause(100)
ui.pause(500)
ui.mouseUp()
ui.pause(2000)
```

It was a painting, stroke by stroke: when, where, how wide, what colour, and the number of the stroke.

A pick is a range of bytes, not a rectangle on the screen, so it stays put when you change the width, and the box is told to read it
again. Press **column**, or hold ++alt++, to pick the same few bytes from every row, such as one colour channel. Hold ++shift++ and click
to stretch a pick, and press ++ctrl+a++ or ++cmd+a++ to take everything. Click once, or press
++esc++, to pick nothing again; `onClear` tells the box.

For working out a layout, put the pointer on a byte: the line under the picture reads it as every kind of number at once. A float that is
nonsense at one byte and sensible at the next has told you where it starts.

## Eight looks at one file

The **look** menu decides what a byte, or a few together, becomes. [`bytesToImg`](reference/imaging.md#byte-picture-kt--bytestoimg) makes the same pictures in code:

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/looks.png" scale="1.2" capture="box" open-outputs="true" wait-output=true wait="2" padding="12" timeout="240" embed=true name="files-looks" alt="Eight versions of Girl with a Pearl Earring. RGB is the painting. BGR swaps red and blue, so her skin is blue and her turban tan. Kind is flat orange, blue and green areas. Entropy is a glowing orange blur. Above shows only her outlines, in orange and blue on black. Bit7 is black and white. Bit4 is grey noise with contour lines in it, and Bit1 is noise."}
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)
val raw = ByteArray(408 * 480 * 3) { (girl.data[it] * 255).roundToInt().toByte() }
val row = 408 * 3

fun seen(look: ByteLook) = "ByteLook.$look" to bytesToImg(raw, row, look = look).resize(408, 480)

showImgGrid(
    seen(ByteLook.RGB),
    seen(ByteLook.BGR),
    seen(ByteLook.Kind),
    seen(ByteLook.Entropy),
    seen(ByteLook.Above),
    seen(ByteLook.Bit7),
    seen(ByteLook.Bit4),
    seen(ByteLook.Bit1),
    columns = 4,
    cellSide = 300,
)
```

`Kind` sorts bytes into zero, text, control codes and the rest, and text in a file you do not know jumps out blue. `Above` is the change
from the row above, which goes black where the width is right. The single bits show how deep a picture goes: her face is all in the top few, and
the lowest are noise.

The rest of the menu reads numbers: `I8`, `U16`, `I16`, `U32`, `I32`, `F16`, `F32` and `F64`, orange above zero and blue below, with a button for which
end of the number comes first.

## Watch memory

The bytes needn't come from a file. `showBytes` takes a `FloatArray`, a `ByteBuffer` or a buffer on the GPU, and [`update`](reference/visualization.md#byteviewer-kt--byteview--update) shows it again after it has changed.
This box keeps a sheet of water as an array, a height and then a speed for each point, and drops something in it every forty frames:

```diffstatic_runner {data-lang=kotlin video="assets/files_as_pictures/memory.mp4" capture="box" execution="launch" open-outputs="true" wait-output=true wait-output-kind="display" wait="2" duration="8" fps="20" padding="12" timeout="240" embed=true name="files-memory" alt="A wide panel of fine vertical stripes in orange and blue. Rings spread through them from one point and then another, cross, and bounce off the edges."}
// Two sheets of water, as a simulation keeps them: a height and a speed for each point, both floats.
val across = 200
val down = 110
val water = FloatArray(across * down * 2)
val view =
    showBytes(water, width = across * 8, panelWidth = 960, height = 220, title = "heights and speeds, 4 bytes each")

var frame = 0
eachFrame {
    if (frame++ % 40 == 0) {
        val x = (10 + random() * (across - 20)).toInt()
        val y = (10 + random() * (down - 20)).toInt()
        for (j in -5..5) for (i in -5..5) water[((y + j) * across + x + i) * 2] += exp(-(i * i + j * j) / 6.0).toFloat()
    }
    repeat(3) {
        for (y in 1 until down - 1) for (x in 1 until across - 1) {
            val at = (y * across + x) * 2
            val pull = water[at - 2] + water[at + 2] + water[at - across * 2] + water[at + across * 2] - 4 * water[at]
            water[at + 1] = (water[at + 1] + 0.2f * pull) * 0.995f
        }
        for (at in water.indices step 2) water[at] += water[at + 1]
    }
    view.update(water)
}
```

The fine stripes are the layout: every other number is a height, and the ones between are speeds. If you had packed them wrongly, you would see it.

What a compute shader wrote reads back in the same way. Here a shader fills a buffer of 480 × 270 floats:

```diffstatic {data-lang=glsl transcript-text="../../dev_docs/agents/transcripts/docs_capture/byte_view_gpu.yaml" box="gpu" property="compute"}
```

The box runs it and shows the buffer:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/docs_capture/byte_view_gpu.yaml" box="gpu"}
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/gpu.png" capture="box" open-outputs="true" padding="12" wait="3" timeout="240" embed=true hidden=true name="files-gpu" macro-file="../../dev_docs/agents/transcripts/docs_capture/byte_view_gpu.yaml" capture-box="gpu" alt="A panel of smooth marbled shapes, orange to cream and blue to white, with black where they meet"}
print("shown by the setup transcript")
```

The boxes from [the graphics lessons](afield_four_graphics.md#compute-shader) need a renderer above them, and so does this one. For a `VertexBuffer`, show its `src`, which is the copy your code writes to.

## Break it

[`glitch`](reference/imaging.md#byte-glitch-kt--glitch) gives back a changed copy. Choose the bytes and say what to do to them. A BMP is the place to start, because after its 54-byte header there is
nothing but pixels:

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/edits.png" scale="1.1" capture="box" open-outputs="true" wait-output=true wait="2" padding="12" timeout="240" embed=true name="files-edits" alt="Eight broken versions of the painting. Sorted: slanted bands that each run smoothly from dark to light. Shifted: she has moved right and up, violet skinned, with a green turban. Repeated: a strip of her gold jacket stacked over and over. Shuffled: horizontal strips of her in the wrong order. Reversed: upside down with blue skin. Noise: coloured specks. Added: her face has turned black, blue and cyan. Pasted: a band of coloured noise along the bottom."}
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)
val bmp = girl.toBmpBytes()
val row = 408 * 3
val body = 54 until bmp.size

fun hurt(edit: Glitch.() -> Unit) = decodePicture(bmp.glitch(body, edit)).imageOr(408, 480)

showImgGrid(
    "sort(300, 3)" to hurt { sort(run = 300, size = 3) },
    "shift(row * 90 + 400)" to hurt { shift(row * 90 + 400) },
    "repeat(row * 37)" to hurt { repeat(row * 37) },
    "shuffle(row * 24)" to hurt { shuffle(size = row * 24, seed = 3) },
    "reverse()" to hurt { reverse() },
    "noise(0.3)" to hurt { noise(0.3) },
    "add(90)" to hurt { add(90) },
    "paste(jpeg)" to hurt { paste(girl.toJpegBytes()) },
    columns = 4,
    cellSide = 300,
)
```

Every one of these can be read off the file. A BMP keeps blue before green before red, so a shift that is not a multiple of 3 changes the colours
as well as the place. Its rows go from the bottom up, so the JPEG pasted at the start lands at the foot of the picture. `add` goes past 255 and starts again
at 0, which is where the light parts of her face went.

To keep one, write it somewhere new: `java.io.File("broken.bmp").writeBytes(broken)`.

## The same damage, four formats

Here forty bytes turn to noise, at the same place in four files of the same picture. [`decodePicture`](reference/imaging.md#byte-glitch-kt--decodepicture) opens each as far as it will go and lists what was wrong
with it:

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/formats.png" scale="1.6" capture="box" open-outputs="true" wait-output=true wait="2" padding="12" timeout="240" embed=true name="files-formats" alt="Four versions of the painting. BMP: she looks untouched. PNG: from her eyes down she is stained red, with coloured specks and thin lines. JPEG: from her eyes down the picture has moved to the right and turned warmer, after a short row of coloured blocks. GIF: a ragged line crosses her at the eyes, and below it she has moved a little to the left."}
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

val files = mapOf(
    "BMP" to girl.toBmpBytes(),
    "PNG" to girl.toPngBytes(),
    "JPEG" to girl.toJpegBytes(0.9),
    "GIF" to girl.toGif(colors = 128).bytes,
)

// The same hand on each: 40 bytes, a third of the way in, turned to noise.
val broken = files.map { (name, bytes) ->
    val third = bytes.size * 35 / 100
    val picture = decodePicture(bytes.glitch(third until third + 40) { noise(1.0, seed = 5) })
    print("$name: ${bytes.size} bytes, ${picture.trouble}")
    name to picture.imageOr(408, 480)
}
showImgGrid(*broken.toTypedArray(), columns = 4, cellSide = 300)
```

- **BMP** has a number for each colour of each pixel. Forty bytes are thirteen pixels, somewhere near the right edge.
- **PNG** stores how each pixel differs from its neighbours, then compresses that and adds a checksum. The checksum is wrong now, so many programs would refuse the
  file. Open it anyway and the mistake is passed down from row to row, all the way to the bottom.
- **JPEG** stores 8 × 8 blocks, as codes of different lengths, with each block's brightness and colour given as a change from the last. Damage makes the
  decoder lose its place for a few blocks. When it finds it again the picture has slipped sideways, and the colours stay wrong, because every later change is
  added to a wrong total.
- **GIF** has a code for each run of pixels, and the codes stand for runs seen earlier. A bad one brings in the wrong run, of the wrong length, and everything after it
  slides. [Where the bytes of a GIF go](explainer_gif.md) shows those codes one at a time.

[`fileParts`](reference/imaging.md#byte-glitch-kt--fileparts) says where a file keeps its header, its tables and its pixels, so that you can aim:

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/parts.png" capture="box" open-outputs="true" wait-output=true wait="2" padding="12" timeout="240" embed=true name="files-parts" alt="A table of the parts of four files with their byte ranges. The BMP is a header and pixels. The PNG has headers, checksums and pixels. The JPEG has quantisation and code tables before its pixels. The GIF has a table of colours before its pixels and an end mark after them."}
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

val formats = mapOf(
    "BMP" to girl.toBmpBytes(),
    "PNG" to girl.toPngBytes(),
    "JPEG" to girl.toJpegBytes(),
    "GIF" to girl.toGif().bytes,
)
val rows = formats.map { (name, bytes) ->
    "| $name | " +
        fileParts(bytes).take(7).joinToString(" · ") { "${it.name} ${it.range.first}–${it.range.last}" } +
        " |"
}
markdown("| | parts, and the bytes they fill |\n|---|---|\n" + rows.joinToString("\n"))
```

A few bytes in a JPEG's quantisation table, or in a GIF's colours, change the whole picture.

## Underneath a PNG

A PNG's checksum catches a careless edit, and its compression scrambles one. So go underneath: [`pngRows`](reference/imaging.md#byte-glitch-kt--pngrows) undoes the compression, `glitch` changes what was inside, and [`png()`](reference/imaging.md#byte-glitch-kt--pngrows--png) compresses it
again with the right checksums. The result is a healthy file that any program will open.

Every row of a PNG starts by saying what its numbers are differences from: nothing, the pixel to the left, the one above, the average of those two, or
whichever of left, above and above-left is nearest to a guess, which is called Paeth. The same nine nicks spread in the direction each one looks:

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/filters.png" scale="1.7" capture="box" open-outputs="true" wait-output=true wait="2" padding="12" timeout="240" embed=true name="files-filters" alt="Five versions of the painting. None: nine short marks. Left: thin lines from each mark to the right edge. Above: vertical bars from each mark to the bottom, in which her face turns black, blue and cyan. Average: soft diagonal smears down to the right, like wet paint wiped with a cloth. Paeth: everything right of and below the first mark is bright confetti, with her outline faintly in it."}
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

// The same nine nicks, 60 bytes long, in the rows of a PNG under each of its five filters. png() packs it up properly
// again.
val names = ["none", "left", "above", "average", "Paeth"]
val shown = names.mapIndexed { filter, name ->
    val hurt =
        (1..9).fold(girl.pngRows(filter)) { rows, k ->
            val at = (k * 48 - 20) * rows.rowBytes + 100 + k * 97
            rows.glitch(at until at + 60) { add(70) }
        }
    name to decodePicture(hurt.png(), strict = true).imageOr(408, 480)
}
showImgGrid(*shown.toTypedArray(), columns = 5, cellSide = 300)
```

## Break one by hand

This box puts the two halves of the page together. The bytes of a JPEG are at the top. Wherever you drag, they turn to noise, and the photograph is opened again:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/files_as_pictures.yaml" box="files_break"}
```

`photo` never changes, so each new drag starts from a whole picture, and a click lets go of the bytes and mends it:

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="files_break" viewport="3000x1400" video="assets/files_as_pictures/break.mp4" fps="12" transcript="../../dev_docs/agents/transcripts/files_as_pictures.yaml" hide-toasts=true padding="8" wait="0" timeout="600" embed=true hidden=true name="files-break" alt="Grey noise, the bytes of a JPEG, above the painting. Short drags across the bytes, further down each time, break the painting at lower and lower places: it slips sideways there and changes colour from that point to the bottom, and at the lowest place the rest is lost to flat grey. A last click picks nothing, and the painting is whole again."}
fun numbers(js: String) = ui.eval(js).toString().trim('[', ']').split(",").map { it.trim().toDouble() }

ui.waitForSelector(".field-byte-view[aria-busy=false] .fbv-picture", 30000.0)
ui.pause(500)
// the film starts here
// Measured here and not above, because the page is resized for the film.
val (x, y, tall) = numbers(
    "const b = [...document.querySelectorAll('.box')].find(b => b.uid === 'files_break'); const r = b.querySelector('.fbv-picture').getBoundingClientRect(); return [r.x, r.y, r.height];",
)
ui.pause(800)
for ((across, down) in [40.0 to 0.10, 150.0 to 0.32, 90.0 to 0.55, 170.0 to 0.75, 60.0 to 0.93]) {
    ui.moveMouse(x + across, y + tall * down, steps = 8)
    ui.mouseDown()
    for (k in 1..6) {
        ui.moveMouse(x + across + k * 12, y + tall * down)
        ui.pause(90)
    }
    ui.mouseUp()
    ui.pause(900)
}
// A click lets go, and the photograph is whole again.
ui.moveMouse(x + 130, y + tall * 0.4, steps = 8)
ui.pause(300)
ui.mouseDown()
ui.pause(60)
ui.mouseUp()
ui.pause(1800)
```

## Hear it

A `.wav` is a 44-byte header and then pressures, so it breaks as readily as a BMP. This box cuts a drum loop into slices and deals sixteen of them out in a new order, holds
one until it becomes a tone, and pastes the painting in as if it were sound. Bytes that differ from `original` are drawn pink:

```diffstatic_runner {data-lang=kotlin screenshot="assets/files_as_pictures/sound.png" scale="1.6" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="files-sound" alt="Above, the bytes of the loop, dark, with a wide pink band across them where they were changed. Below, its two waveforms: drum hits, then a run of hits out of order, a dense tone, and a flat quiet stretch where the painting is, before the drums come back."}
val loop = java.io.File("public/docs/assets/audio_render_analysis/pat-dirt-study.wav").readBytes()
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(200, 235)

// 16-bit stereo is 4 bytes for each moment, and a slice of this loop is 3,444 moments long.
val slice = 3444 * 4
fun slices(range: IntRange) = 44 + slice * range.first until 44 + slice * (range.last + 1)

val broken =
    loop
        .glitch(slices(16..31)) { shuffle(slice, seed = 4) }
        .glitch(slices(32..39)) { repeat(slice / 4) }
        .glitch(slices(40..49)) {
            paste(girl.toBmpBytes())
            // Every second byte is the loud half of a number. Turn it down: a picture is noisy.
            for (i in 1 until bytes.size step 2) bytes[i] = (bytes[i] / 6).toByte()
        }

val view = showBytes(broken, width = slice / 5, offset = 44, look = ByteLook.I16, height = 250, title = "a broken loop")
view.original = loop
displayAudioBytes(broken, label = "a broken loop")
```

The tone comes in at two and a half seconds, and the painting just after three. It hums because its rows are all alike, and there are about 290 of them a second:

```diffstatic_runner {data-lang=kotlin audio="assets/files_as_pictures/broken-loop.wav" audio-spec="broken-loop" audio-renderer="afield.media.image.ByteGlitchSoundDocs" embed=true hidden=true name="files-broken-loop-audio"}
// Written by ByteGlitchSoundDocs.renderWav("broken-loop"), with the edits above.
```

Cut sound by whole moments, here 4 bytes, and it stays sound. Cut it at an odd byte and the loud half of each number changes places with the quiet half, which is a blast of noise. Turn the volume down before you try it.

## Credits

The idea of looking at a file this way comes from [vizbin](https://github.com/scottvr/vizbin) by scottvr. No code of
its is used here. *Girl with a Pearl Earring* is by Johannes Vermeer, about 1665, from
[Wikimedia Commons](https://commons.wikimedia.org/wiki/File:1665_Girl_with_a_Pearl_Earring.jpg), and is in the public domain. The drums are Field's own render of
[Dirt-Samples](https://github.com/tidalcycles/Dirt-Samples).

??? aside "How it is checked"
    `BytePictureTest` checks that every byte has one pixel at every look, that the panel's JavaScript and the Kotlin draw the same colours, how often the first
    width is right over 500 made-up records, and that damage never makes a decoder throw. The measurements, including the cost of a drag, are in
    [`dev_docs/BYTE_PICTURES.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/BYTE_PICTURES.md).

## Where to go next

- [Open the boxes on this page](agent_transcripts.md#files_as_pictures) as one document.
- [Where the bytes of a GIF go](explainer_gif.md) takes one format apart, code by code.
- [Pictures that mend themselves](explainer_mending.md) goes the other way: spare bytes that put back what you break.
- [Data](tour_data.md#open-a-file-nobody-has-explained) shows the viewer in the tour, one stop among the ways to look at data.
- [JPEG XL art](jxl_art.md) makes pictures out of the decoder instead of the pixels.
- [Imaging and computer vision](imaging_examples.md) covers `Img`, which every picture here becomes.
- The [reference](reference/imaging.md) lists the rest of [`byte_glitch.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/media/image/byte_glitch.kt).
- Things to try: open a font, a saved game or a file from a synthesiser. Sort only one colour with a column pick. Break a JPEG, save it as a JPEG, and break it again.
  Animate where the damage starts, and make the frames into a GIF.

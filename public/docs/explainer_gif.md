# Where the bytes of a GIF go

Every pixel of a GIF is paid for in bits, and not every pixel costs the same. On the left is a GIF
that Field drew and wrote. On the right is what each of its pixels took to store, from black for almost
nothing to pale yellow for nine bits or more:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/hero.gif" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" source-image="/tmp/docs-lanterns-bits.gif" timeout="240" embed=true name="explainer-gif-hero" alt="Two moving pictures side by side. On the left, paper lanterns rise past a dusk sky of dark blue and dusty red. On the right, the same frames as bits for each pixel: the sky black, each lantern inside a round purple glow, its edges picked out in orange and yellow"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

val frames = 30 { lanterns(it / 30.0) }
val gif = frames.toGif(fps = 12.0, colors = 128)

// The same film twice: as the GIF shows it, and as the bits each pixel took.
val both =
    gif.frames.indices.map { i ->
        val bits = gif.bits(i).colormap("inferno", 0f, 9f)
        montage(["what you see" to gif.frame(i), "what each pixel cost" to bits], columns = 2, cellSide = 320)
    }
display("film", both.toGif(fps = 12.0).also { it.save("/tmp/docs-lanterns-bits.gif") }.bytes)
print(gif)
```

The sky costs nothing after the first frame, because it stays where it is. Each lantern drags a disc of
expense along with it: its glow moves, so it has to be painted again. The expensive outlines are places where
the picture does something it has not done before.

This page takes a GIF apart to show why, then puts one together that spends less.
The figures are live boxes. Run one in Field, and change the lanterns, the colours or the price of a bit.

## Write a GIF

You need a list of [`Img`](imaging_examples.md#the-value-type)s, all the same size, and a frame rate. This box winds a
swirl through a [marbled sheet](marbling.md) and saves it:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/marbling.gif" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" source-image="/tmp/docs-marbling.gif" timeout="240" embed=true name="explainer-gif-marbling" alt="A marbled sheet of dark green, red, yellow and cream drops. A swirl in the middle winds them into a spiral, unwinds, and winds them the other way"}
:::fold imports
import afield.geometry.marbling.*
:::endfold

// Drops of ink on a bath, and one swirl that winds up and unwinds.
val frames =
    30 { i ->
        marbling(320, 200, paper = hexColor("#f6ecd9")) {
                sprinkle(40, radius = 18, colors = [hexColor("#12372f")], seed = 1)
                sprinkle(50, radius = 16, colors = [hexColor("#d6402b")], seed = 2)
                sprinkle(50, radius = 12, colors = [hexColor("#e9cf4a"), hexColor("#f6ecd9")], seed = 3)
                swirl(160, 100, angle = 5 * sin(2 * PI * i / 30), radius = 60)
            }
            .raster(320)
    }
val gif = frames.toGif(fps = 15.0, colors = 32)
gif.save("/tmp/docs-marbling.gif")
display("film", gif.bytes)
print(gif)
```

`toGif` returns a [`Gif`](reference/imaging.md#gif-kt). `display(gif.bytes)` plays it in the box's output and
`gif.save(path)` writes the file. The arguments you'll reach for:

- `colors`, up to 256 for each scene. Flat pictures like this one need few. Skies and skin need more.
- `bitPrice`, how much colour error is worth making to save a bit. It is 1 unless you say otherwise, and most of this
  page is about it. At 0 a picture with few enough colours is copied exactly.
- `dither`, from 0 to 1, how strongly to mix neighbouring pixels to suggest colours the palette lacks.
- `tolerance`, how far a pixel may drift before it is painted again. Try 0.02 on filmed material, where
  grain makes every pixel of a still wall change a little.

A film on disk works the same way. With ffmpeg installed, `videoFrames` reads one as a sequence of `Img`s:

```diffstatic {data-lang=kotlin}
videoFrames("walk.mp4", width = 320, fps = 12.0, duration = 4.0)
    .toList()
    .toGif(fps = 12.0, tolerance = 0.02)
    .save("walk.gif")
```

## A picture becomes a list of strings

A GIF frame has two parts: a palette of at most 256 colours, and one palette number for each pixel, read
along the rows from the top left. The numbers then go through **LZW**, the compressor Terry Welch published in
1984.

LZW keeps a dictionary of strings, where a string is a run of pixels it has met before. At each step it takes
the longest string in the dictionary that matches the pixels ahead, and writes that string's number. Then it adds one
new entry: the string it just wrote, plus the pixel that comes next. So every entry is one pixel longer
than something it already knew.

Here is a small picture of one lantern, 32 pixels across in eight colours, part of the way through. Each white dash is one
code and the pixels it paints. The strips on the right are the dictionary, oldest first. The newest code is blue, and
pink marks the place where its string was first seen:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/dictionary.png" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="explainer-gif-dictionary" alt="A lantern drawn as a grid of coloured squares, bright as far as the middle and dim below. White dashes cross each row, one for each code. One dash is blue, and a pink one just above it marks where the same four pixels came before. To the right are columns of small coloured strips, the dictionary, with one outlined in pink. Below, a slider, codes written, at 150"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

// One lantern, 32 × 24 pixels in eight colours, coded without any dithering.
val small = lanterns(0.23).crop(119, 20, 96, 72).resize(32, 24).toGif(colors = 8, bitPrice = 0.0, dither = 0.0)
val picture = small.frames[0]
val codes = picture.stream.codes
val firstEntry = 8 + 2 // three-bit pixels take codes 0 to 7, then come "clear" and "end"

fun colour(rgb: Int, alpha: Double = 1.0) = vec((rgb shr 16) / 255.0, ((rgb shr 8) and 255) / 255.0, (rgb and 255) / 255.0, alpha)

fun square(x: Double, y: Double, side: Double, paint: Vec4) = fline {
    rect(x, y, side, side)
    filled = true
    stroked = false
    color = paint
}

// A run of pixels as a pen stroke through their middles, starting again on each new row.
fun thread(from: Int, count: Int, ink: Vec4, wide: Double) = fline {
    for (p in from until from + count) {
        val x = p % picture.width * 14 + 7.0
        val y = p / picture.width * 14 + 7.0
        if (p == from || p % picture.width == 0) moveTo(x - 3, y)
        lineTo(x + 3, y)
    }
    thickness = wide
    color = ink
}

fun draw(count: Int) {
    val drawn = mutableListOf<FLine>()
    val done = codes[count - 1].start + codes[count - 1].length
    picture.indices.forEachIndexed { p, index ->
        drawn += square(p % picture.width * 14.0, p / picture.width * 14.0, 13.4, colour(picture.palette[index], if (p < done) 1.0 else 0.22))
    }
    // Every code so far, and the string each one added: its own pixels and the next.
    codes.take(count).forEachIndexed { k, code ->
        drawn += thread(code.start, code.length, vec(1, 1, 1, 0.55), 2.0)
        val row = k % 48
        val x = 470.0 + k / 48 * 94
        for (i in 0..code.length) picture.indices.getOrNull(code.start + i)?.let {
            drawn += square(x + i * 5, row * 7.0, 4.6, colour(picture.palette[it]))
        }
    }
    // The newest code, and where its string was first seen.
    val now = codes[count - 1]
    drawn += thread(now.start, now.length, vec(0.2, 0.95, 1.0, 1.0), 6.0)
    if (now.code >= firstEntry) {
        val k = now.code - firstEntry
        drawn += thread(codes[k].start, now.length, vec(1.0, 0.35, 0.8, 1.0), 6.0)
        drawn += fline {
            rect(470.0 + k / 48 * 94 - 2, k % 48 * 7.0 - 1.5, now.length * 5 + 3.4, 8.6)
            thickness = 1.6
            color = vec(1.0, 0.35, 0.8, 1.0)
        }
    }
    lines(drawn, channel = "picture", w = 860.0, h = 340.0, framing = LinesFraming.fixed(0.0, 0.0, 860.0, 340.0))
    markdown(
        "readout",
        "Code **$count** of ${codes.size}: number ${now.code}, written in ${now.bits} bits, paints **${now.length}** " +
            "pixel${if (now.length == 1) "" else "s"}. So far: $done of ${picture.indices.size} pixels in ${codes.take(count).sumOf { it.bits }} bits.",
    )
}

draw(150)
controlGroup {
    slider("codes written", 1.0, codes.size.toDouble(), step = 1.0, initialValue = 150.0) { draw(it.toInt()) }
}
```

Drag **codes written** back to the start. The first codes paint one or two pixels each. As the
dictionary fills the dashes grow, because flat stretches repeat and each repeat can be a pixel longer.

The decoder never receives the dictionary. It sees the same codes in the same order, so it can add the same
entries as it goes.

## What each pixel costs

A code is written in as few bits as will hold the largest number in use: 9 at first for a large palette, up to 12.
A code that paints one pixel spends all of those bits on it. One that paints forty spends a fraction of a bit
on each. `gif.bits(i)` shares out every code among its pixels and gives you the result as an `Img`.

Here is a single frame in 64 colours. It has no earlier frame to lean on, so everything has to be paid for:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/heat.png" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="explainer-gif-heat" alt="Above, lanterns against a dusk sky. Below, the same picture as bits: purple over most of the sky with black bands through it, orange and yellow around the lanterns, and three thin bright lines straight across"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

val still = lanterns(0.23)
val plain = still.toGif(colors = 64, bitPrice = 0.0)
val stream = plain.frames[0].stream

showImgGrid(
    "64 colours, dithered" to plain.frame(0).upscaleNearest(2),
    "bits: black is 0, pale yellow is 9 or more" to plain.bits(0).colormap("inferno", 0f, 9f).upscaleNearest(2),
    columns = 1,
    cellSide = 640,
)
val painted = plain.bits(0).sum()
print("${painted.f0} bits paint pixels, ${stream.controlBits} do not: ${((painted + stream.controlBits) / 8).f0} bytes of image data, and there are ${stream.data.size}")
print(stream)
```

The numbers under the box add up. The bits of all the pixels, with the few that paint nothing, make exactly the
image data in the file.

The dark patches in the sky are places where one palette colour covers a wide area. Elsewhere the sky is purple, although
it looks just as plain. There the colour falls between two palette entries, and the encoder has mixed the two
in a fine pattern: that is dithering. Your eye averages the pattern away, but LZW has to spell it out, and a pattern that never quite repeats
makes short strings.

The thin bright lines straight across are something else. A GIF's dictionary holds 4096 strings and then it is full. The
encoder can go on using it, or write a code that empties it and begin again. At each line it has just begun
again, and for a few hundred pixels it knows nothing.

## Only paint what moves

A frame may be smaller than the picture, and one palette number can mean "leave this pixel alone". Here are the first four
frames of the film at the top as they are in the file, with the pixels left alone shown black:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/written.png" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="explainer-gif-written" alt="Four frames. The first is the whole picture. In the other three only the lanterns and the discs of glow around them are painted, with ragged black gaps between and inside them"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

val gif = 30 { lanterns(it / 30.0) }.toGif(fps = 12.0, colors = 128)

// The frame as it is in the file: pixels marked "leave this alone" are left black here.
fun written(index: Int): Img {
    val f = gif.frames[index]
    return Img.generateRGB(w, h) { x, y ->
        val i = if (x in f.x until f.x + f.width && y in f.y until f.y + f.height) f.indices[(y - f.y) * f.width + x - f.x] else f.transparent
        val rgb = if (i == f.transparent) 0 else f.palette[i]
        Triple((rgb shr 16) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f)
    }
}

showImgGrid(
    *[0, 1, 2, 3].map { "frame ${it + 1}: ${gif.bytesOfFrame(it)} bytes" to written(it).upscaleNearest(2) }.toTypedArray(),
    columns = 2,
    cellSide = 480,
)
```

The first frame paints everything. After that the sky between the lanterns is never written again. A row of
untouched pixels is the same number over and over, the easiest string there is.

Look inside the glows and there are holes there as well. Those pixels did change, but what was already on the screen was close enough,
and leaving them alone made a longer string. That is the encoder weighing colour against bits.

## Put a price on a bit

An ordinary encoder picks the palette colour nearest to each pixel, and only then compresses. It
never asks what the choice will cost. This one asks. It follows the strings the dictionary holds at that moment, and for each
adds up the colour error it would make and the pixels it would cover. The best string wins:

> score = `bitPrice` × bits saved − extra colour error

The price is usually written λ. At 0 only colour counts. As it rises, the encoder accepts a colour that is
a little wrong for the sake of a string it already knows. The error is not thrown away: like any dithering error it is passed to
the pixels around, which lean the other way to make up for it. So the sky keeps its colour, and only its
grain changes, towards patterns that LZW has met before.

Drag **bit price** and watch the picture, its cost and its size together:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/price.png" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="explainer-gif-price" alt="The lanterns at a bit price of 3, above the same picture as bits, now mostly black and dark purple. Below, the size in bytes and a bit price slider"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

val still = lanterns(0.23)
val free = still.toGif(colors = 64, bitPrice = 0.0)

fun draw(price: Double) {
    val gif = still.toGif(colors = 64, bitPrice = price)
    val codes = gif.frames[0].stream.codes.size
    showImgGrid(
        "bit price ${price.f1}" to gif.frame(0).upscaleNearest(2),
        "${gif.bytes.size} bytes" to gif.bits(0).colormap("inferno", 0f, 9f).upscaleNearest(2),
        channel = "picture",
        columns = 1,
        cellSide = 640,
    )
    markdown(
        "readout",
        "**${gif.bytes.size}** bytes, ${(100.0 * gif.bytes.size / free.bytes.size).f0}% of the size at a price of 0. " +
            "$codes strings, ${(w * h / codes.toDouble()).f1} pixels each.",
    )
}

draw(3.0)
controlGroup {
    slider("bit price", 0.0, 30.0, step = 0.1, initialValue = 3.0) { draw(it) }
}
```

Up to 1 or 2 the change is hard to find. By 10 the dithering has turned into short horizontal strokes. At 30 it is
a texture you might choose for its own sake.

Close up, at four prices:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/prices.png" scale="2" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="explainer-gif-prices" alt="Four rows, at bit prices 0, 1, 8 and 60: a lantern close up on the left and its bits on the right. The glow is smooth in the first two rows, streaked in the third and coarsely grained in the last, while the bits go from purple and orange to nearly black. Only the lantern's sides stay bright"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

val still = lanterns(0.23)
showImgGrid(
    *[0.0, 1.0, 8.0, 60.0]
        .flatMap { price ->
            val gif = still.toGif(colors = 64, bitPrice = price)
            // The same corner of the picture and of its bits, close up.
            [
                "bit price ${price.f0}" to gif.frame(0).crop(130, 90, 120, 80).upscaleNearest(4),
                "${gif.bytes.size} bytes" to gif.bits(0).crop(130, 90, 120, 80).colormap("inferno", 0f, 9f).upscaleNearest(4),
            ]
        }
        .toTypedArray(),
    columns = 2,
    cellSide = 480,
)
```

The outlines of the lanterns stay expensive longest. An edge in the wrong place is a large
error, and no string is worth that.

## The strings themselves

Give every string its own hue and make the long ones bright, and you can see what the compressor sees:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/strings.png" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="explainer-gif-strings" alt="Two pictures made of thin horizontal dashes in every hue. In the upper one the dashes are short and dark, darkest around the lanterns. In the lower one they are long and pale across the sky, with small dark patches where the lanterns are"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

val still = lanterns(0.23)

// Give every string a hue of its own, and make the long ones bright.
fun strings(bitPrice: Double): Pair<String, Img> {
    val gif = still.toGif(colors = 64, bitPrice = bitPrice)
    val codes = gif.frames[0].stream.codes
    val code = gif.codeOfPixel(0)
    val picture = Img.generateRGB(w, h) { x, y ->
        val k = code[y * w + x]
        val c = okhsl(k * 0.61803 % 1.0, 0.85, (0.12 + 0.13 * log2(codes[k].length.toDouble())).coerceAtMost(0.85))
        Triple(c.x, c.y, c.z)
    }
    return "bit price ${bitPrice.f0}: ${codes.size} strings" to picture.upscaleNearest(2)
}

showImgGrid(strings(0.0), strings(10.0), columns = 1, cellSide = 640)
```

Without a price the lanterns are dark thickets of one- and two-pixel strings, and dithering has chopped the sky into
crumbs. With one, the same picture is woven from less than half as many threads.

## What it buys

There are two ways to make a GIF smaller: use fewer colours, or put a price on bits. Here are both on the same eight frames.
The quality is PSNR, a measure of the error against the original where higher is better. It is taken after a small blur (a Gaussian of
one pixel), since dithering is meant to be seen from far enough away to average:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_gif/chart.png" capture="box" open-outputs="true" wait-output=true wait="3" padding="12" timeout="240" embed=true name="explainer-gif-chart" alt="A chart of quality against kilobytes a frame. The green line, 255 colours with a price from 0 to 60, stays well above and to the left of the blue line, fewer colours, until they meet at 29 kilobytes"}
:::fold the lanterns, 320 × 180
val w = 320
val h = 180
val cloud = smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b -> a + 0.4f * b - 0.7f }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c = mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) + vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }
:::endfold

// Eight frames, 320 × 180. Quality is measured after a small blur, as an eye a little way off would see it.
val frames = 8 { lanterns(it / 30.0) }
val soft = frames.map { it.gaussianBlur(1.0) }

fun measured(colors: Int, bitPrice: Double): Pair<Double, Double> {
    val gif = frames.toGif(fps = 12.0, colors = colors, bitPrice = bitPrice)
    val quality = frames.indices.map { gif.frame(it).gaussianBlur(1.0).psnr(soft[it]) }.average()
    return gif.bytes.size / 1000.0 / frames.size to quality
}

val fewer = [12, 24, 48, 90, 128, 180, 255].map { measured(it, 0.0) }
val dearer = [0.0, 0.1, 0.3, 1.0, 3.0, 8.0, 20.0, 60.0].map { measured(255, it) }

showChart(
    Chart(title = "size against quality, eight frames", xLabel = "kB a frame", yLabel = "PSNR after blur, dB")
        .line("fewer colours, price 0", fewer.map { it.first }, fewer.map { it.second })
        .points("fewer colours, price 0", fewer.map { it.first }, fewer.map { it.second })
        .line("255 colours, price 0 to 60", dearer.map { it.first }, dearer.map { it.second })
        .points("255 colours, price 0 to 60", dearer.map { it.first }, dearer.map { it.second })
)
print("fewer colours: " + fewer.joinToString { "${it.first.f1} kB ${it.second.f1} dB" })
print("a dearer bit: " + dearer.joinToString { "${it.first.f1} kB ${it.second.f1} dB" })
```

For this film it is better to keep the colours and raise the price. At about 50 dB, taking colours away
needs roughly 22 kB a frame, and pricing the bits needs 12. The two lines meet at the right, where the price is 0 and both have all
255 colours.

Other films gain less. The sky here stands still, and its smooth gradients need the dithering that a price
tidies up. Where everything moves and nothing repeats, there are few strings worth waiting for.

## Credits

The idea of choosing a GIF's pixels by what they will cost the compressor comes from
[supergif](https://github.com/jordanful/supergif) by jordanful, which describes itself as using "the cost of compressing each
pixel to guide color choices". [gifsicle](https://www.lcdf.org/gifsicle/)'s `--lossy` option also bends pixels to suit LZW. Field's
encoder is its own, written from the [GIF89a specification](https://www.w3.org/Graphics/GIF/spec-gif89a.txt).

??? aside "How the encoder is checked"
    `GifTest` reads every GIF back with a decoder that is not Field's, the JDK's `javax.imageio` and also ffmpeg where it is
    installed, and compares every pixel and every frame time. It finds each frame's image data by walking the file, reads
    each code from the bits where the encoder says it put it, and checks that the pixels' bits add up to the
    data's length. The search, its settings and measurements against other encoders are in
    [`dev_docs/GIF_ENCODER.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/GIF_ENCODER.md).

## Where to go next

- [Open the boxes on this page](agent_transcripts.md#explainer_gif) as one document.
- [Files as pictures](files_as_pictures.md) breaks a GIF on purpose, beside a BMP, a PNG and a JPEG, and shows any file as a picture you can drag.
- [JPEG XL art](jxl_art.md#why-this-is-compression) looks at compression from the other end: pictures that take no
  bits for any pixel, because the decoder guesses every one.
- [A sentence is one number](explainer_dasher.md) packs text without a dictionary: a good guesser, and one long number.
- [A language model built by hand](explainer_transformer.md) puts a price in bits on every letter of a sentence, and copies what it has read before.
- [Hölder dither](holder_dither.md) dithers in lines and dots that you choose.
- [Marbling with lines](marbling.md) makes flat colours with clean edges, which GIF likes best.
- [Imaging and computer vision](imaging_examples.md) covers `Img`, and the [reference](reference/imaging.md#gif-kt) lists
  everything a `Gif` can tell you.
- Things to try: colour `gif.codeOfPixel(i)` by the frame where each string was first seen; give faces a higher price than
  walls; or dither with a pattern picked to compress well, and see whether you like it better than noise.

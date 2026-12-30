# Imaging and computer vision

`afield.media.image` can look at a picture as well as make one. Its CPU imaging and computer-vision
family has a single value type, `Img`, and around it a set of operations that turn a raster into
structure, from convolution and gradients up through edges, corners, lines, blobs, pyramids, warps
and motion. It is the raster counterpart to the time-domain
[timeseries toolkit](spectral_examples.md#filter-chains-as-layered-curves) and the frequency-domain
[spectral family](spectral_examples.md#from-time-to-frequency), and it is built the same way: pure Kotlin, no external
dependency, works headless in a box.

Every detector here reduces pixels to *geometry*, and geometry in Field is an
[`FLine`](fline_examples.md), so a Canny result, a set of corners, a Hough line or an optical-flow
field lands in the same drawing, animation and export machinery as anything you drew by hand.
Scalar responses colour-map through the same [`Colormaps`](rectsl_examples.md) tables RectSL uses.
And `Img` implements `ToHTML`, so evaluating one in a box shows the picture, not `Img@3f1a2b`.

For learned estimates of depth and image content, see [depth and CLIP](onnx.md), which runs
neural models over the same RGBA bytes an `Img` can produce. For body pose, hands and faces in a
webcam or a film, [Computer vision in Python](python_cv.md) runs OpenCV and mediapipe in a Python box.
To go the other way and make an `Img` from a few dozen bytes, [JPEG XL art](jxl_art.md) decodes
the decision trees JPEG XL uses to predict pixels.
[Files as pictures](files_as_pictures.md) shows the bytes themselves, of any file, and breaks picture files on purpose.

To turn a list of `Img`s into a small animation, use `toGif`. [Where the bytes of a GIF go](explainer_gif.md)
shows how it chooses its colours.

## The value type

An image is a size, a channel count and a flat array of floats:

```diffstatic {data-lang=kotlin}
Img(width, height, channels, data)
```

`width * height * channels` floats, interleaved, row-major, origin **top-left**, the same layout
`BufferedImage`, PNG and a GPU upload all want. Channels are 1 (scalar / gray / mask / gradient /
distance), 3 (RGB) or 4 (RGBA); nothing else.

Three choices change what the numbers mean:

- **Float, not bytes.** Every operation is float math. Operations keep floating-point values through the pipeline instead of quantising to bytes
  at every stage; clamping happens on output.
- **Signed where it should be.** Gradients, Laplacians and differences legitimately go negative and
  are left that way. `colormapDiverging(...)` is the right way to look at them.
- **Gradients are in true units-per-pixel.** The Sobel derivative factor is `[-1, 0, 1]/2` and the
  smoothing factor is normalised, so `sobel().dx` on a ramp of slope *s* really is *s*, and a unit
  step edge integrates to a total gradient of exactly 1. A threshold like `0.05` therefore means
  the same thing on every gradient operator here.

Build one from a function, a file, a `BufferedImage`, PNG bytes or a plain `FloatArray`:

```diffstatic {data-lang=kotlin}
val ramp = Img.generate(64, 64) { x, _ -> x / 63f }
val photo = imgFromFile("cat.png") // javax.imageio under the hood
val fromGl = floatsToImg(heights, w, h) // a heightfield, a spectrogram, any scalar grid
```

## Basics — resample, luma, HSV, threshold

`resize` area-averages when it shrinks (the anti-aliased answer) and interpolates bilinearly when it
grows. `luma()` is BT.709. `otsuThreshold()` computes the best two-way split of the histogram rather
than making you guess a number.

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/basics.png" wait="1.5" capture="box" open-outputs="true" padding="20"}
:::static
// An Img is width x height x channels floats, interleaved, origin top-left.
// Build one straight from a function of (x, y) — the usual way to make a test image.
val card =
    Img.generateRGB(240, 180) { x, y ->
        val u = x / 239f
        val v = y / 179f
        val disc = if (hypot(x - 60.0, y - 60.0) <= 34.0) 1f else 0f
        val bar = if (y in 130..142 && x in 20..219) 1f else 0f
        Triple(
            (0.15f + 0.7f * u * (1f - disc) + disc * 0.9f + bar).coerceIn(0f, 1f),
            (0.15f + 0.6f * v + disc * 0.25f + bar).coerceIn(0f, 1f),
            (0.55f - 0.4f * u + disc * 0.1f + bar).coerceIn(0f, 1f),
        )
    }

val gray = card.luma() // BT.709 perceptual grayscale
val hsv = card.rgbToHsv() // h, s, v each in 0..1
val small = card.resize(60, 45) // area-averaged (anti-aliased) downsample
val backUp = small.resize(240, 180) // bilinear upsample: the detail is really gone
val t = gray.otsuThreshold() // computed, not guessed

showImgGrid(
    "source RGB (${card.width}x${card.height})" to card,
    "luma()" to gray,
    "hue channel" to hsv.channel(0),
    "saturation channel" to hsv.channel(1),
    "resize(60,45) then back up" to backUp,
    "thresholdOtsu() @ ${t.f3}" to gray.threshold(t),
    columns = 3,
    cellSide = 260,
)
println(
    "Img ${card.width}x${card.height} x${card.channels} ch, mean ${card.mean().f3}, " +
        "otsu ${t.f3}, foreground ${gray.threshold(t).data.count { it > 0.5f }} px",
)
```

![](assets/imaging_examples/basics.png)

`showImgGrid(...)` is the fastest way to see a whole pipeline: it lays captioned panels out side by
side, maps every panel through one shared display range, and pushes one PNG to the box output through
`Img.toPngBytes()` → `PngEncoder` → `display(...)`. Ordinary images use `0..1`; out-of-range panels
choose one common automatic range, or you can pass `displayRange = -1f..1f` (for example). No AWT is
involved, so it works anywhere.

## Choosing a filter

This box runs four smoothers over the same noisy image and prints each one's residual against the
clean source. On impulse noise the median is two orders of magnitude better than the Gaussian.
The bilateral filter, which is excellent at preserving edges, is bad at impulses: a salt pixel is
far away in *range* and so keeps its own weight.

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/filters.png" wait="1.5" capture="box" open-outputs="true" padding="20"}
:::static
// A clean synthetic source, and the same source with 4% salt-and-pepper corruption.
val clean =
    Img.generate(240, 180) { x, y ->
        var v = 0.12f + 0.10f * (y / 180f)
        if (hypot(x - 60.0, y - 70.0) <= 34.0) v = 0.85f
        if (x in 120..185 && y in 30..95) v = 0.65f
        if (y in 135..142 && x in 20..219) v = 0.95f
        v
    }
val rng = kotlin.random.Random(11)
val noisy = clean.copy()
repeat((noisy.pixelCount * 0.04).toInt()) {
    noisy.data[rng.nextInt(noisy.pixelCount)] = if (rng.nextBoolean()) 0f else 1f
}

val gauss = noisy.gaussianBlur(2.0) // separable, normalised: preserves the image mean
val med = noisy.median(2) // the right tool for impulse noise
val bil = noisy.bilateral(sigmaSpace = 3.0, sigmaRange = 0.12)
val sharp = clean.gaussianBlur(2.0).unsharpMask(sigma = 2.0, amount = 1.4)

showImgGrid(
    "clean source" to clean,
    "+ 4% salt-and-pepper" to noisy,
    "gaussianBlur(2.0)" to gauss,
    "median(2)" to med,
    "bilateral(3.0, 0.12)" to bil,
    "blur then unsharpMask(2.0, 1.4)" to sharp,
    columns = 3,
    cellSide = 260,
)
println(
    "residual vs clean — gaussian ${gauss.meanAbsDiff(clean).f4}, " +
        "median ${med.meanAbsDiff(clean).f4}, " +
        "bilateral ${bil.meanAbsDiff(clean).f4}",
)
```

![](assets/imaging_examples/filters.png)

`boxBlur(radius)` is also there, computed with running sums so its cost is independent of the
radius, and `boxBlurApproxGaussian(sigma)` chains three of them when sigma is large and you care
more about speed than about the exact kernel shape.

## Gradients, edges, and the FLines they become

`sobel()` returns a `Gradient`: `dx`, `dy`, and derived `magnitude()`, `orientation()` and a
hue-encoded `toColorImg()`. `canny()` runs the four classic stages (smooth, gradient, non-maximum
suppression, hysteresis) and returns a thin binary mask. `toContourFLines(...)` traces that mask and
hands back drawable `FLine`s, simplified with Ramer–Douglas–Peucker so a staircase pixel boundary
becomes a handful of straight runs.

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/edges.png" wait="1.5" capture="box" open-outputs="true" padding="20"}
:::static
val src =
    Img.generate(240, 180) { x, y ->
        var v = 0.12f + 0.08f * (y / 180f)
        if (hypot(x - 62.0, y - 70.0) <= 34.0) v = 0.85f
        if (x in 120..185 && y in 30..95) v = 0.68f
        val tx = x - 210.0
        val ty = y - 40.0
        if (ty in 0.0..60.0 && abs(tx) <= ty * 0.5) v = 0.95f
        v
    }

// Sobel here is scaled to true units-per-pixel: a unit step edge integrates to 1.
val grad = src.sobel()
val edges = src.canny(low = 0.05, high = 0.11, sigma = 1.2)
val auto = src.cannyAuto() // thresholds derived from this image's own gradients

// Edges are geometry, and geometry in Field is an FLine.
val flines = edges.toContourFLines(minPerimeter = 12, simplifyTolerance = 1.2)

showImgGrid(
    "source" to src,
    "sobel().dx (signed, coolwarm)" to grad.dx.colormapDiverging("coolwarm"),
    "sobel().dy (signed, coolwarm)" to grad.dy.colormapDiverging("coolwarm"),
    "magnitude (inferno)" to grad.magnitude().normalized().colormap("inferno"),
    "orientation as hue x magnitude" to grad.toColorImg(),
    "canny(0.05, 0.11)" to edges,
    columns = 3,
    cellSide = 260,
)
println(
    "|grad| max ${grad.magnitude().max().f3}; " +
        "canny ${edges.data.count { it > 0.5f }} px, cannyAuto ${auto.data.count { it > 0.5f }} px; " +
        "${flines.size} FLines, ${flines.sumOf { it.nodes.size }} nodes total",
)
```

![](assets/imaging_examples/edges.png)

`dx` fires on vertical edges and `dy` on horizontal ones; the orientation panel wheels its hue right
around the disc, because that is what the gradient direction does.

### Canny on low-contrast images

A `(low, high)` pair tuned on a bright synthetic card finds almost nothing in a dark, softly-lit
photograph. The thresholds are in gradient-magnitude units, and a dark image does not reach them.
`cannyAuto(...)` derives them from the image's own distribution: it takes a percentile of the
non-maximum-suppressed magnitudes as the strong seed threshold and Canny's own recommended ratio for
the weak one.

The figure below is a real repo PNG run through the whole pipeline. The fixed pair finds 252 edge
pixels, barely the car at all. `cannyAuto()` finds 1952, and traces the whole silhouette; the last
panel is those edges as 57 `FLine`s drawn back over the source.

![](assets/imaging_gallery/00-real-image.png)

For a scanned drawing, where you want one curve down the middle of each stroke rather than the
edges on either side of it, see [polyvector vectorization](polyvector.md).

## Corners

Three detectors, all on a square whose corners are at exactly known coordinates, so each detector's
answer can be measured against the truth.

- `harrisResponse()` — \( \det(M) - k\,\operatorname{trace}(M)^2 \) over the structure tensor. Large and positive at a
  corner, **negative along an edge**, near zero on flat ground; the diverging colour map in the
  figure is showing exactly that sign structure.
- `shiTomasiResponse()` — the smaller eigenvalue of the same tensor. No magic `k`, and directly
  interpretable: it is the weakest intensity variation over any direction, so a large value means
  the point is localisable in *both* axes. A straight edge scores ~0, which is the aperture problem
  stated numerically. This is the response an optical-flow tracker wants, and
  `goodFeaturesToTrack(...)` is its friendlier name.
- `fastCorners()` — no gradients and no eigenvalues, just a wrap-around run-length test on a
  16-pixel circle. Much faster, and it scores each corner by the largest threshold at which it would
  still qualify.

![Four panels. The Harris response is blue along the square's edges and red at its four corners; the Shi–Tomasi response is dark except for a bright spot at each corner; Harris and FAST corners are marked on the square with crosses and boxes](assets/imaging_gallery/04-corners.png)

The two response maps are drawn from a 240 px copy of the square, shown 1:1, and raised to the 0.25
power so the weak values show.

Run headless, Harris and Shi–Tomasi each return exactly four corners, and the worst of the four sits
**0.94 px** from the true corner of the square (sub-pixel refinement is on by default, via a
three-tap parabola fit in x and y). `cornersToFLines(...)` turns them into drawable crosses or boxes.

## Hough lines

Every edge pixel votes for every line through it; a real line becomes a bright peak in `(rho, theta)`
accumulator space, with no grouping step in between.

The figure has three planted lines and a decoy ring. All three lines come back at their exact polar
coordinates: `(rho=1500, θ=0.00)`, `(rho=400, θ=1.57)`, `(rho=283, θ=2.36)`. The ring is not
fitted.

![](assets/imaging_gallery/05-hough.png)

`HoughLine.clipTo(w, h)` clips the infinite line to the image rectangle, and `linesToFLines(...)`
gives you the visible segments as `FLine`s. `houghCircles(...)` is there too, for a known radius
range.

## Morphology, blobs and distance

`erode` / `dilate` / `open` / `close` with square, disc or cross structuring elements;
`connectedComponents(...)` for labels plus per-blob area, bounding box, centroid and fill ratio;
`distanceTransform()` for the exact Euclidean distance to the nearest background pixel (the
Felzenszwalb–Huttenlocher two-pass algorithm, not a chamfer approximation).

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/morphology.png" wait="1.5" capture="box" open-outputs="true" padding="20"}
:::static
// Three disjoint discs of known radius, then noise on top of them.
val discs = [Triple(55.0, 60.0, 28.0), Triple(150.0, 55.0, 20.0), Triple(110.0, 135.0, 14.0)]
val clean =
    Img.generate(220, 180) { x, y ->
        if (discs.any { (cx, cy, r) -> hypot(x - cx, y - cy) <= r }) 0.85f else 0.15f
    }
val rng = kotlin.random.Random(3)
val noisy = clean.copy()
repeat((noisy.pixelCount * 0.03).toInt()) {
    noisy.data[rng.nextInt(noisy.pixelCount)] = if (rng.nextBoolean()) 0f else 1f
}

val mask = noisy.thresholdOtsu()
val cleaned = mask.open(2, StructuringElement.DISC).close(2, StructuringElement.DISC)
val cc = cleaned.connectedComponents(8)
val dt = cleaned.distanceTransform()

showImgGrid(
    "noisy source" to noisy,
    "thresholdOtsu()" to mask,
    "open(2,DISC).close(2,DISC)" to cleaned,
    "erode(4)" to cleaned.erode(4, StructuringElement.DISC),
    "dilate(4)" to cleaned.dilate(4, StructuringElement.DISC),
    "distanceTransform (magma)" to dt.normalized().colormap("magma"),
    columns = 3,
    cellSide = 250,
)
println("${cc.count} components after cleaning (planted ${discs.size} discs):")
cc.components
    .sortedByDescending { it.area }
    .forEach {
        println(
            "  area=${it.area} centroid=(${it.centroidX.f1}, ${it.centroidY.f1}) " +
                "bbox=${it.boundingWidth}x${it.boundingHeight} fill=${it.fillRatio.f2}",
        )
    }
println("distance-transform peak ${dt.max().f1} (largest planted radius ${discs.maxOf { it.third }})")
```

![](assets/imaging_examples/morphology.png)

Three discs in, three components out, with areas of 2419, 1226 and 584 against the analytic
\( \pi r^2 \) of 2463, 1257 and 616 (the shortfall is the `open(2)` erosion), and centroids at (54.8, 60.1),
(150.1, 55.0) and (110.2, 134.9) against planted centres of (55, 60), (150, 55) and (110, 135).

For sub-pixel-smooth contours rather than a pixel-staircase boundary, `isoContourFLines(iso)` adapts
the image to the `ScalarField2D` that Field's existing marching-squares extractor
([contours](fline_examples.md)) already marches, so a distance transform or a blurred response
becomes a smooth curve with no glue code.

### Skeletons: a stroke down the middle of each blob

`thin()` wears every blob in a mask down from its boundary (Zhang–Suen thinning) until a line one
pixel wide is left down its middle. Connectivity and holes survive, so a bar becomes its midline and
a ring stays a ring. `toSkeletonFLines(...)` traces that line into `FLine`s: one per branch, with
branches meeting at a shared point where three or more strokes join, and a ring coming back closed.
Where `toContourFLines` draws around a shape, this draws through it.

A toothed boundary grows a short whisker off the skeleton at every tooth. `pruneSpurs` removes any end branch
shorter than that many pixels, repeating until none is left:

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/skeleton.png" wait="1.5" capture="box" open-outputs="true" padding="20"}
:::static
// A ring, a "Y" and a bar whose outlines carry sharp teeth.
// Each tooth pulls a short whisker off the skeleton.
fun teeth(t: Double, period: Double) = 7.0 * abs((t / period) % 1.0 * 2 - 1)
val mask =
    Img.generate(260, 180) { x, y ->
        val r = hypot(x - 60.0, y - 70.0)
        val angle = atan2(y - 70.0, x - 60.0) + PI
        val ring = r in 24.0..(36.0 + teeth(angle, PI / 7))
        val stem = abs(x - 170) <= 6 + teeth(y.toDouble(), 14.0) && y in 90..160
        val armL = abs((x - 170) - (y - 90)) <= 9 && y in 30..90 && x <= 172
        val armR = abs((x - 170) + (y - 90)) <= 9 && y in 30..90 && x >= 168
        val bar = abs(y - 150) <= 5 + teeth(x.toDouble(), 16.0) && x in 20..110
        if (ring || stem || armL || armR || bar) 1f else 0f
    }.threshold(0.5f)

val raw = mask.toSkeletonFLines()
val pruned = mask.toSkeletonFLines(pruneSpurs = 12)

showImgGrid(
    "mask" to mask,
    "toSkeletonFLines()" to mask.toRGB().drawFLines(raw, thickness = 2.0),
    "pruneSpurs = 12" to mask.toRGB().drawFLines(pruned, thickness = 2.0),
    columns = 3,
    cellSide = 260,
)
println("${raw.size} branches unpruned, ${pruned.size} after pruneSpurs = 12")
println("closed: ${pruned.count { it.nodes.last() is FLine.Close }}")
```

![](assets/imaging_examples/skeleton.png)

## Multiscale

`gaussianPyramid(levels)` halves each octave (blurring first, so it does not alias);
`laplacianPyramid(levels)` splits the image into band-pass detail plus a coarse residual, and
`reconstruct()` inverts it. The round-trip is exact to within float precision, at a maximum
absolute error of **5.96e-08** on the figure below. That is small enough to build multiband
blending and detail transfer on, rather than only to look at.

![A 240 px test image with a finely checked disc, a striped square, a row of dots and a thin bar, taken down a four-level Gaussian pyramid: the check is gone at 120 px, the stripes at 60 px, and at 30 px only the shapes are left. The three Laplacian bands hold the check and the sharp edges, then the stripes, then the broad outlines](assets/imaging_gallery/07-pyramids.png)

(Levels below the base are magnified by integer pixel replication for display; each caption states
the real size and the zoom factor.)

## Geometry — affine and projective warps

`Affine2D` uses the same six-number layout as `java.awt.geom.AffineTransform` and SVG's
`matrix(a, b, c, d, e, f)`. `Homography` is the 3×3 projective version. `warpAffine` and
`warpPerspective` map **source → destination** and invert internally, doing the correct backwards
resample, so there are no holes.

`findHomography(src, dst)` is the Direct Linear Transform: exact through four correspondences,
least-squares through more. The points are Hartley-normalised first; without that, the conditioning
on pixel-scale coordinates is bad enough to visibly distort the fit.
`warpQuadToRect(quad, w, h)` wraps it up as the "flatten the photographed page" operation.

Both also carry lines: `homography(line)` puts an `FLine` where the picture's pixels go, straight lines staying straight.

![](assets/imaging_gallery/08-warps.png)

The rectified checkerboard matches the original to a mean absolute error of 0.0036 over the interior.

### Pictures through any map

`photo.through(map)` takes any [plane map](fline_examples.md#bending-a-line-through) that runs backwards, and finds each pixel by
asking where it came from. Two rectangles say how the picture sits: `lies` is the part of the plane it covers, and `window` the part of
the result to show.

A tin of Droste cocoa shows a nurse holding a tin of Droste cocoa. Here Vermeer's *Girl with a Pearl Earring* holds
herself the same way, and M. C. Escher's trick from *Print Gallery* joins the copies: go once round the middle and you arrive one picture
further in. The map is written backwards, since a picture needs nothing else, and `reversed()` turns it round:

```diffstatic_runner {data-lang=kotlin video="assets/plane_maps/droste.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="7" fps="20" timeout="300" embed=true name="plane-maps-droste" alt="Vermeer's Girl with a Pearl Earring, with a smaller tilted copy of the painting over her cheek, a smaller one in that, and so on into the middle; the picture grows without end, each copy swelling to fill the frame as the next appears"}
import afield.media.image.*

val girl = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
val square = Rect(-1.0, -1.0, 2.0, 2.0)

// how many copies further in you are after going once round the middle
var turns = 1.0
controlGroup("droste") { slider("turns", min = -1.0, max = 1.0, step = 1.0, initialValue = 1.0) { turns = it } }

loop {
    val lean = Complexd(1.0, turns * ln(0.25) / (2 * PI))
    val zoom = 0.25.pow((AnimationClock.nowSeconds() * 0.15) % 1.0)

    // where on the painting each place in the result comes from
    val back = complexMap { z ->
        val p = (z.ln() * lean).exp() * zoom
        // every copy is a quarter the size of the last, so step out to the one that covers this place
        val size = max(abs(p.re), abs(p.im))
        p / 0.25.pow(floor(ln(size) / ln(0.25)))
    }
    val picture = girl.through(
        back.reversed(),
        lies = square,
        window = square,
        outWidth = 560,
        outHeight = 560,
        border = Border.CLAMP,
    )
    showImg(picture, maxSide = 560)
}
```

Set `turns` to 0 for plain copies inside copies, or to -1 to wind the other way. For combs and swirls, and for ink over a picture, see
[A picture in the bath](marbling.md#a-picture-in-the-bath).

A map can also be worked out from a few places you want moved. [`teichmullerMap`](reference/math.md#beltrami-kt--teichmullermap) takes a mesh over the picture and says where some of its corners have
to go, and finds the map that bends everything else [as evenly as it can](explainer_teichmuller.md). It is a plane map as well. Here the picture's edges
stay where they are, and the corners of her mouth do not:

```diffstatic_runner {data-lang=kotlin screenshot="assets/plane_maps/smile.png" capture="box" scale="2" open-outputs="true" wait="3.0" timeout="300" embed=true padding="12" name="plane-maps-smile" alt="Two copies of Vermeer's Girl with a Pearl Earring. In the second her mouth is wider and turns up at the corner, and her pearl hangs lower; the rest of the painting has shifted a little to make room"}
import afield.geometry.conformal.*
import afield.media.image.*

val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(400, 470)

// a mesh over the picture, which lies on the square from 0 to 1
val mesh = PlanarMesh.grid(60)
fun move(x: Double, y: Double, toX: Double, toY: Double) = mesh.nearest(x, y) to doubleArrayOf(toX, toY)
val pins =
    mesh.boundaryIdentity() +
        mapOf(
            move(0.17, 0.555, 0.16, 0.535), // the corners of her mouth go up and out
            move(0.33, 0.60, 0.355, 0.562),
            move(0.24, 0.46, 0.24, 0.46), // her nose stays
            move(0.23, 0.62, 0.23, 0.625),
            move(0.69, 0.62, 0.69, 0.70), // a longer earring
        )
val smile = teichmullerMap(mesh, pins)

val unit = Rect(0.0, 0.0, 1.0, 1.0)
val after = girl.through(smile, lies = unit, window = unit, outWidth = 400, outHeight = 470)
showImg(montage(["Vermeer" to girl, "teichmullerMap" to after], columns = 2, cellSide = 470), maxSide = 812)
```

### The same map in a shader

`photo.through(map)` works out one picture on the CPU. A fragment shader can run the same map for every pixel of every frame, and
then the picture can be a film, or anything else you have drawn into a texture. Give the map a name in a box:

```diffstatic {data-lang=kotlin}
import afield.geometry.marbling.*
import afield.graphics.closures.*

prop<ShaderMap>(warp)
warp = mapHere("warp") {
    val seconds = renderer.frameCounter / 60.0
    val comb = Comb(vec(0, 34 * sin(seconds * 0.8)), spacing = 60.0)
    val swirl = Swirl(vec(405, 130), angle = 2.5 * sin(seconds * 0.5), radius = 110.0)
    comb then swirl
}
```

The block runs once a frame. A shader in any box beneath this one gets the map from `#include "maps/warp"`:

```diffstatic {data-lang=glsl}
#version 450
#include "maps/warp"

layout(set = 0, binding = 0) uniform sampler2D photo;
layout(push_constant) uniform Push { vec4 view; } pc; // the part of the plane in the window
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));
    if (!warp_pull(p, d)) discard; // nothing comes here

    vec2 size = vec2(textureSize(photo, 0));
    color = textureGrad(photo, p / size, d[0] / size, d[1] / size);
}
```

`warp_pull` runs the map backwards. It changes `p` from a place in the window to the place the paint came from. `d` starts as the
step from one pixel to the next and ends as the size and slant of that pixel on the painting, which is what `textureGrad` needs to
stay smooth where the picture is squeezed. Leave `d` out if you have no use for it.

`warp` is still a plane map in Kotlin, so `lines.through(warp)` draws lines in the same place as the pixels. Here they are traced
from the painting, along its edges and shadows, and both are combed and turned together:

```diffstatic_runner {data-lang=kotlin capture="native-window" video="assets/plane_maps/shader.mp4" wait="4" duration="8" video-width="720" embed=true hidden=true timeout="240" name="plane-maps-shader" alt="Vermeer's Girl with a Pearl Earring with thin gold lines traced round her face, turban and collar. A comb runs up and down through the picture and her turban winds and unwinds; the gold lines stay on the edges they were traced from" macro-file="../../dev_docs/agents/transcripts/plane_maps_gpu.yaml" capture-box="pmg_painting"}
// Built and launched from dev_docs/agents/transcripts/plane_maps_gpu.yaml.
```

To try it, open [`plane_maps_gpu`](offline.html?file=assets/agent_transcripts/plane_maps_gpu/metadata.edn), then drag in the window to pull a stick through the paint and
right-click to drop ink. Each of those is another `then` on the end of the map, and a long drag adds hundreds of steps. The steps are numbers in a
buffer, so nothing is compiled, whatever you add and however you move it. Printing `warp` says how many there are.

The shader also has `warp_push`, which goes forwards, for moving vertices. `warp_ink` is `warp_pull` for a bath with ink in it: it returns the colour of any
[drops](marbling.md) on the way, with their edges smoothed.

### Your own formula in a shader

A shader cannot run the Kotlin inside `planeMap { }` or `complexMap { }`. Write `gpuMap { }` and `gpuComplexMap { }` instead, with the same
formula. They still bend lines, and a shader can run them too. This is Escher's trick again, on a [hand-coloured film of
1896](https://commons.wikimedia.org/wiki/File:Loie_Fuller_-_Vue_Lumi%C3%A8re_No_76_-_Serpentine_Dance_-_1896.ogv):

```diffstatic {data-lang=kotlin}
prop<ShaderMap>(spiral)
spiral = mapHere("spiral") {
    val step = ln(size)
    val lean = Complexd(1.0, turns * step / (2 * PI))
    val zoom = size.pow((renderer.frameCounter / 400.0) % 1.0)
    // where on the screen each place in the window comes from
    val back = gpuComplexMap { z ->
        val p = (z.ln() * lean).exp() * zoom
        // each screen is `size` times the last, so step out to the one that covers this place
        val reach = max(abs(p.re) * 0.75, abs(p.im))
        p / exp(floor(ln(reach) / step) * step)
    }
    back.reversed()
}
```

```diffstatic_runner {data-lang=kotlin capture="native-window" video="assets/plane_maps/inside.mp4" wait="4" duration="10" video-width="720" embed=true hidden=true timeout="240" name="plane-maps-inside" alt="A dancer whirling long silk sleeves on a wooden stage, on a screen that holds a smaller tilted copy of itself, and so on inwards to the middle. The film runs in every copy while they all grow and turn" macro-file="../../dev_docs/agents/transcripts/docs_capture/plane_maps_inside.yaml" capture-box="pmg_screens"}
// Built and launched from dev_docs/agents/transcripts/docs_capture/plane_maps_inside.yaml.
```

`size`, `turns` and `zoom` are read each time the block runs, so they can move freely. Changing the formula itself compiles the shader once.
The film is drawn into a `RenderToTexture` with mipmaps first, and the slope picks the right one for every copy, however small. The slope is
the formula's own derivative, so there are no seams where the map jumps from one screen to the next.

Affine maps, homographies, drops, combs, waves, swirls, ring tines, hand-drawn strokes, pictures' maps and
[meshes](#a-sheet-held-by-pins) all work in a shader, joined with `then` or turned round with `reversed()`. Why each closure costs no compile is in [Closures on the GPU](closures_on_the_gpu.md).

### A picture as a map in a shader

[`transportDensity`](reference/graphics.md#density-transport-kt--transportdensity) finds the map that takes an even sheet of light to a picture, and [lines carried through it draw the
picture](optimal_transport.md#drawing-with-the-map). It can go to a shader like any other map. Here `t` goes from 0 to 1 and back, first with one
face and then with another:

```diffstatic {data-lang=kotlin}
val girl = transportDensity(face("vermeer_face"))
val lincoln = transportDensity(face("lincoln"))

into = mapHere("into") {
    val picture = if (turn < 1.0) girl else lincoln
    picture.partWay(t) then Comb(vec(0, comb), spacing = 48.0)
}
```

The shader draws an endless spiral, and has no picture in it at all. It pulls each pixel back to where it came from and asks how far that is from the
nearest line. `d` says how much of the even sheet has been gathered into this pixel, and the line is made that much wider:

```diffstatic {data-lang=glsl}
float pixel = abs(determinant(d));
if (!into_pull(p, d)) return;
float crowd = abs(determinant(d)) / pixel; // bright places hold more of the sheet
float ink = width / gap * crowd; // how much of this pixel is under a line
```

```diffstatic_runner {data-lang=kotlin capture="native-window" video="assets/plane_maps/lines_into_pictures.mp4" wait="4" duration="20" video-width="720" video-crf="32" embed=true hidden=true timeout="300" name="plane-maps-lines-into-pictures" alt="A spiral of fine cream lines on black, winding steadily outwards. Its lines bend and bunch until they are Vermeer's Girl with a Pearl Earring, relax into a plain spiral again, and then become Abraham Lincoln" macro-file="../../dev_docs/agents/transcripts/lines_into_pictures.yaml" capture-box="lip_lines"}
// Built and launched from dev_docs/agents/transcripts/lines_into_pictures.yaml.
```

Open [`lines_into_pictures`](offline.html?file=assets/agent_transcripts/lines_into_pictures/metadata.edn) and drag in the window to pull a stick through
the lines. A picture's map is a grid of numbers, two for each pixel. It is sent to the graphics card when the picture changes and not again,
however much `t` or the comb moves.

### A sheet held by pins

`teichmullerMap` [above](#pictures-through-any-map) has to be told where the whole edge of the picture goes. A
[`PinnedMesh`](reference/math.md#meshmap-kt-pinnedmesh) needs only a few places. It treats the picture as a sheet of card with pins through it. When a pin moves, the rest
of the sheet turns and bends to follow, and each part of it stays as near its own shape and size as the pins allow:

```diffstatic_runner {data-lang=kotlin screenshot="assets/plane_maps/pins.png" capture="box" scale="2" open-outputs="true" wait="3.0" timeout="300" embed=true padding="12" name="plane-maps-pins" alt="Vermeer's Girl with a Pearl Earring on a sheet that has been bent: the bottom corners are where they were, her head leans to the right, and the straight edges of the painting have become curves"}
import afield.geometry.conformal.*
import afield.media.image.*

// the picture is 544 across and 640 down, with a triangle about every 16
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg")
val mesh = PlanarMesh.outline([0.0, 544.0, 544.0, 0.0], [0.0, 0.0, 640.0, 640.0], h = 16.0)

// two pins stay where they are, one in her turban moves to the right, and one in her chin moves back
val pins =
    mesh.pin(vec(60, 610)) +
        mesh.pin(vec(500, 610)) +
        mesh.pin(vec(300, 90), vec(400, 120)) +
        mesh.pin(vec(150, 420), vec(110, 440))
val sheet = PinnedMesh(mesh, pins.keys).rigid(pins, rounds = 60)

val lies = Rect(0.0, 0.0, 544.0, 640.0)
val window = Rect(-60.0, -50.0, 720.0, 720.0)
showImg(girl.through(sheet, lies, window, outWidth = 720, outHeight = 720), maxSide = 720)
```

`pin(from, to)` holds the few corners of the mesh around `from`. `rigid` gives a [`MeshMap`](reference/math.md#meshmap-kt-meshmap), which is a plane map like the others, so
it bends lines, runs backwards, and works in a shader.

It is also quick enough to solve again in every frame. The slow part of the work depends on the mesh and on which corners are held, and
`PinnedMesh` does that once. Each call to `rigid` starts from where the sheet was last time, so a few rounds a frame keep up with a pin that is moving:

```diffstatic {data-lang=kotlin}
val shoulders = mesh.pin(vec(60, 610)) + mesh.pin(vec(500, 610))
val turban = vec(300, 90)
val sheet = PinnedMesh(mesh, (shoulders + mesh.pin(turban)).keys)

prop<ShaderMap>(bend)
bend = mapHere("bend") {
    val seconds = renderer.frameCounter / 60.0
    val at = turban + vec(95 * sin(seconds * 1.1), 34 * sin(seconds * 2.2))
    sheet.rigid(shoulders + mesh.pin(turban, at), rounds = 4)
}
```

The shader is the one [above](#the-same-map-in-a-shader), with `bend_pull` in place of `warp_pull`. For each pixel it finds the triangle that has come to lie
there. The gold lines are carried through the same map in Kotlin:

```diffstatic_runner {data-lang=kotlin capture="native-window" video="assets/plane_maps/pins.mp4" wait="4" duration="12" video-width="720" embed=true hidden=true timeout="240" name="plane-maps-pins-shader" alt="Vermeer's Girl with a Pearl Earring on a sheet of card held by three pins. The pin in her turban swings from side to side, and her head leans one way and then the other; the edges of the painting bend, and the gold lines traced round her face stay on it" macro-file="../../dev_docs/agents/transcripts/pins_in_a_picture.yaml" capture-box="pin_painting"}
// Built and launched from dev_docs/agents/transcripts/pins_in_a_picture.yaml.
```

Open [`pins_in_a_picture`](offline.html?file=assets/agent_transcripts/pins_in_a_picture/metadata.edn) and drag the pins. Click anywhere else on the painting to put in another, and
right-click a pin to take it out. "a film" puts a dancer on the sheet in place of the painting.

A sheet doesn't have to be a rectangle. `PlanarMesh.outline(line, h)` cuts the inside of any filled line into triangles, holes and all. [Letters That Dance](chain_dancing_letters.md)
does that to letters, and gives the pins to a dancer.

If you know where the corners of a mesh should go, from a simulation or a formula, `MeshMap(mesh, u, v)` makes the map directly.

## Content-aware resizing — seam carving and calligraphic cutting

To make a photo narrower, try taking width out of the sky or a blank wall and keeping the people
the same size. Both methods below look for places to cut using `retargetEnergy()`, the Sobel
gradient of the luma. A flat patch has low energy, so a cut through it costs less.

- `seamCarve(targetWidth)` is classic seam carving (Avidan and Shamir, 2007). It removes one
  pixel-wide, top-to-bottom seam at a time, each the cheapest 8-connected path through the energy,
  found by dynamic programming. Every row loses exactly one whole pixel per seam, wherever the seam
  happens to be in that row. A seam can move at most one column per row, so a slanted line it
  crosses comes out stepped.
- `calligraphicCut(targetWidth)` is *calligraphic cutting*, after
  [Wang and Akleman, "Calligraphic Cutting: Discrete Image Resizing with Cuts in Continuous Domain"](https://arxiv.org/abs/2612.11431)
  (CC BY 4.0). Each cut removes a strip one pixel wide, swept like a broad pen along a medial axis
  that can run between pixel centres. The two sides are joined by resampling by area.
  The axis can move more than one column per row, so the cut can follow a line that runs
  across the rows at a shallow angle. Where it crosses an edge, it shortens the edge without
  introducing a step. The axis is found the way the paper describes: nodes ride the image's contours from row to row,
  runs of flat or horizontal-edge pixels become sideways chains, and the cheapest path wins, tried
  top-down and bottom-up. The paper reports that richer energies did not improve the cuts, so the
  plain gradient is the only one here.

Both return a `RetargetResult`: the narrowed `image`, and `seams`, the removed geometry as
`FLine`s in the *original* picture's coordinates, so `drawFLines` can show where the width came from:

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/retarget.png" scale="1.25" wait="2.0" capture="box" open-outputs="true" padding="20"}
:::static
val photo = imgFromFile("public/docs/assets/madp_tetra/bicycle.jpg", 3).scaleBy(0.6)
val remove = 80 // pixels of width to take out

val carved = photo.seamCarve(photo.width - remove)
val cut = photo.calligraphicCut(photo.width - remove)
val squeezed = photo.resize(photo.width - remove, photo.height)

showImgGrid(
    "original ${photo.width}x${photo.height}" to photo,
    "plain resize to ${squeezed.width}" to squeezed,
    "seam carved" to carved.image,
    "calligraphic cut" to cut.image,
    "the ${carved.seams.size} seams" to photo.drawFLines(carved.seams, thickness = 0.8),
    "the ${cut.seams.size} cut axes" to photo.drawFLines(cut.seams, thickness = 0.8),
    columns = 2,
    cellSide = 300,
)
println("energy removed: seams ${carved.cost.f3}, cuts ${cut.cost.f3}")
```

![](assets/imaging_examples/retarget.png)

Imagine a straight line slanted about 1.5 pixels sideways per row, too far for a seam to follow.
Take 40 of 160 columns out and the line's centre deviates from its best-fit straight line by
1.17 px RMS after seam carving, and by just 0.18 px after calligraphic cutting.
`ImagingRetargetTest` checks that the cut leaves the line straighter.

### Steering a cut by hand

Because the medial axis is an `FLine`, you can draw it yourself. `calligraphicCutAlong(axis,
removeWidth)` removes one strip of any width, fractional included, centred on your curve. The curve
is in the picture's pixel coordinates, y down, and runs top to bottom. Draw it over the picture
with `drawFLines`, change a point, re-run, and the picture narrows along the new curve:

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/retarget_steered.png" wait="2.0" capture="box" open-outputs="true" padding="20"}
:::static
val photo = imgFromFile("public/docs/assets/madp_tetra/bicycle.jpg", 3).scaleBy(0.6)

// a hand-placed axis: down behind the seat post, through the crank, out across the kerb
val axis = fline {
    moveTo(150, 0)
    cubicTo(140, 60, 175, 110, 165, 150)
    lineTo(200, photo.height)
}
axis.color = Vec4(1f, 0.3f, 0.1f, 1f)

val cut = photo.calligraphicCutAlong(axis, removeWidth = 40.0)

showImgGrid(
    "axis over the original" to photo.drawFLines([axis], thickness = 2.0),
    "40 px removed along it" to cut.image,
    columns = 2,
    cellSide = 320,
)
```

![](assets/imaging_examples/retarget_steered.png)

Any `Img` can be cut this way, including a video frame or a render read back from the GPU.
You can also take `cut.seams[0]` from an automatic cut, edit that `FLine`, and use it for the next cut.

Try the [content_aware_resize starting point](agent_transcripts.md#content_aware_resize) and drag
its target-width slider. To draw your own axis, see
[`moveTo`, `lineTo` and `cubicTo`](fline_examples.md#building-paths-moveto-lineto-cubicto-close) on
the FLine page, and for the resizing functions see
[`imaging_retarget.kt`](reference/imaging.md#imaging-retarget-kt) in the API reference.

## Sharp pictures from a few hundred kernels — CutTex

A picture can be stored as a list of blurry blobs instead of a grid of pixels: each blob is an
elliptical Gaussian with a colour, and the picture is their weighted average. It is compact and
resolution-free, but a blob has no edge, so a barcode or a letter comes out soft. CutTex, after the
[CutTex paper](https://arxiv.org/abs/2612.07945) (arXiv:2612.07945, CC BY 4.0), gives each blob a straight
**cut line** that clips it on one side. Two blobs cut along the same line meet in a hard edge, and the
optimizer learns where the lines go. The paper stores colour on a mesh surface; `fitCutTex` is the
same method on the image plane, written from the paper's description.

`fitCutTex(options)` starts the kernels on a grid and runs Adam on the exact gradient of the
squared error against your picture. `CutTexOptions(cuts = false)` drops the cut lines, which is the
plain blob blend, so the two can be compared at the same kernel count. The `CutTexFit` it returns
renders at any scale with `render(scale)`, draws its kernels with `kernelFLines()`, and keeps its
loss per step in `losses`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/cuttex.png" wait="2.0" capture="box" open-outputs="true" padding="20"}
:::static
val card = cutTexTestCard(64, 64) // barcode, square, disc and a diagonal, 64x64
val opts = CutTexOptions(kernels = 128, iterations = 600)

val plain = card.fitCutTex(opts.copy(cuts = false))
val cut = card.fitCutTex(opts)

showImgGrid(
    "the reference" to cutTexTestCard(256, 256),
    "no cuts ${plain.render().psnr(card).f1} dB" to plain.render(4.0),
    "cuts ${cut.render().psnr(card).f1} dB" to cut.render(4.0),
    "kernels and cuts" to cut.render().drawFLines(cut.kernelFLines(), scale = 4.0, thickness = 1.0),
    columns = 2,
    cellSide = 300,
)
showSignals(
    "no cuts" to plain.losses, "cuts" to cut.losses,
    channel = "loss", title = "squared error per Adam step", xTitle = "step", width = 600, height = 260,
)
println("edge band: no cuts ${plain.render().edgePsnr(card).f1} dB, cuts ${cut.render().edgePsnr(card).f1} dB")
```

![](assets/imaging_examples/cuttex.png)

The two fits are drawn at four times the reference's resolution from the same continuous kernels.
You can enlarge the picture without fitting it again. `edgePsnr` measures the error in just the
pixels next to an edge of the reference, where a blur shows. On this card, at 128 kernels for 4,096
pixels, the cuts take the PSNR from 24.8 dB to 37.7 dB and the edge band from 20.4 dB to 33.4 dB.
`CutTexTest` measures it. The paper also gives
each kernel a learned *virtual height*, so a higher kernel hides a lower one. Here it cost 3.8 dB overall
for half a decibel at the edges, so it is off unless you pass `heights = true`.

To watch a fit converge, pass a callback. It gets the step and the fit so far, and returning `false`
stops early:

```diffstatic {data-lang=kotlin}
val card = cutTexTestCard(64, 64)
card.fitCutTex(CutTexOptions(kernels = 128)) { step, fit ->
    if (step % 50 == 0) showImgGrid("step $step" to fit.render(4.0), columns = 1)
    true
}
```

## Motion

`opticalFlowLK(a, b, points)` is pyramidal Lucas–Kanade. Seed it with `goodFeaturesToTrack(...)`,
which selects exactly the points where the 2×2 tracking system is well conditioned, and it returns
a `FlowField` of `FlowVector`s, each of which reports whether it converged. A track is marked
`ok = false` when the system is ill-conditioned (a smooth region, or a straight edge) or the point
leaves the frame.

The pyramid is there for large motions. Solve at the coarsest octave, where the displacement is
small enough for the linearisation to hold, then propagate the estimate down. A 9-pixel shift that
a single level cannot recover comes back to within half a pixel with four.

```diffstatic_runner {data-lang=kotlin screenshot="assets/imaging_examples/motion.png" wait="2.0" capture="box" open-outputs="true" padding="20"}
:::static
// Two frames related by a transform we choose, so the answer is known in advance.
val a =
    Img.generate(200, 200) { x, y ->
        (0.5 + 0.24 * sin(x * 0.21) * cos(y * 0.17) + 0.16 * sin((x + y) * 0.11))
            .toFloat()
            .coerceIn(0f, 1f)
    }
val planted = Affine2D.rotationAbout(0.05, 100.0, 100.0).compose(Affine2D.translation(5.0, -3.0))
val b = a.warpAffine(planted, border = Border.CLAMP)

// Seed only where the 2x2 tracking system is well conditioned.
val seeds =
    a.goodFeaturesToTrack(maxCount = 200, minDistance = 9)
        .filter { it.x in 24.0..176.0 && it.y in 24.0..176.0 }
        .map { it.toVec2() }
val flow = opticalFlowLK(a, b, seeds, windowRadius = 8, levels = 3)
val fit = findHomographyRansac(
    flow.sourcePoints(),
    flow.targetPoints(),
    threshold = 1.5,
    iterations = 1200,
    seed = 3L,
)

// How far is the recovered model from the one we planted, in pixels, on a probe grid?
var worst = 0.0
for (gx in 40..160 step 40) for (gy in 40..160 step 40) {
    val (fx, fy) = fit.homography.apply(gx.toDouble(), gy.toDouble())
    val (tx, ty) = planted.apply(gx.toDouble(), gy.toDouble())
    worst = maxOf(worst, hypot(fx - tx, fy - ty))
}

showImgGrid(
    "frame A" to a,
    "frame B (rot 0.05 rad + shift 5,-3)" to b,
    "|A - B| (inferno)" to frameDifference(a, b).normalized().colormap("inferno"),
    "B warped back by the fitted model" to b.warpPerspective(fit.homography.inverse(), border = Border.CLAMP),
    columns = 2,
    cellSide = 280,
)
val (mdx, mdy) = flow.medianDisplacement()
println(
    "${flow.tracked().size}/${seeds.size} tracked; median displacement " + "(${mdx.f2}, ${mdy.f2}) px",
)
println("RANSAC ${fit.inlierCount} inliers of ${flow.tracked().size} after ${fit.iterations} iterations")
println("recovered model agrees with the planted transform to ${worst.f3} px over the probe grid")
println(fit.homography.toString())
```

![](assets/imaging_examples/motion.png)

With `findHomographyRansac(...)` half the correspondences can be garbage and the answer is still
right, because a wrong model has no reason to be *consistently* wrong across many points. It samples
four correspondences at a time, scores the consensus, keeps the
best, and refits least-squares on the inliers. The seed is explicit, so a docs capture or a test
gets the same answer every time.

`opticalFlowBlockMatch(...)` is the brute-force alternative for displacements large enough to break
Lucas–Kanade's linearisation, and `frameDifference(...)` / `updateBackground(...)` are the crude,
reliable motion cues; pair them with `open(...)` to drop sensor noise and `connectedComponents(...)`
to count what moved.

`FlowField.toFLines(scale, ...)` draws the whole field as arrows, shaft plus arrowhead, so direction
is visible and not just magnitude:

![](assets/imaging_gallery/09-flow.png)

## Colour

`luma()`, `rgbToHsv()` / `hsvToRgb()`, and `toLinear()` / `toSrgb()`. Blurring, downsampling and
averaging are only *correct* in linear light, so `img.toLinear().gaussianBlur(4.0).toSrgb()` is
measurably different from blurring the encoded values. The panel below shows both, and the
amplified difference between them.

![](assets/imaging_gallery/10-colour.png)

`colormap(name, lo, hi)` runs a 1-channel image through any of the `Colormaps` ramps (`viridis`,
`magma`, `inferno`, `plasma`, `turbo`, `coolwarm`, `grayscale`); `colormapDiverging(name)` picks a
symmetric range around zero, the right default for anything signed.

## Trying it yourself

The [`imaging_cv_examples`](agent_transcripts.md#imaging_cv_examples) starting point builds the
examples on this page as live boxes, and
[`content_aware_resize`](agent_transcripts.md#content_aware_resize) builds the resizing ones. Change
a sigma, a threshold or the planted motion, re-run the box, and watch the picture update.

??? aside "Agents: where the figures come from"
    The images under the code fences are those boxes' own output, captured by the docs build. The
    figures without a fence come from the `imaging.gallery` FIELD_TEST
    (`python3 tools/run_field_tests.py --id imaging.gallery`), which builds each one from real `Img`
    pipelines and fails if Canny stops being thinner than a raw threshold, the corner marks drift
    off the square's corners, Hough stops recovering the planted lines, the Laplacian pyramid stops
    round-tripping, or a flow arrow disagrees with the planted motion.

## Speed, against OpenCV

These filters are pure Kotlin with no native dependency. The repository carries a benchmark that
puts them beside OpenCV in the same JVM, on the same pixels: `tools/imaging-bench`, run with

```diffstatic {data-lang=bash}
./gradlew :tools:imaging-bench:jmh
```

The table below compares the two in milliseconds per call.

??? aside "How the kernels are written"
    Underneath is a small layer of vectorized span kernels (Java Vector API, `imaging_simd.kt`).
    Three operations are fast mostly because they do less work: `pyrDown` filters only the rows and
    columns that survive the decimation, `boxBlur` accumulates a row at a time instead of a column,
    and `bilateral` reads a table instead of calling `Math.exp` per tap.
    [`dev_docs/IMAGING_VECTOR_KERNELS.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/IMAGING_VECTOR_KERNELS.md) describes the layer and has the checklist for adding an
    operator.

<!-- BEGIN imaging-bench table — generated by tools/imaging_bench_doc.py, do not edit -->

| operation | before (scalar) | now | OpenCV 4.9, 1 thread | now vs OpenCV |
|---|---|---|---|---|
| Gaussian blur, sigma 2, gray | 91.59 ± 2.61 | 7.09 ± 0.07 | 7.13 ± 0.39 | **0.99x** |
| Gaussian blur, sigma 2, RGB | 263 ± 8.68 | 19.61 ± 0.15 | 21.81 ± 0.48 | **0.90x** |
| Sobel | 52.94 ± 0.13 | 4.49 ± 0.04 | 2.09 ± 0.03 | 2.14x |
| Scharr | — | 4.49 ± 0.04 | 2.21 ± 0.03 | 2.03x |
| Laplacian | — | 2.68 ± 0.02 | 1.61 ± 0.08 | 1.66x |
| Dense 11x11 convolution | — | 26.19 ± 0.21 | 27.22 ± 0.91 | **0.96x** |
| Luma (RGB to gray) | — | 1.96 ± 0.01 | 1.14 ± 0.01 | 1.72x |
| Box blur, radius 2 | — | 2.60 ± 0.03 | 1.89 ± 0.10 | 1.38x |
| Median, radius 2 | — | 425 ± 5.30 | 120 ± 7.82 | 3.53x |
| Resize to half | — | 3.65 ± 0.06 | 0.73 ± 0.01 | 4.99x |
| Bilateral | — | 749 ± 95.18 | 628 ± 4.25 | 1.19x |
| pyrDown | — | 2.07 ± 0.02 | 0.50 ± 0.02 | 4.12x |

<!-- END imaging-bench table -->

Bold means we are faster. A dash in the "before" column means that operation has no preserved
scalar original to compare against, not that its speedup is unknown.

Gaussian blur, box blur and the Laplacian run the same operation with the same parameters on both
sides, and the benchmark fails if their outputs stop agreeing. The rest are matched in work but not
in definition, so their ratios compare slightly different operations: our `luma` is BT.709 where
`cvtColor` is BT.601; our Sobel and Scharr are scaled to true units-per-pixel, so ours is OpenCV's
divided by a constant; our `pyrDown` takes a configurable sigma where OpenCV's is a fixed 5-tap
kernel; and `median`/`bilateral` have matched parameters but different internal algorithms. Our API
also returns a fresh `Img` each call, so part of our cost is an allocation OpenCV is not paying.

Gaussian blur, dense convolution and the RGB blur are at or slightly past OpenCV; box blur, the
Laplacian, Scharr, Sobel, luma and bilateral are all inside about 2x, close enough that the
pure-Kotlin path is the reasonable default. `bilateral`'s interval is wide, so read its row as
"about 1.2x". Three rows are meaningfully behind, and you should know which before choosing:

- **`median`** is an algorithmic gap: it sorts 25 floats per pixel where OpenCV uses a sorting
  network.
- **`resize` to half** has data-dependent inner loops that do not vectorize.
- **`pyrDown`** is doing more arithmetic, not doing it worse: ours applies `gaussianKernel1D(sigma)`,
  9 taps at the default, where OpenCV's `pyrDown` is a fixed 5-tap `[1,4,6,4,1]/16`. That is close to
  twice the work, in exchange for a better filter and a sigma that is yours to choose.

The benchmark's conditions, the agreement tolerances, and what the absolute milliseconds depend on
are in [`dev_docs/IMAGING_MEASUREMENTS.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/IMAGING_MEASUREMENTS.md).

## Reference

<div data-code-lang="kotlin" markdown>

### Value type

Load, construct and save floating-point images.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `Img` | A CPU raster image: `width * height * channels` floats, interleaved, row-major, origin **top-left** (the image-processing convention, matching `BufferedImage` and PNG). [API](reference/imaging.md#imaging-kt). |
| `Border` | How a filter resolves coordinates that fall outside the image. [API](reference/imaging.md#imaging-kt). |
| `fun imgFromFile(path: String, channels: Int? = null): Img` | Loads an image from a file path through `ImageIO`. An absolute or `~/` path, or a relative one naming a file in the working directory, is read as it is; any other relative path resolves as `path.file` does, in the document's `files/` and `%name/` roots. [API](reference/imaging.md#imaging-kt). |
| `fun imgFromBytes(bytes: ByteArray, channels: Int? = null): Img` | Decode an image from in-memory encoded bytes (PNG/JPEG/… — whatever `ImageIO` handles). [API](reference/imaging.md#imaging-kt). |
| `fun floatsToImg(values: FloatArray, width: Int, height: Int): Img` | Wrap a plain `FloatArray` of scalars as a 1-channel image — the bridge from the rest of the stdlib (a heightfield, a spectrogram frame stack, a `DoubleArray` reduction) into imaging. [API](reference/imaging.md#imaging-kt). |
| `fun Img.toBufferedImage(): BufferedImage` | Convert to a `BufferedImage` for AWT drawing / `ImageIO`. Samples are clamped to `0..1` and quantised to 8 bits at this point (and only at this point). A 1-channel image becomes gray RGB. [API](reference/imaging.md#imaging-kt). |
| `fun Img.toPngBytes(): ByteArray` | Encode straight to PNG bytes with **no AWT** (via `PngEncoder`) — the path a box uses to put a picture in its own output, and the path `Img.toHTML` uses for its thumbnail. [API](reference/imaging.md#imaging-kt). |
| `fun Img.savePng(path: String): File` | Write this image to `path` as a PNG (creating parent directories). Returns the file. [API](reference/imaging.md#imaging-kt). |
| `fun List<Img>.toGif(fps: Double, …): Gif` | Encode frames as an animated GIF, spending fewer bits where the eye will not miss them. `Gif.save(path)` writes the file. [API](reference/imaging.md#gif-kt). |

</div>

### Sampling / shape

Change the image extent or sample positions. Use nearest sampling for discrete labels and bilinear sampling for interpolated image values.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun Img.sampleNearest(x: Double, y: Double, c: Int = 0, border: Border = Border.CLAMP): Float` | Nearest-neighbour sample at continuous coordinates. [API](reference/imaging.md#imaging-kt). |
| `fun Img.sampleBilinear(x: Double, y: Double, c: Int = 0, border: Border = Border.CLAMP): Float` | Bilinear sample at continuous coordinates — pixel centres sit at integer coordinates, so `sampleBilinear(3.0, 4.0) == at(3, 4)` exactly. [API](reference/imaging.md#imaging-kt). |
| `fun Img.crop(x: Int, y: Int, w: Int, h: Int): Img` | Rectangular sub-image. Coordinates are clamped into range; the result is at least 1x1. [API](reference/imaging.md#imaging-kt). |
| `fun Img.pad(pad: Int, border: Border = Border.CLAMP): Img` | Grow the image by `pad` pixels on every side, filling from `border`. [API](reference/imaging.md#imaging-kt). |
| `fun Img.resize(newWidth: Int, newHeight: Int, areaAverage: Boolean = true): Img` | Resize to `newWidth x newHeight`. [API](reference/imaging.md#imaging-kt). |
| `fun Img.scaleBy(factor: Double, areaAverage: Boolean = true): Img` | Resize by a scale factor (both axes). See `resize`. [API](reference/imaging.md#imaging-kt). |
| `fun Img.flipX(): Img` | Mirror left-right. [API](reference/imaging.md#imaging-kt). |
| `fun Img.flipY(): Img` | Mirror top-bottom. [API](reference/imaging.md#imaging-kt). |
| `fun Img.rotate90(): Img` | Rotate 90 degrees clockwise (width and height swap). [API](reference/imaging.md#imaging-kt). |
| `fun Img.transpose(): Img` | Transpose (x and y swap). [API](reference/imaging.md#imaging-kt). |

</div>

### Channels / colour

Select channels or change colour representations.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun Img.channel(c: Int): Img` | Extract channel `c` as a 1-channel image. [API](reference/imaging.md#imaging-kt). |
| `fun Img.split(): List<Img>` | Split into one 1-channel image per channel. [API](reference/imaging.md#imaging-kt). |
| `fun mergeChannels(vararg parts: Img): Img` | Merge 1-channel images into a multi-channel image. All inputs must share a shape and the count must be 1, 3 or 4. [API](reference/imaging.md#imaging-kt). |
| `fun Img.luma(): Img` | Perceptual grayscale (BT.709 luma) as a 1-channel image. A 1-channel input is returned as a copy; an RGBA input ignores alpha. [API](reference/imaging.md#imaging-kt). |
| `fun Img.toRGB(): Img` | Replicate a 1-channel image into 3 channels (the inverse direction of `luma`). [API](reference/imaging.md#imaging-kt). |
| `fun Img.toRGBA(alpha: Float = 1f): Img` | Add an opaque (or `alpha`-valued) alpha channel. [API](reference/imaging.md#imaging-kt). |
| `fun Img.toLinear(): Img` | Decode sRGB-encoded samples to linear light. Blurring, downsampling and averaging are only *correct* in linear light; `img.toLinear().gaussianBlur(2.0).toSrgb()` is the physically right blur, and visibly different from blurring the encoded values. [API](reference/imaging.md#imaging-kt). |
| `fun Img.toSrgb(): Img` | Encode linear-light samples back to sRGB. Inverse of `toLinear`. [API](reference/imaging.md#imaging-kt). |
| `fun Img.rgbToHsv(): Img` | RGB → HSV, in place of the channels: `h` in `0..1` (hue angle / 360), `s` in `0..1`, `v` in `0..1`. Requires a 3- or 4-channel image; alpha is dropped. [API](reference/imaging.md#imaging-kt). |
| `fun Img.hsvToRgb(): Img` | HSV → RGB, the inverse of `rgbToHsv`. [API](reference/imaging.md#imaging-kt). |

</div>

### Statistics

Measure or remap intensity distributions.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun normalized(): Kernel1D` | A copy scaled so the taps sum to 1. Throws for a zero-sum (derivative) kernel. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.normalizedPercentile(pLow: Double = 0.01, pHigh: Double = 0.99): Img` | Robust normalisation: map the `pLow`/`pHigh` percentiles of the sample distribution to `0..1` and clamp. Far more useful than `normalized` on noisy gradient/response images, where one hot pixel otherwise squashes everything else to black. [API](reference/imaging.md#imaging-kt). |
| `fun Img.histogram(bins: Int = 256, lo: Float = 0f, hi: Float = 1f): IntArray` | Histogram of a 1-channel image over `[lo, hi]` with `bins` equal-width buckets. Values outside the range land in the first/last bucket. [API](reference/imaging.md#imaging-kt). |
| `fun Img.equalize(bins: Int = 256): Img` | Histogram equalisation of a 1-channel image: remap intensities through the cumulative histogram so the output distribution is (approximately) flat. Classic contrast enhancement. [API](reference/imaging.md#imaging-kt). |
| `fun Img.otsuThreshold(bins: Int = 256): Float` | Otsu's method: the intensity threshold in `[lo, hi]` that maximises between-class variance — i.e. the best two-way split of a bimodal histogram, computed rather than guessed. [API](reference/imaging.md#imaging-kt). |
| `fun Img.threshold(threshold: Float): Img` | Binarise: samples `> threshold` become 1, everything else 0. Result is 1-channel. [API](reference/imaging.md#imaging-kt). |
| `fun Img.thresholdOtsu(bins: Int = 256): Img` | Binarise at the `otsuThreshold`. [API](reference/imaging.md#imaging-kt). |
| `fun Img.thresholdAdaptive(radius: Int = 8, bias: Float = 0.02f): Img` | Adaptive (local-mean) threshold: each pixel is compared to the mean of a `(2*radius+1)` square neighbourhood, minus `bias`. Handles uneven illumination that defeats a global threshold. [API](reference/imaging.md#imaging-kt). |
| `fun Img.meanAbsDiff(other: Img): Double` | Mean absolute difference per sample against `other` — a blunt but unbiased similarity measure. [API](reference/imaging.md#imaging-kt). |
| `fun Img.psnr(other: Img): Double` | Peak signal-to-noise ratio in dB against `other`, assuming a `0..1` signal range. [API](reference/imaging.md#imaging-kt). |

</div>

### Filters

Smooth, sharpen or apply a custom kernel.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `Kernel1D` | A 1-D convolution kernel: `taps` centred on the middle element (so the length is normally odd). [API](reference/imaging.md#imaging-filters-kt). |
| `Kernel2D` | A dense 2-D convolution kernel, `width` x `height`, centred (odd dimensions expected). [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.convolveSeparable(kx: Kernel1D, ky: Kernel1D? = kx, border: Border = Border.CLAMP): Img` | Separable convolution: `kx` along x then `ky` along y (or `kx` both ways if `ky` is null). `O(kx + ky)` per pixel per channel. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.convolve2D(k: Kernel2D, border: Border = Border.CLAMP): Img` | Dense 2-D convolution with `k`. True convolution (the kernel is flipped); pass an already-flipped kernel or a symmetric one if you want correlation. `O(kw * kh)` per pixel per channel — this is the general fallback, and the reference the separable path is tested against. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.correlate2D(k: Kernel2D, border: Border = Border.CLAMP): Img` | Cross-correlation with `k` (kernel *not* flipped). This is what most "apply this stencil" intuitions actually mean; identical to `convolve2D` for symmetric kernels. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.gaussianBlur(sigma: Double, truncate: Double = 4.0, border: Border = Border.CLAMP): Img` | Gaussian blur with standard deviation `sigma`, run as two separable 1-D passes. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.boxBlur(radius: Int, border: Border = Border.CLAMP): Img` | Box (mean) blur over a `(2*radius+1)²` window, computed with running sums so the cost is independent of `radius`. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.boxBlurApproxGaussian(sigma: Double, border: Border = Border.CLAMP): Img` | Three successive `boxBlur` passes, which by the central limit theorem approximate a Gaussian of standard deviation `sigma` — `O(1)` per pixel at any sigma. Use when sigma is large and you care more about speed than about the exact kernel shape. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.median(radius: Int = 1, border: Border = Border.CLAMP): Img` | Median filter over a `(2*radius+1)²` window — the standard salt-and-pepper de-noiser, and unlike a mean it does not smear edges. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.bilateral(sigmaSpace: Double = 3.0, sigmaRange: Double = 0.1, border: Border = Border.CLAMP): Img` | Bilateral filter: a Gaussian blur whose weights are additionally attenuated by intensity distance, so it smooths flat regions while leaving edges sharp. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.unsharpMask(sigma: Double = 1.5, amount: Double = 1.0, threshold: Float = 0f): Img` | Unsharp mask: `image + amount * (image - gaussianBlur(image, sigma))`. The oldest sharpening trick there is; `threshold` suppresses amplification of low-contrast noise. [API](reference/imaging.md#imaging-filters-kt). |

</div>

### Gradients

Measure spatial changes in intensity.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `Gradient` | A gradient field: per-pixel partial derivatives of a scalar image. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.sobel(border: Border = Border.CLAMP): Gradient` | Sobel gradients. The 3x3 Sobel operator factors into a `[-1, 0, 1]` derivative across the gradient axis and a `[1, 2, 1]/4` smoothing along it, so both components run separably. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.sobelMagnitude(border: Border = Border.CLAMP): Img` | Shorthand for `sobel().magnitude()`. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.scharr(border: Border = Border.CLAMP): Gradient` | Scharr gradients — same structure as `sobel` but with the `[3, 10, 3]/16` smoothing factor, which has markedly better rotational symmetry (the direction estimate is more accurate on diagonal edges). [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.gaussianGradient(sigma: Double, truncate: Double = 4.0, border: Border = Border.CLAMP): Gradient` | Gradients of a Gaussian-smoothed image at scale `sigma`, computed as the analytic derivative of the Gaussian (not a blur followed by a difference), so the scale is exact. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.laplacian(eightNeighbour: Boolean = false, border: Border = Border.CLAMP): Img` | Discrete Laplacian (second derivative). `eightNeighbour` picks `LAPLACIAN_8` over `LAPLACIAN_4`. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.laplacianOfGaussian(sigma: Double = 1.5, border: Border = Border.CLAMP): Img` | Laplacian of Gaussian at scale `sigma` — computed as the difference of the image and its blur's Laplacian, i.e. `laplacian(gaussianBlur(img, sigma))`. Zero crossings are edges at that scale. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.differenceOfGaussians(sigma1: Double = 1.0, sigma2: Double = 2.0, border: Border = Border.CLAMP): Img` | Difference of Gaussians, `blur(sigma1) - blur(sigma2)` with `sigma1 < sigma2` — the cheap band-pass approximation to `laplacianOfGaussian` and the basis of blob detection. [API](reference/imaging.md#imaging-filters-kt). |

</div>

### Multiscale

Build coarse-to-fine image representations.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun Img.pyrDown(sigma: Double = 1.0): Img` | One-octave downsample: blur by `sigma` then take every other pixel. The blur is what keeps this from aliasing — a bare decimation of a fine texture produces moiré, not a small picture. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.pyrUp(targetWidth: Int = width * 2, targetHeight: Int = height * 2, sigma: Double = 1.0): Img` | One-octave upsample to exactly `targetWidth` x `targetHeight` (default 2x), bilinear then smoothed by `sigma` to suppress the interpolation grid. The approximate inverse of `pyrDown`. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.gaussianPyramid(levels: Int = 4, sigma: Double = 1.0, minSize: Int = 8): GaussianPyramid` | Build a [`GaussianPyramid`](reference/imaging.md#imaging-filters-kt-gaussianpyramid) with at most `levels` octaves, stopping at `minSize` pixels. [API](reference/imaging.md#imaging-filters-kt). |
| `fun Img.laplacianPyramid(levels: Int = 4, sigma: Double = 1.0, minSize: Int = 8): LaplacianPyramid` | Build a [`LaplacianPyramid`](reference/imaging.md#imaging-filters-kt-laplacianpyramid): at each octave, `band = level - pyrUp(pyrDown(level))`. The reconstruction is exact up to the upsampling filter, so it is a genuine invertible band-splitting — the basis of multiband blending, texture synthesis and detail transfer. [API](reference/imaging.md#imaging-filters-kt). |

</div>

### Edges / features

Find edge pixels or repeatable corner locations. Use corner responses when you need a score image, and corner detectors when you need point coordinates.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun Img.canny(low: Double = 0.08, high: Double = 0.20, sigma: Double = 1.0): Img` | Canny edge detection. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.cannyAuto(highPercentile: Double = 0.90, lowRatio: Double = 0.4, sigma: Double = 1.0): Img` | `canny` with the thresholds chosen from the image instead of guessed. [API](reference/imaging.md#imaging-features-kt). |
| `fun nonMaximumSuppression(magnitude: Img, gradient: Gradient): Img` | Thin a gradient-magnitude image to ridge crests: a pixel survives only if its magnitude is >= both neighbours sampled along the gradient direction (quantised to the nearest of the four 45-degree axes). Exposed because it is useful on its own, on any gradient field. [API](reference/imaging.md#imaging-features-kt). |
| `fun hysteresis(thinned: Img, low: Float, high: Float): Img` | Double-threshold + connectivity: pixels above `high` are edges; pixels above `low` become edges only if 8-connected (transitively) to one. Returns a binary mask. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.harrisResponse(k: Double = 0.04, sigma: Double = 1.5, gradientSigma: Double = 1.0): Img` | Harris corner response image, `det(M) - k * trace(M)²` over the `structureTensor` `M`. Large and positive at a corner, negative along an edge, near zero on flat ground. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.shiTomasiResponse(sigma: Double = 1.5, gradientSigma: Double = 1.0): Img` | Shi–Tomasi ("good features to track") response: the **smaller eigenvalue** of the structure tensor. Unlike Harris it needs no magic `k`, and the response is directly interpretable — it is the weakest intensity variation over any direction, so a large value means the point is localisable in both axes. This is the response optical-flow trackers want. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.harrisCorners(k: Double = 0.04, threshold: Double = 0.01, minDistance: Int = 5, maxCount: Int = 200, sigma: Double = 1.5): List<Corner>` | Harris corners: `harrisResponse` followed by `peakCorners`. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.shiTomasiCorners(threshold: Double = 0.01, minDistance: Int = 5, maxCount: Int = 200, sigma: Double = 1.5): List<Corner>` | Shi–Tomasi corners: `shiTomasiResponse` followed by `peakCorners`. The default tracker seed. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.goodFeaturesToTrack(maxCount: Int = 200, threshold: Double = 0.01, minDistance: Int = 5): List<Corner>` | Alias for `shiTomasiCorners` under the name the OpenCV-literate will reach for first. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.fastCorners(threshold: Double = 0.08, contiguous: Int = 9, minDistance: Int = 5, maxCount: Int = 300): List<Corner>` | FAST corner detection (Rosten & Drummond): a pixel is a corner if at least `contiguous` of the 16 pixels on a radius-3 circle around it are all brighter than `centre + t` or all darker than `centre - t`. No gradients, no eigenvalues — just a wrap-around run-length test, which is why it is the fastest usable corner detector. [API](reference/imaging.md#imaging-features-kt). |
| `fun peakCorners(response: Img, threshold: Double = 0.01, minDistance: Int = 5, maxCount: Int = 200, subPixel: Boolean = true): List<Corner>` | Peak extraction shared by the corner detectors: keep local maxima of `response` that clear `threshold * max(response)`, sort by strength, and greedily drop any peak within `minDistance` pixels of a stronger one. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.structureTensor(sigma: Double = 1.5, gradientSigma: Double = 1.0): Triple<Img, Img, Img>` | The per-pixel structure tensor (second-moment matrix) of a scalar image, Gaussian-weighted over a neighbourhood — the shared engine behind Harris, Shi–Tomasi and optical flow. [API](reference/imaging.md#imaging-features-kt). |

</div>

### Lines / blobs

Group local evidence into shapes. The morphology here runs on a mask before you label components or trace contours, not after.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun houghLines(edges: Img, thetaSteps: Int = 360, rhoStep: Double = 1.0, threshold: Int = 0, maxLines: Int = 20, minSeparationTheta: Double = 0.15, minSeparationRho: Double = 12.0): List<HoughLine>` | Standard Hough line transform over a binary edge mask. [API](reference/imaging.md#imaging-features-kt). |
| `fun houghCircles(edges: Img, minRadius: Int = 8, maxRadius: Int = 40, radiusStep: Int = 2, threshold: Double = 0.5, maxCircles: Int = 10, minSeparation: Double = 10.0, angleStepDeg: Double = 3.0): List<HoughCircle>` | Hough circle transform over a binary edge mask, brute force over the radius range. Each edge pixel votes for the centres of all circles of each candidate radius passing through it. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.erode(radius: Int = 1, shape: StructuringElement = StructuringElement.SQUARE): Img` | Grayscale erosion: each pixel becomes the **minimum** over the structuring element. On a binary mask this shrinks bright regions and deletes anything thinner than the element. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.dilate(radius: Int = 1, shape: StructuringElement = StructuringElement.SQUARE): Img` | Grayscale dilation: each pixel becomes the **maximum** over the structuring element. On a binary mask this grows bright regions and bridges gaps narrower than the element. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.open(radius: Int = 1, shape: StructuringElement = StructuringElement.SQUARE): Img` | Erode then dilate — removes specks and thin protrusions, keeps the overall size of what remains. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.close(radius: Int = 1, shape: StructuringElement = StructuringElement.SQUARE): Img` | Dilate then erode — fills pinholes and hairline cracks, keeps the overall size. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.morphologicalGradient(radius: Int = 1, shape: StructuringElement = StructuringElement.SQUARE): Img` | `dilate - erode`: a one-pixel-ish outline of every bright region. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.topHat(radius: Int = 3, shape: StructuringElement = StructuringElement.SQUARE): Img` | `image - open(image)`: bright detail smaller than the element (specks, text on a gradient). [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.blackHat(radius: Int = 3, shape: StructuringElement = StructuringElement.SQUARE): Img` | `close(image) - image`: dark detail smaller than the element. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.connectedComponents(connectivity: Int = 8): ComponentLabelling` | Two-pass connected-component labelling of a binary mask (samples > 0.5 are foreground), with per-blob area, bounding box and centroid. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.distanceTransform(): Img` | Euclidean distance transform of a binary mask: each foreground pixel's value becomes its distance (in pixels) to the nearest background pixel. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.thin(): Img` | The one-pixel-wide skeleton of a binary mask (samples > 0.5 are foreground), by Zhang–Suen thinning. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.traceSkeleton(minLength: Int = 2, pruneSpurs: Int = 0): List<List<Vec2>>` | Trace a one-pixel skeleton (from `Img.thin`) into polylines. [API](reference/imaging.md#imaging-features-kt). |
| `fun zhangSuenThin(mask: BooleanArray, w: Int, h: Int)` | Zhang–Suen thinning of a raw `w x h` mask, in place: `mask` is peeled two sub-passes at a time until only a one-pixel-wide, 8-connected skeleton is left. [API](reference/imaging.md#imaging-features-kt). |
| `fun Img.traceContours(minPerimeter: Int = 8): List<List<Vec2>>` | Trace the outline of every blob in a binary mask as a closed pixel-boundary polygon (Moore-neighbour tracing). Complements `connectedComponents`' statistics with actual geometry — feed the result to `contoursToFLines` in `imaging_field.kt` to draw it. [API](reference/imaging.md#imaging-features-kt). |

</div>

### Geometry / motion

Align images or measure motion between frames. Use RANSAC when correspondences include outliers, and optical flow for local displacement.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `Affine2D` | A 2-D affine transform, `[a c e; b d f; 0 0 1]` — the same six-number layout as `java.awt.geom.AffineTransform` and SVG's `matrix(a, b, c, d, e, f)`. [API](reference/imaging.md#imaging-geometry-kt). |
| `Homography` | A 2-D projective transform (homography), a 3x3 matrix in row-major order, mapping `(x, y) -> ((m0 x + m1 y + m2)/(m6 x + m7 y + m8), (m3 x + m4 y + m5)/(m6 x + m7 y + m8))`. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun findHomography(src: List<Vec2>, dst: List<Vec2>): Homography` | Direct Linear Transform: the exact homography through 4 correspondences, or the least-squares homography through more. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun findHomographyRansac(src: List<Vec2>, dst: List<Vec2>, threshold: Double = 3.0, iterations: Int = 500, seed: Long = 0L): RansacFit` | RANSAC homography estimation: repeatedly fit a homography to a random minimal sample of 4 correspondences, score it by how many of the rest it maps to within `threshold` pixels, and keep the best consensus set — then refit on that set with a full least-squares `findHomography`. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun Img.warpAffine(t: Affine2D, outWidth: Int = width, outHeight: Int = height, bilinear: Boolean = true, border: Border = Border.ZERO): Img` | Resample through an affine transform. The transform maps **source → destination**; the implementation inverts it and does the correct backwards mapping (for every output pixel, find where it came from), so there are no holes. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun Img.warpPerspective(h: Homography, outWidth: Int = width, outHeight: Int = height, bilinear: Boolean = true, border: Border = Border.ZERO): Img` | Resample through a projective transform, mapping **source → destination** (inverted internally, see `warpAffine`). Pixels whose source falls outside the image are resolved by `border`. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun Img.warpQuadToRect(quad: List<Vec2>, outWidth: Int, outHeight: Int, bilinear: Boolean = true): Img` | Rectify a quadrilateral in this image to a `outWidth x outHeight` rectangle — the "flatten the photographed page" operation, and the most immediately convincing use of a homography. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun Img.rotate(radians: Double, bilinear: Boolean = true, border: Border = Border.ZERO): Img` | Rotate about the image centre by `radians`, keeping the same canvas size. Positive angles rotate clockwise on screen (y points down). [API](reference/imaging.md#imaging-geometry-kt). |
| `fun Img.seamCarve(targetWidth: Int, energyOf: (Img) -> Img = { it.retargetEnergy() }): RetargetResult` | Narrow to `targetWidth` by removing the cheapest 8-connected, one-pixel-wide vertical seams one at a time. `seams` holds each removed seam as an `FLine` in the original image's coordinates. [API](reference/imaging.md#imaging-retarget-kt--seamcarve). |
| `fun Img.calligraphicCut(targetWidth: Int, reliableEnergy: Double = 0.003, reliableRatio: Double = 0.3): RetargetResult` | Narrow to `targetWidth` by calligraphic cuts: one-pixel strips swept along free medial curves and resampled shut, so a slanted edge is shortened rather than stepped. [API](reference/imaging.md#imaging-retarget-kt--calligraphiccut). |
| `fun Img.calligraphicCutAlong(axis: FLine, removeWidth: Double): RetargetResult` | Remove one strip `removeWidth` pixels wide, fractional included, centred on a medial axis you supply as an `FLine` in pixel coordinates. [API](reference/imaging.md#imaging-retarget-kt--calligraphiccutalong). |
| `fun opticalFlowLK(a: Img, b: Img, points: List<Vec2>, windowRadius: Int = 7, levels: Int = 3, iterations: Int = 20, minEigenvalue: Double = 1e-4, epsilon: Double = 0.01): FlowField` | Pyramidal Lucas–Kanade sparse optical flow. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun opticalFlowBlockMatch(a: Img, b: Img, step: Int = 16, blockRadius: Int = 8, maxShift: Int = 12): FlowField` | Dense block-matching flow on a regular `step`-pixel grid: for each grid cell, search `[-maxShift, maxShift]²` for the integer displacement minimising the sum of absolute differences over a `(2*blockRadius+1)²` block. Brute force, but robust to the large displacements that break Lucas–Kanade's linearisation, and it needs no gradient. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun frameDifference(a: Img, b: Img, threshold: Double = 0.0, blurSigma: Double = 0.0): Img` | Absolute frame difference, optionally thresholded to a binary motion mask. The crudest and most reliable motion cue there is; pair with `Img.open` to drop sensor noise and `Img.connectedComponents` to count what moved. [API](reference/imaging.md#imaging-geometry-kt). |
| `fun updateBackground(background: Img, frame: Img, alpha: Double = 0.05): Img` | Running background model: `background = (1 - alpha) * background + alpha * frame`. Returns the updated background; difference the next frame against it for a cheap foreground mask that adapts to slow lighting changes. [API](reference/imaging.md#imaging-geometry-kt). |

</div>

### Field integration

Turn analysis results into Field geometry or output panels.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun Img.toContourFLines(minPerimeter: Int = 8, simplifyTolerance: Double = 1.0, z: Number = 0): List<FLine>` | Trace this binary mask's blob outlines and hand them back as `FLine`s — the one-call path from "I thresholded an image" to "I have drawable geometry". [API](reference/imaging.md#imaging-field-kt). |
| `fun Img.toSkeletonFLines(pruneSpurs: Int = 0, minLength: Int = 2, simplifyTolerance: Double = 1.0, z: Number = 0): List<FLine>` | Thin this binary mask to its skeleton and hand the centre lines back as `FLine`s — the stroke counterpart of `toContourFLines`: a thick bar becomes one line down its middle rather than an outline around it. [API](reference/imaging.md#imaging-field-kt). |
| `fun contoursToFLines(contours: List<List<Vec2>>, closed: Boolean = true, z: Number = 0): List<FLine>` | Convert many point lists (e.g. from `Img.traceContours`) to one `FLine` each. [API](reference/imaging.md#imaging-field-kt). |
| `fun cornersToFLines(corners: List<Corner>, size: Double = 4.0, box: Boolean = false, z: Number = 0): List<FLine>` | Draw each corner as a small cross (or box) `FLine` at its location, sized by `size`. [API](reference/imaging.md#imaging-field-kt). |
| `fun linesToFLines(lines: List<HoughLine>, w: Int, h: Int, z: Number = 0): List<FLine>` | Clip each [`HoughLine`](reference/imaging.md#imaging-features-kt-houghline) to a `w x h` image rectangle and return the visible segments as `FLine`s. [API](reference/imaging.md#imaging-field-kt). |
| `fun circlesToFLines(circles: List<HoughCircle>, segments: Int = 48, z: Number = 0): List<FLine>` | Draw each [`HoughCircle`](reference/imaging.md#imaging-features-kt-houghcircle) as a closed polygon of `segments` sides. [API](reference/imaging.md#imaging-field-kt). |
| `fun FlowField.toFLines(scale: Double = 1.0, minMagnitude: Double = 0.25, headSize: Double = 3.0, z: Number = 0): List<FLine>` | Draw a sparse optical-flow field as one arrow `FLine` per tracked point — shaft plus a two-stroke arrowhead, so direction is visible and not just magnitude. [API](reference/imaging.md#imaging-field-kt). |
| `fun Img.isoContourFLines(iso: Double, cells: Int = max(width, height), z: Number = 0): List<FLine>` | Extract smooth iso-contours at `iso` through Field's existing marching-squares extractor and return them as `FLine`s. Unlike `toContourFLines` (which traces the pixel boundary of a binary mask) this interpolates between samples, so the contour is sub-pixel smooth — the right tool for a distance transform, a blurred response or a height field. [API](reference/imaging.md#imaging-field-kt). |
| `fun Img.asScalarField2D(border: Border = Border.CLAMP): ScalarField2D` | Adapt this 1-channel image to the `ScalarField2D` that `contours.kt` marches — the image becomes a bilinearly-interpolated continuous field over `[0, width-1] x [0, height-1]`. [API](reference/imaging.md#imaging-field-kt). |
| `fun Img.colormap(name: String = "viridis", lo: Float? = null, hi: Float? = null): Img` | Colour-map a 1-channel image through one of Field's [`Colormaps`](reference/graphics.md#colormaps-kt-colormaps) ramps (`viridis`, `magma`, `inferno`, `plasma`, `turbo`, `coolwarm`, `grayscale`), returning a 3-channel RGB image. [API](reference/imaging.md#imaging-field-kt). |
| `fun Img.colormapDiverging(name: String = "coolwarm"): Img` | Colour-map with a symmetric range around zero — the correct default for a **signed** image (a Laplacian, a difference of Gaussians, a gradient component), where the meaningful thing is which side of zero a pixel is on. Pair with a diverging map like `coolwarm`. [API](reference/imaging.md#imaging-field-kt). |
| `fun Img.maskToRGBA(color: Color4 = Color4(1.0, 0.35, 0.15), alpha: Double = 1.0): Img` | Tint a binary mask a single colour over a transparent background — for overlaying a detection on the original picture with `overlay`. [API](reference/imaging.md#imaging-field-kt). |
| `fun Img.overlay(top: Img, opacity: Double = 1.0): Img` | Alpha-composite `top` (RGBA, or RGB treated as opaque) over this image, returning RGB. The standard way to show a mask/overlay on top of the source picture. [API](reference/imaging.md#imaging-field-kt). |
| `fun hstack(vararg images: Img, gap: Int = 8, background: Float = 0.08f): Img` | Lay images out left-to-right into one strip; heights are matched by scaling to the tallest. [API](reference/imaging.md#imaging-field-kt). |
| `fun vstack(vararg images: Img, gap: Int = 8, background: Float = 0.08f): Img` | Lay images out top-to-bottom into one column; widths are matched by scaling to the widest. [API](reference/imaging.md#imaging-field-kt). |
| `fun Box.showImg(img: Img, channel: String = "main", maxSide: Int = 900, caption: String? = null)` | Push an [`Img`](reference/imaging.md#imaging-kt-img) to one of this box's output channels as a real PNG, at up to `maxSide` pixels on the long edge. Signed / out-of-range images are normalised for display, and when a `caption` is asked for the caption says so. [API](reference/imaging.md#imaging-field-kt). |
| `fun Box.showImgGrid(vararg panels: Pair<String, Img>, channel: String = "main", columns: Int = 2, cellSide: Int = 320, displayRange: ClosedFloatingPointRange<Float>? = null)` | Show several images side by side with their captions burned in — the fastest way to see a whole pipeline (source / blurred / gradient / edges) at a glance. [API](reference/imaging.md#imaging-field-kt). |
| `fun simplifyPolyline(points: List<Vec2>, tolerance: Double): List<Vec2>` | Ramer–Douglas–Peucker polyline simplification: recursively keep the point furthest from the chord until every dropped point is within `tolerance` of the retained line. Exposed on its own because pixel-traced contours are unusable without it. [API](reference/imaging.md#imaging-field-kt). |

</div>


</div>

Source: [`imaging.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/media/image/imaging.kt), [`imaging_filters.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/media/image/imaging_filters.kt), [`imaging_features.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/media/image/imaging_features.kt), [`imaging_geometry.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/media/image/imaging_geometry.kt), [`imaging_field.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/media/image/imaging_field.kt) in `src/jvmMain/kotlin/afield/media/image/`.

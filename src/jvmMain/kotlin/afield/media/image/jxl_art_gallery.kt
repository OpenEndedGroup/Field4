@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

/**
 * A published piece of JPEG XL art: its tree source exactly as the artist wrote it, and who made it.
 * @property bytes the size of the `.jxl` file the gallery publishes
 * @property page where the piece and its source are published
 */
class JxlArtPiece(val title: String, val author: String, val year: Int, val bytes: Int, val page: String, val tree: String) {
    /** Parse [tree]. */
    fun program(): JxlArtProgram = parseJxlArt(tree)

    /** Decode the picture. */
    fun render(): Img = program().render()

    override fun toString() = "\"$title\" ($author, $year, $bytes bytes)"
}

/**
 * Pieces from the JPEG XL art gallery at [jpegxl.info/art](https://jpegxl.info/art/), reproduced from
 * their published tree sources with credit to their authors. Each decodes here to exactly the samples
 * libjxl's `djxl` decodes from the file `jxl_from_tree` writes for the same text (see `JxlArtTest`).
 */
object JxlArtGallery {
    /** "Tropical Island Sunset with JXL logo overlay", Jon Sneyers, 2021. */
    val tropicalIslandSunset = JxlArtPiece(
        "Tropical Island Sunset with JXL logo overlay", "Jon Sneyers", 2021, 218, "https://jpegxl.info/art/",
        """
            Bitdepth 10
            Orientation 7
            Width 2048
            Height 1024
            RCT 6
            Alpha
            FramePos -662 -100
            /* crops the init rows away, and part of the sea to get a 2:3 aspect ratio */

            NotLast /* we will overlay something on top of this */

            if c > 2
            - Set 1023 /* opaque bg layer */

            /* Chroma */
            if c > 0
            if c > 1
            if g > 21
            - Set -50
            if x > 40
            if W-WW > -1
            - W -1
            - W 0
            - Set 300
            if g > 21
            if x > 0
            - W - 2
            - Set 1000

            if x > 650
            - W + 3
            - Set -900

            /* Luma */
            if y > 20
            /* Sky and mountains */
            if g > 21
            if x > 0
            if WGH > 3
            - AvgN+NW + 5
            if NW-N > -500
            - AvgN+NE - 5
            - NW + 1  /* extend mountain */

            /* init mountains */
            if N > -6000
            - N - 20
            - Set -1000

            /* Sea */
            if x > 1015
            - W -100
            if WGH > 1
            - AvgN+NW +2
            - AvgN+NE -2


            /* Randomness */
            if g > 21
            if W > 50
            - Weighted -10
            - Set 1200
            if W > -50
            - Weighted -4
            - Set 500



            /* logo layer on top of it */
            RCT 0

            if g > 21 /* only in the top part */
            if c > 2  /* the logo is in the alpha */
            if y > 561
            if x > 611
            - NW 0

            if x > 609
            if y > 638
            if y > 811
            - Set 400
            - Set 0
            - NE 0
            - NE 0

            if y > 0
            if x > 0
            if x > 1022

            if y > 227
            - Set 0
            if y > 70
            - Set 400
            - Set 0

            if x > 611
            - NE 0
            - NW 0

            if y > 27
            - Set 0
            - Set 400

            if x > 922
            - Set 0
            if x > 300
            - Set 500
            if x > 127
            - Set 0
            - Set 400

            /* color of the logo */
            if c > 0
            - Set 1000 /* turquoise */
            - Set 0

            /* nothing in the bottom part */
            - Set 0
        """.trimIndent(),
    )

    /** "Sunset in Paradise", Jon Sneyers, 2022. */
    val sunsetInParadise = JxlArtPiece(
        "Sunset in Paradise", "Jon Sneyers", 2022, 61, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 8
            Width 1024
            Height 676
            Upsample 1
            Orientation 5
            RCT 6
            FramePos 0 -100

            if c > 1
              if x > 600
                - W 1
                - W 0
              if c > 0
                if x > 0
                  - W 1
                  - Set -400
                if y > 58
                  if WGH > 0
                    - AvgN+NE 2
                    - AvgN+NW -1
                  if y > 31
                    if x > 666
                      - AvgN+NE -8
                      - AvgN+NW 1
                    if W > 0
                      - Weighted -1
                      - Set 127
        """.trimIndent(),
    )

    /** "Rainbow Cubicles", Jon Sneyers, 2022. */
    val rainbowCubicles = JxlArtPiece(
        "Rainbow Cubicles", "Jon Sneyers", 2022, 48, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 10
            RCT 6
            Width 1024
            Height 1024
            Upsample 1
            Orientation 1

            if c > 1
              if x > 0
                if x > 400
                  - W -2
                  - W 3
                - Set -500
              if c > 0
                if x > 0
                  if x > 700
                    - W 1
                    - W -2
                  - Set 1000
                if N > 100
                  - AvgN+NW -3
                  - AvgW+N +800
        """.trimIndent(),
    )

    /** "Interference", Jon Sneyers, 2025. */
    val interference = JxlArtPiece(
        "Interference", "Jon Sneyers", 2025, 56, "https://jpegxl.info/art/big_gallery.html",
        """
            RCT 20
            Bitdepth 10
            Rec2100

            if y > 0
              if c > 1
                - N -1
                if N > 0
                  if NW-N > -1
                    if N-NE > 0
                      - Set 0
                      - N 0
                    if N-NE > 0
                      - N 0
                      - Set 0
                  if NW-N > 0
                    if N-NE > -1
                      - NW + 0
                      - Set 0
                    if N-NE > -1
                      - Set 0
                      - Set 700
              if c > 1
                - W 1
                if x > 384
                  if x > 640
                    if c > 0
                      - Set 0
                      - Set 1
                    - Set -1
                  - Set -2
        """.trimIndent(),
    )

    /** "Lovestorm", jjido, 2021. */
    val lovestorm = JxlArtPiece(
        "Lovestorm", "jjido", 2021, 45, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 9
            RCT 12
            Orientation 2
            Alpha

            if WGH > 10
              - AvgAll -1
              if Prev > 100
                - AvgW+NW 1
                if N > -1
                  if N > 100
                    - AvgAll -8
                    - AvgW+NW - 5
                  - Weighted 250
        """.trimIndent(),
    )

    /** "MicroRough Surface", Jon Sneyers, 2025. */
    val microRoughSurface = JxlArtPiece(
        "MicroRough Surface", "Jon Sneyers", 2025, 63, "https://jpegxl.info/art/big_gallery.html",
        """
            RCT 27
            Bitdepth 10

            if c > 1
              if x > 0
                - W -1
                - N 1
              if y > 0
                if W+N-NW > 800
                  - Set -100
                  if N > 0
                    if NW-N > -1
                      if N-NE > 0
                        - AvgN+NW 7
                        - Gradient -1
                      if N-NE > 0
                        - Select -2
                        - Gradient -7
                    if NW-N > 0
                      if N-NE > -1
                        - NW -2
                        - WW 6
                      if N-NE > -1
                        - Set 0
                        - Select 14
                if x > 100
                  if x > 500
                    - W 1
                    - W -2
                  - W 1
        """.trimIndent(),
    )

    /** "Reticula", jjido, 2023. */
    val reticula = JxlArtPiece(
        "Reticula", "jjido", 2023, 34, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 8
            RCT 19
            Orientation 4

            if W+N-NW > -45
              if W+N-NW > 250
                - Select -253
                - Select 2
              - Select 240
        """.trimIndent(),
    )

    /** "Stairs mutating", Jon Sneyers, 2025. */
    val stairsMutating = JxlArtPiece(
        "Stairs mutating", "Jon Sneyers", 2025, 29, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 8
            RCT 13

            if W+N-NW > 255
              - W -259
              - AvgW+NW 1
        """.trimIndent(),
    )

    /** "Color Leakage in the Synthetic Beehive", Jon Sneyers, 2022. */
    val colorLeakage = JxlArtPiece(
        "Color Leakage in the Synthetic Beehive", "Jon Sneyers", 2022, 31, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 8
            RCT 0
            Width 1024
            Height 1024
            Upsample 1
            Orientation 1

            if W+N-NW > -64
              - Select -3
              if Prev > 0
                - AvgAll 250
                - AvgAll 255
        """.trimIndent(),
    )

    /** "Frozen Sierpiński", NewFeverish, 2024. */
    val frozenSierpinski = JxlArtPiece(
        "Frozen Sierpiński", "NewFeverish", 2024, 27, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 10
            RCT 5

            if W-NW > 0
              if NW-N > 0
                - W 1
                - AvgW+NW 0
              - Select 1
        """.trimIndent(),
    )

    /** "Binary trees", Greencube, 2022. */
    val binaryTrees = JxlArtPiece(
        "Binary trees", "Greencube", 2022, 30, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 2
            Width 1024
            Height 1024
            RCT 1

            if W > -0
              - Gradient -2
              if N > 0
                - Set -250
                - Weighted 166
        """.trimIndent(),
    )

    /** "Lucifer's Dominion: Synthesis", monad, 2021. */
    val lucifersDominion = JxlArtPiece(
        "Lucifer's Dominion: Synthesis", "monad", 2021, 73, "https://jpegxl.info/art/",
        """
                                                       RCT 12
                                                    if y > 0
                                                   if x > 0
                                                  if N >
                                                  0 if
                                                NW-N >
                         -1 if           N-NE >   0 -
                      Weighted +        100 if    c > 1
            - Set - 63 -   Set -       15 if     N-NE >
            0 if c > 1 -    Set -     150 -       Set -
            51 - Weighted      + 100 if NW-N       > 0 if
                 N-NE >         -1 if c > 1         - Set
                   - 51           - Set -          150 -
                Weighted           + 100            if N-NE
                    > -1         if N-NN >          -1 if
                    W > 0       if c > 0 - Set       + 15
                    - Set       - 63 - Weighted      + 100 - Set
                    - 15 -    Set - 51    - Set      - 150 - Set
                     - 63  title:      "Lucifer's   Dominion:
                Synthesis"  or,          popularly,
                   "Jon's
                    are more
                   tit-
              illating"
                by: monad
        """.trimIndent(),
    )

    /** "Brachiosaurus by a beginner linocut artist", Jon Sneyers, 2022. */
    val brachiosaurus = JxlArtPiece(
        "Brachiosaurus by a beginner linocut artist", "Jon Sneyers", 2022, 27, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 8
            Width 256
            Height 256
            Upsample 4

            if W > 255
              - Weighted -256
              - Weighted 103
        """.trimIndent(),
    )

    /** "Sierpinski Meteor Apocalypse (oil on canvas)", Jon Sneyers, 2022. */
    val sierpinskiMeteorApocalypse = JxlArtPiece(
        "Sierpinski Meteor Apocalypse (oil on canvas)", "Jon Sneyers", 2022, 31, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 7
            RCT 13
            Upsample 8
            Width 128
            Height 128

            if c > 0
            if x > 0
            - W -1
            - W 1
            if W-NW > 0
              if NW-N > 0
                - NW 1
                - NW 0
              - Select 1
        """.trimIndent(),
    )

    /** "Diagram", Jon Sneyers, 2022. */
    val diagram = JxlArtPiece(
        "Diagram", "Jon Sneyers", 2022, 32, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 2
            Upsample 4
            RCT 0
            Width 256
            Height 256

            if W+N-NW > -24
              if W+N-NW > 31
                - Set -16
                if W+N-NW > 0
                  - Gradient -2
                  - Gradient -5
              - Set 31
        """.trimIndent(),
    )

    /** "Thunderbolts and Lightning", Jon Sneyers, 2021. */
    val thunderboltsAndLightning = JxlArtPiece(
        "Thunderbolts and Lightning", "Jon Sneyers", 2021, 30, "https://jpegxl.info/art/big_gallery.html",
        """
            Squeeze

            if c > 1
              if W > 0
                - AvgW+NW - 124
                - AvgW+NW + 127
              - W -50
        """.trimIndent(),
    )

    /** "Cyborg Brain", Jon Sneyers, 2021. */
    val cyborgBrain = JxlArtPiece(
        "Cyborg Brain", "Jon Sneyers", 2021, 32, "https://jpegxl.info/art/big_gallery.html",
        """
            Squeeze
            Bitdepth 5

            if c > 1
              if W-WW-NW+NWW > 2
                - Weighted -1
                if W > 0
                  if |N| > 0
                    - Weighted -3
                    - W - 1
                  - Weighted 9
              - Set 0
        """.trimIndent(),
    )

    /** "Tablecloth", Jon Sneyers, 2025. */
    val tablecloth = JxlArtPiece(
        "Tablecloth", "Jon Sneyers", 2025, 26, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 8
            DeltaPalette
            Squeeze

            if c > 1
            if c > 3
            - Set 0
            - Set -2
            - Set 0
        """.trimIndent(),
    )

    /** "Unexpected marble and gold", Jon Sneyers, 2025. */
    val unexpectedMarbleAndGold = JxlArtPiece(
        "Unexpected marble and gold", "Jon Sneyers", 2025, 26, "https://jpegxl.info/art/big_gallery.html",
        """
            Bitdepth 10
            DeltaPalette

            if W+N-NW > 0
            - Set -33
            - AvgAll 2
        """.trimIndent(),
    )

    /** "Waterfall Brushes", Haley Halcyon, 2025. */
    val waterfallBrushes = JxlArtPiece(
        "Waterfall Brushes", "Haley Halcyon", 2025, 38, "https://jpegxl.info/art/big_gallery.html",
        """
            DeltaPalette
            Width 1024
            Height 1024
            Bitdepth 8

            if x > 0
              if y > 0
                if N > 54
                  - Set 0
                  if NW-N > 4
                    - Gradient +3
                    if NW-N > -4
                      - Weighted -3
                      - Weighted +3
                - Set 0
              - Set 255
        """.trimIndent(),
    )

    /** "Untitled curly stuff", Jon Sneyers, 2024. */
    val untitledCurlyStuff = JxlArtPiece(
        "Untitled curly stuff", "Jon Sneyers", 2024, 30, "https://jpegxl.info/art/big_gallery.html",
        """
            Height 256
            Width 256
            Bitdepth 8
            DeltaPalette
            Upsample 4

            if W+N-NW > -32
            - Gradient -1
            - NE 224
        """.trimIndent(),
    )

    /** "Approximation of a perfect sunset", Jon Sneyers, 2021. */
    val approximationOfAPerfectSunset = JxlArtPiece(
        "Approximation of a perfect sunset", "Jon Sneyers", 2021, 110, "https://jpegxl.info/art/big_gallery.html",
        """
            RCT 6
            Bitdepth 10
            SplineQuantizationAdjustment 0
            Spline
            800 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
            400 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
            0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
            20 3 14.1421356237309504880 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
            148 640
            430 640
            EndSpline

            Orientation 8
            FramePos 0 -256

            if c > 0

              if c > 1
                if x > 300
                  - Set 50
                  if x > 0
                  - W -1
                  - Set 200

                if x > 300
                  if x > 301
                  - W -2
                  - Set 1000
                  - Set -500



            if y > 55
            if x > 300

              if WGH > 0
                - AvgN+NW 3
                - AvgN+NE -3
            if WGH > -100
            - N -1
            - AvgN+NE 1

            if W > 0
              - Weighted -3
              - Set 895
        """.trimIndent(),
    )

    /** "Peace Flag", Jon Sneyers, 2021. */
    val peaceFlag = JxlArtPiece(
        "Peace Flag", "Jon Sneyers", 2021, 175, "https://jpegxl.info/art/big_gallery.html",
        """
            Width 900
            Height 600

            SplineQuantizationAdjustment 20

            Spline
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                4 1 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                150 450
                150 151
                150 150
                300 250
                150 350
            EndSpline
            Spline
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                4 1 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                300 450
                380 150
                460 450
                420 300
                340 300
            EndSpline
            Spline
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                4 1 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                600 200
                550 150
                480 300
                550 450
                600 400
            EndSpline

            Spline
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10000 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                4 0.2 -0.5 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                760 450
                660 450
                660 300
                661 300
                755 300
                661 300
                660 300
                660 150
                760 150
            EndSpline

            Orientation 1
            Bitdepth 3

            RCT 6
            if c > 0
            if c > 1

            if y > 100
            if y > 200
            if y > 500
            - Set -4
            - Set 4
            - Set 0
            - Set -4

            if y > 300
            if y > 400
            if y > 500
            - Set 0
            - Set -8
            - Set 0
            - Set 10


            - Set 4
        """.trimIndent(),
    )

    /** "the smiling face", eis, 2025. */
    val theSmilingFace = JxlArtPiece(
        "the smiling face", "eis", 2025, 115, "https://jpegxl.info/art/big_gallery.html",
        """
            DeltaPalette
            RCT 6
            Width 1024
            Height 1024

            Spline
                200 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                700 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                300 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 10
            384 384 384 512

            EndSpline

            Spline
                200 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                300 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                700 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 10
            640 384 640 512

            EndSpline

            Spline
                300 0 0 0 100 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                0 0 200 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                0 0 10 0 100 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
                10 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 10
            160 640 224 670 288 695 352 720 416 740 480 750 512 755
            544 750 608 740 672 720 726 695 790 670 854 640

            EndSpline

            if W+N-NW > 0
              - Set 0
              - AvgW+N -1
        """.trimIndent(),
    )

    /** Every piece above: the 2026-12-17 set first, then the Upsample, Squeeze, DeltaPalette and Spline pieces. */
    val pieces: List<JxlArtPiece> get() =
        [
            tropicalIslandSunset, sunsetInParadise, rainbowCubicles, interference, lovestorm, microRoughSurface,
            reticula, stairsMutating, colorLeakage, frozenSierpinski, binaryTrees, lucifersDominion,
            brachiosaurus, sierpinskiMeteorApocalypse, diagram, thunderboltsAndLightning, cyborgBrain, tablecloth,
            unexpectedMarbleAndGold, waterfallBrushes, untitledCurlyStuff, approximationOfAPerfectSunset, peaceFlag,
            theSmilingFace,
        ]
}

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

    /** Every piece above, in gallery order. */
    val pieces: List<JxlArtPiece> get() =
        [
            tropicalIslandSunset, sunsetInParadise, rainbowCubicles, interference, lovestorm, microRoughSurface,
            reticula, stairsMutating, colorLeakage, frozenSierpinski, binaryTrees, lucifersDominion,
        ]
}

import kotlinx.html.*

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "Mojo in six boxes") {
    step("Mojo in six boxes", id = "opening") {
        audience {
            +"""
                # Mojo in six boxes

                Mojo reads like Python and compiles to machine code. Here are six programs, each
                asking a little more of it than the last: a loop, a type, a plant, a flock, a
                chemical reaction and half a million points.

                Every figure is live. Drag its sliders, or open its box and change it.""".md
            p(classes = "muted") {
                +"Mojo is Modular's language, mojolang.org. Words and figures made in Field."
            }
        }
        markdownNote(
            "Six small programs, simplest first. The first figure compiles as its slide comes up. [[next]]",
        )
    }

    section("The language") {
        step("A loop", id = "loop") {
            audience {
                figureBeside("collatz") {
                    +"""
                        ## A loop

                        Halve an even number. Triple an odd one and add one. Every number anyone
                        has tried ends at 1, and nobody has proved that they all do.

                        ```
                        def collatz(start: Int) -> Int:
                            var n = start
                            var steps = 0
                            while n != 1:
                        ```

                        A function says what it takes and gives back. Inside it, Mojo works the
                        types out.""".md
                }
            }
            control("collatz", "starts to try", 100.0)
            cue("Try 100,000") { control("collatz", "starts to try", 100_000.0, glideMs = 4000) }
            markdownNote(
                "The line is the longest journey found. Next tries every start up to 100,000, again and again. [[back]] [[next]]",
            )
        }
        step("A type of your own", id = "struct") {
            audience {
                figureBeside("mandelbrot") {
                    +"""
                        ## A type of your own

                        A **struct** is a few values with their own arithmetic. This one is a
                        complex number: two floats, and what + and × mean for them.

                        ```
                        struct Complex:
                            var re: Float64
                            var im: Float64
                        ```

                        So the Mandelbrot set's rule is written as it is in a book:

                        ```
                        z = z * z + c
                        ```""".md
                }
            }
            control("mandelbrot", "zoom", 0.0)
            control("mandelbrot", "most steps", 64.0)
            cue("Zoom in") {
                control("mandelbrot", "zoom", 7.0, glideMs = 6000)
                control("mandelbrot", "most steps", 200.0, glideMs = 6000)
            }
            markdownNote("Each character is one point. Next zooms in 128 times. [[back]] [[next]]")
        }
        step("A plant from two rules", id = "plant") {
            audience {
                figureBeside("plant") {
                    +"""
                        ## A plant from two rules

                        Start with X. Swap every letter for its rule, and do it again.

                        ```
                        X  →  F+[[X]-X]-F[-FX]+X
                        F  →  FF
                        ```

                        Then walk along the result: F draws, + and − turn, [ remembers this spot
                        and ] goes back to it.

                        The rules are a dictionary, the remembered spots a list, and the drawing
                        is Field's.""".md
                }
            }
            control("plant", "depth", 1.0)
            control("plant", "angle", 25.0)
            cue("Grow") { control("plant", "depth", 5.0, glideMs = 4000) }
            cue("Open the branches") { control("plant", "angle", 50.0, glideMs = 3000) }
            markdownNote("Next grows it one round at a time; the one after opens the branches. [[back]] [[next]]")
        }
    }

    section("Every frame") {
        step("Three hundred birds", id = "flock") {
            audience {
                figureBeside("flock") {
                    +"""
                        ## Three hundred birds

                        Field calls `update` once a frame. Every bird looks at every other, which
                        is 90,000 pairs each time.

                        ```
                        var me = b.load[4](i * 4)
                        ```

                        One bird is one **SIMD vector**: its position and velocity, four floats
                        that load and add together.

                        The birds live in a buffer that Field keeps. Change the code, launch it
                        again, and they fly on from where they were.""".md
                }
            }
            control("flock", "alignment", 0.0)
            cue("Fly together") { control("flock", "alignment", 2.0, glideMs = 1500) }
            markdownNote(
                "With alignment at 0 they clump. Next has each bird steer the way its neighbours do. [[back]] [[next]]",
            )
        }
    }

    section("With Kotlin") {
        step("Kotlin calls Mojo", id = "reaction") {
            audience {
                figureBeside("reaction") {
                    +"""
                        ## Kotlin calls Mojo

                        Two chemicals spread, and one feeds on the other. That is all it takes to
                        draw a maze.

                        ```
                        kernels["gray_scott"](u, v, ...)
                        ```

                        A Mojo box called **kernels** does the arithmetic, eight cells at a time.
                        A Kotlin box calls it, forty steps a frame, and shows the picture.

                        The grids sit in buffers that both can reach, so calling costs no copying.""".md
                }
            }
            control("reaction", "feed", 0.055)
            control("reaction", "kill", 0.062)
            cue("Another pattern") {
                control("reaction", "feed", 0.03, glideMs = 3000)
                control("reaction", "kill", 0.062, glideMs = 3000)
            }
            markdownNote(
                "Give the maze a few seconds to fill. Next feeds it less, and the walls break up. [[back]] [[next]]",
            )
        }
        step("Half a million points", id = "attractor") {
            audience {
                div(classes = "field-figure-beside") {
                    div(classes = "field-figure-text") {
                        +"""
                            ## Half a million points

                            Each point is pushed along x by the sine of its y, along y by the sine
                            of its z, and along z by the sine of its x.

                            ```
                            p.shuffle[1, 2, 0, 3]()
                            ```

                            That one line lines them up, so all three pushes are one sine. Wherever
                            the points begin, they fall onto the same tangled shape: **Thomas'
                            attractor**.

                            Mojo moves them and counts how many land on each pixel. Kotlin adds the
                            colour.""".md
                    }
                    div(classes = "field-figure-column") {
                        style = "flex-direction:column;gap:20px"
                        figure("attractor")
                        figure("thomas", "controls", height = 110)
                    }
                }
            }
            control("thomas", "drag", 0.19)
            cue("Less drag") { control("thomas", "drag", 0.1, glideMs = 4000) }
            markdownNote("Next lowers the drag, and the shape opens out into ribbons and loops. [[back]] [[next]]")
        }
    }

    step("Your turn", id = "your-turn") {
        audience {
            +"""
                ## Your turn

                - Change a number in **flock** while the birds are flying, and launch it again.
                - Give **plant** a rule of your own.
                - Launch **window**, then **cloud**, and the graphics card draws the same half a
                  million points.
                - Field's documentation has a page on all of this: **Mojo in a Box**.""".md
            p(classes = "muted") {
                +"Mojo is Modular's language, mojolang.org. Words and figures made in Field."
            }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.arrangeBoxes().present()

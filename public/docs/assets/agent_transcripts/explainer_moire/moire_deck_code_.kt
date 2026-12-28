import kotlinx.html.*

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "When patterns meet") {
    step("When patterns meet", id = "opening") {
        audience {
            +"""
                # When patterns meet

                Take two sheets of plain stripes. Lay one on the other, and something appears that is
                on neither of them: big soft bands that slide, swing and grow.

                They are called **moiré**, after a kind of watered silk. This talk says where they come from, uses
                them to measure a tenth of a millimetre and to blow up a tiny drawing, and ends with a
                printed picture that **walks**.

                Every figure is live. Anything on the page can be pushed.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote(
            "Bring two sheets of striped film, or two combs, or a folded net curtain. On a projector: use its native resolution and no keystone correction. Both resample the picture, and then the projector's own pixels add bands of their own. To check, the next slide starts with one sheet alone, which must look even. [[next]]",
        )
    }

    section("Two sheets of lines") {
        step("Two sheets", id = "sheets") {
            audience {
                figureBeside("sheets") {
                    +"""
                        ## Two sheets

                        Here is one sheet of upright lines. There is nothing on it but lines.

                        Lay a second one on top, exactly the same, and turn it a little.

                        The bands lie *across* the lines. The less you turn the sheet, the wider they get.""".md
                }
            }
            control("sheets", "top sheet", false)
            cue("The second sheet") { control("sheets", "top sheet", true) }
            markdownNote(
                "One sheet first. Ask whether it looks even from the back row. If there are bands already, they come from the projector: change its resolution or the size of the window. Next lays the second sheet on. Then turn it by the orange knob, slowly, down to nothing. [[back]] [[next]]",
            )
        }
        step("Look closer", id = "lens") {
            audience {
                figureBeside("lens") {
                    +"""
                        ## Look closer

                        Under the glass, the lines of one sheet are blue and the other's are orange.

                        In a **pale** band they lie on top of each other, and half of the paper shows.

                        In a **dark** band each orange line has slipped into a gap between two blue ones, and
                        the paper is gone.

                        That is all a band is. From further away you see how much paper is showing, not the
                        lines.""".md
                }
            }
            control("lens", "turn", 4.0)
            markdownNote(
                "Drag the glass from a pale band to a dark one and back. Going down one line of the turned sheet, it moves sideways past the straight one: one line's width across is one band. Turn it less and it takes longer to get across, so the band is wider. [[back]] [[next]]",
            )
        }
    }

    section("A small push") {
        step("A small push", id = "push") {
            audience {
                figureBeside("push") {
                    +"""
                        ## A small push

                        Now nothing is turned. The top sheet has 21 lines where the bottom one has 20.

                        Push it sideways by one line. Every line now lies where its neighbour was, so the
                        picture must look the same as before.

                        But on the way there, the pale band moved along to the next one: **21 times as far**
                        as your hand.""".md
                }
            }
            control("push", "push", 0.0)
            cue("One line to the right") { control("push", "push", 10.0, glideMs = 4000) }
            markdownNote(
                "Next pushes the top sheet by one line, 10 units; the band goes 210. Watch the orange pointer and then the pink ones. It is the same sum as two notes that are almost in tune, which swell and fade: the beat. [[back]] [[next]]",
            )
        }
        step("A tenth of a millimetre", id = "vernier") {
            audience {
                figureBeside("vernier") {
                    +"""
                        ## A tenth of a millimetre

                        Instrument makers have used this for four hundred years.

                        The steel rule has a mark every millimetre. The brass slide has one every
                        **nine tenths**. Only one pair of marks can be in line, and when the slide moves by a tenth
                        of a millimetre, the *next* pair is.

                        You cannot see a tenth of a millimetre move. You can see which marks agree.""".md
                }
            }
            markdownNote(
                "Drag the slide and stop somewhere. Let someone read it before you point at the line of text: whole millimetres at the slide's 0, tenths at the pink mark. It is named after Pierre Vernier, 1631. [[back]] [[next]]",
            )
        }
    }

    section("Other patterns") {
        step("Rings, spirals, rays", id = "patterns") {
            audience {
                figureBeside("patterns") {
                    +"""
                        ## Rings, spirals, rays

                        It does not have to be straight lines.

                        Number the lines of each sheet. Wherever line 1 meets line 4, line 2 meets 5 and line 3
                        meets 6, a band runs through the crossings: its two numbers always **differ by
                        the same amount**.

                        For rings that is a curve with a constant difference of distances, a hyperbola.
                        What will two sets of rays make?""".md
                }
            }
            markdownNote(
                "It changes by itself every five seconds until you touch it. Ask for a guess before each one. Rays make circles. The closing rings are the surprise: circles in, straight lines out. [[back]] [[next]]",
            )
        }
        step("A map of a hill", id = "hill") {
            audience {
                figureBeside("hill") {
                    +"""
                        ## A map of a hill

                        On this sheet two hills push the lines up the page. How high are they? It is hard to say.

                        Lay the straight sheet on top. Now there is a ring for every line's width of height.
                        It is a **contour map**, and nobody had to survey it.

                        Doctors have used this to check the shape of people's backs: a lamp shines through a grating, and
                        the bands are drawn on the skin.""".md
                }
            }
            control("hill", "height", 5.0)
            control("hill", "straight sheet", false)
            cue("The straight sheet") { control("hill", "straight sheet", true) }
            cue("A higher hill") { control("hill", "height", 8.0, glideMs = 2500) }
            markdownNote(
                "Start with the bent sheet alone and ask how high the hills are. Next lays the straight one on; Next again raises the hills and more rings come out of the tops. Drag an orange dot to move a hill. [[back]] [[next]]",
            )
        }
    }

    section("A magnifier with no glass") {
        step("One enormous fish", id = "giant") {
            audience {
                figureBeside("giant") {
                    +"""
                        ## One enormous fish

                        The page is covered with more than two thousand tiny fish.

                        Cover it with a sheet of **pinholes**, spaced a very little wider than the fish. Each hole
                        shows a slightly later part of its own fish, and together they show one, thirty times as large.

                        Turn the sheet by one degree, and the fish turns by thirty, the other way.

                        Pinholes waste nearly all of the light. Put a tiny **lens** in each hole's place and it is bright. Some
                        banknotes have a strip like that.""".md
                }
            }
            control("giant", "sheet", false)
            control("giant", "lenses", false)
            control("giant", "turn", 0.0)
            cue("Pinholes") { control("giant", "sheet", true) }
            cue("Lenses") { control("giant", "lenses", true) }
            cue("Turn it by two degrees") { control("giant", "turn", 2.0, glideMs = 5000) }
            markdownNote(
                "Tiny fish, pinholes, lenses, then a small turn. Then hand over the mouse: **who wants to draw one?** Draw a loop in the square: it replaces the fish. A second loop inside the first is a hole. Drag the big picture and it follows your hand; the sheet itself hardly moves. [[back]] [[next]]",
            )
        }
    }

    section("A picture that walks") {
        step("Five drawings in one", id = "scrambled") {
            audience {
                figureBeside("walk") {
                    +"""
                        ## Five drawings in one

                        This is a printed picture. It does not look like much.

                        It is five drawings, each cut into strips 0.6 mm wide. The first drawing keeps strips 1, 6, 11
                        and so on; the second keeps 2, 7, 12. Then all five are put on one page.

                        What would you need to see just one of them?""".md
                }
            }
            control("walk", "striped sheet", false)
            control("walk", "strips a second", 0.0)
            markdownNote(
                "Give them time to guess: a sheet that covers four strips out of every five. [[back]] [[next]]",
            )
        }
        step("Slide the stripes", id = "walk") {
            audience {
                figureBeside("walk") {
                    +"""
                        ## Slide the stripes

                        A striped sheet with one slit for every five strips shows a single drawing.

                        Slide it by one strip and it shows the next. Slide it by five and you are back at the
                        first, so keep sliding.

                        A picture book of 1898 came with a striped sheet too. Its wheels turned and its smoke rose by plain
                        moiré, with hatching under the stripes. **Print our two sheets**, one on paper and one on clear film, and try it.""".md
                }
            }
            control("walk", "striped sheet", true)
            control("walk", "strips a second", 0.0)
            cue("Slide") { control("walk", "strips a second", 5.0) }
            markdownNote(
                "It stands still at first: drag the stripes by hand, slowly, both ways. Next slides them. The machine button puts the walker from the talk Machines that draw on the page. The last button saves both sheets, to print at 100%. [[back]] [[next]]",
            )
        }
    }

    section("Where it bites") {
        step("A photograph of a screen", id = "camera") {
            audience {
                figureBeside("camera") {
                    +"""
                        ## A photograph of a screen

                        You have seen this one. A screen is a sheet of stripes, and a camera's sensor is
                        another. Photograph one with the other and they meet.

                        Red, green and blue stripes are in different places, so their bands are too, and the
                        sky turns into a rainbow.

                        The cure is to stop the camera from seeing the stripes: move, tilt, or put the screen
                        **slightly out of focus**.""".md
                }
            }
            control("camera", "distance", 1.04)
            control("camera", "tilt", 1.0)
            control("camera", "soft focus", 0.0)
            cue("Out of focus") { control("camera", "soft focus", 0.5, glideMs = 3000) }
            markdownNote(
                "Move *distance* a very little and the bands race. Next blurs the lens by half a screen pixel, and the bands fade out. The figure blurs only the stripes; a real lens would soften the hills too, by about a pixel. Anyone with a phone can do this to the wall right now. [[back]] [[next]]",
            )
        }
        step("Four colours of ink", id = "halftone") {
            audience {
                figureBeside("halftone") {
                    +"""
                        ## Four colours of ink

                        A colour print is four sheets of dots: cyan, magenta, yellow and black.

                        Turn them a few degrees apart and there are blotches all over the orange.

                        The blotches cannot be got rid of. So printers do the opposite of what you might expect: they turn
                        the sheets **as far apart as they will go**, 30°, and the blotches shrink to rings two
                        dots wide. Look at a magazine through a magnifying glass.""".md
                }
            }
            control("halftone", "apart", 5.0)
            cue("Thirty degrees") { control("halftone", "apart", 30.0, glideMs = 5000) }
            markdownNote(
                "A square grid looks the same after a quarter turn, so there is only room for three grids 30° apart. The fourth has to go between two of them, and printers give that place to yellow, which is the hardest to see. [[back]] [[next]]",
            )
        }
    }

    step("Try it yourself", id = "try-it") {
        audience {
            +"""
                ## Try it yourself

                - Print the two sheets of the walking figure at 100%, the stripes on clear film.
                - Look through two layers of net curtain, two combs, or the two railings of a
                  bridge as you walk past.
                - Photograph this screen, and walk slowly towards it.

                Further reading: Hitoshi Takasaki, *Moiré Topography*, Applied Optics 9, 1970. Isaac Amidror, *The Theory of the Moiré
                Phenomenon*. Wikipedia on **Barrier-grid animation and stereography** and **Vernier scale**.

                Field's documentation has a page with the code of every figure: **When patterns meet**.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()

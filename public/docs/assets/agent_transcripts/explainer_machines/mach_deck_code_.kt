import kotlinx.html.*

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "Machines that draw") {
    step("Machines that draw", id = "opening") {
        audience {
            +"""
                # Machines that draw

                Take a few stiff bars, join them end to end with pins, and turn one of them with a
                crank. A pen anywhere on the machine draws a curve.

                Which curves? This talk goes from a bent loop to a perfectly straight line, then to
                legs that walk, and ends with a computer looking for the machine that draws
                **your** curve.

                Every figure is live. Anything with a pin in it can be dragged.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote("Four ideas: pens on bars, straight lines, legs, and working backwards from a curve. [[next]]")
    }

    section("A crank and a pen") {
        step("A crank and a pen", id = "crank") {
            audience {
                figureBeside("four") {
                    +"""
                        ## A crank and a pen

                        The orange bar is a **crank**. It turns about a pin fixed to the page, so
                        its end goes round in a circle.

                        The blue bar is pinned to that end, and the green bar holds the blue bar's
                        other end. Now fix a pen to the blue bar. It moves with the bar, and what
                        it draws is no longer a circle.

                        This is a **four-bar linkage**. The fourth bar is the page.""".md
                }
            }
            markdownNote(
                "Drag the pen first, then the pin where blue meets green. Make a bar too short and the crank can only rock; the line underneath says why. [[back]] [[next]]",
            )
        }
        step("Every pen at once", id = "family") {
            audience {
                figureBeside("family") {
                    +"""
                        ## Every pen at once

                        The pen could have been anywhere. Here the blue bar carries a plate with 63
                        holes in it, and there is a pen in every hole.

                        Near the crank the curves are almost circles. At the far end they are thin
                        arcs, because that end only swings to and fro. In between are beans,
                        teardrops and figures of eight.

                        One machine, 63 curves. Is any of them a straight line?""".md
                }
            }
            markdownNote(
                "Press on the plate to pick a hole. Drag a pin and all 63 curves change together. [[back]] [[next]]",
            )
        }
    }

    section("Straight lines") {
        step("Nearly straight", id = "watt") {
            audience {
                figureBeside("watt") {
                    +"""
                        ## Nearly straight

                        In 1784 James Watt needed one. His engine's piston went straight up and
                        down, but the beam it pushed swung in an arc.

                        He set two arcs against each other. The long bars curve opposite ways, and
                        half way along the short bar the two bends nearly cancel.

                        Nearly. On the right is the middle of the stroke, stretched a hundred times
                        sideways.""".md
                }
            }
            control("watt", "short bar", 100.0)
            cue("A longer short bar") { control("watt", "short bar", 200.0, glideMs = 2000) }
            markdownNote(
                "Next makes the short bar twice as long: the wobble halves, and is still there. No length gets rid of it. [[back]] [[next]]",
            )
        }
        step("Turning a circle inside out", id = "inversion") {
            audience {
                figureBeside("inversion") {
                    +"""
                        ## Turning a circle inside out

                        The exact answer came from geometry. Fix a point F. Give every point Q a
                        partner P on the same line out of F, so that

                        **FQ × FP is always the same number.**

                        Near points go far away and far points come near.

                        Send Q round a circle, and P goes round a circle too. Let Q's circle grow
                        until it touches F. What happens to P's?""".md
                }
            }
            markdownNote(
                "Ask before it happens. The grey circle grows by itself, waits at F, and shrinks again; drag its centre or its edge to take over. [[back]] [[next]]",
            )
        }
        step("Why it is a line", id = "why-a-line") {
            audience {
                figureBeside("inversion") {
                    +"""
                        ## Why it is a line

                        Wait for the circle to go through F. R is the point opposite F, and M is
                        R's partner.

                        F and R are the ends of a diameter, so Q sees them at a right angle.
                        FQ × FP = FR × FM makes the triangles FQR and FMP the same shape, so the
                        angle at M is a right angle too.

                        M never moves. So P is always on the line through M, square to FR.""".md
                }
            }
            markdownNote(
                "R, M and the triangle appear only while the circle goes through F. The circle does not reload between these two slides. [[back]] [[next]]",
            )
        }
        step("Exactly straight", id = "peaucellier") {
            audience {
                figureBeside("peaucellier") {
                    +"""
                        ## Exactly straight

                        Charles-Nicolas Peaucellier, a French army engineer, built that geometry
                        out of seven bars in 1864.

                        The four short bars keep F, Q and P in line, and

                        **FQ × FP = FA² − QA².**

                        FA and QA are bars. They cannot change length, so the product cannot
                        change either. The crank takes Q round a circle through F, and P draws a
                        straight line.""".md
                }
            }
            markdownNote(
                "Watch the product under the drawing. Drag C a little: the circle misses F and the line bends. Bring it back and it snaps straight. [[back]] [[next]]",
            )
        }
    }

    section("Legs") {
        step("A leg", id = "leg") {
            audience {
                figureBeside("leg") {
                    +"""
                        ## A leg

                        Theo Jansen builds animals that walk along the beach, pushed by the wind.
                        He wanted a different curve: flat along the ground while the foot carries
                        weight, then up and quickly forward.

                        Eleven bars and one crank do it. The dots are the foot at sixty equal
                        moments. Close together, it is moving slowly. Far apart, it is swinging
                        through the air.""".md
                }
            }
            markdownNote(
                "Drag a pin a little and see how much of the walk survives. The button puts Jansen's lengths back. [[back]] [[next]]",
            )
        }
        step("A walker", id = "walker") {
            audience {
                figureBeside("walker") {
                    +"""
                        ## A walker

                        One leg cannot walk: for part of each turn its foot is in the air. So add
                        its mirror image, on the same crank.

                        Two legs lurch. Put more pairs on the axle, with their cranks spread round
                        the turn, and another foot lands before the last one lifts.

                        Nothing here has any weight. Its shape alone moves it.""".md
                }
            }
            control("walker", "pairs of legs", 1.0)
            control("walker", "turns a second", 0.35)
            cue("Three pairs") { control("walker", "pairs of legs", 3.0) }
            markdownNote("It starts with one pair, dipping at every step. Next gives it three. [[back]] [[next]]")
        }
    }

    section("Working backwards") {
        step("Your curve", id = "finder") {
            audience {
                figureBeside("finder") {
                    +"""
                        ## Your curve

                        So far we chose a machine and saw what it drew. Now choose the drawing.

                        The computer throws dice: thousands of machines with random bars. It keeps
                        the closest, then slides all their pins and bars a little at a time towards
                        a better match.

                        Pink is the best so far. The faint blue ones are close behind.

                        **Who wants to draw one?** Any closed curve will do.""".md
                }
            }
            markdownNote(
                "Until someone draws, it works through four shapes of its own. Hand over the mouse: press, draw a loop on the dark panel, let go. A smooth blob does well and a star does badly, which is the next slide. [[back]] [[next]]",
            )
        }
        step("What it cannot draw", id = "gallery") {
            audience {
                figureBeside("gallery") {
                    +"""
                        ## What it cannot draw

                        Eight curves, each with the best machine the search found. The number is
                        how far apart the two curves typically are, as a share of the shape's
                        width.

                        An ellipse and an egg are easy. The heart loses its tip. The square and the
                        star come out as dented circles.

                        Nine numbers describe one of these machines. That is not enough to turn a
                        corner at every corner.""".md
                }
            }
            markdownNote(
                "The matches are worked out as you watch, and settle in about half a minute. [[back]] [[next]]",
            )
        }
        step("Three machines, one pen", id = "three") {
            audience {
                figureBeside("three") {
                    +"""
                        ## Three machines, one pen

                        Is the machine you find the only one? Never. Samuel Roberts and Pafnuty
                        Chebyshev each proved that every curve a four-bar machine draws is drawn by
                        **three** of them.

                        Here are all three, blue, orange and green, holding the same pen. They
                        share three fixed pins, and they turn together without a fight.""".md
                }
            }
            markdownNote(
                "Drag the pen, or any pin of the blue machine, and the other two rearrange themselves. [[back]] [[next]]",
            )
        }
    }

    section("Making one") {
        step("One you can build", id = "legs") {
            audience {
                figureBeside("legs") {
                    +"""
                        ## One you can build

                        Bars on a page slide through each other. Real ones have to lie in layers, and
                        a pin through three layers is in the way of whatever is in the middle.

                        Here is a pair of Jansen's legs as thirteen plates. The computer tried the
                        orders they could go in and found one with **five layers**. No order has
                        fewer.

                        Cut them from wood or plastic, and turn the crank.""".md
                }
            }
            control("legs", "pull the layers apart", 0.0)
            cue("Pull it apart") { control("legs", "pull the layers apart", 25.0) }
            markdownNote(
                "Next pulls the layers apart, so you can count them. The boxes beside this one have a machine that cannot be stacked, and a sheet of pieces to cut out. [[back]] [[next]]",
            )
        }
    }

    step("Further reading", id = "further-reading") {
        audience {
            +"""
                ## Further reading

                - Alfred Kempe, *How to Draw a Straight Line; A Lecture on Linkages*, 1877. Free at gutenberg.org/ebooks/25155.
                - Theo Jansen's beach animals: strandbeest.com.
                - Wikipedia on **Jansen's linkage**, **Cognate linkage** (the three machines) and
                  **Kempe's universality theorem**: with enough bars, there is a machine for any
                  piece of an algebraic curve.
                - Field's documentation has a page on all of this, with the code of every figure:
                  **Machines that draw**.

                Try it: put a second pen on Jansen's leg, at the knee.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()

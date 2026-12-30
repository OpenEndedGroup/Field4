import kotlinx.html.*

// The slides start and stop their figures themselves, so quiet any that are already playing.
val figures = ["loops", "ptolemy", "swap", "fifteen", "copernicus", "triangles", "orbit", "kepler", "moons", "tonight"]
thisBox.inside.boxes.values.filter { it.name in figures }.forEach { Server.stop(it) }

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "Where is Mars?") {
    step("Where is Mars?", id = "opening") {
        audience {
            +"""
                # Where is Mars?

                It is a red dot. Any clear night will show you where it is.

                Where will it be **next year**? People worked on that for two thousand years. This talk
                follows them through one question and five answers, and each answer is a machine you can
                turn.

                To judge them we have what they never had: the real position of Mars, on any night since
                the Romans.""".md
            p(classes = "muted") {
                +"After “Mars cannot be observed” by Erwin Flaming, erwinflaming.ca/mars. Words and figures made in Field."
            }
        }
        markdownNote("Ask first: has anyone seen Mars? How did you know it was Mars? [[next]]")
    }

    section("The problem") {
        step("It turns back", id = "loops") {
            audience {
                figureBeside("loops") {
                    +"""
                        ## It turns back

                        Night after night Mars drifts east through the stars. Then it slows, stops, and goes
                        back. Weeks later it stops again and carries on.

                        It does this about every 26 months. Here are five times, side by side.

                        No two loops are alike. The one of 2018 went back 11°, the one of 2025 went back 19°.

                        Any answer has to get the loops right, **and** their sizes.""".md
                }
            }
            markdownNote(
                "Bottom right is the view from above. Ask what the narrow loops have in common: the lines are short, so Mars was close. Leave it open. [[back]] [[next]]",
            )
        }
    }

    section("Ptolemy") {
        step("A wheel on a wheel", id = "two-wheels") {
            audience {
                figureBeside("ptolemy") {
                    +"""
                        ## A wheel on a wheel

                        The Earth stands still. A big wheel turns round it, and a small wheel rides on the big
                        one's rim, carrying Mars.

                        When the small wheel swings Mars backwards faster than the big one carries it on, Mars
                        turns back. That makes loops.

                        But every loop is the same size. In the sky, orange is the real Mars and green is the
                        machine's. They are often far apart.""".md
                }
            }
            control("ptolemy", "even about a second point", false)
            control("ptolemy", "off centre", 0.0)
            markdownNote(
                "The grey disc is the Moon, to scale. The strip shows fifteen years of misses; drag along it to pick a night. [[back]] [[next]]",
            )
        }
        step("Move the Earth off centre", id = "ptolemy") {
            audience {
                figureBeside("ptolemy") {
                    +"""
                        ## Move the Earth off centre

                        Around AD 150, in Alexandria, Ptolemy made two repairs.

                        He put the Earth **off the centre** of the big wheel, by 6 parts in 60. Now one side of
                        the sky is nearer than the other, and loops come in different sizes.

                        Then he let the wheel turn evenly about **a second point**, as far off on the other side.

                        It now misses by about half the width of the Moon.""".md
                }
            }
            control("ptolemy", "even about a second point", false)
            control("ptolemy", "off centre", 0.0)
            cue("Off centre") { control("ptolemy", "off centre", 6.0) }
            cue("A second point") { control("ptolemy", "even about a second point", true) }
            markdownNote(
                "Next moves the Earth, then turns on the second point. Watch the strip fall each time. [[back]] [[next]]",
            )
        }
        step("Swap the wheels", id = "swap") {
            audience {
                figureBeside("swap") {
                    +"""
                        ## Swap the wheels

                        One arm, then the other. Does the order matter?

                        No. Go along the short arm first and the long one after, and you arrive at the same
                        Mars.

                        But now something new goes round the Earth, once a year, at the end of the short arm.
                        Hold **that** still, and the small wheel is the path of the Earth.

                        So Ptolemy's two numbers, 60 and 39½, say how far away Mars is: **1.52** times as far
                        from the Sun as we are.""".md
                }
            }
            control("swap", "play", false)
            control("swap", "swap", 0.0)
            cue("Swap") { control("swap", "swap", 1.0, glideMs = 2000) }
            cue("Hold the Sun still") { control("swap", "swap", 2.0, glideMs = 2500) }
            markdownNote(
                "Let them answer before the swap. Mars never leaves its trail until the Sun is held still. [[back]] [[next]]",
            )
        }
    }

    section("Copernicus") {
        step("Fifteen years", id = "fifteen") {
            audience {
                figureBeside("fifteen") {
                    +"""
                        ## Fifteen years

                        This is the real Mars from 1580 to 1595, drawn with the Earth nailed to the page. Seven
                        loops, none of them the same.

                        In 1543 Copernicus said: let the Earth move.

                        The loops are gone. Nothing in the sky has changed, because the line from us to Mars is
                        the same line. The loops were ours.""".md
                }
            }
            control("fifteen", "play", false)
            control("fifteen", "hold the Sun", 0.0)
            cue("Let the Earth move") { control("fifteen", "hold the Sun", 1.0, glideMs = 3000) }
            markdownNote(
                "Next lets go of the Earth over three seconds. Look at the narrow window on the right while it happens: the sky does not move. [[back]] [[next]]",
            )
        }
        step("Is it better?", id = "copernicus") {
            audience {
                figureBeside("copernicus") {
                    +"""
                        ## Is it better?

                        Here is Copernicus's own machine. The Sun is near the middle, the Earth goes round, and
                        Mars has a big circle with a very small wheel on it.

                        It misses by about as much as Ptolemy's.

                        It has to. It is nearly the same machine, seen from somewhere else. What Copernicus
                        gained was a **reason**: one moving Earth explains the loops of every planet at once.""".md
                }
            }
            markdownNote(
                "This surprises people. The small wheel does the job of Ptolemy's second point; set it to nothing and see. [[back]] [[next]]",
            )
        }
        step("By their own numbers", id = "own") {
            audience {
                figureBeside("own") {
                    +"""
                        ## By their own numbers

                        So far we set each machine's wheels for it. Here nothing is adjusted: these are the
                        numbers in the two books, tried on the years their authors knew.

                        Both miss by more than the Moon's width. For Ptolemy, nearly all of it is one constant:
                        he had the starting point of the sky about a degree out.

                        Take each one's constant away, and Ptolemy is the closer of the two.""".md
                }
            }
            control("own", "recentre", 0.0)
            cue("Take the constant out") { control("own", "recentre", 1.0, glideMs = 1800) }
            markdownNote(
                "Being right about the Sun did not make the tables right. That took better nights. [[back]] [[next]]",
            )
        }
    }

    section("Kepler") {
        step("Where are we?", id = "triangles") {
            audience {
                figureBeside("triangles") {
                    +"""
                        ## Where are we?

                        Tycho Brahe measured Mars for twenty years, by eye, to a few minutes of arc. After he
                        died the readings went to Johannes Kepler.

                        Kepler wanted the shape of the **Earth's** path. How do you survey your own ship?

                        Mars is back in the same place every 687 days. So choose nights 687 days apart. Mars has
                        not moved, but we have, and each night gives a triangle.

                        These are four of Tycho's readings of Mars. The Sun is off the centre.""".md
                }
            }
            control("triangles", "seventeen returns, calculated", false)
            cue("More nights") { control("triangles", "seventeen returns, calculated", true) }
            markdownNote(
                "The lines from the Earth to Mars are Tycho's readings, moved by Kepler to the moment of each return. The Sun's direction is Tycho's calculation, and Mars from the Sun is Kepler's. Next uses seventeen returns with calculated directions. [[back]] [[next]]",
            )
        }
        step("Eight minutes", id = "orbit") {
            audience {
                figureBeside("orbit") {
                    +"""
                        ## Eight minutes

                        Now turn it round. We know where the Earth is, so two nights 687 days apart fix a place
                        on the path of **Mars**.

                        The best circle, seen from the Sun, is wrong by up to 9 minutes of arc. Kepler found 8.
                        That is a quarter of the Moon's width, and Ptolemy would have been delighted.

                        But Tycho's readings were better than that. Kepler threw the circle away.

                        Mars runs **inside** it, at the sides, by less than half a percent.""".md
                }
            }
            control("orbit", "play", false)
            control("orbit", "stretch", 25.0)
            cue("Its true shape") { control("orbit", "stretch", 1.0, glideMs = 2500) }
            markdownNote(
                "It starts stretched 25 times. Next shows the true shape: nobody can see that it is not a circle. [[back]] [[next]]",
            )
        }
        step("An ellipse", id = "kepler") {
            audience {
                figureBeside("kepler") {
                    +"""
                        ## An ellipse

                        The Earth and Mars each go round an ellipse, with the Sun at one focus.

                        Mars is quick when it is near the Sun and slow when it is far. The pale slices are swept
                        in equal times, and they have **equal areas**.

                        No wheels on wheels, and no second point. It misses by less than one minute of arc.""".md
                }
            }
            control("kepler", "ellipses, equal areas", false)
            cue("Ellipses") { control("kepler", "ellipses, equal areas", true) }
            markdownNote(
                "It opens on circles, set as well as they can be. Next turns them into ellipses: read the strip before and after. [[back]] [[next]]",
            )
        }
    }

    section("The answers together") {
        step("How far off?", id = "moons") {
            audience {
                figureBeside("moons", "moons", "controls") {
                    +"""
                        ## How far off?

                        Mars is in the middle. Each circle is as far out as one machine points, on average.

                        Two plain wheels miss by twelve Moons. Ptolemy points just inside the edge of the
                        Moon, and Copernicus just outside.
                        Kepler's circles come closer again.

                        For the ellipse we have to go in until the Moon fills the room.""".md
                }
            }
            control("moons", "play", false)
            control("moons", "zoom", 0.0)
            cue("Closer") { control("moons", "zoom", 0.55, glideMs = 4000) }
            cue("Closer still") { control("moons", "zoom", 1.0, glideMs = 4000) }
            markdownNote(
                "Two presses of Next. What is left inside Kepler's circle is mostly Jupiter, pulling. [[back]] [[next]]",
            )
        }
        step("Tonight", id = "tonight") {
            audience {
                figureBeside("tonight") {
                    +"""
                        ## Tonight

                        Here it is now, from Tycho's island. Move the sliders to where you are.

                        Below are the months ahead: where it will stop, turn back, and stop again.

                        You know why it turns. **We** are the ones going past.

                        Go out and look.""".md
                }
            }
            markdownNote("Set the latitude and longitude of the room before you start. [[back]] [[next]]")
        }
    }

    step("Further reading", id = "further-reading") {
        audience {
            +"""
                ## Further reading

                - Erwin Flaming, **Mars cannot be observed**: the same story in the astronomers' own words. erwinflaming.ca/mars
                - Johannes Kepler, *New Astronomy*, translated by William H. Donahue, 1992. Chapters 19, 24 and 26.
                - *Ptolemy's Almagest*, translated by G. J. Toomer, 1984. Mars is in Books IX to XI.
                - Field's documentation has a page with the code of every figure: **Where is Mars?**

                Try it: Ptolemy's machine works for Jupiter too. Which numbers have to change?""".md
            p(classes = "muted") {
                +"After “Mars cannot be observed” by Erwin Flaming, erwinflaming.ca/mars. Words and figures made in Field."
            }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()

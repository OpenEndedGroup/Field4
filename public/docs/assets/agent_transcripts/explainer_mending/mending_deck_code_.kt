import kotlinx.html.*

presentation(title = "Pictures that mend themselves") {
    step("Pictures that mend themselves", id = "opening") {
        audience {
            figureBeside("scribble", "scribble") {
                +"""
                    # Pictures that mend themselves

                    Somebody is scribbling on a photograph. The one below is worked out from what is left of it.

                    It isn't a guess, and nothing is being painted in. Every byte comes back **as it was**, until too much
                    is covered.

                    All it takes is a strip of spares down the side, and a new way to add and multiply.""".md
            }
        }
        control("scribble", "columns of spares", 5.0)
        control("scribble", "brush", 14.0)
        markdownNote(
            "Say nothing for a few seconds and let it run: it goes too far by itself, and starts again. Then ask what the noise down the right side is for. Every figure in this talk is live. [[next]]",
        )
    }

    section("A small world of numbers") {
        step("Sixteen numbers", id = "tables") {
            audience {
                figureBeside("tables", "table") {
                    +"""
                        ## Sixteen numbers

                        A computer keeps numbers in boxes of a fixed size. What if there were only sixteen of them, and
                        you could still add, take away, multiply **and divide**?

                        Here is the times table. Pick any row but the first: every number is in it, once.

                        So every multiplication can be undone. 6 × 7 is 1, which makes 7 the same thing as *one sixth*.""".md
                }
            }
            control("tables", "multiply", true)
            control("tables", "the ordinary way, and start again at 16", false)
            cue("The ordinary way") { control("tables", "the ordinary way, and start again at 16", true) }
            cue("Back again") { control("tables", "the ordinary way, and start again at 16", false) }
            cue("Adding") { control("tables", "multiply", false) }
            markdownNote(
                "Press squares and read a few aloud. Next shows ordinary multiplication, like a clock with sixteen hours: in row 6 whole colours are missing, and 6 times 8 is nothing at all, so there is no dividing by 6. Next goes back, and next again shows adding: every number added to itself is 0. [[back]] [[next]]",
            )
        }
        step("Two hundred and fifty-six", id = "quilt") {
            audience {
                figureBeside("quilt", "quilt") {
                    +"""
                        ## A byte is a number too

                        The same thing works with 256 numbers, and 256 is how many a **byte** can be. A pixel is three of
                        them.

                        Every sum, and every product, one dot each.

                        To add, compare the two bytes bit by bit, and write 1 where they differ. To double, move the bits
                        up one place. If one falls off the end, change four of the others.""".md
                }
            }
            control("quilt", "which field", 1.0)
            cue("Another recipe") { control("quilt", "which field", 9.0, glideMs = 2500) }
            markdownNote(
                "The left one is only adding. The black diagonal is every byte added to itself. The right one looks like cloth, but after the first row, which is all 0, no row has the same number twice. Which bits change when one falls off is a choice: there are sixteen that work with doubling, and next goes through some. We use the first. [[back]] [[next]]",
            )
        }
        step("Round and round", id = "wheel") {
            audience {
                figureBeside("wheel", "circle") {
                    +"""
                        ## Keep doubling

                        Start at 1 and keep multiplying by 2. You visit every byte there is, except 0, and after **255**
                        steps you are home.

                        That is how the code multiplies. It looks up how many steps each byte is from 1, and adds the
                        steps.

                        Not every number gets about so well. Some go round in a small circle and never see the rest.""".md
                }
            }
            control("wheel", "multiply by", 2.0)
            control("wheel", "put the bytes in the order that 2 visits them", false)
            cue("In that order") { control("wheel", "put the bytes in the order that 2 visits them", true) }
            cue("Times 3") { control("wheel", "multiply by", 3.0) }
            cue("A small circle") { control("wheel", "multiply by", 10.0) }
            markdownNote(
                "Next puts the bytes round the circle in the order that 2 visits them, and the tangle becomes a ring. Then 3, which is home again after 51 steps, and 10, which takes five. Drag the slider and look for shorter ones: 214 takes three. [[back]] [[next]]",
            )
        }
        step("A photograph times a number", id = "times") {
            audience {
                figureBeside("times", "photograph") {
                    +"""
                        ## A photograph times 87

                        Multiply every byte of a photograph by 87. You wouldn't know there had been a cat.

                        Divide by 87, and here it is again. Not nearly: every one of half a million bytes.

                        Ordinary multiplication can't promise that. By 88, two different bytes can give the same
                        answer, and then nobody can say which it was.""".md
                }
            }
            control("times", "times", 87.0)
            control("times", "the ordinary way, and start again at 256", false)
            cue("Times 88") { control("times", "times", 88.0) }
            cue("The ordinary way") { control("times", "the ordinary way, and start again at 256", true) }
            markdownNote(
                "Drag the slider while they watch the right hand picture: it never moves. Next is 88. Next again multiplies by 88 in the ordinary way and starts again at 256, and dividing cannot bring back the cat. Any even number does that; the odd ones do come back. [[back]] [[next]]",
            )
        }
    }

    section("Spares") {
        step("Noticing", id = "checksum") {
            audience {
                figureBeside("checksum", "bits") {
                    +"""
                        ## First, notice

                        Before you can mend anything you have to know that it broke. So send something extra.

                        You could send **the sum** of the letters. Swap two letters and it's the same.

                        Or read the whole message as one long number, divide, and send **the remainder**. Zip files and
                        PNGs do that. It takes no carries, as our adding did.

                        It says that something is wrong. It can't say what.""".md
                }
            }
            markdownNote(
                "The cat has already been turned round, and the sum has not noticed. Press squares to flip bits. Go to the box for Swap Two Letters, or flip the same bit up in one letter and down in another: the sum sees nothing. The remainder is CRC-32. [[back]] [[next]]",
            )
        }
        step("A curve remembers", id = "curve") {
            audience {
                figureBeside("curve", "curve") {
                    +"""
                        ## A curve remembers

                        Two points settle a line. Four settle a curve with two bends in it.

                        So take four numbers you care about (white), draw the curve through them, and read off three
                        **spares** (blue).

                        Now lose any three of the seven. The four that are left draw the same curve, and the lost ones are
                        still on it.

                        Lose a fourth, and it could be any of these.""".md
                }
            }
            markdownNote(
                "Click points to lose them and click again to bring them back. Lose the white ones: it does not matter which. Drag a white one to change the message, and the spares move with it. This is the whole idea. The rest is doing it with bytes. [[back]] [[next]]",
            )
        }
        step("The same with letters", id = "letters") {
            audience {
                +"## The same, with letters".md
                figure("letters", "letters", height = 690)
                +"""
                    A real curve has awkward heights, like 7.25, and they soon get enormous. In the world of bytes every height is
                    a byte. And you only needed adding, taking away, multiplying and dividing to draw it.""".md
            }
            control("letters", "spares", 6.0)
            cue("More spares") { control("letters", "spares", 12.0) }
            markdownNote(
                "Drag across the top row to lose letters. Bring some back, lose some spares instead: any six. Lose a seventh and it stops. Next doubles the spares. Irving Reed and Gustave Solomon published this in 1960, in five pages. [[back]] [[next]]",
            )
        }
        step("Nobody says which", id = "lies") {
            audience {
                +"## If nobody says which".md
                figure("lies", "lies", height = 690)
                +"""
                    A smudge you can see. A *wrong* letter you can't. Finding out where it is costs a spare, and putting it right costs
                    another, so four spares find two mistakes. Past that it usually gives up. Lie well, and it's sure of the
                    wrong thing.""".md
            }
            control("lies", "spares", 4.0)
            markdownNote(
                "Press letters to spoil them. One, two, and then a third. The button Lie Well, in the box, spoils three things on purpose so that another sentence is nearer: it mends the cat into a cot. Two spares with two mistakes are nearly always fooled; with 32 spares and one mistake too many, not once in 5,000 tries. [[back]] [[next]]",
            )
        }
    }

    section("A whole picture") {
        step("Deal it out", id = "scratch") {
            audience {
                figureBeside("scratch", "disc") {
                    +"""
                        ## Deal it out

                        A scratch isn't spread about. It takes everything in one place.

                        So deal the bytes out like cards, one to each word in turn. Now the scratch takes a few from **every**
                        word, and each can spare them.

                        This is why a compact disc plays on through a scratch along its track of up to two and a half
                        millimetres.""".md
                }
            }
            control("scratch", "one word after another, not dealt out", false)
            control("scratch", "how long a scratch", 0.1)
            cue("Not dealt out") { control("scratch", "one word after another, not dealt out", true) }
            cue("Dealt, but too long") {
                control("scratch", "one word after another, not dealt out", false)
                control("scratch", "how long a scratch", 0.15)
            }
            markdownNote(
                "Drag the scratch along the tune. Next stops dealing: the same scratch kills the words it falls on. Next deals again and makes the scratch longer than the spares: now all of them go at once. The box has players for before and after, if you want to hear it. [[back]] [[next]]",
            )
        }
        step("Scribble", id = "scribble") {
            audience {
                figureBeside("scribble", "scribble") {
                    +"""
                        ## Now scribble

                        The strip on the right is spares. The picture is dealt out into 2,880 words, and each has a byte in every
                        tile.

                        The little map is the word you have hurt most.

                        **Take the mouse.** Cover the cat. Cover the spares instead. How much can you take?""".md
                }
            }
            control("scribble", "columns of spares", 5.0)
            control("scribble", "brush", 14.0)
            cue("One column of spares") { control("scribble", "columns of spares", 1.0) }
            cue("A thick brush") {
                control("scribble", "columns of spares", 5.0)
                control("scribble", "brush", 30.0)
            }
            markdownNote(
                "Give somebody the mouse. Watch the orange number come up to the blue one. The first words go at the brush's edges, as pepper; then all of it goes. Wipe It Clean is in the box. Next leaves one column of spares, so 15, and one stroke across half the picture is too much. A solid block is the kindest scribble; stripes one tile apart are the cruellest. [[back]] [[next]]",
            )
        }
        step("The edge", id = "cliff") {
            audience {
                figureBeside("cliff", "cliff") {
                    +"""
                        ## There is no nearly

                        Seventy-five tiles gone, out of 255. Seventy-five spares. **Perfect.**

                        One more.

                        And if nobody says which tiles are wrong, 37 is the most it can find.""".md
                }
            }
            control("cliff", "nobody says which", false)
            control("cliff", "tiles gone", 75.0)
            cue("One more") { control("cliff", "tiles gone", 76.0) }
            cue("37 tiles, and nobody says which") {
                control("cliff", "tiles gone", 37.0)
                control("cliff", "nobody says which", true)
            }
            cue("And one more") { control("cliff", "tiles gone", 38.0) }
            markdownNote(
                "Wait before you press next. Count it down if you like. Then the same again with noise in place of holes: nothing tells it which tiles are noise, and it finds all 37. And one more. About one word in seven still mends at 38: noise is right by luck once in 256, so those words have only 37 mistakes. [[back]] [[next]]",
            )
        }
        step("On every wall", id = "qr") {
            audience {
                figureBeside("qr", "code") {
                    +"""
                        ## On every wall

                        You have pointed a phone at one of these. The same arithmetic is in it, with the same 256 numbers.

                        Nearly two thirds of this one is spare. The cat is simply **damage**, and it still says where to
                        go.

                        Try it. Then draw on it until your phone gives up.""".md
                }
            }
            markdownNote(
                "Get phones out. Each colour is one byte. The bars count the wrong bytes in each block. A stroke through a corner square or along a dotted line stops a phone sooner than the bars say, because the phone needs those to find the squares at all. [[back]] [[next]]",
            )
        }
    }

    step("Where it came from", id = "end") {
        audience {
            +"""
                ## Where it came from

                Irving Reed and Gustave Solomon worked at Lincoln Laboratory. *Polynomial Codes over Certain Finite Fields* is five
                pages long, from June 1960. Their way of mending was to try every set of points and let them **vote**.

                Évariste Galois, whose name these fields carry, was twenty when he died.

                Read: *Learn You Galois Fields for Great Good*, at **xorvoid.com**, which set this talk off. It builds all of
                this from nothing.

                What would you scratch, if you knew it would come back?""".md
            p(classes = "muted") {
                +"Photograph: Young tabby cat keeping watch, W.carter, Wikimedia Commons, CC0. Words and figures made in Field."
            }
        }
        markdownNote("The end. The page of the same name has the code of every figure. [[back]] [[finish]]")
    }
}.present()

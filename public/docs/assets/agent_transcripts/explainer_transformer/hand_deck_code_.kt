import kotlinx.html.*

// The slides start and stop their figures themselves, so quiet any that are already playing.
val figures = ["copy", "look_back", "compare", "count", "answers", "erase", "add"]
thisBox.inside.boxes.values.filter { it.name in figures }.forEach { Server.stop(it) }

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "A language model built by hand") {
    step("A language model built by hand", id = "opening") {
        audience {
            +"""
                # A language model built by hand

                A language model is a very long list of numbers. Normally nobody chooses them: a computer
                nudges them, billions of times, until the model is good at guessing the next word.

                In 2026 a group of AI agents were asked to write the numbers **themselves**, with a reason for each. It
                worked.

                This talk takes four of their tricks and rebuilds each one small enough to see
                whole. Nothing here was trained.""".md
            p(classes = "muted") {
                +"After “A Language Model Built by Hand” by Geby Jaff, Vals AI. Words and figures made in Field."
            }
        }
        markdownNote(
            "The full thing has 3.6 million numbers that are not zero, and it is not as good as a trained model. That is not the point. The point is that somebody can say what each number is for. [[next]]",
        )
    }

    section("Guessing the next letter") {
        step("The price of a letter", id = "bits") {
            audience {
                figureBeside("copy") {
                    +"""
                        ## The price of a letter

                        After every letter the model gives each possible next letter a chance. Then we look at what
                        came.

                        If the true letter had a chance of ½ it costs **1 bit**. A chance of ¼ costs 2 bits, ⅛ costs 3. A good
                        model is seldom surprised, so it pays little.

                        This one knows a single thing: which letters are common. *z* is always dear.""".md
                }
            }
            control("copy", "bet", 0.0)
            control("copy", "must match", 2.0)
            markdownNote(
                "The bars hang down from each letter: longer is worse. Ask which letters are cheap, and why the space is cheapest of all. *ozravell* is not a word, and it costs about 41 bits both times. Would it surprise you as much the second time? [[back]] [[next]]",
            )
        }
        step("The head that copies", id = "copy") {
            audience {
                figureBeside("copy") {
                    +"""
                        ## The head that copies

                        *Ozravell* is a surprise once.

                        The second time, the model finds the place where the last two letters stood before, and
                        **bets** on the letter that followed them there. The threads show where it looked.

                        No dictionary has this word in it. The model learned it by reading the line.

                        Type your own.""".md
                }
            }
            control("copy", "bet", 0.0)
            control("copy", "must match", 2.0)
            cue("Let it bet") { control("copy", "bet", 10.0, glideMs = 3000) }
            cue("One letter is enough") { control("copy", "must match", 1.0) }
            cue("Three letters") { control("copy", "must match", 3.0) }
            markdownNote(
                "Next raises the bet, and the bars under the second name shrink to nothing. Then two ways to be wrong: with one letter it bets all the time and mostly loses, and red threads cost it dearly. With three it is careful and starts late. Then let somebody type a name twice. [[back]] [[next]]",
            )
        }
    }

    section("How it is built") {
        step("A stream and two kinds of part", id = "parts") {
            audience {
                +"""
                    ## A stream and two kinds of part

                    Every letter has a row of numbers of its own, the **stream**. It starts with which letter this is, and where.

                    A **head** lets letters look at earlier letters. Each one asks a question, each earlier one holds up a key, and
                    the better they fit the higher the score. **Softmax** turns the scores into shares that add up to one:
                    one point more is 2.7 times the share. Then what those letters have to say is mixed in those shares.

                    A **neuron** adds up some numbers, and stays silent if the sum is below zero.

                    Whatever a part says is **added** to the stream. Nothing is ever taken out. (We'll come back to that.)""".md
            }
            markdownNote(
                "This is a real transformer with the usual names: embeddings, queries, keys, values, softmax, a residual stream, an unembedding. The box called transformer is the whole program, about a hundred lines. [[back]] [[next]]",
            )
        }
        step("The letter before", id = "look-back") {
            audience {
                figureBeside("look_back") {
                    +"""
                        ## The letter before

                        How does a head find *the letter before this one*? It can only multiply and add.

                        Give each letter its place and the **square** of its place. From those two numbers a head can
                        make a score that is a hill, with its top exactly one letter back.

                        If the hill is too flat, the neighbours get a share as well and the letters blur.""".md
                }
            }
            control("look_back", "letters back", 1.0)
            control("look_back", "how sharp", 1.0)
            cue("Sharper") { control("look_back", "how sharp", 20.0, glideMs = 4000) }
            cue("Far too flat") { control("look_back", "how sharp", 0.05, glideMs = 4000) }
            markdownNote(
                "Drag along the line to choose who asks. A score of −(j − place)² would do it, but j and place belong to different letters. Multiply it out: 2·place·j − j², and a part with no j in it, which softmax ignores. So the asker brings 2·place and the letter brings j and j². We use this hill three times today. [[back]] [[next]]",
            )
        }
        step("Three letters at once", id = "compare") {
            audience {
                figureBeside("compare") {
                    +"""
                        ## Three letters at once

                        Three such heads write down the letters one, two and three back. Now the stream holds the
                        line four times, each time slid along by one.

                        A second head compares. *My letter and the two before me* against *the three before you*. Where all three
                        agree, **the letter you are is the letter I need**.

                        And if nothing fits? The start of the page always offers 5½ points. It wins, and says nothing.""".md
                }
            }
            control("compare", "how sharp", 20.0)
            markdownNote(
                "Blue: what the asking letter holds. Green: where it fits. Gold: the bet. Point out the gold bar at the left; that is how the head stays silent, and trained models do the same. Drag to other letters. [[back]] [[next]]",
            )
        }
    }

    section("Counting") {
        step("The head that counts", id = "count") {
            audience {
                figureBeside("count") {
                    +"""
                        ## The head that counts

                        How would a model know how long the line is?

                        This head asks nothing in particular, so everything gets the same share. The more letters there
                        are, the less is left for the **start of the page**.

                        With 24 letters it is one part in 25. That slice is a counter.""".md
                }
            }
            control("count", "extra pull", 0.0)
            cue("Pull a little harder") { control("count", "extra pull", 0.69, glideMs = 2500) }
            markdownNote(
                "One ring for each letter, from the middle outwards, each cut into equal slices. Type: a ring at a time. Next gives the start a score of 0.69 instead of 0. That doubles its weight, so the head thinks there are half as many letters. One number, and it miscounts. [[back]] [[next]]",
            )
        }
        step("From a slice to a number", id = "answers") {
            audience {
                figureBeside("answers") {
                    +"""
                        ## From a slice to a number

                        1/25 has to become “24”, and the model may only multiply and add.

                        So each possible answer gets a straight line, and the **highest line wins**. The lines are laid so
                        that together they wrap a curve, and each one is on top just where its own answer is
                        right.

                        It is the hill again, seen from the side.""".md
                }
            }
            markdownNote(
                "Drag the gold line. Every line is two numbers in the last matrix. This is string art, and it is also how a model reads any quantity out of its stream. [[back]] [[next]]",
            )
        }
    }

    section("Forgetting") {
        step("Rubbing out", id = "erase") {
            audience {
                figureBeside("erase") {
                    +"""
                        ## Rubbing out

                        The parts can only add. So how do you clear a cell when you don't know what is in it?

                        A computer keeps 24 binary digits of a number. Add something **huge** and those 24 are all needed
                        at the top. The small digits have nowhere to go.

                        Take the huge number away again. What is left is **nothing**.

                        It is a rounding error, used as an eraser.""".md
                }
            }
            control("erase", "number", 37.625)
            control("erase", "power of two", 12.0)
            cue("Two to the 26") { control("erase", "power of two", 26.0, glideMs = 2500) }
            cue("Two to the 124") { control("erase", "power of two", 124.0, glideMs = 3000) }
            markdownNote(
                "At 2^12 everything still fits. At 2^26 the last places fall off and 37.625 comes back as 40. At 2^124 it all goes. Try 127 by hand; at 128 the number is infinite, and the cell is ruined for good. [[back]] [[next]]",
            )
        }
    }

    section("Adding") {
        step("Three dials", id = "add") {
            audience {
                figureBeside("add") {
                    +"""
                        ## Three dials

                        Adding on paper you have to carry, one column after another. These dials don't.

                        Each keeps only a **remainder**: after dividing by 7, by 11, by 13. Turn it by the first number, then
                        by the second.

                        Each dial lights the answers it could mean. There are 1001 seats, and **only one is lit three
                        times**.""".md
                }
            }
            control("add", "first number", 347.0)
            control("add", "second number", 486.0)
            control("add", "dial of 13", true)
            control("add", "take off full turns", true)
            cue("Another sum") { control("add", "second number", 120.0, glideMs = 4000) }
            cue("Lose a dial") { control("add", "dial of 13", false) }
            markdownNote(
                "7 × 11 × 13 is 1001, and no number under 1001 has the same three remainders as another. Lose the dial of 13 and a whole spoke fits: 13 answers, 77 apart, each with a chance of one in thirteen. The big model uses sixteen dials, with primes from 59 to 131. [[back]] [[next]]",
            )
        }
    }

    step("Change a number", id = "end") {
        audience {
            +"""
                ## Change a number

                Open the box called *circuits*. Every number in all four is there, with its reason beside it. Change one, and
                run the box.

                Then ask the same of a trained model. The copying head was **found** in those before anybody wrote one
                by hand, and so were dials. Most of what is in there, nobody can explain yet.

                Further reading: Geby Jaff, *A Language Model Built by Hand*, vals.ai/research/hand-built-language-model. Olsson and others, *In-context Learning
                and Induction Heads*, 2022. Nanda and others, *Progress Measures for Grokking via Mechanistic Interpretability*, 2023.

                Field's documentation has a page with the code of every figure.""".md
            p(classes = "muted") {
                +"Words and figures made in Field."
            }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()

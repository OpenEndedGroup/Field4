import kotlinx.html.*

presentation(title = "A sentence is one number") {
    step("A sentence is one number", id = "opening") {
        audience {
            +"""
                # A sentence is one number

                Everything you could ever write is already on the line between 0 and 1. *call me ishmael* is at
                0.07878622392. The rest of the book is there too. It only takes more digits.

                This talk finds the number for a sentence, finds the sentence for a number, and then lets you **fly** to
                the one you want. That last part is Dasher, a way of writing without a keyboard, by David Ward
                and David MacKay.

                Every figure is live. Type in it, steer it, break it.""".md
            p(classes = "muted") {
                +"Dasher: Ward, Blackwell and MacKay, UIST 2000. Words and figures made in Field."
            }
        }
        markdownNote(
            "Ask somebody for a short sentence before you start. You will type it on the next slide and steer to it later. [[next]]",
        )
    }

    section("One number") {
        step("Closing in", id = "interval") {
            audience {
                figureBeside("interval") {
                    +"""
                        ## Closing in

                        Cut the line from 0 to 1 into a piece for every letter. A likely letter gets a long piece.

                        Take the piece for your first letter, and cut *that* up the same way for the second. And
                        so on.

                        Every letter leaves a shorter stretch of line. Any number in the last stretch says the
                        whole sentence.""".md
                }
            }
            markdownNote(
                "It types by itself until somebody types in the box. Type the sentence you were given. Then try the same length of nonsense, and look at how many digits it takes. The letters in each strip are in alphabetical order; the lengths come from having read Moby-Dick. [[back]] [[next]]",
            )
        }
        step("Digits are surprise", id = "price") {
            audience {
                figureBeside("price") {
                    +"""
                        ## Digits are surprise

                        A letter that had half of the line halves the stretch. That is one more binary digit, one
                        **bit**. A letter that had a thousandth costs ten.

                        Add up those prices and you know how long the number will be, to within two bits, for a
                        word or for a book.

                        The line climbs slowly through *whale*. It climbs fast through *quizzical zebra*.""".md
                }
            }
            markdownNote(
                "Two lines, almost on top of each other: the sum of the surprises, and the digits really needed. Type something no whaler would say. The page The Machine Beneath the Chat is about where such prices come from. [[back]] [[next]]",
            )
        }
        step("The end of a whale", id = "whole-book") {
            audience {
                figureBeside("whole_book", "bits") {
                    +"""
                        ## Twenty thousand letters

                        Here the last pages of *Moby-Dick* are packed into one number, and unpacked again.

                        The older way, Huffman's, gives each letter its own little string of bits, and never less than one.
                        With one number, a letter can cost a **tenth** of a bit.

                        So a better guesser is worth something. Each bar looks one letter further back before it
                        guesses.""".md
                }
            }
            markdownNote(
                "The box has read the book except for these pages. Two bits a letter is a quarter of what a plain text file takes. The number has forty thousand binary digits, and it is less than two bits longer than it has to be. [[back]] [[next]]",
            )
        }
    }

    section("The other way round") {
        step("Any number says something", id = "any-number") {
            audience {
                figureBeside("any_number") {
                    +"""
                        ## Any number says something

                        Put your finger on the line anywhere. There is a text there.

                        These are the digits of **pi**, read as writing. It has never been to sea, but it sounds
                        as if it has, because the long pieces of the line belong to things a whaler might say.

                        MacKay's picture of it is a pin stuck in the line at random: likely texts get hit most.""".md
                }
            }
            markdownNote(
                "Press another number a few times and read them aloud. Type in a birthday. Most digits give you likely words, because likely words are where most of the line is. [[back]] [[next]]",
            )
        }
        step("It writes what it has read", id = "reading") {
            audience {
                +"## It writes what it has read".md
                figure("library", height = 310)
                figure("any_number", height = 360)
                +"The same number, another book. Try the code of this document, or paste in your own words.".md
            }
            markdownNote(
                "Press Box Code: pi now says something in Kotlin. For My Writing, paste a page of your own; the box has a line in it to start with, so it knows very little. Press Moby-Dick again before you go on. [[back]] [[next]]",
            )
        }
        step("Steer", id = "dasher") {
            audience {
                figureBeside("dasher") {
                    +"""
                        ## So steer

                        If every text has a place on the line, writing is only going there.

                        **Hold the button and point** at the letter you want. The nearer the right edge, the faster you
                        fly. What is likely next has already opened out for you.

                        Missed it? Point to the left and it comes back out, letter by letter.""".md
                }
            }
            control("dasher", "speed", 1.0)
            cue("Faster") { control("dasher", "speed", 2.0, glideMs = 1500) }
            markdownNote(
                "Until somebody presses, it flies by itself. Give the mouse to the person whose sentence it was. Do not look for the letter: look where it should be in the alphabet, a at the top, and point there. Next doubles the speed. [[back]] [[next]]",
            )
        }
        step("A thing to make with", id = "poster") {
            audience {
                +"## What you steer to is a value".md
                figure("poster", height = 250)
                figure("dasher", height = 440)
                +"Another box sets the text in type. The harder a letter was to guess, the bigger it is.".md
            }
            control("dasher", "speed", 1.0)
            markdownNote(
                "Steer, and the line above it grows. That other box has the text as an ordinary string, and asks the same model what each letter cost. [[back]] [[next]]",
            )
        }
    }

    section("Not only letters") {
        step("A tune", id = "tunes") {
            audience {
                figureBeside("tunes") {
                    +"""
                        ## A tune is a place too

                        Nothing in this knows about letters. It needs a list of things that can come next, and
                        a guess.

                        Here the list is **notes**, high ones at the top, and the guesses come from nine
                        old songs. The pale bars are where the tune is likely to go.

                        Set off into *Ode to Joy* and leave it half way for another song.""".md
                }
            }
            control("tunes", "sound", false)
            cue("Sound on") { control("tunes", "sound", true) }
            markdownNote(
                "Silent at first. Next turns the sound on: each note sounds as you pass it. Play it plays back what is written. Songs meet where they have a few notes in common, and there you can change trains. [[back]] [[next]]",
            )
        }
        step("A drawing", id = "pen") {
            audience {
                figureBeside("pen", figureOnLeft = true) {
                    +"""
                        ## A drawing is a place

                        The pen always moves on. You choose how it **turns**: up for left, down for right.

                        It has seen circles, waves, stars, clouds and petals. The blue lines are everything it thinks
                        you might do next, darkest where it is most sure.

                        Go with it and it draws the thing for you. Lean against it and it has to think
                        again.""".md
                }
            }
            markdownNote(
                "Let it draw for a while first. Then take over in the middle of a loop and turn the wrong way: the fan of blue lines opens. The habits are ten short lists of angles in the box; a new one is a line of code. [[back]] [[next]]",
            )
        }
    }

    step("Where it came from", id = "end") {
        audience {
            +"""
                ## Where it came from

                David MacKay made the first Dasher in 1997. David Ward turned it into a working system for his PhD. It
                is free software, and people who cannot use a keyboard write with it by mouse, by touch or with their
                eyes.

                In the first trial, ten people wrote to dictation from *Emma* for six half hours each. The fastest writer of
                all was one of the authors, at **34 words a minute**.

                Read: Ward, Blackwell and MacKay, *Dasher: a data entry interface using continuous gestures and language
                models*, 2000. MacKay, *Information Theory, Inference, and Learning Algorithms*, chapter 6. Both are free
                on **inference.org.uk**.

                Watch: 3Blue1Brown on arithmetic coding, which set this page off.

                What else could be laid out on that line, if you had a guess for what comes next?""".md
            p(classes = "muted") { +"Dasher is by David Ward and David MacKay. Words and figures made in Field." }
        }
        markdownNote("The end. The page of the same name has the code of every figure. [[back]] [[finish]]")
    }
}.present()

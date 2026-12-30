# Dasher and "A sentence is one number"

Page: `public/docs/explainer_dasher.md`. Boxes and talk: `dev_docs/agents/transcripts/explainer_dasher.yaml`. Library:
`src/jvmMain/kotlin/afield/math/coding/` (`SymbolModel`, `ContextModel`, `ArithmeticCoding`, `HuffmanCode`) and
`src/jvmMain/kotlin/afield/ui/output/Dasher.kt` with its page `src/commonMain/resources/dasher_view.html`. Tests:
`ArithmeticCodingTest`, `ContextModelTest` (`jvmFastTest`).

## Shares are whole numbers

A `SymbolModel` returns whole-number shares that add up to 65,536. The coder, the picture of the interval and the boxes in Dasher all cut the line
from the same shares, so they agree exactly. `encode` keeps 32-bit registers and renormalises, holding back the bits it cannot
settle yet (the method of Witten, Neal and Cleary, 1987, and of chapter 6 of MacKay's book). `interval` does the same sum in whole
numbers of any length and is only for sentences.

A model must be a pure function of the past. `ContextModel` therefore keeps no state between questions: what it has learned from
the message so far is found by scanning the last 4,096 symbols of it. Going back in Dasher un-learns, with nothing to undo.

## The letter model

`ContextModel` is PPM, method D, with exclusion, up to five letters back. Contexts are a sorted array of packed 7-bit
symbols, so there are at most 127 symbols and eight letters of context, and a question is a few binary searches. The paper's own model is a relative of it
(PPM5D+). On the last 20,000 letters of *Moby-Dick*, after reading the rest:

| | bits a letter |
| --- | --- |
| Huffman | 4.35 |
| 0 letters back | 4.3 |
| 1 | 3.4 |
| 2 | 2.8 |
| 3 | 2.3 |
| 4 | 2.1 |
| 5 | 2.06 |

The coded text is 41,184 bits and the sum of the surprises 41,182.6. Of the last 3,000 letters, 441 cost less than a tenth of a bit and 1,309 less than one.

## The flight

The browser draws and flies by itself, at the display's own rate, and asks the box for what is inside a box while it is still a few pixels high.
Letters are fetched ahead of need, so a slow answer is a box without letters in the distance. It never flies into one that has not been filled.

- The place under the pointer reaches the upright line in 1 / `speed` seconds. The flight is one continuous zoom about a fixed point, not a series of steps.
- When one box fills the view the coordinates are taken from that box, so the numbers stay small however long the text is. Going out does the reverse.
- The total zoom, in doublings, is the price of the text in bits. Each symbol's share is raised by 0.002 first, as in the paper, so Dasher's bits are a
  little more than the model's.
- A panel that is folded away, or on a page that shows another box, neither draws nor speaks.

## Measured

2026-12-30, on a MacBook Pro in Field's Electron app, with several other builds running all night. The hand was a script sending real mouse events
to the browser, looking at the screen thirty times a second.

| Written by steering | bits | seconds |
| --- | --- | --- |
| `call me ishmael.` (speed 0.8) | 37.1 | 29 |
| `i think the sea is a kind of machine.` | 79.1 | 55 |
| `we like to draw with boxes` | 69.9 | 37 |
| `thank you, david mackay.` | 87.6 | 39 |
| `the whale is one number` | 35.7 | 26 |
| `it is a kind of flying` | 48.3 | 37 |
| `call me a cab` | 38.1 | 9 |

Every one came out letter for letter. Five were then flown back out of, letter by letter, to nothing or to the word asked for. How long a sentence takes depends mostly on how often the script sees the screen. The first notes of *Twinkle, Twinkle* and a hexagon were
steered the same way.

The page needs about 1 ms of work a frame for some 190 boxes. When the graphics processor was free it drew 118 to 120 frames a second with no gap over 28 ms. While
the smoke suite was using it, the rate fell to between 15 and 90, with gaps up to 450 ms, and the profile showed the page idle and waiting.
Later, with only compiles running, it wrote `call me a cab` at 93 frames a second and came back out of it at 85.

## A guesser that takes its time

`Dasher.model` can be changed while somebody is writing. The boxes ahead are cut again, and the view stays where it is in the last letter written, so nothing
jumps. `dasher_whisper` uses that: at every space it asks Ollama (`llama3.2:3b`, about 0.2 s once loaded) for its twenty likeliest next tokens, and leans the letters towards
them. The words are kept by the text they followed, so the model is still a function of the past.

`the capital of italy is rome and it is hot`, steered by the same script, took 68 bits and 35 seconds. To the *Moby-Dick* model alone it is 114 bits.
A word that is several tokens long is only whispered as far as its first one; the letters carry on from there.

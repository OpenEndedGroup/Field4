// Four circuits, written by hand. None of these numbers was trained: each has a reason, given beside it.
object Circuits {
    // Reads letters. Token 0 stands for the start of the page, and is never predicted.
    // The rest are in the order a typesetter would keep them, commonest first.
    const val LETTERS = "^ etaoinshrdlcumwfgypbvk.,'-jxqz"

    fun letters(text: String) = [0] + text.lowercase().map { max(1, LETTERS.indexOf(it)) }

    // 1. Copy. Find where these last few letters stood before, and bet on the letter that came next.
    fun copying(bet: Double = 10.0, need: Int = 2, sharp: Double = 20.0): Transformer {
        val one = Lane(0)
        val start = Lane(1)
        val place = Lane(2)
        val square = Lane(3)
        val letter = Lane(4, LETTERS.length)
        val back = 3 { Lane(4 + LETTERS.length * (it + 1), LETTERS.length) }
        val guess = Lane(4 + LETTERS.length * 4, LETTERS.length)

        // Three heads, each looking a fixed number of letters back. The score is a parabola over the
        // line, 2(place − k)·place' − place'², and its top is at the letter k back.
        fun lookBack(k: Int) = Head(
            query = Weights([Wire(place.at, 0, 2f), Wire(one.at, 0, -2f * k), Wire(one.at, 1, -1f)]),
            key = Weights([Wire(place.at, 0, sharp.toFloat()), Wire(square.at, 1, sharp.toFloat())]),
            value = Weights(letter.into(back[k - 1], 1)),
        )

        /*
        One head that compares. "My letter, and the two before it" meets "the three letters before me".
        The nearest letter counts for 4, the next for 2, the third for 1; the start of the page offers a fixed
        score, so that a poor match loses to it and the head says nothing.
        */
        val asked = 3 { Lane(it * LETTERS.length, LETTERS.length) }
        val anything = Lane(3 * LETTERS.length)
        val enough = [3.5, 5.5, 6.5][need - 1]
        val compare = Head(
            query = Weights(
                letter.into(asked[0], 4) +
                    back[0].into(asked[1], 2) +
                    back[1].into(asked[2], 1) +
                    one.into(anything, enough),
            ),
            key = Weights(
                back[0].into(asked[0], 20) +
                    back[1].into(asked[1], 20) +
                    back[2].into(asked[2], 20) +
                    start.into(anything, 20),
            ),
            value = Weights(letter.into(guess, 1, skip = 1)),
        )
        return Transformer(
            width = guess.at + guess.width,
            tokens = Weights(
                LETTERS.indices.map { Wire(it, letter[it], 1f) } +
                    LETTERS.indices.map { Wire(it, one.at, 1f) } +
                    Wire(0, start.at, 1f),
            ),
            places =
                Weights((1..99).flatMap { [Wire(it, place.at, it.toFloat()), Wire(it, square.at, it.toFloat() * it)] }),
            layers = [[lookBack(1), lookBack(2), lookBack(3)], [compare]],
            // Before any bet, each letter down the typesetter's order is likelier than the next by a fifth of a bit.
            unembed = Weights(
                guess.into(Lane(0, guess.width), bet) +
                    LETTERS.indices.map { Wire(one.at, it, if (it == 0) -60f else -0.2f * it * ln(2f)) },
            ),
        )
    }

    // 2. Count. Share your attention equally with everything so far, and see how much the start of the page got.
    fun counting(pull: Double = 0.0, longest: Int = 64): Transformer {
        val one = Lane(0)
        val start = Lane(1)
        val share = Lane(2)
        val even = Head(
            query = Weights(one.into(Lane(0), 1)),
            key = Weights(start.into(Lane(0), pull)),
            value = Weights(start.into(share, 1)),
        )
        return Transformer(
            width = 3,
            tokens = Weights(LETTERS.indices.map { Wire(it, one.at, 1f) } + Wire(0, start.at, 1f)),
            places = Weights([]),
            layers = [[even]],
            // One straight line for each answer. With m tokens the share is 1/m, and line m is then the highest.
            unembed = Weights(
                (1..longest + 1).flatMap { m ->
                    [Wire(one.at, m - 1, 12f * m * m), Wire(share.at, m - 1, -8f * m * m * m)]
                },
            ),
        )
    }

    // 3. Erase. Add something huge and take it away again; a Float cannot hold both, and the small one is lost.
    fun erasing(held: Float, power: Int, next: Float = 0f): Transformer {
        val one = Lane(0)
        val cell = Lane(1)
        fun add(x: Float) = Neurons(reads = Weights(one.into(Lane(0), 1)), writes = Weights([Wire(0, cell.at, x)]))
        val huge = 2.0.pow(power).toFloat()
        return Transformer(
            width = 2,
            tokens = Weights([Wire(0, one.at, 1f), Wire(0, cell.at, held)]),
            places = Weights([]),
            layers = [[add(huge)], [add(-huge)], [add(next)]],
            unembed = Weights([Wire(cell.at, 0, 1f)]),
        )
    }

    // 4. Add. Keep each number as its remainders, add those, and let every possible answer say how well it fits.
    const val PLUS = 1001
    const val EQUALS = 1002

    fun adding(dials: List<Int> = [7, 11, 13], wrap: Boolean = true): Transformer {
        val one = Lane(0)
        val number = Lane(1)
        val held = Lane(2, dials.size)
        val sum = Lane(2 + dials.size, dials.size)

        // Half of the attention goes to each number, so twice what it brings back is the sum.
        val gather = Head(
            query = Weights(one.into(Lane(0), 1)),
            key = Weights(number.into(Lane(0), 40)),
            value = Weights(held.into(sum, 2)),
        )
        // Two neurons to a dial. Together they fire 1 when the sum has gone past the top, and take one turn off.
        val turn = Neurons(
            reads = Weights(
                dials.flatMapIndexed { d, p ->
                    val below = sum.wire(d, 2 * d, 1) + one.wire(0, 2 * d, 1 - p)
                    below + sum.wire(d, 2 * d + 1, 1) + one.wire(0, 2 * d + 1, -p)
                },
            ),
            writes = Weights(
                dials.flatMapIndexed { d, p ->
                    Lane(2 * d, 2).let { it.wire(0, sum[d], -p) + it.wire(1, sum[d], p) }
                },
            ),
        )
        return Transformer(
            width = sum.at + dials.size,
            tokens = Weights(
                (0..EQUALS).map { Wire(it, one.at, 1f) } +
                    (0..1000).flatMap { n ->
                        dials.mapIndexed { d, p -> Wire(n, held[d], (n % p).toFloat()) } + Wire(n, number.at, 1f)
                    },
            ),
            places = Weights([]),
            layers = if (wrap) [[gather], [turn]] else [[gather]],
            // The parabola again: 2·r·sum − r² is highest where the answer's remainder r is the sum's.
            unembed = Weights(
                (0..1000).flatMap { n ->
                    dials.flatMapIndexed { d, p ->
                        (n % p).let { r -> sum.wire(d, n, 24 * r) + one.wire(0, n, -12 * r * r) }
                    }
                },
            ),
        )
    }
}

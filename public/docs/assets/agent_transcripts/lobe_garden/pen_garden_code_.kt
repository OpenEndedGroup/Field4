import afield.geometry.path.*

propUpDown<Map<String, CurveLobes>>(gardens)
propUpDown<Plant>(plant)
propUpDown<PatchMap>(patchMap)
propUpDown<ProfilePlot>(profilePlot)

val books = gardens
val drawMap = patchMap
val drawProfile = profilePlot
val grow = plant
// Click a label above the drawing to set its value, left to right.
var pairs = 11
var sweep = 0.27
var spread = 0.92

fun show(book: CurveLobes, leaf: CurveLobe?, at: Double = leaf?.widest?.t ?: 0.5) {
    val page = mutableListOf<FLine>()
    books.entries.forEachIndexed { i, (name, b) ->
        page += Paper.tab(20 + i * 96.0, 18.0, 90.0, name, b == book) { openBook(b) }
    }
    if (leaf == null) {
        page += Paper.tab(20.0, 80.0, 300.0, "No patches between cuts")
    } else {
        book.levels.forEachIndexed { i, level ->
            val biggest = level.maxByOrNull { it.maxThickness }
            if (biggest != null)
                page +=
                    Paper.tab(20 + 44.0 * i, 60.0, 40.0, "$i", i == leaf.depth) {
                        show(book, biggest)
                    }
        }
        page += drawMap(book, leaf) { show(book, it) }
        page += drawProfile(leaf, at) { show(book, leaf, it) }

        fun dial(x: Double, label: String, set: (Double) -> Unit) {
            page +=
                Paper.tab(x, 54.0, 125.0, label).apply {
                    hoverColor = vec(0.22, 0.39, 0.45, 1)
                    onClick = { hit ->
                        set(((hit.position.x - x) / 125).coerceIn(0.0, 1.0))
                        show(book, leaf, at)
                    }
                }
        }
        dial(605.0, "pairs $pairs") { pairs = 1 + (24 * it).toInt() }
        dial(735.0, "sweep ${sweep.f2}") { sweep = it }
        dial(865.0, "spread ${spread.f2}") { spread = it }

        val section = leaf.section(at)
        val bar = fline {
            moveTo(section.coarse)
            lineTo(section.fine)
            color = vec(1, 1, 1, 1)
        }
        val outline = leaf.outline()
        outline.color = vec(0.56, 0.8, 0.9, 1)
        val zoom = Paper.fit(leaf.profile.flatMap { listOf(it.coarse, it.fine) }, 605.0, 88.0, 385.0, 214.0)
        val drawing = grow(leaf, pairs, sweep, spread) + outline + leaf.axis() + bar
        page += drawing.map { it.transform(zoom) }

        page +=
            Paper.tab(
                605.0,
                18.0,
                385.0,
                "Lobe ${leaf.id}    area ${leaf.signedArea.f2}    width ${section.thickness.f2}",
            )
        leaf.parent?.let { parent ->
            page += Paper.tab(20.0, 476.0, 95.0, "↑ ${parent.id}") { show(book, parent) }
        }
        leaf.children.forEachIndexed { i, child ->
            page += Paper.tab(126 + i % 12 * 70.0, 476 + i / 12 * 32.0, 65.0, "↓ ${child.id}") { show(book, child) }
        }
    }
    lines(page, w = 1020.0, h = 580.0, sizePanel = true)
}

fun openBook(book: CurveLobes) {
    val level = book.levels.getOrNull(1).orEmpty()
    show(book, (level.ifEmpty { book.all }).maxByOrNull { it.maxThickness })
}
openBook(books.values.first())

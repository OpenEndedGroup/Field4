package afield.tools.docs

import java.io.File

/**
 * Reads a program out of a named fence on a docs page, so a test exercises the text the reader sees
 * instead of a copy of it.
 *
 * A test that holds its own copy of a page's program can drift from the page without anyone
 * noticing: the test stays green on the old text while the page shows the new one. Reading the fence
 * makes the page the only source. Fences are found by their `name="..."` attribute, which the docs
 * runner already requires to be unique on a page; the body is taken as written, with the runner's
 * `:::` marker lines dropped and, in a diff fence, the `:::before` side left out: what remains is
 * the code the box runs.
 */
object DocsFences {

    private val docsRoot = File("public/docs")

    /** The body of the fence called [name] on [page] (a path under `public/docs`), marker lines and any `:::before` side removed. */
    fun body(page: String, name: String): String {
        val file = File(docsRoot, page)
        require(file.isFile) { "no docs page ${file.path}" }
        val lines = file.readLines()
        val open = lines.indexOfFirst { it.startsWith("```") && "name=\"$name\"" in it }
        require(open >= 0) { "${file.path} has no fence named $name" }
        val ticks = lines[open].takeWhile { it == '`' }
        val close = (open + 1 until lines.size).firstOrNull { lines[it].trim() == ticks }
            ?: error("fence $name in ${file.path} is never closed")
        // A diff fence shows a `:::before` side and an `:::after` side; the box runs the after side.
        var inBefore = false
        return lines.subList(open + 1, close).filter { line ->
            when {
                line.startsWith(":::before") -> { inBefore = true; false }
                line.startsWith(":::after") -> { inBefore = false; false }
                line.startsWith(":::") -> false
                else -> !inBefore
            }
        }.joinToString("\n")
    }

    /**
     * The [index]th triple-quoted string literal inside the fence called [name], with
     * [String.trimIndent] applied, exactly the value a box running that fence would pass on.
     */
    fun string(page: String, name: String, index: Int = 0): String {
        val literals = Regex("\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL).findAll(body(page, name)).toList()
        require(index < literals.size) { "fence $name on $page has ${literals.size} triple-quoted strings, not ${index + 1}" }
        return literals[index].groupValues[1].trimIndent()
    }
}

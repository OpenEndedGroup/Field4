@file:afield.runtime.completion.CompletionCategory("Workspace")

package afield.document.properties

import afield.data.collections.get
import afield.data.collections.invoke
import afield.data.collections.s
import afield.data.collections.times
import afield.document.context.Why
import afield.document.context.Whying
import afield.document.context.why
import afield.document.graph.minusAssign
import afield.document.graph.plusAssign
import afield.document.workspace.file
import afield.geometry.mesh.expanded
import afield.graphics.render.rangeTo
import afield.graphics.shader.callable
import afield.math.autodiff.compareTo
import afield.math.autodiff.div
import afield.math.autodiff.minus
import afield.math.autodiff.plus
import afield.math.autodiff.times
import afield.math.functions.rewrite
import afield.math.linalg.invoke
import afield.math.linalg.remAssign
import afield.math.linalg.set
import afield.math.linalg.times
import afield.math.units.div
import afield.math.units.minus
import afield.math.units.plus
import afield.math.units.times
import afield.runtime.lifecycle.Once
import afield.runtime.lifecycle.Onceing

import afield.audio.synth.*
import afield.data.collections.m
import afield.document.context.ContextResolution
import afield.document.graph.Box
import afield.document.graph.HasHierarchy
import afield.runtime.kotlin.kotlinImportStatementFor
import afield.app.diagnostics.logging.lprintln
import afield.runtime.macros.Insert
import afield.runtime.macros.MacroRegistry
import afield.runtime.macros.declaredExtensionName
import afield.runtime.macros.isOwnInheritedLine
import afield.runtime.macros.preambleSupplierTag
import kotlin.reflect.KProperty

/**
 * The `prop` / `rootProp` macro pair — the typed, inheritable box-property slot.
 *
 * [prop] and [rootProp] exist only as the declarations that make `prop<Int>(foo)` resolve; neither
 * is meant to run, and calling one throws `MacroRegistry.MacroNotExpandedException`. The real work
 * happens at expansion time in [macro_prop] and [macro_root_prop], which are handed the type
 * argument and the name, and return an `Insert` that rewrites the call site to the bare name (or
 * `root.name`) and pushes two declarations into the box's preamble: a
 * `var Box.<name> by Inheritance<T>()`, a `val Once.<name> by Onceing<T>()` and a
 * `val Why.<name> by Whying()` (so `why.<name>` explains where the value comes from). All three generated
 * lines carry the trailing empty-comment marker that makes the preamble gather copy them down into
 * child boxes, and an import for `T` is added via `kotlinImportStatementFor`. [macro_root_prop]
 * differs only in targeting `this.root`, so the accessors land on the document root rather than
 * on the calling box.
 */

/**
 * Declares a typed, inheritable property on this box: `prop<Double>(speed)` and thereafter `speed` is a
 * variable that children inherit and the property inspector can see.
 *
 * The one-liner that replaces writing the delegate out by hand. Expansion rewrites the call site to the bare
 * name and adds `var Box.speed by Inheritance<Double>()` to the box's preamble, so reading it walks up the
 * parents until some ancestor has a value and writing it shadows locally. The name is written **unquoted** —
 * it is a name, not a string.
 *
 * Assigned to at the top level of a box, the type can be left out: `prop(routes) = walks.filter { it.size >= 3 }`
 * takes the type of its value (see [inferredProp]). Boxes beneath this one see the property once this box has run.
 *
 * A **macro placeholder**: it throws `MacroRegistry.MacroNotExpandedException` if it is ever really called,
 * which is what you see if the macro registry did not get a chance to rewrite the call.
 */
fun <T> Box.prop(name: String) {
    throw MacroRegistry.MacroNotExpandedException("prop should not be callable directly, but should be expanded as a macro")
}

/**
 * [prop], but the accessors land on the **document root** rather than on this box — so every box in the
 * document shares the one slot, wherever it is read from.
 *
 * Use it for document-wide settings, where `prop` would give each subtree its own shadowable copy. The call
 * site becomes `root.name`, so it does not matter where in the graph the declaring box sits.
 *
 * A macro placeholder, and throws `MacroNotExpandedException` if actually called.
 */
fun <T> Box.rootProp(name: String) {
    throw MacroRegistry.MacroNotExpandedException("prop should not be callable directly, but should be expanded as a macro")
}

/**
 * Macro expansion for `prop<T>(name)`: rewrites the call to the bare name and pushes the delegate declarations
 * into the box's preamble.
 *
 * Emits a `var Box.<name> by Inheritance<T>()`, a `val Once.<name> by Onceing<T>()` and a `val Why.<name> by Whying()`, each carrying the
 * trailing empty-comment marker that makes the preamble gather copy it down into child boxes, plus an import
 * for `T`. Called by `MacroRegistry`, not by you.
 *
 * @throws afield.runtime.macros.MacroRegistry.MacroExpansionProblem unless given exactly two pieces — the type argument
 * and the name — which is what a malformed `prop(foo)` without a type looks like from here
 */
fun Box.macro_prop(contents: List<String>): Insert? {
    if (contents.size != 2)
        throw MacroRegistry.MacroExpansionProblem("prop should be called like prop<Int>(foo)")

    val (name, default) = propNameAndDefault(contents[1])
    return Insert(
        here = "$name", standaloneHere = "Unit",
        preamble = propTypeImports(contents[0]), preambleAfterImports = """
        var Box.${name} by Inheritance${contents[0]}(${default ?: ""}) /**/
        val Once.${name} by Onceing${contents[0]}() /**/
        val Why.${name} by Whying() /**/
    """.trimIndent()
    )
}

/**
 * Splits a `prop` macro's parenthesised argument into the property name and an optional default:
 * `(runs)` is `runs` with none, `(runs, 0)` is `runs` read as `0` while nothing up the graph has a value.
 * The default is copied into the preamble as written, so it may be any expression, commas included.
 */
internal fun propNameAndDefault(argument: String): Pair<String, String?> {
    val inner = argument.trim().removeSurrounding("(", ")")
    val comma = inner.indexOf(',')
    if (comma < 0) return inner.trim() to null
    return inner.substring(0, comma).trim() to inner.substring(comma + 1).trim().ifEmpty { null }
}

/**
 * Macro expansion for `rootProp<T>(name)` — the same declarations as [macro_prop], but the `Insert` targets
 * `this.root` and the call site becomes `root.<name>`.
 *
 * @throws afield.runtime.macros.MacroRegistry.MacroExpansionProblem unless given exactly the type argument and the name
 */
fun Box.macro_root_prop(contents: List<String>): Insert? {
    if (contents.size != 2)
        throw MacroRegistry.MacroExpansionProblem("rootProp should be called like rootProp<Int>(foo)")

    val (name, default) = propNameAndDefault(contents[1])
    return Insert(
        here = "root.$name", standaloneHere = "Unit",
        preamble = propTypeImports(contents[0]), preambleAfterImports = """
        var Box.${name} by Inheritance${contents[0]}(${default ?: ""}) /**/
        val Once.${name} by Onceing${contents[0]}() /**/
        val Why.${name} by Whying() /**/
    """.trimIndent(), target = this.root
    )
}

/**
 * The imports the preamble needs for a `prop<T>` type argument: the classpath's import for `T`, plus every
 * `import` line of this box's own code that names an identifier in `T`.
 *
 * The preamble is compiled apart from the box's code, so it does not see the box's imports. A type the
 * classpath index cannot place on its own name — a nested one, `prop<StandardRenderer.Bundle>(bundle)`
 * under `import afield.graphics.scene.fabricated.StandardRenderer` — used to fail with an unresolved reference
 * reported against the box's import line.
 */
internal fun Box.propTypeImports(typeArgument: String): String {
    val type = typeArgument.replace("<", " ").replace(">", " ").trim()
    val names = Regex("""[A-Za-z_]\w*""").findAll(type).map { it.value }.toSet()
    val own = ((getPropertyRaw("code") as? String) ?: "").lineSequence().map(String::trim).filter { line ->
        val m = PROP_IMPORT.matchEntire(line) ?: return@filter false
        val imported = m.groupValues[2].ifEmpty { m.groupValues[1].substringAfterLast('.') }
        imported in names
    }.toList()
    return (listOfNotNull(kotlinImportStatementFor(typeArgument.replace("<", "").replace(">", "").trim())) + own)
        .distinct().joinToString("\n")
}

private val PROP_IMPORT = Regex("""import\s+([\w.]+)(?:\s+as\s+(\w+))?\s*;?""")

/**
 * What `prop(name) = value`, written without a type, becomes: `var Box.name by inferredProp("name", value)`.
 *
 * Stores [value] in this box's property straight away, as the assignment would, and leaves the compiler to infer
 * `T`. After the snippet has run, Field reads that type back and writes the declarations `prop<T>(name)` would
 * have written into the box's preamble, which is how boxes beneath this one get them.
 */
fun <T> Box.inferredProp(name: String, value: T): InferredInheritance<T> {
    val delegate = InferredInheritance<T>(this, name)
    delegate.store(this, value)
    return delegate
}

/** [Inheritance] for a `prop(name) = value` whose type the compiler inferred, made by [inferredProp]. */
class InferredInheritance<T> internal constructor(internal val declaredBy: Box, internal val name: String) {
    private val inherited = Inheritance<T>()

    /** The value from this box or the nearest ancestor that has it, as [Inheritance.getValue]. */
    operator fun getValue(f: Box, property: KProperty<*>): T = inherited.getValue(f, property)

    /** Writes the value locally, as [Inheritance.setValue]. */
    operator fun setValue(f: HasHierarchy, property: KProperty<*>, v: T) = inherited.setValue(f, property, v)

    internal fun store(f: HasHierarchy, v: T) {
        f.setPropertyRaw(name, requireNotNull(v) { "prop($name) = null: a property cannot hold null" })
        PropertyDependencies.recordWrite(f, name, ContextResolution.Mechanism.INHERITANCE)
    }
}

/**
 * Writes `prop<[type]>([name])`'s declarations into [box]'s preamble, replacing any it already has for [name].
 *
 * The `Box.name` line also goes into `_preamble`, the record of what this box has already compiled: the snippet
 * that declared the property is in force here, and running the line again would hide it behind [type], which is
 * less precise when the value's class has no name outside this box.
 */
internal fun publishInferredProp(box: Box, name: String, type: String) {
    val declarations = listOf(
        "var Box.$name by Inheritance<$type>() /*from:self*/ /**/",
        "val Once.$name by Onceing<$type>() /*from:self*/ /**/",
        "val Why.$name by Whying() /*from:self*/ /**/",
    )
    fun update(property: String, replacing: List<String>) {
        val current = (box.getPropertyRaw(property) as? String).orEmpty()
        val receivers = replacing.map { declaredExtensionName(it) }
        val kept = current.lines().filter { line ->
            line.isNotBlank() && !(isOwnInheritedLine(line) && declaredExtensionName(line) in receivers)
        }
        val next = (kept + replacing).joinToString("\n")
        if (next != current) box.setPropertyRaw(property, next)
    }
    if (declarations.any { it !in (box.getPropertyRaw("preamble") as? String).orEmpty().lines() }) update("preamble", declarations)
    update("_preamble", declarations.take(1))
}

/**
 * [existing], a preamble, and [incoming], the lines a `prop`, `rootProp`, `propUp` or `propDown` call wants in it,
 * made to agree on one declaration for each property, so that editing `prop<Int>(v)` to `prop<String>(v)` replaces it.
 *
 * With a new type, the incoming declaration stands alone. With the same type, it keeps what the one already there
 * says and it does not: a default, and `Up` or `Down`. A box may write `prop<Int>(runs, 0)` and later
 * `prop<Int>(runs) = 3`, and several boxes may write one `rootProp`; if each call replaced the last one's
 * declaration outright, the preamble would change on every run.
 *
 * The replacement takes the old declaration's place, so the order of the lines settles too. Lines copied from an
 * ancestor are left alone.
 */
internal fun mergePropDeclarations(existing: List<String>, incoming: List<String>): Pair<List<String>, List<String>> {
    fun ownName(line: String) = if (isOwnInheritedLine(line)) declaredExtensionName(line) else null
    val old = existing.filter { ownName(it) != null }.groupBy { ownName(it)!! }
    val merged = incoming.map { line ->
        old[ownName(line)].orEmpty()
            // What `prop(x) = value` published says nothing that a declaration with a type should keep.
            .filter { preambleSupplierTag(it) == null }
            .fold(line, ::keepDefaultAndMode)
    }
    val replacements = merged.filter { ownName(it) != null }.associateBy { ownName(it)!! }
    val placed = HashSet<String>()
    val kept = existing.mapNotNull { line ->
        val name = ownName(line)
        val replacement = replacements[name]
        when {
            name == null || replacement == null -> line
            placed.add(name) -> replacement
            else -> null
        }
    }
    return kept to merged
}

/** The parts of a `var Box.x by Inheritance<T>(default)` or `ReactiveInheritance<T>(Reactive.UP, default)` line. */
private class PropDeclaration(val head: String, val type: String, val mode: Reactive?, val default: String?) {
    override fun toString(): String {
        val arguments = listOfNotNull(mode?.let { "Reactive.${it.name}" }, default).joinToString(", ")
        return "$head by ${if (mode == null) "Inheritance" else "ReactiveInheritance"}$type($arguments) /**/"
    }
}

private val PROP_DECLARATION = Regex("""^\s*(var\s+Box\.\w+)\s+by\s+(Reactive)?Inheritance(?=<)""")
private val REACTIVE_ARGUMENT = Regex("""^Reactive\.(\w+)\s*(?:,\s*(.*))?$""")

private fun propDeclaration(line: String): PropDeclaration? {
    val start = PROP_DECLARATION.find(line) ?: return null
    val rest = line.substring(start.range.last + 1).trimEnd().removeSuffix("/**/").trimEnd()
    var depth = 0
    val close = rest.indices.firstOrNull { i ->
        when {
            rest[i] == '<' -> depth++
            rest[i] == '>' && rest.getOrNull(i - 1) != '-' -> depth-- // not the arrow of a function type
        }
        depth == 0
    } ?: return null
    val call = rest.substring(close + 1).trim()
    if (!call.startsWith("(") || !call.endsWith(")")) return null
    val arguments = call.substring(1, call.length - 1).trim()
    val type = rest.substring(0, close + 1)
    val head = start.groupValues[1]
    if (start.groupValues[2].isEmpty()) return PropDeclaration(head, type, null, arguments.ifEmpty { null })
    val reactive = REACTIVE_ARGUMENT.find(arguments) ?: return null
    val mode = Reactive.entries.firstOrNull { it.name == reactive.groupValues[1] } ?: return null
    return PropDeclaration(head, type, mode, reactive.groupValues[2].ifEmpty { null })
}

/** [line] with the default and mode of [old], where they declare one property at one type and [line] has none. */
private fun keepDefaultAndMode(line: String, old: String): String {
    val new = propDeclaration(line) ?: return line
    val was = propDeclaration(old) ?: return line
    if (new.type.filterNot(Char::isWhitespace) != was.type.filterNot(Char::isWhitespace)) return line
    val mode = Reactive.entries.firstOrNull {
        it.up == (new.mode?.up == true || was.mode?.up == true) && it.down == (new.mode?.down == true || was.mode?.down == true)
    }
    if (mode == new.mode && (new.default != null || was.default == null)) return line
    return PropDeclaration(new.head, new.type, mode, new.default ?: was.default).toString()
}

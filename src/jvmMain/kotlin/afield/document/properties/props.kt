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

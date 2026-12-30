package afield.document.context

import afield.document.graph.Box
import afield.app.commands.actions
import afield.runtime.completion.CompletesWith
import afield.runtime.completion.ContextVariableNames
import afield.document.context.ContextResolution
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.MissingRefException
import afield.graphics.vulkan.buffers.Structure
import afield.graphics.vulkan.buffers.VertexBuffer
import afield.graphics.vulkan.buffers.bindPushConstant
import afield.graphics.vulkan.buffers.getBoundPushConstant
import afield.graphics.vulkan.buffers.getPushConstant
import afield.graphics.vulkan.buffers.setPushConstant
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.util.MapOfSequences
import afield.app.diagnostics.logging.lprintln
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import kotlin.reflect.KProperty
import kotlin.reflect.full.isSubclassOf


/**
 * The two calls that find a value somewhere up a box's parent chain: [fromContext] by type,
 * [fromContextWithNameOrNull] by name.
 *
 * Both are inline wrappers over [ContextResolution]'s walk, which does the searching. What they add
 * is the reified type argument and the lookup of the box that is asking, so outside a running box
 * there is nothing to search: [fromContext] throws unless it was given a default, and
 * [fromContextWithNameOrNull] returns the default or null.
 *
 * Neither searches the asking box's own top-level variables unless `includeLocalVariables` is set.
 * That is what keeps `val x = fromContext<X>()` resolving from a parent on every later run instead
 * of finding the answer it left behind last time.
 */

/**
 * Resolve a value of type [A] from the box context: this box first, then its ancestors,
 * breadth-first.
 *
 * Search order is
 *  1. the current box itself (if it is an [A]),
 *  2. the current box's properties,
 *  3. each ancestor generation in turn - properties, then that box's top-level (`ki`) variables.
 *
 * Note what is deliberately absent: **the current box's own top-level variables**. Including them
 * makes the canonical idiom self-pinning -
 *
 *     var foo = fromContext<Foo>()
 *
 * resolves from a parent the first time, but that leaves a `Foo`-typed variable in *this* box's
 * variable table, so every later execution finds its own previous answer. `foo` can then never
 * track the parent again, and re-pointing it by hand doesn't survive either.
 *
 * Pass [includeLocalVariables] = true to opt back in when a box genuinely wants to find a value it
 * declared itself - e.g. code running after an async boundary in the same box.
 */
inline fun <reified A> fromContext(defaultValue: A? = null, includeLocalVariables: Boolean = false): A {
    val f = Box.context.get()
    if (f == null) {
        if (defaultValue != null) return defaultValue
        // A `main`, a test or a background thread: there is no box to search, so say that, rather
        // than letting the walk fail on a null box.
        throw IllegalStateException(
            "fromContext<${A::class.java.simpleName}>() needs a running box, and this code is not running " +
                "inside one (a main, a test, another thread, or code inside start { } or a callback after an async " +
                "boundary); pass the ${A::class.java.simpleName} explicitly, or in box code look it up at the top " +
                "level before the async block (val r = fromContext<${A::class.java.simpleName}>()) and use r inside it"
        )
    }
    val found = ContextResolution.walk(
        f,
        ContextResolution.Query.byType(A::class.java) {
            if (it != null && f.isInsideInitialized() && (it is A || f.inside.documentTypes.sameDeclaration(it.javaClass, A::class.java)))
                f.inside.documentTypes.requireCurrent(it, f)
            it is A
        },
        ContextResolution.Policy.fromContext(includeLocalVariables),
        ContextResolution.Mechanism.FROM_CONTEXT,
    )
    if (found != null) return found.value as A
    if (defaultValue != null) return defaultValue as A
    throw IllegalArgumentException(missingContextMessage(f, A::class.java))
}

/**
 * The message [fromContext] throws when nothing up the parent chain of [box] holds a [type].
 *
 * It starts with the long-standing `must pass in a value for context parameter <type>` and then
 * says why, for the case that dominates in practice: a [Renderer] lookup beneath a renderer box
 * that holds no renderer. Which ancestor is the renderer box is decided by [rendererOwnerEvidence]:
 * runtime state first (the `relaunch-stopped-dependents` action a teardown left, see
 * `dev_docs/renderer_teardown_order.md`), then the box's source (a `Renderer(...)` constructor or
 * `once.renderer`, with comments and strings removed). The cause then follows the owner's runtime
 * state: an owner with live jobs is running but has not set `renderer` yet (it builds it inside
 * `start { }` or another async block), and an owner without is stopped or was never launched.
 * Relaunching the renderer box, or running that action, is the fix for the second; a child that
 * runs afterwards finds the new renderer on its own, with no change to its code.
 */
fun missingContextMessage(box: Box, type: Class<*>): String {
    val base = "must pass in a value for context parameter ${type.name}"
    if (type != Renderer::class.java) return base
    return "$base: ${missingRendererCause(box)}"
}

/**
 * Why [box] found no [Renderer] above it, as a clause: the renderer box it should be beneath and
 * whether that box is stopped or still building its renderer, or that none is above it. Shared by
 * [missingContextMessage] and the inherited-property message for `renderer`
 * (`missingInheritedPropertyMessage`), which is what a box using the inherited `renderer` sees.
 */
fun missingRendererCause(box: Box): String {
    val ancestors = LinkedHashSet<Box>()
    val queue = ArrayDeque<Box>(runCatching { box.parents.toList() }.getOrDefault(emptyList()))
    while (queue.isNotEmpty() && ancestors.size < 256) {
        val b = queue.removeFirst()
        if (b === box || !ancestors.add(b)) continue
        runCatching { b.parents.toList() }.getOrNull()?.let { queue.addAll(it) }
    }
    fun label(b: Box) = "'" + b.name.ifBlank { b.id } + "'"
    // Runtime evidence outranks source evidence: a box that a teardown marked is certainly the owner.
    val owner = ancestors.firstOrNull { rendererOwnerEvidence(it) == RendererOwnerEvidence.TEARDOWN_ACTION }
        ?: ancestors.firstOrNull { rendererOwnerEvidence(it) == RendererOwnerEvidence.SOURCE }
    if (owner != null) {
        val canRelaunch = rendererOwnerEvidence(owner) == RendererOwnerEvidence.TEARDOWN_ACTION
        val ownerRunning = !canRelaunch && runCatching { owner.jobs.any { it.isActive } }.getOrDefault(false)
        if (ownerRunning)
            return "the renderer box ${label(owner)} above ${label(box)} is running but has not set its renderer yet " +
                "(it may build it inside start { } or another async block). Build it at the top level of ${label(owner)} " +
                "with once.renderer { Renderer(...) }, or run ${label(box)} again once the renderer exists"
        return "the renderer box ${label(owner)} above ${label(box)} holds no renderer right now " +
            "(it was stopped, or has not been launched). Launch ${label(owner)} first, then run this box again" +
            (if (canRelaunch) ", or run its 'relaunch-stopped-dependents' action to start it and every box its stop stopped" else "")
    }
    val roots = ancestors.filter { it.name.isNotBlank() }
    return if (roots.isEmpty())
        "no box above ${label(box)} holds a Renderer; connect it beneath a launched renderer box"
    else
        "none of the boxes above ${label(box)} (${roots.take(6).joinToString { label(it) }}) holds a Renderer; " +
            "connect it beneath a launched renderer box"
}

/** Why [rendererOwnerEvidence] takes a box to be a renderer box, strongest first. */
enum class RendererOwnerEvidence { TEARDOWN_ACTION, SOURCE, NONE }

/**
 * Whether [box] owns a [Renderer], for [missingContextMessage]: [RendererOwnerEvidence.TEARDOWN_ACTION]
 * when a renderer teardown left its `relaunch-stopped-dependents` action on the box (runtime state,
 * and it covers renderers built through helpers), else [RendererOwnerEvidence.SOURCE] when its
 * `code` constructs one ([codeConstructsRenderer]), else [RendererOwnerEvidence.NONE].
 */
fun rendererOwnerEvidence(box: Box): RendererOwnerEvidence = when {
    runCatching { box.actions.containsKey("relaunch-stopped-dependents") }.getOrDefault(false) -> RendererOwnerEvidence.TEARDOWN_ACTION
    codeConstructsRenderer(box.getPropertyRaw("code") as? String) -> RendererOwnerEvidence.SOURCE
    else -> RendererOwnerEvidence.NONE
}

private val rendererConstructorCall = Regex("""(?<![\w$.])(?:afield\.graphics\.vulkan\.)?Renderer\s*\(""")
private val onceRenderer = Regex("""\bonce\s*\.\s*renderer\b""")

/**
 * True when Kotlin [code] constructs a Vulkan [Renderer]: a bare (or fully qualified) `Renderer(`
 * call, or the `once.renderer { }` idiom, outside comments and string literals. Unlike a substring
 * test for `Renderer(` it does not match `PathTracingRenderer(`, `StereoDiagramRenderer(`,
 * `CudaVulkan.forRenderer(`, or a `Renderer(` written in a comment or a string; the corpus count is
 * in `dev_docs/renderer_teardown_order.md`.
 */
fun codeConstructsRenderer(code: String?): Boolean {
    if (code.isNullOrEmpty() || "Renderer" !in code && "renderer" !in code) return false
    val s = stripKotlinCommentsAndStrings(code)
    return rendererConstructorCall.containsMatchIn(s) || onceRenderer.containsMatchIn(s)
}

/** [src] with `//` and block comments and string and char literals removed (literals become `""`). */
internal fun stripKotlinCommentsAndStrings(src: String): String {
    val out = StringBuilder(src.length)
    var i = 0
    val n = src.length
    while (i < n) {
        when {
            src.startsWith("//", i) -> { val j = src.indexOf('\n', i); i = if (j < 0) n else j }
            src.startsWith("/*", i) -> { val j = src.indexOf("*/", i + 2); i = if (j < 0) n else j + 2; out.append(' ') }
            src.startsWith("\"\"\"", i) -> { val j = src.indexOf("\"\"\"", i + 3); i = if (j < 0) n else j + 3; out.append("\"\"") }
            src[i] == '"' -> {
                var j = i + 1
                while (j < n && src[j] != '"' && src[j] != '\n') j += if (src[j] == '\\') 2 else 1
                i = j + 1; out.append("\"\"")
            }
            src[i] == '\'' && i + 2 < n && (src[i + 2] == '\'' || src[i + 1] == '\\') -> {
                val j = src.indexOf('\'', if (src[i + 1] == '\\') i + 2 else i + 1); i = if (j < 0) n else j + 1
            }
            else -> { out.append(src[i]); i++ }
        }
    }
    return out.toString()
}

/**
 * Named sibling of [fromContext]: resolve the value called [name] (and assignable to [A]) from the
 * box context.
 *
 * Same search order, and the same deliberate omission - this box's own top-level variables are not
 * searched unless [includeLocalVariables] is true. Here the trap is even easier to hit, since the
 * natural idiom gives the local the same name as the thing it is looking up:
 *
 *     val agent_context_value = fromContextWithNameOrNull<String>("agent_context_value")
 */
inline fun <reified A> fromContextWithNameOrNull(
    @CompletesWith(ContextVariableNames::class) name: String,
    defaultValue: A? = null,
    includeLocalVariables: Boolean = false,
): A? {
    val f = Box.context.get()
    if (f == null) return defaultValue

    val accept: (Any?) -> Boolean = {
        if (it != null && f.isInsideInitialized()) f.inside.documentTypes.requireCurrent(it, f)
        it != null && it::class.isSubclassOf(A::class)
    }
    val found = ContextResolution.walk(
        f,
        ContextResolution.Query(name, listOf(name), accept, { accept(it.value) }),
        ContextResolution.Policy.fromContext(includeLocalVariables, selfCandidate = false),
        ContextResolution.Mechanism.FROM_CONTEXT_NAMED,
    )
    if (found != null) return found.value as A
    if (defaultValue != null) return defaultValue as A
    return null
}


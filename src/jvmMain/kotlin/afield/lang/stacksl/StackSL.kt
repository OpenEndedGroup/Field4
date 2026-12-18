package afield.lang.stacksl

import afield.lang.stacksl.StackSLSemanticType.ComplexSpin
import afield.lang.stacksl.StackSLSemanticType.RawVec4
import afield.lang.stacksl.StackSLSemanticType.RealInvariant
import java.util.Locale

/**
 * StackSL — a concatenative shading language that compiles to GLSL, in one file with no runtime.
 *
 * A StackSL program is a sequence of words over a `vec4` stack, and it lowers to exactly one GLSL
 * function: `vec4 stack(vec4 stack_in)`, conventionally called with `vec4(x, y, z_or_hash, time)`.
 * There is no interpreter here and nothing executes on the JVM — [StackSLCompiler.compile] is a
 * source-to-source translation, which is why the whole language is a compiler and a diagnostic
 * type and nothing else.
 *
 * ### The three values to know
 *
 *  - [StackSLCompileOptions] controls GLSL emission, legacy default operands and opt-in semantic
 *    typing. Typed words resolve at compile time and use the same vec4 calling convention.
 *  - [StackSLCompileResult] is GLSL, diagnostics and an analysis. `ok` is *diagnostics with no
 *    ERROR*, not "the GLSL is non-empty", because a tolerant compile emits usable GLSL and
 *    complains at the same time.
 *  - [StackSLAnalysis] is the part worth reading before debugging a program that produced a black
 *    frame. Per function it reports `maxStackDepth`, `finalStackDepth`, `producedValues`,
 *    `usedValues` and `prunedValues`, plus [StackSLDanglingWire] for each value that was pushed and
 *    never consumed. A definition whose arity does not work out is **pruned silently** in the
 *    emitted shader — the diagnostic and this analysis are the only places it says so.
 *
 * [compileStackSL] and [compileStackSLToGlsl] are the two convenience entry points; the second
 * throws away everything except the source, which is usually the wrong trade.
 *
 * ### Where StackSL sits relative to its neighbours
 *
 * `afield.stdlib/stacksl.kt` — on the [Graphics](graphics.md) page, because it is host API rather
 * than language — is how a box actually reaches a StackSL string. `afield.lang.rectsl` compiles through
 * this file: RectSL decides where rectangles are, StackSL decides how their materials shade, and
 * `RectSLGlsl.kt` is the join. `VolumetricNoise.kt` beside this file is the noise vocabulary the
 * emitted GLSL calls into.
 *
 * [StackSL cheatsheet](../stacksl_cheatsheet.md) is the word-by-word reference;
 * [StackSL examples](../stacksl_examples.md) is the gallery.
 */

enum class StackSLSeverity {
    ERROR,
    WARNING,
    INFO
}

data class StackSLSourceLocation(
    val line: Int,
    val column: Int,
    val index: Int
) {
    override fun toString(): String = "$line:$column"
}

data class StackSLDiagnostic(
    val severity: StackSLSeverity,
    val message: String,
    val location: StackSLSourceLocation? = null,
    val token: String? = null
) {
    override fun toString(): String {
        val where = location?.let { "$it: " } ?: ""
        val near = token?.let { " near '$it'" } ?: ""
        return "${severity.name.lowercase(Locale.US)}: $where$message$near"
    }
}

data class StackSLCompileOptions(
    val prefix: String = "stacksl",
    val entrypoint: String = "main",
    val tolerant: Boolean = false,
    val includeHeader: Boolean = true,
    val declareSamplers: Boolean = true,
    val sampleTextures: List<String> = listOf("source"),
    val externalizeConstants: Boolean = false,
    val defaultValues: List<String> = listOf(
        "input",
        "vec4(0.0)",
        "vec4(1.0)",
        "vec4(0.5, 0.5, 0.5, 1.0)"
    ),
    val useEntrypointAsRoot: Boolean = false,
    /** Also enabled by a leading `@types` root word. */
    val semanticTypes: Boolean = false,
    /** Where population words (`rank`, `zscore`, `p75`, `.>p75`, …) record and read; null refuses them. */
    val populations: StackSLPopulationOptions? = null,
    /** Where state words (`<<name`, `>>name`, `latch`, `follow`, `age`, `rising`) keep their registers; null refuses them. */
    val state: StackSLStateOptions? = null,
    /**
     * The GLSL `vec2` the random words (`rand`, `Rand`, `gauss`, `3.r`, …) hash as this invocation's
     * identity, usually [STACKSL_INVOCATION_KEY_CALL], which the host then defines; null refuses them.
     * See `StackSLRandom.kt`.
     */
    val invocationKey: String? = null
)

/**
 * How a program's state words reach a state block: registers each invocation keeps from one frame to
 * the next.
 *
 * `<<name` reads the value register `name` held at the end of the last frame this invocation ran, and
 * `>>name` sets what it holds at the end of this one; `latch`, `follow`, `age` and `rising` each keep an
 * anonymous register of their own. The compiler only emits `fieldStateRead(r)` and `fieldStateWrite(r, v)`
 * calls; the host supplies the registers and the GLSL that defines them (a `stack.auto` slot brings it).
 */
data class StackSLStateOptions(
    /** The register for [name] (`held`, or `~latch#0` for the program's first `latch`), or null when none is left. */
    val register: (name: String) -> Int?,
    /** Why state words cannot be used here, reported as the error; null when they can. */
    val refusal: String? = null,
    /** The error when [register] runs out, from the host that knows who holds the registers. */
    val exhausted: (() -> String)? = null,
    /**
     * When set, the compiler spells each register by name instead of number: `fieldStateGet(n)` and
     * `fieldStateSet(n, v)` with `n` = `glslName(name)` (`held`, or `latch_0` for the first `latch`),
     * and [register] only numbers the names locally. The GLSL path then hands out the block's registers
     * when it compiles the shader, as it does for a hand-written `fieldStateGet`. RectSL's materials
     * compile this way, because a scene compiles before any box or block exists. See [symbolic].
     */
    val glslName: ((name: String) -> String)? = null
) {
    companion object {
        /** State options that spell registers by name, `prefix_name`, for the GLSL path to allocate. */
        fun symbolic(prefix: String): StackSLStateOptions {
            var next = 0
            return StackSLStateOptions(register = { next++ }, glslName = { name -> "${prefix}_" + stackSLStateGlslName(name) })
        }
    }
}

/** A state name as a GLSL identifier: `held` stays `held`, `~latch#0` becomes `latch_0`. */
fun stackSLStateGlslName(name: String): String =
    name.removePrefix("~").replace(Regex("[^A-Za-z0-9_]"), "_")

/** One register a program keeps: its name (`~latch#0` for an anonymous one), the register, and the word that asked. */
data class StackSLStateRegister(
    val name: String,
    val register: Int,
    val word: String,
    val line: Int? = null,
    val column: Int? = null
)

/**
 * How a program's population words reach a `fieldStats` block: the shader-side statistics of every
 * value one expression took across the last frame's invocations.
 *
 * A population word records its operand's `.x` into a channel of the block and reads back what the
 * previous frame's reduce pass made of that channel, so `speed rank` is this particle's place among
 * all of last frame's speeds. The compiler only emits the calls; the host supplies the channels, and
 * the shader must have the `fieldStats` include (a `stack.auto` slot brings it with it).
 */
data class StackSLPopulationOptions(
    /** The channel for this program's [ordinal]-th distinct population, or null when none is left. */
    val channel: (ordinal: Int) -> Int?,
    /** Why population words cannot be used here, reported as the error; null when they can. */
    val refusal: String? = null,
    /** The error when [channel] runs out, from the host that knows who holds the channels. */
    val exhausted: (() -> String)? = null
)

/** One population a program measures: the channel it records into and the word that asked. */
data class StackSLPopulation(
    val channel: Int,
    val word: String,
    val line: Int? = null,
    val column: Int? = null
)

data class StackSLFunctionAnalysis(
    val name: String,
    val emittedName: String,
    val tokenCount: Int,
    val producedValues: Int,
    val usedValues: Int,
    val prunedValues: Int,
    val maxStackDepth: Int,
    val finalStackDepth: Int,
    val calls: Set<String>,
    val channelWrites: Set<Int> = emptySet()
)

data class StackSLDanglingWire(
    val index: Int,
    val initial: String,
    val line: Int? = null,
    val column: Int? = null,
    val token: String? = null,
    val note: String = "constant",
    /**
     * The operand the value holding this wire was first taken as — the word's name for it, such as
     * `"mix amount"`, `"smoothstep high"` or `"multiply b"` — or null when nothing took it (a number
     * left on the stack as the result).
     */
    val consumedAs: String? = null
)

data class StackSLAnalysis(
    val prefix: String,
    val entrypoint: String,
    val functions: List<StackSLFunctionAnalysis>,
    val requiredHelpers: Set<String>,
    val requiredSamplers: Set<String>,
    val danglingWires: List<StackSLDanglingWire> = emptyList(),
    val semantics: StackSLSemanticAnalysis? = null,
    /** Every population the program records, one per distinct operand; empty without population words. */
    val populations: List<StackSLPopulation> = emptyList(),
    /** Every register the program keeps state in; empty without state words. */
    val stateRegisters: List<StackSLStateRegister> = emptyList(),
    /** Whether the GLSL calls the invocation key ([StackSLCompileOptions.invocationKey]), which the host must then define. */
    val usesInvocationKey: Boolean = false
) {
    val prunedValues: Int get() = functions.sumOf { it.prunedValues }
}

data class StackSLCompileResult(
    val glsl: String,
    val diagnostics: List<StackSLDiagnostic>,
    val analysis: StackSLAnalysis
) {
    val ok: Boolean get() = diagnostics.none { it.severity == StackSLSeverity.ERROR }
}

private data class StackSLArityVariant(val base: String, val arity: Int?, val all: Boolean = false)

private data class ParsedModifierStage(
    val modifier: String,
    val frequency: String?,
    val phase: String?,
    val duty: String?
)

private data class ParsedModifierChain(
    val mode: String?,
    val amount: String?,
    val stages: List<ParsedModifierStage>
)

object StackSLCompiler {
    fun compile(source: String, options: StackSLCompileOptions = StackSLCompileOptions()): StackSLCompileResult {
        val diagnostics = mutableListOf<StackSLDiagnostic>()
        val tokens = tokenize(source)
        val parsed = parse(tokens, diagnostics)
        val directive = parsed.root.firstOrNull()?.text == "@types"
        val program = if (directive) parsed.root.drop(1) else parsed.root
        val normalized = NormalizedOptions.from(options, directive, diagnostics)
        val definitions = linkedMapOf<String, Definition>()

        parsed.definitions.forEach { definition ->
            val key = definition.name.lowercase(Locale.US)
            when {
                !definitionNameRegex.matches(definition.name) -> diagnostics += StackSLDiagnostic(
                    StackSLSeverity.ERROR,
                    "Definition names must start with a letter or '_' and contain only letters, digits, '_' or '-'.",
                    definition.location,
                    definition.name
                )

                // The random words arrived after programs had names like `disc` and `hold` of their
                // own, so a definition may take one of theirs: the program's word wins.
                normalized.isBuiltin(key) && key !in stackSLRandomWords && key !in stackSLRandomPopulationWords -> diagnostics += StackSLDiagnostic(
                    StackSLSeverity.ERROR,
                    "Definition '${definition.name}' shadows a built-in StackSL word.",
                    definition.location,
                    definition.name
                )

                key in definitions -> diagnostics += StackSLDiagnostic(
                    StackSLSeverity.ERROR,
                    "Duplicate StackSL definition '${definition.name}'.",
                    definition.location,
                    definition.name
                )

                else -> definitions[key] = definition
            }
        }

        val functionResults = mutableListOf<CompiledFunction>()
        if (!normalized.useEntrypointAsRoot && !normalized.semanticTypes) {
            for (definition in definitions.values) {
                functionResults += FunctionCompiler(
                    options = normalized,
                    definitions = definitions,
                    diagnostics = diagnostics,
                    functionWord = definition.name.lowercase(Locale.US),
                    emittedName = "${normalized.prefix}_${sanitizeGlslIdentifier(definition.name)}"
                ).compile(definition.name, definition.body)
            }
        }

        val entrypointKey = normalized.entrypoint.lowercase(Locale.US)
        val rootTokens = if (normalized.useEntrypointAsRoot) {
            if (entrypointKey !in definitions) {
                diagnostics += StackSLDiagnostic(
                    StackSLSeverity.ERROR,
                    "Entrypoint definition '${normalized.entrypoint}' was not found.",
                    null,
                    normalized.entrypoint
                )
            }
            listOf(Token(normalized.entrypoint, StackSLSourceLocation(1, 1, 0)))
        } else if (program.isEmpty() && entrypointKey in definitions) {
            listOf(Token(normalized.entrypoint, StackSLSourceLocation(1, 1, 0)))
        } else {
            program
        }
        val rootResult = FunctionCompiler(
            options = normalized,
            definitions = definitions,
            diagnostics = diagnostics,
            functionWord = null,
            emittedName = normalized.prefix,
            entrypointCall = rootTokens.singleOrNull()?.takeIf { rootTokens !== program },
        ).compile("<root>", rootTokens)

        if (functionResults.isNotEmpty()) {
            detectCallCycles(functionResults, diagnostics)
        }

        val allFunctions = functionResults + rootResult
        val helpers = linkedSetOf<String>()
        val samplerIndices = linkedSetOf<Int>()
        val extraHelperSources = linkedMapOf<String, String>()
        allFunctions.forEach {
            helpers += it.requiredHelpers
            samplerIndices += it.requiredSamplerIndices
            extraHelperSources += it.extraHelperSources
        }
        val requiredSamplers = samplerIndices
            .mapNotNull { normalized.sampleTextures.getOrNull(it)?.emittedName }
            .toCollection(linkedSetOf())
        val usingWires = normalized.wires.enabled && normalized.wires.count > 0
        val wireParam = if (usingWires) ", float ${normalized.wires.arrayName}[${normalized.wires.countName}]" else ""
        val wireArg = if (usingWires) ", ${normalized.wires.arrayName}" else ""

        fun finalizeSource(sourceText: String): String =
            sourceText
                .replace(normalized.wireParamPlaceholder, wireParam)
                .replace(normalized.wireArgPlaceholder, wireArg)

        val glsl = buildString {
            if (normalized.includeHeader) {
                appendLine("// StackSL generated by Field.")
                appendLine("// prefix=${normalized.prefix} entrypoint=${normalized.entrypoint}")
                appendLine()
            }
            if (usingWires) {
                normalized.wires.declarations().forEach { appendLine(it) }
                appendLine()
            }
            if (normalized.declareSamplers && samplerIndices.isNotEmpty()) {
                samplerIndices.forEach { samplerIndex ->
                    val sampler = normalized.sampleTextures.getOrNull(samplerIndex)
                    if (sampler != null) appendLine("uniform sampler2D ${sampler.emittedName};")
                }
                appendLine()
            }
            functionResults.forEach { appendLine("vec4 ${it.emittedName}(vec4 ${normalized.inputName}$wireParam);") }
            if (functionResults.isNotEmpty()) appendLine()
            append(helperSource(normalized.prefix, helpers))
            extraHelperSources.values.forEach {
                append(finalizeSource(it))
                appendLine()
            }
            functionResults.forEach {
                append(finalizeSource(it.source))
                appendLine()
            }
            append(finalizeSource(rootResult.source))
            if (usingWires) {
                appendLine()
                appendLine("vec4 ${normalized.prefix}(vec4 ${normalized.inputName}) {")
                appendLine("    float ${normalized.wires.arrayName}[${normalized.wires.countName}];")
                appendLine("    ${normalized.wires.initName}(${normalized.wires.arrayName});")
                appendLine("    return ${normalized.prefix}(${normalized.inputName}, ${normalized.wires.arrayName});")
                appendLine("}")
            }
        }

        return StackSLCompileResult(
            glsl = glsl,
            diagnostics = diagnostics,
            analysis = StackSLAnalysis(
                prefix = normalized.prefix,
                entrypoint = normalized.entrypoint,
                functions = allFunctions.map { it.analysis },
                requiredHelpers = helpers,
                requiredSamplers = requiredSamplers,
                danglingWires = normalized.wires.wires.map { it.copy(consumedAs = normalized.wires.consumerOf(it.index)) },
                semantics = rootResult.semantics,
                populations = normalized.populations.populations.toList(),
                stateRegisters = normalized.state.registers.toList(),
                usesInvocationKey = allFunctions.any { it.usesInvocationKey }
            )
        )
    }

    /**
     * [source]'s words and definitions, as the tokenizer and parser behind [compile] see them, with
     * nothing compiled.
     *
     * This exists so that tools can walk a program word by word — render what is on top of the stack
     * after each line, or read the stack at one pixel after each word — without restating the
     * tokenizer's rules (`#`, `//` and `( … )` comments, whitespace-separated words, `: name … ;`
     * definitions). A second tokenizer would drift from this one silently; this one cannot.
     */
    fun outline(source: String): StackSLOutline {
        val parsed = parse(tokenize(source), mutableListOf())
        return StackSLOutline(
            root = parsed.root.map { StackSLWord(it.text, it.location) },
            definitions = parsed.definitions.map { definition ->
                StackSLOutlineDefinition(
                    definition.name,
                    definition.location,
                    definition.body.map { StackSLWord(it.text, it.location) }
                )
            }
        )
    }
}

/**
 * One word of a StackSL program: its text exactly as written, and where it starts.
 *
 * A word is what [StackSLCompiler.compile] consumes — a vector literal such as `[1,0,-1]`, or a
 * number carrying modifiers such as `0.5s2`, is one word, never several.
 */
data class StackSLWord(val text: String, val location: StackSLSourceLocation) {
    /** The characters of the source this word occupies. */
    val range: IntRange get() = location.index until location.index + text.length
}

/** A `: name … ;` definition: its name, where that name is written, and the words of its body. */
data class StackSLOutlineDefinition(
    val name: String,
    val location: StackSLSourceLocation,
    val body: List<StackSLWord>
)

/**
 * A StackSL program's shape: the root words in order, and the definitions they may call.
 *
 * Every prefix of a concatenative program is itself a program, and [rootPrefix] is how to write one
 * down: it keeps the definitions, comments and line breaks where they were and removes only the root
 * words after the first `count`, so a diagnostic about the prefix points at the same line and column
 * as it would in the whole.
 */
data class StackSLOutline(val root: List<StackSLWord>, val definitions: List<StackSLOutlineDefinition>) {
    /** [source] with every root word after the first [count] blanked out. [source] must be the text this outline came from. */
    fun rootPrefix(source: String, count: Int): String {
        require(count in 0..root.size) { "prefix of $count words, program has ${root.size}" }
        if (count == root.size) return source
        val text = StringBuilder(source)
        root.drop(count).forEach { word ->
            require(source.regionMatches(word.location.index, word.text, 0, word.text.length)) {
                "outline does not match this source at ${word.location}"
            }
            for (i in word.range) text.setCharAt(i, ' ')
        }
        return text.toString()
    }

    /**
     * The mark the root's word number [count] (1-based) stores into, if it is a move into a local mark
     * (`>name`) — `null` for any other word, including the lane words `>x` `>y` `>z` `>w`.
     */
    fun storedMark(count: Int): String? {
        val word = root.getOrNull(count - 1)?.text ?: return null
        if (word in localMarkMoveReservedWords) return null
        return localMarkMoveRegex.matchEntire(word)?.groupValues?.get(1)
    }

    /**
     * What the first [count] root words produce, as a program: [rootPrefix], and when the last of
     * those words moves a value into a mark, that mark read back. A line ending in `>name` leaves only
     * the program's input on top of the stack, which says nothing about the line; the value it stored
     * does.
     */
    fun stageProgram(source: String, count: Int): String {
        val prefix = rootPrefix(source, count)
        return storedMark(count)?.let { "$prefix\n<$it" } ?: prefix
    }
}

fun compileStackSL(source: String, options: StackSLCompileOptions = StackSLCompileOptions()): StackSLCompileResult =
    StackSLCompiler.compile(source, options)

fun compileStackSLToGlsl(
    source: String,
    prefix: String = "stacksl",
    entrypoint: String = "main",
    sampleTextures: List<String> = listOf("source"),
    tolerant: Boolean = false,
    declareSamplers: Boolean = true,
    externalizeConstants: Boolean = false
): String =
    StackSLCompiler.compile(
        source,
        StackSLCompileOptions(
            prefix = prefix,
            entrypoint = entrypoint,
            sampleTextures = sampleTextures,
            tolerant = tolerant,
            declareSamplers = declareSamplers,
            externalizeConstants = externalizeConstants
        )
    ).glsl

private data class NormalizedOptions(
    val prefix: String,
    val entrypoint: String,
    val useEntrypointAsRoot: Boolean,
    val semanticTypes: Boolean,
    val tolerant: Boolean,
    val includeHeader: Boolean,
    val declareSamplers: Boolean,
    val sampleTextures: List<SamplerName>,
    val inputName: String,
    val defaultValues: List<String>,
    val wires: DanglingWireAllocator,
    val wireParamPlaceholder: String,
    val wireArgPlaceholder: String,
    val populations: PopulationAllocator = PopulationAllocator(null),
    val state: StateAllocator = StateAllocator(null),
    val invocationKey: String? = null
) {
    fun isBuiltin(word: String): Boolean =
        word in builtinWords || (semanticTypes && (word in stackSLTypedWords || assumeSpinWord.matches(word)))

    companion object {
        fun from(
            options: StackSLCompileOptions,
            directive: Boolean,
            diagnostics: MutableList<StackSLDiagnostic>
        ): NormalizedOptions {
            val prefix = sanitizeGlslIdentifier(options.prefix.ifBlank { "stacksl" })
            if (prefix != options.prefix) {
                diagnostics += StackSLDiagnostic(
                    StackSLSeverity.WARNING,
                    "Prefix '${options.prefix}' was sanitized to '$prefix' for GLSL output."
                )
            }

            val inputName = "${prefix}_in"
            val entrypoint = options.entrypoint.ifBlank { "main" }
            val wires = DanglingWireAllocator(prefix, options.externalizeConstants)
            val samplers = (options.sampleTextures.ifEmpty { listOf("source") }).mapIndexed { index, name ->
                val base = sanitizeGlslIdentifier(name.ifBlank { "source$index" })
                SamplerName(sourceName = name, emittedName = base)
            }

            val semanticTypes = options.semanticTypes || directive
            return NormalizedOptions(
                prefix = prefix,
                entrypoint = entrypoint,
                useEntrypointAsRoot = options.useEntrypointAsRoot,
                semanticTypes = semanticTypes,
                tolerant = options.tolerant && !semanticTypes,
                includeHeader = options.includeHeader,
                declareSamplers = options.declareSamplers,
                sampleTextures = samplers,
                inputName = inputName,
                defaultValues = options.defaultValues
                    .ifEmpty { listOf("input", "vec4(0.0)") }
                    .map { glslInputIdentifier.replace(it, inputName) },
                wires = wires,
                wireParamPlaceholder = "__STACKSL_WIRE_PARAM__",
                wireArgPlaceholder = "__STACKSL_WIRE_ARG__",
                populations = PopulationAllocator(options.populations),
                state = StateAllocator(options.state),
                invocationKey = options.invocationKey
            )
        }
    }
}

private data class SamplerName(val sourceName: String, val emittedName: String)

/** Hands out one channel per distinct population operand, shared by every function of one compile. */
private class PopulationAllocator(val options: StackSLPopulationOptions?) {
    val populations = mutableListOf<StackSLPopulation>()
    private val byOperand = linkedMapOf<String, Int>()

    /** The channel for [operandKey], or an error message saying why there is none. */
    fun channel(operandKey: String, token: Token): Result<Int> {
        byOperand[operandKey]?.let { return Result.success(it) }
        val opts = options ?: return Result.failure(IllegalStateException(
            "'${token.text}' measures a population on the GPU, which needs a fieldStats block: call " +
                "fieldStatsHere(channels = 8) in the box that builds this compute module, before it."
        ))
        opts.refusal?.let { return Result.failure(IllegalStateException("'${token.text}': $it")) }
        val channel = opts.channel(byOperand.size) ?: return Result.failure(IllegalStateException(
            "'${token.text}': " + (opts.exhausted?.invoke()
                ?: "needs a fieldStats channel and every one is taken; raise fieldStatsHere(channels = …).")
        ))
        byOperand[operandKey] = channel
        populations += StackSLPopulation(channel, token.text, token.location.line, token.location.column)
        return Result.success(channel)
    }
}

/** Hands out one register per state name, shared by every function of one compile. */
private class StateAllocator(val options: StackSLStateOptions?) {
    val registers = mutableListOf<StackSLStateRegister>()
    private val byName = linkedMapOf<String, Int>()
    private val names = HashMap<Int, String>()

    /** GLSL reading register [register] as last frame left it: by number, or by name when the host asked for names. */
    fun readGlsl(register: Int): String =
        options?.glslName?.let { "fieldStateGet(${it(names.getValue(register))})" } ?: "fieldStateRead(${register}u)"

    /** The GLSL statement leaving [value] in register [register] for the next frame. */
    fun writeGlsl(register: Int, value: String): String =
        options?.glslName?.let { "fieldStateSet(${it(names.getValue(register))}, $value);" } ?: "fieldStateWrite(${register}u, $value);"

    /** The register for [name], or an error message saying why there is none. */
    fun register(name: String, token: Token): Result<Int> {
        byName[name]?.let { return Result.success(it) }
        val opts = options ?: return Result.failure(IllegalStateException(
            "'${token.text}' keeps state from frame to frame on the GPU, which needs a state block: call " +
                "stateHere(capacity = 1_000_000) in the box that builds this module, before it, with a capacity of " +
                "at least the number of invocations."
        ))
        opts.refusal?.let { return Result.failure(IllegalStateException("'${token.text}': $it")) }
        val register = opts.register(name) ?: return Result.failure(IllegalStateException(
            "'${token.text}': " + (opts.exhausted?.invoke()
                ?: "needs a state register and every one is taken; raise stateHere(registers = …).")
        ))
        byName[name] = register
        names[register] = name
        registers += StackSLStateRegister(name, register, token.text, token.location.line, token.location.column)
        return Result.success(register)
    }
}

private class DanglingWireAllocator(
    private val prefix: String,
    val enabled: Boolean
) {
    val arrayName: String = "${prefix}_wires"
    val countName: String = "${prefix}_wire_count"
    val initName: String = "${prefix}_init_wires"
    val wires = mutableListOf<StackSLDanglingWire>()
    private val tokenRefs = linkedMapOf<String, Int>()

    val count: Int get() = wires.size
    private val consumers = HashMap<Int, String>()
    private val wireReference = Regex("""${Regex.escape(arrayName)}\[(\d+)]""")

    /** Record that the value [expression] was taken as [role], for each wire in it that has not been taken before. */
    fun consumed(expression: String, role: String) {
        if (!enabled) return
        wireReference.findAll(expression).forEach {
            val index = it.groupValues[1].toInt()
            val previous = consumers[index]
            // A mark is a name, not the eventual operand. Keep it as a fallback for
            // unused marks, but let the first operation that reads it supply the role.
            if (previous == null || (previous.startsWith("mark ") && !role.startsWith("mark ")))
                consumers[index] = role
        }
    }

    /** The operand wire [index] was first taken as; see [StackSLDanglingWire.consumedAs]. */
    fun consumerOf(index: Int): String? = consumers[index]

    fun ref(number: String, token: Token?, note: String): String {
        val initial = normalizeFloat(number)
        if (!enabled) return initial
        val key = token?.let { "${it.location.index}|$initial|$note" }
        if (key != null && key in tokenRefs) return "$arrayName[${tokenRefs.getValue(key)}]"
        val index = wires.size
        wires += StackSLDanglingWire(
            index = index,
            initial = initial,
            line = token?.location?.line,
            column = token?.location?.column,
            token = token?.text,
            note = note
        )
        if (key != null) tokenRefs[key] = index
        return "$arrayName[$index]"
    }

    fun replaceNumbers(expression: String, token: Token?, note: String): String {
        if (!enabled) return expression
        return defaultNumberRegex.replace(expression) { match ->
            ref(match.value, token, note)
        }
    }

    fun declarations(): List<String> {
        if (!enabled || wires.isEmpty()) return emptyList()
        val lines = mutableListOf(
            "const int $countName = ${wires.size};",
            "void $initName(out float $arrayName[$countName]) {"
        )
        wires.forEach { wire ->
            lines += "    $arrayName[${wire.index}] = ${wire.initial};"
        }
        lines += "}"
        return lines
    }
}

private data class Token(val text: String, val location: StackSLSourceLocation)

private data class Definition(
    val name: String,
    val body: List<Token>,
    val location: StackSLSourceLocation
)

private data class ParsedProgram(
    val root: List<Token>,
    val definitions: List<Definition>
)

private data class StackValue(
    val id: Int,
    val expression: String,
    val deps: List<Int>,
    val token: Token?,
    val leaf: Boolean,
    val note: String,
    val type: StackSLSemanticType = RawVec4,
    val literalZero: Boolean = false,
    val inputSource: InputSource? = null,
    val assumption: StackSLInputAssumption? = null
)

private enum class InputSourceKind { XY, CENTERED_XY, TIME, EXTERNAL }

private data class InputSource(val kind: InputSourceKind, val name: String)

private val rootXY = InputSource(InputSourceKind.XY, "input")
private val centeredXY = InputSource(InputSourceKind.CENTERED_XY, "p")
private val rootTime = InputSource(InputSourceKind.TIME, "time")

private data class ExpressionKey(
    val expression: String,
    val type: StackSLSemanticType,
    val dependencies: List<Int>,
    val inputSource: InputSource?,
    val assumption: StackSLInputAssumption?
)

private data class StackSelectorComponent(
    val stackIndex: Int,
    val channel: Char
)

private data class StackSLWordReference(
    val word: String,
    val token: Token?
)

private val glslInputIdentifier = Regex("""\binput\b""")

private data class CompiledFunction(
    val emittedName: String,
    val source: String,
    val analysis: StackSLFunctionAnalysis,
    val requiredHelpers: Set<String>,
    val requiredSamplerIndices: Set<Int>,
    val extraHelperSources: Map<String, String>,
    val semantics: StackSLSemanticAnalysis?,
    val usesInvocationKey: Boolean = false
)

private class FunctionCompiler(
    private val options: NormalizedOptions,
    private val definitions: Map<String, Definition>,
    private val diagnostics: MutableList<StackSLDiagnostic>,
    private val functionWord: String?,
    private val emittedName: String,
    /** A root call the compiler synthesised to run an entrypoint; it runs as a root program, so it is not balance-checked. */
    private val entrypointCall: Token? = null,
) {
    private val values = mutableListOf<StackValue>()
    private val wordReferences = mutableListOf<StackSLWordReference>()
    private val stack = mutableListOf<Int>()
    private val expressionCache = linkedMapOf<String, Int>()
    private val semanticExpressionCache = linkedMapOf<ExpressionKey, Int>()
    private val requiredHelpers = linkedSetOf<String>()
    private val requiredSamplerIndices = linkedSetOf<Int>()
    private val extraHelperSources = linkedMapOf<String, String>()
    private val calls = linkedSetOf<String>()
    private val channelWrites = linkedMapOf<Int, Int>()
    private val externalWrites = mutableListOf<Pair<String, Int>>()
    private val inputStack = mutableListOf<Int>()
    private val inlineCallStack = mutableListOf<String>()
    private val localMarks = linkedMapOf<String, Int>()
    private var maxStackDepth = 0
    /** Register → the value this program leaves in it for the next frame. */
    private val stateWrites = linkedMapOf<Int, Int>()
    /** Named registers read and written, for the "never written" and "never read" warnings. */
    private val stateNamesRead = linkedMapOf<String, Token>()
    private val stateNamesWritten = linkedMapOf<String, Token>()
    private var anonymousStateOrdinal = 0
    /** The random streams of each scope being compiled: the root, then one per definition being inlined. */
    private val randomScopes = mutableListOf(RandomScope(mixRandomStream(randomNameSalt(functionWord ?: "~root"), 0)))
    private var usesInvocationKey = false

    fun compile(sourceName: String, tokens: List<Token>): CompiledFunction {
        val inputValue = leaf(options.inputName, null, "function input", inputSource = rootXY.takeIf { options.semanticTypes })
        inputStack += inputValue
        push(inputValue)
        try {
            tokens.forEach { process(it) }
        } finally {
            inputStack.removeAt(inputStack.lastIndex)
        }
        val result = lastValueOnStack() ?: run {
            warn(tokens.lastOrNull(), "Function '$sourceName' produced an empty stack; returning the default input color.")
            leaf(options.inputName, tokens.lastOrNull(), "empty-stack result")
        }

        val reachable = linkedSetOf<Int>()
        markReachable(result, reachable)
        channelWrites.values.forEach { markReachable(it, reachable) }
        externalWrites.forEach { markReachable(it.second, reachable) }
        stateWrites.values.forEach { markReachable(it, reachable) }
        if (functionWord == null) {
            (stateNamesRead.keys - stateNamesWritten.keys).forEach { name ->
                warn(stateNamesRead.getValue(name), "State register '$name' is read and never written, so it stays 0; write it with `>>$name`.")
            }
            (stateNamesWritten.keys - stateNamesRead.keys).forEach { name ->
                warn(stateNamesWritten.getValue(name), "State register '$name' is written and never read; read last frame's value with `<<$name`.")
            }
        }
        val ordered = values.filter { it.id in reachable && !it.leaf }
        val producedValues = values.count { !it.leaf }
        val prunedValues = values.count { !it.leaf && it.id !in reachable }

        val source = buildString {
            appendLine("vec4 $emittedName(vec4 ${options.inputName}${options.wireParamPlaceholder}) {")
            ordered.forEach { value ->
                appendLine("    vec4 ${localName(value.id)} = ${value.expression};")
            }
            if (channelWrites.isNotEmpty()) {
                val outputName = "_${options.prefix}_out"
                val channels = "xyzw"
                appendLine("    vec4 $outputName = ${ref(result)};")
                channelWrites.toSortedMap().forEach { (channel, value) ->
                    appendLine("    $outputName.${channels[channel]} = ${ref(value)}.x;")
                }
                externalWrites.forEach { (name, value) ->
                    appendLine("    $name = ${ref(value)};")
                }
                stateWrites.forEach { (register, value) ->
                    appendLine("    " + options.state.writeGlsl(register, ref(value)))
                }
                appendLine("    return $outputName;")
            } else {
                externalWrites.forEach { (name, value) ->
                    appendLine("    $name = ${ref(value)};")
                }
                stateWrites.forEach { (register, value) ->
                    appendLine("    " + options.state.writeGlsl(register, ref(value)))
                }
                appendLine("    return ${ref(result)};")
            }
            appendLine("}")
        }

        return CompiledFunction(
            emittedName = emittedName,
            source = source,
            analysis = StackSLFunctionAnalysis(
                name = sourceName,
                emittedName = emittedName,
                tokenCount = tokens.size,
                producedValues = producedValues,
                usedValues = ordered.size,
                prunedValues = prunedValues,
                maxStackDepth = maxStackDepth,
                finalStackDepth = stack.size,
                calls = calls.toSet(),
                channelWrites = channelWrites.keys.toSet()
            ),
            requiredHelpers = requiredHelpers.toSet(),
            requiredSamplerIndices = requiredSamplerIndices.toSet(),
            extraHelperSources = extraHelperSources.toMap(),
            semantics = if (options.semanticTypes) analyzeSemantics(result) else null,
            usesInvocationKey = usesInvocationKey
        )
    }

    private fun process(token: Token) {
        val raw = token.text
        val rawWord = raw.lowercase(Locale.US)
        val arityVariant = parseStackSLArityVariant(rawWord)
        val word = arityVariant?.base ?: rawWord
        val requestedArity = arityVariant?.arity
        val requestedAll = arityVariant?.all == true

        if (options.semanticTypes && processSemanticWord(rawWord, token)) return

        parseExternalRead(raw)?.let {
            // Whatever the host member's GLSL type, the stack holds vec4s: an overloaded helper
            // widens a float, vec2, vec3 or int the way a swizzle would, and passes a vec4 through.
            requiredHelpers += "asVec4"
            val source = if (options.semanticTypes && '[' !in it) InputSource(InputSourceKind.EXTERNAL, "?$it") else null
            push(leaf("${options.prefix}_asVec4($it)", token, "external GLSL read", inputSource = source))
            return
        }

        parseWordReference(raw)?.let {
            pushWordReference(it, token)
            return
        }

        parseExternalWrite(raw)?.let {
            val value = pop(token, "external GLSL write $it", "vec4(0.0)")
            requireRaw(token, listOf(value))
            externalWrites += it to value
            return
        }

        if (processRandomSuffix(raw, token)) return

        if (processStateWord(raw, rawWord, token)) return

        if (processPopulationWord(rawWord, token)) return

        if (processRandomWord(raw, token)) return

        parseLocalMarkRead(raw)?.let {
            readLocalMark(it, token)
            return
        }

        parseLocalMarkCopy(raw)?.let {
            copyLocalMark(it, token)
            return
        }

        parseLocalMarkMove(raw)?.let {
            moveLocalMark(it, token)
            return
        }

        parseTopModifier(raw)?.let {
            applyTopModifier(it, token)
            return
        }

        parseNumberModifier(raw)?.let {
            pushNumberModifier(it, token)
            return
        }

        parseNumberRange(raw)?.let {
            pushNumberRange(it.first, it.second, token)
            return
        }

        parseStackSelectorLiteral(raw)?.let {
            push(stackSelectorLiteral(it, token))
            return
        }

        parseVecLiteral(raw)?.let {
            push(vecLiteral(it, token))
            return
        }

        parseNumberLiteral(raw)?.let {
            push(constantVec(it, token, "number"))
            return
        }

        namedColors[rawWord]?.let {
            push(leaf(it, token, "color"))
            return
        }

        if (rawWord.startsWith(".") || rawWord !in bareSwizzleReservedWords) {
            parseSwizzle(rawWord)?.let { swizzle ->
                val value = pop(token, "swizzle source")
                push(expr(swizzleExpression(ref(value), swizzle), listOf(value), token, "swizzle .$swizzle"))
                return
            }
        }

        when (word) {
            "noop" -> return
            "0->", "1->", "2->", "3->" -> readStoreChannel(word.first().digitToInt(), token)
            "->0", "->1", "->2", "->3" -> writeStoreChannel(word.last().digitToInt(), token)
            "input", "in" -> push(inputExpr(token, "input") { it })
            "uv" -> push(inputExpr(token, "input uv", rootXY) { "vec4($it.xy, 0.0, 1.0)" })
            "p", "pos", "center", "centered" -> push(inputExpr(token, "centered input uv", centeredXY) { "vec4($it.xy - vec2(0.5), 0.0, 1.0)" })
            "time", "t" -> push(inputExpr(token, "input time", rootTime) { "vec4($it.w)" })
            "hash", "h" -> push(inputExpr(token, "input hash") { "vec4($it.z)" })
            "pi" -> push(realConstant("3.141592653589793", token, "pi"))
            "tau" -> push(realConstant("6.283185307179586", token, "tau"))
            "e" -> push(realConstant("2.718281828459045", token, "e"))

            "dup" -> push(peekItemOrDefault(token, "dup"))
            "drop" -> dropItem(token)
            "swap" -> swap(token)
            "over" -> over(token)
            "rot" -> rot(token)
            "nip" -> nip(token)
            "tuck" -> tuck(token)

            "vec2", "v2" -> constructVec(token, 2)
            "vec3", "v3" -> constructVec(token, 3)
            "vec4", "v4" -> constructVec(token, 4)
            "apply", "call", "invoke" -> applyWordReference(token)

            "neg", "negate" -> unary(token, "negate") { "-(${ref(it)})" }
            "1-" -> unary(token, "one minus") { "(vec4(1.0) - ${ref(it)})" }
            "abs", "floor", "ceil", "fract", "sqrt", "inversesqrt", "exp", "log",
            "sin", "cos", "tan", "asin", "acos", "atan", "normalize" -> {
                unary(token, word, preserveReal = word == "sin" || word == "cos" || word == "exp") { "$word(${ref(it)})" }
            }

            "len", "length", "len2", "length2" -> unary(token, "length2") { "vec4(length(${ref(it)}.xy))" }
            "len3", "length3" -> unary(token, "length3") { "vec4(length(${ref(it)}.xyz))" }
            "len4", "length4" -> unary(token, "length4") { "vec4(length(${ref(it)}))" }
            "luma" -> unary(token, "luma") {
                "vec4(dot(${ref(it)}.rgb, vec3(0.2126, 0.7152, 0.0722)))"
            }
            "sum" -> {
                requiredHelpers += "reduce"
                unary(token, "component sum") { "vec4(${options.prefix}_sum4(${ref(it)}))" }
            }
            "prod", "product" -> {
                requiredHelpers += "reduce"
                unary(token, "component product") { "vec4(${options.prefix}_prod4(${ref(it)}))" }
            }
            "any" -> {
                requiredHelpers += "reduce"
                unary(token, "component any") { "vec4(${options.prefix}_any4(${ref(it)}))" }
            }
            "all" -> {
                requiredHelpers += "reduce"
                unary(token, "component all") { "vec4(${options.prefix}_all4(${ref(it)}))" }
            }
            "x+y", "xplusy" -> unary(token, "xy sum") {
                "vec4(${ref(it)}.x + ${ref(it)}.y)"
            }
            "xylen" -> unary(token, "xy length") {
                "vec4(length(${ref(it)}.xy))"
            }
            "rgbnorm", "rgb-normalize" -> unary(token, "rgb normalize") {
                "vec4(normalize(${ref(it)}.rgb), ${ref(it)}.a)"
            }
            "average", "avg", "mean" -> {
                if (arityVariant != null) {
                    val args = consumeBlastArgs(token, raw, requestedArity, requestedAll) ?: return
                    push(expr(blastMeanExpression(args), args, token, "$raw mean"))
                } else {
                    requiredHelpers += "reduce"
                    unary(token, "average") { "vec4(${options.prefix}_avg4(${ref(it)}))" }
                }
            }
            "median", "med" -> {
                if (arityVariant != null) {
                    val args = consumeBlastArgs(token, raw, requestedArity, requestedAll) ?: return
                    push(blastMedian(token, raw, args))
                } else {
                    requiredHelpers += "reduce"
                    unary(token, "median") { "vec4(${options.prefix}_median4(${ref(it)}))" }
                }
            }
            "sort" -> {
                val args = consumeBlastArgs(token, raw, requestedArity, requestedAll || arityVariant == null) ?: return
                blastSort(token, raw, args).forEach(::push)
            }
            "intermediate" -> {
                val args = consumeBlastArgs(token, raw, requestedArity, requestedAll || arityVariant == null) ?: return
                args.zipWithNext().forEachIndexed { index, (a, b) ->
                    push(expr("((${ref(a)} + ${ref(b)}) * vec4(0.5))", listOf(a, b), token, "$raw midpoint $index"))
                }
            }
            "sat", "saturate" -> unary(token, "saturate") {
                "clamp(${ref(it)}, vec4(0.0), vec4(1.0))"
            }
            "clamp" -> {
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("value", "input"),
                        StackSLArg("low", "vec4(0.0)"),
                        StackSLArg("high", "vec4(1.0)")
                    ),
                    requestedArity ?: creativeArity(3)
                ) ?: return
                val (value, low, high) = args
                push(expr("clamp(${ref(value)}, ${ref(low)}, ${ref(high)})", args, token, "clamp"))
            }
            "mirror" -> unary(token, "mirror") {
                "(vec4(1.0) - abs(fract(${ref(it)} * 0.5) * 2.0 - vec4(1.0)))"
            }
            "smooth" -> unary(token, "smooth") {
                "smoothstep(vec4(0.0), vec4(1.0), ${ref(it)})"
            }
            "sigmoid" -> shaping2(token, raw, requestedArity, "sigmoid", "vec4(8.0)") { value, amount ->
                "(vec4(1.0) / (vec4(1.0) + exp(-${ref(amount)} * (${ref(value)} - vec4(0.5)))))"
            }
            "softplus" -> shaping2(token, raw, requestedArity, "softplus", "vec4(4.0)") { value, amount ->
                val k = "max(abs(${ref(amount)}), vec4(0.0001))"
                "(log(vec4(1.0) + exp($k * ${ref(value)})) / $k)"
            }
            "threshold" -> shaping2(token, raw, requestedArity, "threshold", "vec4(0.5)") { value, edge ->
                "step(${ref(edge)}, ${ref(value)})"
            }
            "posterize" -> shaping2(token, raw, requestedArity, "posterize", "vec4(6.0)") { value, levels ->
                val n = "max(floor(abs(${ref(levels)})), vec4(2.0)) - vec4(1.0)"
                "(floor(clamp(${ref(value)}, vec4(0.0), vec4(1.0)) * $n + vec4(0.5)) / $n)"
            }
            "bias" -> {
                requiredHelpers += "shaping"
                shaping2(token, raw, requestedArity, "bias", "vec4(0.5)") { value, amount ->
                    "${options.prefix}_bias(${ref(value)}, ${ref(amount)})"
                }
            }
            "gain" -> {
                requiredHelpers += "shaping"
                shaping2(token, raw, requestedArity, "gain", "vec4(0.5)") { value, amount ->
                    "${options.prefix}_gain(${ref(value)}, ${ref(amount)})"
                }
            }
            "band" -> {
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("x", "input"),
                        StackSLArg("center", "vec4(0.5)"),
                        StackSLArg("width", "vec4(0.1)")
                    ),
                    requestedArity ?: creativeArity(3)
                ) ?: return
                val (x, center, width) = args
                val w = "max(abs(${ref(width)}), vec4(0.00001))"
                push(expr("(step(${ref(center)} - $w, ${ref(x)}) - step(${ref(center)} + $w, ${ref(x)}))", args, token, "band"))
            }
            "ramp" -> {
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("x", "input"),
                        StackSLArg("low", "vec4(0.0)"),
                        StackSLArg("high", "vec4(1.0)")
                    ),
                    requestedArity ?: creativeArity(3)
                ) ?: return
                val (x, low, high) = args
                val denom = "max(abs(${ref(high)} - ${ref(low)}), vec4(0.00001))"
                push(expr("clamp((${ref(x)} - ${ref(low)}) / $denom, vec4(0.0), vec4(1.0))", args, token, "ramp"))
            }
            "tonemap" -> {
                requiredHelpers += "tonemap"
                unary(token, "tonemap") { "${options.prefix}_tonemap(${ref(it)})" }
            }
            "ryb", "ryb2rgb", "from-ryb" -> {
                requiredHelpers += "ryb2rgb"
                unary(token, "ryb to rgb") { "${options.prefix}_ryb2rgb(${ref(it)})" }
            }
            "ryb.c", "ryb2rgb.c", "from-ryb.c" -> {
                requiredHelpers += "ryb2rgbClamped"
                unary(token, "clamped ryb to rgb") { "${options.prefix}_ryb2rgb_c(${ref(it)})" }
            }
            "rgb2ryb", "to-ryb" -> {
                requiredHelpers += "rgb2ryb"
                unary(token, "rgb to ryb") { "${options.prefix}_rgb2ryb(${ref(it)})" }
            }
            "rgb2ryb.c", "to-ryb.c" -> {
                requiredHelpers += "rgb2rybClamped"
                unary(token, "clamped rgb to ryb") { "${options.prefix}_rgb2ryb_c(${ref(it)})" }
            }
            "oklab", "oklab2rgb", "from-oklab" -> {
                requiredHelpers += "oklab2rgb"
                unary(token, "oklab to rgb") { "${options.prefix}_oklab2rgb(${ref(it)})" }
            }
            "rgb2oklab", "to-oklab" -> {
                requiredHelpers += "rgb2oklab"
                unary(token, "rgb to oklab") { "${options.prefix}_rgb2oklab(${ref(it)})" }
            }

            "+", "add" -> arithmetic(token, "add", '+')
            "-", "sub" -> arithmetic(token, "subtract", '-')
            "*", "mul" -> arithmetic(token, "multiply", '*')
            "/", "div" -> {
                requiredHelpers += "safeDiv"
                binary(token, "safe divide") { a, b -> "${options.prefix}_safeDiv(${ref(a)}, ${ref(b)})" }
            }
            "mod" -> {
                requiredHelpers += "safeMod"
                binary(token, "safe mod") { a, b -> "${options.prefix}_safeMod(${ref(a)}, ${ref(b)})" }
            }
            "pow" -> binary(token, "pow") { a, b ->
                "pow(${ref(a)}, ${ref(b)})"
            }
            "pow.safe" -> binary(token, "safe pow") { a, b ->
                "pow(max(abs(${ref(a)}), vec4(0.00001)), ${ref(b)})"
            }
            "vmin", "minimum" -> {
                requiredHelpers += "reduce"
                unary(token, "component min") { "vec4(${options.prefix}_min4(${ref(it)}))" }
            }
            "min" -> {
                if (requestedAll || (requestedArity ?: 0) >= 3) {
                    val args = consumeBlastArgs(token, raw, requestedArity, requestedAll) ?: return
                    push(expr(blastReduceExpression(args, "min"), args, token, "$raw blast min"))
                    return
                }
                when (requestedArity ?: 2) {
                    1 -> {
                        requiredHelpers += "reduce"
                        unary(token, "component min") { "vec4(${options.prefix}_min4(${ref(it)}))" }
                    }
                    2 -> binary(token, "min") { a, b -> "min(${ref(a)}, ${ref(b)})" }
                    else -> unsupportedArity(token, raw, "min", requestedArity, setOf(1, 2))
                }
            }
            "vmax", "maximum" -> {
                requiredHelpers += "reduce"
                unary(token, "component max") { "vec4(${options.prefix}_max4(${ref(it)}))" }
            }
            "max" -> {
                if (requestedAll || (requestedArity ?: 0) >= 3) {
                    val args = consumeBlastArgs(token, raw, requestedArity, requestedAll) ?: return
                    push(expr(blastReduceExpression(args, "max"), args, token, "$raw blast max"))
                    return
                }
                when (requestedArity ?: 2) {
                    1 -> {
                        requiredHelpers += "reduce"
                        unary(token, "component max") { "vec4(${options.prefix}_max4(${ref(it)}))" }
                    }
                    2 -> binary(token, "max") { a, b -> "max(${ref(a)}, ${ref(b)})" }
                    else -> unsupportedArity(token, raw, "max", requestedArity, setOf(1, 2))
                }
            }
            "atan2" -> binary(token, "atan2") { y, x -> "atan(${ref(y)}, ${ref(x)})" }
            "dot" -> binary(token, "dot") { a, b -> "vec4(dot(${ref(a)}, ${ref(b)}))" }
            "distance2" -> binary(token, "distance2") { a, b -> "vec4(distance(${ref(a)}.xy, ${ref(b)}.xy))" }
            "distance3" -> binary(token, "distance3") { a, b -> "vec4(distance(${ref(a)}.xyz, ${ref(b)}.xyz))" }
            "distance" -> binary(token, "distance") { a, b -> "vec4(distance(${ref(a)}, ${ref(b)}))" }
            "cross" -> binary(token, "cross") { a, b -> "vec4(cross(${ref(a)}.xyz, ${ref(b)}.xyz), 1.0)" }
            "standoff", "standoff2", "standoff3" -> {
                requiredHelpers += "safeNormalize"
                standoff(word, token)
            }
            "rotate" -> rotate(token)
            "rotates" -> rotates(token)
            "tile" -> domain2(token, raw, requestedArity, "tile", "vec4(1.0)") { coord, scale ->
                "vec4(fract(${ref(coord)}.xy * ${ref(scale)}.xy), ${ref(coord)}.zw)"
            }
            "repeat" -> unary(token, "repeat") { "fract(${ref(it)})" }
            "polar" -> {
                requiredHelpers += "domain"
                unary(token, "polar") { "${options.prefix}_polar(${ref(it)})" }
            }
            "cart", "cartesian" -> {
                requiredHelpers += "domain"
                unary(token, "cartesian") { "${options.prefix}_cart(${ref(it)})" }
            }
            "twist" -> {
                requiredHelpers += "domain"
                domain2(token, raw, requestedArity, "twist", "vec4(6.283185307179586)") { coord, amount ->
                    "${options.prefix}_twist(${ref(coord)}, ${ref(amount)})"
                }
            }
            "spiral" -> {
                requiredHelpers += "domain"
                domain2(token, raw, requestedArity, "spiral", "vec4(6.283185307179586)") { coord, amount ->
                    "${options.prefix}_spiral(${ref(coord)}, ${ref(amount)})"
                }
            }
            "kaleido", "kaleidoscope" -> {
                requiredHelpers += "domain"
                domain2(token, raw, requestedArity, "kaleido", "vec4(6.0)") { coord, sectors ->
                    "${options.prefix}_kaleido(${ref(coord)}, ${ref(sectors)})"
                }
            }
            ">x", ">y", ">z", ">w" -> replaceLane(word[1], token)

            "lt", "<" -> compare(token, "lessThan")
            "lte", "<=" -> compare(token, "lessThanEqual")
            "gt", ">" -> compare(token, "greaterThan")
            "gte", ">=" -> compare(token, "greaterThanEqual")
            "eq", "=" -> compare(token, "equal")
            "neq", "!=", "<>" -> compare(token, "notEqual")
            "and" -> binary(token, "and") { a, b -> "min(step(vec4(0.5), abs(${ref(a)})), step(vec4(0.5), abs(${ref(b)})))" }
            "or" -> binary(token, "or") { a, b -> "max(step(vec4(0.5), abs(${ref(a)})), step(vec4(0.5), abs(${ref(b)})))" }
            "not" -> unary(token, "not") { "vec4(1.0) - step(vec4(0.5), abs(${ref(it)}))" }
            "xor", "bitxor" -> {
                requiredHelpers += "bits"
                binary(token, "xor") { a, b -> "${options.prefix}_xor(${ref(a)}, ${ref(b)})" }
            }
            "gray-code", "graycode", "gray-encode" -> {
                requiredHelpers += "bits"
                unary(token, "gray code") { "${options.prefix}_grayCode(${ref(it)})" }
            }
            "gray-decode", "ungray" -> {
                requiredHelpers += "bits"
                unary(token, "gray decode") { "${options.prefix}_grayDecode(${ref(it)})" }
            }
            "lfsr" -> {
                requiredHelpers += "bits"
                unary(token, "lfsr") { "${options.prefix}_lfsr(${ref(it)})" }
            }
            "bitcrush", "bit-crush" -> {
                requiredHelpers += "bits"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("value", "input"),
                        StackSLArg("bits", "vec4(4.0)")
                    ),
                    requestedArity ?: if (stack.size < 2) 1 else 2
                ) ?: return
                val (value, bits) = args
                push(expr("${options.prefix}_bitcrush(${ref(value)}, ${ref(bits)})", args, token, "bitcrush"))
            }

            "mix", "lerp", "mix.c", "lerp.c", "mix.sc", "lerp.sc" -> {
                val t = pop(token, "mix amount", "vec4(0.5)")
                val b = pop(token, "mix b", "vec4(1.0)")
                val a = pop(token, "mix a", "vec4(0.0)")
                val amount = when (word) {
                    "mix.c", "lerp.c" -> "clamp(${ref(t)}, vec4(0.0), vec4(1.0))"
                    "mix.sc", "lerp.sc" -> {
                        requiredHelpers += "softClamp01"
                        "${options.prefix}_softClamp01(${ref(t)})"
                    }
                    else -> ref(t)
                }
                val type = values[a].type.takeIf {
                    (word == "mix" || word == "lerp") && it != RawVec4 && it == values[b].type && values[t].type == RealInvariant
                }
                val mixed = if (type is ComplexSpin) "vec4(mix(${ref(a)}.xy, ${ref(b)}.xy, $amount.x), 0.0, 0.0)"
                    else "mix(${ref(a)}, ${ref(b)}, $amount)"
                push(expr(mixed, listOf(a, b, t), token, word, type = type))
            }
            "select", "if" -> {
                val condition = pop(token, "select condition", "vec4(0.0)")
                val trueValue = pop(token, "select true", "vec4(1.0)")
                val falseValue = pop(token, "select false", "vec4(0.0)")
                val mask = "step(vec4(0.5), abs(${ref(condition)}))"
                push(expr("mix(${ref(falseValue)}, ${ref(trueValue)}, $mask)", listOf(falseValue, trueValue, condition), token, "select"))
            }
            "step" -> {
                val x = pop(token, "step x", "input")
                val edge = pop(token, "step edge", "vec4(0.5)")
                push(expr("step(${ref(edge)}, ${ref(x)})", listOf(edge, x), token, "step"))
            }
            "smoothstep" -> {
                val x = pop(token, "smoothstep x", "input")
                val edge1 = pop(token, "smoothstep high", "vec4(0.75)")
                val edge0 = pop(token, "smoothstep low", "vec4(0.25)")
                push(expr("smoothstep(${ref(edge0)}, ${ref(edge1)}, ${ref(x)})", listOf(edge0, edge1, x), token, "smoothstep"))
            }

            "noise", "perlin" -> {
                requiredHelpers += "noise"
                unary(token, "noise") { "vec4(${options.prefix}_noise(${ref(it)}.xy + ${ref(it)}.zw * 0.07))" }
            }
            "fbm" -> {
                requiredHelpers += "fbm"
                unary(token, "fbm") { "vec4(${options.prefix}_fbm(${ref(it)}.xy + ${ref(it)}.zw * 0.07))" }
            }

            // The volumetric family. Unlike `noise`/`fbm` above, these read `input.xyz` (and
            // `.xyzw`) as a real coordinate rather than folding z into x at 1/14 weight, and their
            // fbm divides by the accumulated amplitude so the range is exactly [0,1). See
            // VolumetricNoise.kt for why they carry their own hashes.
            "noise3" -> {
                requiredHelpers += "noise3"
                unary(token, "noise3") { "vec4(${options.prefix}_noise3(${ref(it)}.xyz))" }
            }
            "noise4" -> {
                requiredHelpers += "noise4"
                unary(token, "noise4") { "vec4(${options.prefix}_noise4(${ref(it)}))" }
            }
            "fbm3" -> {
                requiredHelpers += "fbm3"
                val args = fractalArgs(token, raw, requestedArity, "p") ?: return
                val (p, octaves, lacunarity, gain) = args
                push(
                    expr(
                        "vec4(${options.prefix}_fbm3(${ref(p)}.xyz, ${ref(octaves)}.x, " +
                            "${ref(lacunarity)}.x, ${ref(gain)}.x))",
                        args, token, "fbm3"
                    )
                )
            }
            "fbm4" -> {
                requiredHelpers += "fbm4"
                val args = fractalArgs(token, raw, requestedArity, "p") ?: return
                val (p, octaves, lacunarity, gain) = args
                push(
                    expr(
                        "vec4(${options.prefix}_fbm4(${ref(p)}, ${ref(octaves)}.x, " +
                            "${ref(lacunarity)}.x, ${ref(gain)}.x))",
                        args, token, "fbm4"
                    )
                )
            }
            "curl3" -> {
                requiredHelpers += "curl3"
                val args = knobArgs(
                    token, raw, requestedArity, "curl3 epsilon", CURL_EPSILON_DEFAULT, CURL_OCTAVES_DEFAULT
                ) ?: return
                val (p, epsilon, octaves) = args
                push(
                    expr(
                        "vec4(${options.prefix}_curl3(${ref(p)}.xyz, ${ref(epsilon)}.x, " +
                            "${ref(octaves)}.x, $FRACTAL_LACUNARITY_DEFAULT, $FRACTAL_GAIN_DEFAULT), 0.0)",
                        args, token, "curl3"
                    )
                )
            }
            "fbmd3" -> {
                requiredHelpers += "fbmd3"
                val args = knobArgs(token, raw, requestedArity, "fbmd3 epsilon", GRADIENT_EPSILON_DEFAULT) ?: return
                val (p, epsilon, octaves) = args
                push(
                    expr(
                        "${options.prefix}_fbmd3(${ref(p)}.xyz, ${ref(epsilon)}.x, " +
                            "${ref(octaves)}.x, $FRACTAL_LACUNARITY_DEFAULT, $FRACTAL_GAIN_DEFAULT)",
                        args, token, "fbmd3"
                    )
                )
            }
            "warp3" -> {
                requiredHelpers += "warp3"
                val args = knobArgs(token, raw, requestedArity, "warp3 strength", WARP_STRENGTH_DEFAULT) ?: return
                val (p, strength, octaves) = args
                push(
                    expr(
                        "vec4(${options.prefix}_warp3(${ref(p)}.xyz, ${ref(strength)}.x, " +
                            "${ref(octaves)}.x, $FRACTAL_LACUNARITY_DEFAULT, $FRACTAL_GAIN_DEFAULT))",
                        args, token, "warp3"
                    )
                )
            }
            "worley3", "voronoi3" -> {
                requiredHelpers += "worley3"
                unary(token, "worley3") { "${options.prefix}_worley3(${ref(it)}.xyz)" }
            }
            "pulse" -> {
                requiredHelpers += "pulse"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("x", "input"),
                        StackSLArg("center", "vec4(0.5)"),
                        StackSLArg("width", "vec4(0.08)")
                    ),
                    requestedArity ?: if (stack.size < 3) 1 else 3
                ) ?: return
                val (x, center, width) = args
                push(expr("${options.prefix}_pulse(${ref(x)}, ${ref(center)}, ${ref(width)})", args, token, "pulse"))
            }
            "fm" -> {
                requiredHelpers += "fm"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("phase", "input"),
                        StackSLArg("carrier", "input"),
                        StackSLArg("modulator", "vec4(1.0)")
                    ),
                    requestedArity ?: if (stack.size < 3) 1 else 3
                ) ?: return
                val (phase, carrier, modulator) = args
                push(expr("${options.prefix}_fm(${ref(phase)}, ${ref(carrier)}, ${ref(modulator)})", args, token, "fm"))
            }
            "fmchirp" -> {
                requiredHelpers += "fmchirp"
                val arity = requestedArity ?: if (stack.size < 9) 1 else 9
                val params = if (arity == 8) {
                    val args = consumeArityArgs(
                        token,
                        raw,
                        listOf(
                            StackSLArg("freq", "vec4(0.0)"),
                            StackSLArg("mod", "vec4(0.0)"),
                            StackSLArg("modPhase", "vec4(0.0)"),
                            StackSLArg("phase", "vec4(0.0)"),
                            StackSLArg("chirp", "vec4(0.0)"),
                            StackSLArg("modChirp", "vec4(0.0)"),
                            StackSLArg("inputPow", "vec4(1.0)"),
                            StackSLArg("outputPow", "vec4(1.0)")
                        ),
                        8
                    ) ?: return
                    listOf(inputExpr(token, "$raw implicit x") { "vec4($it.x)" }) + args
                } else {
                    consumeArityArgs(
                        token,
                        raw,
                        listOf(
                            StackSLArg("x", "input"),
                            StackSLArg("freq", "vec4(0.0)"),
                            StackSLArg("mod", "vec4(0.0)"),
                            StackSLArg("modPhase", "vec4(0.0)"),
                            StackSLArg("phase", "vec4(0.0)"),
                            StackSLArg("chirp", "vec4(0.0)"),
                            StackSLArg("modChirp", "vec4(0.0)"),
                            StackSLArg("inputPow", "vec4(1.0)"),
                            StackSLArg("outputPow", "vec4(1.0)")
                        ),
                        arity
                    ) ?: return
                }
                push(
                    expr(
                        "${options.prefix}_fmchirp(${params.joinToString(", ") { ref(it) }})",
                        params,
                        token,
                        raw
                    )
                )
            }
            "palette", "cos-palette", "cosine-palette" -> {
                requiredHelpers += "palette"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("t", "input"),
                        StackSLArg("a", "vec4(0.50, 0.50, 0.50, 1.00)"),
                        StackSLArg("b", "vec4(0.50, 0.50, 0.50, 0.00)"),
                        StackSLArg("c", "vec4(1.00, 1.00, 1.00, 1.00)"),
                        StackSLArg("d", "vec4(0.00, 0.10, 0.20, 0.00)")
                    ),
                    requestedArity ?: if (stack.size < 5) 1 else 5
                ) ?: return
                val (t, a, b, c, d) = args
                push(expr("${options.prefix}_palette(${ref(t)}, ${ref(a)}, ${ref(b)}, ${ref(c)}, ${ref(d)})", args, token, "cosine palette"))
            }
            "saturation", "sat-color" -> {
                requiredHelpers += "saturation"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("color", "input"),
                        StackSLArg("amount", "vec4(1.0)")
                    ),
                    requestedArity ?: if (stack.size < 2) 1 else 2
                ) ?: return
                val (color, amount) = args
                push(expr("${options.prefix}_saturation(${ref(color)}, ${ref(amount)}.x)", args, token, "saturation"))
            }
            "contrast" -> {
                requiredHelpers += "contrast"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("color", "input"),
                        StackSLArg("amount", "vec4(1.2)")
                    ),
                    requestedArity ?: if (stack.size < 2) 1 else 2
                ) ?: return
                val (color, amount) = args
                push(expr("${options.prefix}_contrast(${ref(color)}, ${ref(amount)})", args, token, "contrast"))
            }
            "grade" -> {
                requiredHelpers += "grade"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("color", "input"),
                        StackSLArg("lift", "vec4(0.0)"),
                        StackSLArg("gain", "vec4(1.0)"),
                        StackSLArg("gamma", "vec4(1.0)")
                    ),
                    requestedArity ?: if (stack.size < 4) 1 else 4
                ) ?: return
                val (color, lift, gain, gamma) = args
                push(expr("${options.prefix}_grade(${ref(color)}, ${ref(lift)}, ${ref(gain)}, ${ref(gamma)})", args, token, "grade"))
            }
            "alpha", "alpha.c", "alpha.sc" -> {
                val range = pop(token, "alpha range", "vec4(4.0)")
                val modulation = pop(token, "alpha modulation", "vec4(0.0)")
                val baseAlpha = pop(token, "alpha base", "vec4(0.08)")
                val helper = when (word) {
                    "alpha.c" -> {
                        requiredHelpers += "alphaClamped"
                        "${options.prefix}_alpha_c"
                    }
                    "alpha.sc" -> {
                        requiredHelpers += "alphaSoft"
                        requiredHelpers += "softClamp01"
                        "${options.prefix}_alpha_sc"
                    }
                    else -> {
                        requiredHelpers += "alpha"
                        "${options.prefix}_alpha"
                    }
                }
                push(expr("$helper(${ref(baseAlpha)}, ${ref(modulation)}, ${ref(range)})", listOf(baseAlpha, modulation, range), token, word))
            }
            "ema", "ema.c", "ema.sc" -> {
                requiredHelpers += "ema"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("current", "input"),
                        StackSLArg("previous", "input"),
                        StackSLArg("alpha", "vec4(0.08)")
                    ),
                    requestedArity ?: if (stack.size < 3) 1 else 3
                ) ?: return
                val (current, previous, alpha) = args
                val alphaExpression = when (word) {
                    "ema.c" -> "clamp(${ref(alpha)}, vec4(0.0), vec4(1.0))"
                    "ema.sc" -> {
                        requiredHelpers += "softClamp01"
                        "${options.prefix}_softClamp01(${ref(alpha)})"
                    }
                    else -> ref(alpha)
                }
                push(expr("${options.prefix}_ema(${ref(current)}, ${ref(previous)}, $alphaExpression)", args, token, word))
            }
            "ema-diff", "diff-ema", "dema", "ema-diff.c", "diff-ema.c", "dema.c", "ema-diff.sc", "diff-ema.sc", "dema.sc" -> {
                requiredHelpers += "ema"
                val args = consumeArityArgs(
                    token,
                    raw,
                    listOf(
                        StackSLArg("current", "input"),
                        StackSLArg("previous", "input"),
                        StackSLArg("alpha", "vec4(0.08)")
                    ),
                    requestedArity ?: if (stack.size < 3) 1 else 3
                ) ?: return
                val (current, previous, alpha) = args
                val alphaExpression = when (word) {
                    "ema-diff.c", "diff-ema.c", "dema.c" -> "clamp(${ref(alpha)}, vec4(0.0), vec4(1.0))"
                    "ema-diff.sc", "diff-ema.sc", "dema.sc" -> {
                        requiredHelpers += "softClamp01"
                        "${options.prefix}_softClamp01(${ref(alpha)})"
                    }
                    else -> ref(alpha)
                }
                push(expr("(${ref(current)} - ${options.prefix}_ema(${ref(current)}, ${ref(previous)}, $alphaExpression))", args, token, word))
            }
            "sample", "sample0", "sample1", "sample2", "sample3",
            "sample.w", "sample0.w", "sample1.w", "sample2.w", "sample3.w",
            "sample-abs", "sample0-abs", "sample1-abs", "sample2-abs", "sample3-abs",
            "sample-abs.w", "sample0-abs.w", "sample1-abs.w", "sample2-abs.w", "sample3-abs.w",
            "prev", "state", "gather", "gather0", "gather1", "gather2", "gather3",
            "gather.w", "gather0.w", "gather1.w", "gather2.w", "gather3.w" -> sampleWord(word, token)
            "texelsize", "texel-size", "texture-size", "texturesize",
            "texelsize0", "texel-size0", "texture-size0", "texturesize0",
            "texelsize1", "texel-size1", "texture-size1", "texturesize1",
            "texelsize2", "texel-size2", "texture-size2", "texturesize2",
            "texelsize3", "texel-size3", "texture-size3", "texturesize3" -> samplerSizeWord(word, token)
            "crosssample", "cross-sample",
            "crosssample.r", "crosssample.g", "crosssample.b", "crosssample.a",
            "cross-sample.r", "cross-sample.g", "cross-sample.b", "cross-sample.a",
            "rcrosssample", "r-cross-sample",
            "rcrosssample.r", "rcrosssample.g", "rcrosssample.b", "rcrosssample.a",
            "r-cross-sample.r", "r-cross-sample.g", "r-cross-sample.b", "r-cross-sample.a" -> neighborhoodSampleWord(word, token)
            "laplace", "laplacian", "blur", "blur5", "blur9", "sobel", "gradient",
            "gradient.r", "gradient.g", "gradient.b", "gradient.a",
            "divergence", "curl" -> neighborhoodFieldWord(word, token, raw, requestedArity)
            "phacelle", "directional-noise", "directionalnoise" -> phacelleNoiseWord(word, token, raw, requestedArity)
            "qnoise", "phnoise" -> quadratureNoiseWord(word, token, raw, requestedArity)
            "phrot" -> {
                requiredHelpers += "phrot"
                binary(token, "phrot") { q, turns -> "${options.prefix}_phrot(${ref(q)}, ${ref(turns)}.x)" }
            }

            else -> {
                if (rawWord in localMarks) {
                    push(localMarks.getValue(rawWord))
                } else if (definitions[rawWord] != null) {
                    callDefinition(rawWord, token)
                } else {
                    errorOrWarning(token, "Unknown StackSL word '$raw'.")
                }
            }
        }
    }

    private fun currentInputId(): Int = inputStack.lastOrNull() ?: leaf(options.inputName, null, "function input")

    private fun inputExpr(token: Token, note: String, source: InputSource? = null, build: (String) -> String): Int {
        val input = currentInputId()
        val expression = build(ref(input))
        if (expression == ref(input) && (options.semanticTypes || values[input].leaf)) return input
        return expr(expression, listOf(input), token, note, inputSource = source.takeIf { input == inputStack.first() })
    }

    private fun processSemanticWord(word: String, token: Token): Boolean {
        when {
            word == "assume-r0" -> assumeInput(token, RealInvariant)
            assumeSpinWord.matches(word) -> {
                val weight = word.removePrefix("assume-c").toIntOrNull()
                if (weight == null) errorOrWarning(token, "Complex spin weight is outside the signed 32-bit range.")
                else assumeInput(token, ComplexSpin(weight))
            }
            word == "as-raw" -> {
                val value = pop(token, word)
                push(expr(ref(value), listOf(value), token, word, type = RawVec4))
            }
            word == "i" -> push(leaf("vec4(0.0, 1.0, 0.0, 0.0)", token, word, type = ComplexSpin(0)))
            word in complexUnaryWords -> complexUnary(token, word)
            word == "tanh" -> unary(token, word, preserveReal = true) { "tanh(${ref(it)})" }
            word == "cis" || word == "to-complex" -> constructComplex(token, word)
            else -> return false
        }
        return true
    }

    private fun complexUnary(token: Token, word: String) {
        val value = pop(token, word)
        val type = values[value].type
        if (type !is ComplexSpin) {
            errorOrWarning(token, "Word '$word' expects a complex value, found $type.")
            return
        }
        val v = ref(value)
        val (resultType, expression) = when (word) {
            "conj" -> (checkedSpin(-type.weight.toLong(), token) ?: return) to "vec4($v.x, -$v.y, 0.0, 0.0)"
            "norm2" -> RealInvariant to "vec4(dot($v.xy, $v.xy))"
            else -> {
                if (type.weight != 0) {
                    errorOrWarning(token, "Cannot read '$word' from $type as an invariant. " +
                        "Its coordinates depend on the reference frame. Use norm2 for an invariant or as-raw for lane access.")
                    return
                }
                val lane = if (word == "real" || word == ".re") 'x' else 'y'
                RealInvariant to "vec4($v.$lane)"
            }
        }
        push(expr(expression, listOf(value), token, word, type = resultType))
    }

    private fun constructComplex(token: Token, word: String) {
        val value = pop(token, word)
        val type = values[value].type
        if (type != RealInvariant) {
            errorOrWarning(token, "Word '$word' expects RealInvariant, found $type.")
            return
        }
        val x = "${ref(value)}.x"
        val expression = if (word == "cis") "vec4(cos($x), sin($x), 0.0, 0.0)" else "vec4($x, 0.0, 0.0, 0.0)"
        push(expr(expression, listOf(value), token, word, type = ComplexSpin(0)))
    }

    private fun assumeInput(token: Token, type: StackSLSemanticType) {
        val value = pop(token, "input assumption")
        val source = values[value].inputSource
        if (source == null) {
            errorOrWarning(token, "Cannot assume $type for ${values[value].type} from '${values[value].note}'. " +
                "Apply '${token.text}' to a direct input, p, uv, time or an unindexed ?host read.")
            return
        }
        val externalName = source.name.removePrefix("?").substringBefore('.')
        if (source.kind == InputSourceKind.EXTERNAL &&
            (externalName == options.inputName || externalName == options.wires.arrayName ||
                externalName.startsWith("_${options.prefix}_"))) {
            errorOrWarning(token, "Input '${source.name}' overlaps a StackSL-generated name. Choose a different host name or prefix.")
            return
        }
        if (source.kind == InputSourceKind.TIME && type is ComplexSpin) {
            errorOrWarning(token, "The time input has one real coordinate. Use assume-r0 to declare it invariant.")
            return
        }
        val complex = type is ComplexSpin
        val name = when (source.kind) {
            InputSourceKind.XY, InputSourceKind.CENTERED_XY -> source.name + if (complex) ".xy" else ".x"
            else -> source.name
        }
        val v = ref(value)
        val expression = if (complex) "vec4($v.xy, 0.0, 0.0)" else "vec4($v.x)"
        push(expr(expression, listOf(value), token, "input assumption", type = type,
            assumption = StackSLInputAssumption(name, type)))
    }

    private fun analyzeSemantics(result: Int): StackSLSemanticAnalysis {
        val visited = mutableSetOf<Int>()
        val assumptions = linkedSetOf<StackSLInputAssumption>()
        val reasons = linkedSetOf<String>()
        fun visit(id: Int) {
            if (!visited.add(id)) return
            val value = values[id]
            if (value.type == RawVec4) reasons += "Unverified value from '${value.token?.text ?: value.note}'."
            if (value.assumption != null) assumptions += value.assumption
            else value.deps.forEach(::visit)
        }
        visit(result)
        if (channelWrites.isNotEmpty()) {
            reasons += "Store channel writes change the returned lanes."
            channelWrites.values.forEach(::visit)
        }
        if (externalWrites.isNotEmpty()) {
            reasons += "External writes have no rotation contract."
            externalWrites.forEach { visit(it.second) }
        }
        if (diagnostics.any { it.severity == StackSLSeverity.ERROR }) reasons += "Compilation has errors."

        // input.xy and p.xy use the same host lanes, with different centers of rotation.
        val conflicting = assumptions.groupBy {
            if (it.source.startsWith("input.") || it.source.startsWith("p.")) "input.xy" else it.source
        }.values.any { contracts ->
            contracts.size > 1 && contracts.any { (it.type as? ComplexSpin)?.weight?.let { weight -> weight != 0 } == true }
        }
        if (conflicting) reasons += "Overlapping inputs have different rotation contracts."
        val outputType = if (channelWrites.isEmpty()) values[result].type else RawVec4
        return StackSLSemanticAnalysis(outputType, assumptions.toList(), reasons.toList())
    }

    private fun storeValue(token: Token): Int {
        val sampler = options.sampleTextures.firstOrNull()
        if (sampler == null) {
            errorOrWarning(token, "Store words need at least one sample texture.")
            return leaf("vec4(0.0)", token, "missing store")
        }
        requiredSamplerIndices += 0
        requiredHelpers += "sample"
        val base = currentInputId()
        val offset = leaf("vec4(0.0)", token, "store zero offset")
        return expr(
            "${options.prefix}_sample(${sampler.emittedName}, ${ref(base)}, ${ref(offset)})",
            listOf(base, offset),
            token,
            "store read"
        )
    }

    private fun readStoreChannel(channel: Int, token: Token) {
        val store = storeValue(token)
        val swizzle = "xyzw"[channel]
        push(expr("vec4(${ref(store)}.$swizzle)", listOf(store), token, "store read $swizzle"))
    }

    private fun writeStoreChannel(channel: Int, token: Token) {
        val value = pop(token, "store write ${"xyzw"[channel]}", "vec4(0.0)")
        requireRaw(token, listOf(value))
        channelWrites[channel] = value
    }

    private fun callDefinition(word: String, token: Token) {
        val definition = definitions.getValue(word)
        if (functionWord == word || word in inlineCallStack) {
            errorOrWarning(token, "Recursive StackSL definition '${definition.name}' is not valid GLSL.")
            return
        }
        calls += definition.name.lowercase(Locale.US)
        val callInput = pop(token, "function input", "input")
        val callerStack = stack.toList()
        val callerMarks = linkedMapOf<String, Int>().also { it.putAll(localMarks) }
        stack.clear()
        stack += callerStack
        stack += callInput
        localMarks.clear()
        inputStack += callInput
        inlineCallStack += word
        val callerScope = randomScopes.last()
        randomScopes += RandomScope(mixRandomStream(callerScope.stream, callerScope.next++, randomNameSalt(word)))
        val result: Int
        val remainder: List<Int>
        try {
            definition.body.forEach { process(it) }
            result = lastValueOnStack() ?: callInput
            val next = stack.toMutableList()
            val resultIndex = next.indexOfLast { it == result && !isWordReference(it) }
            if (resultIndex >= 0) next.removeAt(resultIndex)
            remainder = next.toList()
            // A definition is net zero on the stack: it consumes its input and leaves one result.
            // Anything else silently feeds the wrong operand to whatever runs next, so it is refused.
            // Word references are left out of the comparison: a definition that `apply`s one its
            // caller pushed is consuming an argument, which is the point of passing it.
            val callerValues = callerStack.filterNot { isWordReference(it) }
            val remainderValues = remainder.filterNot { isWordReference(it) }
            if (remainderValues != callerValues && token !== entrypointCall) {
                val extra = remainderValues.size - callerValues.size
                val copies = definition.body.filter { it.text.startsWith("=") && it.text.length > 1 }
                diagnostics += StackSLDiagnostic(
                    if (options.tolerant) StackSLSeverity.WARNING else StackSLSeverity.ERROR,
                    "Definition '${definition.name}' is unbalanced, not net zero on the stack: called here it " +
                        (if (extra > 0) "leaves $extra extra value(s)" else "takes ${-extra} value(s) from its caller") +
                        ", so whatever runs next gets the wrong operand." +
                        (copies.firstOrNull()?.let { " `${it.text}` copies the top; open with `>${it.text.drop(1)}` to move it instead." } ?: ""),
                    definition.location,
                    definition.name,
                )
            }
        } finally {
            randomScopes.removeAt(randomScopes.lastIndex)
            inlineCallStack.removeAt(inlineCallStack.lastIndex)
            inputStack.removeAt(inputStack.lastIndex)
            stack.clear()
            localMarks.clear()
            localMarks += callerMarks
        }
        stack += remainder
        push(result)
    }

    private fun pushWordReference(name: String, token: Token) {
        val word = name.lowercase(Locale.US)
        if (definitions[word] == null && !options.isBuiltin(word)) {
            errorOrWarning(token, "Unknown StackSL word reference '$name'.")
            return
        }
        push(wordReference(word, token))
    }

    private fun applyWordReference(token: Token) {
        if (stack.isEmpty()) {
            warn(token, "Word '${token.text}' did not find a word reference or input value; using default input.")
            push(defaultValue(token, "apply input", 0, "input", wrapWarning = false))
            return
        }

        val top = stack.last()
        val pair = if (isWordReference(top)) {
            stack.removeAt(stack.lastIndex) to pop(token, "apply input", "input")
        } else if (stack.size >= 2 && isWordReference(stack[stack.lastIndex - 1])) {
            val value = stack.removeAt(stack.lastIndex)
            stack.removeAt(stack.lastIndex) to value
        } else {
            val value = pop(token, "apply input", "input")
            warn(token, "Word '${token.text}' did not find a word reference; leaving its input unchanged.")
            push(value)
            return
        }

        val reference = wordReference(pair.first)
        val input = pair.second
        push(applyReferencedWord(reference, input, token))
    }

    private fun applyReferencedWord(reference: StackSLWordReference, input: Int, token: Token): Int {
        val word = reference.word
        definitions[word]?.let { definition ->
            if (functionWord == word || word in inlineCallStack) {
                errorOrWarning(token, "Recursive StackSL definition '${definition.name}' is not valid GLSL.")
                return input
            }
            calls += definition.name.lowercase(Locale.US)
            val callerStack = stack.toList()
            val callerMarks = linkedMapOf<String, Int>().also { it.putAll(localMarks) }
            stack.clear()
            stack += input
            localMarks.clear()
            inputStack += input
            inlineCallStack += word
            return try {
                definition.body.forEach { process(it) }
                if (options.semanticTypes && (stack.size != 1 || isWordReference(stack.single()))) {
                    errorOrWarning(token, "Definition '${definition.name}' must leave one value when used with apply.")
                }
                lastValueOnStack() ?: input
            } finally {
                inlineCallStack.removeAt(inlineCallStack.lastIndex)
                inputStack.removeAt(inputStack.lastIndex)
                stack.clear()
                stack += callerStack
                localMarks.clear()
                localMarks += callerMarks
            }
        }

        if (!options.isBuiltin(word)) {
            errorOrWarning(reference.token ?: token, "Unknown StackSL word reference '${reference.word}'.")
            return input
        }

        val callerStack = stack.toList()
        val callerMarks = linkedMapOf<String, Int>().also { it.putAll(localMarks) }
        stack.clear()
        stack += input
        inputStack += input
        return try {
            process(Token(word, reference.token?.location ?: token.location))
            lastValueOnStack() ?: input
        } finally {
            inputStack.removeAt(inputStack.lastIndex)
            stack.clear()
            stack += callerStack
            localMarks.clear()
            localMarks += callerMarks
        }
    }

    private fun constantFloat(number: String, token: Token?, note: String): String {
        return options.wires.ref(number, token, note)
    }

    private fun constantVec(number: String, token: Token?, note: String): Int {
        if (options.semanticTypes && number.toFloatOrNull()?.isFinite() != true && token != null) {
            errorOrWarning(token, "Number must be a finite GLSL float in a typed program.")
        }
        val zero = options.semanticTypes && !options.wires.enabled && number.toBigDecimalOrNull()?.signum() == 0
        val emitted = constantFloat(number, token, note)
        val assumption = if (options.semanticTypes && options.wires.enabled) StackSLInputAssumption(emitted, RealInvariant) else null
        return realConstant(emitted, token, note, zero, assumption)
    }

    private fun realConstant(
        number: String, token: Token?, note: String, literalZero: Boolean = false,
        assumption: StackSLInputAssumption? = null
    ): Int {
        return leaf("vec4($number)", token, note, type = if (options.semanticTypes) RealInvariant else RawVec4,
            literalZero = literalZero, assumption = assumption)
    }

    private fun pushNumberModifier(parsed: ParsedModifierChain, token: Token) {
        val modifier = parsed.stages.firstOrNull()?.modifier ?: "modifier"
        val amount = constantFloat(parsed.amount ?: "1.0", token, "$modifier amount")
        val factor = modifierChainFactor(parsed, token, null)
        push(leaf("(vec4($amount) * $factor)", token, "$modifier modifier number"))
    }

    private fun applyTopModifier(parsed: ParsedModifierChain, token: Token) {
        val modifier = parsed.stages.firstOrNull()?.modifier ?: "modifier"
        val value = pop(token, "${token.text} source", "vec4(1.0)")
        val valueRef = ref(value)
        val expression = if (parsed.mode == "]") {
            modifierChainFactor(parsed, token, valueRef)
        } else {
            val factor = modifierChainFactor(parsed, token, null)
            "($valueRef * $factor)"
        }
        push(expr(expression, listOf(value), token, "top modifier $modifier"))
    }

    private fun modifierChainFactor(parsed: ParsedModifierChain, token: Token, initialDriver: String?): String {
        var factor = modifierFactor(parsed.stages.first(), token, initialDriver)
        parsed.stages.drop(1).forEach { stage ->
            factor = modifierFactor(stage, token, factor)
        }
        return factor
    }

    private fun modifierFactor(stage: ParsedModifierStage, token: Token, driver: String?): String {
        val modifier = stage.modifier
        val frequency = stage.frequency?.let { constantFloat(it, token, "$modifier frequency") }
            ?: if (modifier == "q") "8.0" else "1.0"
        val phaseOffset = stage.phase?.let { constantFloat(it, token, "$modifier phase") } ?: "0.0"
        val duty = stage.duty?.let { constantFloat(it, token, "$modifier duty") } ?: "0.5"
        val scalarDriver = if (driver != null) "$driver.x" else "${options.inputName}.w"
        val coordDriver = if (driver != null) "$driver.xy" else "${options.inputName}.xy"
        val hashDriver = if (driver != null) "$driver.w" else "${options.inputName}.z"
        val centered = if (driver != null) "($coordDriver)" else "($coordDriver - vec2(0.5))"

        fun scalarFactor(expression: String): String = "vec4($expression)"
        fun affine(expression: String): String = "(($expression) * $frequency + $phaseOffset)"
        fun quantize(value: String): String {
            val steps = "max(abs($frequency), 2.0) - 1.0"
            return "(floor(clamp($value, vec4(0.0), vec4(1.0)) * vec4($steps) + vec4(0.5)) / vec4($steps))"
        }

        when (modifier) {
            "t" -> return scalarFactor(scalarDriver)
            "r" -> return "vec4(${if (driver != null) "$driver.x" else "1.0"}, 0.0, 0.0, 0.0)"
            "g" -> return "vec4(0.0, ${if (driver != null) "$driver.x" else "1.0"}, 0.0, 0.0)"
            "b" -> return "vec4(0.0, 0.0, ${if (driver != null) "$driver.x" else "1.0"}, 0.0)"
            "a" -> return "vec4(0.0, 0.0, 0.0, ${if (driver != null) "$driver.x" else "1.0"})"
            "q" -> return quantize(driver ?: scalarFactor(scalarDriver))
            "x" -> return scalarFactor(affine("$coordDriver.x"))
            "y" -> return scalarFactor(affine("$coordDriver.y"))
            "cx" -> return scalarFactor(affine("$centered.x"))
            "cy" -> return scalarFactor(affine("$centered.y"))
            "hash" -> return scalarFactor(affine(hashDriver))
            "rad" -> return scalarFactor(affine("length($centered)"))
            "ang" -> return scalarFactor("fract(${affine("(atan($centered.y, $centered.x) / 6.283185307179586 + 0.5)")})")
        }

        val phase = "($scalarDriver * $frequency + $phaseOffset)"
        val cycle = "fract($phase / 6.283185307179586)"
        when (modifier) {
            "c" -> return scalarFactor("((cos($phase) + 1.0) * 0.5)")
            "s" -> return scalarFactor("((sin($phase) + 1.0) * 0.5)")
            "sq" -> return scalarFactor("step(0.0, sin($phase))")
            "saw" -> return scalarFactor(cycle)
            "tri" -> return scalarFactor("(1.0 - abs($cycle * 2.0 - 1.0))")
            "pulse" -> return scalarFactor("(1.0 - step(clamp($duty, 0.0, 1.0), $cycle))")
            "sh" -> {
                requiredHelpers += "valueNoise"
                return scalarFactor("${options.prefix}_hash11(floor($phase))")
            }
            "n" -> {
                requiredHelpers += "valueNoise"
                return scalarFactor("${options.prefix}_valueNoise1($phase)")
            }
            "j" -> {
                requiredHelpers += "valueNoise"
                return scalarFactor("${options.prefix}_hash11(floor($phase))")
            }
        }

        val coords = "($coordDriver * $frequency + vec2($phaseOffset))"
        when (modifier) {
            "wx" -> return scalarFactor("((sin(($coordDriver.x * $frequency) * 6.283185307179586 + $phaseOffset) + 1.0) * 0.5)")
            "wy" -> return scalarFactor("((sin(($coordDriver.y * $frequency) * 6.283185307179586 + $phaseOffset) + 1.0) * 0.5)")
            "wr" -> return scalarFactor("((sin((length($centered) * $frequency) * 6.283185307179586 + $phaseOffset) + 1.0) * 0.5)")
            "wa" -> return scalarFactor("((sin(((atan($centered.y, $centered.x) / 6.283185307179586 + 0.5) * $frequency) * 6.283185307179586 + $phaseOffset) + 1.0) * 0.5)")
            "noise" -> {
                requiredHelpers += "noise"
                return scalarFactor("${options.prefix}_noise($coords)")
            }
            "fbm" -> {
                requiredHelpers += "fbm"
                return scalarFactor("${options.prefix}_fbm($coords)")
            }
            "grain" -> {
                requiredHelpers += "noise"
                return scalarFactor("${options.prefix}_hash21($coords + vec2(${options.inputName}.w))")
            }
        }

        errorOrWarning(token, "Unknown StackSL modifier '$modifier'.")
        return "vec4(1.0)"
    }

    private fun pushNumberRange(start: String, end: String, token: Token) {
        val a = start.toDoubleOrNull() ?: 0.0
        val b = end.toDoubleOrNull() ?: a
        val parts = (0 until 4).map { index ->
            val value = a + (b - a) * index / 3.0
            constantFloat(value.formatFloat(), token, "range vector")
        }
        push(leaf("vec4(${parts.joinToString(", ")})", token, "range vector"))
    }

    private fun copyLocalMark(name: String, token: Token) {
        localMarks[name.lowercase(Locale.US)] = peekItemOrDefault(token, "mark $name")
    }

    private fun moveLocalMark(name: String, token: Token) {
        localMarks[name.lowercase(Locale.US)] = popItemOrDefault(token, "mark $name", "input")
    }

    private fun readLocalMark(name: String, token: Token) {
        val key = name.lowercase(Locale.US)
        val value = localMarks[key]
        if (value != null) {
            push(value)
        } else if (key in setOf("x", "y", "z", "w")) {
            errorOrWarning(
                token,
                "No mark '$name' can exist: `>$name` is the word that replaces the $name lane of a value, not a " +
                    "mark write, so `<$name` has nothing to read. Give the mark another name.",
            )
        } else {
            errorOrWarning(token, "Unknown StackSL local mark '$name'.")
        }
    }

    private fun shouldReduceTop(): Boolean {
        val valueItems = stack.filterNot(::isWordReference)
        if (valueItems.size == 1) return true
        if (valueItems.size == 2) {
            val bottom = values[valueItems[0]]
            return bottom.leaf && bottom.note == "function input"
        }
        return false
    }

    private fun explicitStackDepth(): Int {
        val valueItems = stack.filterNot(::isWordReference)
        val first = valueItems.firstOrNull()?.let { values[it] }
        return if (first != null && first.leaf && first.note == "function input") {
            valueItems.size - 1
        } else {
            valueItems.size
        }
    }

    private fun creativeArity(maxArity: Int): Int = explicitStackDepth().coerceIn(1, maxArity)

    private fun shaping2(
        token: Token,
        word: String,
        requestedArity: Int?,
        note: String,
        defaultAmount: String,
        build: (Int, Int) -> String
    ) {
        val args = consumeArityArgs(
            token,
            word,
            listOf(
                StackSLArg("value", "input"),
                StackSLArg("amount", defaultAmount)
            ),
            requestedArity ?: creativeArity(2)
        ) ?: return
        val (value, amount) = args
        push(expr(build(value, amount), args, token, note))
    }

    private fun domain2(
        token: Token,
        word: String,
        requestedArity: Int?,
        note: String,
        defaultAmount: String,
        build: (Int, Int) -> String
    ) {
        val args = consumeArityArgs(
            token,
            word,
            listOf(
                StackSLArg("coord", "input"),
                StackSLArg("amount", defaultAmount)
            ),
            requestedArity ?: creativeArity(2)
        ) ?: return
        val (coord, amount) = args
        push(expr(build(coord, amount), args, token, note))
    }

    private fun sampleWord(word: String, token: Token) {
        val wrapped = word.endsWith(".w")
        val baseWord = word.removeSuffix(".w")
        val gather = baseWord.startsWith("gather")
        val absolute = baseWord.endsWith("-abs")
        val samplerText = baseWord
            .removePrefix("sample")
            .removePrefix("gather")
            .removeSuffix("-abs")
        val index = if (samplerText.isBlank()) 0 else samplerText.toIntOrNull() ?: 0
        if (index !in options.sampleTextures.indices) {
            errorOrWarning(token, "Sample word '$word' asks for texture $index, but only ${options.sampleTextures.size} texture(s) were configured.")
        }
        val samplerIndex = index.coerceIn(0, options.sampleTextures.lastIndex)
        val sampler = options.sampleTextures[samplerIndex]
        requiredSamplerIndices += samplerIndex
        val offset = if (baseWord == "prev" || baseWord == "state") {
            leaf("vec4(0.0)", token, "zero sample offset")
        } else {
            pop(token, if (absolute) "sample coord" else "sample offset", "vec4(0.0)")
        }
        val helper = when {
            gather && wrapped -> "gatherWrap"
            gather -> "gather"
            absolute && wrapped -> "sampleAbsWrap"
            absolute -> "sampleAbs"
            wrapped -> "sampleWrap"
            else -> "sample"
        }
        requiredHelpers += helper
        val base = currentInputId()
        val call = when (helper) {
            "gatherWrap" -> "${options.prefix}_gather_w(${sampler.emittedName}, ${ref(base)}, ${ref(offset)})"
            "gather" -> "${options.prefix}_gather(${sampler.emittedName}, ${ref(base)}, ${ref(offset)})"
            "sampleAbsWrap" -> "${options.prefix}_sampleAbs_w(${sampler.emittedName}, ${ref(offset)})"
            "sampleAbs" -> "${options.prefix}_sampleAbs(${sampler.emittedName}, ${ref(offset)})"
            "sampleWrap" -> "${options.prefix}_sample_w(${sampler.emittedName}, ${ref(base)}, ${ref(offset)})"
            else -> "${options.prefix}_sample(${sampler.emittedName}, ${ref(base)}, ${ref(offset)})"
        }
        val deps = if (helper == "sampleAbs" || helper == "sampleAbsWrap") listOf(offset) else listOf(base, offset)
        push(expr(call, deps, token, helper))
    }

    private fun samplerSizeWord(word: String, token: Token) {
        val normalized = word.replace("-", "")
        val textureSizeWord = normalized.startsWith("texturesize")
        val suffix = normalized.removePrefix(if (textureSizeWord) "texturesize" else "texelsize")
        val index = if (suffix.isBlank()) 0 else suffix.toIntOrNull() ?: 0
        if (index !in options.sampleTextures.indices) {
            errorOrWarning(token, "Sampler size word '$word' asks for texture $index, but only ${options.sampleTextures.size} texture(s) were configured.")
        }
        val samplerIndex = index.coerceIn(0, options.sampleTextures.lastIndex)
        val sampler = options.sampleTextures[samplerIndex]
        requiredSamplerIndices += samplerIndex
        val size = "vec2(textureSize(${sampler.emittedName}, 0))"
        val expression = if (textureSizeWord) {
            "vec4($size, 0.0, 1.0)"
        } else {
            "vec4(1.0 / max($size, vec2(1.0)), 0.0, 1.0)"
        }
        push(leaf(expression, token, if (textureSizeWord) "sampler texture size" else "sampler texel size"))
    }

    private fun neighborhoodSampleWord(word: String, token: Token) {
        val sampler = options.sampleTextures.firstOrNull()
        if (sampler == null) {
            errorOrWarning(token, "Neighborhood sample words need at least one sample texture.")
            return
        }
        requiredSamplerIndices += 0

        val channel = when {
            word.endsWith(".r") -> 0
            word.endsWith(".g") -> 1
            word.endsWith(".b") -> 2
            word.endsWith(".a") -> 3
            else -> null
        }
        val baseWord = channel?.let { word.dropLast(2) } ?: word
        val random = baseWord == "rcrosssample" || baseWord == "r-cross-sample"
        val helper = when {
            random && channel != null -> "randomCrossSampleChannel"
            random -> "randomCrossSample"
            channel != null -> "crossSampleChannel"
            else -> "crossSample"
        }
        requiredHelpers += helper

        val radius = pop(token, "sample radius", "vec4(0.001)")
        val center = pop(token, "sample center", "input")
        val call = when (helper) {
            "randomCrossSampleChannel" -> "${options.prefix}_randomCrossSampleChannel(${sampler.emittedName}, ${ref(center)}, ${ref(radius)}, $channel)"
            "randomCrossSample" -> "${options.prefix}_randomCrossSample(${sampler.emittedName}, ${ref(center)}, ${ref(radius)})"
            "crossSampleChannel" -> "${options.prefix}_crossSampleChannel(${sampler.emittedName}, ${ref(center)}, ${ref(radius)}, $channel)"
            else -> "${options.prefix}_crossSample(${sampler.emittedName}, ${ref(center)}, ${ref(radius)})"
        }
        push(expr(call, listOf(center, radius), token, helper))
    }

    private fun neighborhoodFieldWord(word: String, token: Token, raw: String, requestedArity: Int?) {
        val sampler = options.sampleTextures.firstOrNull()
        if (sampler == null) {
            errorOrWarning(token, "Neighborhood field words need at least one sample texture.")
            return
        }
        requiredSamplerIndices += 0
        requiredHelpers += "neighborhood"

        val args = consumeNeighborhoodArgs(token, raw, requestedArity) ?: return
        val (center, radius) = args
        val channel = when {
            word.endsWith(".r") -> 0
            word.endsWith(".g") -> 1
            word.endsWith(".b") -> 2
            word.endsWith(".a") -> 3
            else -> null
        }
        val baseWord = channel?.let { word.dropLast(2) } ?: word
        val helper = when (baseWord) {
            "laplace", "laplacian" -> "laplace"
            "blur", "blur5" -> "blur5"
            "blur9" -> "blur9"
            "sobel" -> "sobel"
            "gradient" -> if (channel == null) "gradient" else "gradientChannel"
            "divergence" -> "divergence"
            "curl" -> "curl"
            else -> baseWord
        }
        val call = if (helper == "gradientChannel") {
            "${options.prefix}_gradientChannel(${sampler.emittedName}, ${ref(center)}, ${ref(radius)}, $channel)"
        } else {
            "${options.prefix}_${helper}(${sampler.emittedName}, ${ref(center)}, ${ref(radius)})"
        }
        push(expr(call, args, token, helper))
    }

    private fun phacelleNoiseWord(word: String, token: Token, raw: String, requestedArity: Int?) {
        val trailingReference = popWordReferenceIfTop()
        val arity = requestedArity ?: explicitStackDepth().coerceIn(1, 4)
        val args = consumeArityArgs(
            token,
            raw,
            listOf(
                StackSLArg("point", "input"),
                StackSLArg("frequency", "vec4(1.5)"),
                StackSLArg("offset", "vec4(0.0)"),
                StackSLArg("normalization", "vec4(1.0)")
            ),
            arity
        ) ?: return
        val leadingReference = trailingReference ?: popWordReferenceIfTop()
        val helper = phacelleHelperName(leadingReference, token)
        val (point, frequency, offset, normalization) = args
        push(
            expr(
                "$helper(${ref(point)}, ${ref(frequency)}.x, ${ref(offset)}.x, ${ref(normalization)}.x${options.wireArgPlaceholder})",
                args,
                token,
                word
            )
        )
    }

    private fun phacelleHelperName(reference: StackSLWordReference?, token: Token): String {
        val suffix = reference?.word?.let(::sanitizeGlslIdentifier) ?: "default"
        val helperName = "${options.prefix}_phacelle_$suffix"
        extraHelperSources.getOrPut(helperName) {
            phacelleHelperSource(helperName, reference, token)
        }
        return helperName
    }

    private fun phacelleHelperSource(helperName: String, reference: StackSLWordReference?, token: Token): String {
        val patternExpression = when {
            reference == null -> "normalize(vec4(cellPoint, pValue.zw))"
            options.semanticTypes && definitions[reference.word] != null -> {
                errorOrWarning(reference.token ?: token, "A phacelle pattern definition requires legacy mode. Typed definitions are expanded at direct calls or apply.")
                "normalize(vec4(cellPoint, pValue.zw))"
            }
            definitions[reference.word] != null -> {
                calls += reference.word
                val emitted = "${options.prefix}_${sanitizeGlslIdentifier(definitions.getValue(reference.word).name)}"
                "$emitted(vec4(cellPoint, pValue.zw)${options.wireArgPlaceholder})"
            }
            reference.word == "normalize" -> "normalize(vec4(cellPoint, pValue.zw))"
            else -> {
                errorOrWarning(reference.token ?: token, "Word reference '${reference.word}' cannot be used as a phacelle pattern; use a StackSL definition or 'normalize'.")
                "normalize(vec4(cellPoint, pValue.zw))"
            }
        }

        return """
            vec2 ${helperName}_hash22(vec2 x) {
                const vec2 k = vec2(0.3183099, 0.3678794);
                x = x * k + k.yx;
                return -1.0 + 2.0 * fract(16.0 * k * fract(x.x * x.y * (x.x + x.y)));
            }

            vec4 $helperName(vec4 pValue, float freq, float offset, float normalization${options.wireParamPlaceholder}) {
                const float tau = 6.283185307179586;
                vec2 p = pValue.xy;
                float phaseOffset = offset * tau;
                vec2 pInt = floor(p);
                vec2 pFrac = fract(p);
                vec2 phaseDir = vec2(0.0);
                float weightSum = 0.0;
                for (int i = -1; i <= 2; i++) {
                    for (int j = -1; j <= 2; j++) {
                        vec2 gridOffset = vec2(i, j);
                        vec2 gridPoint = pInt + gridOffset;
                        vec2 randomOffset = ${helperName}_hash22(gridPoint) * 0.5;
                        vec2 cellPoint = gridPoint + randomOffset;
                        vec2 normDir = $patternExpression.xy;
                        normDir = normalize(mix(vec2(1.0, 0.0), normDir, step(0.00001, dot(normDir, normDir))));
                        vec2 sideDir = normDir.yx * vec2(-1.0, 1.0) * freq * tau;
                        vec2 vectorFromCellPoint = pFrac - gridOffset - randomOffset;
                        float sqrDist = dot(vectorFromCellPoint, vectorFromCellPoint);
                        float weight = exp(-sqrDist * 2.0);
                        weight = max(0.0, weight - 0.01111);
                        weightSum += weight;
                        float waveInput = dot(vectorFromCellPoint, sideDir) + phaseOffset;
                        phaseDir += vec2(cos(waveInput), sin(waveInput)) * weight;
                    }
                }
                vec2 interpolated = phaseDir / max(weightSum, 0.00001);
                float magnitude = sqrt(dot(interpolated, interpolated));
                magnitude = max(1.0 - normalization, magnitude);
                vec2 result = interpolated / max(magnitude, 0.00001);
                return vec4(result, 0.0, 1.0);
            }
        """.trimIndent()
    }

    /**
     * `qnoise` and `phnoise`, the quadrature noise words (PhaseNoise.kt). `qnoise` takes the
     * fractal arguments and an optional quoted phase-response definition, before or after them,
     * the way `phacelle` takes its pattern. `phnoise` puts a per-octave phase `vec4` second; its
     * short form reads up to two explicit values, so `p phases phnoise` is the common case.
     */
    private fun quadratureNoiseWord(word: String, token: Token, raw: String, requestedArity: Int?) {
        requiredHelpers += "hash33"
        val trailingReference = popWordReferenceIfTop()
        if (word == "phnoise") {
            val args = consumeArityArgs(
                token,
                raw,
                listOf(
                    StackSLArg("p", "input"),
                    StackSLArg("phases", "vec4(0.0)"),
                    StackSLArg("octaves", "vec4($FRACTAL_OCTAVES_DEFAULT)"),
                    StackSLArg("lacunarity", "vec4($FRACTAL_LACUNARITY_DEFAULT)"),
                    StackSLArg("gain", "vec4($FRACTAL_GAIN_DEFAULT)")
                ),
                requestedArity ?: explicitStackDepth().coerceIn(1, 2)
            ) ?: return
            (trailingReference ?: popWordReferenceIfTop())?.let {
                errorOrWarning(it.token ?: token, "phnoise takes no phase-response word; use qnoise with '${it.word}.")
            }
            val (p, phases, octaves, lacunarity, gain) = args
            val helper = "${options.prefix}_phnoise"
            extraHelperSources.getOrPut(helper) {
                quadratureNoiseFunctionSource(options.prefix, helper, PER_OCTAVE_SHIFT_EXPRESSION, ", vec4 phases", options.wireParamPlaceholder)
            }
            push(
                expr(
                    "$helper(${ref(p)}, ${ref(octaves)}.x, ${ref(lacunarity)}.x, ${ref(gain)}.x, ${ref(phases)}${options.wireArgPlaceholder})",
                    args, token, word
                )
            )
            return
        }
        val args = fractalArgs(token, raw, requestedArity, "p") ?: return
        val response = trailingReference ?: popWordReferenceIfTop()
        val (p, octaves, lacunarity, gain) = args
        val suffix = response?.word?.let(::sanitizeGlslIdentifier) ?: "default"
        val helper = "${options.prefix}_qnoise_$suffix"
        val shift = when {
            response == null -> "0.0"
            options.semanticTypes && definitions[response.word] != null -> {
                errorOrWarning(response.token ?: token, "A qnoise phase-response definition requires legacy mode. Typed definitions are expanded at direct calls or apply.")
                "0.0"
            }
            definitions[response.word] != null -> {
                calls += response.word
                "${options.prefix}_${sanitizeGlslIdentifier(definitions.getValue(response.word).name)}(kernel${options.wireArgPlaceholder}).x"
            }
            else -> {
                errorOrWarning(response.token ?: token, "Word reference '${response.word}' cannot be used as a qnoise phase response; use a StackSL definition.")
                "0.0"
            }
        }
        extraHelperSources.getOrPut(helper) {
            quadratureNoiseFunctionSource(options.prefix, helper, shift, "", options.wireParamPlaceholder)
        }
        push(
            expr(
                "$helper(${ref(p)}, ${ref(octaves)}.x, ${ref(lacunarity)}.x, ${ref(gain)}.x${options.wireArgPlaceholder})",
                args, token, word
            )
        )
    }

    private fun consumeNeighborhoodArgs(token: Token, word: String, requestedArity: Int?): List<Int>? {
        val arity = requestedArity ?: explicitStackDepth().coerceIn(0, 2)
        if (arity !in 0..2) {
            unsupportedArity(token, word, word.substringBefore('.'), arity, setOf(0, 1, 2))
            return null
        }
        val center = when (arity) {
            2 -> null
            else -> inputExpr(token, "$word implicit center") { it }
        }
        val radius = when (arity) {
            0 -> optionalDefault(token, "$word radius", "vec4(0.001)")
            1 -> pop(token, "$word radius", "vec4(0.001)")
            else -> null
        }
        if (arity < 2) return listOf(center!!, radius!!)

        val values = popOperands(
            token = token,
            roles = listOf("$word radius", "$word center"),
            defaults = listOf("vec4(0.001)", "input")
        )
        return listOf(values[1], values[0])
    }

    private fun compare(token: Token, glslPredicate: String) {
        binary(token, glslPredicate) { a, b ->
            "mix(vec4(0.0), vec4(1.0), $glslPredicate(${ref(a)}, ${ref(b)}))"
        }
    }

    private fun vecLiteral(numbers: List<String>, token: Token): Int {
        val values = numbers.map { constantFloat(it, token, "vec literal") }
        val expression = when (values.size) {
            1 -> "vec4(${values[0]})"
            2 -> "vec4(${values[0]}, ${values[1]}, 0.0, 1.0)"
            3 -> "vec4(${values[0]}, ${values[1]}, ${values[2]}, 1.0)"
            else -> "vec4(${values[0]}, ${values[1]}, ${values[2]}, ${values[3]})"
        }
        return leaf(expression, token, "vec${values.size} literal")
    }

    private fun stackSelectorLiteral(components: List<StackSelectorComponent>, token: Token): Int {
        val maxIndex = components.maxOf { it.stackIndex }
        val operands = popOperands(
            token = token,
            roles = (0..maxIndex).map { "stack selector $it" },
            defaults = (0..maxIndex).map { "vec4(0.0)" }
        )
        val channels = components.map { selector ->
            "${ref(operands[selector.stackIndex])}.${selector.channel}"
        }
        val expression = when (channels.size) {
            1 -> "vec4(${channels[0]})"
            2 -> "vec4(${channels[0]}, ${channels[1]}, 0.0, 1.0)"
            3 -> "vec4(${channels[0]}, ${channels[1]}, ${channels[2]}, 1.0)"
            else -> "vec4(${channels.joinToString(", ")})"
        }
        return expr(expression, operands.distinct(), token, "stack selector literal")
    }

    private fun constructVec(token: Token, size: Int) {
        val parts = popOperands(
            token = token,
            roles = (0 until size).map { "vec$size component" },
            defaults = (0 until size).map { "vec4(0.0)" }
        ).reversed()
        val exprText = when (size) {
            2 -> "vec4(${ref(parts[0])}.x, ${ref(parts[1])}.x, 0.0, 1.0)"
            3 -> "vec4(${ref(parts[0])}.x, ${ref(parts[1])}.x, ${ref(parts[2])}.x, 1.0)"
            else -> "vec4(${ref(parts[0])}.x, ${ref(parts[1])}.x, ${ref(parts[2])}.x, ${ref(parts[3])}.x)"
        }
        push(expr(exprText, parts, token, "vec$size"))
    }

    private fun rotate(token: Token) {
        binary(token, "rotate") { a, b ->
            val av = ref(a)
            val bv = ref(b)
            """
            vec4(
                $av.x * cos($bv.x) - $av.y * sin($bv.x),
                $av.x * sin($bv.x) + $av.y * cos($bv.x),
                $av.z * cos($bv.y) - $av.w * sin($bv.y),
                $av.z * sin($bv.y) + $av.w * cos($bv.y)
            )
            """.trimIndent().replace("\n", " ")
        }
    }

    private fun rotates(token: Token) {
        val operands = popOperands(token, listOf("rotates angle-scale", "rotates center", "rotates value"))
        val c = operands[0]
        val b = operands[1]
        val a = operands[2]
        val av = ref(a)
        val bv = ref(b)
        val cv = ref(c)
        val expression = """
            vec4(
                $bv.x + (($av.x - $bv.x) * cos($cv.x) - ($av.y - $bv.y) * sin($cv.x)) * $cv.y,
                $bv.y + (($av.x - $bv.x) * sin($cv.x) + ($av.y - $bv.y) * cos($cv.x)) * $cv.y,
                $bv.z + (($av.z - $bv.z) * cos($cv.z) - ($av.w - $bv.w) * sin($cv.z)) * $cv.w,
                $bv.w + (($av.z - $bv.z) * sin($cv.z) + ($av.w - $bv.w) * cos($cv.z)) * $cv.w
            )
        """.trimIndent().replace("\n", " ")
        push(expr(expression, listOf(a, b, c), token, "rotates"))
    }

    private fun standoff(word: String, token: Token) {
        val operands = popOperands(token, listOf("$word amount", "$word anchor", "$word value"))
        val c = operands[0]
        val b = operands[1]
        val a = operands[2]
        val helper = when (word) {
            "standoff2" -> "${options.prefix}_safeNormalize2"
            "standoff3" -> "${options.prefix}_safeNormalize3"
            else -> "${options.prefix}_safeNormalize"
        }
        push(expr("($helper(${ref(a)} - ${ref(b)}) * ${ref(c)} + ${ref(b)})", listOf(a, b, c), token, word))
    }

    private fun replaceLane(channel: Char, token: Token) {
        binary(token, "replace $channel") { a, b ->
            val av = ref(a)
            val bv = ref(b)
            val channels = "xyzw"
            "vec4(${channels.map { if (it == channel) "$bv.$it" else "$av.$it" }.joinToString(", ")})"
        }
    }

    private fun unary(token: Token, note: String, preserveReal: Boolean = false, op: (Int) -> String) {
        val value = pop(token, note)
        val type = RealInvariant.takeIf { preserveReal && values[value].type == RealInvariant }
        push(expr(op(value), listOf(value), token, note, type = type))
    }

    private fun binary(token: Token, note: String, op: (Int, Int) -> String) {
        val operands = popOperands(token, listOf("$note b", "$note a"))
        val b = operands[0]
        val a = operands[1]
        push(expr(op(a, b), listOf(a, b), token, note))
    }

    private fun arithmetic(token: Token, note: String, op: Char) {
        val (b, a) = popOperands(token, listOf("$note b", "$note a"))
        val left = values[a]
        val right = values[b]
        val av = ref(a)
        val bv = ref(b)
        val dependencies = listOf(a, b)
        val typeA = left.type
        val typeB = right.type
        val laneWise = "($av $op $bv)"
        when {
            typeA == typeB && (typeA !is ComplexSpin || op != '*') ->
                push(expr(laneWise, dependencies, token, note, type = typeA))
            op == '*' && typeA is ComplexSpin && typeB is ComplexSpin -> {
                checkedSpin(typeA.weight.toLong() + typeB.weight, token)?.let { type ->
                    val product = "vec4($av.x * $bv.x - $av.y * $bv.y, $av.x * $bv.y + $av.y * $bv.x, 0.0, 0.0)"
                    push(expr(product, dependencies, token, note, type = type))
                }
            }
            typeA is ComplexSpin && typeB == RealInvariant && (op == '*' || right.literalZero) ->
                push(expr(complexAndReal(op, av, bv, complexFirst = true), dependencies, token, note, type = typeA))
            typeA == RealInvariant && typeB is ComplexSpin && (op == '*' || left.literalZero) ->
                push(expr(complexAndReal(op, bv, av, complexFirst = false), dependencies, token, note, type = typeB))
            else -> {
                val remedy = if (op != '*' && typeA is ComplexSpin && typeB is ComplexSpin)
                    "Complex weights must match. " else ""
                errorOrWarning(token, "Cannot $note $typeA and $typeB. ${remedy}Use as-raw for lane-wise arithmetic.")
            }
        }
    }

    private fun complexAndReal(op: Char, complex: String, real: String, complexFirst: Boolean): String {
        if (op == '*') return "vec4($complex.xy * $real.x, 0.0, 0.0)"
        val zero = "vec2($real.x, 0.0)"
        val xy = if (complexFirst) "$complex.xy $op $zero" else "$zero $op $complex.xy"
        return "vec4($xy, 0.0, 0.0)"
    }

    private fun checkedSpin(weight: Long, token: Token): ComplexSpin? {
        if (weight in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) return ComplexSpin(weight.toInt())
        errorOrWarning(token, "Resulting complex spin weight $weight is outside the signed 32-bit range.")
        return null
    }

    private data class StackSLArg(val role: String, val defaultExpression: String)

    private fun consumeArityArgs(token: Token, word: String, args: List<StackSLArg>, arity: Int): List<Int>? {
        if (arity !in 1..args.size) {
            unsupportedArity(token, word, word.substringBefore('.'), arity, (1..args.size).toSet())
            return null
        }

        val available = minOf(arity, valueStackSize())
        val consumed = if (available == 0) {
            emptyList()
        } else {
            List(available) { index ->
                pop(token, "$word ${args[available - 1 - index].role}", args[available - 1 - index].defaultExpression, wrap = false)
            }.asReversed()
        }

        val missing = if (available < arity) {
            args.drop(available).take(arity - available).mapIndexed { index, arg ->
                defaultValue(token, "$word ${arg.role}", available + index, arg.defaultExpression)
            }
        } else {
            emptyList()
        }

        val defaults = args.drop(arity).map { arg ->
            optionalDefault(token, "$word ${arg.role}", arg.defaultExpression)
        }

        return consumed + missing + defaults
    }

    /**
     * `(p, octaves, lacunarity, gain)` for `fbm3`/`fbm4`. Defaulting to arity 1 rather than
     * sniffing the stack depth is deliberate: a noise word that silently swallowed three more
     * values when the stack happened to be deep would be exactly the class of bug the
     * `=name`/`>name` pruning trap produces.
     */
    private fun fractalArgs(token: Token, raw: String, requestedArity: Int?, first: String): List<Int>? =
        consumeArityArgs(
            token,
            raw,
            listOf(
                StackSLArg(first, "input"),
                StackSLArg("octaves", "vec4($FRACTAL_OCTAVES_DEFAULT)"),
                StackSLArg("lacunarity", "vec4($FRACTAL_LACUNARITY_DEFAULT)"),
                StackSLArg("gain", "vec4($FRACTAL_GAIN_DEFAULT)")
            ),
            requestedArity ?: 1
        )

    /** `(p, <the word's own knob>, octaves)` for `curl3`, `fbmd3` and `warp3`. */
    private fun knobArgs(
        token: Token,
        raw: String,
        requestedArity: Int?,
        knobRole: String,
        knobDefault: String,
        octaveDefault: String = FRACTAL_OCTAVES_DEFAULT
    ): List<Int>? =
        consumeArityArgs(
            token,
            raw,
            listOf(
                StackSLArg("p", "input"),
                StackSLArg(knobRole, "vec4($knobDefault)"),
                StackSLArg("octaves", "vec4($octaveDefault)")
            ),
            requestedArity ?: 1
        )

    private fun unsupportedArity(token: Token, word: String, base: String, arity: Int?, supported: Set<Int>) {
        val suffix = arity?.let { ".$it" } ?: ""
        errorOrWarning(token, "Unsupported StackSL arity '$base$suffix'; supported arities are ${supported.sorted().joinToString(", ")}.")
    }

    private fun consumeBlastArgs(token: Token, word: String, requestedArity: Int?, requestedAll: Boolean): List<Int>? {
        val count = if (requestedAll) maxOf(2, stack.size) else requestedArity ?: maxOf(2, stack.size)
        if (!requestedAll && count !in 2..8) {
            errorOrWarning(token, "Unsupported StackSL blast arity '$word'; supported variants are .2 through .8 and .all.")
            return null
        }

        val available = minOf(count, valueStackSize())
        val consumed = if (available == 0) {
            emptyList()
        } else {
            List(available) { pop(token, "$word blast value", "input", wrap = false) }.asReversed()
        }

        val missing = (available until count).map { index ->
            defaultValue(token, "$word blast value", index, "input")
        }
        return consumed + missing
    }

    private fun blastMeanExpression(args: List<Int>): String {
        return "((${args.joinToString(" + ") { ref(it) }}) / vec4(${args.size.toDouble().formatFloat()}))"
    }

    private fun blastReduceExpression(args: List<Int>, op: String): String {
        return args.drop(1).fold(ref(args.first())) { acc, id -> "$op($acc, ${ref(id)})" }
    }

    private fun blastSort(token: Token, word: String, args: List<Int>): List<Int> {
        val sorted = args.toMutableList()
        for (i in 1 until sorted.size) {
            var j = i
            while (j > 0) {
                val a = sorted[j - 1]
                val b = sorted[j]
                val low = expr("min(${ref(a)}, ${ref(b)})", listOf(a, b), token, "$word sort low")
                val high = expr("max(${ref(a)}, ${ref(b)})", listOf(a, b), token, "$word sort high")
                sorted[j - 1] = low
                sorted[j] = high
                j--
            }
        }
        return sorted
    }

    private fun blastMedian(token: Token, word: String, args: List<Int>): Int {
        val sorted = blastSort(token, word, args)
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            val a = sorted[middle - 1]
            val b = sorted[middle]
            expr("((${ref(a)} + ${ref(b)}) * vec4(0.5))", listOf(a, b), token, "$word median")
        }
    }

    private fun popOperands(
        token: Token,
        roles: List<String>,
        defaults: List<String?> = emptyList(),
        wrap: Boolean = true
    ): List<Int> {
        val before = stack.toList()
        var warned = false
        return roles.mapIndexed { index, role ->
            val top = stack.lastOrNull()
            if (top != null && !isWordReference(top)) {
                taken(stack.removeAt(stack.lastIndex), role)
            } else {
                if (top != null && isWordReference(top)) {
                    stack.removeAt(stack.lastIndex)
                    warn(token, "Word '${token.text}' expected a value for $role but found word reference '${wordReference(top).word}'; discarding it.")
                }
                val valueBefore = before.filterNot(::isWordReference)
                val wrapped = if (wrap && !options.semanticTypes && valueBefore.isNotEmpty()) {
                    valueBefore[(valueBefore.size - 1 - index).floorMod(valueBefore.size)]
                } else {
                    null
                }
                if (wrapped != null) {
                    if (!warned) {
                        warn(token, "Word '${token.text}' needed ${roles.size} values but found ${before.size}; reusing wrapped stack values.")
                        warned = true
                    }
                    wrapped
                } else {
                    defaultValue(token, role, index, defaults.getOrNull(index))
                }
            }
        }
    }

    private fun swap(token: Token) {
        ensureStackSize(2, token, "swap")
        val last = stack.lastIndex
        val tmp = stack[last]
        stack[last] = stack[last - 1]
        stack[last - 1] = tmp
    }

    private fun over(token: Token) {
        ensureStackSize(2, token, "over")
        push(stack[stack.lastIndex - 1])
    }

    private fun rot(token: Token) {
        ensureStackSize(3, token, "rot")
        val n = stack.size
        val a = stack[n - 3]
        stack[n - 3] = stack[n - 2]
        stack[n - 2] = stack[n - 1]
        stack[n - 1] = a
    }

    private fun nip(token: Token) {
        ensureStackSize(2, token, "nip")
        stack.removeAt(stack.lastIndex - 1)
    }

    private fun tuck(token: Token) {
        ensureStackSize(2, token, "tuck")
        val top = stack.last()
        stack.add(stack.lastIndex - 1, top)
        observeDepth()
    }

    private fun ensureStackSize(size: Int, token: Token, word: String) {
        val before = stack.toList()
        if (stack.size >= size) return
        warn(token, "Word '$word' needed stack depth $size but found ${stack.size}; filling by wrap/default convention.")
        while (stack.size < size) {
            val wrapped = if (!options.semanticTypes && before.isNotEmpty()) before[(before.size - 1 - stack.size).floorMod(before.size)] else null
            stack += wrapped ?: defaultValue(token, word, stack.size, null)
        }
        observeDepth()
    }

    private fun peekItemOrDefault(token: Token, role: String): Int {
        if (stack.isNotEmpty()) return stack.last()
        warn(token, "Word '$role' read an empty stack; using default input.")
        return defaultValue(token, role, 0, "input")
    }

    private fun dropItem(token: Token) {
        if (stack.isNotEmpty()) {
            stack.removeAt(stack.lastIndex)
        } else {
            warn(token, "Word 'drop' read an empty stack; using default input.")
        }
    }

    private fun popItemOrDefault(token: Token?, role: String, defaultExpression: String? = null): Int {
        if (stack.isNotEmpty()) return taken(stack.removeAt(stack.lastIndex), role)
        return defaultValue(token, role, 0, defaultExpression, wrapWarning = true)
    }

    private fun popWordReferenceIfTop(): StackSLWordReference? {
        val top = stack.lastOrNull() ?: return null
        if (!isWordReference(top)) return null
        stack.removeAt(stack.lastIndex)
        return wordReference(top)
    }

    private fun pop(token: Token?, role: String, defaultExpression: String? = null, wrap: Boolean = true): Int {
        while (stack.isNotEmpty()) {
            val value = stack.removeAt(stack.lastIndex)
            if (!isWordReference(value)) return taken(value, role)
            warn(token, "Expected a value while reading $role but found word reference '${wordReference(value).word}'; discarding it.")
        }
        return defaultValue(token, role, 0, defaultExpression, wrapWarning = true)
    }

    /** [id], taken from the stack as [role]: a literal remembers the first operand it became ([StackSLDanglingWire.consumedAs]). */
    private fun taken(id: Int, role: String): Int {
        if (!isWordReference(id) && values[id].leaf) options.wires.consumed(values[id].expression, role)
        return id
    }

    private fun optionalDefault(token: Token?, role: String, defaultExpression: String): Int {
        if (options.semanticTypes) warn(token, "Supply an explicit operand for $role in a typed program.")
        return leaf(defaultExpression.glslDefault(token, "optional default $role"), token, "optional default $role")
    }

    private fun defaultValue(
        token: Token?,
        role: String,
        index: Int,
        overrideExpression: String?,
        wrapWarning: Boolean = true
    ): Int {
        if (options.semanticTypes) warn(token, "Stack underflow while reading $role. Supply an explicit operand.")
        else if (wrapWarning) warn(token, "Stack underflow while reading $role; using a default value.")
        val expression = (overrideExpression ?: options.defaultValues[index.floorMod(options.defaultValues.size)])
            .glslDefault(token, "default $role")
        return leaf(expression, token, "default $role")
    }

    private fun String.glslDefault(token: Token?, note: String): String {
        return options.wires.replaceNumbers(glslInputIdentifier.replace(this, options.inputName), token, note)
    }

    private fun push(value: Int) {
        stack += value
        observeDepth()
    }

    /**
     * `rank`, `zscore`, `pNN`, `pmean`, `psd`, `pmin`, `pmax`, `pcount`, the distribution-relative
     * `surprise`, `lowsurprise`, `tailsurprise`, `gaussrank`, `rzscore` and `qscore`, and the fused comparisons
     * `.>p75`, `.y<=p10`, `.<pmean`: each consumes a value, records its lane (`.x` unless the fused
     * form names one) into a `fieldStats` channel, and pushes a statistic of last frame's values.
     */
    private fun processPopulationWord(word: String, token: Token): Boolean {
        val comparison = populationComparisonRegex.matchEntire(word)
        val statistic = comparison?.groupValues?.get(3) ?: word
        if (comparison == null && word !in populationStatWords && !populationQuantileRegex.matches(word)) return false

        val operand = pop(token, "population")
        val lane = comparison?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }?.let { parseSwizzle(it) } ?: "x"
        val laneValue = if (lane == "x") operand
            else expr("vec4(${ref(operand)}.$lane)", listOf(operand), token, "population lane .$lane")
        val (recorded, channel) = recordPopulation(laneValue, token) ?: run {
            push(constantVec("0.0", token, "population (unavailable)"))
            return true
        }
        val v = "${ref(recorded)}.x"
        val stat = populationStatExpression(statistic, channel, v)
        if (comparison == null) {
            push(expr("vec4($stat)", listOf(recorded), token, "population $statistic"))
        } else {
            val op = comparison.groupValues[2]
            push(expr("vec4(float($v $op $stat))", listOf(recorded), token, "population $op$statistic"))
        }
        return true
    }

    /**
     * Record [laneValue]'s `.x` into a `fieldStats` channel: the value with the record call behind it,
     * and the channel. Null, with the error reported, when the host has no channel to give.
     */
    private fun recordPopulation(laneValue: Int, token: Token): Pair<Int, Int>? {
        val channel = options.populations.channel("$emittedName#${values[laneValue].expression}#$laneValue", token)
            .getOrElse {
                errorOrWarning(token, it.message ?: "population words are unavailable here")
                return null
            }
        requireRaw(token, listOf(laneValue))
        val recordName = "${options.prefix}_popRecord"
        extraHelperSources.getOrPut(recordName) {
            "vec4 $recordName(uint channel, vec4 value) {\n    fieldStatsRecord(channel, value.x);\n    return value;\n}\n"
        }
        return expr("$recordName(${channel}u, ${ref(laneValue)})", listOf(laneValue), token, "population record") to channel
    }

    /** One scope's random streams: [stream] mixes into each, and [next] is the position of the next. */
    private class RandomScope(val stream: Int) {
        var next = 0
    }

    /** The stream a random word draws from: `@k` when named, otherwise the next in this scope. */
    private fun randomStream(explicit: Int?, token: Token): Int {
        if (explicit != null) {
            if (explicit >= STACKSL_EXPLICIT_STREAMS) {
                errorOrWarning(token, "Random streams are @0 to @${STACKSL_EXPLICIT_STREAMS - 1}; '${token.text}' names @$explicit.")
            }
            return explicit.coerceIn(0, STACKSL_EXPLICIT_STREAMS - 1)
        }
        val scope = randomScopes.last()
        return mixRandomStream(scope.stream, scope.next++)
    }

    /**
     * The GLSL for this invocation's key, or null, with the error reported, when the host supplies none.
     * A definition compiled on its own reads a stand-in: its call sites, which inline it, report.
     */
    private fun invocationKey(token: Token): String? {
        val key = options.invocationKey
        if (key == null) {
            if (functionWord != null) return "vec2(0.0)"
            errorOrWarning(
                token,
                "'${token.text}' draws a number per invocation, which needs the invocation's key, and this host " +
                    "supplies none. A stack.auto slot in a compute, vertex, fragment, mesh or task shader supplies it, " +
                    "and so does the CPU backend."
            )
            return null
        }
        usesInvocationKey = true
        return key
    }

    /**
     * One draw of the random word [word] (lowercase), fixed per invocation when [fixed], from stream
     * [explicit] or the next automatic one, over operands [args]. A host with no key gets zero.
     */
    private fun randomDraw(word: String, fixed: Boolean, explicit: Int?, args: List<Int>, token: Token): Int {
        val key = invocationKey(token) ?: return constantVec("0.0", token, "$word (unavailable)")
        val stream = "${randomStream(explicit, token)}.0"
        requiredHelpers += "random"
        val p = options.prefix
        val time = "${options.inputName}.w"
        val call = "$key, $stream, ${if (fixed) "0.0" else time}"
        val a = args.map { ref(it) }
        val glsl = when (word) {
            "rand" -> "${p}_rand($call)"
            "jitter" -> "(${p}_rand($call) * 2.0 - 1.0)"
            "gauss" -> "${p}_gauss($call)"
            "expo" -> "(-log(vec4(1.0) - ${p}_rand($call)))"
            "sphere", "ball", "disc" -> "${p}_$word($call)"
            "poisson" -> "${p}_poisson(${a[0]}, $call)"
            "coin" -> "(vec4(1.0) - step(${a[0]}, ${p}_rand($call)))"
            "dice" -> "min(floor(${p}_rand($call) * max(floor(${a[0]}), vec4(1.0))), max(floor(${a[0]}), vec4(1.0)) - vec4(1.0))"
            "either" -> "mix(${a[1]}, ${a[0]}, 1.0 - step(${a[2]}.x, ${p}_rand($call).x))"
            "hold" -> "${p}_hold($key, $stream, $time, ${a[0]}.x)"
            "wander" -> "${p}_wander($key, $stream, $time, ${a[0]}.x)"
            else -> error("not a random draw: $word")
        }
        return expr(glsl, args, token, word)
    }

    /** Up to [roles] operands, fewer when the stack holds fewer than that above the input, the rest their defaults. */
    private fun randomArgs(token: Token, word: String, roles: List<Pair<String, String>>, minimum: Int): List<Int> {
        val count = explicitStackDepth().coerceIn(minimum, roles.size)
        val taken = (0 until count).map { pop(token, "$word ${roles[count - 1 - it].first}") }.reversed()
        return taken + roles.drop(count).map { (role, default) -> optionalDefault(token, "$word $role", default) }
    }

    /**
     * The random words: `rand`, `jitter`, `gauss`, `expo`, `poisson`, `coin`, `dice`, `either`,
     * `sphere`, `ball` and `disc`, each capitalised for its fixed form, and `id`, `hold`, `wander`,
     * `walk`, `pquant`, `pdraw` and `pnormal`. `@k` after any of them names its stream.
     */
    private fun processRandomWord(raw: String, token: Token): Boolean {
        val streamed = parseRandomStream(raw)
        val name = streamed?.word ?: raw
        val word = name.lowercase(Locale.US)
        if (word !in stackSLRandomWords && word !in stackSLRandomPopulationWords) return false
        // A program's own definition of the name wins, and so does a mark it stored under it.
        if (streamed == null && (definitions[word] != null || word in localMarks)) return false
        val fixed = name.first().isUpperCase()
        val stream = streamed?.stream
        when (word) {
            "id" -> {
                val key = invocationKey(token) ?: run { push(constantVec("0.0", token, "id (unavailable)")); return true }
                push(leaf("vec4($key, 0.0, 0.0)", token, "invocation key"))
            }
            in stackSLRandomPopulationWords -> randomPopulationWord(word, fixed, stream, token)
            "walk" -> randomWalk(stream, token)
            in stackSLRandomParametric, in stackSLRandomTimeWords -> {
                val default = stackSLRandomParametric[word] ?: stackSLRandomTimeWords.getValue(word)
                val role = when (word) { "poisson" -> "mean"; "coin" -> "probability"; "dice" -> "sides"; "hold" -> "period"; else -> "rate" }
                val args = randomArgs(token, word, listOf(role to "vec4($default)"), 0)
                push(randomDraw(word, fixed, stream, args, token))
            }
            "either" -> {
                val args = randomArgs(token, word, listOf("a" to "vec4(1.0)", "b" to "vec4(0.0)", "probability" to "vec4(0.5)"), 2)
                push(randomDraw(word, fixed, stream, args, token))
            }
            else -> push(randomDraw(word, fixed, stream, emptyList(), token))
        }
        return true
    }

    /**
     * `walk`: a random walk each invocation keeps in a state register, `step * gauss` added every time the
     * input's `.w` moves on. Like the other state words, only the root program keeps it.
     */
    private fun randomWalk(stream: Int?, token: Token) {
        val (step) = randomArgs(token, "walk", listOf("step" to "vec4(${stackSLRandomTimeWords.getValue("walk")})"), 0)
        val register = if (functionWord != null) -1 else options.state.register("~walk#${anonymousStateOrdinal++}", token).getOrElse {
            errorOrWarning(token, it.message ?: "state words are unavailable here")
            push(constantVec("0.0", token, "walk (unavailable)"))
            return
        }
        val previous = if (register < 0) constantVec("0.0", token, "walk previous (definition)")
            else expr(options.state.readGlsl(register), emptyList(), token, "walk previous")
        val stepDraw = randomDraw("gauss", false, stream, emptyList(), token)
        val next = expr("(${ref(previous)} + ${ref(step)}.x * ${ref(stepDraw)})", listOf(previous, step, stepDraw), token, "walk")
        if (register >= 0) stateWrites[register] = next
        push(next)
    }

    /**
     * `pquant` (`v u -- s`), the value at quantile `u` of last frame's `v`; `pdraw`/`Pdraw` (`v -- s`), that
     * at a random quantile; and `pnormal`/`Pnormal` (`v -- s`), a normal draw with the population's mean and
     * spread. Each records `v.x`, as `rank` does.
     */
    private fun randomPopulationWord(word: String, fixed: Boolean, stream: Int?, token: Token) {
        val quantile = if (word == "pquant") pop(token, "pquant quantile", "vec4(0.5)") else null
        val operand = pop(token, "$word population")
        val (recorded, channel) = recordPopulation(operand, token) ?: run {
            push(constantVec("0.0", token, "$word (unavailable)"))
            return
        }
        val result = when (word) {
            "pquant" -> expr("vec4(fieldStatsQuantileFast(${channel}u, clamp(${ref(quantile!!)}.x, 0.0, 1.0)))",
                listOf(recorded, quantile), token, "pquant")
            "pdraw" -> {
                val u = randomDraw("rand", fixed, stream, emptyList(), token)
                expr("vec4(fieldStatsQuantileFast(${channel}u, ${ref(u)}.x))", listOf(recorded, u), token, word)
            }
            else -> {
                val z = randomDraw("gauss", fixed, stream, emptyList(), token)
                expr("vec4(fieldStatsRead(${channel}u).mean + fieldStatsRead(${channel}u).standardDeviation * ${ref(z)}.x)",
                    listOf(recorded, z), token, word)
            }
        }
        push(result)
    }

    /**
     * A random suffix on any token: `3.r` is `3 rand *`, `<bar.R` is `<bar Rand *`, `5.poisson` is
     * `5 poisson`, and `0.2..0.8.r` is `0.2 0.8 rand mix`. See [parseRandomSuffix].
     */
    private fun processRandomSuffix(raw: String, token: Token): Boolean {
        val suffix = parseRandomSuffix(raw) { options.isBuiltin(it) || definitions[it] != null } ?: return false
        suffix.range?.let { (low, high) ->
            val a = constantVec(normalizeFloat(low), token, "random range low")
            val b = constantVec(normalizeFloat(high), token, "random range high")
            val u = randomDraw("rand", suffix.fixed, suffix.stream, emptyList(), token)
            push(expr("mix(${ref(a)}, ${ref(b)}, ${ref(u)})", listOf(a, b, u), token, "random range"))
            return true
        }
        process(Token(suffix.base, token.location))
        val value = pop(token, "${suffix.word} suffix operand")
        when (suffix.word) {
            "poisson", "coin", "dice" -> push(randomDraw(suffix.word, suffix.fixed, suffix.stream, listOf(value), token))
            else -> {
                val draw = randomDraw(suffix.word, suffix.fixed, suffix.stream, emptyList(), token)
                push(expr("(${ref(value)} * ${ref(draw)})", listOf(value, draw), token, "${suffix.word} suffix"))
            }
        }
        return true
    }

    /**
     * `<<name`, `>>name`, `latch`, `follow`, `age` and `rising`: state an invocation keeps from one frame to
     * the next in a state block's registers. Reads are always last frame's value, whatever the order of the
     * program, so `<<n 1 + >>n` counts frames.
     *
     * Only the root program keeps state. A definition compiled on its own, which nothing calls (its calls
     * are inlined), reads zero and writes nothing, so it takes no registers.
     */
    private fun processStateWord(raw: String, word: String, token: Token): Boolean {
        val read = stateReadRegex.matchEntire(raw)?.groupValues?.get(1)?.lowercase(Locale.US)
        val write = stateWriteRegex.matchEntire(raw)?.groupValues?.get(1)?.lowercase(Locale.US)
        if (read == null && write == null && word !in stackSLStateWords) return false

        fun register(name: String): Int? {
            if (functionWord != null) return -1
            return options.state.register(name, token).getOrElse {
                errorOrWarning(token, it.message ?: "state words are unavailable here")
                null
            }
        }
        fun previous(register: Int, note: String): Int =
            if (register < 0) constantVec("0.0", token, "$note (definition)")
            else expr(options.state.readGlsl(register), emptyList(), token, note)
        fun keep(register: Int, value: Int) {
            if (register >= 0) stateWrites[register] = value
        }

        when {
            read != null -> {
                stateNamesRead.putIfAbsent(read, token)
                val r = register(read) ?: run { push(constantVec("0.0", token, "<<$read (unavailable)")); return true }
                push(previous(r, "<<$read"))
            }
            write != null -> {
                stateNamesWritten.putIfAbsent(write, token)
                val value = pop(token, ">>$write", "vec4(0.0)")
                requireRaw(token, listOf(value))
                val r = register(write) ?: return true
                keep(r, value)
            }
            else -> {
                val arity = when (word) { "latch", "follow" -> 3; else -> 1 }
                val args = (0 until arity).map { pop(token, "$word operand") }.reversed()
                requireRaw(token, args)
                val r = register("~$word#${anonymousStateOrdinal++}")
                    ?: run { push(constantVec("0.0", token, "$word (unavailable)")); return true }
                val prev = previous(r, "$word previous")
                val p = ref(prev)
                val a = args.map { ref(it) }
                val next = when (word) {
                    // On above `on`, off below `off`, and between them whatever it was.
                    "latch" -> expr(
                        "vec4($p.x > 0.5 ? float(!(${a[0]}.x < ${a[2]}.x)) : float(${a[0]}.x > ${a[1]}.x))",
                        listOf(prev) + args, token, "latch"
                    )
                    // Toward the value at `rise` a frame where it is above, at `fall` where below, lane by lane.
                    "follow" -> expr(
                        "mix($p, ${a[0]}, mix(vec4(${a[2]}.x), vec4(${a[1]}.x), vec4(greaterThan(${a[0]}, $p))))",
                        listOf(prev) + args, token, "follow"
                    )
                    "age" -> expr("vec4(${a[0]}.x > 0.5 ? $p.x + 1.0 : 0.0)", listOf(prev) + args, token, "age")
                    // The register holds this frame's mask; the result is 1 on the frame it turned on.
                    else -> expr("vec4(float(${a[0]}.x > 0.5))", args, token, "rising mask")
                }
                keep(r, next)
                if (word == "rising") {
                    push(expr("vec4(float(${ref(next)}.x > 0.5 && !($p.x > 0.5)))", listOf(next, prev), token, "rising"))
                } else {
                    push(next)
                }
            }
        }
        return true
    }

    private fun populationStatExpression(statistic: String, channel: Int, value: String): String = when (statistic) {
        "rank" -> "fieldStatsRank(${channel}u, $value)"
        "zscore" -> "fieldStatsZScore(${channel}u, $value)"
        "surprise" -> "fieldStatsSurprise(${channel}u, $value)"
        "lowsurprise" -> "fieldStatsLowSurprise(${channel}u, $value)"
        "tailsurprise" -> "fieldStatsTailSurprise(${channel}u, $value)"
        "gaussrank" -> "fieldStatsGaussRank(${channel}u, $value)"
        "rzscore" -> "fieldStatsRobustZScore(${channel}u, $value)"
        "qscore" -> "fieldStatsQScore(${channel}u, $value)"
        "pmean" -> "fieldStatsRead(${channel}u).mean"
        "psd" -> "fieldStatsRead(${channel}u).standardDeviation"
        "pmin", "p0" -> "fieldStatsRead(${channel}u).minValue"
        "pmax", "p100" -> "fieldStatsRead(${channel}u).maxValue"
        "pcount" -> "float(fieldStatsRead(${channel}u).finiteCount)"
        else -> {
            val percent = statistic.removePrefix("p").toDouble().coerceIn(0.0, 100.0)
            "fieldStatsQuantileFast(${channel}u, ${normalizeFloat((percent / 100.0).toString())})"
        }
    }

    private fun observeDepth() {
        if (stack.size > maxStackDepth) maxStackDepth = stack.size
    }

    private fun leaf(
        expression: String,
        token: Token?,
        note: String,
        type: StackSLSemanticType = RawVec4,
        literalZero: Boolean = false,
        inputSource: InputSource? = null,
        assumption: StackSLInputAssumption? = null
    ): Int {
        val id = values.size
        values += StackValue(id, expression, emptyList(), token, leaf = true, note = note,
            type = type, literalZero = literalZero, inputSource = inputSource, assumption = assumption)
        return id
    }

    private fun wordReference(word: String, token: Token?): Int {
        wordReferences += StackSLWordReference(word, token)
        return -wordReferences.size
    }

    private fun isWordReference(id: Int): Boolean = id < 0

    private fun wordReference(id: Int): StackSLWordReference = wordReferences[-id - 1]

    private fun expr(
        expression: String,
        deps: List<Int>,
        token: Token,
        note: String,
        type: StackSLSemanticType? = null,
        inputSource: InputSource? = null,
        assumption: StackSLInputAssumption? = null
    ): Int {
        if (type == null) requireRaw(token, deps)
        val resultType = type ?: RawVec4
        // Text alone suffices in legacy mode. In typed mode even identical GLSL can encode
        // different weights or depend on different input contracts.
        val key = if (options.semanticTypes) ExpressionKey(expression, resultType, deps, inputSource, assumption) else null
        val cached = if (key != null) semanticExpressionCache[key] else expressionCache[expression]
        if (cached != null) return cached
        val id = values.size
        values += StackValue(id, expression, deps, token, leaf = false, note = note,
            type = resultType, inputSource = inputSource, assumption = assumption)
        if (key != null) semanticExpressionCache[key] = id else expressionCache[expression] = id
        return id
    }

    private fun requireRaw(token: Token, deps: List<Int>) {
        if (!options.semanticTypes) return
        val typed = deps.map { values[it].type }.filterNot { it == RawVec4 }.distinct()
        if (typed.isNotEmpty()) {
            errorOrWarning(token, "Word '${token.text}' has no typed overload for ${typed.joinToString()}. Use as-raw for lane access or raw arithmetic.")
        }
    }

    private fun ref(id: Int): String {
        if (isWordReference(id)) return "vec4(0.0)"
        val value = values[id]
        return if (value.leaf) value.expression else localName(id)
    }

    private fun localName(id: Int): String = "_${options.prefix}_v$id"

    private fun markReachable(id: Int, reachable: MutableSet<Int>) {
        if (isWordReference(id)) return
        if (!reachable.add(id)) return
        values[id].deps.forEach { markReachable(it, reachable) }
    }

    private fun valueStackSize(): Int = stack.count { !isWordReference(it) }

    private fun lastValueOnStack(): Int? = stack.lastOrNull { !isWordReference(it) }

    private fun warn(token: Token?, message: String) {
        val severity = if (options.semanticTypes) StackSLSeverity.ERROR else StackSLSeverity.WARNING
        diagnostics += StackSLDiagnostic(severity, message, token?.location, token?.text)
    }

    private fun errorOrWarning(token: Token, message: String) {
        diagnostics += StackSLDiagnostic(
            if (options.tolerant) StackSLSeverity.WARNING else StackSLSeverity.ERROR,
            if (options.tolerant) "$message Treating it as noop." else message,
            token.location,
            token.text
        )
    }
}

private fun tokenize(source: String): List<Token> {
    val tokens = mutableListOf<Token>()
    var i = 0
    var line = 1
    var column = 1

    fun advance(ch: Char) {
        i++
        if (ch == '\n') {
            line++
            column = 1
        } else {
            column++
        }
    }

    fun skipLineComment() {
        while (i < source.length && source[i] != '\n') advance(source[i])
    }

    while (i < source.length) {
        val ch = source[i]
        when {
            ch.isWhitespace() -> advance(ch)
            ch == '#' -> skipLineComment()
            ch == '/' && i + 1 < source.length && source[i + 1] == '/' -> skipLineComment()
            ch == '(' -> {
                while (i < source.length && source[i] != ')') advance(source[i])
                if (i < source.length) advance(source[i])
            }
            else -> {
                val startLine = line
                val startColumn = column
                val startIndex = i
                val text = buildString {
                    while (i < source.length) {
                        val c = source[i]
                        if (c.isWhitespace() || c == '#' || c == '(') break
                        if (c == '/' && i + 1 < source.length && source[i + 1] == '/') break
                        append(c)
                        advance(c)
                    }
                }
                if (text.isNotEmpty()) tokens += Token(text, StackSLSourceLocation(startLine, startColumn, startIndex))
            }
        }
    }
    return tokens
}

private fun parse(tokens: List<Token>, diagnostics: MutableList<StackSLDiagnostic>): ParsedProgram {
    val root = mutableListOf<Token>()
    val definitions = mutableListOf<Definition>()
    var index = 0
    while (index < tokens.size) {
        val token = tokens[index]
        if (token.text == ":") {
            val name = tokens.getOrNull(index + 1)
            if (name == null) {
                diagnostics += StackSLDiagnostic(StackSLSeverity.ERROR, "Expected a definition name after ':'.", token.location, token.text)
                break
            }
            val body = mutableListOf<Token>()
            index += 2
            while (index < tokens.size && tokens[index].text != ";") {
                body += tokens[index]
                index++
            }
            if (index >= tokens.size) {
                diagnostics += StackSLDiagnostic(StackSLSeverity.ERROR, "Definition '${name.text}' is missing a terminating ';'.", name.location, name.text)
            } else {
                index++
            }
            definitions += Definition(name.text, body, name.location)
        } else if (token.text == ";") {
            diagnostics += StackSLDiagnostic(StackSLSeverity.ERROR, "Unexpected ';' outside a StackSL definition.", token.location, token.text)
            index++
        } else {
            root += token
            index++
        }
    }
    return ParsedProgram(root, definitions)
}

private fun detectCallCycles(functions: List<CompiledFunction>, diagnostics: MutableList<StackSLDiagnostic>) {
    val graph = functions.associate { it.analysis.name.lowercase(Locale.US) to it.analysis.calls }
    val visiting = linkedSetOf<String>()
    val visited = linkedSetOf<String>()

    fun dfs(node: String): Boolean {
        if (node in visiting) return true
        if (!visited.add(node)) return false
        visiting += node
        val cycle = graph[node].orEmpty().any { dfs(it) }
        visiting -= node
        return cycle
    }

    graph.keys.forEach { name ->
        if (dfs(name)) {
            diagnostics += StackSLDiagnostic(StackSLSeverity.ERROR, "Recursive StackSL call cycle includes '$name'; GLSL recursion is not supported.")
        }
    }
}

private val numberPattern = """[+-]?(?:(?:\d+\.\d*)|(?:\d*\.\d+)|(?:\d+))(?:[eE][+-]?\d+)?"""
private val numberRegex = Regex("^$numberPattern$")
private val modifierAlternatives = "pulse|noise|grain|hash|saw|tri|fbm|rad|ang|wx|wy|wr|wa|cx|cy|sq|sh|q|n|j|c|s|t|r|g|b|a|x|y"
private val modifierNames = modifierAlternatives.split("|").sortedByDescending { it.length }
private val leadingNumberRegex = Regex(numberPattern)
private val numberRangeRegex = Regex("^($numberPattern)_($numberPattern)$", RegexOption.IGNORE_CASE)
private val vecLiteralRegex = Regex("""^\[\s*($numberPattern)(?:\s*,\s*($numberPattern))?(?:\s*,\s*($numberPattern))?(?:\s*,\s*($numberPattern))?\s*]$""")
private val stackSelectorLiteralPartRegex = Regex("""(\d+)([xyzwrgba]{1,4})""", RegexOption.IGNORE_CASE)
private val defaultNumberRegex = Regex("""(?<![A-Za-z_])($numberPattern)(?![A-Za-z_])""")
private val definitionNameRegex = Regex("""^[A-Za-z_][A-Za-z0-9_-]*$""")
private val localMarkCopyRegex = Regex("""^=([A-Za-z_][A-Za-z0-9_-]*)$""")
private val localMarkMoveRegex = Regex("""^>([A-Za-z_][A-Za-z0-9_-]*)$""")
private val localMarkReadRegex = Regex("""^<([A-Za-z_][A-Za-z0-9_-]*)$""")
private val localMarkMoveReservedWords = setOf(">x", ">y", ">z", ">w")
private val stackSLArityVariantRegex = Regex("""^(.+)\.(\d+|all)$""")
private val stackSLArityVariantArities = mapOf(
    "min" to (1..8).toSet(),
    "max" to (1..8).toSet(),
    "average" to (2..8).toSet(),
    "avg" to (2..8).toSet(),
    "mean" to (2..8).toSet(),
    "median" to (2..8).toSet(),
    "med" to (2..8).toSet(),
    "sort" to (2..8).toSet(),
    "intermediate" to (2..8).toSet(),
    "pulse" to (1..3).toSet(),
    "fm" to (1..3).toSet(),
    "fmchirp" to (1..9).toSet(),
    "palette" to (1..5).toSet(),
    "cos-palette" to (1..5).toSet(),
    "cosine-palette" to (1..5).toSet(),
    "saturation" to (1..2).toSet(),
    "sat-color" to (1..2).toSet(),
    "contrast" to (1..2).toSet(),
    "sigmoid" to (1..2).toSet(),
    "softplus" to (1..2).toSet(),
    "threshold" to (1..2).toSet(),
    "posterize" to (1..2).toSet(),
    "clamp" to (1..3).toSet(),
    "bias" to (1..2).toSet(),
    "gain" to (1..2).toSet(),
    "band" to (1..3).toSet(),
    "ramp" to (1..3).toSet(),
    "tile" to (1..2).toSet(),
    "twist" to (1..2).toSet(),
    "spiral" to (1..2).toSet(),
    "kaleido" to (1..2).toSet(),
    "kaleidoscope" to (1..2).toSet(),
    "laplace" to (1..2).toSet(),
    "laplacian" to (1..2).toSet(),
    "blur" to (1..2).toSet(),
    "blur5" to (1..2).toSet(),
    "blur9" to (1..2).toSet(),
    "sobel" to (1..2).toSet(),
    "gradient" to (1..2).toSet(),
    "gradient.r" to (1..2).toSet(),
    "gradient.g" to (1..2).toSet(),
    "gradient.b" to (1..2).toSet(),
    "gradient.a" to (1..2).toSet(),
    "divergence" to (1..2).toSet(),
    "curl" to (1..2).toSet(),
    "fbm3" to (1..4).toSet(),
    "fbm4" to (1..4).toSet(),
    "curl3" to (1..3).toSet(),
    "fbmd3" to (1..3).toSet(),
    "warp3" to (1..3).toSet(),
    "phacelle" to (1..4).toSet(),
    "qnoise" to (1..4).toSet(),
    "phnoise" to (1..5).toSet(),
    "directional-noise" to (1..4).toSet(),
    "directionalnoise" to (1..4).toSet(),
    "grade" to (1..4).toSet(),
    "ema" to (1..3).toSet(),
    "ema.c" to (1..3).toSet(),
    "ema.sc" to (1..3).toSet(),
    "ema-diff" to (1..3).toSet(),
    "ema-diff.c" to (1..3).toSet(),
    "ema-diff.sc" to (1..3).toSet(),
    "diff-ema" to (1..3).toSet(),
    "diff-ema.c" to (1..3).toSet(),
    "diff-ema.sc" to (1..3).toSet(),
    "dema" to (1..3).toSet(),
    "dema.c" to (1..3).toSet(),
    "dema.sc" to (1..3).toSet(),
    "bitcrush" to (1..2).toSet(),
    "bit-crush" to (1..2).toSet()
)
private val stackSLAllVariantWords = setOf(
    "min", "max",
    "average", "avg", "mean",
    "median", "med",
    "sort", "intermediate"
)
private val stackSLArityVariantWords = stackSLArityVariantArities.flatMap { (word, arities) ->
    arities.map { "$word.$it" } + if (word in stackSLAllVariantWords) listOf("$word.all") else emptyList()
}.toSet()

private fun parseNumberLiteral(text: String): String? {
    if (!numberRegex.matches(text)) return null
    return normalizeFloat(text)
}

private fun parseVecLiteral(text: String): List<String>? {
    val match = vecLiteralRegex.matchEntire(text) ?: return null
    return match.groupValues
        .drop(1)
        .filter { it.isNotEmpty() }
        .map(::normalizeFloat)
}

private fun parseStackSelectorLiteral(text: String): List<StackSelectorComponent>? {
    if (!text.startsWith("[") || !text.endsWith("]")) return null
    val body = text.drop(1).dropLast(1).trim()
    if (body.isEmpty()) return null
    val components = mutableListOf<StackSelectorComponent>()
    for (part in body.split(",")) {
        val trimmed = part.trim()
        val match = stackSelectorLiteralPartRegex.matchEntire(trimmed) ?: return null
        val stackIndex = match.groupValues[1].toIntOrNull() ?: return null
        val swizzle = parseSwizzle(match.groupValues[2]) ?: return null
        swizzle.forEach { channel ->
            components += StackSelectorComponent(stackIndex, channel)
        }
    }
    return components.takeIf { it.size in 1..4 }
}

private fun parseStackSLArityVariant(text: String): StackSLArityVariant? {
    val match = stackSLArityVariantRegex.matchEntire(text) ?: return null
    val base = match.groupValues[1]
    val rawArity = match.groupValues[2]
    if (rawArity == "all") {
        if (base !in stackSLAllVariantWords) return null
        return StackSLArityVariant(base, null, all = true)
    }
    val arity = rawArity.toIntOrNull() ?: return null
    if (base !in stackSLArityVariantArities) return null
    return StackSLArityVariant(base, arity)
}

private fun parseNumberModifier(text: String): ParsedModifierChain? {
    val amountMatch = leadingNumberRegex.find(text, 0)?.takeIf { it.range.first == 0 } ?: return null
    val amount = normalizeFloat(amountMatch.value)
    val stages = parseModifierStages(text, amountMatch.range.last + 1) ?: return null
    return ParsedModifierChain(mode = null, amount = amount, stages = stages)
}

private fun parseTopModifier(text: String): ParsedModifierChain? {
    if (text.length < 2) return null
    val mode = text.first().takeIf { it == '|' || it == ']' }?.toString() ?: return null
    val stages = parseModifierStages(text, 1) ?: return null
    return ParsedModifierChain(mode = mode, amount = null, stages = stages)
}

private fun parseModifierStages(text: String, start: Int): List<ParsedModifierStage>? {
    val stages = mutableListOf<ParsedModifierStage>()
    var index = start
    while (index < text.length) {
        val modifier = modifierNames.firstOrNull {
            text.regionMatches(index, it, 0, it.length, ignoreCase = true)
        } ?: return null
        index += modifier.length

        fun consumeNumber(): String? {
            val match = leadingNumberRegex.find(text, index)?.takeIf { it.range.first == index } ?: return null
            index = match.range.last + 1
            return normalizeFloat(match.value)
        }

        val frequency = consumeNumber()
        val phase = if (index < text.length && text[index].lowercaseChar() == 'p') {
            index++
            consumeNumber() ?: return null
        } else {
            null
        }
        val duty = if (index < text.length && text[index].lowercaseChar() == 'd') {
            index++
            consumeNumber() ?: return null
        } else {
            null
        }
        stages += ParsedModifierStage(
            modifier = modifier.lowercase(Locale.US),
            frequency = frequency,
            phase = phase,
            duty = duty
        )
    }
    return stages.takeIf { it.isNotEmpty() && index == text.length }
}

private fun parseNumberRange(text: String): Pair<String, String>? {
    val match = numberRangeRegex.matchEntire(text) ?: return null
    return normalizeFloat(match.groupValues[1]) to normalizeFloat(match.groupValues[2])
}

/**
 * Which of StackSL's token forms a number can be substituted into, for the keyframe code-blend
 * layer ([afield.animation.keyframes.planStackSLCodeBlend]).
 *
 * The distinction the blender needs from this enum is not the shape but the *cost*: a [NUMBER] or a
 * [VEC] is a plain push, so two of them can be replaced in place by `a b amount mix` and the blend
 * becomes a push constant the shader reads every frame. A [RANGE] or a [MODIFIER] carries its
 * numbers inside a token whose grammar demands literals, so those can only be blended by writing a
 * new number into the source and compiling it again.
 */
internal enum class StackSLNumericFormKind {
    /** A bare number: `0.5`, `-2`, `1e3`. One number, and a push. */
    NUMBER,

    /** A vector literal: `[0.2,0.4]`, `[1,0,0,1]`. Two to four numbers, and a push. */
    VEC,

    /** A random-range literal: `0.2_0.8`. Two numbers, and not a push. */
    RANGE,

    /** A number or top-of-stack modifier chain: `0.5s2`, `|n4p0.25`. Not a push. */
    MODIFIER,
}

/**
 * One StackSL token split into the numbers a blend may move and the text that must stay put.
 *
 * [skeleton] is one element longer than [numbers] and interleaves with it, so
 * `render(numbers.map { … })` rebuilds the token: `[0.2,0.4]` is `["[", ",", "]"]` around
 * `[0.2, 0.4]`. Rebuilding from the *original* text rather than from a canonical form is what keeps
 * a blended program looking like the program it came from — spacing, `+` signs and exponent
 * spelling included.
 */
internal class StackSLNumericForm(
    /** What form the token is, which decides whether a runtime blend can reach it. */
    val kind: StackSLNumericFormKind,
    /** The literal text between (and around) the numbers; `numbers.size + 1` elements. */
    val skeleton: List<String>,
    /** The numbers, in source order. */
    val numbers: List<Double>,
    /** Each number exactly as the token spells it, so an unchanged one can be written back as-is. */
    val texts: List<String>
) {
    /** The token with [values] written back into the numeric slots, in source order. */
    fun render(values: List<String>): String {
        require(values.size == numbers.size) { "expected ${numbers.size} values, got ${values.size}" }
        return buildString {
            skeleton.forEachIndexed { i, piece ->
                append(piece)
                if (i < values.size) append(values[i])
            }
        }
    }
}

/**
 * Read [text] as a StackSL token whose numbers can be blended, or return null when it has none that
 * may be touched.
 *
 * The recognition order is the compiler's own token dispatch, which is why this lives beside those
 * parsers rather than in the blender: `0.5s2` is a modifier chain and not the number `0.5` followed
 * by junk, and `[0x,1y]` is a stack selector whose `0` and `1` are stack positions — interpolating
 * those would silently retarget the selector at a different value. Every form the compiler reads
 * *before* it can reach a number is therefore rejected first, and only the four forms of
 * [StackSLNumericFormKind] come back.
 *
 * The modifier case cross-checks itself: the number spans are found by rescanning the token, and the
 * count must match what [parseNumberModifier] / [parseTopModifier] parsed out of the same text.
 * A rescan that drifts from the grammar returns null and the token blends as opaque text.
 */
internal fun stackSLNumericForm(text: String): StackSLNumericForm? {
    fun form(kind: StackSLNumericFormKind, spans: List<IntRange>): StackSLNumericForm? {
        val numbers = spans.map { text.substring(it).toDoubleOrNull() ?: return null }
        val skeleton = mutableListOf<String>()
        var cursor = 0
        spans.forEach { span ->
            skeleton += text.substring(cursor, span.first)
            cursor = span.last + 1
        }
        skeleton += text.substring(cursor)
        return StackSLNumericForm(kind, skeleton, numbers, spans.map { text.substring(it) })
    }

    // Forms the compiler resolves before any numeric literal. A `?pc.tint[2]` read and a `[0x,1y]`
    // selector both contain digits that are addresses, not values.
    if (parseExternalRead(text) != null) return null
    if (parseExternalWrite(text) != null) return null
    if (parseWordReference(text) != null) return null
    if (parseLocalMarkRead(text) != null) return null
    if (parseLocalMarkCopy(text) != null) return null
    if (parseLocalMarkMove(text) != null) return null
    if (parseStackSelectorLiteral(text) != null) return null

    modifierNumberSpans(text)?.let { return form(StackSLNumericFormKind.MODIFIER, it) }
    numberRangeRegex.matchEntire(text)?.let { m ->
        val spans = listOfNotNull(m.groups[1]?.range, m.groups[2]?.range)
        if (spans.size == 2) return form(StackSLNumericFormKind.RANGE, spans)
    }
    vecLiteralRegex.matchEntire(text)?.let { m ->
        val spans = (1..4).mapNotNull { m.groups[it]?.range }
        if (spans.isNotEmpty()) return form(StackSLNumericFormKind.VEC, spans)
    }
    if (numberRegex.matches(text)) return form(StackSLNumericFormKind.NUMBER, listOf(text.indices))
    return null
}

/**
 * Every number span inside a modifier chain — `0.5s2p0.25`, `|n4d0.3` — or null when [text] is not
 * one.
 *
 * This walks the chain a second time rather than threading spans through
 * [parseModifierStages], which several other call sites use for their own purposes. The walk is
 * held to the grammar by counting: the numbers found here must be exactly as many as the parsed
 * chain has, or the answer is thrown away.
 */
private fun modifierNumberSpans(text: String): List<IntRange>? {
    val spans = mutableListOf<IntRange>()
    var index: Int
    val chain: ParsedModifierChain

    val top = parseTopModifier(text)
    if (top != null) {
        chain = top
        index = 1
    } else {
        chain = parseNumberModifier(text) ?: return null
        val amount = leadingNumberRegex.find(text, 0)?.takeIf { it.range.first == 0 } ?: return null
        spans += amount.range
        index = amount.range.last + 1
    }

    fun consumeNumber(): IntRange? {
        val match = leadingNumberRegex.find(text, index)?.takeIf { it.range.first == index } ?: return null
        index = match.range.last + 1
        return match.range
    }

    while (index < text.length) {
        val modifier = modifierNames.firstOrNull {
            text.regionMatches(index, it, 0, it.length, ignoreCase = true)
        } ?: return null
        index += modifier.length

        consumeNumber()?.let { spans += it }
        if (index < text.length && text[index].lowercaseChar() == 'p') {
            index++
            spans += consumeNumber() ?: return null
        }
        if (index < text.length && text[index].lowercaseChar() == 'd') {
            index++
            spans += consumeNumber() ?: return null
        }
    }
    if (index != text.length) return null

    val expected = (if (chain.amount != null) 1 else 0) +
        chain.stages.sumOf { stage -> listOfNotNull(stage.frequency, stage.phase, stage.duty).size }
    return spans.takeIf { it.size == expected }
}

private fun normalizeFloat(text: String): String {
    return if (text.contains('.') || text.contains('e', ignoreCase = true)) text else "$text.0"
}

private fun Double.formatFloat(): String {
    val text = String.format(Locale.US, "%.8f", this).trimEnd('0').trimEnd('.')
    return if (text.contains('.')) text else "$text.0"
}

private fun parseSwizzle(word: String): String? {
    val body = if (word.startsWith(".")) word.drop(1) else word
    if (body.length !in 1..4) return null
    if (body !in swizzleWords) return null
    return body.map {
        when (it) {
            'r' -> 'x'
            'g' -> 'y'
            'b' -> 'z'
            'a' -> 'w'
            else -> it
        }
    }.joinToString("")
}

private fun parseExternalRead(word: String): String? {
    if (!word.startsWith("?")) return null
    val name = word.drop(1)
    return name.takeIf { hostGlslVec4Regex.matches(it) }
}

private fun parseWordReference(word: String): String? {
    if (!word.startsWith("'") || word.length <= 1) return null
    return word.drop(1)
}

private fun parseExternalWrite(word: String): String? {
    if (!word.startsWith("->?")) return null
    val name = word.drop(3)
    return name.takeIf { hostGlslVec4Regex.matches(it) }
}

private fun parseLocalMarkCopy(word: String): String? {
    return localMarkCopyRegex.matchEntire(word)?.groupValues?.get(1)
}

private fun parseLocalMarkMove(word: String): String? {
    if (word.lowercase(Locale.US) in localMarkMoveReservedWords) return null
    return localMarkMoveRegex.matchEntire(word)?.groupValues?.get(1)
}

private fun parseLocalMarkRead(word: String): String? {
    return localMarkReadRegex.matchEntire(word)?.groupValues?.get(1)
}

private fun swizzleExpression(value: String, swizzle: String): String = when (swizzle.length) {
    1 -> "vec4($value.${swizzle[0]})"
    2 -> "vec4($value.$swizzle, 0.0, 1.0)"
    3 -> "vec4($value.$swizzle, 1.0)"
    else -> "$value.$swizzle"
}

private fun sanitizeGlslIdentifier(name: String): String {
    val cleaned = name.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("")
    val nonEmpty = cleaned.ifBlank { "stacksl" }
    return if (nonEmpty.first().isLetter() || nonEmpty.first() == '_') nonEmpty else "_$nonEmpty"
}

private fun Int.floorMod(divisor: Int): Int = ((this % divisor) + divisor) % divisor

private val swizzleWords: Set<String> = buildSet {
    val chars = listOf("x", "y", "z", "w", "r", "g", "b", "a")
    fun build(prefix: String, depth: Int) {
        if (depth > 0) add(prefix)
        if (depth == 4) return
        chars.forEach { build(prefix + it, depth + 1) }
    }
    build("", 0)
}

private val hostGlslIdentifierPattern = """[A-Za-z_][A-Za-z0-9_]*"""
private val hostGlslIndexPattern = """\[[^\]\s]+\]"""
private val hostGlslVec4Regex = Regex("""$hostGlslIdentifierPattern(?:$hostGlslIndexPattern)*(?:\.$hostGlslIdentifierPattern(?:$hostGlslIndexPattern)*)*""")

private val namedColors = mapOf(
    "black" to "vec4(0.0, 0.0, 0.0, 1.0)",
    "white" to "vec4(1.0, 1.0, 1.0, 1.0)",
    "gray" to "vec4(0.5, 0.5, 0.5, 1.0)",
    "grey" to "vec4(0.5, 0.5, 0.5, 1.0)",
    "red" to "vec4(1.0, 0.0, 0.0, 1.0)",
    "green" to "vec4(0.0, 1.0, 0.0, 1.0)",
    "blue" to "vec4(0.0, 0.0, 1.0, 1.0)",
    "cyan" to "vec4(0.0, 1.0, 1.0, 1.0)",
    "magenta" to "vec4(1.0, 0.0, 1.0, 1.0)",
    "yellow" to "vec4(1.0, 1.0, 0.0, 1.0)",
    "orange" to "vec4(1.0, 0.45, 0.0, 1.0)"
)

// Defaults for the volumetric noise words, taken from the one place they are defined so the
// compiler, the emitted GLSL and the CPU reference cannot disagree about them.
private val FRACTAL_OCTAVES_DEFAULT = VolumetricNoiseConstants.DEFAULT_OCTAVES.toString()
private val FRACTAL_LACUNARITY_DEFAULT = VolumetricNoiseConstants.DEFAULT_LACUNARITY.toString()
private val FRACTAL_GAIN_DEFAULT = VolumetricNoiseConstants.DEFAULT_GAIN.toString()
private val CURL_EPSILON_DEFAULT = VolumetricNoiseConstants.DEFAULT_CURL_EPSILON.toString()
private val CURL_OCTAVES_DEFAULT = VolumetricNoiseConstants.DEFAULT_CURL_OCTAVES.toString()
private val GRADIENT_EPSILON_DEFAULT = VolumetricNoiseConstants.DEFAULT_GRADIENT_EPSILON.toString()
private val WARP_STRENGTH_DEFAULT = VolumetricNoiseConstants.DEFAULT_WARP_STRENGTH.toString()

private val builtinWordsCore = setOf(
    "noop", "input", "in", "uv", "p", "pos", "center", "centered", "time", "t", "hash", "h",
    "pi", "tau", "e",
    "dup", "drop", "swap", "over", "rot", "nip", "tuck",
    "vec2", "v2", "vec3", "v3", "vec4", "v4",
    "apply", "call", "invoke",
    "neg", "negate", "1-", "abs", "floor", "ceil", "fract", "sqrt", "inversesqrt", "exp", "log",
    "sin", "cos", "tan", "asin", "acos", "atan", "normalize",
    "len", "length", "len2", "length2", "len3", "length3", "len4", "length4", "luma",
    "sum", "prod", "product", "any", "all", "x+y", "xplusy", "xylen", "rgbnorm", "rgb-normalize",
    "average", "avg", "mean", "median", "med", "sort", "intermediate", "vmin", "minimum", "vmax", "maximum",
    "sat", "saturate", "clamp", "mirror", "smooth", "sigmoid", "softplus", "threshold", "posterize", "bias", "gain", "band", "ramp", "tonemap",
    "+", "add", "-", "sub", "*", "mul", "/", "div", "mod", "pow", "min", "max", "atan2",
    "dot", "distance2", "distance3", "distance", "cross", "standoff", "standoff2", "standoff3", "rotate", "rotates",
    "tile", "repeat", "polar", "cart", "cartesian", "twist", "spiral", "kaleido", "kaleidoscope",
    ">x", ">y", ">z", ">w", "lt", "<", "lte", "<=", "gt", ">", "gte", ">=", "eq", "=", "neq", "!=", "<>",
    "and", "or", "not", "xor", "bitxor", "gray-code", "graycode", "gray-encode", "gray-decode", "ungray", "lfsr", "bitcrush", "bit-crush",
    "mix", "lerp", "mix.c", "lerp.c", "mix.sc", "lerp.sc", "select", "if", "step", "smoothstep", "pow.safe",
    "noise", "perlin", "fbm", "pulse", "fm", "fmchirp", "palette", "cos-palette", "cosine-palette",
    "noise3", "noise4", "fbm3", "fbm4", "curl3", "fbmd3", "warp3", "worley3", "voronoi3",
    "qnoise", "phnoise", "phrot",
    "ryb", "ryb2rgb", "from-ryb", "rgb2ryb", "to-ryb", "ryb.c", "ryb2rgb.c", "from-ryb.c", "rgb2ryb.c", "to-ryb.c",
    "oklab", "oklab2rgb", "from-oklab", "rgb2oklab", "to-oklab",
    "saturation", "sat-color", "contrast", "grade",
    "alpha", "alpha.c", "alpha.sc",
    "ema", "ema.c", "ema.sc", "ema-diff", "ema-diff.c", "ema-diff.sc", "diff-ema", "diff-ema.c", "diff-ema.sc", "dema", "dema.c", "dema.sc",
    "sample", "sample0", "sample1", "sample2", "sample3",
    "sample.w", "sample0.w", "sample1.w", "sample2.w", "sample3.w",
    "sample-abs", "sample0-abs", "sample1-abs", "sample2-abs", "sample3-abs",
    "sample-abs.w", "sample0-abs.w", "sample1-abs.w", "sample2-abs.w", "sample3-abs.w",
    "prev", "state", "gather", "gather0", "gather1", "gather2", "gather3",
    "gather.w", "gather0.w", "gather1.w", "gather2.w", "gather3.w",
    "texelsize", "texel-size", "texture-size", "texturesize",
    "texelsize0", "texel-size0", "texture-size0", "texturesize0",
    "texelsize1", "texel-size1", "texture-size1", "texturesize1",
    "texelsize2", "texel-size2", "texture-size2", "texturesize2",
    "texelsize3", "texel-size3", "texture-size3", "texturesize3",
    "crosssample", "cross-sample",
    "crosssample.r", "crosssample.g", "crosssample.b", "crosssample.a",
    "cross-sample.r", "cross-sample.g", "cross-sample.b", "cross-sample.a",
    "rcrosssample", "r-cross-sample",
    "rcrosssample.r", "rcrosssample.g", "rcrosssample.b", "rcrosssample.a",
    "r-cross-sample.r", "r-cross-sample.g", "r-cross-sample.b", "r-cross-sample.a",
    "laplace", "laplacian", "blur", "blur5", "blur9", "sobel", "gradient",
    "gradient.r", "gradient.g", "gradient.b", "gradient.a",
    "divergence", "curl",
    "phacelle", "directional-noise", "directionalnoise",
    "0->", "1->", "2->", "3->", "->0", "->1", "->2", "->3"
)

/**
 * The words a human is expected to look up: the literal vocabulary plus the named colors, but
 * WITHOUT the mechanically generated surface — arity variants like `fbm3.2` and the ~1100 swizzles
 * — which would drown any documentation page that tried to list them.
 *
 * Exposed so [afield.lang.stacksl] documentation coverage can be checked against the compiler itself
 * rather than against a hand-maintained second list, which is the usual way these rot.
 */
private val assumeSpinWord = Regex("""assume-c-?\d+""")
private val complexUnaryWords = setOf("conj", "norm2", "real", "imag", ".re", ".im")

internal val stackSLTypedWords: Set<String> =
    complexUnaryWords + setOf("assume-c1", "assume-r0", "as-raw", "i", "cis", "to-complex", "tanh")

val stackSLDocumentableWords: Set<String> = builtinWordsCore + namedColors.keys + (stackSLRandomWords - stackSLRandomGpuWords)

private val populationStatWords = setOf(
    "rank", "zscore", "pmean", "psd", "pmin", "pmax", "pcount",
    "surprise", "lowsurprise", "tailsurprise", "gaussrank", "rzscore", "qscore"
)
private val populationQuantileRegex = Regex("""p(100|\d{1,2})(\.\d+)?""")
private val populationComparisonRegex =
    Regex("""\.([xyzwrgba]?)(<=|>=|<|>)(p(?:100|\d{1,2})(?:\.\d+)?|pmean)""")

/**
 * The population words, which measure a value across every invocation of the shader through a
 * `fieldStats` block (`rank`, `zscore`, `pmean`, `psd`, `pmin`, `pmax`, `pcount`). Kept out of
 * [stackSLDocumentableWords] because they need a GPU block to run, so the CPU backend cannot.
 */
val stackSLPopulationWords: Set<String> = populationStatWords

/**
 * The state words, which keep a register per invocation from one frame to the next through a state block
 * (`stateHere`): `latch`, `follow`, `age` and `rising`. `<<name` and `>>name` are syntax rather than words.
 */
val stackSLStateWords: Set<String> = setOf("latch", "follow", "age", "rising")

private val stateReadRegex = Regex("^<<([A-Za-z_][A-Za-z0-9_-]*)$")
private val stateWriteRegex = Regex("^>>([A-Za-z_][A-Za-z0-9_-]*)$")

/** [stackSLPopulationWords] plus every quantile word `p0` … `p100`. */
val stackSLPopulationAllWords: Set<String> = populationStatWords + (0..100).map { "p$it" }

private val builtinWords = builtinWordsCore + stackSLArityVariantWords + namedColors.keys +
    swizzleWords + swizzleWords.map { ".$it" } + stackSLPopulationAllWords + stackSLStateWords +
    stackSLRandomWords + stackSLRandomPopulationWords

/**
 * Everything the compiler will accept as a word, including the mechanically generated arity
 * variants and swizzles. Used by the coverage guard's reverse direction, where a cheatsheet row
 * naming `rgba` or `.xy` is legitimate and must not be reported as a typo.
 */
val stackSLAllWords: Set<String> get() = builtinWords + stackSLTypedWords

private val bareSwizzleReservedWords = setOf("ryb")



private fun helperSource(prefix: String, helpers: Set<String>): String {
    if (helpers.isEmpty()) return ""
    return buildString {
        if ("asVec4" in helpers) {
            appendLine("vec4 ${prefix}_asVec4(vec4 v) { return v; }")
            appendLine("vec4 ${prefix}_asVec4(vec3 v) { return vec4(v, 1.0); }")
            appendLine("vec4 ${prefix}_asVec4(vec2 v) { return vec4(v, 0.0, 1.0); }")
            appendLine("vec4 ${prefix}_asVec4(float v) { return vec4(v); }")
            appendLine("vec4 ${prefix}_asVec4(int v) { return vec4(float(v)); }")
            appendLine("vec4 ${prefix}_asVec4(uint v) { return vec4(float(v)); }")
            appendLine()
        }
        if ("softClamp01" in helpers) {
            appendLine("vec4 ${prefix}_softClamp01(vec4 x) {")
            appendLine("    vec4 k = vec4(5.0);")
            appendLine("    vec4 lo = vec4(1.0) / (vec4(1.0) + exp(k));")
            appendLine("    vec4 hi = vec4(1.0) / (vec4(1.0) + exp(-k));")
            appendLine("    vec4 y = vec4(1.0) / (vec4(1.0) + exp(-k * (x * vec4(2.0) - vec4(1.0))));")
            appendLine("    return clamp((y - lo) / (hi - lo), vec4(0.0), vec4(1.0));")
            appendLine("}")
            appendLine()
        }
        if ("safeDiv" in helpers || "safeMod" in helpers) {
            appendLine("vec4 ${prefix}_safeDiv(vec4 a, vec4 b) {")
            appendLine("    return a / mix(vec4(0.00001), b, greaterThan(abs(b), vec4(0.00001)));")
            appendLine("}")
            appendLine()
        }
        if ("safeMod" in helpers) {
            appendLine("vec4 ${prefix}_safeMod(vec4 a, vec4 b) {")
            appendLine("    vec4 safeB = mix(vec4(1.0), b, greaterThan(abs(b), vec4(0.00001)));")
            appendLine("    return mod(a, safeB);")
            appendLine("}")
            appendLine()
        }
        if ("safeNormalize" in helpers) {
            appendLine("vec4 ${prefix}_safeNormalize(vec4 value) {")
            appendLine("    return value / max(length(value), 0.00001);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_safeNormalize2(vec4 value) {")
            appendLine("    return value / max(length(value.xy), 0.00001);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_safeNormalize3(vec4 value) {")
            appendLine("    return value / max(length(value.xyz), 0.00001);")
            appendLine("}")
            appendLine()
        }
        if ("domain" in helpers) {
            appendLine("vec4 ${prefix}_polar(vec4 coord) {")
            appendLine("    return vec4(length(coord.xy), atan(coord.y, coord.x), coord.z, coord.w);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_cart(vec4 polarCoord) {")
            appendLine("    return vec4(vec2(cos(polarCoord.y), sin(polarCoord.y)) * polarCoord.x, polarCoord.z, polarCoord.w);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_twist(vec4 coord, vec4 amount) {")
            appendLine("    float angle = length(coord.xy) * amount.x;")
            appendLine("    float c = cos(angle);")
            appendLine("    float s = sin(angle);")
            appendLine("    return vec4(coord.x * c - coord.y * s, coord.x * s + coord.y * c, coord.z, coord.w);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_spiral(vec4 coord, vec4 amount) {")
            appendLine("    float r = length(coord.xy);")
            appendLine("    float angle = atan(coord.y, coord.x) + r * amount.x + log(max(r, 0.00001)) * amount.y;")
            appendLine("    return vec4(vec2(cos(angle), sin(angle)) * r, coord.z, coord.w);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_kaleido(vec4 coord, vec4 sectors) {")
            appendLine("    float n = max(abs(sectors.x), 1.0);")
            appendLine("    float sector = 6.283185307179586 / n;")
            appendLine("    float r = length(coord.xy);")
            appendLine("    float a = atan(coord.y, coord.x);")
            appendLine("    a = abs(mod(a + sector * 0.5, sector) - sector * 0.5);")
            appendLine("    return vec4(vec2(cos(a), sin(a)) * r, coord.z, coord.w);")
            appendLine("}")
            appendLine()
        }
        if ("valueNoise" in helpers) {
            appendLine("float ${prefix}_hash11(float p) {")
            appendLine("    return fract(sin(p * 127.1) * 43758.5453123);")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_valueNoise1(float p) {")
            appendLine("    float i = floor(p);")
            appendLine("    float f = fract(p);")
            appendLine("    float u = f * f * (3.0 - 2.0 * f);")
            appendLine("    return mix(${prefix}_hash11(i), ${prefix}_hash11(i + 1.0), u);")
            appendLine("}")
            appendLine()
        }
        val needsHash21 = "noise" in helpers || "fbm" in helpers ||
            "randomCrossSample" in helpers || "randomCrossSampleChannel" in helpers
        if (needsHash21) {
            appendLine(
                """
                float ${prefix}_hash21(vec2 p) {
                    precise vec2 scaled = p * vec2(123.34, 456.21);
                    precise vec2 f = fract(scaled);
                    precise vec2 offset = f + vec2(45.32);
                    precise float d = dot(f, offset);
                    precise vec2 mixed = f + d;
                    precise float product = mixed.x * mixed.y;
                    return fract(product);
                }
                """.trimIndent()
            )
            appendLine()
        }
        if ("noise" in helpers || "fbm" in helpers) {
            appendLine(
                """
                float ${prefix}_noise(vec2 p) {
                    precise vec2 i = floor(p);
                    precise vec2 f = fract(p);
                    precise vec2 f2 = f * f;
                    precise vec2 twiceF = 2.0 * f;
                    precise vec2 threeMinusTwiceF = vec2(3.0) - twiceF;
                    precise vec2 u = f2 * threeMinusTwiceF;
                    precise float a = ${prefix}_hash21(i + vec2(0.0, 0.0));
                    precise float b = ${prefix}_hash21(i + vec2(1.0, 0.0));
                    precise float c = ${prefix}_hash21(i + vec2(0.0, 1.0));
                    precise float d = ${prefix}_hash21(i + vec2(1.0, 1.0));
                    precise float ab = mix(a, b, u.x);
                    precise float cd = mix(c, d, u.x);
                    precise float value = mix(ab, cd, u.y);
                    return value;
                }
                """.trimIndent()
            )
            appendLine()
        }
        if ("fbm" in helpers) {
            appendLine(
                """
                float ${prefix}_fbm(vec2 p) {
                    precise float value = 0.0;
                    precise float amplitude = 0.5;
                    mat2 warp = mat2(1.6, 1.2, -1.2, 1.6);
                    for (int i = 0; i < 5; i++) {
                        precise float octave = ${prefix}_noise(p);
                        precise float weighted = amplitude * octave;
                        value = value + weighted;
                        precise vec2 warped = warp * p;
                        precise vec2 translated = warped + vec2(17.17);
                        p = translated;
                        precise float nextAmplitude = amplitude * 0.5;
                        amplitude = nextAmplitude;
                    }
                    return value;
                }
                """.trimIndent()
            )
            appendLine()
        }
        if ("pulse" in helpers) {
            appendLine("vec4 ${prefix}_pulse(vec4 x, vec4 center, vec4 width) {")
            appendLine("    vec4 w = max(abs(width), vec4(0.00001));")
            appendLine("    return smoothstep(center - w, center, x) - smoothstep(center, center + w, x);")
            appendLine("}")
            appendLine()
        }
        if ("shaping" in helpers) {
            appendLine("vec4 ${prefix}_bias(vec4 value, vec4 amount) {")
            appendLine("    vec4 b = clamp(amount, vec4(0.00001), vec4(0.99999));")
            appendLine("    return value / (((vec4(1.0) / b - vec4(2.0)) * (vec4(1.0) - value)) + vec4(1.0));")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_gain(vec4 value, vec4 amount) {")
            appendLine("    vec4 lo = ${prefix}_bias(value * vec4(2.0), amount) * vec4(0.5);")
            appendLine("    vec4 hi = vec4(1.0) - ${prefix}_bias((vec4(1.0) - value) * vec4(2.0), amount) * vec4(0.5);")
            appendLine("    return mix(lo, hi, step(vec4(0.5), value));")
            appendLine("}")
            appendLine()
        }
        if ("fm" in helpers) {
            appendLine("vec4 ${prefix}_fm(vec4 phase, vec4 carrier, vec4 modulator) {")
            appendLine("    return sin(phase + modulator * sin(carrier));")
            appendLine("}")
            appendLine()
        }
        if ("fmchirp" in helpers) {
            appendLine("vec4 ${prefix}_fmchirpSignedPow(vec4 x, vec4 exponent) {")
            appendLine("    vec4 ax = abs(x);")
            appendLine("    vec4 e = max(exponent, vec4(0.0001));")
            appendLine("    vec4 y = pow(max(ax, vec4(0.00000001)), e);")
            appendLine("    return sign(x) * y;")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_fmchirp(vec4 x, vec4 freq, vec4 mod, vec4 modPhase, vec4 phase, vec4 chirp, vec4 modChirp, vec4 inputPow, vec4 outputPow) {")
            appendLine("    vec4 xWarped = ${prefix}_fmchirpSignedPow(x, inputPow);")
            appendLine("    vec4 xx = xWarped * xWarped;")
            appendLine("    vec4 modPhaseValue = 6.283185307179586 * (mod * xWarped + modPhase + modChirp * xx);")
            appendLine("    vec4 phaseValue = 6.283185307179586 * (freq * xWarped + phase + chirp * xx);")
            appendLine("    vec4 q = sin(phaseValue + sin(modPhaseValue));")
            appendLine("    return x + ${prefix}_fmchirpSignedPow(q, outputPow);")
            appendLine("}")
            appendLine()
        }
        if ("palette" in helpers) {
            appendLine("vec4 ${prefix}_palette(vec4 t, vec4 a, vec4 b, vec4 c, vec4 d) {")
            appendLine("    return a + b * cos(6.283185307179586 * (c * t + d));")
            appendLine("}")
            appendLine()
        }
        if ("saturation" in helpers) {
            appendLine("vec4 ${prefix}_saturation(vec4 color, float amount) {")
            appendLine("    float luma = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));")
            appendLine("    return vec4(mix(vec3(luma), color.rgb, amount), color.a);")
            appendLine("}")
            appendLine()
        }
        if ("contrast" in helpers) {
            appendLine("vec4 ${prefix}_contrast(vec4 color, vec4 amount) {")
            appendLine("    return (color - vec4(0.5)) * amount + vec4(0.5);")
            appendLine("}")
            appendLine()
        }
        if ("grade" in helpers) {
            appendLine("vec4 ${prefix}_grade(vec4 color, vec4 lift, vec4 gain, vec4 gamma) {")
            appendLine("    vec4 safeGamma = max(abs(gamma), vec4(0.0001));")
            appendLine("    return pow(max((color + lift) * gain, vec4(0.0)), safeGamma);")
            appendLine("}")
            appendLine()
        }
        if ("tonemap" in helpers) {
            appendLine("vec4 ${prefix}_tonemap(vec4 color) {")
            appendLine("    vec3 c = max(color.rgb, vec3(0.0));")
            appendLine("    c = c / (c + vec3(1.0));")
            appendLine("    return vec4(c, color.a);")
            appendLine("}")
            appendLine()
        }
        if ("reduce" in helpers) {
            appendLine("float ${prefix}_sum4(vec4 v) {")
            appendLine("    return dot(v, vec4(1.0));")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_prod4(vec4 v) {")
            appendLine("    return v.x * v.y * v.z * v.w;")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_any4(vec4 v) {")
            appendLine("    vec4 m = step(vec4(0.5), abs(v));")
            appendLine("    return max(max(m.x, m.y), max(m.z, m.w));")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_all4(vec4 v) {")
            appendLine("    vec4 m = step(vec4(0.5), abs(v));")
            appendLine("    return min(min(m.x, m.y), min(m.z, m.w));")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_avg4(vec4 v) {")
            appendLine("    return dot(v, vec4(0.25));")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_min4(vec4 v) {")
            appendLine("    return min(min(v.x, v.y), min(v.z, v.w));")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_max4(vec4 v) {")
            appendLine("    return max(max(v.x, v.y), max(v.z, v.w));")
            appendLine("}")
            appendLine()
            appendLine("float ${prefix}_median4(vec4 v) {")
            appendLine("    float a = min(v.x, v.y);")
            appendLine("    float b = max(v.x, v.y);")
            appendLine("    float c = min(v.z, v.w);")
            appendLine("    float d = max(v.z, v.w);")
            appendLine("    return 0.5 * (max(a, c) + min(b, d));")
            appendLine("}")
            appendLine()
        }
        if ("bits" in helpers) {
            appendLine("uvec4 ${prefix}_toBits16(vec4 v) {")
            appendLine("    return uvec4(round(clamp(v, vec4(0.0), vec4(1.0)) * 65535.0));")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_fromBits16(uvec4 v) {")
            appendLine("    return vec4(v & uvec4(65535u)) / 65535.0;")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_xor(vec4 a, vec4 b) {")
            appendLine("    return ${prefix}_fromBits16(${prefix}_toBits16(a) ^ ${prefix}_toBits16(b));")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_bitcrush(vec4 value, vec4 bits) {")
            appendLine("    vec4 b = clamp(floor(abs(bits)), vec4(1.0), vec4(16.0));")
            appendLine("    vec4 levels = exp2(b) - vec4(1.0);")
            appendLine("    return floor(clamp(value, vec4(0.0), vec4(1.0)) * levels + vec4(0.5)) / levels;")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_grayCode(vec4 v) {")
            appendLine("    uvec4 x = ${prefix}_toBits16(v);")
            appendLine("    return ${prefix}_fromBits16(x ^ (x >> uvec4(1u)));")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_grayDecode(vec4 v) {")
            appendLine("    uvec4 x = ${prefix}_toBits16(v);")
            appendLine("    x ^= x >> uvec4(1u);")
            appendLine("    x ^= x >> uvec4(2u);")
            appendLine("    x ^= x >> uvec4(4u);")
            appendLine("    x ^= x >> uvec4(8u);")
            appendLine("    return ${prefix}_fromBits16(x);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_lfsr(vec4 state) {")
            appendLine("    uvec4 x = max(${prefix}_toBits16(state), uvec4(1u));")
            appendLine("    uvec4 neighbor = x.yzwx;")
            appendLine("    uvec4 feedback = (x ^ (x >> uvec4(2u)) ^ (x >> uvec4(3u)) ^ (x >> uvec4(5u)) ^ neighbor) & uvec4(1u);")
            appendLine("    x = ((x >> uvec4(1u)) | (feedback << uvec4(15u))) & uvec4(65535u);")
            appendLine("    return ${prefix}_fromBits16(x);")
            appendLine("}")
            appendLine()
        }
        if ("ryb2rgb" in helpers || "ryb2rgbClamped" in helpers) {
            appendLine("vec4 ${prefix}_ryb2rgb(vec4 color) {")
            appendLine("    vec3 c = color.rgb;")
            appendLine("    float r = c.r;")
            appendLine("    float y = c.g;")
            appendLine("    float b = c.b;")
            appendLine("    float white = min(min(r, y), b);")
            appendLine("    r -= white;")
            appendLine("    y -= white;")
            appendLine("    b -= white;")
            appendLine("    float maxYellow = max(max(r, y), b);")
            appendLine("    float g = min(y, b);")
            appendLine("    y -= g;")
            appendLine("    b -= g;")
            appendLine("    if (b > 0.0 && g > 0.0) {")
            appendLine("        b *= 2.0;")
            appendLine("        g *= 2.0;")
            appendLine("    }")
            appendLine("    r += y;")
            appendLine("    g += y;")
            appendLine("    float maxGreen = max(max(r, g), b);")
            appendLine("    if (maxGreen > 0.0) {")
            appendLine("        float n = maxYellow / maxGreen;")
            appendLine("        r *= n;")
            appendLine("        g *= n;")
            appendLine("        b *= n;")
            appendLine("    }")
            appendLine("    return vec4(vec3(r + white, g + white, b + white), color.a);")
            appendLine("}")
            appendLine()
        }
        if ("ryb2rgbClamped" in helpers) {
            appendLine("vec4 ${prefix}_ryb2rgb_c(vec4 color) {")
            appendLine("    vec4 converted = ${prefix}_ryb2rgb(vec4(clamp(color.rgb, vec3(0.0), vec3(1.0)), color.a));")
            appendLine("    return vec4(clamp(converted.rgb, vec3(0.0), vec3(1.0)), color.a);")
            appendLine("}")
            appendLine()
        }
        if ("rgb2ryb" in helpers || "rgb2rybClamped" in helpers) {
            appendLine("vec4 ${prefix}_rgb2ryb(vec4 color) {")
            appendLine("    vec3 c = color.rgb;")
            appendLine("    float r = c.r;")
            appendLine("    float g = c.g;")
            appendLine("    float b = c.b;")
            appendLine("    float white = min(min(r, g), b);")
            appendLine("    r -= white;")
            appendLine("    g -= white;")
            appendLine("    b -= white;")
            appendLine("    float maxGreen = max(max(r, g), b);")
            appendLine("    float y = min(r, g);")
            appendLine("    r -= y;")
            appendLine("    g -= y;")
            appendLine("    if (b > 0.0 && g > 0.0) {")
            appendLine("        b *= 0.5;")
            appendLine("        g *= 0.5;")
            appendLine("    }")
            appendLine("    y += g;")
            appendLine("    b += g;")
            appendLine("    float maxYellow = max(max(r, y), b);")
            appendLine("    if (maxYellow > 0.0) {")
            appendLine("        float n = maxGreen / maxYellow;")
            appendLine("        r *= n;")
            appendLine("        y *= n;")
            appendLine("        b *= n;")
            appendLine("    }")
            appendLine("    return vec4(vec3(r + white, y + white, b + white), color.a);")
            appendLine("}")
            appendLine()
        }
        if ("rgb2rybClamped" in helpers) {
            appendLine("vec4 ${prefix}_rgb2ryb_c(vec4 color) {")
            appendLine("    vec4 converted = ${prefix}_rgb2ryb(vec4(clamp(color.rgb, vec3(0.0), vec3(1.0)), color.a));")
            appendLine("    return vec4(clamp(converted.rgb, vec3(0.0), vec3(1.0)), color.a);")
            appendLine("}")
            appendLine()
        }
        if ("rgb2oklab" in helpers) {
            appendLine("vec4 ${prefix}_rgb2oklab(vec4 color) {")
            appendLine("    vec3 rgb = color.rgb;")
            appendLine("    vec3 lms = mat3(")
            appendLine("        0.4122214708, 0.2119034982, 0.0883024619,")
            appendLine("        0.5363325363, 0.6806995451, 0.2817188376,")
            appendLine("        0.0514459929, 0.1073969566, 0.6299787005")
            appendLine("    ) * rgb;")
            appendLine("    vec3 lmsPrime = sign(lms) * pow(abs(lms), vec3(1.0 / 3.0));")
            appendLine("    vec3 lab = mat3(")
            appendLine("        0.2104542553, 1.9779984951, 0.0259040371,")
            appendLine("        0.7936177850, -2.4285922050, 0.7827717662,")
            appendLine("        -0.0040720468, 0.4505937099, -0.8086757660")
            appendLine("    ) * lmsPrime;")
            appendLine("    return vec4(lab, color.a);")
            appendLine("}")
            appendLine()
        }
        if ("oklab2rgb" in helpers) {
            appendLine("vec4 ${prefix}_oklab2rgb(vec4 color) {")
            appendLine("    float l = color.x + 0.3963377774 * color.y + 0.2158037573 * color.z;")
            appendLine("    float m = color.x - 0.1055613458 * color.y - 0.0638541728 * color.z;")
            appendLine("    float s = color.x - 0.0894841775 * color.y - 1.2914855480 * color.z;")
            appendLine("    vec3 lms = vec3(l * l * l, m * m * m, s * s * s);")
            appendLine("    vec3 rgb = mat3(")
            appendLine("        4.0767416621, -1.2684380046, -0.0041960863,")
            appendLine("        -3.3077115913, 2.6097574011, -0.7034186147,")
            appendLine("        0.2309699292, -0.3413193965, 1.7076147010")
            appendLine("    ) * lms;")
            appendLine("    return vec4(rgb, color.a);")
            appendLine("}")
            appendLine()
        }
        if ("ema" in helpers) {
            appendLine("vec4 ${prefix}_ema(vec4 current, vec4 previous, vec4 alpha) {")
            appendLine("    return mix(previous, current, alpha);")
            appendLine("}")
            appendLine()
        }
        if ("alpha" in helpers) {
            appendLine("vec4 ${prefix}_alpha(vec4 baseAlpha, vec4 modulation, vec4 range) {")
            appendLine("    vec4 alphaSign = mix(vec4(1.0), vec4(-1.0), lessThan(baseAlpha, vec4(0.0)));")
            appendLine("    vec4 lambda = -log(max(abs(baseAlpha), vec4(0.000001)));")
            appendLine("    vec4 rateMul = pow(range, modulation);")
            appendLine("    return alphaSign * exp(-lambda * rateMul);")
            appendLine("}")
            appendLine()
        }
        if ("alphaClamped" in helpers) {
            appendLine("vec4 ${prefix}_alpha_c(vec4 baseAlpha, vec4 modulation, vec4 range) {")
            appendLine("    baseAlpha = clamp(baseAlpha, vec4(0.000001), vec4(0.999999));")
            appendLine("    modulation = clamp(modulation, vec4(-1.0), vec4(1.0));")
            appendLine("    vec4 lambda = -log(baseAlpha);")
            appendLine("    vec4 rateMul = pow(range, modulation);")
            appendLine("    return exp(-lambda * rateMul);")
            appendLine("}")
            appendLine()
        }
        if ("alphaSoft" in helpers) {
            appendLine("vec4 ${prefix}_alpha_sc(vec4 baseAlpha, vec4 modulation, vec4 range) {")
            appendLine("    baseAlpha = clamp(${prefix}_softClamp01(baseAlpha), vec4(0.000001), vec4(0.999999));")
            appendLine("    modulation = ${prefix}_softClamp01(modulation * vec4(0.5) + vec4(0.5)) * vec4(2.0) - vec4(1.0);")
            appendLine("    vec4 lambda = -log(baseAlpha);")
            appendLine("    vec4 rateMul = pow(range, modulation);")
            appendLine("    return exp(-lambda * rateMul);")
            appendLine("}")
            appendLine()
        }
        if ("sample" in helpers || "sampleAbs" in helpers || "gather" in helpers ||
            "sampleWrap" in helpers || "sampleAbsWrap" in helpers || "gatherWrap" in helpers) {
            if ("sample" in helpers) {
                appendLine("vec4 ${prefix}_sample(sampler2D sourceTexture, vec4 base, vec4 offset) {")
                appendLine("    return texture(sourceTexture, base.xy + offset.xy);")
                appendLine("}")
                appendLine()
            }
            if ("sampleWrap" in helpers) {
                appendLine("vec4 ${prefix}_sample_w(sampler2D sourceTexture, vec4 base, vec4 offset) {")
                appendLine("    return texture(sourceTexture, fract(base.xy + offset.xy));")
                appendLine("}")
                appendLine()
            }
            if ("sampleAbs" in helpers) {
                appendLine("vec4 ${prefix}_sampleAbs(sampler2D sourceTexture, vec4 coord) {")
                appendLine("    return texture(sourceTexture, coord.xy);")
                appendLine("}")
                appendLine()
            }
            if ("sampleAbsWrap" in helpers) {
                appendLine("vec4 ${prefix}_sampleAbs_w(sampler2D sourceTexture, vec4 coord) {")
                appendLine("    return texture(sourceTexture, fract(coord.xy));")
                appendLine("}")
                appendLine()
            }
            if ("gather" in helpers) {
                appendLine("vec4 ${prefix}_gather(sampler2D sourceTexture, vec4 base, vec4 offset) {")
                appendLine("    return textureGather(sourceTexture, base.xy + offset.xy, 0);")
                appendLine("}")
                appendLine()
            }
            if ("gatherWrap" in helpers) {
                appendLine("vec4 ${prefix}_gather_w(sampler2D sourceTexture, vec4 base, vec4 offset) {")
                appendLine("    return textureGather(sourceTexture, fract(base.xy + offset.xy), 0);")
                appendLine("}")
                appendLine()
            }
        }
        if ("neighborhood" in helpers) {
            appendLine("float ${prefix}_luma(vec4 color) {")
            appendLine("    return dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_laplace(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    vec4 c = texture(sourceTexture, center.xy);")
            appendLine("    vec4 px = texture(sourceTexture, center.xy + rx);")
            appendLine("    vec4 nx = texture(sourceTexture, center.xy - rx);")
            appendLine("    vec4 py = texture(sourceTexture, center.xy + ry);")
            appendLine("    vec4 ny = texture(sourceTexture, center.xy - ry);")
            appendLine("    return px + nx + py + ny - c * vec4(4.0);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_blur5(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    vec4 c = texture(sourceTexture, center.xy) * vec4(4.0);")
            appendLine("    c += texture(sourceTexture, center.xy + rx);")
            appendLine("    c += texture(sourceTexture, center.xy - rx);")
            appendLine("    c += texture(sourceTexture, center.xy + ry);")
            appendLine("    c += texture(sourceTexture, center.xy - ry);")
            appendLine("    return c * vec4(0.125);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_blur9(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    vec4 c = texture(sourceTexture, center.xy) * vec4(4.0);")
            appendLine("    c += (texture(sourceTexture, center.xy + rx) + texture(sourceTexture, center.xy - rx) + texture(sourceTexture, center.xy + ry) + texture(sourceTexture, center.xy - ry)) * vec4(2.0);")
            appendLine("    c += texture(sourceTexture, center.xy + rx + ry);")
            appendLine("    c += texture(sourceTexture, center.xy + rx - ry);")
            appendLine("    c += texture(sourceTexture, center.xy - rx + ry);")
            appendLine("    c += texture(sourceTexture, center.xy - rx - ry);")
            appendLine("    return c * vec4(0.0625);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_gradient(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    float gx = ${prefix}_luma(texture(sourceTexture, center.xy + rx)) - ${prefix}_luma(texture(sourceTexture, center.xy - rx));")
            appendLine("    float gy = ${prefix}_luma(texture(sourceTexture, center.xy + ry)) - ${prefix}_luma(texture(sourceTexture, center.xy - ry));")
            appendLine("    return vec4(gx, gy, length(vec2(gx, gy)), 1.0);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_gradientChannel(sampler2D sourceTexture, vec4 center, vec4 radius, int channel) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    float gx = texture(sourceTexture, center.xy + rx)[channel] - texture(sourceTexture, center.xy - rx)[channel];")
            appendLine("    float gy = texture(sourceTexture, center.xy + ry)[channel] - texture(sourceTexture, center.xy - ry)[channel];")
            appendLine("    return vec4(gx, gy, length(vec2(gx, gy)), 1.0);")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_sobel(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    float tl = ${prefix}_luma(texture(sourceTexture, center.xy - rx + ry));")
            appendLine("    float tc = ${prefix}_luma(texture(sourceTexture, center.xy + ry));")
            appendLine("    float tr = ${prefix}_luma(texture(sourceTexture, center.xy + rx + ry));")
            appendLine("    float ml = ${prefix}_luma(texture(sourceTexture, center.xy - rx));")
            appendLine("    float mr = ${prefix}_luma(texture(sourceTexture, center.xy + rx));")
            appendLine("    float bl = ${prefix}_luma(texture(sourceTexture, center.xy - rx - ry));")
            appendLine("    float bc = ${prefix}_luma(texture(sourceTexture, center.xy - ry));")
            appendLine("    float br = ${prefix}_luma(texture(sourceTexture, center.xy + rx - ry));")
            appendLine("    float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;")
            appendLine("    float gy = tl + 2.0 * tc + tr - bl - 2.0 * bc - br;")
            appendLine("    return vec4(length(vec2(gx, gy)));")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_divergence(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    float dx = texture(sourceTexture, center.xy + rx).x - texture(sourceTexture, center.xy - rx).x;")
            appendLine("    float dy = texture(sourceTexture, center.xy + ry).y - texture(sourceTexture, center.xy - ry).y;")
            appendLine("    return vec4(0.5 * (dx + dy));")
            appendLine("}")
            appendLine()
            appendLine("vec4 ${prefix}_curl(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    float dvyDx = texture(sourceTexture, center.xy + rx).y - texture(sourceTexture, center.xy - rx).y;")
            appendLine("    float dvxDy = texture(sourceTexture, center.xy + ry).x - texture(sourceTexture, center.xy - ry).x;")
            appendLine("    return vec4(0.5 * (dvyDx - dvxDy));")
            appendLine("}")
            appendLine()
        }
        if ("crossSampleChannel" in helpers) {
            appendLine("vec4 ${prefix}_crossSampleChannelTaps(sampler2D sourceTexture, vec4 center, vec4 radius, int channel) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    vec4 px = texture(sourceTexture, center.xy + rx);")
            appendLine("    vec4 nx = texture(sourceTexture, center.xy - rx);")
            appendLine("    vec4 py = texture(sourceTexture, center.xy + ry);")
            appendLine("    vec4 ny = texture(sourceTexture, center.xy - ry);")
            appendLine("    return vec4(px[channel], nx[channel], py[channel], ny[channel]);")
            appendLine("}")
            appendLine()
        }
        if ("crossSample" in helpers) {
            appendLine("vec4 ${prefix}_crossSample(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx = vec2(radius.x, 0.0);")
            appendLine("    vec2 ry = vec2(0.0, radius.y);")
            appendLine("    vec4 px = texture(sourceTexture, center.xy + rx);")
            appendLine("    vec4 nx = texture(sourceTexture, center.xy - rx);")
            appendLine("    vec4 py = texture(sourceTexture, center.xy + ry);")
            appendLine("    vec4 ny = texture(sourceTexture, center.xy - ry);")
            appendLine("    return (px + nx + py + ny) * 0.25;")
            appendLine("}")
            appendLine()
        }
        if ("crossSampleChannel" in helpers) {
            appendLine("vec4 ${prefix}_crossSampleChannel(sampler2D sourceTexture, vec4 center, vec4 radius, int channel) {")
            appendLine("    return ${prefix}_crossSampleChannelTaps(sourceTexture, center, radius, channel);")
            appendLine("}")
            appendLine()
        }
        if ("randomCrossSample" in helpers || "randomCrossSampleChannel" in helpers) {
            appendLine("void ${prefix}_randomCrossAxes(vec4 center, vec4 radius, out vec2 rx, out vec2 ry) {")
            appendLine("    float angle = 6.283185307179586 * ${prefix}_hash21(center.xy + center.zw * 0.071);")
            appendLine("    vec2 axis = vec2(cos(angle), sin(angle));")
            appendLine("    rx = axis * radius.x;")
            appendLine("    ry = vec2(-axis.y, axis.x) * radius.y;")
            appendLine("}")
            appendLine()
        }
        if ("randomCrossSampleChannel" in helpers) {
            appendLine("vec4 ${prefix}_randomCrossSampleChannelTaps(sampler2D sourceTexture, vec4 center, vec4 radius, int channel) {")
            appendLine("    vec2 rx;")
            appendLine("    vec2 ry;")
            appendLine("    ${prefix}_randomCrossAxes(center, radius, rx, ry);")
            appendLine("    vec4 px = texture(sourceTexture, center.xy + rx);")
            appendLine("    vec4 nx = texture(sourceTexture, center.xy - rx);")
            appendLine("    vec4 py = texture(sourceTexture, center.xy + ry);")
            appendLine("    vec4 ny = texture(sourceTexture, center.xy - ry);")
            appendLine("    return vec4(px[channel], nx[channel], py[channel], ny[channel]);")
            appendLine("}")
            appendLine()
        }
        if ("randomCrossSample" in helpers) {
            appendLine("vec4 ${prefix}_randomCrossSample(sampler2D sourceTexture, vec4 center, vec4 radius) {")
            appendLine("    vec2 rx;")
            appendLine("    vec2 ry;")
            appendLine("    ${prefix}_randomCrossAxes(center, radius, rx, ry);")
            appendLine("    vec4 px = texture(sourceTexture, center.xy + rx);")
            appendLine("    vec4 nx = texture(sourceTexture, center.xy - rx);")
            appendLine("    vec4 py = texture(sourceTexture, center.xy + ry);")
            appendLine("    vec4 ny = texture(sourceTexture, center.xy - ry);")
            appendLine("    return (px + nx + py + ny) * 0.25;")
            appendLine("}")
            appendLine()
        }
        if ("randomCrossSampleChannel" in helpers) {
            appendLine("vec4 ${prefix}_randomCrossSampleChannel(sampler2D sourceTexture, vec4 center, vec4 radius, int channel) {")
            appendLine("    return ${prefix}_randomCrossSampleChannelTaps(sourceTexture, center, radius, channel);")
            appendLine("}")
            appendLine()
        }
        append(volumetricNoiseHelperSource(prefix, helpers))
        append(phaseNoiseHelperSource(prefix, helpers))
        if ("random" in helpers) append(randomHelperSource(prefix))
    }
}

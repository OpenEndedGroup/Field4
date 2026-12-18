/**
 * StackSL's random words: numbers that differ from invocation to invocation, drawn by hashing the
 * invocation's key with a stream number and a moment.
 *
 * Each generator comes in two spellings. Lowercase (`rand`, `gauss`, `coin`) draws a new value
 * whenever the input's `.w` changes, which by StackSL's input convention is every frame. Capitalised
 * (`Rand`, `Gauss`, `Coin`) is fixed for the invocation: the same pixel, vertex or particle gets the
 * same value every frame. A dot suffix applies one to any token: `3.r` is `3 rand *`, `<bar.R` is
 * `<bar Rand *`, and `0.2..0.8.r` is `0.2 0.8 rand mix`. Every occurrence draws from a stream of its
 * own; `@k` (`Rand@1`, `3.R@1`) names a stream to share between occurrences.
 *
 * The key is a `vec2` the host supplies as [STACKSL_INVOCATION_KEY_CALL]: a `stack.auto` slot brings
 * the GLSL that defines it for its stage (`invocationKeyIncludeSource` in `InvocationState.kt`), keyed
 * by `FIELD_INVOCATION_ID` when the shader defines it, the same id per-invocation state and the
 * population sample use. The CPU backend defines it from `fragUV`. A host that supplies none refuses
 * the words, as a host without a `fieldStats` block refuses the population words.
 *
 * The hash is multiply, add and `fract` only, so the CPU backend runs it exactly as written and the
 * interval and gradient backends need no rule for it.
 */
package afield.lang.stacksl

/** The GLSL call a random word makes for the invocation's key, which the host defines. */
const val STACKSL_INVOCATION_KEY_CALL = "fieldInvocationKey()"

/** The generators that take no operand: each pushes a unit-scale `vec4`, one draw per lane. */
internal val stackSLRandomGenerators = setOf("rand", "jitter", "gauss", "expo", "sphere", "ball", "disc")

/** The generators that read one operand from the stack (`λ`, `p`, `n`), each with its short-form default. */
internal val stackSLRandomParametric = mapOf("poisson" to "1.0", "coin" to "0.5", "dice" to "6.0")

/** The words over time, which have only the lowercase spelling: `hold`, `wander` and `walk`. */
internal val stackSLRandomTimeWords = mapOf("hold" to "1.0", "wander" to "1.0", "walk" to "0.01")

/** The population draws, which record their operand into a `fieldStats` channel. */
internal val stackSLRandomPopulationWords = setOf("pquant", "pdraw", "pnormal")

/** Every random word, lowercase, as the compiler's builtin set and the cheatsheet list them. */
val stackSLRandomWords: Set<String> =
    stackSLRandomGenerators + stackSLRandomParametric.keys + stackSLRandomTimeWords.keys + setOf("either", "id")

/** The capitalised spellings: the fixed-per-invocation forms of the generators and `either`. */
val stackSLFixedRandomWords: Set<String> =
    (stackSLRandomGenerators + stackSLRandomParametric.keys + "either").map { it.replaceFirstChar(Char::uppercaseChar) }.toSet()

/** The population draws in both spellings, `pdraw`/`Pdraw` and `pnormal`/`Pnormal`, plus `pquant`. */
val stackSLRandomPopulationAllWords: Set<String> = stackSLRandomPopulationWords + setOf("Pdraw", "Pnormal")

/**
 * The random words that need a GPU block, as the population and state words do: `walk` keeps a state
 * register, and `pquant`, `pdraw` and `pnormal` record into `fieldStats`. The CPU backend runs the rest.
 */
val stackSLRandomGpuWords: Set<String> = stackSLRandomPopulationWords + "walk"

/** The suffixes that apply a random word to the token before them, and the word each means. */
internal val stackSLRandomSuffixes: Map<String, String> = mapOf(
    "r" to "rand", "j" to "jitter", "gauss" to "gauss", "expo" to "expo",
    "poisson" to "poisson", "coin" to "coin", "dice" to "dice"
)

/** The most explicit streams there are: `@0` to `@255`. Automatic streams start above them. */
internal const val STACKSL_EXPLICIT_STREAMS = 256

/**
 * A token that applies a random word through a suffix: [base] is the token before the dot, [word] the
 * lowercase random word, [fixed] whether the suffix was capitalised, [stream] the `@k` stream if named,
 * and [range] the two numbers of an `X..Y.r` range.
 */
internal data class StackSLRandomSuffix(
    val base: String,
    val word: String,
    val fixed: Boolean,
    val stream: Int?,
    val range: Pair<String, String>? = null
)

/** A random word with an optional `@k` stream: `Rand@1` is `Rand` on stream 1. */
internal data class StackSLRandomStream(val word: String, val stream: Int?)

private val streamSuffix = Regex("""^(.+)@(\d+)$""")
private val rangeSuffix = Regex("""^([+-]?(?:\d+\.?\d*|\.\d+))\.\.([+-]?(?:\d+\.?\d*|\.\d+))\.([rR])(?:@(\d+))?$""")
private val dotSuffix = Regex("""^(.+?)\.([A-Za-z]+)(?:@(\d+))?$""")

/** [raw] split into a word and its `@k` stream, or null when it has no `@k`. */
internal fun parseRandomStream(raw: String): StackSLRandomStream? {
    val match = streamSuffix.matchEntire(raw) ?: return null
    return StackSLRandomStream(match.groupValues[1], match.groupValues[2].toInt())
}

/**
 * [raw] as a random suffix (`3.r`, `<bar.R`, `x.gauss@2`, `0.2..0.8.r`), or null when it is not one.
 * [isWord] says whether a whole token is already a word, so `gradient.r` stays the word it is.
 */
internal fun parseRandomSuffix(raw: String, isWord: (String) -> Boolean): StackSLRandomSuffix? {
    if (raw.startsWith("?") || raw.startsWith("'") || isWord(raw.lowercase())) return null
    rangeSuffix.matchEntire(raw)?.let { m ->
        return StackSLRandomSuffix(raw, "rand", m.groupValues[3] == "R", m.groupValues[4].toIntOrNull(), m.groupValues[1] to m.groupValues[2])
    }
    val match = dotSuffix.matchEntire(raw) ?: return null
    val suffix = match.groupValues[2]
    val word = stackSLRandomSuffixes[suffix.lowercase()] ?: return null
    // Only the first letter decides, and only as all-lowercase or capitalised: `.R`, `.Gauss`.
    val fixed = suffix.first().isUpperCase()
    if (suffix.drop(1).any { it.isUpperCase() }) return null
    return StackSLRandomSuffix(match.groupValues[1], word, fixed, match.groupValues[3].toIntOrNull())
}

/**
 * The stream an automatic random word draws from: a mix of its scope's stream and its position in that
 * scope, at or above [STACKSL_EXPLICIT_STREAMS] and below 65536, so the hash reads it exactly.
 */
internal fun mixRandomStream(scope: Int, ordinal: Int, salt: Int = 0): Int {
    var h = scope * -0x61c88647 + ordinal * 0x27d4eb2d + salt * 0x165667b1
    h = h xor (h ushr 15)
    h *= -0x7a143595
    h = h xor (h ushr 13)
    return STACKSL_EXPLICIT_STREAMS + Math.floorMod(h, 65536 - STACKSL_EXPLICIT_STREAMS)
}

/** A stable small hash of a definition's name, so its streams do not move when other definitions do. */
internal fun randomNameSalt(name: String): Int = name.lowercase().fold(17) { h, c -> h * 31 + c.code }

/**
 * The GLSL behind the random words, each function prefixed with [prefix].
 *
 * `_rhash` is Hoskins' four-lane hash. `_rand` splits the key and the stream into parts below 256,
 * so each enters the hash exactly as a float, and hashes twice: once for the key, once for the key's
 * hash with the stream and the moment. The moment enters as its fraction and its whole part, so frames
 * a sixtieth of a second apart, and seconds a minute apart, all land on different values.
 */
internal fun randomHelperSource(prefix: String): String = """
    vec4 ${prefix}_rhash(vec4 p) {
        p = fract(p * vec4(0.1031, 0.1030, 0.0973, 0.1099));
        p += dot(p, p.wzxy + 33.33);
        return fract((p.xxyz + p.yzzw) * p.zywx);
    }

    vec4 ${prefix}_rand(vec2 key, float stream, float moment) {
        vec4 k = vec4(mod(key, 256.0), floor(key / 256.0)) + vec4(0.5);
        vec4 h = ${prefix}_rhash(k);
        vec4 s = vec4(mod(stream, 256.0), floor(stream / 256.0), fract(moment) * 512.0, mod(floor(moment), 4096.0));
        return ${prefix}_rhash(h * 512.0 + s + vec4(0.25));
    }

    vec4 ${prefix}_gauss(vec2 key, float stream, float moment) {
        vec4 a = ${prefix}_rand(key, stream, moment);
        vec4 b = ${prefix}_rand(key, stream + 0.125, moment);
        return sqrt(-2.0 * log(1.0 - a)) * cos(6.283185307179586 * b);
    }

    float ${prefix}_poisson1(float lambda, vec2 key, float stream, float moment) {
        float l = max(lambda, 0.0);
        if (l > 30.0) {
            float z = ${prefix}_gauss(key, stream + 0.00390625, moment).x;
            return max(0.0, floor(l + sqrt(l) * z + 0.5));
        }
        float limit = exp(-l);
        float product = 1.0;
        float count = 0.0;
        for (int i = 0; i < 16; i++) {
            vec4 u = ${prefix}_rand(key, stream + float(i) * 0.015625, moment);
            product *= u.x;
            if (product <= limit) break;
            count += 1.0;
            product *= u.y;
            if (product <= limit) break;
            count += 1.0;
            product *= u.z;
            if (product <= limit) break;
            count += 1.0;
            product *= u.w;
            if (product <= limit) break;
            count += 1.0;
        }
        return count;
    }

    vec4 ${prefix}_poisson(vec4 lambda, vec2 key, float stream, float moment) {
        return vec4(
            ${prefix}_poisson1(lambda.x, key, stream, moment),
            ${prefix}_poisson1(lambda.y, key, stream + 0.25, moment),
            ${prefix}_poisson1(lambda.z, key, stream + 0.5, moment),
            ${prefix}_poisson1(lambda.w, key, stream + 0.75, moment));
    }

    vec4 ${prefix}_sphere(vec2 key, float stream, float moment) {
        vec4 u = ${prefix}_rand(key, stream, moment);
        float z = u.x * 2.0 - 1.0;
        float a = 6.283185307179586 * u.y;
        float r = sqrt(max(1.0 - z * z, 0.0));
        return vec4(r * cos(a), r * sin(a), z, 0.0);
    }

    vec4 ${prefix}_ball(vec2 key, float stream, float moment) {
        vec4 u = ${prefix}_rand(key, stream, moment);
        float z = u.x * 2.0 - 1.0;
        float a = 6.283185307179586 * u.y;
        float r = sqrt(max(1.0 - z * z, 0.0));
        return vec4(vec3(r * cos(a), r * sin(a), z) * pow(u.z, 1.0 / 3.0), 0.0);
    }

    vec4 ${prefix}_disc(vec2 key, float stream, float moment) {
        vec4 u = ${prefix}_rand(key, stream, moment);
        float a = 6.283185307179586 * u.y;
        float r = sqrt(u.x);
        return vec4(r * cos(a), r * sin(a), 0.0, 0.0);
    }

    vec4 ${prefix}_hold(vec2 key, float stream, float moment, float period) {
        float p = max(abs(period), 0.0001);
        float phase = ${prefix}_rand(key, stream + 0.25, 0.0).x;
        return ${prefix}_rand(key, stream, floor(moment / p + phase));
    }

    vec4 ${prefix}_wander(vec2 key, float stream, float moment, float rate) {
        float x = moment * rate + ${prefix}_rand(key, stream + 0.25, 0.0).x * 64.0;
        float i = floor(x);
        float f = x - i;
        float u = f * f * (3.0 - 2.0 * f);
        return mix(${prefix}_rand(key, stream, i), ${prefix}_rand(key, stream, i + 1.0), u);
    }
""".trimIndent() + "\n\n"

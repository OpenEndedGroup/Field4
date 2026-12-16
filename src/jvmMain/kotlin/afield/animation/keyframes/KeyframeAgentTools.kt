package afield.animation.keyframes

import afield.ai.tools.BoxTool
import afield.ai.tools.ToolEffect
import afield.ai.tools.aiTool
import afield.document.graph.Box
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import afield.math.linalg.Vector2f
import afield.math.linalg.Vector3f
import afield.math.linalg.Vector4f

/**
 * Agent tools for the looks a [KeyframeScope] saves: list them, read and set lanes on the live
 * sketch, save, recall, diff, and export a look as an editable recall box.
 *
 * An agent working on a keyframed piece would otherwise write a small Kotlin program for each of
 * these, wrapped in a macro, every time. That is slow, and each improvised program is a new chance
 * to save the wrong thing or export without the lane comments. Register them once from the box that
 * owns the scope:
 *
 * ```kotlin
 * registerLookTools(keyframeScope, "%document".path)
 * ```
 *
 * `"%document".path` is already the document's `files/` folder, where [KeyframeScope.saveKey] keeps
 * looks by default; `"%document/files"` would be a `files/` folder inside it.
 *
 * They then appear in the document's in-app AI4 chat, in Field's MCP bridge, and in the backdoor's
 * `tools` / `tool` commands for harnesses without MCP. Everything a document keeps outside its
 * lanes, such as clip playback position or particle state, is the document's own business: register
 * further tools for it next to these with [aiTool].
 */
class LookTools(
    /** The scope whose targets are read and written. */
    val scope: KeyframeScope,
    /** Where looks are saved, one `<name>.json` per look with its `.versions` history beside it. */
    val directory: Path,
) {
    /** One saved look in [directory]. */
    data class LookSummary(val name: String, val file: String, val versions: Int, val lastSaved: String?, val lastNote: String?)

    /** One lane of the live sketch, with its documentation if a box has registered any. */
    data class LaneInfo(val name: String, val kind: String, val value: String, val section: String?, val note: String?)

    /** [lanes]' answer: the matching lanes and how many lanes have no documentation at all. */
    data class LaneListing(val total: Int, val matched: Int, val lanes: List<LaneInfo>, val undocumented: Int)

    /** What a write did: lanes written, lanes refused with the reason. */
    data class SetResult(val applied: List<String>, val refused: Map<String, String>)

    /** What a save wrote. */
    data class SaveResult(val name: String, val file: String, val lanes: Int, val version: Int?, val note: String?)

    /** What a recall applied, and which lanes in the file have nowhere to go in this scope. */
    data class RecallResult(val name: String, val version: Int?, val applied: Int, val withoutTarget: List<String>)

    /** One line per changed lane, `+`, `-` or `~`, as [KeyDiff] prints them. */
    data class DiffResult(val left: String, val right: String, val changes: Int, val lines: List<String>)

    /** A look as recall-box Kotlin, with the lanes that came out without a comment. */
    data class ExportResult(
        val name: String,
        val code: String,
        val writtenTo: String?,
        val undocumentedLanes: List<String>,
        val warning: String?,
    )

    /**
     * The saved looks, sorted by name. Throws when [directory] does not exist, so a wrong path at
     * registration reads as an error rather than as a document with no looks.
     */
    fun list(): List<LookSummary> = checkDirectory().let { scope.savedKeyNames(directory) }
        .filter { it.endsWith(".json") }
        .map { file ->
            val versions = runCatching { scope.keyVersions(directory.resolve(file)) }.getOrDefault(emptyList())
            LookSummary(file.removeSuffix(".json"), file, versions.size, versions.lastOrNull()?.timestamp, versions.lastOrNull()?.note)
        }

    private fun checkDirectory() {
        require(directory.isDirectory()) {
            "No looks folder at $directory. \"%document\".path is the document's files/ folder; " +
                "register the tools with the folder the looks are saved in."
        }
    }

    /**
     * The live sketch's lanes whose name contains [filter] (case-insensitive; empty matches all),
     * values clipped to [maxValueChars].
     */
    fun lanes(filter: String = "", maxValueChars: Int = 160): LaneListing {
        val live = scope.capture()
        val docs = scope.laneDocs()
        val names = live.values.keys.sorted()
        val matched = names.filter { filter.isBlank() || it.contains(filter, ignoreCase = true) }
        return LaneListing(
            total = names.size,
            matched = matched.size,
            lanes = matched.map { name ->
                val value = live.values[name]
                val doc = docs[name]
                LaneInfo(name, kindOf(value), clip(keyframeValueText(value), maxValueChars), doc?.first, doc?.second?.ifBlank { null })
            },
            undocumented = names.count { it !in docs },
        )
    }

    /** The full live value of each named lane; a name with no target maps to null. */
    fun get(names: List<String>): Map<String, String?> {
        val live = scope.capture()
        return names.associateWith { name -> if (name in live.values) keyframeValueText(live.values[name]) else null }
    }

    /**
     * Write [lanes] to the live sketch. Each value is converted to the kind the lane holds now: a
     * number for a number, `[x, y, …]` for a vector, a string for StackSL/GLSL/RectSL or Kotlin
     * source. Nothing is clamped. A name with no target, or a value that cannot become the lane's
     * kind, is refused and the rest are still written.
     */
    fun set(lanes: JsonObject): SetResult {
        val live = scope.capture()
        val refused = linkedMapOf<String, String>()
        val values = linkedMapOf<String, Any?>()
        for ((name, json) in lanes) {
            if (name !in live.values) {
                refused[name] = "no such lane" + nearest(name, live.values.keys).let { if (it.isEmpty()) "" else "; did you mean ${it.joinToString()}?" }
                continue
            }
            val converted = runCatching { convertForLane(live.values[name], json) }
            converted.onSuccess { values[name] = it }.onFailure { refused[name] = it.message ?: it.toString() }
        }
        if (values.isNotEmpty()) scope.Key(values)()
        return SetResult(values.keys.toList(), refused)
    }

    /** Capture every lane and save it as [name], appending a version with [note]. */
    fun save(name: String, note: String? = null): SaveResult {
        val path = pathForSave(name)
        val key = scope.capture()
        key.save(path, note)
        val version = runCatching { scope.keyVersions(path).lastOrNull()?.index }.getOrNull()
        return SaveResult(path.name.removeSuffix(".json"), path.toString(), key.values.size, version, note)
    }

    /** Recall a saved look (its latest save, or [version] from its history) onto the live sketch. */
    fun recall(name: String, version: Int? = null): RecallResult {
        val path = existingPath(name)
        val key = scope.loadKey(path, version)
        val live = scope.capture().values.keys
        key()
        return RecallResult(path.name.removeSuffix(".json"), version, key.values.size, key.values.keys.filter { it !in live }.sorted())
    }

    /** Compare saved look [left] with [right], where either may be `live` for the running sketch. */
    fun diff(left: String, right: String = LIVE): DiffResult {
        val diff = keyFor(left).diff(keyFor(right), left, right)
        // One line per lane: a multi-line value (a StackSL program) keeps its line breaks as " ⏎ "
        // instead of spilling across entries that no longer say which lane they belong to.
        fun text(value: Any?) = keyframeValueText(value).replace("\n", " ⏎ ")
        val lines = diff.entries.map { entry ->
            when (entry.kind) {
                KeyDiffKind.ADDED -> "+ ${entry.name}: ${text(entry.right)}"
                KeyDiffKind.REMOVED -> "- ${entry.name}: ${text(entry.left)}"
                KeyDiffKind.CHANGED -> "~ ${entry.name}: ${text(entry.left)} -> ${text(entry.right)}"
            }
        }
        return DiffResult(left, right, diff.entries.size, lines)
    }

    /**
     * The keyframe system's own recall-box export of [name] (or `live`), with lane comments from
     * [KeyframeScope.documentLanes]. When some lanes have no documentation, usually because the box
     * that registers it has not run since Field started, the export still succeeds and says so in
     * [ExportResult.warning]. With [writeTo], the code is also written to that file.
     */
    fun exportCode(name: String = LIVE, title: String? = null, writeTo: Path? = null): ExportResult {
        val key = keyFor(name)
        val code = key.recallCode(title ?: if (name == LIVE) null else name)
        val docs = scope.laneDocs()
        val undocumented = key.values.keys.filter { it !in docs }
        writeTo?.let { target ->
            target.parent?.let(Files::createDirectories)
            Files.writeString(target, code)
        }
        val warning = when {
            undocumented.isEmpty() -> null
            docs.isEmpty() -> "No lane has documentation, so the export has no lane comments. Run the box that " +
                "calls documentLanes (it registers them each time it runs), then export again."
            else -> "${undocumented.size} of ${key.values.size} lanes have no documentation and are exported " +
                "without a comment."
        }
        return ExportResult(name, code, writeTo?.toString(), undocumented.sorted(), warning)
    }

    private fun keyFor(name: String): KeyframeScope.Key =
        if (name == LIVE) scope.capture() else scope.loadKey(existingPath(name))

    private fun candidates(name: String): List<Path> {
        val bare = name.removeSuffix(".json")
        return listOf("$bare.json", "${slug(bare)}.json").distinct().map(directory::resolve)
    }

    private fun existingPath(name: String): Path =
        candidates(name).firstOrNull { it.isRegularFile() }
            ?: throw IllegalArgumentException(
                "No saved look '$name' in $directory." +
                    nearest(name, list().map { it.name }).let { if (it.isEmpty()) "" else " Did you mean ${it.joinToString()}?" }
            )

    private fun pathForSave(name: String): Path {
        require(name.isNotBlank()) { "A look needs a name" }
        return candidates(name).firstOrNull { it.isRegularFile() } ?: directory.resolve("${slug(name.removeSuffix(".json"))}.json")
    }

    companion object {
        /** The name that stands for the running sketch rather than a saved look. */
        const val LIVE = "live"

        internal fun slug(name: String): String =
            name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "look" }

        private fun clip(text: String, max: Int): String =
            if (max <= 0 || text.length <= max) text else text.take(max) + "… (${text.length} chars)"

        /**
         * Names close to [name]: containing it, contained in it, or a few edits away once both are
         * slugged. Spoken names reach an agent through a transcriber ("dead chanel", "Willer Surge"),
         * so a near miss is the common case.
         */
        internal fun nearest(name: String, among: Collection<String>): List<String> {
            val needle = name.lowercase()
            val target = slug(name)
            return among.filter { it.lowercase().contains(needle) || needle.contains(it.lowercase()) }
                .ifEmpty {
                    among.map { it to editDistance(slug(it), target) }
                        .filter { (candidate, d) -> d <= maxOf(2, minOf(slug(candidate).length, target.length) / 4) }
                        .sortedBy { it.second }.map { it.first }
                }
                .take(5)
        }

        private fun editDistance(a: String, b: String): Int {
            var previous = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val current = IntArray(b.length + 1).also { it[0] = i }
                for (j in 1..b.length) {
                    current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                }
                previous = current
            }
            return previous[b.length]
        }

        internal fun kindOf(value: Any?): String = when (value) {
            null -> "null"
            is StackSLString -> "stacksl"
            is GlslString -> "glsl"
            is RectSLString -> "rectsl"
            is afield.study.source.SourceBackedBlock<*> -> "kotlin"
            is afield.study.source.SourceBackedFunction<*, *> -> "kotlin-function"
            is Float -> "float"
            is Double -> "double"
            is Int -> "int"
            is Long -> "long"
            is Boolean -> "boolean"
            is Vector2f -> "vec2"
            is Vector3f -> "vec3"
            is Vector4f -> "vec4"
            is String -> "string"
            else -> value.javaClass.simpleName
        }

        /** [json] as a value of the kind [current] has, or an exception that says why not. */
        internal fun convertForLane(current: Any?, json: JsonElement): Any? {
            fun numbers(): List<Float> {
                val array = json as? JsonArray ?: throw IllegalArgumentException("expected an array of numbers for a ${kindOf(current)}")
                return array.map { (it as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: throw IllegalArgumentException("expected numbers, got $it") }
            }
            fun number(): Double = (json as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
                ?: throw IllegalArgumentException("expected a number for a ${kindOf(current)}, got $json")
            fun text(): String = (json as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw IllegalArgumentException("expected a string for a ${kindOf(current)}, got $json")
            if (json is JsonNull) return null
            return when (current) {
                is Float -> number().toFloat()
                is Double -> number()
                is Int -> number().toInt()
                is Long -> number().toLong()
                is Boolean -> (json as? JsonPrimitive)?.booleanOrNull ?: (number() != 0.0)
                is Vector2f -> numbers().let { require(it.size == 2) { "a vec2 needs 2 numbers" }; Vector2f(it[0], it[1]) }
                is Vector3f -> numbers().let { require(it.size == 3) { "a vec3 needs 3 numbers" }; Vector3f(it[0], it[1], it[2]) }
                is Vector4f -> numbers().let { require(it.size == 4) { "a vec4 needs 4 numbers" }; Vector4f(it[0], it[1], it[2], it[3]) }
                is StackSLString -> StackSLString(text())
                is GlslString -> GlslString(text())
                is RectSLString -> RectSLString(text())
                is afield.study.source.SourceBackedBlock<*> -> afield.study.source.SourceBackedBlock<Any?>(current.boxId, text())
                is afield.study.source.SourceBackedFunction<*, *> -> afield.study.source.SourceBackedFunction<Any?, Any?>(current.boxId, text())
                is String -> text()
                null -> when {
                    json is JsonArray -> numbers().let {
                        when (it.size) {
                            2 -> Vector2f(it[0], it[1]); 3 -> Vector3f(it[0], it[1], it[2]); 4 -> Vector4f(it[0], it[1], it[2], it[3])
                            else -> throw IllegalArgumentException("a vector needs 2, 3 or 4 numbers")
                        }
                    }
                    json is JsonPrimitive && json.isString -> json.content
                    else -> number()
                }
                else -> throw IllegalArgumentException("lanes of kind ${kindOf(current)} cannot be set from JSON; edit them in code")
            }
        }
    }
}

/**
 * Register the [LookTools] for [scope] as this box's AI tools: `List<prefix>s`, `Read<prefix>Lanes`,
 * `Set<prefix>Lanes`, `Save<prefix>`, `Recall<prefix>`, `Diff<prefix>` and `Export<prefix>Code`.
 * Looks are saved in [directory]. [about] is appended to every description: what a look is in
 * this document and anything a recall does not restore.
 *
 * Call it from the box that owns [scope], after the scope's targets are registered. Like every
 * [aiTool], the tools are replaced when the box runs again and go when it retires.
 */
fun Box.registerLookTools(scope: KeyframeScope, directory: Path, prefix: String = "Look", about: String = ""): Map<String, BoxTool> {
    require(prefix.matches(Regex("[A-Z][A-Za-z0-9]{0,31}"))) { "A look-tool prefix is a short CamelCase word, such as Look" }
    val looks = LookTools(scope, directory)
    fun say(text: String) = if (about.isBlank()) text else "$text $about"
    val out = linkedMapOf<String, BoxTool>()
    out["list"] = aiTool("List${prefix}s") {
        describe(say("List the saved looks: name, number of saved versions, and the latest version's time and note."))
        effects(ToolEffect.READ_DOCUMENT, ToolEffect.FILESYSTEM_READ)
        action { looks.list() }
    }
    out["lanes"] = aiTool("Read${prefix}Lanes") {
        describe(say("Read the live sketch's keyframe lanes: name, kind, value (clipped) and documentation. " +
            "filter matches part of a lane name. names returns those lanes' full values instead."))
        effects(ToolEffect.READ_DOCUMENT)
        val filter by param<String>("Part of a lane name; empty lists all lanes", default = "")
        val names by param<List<String>>("Exact lane names to read in full; when given, filter is ignored", default = emptyList<String>())
        action { if (names().isNotEmpty()) looks.get(names()) else looks.lanes(filter()) }
    }
    out["set"] = aiTool("Set${prefix}Lanes") {
        describe(say("Write lanes on the live sketch: {lanes: {name: value}}. A value takes the lane's current kind: a number, " +
            "[x, y, z, w] for a vector, a string for StackSL, GLSL or Kotlin source. Nothing is clamped. Unknown names are refused " +
            "with suggestions; the rest are still written. Not saved until Save$prefix."))
        effects(ToolEffect.CONTROL_RUNTIME)
        schema(buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("lanes") {
                    put("type", "object")
                    put("description", "Lane name to new value")
                }
            }
            put("required", JsonArray(listOf(JsonPrimitive("lanes"))))
        })
        action {
            val lanes = arguments["lanes"] as? JsonObject ?: return@action toolError("Pass lanes as an object of lane name to value")
            looks.set(lanes.jsonObject)
        }
    }
    out["save"] = aiTool("Save$prefix") {
        describe(say("Save every live lane as the look called name, appending a new version with note. Saving an existing name keeps its history."))
        effects(ToolEffect.FILESYSTEM_WRITE)
        val name by param<String>("The look's name, as the user says it")
        val note by param<String>("What changed, for telling versions apart", default = "")
        action { looks.save(name(), note().ifBlank { null }) }
    }
    out["recall"] = aiTool("Recall$prefix") {
        describe(say("Recall a saved look onto the live sketch: its latest version, or version from its history. " +
            "Reports lanes in the file this scope has no target for."))
        effects(ToolEffect.CONTROL_RUNTIME, ToolEffect.FILESYSTEM_READ)
        val name by param<String>("A saved look's name")
        val version by param<Int>("A version index from List${prefix}s; -1 for the latest", default = -1)
        action { looks.recall(name(), version().takeIf { it >= 0 }) }
    }
    out["diff"] = aiTool("Diff$prefix") {
        describe(say("Compare two looks lane by lane; either may be \"live\" for the running sketch. " +
            "Use it to check that a save or a recall did what was meant."))
        effects(ToolEffect.READ_DOCUMENT, ToolEffect.FILESYSTEM_READ)
        val left by param<String>("A saved look, or live")
        val right by param<String>("A saved look, or live", default = LookTools.LIVE)
        action { looks.diff(left(), right()) }
    }
    out["export"] = aiTool("Export${prefix}Code") {
        describe(say("The keyframe system's own export of a look (or live) as an editable recall box, with lane comments. " +
            "writeTo also writes the code to that file, ready for the backdoor's `set <box> code --file`. " +
            "Reports lanes that came out without a comment."))
        effects(ToolEffect.READ_DOCUMENT, ToolEffect.FILESYSTEM_WRITE)
        val name by param<String>("A saved look, or live", default = LookTools.LIVE)
        val title by param<String>("A comment for the top of the box; empty uses the look's name", default = "")
        val writeTo by param<String>("A file to write the code to; empty returns it only", default = "")
        action { looks.exportCode(name(), title().ifBlank { null }, writeTo().ifBlank { null }?.let { Path.of(it) }) }
    }
    return out
}

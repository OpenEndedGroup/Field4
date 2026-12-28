package afield.runtime.kotlin

import afield.app.diagnostics.logging.lprintln
import afield.document.graph.Box
import afield.document.properties.InferredInheritance
import afield.document.properties.publishInferredProp
import afield.document.graph.HasProperties
import afield.document.graph.metaroot
import java.lang.reflect.Field
import java.lang.reflect.Proxy
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KMutableProperty
import kotlin.reflect.KParameter
import kotlin.reflect.KProperty
import kotlin.reflect.full.memberExtensionProperties
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.isAccessible
import kotlin.reflect.jvm.kotlinFunction
import kotlin.reflect.jvm.kotlinProperty

/** The type another box can write for the `prop([name]) = value` that [snippet] declares. */
private fun inferredPropType(snippet: KClass<*>, name: String, loader: ClassLoader?): String =
    ExportedTypeNames.render(snippet.memberExtensionProperties.first { it.name == name }.returnType, loader)

/** Every `prop(name) = value` that [snippet] declares, with its type. The snippet need not have been evaluated. */
internal fun inferredPropTypes(snippet: KClass<*>, loader: ClassLoader?): Map<String, String> =
    snippet.java.declaredFields
        .filter { InferredInheritance::class.java.isAssignableFrom(it.type) }
        .map { it.name.removeSuffix("\$delegate") }
        .associateWith { inferredPropType(snippet, it, loader) }

/**
 * Reads what evaluated snippet lines declare into [context], and publishes the `@exported`,
 * `@rootExported` and `@metarootExported` declarations to their boxes. Shared by the context
 * updaters of [KotlinInterface] and [KotlinInterface2].
 *
 * [engine] supplies the box and class loader, read at each export.
 */
internal class SnippetDeclarations(
    private val context: KotlinContext,
    private val engine: KotlinScriptEngine
) {

    // Track exported declarations by alias for idempotent preamble updates
    private val exportedDeclarations = mutableMapOf<String, String>()

    /** Records each snippet line's functions in [context], and exports the annotated ones. */
    fun refreshMethods(lines: List<Any>) {
        for (line in lines) {
            val methods = line.javaClass.methods
            for (method in methods) {
                if (objectMethods.contains(method) || method.name == "main") {
                    continue
                }
                val function = method.kotlinFunction ?: continue
                context.functions[function.name] = KotlinFunctionInfo(function, line)

                val exportTargets = exportTargetsForFunction(method)
                if (exportTargets.isNotEmpty()) {
                    processExportedFunction(function, line, exportTargets)
                }
            }
        }
    }

    private enum class ExportTarget {
        Local,
        Root,
        Metaroot
    }

    private fun exportTargetsForFunction(method: java.lang.reflect.Method): Set<ExportTarget> {
        val targets = linkedSetOf<ExportTarget>()
        if (method.isAnnotationPresent(exported::class.java)) targets += ExportTarget.Local
        if (method.isAnnotationPresent(rootExported::class.java)) targets += ExportTarget.Root
        if (method.isAnnotationPresent(metarootExported::class.java)) targets += ExportTarget.Metaroot
        return targets.withLocalExport()
    }

    private fun exportTargetsForProperty(field: Field?, descriptor: KProperty<*>): Set<ExportTarget> {
        val targets = linkedSetOf<ExportTarget>()
        val annotations = descriptor.annotations + descriptor.getter.annotations
        if (field?.isAnnotationPresent(exported::class.java) == true ||
            annotations.any { it.annotationClass == exported::class }
        ) targets += ExportTarget.Local
        if (field?.isAnnotationPresent(rootExported::class.java) == true ||
            annotations.any { it.annotationClass == rootExported::class }
        ) targets += ExportTarget.Root
        if (field?.isAnnotationPresent(metarootExported::class.java) == true ||
            annotations.any { it.annotationClass == metarootExported::class }
        ) targets += ExportTarget.Metaroot
        return targets.withLocalExport()
    }

    private fun Set<ExportTarget>.withLocalExport(): Set<ExportTarget> =
        if (isEmpty() || contains(ExportTarget.Local)) this else this + ExportTarget.Local

    private fun boxesForExportTargets(targets: Set<ExportTarget>): List<Box> {
        val box = engine.associatedBox as? Box ?: return emptyList()
        return targets.mapNotNull {
            when (it) {
                ExportTarget.Local -> box
                ExportTarget.Root -> box.root
                ExportTarget.Metaroot -> metaroot
            }
        }.distinctBy { it.id }
    }

    private fun processExportedFunction(function: KFunction<*>, line: Any, targets: Set<ExportTarget>) {
        try {
            val exportedName = exportedAlias(function.name)
            val declaration = generateFunctionDeclaration(function, exportedName)

            boxesForExportTargets(targets).forEach { box ->
                try {
                    val functionReference = createBoundFunctionReference(function, line)
                    box.ki.context.functions[function.name] = KotlinFunctionInfo(function, line)
                    box.setPropertyRaw(exportedName, functionReference, doResync = false)
                    upsertExportedDeclaration(box, exportedName, declaration)
                } catch (e: Exception) {
                    lprintln("error,kotlin", "Failed to export @exported function '${function.name}': ${e.message}")
                }
            }
        } catch (e: Exception) {
            lprintln("error,kotlin", "Failed to process @exported function: ${e.message}")
        }
    }

    private fun generateFunctionDeclaration(function: KFunction<*>, exportedName: String): String {
        // Generate a property declaration with function type
        // e.g., "val Box._myFunc by InheritanceFromContext<(Int, String) -> Double>()"

        val params = function.parameters.filter { it.kind != kotlin.reflect.KParameter.Kind.INSTANCE }
        val paramTypes = params.joinToString(", ") { param ->
            ExportedTypeNames.render(param.type, engine.classLoader)
        }
        val returnType = ExportedTypeNames.render(function.returnType, engine.classLoader)

        val functionType = if (params.isEmpty()) {
            "() -> $returnType"
        } else {
            "($paramTypes) -> $returnType"
        }

        // Add the inherit marker /**/ at the end
        return "val Box.$exportedName by InheritanceFromContext<$functionType>() /*from:self*/ /**/"
    }

    private fun processExportedProperty(
        name: String,
        descriptor: KProperty<*>,
        value: Any?,
        line: Any,
        targets: Set<ExportTarget>
    ) {
        try {
            val exportedName = exportedAlias(name)
            val declaration = generatePropertyDeclaration(descriptor, exportedName)

            boxesForExportTargets(targets).forEach { box ->
                try {
                    box.ki.context.vars[name] = KotlinVariableInfo(value, descriptor, line)
                    box.ki.context.exportedVariables += name
                    if (value != null) {
                        box.setPropertyRaw(exportedName, value, doResync = true)
                    }
                    upsertExportedDeclaration(box, exportedName, declaration)
                } catch (e: Exception) {
                    lprintln("error,kotlin", "Failed to export @exported property '$name': ${e.message}")
                }
            }
        } catch (e: Exception) {
            lprintln("error,kotlin", "Failed to process @exported property '$name': ${e.message}")
        }
    }

    private fun generatePropertyDeclaration(property: KProperty<*>, exportedName: String): String {
        val keyword = if (property is KMutableProperty<*>) "var" else "val"
        val typeName = ExportedTypeNames.render(property.returnType, engine.classLoader)
        return "$keyword Box.$exportedName by InheritanceFromContext<$typeName>() /*from:self*/ /**/"
    }

    private fun exportedAlias(name: String): String {
        return if (name.startsWith("_")) name else "_$name"
    }

    private fun upsertExportedDeclaration(box: HasProperties, exportedName: String, declaration: String) {
        val currentPreamble = box.getPropertyRaw("preamble", "") as? String ?: ""
        val currentLines = currentPreamble
            .lines()
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }

        val filteredLines = currentLines.filterNot {
            isExportedDeclarationLineFor(it, exportedName)
        }
        val nextLines = filteredLines + declaration
        val newPreamble = nextLines.joinToString("\n")

        val previous = exportedDeclarations[exportedName]
        if (newPreamble != currentPreamble || previous != declaration) {
            box.setPropertyRaw("preamble", newPreamble, doResync = true)
            exportedDeclarations[exportedName] = declaration
            lprintln("info,kotlin", "Added @exported declaration to preamble: $declaration")
        }
    }

    private fun isExportedDeclarationLineFor(line: String, exportedName: String): Boolean {
        val withoutPrefixComment = line.trim()
            .replaceFirst(Regex("""^\s*/\*.*?\*/\s*"""), "")
            .trim()
        if (!withoutPrefixComment.endsWith("/**/")) return false

        val nameEscaped = Regex.escape(exportedName)
        val patterns = listOf(
            // Current form: val/var Box._name by ...
            Regex("""^(val|var)\s+Box\.$nameEscaped\b.*\bby\b.*$"""),
            // Legacy form: val/var _name by ...
            Regex("""^(val|var)\s+$nameEscaped\b.*\bby\b.*$"""),
            // Legacy typed forms: val/var Box._name : ...
            Regex("""^(val|var)\s+Box\.$nameEscaped\b\s*:\s*.*$"""),
            // Legacy typed forms: val/var _name : ...
            Regex("""^(val|var)\s+$nameEscaped\b\s*:\s*.*$""")
        )
        return patterns.any { it.matches(withoutPrefixComment) }
    }

    private fun createBoundFunctionReference(function: KFunction<*>, line: Any): Any {
        val arity = function.parameters.count { it.kind != KParameter.Kind.INSTANCE }
        val functionInterface = when (arity) {
            0 -> Function0::class.java
            1 -> Function1::class.java
            2 -> Function2::class.java
            3 -> Function3::class.java
            4 -> Function4::class.java
            5 -> Function5::class.java
            6 -> Function6::class.java
            7 -> Function7::class.java
            8 -> Function8::class.java
            9 -> Function9::class.java
            10 -> Function10::class.java
            11 -> Function11::class.java
            12 -> Function12::class.java
            13 -> Function13::class.java
            14 -> Function14::class.java
            15 -> Function15::class.java
            16 -> Function16::class.java
            17 -> Function17::class.java
            18 -> Function18::class.java
            19 -> Function19::class.java
            20 -> Function20::class.java
            21 -> Function21::class.java
            22 -> Function22::class.java
            else -> throw IllegalArgumentException("Cannot export function '${function.name}': arity $arity is not supported")
        }

        return Proxy.newProxyInstance(
            line.javaClass.classLoader,
            arrayOf(functionInterface)
        ) { proxy, method, args ->
            when (method.name) {
                "invoke" -> {
                    val values = args?.toList() ?: emptyList()
                    val callArgs = ArrayList<Any?>(function.parameters.size)
                    var valueIndex = 0
                    for (parameter in function.parameters) {
                        when (parameter.kind) {
                            KParameter.Kind.INSTANCE -> callArgs.add(line)
                            else -> {
                                if (valueIndex >= values.size) {
                                    throw IllegalArgumentException(
                                        "Missing argument ${valueIndex + 1} for @exported function '${function.name}'"
                                    )
                                }
                                callArgs.add(values[valueIndex++])
                            }
                        }
                    }
                    function.call(*callArgs.toTypedArray())
                }

                "toString" -> functionSignature(function)
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.getOrNull(0)
                else -> throw UnsupportedOperationException(
                    "Unsupported proxy method '${method.name}' for @exported function '${function.name}'"
                )
            }
        }
    }

    /**
     * Records each snippet line's variables and properties in [context], exporting the annotated
     * ones. [beforeBinding] sees each field-backed property before it is recorded.
     */
    @Throws(ReflectiveOperationException::class)
    fun refreshVariables(
        lines: List<Any>,
        beforeBinding: (field: Field, property: KProperty<*>, owner: Any, value: Any?) -> Unit = { _, _, _, _ -> }
    ) {
        for (line in lines) {
            val seen = mutableSetOf<String>()
            val fields = line.javaClass.declaredFields
            findVariables(fields, line, seen, beforeBinding)
            findKotlinProperties(line, seen)
            publishInferredProps(fields, line)
        }
    }

    /** Publishes each `prop(name) = value` the snippet declared, now that its type is known. */
    private fun publishInferredProps(fields: Array<Field>, line: Any) {
        for (field in fields) {
            if (!InferredInheritance::class.java.isAssignableFrom(field.type)) continue
            field.isAccessible = true
            val delegate = field.get(line) as? InferredInheritance<*> ?: continue
            try {
                val type = inferredPropType(line::class, delegate.name, engine.classLoader)
                publishInferredProp(delegate.declaredBy, delegate.name, type, delegate.slot)
            } catch (e: Exception) {
                lprintln("error,kotlin", "Failed to publish prop(${delegate.name}): ${e.message}")
            }
        }
    }

    @Throws(IllegalAccessException::class)
    private fun findVariables(
        fields: Array<Field>,
        o: Any,
        seen: MutableSet<String>,
        beforeBinding: (Field, KProperty<*>, Any, Any?) -> Unit
    ) {
        for (field in fields) {
            val fieldName = field.name
            if (fieldName.contains("$\$implicitReceiver") || fieldName.contains("script$") || fieldName.endsWith("\$delegate")) {
                continue
            }

            field.isAccessible = true
            val value = field.get(o)
            val descriptor = field.kotlinProperty
            if (descriptor != null) {
                beforeBinding(field, descriptor, o, value)
                context.vars[descriptor.name] = KotlinVariableInfo(value, descriptor, o)
                seen += descriptor.name
                val exportTargets = exportTargetsForProperty(field, descriptor)
                if (exportTargets.isNotEmpty()) {
                    processExportedProperty(descriptor.name, descriptor, value, o, exportTargets)
                } else {
                    // redeclared without the annotation: no longer this box's export
                    context.exportedVariables -= descriptor.name
                }
            }
        }
    }

    private fun findKotlinProperties(o: Any, seen: MutableSet<String>) {
        for (descriptor in o::class.memberProperties) {
            val name = descriptor.name
            if (name in seen || name.contains("$\$implicitReceiver") || name.contains("script$")) continue
            if (descriptor.parameters.size != 1) continue

            val value = runCatching {
                descriptor.isAccessible = true
                descriptor.getter.call(o)
            }.getOrNull() ?: continue

            context.vars[name] = KotlinVariableInfo(value, descriptor, o)
            seen += name

            val exportTargets = exportTargetsForProperty(null, descriptor)
            if (exportTargets.isNotEmpty()) {
                processExportedProperty(name, descriptor, value, o, exportTargets)
            } else {
                context.exportedVariables -= name
            }
        }
    }

    private companion object {
        private val objectMethods = HashSet(listOf(*Any::class.java.methods))
    }
}

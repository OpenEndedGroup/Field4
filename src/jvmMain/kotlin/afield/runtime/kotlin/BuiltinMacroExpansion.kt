package afield.runtime.kotlin

import afield.document.graph.Box
import afield.document.properties.InferredSlot
import afield.app.diagnostics.logging.lblock
import afield.app.diagnostics.logging.lprintln
import afield.runtime.lifecycle.ReactiveRuns
import afield.runtime.macros.ContainingFunction
import afield.runtime.macros.MacroRegistry
import afield.graphics.shader.applyInsertToPreamble
import org.jetbrains.kotlin.backend.common.pop
import org.jetbrains.kotlin.com.intellij.lang.Language
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.com.intellij.psi.PsiFileFactory
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.psi.psiUtil.endOffset
import org.jetbrains.kotlin.psi.psiUtil.forEachDescendantOfType
import org.jetbrains.kotlin.psi.psiUtil.startOffset
import org.jetbrains.kotlin.com.intellij.openapi.project.Project
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*

/** Both engines expand built-in calls after their engine-specific source preparation. */
internal fun KotlinScriptEngine.expandBuiltinMacros(
    project: Project,
    box: Box,
    source: String,
    skipMacros: Set<String>,
    previewOnly: Boolean
): String {
    var rewritten = source
    lblock("debug,kotlin", "rewriting AST analysis") {
        val factory = PsiFileFactory.getInstance(project)
        val lang = Language.findLanguageByID("kotlin")!!
        val instance = factory.createFileFromText(lang, rewritten)

        val edits = mutableListOf<Pair<Pair<Int, Int>, String>>()

        instance.forEachDescendantOfType<PsiElement> { expression ->
            if (expression !is KtCallExpression) return@forEachDescendantOfType
            expression.children.forEach {
                if (it !is KtNameReferenceExpression) return@forEach
                if (it.text in skipMacros) return@forEach
                // `out.println(x)` and `kotlin.io.println(x)` are the receiver's own call; only a bare one is the box's.
                if (it.text in MacroRegistry.bareCallOnly && (expression.parent as? KtQualifiedExpression)?.selectorExpression === expression) return@forEach

                lprintln(
                    "debug,kotlin",
                    "child (named): ${it} ${it.text} ${it.javaClass} ${it.startOffset} -> ${it.endOffset} ${it.reference}"
                )

                val slot = InferredSlot.byMacro[it.text]
                if (slot != null && expression.typeArgumentList == null) {
                    edits += inferredPropEdits(box, it.text, slot, expression, rewritten)
                    return@forEach
                }

                var ns = it.nextSibling
                val t = mutableListOf<String>()
                while (ns != null) {
                    t.add(ns.text)
                    ns = ns.nextSibling
                }


                // won't work for inferred return types
                val containingFunction =
                    PsiTreeUtil.getParentOfType(expression, KtNamedFunction::class.java)
                val containingFunctionName = containingFunction?.name
                val valueParameterList = containingFunction?.valueParameterList?.text
                val returnParameterText = containingFunction?.typeReference?.text

                val containingFunctionInfo =
                    if (containingFunctionName != null && valueParameterList != null && returnParameterText != null)
                        ContainingFunction(
                            containingFunctionName,
                            valueParameterList,
                            returnParameterText
                        )
                    else null

                val e = MacroRegistry.rewrite(box, it.text, t, containingFunctionInfo)

                if (e != null) {
                    if (!previewOnly) {
                        if (e.start.isNotEmpty()) {
                            edits.add((0 to 0) to e.preamble)
                        }
                        if (e.afterImports.isNotEmpty()) {
                            val a = findLastImport(rewritten)
                            edits.add((a to a) to e.afterImports)
                        }
                    }

                    val replacement =
                        if (expression.parent is KtBlockExpression || expression.parent is KtScriptInitializer)
                            e.standaloneHere ?: e.here
                        else
                            e.here
                    edits.add((expression.startOffset to expression.endOffset) to replacement)

                    if (!previewOnly) {
                        if (e.preamble.isNotBlank() || e.preambleAfterImports.isNotBlank()) {
                            applyInsertToPreamble(box, e)
                        }
                    }
                }
            }
        }
        while (edits.isNotEmpty()) {
            lprintln("debug,kotlin", "applying edits")
            val e = edits.pop()
            rewritten = rewritten.replaceRange(e.first.first, e.first.second, e.second)
            val shrink = (e.first.second - e.first.first) - e.second.length
            edits.forEachIndexed { index, it ->
                val a = if (it.first.first > e.first.first) it.first.first - shrink else it.first.first
                val b = if (it.first.second > e.first.first) it.first.second - shrink else it.first.second
                edits[index] = (a to b) to it.second
            }
        }
        lprintln("debug,kotlin", "final string is:\n$rewritten")
    }
    return rewritten
}

/**
 * The edits that turn `prop(routes) = value`, with no type argument, into
 * `var Box.routes by inferredProp("routes", value)`, so that the compiler infers the type; [macro] and [slot] say
 * which of the `prop` family it is. The value's own text is left in place, because it may hold macros with edits
 * of their own, and so are its line numbers.
 *
 * @throws MacroRegistry.MacroExpansionProblem unless [call] is assigned to, as a statement at the top level of the box
 */
private fun inferredPropEdits(
    box: Box, macro: String, slot: InferredSlot, call: KtCallExpression, source: String
): List<Pair<Pair<Int, Int>, String>> {
    val name = (call.valueArguments.singleOrNull()?.getArgumentExpression() as? KtNameReferenceExpression)?.text
        ?: throw MacroRegistry.MacroExpansionProblem("$macro should be called like $macro<Int>(foo), or $macro(foo) = value")
    val assignment = (call.parent as? KtBinaryExpression)
        ?.takeIf { it.operationToken == KtTokens.EQ && it.left === call && it.parent is KtScriptInitializer }
    val value = assignment?.right ?: throw MacroRegistry.MacroExpansionProblem(
        "$macro($name) needs a type: its type is only inferred from $macro($name) = value at the top level of a box. " +
            "Write $macro<Int>($name), with your type in place of Int"
    )
    if (slot.mode?.down == true) {
        if (slot.onRoot) ReactiveRuns.declaredDownOnRoot(box, box.root, name) else ReactiveRuns.declaredDown(box, name)
    }
    val newlines = "\n".repeat(source.substring(call.startOffset, value.startOffset).count { it == '\n' })
    return listOf(
        (call.startOffset to value.startOffset) to "var Box.$name by ${slot.callFor(name)}$newlines",
        (value.endOffset to value.endOffset) to ")",
    )
}

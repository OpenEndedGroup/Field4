package afield.runtime.macros

import afield.document.graph.Box
import afield.runtime.kotlin.FieldKtParser
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtProperty

fun Box.macro_sourceBlock(args: List<String>): Insert {
    val raw = args.joinToString("").trim()
    // A foreign block stays lazy: its body must not be type-checked in the calling box.
    if (raw.startsWith("(") && !stripOuterParens(raw).let { it != raw && it.trimStart().startsWith("{") }) {
        return foreignSourceBlock(raw)
    }
    val body = extractSourceBlockBody(raw)
    val lambda = synchronized(FieldKtParser) {
        val script = FieldKtParser.parse("val captured = {\n$body\n}").script!!
        (script.blockExpression.statements.single() as KtProperty).initializer as KtLambdaExpression
    }
    if (lambda.valueParameters.isNotEmpty()) {
        require(lambda.valueParameters.size == 1 && lambda.valueParameters.single().typeReference != null) {
            "sourceBlock functions need one explicitly typed parameter, e.g. sourceBlock { index: Int -> index * 0.1 }"
        }
        val source = "{\n$body\n}"
        return Insert(here = "afield.study.source.SourceBackedFunction(boxId = ${kotlinStringLiteral(id)}, source = ${kotlinStringLiteral(source)}, function = $source)")
    }
    val sourceLiteral = kotlinStringLiteral(body)
    val boxLiteral = kotlinStringLiteral(id)
    return Insert(
        here = "afield.study.source.SourceBackedBlock(boxId = $boxLiteral, source = $sourceLiteral) {\n$body\n}"
    )
}

private fun foreignSourceBlock(arguments: String): Insert = synchronized(FieldKtParser) {
    val script = FieldKtParser.parse("val captured = sourceBlock$arguments").script!!
    val call = (script.blockExpression.statements.singleOrNull() as? KtProperty)?.initializer as? KtCallExpression
    val owner = call?.valueArgumentList?.arguments?.singleOrNull()
    val ownerExpression = owner?.getArgumentExpression()?.text
    val lambda = call?.lambdaArguments?.singleOrNull()?.getLambdaExpression()
    require(owner?.getArgumentName()?.asName?.asString() == "inBox" && ownerExpression != null && lambda != null) {
        "A foreign source block needs sourceBlock(inBox = boxId) { body }"
    }
    if (lambda.valueParameters.isNotEmpty()) {
        require(lambda.valueParameters.size == 1 && lambda.valueParameters.single().typeReference != null) {
            "sourceBlock functions need one explicitly typed parameter, e.g. sourceBlock { index: Int -> index * 0.1 }"
        }
        return@synchronized Insert(here = "afield.study.source.SourceBackedFunction<Any?, Any?>(boxId = $ownerExpression, source = ${kotlinStringLiteral(lambda.text)})")
    }
    val source = kotlinStringLiteral(lambda.text.substring(1, lambda.text.length - 1).trim())
    Insert(here = "afield.study.source.SourceBackedBlock<Any?>(boxId = $ownerExpression, source = $source)")
}

private fun extractSourceBlockBody(rawArgs: String): String {
    val trimmed = rawArgs.trim()
    require(trimmed.isNotEmpty()) { "sourceBlock expects a trailing lambda, e.g. sourceBlock { value }" }

    val unwrapped = stripOuterParens(trimmed).trim()
    val open = unwrapped.indexOf('{')
    val close = unwrapped.lastIndexOf('}')
    require(open >= 0 && close > open) { "sourceBlock expects a lambda body, e.g. sourceBlock { value }" }

    return unwrapped.substring(open + 1, close).trim()
}

private fun stripOuterParens(text: String): String {
    if (!text.startsWith("(") || !text.endsWith(")")) return text

    var depth = 0
    var inString = false
    var escaped = false
    for (i in text.indices) {
        val c = text[i]
        if (inString) {
            if (escaped) escaped = false
            else if (c == '\\') escaped = true
            else if (c == '"') inString = false
            continue
        }

        when (c) {
            '"' -> inString = true
            '(' -> depth++
            ')' -> {
                depth--
                if (depth == 0 && i != text.lastIndex) return text
            }
        }
    }

    return if (depth == 0) text.substring(1, text.lastIndex) else text
}

private fun kotlinStringLiteral(text: String): String = buildString(text.length + 16) {
    append('"')
    text.forEach { c ->
        when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '$' -> append("\\$")
            else -> append(c)
        }
    }
    append('"')
}

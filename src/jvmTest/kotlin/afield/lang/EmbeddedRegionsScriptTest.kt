package afield.lang

import afield.media.image.util.NodeTool
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Runs the pure parts of `embeddedRegions.js`, which the embedded-language editors share, in node. */
class EmbeddedRegionsScriptTest {
    @Test
    fun findsRegionsAndKeepsOtherModelsOut() {
        val node = NodeTool.resolveNode() ?: error("needs node: ${NodeTool.unavailableMessage()}")
        val script = File("src/commonMain/resources/embeddedRegions.js").absolutePath
        val process = ProcessBuilder(node, "-e", probe, script).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor(), output)
    }

    private val probe = """
        const assert = require("assert");
        require(process.argv[1]);
        const shared = globalThis.FieldEmbeddedRegions;
        const q = '"'.repeat(3);
        const text = "a(" + q + "\n#Petri x\nbody\n" + q + ")\nb(" + q + "no header #petri" + q + ")\n" + q + "#petri\nopen";
        const model = (language, value) => ({ getLanguageId: () => language, getValue: () => value });

        const petri = shared.languageRegions("petri");
        const found = petri.findEmbeddedRegions(model("kotlin", text));
        assert.strictEqual(found.length, 1);
        assert.strictEqual(found[0].source, "body\n");
        assert.strictEqual(text.slice(found[0].headerStart, found[0].headerEnd), "#Petri");
        assert.strictEqual(text.slice(found[0].bodyStart, found[0].bodyEnd), "body\n");
        assert.strictEqual(petri.sourceScope(model("kotlin", text), found[0].bodyEnd).bodyStart, found[0].bodyStart);
        assert.strictEqual(petri.sourceScope(model("kotlin", text), 0), null);
        assert.deepStrictEqual(petri.findEmbeddedRegions(model("Kotlin", text)), []);
        assert.strictEqual(petri.regionScopes(model("petri", "a : 1"))[0].embedded, false);
        assert.deepStrictEqual(petri.regionScopes(model("Petri", "a : 1")), []);
        const loose = shared.languageRegions("petri", { ignoreCase: true });
        assert.strictEqual(loose.regionScopes(model("Petri", "a : 1")).length, 1);
        assert.strictEqual(loose.findEmbeddedRegions(model("Kotlin", text)).length, 1);

        const tokens = [];
        shared.pushToken(tokens, "word", 0, 0, "ab", 5);
        shared.pushToken(tokens, "word", 0, 2, "ab", 5);
        assert.deepStrictEqual(tokens, [{ kind: "word", start: 5, end: 7, text: "ab" }]);
        assert.strictEqual(shared.tokenAt(tokens, 7), tokens[0]);
        assert.strictEqual(shared.tokenAt(tokens, 8), null);
        assert.strictEqual(shared.escapeHtml("<a b='\"&'>"), "&lt;a b=&#39;&quot;&amp;&#39;&gt;");
        assert.strictEqual(shared.contextKey(null, () => ({ uid: "u", property: "code" }), "x"), "u::code");
        assert.strictEqual(shared.contextKey(null, null, "x"), "x");
    """.trimIndent()
}

package afield.lang.stacksl.study

import afield.document.graph.Box
import afield.graphics.shader.ShaderKind
import afield.lang.stacksl.StackAutoNumbers
import afield.graphics.shader.preprocess
import afield.graphics.shader.stackAutoShaderSources
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The numbers card of a box's `stack.auto` slots ([StackAutoCard]), without a window. */
class StackAutoCardTest {
    private val program = "\n# soft bands\n0.35 0.9 uv 4.0 * fbm smoothstep\npalette saturate\n"

    private fun box(program: String = this.program): Box {
        val box = Box("stack_auto_card_test")
        box.code = "module.program = \"\"\"$program\"\"\"\n"
        box.stackAutoShaderSources["program"] = program
        preprocess(box, "#version 450\nlayout(location = 0) out vec4 c;\n{{ stack.auto.program }}\nvoid main() { c = program(vec4(0.0)); }\n", ShaderKind.FRAGMENT_SHADER)
        return box
    }

    @Test
    fun eachNumberGetsAFieldSliderSayingWhatItDoes() {
        val html = StackAutoCard.html(box())
        assertEquals(3, Regex("field-slider\"[^>]*data-knob=").findAll(html).count())
        assertTrue("k0 <span class='purpose'>smoothstep low</span>" in html && "k2 <span class='purpose'>multiplies</span>" in html, html)
        assertTrue("data-act='keep'" in html, "the program is written out in the code, so Keep is offered")
        assertTrue("data-act='alone'" in html)
    }

    // From the rig, 2026-12-15: a mix weight is an amount GLSL extrapolates, and a value turned past the
    // track must widen it rather than be pulled back. Every number now gets the overshooting range.
    @Test
    fun slidersOvershootTheirTrackAndKeepValuesPastIt() {
        val box = box("#stacksl\ninput 4.0 * input 0.68 >blend\n<blend mix\n")
        fun slider(knob: Int): String = Regex("""<div class="field-control field-slider"[^>]*data-knob='$knob'[^>]*>""")
            .find(StackAutoCard.html(box))!!.value

        val gain = slider(0)
        assertTrue("data-min=\"-5.0\"" in gain && "data-max=\"50.0\"" in gain && "data-overshoot=\"true\"" in gain, gain)
        val blend = slider(1)
        assertTrue("data-min=\"-1.0\"" in blend && "data-max=\"2.0\"" in blend, blend)
        // The stored weight is named by its mark and by what reads it, not as "mark blend".
        assertTrue("<span class='purpose'>blend · mix amount</span>" in StackAutoCard.html(box), StackAutoCard.html(box))

        StackAutoNumbers.set(box, "program", 1, -1.5)
        val extrapolated = slider(1)
        assertTrue("data-min=\"-1.5\"" in extrapolated && "data-value=\"-1.5\"" in extrapolated, extrapolated)
        // Not finite is refused: the number keeps what it had.
        StackAutoNumbers.set(box, "program", 1, Double.NaN)
        assertEquals(-1.5, StackAutoNumbers.value(box, "program", 1))
    }

    // The keys take one row, with no heading: "No keys yet." (drawn by the script) beside a key icon
    // floated right, named by its tooltip, where there was a heading, a line and a wide text button.
    @Test
    fun theKeysAreOneRowWithAnIconToCaptureOne() {
        // Every card's keys are this section (a box in no open document has nowhere to keep keys, so the card here has none).
        val html = afield.study.source.StudyKeys.section("<div class='field-slider' data-blend='1'></div>")
        assertTrue("<h4>" !in html, "the keys have no heading")
        val capture = Regex("""<button data-keyact='capture'[^>]*>(.*?)</button>""").find(html)?.groupValues ?: error("no capture button")
        assertTrue("aria-label='Capture these numbers as a key'" in capture[0] && "title='Capture these numbers as a key'" in capture[0], capture[0])
        assertTrue(capture[1].startsWith("<svg") && "Capture" !in capture[1], "the button is an icon, not text: ${capture[1]}")
        assertTrue(Regex("""class='keysrow'[^>]*display:flex""").containsMatchIn(html), "keys and the button share a row")
    }

    @Test
    fun aSlotWithNoNumbersStillHasItsPictureInTheShader() {
        val box = Box("stack_auto_card_plain")
        box.stackAutoShaderSources["program"] = "uv y"
        preprocess(box, "#version 450\nlayout(location = 0) out vec4 c;\n{{ stack.auto.program }}\nvoid main() { c = program(vec4(0.0)); }\n", ShaderKind.FRAGMENT_SHADER)
        val html = StackAutoCard.html(box)
        assertTrue("no numbers to turn" in html && "data-act='in-shader'" in html, html)
        assertTrue("field-slider\"" !in html.substringBefore("Show it in your shader"), "no sliders, and no Keep")
        assertTrue("data-act='keep'" !in html)
    }

    @Test
    fun aLabelIsFoundInsideTheKotlinStringAndResetPutsTheLiteralsBack() {
        val box = box()
        // The program starts on line 1 of the code, after `"""`; its line 3 is the code's line 3.
        assertEquals("k2 is line 3 of the box's code", StackAutoCard.handle(box, """{"action":"locate","slot":"program","knob":2}"""))
        StackAutoNumbers.set(box, "program", 2, 9.0)
        assertEquals(9.0, StackAutoNumbers.value(box, "program", 2))
        StackAutoCard.handle(box, """{"action":"reset","slot":"program"}""")
        assertEquals(4.0, StackAutoNumbers.value(box, "program", 2))
    }
}

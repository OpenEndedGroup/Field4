package afield.animation.keyframes

import afield.data.collections.s
import afield.data.collections.times
import afield.data.graph.main
import afield.data.graph.rules
import afield.document.graph.minusAssign
import afield.document.graph.plusAssign
import afield.document.properties.compareTo
import afield.document.workspace.files
import afield.geometry.mesh.repaired
import afield.geometry.mesh.rounded
import afield.geometry.spatial.SpatialGeometryTest
import afield.graphics.color.rgba
import afield.graphics.render.circle
import afield.graphics.render.filled
import afield.graphics.render.rangeTo
import afield.io.osc.main
import afield.math.autodiff.compareTo
import afield.math.autodiff.div
import afield.math.autodiff.dot
import afield.math.autodiff.mean
import afield.math.autodiff.minus
import afield.math.autodiff.plus
import afield.math.autodiff.product
import afield.math.autodiff.round
import afield.math.autodiff.sign
import afield.math.autodiff.sin
import afield.math.autodiff.sum
import afield.math.autodiff.times
import afield.math.control.main
import afield.math.functions.behaviour
import afield.math.functions.sin
import afield.math.linalg.l
import afield.math.linalg.remAssign
import afield.math.linalg.rgba
import afield.math.linalg.times
import afield.math.linalg.vec
import afield.math.statistics.main
import afield.math.units.div
import afield.math.units.minus
import afield.math.units.plus
import afield.math.units.times
import afield.media.image.close
import afield.runtime.execution.aside
import afield.runtime.execution.go
import afield.runtime.lifecycle.once
import afield.simulation.automata.history
import afield.simulation.automata.main
import afield.study.ui.numbers

import afield.data.collections.get
import afield.data.collections.invoke
import afield.document.properties.saved
import afield.document.workspace.file
import afield.document.workspace.path
import afield.geometry.mesh.contains
import afield.graphics.render.label
import afield.lang.stacksl.h
import afield.math.autodiff.max
import afield.math.autodiff.min
import afield.math.linalg.DualQuat
import afield.math.linalg.Quat
import afield.math.linalg.Vec4
import afield.math.linalg.d
import afield.math.linalg.f
import afield.math.linalg.fa
import afield.math.linalg.i
import afield.math.linalg.invoke
import afield.math.linalg.isNaN
import afield.math.linalg.set
import afield.math.linalg.v2
import afield.math.linalg.v3
import afield.math.linalg.x
import afield.runtime.execution.end
import afield.runtime.execution.start
import afield.runtime.lifecycle.cached
import afield.study.source.SourceBackedBlock
import afield.ui.output.h
import afield.document.graph.Box
import afield.ui.output.controlGroup
import afield.ui.output.controllerControlsForBox
import afield.graphics.vulkan.buffers.Structure
import afield.graphics.vulkan.util.CameraPose
import afield.math.linalg.DualQuaternionf
import afield.math.linalg.Quaternionf
import afield.math.linalg.Vector2f
import afield.math.linalg.Vector3f
import afield.math.linalg.Vector4f
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The first tests for `keyframer.kt` — snapshotting, blending and persisting the live state of a
 * sketch.
 *
 * Written alongside `public/docs/keyframer_examples.md`, on the model of [SpatialGeometryTest]:
 * every number and every universally-quantified claim the page makes is asserted here, so the page
 * cannot rot silently. Where a claim is about interpolation it is checked at **at least three
 * points** — both endpoints and a midpoint — and, for the rotations, against an *independently
 * derived* oracle rather than against a second call to the function under test.
 *
 * The file needs no GPU. `afield.graphics.vulkan.buffers.Structure` is constructible bare
 * (`Structure.kt:112`) and its `bind`/`bindings` (`Structure.kt:176`, `:136`) are plain map
 * operations, so the whole `target` → `capture()` → apply loop runs headlessly. The one part that
 * genuinely cannot be reached from a unit test is [KeyframeScope.camera], because
 * `Camera(val renderer: Renderer = fromContext())` (`Camera.kt:16`) requires a live renderer — so
 * the camera tests here exercise `CameraPose` itself, which is the whole of the maths.
 *
 * Three tests pin down behaviour that the KDoc did not mention and that the page now spells out:
 *
 *  - [captureSeesBoundPropertiesAndSetValues] — `capture()` used to read a `Structure`'s *bindings*
 *    only, so a property assigned by value (`structure["radius"] = 3f`) was invisible to it and
 *    silently captured as null. It now reads binding-then-value, the same precedence
 *    `Structure.get` and the buffer writer use; this test is the two-sided pin for that.
 *  - [captureReadsAPropertyOfANestedStructure] — the same read on a child structure, whose
 *    bindings live in the root's map under a dotted path.
 *  - [updateCodeEscapesDollarInASourceBlock] — a regression for a defect this page's research
 *    turned up: `kotlinRawStringLiteral` emitted a Kotlin *raw* string for a source block, guarding
 *    against `"""` and a trailing quote but not against `$`, which a raw string still interpolates.
 */
class KeyframerTest {

    private fun tempDir(): Path = Files.createTempDirectory("keyframer-test")

    // ==========================================================================================
    // Targets, capture and apply
    // ==========================================================================================

    @Test
    fun captureThenApplyRoundTripsAStructureBinding() {
        val scope = KeyframeScope()
        val structure = Structure()
        structure.bind("radius") { 3.0f }
        scope.target("radius", structure)

        val captured = scope.capture()
        assertEquals(3.0f, captured["radius"], "capture reads the bound value")

        // Move the live structure somewhere else, then put the snapshot back.
        structure.bind("radius") { 99.0f }
        assertEquals(99.0f, structure.bindings["radius"]?.invoke())

        captured()
        assertEquals(3.0f, structure.bindings["radius"]?.invoke(), "invoking a Key writes it back")
    }

    @Test
    fun anAtQualifiedNameDrivesThePropertyAfterTheLastAt() {
        // "glow@radius" and "blur@radius" both drive a `radius` uniform, on different structures.
        val scope = KeyframeScope()
        val glow = Structure()
        val blur = Structure()
        glow.bind("radius") { 1.0f }
        blur.bind("radius") { 2.0f }
        scope.target("glow@radius", glow)
        scope.target("blur@radius", blur)

        val key = scope.capture()
        assertEquals(1.0f, key["glow@radius"])
        assertEquals(2.0f, key["blur@radius"])

        key["glow@radius"] = 10.0f
        key["blur@radius"] = 20.0f
        key()

        // The `@`-prefix is stripped: each structure holds a plain `radius`, not the qualified name.
        assertEquals(10.0f, glow.bindings["radius"]?.invoke())
        assertEquals(20.0f, blur.bindings["radius"]?.invoke())
        assertNull(glow.bindings["glow@radius"], "the qualified name is not what lands on the structure")
    }

    @Test
    fun anApplicationBatchPreparesBeforeAnyWriteAndBypassesItsLanesSetters() {
        val scope = KeyframeScope()
        val writes = mutableListOf<String>()
        scope.doubleTarget("speed", { 1.0 }) { writes += "speed setter $it" }
        scope.doubleTarget("gain", { 0.0 }) { writes += "gain setter $it" }
        scope.applicationBatch("transport", setOf("speed")) { incoming ->
            val speed = incoming["speed"] as Double
            require(speed > 0) { "speed must be positive" }
            val commit: () -> Unit = { writes += "batch speed $speed" }
            commit
        }

        scope.Key("speed" to 2.0, "gain" to 0.5)()
        assertEquals(listOf("batch speed 2.0", "gain setter 0.5"), writes, "the batch commits, then the remaining lanes write")

        writes.clear()
        assertFailsWith<IllegalArgumentException> { scope.Key("speed" to -1.0, "gain" to 0.25)() }
        assertEquals(emptyList<String>(), writes, "a rejected prepare leaves every lane untouched")

        assertFailsWith<IllegalArgumentException>("two batches cannot share a lane") {
            scope.applicationBatch("other", setOf("speed")) { { } }
        }
        scope.applicationBatch("transport", setOf("speed")) { { writes += "replaced" } }
        scope.Key("speed" to 3.0)()
        assertEquals(listOf("replaced"), writes, "re-registering an id replaces its batch")
    }

    @Test
    fun aCustomInterpolatorOwnsItsLaneAfterRemap() {
        val scope = KeyframeScope()
        // Hue wraps: the short way from 350° to 10° passes through 0°, not 180°.
        scope.interpolators["hue"] = { a, b, t ->
            val from = (a as Number).toDouble()
            val delta = (((b as Number).toDouble() - from + 540.0) % 360.0) - 180.0
            (from + delta * t + 360.0) % 360.0
        }
        val a = scope.Key("hue" to 350.0, "size" to 0.0)
        val b = scope.Key("hue" to 10.0, "size" to 10.0)

        val mid = scope.interpolate(a, b, 0.5)
        assertEquals(0.0, mid["hue"] as Double, 1e-9)
        assertEquals(5.0, mid["size"] as Double, 1e-9, "lanes without an interpolator still lerp")

        scope.remap["hue"] = { t -> t * t }
        assertEquals(355.0, scope.interpolate(a, b, 0.5)["hue"] as Double, 1e-9, "the interpolator sees the remapped t")
    }

    @Test
    fun captureSeesBoundPropertiesAndSetValues() {
        // capture() reads binding-then-value, the precedence Structure.get and writeMembersToBuffer
        // use. Before that it read bindings alone, and a property written by value snapshotted as a
        // silent null.
        val scope = KeyframeScope()
        val structure = Structure()
        structure.bind("bound") { 1.0f }
        structure["set"] = 2.0f
        scope.target("bound", structure)
        scope.target("set", structure)

        val key = scope.capture()
        assertEquals(1.0f, key["bound"], "a bound property is captured")
        assertEquals(2.0f, key["set"], "and so is one written by value")
        assertNull(scope.capture()["absent"], "a name with no target at all is still null")

        // A binding wins over a leftover value, the same way it does for every other reader.
        structure["bound"] = 5.0f          // set() drops the binding...
        assertEquals(5.0f, scope.capture()["bound"])
        structure.bind("bound") { 7.0f }   // ...and bind() shadows the value it left behind.
        assertEquals(7.0f, scope.capture()["bound"])
        assertEquals(5.0f, structure.values["bound"], "the shadowed value is still there")
    }

    @Test
    fun captureRoundTripsAValueHeldPropertyAsAValue() {
        // Capture reads either kind; apply writes back the kind it found, so nothing is shadowed.
        val scope = KeyframeScope()
        val structure = Structure()
        structure["gain"] = 2.0f
        structure.bind("width") { 1.0f }
        scope.target("gain", structure)
        scope.target("width", structure)

        val key = scope.capture()
        key["gain"] = 3.0f
        key["width"] = 4.0f
        key()

        assertEquals(3.0f, structure.values["gain"], "a value-held property comes back as a value")
        assertEquals(null, structure.bindings["gain"], "…with no binding over it")
        assertEquals(4.0f, structure.bindings["width"]?.invoke(), "a bound property comes back as a binding")
    }

    @Test
    fun copyUpdateCodeReturnsTheCodeWithoutAClipboard() {
        val scope = KeyframeScope()
        val structure = Structure()
        structure["gain"] = 2.0f
        scope.target("gain", structure)
        val code = scope.capture().copyUpdateCodeToClipboard("k")
        assert(code.contains("gain")) { code }
    }

    @Test
    fun captureReadsAPropertyOfANestedStructure() {
        // A child structure shares the root's bindings/values maps and keys them under a dotted
        // path, so reading `bindings[property]` off the child is wrong twice over: it misses the
        // child's own entry, and it can silently pick up a root property of the same name.
        val scope = KeyframeScope()
        val root = Structure()
        root.bind("radius") { 1.0f }
        val inner = Structure(pathPrefix = "inner", root = root)
        inner["radius"] = 2.0f

        assertEquals(2.0f, inner.valueFor("radius"), "the child's entry is under the dotted path")
        assertEquals(2.0f, root.values["inner.radius"], "…in the root's shared map")
        assertEquals(1.0f, inner.bindings["radius"]?.invoke(), "reading the raw map off the child finds the ROOT's radius")

        scope.target("outer@radius", root)
        scope.target("inner@radius", inner)
        val key = scope.capture()

        assertEquals(1.0f, key["outer@radius"])
        assertEquals(2.0f, key["inner@radius"], "not the root's radius, and not null")
    }

    @Test
    fun aLazyTargetThatResolvesNullCapturesNullRatherThanFailing() {
        val scope = KeyframeScope()
        var live: Structure? = null
        scope.target("gain") { live }

        assertNull(scope.capture()["gain"], "an unresolvable target contributes null")

        live = Structure().also { it.bind("gain") { 0.5f } }
        assertEquals(0.5f, scope.capture()["gain"], "…and starts working once it resolves")
    }

    @Test
    fun registeringANameTwiceReplacesTheEarlierTargetEitherWay() {
        val scope = KeyframeScope()
        val first = Structure().also { it.bind("gain") { 1.0f } }
        val second = Structure().also { it.bind("gain") { 2.0f } }

        scope.target("gain", first)
        assertEquals(1.0f, scope.capture()["gain"])

        // static -> dynamic
        scope.target("gain") { second }
        assertEquals(2.0f, scope.capture()["gain"])
        assertTrue("gain" !in scope.targets, "the static registration is removed")

        // dynamic -> static
        scope.target("gain", first)
        assertEquals(1.0f, scope.capture()["gain"])
    }

    @Test
    fun aRectSLSceneIsCapturedAsCodeAndAppliedBackToItsBox() {
        val scope = KeyframeScope()
        val scene = Box("kf_rectsl_scene")
        scene.setPropertyRaw("rectSL", "->wall 4 4 meters\n")
        scope.rectSL(scene)

        val a = scope.capture()
        assertEquals(RectSLString("->wall 4 4 meters\n"), a["rectSL"], "the scene is captured as RectSL code")

        scene.setPropertyRaw("rectSL", "->wall 6 2 meters\n")
        a()
        assertEquals("->wall 4 4 meters\n", scene.getPropertyRaw("rectSL", null), "applying the key writes the source back")
    }

    @Test
    fun arbitraryGetterSetterTargetCapturesInterpolatesAndApplies() {
        val scope = KeyframeScope()
        var live = Vector3f(1f, 2f, 3f)
        scope.target("position", get = { Vector3f(live) }, set = { value ->
            live = Vector3f(value as Vector3f)
        })

        val a = scope.capture()
        live.set(5f, 6f, 7f)
        val b = scope.capture()
        scope.interpolate(a, b, 0.25)()

        assertEquals(Vector3f(2f, 3f, 4f), live)
        assertEquals(Vector3f(2f, 3f, 4f), scope.capture()["position"])

        // A later registration replaces the custom target just as it does either Structure form.
        val structure = Structure().also { it.bind("position") { Vector3f(9f, 8f, 7f) } }
        scope.target("position", structure)
        assertEquals(Vector3f(9f, 8f, 7f), scope.capture()["position"])
    }

    @Test
    fun typedLocalTargetsInterpolateAndValidateAtTheirBoundary() {
        val scope = KeyframeScope()
        var gain = 0f
        var count = 0
        var enabled = false
        var position = Vector3f()
        scope.floatTarget("gain", { gain }) { gain = it }
        scope.intTarget("count", { count }, 0..4) { count = it }
        scope.booleanTarget("enabled", { enabled }) { enabled = it }
        scope.vector3Target("position", { position }) { position = it }

        val a = scope.capture()
        gain = 10f
        count = 10
        enabled = true
        position.set(4f, 8f, 12f)
        val b = scope.capture()
        scope.interpolate(a, b, 0.5)()

        assertEquals(5f, gain)
        assertEquals(4, count, "the interpolated float is rounded, then clamped")
        assertTrue(enabled, "the Boolean lane crosses at 0.5")
        assertEquals(Vector3f(2f, 4f, 6f), position)

        val wrong = scope.Key(mutableMapOf("gain" to "loud"))
        assertFailsWith<IllegalStateException> { wrong() }
    }

    @Test
    fun aContributorAddsItsLanesToAnExistingScopeUnderAPrefix() {
        var gain = 0.25f
        val contributor = KeyframeContributor { scope, prefix ->
            scope.floatTarget("$prefix.gain", { gain }) { gain = it }
        }
        val scope = KeyframeScope().include(contributor, "voice")

        assertEquals(0.25f, scope.capture()["voice.gain"])
        scope.Key(mutableMapOf("voice.gain" to 0.75f))()
        assertEquals(0.75f, gain)
    }

    @Test
    fun aKeyframedControlMovesTheLocalAndItsVisibleUiWithoutCallingBackTwice() {
        val box = Box("keyframed-control-${System.nanoTime()}")
        box.output.displayProxy = { _, _ -> }
        val scope = KeyframeScope()
        var gain = 0f
        var mix = 0.0
        var enabled = false
        var offset = Vector2f()
        var tint = Vector4f(1f, 1f, 1f, 1f)
        var label = "calm"
        var setterCalls = 0

        box.controlGroup("look") {
            keyframeFloatSlider(
                scope = scope,
                name = "look.gain",
                label = "gain",
                min = 0.0,
                max = 2.0,
                get = { gain },
                set = { gain = it; setterCalls++ }
            )
            keyframeSlider(scope, "look.mix", "mix", get = { mix }, set = { mix = it })
            keyframeCheckbox(scope, "look.enabled", "enabled", get = { enabled }, set = { enabled = it })
            keyframeVec2Control(scope, "look.offset", "offset", get = { offset }, set = { offset = it })
            keyframeColorPicker(scope, "look.tint", "tint", get = { tint }, set = { tint = it })
            keyframeText(scope, "look.label", "label", get = { label }, set = { label = it })
        }

        scope.Key(mutableMapOf(
            "look.gain" to 1.25f,
            "look.mix" to 0.75,
            "look.enabled" to 1f,
            "look.offset" to Vector2f(0.2f, -0.4f),
            "look.tint" to Vector4f(0.1f, 0.2f, 0.3f, 0.4f),
            "look.label" to "storm"
        ))()
        val controls = controllerControlsForBox(box.id).associateBy { it.label }
        assertEquals(1.25f, gain)
        assertEquals(0.75, mix)
        assertTrue(enabled)
        assertEquals(Vector2f(0.2f, -0.4f), offset)
        assertEquals(Vector4f(0.1f, 0.2f, 0.3f, 0.4f), tint)
        assertEquals("storm", label)
        assertEquals(1.25, controls.getValue("gain").value)
        assertEquals(0.75, controls.getValue("mix").value)
        assertEquals(true, controls.getValue("enabled").checked)
        assertEquals(0.2, controls.getValue("offset").x!!, 1e-6)
        assertEquals(0.4, controls.getValue("tint").a!!, 1e-6)
        assertEquals("storm", controls.getValue("label").text)
        assertEquals(1, setterCalls, "ControlValueHandle.set mirrors UI and does not feed the callback back")

        @Suppress("UNCHECKED_CAST")
        val cached = box.properties["_controlGroupValues"] as Map<String, Map<String, Any?>>
        assertEquals(1.25, cached.values.first { it["label"] == "gain" }["value"], "a rerun restores the recalled value")
    }

    @Test
    fun displayOnlyControlUpdatesDoNotReplaceTheRememberedValue() {
        val box = Box("display-only-control-${System.nanoTime()}")
        box.output.displayProxy = { _, _ -> }
        var callbackCalls = 0
        lateinit var scrub: afield.ui.output.ControlValueHandle<Double>
        box.controlGroup("transport") {
            scrub = slider("Scrub", 0.0, 1.0, 0.01, 0.2) { callbackCalls++ }
        }
        fun visibleValue() = controllerControlsForBox(box.id).single { it.label == "Scrub" }.value
        fun rememberedValue(): Any? {
            @Suppress("UNCHECKED_CAST")
            val cached = box.properties["_controlGroupValues"] as Map<String, Map<String, Any?>>
            return cached.values.single { it["label"] == "Scrub" }["value"]
        }

        assertEquals(0.2, rememberedValue())
        assertTrue(scrub.show(0.75))
        assertEquals(0.75, visibleValue())
        assertEquals(0.2, rememberedValue())
        assertFalse(scrub.show(0.75))
        assertTrue(scrub.set(0.75), "remembering a displayed value must still update the cache")
        assertEquals(0.75, rememberedValue())
        assertEquals(0, callbackCalls)
    }

    @Test
    fun applyingAKeySkipsNamesWithNoTarget() {
        // What makes an older key file safe to apply to a scope that has been rearranged.
        val scope = KeyframeScope()
        val structure = Structure().also { it.bind("kept") { 0f } }
        scope.target("kept", structure)

        val key = scope.Key(mutableMapOf("kept" to 5.0f, "goneAway" to 7.0f))
        key() // must not throw

        assertEquals(5.0f, structure.bindings["kept"]?.invoke())
        assertNull(structure.bindings["goneAway"])
    }

    @Test
    fun findByNameFindsStructureTargetsOnly() {
        val scope = KeyframeScope()
        scope.target("gain", Structure())
        assertTrue(scope.findByName("gain") != null, "a structure target has a bind function")
        assertNull(scope.findByName("nope"), "an unregistered name has none")
    }

    // ==========================================================================================
    // Key algebra
    // ==========================================================================================

    @Test
    fun keyGetSetContainsPutAndRemoveBehaveAsDocumented() {
        val scope = KeyframeScope()
        val key = scope.Key(mutableMapOf("a" to 1))

        assertEquals(1, key["a"])
        assertTrue("a" in key)
        assertTrue("b" !in key)

        key["b"] = 2
        assertEquals(2, key["b"])

        assertTrue(key.put("c", 3) === key, "put is chainable and returns the same key")
        assertTrue(key.putAll("d" to 4, "e" to 5) === key)
        assertEquals(setOf("a", "b", "c", "d", "e"), key.values.keys)

        assertEquals(3, key.remove("c"))
        assertTrue("c" !in key)

        // A name mapped to null still counts as present.
        key["f"] = null
        assertTrue("f" in key)
        assertNull(key["f"])
    }

    @Test
    fun copyIsAShallowCopyOfTheMap() {
        val scope = KeyframeScope()
        val vector = Vector3f(1f, 2f, 3f)
        val original = scope.Key(mutableMapOf("pos" to vector, "gain" to 1.0))
        val duplicate = original.copy()

        duplicate["gain"] = 2.0
        assertEquals(1.0, original["gain"], "the maps are independent")

        // …but shallow: both go on referencing the same Vector3f.
        (duplicate["pos"] as Vector3f).set(9f, 9f, 9f)
        assertEquals(9f, (original["pos"] as Vector3f).x, "mutating a value in place is visible through both")
    }

    @Test
    fun assigningAStringOverACodeValueKeepsTheWrapper() {
        val scope = KeyframeScope()
        val key = scope.Key(
            mutableMapOf(
                "voice" to stackSLString("saw 110 *"),
                "block" to SourceBackedBlock<Any?>("box-1", "1 + 1")
            )
        )

        key["voice"] = "sin 220 *"
        val voice = key["voice"]
        assertTrue(voice is StackSLString, "a String over a StackSLString re-wraps rather than degrading")
        assertEquals("sin 220 *", voice.value)

        key["block"] = "2 + 2"
        val block = key["block"]
        assertTrue(block is SourceBackedBlock<*>, "a String over a source block re-wraps too")
        assertEquals("2 + 2", block.source)
        assertEquals("box-1", block.boxId, "…keeping the original box")

        // No other coercion happens: a Double over an Int really does change the type.
        key["n"] = 1
        key["n"] = 1.0
        assertTrue(key["n"] is Double)
    }

    @Test
    fun updateEditsInPlaceAndUpdateAndApplyAlsoWritesBack() {
        val scope = KeyframeScope()
        val structure = Structure().also { it.bind("gain") { 0f } }
        scope.target("gain", structure)
        val key = scope.capture()

        val same = key.update { this["gain"] = 1.0f }
        assertTrue(same === key, "update returns the same key, edited")
        assertEquals(0f, structure.bindings["gain"]?.invoke(), "update alone touches nothing live")

        key.updateAndApply { this["gain"] = 2.0f }
        assertEquals(2.0f, structure.bindings["gain"]?.invoke(), "updateAndApply writes back")
    }

    // ==========================================================================================
    // interpolate — numbers, vectors, code
    // ==========================================================================================

    @Test
    fun numbersLerpAtBothEndpointsAndTheMidpoint() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("gain" to 0.0))
        val b = scope.Key(mutableMapOf("gain" to 10.0))

        assertEquals(0.0, scope.interpolate(a, b, 0.0)["gain"] as Double, 1e-12)
        assertEquals(2.5, scope.interpolate(a, b, 0.25)["gain"] as Double, 1e-12)
        assertEquals(5.0, scope.interpolate(a, b, 0.5)["gain"] as Double, 1e-12)
        assertEquals(7.5, scope.interpolate(a, b, 0.75)["gain"] as Double, 1e-12)
        assertEquals(10.0, scope.interpolate(a, b, 1.0)["gain"] as Double, 1e-12)
    }

    @Test
    fun tIsNotClampedSoInterpolationExtrapolates() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("gain" to 0.0))
        val b = scope.Key(mutableMapOf("gain" to 10.0))

        assertEquals(-10.0, scope.interpolate(a, b, -1.0)["gain"] as Double, 1e-12)
        assertEquals(20.0, scope.interpolate(a, b, 2.0)["gain"] as Double, 1e-12)
    }

    @Test
    fun aNumericLaneKeepsItsOwnKind() {
        val scope = KeyframeScope()

        val floats = scope.interpolate(
            scope.Key(mutableMapOf("v" to 0.0f)),
            scope.Key(mutableMapOf("v" to 1.0f)),
            0.5
        )["v"]
        assertTrue(floats is Float, "Float + Float stays Float")
        assertEquals(0.5f, floats)

        // Two Int keyframes stay an Int, rounded, so an Int uniform still accepts the blend.
        val ints = scope.interpolate(
            scope.Key(mutableMapOf("v" to 0)),
            scope.Key(mutableMapOf("v" to 10)),
            0.5
        )["v"]
        assertTrue(ints is Int, "Int + Int stays Int")
        assertEquals(5, ints)

        // Mixed Float/Double is Double too.
        val mixed = scope.interpolate(
            scope.Key(mutableMapOf("v" to 0.0f)),
            scope.Key(mutableMapOf("v" to 1.0)),
            0.5
        )["v"]
        assertTrue(mixed is Double, "Float + Double becomes Double")
    }

    @Test
    fun vectorsLerpComponentwiseAtThreePoints() {
        val scope = KeyframeScope()
        val a = scope.Key(
            mutableMapOf(
                "v2" to Vector2f(0f, 0f),
                "v3" to Vector3f(0f, 0f, 0f),
                "v4" to Vector4f(0f, 0f, 0f, 0f)
            )
        )
        val b = scope.Key(
            mutableMapOf(
                "v2" to Vector2f(2f, 4f),
                "v3" to Vector3f(2f, 4f, 6f),
                "v4" to Vector4f(2f, 4f, 6f, 8f)
            )
        )

        for ((t, scale) in listOf(0.0 to 0f, 0.5 to 0.5f, 1.0 to 1f)) {
            val out = scope.interpolate(a, b, t)
            val v2 = out["v2"] as Vector2f
            val v3 = out["v3"] as Vector3f
            val v4 = out["v4"] as Vector4f
            assertEquals(2f * scale, v2.x, 1e-6f, "v2.x at t=$t")
            assertEquals(4f * scale, v2.y, 1e-6f, "v2.y at t=$t")
            assertEquals(6f * scale, v3.z, 1e-6f, "v3.z at t=$t")
            assertEquals(8f * scale, v4.w, 1e-6f, "v4.w at t=$t")
        }

        // The inputs are not mutated — interpolate returns a fresh key of fresh vectors.
        assertEquals(0f, (a["v3"] as Vector3f).x)
        assertEquals(2f, (b["v3"] as Vector3f).x)
    }

    @Test
    fun codeValuesStepOnceAtTOneAndNeverBlend() {
        val scope = KeyframeScope()
        val a = scope.Key(
            mutableMapOf(
                "voice" to stackSLString("saw 110 *"),
                "label" to "before",
                "block" to SourceBackedBlock<Any?>("box-1", "1")
            )
        )
        val b = scope.Key(
            mutableMapOf(
                "voice" to stackSLString("sin 220 *"),
                "label" to "after",
                "block" to SourceBackedBlock<Any?>("box-1", "2")
            )
        )

        // Everywhere below 1 it is still the left value — checked at several points, not just one.
        for (t in listOf(0.0, 0.25, 0.5, 0.75, 0.999)) {
            val out = scope.interpolate(a, b, t)
            assertEquals(a["voice"], out["voice"], "StackSLString still left at t=$t")
            assertEquals("before", out["label"], "String still left at t=$t")
            assertTrue(out["block"] === a["block"], "source block still left at t=$t")
        }
        for (t in listOf(1.0, 1.5)) {
            val out = scope.interpolate(a, b, t)
            assertEquals(b["voice"], out["voice"], "StackSLString stepped at t=$t")
            assertEquals("after", out["label"], "String stepped at t=$t")
            assertTrue(out["block"] === b["block"], "source block stepped at t=$t")
        }
    }

    @Test
    fun unblendableEntriesAreSimplyAbsentFromTheResult() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("onlyA" to 1.0, "nullA" to null, "both" to 1.0, "mixed" to 1.0))
        val b = scope.Key(mutableMapOf("onlyB" to 1.0, "nullA" to 1.0, "both" to 2.0, "mixed" to "text"))

        val out = scope.interpolate(a, b, 0.5)
        assertEquals(setOf("both"), out.values.keys, "only the one blendable pair survives")
        assertEquals(1.5, out["both"])
    }

    @Test
    fun remapRetimesOneKeyAndLeavesTheRestLinear() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("eased" to 0.0, "linear" to 0.0))
        val b = scope.Key(mutableMapOf("eased" to 1.0, "linear" to 1.0))
        scope.remap["eased"] = { t -> t * t * (3.0 - 2.0 * t) } // smoothstep

        // Endpoints agree, the middle does not — smoothstep(0)=0, (0.5)=0.5, (1)=1, (0.25)=0.15625.
        assertEquals(0.0, scope.interpolate(a, b, 0.0)["eased"] as Double, 1e-12)
        assertEquals(0.15625, scope.interpolate(a, b, 0.25)["eased"] as Double, 1e-12)
        assertEquals(0.5, scope.interpolate(a, b, 0.5)["eased"] as Double, 1e-12)
        assertEquals(0.84375, scope.interpolate(a, b, 0.75)["eased"] as Double, 1e-12)
        assertEquals(1.0, scope.interpolate(a, b, 1.0)["eased"] as Double, 1e-12)

        assertEquals(0.25, scope.interpolate(a, b, 0.25)["linear"] as Double, 1e-12)
        assertEquals(0.75, scope.interpolate(a, b, 0.75)["linear"] as Double, 1e-12)
    }

    @Test
    fun remapCanMakeACodeValueSwitchBeforeTheEnd() {
        // Reaching t >= 1 early is precisely how a code value is made to switch mid-transition.
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("voice" to stackSLString("a")))
        val b = scope.Key(mutableMapOf("voice" to stackSLString("b")))
        scope.remap["voice"] = { t -> t * 2.0 } // hits 1.0 at t = 0.5

        assertEquals(a["voice"], scope.interpolate(a, b, 0.49)["voice"])
        assertEquals(b["voice"], scope.interpolate(a, b, 0.50)["voice"])
    }

    // ==========================================================================================
    // Rotations — checked against independently derived oracles
    // ==========================================================================================

    /** The rotation angle between two unit quaternions, computed from the dot product alone. */
    private fun angleBetween(a: Quaternionf, b: Quaternionf): Double {
        val d = abs(a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w).toDouble()
        return 2.0 * acos(d.coerceIn(-1.0, 1.0))
    }

    @Test
    fun quaternionsSlerpAtConstantAngularRate() {
        val scope = KeyframeScope()
        // 20 degrees and 100 degrees about the same (non-axis-aligned) axis.
        val axis = Vector3f(1f, 2f, 3f)
        fun about(degrees: Double) =
            Quaternionf().setAngleAxis(Math.toRadians(degrees).toFloat(), axis.x, axis.y, axis.z)

        val qa = about(20.0)
        val qb = about(100.0)
        val a = scope.Key(mutableMapOf("q" to qa))
        val b = scope.Key(mutableMapOf("q" to qb))

        // Oracle 1: rotation about a shared axis is linear in the angle, so slerp(t) must equal the
        // quaternion built directly at the interpolated angle. Built with setAngleAxis, not slerp.
        for ((t, degrees) in listOf(0.0 to 20.0, 0.25 to 40.0, 0.5 to 60.0, 0.75 to 80.0, 1.0 to 100.0)) {
            val got = scope.interpolate(a, b, t)["q"] as Quaternionf
            val want = about(degrees)
            assertEquals(want.x, got.x, 1e-5f, "x at t=$t")
            assertEquals(want.y, got.y, 1e-5f, "y at t=$t")
            assertEquals(want.z, got.z, 1e-5f, "z at t=$t")
            assertEquals(want.w, got.w, 1e-5f, "w at t=$t")
        }

        // Oracle 2, independent of the axis trick: the angle from the start grows exactly linearly.
        val total = angleBetween(qa, qb)
        assertEquals(Math.toRadians(80.0), total, 1e-5, "the pair is 80 degrees apart")
        for (t in listOf(0.25, 0.5, 0.75)) {
            val got = scope.interpolate(a, b, t)["q"] as Quaternionf
            assertEquals(total * t, angleBetween(qa, got), 1e-5, "angular rate is constant at t=$t")
        }
    }

    @Test
    fun slerpKeepsTheQuaternionNormalised() {
        val scope = KeyframeScope()
        val qa = Quaternionf().setAngleAxis(0.2f, 1f, 0f, 0f)
        val qb = Quaternionf().setAngleAxis(2.7f, 0f, 1f, 0.3f)
        val a = scope.Key(mutableMapOf("q" to qa))
        val b = scope.Key(mutableMapOf("q" to qb))

        for (t in listOf(0.0, 0.2, 0.5, 0.8, 1.0)) {
            val q = scope.interpolate(a, b, t)["q"] as Quaternionf
            val n = sqrt((q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w).toDouble())
            assertEquals(1.0, n, 1e-5, "unit length at t=$t")
        }
    }

    @Test
    fun aDualQuaternionSclerpIsAScrewMotionNotAStraightLine() {
        // The claim the docs page's camera figure rests on: sclerp between two rigid transforms
        // sweeps a helical (screw) path, so its midpoint is NOT the midpoint of the straight line
        // between the two positions.
        val scope = KeyframeScope()
        val start = DualQuaternionf(Quaternionf(), Vector3f(6f, 0f, 0f))
        val end = DualQuaternionf(
            Quaternionf().setAngleAxis(Math.toRadians(90.0).toFloat(), 0f, 1f, 0f),
            Vector3f(0f, 0f, 6f)
        )
        val a = scope.Key(mutableMapOf("t" to start))
        val b = scope.Key(mutableMapOf("t" to end))

        // Endpoints are exact.
        val at0 = (scope.interpolate(a, b, 0.0)["t"] as DualQuaternionf).getTranslation()
        val at1 = (scope.interpolate(a, b, 1.0)["t"] as DualQuaternionf).getTranslation()
        assertEquals(6f, at0.x, 1e-4f)
        assertEquals(0f, at0.z, 1e-4f)
        assertEquals(0f, at1.x, 1e-4f)
        assertEquals(6f, at1.z, 1e-4f)

        // The midpoint bulges away from the chord. The straight-line midpoint is (3, 0, 3).
        val mid = (scope.interpolate(a, b, 0.5)["t"] as DualQuaternionf).getTranslation()
        val chordMidX = 3f
        val chordMidZ = 3f
        val deviation = sqrt(
            ((mid.x - chordMidX) * (mid.x - chordMidX) + (mid.z - chordMidZ) * (mid.z - chordMidZ)).toDouble()
        )
        assertTrue(
            deviation > 0.5,
            "the sclerp midpoint must leave the chord; deviation was $deviation at $mid"
        )

        // …and the rotation halves cleanly: 90 degrees at the end, 45 at the middle.
        val midRot = (scope.interpolate(a, b, 0.5)["t"] as DualQuaternionf).getRotation()
        assertEquals(Math.toRadians(45.0), angleBetween(Quaternionf(), midRot), 1e-4)
        val endRot = (scope.interpolate(a, b, 1.0)["t"] as DualQuaternionf).getRotation()
        assertEquals(Math.toRadians(90.0), angleBetween(Quaternionf(), endRot), 1e-4)
    }

    @Test
    fun aCameraPoseSclerpsItsTransformAndLerpsItsFocusDistance() {
        val scope = KeyframeScope()
        val a = scope.Key(
            mutableMapOf(
                "camera" to CameraPose.lookAt(Vector3f(8f, 2f, 0f), Vector3f(0f, 0f, 0f))
            )
        )
        val b = scope.Key(
            mutableMapOf(
                "camera" to CameraPose.lookAt(Vector3f(0f, 2f, 8f), Vector3f(0f, 0f, 0f))
            )
        )
        val fa = (a["camera"] as CameraPose).focusDistance
        val fb = (b["camera"] as CameraPose).focusDistance

        for (t in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            val pose = scope.interpolate(a, b, t)["camera"] as CameraPose
            assertEquals(
                (fa + (fb - fa) * t).toFloat(), pose.focusDistance, 1e-4f,
                "focus distance is a plain lerp at t=$t"
            )
        }

        // Endpoints reproduce the input positions.
        val p0 = (scope.interpolate(a, b, 0.0)["camera"] as CameraPose).position
        assertEquals(8f, p0.x, 1e-3f)
        assertEquals(0f, p0.z, 1e-3f)
        val p1 = (scope.interpolate(a, b, 1.0)["camera"] as CameraPose).position
        assertEquals(0f, p1.x, 1e-3f)
        assertEquals(8f, p1.z, 1e-3f)

        // These are the exact numbers `keyframer_examples.md` prints under its camera figure, so
        // they are asserted here rather than merely observed. Sampled at eleven points, not three.
        val radius = 8.246211f // |(8, 2, 0)|
        for (i in 0..10) {
            val t = i / 10.0
            val pose = scope.interpolate(a, b, t)["camera"] as CameraPose
            // The whole path lies on one circle: the distance to the subject never moves.
            assertEquals(radius, pose.position.length(), 1e-3f, "constant radius at t=$t")
            // …at a constant height, so the screw has zero pitch here — a pure rotation.
            assertEquals(2f, pose.position.y, 1e-3f, "constant height at t=$t")
            // …and the subject stays dead centre of frame for the entire move. This is the reason
            // to sclerp a camera rather than lerp its position. The page publishes the worst-case
            // aiming error as 0.000003 world units, so the bound here is tight enough to mean it.
            assertTrue(
                pose.target.length() < 1e-5f,
                "the camera still points at the origin at t=$t (target was ${pose.target})"
            )
        }

        // The sclerp midpoint is the circle's midpoint, 8/sqrt(2) on each of x and z.
        val mid = (scope.interpolate(a, b, 0.5)["camera"] as CameraPose).position
        assertEquals(5.65685f, mid.x, 1e-3f)
        assertEquals(5.65685f, mid.z, 1e-3f)

        // …whereas lerping the two positions cuts the corner and swings 27% closer to the subject.
        val lerpMid = Vector3f(8f, 2f, 0f).lerp(Vector3f(0f, 2f, 8f), 0.5f)
        assertEquals(6.0f, lerpMid.length(), 1e-4f, "the straight-line midpoint is 6.0 from the subject")
        assertEquals(
            0.2724, 1.0 - 6.0 / radius, 1e-4,
            "…which is 27.24% nearer than the sclerp path stays"
        )
    }

    // ==========================================================================================
    // KValue — the serial union
    // ==========================================================================================

    @Test
    fun everyNumericKindComesBackAsItsOwnType() {
        val samples: List<Any> = listOf(1.toByte(), 2.toShort(), 3, 4L, 5.0f, 6.0)
        val kinds = listOf(
            NumKind.BYTE, NumKind.SHORT, NumKind.INT, NumKind.LONG, NumKind.FLOAT, NumKind.DOUBLE
        )
        // Every one of the six NumKind values is covered — this is the universally-quantified claim.
        assertEquals(NumKind.entries.size, kinds.size, "all six NumKinds are exercised")

        samples.zip(kinds).forEach { (value, kind) ->
            val kv = KValue.fromAny(value)
            if (kind == NumKind.LONG) assertTrue(kv is KValue.LongValue, "a Long is stored exactly")
            else {
                assertTrue(kv is KValue.Num, "$value is a Num")
                assertEquals(kind, kv.kind)
            }
            val back = kv.toAny()
            assertEquals(value::class, back::class, "$value round-trips to its own type")
            assertEquals(value, back)
        }
    }

    @Test
    fun aLongBeyondTwoToTheFiftyThreeSurvivesTheRoundTrip() {
        val big = (1L shl 53) + 1L
        assertEquals(big, KValue.fromAny(big)!!.toAny(), "a Long is stored exactly, not as a Double")
    }

    @Test
    fun fromAnyReturnsNullForNullAndForAnythingOutsideTheUnion() {
        assertNull(KValue.fromAny(null))
        assertEquals(true, KValue.fromAny(true)!!.toAny(), "a Boolean is in the union")
        assertNull(KValue.fromAny(listOf(1, 2, 3)), "a list is not")
        assertNull(KValue.fromAny(mapOf("a" to 1)))
        assertNull(KValue.fromAny(Any()))

        // A Number outside the six primitive kinds falls back to DOUBLE.
        val big = KValue.fromAny(java.math.BigDecimal("1.5"))
        assertTrue(big is KValue.Num)
        assertEquals(NumKind.DOUBLE, big.kind)
        assertEquals(1.5, big.value)
    }

    @Test
    fun aDualQuaternionIsRenormalisedOnLoadButAPlainQuaternionIsNot() {
        // A drifted rigid transform is a broken transform, so it is repaired; a plain quaternion may
        // be standing in for something that is not a rotation, so it is left exactly as saved.
        val drifted = Quaternionf(0f, 0f, 0f, 2f)
        val quatBack = KValue.fromAny(drifted)!!.toAny() as Quaternionf
        assertEquals(2f, quatBack.w, 1e-6f, "a plain quaternion keeps its length")

        val driftedDual = DualQuaternionf(Quaternionf(0f, 0f, 0f, 2f), Quaternionf(0f, 0f, 0f, 0f))
        val dualBack = KValue.fromAny(driftedDual)!!.toAny() as DualQuaternionf
        assertEquals(1f, dualBack.real.w, 1e-6f, "a dual quaternion is renormalised")

        val driftedPose = CameraPose(driftedDual, 5f)
        val poseBack = KValue.fromAny(driftedPose)!!.toAny() as CameraPose
        assertEquals(1f, poseBack.transform.real.w, 1e-6f, "so is a camera pose's transform")
        assertEquals(5f, poseBack.focusDistance, 1e-6f, "…and its focus distance is untouched")
    }

    @Test
    fun stackSlSourceReloadsAsCodeAndAPlainStringAsText() {
        val code = KValue.fromAny(stackSLString("saw 110 *"))
        assertTrue(code is KValue.StackSL)
        assertTrue(code.toAny() is StackSLString, "StackSL reloads as a StackSLString, not a String")

        val text = KValue.fromAny("saw 110 *")
        assertTrue(text is KValue.Str)
        assertTrue(text.toAny() is String)
    }

    // ==========================================================================================
    // Persistence
    // ==========================================================================================

    @Test
    fun savingAndLoadingIsByteIdenticalOnASecondSave() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val key = scope.Key(
            mutableMapOf(
                "gain" to 0.5f,
                "count" to 7,
                "big" to 9L,
                "pos2" to Vector2f(1f, 2f),
                "pos3" to Vector3f(1f, 2f, 3f),
                "rgba" to Vector4f(0.1f, 0.2f, 0.3f, 1f),
                "spin" to Quaternionf().setAngleAxis(0.7f, 0f, 1f, 0f),
                "rigid" to DualQuaternionf(
                    Quaternionf().setAngleAxis(0.3f, 1f, 0f, 0f), Vector3f(1f, 2f, 3f)
                ),
                "camera" to CameraPose.lookAt(Vector3f(4f, 1f, 0f), Vector3f(0f, 0f, 0f)),
                "voice" to stackSLString("saw 110 *"),
                "label" to "a look",
                "block" to SourceBackedBlock<Any?>("box-7", "1 + 1")
            )
        )

        val first = dir.resolve("look.json")
        scope.saveKey(first, key)
        val firstText = first.readText()

        // serialize -> deserialize -> serialize must be byte-identical.
        val loaded = scope.loadKey(first)
        val second = dir.resolve("again.json")
        scope.saveKey(second, loaded)
        assertEquals(firstText, second.readText(), "a load/save round trip is byte-identical")

        // …and all twelve values survived.
        assertEquals(12, loaded.values.size, "every supported type made it back")
        assertEquals(0.5f, loaded["gain"])
        assertEquals(7, loaded["count"])
        assertEquals(9L, loaded["big"])
        assertTrue(loaded["voice"] is StackSLString)
        assertEquals("a look", loaded["label"])
        assertEquals("box-7", (loaded["block"] as SourceBackedBlock<*>).boxId)
    }

    @Test
    fun encodeKeyJsonIsTheSameTextSaveKeyWritesWithoutTheVersionHistory() {
        val dir = tempDir()
        val scope = KeyframeScope(schemaVersion = 3)
        val key = scope.Key(mutableMapOf("gain" to 0.25f, "label" to "a look", "aNull" to null))

        val saved = dir.resolve("saved.json")
        scope.saveKey(saved, key)

        val encoded = dir.resolve("encoded.json")
        encoded.writeText(scope.encodeKeyJson(key))

        assertEquals(saved.readText(), encoded.readText(), "the same bytes saveKey would have written")
        assertFalse(
            dir.resolve("encoded.json.versions").exists(),
            "encodeKeyJson leaves no version history — that is the whole reason it exists"
        )
        assertTrue(dir.resolve("saved.json.versions").exists(), "…while saveKey still always writes one")

        // And the text is a key, not just a string: it loads, and the unsupported null is gone.
        val loaded = scope.loadKey(encoded)
        assertEquals(setOf("gain", "label"), loaded.values.keys)
        assertEquals(0.25f, loaded["gain"])
    }

    @Test
    fun aSavedKeyKeepsBooleansAndLeavesOutNullsAndLists() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val key = scope.Key(
            mutableMapOf(
                "kept" to 1.0,
                "aNull" to null,
                "aBoolean" to true,
                "aList" to listOf(1, 2, 3)
            )
        )

        val path = dir.resolve("look.json")
        scope.saveKey(path, key)
        val loaded = scope.loadKey(path)

        assertEquals(setOf("kept", "aBoolean"), loaded.values.keys, "a Boolean is kept; the null and the list are not")
        assertEquals(true, loaded["aBoolean"])
        assertEquals(4, key.values.size, "the in-memory key is untouched")
    }

    @Test
    fun everySaveAppendsANumberedVersionAndLoadLatestFollowsIt() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")

        assertEquals(emptyList(), scope.keyVersions(path), "no history before the first save")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)), note = "first")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 2.0)), note = "second")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 3.0)))

        val versions = scope.keyVersions(path)
        assertEquals(3, versions.size)
        assertEquals(listOf(0, 1, 2), versions.map { it.index }, "numbered from 0, oldest first")
        assertEquals(listOf("first", "second", null), versions.map { it.note })
        assertEquals(listOf("000000.json", "000001.json", "000002.json"), versions.map { it.file })
        assertTrue(versions.all { it.timestamp.isNotBlank() })

        assertEquals(1.0, scope.loadKeyVersion(path, 0)["gain"])
        assertEquals(2.0, scope.loadKeyVersion(path, 1)["gain"])
        assertEquals(3.0, scope.loadKeyVersion(path, 2)["gain"])
        assertEquals(3.0, scope.loadKey(path)["gain"], "the main file is the most recent save")
        assertEquals(3.0, scope.loadLatestKey(path)["gain"])

        assertFailsWith<IllegalArgumentException> { scope.loadKeyVersion(path, 99) }
    }

    @Test
    fun loadLatestPrefersTheHistoryOverAHandEditedMainFile() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)))

        // Someone edits the main file behind the history's back.
        path.writeText("""{"schemaVersion":0,"values":{"gain":{"type":"num","kind":"DOUBLE","value":42.0}}}""")

        assertEquals(42.0, scope.loadKey(path)["gain"], "loadKey reads the file as it now stands")
        assertEquals(1.0, scope.loadLatestKey(path)["gain"], "loadLatestKey prefers what Field last wrote")
    }

    @Test
    fun loadLatestFallsBackToTheFileWhenThereIsNoHistory() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("hand-written.json")
        path.writeText("""{"schemaVersion":0,"values":{"gain":{"type":"num","kind":"DOUBLE","value":5.0}}}""")

        assertEquals(5.0, scope.loadLatestKey(path)["gain"])
    }

    // ==========================================================================================
    // The version history survives a broken manifest
    //
    // The numbered files are the history; the manifest is a cache of the notes and timestamps that
    // the file names cannot carry. These four tests are all the same claim from four directions:
    // whatever has happened to the manifest, a save is additive and never reuses an index.
    // ==========================================================================================

    @Test
    fun aCorruptManifestNeitherLosesHistoryNorReusesAVersionIndex() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        val versionsDir = dir.resolve("look.json.versions")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)), note = "first")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 2.0)), note = "second")

        // Truncated by a crash mid-write, hand-edited, disk-full, half-synced — all the same shape.
        versionsDir.resolve("manifest.json").writeText("{ not json at all")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 3.0)), note = "after corruption")

        // The two earlier snapshots are still on disk, still holding what they held.
        assertEquals(1.0, scope.loadKeyVersion(path, 0)["gain"], "version 0 was not overwritten")
        assertEquals(2.0, scope.loadKeyVersion(path, 1)["gain"], "version 1 was not overwritten")
        assertEquals(3.0, scope.loadKeyVersion(path, 2)["gain"], "the new save took the next index")

        val versions = scope.keyVersions(path)
        assertEquals(listOf(0, 1, 2), versions.map { it.index }, "numbering continued from the files")
        assertEquals(
            listOf("000000.json", "000001.json", "000002.json"),
            versionsDir.listDirectoryEntries("[0-9]*.json").map { it.name }.sorted(),
            "three version files, one per save"
        )
        assertEquals(3.0, scope.loadLatestKey(path)["gain"])
    }

    @Test
    fun aCorruptManifestIsRecoveredFromTheFilesAndQuarantinedRatherThanOverwritten() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        val versionsDir = dir.resolve("look.json.versions")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)), note = "first")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 2.0)), note = "second")

        val corrupt = "{ not json at all"
        versionsDir.resolve("manifest.json").writeText(corrupt)

        // Reading alone recovers the history from the files, without touching the directory.
        val recovered = scope.keyVersions(path)
        assertEquals(listOf(0, 1), recovered.map { it.index }, "both files are still history")
        assertTrue(
            recovered.all { it.note?.contains("recovered") == true },
            "a row rebuilt from disk says so, since its note is the thing that was lost: " +
                recovered.map { it.note }
        )
        assertTrue(recovered.all { it.timestamp.isNotBlank() }, "…and carries the file's own mtime")
        assertEquals(
            corrupt,
            versionsDir.resolve("manifest.json").readText(),
            "a read is a read: the bad manifest is still there for a person to look at"
        )

        // The save is what would have destroyed it, so the save moves it aside first.
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 3.0)), note = "after corruption")

        val quarantined = versionsDir.listDirectoryEntries("manifest.json.corrupt*")
        assertEquals(1, quarantined.size, "the unparseable manifest was kept, not overwritten")
        assertEquals(corrupt, quarantined.single().readText())

        // And the manifest that replaces it describes every file on disk.
        val versions = scope.keyVersions(path)
        assertEquals(listOf(0, 1, 2), versions.map { it.index })
        assertEquals("after corruption", versions[2].note, "the newest row keeps its real note")
    }

    @Test
    fun aVersionFileTheManifestNeverRecordedIsNotOverwritten() {
        // saveKeyVersion writes the numbered file before the manifest, so a crash in between leaves
        // a file on disk that no manifest row mentions. Numbering off the manifest alone would hand
        // that index straight back out.
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        val versionsDir = dir.resolve("look.json.versions")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)), note = "first")
        val orphan = versionsDir.resolve("000001.json")
        orphan.writeText("""{"schemaVersion":0,"values":{"gain":{"type":"num","kind":"DOUBLE","value":7.0}}}""")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 3.0)), note = "next")

        assertEquals(7.0, scope.loadKeyVersion(path, 1)["gain"], "the orphan file survived")
        assertEquals(3.0, scope.loadKeyVersion(path, 2)["gain"], "the save went past it")
        assertEquals(listOf(0, 1, 2), scope.keyVersions(path).map { it.index })
    }

    @Test
    fun aDeletedManifestStillLeavesTheFilesAsTheHistory() {
        // The same bug with a different trigger, and the easiest one to hit by hand: deleting the
        // manifest used to reset numbering to 0 and overwrite the oldest snapshot.
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        val versionsDir = dir.resolve("look.json.versions")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)), note = "first")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 2.0)), note = "second")
        versionsDir.resolve("manifest.json").deleteExisting()

        assertEquals(listOf(0, 1), scope.keyVersions(path).map { it.index }, "the files are the history")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 3.0)))

        assertEquals(1.0, scope.loadKeyVersion(path, 0)["gain"])
        assertEquals(2.0, scope.loadKeyVersion(path, 1)["gain"])
        assertEquals(3.0, scope.loadKeyVersion(path, 2)["gain"])
    }

    @Test
    fun theMarksOfAPre2026_08RenumberingAreNamed() {
        val scope = KeyframeScope()
        fun v(i: Int, t: String) = KeyVersionInfo(index = i, timestamp = t, note = null, file = "%06d.json".format(i))
        assertEquals(emptyList(), scope.keyVersionDamage(listOf(v(0, "2026-07-01T00:00:00Z"), v(1, "2026-07-02T00:00:00Z"))))
        val gap = scope.keyVersionDamage(listOf(v(0, "2026-07-01T00:00:00Z"), v(3, "2026-07-02T00:00:00Z")))
        assertEquals(listOf("versions 1, 2 are missing"), gap)
        // version 0 rewritten by the renumbering save, the old 1 left with its older timestamp
        val renumbered = scope.keyVersionDamage(listOf(v(0, "2026-07-09T00:00:00Z"), v(1, "2026-07-02T00:00:00Z")))
        assertTrue(renumbered.single().startsWith("version 1"), renumbered.toString())
    }

    @Test
    fun aManifestRowWhoseFileIsGoneIsStillListedRatherThanQuietlyDropped() {
        // The manifest is a cache of notes, but it is also the only record that a version ever
        // existed. Losing the file is a fact worth showing, not one to paper over — and the index
        // must still not be handed out again.
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        val versionsDir = dir.resolve("look.json.versions")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)), note = "first")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 2.0)), note = "second")
        versionsDir.resolve("000000.json").deleteExisting()

        val versions = scope.keyVersions(path)
        assertEquals(listOf(0, 1), versions.map { it.index }, "the lost version is still listed")
        assertEquals("first", versions[0].note, "with the note the manifest remembers")

        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 3.0)))
        assertEquals(listOf(0, 1, 2), scope.keyVersions(path).map { it.index })
        assertEquals(2.0, scope.loadKeyVersion(path, 1)["gain"], "and version 1 is untouched")
    }

    @Test
    fun missingKeyDefaultsFillInAbsentNamesAndAFilePresentNameAlwaysWins() {
        val dir = tempDir()
        val writer = KeyframeScope()
        val path = dir.resolve("old.json")
        writer.saveKey(path, writer.Key(mutableMapOf("gain" to 1.0)))

        val reader = KeyframeScope()
        reader.missingKey("gain", 99.0)      // present in the file — must lose
        reader.missingKey("newParam", 7.0)   // absent from the file — must be filled
        reader.missingKey("computed") { 8.0 }

        val loaded = reader.loadKey(path)
        assertEquals(1.0, loaded["gain"], "a name present in the file wins over a default")
        assertEquals(7.0, loaded["newParam"])
        assertEquals(8.0, loaded["computed"], "a lambda default is evaluated at load time")
    }

    @Test
    fun aSchemaSpecificDefaultBeatsAVersionAgnosticOneForAMatchingFile() {
        val dir = tempDir()
        // Write a file stamped schemaVersion = 2.
        val writer = KeyframeScope(schemaVersion = 2)
        val v2 = dir.resolve("v2.json")
        writer.saveKey(v2, writer.Key(mutableMapOf("gain" to 1.0)))
        // …and one stamped 0.
        val writer0 = KeyframeScope(schemaVersion = 0)
        val v0 = dir.resolve("v0.json")
        writer0.saveKey(v0, writer0.Key(mutableMapOf("gain" to 1.0)))

        val reader = KeyframeScope()
        reader.missingKey("mode", "generic")
        reader.missingKey(2, "mode", "for-schema-2")

        assertEquals("for-schema-2", reader.loadKey(v2)["mode"], "the matching schema default wins")
        assertEquals("generic", reader.loadKey(v0)["mode"], "a non-matching file gets the generic one")
    }

    @Test
    fun theSavedFileCarriesTheScopesSchemaVersionAndNothingRejectsAMismatch() {
        val dir = tempDir()
        val writer = KeyframeScope(schemaVersion = 3)
        val path = dir.resolve("look.json")
        writer.saveKey(path, writer.Key(mutableMapOf("gain" to 1.0)))
        assertTrue(path.readText().contains("\"schemaVersion\": 3"))

        // A scope on a different version loads it without complaint.
        assertEquals(1.0, KeyframeScope(schemaVersion = 9).loadKey(path)["gain"])
    }

    @Test
    fun keySaveIsChainableAndWritesTheSameFileAsSaveKey() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val key = scope.Key(mutableMapOf("gain" to 1.0))
        val path = dir.resolve("look.json")

        assertTrue(key.save(path, "via Key.save") === key, "Key.save is chainable")
        assertEquals(listOf("via Key.save"), scope.keyVersions(path).map { it.note })
        assertEquals(1.0, scope.loadKey(path)["gain"])
    }

    // ==========================================================================================
    // diff
    // ==========================================================================================

    @Test
    fun diffReportsOnlyWhatMovedAndInTheDocumentedDirection() {
        val scope = KeyframeScope()
        val left = scope.Key(mutableMapOf("same" to 1.0, "changed" to 1.0, "removed" to 1.0))
        val right = scope.Key(mutableMapOf("same" to 1.0, "changed" to 2.0, "added" to 1.0))

        val diff = left.diff(right, "before", "after")
        assertEquals(3, diff.entries.size, "the unchanged name is absent entirely")
        assertEquals(listOf("added", "changed", "removed"), diff.entries.map { it.name }, "sorted by name")

        val byName = diff.entries.associateBy { it.name }
        // ADDED means the RIGHT key has it and the left does not.
        assertEquals(KeyDiffKind.ADDED, byName["added"]!!.kind)
        assertNull(byName["added"]!!.left)
        assertEquals(1.0, byName["added"]!!.right)

        assertEquals(KeyDiffKind.REMOVED, byName["removed"]!!.kind)
        assertEquals(1.0, byName["removed"]!!.left)
        assertNull(byName["removed"]!!.right)

        assertEquals(KeyDiffKind.CHANGED, byName["changed"]!!.kind)
        assertEquals(1.0, byName["changed"]!!.left)
        assertEquals(2.0, byName["changed"]!!.right)

        // There is no "same" kind at all.
        assertEquals(3, KeyDiffKind.entries.size)
    }

    @Test
    fun anEmptyDiffSaysSo() {
        val scope = KeyframeScope()
        val key = scope.Key(mutableMapOf("gain" to 1.0))
        val diff = key.diff(key.copy())
        assertTrue(diff.entries.isEmpty())
        assertEquals("No key differences.", diff.toString())
        assertTrue(diff.toHTML().contains("No key differences."))
    }

    @Test
    fun diffComparesVectorsAndPosesComponentwiseWithNoTolerance() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("v" to Vector3f(1f, 2f, 3f)))
        val b = scope.Key(mutableMapOf("v" to Vector3f(1f, 2f, 3f)))
        assertTrue(a.diff(b).entries.isEmpty(), "equal components compare equal even as distinct objects")

        val c = scope.Key(mutableMapOf("v" to Vector3f(1f, 2f, 3.0000001f)))
        // Float rounds 3.0000001f back to 3f, so pick a difference a Float can actually hold.
        val d = scope.Key(mutableMapOf("v" to Vector3f(1f, 2f, 3.00001f)))
        assertTrue(c.diff(d).entries.isNotEmpty(), "no float tolerance: a tiny difference still shows")

        // A source block compares on box AND source, not by identity.
        val e = scope.Key(mutableMapOf("b" to SourceBackedBlock<Any?>("box-1", "1")))
        val f = scope.Key(mutableMapOf("b" to SourceBackedBlock<Any?>("box-1", "1")))
        assertTrue(e.diff(f).entries.isEmpty(), "same box and same source are equal")
        val g = scope.Key(mutableMapOf("b" to SourceBackedBlock<Any?>("box-2", "1")))
        assertEquals(1, e.diff(g).entries.size, "a different box is a change")
    }

    @Test
    fun diffTextUsesPlusMinusTilde() {
        val scope = KeyframeScope()
        val left = scope.Key(mutableMapOf("changed" to 1.0, "removed" to 1.0))
        val right = scope.Key(mutableMapOf("changed" to 2.0, "added" to 1.0))
        val text = left.diffText(right)
        val lines = text.lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("+ added"), "added is '+': $text")
        assertTrue(lines[1].startsWith("~ changed"), "changed is '~': $text")
        assertTrue(lines[2].startsWith("- removed"), "removed is '-': $text")
    }

    @Test
    fun diffHtmlCountsItsChanges() {
        val scope = KeyframeScope()
        val left = scope.Key(mutableMapOf("a" to 1.0, "b" to 1.0))
        val right = scope.Key(mutableMapOf("a" to 2.0, "b" to 3.0))
        assertTrue(left.diffHtml(right).contains("Key diff(2 changes)"))
    }

    @Test
    fun aKeyRendersAsATableCountingItsValues() {
        val scope = KeyframeScope()
        val key = scope.Key(mutableMapOf("a" to 1.0, "b" to 2.0, "c" to 3.0))
        val html = key.toHTML()
        assertTrue(html.contains("Key(3 values)"))
        assertEquals(html, key.h, "the `h` extension is the same HTML")
        // Names are escaped.
        val nasty = scope.Key(mutableMapOf("<script>" to 1.0))
        assertTrue(nasty.toHTML().contains("&lt;script&gt;"))
        assertTrue(!nasty.toHTML().contains("<script>"))
    }

    // ==========================================================================================
    // updateCode — a captured look becomes pasteable source
    // ==========================================================================================

    @Test
    fun updateCodeEmitsSortedAssignmentsInTheRequestedForm() {
        val scope = KeyframeScope()
        val key = scope.Key(mutableMapOf("zebra" to 1, "alpha" to 2))

        val applying = key.updateCode()
        assertTrue(applying.startsWith("key.updateAndApply {"), applying)
        assertTrue(applying.trimEnd().endsWith("}"))
        assertTrue(
            applying.indexOf("\"alpha\"") < applying.indexOf("\"zebra\""),
            "assignments are sorted by name: $applying"
        )

        assertTrue(key.updateCode("look", apply = false).startsWith("look.update {"))
    }

    @Test
    fun updateCodeKeepsEveryNumericTypeThroughAPasteRoundTrip() {
        val scope = KeyframeScope()
        val key = scope.Key(
            mutableMapOf(
                "b" to 1.toByte(),
                "s" to 2.toShort(),
                "i" to 3,
                "l" to 4L,
                "f" to 5.5f,
                "d" to 6.5
            )
        )
        val code = key.updateCode()
        // The `f` suffix is the load-bearing part: without it a captured Float pastes back a Double.
        assertTrue(code.contains("= 5.5f"), "Float keeps its suffix: $code")
        assertTrue(code.contains("= 4L"), "Long keeps its suffix: $code")
        assertTrue(code.contains("= 1.toByte()"), code)
        assertTrue(code.contains("= 2.toShort()"), code)
        assertTrue(code.contains("= 3\n") || code.contains("= 3"), code)
        assertTrue(code.contains("= 6.5\n"), "Double has no suffix: $code")
    }

    @Test
    fun updateCodeEmitsTheNonFiniteFloatsByName() {
        val scope = KeyframeScope()
        val code = scope.Key(
            mutableMapOf(
                "a" to Float.NaN,
                "b" to Float.POSITIVE_INFINITY,
                "c" to Float.NEGATIVE_INFINITY,
                "d" to Double.NaN,
                "e" to Double.POSITIVE_INFINITY,
                "f" to Double.NEGATIVE_INFINITY
            )
        ).updateCode()
        listOf(
            "Float.NaN", "Float.POSITIVE_INFINITY", "Float.NEGATIVE_INFINITY",
            "Double.NaN", "Double.POSITIVE_INFINITY", "Double.NEGATIVE_INFINITY"
        ).forEach { assertTrue(code.contains(it), "$it missing from: $code") }
    }

    @Test
    fun updateCodeEmitsVectorsQuaternionsAndPosesAsConstructorCalls() {
        val scope = KeyframeScope()
        val code = scope.Key(
            mutableMapOf(
                "v2" to Vector2f(1f, 2f),
                "v3" to Vector3f(1f, 2f, 3f),
                "v4" to Vector4f(1f, 2f, 3f, 4f),
                "q" to object : Quaternionf(0f, 0f, 0f, 1f) {},
                "pose" to CameraPose(DualQuaternionf(), 5f)
            )
        ).updateCode()

        assertTrue(code.contains("vec(1.0f, 2.0f)"), code)
        assertTrue(code.contains("vec(1.0f, 2.0f, 3.0f)"), code)
        assertTrue(code.contains("vec(1.0f, 2.0f, 3.0f, 4.0f)"), code)
        val quaternion = requireNotNull(Quaternionf::class.qualifiedName)
        val dualQuaternion = requireNotNull(DualQuaternionf::class.qualifiedName)
        val cameraPose = requireNotNull(CameraPose::class.qualifiedName)
        assertTrue(code.contains("this[\"q\"] = $quaternion(0.0f, 0.0f, 0.0f, 1.0f)"), code)
        assertTrue(code.contains("$cameraPose($dualQuaternion($quaternion(0.0f, 0.0f, 0.0f, 1.0f), $quaternion(0.0f, 0.0f, 0.0f, 0.0f)), 5.0f)"), code)
    }

    @Test
    fun anUnsupportedValueBecomesNullBehindABlockComment() {
        val scope = KeyframeScope()
        val code = scope.Key(mutableMapOf("weird" to listOf(1, 2, 3))).updateCode()
        assertTrue(code.contains("/* unsupported"), code)
        assertTrue(code.contains("*/ null"), "the code still compiles, quietly nulling the value: $code")
    }

    @Test
    fun updateCodeEscapesAStringLiteralIncludingItsDollars() {
        val scope = KeyframeScope()
        val code = scope.Key(
            mutableMapOf(
                "s" to "a \"quote\", a \\ backslash, a \$dollar and a\nnewline",
                "voice" to stackSLString("gain \$x *")
            )
        ).updateCode()

        assertTrue(code.contains("\\\""), "quotes escaped: $code")
        assertTrue(code.contains("\\\\"), "backslash escaped: $code")
        assertTrue(code.contains("\\n"), "newline escaped: $code")
        assertTrue(code.contains("\\$"), "dollar escaped: $code")
        assertTrue(code.contains("stackSLString("), "StackSL keeps its wrapper: $code")
        // No un-escaped dollar survives anywhere in the emitted source.
        assertTrue(
            Regex("""(?<!\\)\$""").findAll(code).none(),
            "no bare dollar remains: $code"
        )
    }

    @Test
    fun updateCodeEscapesDollarInASourceBlock() {
        // Regression. kotlinRawStringLiteral guarded a raw-string literal against `"""` and a
        // trailing quote, but not against `$` — and a Kotlin raw string still interpolates `$`. So a
        // source block whose source mentioned `$name` or `${...}` emitted code that either failed to
        // compile or silently interpolated something else.
        //
        // NOTE the shape of the sample: it must contain a `$` and must NOT end with a quote. The
        // first version of this test ended with `"` and so tripped the pre-existing trailing-quote
        // guard, taking the escaped path and passing green without ever reaching the defect.
        val scope = KeyframeScope()
        val source = "val total = 2\nprintln(\"sum: \$total\")"
        assertTrue(!source.endsWith("\"") && !source.contains("\"\"\""), "the sample takes the raw-string path")

        val code = scope.Key(
            mutableMapOf("block" to SourceBackedBlock<Any?>("box-1", source))
        ).updateCode()

        assertTrue(
            Regex("""(?<!\\)\$""").findAll(code).none(),
            "a source block's dollars must not reach the emitted source unescaped: $code"
        )
    }

    @Test
    fun aPlainSourceBlockStillEmitsAsARawString() {
        // The raw form is nicer to read, so it must survive for the ordinary case.
        val scope = KeyframeScope()
        val code = scope.Key(
            mutableMapOf("block" to SourceBackedBlock<Any?>("box-1", "val n = 2\nn * 3"))
        ).updateCode()
        assertTrue(code.contains("\"\"\""), "no dollars, so still a raw string: $code")
    }

    @Test
    fun aSourceBlockContainingTripleQuotesFallsBackToAnEscapedLiteral() {
        val scope = KeyframeScope()
        val code = scope.Key(
            mutableMapOf("block" to SourceBackedBlock<Any?>("box-1", "\"\"\"nested\"\"\""))
        ).updateCode()
        assertTrue(code.contains("\\\""), "escaped rather than raw: $code")
    }

    // ==========================================================================================
    // Second pass — gaps the coverage ledger turned up, hostile inputs, and published numbers
    //
    // [KeyframerCoverageTest] enumerates this file's public surface by reflection and requires every
    // declaration to be classified. Writing that ledger exposed four entries this suite *claimed* to
    // reach and did not — `applyKey`, the schema-qualified `missingKey` lambda overload,
    // `StackSLString.toString`, and the individual components of `DualQuat`/`CameraPoseValue`. The
    // first tests below close them, so the ledger states the truth rather than an intention.
    // ==========================================================================================

    @Test
    fun applyKeyIsInvokeInChainableForm() {
        val scope = KeyframeScope()
        val structure = Structure().also { it.bind("gain") { 0f } }
        scope.target("gain", structure)

        val key = scope.Key(mutableMapOf("gain" to 4.0f))
        assertTrue(key.applyKey() === key, "applyKey returns the same key")
        assertEquals(4.0f, structure.bindings["gain"]?.invoke(), "…having written it back")
    }

    @Test
    fun aSchemaSpecificDefaultAlsoTakesALambda() {
        val dir = tempDir()
        val writer = KeyframeScope(schemaVersion = 2)
        val path = dir.resolve("v2.json")
        writer.saveKey(path, writer.Key(mutableMapOf("gain" to 1.0)))

        val reader = KeyframeScope()
        var calls = 0
        reader.missingKey(2, "lazy") { calls++; "made at load time" }

        assertEquals("made at load time", reader.loadKey(path)["lazy"])
        assertEquals(1, calls, "the lambda is evaluated once for a load that needs it")
    }

    @Test
    fun aDefaultLambdaIsNotEvaluatedWhenTheFileAlreadyHasTheName() {
        // The KDoc used to say only "evaluated once per load", which overstates it: a default whose
        // name is already present in the file is never called at all.
        val dir = tempDir()
        val writer = KeyframeScope()
        val path = dir.resolve("look.json")
        writer.saveKey(path, writer.Key(mutableMapOf("gain" to 1.0)))

        val reader = KeyframeScope()
        var calls = 0
        reader.missingKey("gain") { calls++; 99.0 }

        assertEquals(1.0, reader.loadKey(path)["gain"], "the file's value wins")
        assertEquals(0, calls, "…and the default lambda is never evaluated")
    }

    @Test
    fun aStackSlStringPrintsAsItsSourceUnchanged() {
        val source = "sin 220 * fold"
        assertEquals(source, StackSLString(source).toString())
        assertEquals(source, stackSLString(source).toString())
        assertEquals(StackSLString(source), stackSLString(source), "equality is on the source text")
    }

    @Test
    fun everyComponentOfADualQuatAndACameraPoseSurvivesFromAnyDistinctly() {
        // Distinct values per component, so a transposition is detectable — the byte-identical
        // round-trip test would happily agree with itself about a consistently swapped field.
        val dq = DualQuaternionf(Quaternionf(1f, 2f, 3f, 4f), Quaternionf(5f, 6f, 7f, 8f))
        val kd = KValue.fromAny(dq) as KValue.DualQuat
        assertEquals(1f, kd.realX); assertEquals(2f, kd.realY)
        assertEquals(3f, kd.realZ); assertEquals(4f, kd.realW)
        assertEquals(5f, kd.dualX); assertEquals(6f, kd.dualY)
        assertEquals(7f, kd.dualZ); assertEquals(8f, kd.dualW)

        val kp = KValue.fromAny(CameraPose(dq, 9f)) as KValue.CameraPoseValue
        assertEquals(1f, kp.realX); assertEquals(2f, kp.realY)
        assertEquals(3f, kp.realZ); assertEquals(4f, kp.realW)
        assertEquals(5f, kp.dualX); assertEquals(6f, kp.dualY)
        assertEquals(7f, kp.dualZ); assertEquals(8f, kp.dualW)
        assertEquals(9f, kp.focusDistance)

        val v4 = KValue.fromAny(Vector4f(1f, 2f, 3f, 4f)) as KValue.Vec4
        assertEquals(1f, v4.x); assertEquals(2f, v4.y); assertEquals(3f, v4.z); assertEquals(4f, v4.w)

        val q = KValue.fromAny(Quaternionf(1f, 2f, 3f, 4f)) as KValue.Quat
        assertEquals(1f, q.x); assertEquals(2f, q.y); assertEquals(3f, q.z); assertEquals(4f, q.w)
    }

    @Test
    fun diffTreatsNaNAndSignedZeroOppositelyForANumberAndForAVectorComponent() {
        // A characterization test, not a wish. `keyValuesEqual` compares a boxed number with `==`,
        // which for an `Any?` receiver dispatches to java.lang.Double.equals — a *bit* comparison,
        // so NaN equals NaN and -0.0 does not equal 0.0. Vector components are compared with
        // primitive `Float ==`, which is IEEE — so NaN does NOT equal NaN and -0.0 DOES equal 0.0.
        // The two rules are exact opposites on both values, and nothing in the KDoc mentions it.
        val scope = KeyframeScope()
        fun changes(a: Any?, b: Any?) =
            scope.Key(mutableMapOf("v" to a)).diff(scope.Key(mutableMapOf("v" to b))).entries.size

        assertEquals(0, changes(Double.NaN, Double.NaN), "a boxed NaN compares EQUAL to itself")
        assertEquals(
            1, changes(Vector3f(Float.NaN, 0f, 0f), Vector3f(Float.NaN, 0f, 0f)),
            "…but a NaN vector component compares UNEQUAL, so a diff reports a phantom change"
        )

        assertEquals(1, changes(-0.0, 0.0), "a boxed -0.0 compares UNEQUAL to 0.0")
        assertEquals(
            0, changes(Vector3f(-0.0f, 0f, 0f), Vector3f(0.0f, 0f, 0f)),
            "…but a -0.0 vector component compares EQUAL, so a diff hides a sign flip"
        )

        assertEquals(0, changes(Float.NaN, Float.NaN), "a boxed Float NaN also compares equal")
    }

    @Test
    fun keysNamedAfterTheJsonDiscriminatorAndItsSiblingsStillRoundTrip() {
        // `type` is the class discriminator and `values`/`schemaVersion` are KeyDTO's own fields, so
        // a key using them as names is the obvious way to break the serializer. It does not.
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        scope.saveKey(path, scope.Key(mutableMapOf("type" to 1.0, "values" to 2.0, "schemaVersion" to 3.0)))

        val back = scope.loadKey(path)
        assertEquals(3, back.values.size)
        assertEquals(1.0, back["type"])
        assertEquals(2.0, back["values"])
        assertEquals(3.0, back["schemaVersion"])
    }

    @Test
    fun aNoteWithQuotesAndNewlinesSurvivesTheManifest() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        val note = "a \"quoted\", back\\slashed\nnote"
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 1.0)), note = note)

        assertEquals(listOf(note), scope.keyVersions(path).map { it.note })
    }

    @Test
    fun anEmptyKeyRoundTripsAsAnEmptyValueMap() {
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("empty.json")
        scope.saveKey(path, scope.Key(mutableMapOf()))

        assertTrue(path.readText().contains("\"values\": {}"), path.readText())
        assertEquals(0, scope.loadKey(path).values.size)
        assertEquals(1, scope.keyVersions(path).size, "an empty key still makes a version")
    }

    @Test
    fun interpolatingAtNaNGivesNaNNumbersAndLeavesCodeOnTheLeft() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("n" to 0.0, "code" to stackSLString("a")))
        val b = scope.Key(mutableMapOf("n" to 10.0, "code" to stackSLString("b")))

        val out = scope.interpolate(a, b, Double.NaN)
        assertTrue((out["n"] as Double).isNaN(), "the number goes NaN rather than being skipped")
        // `NaN >= 1.0` is false, so a code value stays on the left rather than stepping.
        assertEquals(a["code"], out["code"])
    }

    @Test
    fun aKeyNameEndingInAtDrivesTheEmptyPropertyName() {
        // substringAfterLast('@') of "foo@" is "", so the target is the structure's "" member. Odd,
        // but consistent, and worth pinning so it cannot drift unnoticed.
        val scope = KeyframeScope()
        val structure = Structure()
        structure.bind("") { 7.0f }
        scope.target("foo@", structure)

        assertEquals(7.0f, scope.capture()["foo@"])
    }

    @Test
    fun theFloatOnDiskNarrowsBackToExactlyTheFloatThatWasSaved() {
        // public/docs/keyframer_examples.md prints this exact pair from a real capture: 0.20f is
        // written as the Double 0.20000000298023224, and NumKind.FLOAT narrows it back losslessly.
        val dir = tempDir()
        val scope = KeyframeScope()
        val path = dir.resolve("look.json")
        scope.saveKey(path, scope.Key(mutableMapOf("gain" to 0.20f)))

        val text = path.readText()
        assertTrue(text.contains("0.20000000298023224"), "the published on-disk value: $text")
        assertTrue(text.contains("\"kind\": \"FLOAT\""), text)

        val back = scope.loadKey(path)["gain"]
        assertTrue(back is Float)
        assertEquals(0.20f, back, "narrowed back to exactly the Float that was saved")
    }

    @Test
    fun aNumberOutsideTheSixKindsLosesItsTypeOnTheRoundTrip() {
        // The page briefly claimed a Long past 2^53 was "the one case" where the Double wire format
        // loses information. It is not: any Number outside the six NumKinds is stored as DOUBLE and
        // comes back a Double, so the type is gone even where the value survives.
        val big = java.math.BigDecimal("1.5")
        val back = KValue.fromAny(big)!!.toAny()
        assertEquals(1.5, back, "the value survives")
        assertTrue(back is Double, "but it is a Double now, not a BigDecimal")
        assertNotEquals<Any>(big::class, back::class)

        // A BigInteger past the Double mantissa loses the value as well.
        val huge = java.math.BigInteger.valueOf((1L shl 53) + 1L)
        val hugeBack = KValue.fromAny(huge)!!.toAny() as Double
        assertNotEquals(huge.toString(), hugeBack.toLong().toString())
    }
}

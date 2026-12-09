# Field Document: field_ui_browser_texture

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer — Field UI texture

<!-- field-box id="field_ui_texture_renderer" index="0" -->

```edn [field-box id="field_ui_texture_renderer" role="properties"]
{"id" "field_ui_texture_renderer" "index" 0 "name" "renderer — Field UI texture" "parents" ["root"] "children" ["field_ui_texture_panel"] "properties" {"children" #{#afield/box "field_ui_texture_panel"} "parents" #{#afield/box "root"} "name" "renderer — Field UI texture" "_tombstone" false "frame" #afield/rect [140.0 180.0 350.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "field_ui_texture_renderer_code_.kt" "lines" 15 "characters" 293 "sha256" "95a7fcd446443698e199da68d238487f1c74890c923133c559d17cc96f956b8c"}]}
```

```kotlin [field-property box="field_ui_texture_renderer" name="code" path="field_ui_texture_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field UI on a texture")
    Renderer(window)
}

println("Field UI texture renderer ready")
start(renderer::run)
```

## 2. Field's UI — live Chromium texture

<!-- field-box id="field_ui_texture_panel" index="1" -->

```edn [field-box id="field_ui_texture_panel" role="properties"]
{"id" "field_ui_texture_panel" "index" 1 "name" "Field's UI — live Chromium texture" "parents" ["root" "field_ui_texture_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "field_ui_texture_renderer"} "name" "Field's UI — live Chromium texture" "_tombstone" false "frame" #afield/rect [560.0 180.0 430.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "field_ui_texture_panel_code_.kt" "lines" 142 "characters" 5061 "sha256" "76de077c35a1319b74a3871e4cab942bc4fad1feb004b337729b019312b43fef"} {"name" "vertex" "language" "glsl" "path" "field_ui_texture_panel_vertex_.glsl" "lines" 9 "characters" 180 "sha256" "ba17dfa14020b0511f5632daad6bb904ff815014cb1504734d7c12283faa537d"} {"name" "fragment" "language" "glsl" "path" "field_ui_texture_panel_fragment_.glsl" "lines" 8 "characters" 228 "sha256" "4a06f58cb3aac101a544fdcd7c0e0a26970362071d68fc232f1874f49598d604"}]}
```

```kotlin [field-property box="field_ui_texture_panel" name="code" path="field_ui_texture_panel_code_.kt"]
import afield.media.browser.FieldUiBrowserTexture
import afield.media.browser.PuppetBrowser
import afield.media.browser.PuppetBrowserUvInput
import afield.media.browser.PuppetBrowserWindowInput
import java.util.concurrent.CompletableFuture
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

prop<afield.media.browser.PuppetBrowser>(browserControl)
val browser = FieldUiBrowserTexture(
    renderer = renderer,
    url = FieldUiBrowserTexture.fieldDocumentUrl(thisBox),
    width = 1280,
    height = 720,
    readyBoxUid = thisBox.id,
    // Linux: Chromium's shared-texture export never fills the buffer (electron#53271).
    cpuBitmapFallback = FieldUiBrowserTexture.cpuBitmapFallbackRequired,
)
browserControl = browser
val interaction = PuppetBrowserWindowInput(browser, renderer.window)
val scriptedInput = PuppetBrowserUvInput(browser)
val removeReadyBridge =
    browser.onPageRequest("field-ready") { payload ->
        println("Field UI page called Field: $payload")
        CompletableFuture.completedFuture<JsonElement>(
            buildJsonObject {
                put("accepted", true)
                put("echo", payload)
            },
        )
    }
renderer.renderList.preTargets["field-ui-browser-upload"] =
    afield.graphics.vulkan.Target { command, _ -> browser.prepareSampledImagesFor(command) }

val material = moduleHere {
    textures("fieldUi" to browser)
}
val panel = Mesh()
material += "field-ui-panel" to panel
renderer += "field-ui-browser-texture" to material

panel.set(4, 2) {
    pos.add(
        -0.96,
        -0.96,
        0.0,
        0.96,
        -0.96,
        0.0,
        0.96,
        0.96,
        0.0,
        -0.96,
        0.96,
        0.0,
    )
    tc.add(0, 0, 1, 0, 1, 1, 0, 1)
    tri.add(0, 1, 2, 0, 2, 3)
}

var announced = false
loop {
    if (!announced && browser.pageReady) {
        announced = true
        println("Field UI browser texture is live: ${browser.presentedFrame}")
        browser
            .evaluate(
                """
            new Promise((resolve, reject) => {
                const deadline = Date.now() + 10000
                const prepare = () => {
                    if (typeof window.fieldBackdoorPrepareWindowScreenshot !== "function") {
                        if (Date.now() < deadline) return setTimeout(prepare, 100)
                        return reject(new Error("Field screenshot preparation API did not appear"))
                    }
                    const result = JSON.parse(window.fieldBackdoorPrepareWindowScreenshot({
                        uid: "field_ui_texture_panel",
                        property: "code",
                        showEditor: true,
                        panIntoView: true,
                        openOutputs: false,
                        padding: 18
                    }))
                    if (result.success) resolve(result)
                    else if (Date.now() < deadline) setTimeout(prepare, 100)
                    else reject(new Error(result.message || "could not open the selected box editor"))
                }
                prepare()
            })
        """,
            )
            .thenCompose {
                browser.evaluate(
                    """
            (() => {
                const probe = document.createElement("input")
                probe.id = "field-puppet-input-probe"
                probe.style.cssText = "position:fixed;left:8px;top:8px;width:280px;height:40px;z-index:2147483647;opacity:.01"
                document.body.appendChild(probe)
                return true
            })()
            """,
                )
            }
            .thenCompose {
                scriptedInput.move(40.0 / scriptedInput.cssWidth, 28.0 / scriptedInput.cssHeight)
                scriptedInput.down()
                scriptedInput.up()
                browser.insertText("always available in VR")
                browser.flushInput()
            }
            .thenCompose {
                browser.evaluate(
                    """
                (() => {
                    const probe = document.getElementById("field-puppet-input-probe")
                    const input = probe.value
                    probe.remove()
                    return window.fieldPuppet.request("field-ready", {
                        title: document.title,
                        location: location.href,
                        input
                    })
                })()
            """,
                )
            }
            .whenComplete { result, error ->
                if (error == null) println("Puppet page/Field/JavaScript round trip: ${result.value}")
                else error.printStackTrace()
            }
    }
    frame()
}
    .end {
        renderer.renderList.modules.remove("field-ui-browser-texture")
        renderer.renderList.preTargets.remove("field-ui-browser-upload")
        removeReadyBridge()
        interaction.close()
        browser.close()
    }
```

```glsl [field-property box="field_ui_texture_panel" name="vertex" path="field_ui_texture_panel_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec2 tc;
layout(location = 1) out vec2 ftc;

void main() {
    gl_Position = vec4(pos, 1.0);
    ftc = tc;
}
```

```glsl [field-property box="field_ui_texture_panel" name="fragment" path="field_ui_texture_panel_fragment_.glsl"]
#version 450
layout(location = 0) out vec4 color;
layout(location = 1) in vec2 ftc;
layout(set = 0, binding = 0) uniform sampler2D fieldUi;

void main() {
    color = vec4(texture(fieldUi, vec2(ftc.x, 1.0 - ftc.y)).rgb, 1.0);
}
```


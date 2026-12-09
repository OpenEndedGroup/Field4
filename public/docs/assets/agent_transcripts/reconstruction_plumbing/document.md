# Field Document: reconstruction_plumbing

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="agent_graphics_context" index="0" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 0 "name" "renderer" "parents" ["root"] "children" ["reconstruction_plumbing"] "properties" {"children" #{#afield/box "reconstruction_plumbing"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 16 "characters" 300 "sha256" "ed9c90e9909e15814bcf04d30e27c778e23b8bdb27e200771a092e766fb4a29b"}]}
```

```kotlin [field-property box="agent_graphics_context" name="code" path="agent_graphics_context_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableVR = false
Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field")
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
```

## 2. reconstruction plumbing

<!-- field-box id="reconstruction_plumbing" index="1" -->

```edn [field-box id="reconstruction_plumbing" role="properties"]
{"id" "reconstruction_plumbing" "index" 1 "name" "reconstruction plumbing" "parents" ["root" "agent_graphics_context"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "reconstruction plumbing" "_tombstone" false "frame" #afield/rect [400.0 160.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "reconstruction_plumbing_code_.kt" "lines" 126 "characters" 4791 "sha256" "2a5226dcceb148f72c0059b634c5e7e9694743c6b16afa4f4fa65d4795b9c55f"} {"name" "vertex" "language" "glsl" "path" "reconstruction_plumbing_vertex_.glsl" "lines" 74 "characters" 3104 "sha256" "f8a0170eee872ff2345d1a7b997aca7e64e59ec99b10417924f8c539d938fb15"} {"name" "fragment" "language" "glsl" "path" "reconstruction_plumbing_fragment_.glsl" "lines" 51 "characters" 2264 "sha256" "68b3587e130c556bd773908cf0e4efaefc4e3738b7fda72d8afc5007ecc2dbc4"}]}
```

```kotlin [field-property box="reconstruction_plumbing" name="code" path="reconstruction_plumbing_code_.kt"]
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.device.CommandBuffer
import afield.media.reconstruction.*
import org.lwjgl.vulkan.VK13.*

prop<AutoCloseable>(plumbing)
fromContextWithNameOrNull<AutoCloseable>("plumbing")?.close()

// Change this to DLAA, PERFORMANCE or ULTRA_PERFORMANCE and rerun the box.
val mode = ReconstructionMode.QUALITY
val outputSize = ReconstructionSize(1920, 1080)
val available = NgxSupport.availability(renderer.device)
val inputSize =
    if (available.isSuccess) DlssReconstruction.recommend(renderer, outputSize, mode).optimal else outputSize

// Three ordinary raster outputs. Depth here is a sampled R32F color attachment;
// the target also has its own depth-test attachment.
prop<RenderToTexture>(source)
source = RenderToTexture(renderer) {
    width = inputSize.width
    height = inputSize.height
    useDepth = true
    colorAttachments = 3
    colorFormats = [VK_FORMAT_R16G16B16A16_SFLOAT, VK_FORMAT_R32_SFLOAT, VK_FORMAT_R32G32_SFLOAT]
}
val sceneModule = moduleHere {
    +source
    depthTest = true
    depthWrite = true
    blend = false
}
val mesh = Mesh(renderer, sceneModule)
mesh.resize(3 + 135 * 36, 0, sceneModule)
mesh.push.setMembers(sceneModule.current.fi.pushConstants.single().members)
sceneModule += "geometry" to mesh
source += "scene" to sceneModule
val neural = if (available.isSuccess) DlssReconstruction(renderer, inputSize, outputSize, mode) else null
available.onFailure { println("Source only: ${it.message}") }

var bypass = neural == null
var animate = true
var cut = false
var time = 0f
var previousTime = 0f
var frameIndex = 0L
var revision = 0L
var shaderVersion = sceneModule.current.fi
val pass = object : Target {
    override fun render(command: CommandBuffer, index: Int) {
        // Shader edits invalidate temporal history, even when their layout stays compatible.
        if (shaderVersion !== sceneModule.current.fi) {
            shaderVersion = sceneModule.current.fi
            revision++
        }
        val jitter =
            if (bypass) ReconstructionJitter(0f, 0f)
            else ReconstructionJitter.halton(frameIndex, inputSize, outputSize)
        mesh.push["sizeJitter"] = vec(inputSize.width, inputSize.height, jitter.x, jitter.y)
        mesh.push["times"] = vec(time, previousTime, 0, 0)
        mesh.push["settings"] = vec(0, 1, 0, 0)

        // Evaluation owns source rendering; bypass records just the source.
        if (bypass || neural == null) source.render(command, index)
        else
            neural.evaluate(
                command,
                index,
                source,
                ReconstructionInputs(source.imageViewArray[0], source.imageViewArray[1], source.imageViewArray[2]),
                ReconstructionFrame(frameIndex, jitter, revision = revision),
            )
        previousTime = time
        if (animate) time += 1f / 60
        frameIndex++
    }
}

renderer.renderList.preTargets["module reconstruction"] = pass
(neural?.output ?: source).blitToScreen(name = "module reconstruction")
// Capture this allocation, not the mutable box prop that a rerun replaces.
val ownedTarget = source
val owner = renderer // Cleanup must not depend on a still-running parent box.
var closed = false
plumbing = AutoCloseable {
    if (!closed) {
        closed = true
        owner.renderList.preTargets.remove("module reconstruction", pass)
        owner.renderList.modules.remove("module reconstruction")
        neural?.close()
        owner.cleanup += Runnable {
            sceneModule.current.cleanup()
            ownedTarget.imageViewArray.forEach { it.imageView.cleanup() }
            ownedTarget.colorImageRefs.forEach { it?.cleanup() }
            ownedTarget.depthImageView?.cleanup()
            ownedTarget.depthImage?.cleanup()
            ownedTarget.defaultSampler?.cleanup()
        }
    }
}
controlGroup("module to SR") {
    checkbox("Bypass reconstruction", initialValue = bypass) { bypass = it || neural == null }
    checkbox("Animate", initialValue = true) { animate = it }
    button("Cut / reset history") { if (it) cut = true }
}
displayOpen("module to SR")
println(
    "${inputSize.width} × ${inputSize.height} → 1920 × 1080. Inspect vertex / fragment: RGB, depth and motion are written together.",
)
frames {
    var wasBypass = bypass
    while (true) {
        if (bypass != wasBypass) {
            neural?.reset("bypass changed")
            (if (bypass) source else neural?.output ?: source).blitToScreen(name = "module reconstruction")
            wasBypass = bypass
        }
        if (cut) {
            time += 4f
            previousTime = time
            revision++
            neural?.reset("camera cut")
            cut = false
        }
        frame()
    }
}.end { plumbing.close() }
```

```glsl [field-property box="reconstruction_plumbing" name="vertex" path="reconstruction_plumbing_vertex_.glsl"]
#version 460
layout(push_constant) uniform Scene {
    // xy = input width/height in pixels; zw = raster jitter in pixels, with Y down.
    vec4 sizeJitter;
    // xy = current/previous scene times; zw = current/previous horizontal shifts in input pixels.
    vec4 times;
    // x = particle/appearance stress test; y = orbiting camera; zw unused.
    vec4 settings;
} pc;
layout(location=0) out vec3 world;
layout(location=1) out vec3 normal;
layout(location=2) out vec4 nowClip;
layout(location=3) out vec4 oldClip;
layout(location=4) flat out int objectId;
const int indices[36]=int[](0,2,1,1,2,3,4,5,6,5,7,6,0,1,4,1,5,4,2,6,3,3,6,7,0,4,2,2,4,6,1,3,5,3,7,5);
vec3 corner(int i) {
    return vec3((i&1)==0?-1:1,(i&2)==0?-1:1,(i&4)==0?-1:1);
}
// Object IDs: floor 0, boxes 1/2, thin bars 3..38, particles 39 onward.
vec3 objectPoint(int id,vec3 p,float time) {
    if(id>=39) {
        float k=float(id-39);
        return p*(pc.settings.x==1?.035:0)+vec3(sin(k*2.4+time)*3,1.4+sin(k*.8+time*.7),cos(k*1.7+time)*2);
    }
    if(id==0)return p*vec3(5,.06,4)+vec3(0,-.08,0);
    if(id==1)return p*vec3(.85,.7,.85)+vec3(-1.5,.7,-.5);
    if(id==2)return p*vec3(.7,.9,.7)+vec3(1.4+sin(time)*.6,.9,-.4);
    int n=id-3;
    if(n<18) {
        p*=vec3(.015,1.2,.015);
        p.xy=mat2(.8,.6,-.6,.8)*p.xy;
        return p+vec3(float(n)*.19-1.7,1.7,1.4);
    }
    p*=vec3(.015,1.2,.015);
    p.xy=mat2(.8,-.6,.6,.8)*p.xy;
    return p+vec3(float(n-18)*.19-1.7,1.7,1.45);
}
// World position to Vulkan clip space: positive view depth, near Z = 0 and far Z = W.
vec4 project(vec3 p,float t) {
    float a=pc.settings.y==1?t*.18:0;
    vec3 eye=vec3(5*sin(a)+5*cos(a),3.7,5*cos(a)-5*sin(a));
    vec3 f=normalize(vec3(0,.8,0)-eye),r=normalize(cross(f,vec3(0,1,0))),u=cross(r,f);
    vec3 q=p-eye;
    float z=dot(q,f);
    float near=.1,far=100;
    return vec4(dot(q,r)*1.9*pc.sizeJitter.y/pc.sizeJitter.x,dot(q,u)*1.9,far/(far-near)*z-far*near/(far-near),z);
}
void main() {
    if(gl_VertexIndex<3) {
        vec2 xy=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2-1;
        gl_Position=vec4(xy,.999999,1);
        objectId=-1;
        world=vec3(0);
        normal=vec3(0,1,0);
        nowClip=oldClip=gl_Position;
        return;
    }
    objectId=(gl_VertexIndex-3)/36;
    int v=(gl_VertexIndex-3)%36;
    float t=pc.times.x,old=pc.times.y;
    vec3 p=corner(indices[v]);
    world=objectPoint(objectId,p,t);
    int tri=(v/3)*3;
    vec3 a=objectPoint(objectId,corner(indices[tri]),t),b=objectPoint(objectId,corner(indices[tri+1]),t),c=objectPoint(objectId,corner(indices[tri+2]),t);
    normal=normalize(cross(b-a,c-a));
    // Keep correspondence in unjittered clip space for both scene times.
    nowClip=project(world,t);
    oldClip=project(objectPoint(objectId,p,old),old);
    nowClip.x+=2*pc.times.z/pc.sizeJitter.x*nowClip.w;
    oldClip.x+=2*pc.times.w/pc.sizeJitter.x*oldClip.w;
    // Jitter moves only the raster position; it must not become motion.
    gl_Position=nowClip;
    gl_Position.xy+=vec2(2*pc.sizeJitter.z/pc.sizeJitter.x,-2*pc.sizeJitter.w/pc.sizeJitter.y)*gl_Position.w;
}
```

```glsl [field-property box="reconstruction_plumbing" name="fragment" path="reconstruction_plumbing_fragment_.glsl"]
#version 460
layout(push_constant) uniform Scene {
    // xy = input width/height in pixels; zw = raster jitter in pixels, with Y down.
    vec4 sizeJitter;
    // xy = current/previous scene times; zw = current/previous horizontal shifts in input pixels.
    vec4 times;
    // x = particle/appearance stress test; y = orbiting camera; zw unused.
    vec4 settings;
} pc;
layout(location=0) in vec3 world;
layout(location=1) in vec3 normal;
layout(location=2) in vec4 nowClip;
layout(location=3) in vec4 oldClip;
layout(location=4) flat in int objectId;
layout(location=0) out vec4 color;
layout(location=1) out float depth;
layout(location=2) out vec2 motion;
void main() {
    if(objectId<0) {
        color=vec4(.014,.022,.04,1);
        depth=1;
        motion=vec2(0);
        return;
    }
    vec3 n=normalize(normal);
    vec3 base=objectId==0?vec3(.23):objectId==1?vec3(.05,.27,.65):objectId==2?vec3(.8,.14,.045):vec3(.9,.68,.21);
    // Checker coordinates are world-space XZ; lighting is evaluated separately below.
    if(objectId<3) {
        vec2 st=world.xz*9;
        float checkers=mod(floor(st.x)+floor(st.y),2);
        base*=mix(.22,1,checkers);
    }
    vec3 light=normalize(vec3(sin(pc.times.x)*4,5,3)-world);
    float diffuse=.2+.8*abs(dot(n,light));
    float specular=pow(max(0,abs(dot(n,normalize(light+normalize(vec3(5,3.7,5)-world))))),96);
    color=vec4(base*diffuse+specular*1.8,1);
    if(pc.settings.x==1) {
        color.rgb=objectId==0?vec3(.04,.08,.16):base;
        // Deliberately changing appearance has no geometric correspondence. It is visible in
        // comparisons, but not represented as fictional velocity or an undocumented vendor mask.
        if(objectId==1)color.rgb=.45+.4*cos(world*8+pc.times.x*vec3(2,3,5));
        if(objectId>=3)color.rgb=mix(vec3(.1,.8,.6),vec3(.9,.08,.3),step(0,sin(pc.times.x*1.7)));
    }
    // Flip clip Y into top-left UVs. Both positions exclude raster jitter.
    vec2 uv=nowClip.xy/nowClip.w*vec2(.5,-.5)+.5;
    vec2 prev=oldClip.xy/oldClip.w*vec2(.5,-.5)+.5;
    // Current-to-previous displacement, scaled from UVs to input pixels.
    motion=(prev-uv)*pc.sizeJitter.xy;
    // Standard Vulkan depth in [0, 1]; background is written as 1 above.
    depth=gl_FragCoord.z;
}
```


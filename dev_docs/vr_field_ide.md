# Live Field frontend in OpenXR

This note includes dated session records. The initial pending-setup and pending-headset statements
below were superseded by the November setup and headset confirmations later in the note; local
machine state and running processes are snapshots, not current guarantees.

The public walkthrough and runnable starter are `public/docs/field_vr_ide.md` and
`dev_docs/agents/transcripts/field_vr_ide.yaml`. The starter uses a desktop companion first;
`useHeadset = true` in its renderer box enables the existing OpenXR runtime on a fresh Field launch.

`FieldVrWorkspace` composes the existing browser texture, runtime-sized stereo target and browser
panel. Browser upload/input runs once before the multiview pass. Both eyes share a view UBO;
the panel model and cursor are set at the actual module draw boundary. Browser pixels are sampled without text antialiasing
postprocessing. Chromium's viewport is explicitly set after document readiness: on the tested
Wayland desktop a requested 2560 × 1600 hidden window initially produced a different extent,
causing the fixed-size resident texture to reject every frame. Setting metrics before initial
navigation stalled Chromium startup; the post-readiness configuration passed the browser suite
and produced actual full-size Vulkan pixels on a fresh producer.

`PuppetBrowserVrInput` arbitrates the browser's single mouse between hands, with capture through
off-panel motion, cancellation on lost tracking and a pinch hysteresis fallback. OpenXR aim rays
use local -Z. `PuppetBrowserVrGrab` stores `inverse(controllerPose) * panelModel` on grip-down;
each held frame applies `controllerPose * offset`. It preserves the offset, including rotation,
and leaves the last world transform on release or tracking loss. Grabbing suppresses browser
clicks and does not reinterpret a held trigger as a fresh click afterwards.

The native companion shows the same browser front-on. Its mouse UVs also drive the VR cursor.
Physical pointer activity takes ownership; moving or pressing a controller can resume the ray.
A physical mouse drag resists controller hover. Native keyboard focus follows the desktop's
focused window, while controller clicks choose the browser's focused control. Controller input
does not steal desktop focus; the toolbar's Real keyboard action explicitly requests it. Focus
loss releases held keys/buttons. The virtual keyboard prevents pointer-down focus changes and
uses Chromium's normal input path, including whole-box launch and line/selection execution.

Validation on Linux/NVIDIA, 2026-10-31:

- 29 focused JVM/browser tests passed: eight VR input/grab tests, three stereo panel orientation
  tests, five protocol tests and thirteen real Chromium control tests. The virtual-keyboard test
  uses dispatched mouse presses, checks retained text-field focus, insertion and Backspace.
- The three starter boxes compiled; materialization, gallery index and layout guards passed.
- A real Vulkan companion and both packed eye images were captured and inspected. The actual
  producer reported a 2560 × 1600 viewport with device scale factor 1.
- A virtual-keyboard pointer click typed into the real Monaco Playground model, and the edited
  source synchronized to the same Field document. Clicking Run box executed it and produced its
  ordinary output. These checks used the browser input bridge, not a model-value replacement.
- The docs runner regenerated the committed native companion capture from the canonical starter.
- Live headset grip/trigger/pinch and physical keyboard/mouse checks still require a connected
  headset and user feedback; desktop/stereo evidence alone does not establish those outcomes.

This checkout's Linux browser transport remains the explicit CPU bitmap fallback. Its default
browser rate is 30 Hz; `FIELD_BROWSER_TEXTURE_FRAME_RATE=60` can be set before launching Field to
try a faster UI on a sufficiently fast machine. Eye rendering and head tracking have their own
runtime rate. No experimental Electron binary or global input interception is installed here.


## Dedicated WiVRn input (2026-10-31)

`WiVRnDeviceReader` selects only USB bus 0003/vendor 4711 and the upstream names/products:
WiVRn Keyboard/0840 and WiVRn Mouse/0839. It verifies identity on the opened descriptor and
requires EVIOCGRAB. `LinuxEvdevSystem` uses read-only/nonblocking/CLOEXEC evdev descriptors through
JDK FFM. Overflow or removal closes the descriptor, cancels held input and re-queries initial key
state on reconnect. Unrelated PC input nodes are never opened. The udev helper excludes these
virtual devices from libinput even between Field sessions; it does not add input-group membership.
The rule was syntax checked with `udevadm verify` (success; systemd warns that non-system-user
node ownership is deprecated). No administrator rule has been installed from this agent session.

`WiVRnBrowserInput` routes mouse deltas in CSS page coordinates with controller/mouse ownership,
buttons, drag capture and wheel events. Keyboard translation uses libxkbcommon state and Compose
with layout/variant/options from FIELD_VR_KEYBOARD_*. Text travels with Chromium keydown so an
editor's preventDefault still works; Ctrl/Alt/Meta shortcuts omit printable text. This is a
separate input source from native desktop callbacks and needs no desktop focus request.

The live collaboration probe exposed Monaco focusing its textarea while a remote model update
restored selection. `updateEditorPreservingOtherControlFocus` keeps the receiving client's
previously focused control focused, while retaining normal text-editor focus when it was active.

`tools/setup_wivrn_input.py` defaults to a dry run. Its administrator install scopes the device
rule to the intended user, updates only WiVRn's HID-forwarding setting, and can add an unused private
Tailscale Serve port. The running agent cannot sudo noninteractively or change Serve configuration.
Existing public Funnel 443 (proxy to localhost:8792) was preserved. The intended private port is
8443; it is not installed yet. The input rule and HID-forwarding config are also pending that
one-time administrator step. Physical Quest/USB/Bluetooth behavior remains unverified until the
headset is available; a connected runtime, packet replay or local browser cannot establish it.

Primary implementation references:
- https://github.com/WiVRn/WiVRn/blob/v26.6.2/server/driver/wivrn_uinput.cpp
- https://github.com/WiVRn/WiVRn/blob/v26.6.2/client/android/hid.cpp
- https://wayland.freedesktop.org/libinput/doc/latest/device-configuration-via-udev.html
- https://www.kernel.org/doc/html/latest/input/event-codes.html

Software verification:
- 41 focused input/protocol/real-Chromium tests passed, including real clicks, scrolling,
  Ctrl+A, Shift text, multiline entry, AltGr/dead keys, device identity/grab rejection and
  overflow/disconnect reset. The native libc bindings also opened/closed /dev/null and rejected
  its non-input ioctls; this is not positive hardware input proof.
- The opt-in WiVRnFieldCollaborationTest passed against an isolated document/box on Field 9092.
  Two real Chromium clients connected at localhost:19092 and the node's Tailscale address
  100.110.104.26:9443. A temporary user-owned TCP relay carried the latter connection to Field's
  TLS socket. Replayed evdev keys edited real Monaco; a fresh marker synchronized to the second
  client while its independent input retained focus and received no text. A real pointer click
  and text insertion in the remote editor synchronized back. No model-value replacement was used.
  This is same-node/two-origin coverage, not a second physical remote machine or installed Serve
  endpoint. Test-only CDP certificate-error acceptance handled Field's self-signed certificate.
- Four Python setup-helper tests passed, covering exact device selection and preservation of an
  existing public Tailscale listener while adding/refusing private-port configuration.

To repeat the live proof, create a dedicated document and box through the backdoor, then set
FIELD_VR_COLLAB_LOCAL_URL, FIELD_VR_COLLAB_REMOTE_URL and FIELD_VR_COLLAB_BOX before running
`./gradlew jvmTest --tests afield.media.browser.WiVRnFieldCollaborationTest -x personalJar`.
With those variables absent the explicitly opt-in live-server test skips; the other input and
Chromium fixture tests remain independent of any live Field server or physical headset.

The documentation build completed successfully, retaining the earlier real native companion
capture and refreshing this starter's web publication. Live proof JSON is retained locally in
`build/vr-input-validation/collaboration.json`; the temporary 9443 relay was stopped afterwards.
The updated application was restarted on 9092 and its actual Vulkan companion was inspected
at `/tmp/field-vr-input-ready.png`, including the new input-status footer. The desktop preview
is running; no headset was connected. Existing Playground source edits were preserved.


## Installed setup confirmed (2026-11-01)

The user ran the administrator helper successfully. The exact two-device udev rule is now
installed for uid 1000. Live WiVRn JsonConfiguration reports hid-forwarding=true, and the private
Tailscale Serve listener on 8443 proxies to Field 9092. Both the local and private /health routes
returned ok. The existing public Funnel 443 remained unchanged; 8443 is absent from AllowFunnel.
The earlier pending-administrator notes above describe the initial implementation session, not
current setup status. The headset was disconnected at this check; physical input and on-headset
IDE interaction are still pending. The public walkthrough now gives portable setup commands,
explains pointer and focus ownership, and separates software evidence from outstanding hardware
and second-machine checks.


### Private DNS hostname correction

An end-to-end check through the installed Tailscale Serve listener found that /health alone was
insufficient: Field's default browser-host policy rejects DNS authorities, so frontend assets were
refused even though the proxy was reachable. This is a hostname policy issue, not a need to trust
forwarded headers. The helper now registers only the exact local node hostname/port after checking
that the listener is private HTTPS and targets the requested Field port. The registration is a
user-owned ~/.afield/browser-hosts.json array loaded at Field startup; AFIELD_BROWSER_HOSTS is an
explicit alternative. Unknown DNS authorities, wrong ports and cross-site browser requests remain
refused, and agent routes retain their separate localhost-only host gate. Existing installations
can register their private listener without sudo using --register-serve-host.

After registration and a clean Field restart, the live collaboration test passed through the
actual private Serve URL (HTTPS 8443), including real frontend asset loading, command WebSocket
traffic, two-way Monaco edits and independent remote focus. This is still two browser clients on
one machine, with replayed input; physical Quest and second-machine checks remain pending.
Focused HTTP/command-WebSocket/annotation origin-policy tests passed, as did the server-surface
CORS census and six setup-helper tests. The cross-site protection remained enabled.

## Optional desktop scene mirror (2026-11-03)

The native window that `FieldVrWorkspace` uses is the interactive browser companion. A scene
mirror can use a second window owned by the same `Renderer`, sampling `workspace.stereo.layered`.
That is the two-layer eye image supplied to OpenXR; the mirror does not run the scene or particle
compute a second time. Keep its window separate from the companion so desktop clicks and typing
retain their existing browser focus behavior.

Create the preview `Window` before the renderer, set `bestEffortPresentation = true`, and pass it
in `Renderer(mainWindow, additionalWindows = listOf(previewWindow))`. Use `workspace.stereo.mirrorToScreen(windowIndex = 1)`
for an aspect-correct left-eye preview, or pass `stereoPair = { true }` for both array layers.
Poll events for all renderer windows. The mirror samples the layered image directly.

Best-effort windows skip unsignalled reuse fences and use zero-timeout image acquisition. They
also omit explicit display-completion waits and request a non-vsync presentation mode, including
after resize. If a preview cannot acquire an image, the other windows and OpenXR can advance.
This bounds the preview's acquisition wait, not all GPU/presentation costs. A supported headset
is still required to measure on-headset latency.

For a closeable/reopenable preview, set `presentationEnabled = false` before hiding it; this skips
its entire window submission while keeping its swapchain. On reopen, clear GLFW's should-close
flag, show it and restore `presentationEnabled`. This flag defaults to true and best-effort mode
defaults to false, preserving normal window behavior. A hidden companion remains a separate
concern: it still owns the stereo preTargets in the existing workspace implementation.

The local `dust_five` document has this setup in boxes 1 and 2, with **Side-by-side eyes** and
**Show headset preview** controls in box 2. Its saved verification artifacts record desktop GPU
capture, the real Electron stereo checkbox, and closing/reopening checks while the main renderer
advanced. Both the 1700 × 1360 one-eye and stereo swapchain captures were visually inspected.
`jvmJar dumpFieldLaunch -x personalJar` passed; headset verification remains separate.

## Shared graphics slots across eye modules (2026-11-03)

A box that calls `moduleHere` once per eye registers two graphics pointers, while `box._shader`
retains the last one. StackSL changes previously rebuilt only that pointer. A live trail check
found the left eye still executing the zero-output placeholder while the right eye held the
compiled program; this was update ownership rather than a history-buffer barrier failure.

Graphics updates now prepare ABI-compatible pipelines for the primary pointer and every other
enabled graphics pointer registered to that box. Preparation failure discards the pending set;
stale generations discard it before installation. Successful updates install the set together on
the Runloop, retaining each module's meshes and parameters. Normal single-module behavior remains.
The current `dust_five` verification confirms both eye sources after installation and captures
actual circle-shaped trails. Separate ring tests exercise interval changes, wraparound, clearing,
and sampling pause/resume through the real compute shader.

## Multiview changeover (2026-11-03)

`FieldVrWorkspace` now uses `MultiviewStereoTarget`: one color/depth array image with two layers
and view mask 3. Browser, particle and trail graphics each own one module/mesh, with
`gl_ViewIndex` selecting the eye. Call `stereo.configure(this)` inside graphics parameters and
include `MultiviewStereoTarget.VIEWS_GLSL` after the GLSL version directive. The target supplies
`stereoViewProjection()`, camera right/up and projection/viewport dimensions through a shared
224-byte, host-visible per-frame `StereoViews` UBO at set 0, binding 7. Keep that binding reserved.
Per-draw push constants contain model/material values. Register an already configured module
with `stereo += "name" to module`; factories use `stereo.registerModule("name") { ... }`.

OpenXR copies array layer 0/1 directly to its existing runtime-owned per-eye swapchains. There is
no side-by-side packing target in this path. The optional desktop mirror samples an array layer
or displays both layers side by side. Remote Vision pose rendering still uses the separate
`SideBySideStereoTarget`; this change does not change that transport.

In `dust_five`, physics and history recording remain compute work once per frame. Box 11 prepares
trail positions/colors once per visible sample, including normalization, circularization and
StackSL `trailWarp`/`trailColor`; box 12 projects the shared geometry in one multiview draw.
Its default draw budget traces roughly 2,500 particles independently of simulation count, with
storage bounded at 10,000 traces × 64 samples × 32 bytes. Increase that allocation explicitly if
needed. Invalid/unwritten segments stay clipped in both eyes.

The first real GPU run exposed a preexisting RTT depth barrier that transitioned only layer 0.
It now transitions the depth view's complete layer range. The corrected run has no Vulkan
validation errors. Actual native-window captures verify distinct red/green eye layers, upright
mirror sampling, the live browser and particle scene, and a live compute StackSL edit with
finite geometry and the expected 0.08 position shift / 0.2 red multiplier. The scene has one
browser, one particle and one trail graphics module sharing the eye UBO. Evidence and source
snapshots are in the private document's `files/multiview/` folder.

28 focused JVM tests cover copy regions, panel orientation and controller/WiVRn input. The
orientation fixture was repaired to supply the surface dimensions now required by the panel.
No comparative benchmarks were run, as requested. The headset was disconnected: live OpenXR
submission and motion-to-photon latency still need the next connected-headset session.

Specification references:

- https://docs.vulkan.org/refpages/latest/refpages/source/VK_KHR_multiview.html
- https://registry.khronos.org/OpenXR/specs/1.0/man/html/XrSwapchainCreateInfo.html
- https://registry.khronos.org/OpenXR/specs/1.0/man/html/XrSwapchainSubImage.html

## Same-frame layered blur compositor in dust_five (2026-11-03)

The private document now has two additional renderer boxes. **13 · Float scene + blur cascade**
retargets the existing point/trail modules to an RGBA16F array RTT using `ModulePointer.reload`
with the new attachment formats, preserving their meshes, bindings, controls and world transform.
Its four multiview passes produce a half-size H/V blur, then a quarter-size H/V blur of that result.
The normalized Gaussian approximation uses five bilinear fetches per pass, output-texel kernel
steps and clamp-to-edge sampling. Every target has two separate eye layers. Green is retained as
linear floating-point control data through this chain; there is no bloom threshold.

**14 · Green-driven compositor** exposes `blurWeights(medium.g)` in its editable fragment shader.
The initial effective LUT is a piecewise linear sharp → medium → broad blend. Afterwards green
is reconstructed from weighted red/blue, with editable reconstruction weight and exposure. The
browser renders sharply last, with its original RGB, as requested by the user. The final output
remains `workspace.stereo.layered`; the OpenXR layer copies and native mirror need no change.

The compositor's `Module.before` hook records scene and blur passes. `RenderToTexture` invokes it
before beginning dynamic rendering, after `MultiviewStereoTarget` has written the current eye UBO.
The six stages therefore record sequentially in one command buffer and one renderer frame.
There is no temporal history, additional queue submission or explicit wait in this chain. Existing
frame acquisition/release and predicted OpenXR poses retain their ordering. Added GPU work still
has a cost: no physical latency claim or comparative benchmark accompanies this change.

The live check verifies one execution of every stage, matching frame/command-buffer stamps,
point/trail/browser sharing the eye UBO, and its actual matrices exactly matching current OpenXR
view/projection products (maximum error 0). Reload Shader was exercised for both the compositor
and the four-module blur box. The separate offscreen GPU check uses the active shader strings and
checks six selector cases across both layers with an alternating per-frame source signal. Its
196,608 pixel comparisons match the medium-green selection / weighted reconstruction within
1/255; red variance falls from 0.02570 to 0.01264 to 0.000217 across the two blur scales. Constant,
different blue values per eye check layer isolation. The test target and temporary box were removed.

The current 3508 × 3675 eye image produces 1754 × 1837 and 877 × 918 blur levels. Sources, active
shader snapshots, a native preview capture and verification reports are saved under the private
`dust_five/files/postprocess/` folder. Its `dust5_launch_scene` macro launches the complete graph
on a fresh Field JVM. For allocation changes, stop 14 then 13, then launch 13 and 14; shader-only
edits use normal reload. This uses existing rendering APIs and required no core source change.

The publication refresh also exposed a Vulkan memory-model feature mismatch in the upstream
canonical graphics example: ordinary atomic shaders used Device scope while the cooperative-vector
feature chain disabled vulkanMemoryModelDeviceScope. The device now enables that bit only when
queried support is present, for both promoted Vulkan 1.2 and split OpenXR chains. vulkaninfo reported
support on this GPU. Replaying the real canonical_graphics publication after the fix passed with
27 captured channels, including the previously failing compute/particle/radix-sort lessons. Its
optional missing Slug executable remained an explicit skip. The relevant feature contract is
https://docs.vulkan.org/refpages/latest/refpages/source/VkPhysicalDeviceVulkanMemoryModelFeatures.html.

Unchanged upstream publication snapshots were restored from the guarded main commit, preserving
their real captured data and provenance. Their source and capture digests matched this tree; only
changed publications need replay. No capture pixels or output values were synthesized or edited.


## Headset development workflow confirmed (2026-11-02)

The user confirmed that keyboard and mouse connected to Quest 3 provide a usable VR development
environment, then confirmed the startup rendering, scrolling and controller click fixes. After
two-controller resizing was added, the user confirmed that workflow too and requested publication.
This supersedes the earlier pending-hardware status above. A second physical remote computer has
not been checked; prior real two-browser collaboration evidence used one host.

The startup bug was reproduced in real offscreen CPU bitmap pixels at 2560 by 1600. The WebGL
background's state claimed a frame while a background pixel was transparent (0,0,0,0); a redraw
made it opaque. A DOM resize alone ran before Chromium had reset its backing surface. The fix waits
for the overridden viewport's first paint, invalidates the background renderer's cached frame and
redraws it. The ready-frame watermark is taken before that redraw, so a static correct frame can
satisfy Field's readiness check. Final direct producer probes found (37,37,37,255) on initial load,
before scrolling, and a frame newer than the readiness watermark.

Continuous move and wheel input now shares a bounded batch. Wheel deltas sum on both axes, and
buttons, keyboard input and modifier changes seal a batch to retain event order. Real Chromium
received a 120-sample motion/wheel burst promptly with the full displacement. Touch has a native
OpenXR binding set; analog trigger input uses press/release hysteresis, and A/X also clicks.

Two grips scale uniformly around the panel centre, with translation from the hands' midpoint.
Releasing either hand rebases the surviving grip without snapping; loss of both leaves the panel
in place. Physical width is bounded to 0.4 through 8 metres, and Recenter retains the scale.
Browser pixel resolution stays unchanged. Fourteen controller/hand/grab tests, fifteen real
Chromium tests and two deterministic input-queue tests passed; the new resize cases cover aspect,
hit testing, scale limits and either-hand handoff. The browser tests need the existing display
session supplied explicitly. No unrelated GPU owner or physical desktop input device was changed.

## Paired headset input (2026-11-02)

For Vision Pro through ALVR there are no WiVRn devices, so `FIELD_VR_INPUT=paired` (or
`tools/field_alvr.py --paired-input`) gives the panel a `PairedInputSource` instead: a TCP
listener, open only while the `FieldVrWorkspace` is, that accepts one authenticated session from
the patched visionOS ALVR client and emits the same evdev-shaped events `WiVRnDeviceReader`
does. `WiVRnBrowserInput` is unchanged apart from taking any `WiVRnEventSource` and showing the
source's own status line, so layout, Compose, modifiers, cursor ownership and release-on-reset
are the Quest path. The source adds what the kernel would otherwise provide: autorepeat for a
held key, and a release of everything on silence, a new session, a bad frame or overflow.
Wire format and threat model: the header of `PairedHeadsetInput.kt`. The client side, the Mac
build and what is still unverified on hardware:
`dev_docs/handoffs/2026-11-02-alvr-vision-pro-keyboard-mouse-mac-results.md`.

# Experimental KosmicKrisp task and mesh shaders for Field

This package builds a private Mesa Vulkan driver on Apple silicon. Field's usual driver selection stays in place until you explicitly select the new one. You can also find the install commands under **Graphics and video** in the optional native libraries on `/welcome`.

## Build from a Field checkout

Start in the root of a Field checkout with the usual Field build prerequisites, including `uv`. Use native arm64 macOS 26 or later, Xcode 26 or later selected with `xcode-select`, Homebrew, and the LunarG Vulkan SDK 1.4.363 or later including the loader, shader tools and Khronos validation layer. Install the SDK under `~/VulkanSDK` or set `VULKAN_SDK` to its `macOS` directory.

```sh
brew install bison llvm spirv-llvm-translator spirv-tools pkgconf ninja
./gradlew buildKosmicKrispMeshNative
uv run --project . --group backdoor python tools/run_arc_survey.py
```

Clear any overrides for `VK_DRIVER_FILES` and `VK_ICD_FILENAMES` before running the example. The launcher starts a private Field and prints its local URL. Open the link and select **3 / Fit and draw**. Try Bend, Overstroke and the fitting tolerance. Edit the task, mesh or fragment source on that box. Box 4 checks the GPU fits. Type `exit` at the terminal prompt to shut down.

The first launch creates `~/.afield/mesh-experiments/ArcSurvey` from [the editable sources](arc-survey). Later launches use the saved boxes by name. Give `--workspace` a fresh directory for a new copy or `--port` a free port if 9488 is busy.

To use the driver in your regular Field process, start it with

```sh
AFIELD_VULKAN_DRIVER=kosmickrisp-mesh ./field.sh
```

Restart without the override to return to automatic selection. Explicit Vulkan loader overrides take priority. Installation leaves your SDK and system driver directories alone.

## Check a Mac

```sh
cat ~/.afield/kosmickrisp-mesh/current/survey.json
uv run --project . --group backdoor python tools/run_arc_survey.py --check --screenshot /tmp/arc-survey.png
uv run --project . --group backdoor python tools/run_arc_survey.py --check-errors
```

Both checks use disposable documents and close Field. The first checks the loaded driver's identity, circular sweeps, child counts and shared endpoints. The second repeats the checks, then requests an oversized parent grid and compiles an oversized task payload. It expects a Field preflight message, a Khronos validation VUID and a Mesa payload diagnostic on the owning box. The last two checks need the actual validation layer and compiler messages.

The installer probes a Metal object and mesh pipeline, verifies pixel readback and runs Vulkan draws and failure cases before publishing the driver. The survey records the device and family, probe results, chosen limits, source revision, patched tree and library digest. Keep that report alongside test results when trying another Mac. Hardware verification so far covers M1 Max. Family calculations for later generations need real runs on each device.

## Limits and scope

Read `renderer.device.meshShaderLimits` on the target device. A task draw's initial grid and the mesh grid each task emits have separate limits. A mesh-only draw uses the mesh limits directly. Check both each axis and the product. The driver also checks local dimensions against the compiled Metal pipeline. The [Metal feature tables](https://developer.apple.com/metal/Metal-Feature-Set-Tables.pdf) supply ceilings that Metal does not expose on the device.

| Apple GPU family | Initial task workgroups | Mesh workgroups per grid |
| --- | ---: | ---: |
| 7, 8 and conservative fallback | 87,381 | 1,024 |
| 9 | 4,194,304 | 1,048,575 |
| 10 and 11 | 4,194,304 | 4,194,303 |

On Apple7 and Apple8, keep total payloads and geometry within **4 GiB per draw**. The parent ceiling budgets one full payload and one full mesh per parent. If tasks emit multiple children, reduce the draw size accordingly. Bound shader-generated counts in your code. The checks do not instrument values computed on the GPU.

The compiler reserves space for grid data, capture and aligned staging. It caps payloads at 16,352 bytes, staged output at 28,640 bytes, task shared memory at 8 KiB, output components at 124, and vertices and primitives at 256 each. The available threadgroup memory and local thread limits can lower these budgets. Individual maxima need not fit together.

This experimental subset supports direct points, lines and triangles, read-only storage buffers, push constants, task payloads and variable child grids. It does not guarantee full `VK_EXT_mesh_shader` conformance. Avoid indirect draws, multiview, subgroup operations and storage writes from these stages.

## Rebuild and update

[pin.json](pin.json) specifies the upstream commit, the ordered patch digests and the complete resulting Git tree. The installer fetches into a temporary directory, verifies the digests and resulting tree, and builds there. Set `AFIELD_MESA_SOURCE` to an existing Git repository containing that exact revision to avoid a remote Mesa fetch. Local edits to that checkout are ignored. Set `LLVM_PREFIX` and `PKG_CONFIG_PATH` to select a matching LLVM and translator. For LLVM 23 the installer can stage a digest-checked Homebrew translator privately if the installed major versions differ.

The driver, relative ICD manifest and survey go under `~/.afield/kosmickrisp-mesh`. Set `AFIELD_KK_MESH_HOME` during both build and launch to move them. A successful build atomically changes the `current` symlink. A failed build leaves the previous selection intact. Keep older version directories while processes still use them.

To refresh the series, rebase the KosmicKrisp commits on the desired Mesa revision in a development checkout. Export the ordered commits with `git format-patch --full-index --no-stat --no-signature <base>..HEAD` into an empty directory. Review the changes, replace the series, then record the base SHA, each patch's SHA-256 and `git rev-parse 'HEAD^{tree}'` in the pin. Run `uv run python tools/test_kosmickrisp_mesh.py`, rebuild from the new pin and repeat both checks above.

## Field documentation

The Welcome starting point, the offline document and the video in **Field 4 Graphics → Arc Survey on Apple silicon** share a transcript. After editing [the box files](arc-survey), regenerate it and record on a Mac with the experimental driver installed.

```sh
uv run python tools/arc_survey_transcript.py
./gradlew regenerateAgentTranscriptStartingPoints
AFIELD_VULKAN_DRIVER=kosmickrisp-mesh FIELD_DOCS_CAPTURE_PROFILES=macos-kk-mesh \
  FIELD_DOCS_RUNNER_MODE=always uv run --project . --group docs python tools/build_zensical_docs.py \
  --page afield_four_graphics.md --output arc-survey.mp4
```

Normal documentation builds keep the recorded native window. The capture profile selects only the explicit Mac mesh experiment.

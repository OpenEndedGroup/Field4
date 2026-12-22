"""Single source of truth for the fabricate docs scene registry.

Each entry maps a ``fabricate-scene`` fence keyword to the
``StandardRendererDocsHarness`` render method that produces its screenshot and
the ready message the generated harness code prints once the capture finishes.

Both consumers import this module so the two never drift:

* ``public/docs_hooks.py`` — the docs-build runner (driven by
  ``tools/build_zensical_docs.py``). It rejects any fabricate-scene fence that is
  not in this map, and the build parses every page, so a scene present in a page
  but absent here crashes the whole build.
* ``tools/discover_field_tests.py`` — the FIELD_TEST catalog generator.

This module lives in ``public/`` (already on ``sys.path`` when the Zensical build
imports the runner) so the docs-build import graph stays a clean leaf import with
no ``sys.path`` manipulation on the hot path.
"""

from __future__ import annotations

import hashlib
import re
from pathlib import Path

# scene keyword -> (StandardRendererDocsHarness method, harness ready message)
FABRICATE_DOCS_SCENES: dict[str, tuple[str, str]] = {
    "default-scene": (
        "renderDefaultScene",
        "fabricate default scene ready",
    ),
    "shiny-torii-checkerboard": (
        "renderShinyToriCheckerboard",
        "fabricate shiny checkerboard scene ready",
    ),
    "camera-depth-study": (
        "renderCheckerboardCameraDepthStudy",
        "fabricate camera depth study ready",
    ),
    "shader-generated-checkerboard": (
        "renderShaderGeneratedCheckerboard",
        "fabricate shader checkerboard scene ready",
    ),
    "metalness": (
        "renderMetalnessComparison",
        "fabricate metalness comparison ready",
    ),
    "shadows": (
        "renderShadowComparison",
        "fabricate shadow comparison ready",
    ),
    "virtual-shadows": (
        "renderVirtualShadowComparison",
        "fabricate virtual shadow comparison ready",
    ),
    "virtual-shadow-levels": (
        "renderVirtualShadowLevels",
        "fabricate virtual shadow levels ready",
    ),
    "crosslight-faces": (
        "renderCrosslightFaces",
        "fabricate crosslight faces ready",
    ),
    "crosslight-atlas": (
        "renderCrosslightAtlas",
        "fabricate crosslight atlas ready",
    ),
    "crosslight-comparison": (
        "renderCrosslightComparison",
        "fabricate crosslight comparison ready",
    ),
    "crosslight-sunset": (
        "renderCrosslightSunset",
        "fabricate crosslight sunset ready",
    ),
    "ambient-occlusion": (
        "renderAoComparison",
        "fabricate ao comparison ready",
    ),
    "blended-transparency": (
        "renderBlendedTransparency",
        "fabricate blended transparency ready",
    ),
    "post-stack-vignette": (
        "renderPostStackVignette",
        "fabricate post stack vignette ready",
    ),
    "toy-car-gltf": (
        "renderToyCarGltf",
        "fabricate toy car gltf ready",
    ),
    "multi-light-skybox": (
        "renderMultiLightSkybox",
        "fabricate multi light skybox ready",
    ),
    "sky-environment-high": ("renderSkyEnvironmentHigh", "fabricate sky environment high ready"),
    "sky-environment-sunset": ("renderSkyEnvironmentSunset", "fabricate sky environment sunset ready"),
    "sky-environment-twilight": ("renderSkyEnvironmentTwilight", "fabricate sky environment twilight ready"),
    "tonemap-bloom": (
        "renderToneMapBloom",
        "fabricate tonemap bloom ready",
    ),
    # Not a StandardRenderer scene: this delegates to StackSLGalleryHarness and
    # writes the whole StackSL gallery (many PNGs) in one graphics context. The
    # method still lives on StandardRendererDocsHarness so it flows through the
    # existing fabricate-scene generator unchanged.
    "stacksl-gallery": (
        "renderStackSLGallery",
        "stacksl gallery ready",
    ),
    "stacksl-animations": (
        "renderStackSLAnimations",
        "stacksl animations ready",
    ),
    # RectSL twins of the StackSL scenes: delegate to RectSLGalleryHarness and
    # write the whole RectSL gallery (stills) / animations (mp4s) in one graphics
    # context. See the note above on stacksl-gallery.
    "rectsl-gallery": (
        "renderRectSLGallery",
        "rectsl gallery ready",
    ),
    "rectsl-animations": (
        "renderRectSLAnimations",
        "rectsl animations ready",
    ),
    "rectsl-fit": (
        "renderRectSLFit",
        "rectsl fit ready",
    ),
    # The same scenes lowered to a GLSL signed distance field and rendered on the
    # GPU: one still per look preset, a motion-blur clip, the raster-vs-SDF
    # counterfactual, and the CPU/GPU differential.
    "rectsl-sdf": (
        "renderRectSLSdf",
        "rectsl sdf ready",
    ),
}

HARNESS_RELATIVE_PATH = "src/jvmMain/kotlin/afield/four/fabricated/StandardRendererDocsHarness.kt"

_HARNESS_METHOD_RE = re.compile(r"\bfun\s+(render[A-Za-z0-9_]*)\s*\(")


def validate_scenes_against_harness(repo_root: Path) -> None:
    """Fail fast if any scene references a render method the harness lacks.

    Catches typos (e.g. a new scene added here or a fence renamed against a
    method that does not exist) with a clear message before the docs build
    reaches the far slower capture stage. Silently returns when the harness
    source is absent (e.g. a partial checkout) — that is not this map's problem.
    """
    harness_path = (repo_root / HARNESS_RELATIVE_PATH).resolve()
    try:
        source = harness_path.read_text(encoding="utf-8")
    except FileNotFoundError:
        return
    available = set(_HARNESS_METHOD_RE.findall(source))
    missing = {
        scene: method
        for scene, (method, _ready) in FABRICATE_DOCS_SCENES.items()
        if method not in available
    }
    if missing:
        details = ", ".join(f"{scene!r} -> {method}()" for scene, method in sorted(missing.items()))
        raise RuntimeError(
            "fabricate docs scene(s) reference StandardRendererDocsHarness methods that do not "
            f"exist in {HARNESS_RELATIVE_PATH}: {details}. Update FABRICATE_DOCS_SCENES in "
            "public/fabricate_docs_scenes.py or add the missing render method to the harness."
        )


# ── scene build inputs ───────────────────────────────────────────────────────
#
# A handful of fabricate scenes are *bulk renderers*: one hidden fence renders a
# whole editable workspace (many stills / mp4s) as a side effect and returns a
# single hero still for the fence to validate (see e.g. renderRectSLGallery /
# renderStackSLGallery). The docs-build runner caches a fence on the digest of its
# *fence code* — which never mentions the workspace — so, left alone, editing or
# adding a gallery example would NOT invalidate the cache and a plain
# a plain ``zensical`` docs build would silently reuse the stale hero and skip re-rendering.
#
# To make "build the docs" actually rebuild the gallery, a scene declares the
# files its render truly depends on here (repo-relative globs). ``docs_hooks``
# folds a content hash of those files into the fence's cache digest, so touching
# the workspace re-renders that gallery on the next build — and only that gallery.
# Scenes absent from this map are unaffected (their digests stay byte-for-byte
# identical), so the default docs build for every other page is unchanged.
_RECTSL_GALLERY_INPUTS: tuple[str, ...] = (
    "public/docs/assets/rectsl_gallery/*_rectsl_.rectsl",
    "public/docs/assets/rectsl_gallery/*_metadata_.yaml",
    "src/jvmMain/kotlin/afield/four/fabricated/RectSLGalleryHarness.kt",
)
_STACKSL_GALLERY_INPUTS: tuple[str, ...] = (
    "public/docs/assets/stacksl_gallery/*_stackSL_.stacksl",
    "public/docs/assets/stacksl_gallery/*_metadata_.yaml",
    "src/jvmMain/kotlin/afield/four/fabricated/StackSLGalleryHarness.kt",
)

# The twelve StandardRenderer figures on fabricate_renderer.md are the sharpest case
# for the argument above, and they were the last to get it. Their fences carry a scene
# keyword and nothing else, but what those scenes *look like* is decided by the whole
# render path: the projection matrix the camera builds, the fullscreen passes the post
# stack chains, the shapes the generators emit. None of that is nameable from a fence.
#
# Two orientation bugs shipped straight through that gap. `Options.fov` held a degrees
# literal in a radians slot, so `tan(15 rad)` came out negative and every perspective
# matrix quietly negated m00 and m11 — a 180 degree rotation, and being a rotation it
# preserved winding, so nothing downstream objected. And `fullscreenVertex` derived a
# GL-style uv while the viewport is Y-flipped, mirroring the image once per sampling
# pass, which made the orientation of a figure depend on how many post effects its
# scene happened to add. Neither edit touched a fence, so a docs build would have
# reused all twelve stale figures and had no way to say so.
#
# Deliberately *not* listed: FourVisualizers.kt (TexturePreviewCache, the readback) and
# targets/RenderToTexture.kt (the viewport). Both can move these pixels, but both are hot
# files, and the orientation decisions in them are pinned by CaptureOrientationTest, which
# fails the build rather than silently changing a figure. The criterion for this list is
# "can change these pixels *silently*", not "can change these pixels".
_CAPTURE_PATH_INPUTS: tuple[str, ...] = (
    "src/jvmMain/kotlin/afield/four/fabricated/StandardRendererDocsHarness.kt",
    "src/jvmMain/kotlin/afield/four/fabricated/standardRenderer.kt",
    "src/jvmMain/kotlin/afield/four/fabricated/standardShapes.kt",
    "src/jvmMain/kotlin/afield/four/fabricated/FabricateScene.kt",
    "src/jvmMain/kotlin/afield/four/fabricated/FabricatePostEffects.kt",
    "src/jvmMain/kotlin/afield/four/util/Options.kt",
    "src/jvmMain/kotlin/afield/four/util/Projection.kt",
)

# scene keyword -> repo-relative glob patterns whose content the render depends on
FABRICATE_SCENE_INPUTS: dict[str, tuple[str, ...]] = {
    "rectsl-gallery": _RECTSL_GALLERY_INPUTS,
    "rectsl-animations": _RECTSL_GALLERY_INPUTS,
    "rectsl-fit": ("src/jvmMain/kotlin/afield/four/fabricated/RectSLGalleryHarness.kt",),
    # The SDF render depends on the emitter and the look layer as much as on the
    # harness, so editing any of the three re-renders the page.
    "rectsl-sdf": (
        "src/jvmMain/kotlin/afield/four/fabricated/RectSLGalleryHarness.kt",
        "src/jvmMain/kotlin/afield/rectsl/RectSLGlsl.kt",
        "src/jvmMain/kotlin/afield/rectsl/RectSLSdfLook.kt",
    ),
    "stacksl-gallery": _STACKSL_GALLERY_INPUTS,
    "stacksl-animations": _STACKSL_GALLERY_INPUTS,
    # Every StandardRenderer scene on fabricate_renderer.md — see _CAPTURE_PATH_INPUTS.
    "default-scene": _CAPTURE_PATH_INPUTS,
    "shiny-torii-checkerboard": _CAPTURE_PATH_INPUTS,
    "camera-depth-study": _CAPTURE_PATH_INPUTS,
    "shader-generated-checkerboard": _CAPTURE_PATH_INPUTS,
    "metalness": _CAPTURE_PATH_INPUTS,
    "shadows": _CAPTURE_PATH_INPUTS,
    "ambient-occlusion": _CAPTURE_PATH_INPUTS,
    "blended-transparency": _CAPTURE_PATH_INPUTS,
    "post-stack-vignette": _CAPTURE_PATH_INPUTS,
    "toy-car-gltf": _CAPTURE_PATH_INPUTS,
    "multi-light-skybox": _CAPTURE_PATH_INPUTS,
    "tonemap-bloom": _CAPTURE_PATH_INPUTS,
    "sky-environment-high": _CAPTURE_PATH_INPUTS + ("src/jvmMain/kotlin/afield/graphics/sky/*.kt",),
    "sky-environment-sunset": _CAPTURE_PATH_INPUTS + ("src/jvmMain/kotlin/afield/graphics/sky/*.kt",),
    "sky-environment-twilight": _CAPTURE_PATH_INPUTS + ("src/jvmMain/kotlin/afield/graphics/sky/*.kt",),
}


def compute_scene_inputs_digest(repo_root: Path | str, scene: str | None) -> str:
    """SHA-256 over the content of a scene's declared input files (see
    [FABRICATE_SCENE_INPUTS]). Returns ``""`` for scenes with no declared inputs
    (the common case), so their fence digests are unchanged. Order-independent:
    files are hashed sorted by repo-relative path, each as ``relpath\\0sha256(bytes)``.
    """
    if not scene:
        return ""
    patterns = FABRICATE_SCENE_INPUTS.get(scene)
    if not patterns:
        return ""
    root = Path(repo_root)
    matches: dict[str, Path] = {}
    for pattern in patterns:
        for path in root.glob(pattern):
            if path.is_file():
                matches[path.relative_to(root).as_posix()] = path
    if not matches:
        return ""
    digest = hashlib.sha256()
    for rel in sorted(matches):
        try:
            data = matches[rel].read_bytes()
        except OSError:
            continue
        digest.update(rel.encode("utf-8"))
        digest.update(b"\0")
        digest.update(hashlib.sha256(data).digest())
    return digest.hexdigest()
